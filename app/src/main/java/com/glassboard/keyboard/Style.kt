package com.glassboard.keyboard

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import kotlin.math.max
import kotlin.math.min

/** Presets and colour maths shared by the keyboard and the settings preview. */
object Style {
    class Background(val name: String, val top: Long, val bottom: Long)

    /** Panel tint. "Нейтральный" is white in light mode and black in dark mode. */
    val BACKGROUNDS = listOf(
        Background("Нейтральный", 0L, 0L),
        Background("Аврора", 0xFF7DD3FCL, 0xFFA78BFAL),
        Background("Океан", 0xFF38BDF8L, 0xFF1E3A8AL),
        Background("Закат", 0xFFFDBA74L, 0xFFF472B6L),
        Background("Графит", 0xFF64748BL, 0xFF0F172AL),
        Background("Мята", 0xFF6EE7B7L, 0xFF0D9488L)
    )

    /** The last entry is the custom colour, set with a hue slider. */
    val ACCENT_NAMES = listOf("Синий", "Зелёный", "Оранжевый", "Розовый", "Свой")
    private val ACCENT_COLORS = listOf(0xFF0A84FFL, 0xFF30D158L, 0xFFFF9F0AL, 0xFFFF375FL)

    fun isDark(ctx: Context): Boolean = when (Prefs.int(ctx, Prefs.THEME)) {
        1 -> false
        2 -> true
        else -> (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    }

    fun accent(ctx: Context): Int {
        val i = Prefs.int(ctx, Prefs.ACCENT).coerceIn(0, ACCENT_NAMES.size - 1)
        if (i == ACCENT_NAMES.size - 1) {
            return Color.HSVToColor(floatArrayOf(Prefs.int(ctx, Prefs.ACCENT_HUE).toFloat(), 0.72f, 1f))
        }
        return ACCENT_COLORS[i].toInt()
    }

    /** Preview colour of an accent chip. */
    fun accentPreview(ctx: Context, index: Int): Int {
        if (index == ACCENT_NAMES.size - 1) {
            return Color.HSVToColor(floatArrayOf(Prefs.int(ctx, Prefs.ACCENT_HUE).toFloat(), 0.72f, 1f))
        }
        return ACCENT_COLORS[index].toInt()
    }

    fun withAlpha(argb: Int, alpha: Int): Int = (argb and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    /** [fg] (with its own alpha) drawn over an opaque [bg]. */
    fun blend(fg: Int, bg: Int): Int {
        val a = Color.alpha(fg) / 255f
        val r = Color.red(fg) * a + Color.red(bg) * (1 - a)
        val g = Color.green(fg) * a + Color.green(bg) * (1 - a)
        val b = Color.blue(fg) * a + Color.blue(bg) * (1 - a)
        return Color.rgb(r.toInt(), g.toInt(), b.toInt())
    }

    /** Perceived brightness, 0..255. */
    fun luminance(argb: Int): Double =
        0.2126 * Color.red(argb) + 0.7152 * Color.green(argb) + 0.0722 * Color.blue(argb)

    /** WCAG relative luminance, used to keep labels readable over tinted glass. */
    private fun linear(channel: Int): Double {
        val value = channel / 255.0
        return if (value <= 0.04045) value / 12.92 else Math.pow((value + 0.055) / 1.055, 2.4)
    }

    fun relativeLuminance(color: Int): Double =
        0.2126 * linear(Color.red(color)) +
            0.7152 * linear(Color.green(color)) +
            0.0722 * linear(Color.blue(color))

    fun contrastRatio(first: Int, second: Int): Double {
        val a = relativeLuminance(first)
        val b = relativeLuminance(second)
        return (max(a, b) + 0.05) / (min(a, b) + 0.05)
    }
}

/** All appearance numbers, read once from settings and converted to pixels. */
class Look(ctx: Context) {
    private val density = ctx.resources.displayMetrics.density
    fun dp(v: Int): Int = (v * density).toInt()
    fun dpF(v: Int): Float = v * density

    /** Live lens: adaptive mode, the switch on and Android 13 or newer. */
    val liveGlass = Prefs.bool(ctx, Prefs.LIVE_GLASS) && Prefs.bool(ctx, Prefs.ADAPTIVE) &&
        android.os.Build.VERSION.SDK_INT >= 33

    /** Edge glow colour: the colour of the app behind the keys when adaptive, otherwise the accent. */
    val edgeColor: Int = run {
        val sampledTint = ScreenProbe.tint
        if (Prefs.bool(ctx, Prefs.ADAPTIVE) && sampledTint != 0) sampledTint else accent
    }

    val dark = run {
        val sampled = ScreenProbe.dark
        if (Prefs.bool(ctx, Prefs.ADAPTIVE) && sampled != null) sampled else Style.isDark(ctx)
    }
    val keyHeight = Prefs.int(ctx, Prefs.KEY_HEIGHT)
    val radius = Prefs.int(ctx, Prefs.KEY_RADIUS)
    val gap = Prefs.int(ctx, Prefs.KEY_GAP)
    val keyStyle = Prefs.int(ctx, Prefs.KEY_STYLE)
    val strokeDp = Prefs.int(ctx, Prefs.KEY_STROKE)
    val highlight = Prefs.int(ctx, Prefs.KEY_HIGHLIGHT)
    val font = Prefs.int(ctx, Prefs.KEY_FONT).toFloat()
    val accent = Style.accent(ctx)
    val panelTop: Int
    val panelBottom: Int
    /** Letter colour: chosen by the user, or picked automatically for contrast. */
    val textColor: Int

    init {
        val presets = Style.BACKGROUNDS
        val preset = presets[Prefs.int(ctx, Prefs.BACKGROUND).coerceIn(0, presets.size - 1)]
        // Neutral panel uses the iOS keyboard greys.
        val neutral = if (dark) Color.rgb(0x2C, 0x2C, 0x2E) else Color.rgb(0xD1, 0xD3, 0xD9)
        val alpha = Prefs.int(ctx, Prefs.OPACITY) * 255 / 100
        val top = if (preset.top == 0L) neutral else preset.top.toInt()
        val bottom = if (preset.top == 0L) neutral else preset.bottom.toInt()
        panelTop = Style.withAlpha(top, alpha)
        panelBottom = Style.withAlpha(bottom, alpha)

        // Estimate the actual glass surface from the sampled app tint when adaptive mode is on.
        // Contrast is evaluated against the key face rather than the panel alone.
        val assumedApp = if (dark) Color.BLACK else Color.WHITE
        val backdrop = if (Prefs.bool(ctx, Prefs.ADAPTIVE) && ScreenProbe.tint != 0) {
            ScreenProbe.tint
        } else assumedApp
        val panelSurface = Style.blend(panelTop, backdrop)
        val keyRaw = if (dark) Color.argb(0x66, 255, 255, 255) else Color.argb(0xD9, 255, 255, 255)
        val keySurface = Style.blend(keyRaw, panelSurface)
        val darkInk = Color.rgb(0x18, 0x1A, 0x20)
        val lightInk = Color.WHITE
        textColor = when (Prefs.int(ctx, Prefs.TEXT_COLOR)) {
            1 -> lightInk
            2 -> darkInk
            else -> if (Style.contrastRatio(darkInk, keySurface) >=
                Style.contrastRatio(lightInk, keySurface)
            ) darkInk else lightInk
        }
    }
}

/** Builds the panel, key and icon drawables from a [Look]. */
class KeyFactory(val look: Look) {

    fun panel(): Drawable {
        if (look.liveGlass) {
            ScreenProbe.snapshot?.let { snap ->
                try {
                    return LiveGlassDrawable(look, snap)
                } catch (_: Exception) {
                    // Shader failed to compile: fall back to the plain panel.
                }
            }
        }
        val r = look.dpF(28)
        val radii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        val glass = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(look.panelTop, look.panelBottom)
        ).apply {
            cornerRadii = radii
            setStroke(look.dp(1), Style.withAlpha(look.edgeColor, 0x90))
        }
        val sheen = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.argb(0x33, 255, 255, 255), Color.argb(0, 255, 255, 255))
        ).apply { cornerRadii = radii }
        val glow = GradientDrawable(
            GradientDrawable.Orientation.BOTTOM_TOP,
            intArrayOf(Style.withAlpha(look.edgeColor, 0x55), Color.TRANSPARENT)
        ).apply { cornerRadii = radii }
        return LayerDrawable(arrayOf<Drawable>(glass, sheen, glow))
    }

    /** Key background with gap inset built in, so the whole cell stays touchable. */
    fun key(action: Boolean, special: Boolean): Drawable {
        val l = look
        val radius = min(l.dpF(l.radius), l.dpF(l.keyHeight - 2 * l.gap) / 2f)
        if (l.keyStyle == 3) return iosKey(action, special, radius)
        val (top, bottom) = fill(action, special)

        val body = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom)).apply {
            cornerRadius = radius
            if (l.keyStyle == 2) {
                setStroke(max(1, l.dp(max(1, l.strokeDp))), if (action) l.accent else l.textColor)
            } else if (l.strokeDp > 0) {
                setStroke(l.dp(l.strokeDp), if (l.dark) Color.argb(0x40, 255, 255, 255) else Color.argb(0x22, 0, 0, 0))
            }
        }
        val normal: Drawable = if (l.keyStyle == 0 && l.highlight > 0) {
            val sheen = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.argb(l.highlight * 255 / 100, 255, 255, 255), Color.argb(0, 255, 255, 255))
            ).apply { cornerRadius = radius }
            LayerDrawable(arrayOf<Drawable>(body, sheen)).apply {
                setLayerInset(1, 0, 0, 0, l.dp(l.keyHeight / 2))
            }
        } else {
            body
        }
        val pressedColors = when {
            l.keyStyle == 2 -> intArrayOf(Color.argb(0x33, 128, 128, 128), Color.argb(0x33, 128, 128, 128))
            l.dark -> intArrayOf(Color.argb(0x99, 255, 255, 255), Color.argb(0x66, 255, 255, 255))
            else -> intArrayOf(Color.WHITE, Color.rgb(0xE8, 0xE8, 0xEE))
        }
        val pressed = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, pressedColors).apply {
            cornerRadius = radius
        }
        val states = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
        return InsetDrawable(states, l.dp(l.gap), l.dp(l.gap), l.dp(l.gap), l.dp(l.gap))
    }

    /**
     * iOS keyboard key: an opaque face sitting on a darker plate, so the plate shows as a
     * 1 dp shadow underneath. Letters are white, function keys grey, the action key accent.
     */
    private fun iosKey(action: Boolean, special: Boolean, radius: Float): Drawable {
        val l = look
        val face: Int = when {
            action -> l.accent
            special -> if (l.dark) Color.rgb(0x63, 0x63, 0x68) else Color.rgb(0xAD, 0xB3, 0xBE)
            else -> if (l.dark) Color.rgb(0x6B, 0x6B, 0x70) else Color.WHITE
        }
        val pressedFace = darken(face, if (l.dark) 0.7f else 0.84f)
        val plate = if (l.dark) Color.rgb(0x1A, 0x1A, 0x1C) else Color.rgb(0x8A, 0x8E, 0x96)
        val base = GradientDrawable().apply {
            cornerRadius = radius
            setColor(plate)
        }
        val up = LayerDrawable(arrayOf<Drawable>(
            base,
            GradientDrawable().apply { cornerRadius = radius; setColor(face) }
        )).apply { setLayerInset(1, 0, 0, 0, l.dp(1)) }
        val down = LayerDrawable(arrayOf<Drawable>(
            base,
            GradientDrawable().apply { cornerRadius = radius; setColor(pressedFace) }
        )).apply { setLayerInset(1, 0, 0, 0, l.dp(1)) }
        val states = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), down)
            addState(intArrayOf(), up)
        }
        return InsetDrawable(states, l.dp(l.gap), l.dp(l.gap), l.dp(l.gap), l.dp(l.gap))
    }

    private fun darken(color: Int, factor: Float): Int = Color.rgb(
        (Color.red(color) * factor).toInt(),
        (Color.green(color) * factor).toInt(),
        (Color.blue(color) * factor).toInt()
    )

    private fun fill(action: Boolean, special: Boolean): Pair<Int, Int> {
        val l = look
        if (action) return Pair(l.accent, l.accent)
        return when {
            l.keyStyle == 2 -> Pair(Color.TRANSPARENT, Color.TRANSPARENT)
            l.keyStyle == 1 && l.dark -> if (special) {
                Pair(Color.rgb(0x5A, 0x5A, 0x60), Color.rgb(0x48, 0x48, 0x4E))
            } else {
                Pair(Color.rgb(0x3A, 0x3A, 0x3E), Color.rgb(0x2C, 0x2C, 0x2E))
            }
            l.keyStyle == 1 -> if (special) {
                Pair(Color.rgb(0xAD, 0xB5, 0xC2), Color.rgb(0x9D, 0xA5, 0xB3))
            } else {
                Pair(Color.WHITE, Color.rgb(0xF2, 0xF2, 0xF7))
            }
            l.dark -> if (special) {
                Pair(Color.argb(0x66, 0x80, 0x8A, 0x9B), Color.argb(0x4D, 0x52, 0x5A, 0x66))
            } else {
                Pair(Color.argb(0x4D, 255, 255, 255), Color.argb(0x1A, 255, 255, 255))
            }
            else -> if (special) {
                Pair(Color.argb(0xCC, 0xB8, 0xC0, 0xCC), Color.argb(0x99, 0xA3, 0xAC, 0xBA))
            } else {
                Pair(Color.argb(0xE6, 255, 255, 255), Color.argb(0xB3, 255, 255, 255))
            }
        }
    }

    fun icon(kind: KeyIcon.Kind, color: Int, variant: Int = 0): KeyIcon =
        KeyIcon(kind, color, variant, look.dp(22))
}
