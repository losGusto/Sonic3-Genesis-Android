package com.gustavo.sonic3port

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var listBox: LinearLayout
    private var pendingSk: Uri? = null

    private val pickS3 = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val sk = pendingSk
        pendingSk = null
        if (uri != null && sk != null) {
            toast("Juntando as ROMs...")
            thread {
                val r = RomLibrary.mergeLockOn(this, sk, uri)
                runOnUiThread { report(listOf(r)) }
            }
        }
    }

    private val pickSk = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pendingSk = uri
            toast("Agora escolha o Sonic 3 (2 MB)")
            pickS3.launch(arrayOf("*/*"))
        }
    }

    private val pickRoms = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            toast("Importando...")
            thread {
                val results = uris.map { RomLibrary.import(this, it) }
                runOnUiThread { report(results) }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(18), dp(40), dp(18), dp(24))
        scroll.addView(col)
        setContentView(scroll)

        col.addView(TextView(this).apply {
            text = "SONIC 3 PORT"
            textSize = 30f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFC400.toInt())
        })
        col.addView(TextView(this).apply {
            text = "Mega Drive / Genesis no seu celular"
            textSize = 14f
            setTextColor(0xFFB8C4E6.toInt())
            setPadding(0, 0, 0, dp(18))
        })

        col.addView(bigButton("Adicionar ROM", 0xFF2F6BFF.toInt()) { pickRoms.launch(arrayOf("*/*")) })
        col.addView(bigButton("Juntar Sonic & Knuckles + Sonic 3 (2 ROMs)", 0xFF1B2C66.toInt()) {
            toast("Primeiro escolha o Sonic & Knuckles (2 MB)")
            pickSk.launch(arrayOf("*/*"))
        })
        col.addView(bigButton("Configurações", 0xFF1B2C66.toInt()) {
            startActivity(Intent(this, SettingsActivity::class.java))
        })

        col.addView(TextView(this).apply {
            text = "Suas ROMs"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(0, dp(22), 0, dp(8))
        })
        listBox = LinearLayout(this)
        listBox.orientation = LinearLayout.VERTICAL
        col.addView(listBox)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun bigButton(label: String, color: Int, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = label
        b.isAllCaps = false
        b.textSize = 15f
        b.setTextColor(Color.WHITE)
        val bg = GradientDrawable()
        bg.cornerRadius = dp(14).toFloat()
        bg.setColor(color)
        b.background = bg
        val lp = LinearLayout.LayoutParams(-1, dp(54))
        lp.bottomMargin = dp(10)
        b.layoutParams = lp
        b.setOnClickListener { onClick() }
        return b
    }

    private fun report(results: List<ImportResult>) {
        val ok = results.count { it.entry != null }
        val err = results.firstOrNull { it.error != null }?.error
        if (ok > 0) toast(if (ok == 1) "ROM adicionada" else "$ok ROMs adicionadas")
        if (err != null) {
            AlertDialog.Builder(this).setTitle("Aviso").setMessage(err).setPositiveButton("OK", null).show()
        }
        refresh()
    }

    private fun refresh() {
        listBox.removeAllViews()
        val roms = RomLibrary.list(this)
        if (roms.isEmpty()) {
            listBox.addView(TextView(this).apply {
                text = "Nenhuma ROM ainda. Toque em \"Adicionar ROM\" e escolha o seu arquivo de Sonic 3 (.md, .bin, .gen ou .zip). Funciona com qualquer versão: Sonic 3, Sonic & Knuckles, Sonic 3 & Knuckles, e as versões de outras regiões."
                textSize = 14f
                setTextColor(0xFFB8C4E6.toInt())
            })
            return
        }
        for (r in roms) {
            val card = LinearLayout(this)
            card.orientation = LinearLayout.VERTICAL
            card.setPadding(dp(16), dp(14), dp(16), dp(14))
            val bg = GradientDrawable()
            bg.cornerRadius = dp(14).toFloat()
            bg.setColor(0xFF13204A.toInt())
            card.background = bg
            val lp = LinearLayout.LayoutParams(-1, -2)
            lp.bottomMargin = dp(10)
            card.layoutParams = lp
            card.addView(TextView(this).apply {
                text = r.title
                textSize = 17f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
            })
            card.addView(TextView(this).apply {
                text = r.subtitle
                textSize = 12f
                setTextColor(0xFF9FB0DA.toInt())
                setPadding(0, dp(4), 0, 0)
            })
            card.setOnClickListener { openRom(r) }
            listBox.addView(card)
        }
    }

    private fun openRom(r: RomEntry) {
        val auto = java.io.File(java.io.File(filesDir, "states"), "${r.id}.auto").exists()
        val items = ArrayList<String>()
        val actions = ArrayList<() -> Unit>()
        items.add("Jogar (do início)")
        actions.add { startGame(r, false) }
        if (auto) {
            items.add("Continuar de onde parei")
            actions.add { startGame(r, true) }
        }
        items.add("Apagar esta ROM e os saves")
        actions.add {
            AlertDialog.Builder(this)
                .setTitle("Apagar?")
                .setMessage("Isso apaga a ROM importada e todos os saves e estados dela.")
                .setPositiveButton("Apagar") { _, _ ->
                    RomLibrary.remove(this, r)
                    refresh()
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
        AlertDialog.Builder(this)
            .setTitle(r.title)
            .setItems(items.toTypedArray()) { _, which -> actions[which]() }
            .show()
    }

    private fun startGame(r: RomEntry, resume: Boolean) {
        val i = Intent(this, GameActivity::class.java)
        i.putExtra("rom_id", r.id)
        i.putExtra("resume", resume)
        startActivity(i)
    }
}
