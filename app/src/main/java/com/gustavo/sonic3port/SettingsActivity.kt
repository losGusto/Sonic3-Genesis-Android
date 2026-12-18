package com.gustavo.sonic3port

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat

class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.title = "Configurações"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(android.R.id.content, SettingsFragment())
                .commit()
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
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
}
