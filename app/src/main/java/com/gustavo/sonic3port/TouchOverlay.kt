package com.gustavo.sonic3port

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * Controles de toque: direcional redondo (fixo ou flutuante), botao de pulo, Start,
 * Menu, Avancar, Rebobinar e salvar/carregar rapido. Movel, redimensionavel e com modo canhoto.
 */
class TouchOverlay(ctx: Context) : View(ctx) {

    class El(val id: String, var cx: Float, var cy: Float, var scale: Float = 1f)

    var onMask: ((Int) -> Unit)? = null
    var onMenu: (() -> Unit)? = null
    var onFast: ((Boolean) -> Unit)? = null
    var onRewind: ((Boolean) -> Unit)? = null
    var onQuickSave: (() -> Unit)? = null
    var onQuickLoad: (() -> Unit)? = null

    var editMode = false
        set(v) {
            field = v
            if (!v) selected = null
            dragging = false
            invalidate()
        }

    private var els: List<El> = emptyList()
    private var selected: El? = null
    private var dragging = false
    private var dragDx = 0f
    private var dragDy = 0f
    private var portrait = false

    private var opacity = 0.6f
    private var gscale = 1f
    private var haptic = true
    private var dpad8 = true
    private var ffToggle = true
    private var ffOn = false
    private var mirror = false
    private var floating = false
    private var dead = 0.18f
    private var showQuick = false

    // direcional flutuante
    private var floatId = -1
    private var floatX = 0f
    private var floatY = 0f

    private val pressedIds = HashSet<String>()
    private var lastMask = 0

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    private fun defaults(port: Boolean): List<El> = if (!port) listOf(
        El("DPAD", 0.15f, 0.66f),
        El("JUMP", 0.85f, 0.68f),
        El("START", 0.50f, 0.91f),
        El("MENU", 0.50f, 0.07f), El("FF", 0.58f, 0.07f), El("REW", 0.42f, 0.07f),
        El("QSAVE", 0.28f, 0.07f), El("QLOAD", 0.72f, 0.07f)
    ) else listOf(
        El("DPAD", 0.27f, 0.74f),
        El("JUMP", 0.76f, 0.74f),
        El("START", 0.50f, 0.95f),
        El("MENU", 0.88f, 0.04f), El("FF", 0.70f, 0.47f), El("REW", 0.30f, 0.47f),
        El("QSAVE", 0.16f, 0.04f), El("QLOAD", 0.40f, 0.04f)
    )

    private fun layoutKey() = if (portrait) "layout_port2" else "layout_land2"

    private fun loadLayout(): List<El> {
        val base = defaults(portrait)
        val s = Prefs.str(layoutKey(), "")
        if (s.isBlank()) return base
        val saved = HashMap<String, FloatArray>()
        for (part in s.split(";")) {
            val p = part.split(",")
            if (p.size != 4) continue
            val cx = p[1].toFloatOrNull() ?: continue
            val cy = p[2].toFloatOrNull() ?: continue
            val sc = p[3].toFloatOrNull() ?: continue
            saved[p[0]] = floatArrayOf(cx, cy, sc)
        }
        for (e in base) saved[e.id]?.let { e.cx = it[0]; e.cy = it[1]; e.scale = it[2] }
        return base
    }

    fun reloadPrefs() {
        opacity = Prefs.int("ctl_opacity", 60).coerceIn(10, 100) / 100f
        gscale = Prefs.int("ctl_scale", 100).coerceIn(50, 150) / 100f
        haptic = Prefs.bool("haptic", true)
        dpad8 = Prefs.bool("dpad8", true)
        ffToggle = Prefs.str("ff_mode", "toggle") == "toggle"
        if (!ffToggle) ffOn = false
        mirror = Prefs.bool("lefty", false)
        floating = Prefs.str("dpad_mode", "fixed") == "floating"
        dead = Prefs.int("dpad_dead", 18).coerceIn(5, 40) / 100f
        showQuick = Prefs.bool("show_quick", false)
        if (!floating) floatId = -1
        invalidate()
    }

    fun reloadLayout() {
        els = loadLayout()
        invalidate()
    }

    fun saveLayout() {
        Prefs.put(layoutKey(), els.joinToString(";") { "${it.id},${it.cx},${it.cy},${it.scale}" })
    }

    fun resetLayout() {
        Prefs.remove(layoutKey())
        els = defaults(portrait)
        selected = null
        invalidate()
    }

    fun resizeSelected(delta: Float) {
        selected?.let {
            it.scale = (it.scale + delta).coerceIn(0.4f, 2.2f)
            invalidate()
        }
    }

