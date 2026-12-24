package com.glassboard.keyboard

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import java.util.concurrent.Executors

/** Shared between the keyboard and the screen service. Positions are screen pixels, luminance 0..255. */
object ScreenProbe {
    @Volatile var connected = false
    @Volatile var active = false
    @Volatile var sampleTop = -1
    @Volatile var dark: Boolean? = null
    @Volatile var luminance = -1.0
    /** Average colour of the strip above the keys: used as the glow on the panel edge. */
    @Volatile var tint = 0
    /** Screen area from the top of the keyboard down, scaled to half size, for the live glass lens. */
    @Volatile var snapshot: android.graphics.Bitmap? = null
    /** Height of the keyboard panel in screen pixels. */
    @Volatile var panelHeight = 0

    /** Hysteresis: the theme only flips when the brightness clearly crosses the other threshold. */
    fun update(lum: Double) {
        if (lum < 0) return
        luminance = lum
        dark = when (dark) {
            null -> lum < 128
            true -> lum > 150 == false
            false -> lum < 106
        }
    }
}

/**
 * Takes a screenshot a few times a second while the keyboard is open and reads how bright
 * the app above the keys is. It keeps only one number and never stores the image.
 */
class ScreenProbeService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val tick = object : Runnable {
        override fun run() {
            if (ScreenProbe.active) capture()
            handler.postDelayed(this, 800L)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        ScreenProbe.connected = true
        handler.post(tick)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        handler.removeCallbacks(tick)
        ScreenProbe.connected = false
        ScreenProbe.dark = null
        ScreenProbe.snapshot?.let { if (!it.isRecycled) it.recycle() }
        ScreenProbe.snapshot = null
        return super.onUnbind(intent)
    }

    private fun capture() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val top = ScreenProbe.sampleTop
        if (top <= 0) return
        takeScreenshot(Display.DEFAULT_DISPLAY, executor, object : TakeScreenshotCallback {
            override fun onSuccess(result: ScreenshotResult) {
                try {
                    val hw = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace) ?: return
                    val soft = hw.copy(Bitmap.Config.ARGB_8888, false)
                    hw.recycle()
                    if (soft != null) {
                        ScreenProbe.update(sample(soft, top))
                        val nextSnapshot = if (
                            Prefs.bool(this@ScreenProbeService, Prefs.LIVE_GLASS) &&
                            Prefs.bool(this@ScreenProbeService, Prefs.ADAPTIVE) &&
                            ScreenProbe.panelHeight > 0
                        ) snapshotOf(soft, top, ScreenProbe.panelHeight) else null
                        val previousSnapshot = ScreenProbe.snapshot
                        ScreenProbe.snapshot = nextSnapshot
                        if (previousSnapshot !== nextSnapshot && previousSnapshot?.isRecycled == false) {
                            previousSnapshot.recycle()
                        }
                        soft.recycle()
                    }
                } finally {
                    result.hardwareBuffer.close()
                }
            }

            override fun onFailure(errorCode: Int) = Unit
        })
    }

    /** The area directly above the keyboard, so the keys themselves are not in the snapshot. */
    private fun snapshotOf(bmp: Bitmap, top: Int, h: Int): Bitmap? {
        val y0 = (top - h).coerceIn(0, bmp.height - 2)
        val y1 = top.coerceIn(y0 + 1, bmp.height)
        val crop = Bitmap.createBitmap(bmp, 0, y0, bmp.width, y1 - y0)
        return try {
            Bitmap.createScaledBitmap(crop, maxOf(1, crop.width / 4), maxOf(1, crop.height / 4), true)
        } finally {
            if (crop !== bmp && !crop.isRecycled) crop.recycle()
        }
    }

    /** Average brightness of the strip just above the keyboard. */
    private fun sample(bmp: Bitmap, top: Int): Double {
        val y0 = (top - 300).coerceIn(0, bmp.height - 1)
        val y1 = (top - 8).coerceIn(y0, bmp.height - 1)
        var sum = 0.0
        var n = 0
        var rs = 0.0
        var gs = 0.0
        var bs = 0.0
        var y = y0
        while (y <= y1) {
            var x = 0
            while (x < bmp.width) {
                val px = bmp.getPixel(x, y)
                sum += Style.luminance(px)
                rs += Color.red(px)
                gs += Color.green(px)
                bs += Color.blue(px)
                n++
                x += 12
            }
            y += 12
        }
        if (n == 0) return -1.0
        ScreenProbe.tint = Color.rgb((rs / n).toInt(), (gs / n).toInt(), (bs / n).toInt())
        return sum / n
    }
}
