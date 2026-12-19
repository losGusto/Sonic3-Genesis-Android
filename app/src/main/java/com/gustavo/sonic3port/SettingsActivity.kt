package com.gustavo.sonic3port

import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat

class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(14), dp(16), dp(18), dp(10))
        val back = UiKit.pill(this, "←", false)
        back.setOnClickListener { finish() }
        bar.addView(back, LinearLayout.LayoutParams(-2, -2))
        val title = TextView(this)
        title.text = "Configurações"
        title.textSize = 22f
        title.typeface = Typeface.DEFAULT_BOLD
        title.setTextColor(UiKit.GOLD)
        title.setPadding(dp(14), 0, 0, 0)
        bar.addView(title, LinearLayout.LayoutParams(-2, -2))
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))

        val container = FrameLayout(this)
        container.id = View.generateViewId()
        root.addView(container, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(container.id, SettingsFragment())
                .commit()
        }
    }
}

class SettingsFragment : PreferenceFragmentCompat() {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.preferences, rootKey)
        findPreference<Preference>("remap")?.setOnPreferenceClickListener {
            PadMapping.showRemap(requireContext())
            true
        }
        findPreference<Preference>("preset")?.setOnPreferenceClickListener {
            ScreenPresets.showPicker(requireContext()) {
                requireContext().toast("Predefinição aplicada")
                requireActivity().recreate()
            }
            true
        }
        findPreference<Preference>("reset_layout")?.setOnPreferenceClickListener {
            Prefs.remove("layout_land2")
            Prefs.remove("layout_port2")
            requireContext().toast("Botões restaurados")
            true
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val ctx = requireContext()
        (view as? ViewGroup)?.setPadding(ctx.dp(12), 0, ctx.dp(12), ctx.dp(14))
        listView.background = UiKit.rounded(ctx, 0xCC13204A.toInt(), 22f, UiKit.STROKE, 1f)
        listView.clipToOutline = true
        listView.clipToPadding = false
        listView.setPadding(0, ctx.dp(8), 0, ctx.dp(8))
    }
}