    fun releaseAll() {
        pressedIds.clear()
        lastMask = 0
        floatId = -1
        onMask?.invoke(0)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        portrait = h > w
        els = loadLayout()
    }

    private fun unit() = min(width, height).toFloat()

    /** Posicao X na tela (espelhada no modo canhoto). */
    private fun ex(e: El): Float = (if (mirror) 1f - e.cx else e.cx) * width
    private fun ey(e: El): Float = e.cy * height

    private fun visible(e: El): Boolean =
        if (e.id == "QSAVE" || e.id == "QLOAD") (showQuick || editMode) else true

    private fun isPill(e: El) = e.id == "START" || e.id == "QSAVE" || e.id == "QLOAD"

    private fun label(id: String) = when (id) {
        "START" -> "START"
        "QSAVE" -> "SALVAR"
        "QLOAD" -> "CARREGAR"
        else -> id
    }

    private fun radius(e: El): Float {
        val base = when (e.id) {
            "DPAD" -> 0.22f
            "JUMP" -> 0.12f
            "START" -> 0.10f   // meia largura da pilula
            "QSAVE", "QLOAD" -> 0.095f
            else -> 0.045f
        }
        return base * unit() * gscale * e.scale
    }

    private fun hit(e: El, x: Float, y: Float): Boolean {
        val cx = ex(e)
        val cy = ey(e)
        val r = radius(e)
        return if (isPill(e)) {
            abs(x - cx) <= r * 1.2f && abs(y - cy) <= r * 0.55f * 1.6f
        } else if (e.id == "DPAD") {
            hypot(x - cx, y - cy) <= r * 1.3f
        } else {
            hypot(x - cx, y - cy) <= r * 1.25f
        }
    }

    /** Direcao a partir de um centro; maxMul limita a distancia (direcional fixo). */
    private fun dirMask(cx: Float, cy: Float, x: Float, y: Float, r: Float, maxMul: Float): Int {
        val dx = x - cx
        val dy = y - cy
        val dist = hypot(dx, dy)
        if (dist > r * maxMul || dist < r * dead) return 0
        val ax = abs(dx)
        val ay = abs(dy)
        var m = 0
        if (dpad8) {
            if (ay < ax * 2.414f) m = m or (if (dx > 0) Btn.RIGHT else Btn.LEFT)
            if (ax < ay * 2.414f) m = m or (if (dy > 0) Btn.DOWN else Btn.UP)
        } else {
            m = if (ax > ay) (if (dx > 0) Btn.RIGHT else Btn.LEFT) else (if (dy > 0) Btn.DOWN else Btn.UP)
        }
        return m
    }

