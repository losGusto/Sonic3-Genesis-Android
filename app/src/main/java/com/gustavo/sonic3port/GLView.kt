package com.gustavo.sonic3port

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.Build
import android.util.Log
import android.view.Surface
import android.view.SurfaceHolder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.max
import kotlin.math.min

class GLView(ctx: Context) : GLSurfaceView(ctx) {
    val renderer = GameRenderer()

    init {
        setEGLContextClientVersion(2)
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        super.surfaceCreated(holder)
        // o jogo roda a ~60 quadros por segundo: pede ao sistema uma tela em 60 Hz (ou multiplo) para nao dar "soluco"
        if (Build.VERSION.SDK_INT >= 30 && Prefs.bool("lock60", true)) {
            try {
                holder.surface.setFrameRate(60f, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE)
            } catch (_: Throwable) { }
        }
    }
}

class GameRenderer : GLSurfaceView.Renderer {
    // ---- configuracoes de imagem (lidas das preferencias) ----
    @Volatile var filter = "smooth"
    @Volatile var aspect = "43"
    @Volatile var scan = 0.5f
    @Volatile var curve = 0f
    @Volatile var vig = 0f
    @Volatile var glow = 0f
    @Volatile var shift = 0f
    @Volatile var noise = 0f
    @Volatile var ghost = 0f
    @Volatile var bright = 1f
    @Volatile var contrast = 1f
    @Volatile var sat = 1f
    @Volatile var tint = 0

    fun loadFromPrefs() {
        filter = Prefs.str("filter", "smooth")
        aspect = Prefs.str("aspect", "43")
        scan = Prefs.int("scan_strength", 50) / 100f
        curve = Prefs.int("curve", 0) / 100f
        vig = Prefs.int("vignette", 0) / 100f
        glow = Prefs.int("glow", 0) / 100f
        shift = Prefs.int("rgbshift", 0) / 100f
        noise = Prefs.int("noise", 0) / 100f
        ghost = Prefs.int("ghost", 0) / 100f
        bright = Prefs.int("bright", 100) / 100f
        contrast = Prefs.int("contrast", 100) / 100f
        sat = Prefs.int("sat", 100) / 100f
        tint = when (Prefs.str("tint", "none")) {
            "bw" -> 1
            "sepia" -> 2
            "gameboy" -> 3
            "invert" -> 4
            "night" -> 5
            else -> 0
        }
    }

    private val TEX = 1024
    private val buf: ByteBuffer = ByteBuffer.allocateDirect(TEX * TEX * 4).order(ByteOrder.nativeOrder())
    private var prog = 0
    private val tex = IntArray(2)
    private var cur = 0
    private var sw = 1
    private var sh = 1
    private var fw = 0
    private var fh = 0
    private var appliedLinear = -1
    private val loc = HashMap<String, Int>()

    // x, y, u, v
    private val quad = floatArrayOf(
        -1f, -1f, 0f, 1f,
        1f, -1f, 1f, 1f,
        -1f, 1f, 0f, 0f,
        1f, 1f, 1f, 0f
    )
    private val quadBuf = ByteBuffer.allocateDirect(quad.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
        put(quad)
        position(0)
    }

    private val vs = """
        attribute vec2 aPos;
        attribute vec2 aTex;
        varying vec2 vTex;
        void main() {
            vTex = aTex;
            gl_Position = vec4(aPos, 0.0, 1.0);
        }
    """.trimIndent()

