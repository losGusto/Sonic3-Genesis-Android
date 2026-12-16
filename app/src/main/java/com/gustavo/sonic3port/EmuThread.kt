package com.gustavo.sonic3port

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentLinkedQueue

/** Thread unica que roda o nucleo, o audio e os save states. Tudo que toca o nucleo acontece aqui. */
class EmuThread(
    private val ctx: Context,
    private val rom: RomEntry,
    private val resume: Boolean,
    private val onError: (String) -> Unit
) : Thread("emu") {

    @Volatile var paused = true
    @Volatile var speed = 1f
    @Volatile var rewinding = false
    @Volatile var volume = 1f
    @Volatile var muted = false
    @Volatile private var quit = false

    private val q = ConcurrentLinkedQueue<Runnable>()
    private var track: AudioTrack? = null
    private var lastSram: ByteArray? = null
    private var fps = 60.0
    private var ready = false
    private val thumbBuf: ByteBuffer = ByteBuffer.allocateDirect(1024 * 512 * 4).order(ByteOrder.nativeOrder())

    private val saveDir = File(ctx.filesDir, "saves").also { it.mkdirs() }
    private val stateDir = File(ctx.filesDir, "states").also { it.mkdirs() }

    fun post(block: () -> Unit) { q.add(Runnable(block)) }
    fun requestQuit() { quit = true }

    fun stateFile(slot: Int) = File(stateDir, "${rom.id}.s$slot")
    fun autoFile() = File(stateDir, "${rom.id}.auto")

    fun saveTo(f: File, cb: (Boolean) -> Unit) = post { cb(writeState(f)) }
    fun loadFrom(f: File, cb: (Boolean) -> Unit) = post { cb(readState(f)) }

    /** Opcoes do nucleo vindas das configuracoes. */
    fun applyOptions() {
        Native.setOption("genesis_plus_gx_region_detect", Prefs.str("region", "auto"))
        Native.setOption("genesis_plus_gx_no_sprite_limit", if (Prefs.bool("no_sprite_limit", false)) "enabled" else "disabled")
    }

    /** Pega a ultima imagem como Bitmap (chamar na thread do emulador). */
    fun captureBitmap(): Bitmap? {
        val r = Native.getFrame(thumbBuf, true)
        if (r == 0) return null
        val w = r ushr 16
        val h = r and 0xFFFF
        val ints = IntArray(w * h)
        thumbBuf.rewind()
        thumbBuf.asIntBuffer().get(ints, 0, w * h)
        for (i in ints.indices) ints[i] = ints[i] or (0xFF shl 24)
        return Bitmap.createBitmap(ints, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun writeState(f: File): Boolean {
        val data = Native.serialize() ?: return false
        return try {
            f.writeBytes(data)
            val bmp = captureBitmap()
            if (bmp != null) {
                val tw = 160
                val th = maxOf(1, bmp.height * tw / bmp.width)
                val small = Bitmap.createScaledBitmap(bmp, tw, th, true)
                File(f.path + ".png").outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 90, it) }
            }
            true
        } catch (e: Exception) { false }
    }

    private fun readState(f: File): Boolean {
        if (!f.exists()) return false
        val ok = try { Native.unserialize(f.readBytes()) } catch (e: Exception) { false }
        Native.clearAudio()
        return ok
    }

    private fun saveSram() {
        val d = Native.saveRam() ?: return
        if (lastSram?.contentEquals(d) == true) return
        try {
            File(saveDir, "${rom.id}.srm").writeBytes(d)
            lastSram = d
        } catch (_: Exception) { }
    }

    /** Chamado quando o app vai para segundo plano. */
    fun flushSaves() = post {
        if (ready) {
            saveSram()
            if (Prefs.bool("autosave", true)) writeState(autoFile())
        }
    }

    private fun initAudio(rate: Int) {
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val size = maxOf(min * 2, rate / 10 * 4)
        track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(rate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setBufferSizeInBytes(size)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
    }

    private fun setup(): Boolean {
        val core = File(ctx.applicationInfo.nativeLibraryDir, "libgpgx_libretro.so")
        if (!core.exists()) {
            onError("O núcleo do emulador (Genesis Plus GX) não veio dentro do APK. Compile pelo GitHub com o workflow incluído, ele baixa o núcleo sozinho.")
            return false
        }
        val sys = File(ctx.filesDir, "system").also { it.mkdirs() }
        if (!Native.loadCore(core.path, sys.path, saveDir.path)) {
            onError("Não consegui carregar o núcleo do emulador.")
            return false
        }
        applyOptions()
        Native.setRewind(Prefs.bool("rewind", true))
        if (!Native.loadGame(rom.file.path)) {
            onError("O núcleo não aceitou esta ROM. Confira se é uma ROM de Mega Drive/Genesis válida.")
            Native.shutdown()
            return false
        }
        val av = Native.avInfo()
        fps = av[0]
        initAudio(av[1].toInt())
        val dev = if (Prefs.bool("six_button", false)) 0x101 else 1  // 3 botoes / 6 botoes
        Native.setControllerDevice(0, dev)
        Native.setControllerDevice(1, dev)
        val srm = File(saveDir, "${rom.id}.srm")
        if (srm.exists()) {
            try {
                val d = srm.readBytes()
                Native.loadSaveRam(d)
                lastSram = d
            } catch (_: Exception) { }
        }
        CheatsStore.apply(CheatsStore.load(rom.id))
        if (resume && autoFile().exists()) readState(autoFile())
        ready = true
        return true
    }

    private fun sleepNs(ns: Long) {
        if (ns <= 0) return
        try { Thread.sleep(ns / 1_000_000L, (ns % 1_000_000L).toInt()) } catch (_: InterruptedException) { }
    }

    override fun run() {
        try {
            if (!setup()) return
        } catch (t: Throwable) {
            onError("Erro ao iniciar o emulador: ${t.message}")
            return
        }
        val buf = ShortArray(8192)
        var next = System.nanoTime()
        var frames = 0
        var wasPaused = true
        try {
            while (!quit) {
                while (true) { (q.poll() ?: break).run() }
                if (paused) {
                    if (!wasPaused) {
                        track?.pause()
                        track?.flush()
                        wasPaused = true
                    }
                    sleepNs(15_000_000L)
                    next = System.nanoTime()
                    continue
                }
                if (wasPaused) {
                    Native.clearAudio()
                    track?.play()
                    wasPaused = false
                    next = System.nanoTime()
                }
                val sp = speed
                val didRewind = rewinding && Native.rewind()
                if (!didRewind) Native.runFrame()

                val audioClock = !didRewind && sp > 0.99f && sp < 1.01f && !muted && track != null
                if (audioClock) {
                    val n = Native.readAudio(buf)
                    if (n > 0) {
                        val v = volume
                        if (v < 0.99f) for (i in 0 until n) buf[i] = (buf[i] * v).toInt().toShort()
                        track?.write(buf, 0, n)  // bloqueia: o relogio do audio dita o ritmo
                    }
                    next = System.nanoTime()
                } else {
                    Native.clearAudio()
                    val factor = if (didRewind) 1.0 else sp.toDouble()
                    next += (1_000_000_000.0 / fps / factor).toLong()
                    val now = System.nanoTime()
                    if (next > now) sleepNs(next - now) else if (now - next > 100_000_000L) next = now
                }
                if (++frames % 600 == 0) saveSram()
            }
        } finally {
            try {
                saveSram()
                if (Prefs.bool("autosave", true)) writeState(autoFile())
            } catch (_: Throwable) { }
            try { Native.shutdown() } catch (_: Throwable) { }
            track?.release()
        }
    }
}