    private fun bit(id: String): Int = when (id) {
        "JUMP" -> Btn.B
        "START" -> Btn.START
        else -> 0
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (editMode) return editTouch(ev)
        val act = ev.actionMasked
        val pressed = HashSet<String>()
        var mask = 0
        val dpad = els.firstOrNull { it.id == "DPAD" }
        if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            floatId = -1
        } else {
            // inicio de um toque que vira direcional flutuante
            if (floating && dpad != null && (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_POINTER_DOWN)) {
                val i = ev.actionIndex
                val x = ev.getX(i)
                val y = ev.getY(i)
                val inZone = if (mirror) x > width * 0.5f else x < width * 0.5f
                if (floatId == -1 && inZone && els.none { it.id != "DPAD" && visible(it) && hit(it, x, y) }) {
                    floatId = ev.getPointerId(i)
                    floatX = x
                    floatY = y
                }
            }
            if (floatId != -1 && ev.findPointerIndex(floatId) < 0) floatId = -1
            for (i in 0 until ev.pointerCount) {
                val pid = ev.getPointerId(i)
                if (act == MotionEvent.ACTION_POINTER_UP && i == ev.actionIndex) {
                    if (pid == floatId) floatId = -1
                    continue
                }
                val x = ev.getX(i)
                val y = ev.getY(i)
                if (floating && pid == floatId && dpad != null) {
                    mask = mask or dirMask(floatX, floatY, x, y, radius(dpad), 99f)
                    continue
                }
                for (e in els) {
                    if (!visible(e)) continue
                    if (e.id == "DPAD") {
                        if (!floating) mask = mask or dirMask(ex(e), ey(e), x, y, radius(e), 1.35f)
                    } else if (hit(e, x, y)) {
                        pressed.add(e.id)
                    }
                }
            }
        }
        for (id in pressed) mask = mask or bit(id)
        deliver(pressed, mask)
        return true
    }

    private fun deliver(pressed: Set<String>, mask: Int) {
        val newBits = mask and lastMask.inv()
        val newUtil = pressed.filter { it !in pressedIds }
        if (haptic && (newBits != 0 || newUtil.isNotEmpty())) {
            @Suppress("DEPRECATION")
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)
        }
        if ("MENU" in newUtil) onMenu?.invoke()
        if ("QSAVE" in newUtil) onQuickSave?.invoke()
        if ("QLOAD" in newUtil) onQuickLoad?.invoke()
        if (ffToggle) {
            if ("FF" in newUtil) {
                ffOn = !ffOn
                onFast?.invoke(ffOn)
            }
        } else {
            val now = "FF" in pressed
            if (now != ("FF" in pressedIds)) onFast?.invoke(now)
        }
        val rewNow = "REW" in pressed
        if (rewNow != ("REW" in pressedIds)) onRewind?.invoke(rewNow)
        pressedIds.clear()
        pressedIds.addAll(pressed)
        if (mask != lastMask) {
            lastMask = mask
            onMask?.invoke(mask)
        }
        invalidate()
    }

    private fun editTouch(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val x = ev.x
                val y = ev.y
                val e = els.lastOrNull { visible(it) && hit(it, x, y) }
                dragging = false
                if (e != null) {
                    selected = e
                    dragging = true
                    dragDx = ex(e) - x
                    dragDy = ey(e) - y
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                val e = selected
                if (dragging && e != null) {
                    val nx = ((ev.x + dragDx) / width).coerceIn(0.03f, 0.97f)
                    e.cx = if (mirror) 1f - nx else nx
                    e.cy = ((ev.y + dragDy) / height).coerceIn(0.03f, 0.97f)
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return true
    }

    private val light = 0xFFE3E9FA.toInt()
    private val dark = 0xFF0A1330.toInt()
    private val gold = 0xFFFFC400.toInt()

    override fun onDraw(c: Canvas) {
        val baseAlpha = if (editMode) 0.85f else opacity
        if (editMode) {
            c.drawColor(0x66000000)
            text.color = Color.WHITE
            text.alpha = 255
            text.textSize = unit() * 0.035f
            c.drawText("Arraste os botões. Toque num botão e use + e − para o tamanho", width / 2f, unit() * 0.12f, text)
        }
        for (e in els) {
            if (!visible(e)) continue
            val cx = ex(e)
            val cy = ey(e)
            val r = radius(e)
            val down = e.id in pressedIds
            val a = ((if (down) min(1f, baseAlpha + 0.35f) else baseAlpha) * 255).toInt()
            when {
                e.id == "DPAD" -> {
                    if (floating && !editMode) {
                        if (floatId != -1) drawDpad(c, floatX, floatY, r, min(255, a + 40))
                        else drawDpad(c, cx, cy, r, (a * 0.45f).toInt())
                    } else {
                        drawDpad(c, cx, cy, r, a)
                    }
                }
                e.id == "JUMP" -> drawJump(c, cx, cy, if (down) r * 0.94f else r, a)
                isPill(e) -> {
                    val rr = if (down) r * 0.94f else r
                    rect.set(cx - rr, cy - rr * 0.55f, cx + rr, cy + rr * 0.55f)
                    val rad = rect.height() / 2
                    paint.style = Paint.Style.FILL
                    paint.color = light
                    paint.alpha = (a * 0.22f).toInt()
                    c.drawRoundRect(rect, rad, rad, paint)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = unit() * 0.005f
                    paint.color = light
                    paint.alpha = a
                    c.drawRoundRect(rect, rad, rad, paint)
                    val lb = label(e.id)
                    text.color = light
                    text.alpha = a
                    text.textSize = min(rr * 0.42f, rr * 2.83f / lb.length)
                    c.drawText(lb, cx, cy + text.textSize * 0.35f, text)
                }
                else -> {
                    val rr = if (down) r * 0.93f else r
                    paint.style = Paint.Style.FILL
                    paint.color = light
                    paint.alpha = (a * 0.20f).toInt()
                    c.drawCircle(cx, cy, rr, paint)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = unit() * 0.005f
                    paint.color = light
                    paint.alpha = a
                    c.drawCircle(cx, cy, rr, paint)
                    val lb = when (e.id) { "MENU" -> "II"; "FF" -> "▶▶"; else -> "◀◀" }
                    text.color = if (e.id == "FF" && ffOn) gold else light
                    text.alpha = a
                    text.textSize = rr * 0.62f
                    c.drawText(lb, cx, cy + text.textSize * 0.35f, text)
                }
            }
            if (editMode && e === selected) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = unit() * 0.006f
                paint.color = Color.WHITE
                paint.alpha = 255
                paint.pathEffect = DashPathEffect(floatArrayOf(18f, 12f), 0f)
                c.drawCircle(cx, cy, r * 1.3f, paint)
                paint.pathEffect = null
            }
        }
    }

    /** Circulo com uma cruz de direcional dentro; a direcao apertada acende em dourado. */
    private fun drawDpad(c: Canvas, cx: Float, cy: Float, r: Float, a: Int) {
        paint.style = Paint.Style.FILL
        paint.color = dark
        paint.alpha = (a * 0.55f).toInt()
        c.drawCircle(cx, cy, r, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = unit() * 0.006f
        paint.color = light
        paint.alpha = a
        c.drawCircle(cx, cy, r, paint)

        val arm = r * 0.30f
        val len = r * 0.80f
        val rad = arm * 0.5f
        paint.style = Paint.Style.FILL
        paint.color = light
        paint.alpha = (a * 0.80f).toInt()
        rect.set(cx - len, cy - arm, cx + len, cy + arm)
        c.drawRoundRect(rect, rad, rad, paint)
        rect.set(cx - arm, cy - len, cx + arm, cy + len)
        c.drawRoundRect(rect, rad, rad, paint)

        paint.color = gold
        paint.alpha = 255
        if (lastMask.has(Btn.UP)) { rect.set(cx - arm, cy - len, cx + arm, cy - arm * 0.1f); c.drawRoundRect(rect, rad, rad, paint) }
        if (lastMask.has(Btn.DOWN)) { rect.set(cx - arm, cy + arm * 0.1f, cx + arm, cy + len); c.drawRoundRect(rect, rad, rad, paint) }
        if (lastMask.has(Btn.LEFT)) { rect.set(cx - len, cy - arm, cx - arm * 0.1f, cy + arm); c.drawRoundRect(rect, rad, rad, paint) }
        if (lastMask.has(Btn.RIGHT)) { rect.set(cx + arm * 0.1f, cy - arm, cx + len, cy + arm); c.drawRoundRect(rect, rad, rad, paint) }

        paint.color = dark
        paint.alpha = (a * 0.75f).toInt()
        val s = arm * 0.42f
        val d = len * 0.72f
        val p = Path()
        p.moveTo(cx, cy - d - s); p.lineTo(cx - s, cy - d + s * 0.6f); p.lineTo(cx + s, cy - d + s * 0.6f); p.close()
        p.moveTo(cx, cy + d + s); p.lineTo(cx - s, cy + d - s * 0.6f); p.lineTo(cx + s, cy + d - s * 0.6f); p.close()
        p.moveTo(cx - d - s, cy); p.lineTo(cx - d + s * 0.6f, cy - s); p.lineTo(cx - d + s * 0.6f, cy + s); p.close()
        p.moveTo(cx + d + s, cy); p.lineTo(cx + d - s * 0.6f, cy - s); p.lineTo(cx + d - s * 0.6f, cy + s); p.close()
        c.drawPath(p, paint)

        paint.color = dark
        paint.alpha = (a * 0.55f).toInt()
        c.drawCircle(cx, cy, arm * 0.45f, paint)
    }

    /** Botao unico de pulo: anel dourado com setas para cima. */
    private fun drawJump(c: Canvas, cx: Float, cy: Float, r: Float, a: Int) {
        paint.style = Paint.Style.FILL
        paint.color = dark
        paint.alpha = (a * 0.55f).toInt()
        c.drawCircle(cx, cy, r, paint)
        paint.color = gold
        paint.alpha = (a * 0.45f).toInt()
        c.drawCircle(cx, cy, r * 0.80f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = unit() * 0.007f
        paint.color = gold
        paint.alpha = a
        c.drawCircle(cx, cy, r, paint)

        paint.strokeWidth = r * 0.14f
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = Color.WHITE
        paint.alpha = a
        val w = r * 0.34f
        val h = r * 0.22f
        for (off in floatArrayOf(-0.16f, 0.20f)) {
            val y = cy + r * off
            val p = Path()
            p.moveTo(cx - w, y + h)
            p.lineTo(cx, y - h)
            p.lineTo(cx + w, y + h)
            c.drawPath(p, paint)
        }
        paint.strokeCap = Paint.Cap.BUTT
        paint.strokeJoin = Paint.Join.MITER
    }
}