    private val fs = """
        #ifdef GL_FRAGMENT_PRECISION_HIGH
        precision highp float;
        #else
        precision mediump float;
        #endif
        varying vec2 vTex;
        uniform sampler2D uTex;
        uniform sampler2D uPrev;
        uniform vec2 uTexSize;
        uniform float uTexDim;
        uniform vec2 uScale;
        uniform int uMode;
        uniform int uTint;
        uniform float uScan;
        uniform float uCurve;
        uniform float uVig;
        uniform float uGlow;
        uniform float uShift;
        uniform float uNoise;
        uniform float uGhost;
        uniform float uBright;
        uniform float uContrast;
        uniform float uSat;
        uniform float uTime;

        vec3 fetch(vec2 p) { return texture2D(uTex, p / uTexDim).bgr; }
        vec3 fetchPrev(vec2 p) { return texture2D(uPrev, p / uTexDim).bgr; }

        void main() {
            vec2 t = vTex;
            if (uCurve > 0.0) {
                vec2 p = t * 2.0 - 1.0;
                p *= 1.0 + (p.yx * p.yx) * uCurve * 0.25;
                t = p * 0.5 + 0.5;
                if (t.x < 0.0 || t.x > 1.0 || t.y < 0.0 || t.y > 1.0) {
                    gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
                    return;
                }
            }
            vec2 px = t * uTexSize;
            if (uMode == 2) {
                vec2 fl = floor(px);
                vec2 s = fract(px);
                vec2 range = 0.5 - 0.5 / uScale;
                vec2 cd = s - 0.5;
                vec2 f = (cd - clamp(cd, -range, range)) * uScale + 0.5;
                px = fl + f;
            }
            vec3 c = fetch(px);
            if (uShift > 0.0) {
                float d = uShift * 1.6;
                c.r = fetch(px + vec2(d, 0.0)).r;
                c.b = fetch(px - vec2(d, 0.0)).b;
            }
            if (uGlow > 0.0) {
                vec3 g = fetch(px + vec2(1.5, 0.0)) + fetch(px - vec2(1.5, 0.0))
                       + fetch(px + vec2(0.0, 1.5)) + fetch(px - vec2(0.0, 1.5));
                g *= 0.25;
                c += max(g - 0.35, 0.0) * uGlow * 1.3;
            }
            if (uGhost > 0.0) {
                c = mix(c, fetchPrev(px), uGhost * 0.6);
            }
            if (uMode == 3 || uMode == 4 || uMode == 6) {
                float d = abs(fract(px.y) - 0.5) * 2.0;
                float k = (uMode == 6) ? uScan * 0.6 : uScan * 0.9;
                c *= 1.0 - k * d * d;
            }
            if (uMode == 4) {
                float m = mod(gl_FragCoord.x, 3.0);
                vec3 mask = vec3(0.92);
                if (m < 1.0) mask.r = 1.05;
                else if (m < 2.0) mask.g = 1.05;
                else mask.b = 1.05;
                c *= mask;
            }
            if (uMode == 6) {
                float m = mod(gl_FragCoord.x, 3.0);
                vec3 mask = vec3(0.78);
                if (m < 1.0) mask.r = 1.25;
                else if (m < 2.0) mask.g = 1.25;
                else mask.b = 1.25;
                c *= mask;
            }
            if (uMode == 5) {
                vec2 g = fract(px);
                vec2 th = vec2(min(0.3, 1.0 / uScale.x), min(0.3, 1.0 / uScale.y));
                float ln = step(th.x, g.x) * step(th.y, g.y);
                c *= mix(0.50, 1.0, ln) * 1.10;
            }
            if (uVig > 0.0) {
                vec2 q = vTex * 2.0 - 1.0;
                c *= 1.0 - uVig * 0.45 * dot(q, q);
            }
            if (uNoise > 0.0) {
                float n = fract(sin(dot(gl_FragCoord.xy + uTime, vec2(12.9898, 78.233))) * 43758.5453);
                c += (n - 0.5) * uNoise * 0.3;
            }
            c = (c - 0.5) * uContrast + 0.5;
            c += uBright - 1.0;
            float l = dot(c, vec3(0.299, 0.587, 0.114));
            c = mix(vec3(l), c, uSat);
            if (uTint == 1) {
                c = vec3(l);
            } else if (uTint == 2) {
                c = vec3(dot(c, vec3(0.393, 0.769, 0.189)), dot(c, vec3(0.349, 0.686, 0.168)), dot(c, vec3(0.272, 0.534, 0.131)));
            } else if (uTint == 3) {
                float q = floor(clamp(l, 0.0, 0.999) * 4.0);
                if (q < 1.0) c = vec3(0.059, 0.220, 0.059);
                else if (q < 2.0) c = vec3(0.188, 0.384, 0.188);
                else if (q < 3.0) c = vec3(0.545, 0.675, 0.059);
                else c = vec3(0.608, 0.737, 0.059);
            } else if (uTint == 4) {
                c = 1.0 - c;
            } else if (uTint == 5) {
                c = vec3(l) * vec3(0.55, 0.78, 1.25);
            }
            gl_FragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
        }
    """.trimIndent()

