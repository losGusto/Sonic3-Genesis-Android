package com.gustavo.sonic3port

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * Controles de toque com visual de "vidro": direcional redondo com cruz (fixo ou flutuante com bolinha),
 * botao de pulo dourado brilhante, Start e atalhos em pilula, icones desenhados.
 * Movel, redimensionavel, com modo canhoto.
 */
class TouchOverlay(ctx: Context) : View(ctx) {

    class El(val id: String, var cx: Float, var cy: Float, var scale: Float = 1f)

    var onMask: ((Int) -> Unit)? = null
    var onMenu: (() -> Unit)? = null
    var onFast: ((Boolean) -> Unit)? = null
    var onRewind: ((Boolean) -> Unit)? = null
    var onSuper: (() -> Unit)? = null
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

    private var opacity = 0.7f
    private var gscale = 1f
    private var haptic = true
    private var dpad8 = true
    private var ffToggle = true
    private var ffOn = false
    private var mirror = false
    private var floating = false
    private var dead = 0.18f
    private var showQuick = false
    private var showSuper = true

    // direcional flutuante
    private var floatId = -1
    private var floatX = 0f
    private var floatY = 0f
    private var floatCurX = 0f
    private var floatCurY = 0f

    private val pressedIds = HashSet<String>()
    private var lastMask = 0

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()
    private val matrix = Matrix()
    private val shaders = HashMap<String, Shader>()
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    private val gold = 0xFFFFC400.toInt()
    private val iconColor = 0xFFE9EEFF.toInt()

    private fun defaults(port: Boolean): List<El> = if (!port) listOf(
        El("DPAD", 0.15f, 0.66f),
        El("JUMP", 0.85f, 0.68f),
        El("START", 0.50f, 0.91f),
        El("MENU", 0.50f, 0.07f), El("FF", 0.58f, 0.07f), El("REW", 0.42f, 0.07f),
        El("QSAVE", 0.28f, 0.07f), El("QLOAD", 0.72f, 0.07f),
        El("SUPER", 0.70f, 0.45f)
    ) else listOf(
        El("DPAD", 0.27f, 0.74f),
        El("JUMP", 0.76f, 0.74f),
        El("START", 0.50f, 0.95f),
        El("MENU", 0.88f, 0.04f), El("FF", 0.70f, 0.47f), El("REW", 0.30f, 0.47f),
        El("QSAVE", 0.16f, 0.04f), El("QLOAD", 0.40f, 0.04f),
        El("SUPER", 0.56f, 0.60f)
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
        opacity = Prefs.int("ctl_opacity", 70).coerceIn(10, 100) / 100f
        gscale = Prefs.int("ctl_scale", 100).coerceIn(50, 150) / 100f
        haptic = Prefs.bool("haptic", true)
        dpad8 = Prefs.bool("dpad8", true)
        ffToggle = Prefs.str("ff_mode", "toggle") == "toggle"
        if (!ffToggle) ffOn = false
        mirror = Prefs.bool("lefty", false)
        floating = Prefs.str("dpad_mode", "fixed") == "floating"
        dead = Prefs.int("dpad_dead", 18).coerceIn(5, 40) / 100f
        showQuick = Prefs.bool("show_quick", false)
        showSuper = Prefs.bool("show_super", true)
        if (!floating) floatId = -1
        shaders.clear()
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
        shaders.clear()
    }

    private fun unit() = min(width, height).toFloat()

    /** Posicao X na tela (espelhada no modo canhoto). */
    private fun ex(e: El): Float = (if (mirror) 1f - e.cx else e.cx) * width
    private fun ey(e: El): Float = e.cy * height

