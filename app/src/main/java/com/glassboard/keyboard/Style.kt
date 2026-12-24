package com.glassboard.keyboard

import android.content.Context
import android.content.res.Configuration

/** Colour presets shared by the keyboard and the settings screen. */
object Style {
    class Background(val name: String, val top: Long, val bottom: Long)

    /** Tint of the glass panel. "Нейтральный" is white in light mode and black in dark mode. */
    val BACKGROUNDS = listOf(
        Background("Нейтральный", 0L, 0L),
        Background("Аврора", 0xFF7DD3FCL, 0xFFA78BFAL),
        Background("Океан", 0xFF38BDF8L, 0xFF1E3A8AL),
        Background("Закат", 0xFFFDBA74L, 0xFFF472B6L),
        Background("Графит", 0xFF64748BL, 0xFF0F172AL),
        Background("Мята", 0xFF6EE7B7L, 0xFF0D9488L)
    )

    val ACCENTS: List<Pair<String, Long>> = listOf(
        "Синий" to 0xFF0A84FFL,
        "Зелёный" to 0xFF30D158L,
        "Оранжевый" to 0xFFFF9F0AL,
        "Розовый" to 0xFFFF375FL
    )

    fun isDark(ctx: Context): Boolean = when (Prefs.int(ctx, Prefs.THEME)) {
        1 -> false
        2 -> true
        else -> (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    }

    fun accent(ctx: Context): Int {
        val i = Prefs.int(ctx, Prefs.ACCENT).coerceIn(0, ACCENTS.size - 1)
        return ACCENTS[i].second.toInt()
    }

    fun withAlpha(argb: Long, alpha: Int): Int =
        ((argb and 0x00FFFFFFL) or (alpha.toLong() shl 24)).toInt()
}