    private fun compile(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) Log.e("Sonic3Port", "shader: " + GLES20.glGetShaderInfoLog(s))
        return s
    }

    private fun u(name: String): Int = loc.getOrPut(name) { GLES20.glGetUniformLocation(prog, name) }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, compile(GLES20.GL_VERTEX_SHADER, vs))
        GLES20.glAttachShader(prog, compile(GLES20.GL_FRAGMENT_SHADER, fs))
        GLES20.glLinkProgram(prog)
        loc.clear()
        GLES20.glGenTextures(2, tex, 0)
        for (i in 0..1) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[i])
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, TEX, TEX, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        }
        cur = 0
        appliedLinear = -1
        fw = 0
        fh = 0
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        sw = max(1, width)
        sh = max(1, height)
    }

    private fun viewportRect(): IntArray {
        val portrait = sh > sw
        val vw: Int
        val vh: Int
        when (aspect) {
            "stretch" -> {
                if (portrait) { vw = sw; vh = (sw * 0.8f).toInt() } else { vw = sw; vh = sh }
            }
            "integer" -> {
                val s = max(1, min(sw / fw, sh / fh))
                vw = fw * s
                vh = fh * s
            }
            else -> {
                val dar = if (aspect == "pixel") fw.toFloat() / fh else 4f / 3f
                if (sw.toFloat() / sh > dar) {
                    vh = sh
                    vw = (sh * dar).toInt()
                } else {
                    vw = sw
                    vh = (sw / dar).toInt()
                }
            }
        }
        val x = (sw - vw) / 2
        val y = if (portrait) sh - vh else (sh - vh) / 2  // origem do GL e embaixo
        return intArrayOf(x, y, vw, vh)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glViewport(0, 0, sw, sh)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        val r = Native.getFrame(buf, false)
        if (r != 0) {
            val w = r ushr 16
            val h = r and 0xFFFF
            if (w <= TEX && h <= TEX) {
                fw = w
                fh = h
                cur = 1 - cur
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[cur])
                buf.position(0)
                GLES20.glTexSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, fw, fh, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
            }
        }
        if (fw == 0 || fh == 0) return

        val f = filter
        val mode = when (f) { "sbilinear" -> 2; "scan" -> 3; "crt" -> 4; "lcd" -> 5; "trinitron" -> 6; else -> if (f == "smooth") 1 else 0 }
        val linear = if (mode == 1 || mode == 2 || mode == 4 || mode == 6) 1 else 0
        if (linear != appliedLinear) {
            val p = if (linear == 1) GLES20.GL_LINEAR else GLES20.GL_NEAREST
            for (i in 0..1) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[i])
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, p)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, p)
            }
            appliedLinear = linear
        }

        val vp = viewportRect()
        GLES20.glViewport(vp[0], vp[1], vp[2], vp[3])
        GLES20.glUseProgram(prog)
        val aPos = GLES20.glGetAttribLocation(prog, "aPos")
        val aTex = GLES20.glGetAttribLocation(prog, "aTex")
        quadBuf.position(0)
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 16, quadBuf)
        GLES20.glEnableVertexAttribArray(aPos)
        quadBuf.position(2)
        GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 16, quadBuf)
        GLES20.glEnableVertexAttribArray(aTex)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[cur])
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[1 - cur])
        GLES20.glUniform1i(u("uTex"), 0)
        GLES20.glUniform1i(u("uPrev"), 1)
        GLES20.glUniform2f(u("uTexSize"), fw.toFloat(), fh.toFloat())
        GLES20.glUniform1f(u("uTexDim"), TEX.toFloat())
        GLES20.glUniform2f(u("uScale"), max(1f, vp[2] / fw.toFloat()), max(1f, vp[3] / fh.toFloat()))
        GLES20.glUniform1i(u("uMode"), mode)
        GLES20.glUniform1i(u("uTint"), tint)
        GLES20.glUniform1f(u("uScan"), scan)
        GLES20.glUniform1f(u("uCurve"), curve)
        GLES20.glUniform1f(u("uVig"), vig)
        GLES20.glUniform1f(u("uGlow"), glow)
        GLES20.glUniform1f(u("uShift"), shift)
        GLES20.glUniform1f(u("uNoise"), noise)
        GLES20.glUniform1f(u("uGhost"), ghost)
        GLES20.glUniform1f(u("uBright"), bright)
        GLES20.glUniform1f(u("uContrast"), contrast)
        GLES20.glUniform1f(u("uSat"), sat)
        GLES20.glUniform1f(u("uTime"), ((System.nanoTime() / 1_000_000L) % 100000L) / 1000f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
    }
}
