package com.gustavo.sonic3port

import android.content.ContentValues
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class GameActivity : AppCompatActivity() {

    private lateinit var rom: RomEntry
    private lateinit var emu: EmuThread
    private lateinit var gl: GLView
    private lateinit var overlay: TouchOverlay
    private lateinit var editBar: LinearLayout
    private var inited = false

    private var touchMask = 0
    private val padKeys = IntArray(2)
    private val padAxes = IntArray(2)
    private val padDevices = ArrayList<Int>()

    private var baseSpeed = Prefs.str("base_speed", "1").toFloatOrNull() ?: 1f
    private var ffTouch = false
    private var ffPad = false
    private var macroMask = 0
    private var rewTrigDown = false

    // linha do tempo (rebobinar)
    private var rewindOpen = false
    private var rwTracking = false
    private var rwSpeedIdx = 1
    private val rwSpeeds = floatArrayOf(0.25f, 0.5f, 1f, 2f)
    private lateinit var rwPanel: LinearLayout
    private lateinit var rwSeek: SeekBar
    private lateinit var rwLabel: TextView
    private lateinit var rwBtnBack: TextView
    private lateinit var rwBtnPause: TextView
    private lateinit var rwBtnFwd: TextView
    private lateinit var rwBtnSpeed: TextView
    private val rwTick = object : Runnable {
        override fun run() {
            if (!rewindOpen) return
            updateRewindUi()
            handler.postDelayed(this, 80)
        }
    }

    private var openDialogs = 0
    private var editing = false
    private var returnToMenu = false
    private var cheats = mutableListOf<Cheat>()
    private lateinit var fpsView: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val fpsTick = object : Runnable {
        override fun run() {
            if (Prefs.bool("show_fps", false)) {
                fpsView.visibility = View.VISIBLE
                fpsView.text = "${emu.fpsReal.toInt()} FPS"
                handler.postDelayed(this, 500)
            } else {
                fpsView.visibility = View.GONE
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra("rom_id")
        val r = if (id != null) RomLibrary.find(this, id) else null
        if (r == null) {
            finish()
            return
        }
        rom = r
        applyOrientation()
        goImmersive()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        PadMapping.load()

        gl = GLView(this)
        overlay = TouchOverlay(this)
        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)
        root.addView(gl, FrameLayout.LayoutParams(-1, -1))
        root.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        editBar = buildEditBar()
        editBar.visibility = View.GONE
        root.addView(editBar, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(16) })
        rwPanel = buildRewindPanel()
        rwPanel.visibility = View.GONE
        val panelW = minOf(resources.displayMetrics.widthPixels - dp(24), dp(560))
        root.addView(rwPanel, FrameLayout.LayoutParams(panelW, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(14) })
        fpsView = TextView(this)
        fpsView.setTextColor(0xFFFFC400.toInt())
        fpsView.textSize = 13f
        fpsView.background = UiKit.rounded(this, 0xAA0A1330.toInt(), 10f, UiKit.STROKE, 1f)
        fpsView.setPadding(dp(6), dp(2), dp(6), dp(2))
        fpsView.visibility = View.GONE
        root.addView(fpsView, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply {
            leftMargin = dp(8)
            topMargin = dp(8)
        })
        setContentView(root)

        // tocar na tela mostra os botoes de novo (quando escondidos pelo controle fisico)
        gl.setOnTouchListener { _, ev ->
            if (ev.action == MotionEvent.ACTION_DOWN && overlay.visibility != View.VISIBLE) overlay.visibility = View.VISIBLE
            false
        }

        overlay.onMask = { m -> touchMask = m; pushInput() }
        overlay.onMenu = { showMenu() }
        overlay.onFast = { on -> ffTouch = on; updateSpeed() }
        overlay.onRewind = { on -> if (on) openRewind() }
        overlay.onSuper = { superMove() }
        overlay.onQuickSave = { quickSave() }
        overlay.onQuickLoad = { quickLoad() }

        cheats = CheatsStore.load(rom.id)
        emu = EmuThread(this, rom, intent.getBooleanExtra("resume", false)) { msg ->
            runOnUiThread { fatal(msg) }
        }
        inited = true
        emu.start()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (rewindOpen) finishRewind() else if (editing) finishEdit(false) else showMenu()
            }
        })
    }

    // ---------- ciclo de vida ----------

    override fun onResume() {
        super.onResume()
        if (!inited) return
        goImmersive()
        gl.onResume()
        applySettings()
        handler.removeCallbacks(fpsTick)
        handler.post(fpsTick)
        if (returnToMenu) {
            returnToMenu = false
            showMenu()
        } else if (openDialogs == 0 && !editing) {
            emu.paused = false
        }
    }

    override fun onPause() {
        super.onPause()
        if (!inited) return
        emu.paused = true
        emu.flushSaves()
        handler.removeCallbacks(fpsTick)
        touchMask = 0
        padKeys.fill(0)
        padAxes.fill(0)
        ffTouch = false; ffPad = false
        macroMask = 0
        overlay.releaseAll()
        pushInput()
        gl.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (inited) {
            emu.requestQuit()
            try { emu.join(3000) } catch (_: InterruptedException) { }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) goImmersive()
    }

    private fun applyOrientation() {
        requestedOrientation = when (Prefs.str("orientation", "auto")) {
            "land" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            "port" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        }
    }

    private fun goImmersive() {
        run {
            val lp0 = window.attributes
            lp0.preferredRefreshRate = if (Prefs.bool("lock60", true)) 60f else 0f
            window.attributes = lp0
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val c = WindowInsetsControllerCompat(window, window.decorView)
        c.hide(WindowInsetsCompat.Type.systemBars())
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (Build.VERSION.SDK_INT >= 28) {
            val lp = window.attributes
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = lp
        }
    }

    private fun applySettings() {
        applyOrientation()
        gl.renderer.loadFromPrefs()
        if (!Prefs.bool("hide_with_pad", false)) overlay.visibility = View.VISIBLE
        emu.volume = Prefs.int("volume", 100) / 100f
        emu.muted = Prefs.bool("mute", false)
        overlay.reloadPrefs()
        emu.post { emu.applyOptions() }
        updateSpeed()
    }

    private fun ffSpeed(): Float = Prefs.str("ff_speed", "3").toFloatOrNull() ?: 3f

    private fun updateSpeed() {
        emu.speed = if (ffTouch || ffPad) ffSpeed() else baseSpeed
    }

    private fun fatal(msg: String) {
        AlertDialog.Builder(this)
            .setTitle("Não deu para iniciar")
            .setMessage(msg)
            .setCancelable(false)
            .setPositiveButton("OK") { _, _ -> finish() }
            .show()
    }

    // ---------- entrada ----------

    private fun pushInput() {
        Native.setInput(0, toLibretro(touchMask or macroMask or padKeys[0] or padAxes[0]))
        Native.setInput(1, toLibretro(padKeys[1] or padAxes[1]))
    }

    private fun hideOverlayForPad() {
        if (Prefs.bool("hide_with_pad", false) && overlay.visibility == View.VISIBLE && !editing) {
            overlay.releaseAll()
            overlay.visibility = View.GONE
        }
    }

    private fun playerFor(deviceId: Int): Int {
        var i = padDevices.indexOf(deviceId)
        if (i < 0) {
            padDevices.add(deviceId)
            i = padDevices.size - 1
        }
        return if (i >= 1) 1 else 0
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (!inited) return super.dispatchKeyEvent(e)
        val code = e.keyCode
        if (code == KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(e)
        val down = e.action == KeyEvent.ACTION_DOWN
        if (rewindOpen) {
            when (code) {
                KeyEvent.KEYCODE_DPAD_LEFT -> { setRwDir(if (down) -1 else 0); return true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { setRwDir(if (down) 1 else 0); return true }
                KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_X,
                KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_BUTTON_L2 -> {
                    if (down && e.repeatCount == 0) finishRewind()
                    return true
                }
            }
        }
        when (code) {
            KeyEvent.KEYCODE_BUTTON_MODE -> {
                if (down && e.repeatCount == 0) showMenu()
                return true
            }
            KeyEvent.KEYCODE_BUTTON_L2 -> {
                if (down && e.repeatCount == 0) openRewind()
                return true
            }
            KeyEvent.KEYCODE_BUTTON_R2 -> {
                ffPad = down
                updateSpeed()
                return true
            }
        }
        val btn = PadMapping.map[code] ?: return super.dispatchKeyEvent(e)
        if ((e.source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD) hideOverlayForPad()
        if (e.repeatCount > 0) return true
        val p = playerFor(e.deviceId)
        if (down) padKeys[p] = padKeys[p] or btn
        else if (e.action == KeyEvent.ACTION_UP) padKeys[p] = padKeys[p] and btn.inv()
        pushInput()
        return true
    }

    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean {
        if (inited && (e.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK && e.action == MotionEvent.ACTION_MOVE) {
            val p = playerFor(e.deviceId)
            val hx = e.getAxisValue(MotionEvent.AXIS_HAT_X)
            val hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y)
            val sx = e.getAxisValue(MotionEvent.AXIS_X)
            val sy = e.getAxisValue(MotionEvent.AXIS_Y)
            var m = 0
            if (hx < -0.5f || sx < -0.5f) m = m or Btn.LEFT
            if (hx > 0.5f || sx > 0.5f) m = m or Btn.RIGHT
            if (hy < -0.5f || sy < -0.5f) m = m or Btn.UP
            if (hy > 0.5f || sy > 0.5f) m = m or Btn.DOWN
            padAxes[p] = m
            if (p == 0) {
                val lt = maxOf(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE))
                val rt = maxOf(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS))
                if (lt > 0.5f && !rewindOpen && !rewTrigDown) { rewTrigDown = true; openRewind() }
                if (lt <= 0.5f) rewTrigDown = false
                val ffNew = rt > 0.5f
                if (ffNew != ffPad) {
                    ffPad = ffNew
                    updateSpeed()
                }
            }
            pushInput()
            return true
        }
        return super.dispatchGenericMotionEvent(e)
    }

    // ---------- dialogos ----------

    private fun track(d: AlertDialog): AlertDialog {
        openDialogs++
        emu.paused = true
        d.setOnDismissListener {
            openDialogs--
            if (openDialogs <= 0) {
                openDialogs = 0
                if (!editing && !returnToMenu) emu.paused = false
            }
        }
        return d
    }

    private fun showList(title: String, items: Array<String>, onPick: (Int) -> Unit) {
        track(UiKit.listDialog(this, title, items, onPick)).show()
    }

    private fun speedLabel(): String = if (baseSpeed == 1f) "1x" else "${(baseSpeed * 100).toInt() / 100f}x"

    private class Tile(val icon: String, val label: String, val danger: Boolean = false, val action: () -> Unit)

    private fun tileView(t: Tile, onClick: () -> Unit): View {
        val v = LinearLayout(this)
        v.orientation = LinearLayout.VERTICAL
        v.gravity = Gravity.CENTER
        v.setPadding(dp(6), dp(10), dp(6), dp(10))
        val bg = if (t.danger) UiKit.rounded(this, 0xFF4A1B2A.toInt(), 16f, 0xFF8A2E48.toInt(), 1f)
        else UiKit.rounded(this, UiKit.TILE, 16f, UiKit.STROKE, 1f)
        v.background = UiKit.ripple(bg)
        val ic = TextView(this)
        ic.text = t.icon
        ic.textSize = 26f
        ic.gravity = Gravity.CENTER
        val tx = TextView(this)
        tx.text = t.label
        tx.textSize = 12.5f
        tx.setTextColor(Color.WHITE)
        tx.gravity = Gravity.CENTER
        tx.maxLines = 2
        tx.setPadding(0, dp(4), 0, 0)
        v.addView(ic)
        v.addView(tx)
        v.isClickable = true
        v.setOnClickListener { onClick() }
        return v
    }

    private fun showMenu() {
        if (openDialogs > 0 || editing || rewindOpen) return
        val tiles = listOf(
            Tile("▶", "Continuar") { },
            Tile("💾", "Salvar estado") { showSlots(true) },
            Tile("📂", "Carregar estado") { showSlots(false) },
            Tile("⚡", "Salvar / carregar rápido") {
                showList("Rápido", arrayOf("Salvar rápido", "Carregar rápido")) { i -> if (i == 0) quickSave() else quickLoad() }
            },
            Tile("⏩", "Velocidade (${speedLabel()})") { showSpeedPicker() },
            Tile("🎨", "Predefinições de imagem") { ScreenPresets.showPicker(this) { applySettings() } },
            Tile("🖥", "Filtro de imagem") { showPref("Filtro de imagem", "filter", R.array.filter_names, R.array.filter_values) },
            Tile("📐", "Proporção da tela") { showPref("Proporção da tela", "aspect", R.array.aspect_names, R.array.aspect_values) },
            Tile("🎮", "Editar controles") { startEdit() },
            Tile("🕹", "Trapaças") { showCheats() },
            Tile("📷", "Captura de tela") { takeScreenshot() },
            Tile("🔄", "Reiniciar") {
                emu.post { Native.reset() }
                toast("Jogo reiniciado")
            },
            Tile("🔊", "Informações de som") { showAudioInfo() },
            Tile("⚙", "Configurações") {
                returnToMenu = true
                startActivity(Intent(this, SettingsActivity::class.java))
            },
            Tile("⏏", "Sair do jogo", true) { finish() }
        )
        val cols = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) 3 else 2
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(14), dp(14), dp(14), dp(8))
        val title = TextView(this)
        title.text = rom.title
        title.textSize = 17f
        title.typeface = Typeface.DEFAULT_BOLD
        title.setTextColor(UiKit.GOLD)
        title.maxLines = 2
        box.addView(title)
        val sub = TextView(this)
        sub.text = "Jogo pausado"
        sub.textSize = 12f
        sub.setTextColor(UiKit.MUTED)
        sub.setPadding(0, dp(2), 0, dp(10))
        box.addView(sub)
        lateinit var dlg: AlertDialog
        var i = 0
        while (i < tiles.size) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            for (c in 0 until cols) {
                val t = tiles.getOrNull(i + c)
                val v: View = if (t != null) tileView(t) {
                    t.action()
                    dlg.dismiss()
                } else View(this)
                val lp = LinearLayout.LayoutParams(0, dp(92), 1f)
                lp.setMargins(dp(4), dp(4), dp(4), dp(4))
                row.addView(v, lp)
            }
            box.addView(row)
            i += cols
        }
        val sv = ScrollView(this)
        sv.addView(box)
        dlg = AlertDialog.Builder(this).setView(sv).create()
        track(dlg).show()
    }

    // ---------- SUPER: aperta o pulo duas vezes, como o jogo pede para virar Super ----------

    private fun superMove() {
        if (rewindOpen || editing) return
        // pulo, solta, pulo de novo no ar (transforma se tiver as 7 esmeraldas e 50 aneis)
        val steps = listOf(0L to Btn.B, 110L to 0, 200L to Btn.B, 330L to 0)
        for ((t, m) in steps) {
            handler.postDelayed({
                macroMask = m
                pushInput()
            }, t)
        }
    }

    // ---------- Rebobinar: linha do tempo ----------

    private fun styleRwBtn(t: TextView, active: Boolean) {
        if (active) {
            t.setTextColor(UiKit.NAVY)
            t.background = UiKit.ripple(UiKit.goldGradient(this, 22f))
        } else {
            t.setTextColor(Color.WHITE)
            t.background = UiKit.ripple(UiKit.rounded(this, UiKit.TILE, 22f, UiKit.STROKE, 1f))
        }
    }

    private fun refreshRwButtons() {
        val d = emu.rwDir
        styleRwBtn(rwBtnBack, d < 0)
        styleRwBtn(rwBtnPause, d == 0)
        styleRwBtn(rwBtnFwd, d > 0)
        styleRwBtn(rwBtnSpeed, false)
        rwBtnSpeed.text = "${rwSpeeds[rwSpeedIdx]}x".replace(".0x", "x")
    }

    private fun setRwDir(d: Int) {
        emu.rwDir = d
        refreshRwButtons()
    }

    private fun rwStep(delta: Int) {
        emu.rwDir = 0
        emu.rwSeekReq = (emu.rwPos + delta).coerceIn(0, emu.rwCount)
        refreshRwButtons()
    }

    private fun buildRewindPanel(): LinearLayout {
        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        panel.background = UiKit.rounded(this, 0xF2101C45.toInt(), 24f, UiKit.STROKE, 1f)
        panel.setPadding(dp(16), dp(12), dp(16), dp(14))

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        val title = TextView(this)
        title.text = "⏪  REBOBINAR"
        title.textSize = 14f
        title.typeface = Typeface.DEFAULT_BOLD
        title.setTextColor(UiKit.GOLD)
        top.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        rwLabel = TextView(this)
        rwLabel.textSize = 14f
        rwLabel.setTextColor(Color.WHITE)
        top.addView(rwLabel, LinearLayout.LayoutParams(-2, -2))
        panel.addView(top, LinearLayout.LayoutParams(-1, -2))

        rwSeek = SeekBar(this)
        rwSeek.max = 1
        rwSeek.progressTintList = ColorStateList.valueOf(UiKit.GOLD)
        rwSeek.thumbTintList = ColorStateList.valueOf(UiKit.GOLD)
        rwSeek.progressBackgroundTintList = ColorStateList.valueOf(0x55FFFFFF)
        rwSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    emu.rwDir = 0
                    emu.rwSeekReq = progress
                    refreshRwButtons()
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) { rwTracking = true }
            override fun onStopTrackingTouch(sb: SeekBar?) { rwTracking = false }
        })
        val slp = LinearLayout.LayoutParams(-1, -2)
        slp.topMargin = dp(6)
        panel.addView(rwSeek, slp)

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER
        fun btn(label: String, onClick: () -> Unit): TextView {
            val t = UiKit.pill(this, label, false)
            t.textSize = 18f
            t.setPadding(dp(6), dp(10), dp(6), dp(10))
            t.setOnClickListener { onClick() }
            val lp = LinearLayout.LayoutParams(0, -2, 1f)
            lp.setMargins(dp(3), 0, dp(3), 0)
            row.addView(t, lp)
            return t
        }
        btn("⏮") { rwStep(-1) }
        rwBtnBack = btn("◀") { setRwDir(-1) }
        rwBtnPause = btn("⏸") { setRwDir(0) }
        rwBtnFwd = btn("▶") { setRwDir(1) }
        btn("⏭") { rwStep(1) }
        rwBtnSpeed = btn("0.5x") {
            rwSpeedIdx = (rwSpeedIdx + 1) % rwSpeeds.size
            emu.rwSpeed = rwSpeeds[rwSpeedIdx]
            refreshRwButtons()
        }
        rwBtnSpeed.textSize = 14f
        val rlp = LinearLayout.LayoutParams(-1, -2)
        rlp.topMargin = dp(8)
        panel.addView(row, rlp)

        val stop = UiKit.pill(this, "■   PARAR E JOGAR DAQUI", true)
        stop.textSize = 16f
        stop.setOnClickListener { finishRewind() }
        val plp = LinearLayout.LayoutParams(-1, -2)
        plp.topMargin = dp(10)
        panel.addView(stop, plp)
        return panel
    }

    private fun updateRewindUi() {
        val n = emu.rwCount
        val p = emu.rwPos
        if (rwSeek.max != n) rwSeek.max = maxOf(1, n)
        if (!rwTracking) rwSeek.progress = p
        val fps = maxOf(1.0, emu.nominalFps())
        val back = (n - p) * Native.REW_INTERVAL / fps
        val total = n * Native.REW_INTERVAL / fps
        rwLabel.text = if (p >= n) "agora  •  até ${"%.0f".format(total)} s para trás"
        else "${"%.1f".format(back)} s atrás  •  de ${"%.0f".format(total)} s"
        val d = emu.rwDir
        val shown = when {
            rwBtnBack.currentTextColor == UiKit.NAVY -> -1
            rwBtnFwd.currentTextColor == UiKit.NAVY -> 1
            else -> 0
        }
        if (d != shown) refreshRwButtons()
    }

    private fun openRewind() {
        if (rewindOpen || openDialogs > 0 || editing) return
        emu.enterRewind { ok ->
            runOnUiThread {
                if (!ok) {
                    toast("Ainda não há o que rebobinar. Jogue um pouco primeiro (ou ligue o Rebobinar nas configurações).")
                    return@runOnUiThread
                }
                rewindOpen = true
                touchMask = 0
                macroMask = 0
                pushInput()
                overlay.releaseAll()
                overlay.visibility = View.GONE
                emu.rwSpeed = rwSpeeds[rwSpeedIdx]
                rwPanel.visibility = View.VISIBLE
                refreshRwButtons()
                handler.removeCallbacks(rwTick)
                handler.post(rwTick)
            }
        }
    }

    private fun finishRewind() {
        if (!rewindOpen) return
        rewindOpen = false
        emu.exitRewind()
        rwPanel.visibility = View.GONE
        overlay.visibility = View.VISIBLE
        handler.removeCallbacks(rwTick)
    }

    private fun quickSave() {
        emu.saveTo(emu.stateFile(0)) { ok -> runOnUiThread { toast(if (ok) "Salvo (rápido)" else "Falha ao salvar") } }
    }

    private fun quickLoad() {
        val f = emu.stateFile(0)
        if (!f.exists()) {
            toast("Ainda não há save rápido")
            return
        }
        emu.loadFrom(f) { ok -> runOnUiThread { toast(if (ok) "Carregado (rápido)" else "Falha ao carregar") } }
    }

    private fun showAudioInfo() {
        track(
            AlertDialog.Builder(this)
                .setTitle("Informações de som")
                .setMessage(emu.audioReport())
                .setPositiveButton("OK", null)
                .create()
        ).show()
    }

    private fun showSpeedPicker() {
        val labels = arrayOf("0.5x (câmera lenta)", "0.75x", "1x (normal, 60 FPS)", "1.25x (75 FPS)", "1.5x (90 FPS)", "1.67x (100 FPS)", "2x (120 FPS)", "3x", "4x")
        val values = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.667f, 2f, 3f, 4f)
        showList("Velocidade do jogo", labels) { i ->
            baseSpeed = values[i]
            Prefs.put("base_speed", values[i].toString())
            updateSpeed()
        }
    }

    private fun showPref(title: String, key: String, namesRes: Int, valuesRes: Int) {
        val names = resources.getStringArray(namesRes)
        val values = resources.getStringArray(valuesRes)
        showList(title, names) { i ->
            Prefs.put(key, values[i])
            applySettings()
        }
    }

    private fun slotFile(p: Int): File = if (p < 8) emu.stateFile(p + 1) else if (p == 8) emu.stateFile(0) else emu.autoFile()

    private fun showSlots(save: Boolean) {
        val fmt = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
        val count = if (save) 8 else 10
        val adapter = object : BaseAdapter() {
            override fun getCount() = count
            override fun getItem(position: Int): Any = position
            override fun getItemId(position: Int): Long = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val ctx = this@GameActivity
                val outer = FrameLayout(ctx)
                outer.setPadding(dp(12), dp(5), dp(12), dp(5))
                val card = LinearLayout(ctx)
                card.orientation = LinearLayout.HORIZONTAL
                card.gravity = Gravity.CENTER_VERTICAL
                card.setPadding(dp(10), dp(10), dp(14), dp(10))
                card.background = UiKit.rounded(ctx, UiKit.TILE, 16f, UiKit.STROKE, 1f)
                val f = slotFile(position)
                val img = ImageView(ctx)
                img.layoutParams = LinearLayout.LayoutParams(dp(96), dp(72))
                img.scaleType = ImageView.ScaleType.CENTER_CROP
                img.background = UiKit.rounded(ctx, Color.BLACK, 10f)
                img.clipToOutline = true
                val png = File(f.path + ".png")
                if (png.exists()) BitmapFactory.decodeFile(png.path)?.let { img.setImageBitmap(it) }
                val box = LinearLayout(ctx)
                box.orientation = LinearLayout.VERTICAL
                box.setPadding(dp(14), 0, 0, 0)
                val name = TextView(ctx)
                name.text = if (position < 8) "Slot ${position + 1}" else if (position == 8) "Rápido" else "Automático (ao sair)"
                name.textSize = 16f
                name.typeface = Typeface.DEFAULT_BOLD
                name.setTextColor(Color.WHITE)
                val date = TextView(ctx)
                date.text = if (f.exists()) fmt.format(Date(f.lastModified())) else "vazio"
                date.textSize = 13f
                date.setTextColor(if (f.exists()) UiKit.GOLD else UiKit.MUTED)
                box.addView(name)
                box.addView(date)
                card.addView(img)
                card.addView(box)
                outer.addView(card, FrameLayout.LayoutParams(-1, -2))
                return outer
            }
        }
        track(
            AlertDialog.Builder(this)
                .setTitle(if (save) "Salvar estado" else "Carregar estado")
                .setAdapter(adapter) { _, which ->
                    val f = slotFile(which)
                    if (save) {
                        emu.saveTo(f) { ok -> runOnUiThread { toast(if (ok) "Estado salvo" else "Falha ao salvar") } }
                    } else if (!f.exists()) {
                        toast("Esse slot está vazio")
                    } else {
                        emu.loadFrom(f) { ok -> runOnUiThread { toast(if (ok) "Estado carregado" else "Falha ao carregar") } }
                    }
                }
                .create()
        ).show()
    }

    // ---------- trapacas ----------

    private fun applyCheats() {
        val snap = cheats.map { it.copy() }
        emu.post { CheatsStore.apply(snap) }
    }

    private fun showCheats() {
        val b = AlertDialog.Builder(this).setTitle("Trapaças")
        if (cheats.isEmpty()) {
            b.setMessage("Nenhum código ainda. Toque em Adicionar e digite um código Game Genie (XXXX-XXXX) ou Action Replay (XXXXXX:XXXX).")
        } else {
            val names = cheats.map { "${it.name}  (${it.code})" }.toTypedArray()
            val checked = cheats.map { it.enabled }.toBooleanArray()
            b.setMultiChoiceItems(names, checked) { _, i, c -> cheats[i].enabled = c }
        }
        b.setPositiveButton("Aplicar") { _, _ ->
            CheatsStore.save(rom.id, cheats)
            applyCheats()
        }
        b.setNeutralButton("Adicionar") { _, _ ->
            CheatsStore.save(rom.id, cheats)
            addCheat()
        }
        if (cheats.isNotEmpty()) b.setNegativeButton("Remover") { _, _ -> removeCheat() }
        track(b.create()).show()
    }

    private fun addCheat() {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), 0)
        val name = EditText(this)
        name.hint = "Nome (ex.: Vidas infinitas)"
        val code = EditText(this)
        code.hint = "Código (Game Genie ou Action Replay)"
        box.addView(name)
        box.addView(code)
        track(
            AlertDialog.Builder(this)
                .setTitle("Novo código")
                .setView(box)
                .setPositiveButton("Salvar") { _, _ ->
                    val c = code.text.toString().trim()
                    if (c.isNotEmpty()) {
                        val n = name.text.toString().trim().ifEmpty { "Código ${cheats.size + 1}" }
                        cheats.add(Cheat(n.replace("|", " "), c, true))
                        CheatsStore.save(rom.id, cheats)
                        applyCheats()
                        toast("Código ativado")
                    }
                }
                .setNegativeButton("Cancelar", null)
                .create()
        ).show()
    }

    private fun removeCheat() {
        val names = cheats.map { it.name }.toTypedArray()
        showList("Remover qual código?", names) { i ->
            cheats.removeAt(i)
            CheatsStore.save(rom.id, cheats)
            applyCheats()
        }
    }

    // ---------- captura de tela ----------

    private fun takeScreenshot() {
        emu.post {
            val bmp = emu.captureBitmap()
            runOnUiThread { if (bmp == null) toast("Sem imagem para capturar") else saveShot(bmp) }
        }
    }

    private fun saveShot(bmp: Bitmap) {
        try {
            val big = Bitmap.createScaledBitmap(bmp, bmp.width * 3, bmp.height * 3, false)
            val name = "Sonic3_${System.currentTimeMillis()}.png"
            if (Build.VERSION.SDK_INT >= 29) {
                val cv = ContentValues()
                cv.put(MediaStore.Images.Media.DISPLAY_NAME, name)
                cv.put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                cv.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Sonic3Port")
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)
                if (uri != null) contentResolver.openOutputStream(uri)?.use { big.compress(Bitmap.CompressFormat.PNG, 100, it) }
                toast("Captura salva em Imagens/Sonic3Port")
            } else {
                val dir = getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: filesDir
                File(dir, name).outputStream().use { big.compress(Bitmap.CompressFormat.PNG, 100, it) }
                toast("Captura salva em ${dir.path}")
            }
        } catch (e: Exception) {
            toast("Não consegui salvar a captura")
        }
    }

    // ---------- editar controles ----------

    private fun buildEditBar(): LinearLayout {
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.background = UiKit.rounded(this, 0xEE0F1A40.toInt(), 30f, UiKit.STROKE, 1f)
        bar.setPadding(dp(10), dp(8), dp(10), dp(8))
        fun btn(label: String, primary: Boolean, onClick: () -> Unit) {
            val t = UiKit.pill(this, label, primary)
            t.setOnClickListener { onClick() }
            val lp = LinearLayout.LayoutParams(-2, -2)
            lp.setMargins(dp(4), 0, dp(4), 0)
            bar.addView(t, lp)
        }
        btn("−", false) { overlay.resizeSelected(-0.1f) }
        btn("+", false) { overlay.resizeSelected(0.1f) }
        btn("Restaurar", false) { overlay.resetLayout() }
        btn("Concluído", true) { finishEdit(true) }
        return bar
    }

    private fun startEdit() {
        editing = true
        emu.paused = true
        overlay.reloadPrefs()
        overlay.editMode = true
        editBar.visibility = View.VISIBLE
    }

    private fun finishEdit(save: Boolean) {
        if (save) overlay.saveLayout() else overlay.reloadLayout()
        overlay.editMode = false
        editBar.visibility = View.GONE
        editing = false
        if (openDialogs == 0) emu.paused = false
    }
}
