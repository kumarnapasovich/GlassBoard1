package com.glassboard.keyboard

import android.content.Context

/** User settings. One private file, read by both the keyboard and the app. */
object Prefs {
    const val THEME = "theme"              // 0 system, 1 light, 2 dark
    const val BACKGROUND = "background"    // index into Style.BACKGROUNDS
    const val ACCENT = "accent"            // index into Style.ACCENTS
    const val OPACITY = "opacity"          // 0..100 glass panel opacity
    const val BLUR = "blur"                // 0..100 background blur (Android 12+)
    const val KEY_HEIGHT = "key_height"    // 0 small, 1 medium, 2 large
    const val KEY_STYLE = "key_style"      // 0 glass, 1 solid, 2 outline
    const val KEY_SHAPE = "key_shape"      // 0 rounded, 1 capsule, 2 square
    const val KEY_FONT = "key_font"        // sp for letters
    const val POPUP = "popup"              // letter preview bubble
    const val AUTO_CAP = "auto_cap"        // capitalise after sentence end
    const val DOUBLE_SPACE = "double_space"
    const val SUGGEST = "suggest"          // word suggestion bar
    const val AUTOCORRECT = "autocorrect"  // fix a typo when the space is typed
    const val LANGS = "langs"              // comma-separated enabled language codes
    const val RECENT = "recent_emoji"      // space-separated recent emoji
    const val HAPTIC = "haptic"            // 0..30 ms, 0 = off
    const val SOUND = "sound"              // key click sound

    private const val FILE = "glassboard_settings"

    private val defaults: Map<String, Any> = mapOf(
        THEME to 0,
        BACKGROUND to 1,
        ACCENT to 0,
        OPACITY to 40,
        BLUR to 70,
        KEY_HEIGHT to 1,
        KEY_STYLE to 0,
        KEY_SHAPE to 0,
        KEY_FONT to 22,
        POPUP to true,
        AUTO_CAP to true,
        DOUBLE_SPACE to true,
        SUGGEST to true,
        AUTOCORRECT to true,
        LANGS to "en,ru,pl",
        RECENT to "",
        HAPTIC to 10,
        SOUND to true
    )

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun int(ctx: Context, key: String): Int = prefs(ctx).getInt(key, defaults[key] as Int)
    fun bool(ctx: Context, key: String): Boolean = prefs(ctx).getBoolean(key, defaults[key] as Boolean)
    fun str(ctx: Context, key: String): String = prefs(ctx).getString(key, defaults[key] as String) ?: ""
    fun setInt(ctx: Context, key: String, value: Int) = prefs(ctx).edit().putInt(key, value).apply()
    fun setBool(ctx: Context, key: String, value: Boolean) = prefs(ctx).edit().putBoolean(key, value).apply()
    fun setStr(ctx: Context, key: String, value: String) = prefs(ctx).edit().putString(key, value).apply()
}
