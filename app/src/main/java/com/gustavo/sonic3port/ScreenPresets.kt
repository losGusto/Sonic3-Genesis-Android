package com.gustavo.sonic3port

import android.content.Context
import androidx.appcompat.app.AlertDialog

/** Predefinicoes de imagem: cada uma muda varias configuracoes de uma vez. */
object ScreenPresets {
    private val base: Map<String, Any> = mapOf(
        "filter" to "smooth", "scan_strength" to 50, "curve" to 0, "vignette" to 0,
        "glow" to 0, "rgbshift" to 0, "noise" to 0, "ghost" to 0,
        "bright" to 100, "contrast" to 100, "sat" to 100, "tint" to "none", "ntsc" to "disabled"
    )

    val presets: List<Pair<String, Map<String, Any>>> = listOf(
        "Padrão (suave)" to mapOf(),
        "Pixel nítido" to mapOf("filter" to "sbilinear"),
        "Cores vivas" to mapOf("filter" to "sbilinear", "sat" to 140, "contrast" to 110, "glow" to 15),
        "TV de tubo (CRT)" to mapOf(
            "filter" to "crt", "scan_strength" to 55, "curve" to 35, "vignette" to 30, "glow" to 25,
            "rgbshift" to 8, "noise" to 5, "ghost" to 15, "bright" to 105, "contrast" to 105, "sat" to 110
        ),
        "Fliperama" to mapOf(
            "filter" to "trinitron", "scan_strength" to 40, "curve" to 20, "vignette" to 15,
            "glow" to 35, "sat" to 120, "bright" to 105
        ),
        "LCD portátil" to mapOf("filter" to "lcd", "sat" to 95),
        "Game Boy (verde)" to mapOf("filter" to "lcd", "tint" to "gameboy"),
        "VHS retrô" to mapOf(
            "filter" to "smooth", "rgbshift" to 45, "noise" to 25, "ghost" to 35, "curve" to 15,
            "vignette" to 30, "sat" to 85, "contrast" to 95, "ntsc" to "composite"
        ),
        "Preto e branco" to mapOf("filter" to "crt", "tint" to "bw", "scan_strength" to 40, "vignette" to 20),
        "Sépia antigo" to mapOf(
            "filter" to "crt", "tint" to "sepia", "vignette" to 35, "noise" to 15, "curve" to 20
        ),
        "Noturno" to mapOf("filter" to "smooth", "tint" to "night", "bright" to 95, "vignette" to 20)
    )

    fun apply(index: Int) {
        val all = HashMap<String, Any>(base)
        all.putAll(presets[index].second)
        Prefs.putAll(all)
    }

    fun showPicker(ctx: Context, onDone: () -> Unit) {
        AlertDialog.Builder(ctx)
            .setTitle("Predefinições de imagem")
            .setItems(presets.map { it.first }.toTypedArray()) { _, which ->
                apply(which)
                onDone()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }
}
