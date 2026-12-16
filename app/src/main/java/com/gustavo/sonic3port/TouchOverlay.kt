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
import kotlin.math.max
import kotlin.math.min

/** Controles de toque: direcional (4/8 direcoes), A B C X Y Z, Start, Mode, Menu, Avancar e Rebobinar. Movel e redimensionavel. */
class TouchOverlay(ctx: Context) : View(ctx) {

    class El(val id: String, var cx: Float, var cy: Float, var scale: Float = 1f)

    var onMask: ((Int) -> Unit)? = null
    var onMenu: (() -> Unit)? = null
    var onFast: ((Boolean) -> Unit)? = null
    var onRewind: ((Boolean) -> Unit)? = null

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
    private var showXyz = false
    private var ffToggle = true
    private var ffOn = false

    private val pressedIds = HashSet<String>()
    private var lastMask = 0

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    private val ids = listOf("DPAD", "A", "B", "C", "X", "Y", "Z", "START", "MODE", "MENU", "FF", "REW")

    private fun defaults(port: Boolean): List<El> = if (!port) listOf(
        El("DPAD", 0.14f, 0.66f),
        El("A", 0.70f, 0.80f), El("B", 0.80f, 0.68f), El("C", 0.90f, 0.56f),
        El("X", 0.62f, 0.46f), El("Y", 0.72f, 0.34f), El("Z", 0.82f, 0.22f),
        El("START", 0.54f, 0.91f), El("MODE", 0.44f, 0.91f),
        El("MENU", 0.50f, 0.07f), El("FF", 0.58f, 0.07f), El("REW", 0.42f, 0.07f)
    ) else listOf(
        El("DPAD", 0.27f, 0.74f),
        El("A", 0.58f, 0.84f), El("B", 0.73f, 0.75f), El("C", 0.88f, 0.66f),
        El("X", 0.58f, 0.58f), El("Y", 0.73f, 0.50f), El("Z", 0.88f, 0.42f),
        El("START", 0.62f, 0.95f), El("MODE", 0.38f, 0.95f),
        El("MENU", 0.88f, 0.04f), El("FF", 0.70f, 0.47f), El("REW", 0.30f, 0.47f)
    )

