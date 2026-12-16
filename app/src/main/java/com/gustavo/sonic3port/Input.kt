package com.gustavo.sonic3port

import android.content.Context
import android.view.KeyEvent
import androidx.appcompat.app.AlertDialog

/** Botoes do Mega Drive (bits proprios do app). */
object Btn {
    const val UP = 1
    const val DOWN = 2
    const val LEFT = 4
    const val RIGHT = 8
    const val A = 16
    const val B = 32
    const val C = 64
    const val X = 128
    const val Y = 256
    const val Z = 512
    const val START = 1024
    const val MODE = 2048
}

fun Int.has(b: Int): Boolean = (this and b) != 0

/**
 * Converte para a mascara "joypad" do libretro, na ordem que o Genesis Plus GX espera:
 * MD A <- Y(1), MD B <- B(0), MD C <- A(8), MD X <- L(10), MD Y <- X(9), MD Z <- R(11).
 */
fun toLibretro(m: Int): Int {
    var r = 0
    if (m.has(Btn.UP)) r = r or (1 shl 4)
    if (m.has(Btn.DOWN)) r = r or (1 shl 5)
    if (m.has(Btn.LEFT)) r = r or (1 shl 6)
    if (m.has(Btn.RIGHT)) r = r or (1 shl 7)
    if (m.has(Btn.B)) r = r or (1 shl 0)
    if (m.has(Btn.A)) r = r or (1 shl 1)
    if (m.has(Btn.C)) r = r or (1 shl 8)
    if (m.has(Btn.X)) r = r or (1 shl 10)
    if (m.has(Btn.Y)) r = r or (1 shl 9)
    if (m.has(Btn.Z)) r = r or (1 shl 11)
    if (m.has(Btn.START)) r = r or (1 shl 3)
    if (m.has(Btn.MODE)) r = r or (1 shl 2)
    return r
}

object PadMapping {
    private val defaults: Map<Int, Int> = mapOf(
        KeyEvent.KEYCODE_DPAD_UP to Btn.UP,
        KeyEvent.KEYCODE_DPAD_DOWN to Btn.DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT to Btn.LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT to Btn.RIGHT,
        KeyEvent.KEYCODE_BUTTON_X to Btn.A,
        KeyEvent.KEYCODE_BUTTON_A to Btn.B,
        KeyEvent.KEYCODE_BUTTON_B to Btn.C,
        KeyEvent.KEYCODE_BUTTON_Y to Btn.X,
        KeyEvent.KEYCODE_BUTTON_L1 to Btn.Y,
        KeyEvent.KEYCODE_BUTTON_R1 to Btn.Z,
        KeyEvent.KEYCODE_BUTTON_START to Btn.START,
        KeyEvent.KEYCODE_BUTTON_SELECT to Btn.MODE,
        // teclado
        KeyEvent.KEYCODE_W to Btn.UP,
        KeyEvent.KEYCODE_S to Btn.DOWN,
        KeyEvent.KEYCODE_A to Btn.LEFT,
        KeyEvent.KEYCODE_D to Btn.RIGHT,
        KeyEvent.KEYCODE_J to Btn.A,
        KeyEvent.KEYCODE_K to Btn.B,
        KeyEvent.KEYCODE_L to Btn.C,
        KeyEvent.KEYCODE_U to Btn.X,
        KeyEvent.KEYCODE_I to Btn.Y,
        KeyEvent.KEYCODE_O to Btn.Z,
        KeyEvent.KEYCODE_ENTER to Btn.START,
        KeyEvent.KEYCODE_TAB to Btn.MODE
    )

    @Volatile
    var map: Map<Int, Int> = defaults
        private set

    fun load() {
        val s = Prefs.str("pad_map", "")
        if (s.isBlank()) { map = defaults; return }
        val m = HashMap<Int, Int>()
        for (part in s.split(",")) {
            val p = part.split(":")
            if (p.size != 2) continue
            val k = p[0].toIntOrNull() ?: continue
            val v = p[1].toIntOrNull() ?: continue
            m[k] = v
        }
        map = if (m.isEmpty()) defaults else m
    }

    private fun save(m: Map<Int, Int>) {
        Prefs.put("pad_map", m.entries.joinToString(",") { "${it.key}:${it.value}" })
        map = m
    }

    fun showRemap(ctx: Context) {
        val order = listOf(
            "A" to Btn.A, "B" to Btn.B, "C" to Btn.C,
            "X" to Btn.X, "Y" to Btn.Y, "Z" to Btn.Z,
            "START" to Btn.START, "MODE" to Btn.MODE
        )
        val m = HashMap<Int, Int>(map)
        fun ask(i: Int) {
            if (i >= order.size) {
                save(m)
                ctx.toast("Mapeamento salvo")
                return
            }
            val name = order[i].first
            val bit = order[i].second
            val dlg = AlertDialog.Builder(ctx)
                .setTitle("Mapear controle (${i + 1}/${order.size})")
                .setMessage("Aperte o botão do controle que será o $name.\n\nVoltar do aparelho = pular este botão.")
                .setNegativeButton("Cancelar", null)
                .create()
            dlg.setOnKeyListener { d, code, ev ->
                if (ev.action == KeyEvent.ACTION_DOWN) {
                    if (code != KeyEvent.KEYCODE_BACK) {
                        val it = m.entries.iterator()
                        while (it.hasNext()) if (it.next().value == bit) it.remove()
                        m[code] = bit
                    }
                    d.dismiss()
                    ask(i + 1)
                    true
                } else true
            }
            dlg.show()
        }
        ask(0)
    }
}
