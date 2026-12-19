package com.gustavo.sonic3port

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import kotlin.concurrent.thread
import kotlin.math.min

/** Fundo decorativo: brilhos e aneis dourados. */
class HeroDecor(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(w * 0.85f, h * 0.10f, w * 0.95f, intArrayOf(0x552F6BFF, 0x002F6BFF), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w * 0.05f, h * 0.98f, w * 0.85f, intArrayOf(0x33FFC400, 0x00FFC400), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = context.dp(2).toFloat()
        p.color = 0x28FFC400
        c.drawCircle(w * 0.85f, h * 0.10f, w * 0.30f, p)
        c.drawCircle(w * 0.85f, h * 0.10f, w * 0.46f, p)
        p.color = 0x182F6BFF
        c.drawCircle(w * 0.05f, h * 0.98f, w * 0.40f, p)
    }
}

/** Marca do app: anel dourado com setas para cima (mesmo desenho do icone). */
class LogoView(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = android.graphics.Path()

    override fun onDraw(c: Canvas) {
        val s = min(width, height).toFloat()
        val cx = width / 2f
        val cy = height / 2f
        p.style = Paint.Style.FILL
        p.shader = null
        p.color = 0xFF13204A.toInt()
        c.drawCircle(cx, cy, s * 0.5f, p)
        p.color = 0xFFFFC400.toInt()
        c.drawCircle(cx, cy, s * 0.42f, p)
        p.color = 0xFFFF9A00.toInt()
        c.drawCircle(cx, cy, s * 0.34f, p)
        p.color = 0xFFFFC400.toInt()
        c.drawCircle(cx, cy - s * 0.04f, s * 0.29f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = s * 0.07f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        p.color = 0xFF1B2352.toInt()
        for (off in floatArrayOf(0.05f, 0.22f)) {
            path.reset()
            path.moveTo(cx - s * 0.17f, cy + s * off)
            path.lineTo(cx, cy + s * (off - 0.17f))
            path.lineTo(cx + s * 0.17f, cy + s * off)
            c.drawPath(path, p)
        }
    }
}

class MainActivity : AppCompatActivity() {

    private lateinit var cardTitle: TextView
    private lateinit var cardInfo: TextView
    private lateinit var playBtn: TextView
    private lateinit var hint: TextView
    private lateinit var continueBtn: TextView
    private var current: RomEntry? = null

    private val pickRom = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            toast("Importando...")
            thread {
                val r = RomLibrary.import(this, uri)
                runOnUiThread {
                    val e = r.entry
                    val err = r.error
                    if (e != null) {
                        Prefs.put("current_rom", e.id)
                        RomLibrary.keepOnly(this, e.id)
                        toast("ROM pronta!")
                    } else if (err != null) {
                        AlertDialog.Builder(this).setTitle("Aviso").setMessage(err).setPositiveButton("OK", null).show()
                    }
                    refresh()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false, spacing: Float = 0f): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        t.setTextColor(color)
        if (bold) t.typeface = Typeface.DEFAULT_BOLD
        t.letterSpacing = spacing
        return t
    }

    private fun buildUi() {
        val root = FrameLayout(this)
        root.addView(HeroDecor(this), FrameLayout.LayoutParams(-1, -1))

        val scroll = ScrollView(this)
        scroll.isFillViewport = true
        scroll.isVerticalScrollBarEnabled = false
        root.addView(scroll, FrameLayout.LayoutParams(-1, -1))

        val colW = min(resources.displayMetrics.widthPixels - dp(44), dp(480))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(0, dp(48), 0, dp(28))
        scroll.addView(col, FrameLayout.LayoutParams(colW, -1, Gravity.CENTER_HORIZONTAL))

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(LogoView(this), LinearLayout.LayoutParams(dp(64), dp(64)))
        val headText = LinearLayout(this)
        headText.orientation = LinearLayout.VERTICAL
        headText.setPadding(dp(16), 0, 0, 0)
        headText.addView(label("MEGA DRIVE  •  GENESIS", 11f, UiKit.MUTED, true, 0.2f))
        val title = label("SONIC 3 PORT", 30f, UiKit.GOLD, true, 0.04f)
        title.setPadding(0, dp(2), 0, 0)
        headText.addView(title)
        head.addView(headText, LinearLayout.LayoutParams(-2, -2))
        col.addView(head, LinearLayout.LayoutParams(-1, -2))

        col.addView(View(this), LinearLayout.LayoutParams(-1, 0, 1f))

        // cartao da ROM
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(20), dp(18), dp(20), dp(18))
        card.background = UiKit.rounded(this, 0xCC13204A.toInt(), 22f, UiKit.STROKE, 1f)
        card.addView(label("SUA ROM", 11f, UiKit.GOLD, true, 0.15f))
        cardTitle = label("", 19f, Color.WHITE, true)
        cardTitle.maxLines = 3
        cardTitle.setPadding(0, dp(6), 0, 0)
        card.addView(cardTitle)
        cardInfo = label("", 12f, UiKit.MUTED)
        cardInfo.setPadding(0, dp(8), 0, 0)
        card.addView(cardInfo)
        col.addView(card, LinearLayout.LayoutParams(-1, -2))

        // botao principal: Escolher ROM -> Jogar (segurar = trocar ROM)
        playBtn = TextView(this)
        playBtn.gravity = Gravity.CENTER
        playBtn.textSize = 20f
        playBtn.typeface = Typeface.DEFAULT_BOLD
        playBtn.letterSpacing = 0.1f
        playBtn.setTextColor(UiKit.NAVY)
        playBtn.setPadding(0, dp(20), 0, dp(20))
        playBtn.background = UiKit.ripple(UiKit.goldGradient(this, 32f))
        playBtn.elevation = dp(10).toFloat()
        playBtn.isClickable = true
        playBtn.setOnClickListener {
            val r = current
            if (r == null) pickRom.launch(arrayOf("*/*")) else startGame(r, false)
        }
        playBtn.setOnLongClickListener {
            val r = current
            if (r == null) false else { showRomOptions(r); true }
        }
        playBtn.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
            }
            false
        }
        val plp = LinearLayout.LayoutParams(-1, -2)
        plp.topMargin = dp(22)
        col.addView(playBtn, plp)

        hint = label("Segure o botão para trocar a ROM", 12f, UiKit.MUTED)
        hint.gravity = Gravity.CENTER
        hint.setPadding(0, dp(10), 0, 0)
        col.addView(hint, LinearLayout.LayoutParams(-1, -2))

        continueBtn = UiKit.pill(this, "Continuar de onde parei", false)
        continueBtn.setOnClickListener { current?.let { startGame(it, true) } }
        val clp = LinearLayout.LayoutParams(-1, -2)
        clp.topMargin = dp(16)
        col.addView(continueBtn, clp)

        col.addView(View(this), LinearLayout.LayoutParams(-1, 0, 1f))

        val settings = UiKit.pill(this, "⚙   Configurações", false)
        settings.setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        val slp = LinearLayout.LayoutParams(-1, -2)
        slp.topMargin = dp(20)
        col.addView(settings, slp)

        setContentView(root)
    }

    private fun resolveCurrent(): RomEntry? {
        val all = RomLibrary.list(this)
        val id = Prefs.str("current_rom", "")
        val e = all.firstOrNull { it.id == id } ?: all.firstOrNull()
        if (e != null && e.id != id) Prefs.put("current_rom", e.id)
        return e
    }

    private fun hasAuto(r: RomEntry): Boolean = File(File(filesDir, "states"), "${r.id}.auto").exists()

    private fun refresh() {
        val r = resolveCurrent()
        current = r
        if (r == null) {
            cardTitle.text = "Nenhuma ROM escolhida"
            cardInfo.text = "Toque em ESCOLHER ROM e selecione o seu arquivo (.md, .bin, .gen ou .zip). Funciona com Sonic 3, Sonic & Knuckles, Sonic 3 & Knuckles e as versões de outras regiões."
            playBtn.text = "ESCOLHER ROM"
            hint.visibility = View.GONE
            continueBtn.visibility = View.GONE
        } else {
            cardTitle.text = r.title
            cardInfo.text = r.subtitle
            playBtn.text = "▶   JOGAR"
            hint.visibility = View.VISIBLE
            continueBtn.visibility = if (hasAuto(r)) View.VISIBLE else View.GONE
        }
    }

    private fun showRomOptions(r: RomEntry) {
        UiKit.listDialog(this, r.title, arrayOf("Trocar ROM", "Apagar ROM e saves")) { which ->
            if (which == 0) {
                pickRom.launch(arrayOf("*/*"))
            } else {
                AlertDialog.Builder(this)
                    .setTitle("Apagar?")
                    .setMessage("Isso apaga a ROM importada e todos os saves e estados dela.")
                    .setPositiveButton("Apagar") { _, _ ->
                        RomLibrary.remove(this, r)
                        Prefs.remove("current_rom")
                        refresh()
                    }
                    .setNegativeButton("Cancelar", null)
                    .show()
            }
        }.show()
    }

    private fun startGame(r: RomEntry, resume: Boolean) {
        val i = Intent(this, GameActivity::class.java)
        i.putExtra("rom_id", r.id)
        i.putExtra("resume", resume)
        startActivity(i)
    }
}
