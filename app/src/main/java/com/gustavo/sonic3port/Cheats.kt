package com.gustavo.sonic3port

data class Cheat(val name: String, val code: String, var enabled: Boolean)

object CheatsStore {
    fun load(romId: String): MutableList<Cheat> {
        val s = Prefs.str("cheats_$romId", "")
        val out = ArrayList<Cheat>()
        for (line in s.split("\n")) {
            if (line.isBlank()) continue
            val p = line.split("|")
            if (p.size >= 3) out.add(Cheat(p[1], p[2], p[0] == "1"))
        }
        return out
    }

    fun save(romId: String, list: List<Cheat>) {
        Prefs.put("cheats_$romId", list.joinToString("\n") {
            (if (it.enabled) "1" else "0") + "|" + it.name.replace("|", " ").replace("\n", " ") + "|" + it.code.replace("|", " ").replace("\n", " ")
        })
    }

    /** Chamar na thread do emulador. */
    fun apply(list: List<Cheat>) {
        Native.cheatReset()
        list.forEachIndexed { i, c -> Native.cheatSet(i, c.enabled, c.code) }
    }
}
