package com.gustavo.sonic3port

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager

object Prefs {
    private lateinit var sp: SharedPreferences

    fun init(c: Context) {
        sp = PreferenceManager.getDefaultSharedPreferences(c.applicationContext)
    }

    fun str(k: String, d: String): String = sp.getString(k, d) ?: d
    fun int(k: String, d: Int): Int = try { sp.getInt(k, d) } catch (e: ClassCastException) { d }
    fun bool(k: String, d: Boolean): Boolean = try { sp.getBoolean(k, d) } catch (e: ClassCastException) { d }
    fun put(k: String, v: String) { sp.edit().putString(k, v).apply() }
    fun remove(k: String) { sp.edit().remove(k).apply() }

    fun putAll(values: Map<String, Any>) {
        val e = sp.edit()
        for ((k, v) in values) {
            when (v) {
                is String -> e.putString(k, v)
                is Int -> e.putInt(k, v)
                is Boolean -> e.putBoolean(k, v)
            }
        }
        e.apply()
    }
}
