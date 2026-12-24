package com.glassboard.keyboard

import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable

/**
 * Lightweight, screenshot-independent glass material.
 *
 * The panel is always drawable: native window blur is an optional enhancement,
 * never a prerequisite for the glass surface or keyboard readability.
 * This first stable pass intentionally avoids screenshot-backed shaders and frame-loop animators.
 */
object GlassRenderer {
    fun panel(look: Look): Drawable {
        val radius = look.dpF(28)
        val radii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
        val transparent = Color.TRANSPARENT

        val base = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(look.panelTop, look.panelBottom)
        ).apply {
            cornerRadii = radii
            setStroke(
                look.dp(1),
                Style.withAlpha(look.edgeColor, if (look.dark) 0x82 else 0xA0)
            )
        }

        val ambient = GradientDrawable(
            GradientDrawable.Orientation.BOTTOM_TOP,
            intArrayOf(
                Style.withAlpha(look.edgeColor, if (look.dark) 0x42 else 0x38),
                transparent
            )
        ).apply { cornerRadii = radii }

        val sheen = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.argb(if (look.dark) 0x30 else 0x58, 255, 255, 255),
                Color.argb(0x00, 255, 255, 255)
            )
        ).apply { cornerRadii = radii }

        val innerShade = GradientDrawable(
            GradientDrawable.Orientation.BOTTOM_TOP,
            intArrayOf(
                Color.argb(if (look.dark) 0x20 else 0x0C, 0, 0, 0),
                transparent
            )
        ).apply { cornerRadii = radii }

        val innerRim = GradientDrawable().apply {
            cornerRadii = radii
            setColor(transparent)
            setStroke(
                maxOf(1, look.dp(1)),
                Color.argb(if (look.dark) 0x30 else 0x62, 255, 255, 255)
            )
        }

        return LayerDrawable(
            arrayOf<Drawable>(base, ambient, sheen, innerShade, innerRim)
        ).apply {
            setLayerInset(4, look.dp(1), look.dp(1), look.dp(1), 0)
        }
    }
}
