package com.glassboard.keyboard

import android.content.Context

/** User settings. One private file, read by both the keyboard and the app. */
object Prefs {
    // Appearance
    const val THEME = "theme"              // 0 system, 1 light, 2 dark
    const val BACKGROUND = "background"    // index into Style.BACKGROUNDS
    const val ACCENT = "accent"            // index into Style.ACCENTS (last = custom)
    const val ACCENT_HUE = "accent_hue"    // 0..359, used by the custom accent
    const val OPACITY = "opacity"          // 0..100 glass panel opacity
    const val BLUR = "blur"                // 0..100 background blur (Android 12+)

    // Keys
    const val KEY_HEIGHT = "key_height"    // dp, 36..60
    const val KEY_RADIUS = "key_radius"    // dp, 0..30
    const val KEY_GAP = "key_gap"          // dp, 0..8
    const val KEY_STYLE = "key_style"      // 0 glass, 1 solid, 2 outline, 3 iOS
    const val KEY_STROKE = "key_stroke"    // dp, 0..3
    const val KEY_HIGHLIGHT = "key_highlight" // 0..100 glass sheen strength
    const val KEY_FONT = "key_font"        // sp, 14..30
    const val TEXT_COLOR = "text_color"    // 0 auto, 1 light, 2 dark
    const val POPUP = "popup"              // letter preview bubble
    const val LONG_PRESS = "long_press"    // ms, 200..700
    const val NUMBER_ROW = "number_row"    // digits row above the letters
    const val ADAPTIVE = "adaptive_color"  // pick light or dark from the screen behind the keys
    const val LIQUID_GLASS = "liquid_glass" // static liquid glass material + system blur
    // Legacy key kept so old installs don't crash when reading prefs
    const val LIVE_GLASS = "live_glass"

    // Typing
    const val AUTO_CAP = "auto_cap"
    const val DOUBLE_SPACE = "double_space"
    const val SUGGEST = "suggest"
    const val AUTOCORRECT = "autocorrect"
    const val GLIDE = "glide"              // swipe-to-type
    const val LANGS = "langs"              // comma-separated enabled language codes
    const val RECENT = "recent_emoji"

    // Feedback
    const val HAPTIC = "haptic"            // ms, 0..30, 0 = off
    const val SOUND = "sound"              // key click on/off
    const val SOUND_VOLUME = "sound_volume" // 0..100

    private const val FILE = "glassboard_settings"

    private val defaults: Map<String, Any> = mapOf(
        THEME to 0,
        BACKGROUND to 0,
        ACCENT to 0,
        ACCENT_HUE to 210,
        OPACITY to 55,
        BLUR to 80,
        KEY_HEIGHT to 48,
        KEY_RADIUS to 12,
        KEY_GAP to 3,
        KEY_STYLE to 3,
        KEY_STROKE to 0,
        KEY_HIGHLIGHT to 70,
        KEY_FONT to 22,
        TEXT_COLOR to 0,
        POPUP to true,
        LONG_PRESS to 380,
        NUMBER_ROW to true,
        ADAPTIVE to false,
        LIQUID_GLASS to true,
        LIVE_GLASS to false,
        AUTO_CAP to true,
        DOUBLE_SPACE to true,
        SUGGEST to true,
        AUTOCORRECT to true,
        GLIDE to true,
        LANGS to "en,ru",
        RECENT to "",
        HAPTIC to 12,
        SOUND to true,
        SOUND_VOLUME to 70
    )

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun int(ctx: Context, key: String): Int = prefs(ctx).getInt(key, defaults[key] as Int)
    fun bool(ctx: Context, key: String): Boolean {
        // Migrate: if liquid_glass never set, treat old live_glass as a hint but default on
        if (key == LIQUID_GLASS && !prefs(ctx).contains(LIQUID_GLASS)) {
            return true
        }
        return prefs(ctx).getBoolean(key, defaults[key] as? Boolean ?: false)
    }
    fun str(ctx: Context, key: String): String = prefs(ctx).getString(key, defaults[key] as String) ?: ""
    fun setInt(ctx: Context, key: String, value: Int) = prefs(ctx).edit().putInt(key, value).apply()
    fun setBool(ctx: Context, key: String, value: Boolean) = prefs(ctx).edit().putBoolean(key, value).apply()
    fun setStr(ctx: Context, key: String, value: String) = prefs(ctx).edit().putString(key, value).apply()
}
