package com.glassboard.keyboard

import android.content.Context

/** User settings. Stored in one private file that both the keyboard and the app can read. */
object Prefs {
    const val THEME = "theme"            // 0 system, 1 light, 2 dark
    const val BACKGROUND = "background"  // index into Style.BACKGROUNDS
    const val ACCENT = "accent"          // index into Style.ACCENTS
    const val OPACITY = "opacity"        // 0..100, glass panel opacity
    const val BLUR = "blur"              // 0..100, background blur strength (Android 12+)
    const val KEY_HEIGHT = "key_height"  // 0 small, 1 medium, 2 large
    const val POPUP = "popup"            // letter preview bubble
    const val AUTO_CAP = "auto_cap"      // auto capitalisation after sentence end
    const val DOUBLE_SPACE = "double_space"
    const val HAPTIC = "haptic"          // 0..30 ms, 0 = off
    const val SOUND = "sound"            // system key click

    private const val FILE = "glassboard_settings"

    private val defaults: Map<String, Any> = mapOf(
        THEME to 0,
        BACKGROUND to 1,
        ACCENT to 0,
        OPACITY to 40,
        BLUR to 70,
        KEY_HEIGHT to 1,
        POPUP to true,
        AUTO_CAP to true,
        DOUBLE_SPACE to true,
        HAPTIC to 10,
        SOUND to false
    )

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun int(ctx: Context, key: String): Int = prefs(ctx).getInt(key, defaults[key] as Int)
    fun bool(ctx: Context, key: String): Boolean = prefs(ctx).getBoolean(key, defaults[key] as Boolean)
    fun setInt(ctx: Context, key: String, value: Int) = prefs(ctx).edit().putInt(key, value).apply()
    fun setBool(ctx: Context, key: String, value: Boolean) = prefs(ctx).edit().putBoolean(key, value).apply()
}
