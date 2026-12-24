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
 * Samples brightness of the area above the keyboard a few times a second.
 * Does NOT keep full-screen bitmaps — that was the source of the low-FPS "live glass" glitch.
 * Only a single luminance number and an average tint colour are retained.
 */
class ScreenProbeService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val tick = object : Runnable {
        override fun run() {
            if (ScreenProbe.active) capture()
            handler.postDelayed(this, 1200L)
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
        ScreenProbe.tint = 0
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
                        soft.recycle()
                    }
                } finally {
                    result.hardwareBuffer.close()
                }
            }

            override fun onFailure(errorCode: Int) = Unit
        })
    }

    /** Average brightness of a thin strip just above the keyboard. */
    private fun sample(bmp: Bitmap, top: Int): Double {
        val y0 = (top - 240).coerceIn(0, bmp.height - 1)
        val y1 = (top - 12).coerceIn(y0, bmp.height - 1)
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
                x += 16
            }
            y += 16
        }
        if (n == 0) return -1.0
        ScreenProbe.tint = Color.rgb((rs / n).toInt(), (gs / n).toInt(), (bs / n).toInt())
        return sum / n
    }
}
