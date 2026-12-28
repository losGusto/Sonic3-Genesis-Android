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
import java.util.concurrent.locks.LockSupport
import kotlin.math.abs
import kotlin.math.roundToInt

/** Thread unica que roda o nucleo, o audio e os save states. Tudo que toca o nucleo acontece aqui. */
class EmuThread(
    private val ctx: Context,
    private val rom: RomEntry,
    private val resume: Boolean,
    private val onError: (String) -> Unit
) : Thread("emu") {

    @Volatile var paused = true
    @Volatile var speed = 1f
    // modo rebobinar (linha do tempo)
    @Volatile var rwMode = false
    @Volatile var rwDir = 0            // -1 voltando, 0 parado, 1 avancando
    @Volatile var rwSpeed = 0.5f       // velocidade da reproducao no modo rebobinar
    @Volatile var rwSeekReq = -1       // pedido de salto (ponto da linha do tempo)
    @Volatile var rwPos = 0
    @Volatile var rwCount = 0
    private var rwFrac = 0.0
    @Volatile var volume = 1f
    @Volatile var muted = false
    @Volatile private var quit = false
    @Volatile var fpsReal = 0f
    private var fpsCount = 0
    private var fpsStart = System.nanoTime()

    private val q = ConcurrentLinkedQueue<Runnable>()
    private var track: AudioTrack? = null
    private var lastSram: ByteArray? = null
    private var fps = 60.0
    private var ready = false
    private var rate = 44100
    private var samplesRead = 0L
    private var lastWrite = 0
    private var badWrites = 0
    private var audioBroken = false
    private var audioOn = false
    private var written = 0L
    private var headBase = 0L
    private var bufFrames = 0
    private var targetFrames = 0
    private val resampled = ShortArray(16384)
    private val thumbBuf: ByteBuffer = ByteBuffer.allocateDirect(1024 * 512 * 4).order(ByteOrder.nativeOrder())

    private val saveDir = File(ctx.filesDir, "saves").also { it.mkdirs() }
    private val stateDir = File(ctx.filesDir, "states").also { it.mkdirs() }

    fun post(block: () -> Unit) { q.add(Runnable(block)) }
    fun requestQuit() { quit = true }

    fun stateFile(slot: Int) = File(stateDir, "${rom.id}.s$slot")
    fun autoFile() = File(stateDir, "${rom.id}.auto")

    fun nominalFps(): Double = fps

    /** Abre a linha do tempo. cb(true) se existe algo para rebobinar. */
    fun enterRewind(cb: (Boolean) -> Unit) = post {
        val n = if (rwMode) -1 else Native.rewindBegin()
        if (n < 0) {
            cb(false)
        } else {
            rwCount = n
            rwPos = n
            rwFrac = n.toDouble()
            rwDir = 0
            rwSeekReq = -1
            rwMode = true
            Native.clearAudio()
            cb(true)
        }
    }

    /** Fecha a linha do tempo e continua jogando do ponto em que parou. */
    fun exitRewind() = post {
        if (rwMode) {
            Native.rewindEnd()
            rwMode = false
            rwDir = 0
            Native.clearAudio()
        }
    }

    fun saveTo(f: File, cb: (Boolean) -> Unit) = post { cb(writeState(f)) }
    fun loadFrom(f: File, cb: (Boolean) -> Unit) = post { cb(readState(f)) }

    /** Opcoes do nucleo vindas das configuracoes. */
    fun applyOptions() {
        Native.setOption("genesis_plus_gx_region_detect", Prefs.str("region", "auto"))
        Native.setOption("genesis_plus_gx_no_sprite_limit", if (Prefs.bool("no_sprite_limit", false)) "enabled" else "disabled")
        Native.setOption("genesis_plus_gx_blargg_ntsc_filter", Prefs.str("ntsc", "disabled"))
        Native.setOption("genesis_plus_gx_overscan", Prefs.str("overscan", "disabled"))
        Native.setOption("genesis_plus_gx_sound_output", Prefs.str("sound_output", "stereo"))
        Native.setOption("genesis_plus_gx_audio_filter", Prefs.str("audio_filter", "disabled"))
        Native.setOption("genesis_plus_gx_lowpass_range", Prefs.int("lowpass", 60).toString())
        Native.setOption("genesis_plus_gx_ym2612", Prefs.str("ym2612", "mame (ym2612)"))
        Native.setOption("genesis_plus_gx_fm_preamp", Prefs.int("fm_preamp", 100).toString())
        Native.setOption("genesis_plus_gx_psg_preamp", Prefs.int("psg_preamp", 150).toString())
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
            if (Prefs.bool("autosave", true) && !rwMode) writeState(autoFile())
        }
    }

    private fun initAudio(rate: Int) {
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val size = maxOf(min * 2, rate)  // 250 ms (rate frames * 4 bytes / 4)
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
            .build()
        val t = track
        if (t == null || t.state != AudioTrack.STATE_INITIALIZED) {
            track = null
        } else {
            t.setVolume(1f)
            bufFrames = size / 4
            targetFrames = minOf(rate * 90 / 1000, bufFrames / 2)
        }
    }

    private fun head(t: AudioTrack): Long = t.playbackHeadPosition.toLong() and 0xFFFFFFFFL

    /** Esvazia o audio e enche com um pouco de silencio, para comecar com folga (sem estalos). */
    private fun primeAudio(t: AudioTrack) {
        try {
            t.pause()
            t.flush()
            headBase = head(t)
            written = 0
            val z = ShortArray(targetFrames * 2)
            t.write(z, 0, z.size)
            written += targetFrames
            t.play()
            audioOn = true
        } catch (e: IllegalStateException) {
            audioBroken = true
        }
    }

    /** Muda a velocidade do som (tom acompanha, como num turbo) para 0.5x a 2x. */
    private fun resample(src: ShortArray, nShorts: Int, speed: Float): Int {
        val inFrames = nShorts / 2
        if (inFrames < 2) return 0
        val outFrames = minOf((inFrames / speed).toInt(), resampled.size / 2)
        for (i in 0 until outFrames) {
            val pos = i * speed
            val i0 = minOf(pos.toInt(), inFrames - 1)
            val i1 = minOf(i0 + 1, inFrames - 1)
            val fr = pos - i0
            val l0 = src[2 * i0].toInt()
            val r0 = src[2 * i0 + 1].toInt()
            resampled[2 * i] = (l0 + (src[2 * i1] - l0) * fr).toInt().toShort()
            resampled[2 * i + 1] = (r0 + (src[2 * i1 + 1] - r0) * fr).toInt().toShort()
        }
        return outFrames * 2
    }

    /** Espera ate o instante t com precisao: dorme quase tudo e gira so no final. */
    private fun waitUntil(t: Long) {
        var rem = t - System.nanoTime()
        if (rem > 2_000_000L) {
            LockSupport.parkNanos(rem - 1_200_000L)
            rem = t - System.nanoTime()
        }
        while (rem > 0) {
            Thread.yield()
            rem = t - System.nanoTime()
        }
    }

    /** Texto de diagnostico do som (para o menu do jogo). */
    fun audioReport(): String {
        val t = track
        val st = when (t?.playState) {
            AudioTrack.PLAYSTATE_PLAYING -> "tocando"
            AudioTrack.PLAYSTATE_PAUSED -> "pausado"
            AudioTrack.PLAYSTATE_STOPPED -> "parado"
            else -> "sem saída de áudio"
        }
        return "Saída de áudio: $st\n" +
            "Taxa: $rate Hz\n" +
            "Amostras geradas pelo núcleo: $samplesRead\n" +
            "Última escrita no áudio: $lastWrite\n" +
            "Mudo: ${if (muted) "sim" else "não"}   Volume: ${(volume * 100).toInt()}%\n" +
            (if (audioBroken) "A saída de áudio falhou; o jogo roda sem som.\n" else "") +
            "\nSe o número de amostras não sobe, o núcleo não está gerando som. Se sobe e mesmo assim não toca, confira o volume de mídia do celular."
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
        rate = av[1].toInt()
        initAudio(rate)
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
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY)
        } catch (_: Throwable) { }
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
                        try { track?.pause(); track?.flush() } catch (_: IllegalStateException) { }
                        audioOn = false
                        wasPaused = true
                    }
                    sleepNs(15_000_000L)
                    next = System.nanoTime()
                    continue
                }
                if (wasPaused) {
                    Native.clearAudio()
                    wasPaused = false
                    next = System.nanoTime()
                }
                // ---- modo rebobinar: o jogo fica parado; so o cursor da linha do tempo anda ----
                if (rwMode) {
                    Native.clearAudio()
                    val req = rwSeekReq
                    if (req >= 0) {
                        rwSeekReq = -1
                        rwPos = Native.rewindSeek(req)
                        rwFrac = rwPos.toDouble()
                    }
                    val d = rwDir
                    if (d != 0) {
                        rwFrac += d * rwSpeed / Native.REW_INTERVAL.toDouble()
                        val idx = rwFrac.roundToInt().coerceIn(0, rwCount)
                        if (idx != rwPos) rwPos = Native.rewindSeek(idx)
                        if ((d < 0 && rwFrac <= 0.0) || (d > 0 && rwFrac >= rwCount.toDouble())) {
                            rwDir = 0
                            rwFrac = rwPos.toDouble()
                        }
                    }
                    next += (1_000_000_000.0 / fps).toLong()
                    val nowR = System.nanoTime()
                    if (next > nowR) waitUntil(next) else if (nowR - next > 100_000_000L) next = nowR
                    continue
                }

                val sp = speed
                val didRewind = false
                Native.runFrame()

                // ---- audio: so escreve; o ritmo e dado pelo relogio, ajustado pelo nivel do buffer ----
                val t = track
                val wantAudio = !didRewind && !muted && t != null && !audioBroken && sp >= 0.5f && sp <= 2.0f
                var buffered = -1L
                if (wantAudio && t != null) {
                    if (!audioOn) primeAudio(t)
                    if (audioOn && !audioBroken) {
                        val n = Native.readAudio(buf)
                        if (n > 0) {
                            samplesRead += n
                            var out = buf
                            var outN = n
                            if (abs(sp - 1f) > 0.01f) {
                                outN = resample(buf, n, sp)
                                out = resampled
                            }
                            val v = volume
                            if (v < 0.99f) for (i in 0 until outN) out[i] = (out[i] * v).toInt().toShort()
                            if (outN > 0) {
                                val w = t.write(out, 0, outN)
                                lastWrite = w
                                if (w > 0) { written += w / 2; badWrites = 0 }
                                else if (++badWrites > 30) audioBroken = true
                            }
                        }
                        buffered = (written - (head(t) - headBase)).coerceIn(0L, bufFrames.toLong())
                    }
                } else {
                    if (audioOn) {
                        try { t?.pause(); t?.flush() } catch (_: IllegalStateException) { }
                        audioOn = false
                    }
                    Native.clearAudio()
                }

                // ---- ritmo: relogio preciso; o nivel do buffer de audio acelera/freia ate 2% ----
                var frameNs = 1_000_000_000.0 / fps / (if (didRewind) 1.0 else sp.toDouble())
                if (buffered >= 0 && targetFrames > 0) {
                    val err = (buffered - targetFrames).toDouble() / targetFrames
                    frameNs *= 1.0 + (err * 0.03).coerceIn(-0.02, 0.02)
                }
                next += frameNs.toLong()
                val now = System.nanoTime()
                if (next > now) waitUntil(next) else if (now - next > 100_000_000L) next = now

                if (++frames % 600 == 0) saveSram()
                fpsCount++
                val tNow = System.nanoTime()
                if (tNow - fpsStart >= 1_000_000_000L) {
                    fpsReal = fpsCount * 1e9f / (tNow - fpsStart)
                    fpsCount = 0
                    fpsStart = tNow
                }
            }
        } finally {
            try {
                saveSram()
                if (Prefs.bool("autosave", true) && !rwMode) writeState(autoFile())
            } catch (_: Throwable) { }
            try { Native.shutdown() } catch (_: Throwable) { }
            track?.release()
        }
    }
}
