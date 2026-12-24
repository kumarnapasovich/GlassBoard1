package com.glassboard.keyboard

import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import kotlin.math.abs

class GlassKeyboardService : InputMethodService() {

    private enum class Mode { LETTERS, SYMBOLS, MORE_SYMBOLS }

    private lateinit var root: LinearLayout
    private val repeatHandler = Handler(Looper.getMainLooper())

    private var lang = 0
    private var mode = Mode.LETTERS
    private var shifted = false
    private var capsLock = false
    private var lastShiftTap = 0L
    private var lastSpaceTap = 0L
    private var sentenceCaps = false
    private var dark = false
    private var accentChoices: List<String>? = null
    private var popup: PopupWindow? = null
    private var spaceLastX = 0f
    private var spaceMoved = false

    private val deleteRepeater = object : Runnable {
        override fun run() {
            deleteOne()
            repeatHandler.postDelayed(this, 55L)
        }
    }

    override fun onCreateInputView(): View {
        applyGlassWindow()
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(3), dp(8), dp(3), dp(8))
        }
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        dark = isDarkMode()
        mode = Mode.LETTERS
        capsLock = false
        accentChoices = null
        sentenceCaps = info?.let {
            (it.inputType and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT &&
                (it.inputType and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0
        } ?: false
        shifted = needsAutoCap()
        render()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        repeatHandler.removeCallbacks(deleteRepeater)
        dismissPopup()
        super.onFinishInputView(finishingInput)
    }

    // ---------- window and rendering ----------

    /** Makes the IME window transparent so the blur behind it can show through (Android 12+). */
    private fun applyGlassWindow() {
        val w = window?.window ?: return
        w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                w.setBackgroundBlurRadius(70)
            } catch (_: Exception) {
                // Blur is optional; the translucent panel still looks like glass without it.
            }
        }
    }

    private fun render() {
        dismissPopup()
        root.background = null // transparent panel: only the keys are drawn
        root.removeAllViews()
        accentChoices?.let { root.addView(accentRow(it)) }

        val rows = when (mode) {
            Mode.LETTERS -> Layouts.LETTERS[lang]
            Mode.SYMBOLS -> Layouts.SYMBOLS1
            Mode.MORE_SYMBOLS -> Layouts.SYMBOLS2
        }
        rows.forEach { root.addView(keyRow(it)) }
        root.addView(keyRow(listOf(if (mode == Mode.LETTERS) "123" else "ABC", "GLOBE", ",", "SPACE", ".", "ENTER")))
    }

    private fun keyRow(keys: List<String>): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        keys.forEach { k ->
            addView(
                keyView(k),
                LinearLayout.LayoutParams(0, dp(44), weightOf(k)).apply {
                    setMargins(dp(3), dp(5), dp(3), dp(5))
                }
            )
        }
    }

    private fun accentRow(choices: List<String>): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        choices.forEach { variant ->
            addView(
                TextView(this@GlassKeyboardService).apply {
                    text = variant
                    textSize = 22f
                    setTextColor(textColor())
                    gravity = Gravity.CENTER
                    background = keyDrawable("accent")
                    setOnClickListener {
                        tap()
                        currentInputConnection?.commitText(variant, 1)
                        accentChoices = null
                        shifted = capsLock || needsAutoCap()
                        render()
                    }
                },
                LinearLayout.LayoutParams(dp(50), dp(40)).apply { setMargins(dp(4), dp(2), dp(4), dp(4)) }
            )
        }
    }

    private fun keyView(k: String): View = TextView(this).apply {
        val action = k == "ENTER" && hasEnterAction()
        text = labelFor(k)
        gravity = Gravity.CENTER
        isSingleLine = true
        setTextColor(if (action) Color.WHITE else textColor())
        textSize = when (k) {
            "SPACE" -> 13f
            "ENTER" -> 16f
            in Layouts.SPECIAL -> 16f
            else -> 22f
        }
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        background = keyDrawable(k)
        isClickable = true

        when (k) {
            "BACK" -> setOnTouchListener { _, e -> backTouch(e) }
            "SPACE" -> setOnTouchListener { _, e -> spaceTouch(e) }
            else -> {
                setOnClickListener { onKey(k) }
                setOnTouchListener { v, e -> popupTouch(k, v, e) }
            }
        }

        if (k == "GLOBE") {
            // Tap: cycle GlassBoard languages. Long-press: next system keyboard.
            setOnLongClickListener {
                tap()
                switchToNextInputMethod(false)
                true
            }
        }

        if (mode == Mode.LETTERS && lang == Layouts.PL_INDEX && Layouts.ACCENTS.containsKey(k)) {
            setOnLongClickListener {
                tap()
                val base = Layouts.ACCENTS.getValue(k)
                accentChoices = if (shifted || capsLock) base.map { it.uppercase() } else base
                render()
                true
            }
        }
    }

    private fun labelFor(k: String): String = when (k) {
        "SHIFT" -> if (capsLock) "⇪" else "⇧"
        "BACK" -> "⌫"
        "GLOBE" -> "🌐"
        "SPACE" -> Layouts.LANGUAGES[lang].second
        "ENTER" -> enterLabel()
        else -> if ((shifted || capsLock) && mode == Mode.LETTERS && k.length == 1) k.uppercase() else k
    }

    private fun weightOf(k: String): Float = when (k) {
        "SPACE" -> 4.2f
        "SHIFT", "BACK", "123", "ABC", "#+=", "ENTER" -> 1.5f
        "GLOBE" -> 1.2f
        else -> 1f
    }

    // ---------- touch handling ----------

    /** Letter keys: show an enlarged preview bubble while pressed. */
    private fun popupTouch(k: String, v: View, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (mode == Mode.LETTERS && k.length == 1 && k[0].isLetter()) {
                    showPopup(v, if (shifted || capsLock) k.uppercase() else k)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dismissPopup()
        }
        return false // let the click and long-click listeners still run
    }

    private fun backTouch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tap()
                deleteOne()
                repeatHandler.postDelayed(deleteRepeater, 450L)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> repeatHandler.removeCallbacks(deleteRepeater)
        }
        return true
    }

    /** Tap commits a space; dragging sideways moves the text cursor, like iOS. */
    private fun spaceTouch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                spaceLastX = e.x
                spaceMoved = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - spaceLastX
                if (abs(dx) > dp(9).toFloat()) {
                    spaceMoved = true
                    sendDownUpKeyEvents(if (dx > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT)
                    spaceLastX = e.x
                }
            }
            MotionEvent.ACTION_UP -> if (!spaceMoved) onKey("SPACE")
        }
        return true
    }

    // ---------- input ----------

    private fun onKey(k: String) {
        dismissPopup()
        tap()
        val ic = currentInputConnection
        when (k) {
            "SHIFT" -> {
                val now = System.currentTimeMillis()
                when {
                    capsLock -> {
                        capsLock = false
                        shifted = false
                    }
                    now - lastShiftTap < 350L -> {
                        capsLock = true
                        shifted = true
                    }
                    else -> shifted = !shifted
                }
                lastShiftTap = now
                render()
            }
            "123" -> {
                mode = Mode.SYMBOLS
                render()
            }
            "#+=" -> {
                mode = Mode.MORE_SYMBOLS
                render()
            }
            "ABC" -> {
                mode = Mode.LETTERS
                render()
            }
            "GLOBE" -> {
                lang = (lang + 1) % Layouts.LANGUAGES.size
                shifted = capsLock || needsAutoCap()
                render()
            }
            "SPACE" -> handleSpace(ic)
            "ENTER" -> {
                performEnter(ic)
                afterCommit()
            }
            else -> {
                ic?.commitText(if (shifted || capsLock) k.uppercase() else k, 1)
                afterCommit()
            }
        }
    }

    /** Double space inserts ". " (iOS behaviour). */
    private fun handleSpace(ic: InputConnection?) {
        val now = System.currentTimeMillis()
        val before = ic?.getTextBeforeCursor(2, 0)?.toString() ?: ""
        if (now - lastSpaceTap < 600L && before.length == 2 && before[1] == ' ' && before[0].isLetterOrDigit()) {
            ic?.deleteSurroundingText(1, 0)
            ic?.commitText(". ", 1)
            lastSpaceTap = 0L
        } else {
            ic?.commitText(" ", 1)
            lastSpaceTap = now
        }
        afterCommit()
    }

    /** Clears one-shot shift and accent state after typing; redraws only if something changed. */
    private fun afterCommit() {
        val prevShifted = shifted
        val prevAccent = accentChoices != null
        accentChoices = null
        shifted = capsLock || needsAutoCap()
        if (prevShifted != shifted || prevAccent) render()
    }

    /** True at the start of a field or after a sentence end, when the field asks for sentence capitalisation. */
    private fun needsAutoCap(): Boolean {
        if (!sentenceCaps) return false
        val before = currentInputConnection?.getTextBeforeCursor(3, 0)?.toString() ?: return true
        return before.isBlank() || before.endsWith("\n") || Regex("[.!?]\\s+$").containsMatchIn(before)
    }

    private fun deleteOne() {
        currentInputConnection?.deleteSurroundingTextInCodePoints(1, 0)
    }

    private fun enterAction(): Int {
        val opts = currentInputEditorInfo?.imeOptions ?: 0
        if ((opts and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) return EditorInfo.IME_ACTION_NONE
        return opts and EditorInfo.IME_MASK_ACTION
    }

    private fun hasEnterAction(): Boolean {
        val a = enterAction()
        return a != EditorInfo.IME_ACTION_NONE && a != EditorInfo.IME_ACTION_UNSPECIFIED
    }

    private fun performEnter(ic: InputConnection?) {
        if (hasEnterAction()) ic?.performEditorAction(enterAction()) else ic?.commitText("\n", 1)
    }

    private fun enterLabel(): String = when (enterAction()) {
        EditorInfo.IME_ACTION_GO -> "Go"
        EditorInfo.IME_ACTION_SEARCH -> "Search"
        EditorInfo.IME_ACTION_SEND -> "Send"
        EditorInfo.IME_ACTION_NEXT -> "Next"
        EditorInfo.IME_ACTION_DONE -> "Done"
        else -> "return"
    }

    // ---------- popups and feedback ----------

    private fun showPopup(anchor: View, text: String) {
        dismissPopup()
        if (anchor.windowToken == null) return
        val w = dp(54)
        val h = dp(62)
        val bubble = TextView(this).apply {
            this.text = text
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(textColor())
            background = popupDrawable()
        }
        val pw = PopupWindow(bubble, w, h, false).apply {
            isTouchable = false
            isClippingEnabled = false
        }
        val loc = IntArray(2)
        anchor.getLocationInWindow(loc)
        pw.showAtLocation(anchor, Gravity.NO_GRAVITY, loc[0] + anchor.width / 2 - w / 2, loc[1] - h - dp(4))
        popup = pw
    }

    private fun dismissPopup() {
        popup?.dismiss()
        popup = null
    }

    private fun tap() {
        try {
            val vibrator = getSystemService(Vibrator::class.java) ?: return
            vibrator.vibrate(VibrationEffect.createOneShot(8, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) {
            // Haptics are optional.
        }
    }

    // ---------- glass styling ----------

    private fun isDarkMode(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private fun textColor(): Int = if (dark) Color.WHITE else c(0xFF1C1C1E)

    /** Panel: a light tint over the blurred app behind the keyboard. */
    private fun panelDrawable() = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        if (dark) intArrayOf(c(0x33000000), c(0x66000000))
        else intArrayOf(c(0x33FFFFFF), c(0x66FFFFFF))
    ).apply {
        cornerRadii = floatArrayOf(dp(20).toFloat(), dp(20).toFloat(), dp(20).toFloat(), dp(20).toFloat(), 0f, 0f, 0f, 0f)
    }

    /** Keys: frosted glass with a lit top edge. Special keys are darker, action keys blue. */
    private fun keyDrawable(k: String): StateListDrawable {
        val action = k == "ENTER" && hasEnterAction()
        val special = k in Layouts.SPECIAL
        val (top, bottom) = when {
            action -> Pair(c(0xFF0A84FF), c(0xFF0070E0))
            special && dark -> Pair(c(0x59808A9B), c(0x40525A66))
            special -> Pair(c(0xB8ABB3C0), c(0x99939BA9))
            dark -> Pair(c(0x4DFFFFFF), c(0x26FFFFFF))
            else -> Pair(c(0xF7FFFFFF), c(0xE0FFFFFF))
        }
        val normal = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom)).apply {
            cornerRadius = dp(11).toFloat()
            setStroke(dp(1), if (dark) c(0x33FFFFFF) else c(0x1A000000))
        }
        val pressed = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            if (dark) intArrayOf(c(0x99FFFFFF), c(0x66FFFFFF)) else intArrayOf(c(0xFFFFFFFF), c(0xFFF2F2F2))
        ).apply {
            cornerRadius = dp(11).toFloat()
            setStroke(dp(1), c(0x33000000))
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
    }

    private fun popupDrawable() = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        if (dark) intArrayOf(c(0xFF4A4A4E), c(0xFF3A3A3E)) else intArrayOf(c(0xFFFFFFFF), c(0xFFF2F2F7))
    ).apply {
        cornerRadius = dp(14).toFloat()
        setStroke(dp(1), c(0x1A000000))
    }

    private fun c(argb: Long): Int = argb.toInt()

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