    private fun layoutKey() = if (portrait) "layout_port" else "layout_land"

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
        showXyz = Prefs.bool("show_xyz", false)
        ffToggle = Prefs.str("ff_mode", "toggle") == "toggle"
        if (!ffToggle) ffOn = false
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
        onMask?.invoke(0)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        portrait = h > w
        els = loadLayout()
    }

    private fun unit() = min(width, height).toFloat()

    private fun visible(e: El): Boolean =
        if (e.id == "X" || e.id == "Y" || e.id == "Z") (showXyz || editMode) else true

    private fun radius(e: El): Float {
        val base = when (e.id) {
            "DPAD" -> 0.22f
            "A", "B", "C" -> 0.085f
            "X", "Y", "Z" -> 0.06f
            "START", "MODE" -> 0.10f   // meia largura da pilula
            else -> 0.045f
        }
        return base * unit() * gscale * e.scale
    }

    private fun isPill(e: El) = e.id == "START" || e.id == "MODE"

    private fun hit(e: El, x: Float, y: Float): Boolean {
        val cx = e.cx * width
        val cy = e.cy * height
        val r = radius(e)
        return if (isPill(e)) {
            abs(x - cx) <= r * 1.2f && abs(y - cy) <= r * 0.55f * 1.6f
        } else if (e.id == "DPAD") {
            hypot(x - cx, y - cy) <= r * 1.3f
        } else {
            hypot(x - cx, y - cy) <= r * 1.25f
        }
    }

    private fun dpadMask(e: El, x: Float, y: Float): Int {
        val cx = e.cx * width
        val cy = e.cy * height
        val r = radius(e)
        val dx = x - cx
        val dy = y - cy
        val dist = hypot(dx, dy)
        if (dist > r * 1.35f || dist < r * 0.18f) return 0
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
        "A" -> Btn.A; "B" -> Btn.B; "C" -> Btn.C
        "X" -> Btn.X; "Y" -> Btn.Y; "Z" -> Btn.Z
        "START" -> Btn.START; "MODE" -> Btn.MODE
        else -> 0
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (editMode) return editTouch(ev)
        val act = ev.actionMasked
        val pressed = HashSet<String>()
        var mask = 0
        if (act != MotionEvent.ACTION_UP && act != MotionEvent.ACTION_CANCEL) {
            for (i in 0 until ev.pointerCount) {
                if (act == MotionEvent.ACTION_POINTER_UP && i == ev.actionIndex) continue
                val x = ev.getX(i)
                val y = ev.getY(i)
                for (e in els) {
                    if (!visible(e)) continue
                    if (e.id == "DPAD") mask = mask or dpadMask(e, x, y)
                    else if (hit(e, x, y)) pressed.add(e.id)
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
                    dragDx = e.cx * width - x
                    dragDy = e.cy * height - y
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                val e = selected
                if (dragging && e != null) {
                    e.cx = ((ev.x + dragDx) / width).coerceIn(0.03f, 0.97f)
                    e.cy = ((ev.y + dragDy) / height).coerceIn(0.03f, 0.97f)
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return true
    }

    private fun color(id: String): Int = when (id) {
        "A" -> 0xFFF5B301.toInt()
        "B" -> 0xFF2F6BFF.toInt()
        "C" -> 0xFFE8403A.toInt()
        "X", "Y", "Z" -> 0xFF9AA7C7.toInt()
        else -> 0xFFD7DDF0.toInt()
    }

    override fun onDraw(c: Canvas) {
        val baseAlpha = if (editMode) 0.85f else opacity
        if (editMode) {
            c.drawColor(0x66000000)
            text.color = Color.WHITE
            text.textSize = unit() * 0.035f
            val msg = if (portrait) "Arraste os botões. Toque num botão e use + e −" else "Arraste os botões. Toque num botão e use + e − para o tamanho"
            c.drawText(msg, width / 2f, unit() * 0.12f, text)
        }
        for (e in els) {
            if (!visible(e)) continue
            val cx = e.cx * width
            val cy = e.cy * height
            val r = radius(e)
            val down = e.id in pressedIds
            val a = ((if (down) min(1f, baseAlpha + 0.35f) else baseAlpha) * 255).toInt()
            when {
                e.id == "DPAD" -> drawDpad(c, cx, cy, r, a)
                isPill(e) -> {
                    val rr = if (down) r * 0.94f else r
                    val rect = RectF(cx - rr, cy - rr * 0.55f, cx + rr, cy + rr * 0.55f)
                    paint.style = Paint.Style.FILL
                    paint.color = color(e.id)
                    paint.alpha = (a * 0.55f).toInt()
                    c.drawRoundRect(rect, rect.height() / 2, rect.height() / 2, paint)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = unit() * 0.004f
                    paint.color = color(e.id)
                    paint.alpha = a
                    c.drawRoundRect(rect, rect.height() / 2, rect.height() / 2, paint)
                    text.color = color(e.id)
                    text.alpha = a
                    text.textSize = rr * 0.42f
                    c.drawText(e.id, cx, cy + text.textSize * 0.35f, text)
                }
                else -> {
                    val rr = if (down) r * 0.93f else r
                    paint.style = Paint.Style.FILL
                    paint.color = color(e.id)
                    paint.alpha = (a * 0.40f).toInt()
                    c.drawCircle(cx, cy, rr, paint)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = unit() * 0.005f
                    paint.color = color(e.id)
                    paint.alpha = a
                    c.drawCircle(cx, cy, rr, paint)
                    val label = when (e.id) { "MENU" -> "II"; "FF" -> "▶▶"; "REW" -> "◀◀"; else -> e.id }
                    text.color = if (e.id == "FF" && ffOn) 0xFFFFC400.toInt() else color(e.id)
                    text.alpha = a
                    text.textSize = rr * (if (e.id.length > 1) 0.62f else 0.95f)
                    c.drawText(label, cx, cy + text.textSize * 0.35f, text)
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

    private fun drawDpad(c: Canvas, cx: Float, cy: Float, r: Float, a: Int) {
        paint.style = Paint.Style.FILL
        paint.color = 0xFFD7DDF0.toInt()
        paint.alpha = (a * 0.22f).toInt()
        c.drawCircle(cx, cy, r, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = unit() * 0.005f
        paint.alpha = a
        c.drawCircle(cx, cy, r, paint)
        val dirs = listOf(
            Btn.UP to floatArrayOf(0f, -1f), Btn.DOWN to floatArrayOf(0f, 1f),
            Btn.LEFT to floatArrayOf(-1f, 0f), Btn.RIGHT to floatArrayOf(1f, 0f)
        )
        for ((b, v) in dirs) {
            val on = lastMask.has(b)
            val px = cx + v[0] * r * 0.62f
            val py = cy + v[1] * r * 0.62f
            val s = r * 0.22f
            val p = Path()
            if (v[0] == 0f) {
                p.moveTo(px, py + v[1] * s * 0.6f)
                p.lineTo(px - s, py - v[1] * s * 0.6f)
                p.lineTo(px + s, py - v[1] * s * 0.6f)
            } else {
                p.moveTo(px + v[0] * s * 0.6f, py)
                p.lineTo(px - v[0] * s * 0.6f, py - s)
                p.lineTo(px - v[0] * s * 0.6f, py + s)
            }
            p.close()
            paint.style = Paint.Style.FILL
            paint.color = if (on) 0xFFFFC400.toInt() else 0xFFD7DDF0.toInt()
            paint.alpha = if (on) 255 else (a * 0.8f).toInt()
            c.drawPath(p, paint)
        }
    }
}
