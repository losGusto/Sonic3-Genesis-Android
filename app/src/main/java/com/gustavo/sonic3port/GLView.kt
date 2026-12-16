package com.gustavo.sonic3port

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.util.Log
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
}

class GameRenderer : GLSurfaceView.Renderer {
    @Volatile var filter = "smooth"
    @Volatile var aspect = "43"
    @Volatile var scan = 0.5f

    private val buf: ByteBuffer = ByteBuffer.allocateDirect(1024 * 512 * 4).order(ByteOrder.nativeOrder())
    private var prog = 0
    private var tex = 0
    private var sw = 1
    private var sh = 1
    private var fw = 0
    private var fh = 0
    private var aPos = 0
    private var aTex = 0
    private var uTex = 0
    private var uUv = 0
    private var uTexSize = 0
    private var uMode = 0
    private var uScan = 0
    private var appliedLinear = -1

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
        precision mediump float;
        varying vec2 vTex;
        uniform sampler2D uTex;
        uniform vec2 uUv;
        uniform vec2 uTexSize;
        uniform int uMode;
        uniform float uScan;
        void main() {
            vec3 c = texture2D(uTex, vTex * uUv).bgr;
            if (uMode >= 2) {
                float f = fract(vTex.y * uTexSize.y);
                float d = abs(f - 0.5) * 2.0;
                c *= 1.0 - uScan * d * d;
            }
            if (uMode == 3) {
                vec2 p = vTex * 2.0 - 1.0;
                c *= 1.0 - 0.18 * dot(p, p);
                float m = mod(gl_FragCoord.x, 3.0);
                vec3 mask = vec3(0.92);
                if (m < 1.0) mask.r = 1.04;
                else if (m < 2.0) mask.g = 1.04;
                else mask.b = 1.04;
                c *= mask;
            }
            gl_FragColor = vec4(c, 1.0);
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

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, compile(GLES20.GL_VERTEX_SHADER, vs))
        GLES20.glAttachShader(prog, compile(GLES20.GL_FRAGMENT_SHADER, fs))
        GLES20.glLinkProgram(prog)
        aPos = GLES20.glGetAttribLocation(prog, "aPos")
        aTex = GLES20.glGetAttribLocation(prog, "aTex")
        uTex = GLES20.glGetUniformLocation(prog, "uTex")
        uUv = GLES20.glGetUniformLocation(prog, "uUv")
        uTexSize = GLES20.glGetUniformLocation(prog, "uTexSize")
        uMode = GLES20.glGetUniformLocation(prog, "uMode")
        uScan = GLES20.glGetUniformLocation(prog, "uScan")
        val t = IntArray(1)
        GLES20.glGenTextures(1, t, 0)
        tex = t[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, 512, 512, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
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

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        val r = Native.getFrame(buf, false)
        if (r != 0) {
            val w = r ushr 16
            val h = r and 0xFFFF
            if (w <= 512 && h <= 512) {
                fw = w
                fh = h
                buf.position(0)
                GLES20.glTexSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, fw, fh, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
            }
        }
        if (fw == 0 || fh == 0) return

        val f = filter
        val mode = when (f) { "scan" -> 2; "crt" -> 3; else -> 0 }
        val linear = if (f == "smooth" || f == "crt") 1 else 0
        if (linear != appliedLinear) {
            val p = if (linear == 1) GLES20.GL_LINEAR else GLES20.GL_NEAREST
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, p)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, p)
            appliedLinear = linear
        }

        val vp = viewportRect()
        GLES20.glViewport(vp[0], vp[1], vp[2], vp[3])
        GLES20.glUseProgram(prog)
        quadBuf.position(0)
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 16, quadBuf)
        GLES20.glEnableVertexAttribArray(aPos)
        quadBuf.position(2)
        GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 16, quadBuf)
        GLES20.glEnableVertexAttribArray(aTex)
        GLES20.glUniform1i(uTex, 0)
        GLES20.glUniform2f(uUv, fw / 512f, fh / 512f)
        GLES20.glUniform2f(uTexSize, fw.toFloat(), fh.toFloat())
        GLES20.glUniform1i(uMode, mode)
        GLES20.glUniform1f(uScan, scan * 0.8f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }
}