    private fun visible(e: El): Boolean =
        if (e.id == "QSAVE" || e.id == "QLOAD") (showQuick || editMode)
        else if (e.id == "SUPER") (showSuper || editMode)
        else true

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
            "SUPER" -> 0.07f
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
            if (floating && dpad != null && (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_POINTER_DOWN)) {
                val i = ev.actionIndex
                val x = ev.getX(i)
                val y = ev.getY(i)
                val inZone = if (mirror) x > width * 0.5f else x < width * 0.5f
                if (floatId == -1 && inZone && els.none { it.id != "DPAD" && visible(it) && hit(it, x, y) }) {
                    floatId = ev.getPointerId(i)
                    floatX = x
                    floatY = y
                    floatCurX = x
                    floatCurY = y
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
                    floatCurX = x
                    floatCurY = y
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
        if ("SUPER" in newUtil) onSuper?.invoke()
        if ("REW" in newUtil) onRewind?.invoke(true)   // toque: abre a linha do tempo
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

    // ------------------------------------------------------------------ desenho

    /** Gradiente radial em cache (centro no (0,0), movido com matriz). Cada chave e usada uma vez por quadro. */
    private fun radial(key: String, r: Float, ox: Float, oy: Float, colors: IntArray, x: Float, y: Float): Shader {
        if (shaders.size > 80) shaders.clear()
        val s = shaders.getOrPut("$key:${r.toInt()}") { RadialGradient(ox, oy, r, colors, null, Shader.TileMode.CLAMP) }
        matrix.setTranslate(x, y)
        s.setLocalMatrix(matrix)
        return s
    }

    private fun linear(key: String, h: Float, colors: IntArray, x: Float, y: Float): Shader {
        if (shaders.size > 80) shaders.clear()
        val s = shaders.getOrPut("$key:${h.toInt()}") { LinearGradient(0f, -h / 2f, 0f, h / 2f, colors, null, Shader.TileMode.CLAMP) }
        matrix.setTranslate(x, y)
        s.setLocalMatrix(matrix)
        return s
    }

    private fun fill(color: Int) {
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = color
    }

    private fun stroke(color: Int, w: Float) {
        paint.style = Paint.Style.STROKE
        paint.shader = null
        paint.strokeWidth = w
        paint.color = color
    }

    override fun onDraw(c: Canvas) {
        val baseAlpha = if (editMode) 0.9f else opacity
        if (editMode) {
            c.drawColor(0x77000000)
            text.color = Color.WHITE
            text.alpha = 255
            text.letterSpacing = 0f
            text.textSize = unit() * 0.035f
            c.drawText("Arraste os botões. Toque num botão e use + e − para o tamanho", width / 2f, unit() * 0.12f, text)
        }
        for (e in els) {
            if (!visible(e)) continue
            val cx = ex(e)
            val cy = ey(e)
            val r = radius(e)
            val down = e.id in pressedIds
            val a = ((if (down) min(1f, baseAlpha + 0.25f) else baseAlpha) * 255).toInt()
            when {
                e.id == "DPAD" -> {
                    if (floating && !editMode) {
                        if (floatId != -1) drawDpad(c, floatX, floatY, r, min(255, a + 30), floatCurX, floatCurY)
                        else drawDpad(c, cx, cy, r, (a * 0.55f).toInt(), Float.NaN, Float.NaN)
                    } else {
                        drawDpad(c, cx, cy, r, a, Float.NaN, Float.NaN)
                    }
                }
                e.id == "JUMP" -> drawJump(c, cx, cy, r, a, down)
                isPill(e) -> drawPill(c, e.id, cx, cy, r, a, down)
                else -> drawRound(c, e.id, cx, cy, r, a, down)
            }
            if (editMode && e === selected) {
                stroke(Color.WHITE, unit() * 0.006f)
                paint.pathEffect = DashPathEffect(floatArrayOf(18f, 12f), 0f)
                c.drawCircle(cx, cy, r * 1.35f, paint)
                paint.pathEffect = null
            }
        }
    }

    private fun drawDpad(c: Canvas, cx: Float, cy: Float, r: Float, a: Int, kx: Float, ky: Float) {
        val ext = r * 1.3f
        val sc = c.saveLayerAlpha(cx - ext, cy - ext, cx + ext, cy + ext, a)

        // sombra e base
        fill(0x66000000)
        c.drawCircle(cx, cy + r * 0.07f, r * 1.02f, paint)
        paint.shader = radial("dbase", r * 1.5f, -r * 0.35f, -r * 0.45f,
            intArrayOf(0xFF3A509E.toInt(), 0xFF17265E.toInt(), 0xFF0A1236.toInt()), cx, cy)
        paint.style = Paint.Style.FILL
        c.drawCircle(cx, cy, r, paint)
        stroke(0x66FFFFFF, r * 0.035f)
        c.drawCircle(cx, cy, r * 0.985f, paint)
        stroke(0x1FFFFFFF, r * 0.02f)
        c.drawCircle(cx, cy, r * 0.88f, paint)

        // cruz
        val arm = r * 0.29f
        val len = r * 0.72f
        val rad = arm * 0.55f
        val sh = r * 0.035f
        fill(0x77000000)
        rect.set(cx - len, cy - arm + sh, cx + len, cy + arm + sh); c.drawRoundRect(rect, rad, rad, paint)
        rect.set(cx - arm, cy - len + sh, cx + arm, cy + len + sh); c.drawRoundRect(rect, rad, rad, paint)
        paint.style = Paint.Style.FILL
        paint.shader = linear("dcross", len * 2f, intArrayOf(0xFFF6F8FF.toInt(), 0xFFB3BFE6.toInt()), cx, cy)
        rect.set(cx - len, cy - arm, cx + len, cy + arm); c.drawRoundRect(rect, rad, rad, paint)
        rect.set(cx - arm, cy - len, cx + arm, cy + len); c.drawRoundRect(rect, rad, rad, paint)
        paint.shader = null

        // direcoes apertadas acendem em dourado
        for (b in intArrayOf(Btn.UP, Btn.DOWN, Btn.LEFT, Btn.RIGHT)) {
            if (!lastMask.has(b)) continue
            val dxs = if (b == Btn.LEFT) -1f else if (b == Btn.RIGHT) 1f else 0f
            val dys = if (b == Btn.UP) -1f else if (b == Btn.DOWN) 1f else 0f
            fill(0x44FFC400)
            c.drawCircle(cx + dxs * len * 0.75f, cy + dys * len * 0.75f, arm * 1.5f, paint)
            fill(gold)
            if (dys != 0f) {
                if (dys < 0) rect.set(cx - arm, cy - len, cx + arm, cy - arm * 0.15f) else rect.set(cx - arm, cy + arm * 0.15f, cx + arm, cy + len)
            } else {
                if (dxs < 0) rect.set(cx - len, cy - arm, cx - arm * 0.15f, cy + arm) else rect.set(cx + arm * 0.15f, cy - arm, cx + len, cy + arm)
            }
            c.drawRoundRect(rect, rad, rad, paint)
        }

        // setinhas nas pontas
        fill(0xAA1A2559.toInt())
        val s = arm * 0.40f
        val d = len * 0.72f
        path.reset()
        path.moveTo(cx, cy - d - s); path.lineTo(cx - s, cy - d + s * 0.6f); path.lineTo(cx + s, cy - d + s * 0.6f); path.close()
        path.moveTo(cx, cy + d + s); path.lineTo(cx - s, cy + d - s * 0.6f); path.lineTo(cx + s, cy + d - s * 0.6f); path.close()
        path.moveTo(cx - d - s, cy); path.lineTo(cx - d + s * 0.6f, cy - s); path.lineTo(cx - d + s * 0.6f, cy + s); path.close()
        path.moveTo(cx + d + s, cy); path.lineTo(cx + d - s * 0.6f, cy - s); path.lineTo(cx + d - s * 0.6f, cy + s); path.close()
        c.drawPath(path, paint)

        // miolo
        paint.style = Paint.Style.FILL
        paint.shader = radial("dhub", arm * 0.6f, -arm * 0.1f, -arm * 0.15f,
            intArrayOf(0xFFC9D3F2.toInt(), 0xFF7D8BC0.toInt()), cx, cy)
        c.drawCircle(cx, cy, arm * 0.5f, paint)
        paint.shader = null

        // bolinha que acompanha o dedo no direcional flutuante
        if (!kx.isNaN()) {
            var dx = kx - cx
            var dy = ky - cy
            val dist = hypot(dx, dy)
            val maxD = r * 0.72f
            if (dist > maxD) { dx = dx / dist * maxD; dy = dy / dist * maxD }
            paint.style = Paint.Style.FILL
            paint.shader = radial("dknob", r * 0.30f, -r * 0.08f, -r * 0.1f,
                intArrayOf(0xFFFFE680.toInt(), 0xFFFFB800.toInt(), 0xFFC87400.toInt()), cx + dx, cy + dy)
            c.drawCircle(cx + dx, cy + dy, r * 0.20f, paint)
            paint.shader = null
        }
        c.restoreToCount(sc)
    }

    private fun drawJump(c: Canvas, cx: Float, cy: Float, r0: Float, a: Int, down: Boolean) {
        val r = if (down) r0 * 0.95f else r0
        val ext = r0 * 1.3f
        val sc = c.saveLayerAlpha(cx - ext, cy - ext, cx + ext, cy + ext, a)
        fill(0x66000000)
        c.drawCircle(cx, cy + r * 0.08f, r * 1.03f, paint)
        if (down) {
            fill(0x55FFC400)
            c.drawCircle(cx, cy, r * 1.14f, paint)
        }
        paint.style = Paint.Style.FILL
        paint.shader = radial("jbase", r * 1.4f, -r * 0.3f, -r * 0.4f,
            intArrayOf(0xFFFFE680.toInt(), 0xFFFFB800.toInt(), 0xFFC87400.toInt()), cx, cy)
        c.drawCircle(cx, cy, r, paint)
        stroke(0x66703000, r * 0.045f)
        c.drawCircle(cx, cy, r * 0.975f, paint)
        stroke(0x55FFFFFF, r * 0.03f)
        c.drawCircle(cx, cy, r * 0.80f, paint)

        // brilho de vidro no topo
        paint.style = Paint.Style.FILL
        paint.shader = linear("jgloss", r * 0.8f, intArrayOf(0x77FFFFFF, 0x00FFFFFF), cx, cy - r * 0.52f)
        rect.set(cx - r * 0.62f, cy - r * 0.92f, cx + r * 0.62f, cy - r * 0.12f)
        c.drawOval(rect, paint)
        paint.shader = null

        // setas para cima
        stroke(0xFF1B2352.toInt(), r * 0.13f)
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        val w = r * 0.34f
        val h = r * 0.22f
        for (off in floatArrayOf(-0.14f, 0.22f)) {
            val y = cy + r * off
            path.reset()
            path.moveTo(cx - w, y + h)
            path.lineTo(cx, y - h)
            path.lineTo(cx + w, y + h)
            c.drawPath(path, paint)
        }
        paint.strokeCap = Paint.Cap.BUTT
        paint.strokeJoin = Paint.Join.MITER
        if (down) {
            fill(0x2A000000)
            c.drawCircle(cx, cy, r, paint)
        }
        c.restoreToCount(sc)
    }

    private fun drawPill(c: Canvas, id: String, cx: Float, cy: Float, hw0: Float, a: Int, down: Boolean) {
        val hw = if (down) hw0 * 0.95f else hw0
        val hh = hw * 0.55f
        val sc = c.saveLayerAlpha(cx - hw - 8f, cy - hh - 8f, cx + hw + 8f, cy + hh + hh * 0.6f + 8f, a)
        fill(0x66000000)
        rect.set(cx - hw, cy - hh + hh * 0.18f, cx + hw, cy + hh + hh * 0.18f)
        c.drawRoundRect(rect, hh, hh, paint)
        paint.style = Paint.Style.FILL
        paint.shader = linear("pill$id", hh * 2f, intArrayOf(0xFF3A509E.toInt(), 0xFF16235C.toInt()), cx, cy)
        rect.set(cx - hw, cy - hh, cx + hw, cy + hh)
        c.drawRoundRect(rect, hh, hh, paint)
        paint.shader = null
        stroke(0x66FFFFFF, unit() * 0.004f)
        c.drawRoundRect(rect, hh, hh, paint)
        // linha de brilho no topo
        stroke(0x33FFFFFF, unit() * 0.003f)
        rect.set(cx - hw + hh * 0.5f, cy - hh + hh * 0.18f, cx + hw - hh * 0.5f, cy - hh + hh * 0.18f)
        c.drawLine(rect.left, rect.top, rect.right, rect.top, paint)
        val lb = label(id)
        text.color = if (down) gold else Color.WHITE
        text.alpha = 255
        text.letterSpacing = 0.08f
        text.textSize = min(hw * 0.40f, hw * 2.6f / lb.length)
        c.drawText(lb, cx, cy + text.textSize * 0.35f, text)
        text.letterSpacing = 0f
        c.restoreToCount(sc)
    }

    private fun drawRound(c: Canvas, id: String, cx: Float, cy: Float, r0: Float, a: Int, down: Boolean) {
        val r = if (down) r0 * 0.93f else r0
        val ext = r0 * 1.3f
        val sc = c.saveLayerAlpha(cx - ext, cy - ext, cx + ext, cy + ext, a)
        fill(0x66000000)
        c.drawCircle(cx, cy + r * 0.08f, r * 1.02f, paint)
        paint.style = Paint.Style.FILL
        paint.shader = radial("ubase$id", r * 1.4f, -r * 0.3f, -r * 0.4f,
            intArrayOf(0xFF3E55A6.toInt(), 0xFF16235C.toInt()), cx, cy)
        c.drawCircle(cx, cy, r, paint)
        paint.shader = null
        stroke(0x66FFFFFF, r * 0.06f)
        c.drawCircle(cx, cy, r * 0.97f, paint)

        val col = if ((id == "FF" && ffOn) || id == "SUPER") gold else iconColor
        if (id == "SUPER") {
            stroke(0xCCFFC400.toInt(), r * 0.07f)
            c.drawCircle(cx, cy, r * 0.93f, paint)
        }
        fill(col)
        when (id) {
            "SUPER" -> {
                // raio
                path.reset()
                path.moveTo(cx + r * 0.10f, cy - r * 0.50f)
                path.lineTo(cx - r * 0.26f, cy + r * 0.06f)
                path.lineTo(cx - r * 0.03f, cy + r * 0.06f)
                path.lineTo(cx - r * 0.12f, cy + r * 0.52f)
                path.lineTo(cx + r * 0.28f, cy - r * 0.10f)
                path.lineTo(cx + r * 0.04f, cy - r * 0.10f)
                path.close()
                c.drawPath(path, paint)
            }
            "MENU" -> {
                val bw = r * 0.17f
                rect.set(cx - r * 0.27f, cy - r * 0.36f, cx - r * 0.27f + bw, cy + r * 0.36f); c.drawRoundRect(rect, bw / 2, bw / 2, paint)
                rect.set(cx + r * 0.27f - bw, cy - r * 0.36f, cx + r * 0.27f, cy + r * 0.36f); c.drawRoundRect(rect, bw / 2, bw / 2, paint)
            }
            "FF" -> {
                path.reset()
                for (x0 in floatArrayOf(-0.46f, -0.02f)) {
                    path.moveTo(cx + r * x0, cy - r * 0.34f)
                    path.lineTo(cx + r * (x0 + 0.46f), cy)
                    path.lineTo(cx + r * x0, cy + r * 0.34f)
                    path.close()
                }
                c.drawPath(path, paint)
            }
            else -> {
                path.reset()
                for (x0 in floatArrayOf(0.46f, 0.02f)) {
                    path.moveTo(cx + r * x0, cy - r * 0.34f)
                    path.lineTo(cx + r * (x0 - 0.46f), cy)
                    path.lineTo(cx + r * x0, cy + r * 0.34f)
                    path.close()
                }
                c.drawPath(path, paint)
            }
        }
        c.restoreToCount(sc)
    }
}
