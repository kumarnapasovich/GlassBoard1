package com.glassboard.keyboard

import android.os.Handler
import kotlin.math.abs
import kotlin.math.ln

/**
 * Touch engine for GlassBoard.
 *
 * Owns everything between a finger landing on the keys and the keyboard acting
 * on it: per-finger state, which key a touch belongs to, long press, key repeat,
 * swipe paths for glide typing and spacebar trackpad movement. The keyboard
 * only receives decisions through [Sink].
 *
 * Which key a touch means is scored, not nearest-wins. Every key is compared by
 * distance, scaled by its size, so a touch clearly on one key stays there. For
 * letters the score also includes how likely that letter is after the text
 * already typed, so a touch that falls between two keys goes to the one the
 * language expects. Glide paths use geometry only, so the path stays faithful
 * to where the finger actually went.
 */
class TouchEngine(
    private val handler: Handler,
    private val keys: () -> List<Key>,
    private val prefix: () -> String,
    private val prior: (String) -> Map<Char, Double>,
    private val sink: Sink
) {
    /**
     * One key on screen. [cx], [cy] is its centre and [hw], [hh] its half size, all in pixels.
     * [letter] is set only when a tap on this key types a letter. [longable] means a
     * long press does something. [tag] is opaque to the engine (the keyboard uses it for the View).
     */
    class Key(
        val token: String,
        val letter: Char?,
        val cx: Float,
        val cy: Float,
        val hw: Float,
        val hh: Float,
        val longable: Boolean,
        val tag: Any? = null
    )

    interface Sink {
        /** Visual and audible feedback for a key going down or up. */
        fun pressed(key: Key, down: Boolean)

        /** Type a letter or run a special key token. */
        fun commit(token: String)

        /** Show the letter preview for a key that was just typed by a single finger. */
        fun preview(key: Key)

        fun dismissPreview()

        /** A long press happened. Return true if it did something, so the release does nothing more. */
        fun longPress(key: Key, letterCommitted: Boolean): Boolean

        /** Spacebar trackpad: move the cursor one step. [dir] is -1 or +1. */
        fun cursorStep(dir: Int)

        /** A glide path was swiped across letters. */
        fun glide(path: String)
    }

    /** Long press delay in milliseconds. */
    var longPressMs: Long = 400L

    /** Movement in pixels after which a touch counts as a swipe rather than a tap. */
    var slopPx: Float = 24f

    /** Spacebar trackpad step in pixels. */
    var stepPx: Float = 9f

    private companion object {
        const val PRIOR_WEIGHT = 0.35
        const val PRIOR_SMOOTH = 0.05
        const val REPEAT_DELAY = 450L
        const val REPEAT_STEP = 55L
        const val WORD_REPEAT_STEP = 170L
        const val GLIDE_MIN = 3
    }

    /** One finger on the keys. Each pointer id has its own instance. */
    private inner class Pointer(val key: Key, x: Float, y: Float) {
        val startX = x
        val startY = y
        var lastX = x
        var swiped = false
        var longFired = false
        var spaceMoved = false
        var committedLetter = false
        var repeatCount = 0
        val path = StringBuilder()
        val longRun = Runnable { fireLong(this) }
        val repeatRun = object : Runnable {
            override fun run() {
                repeatCount++
                if (repeatCount <= 7) {
                    // Keep the familiar rapid character-by-character deletion first.
                    sink.commit("BACK")
                    handler.postDelayed(this, REPEAT_STEP)
                } else {
                    // After a deliberate hold, accelerate through complete words.
                    sink.commit("BACK_WORD")
                    handler.postDelayed(this, WORD_REPEAT_STEP)
                }
            }
        }
    }

    private val pointers = HashMap<Int, Pointer>()

    fun down(id: Int, x: Float, y: Float) {
        val key = resolve(x, y, usePrior = true) ?: return
        if (pointers.isNotEmpty()) sink.dismissPreview()
        val p = Pointer(key, x, y)
        pointers[id] = p
        sink.pressed(key, true)
        val letter = key.letter
        when {
            letter != null -> {
                // Letters are typed on touch-down, so nothing waits for the finger to lift.
                p.committedLetter = true
                p.path.append(letter)
                sink.commit(key.token)
                if (pointers.size == 1) sink.preview(key)
                handler.postDelayed(p.longRun, longPressMs)
            }
            key.token == "BACK" -> {
                sink.commit("BACK")
                handler.postDelayed(p.repeatRun, REPEAT_DELAY)
            }
            key.longable -> handler.postDelayed(p.longRun, longPressMs)
        }
    }

    fun move(id: Int, x: Float, y: Float) {
        val p = pointers[id] ?: return
        if (p.committedLetter) {
            val k = resolve(x, y, usePrior = false)?.letter
            if (k != null && k != p.path.last()) p.path.append(k)
        }
        if (p.key.token == "SPACE") {
            val dx = x - p.lastX
            if (abs(dx) > stepPx) {
                p.spaceMoved = true
                handler.removeCallbacks(p.longRun)
                sink.cursorStep(if (dx > 0) 1 else -1)
                p.lastX = x
            }
        }
        if (!p.swiped && (abs(x - p.startX) > slopPx || abs(y - p.startY) > slopPx)) {
            p.swiped = true
            handler.removeCallbacks(p.longRun)
            sink.dismissPreview()
        }
    }

    fun up(id: Int) {
        val p = pointers.remove(id) ?: return
        handler.removeCallbacks(p.longRun)
        handler.removeCallbacks(p.repeatRun)
        sink.pressed(p.key, false)
        // An open variants panel stays until the user picks one.
        if (p.longFired) return
        sink.dismissPreview()
        val token = p.key.token
        when {
            p.committedLetter && p.swiped && p.path.length >= GLIDE_MIN && pointers.isEmpty() ->
                sink.glide(p.path.toString())
            token == "SPACE" -> if (!p.spaceMoved) sink.commit("SPACE")
            token == "BACK" || p.committedLetter -> Unit
            else -> sink.commit(token)
        }
    }

    /** Drops every touch, for example when the keyboard hides. */
    fun cancelAll() {
        pointers.values.forEach {
            handler.removeCallbacks(it.longRun)
            handler.removeCallbacks(it.repeatRun)
            sink.pressed(it.key, false)
        }
        pointers.clear()
        sink.dismissPreview()
    }

    private fun fireLong(p: Pointer) {
        if (p.swiped) return
        sink.dismissPreview()
        p.longFired = sink.longPress(p.key, p.committedLetter)
    }

    /**
     * The key a touch at ([x], [y]) most likely means. Lower score is worse:
     * -0.5 * (normalised distance squared), plus for letters a small bonus
     * for likely next letters, so context can nudge a borderline touch but never
     * overrules a touch that is clearly centred on another key.
     */
    private fun resolve(x: Float, y: Float, usePrior: Boolean): Key? {
        val all = keys()
        if (all.isEmpty()) return null
        val expected = if (usePrior) prior(prefix()) else emptyMap()
        var best: Key? = null
        var bestScore = Double.NEGATIVE_INFINITY
        for (k in all) {
            val dx = ((x - k.cx) / maxOf(k.hw, 1f)).toDouble()
            val dy = ((y - k.cy) / maxOf(k.hh, 1f)).toDouble()
            var score = -0.5 * (dx * dx + dy * dy)
            val letter = k.letter
            if (letter != null && usePrior) {
                score += PRIOR_WEIGHT * ln((expected[letter] ?: 0.0) + PRIOR_SMOOTH)
            }
            if (score > bestScore) {
                bestScore = score
                best = k
            }
        }
        return best
    }
}
