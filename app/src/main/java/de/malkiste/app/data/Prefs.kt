package de.malkiste.app.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.malkiste.app.engine.FillPattern
import de.malkiste.app.engine.Tool

enum class ThemeMode(val label: String) { AUTO("Automatisch"), LIGHT("Hell"), DARK("Dunkel") }

/** Einstellungen, die über den Neustart hinaus gelten. */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("malkiste", Context.MODE_PRIVATE)
    private fun edit(f: android.content.SharedPreferences.Editor.() -> Unit) = sp.edit().apply(f).apply()

    private var themeS by mutableStateOf(ThemeMode.entries[sp.getInt("theme", 0)])
    var theme get() = themeS; set(v) { themeS = v; edit { putInt("theme", v.ordinal) } }

    private var stylusS by mutableStateOf(sp.getBoolean("stylusOnly", false))
    var stylusOnly get() = stylusS; set(v) { stylusS = v; edit { putBoolean("stylusOnly", v) } }
    /** Wurde „Nur Stift“ schon einmal von selbst eingeschaltet? */
    var stylusKnown get() = sp.getBoolean("stylusKnown", false); set(v) = edit { putBoolean("stylusKnown", v) }

    private var snapS by mutableStateOf(sp.getBoolean("snapping", true))
    var snapping get() = snapS; set(v) { snapS = v; edit { putBoolean("snapping", v) } }

    private var toolS by mutableStateOf(Tool.entries[sp.getInt("tool", Tool.FELT.ordinal)])
    var tool get() = toolS; set(v) { toolS = v; if (v.draws || v == Tool.BUCKET) edit { putInt("tool", v.ordinal) } }

    private var colorS by mutableStateOf(sp.getInt("color", 0xFF161D1D.toInt()))
    var color get() = colorS; set(v) { colorS = v; edit { putInt("color", v) } }

    private var patternS by mutableStateOf(FillPattern.entries[sp.getInt("pattern", 0)])
    var pattern get() = patternS; set(v) { patternS = v; edit { putInt("pattern", v.ordinal) } }

    private val sizes = mutableStateMapOf<Tool, Float>().apply { Tool.entries.forEach { put(it, sp.getFloat("size_${it.name}", .42f)) } }
    fun size(t: Tool) = sizes[t] ?: .42f
    fun setSize(t: Tool, v: Float) { sizes[t] = v; edit { putFloat("size_${t.name}", v) } }

    /** Die fünf Stifte in der Seitenleiste. */
    private var railS by mutableStateOf(
        sp.getString("rail", null)?.split(",")?.mapNotNull { n -> Tool.entries.firstOrNull { it.name == n && it.isPen } }?.distinct()?.takeIf { it.size == 5 }
            ?: listOf(Tool.PENCIL, Tool.BRUSH, Tool.FELT, Tool.CRAYON, Tool.SPRAY),
    )
    var rail get() = railS; set(v) { railS = v; edit { putString("rail", v.joinToString(",") { it.name }) } }

    /** Zuletzt benutzte Farben, neueste zuerst. */
    private var recentS by mutableStateOf(sp.getString("recent", null)?.split(",")?.mapNotNull { it.toIntOrNull() } ?: emptyList())
    val recent get() = recentS
    fun used(c: Int) { if (recentS.firstOrNull() != c) { recentS = (listOf(c) + (recentS - c)).take(8); edit { putString("recent", recentS.joinToString(",")) } } }

    /** Wurde schon gezeigt, dass Stifte lange gedrückt werden können? */
    var holdShown get() = sp.getBoolean("holdShown", false); set(v) = edit { putBoolean("holdShown", v) }

    private var favS by mutableStateOf(
        sp.getString("favorites", null)?.split(",")?.mapNotNull { it.toIntOrNull() }
            ?: listOf(0xFFF2545B, 0xFFFF8A3D, 0xFFFFC83D, 0xFF4BB58B, 0xFF6CC7F2, 0xFF4C7DF0, 0xFF7A5AF0, 0xFFF59DB0, 0xFF8A5A3B).map { it.toInt() },
    )
    var favorites get() = favS; set(v) { favS = v; edit { putString("favorites", v.joinToString(",")) } }
}
