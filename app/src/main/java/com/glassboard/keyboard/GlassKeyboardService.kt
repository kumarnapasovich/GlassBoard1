package com.glassboard.keyboard

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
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
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs

class GlassKeyboardService : InputMethodService() {

    private enum class Mode { LETTERS, SYMBOLS, MORE_SYMBOLS, EMOJI }

    private lateinit var root: LinearLayout
    private lateinit var suggestBar: LinearLayout
    private lateinit var keysBox: LinearLayout
    private val suggestViews = mutableListOf<TextView>()
    private var suggestions: List<String> = emptyList()

    private val repeatHandler = Handler(Looper.getMainLooper())
    private val dictionaries = HashMap<String, Dictionary>()
    private var click: ClickSound? = null

    private var enabledLangs: List<Layouts.Lang> = listOf(Layouts.ALL.getValue("en"))
    private var lang = 0
    private var mode = Mode.LETTERS
    private var shifted = false
    private var capsLock = false
    private var lastShiftTap = 0L
    private var lastSpaceTap = 0L
    private var sentenceCaps = false
    private var dark = false
    private var keyHeight = 44
    private var keyFont = 22f
    private var keyStyle = 0
    private var keyShape = 0
    private var emojiCategory = 0
    private var accentChoices: List<String>? = null
    private var popup: PopupWindow? = null
    private var spaceLastX = 0f
    private var spaceMoved = false

    private val currentLang: Layouts.Lang
        get() = enabledLangs[lang.coerceIn(0, enabledLangs.size - 1)]

    private fun dictionary(): Dictionary {
        val l = currentLang
        return dictionaries.getOrPut(l.code) { Dictionary(this, l.code, l.alphabet) }
    }

    private val deleteRepeater = object : Runnable {
        override fun run() {
            deleteOne()
            repeatHandler.postDelayed(this, 55L)
        }
    }

    override fun onCreateInputView(): View {
        suggestBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        for (i in 0 until 3) {
            if (i > 0) suggestBar.addView(View(this).apply { setBackgroundColor(c(0x33808080)) },
                LinearLayout.LayoutParams(dp(1), dp(20)))
            val tv = TextView(this).apply {
                textSize = 15f
                gravity = Gravity.CENTER
                isSingleLine = true
                setOnClickListener { pickSuggestion(i) }
            }
            suggestViews.add(tv)
            suggestBar.addView(tv, LinearLayout.LayoutParams(0, -1, 1f))
        }
        keysBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(3), dp(4), dp(3), dp(8))
            addView(suggestBar, LinearLayout.LayoutParams(-1, dp(36)))
            addView(keysBox, LinearLayout.LayoutParams(-1, -2))
        }
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        loadSettings()
        applyGlassWindow()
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

    override fun onDestroy() {
        click?.release()
        click = null
        super.onDestroy()
    }

    private fun loadSettings() {
        dark = Style.isDark(this)
        keyHeight = when (Prefs.int(this, Prefs.KEY_HEIGHT)) {
            0 -> 40
            2 -> 50
            else -> 44
        }
        keyFont = Prefs.int(this, Prefs.KEY_FONT).toFloat()
        keyStyle = Prefs.int(this, Prefs.KEY_STYLE)
        keyShape = Prefs.int(this, Prefs.KEY_SHAPE)
        enabledLangs = Layouts.enabled(Prefs.str(this, Prefs.LANGS))
        if (lang !in enabledLangs.indices) lang = 0
        if (Prefs.bool(this, Prefs.SOUND)) {
            if (click == null) click = ClickSound()
        } else {
            click?.release()
            click = null
        }
    }

    /** Transparent IME window; the blur behind it comes from the settings (Android 12+). */
    private fun applyGlassWindow() {
        val w = window?.window ?: return
        w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val radius = Prefs.int(this, Prefs.BLUR) * 150 / 100
            try {
                w.setBackgroundBlurRadius(radius)
            } catch (_: Exception) {
                // Blur is optional.
            }
        }
    }

    // ---------- rendering ----------

    private fun render(animated: Boolean = false) {
        dismissPopup()
        root.background = panelDrawable()
        keysBox.removeAllViews()
        if (mode == Mode.EMOJI) {
            keysBox.addView(emojiPanel(), LinearLayout.LayoutParams(-1, dp(keyHeight * 4)))
        } else {
            accentChoices?.let { keysBox.addView(accentRow(it)) }
            val rows = when (mode) {
                Mode.LETTERS -> currentLang.rows
                Mode.SYMBOLS -> Layouts.SYMBOLS1
                else -> Layouts.SYMBOLS2
            }
            rows.forEach { keysBox.addView(keyRow(it)) }
            keysBox.addView(keyRow(bottomRow()))
        }
        if (animated) {
            keysBox.alpha = 0f
            keysBox.animate().alpha(1f).setDuration(140L).start()
        }
        updateSuggestions()
    }

    private fun bottomRow(): List<String> =
        listOf(if (mode == Mode.LETTERS) "123" else "ABC", "GLOBE", "EMOJI", ",", "SPACE", ".", "ENTER")

    private fun keyRow(keys: List<String>): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        keys.forEach { k ->
            addView(keyView(k), LinearLayout.LayoutParams(0, dp(keyHeight), weightOf(k)))
        }
    }

    private fun accentRow(choices: List<String>): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        choices.forEach { variant ->
            addView(
                TextView(this@GlassKeyboardService).apply {
                    text = variant
                    textSize = keyFont
                    setTextColor(textColor())
                    gravity = Gravity.CENTER
                    background = InsetDrawable(keyDrawable("accent"), dp(3), dp(5), dp(3), dp(5))
                    setOnClickListener {
                        tap()
                        currentInputConnection?.commitText(variant, 1)
                        accentChoices = null
                        shifted = capsLock || needsAutoCap()
                        render()
                    }
                },
                LinearLayout.LayoutParams(dp(50), dp(keyHeight))
            )
        }
    }

    /** Whole cell is the touch area; the visual gap is drawn inside it, so there are no dead zones. */
    private fun keyView(k: String): View = TextView(this).apply {
        val action = k == "ENTER" && hasEnterAction()
        text = labelFor(k)
        gravity = Gravity.CENTER
        isSingleLine = true
        setTextColor(if (action) Color.WHITE else textColor())
        textSize = when (k) {
            "SPACE" -> 13f
            "ENTER", "GLOBE", "EMOJI" -> 16f
            in Layouts.SPECIAL -> 16f
            else -> keyFont
        }
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        background = InsetDrawable(keyDrawable(k), dp(3), dp(5), dp(3), dp(5))
        isClickable = true

        when (k) {
            "BACK" -> setOnTouchListener { v, e -> backTouch(v, e) }
            "SPACE" -> setOnTouchListener { v, e -> spaceTouch(v, e) }
            else -> {
                setOnClickListener { onKey(k) }
                setOnTouchListener { v, e -> keyTouch(k, v, e) }
            }
        }

        if (k == "GLOBE") {
            setOnLongClickListener {
                tap()
                switchToNextInputMethod(false)
                true
            }
        }

        if (mode == Mode.LETTERS && currentLang.accents.containsKey(k)) {
            setOnLongClickListener {
                tap()
                val base = currentLang.accents.getValue(k)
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
        "EMOJI" -> "😀"
        "SPACE" -> currentLang.title
        "ENTER" -> enterLabel()
        else -> displayChar(k)
    }

    private fun displayChar(k: String): String =
        if ((shifted || capsLock) && mode == Mode.LETTERS && k.length == 1) k.uppercase() else k

    private fun weightOf(k: String): Float = when (k) {
        "SPACE" -> 3.4f
        "SHIFT", "BACK", "123", "ABC", "#+=", "ENTER" -> 1.5f
        "GLOBE", "EMOJI" -> 1.1f
        else -> 1f
    }

    // ---------- touch ----------

    /** Press animation and letter preview; returns false so the click listener still runs. */
    private fun keyTouch(k: String, v: View, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                press(v, true)
                if (Prefs.bool(this, Prefs.POPUP) && mode == Mode.LETTERS && k.length == 1 && k[0].isLetter()) {
                    showPopup(v, displayChar(k))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                press(v, false)
                dismissPopup()
            }
        }
        return false
    }

    private fun backTouch(v: View, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                press(v, true)
                tap()
                deleteOne()
                repeatHandler.postDelayed(deleteRepeater, 450L)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                press(v, false)
                repeatHandler.removeCallbacks(deleteRepeater)
            }
        }
        return true
    }

    /** Tap inserts a space; dragging sideways moves the cursor. */
    private fun spaceTouch(v: View, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                press(v, true)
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
            MotionEvent.ACTION_UP -> {
                press(v, false)
                if (!spaceMoved) onKey("SPACE")
            }
            MotionEvent.ACTION_CANCEL -> press(v, false)
        }
        return true
    }

    /** Springy squash on press, bounce back on release. */
    private fun press(v: View, down: Boolean) {
        v.animate().cancel()
        val s = if (down) 0.92f else 1f
        v.animate()
            .scaleX(s)
            .scaleY(s)
            .setDuration(if (down) 60L else 160L)
            .setInterpolator(OvershootInterpolator(1.3f))
            .start()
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
                render(animated = true)
            }
            "#+=" -> {
                mode = Mode.MORE_SYMBOLS
                render(animated = true)
            }
            "ABC" -> {
                mode = Mode.LETTERS
                render(animated = true)
            }
            "EMOJI" -> {
                mode = Mode.EMOJI
                render(animated = true)
            }
            "GLOBE" -> {
                lang = (lang + 1) % enabledLangs.size
                shifted = capsLock || needsAutoCap()
                render(animated = true)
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

    /** Double space gives ". "; a normal space finishes the word (autocorrect and learning). */
    private fun handleSpace(ic: InputConnection?) {
        val now = System.currentTimeMillis()
        val before = ic?.getTextBeforeCursor(2, 0)?.toString() ?: ""
        if (Prefs.bool(this, Prefs.DOUBLE_SPACE) && now - lastSpaceTap < 600L &&
            before.length == 2 && before[1] == ' ' && before[0].isLetterOrDigit()
        ) {
            ic?.deleteSurroundingText(1, 0)
            ic?.commitText(". ", 1)
            lastSpaceTap = 0L
        } else {
            finishWord(ic)
            ic?.commitText(" ", 1)
            lastSpaceTap = now
        }
        afterCommit()
    }

    private fun finishWord(ic: InputConnection?) {
        val word = currentWord()
        if (word.length < 2) return
        val dict = dictionary()
        val lower = word.lowercase()
        if (Prefs.bool(this, Prefs.AUTOCORRECT) && word.length >= 3 && !dict.contains(lower)) {
            val fixed = dict.correction(lower)
            if (fixed != null) {
                val out = if (word[0].isUpperCase()) fixed.replaceFirstChar { it.uppercase() } else fixed
                ic?.deleteSurroundingText(word.length, 0)
                ic?.commitText(out, 1)
                dict.learn(fixed)
                return
            }
        }
        dict.learn(lower)
    }

    private fun pickSuggestion(i: Int) {
        val s = suggestions.getOrNull(i) ?: return
        val ic = currentInputConnection ?: return
        val typed = currentWord()
        tap()
        ic.deleteSurroundingText(typed.length, 0)
        val fixed = if (typed.isNotEmpty() && typed[0].isUpperCase()) s.replaceFirstChar { it.uppercase() } else s
        ic.commitText("$fixed ", 1)
        dictionary().learn(fixed)
        lastSpaceTap = 0L
        afterCommit()
    }

    /** Clears one-shot shift and accent state after typing; redraws keys only when something changed. */
    private fun afterCommit() {
        val prevShifted = shifted
        val prevAccent = accentChoices != null
        accentChoices = null
        shifted = capsLock || needsAutoCap()
        if (prevShifted != shifted || prevAccent) render() else updateSuggestions()
    }

    private fun deleteOne() {
        currentInputConnection?.deleteSurroundingTextInCodePoints(1, 0)
        updateSuggestions()
    }

    /** The letters right before the cursor. */
    private fun currentWord(): String {
        val before = currentInputConnection?.getTextBeforeCursor(40, 0)?.toString() ?: return ""
        return WORD_END.find(before)?.value ?: ""
    }

    private fun updateSuggestions() {
        val enabled = Prefs.bool(this, Prefs.SUGGEST) && mode == Mode.LETTERS
        suggestions = if (!enabled) {
            emptyList()
        } else {
            val typed = currentWord()
            val dict = dictionary()
            if (typed.isEmpty()) {
                dict.top(3)
            } else {
                val lower = typed.lowercase()
                val comps = dict.completions(lower, 2)
                val list = mutableListOf(typed)
                if (comps.isNotEmpty()) list.addAll(comps) else dict.correction(lower)?.let { list.add(it) }
                list
            }
        }
        suggestViews.forEachIndexed { i, tv ->
            tv.text = suggestions.getOrNull(i) ?: ""
            tv.setTextColor(textColor())
            tv.typeface = if (i == 1) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
    }

    private fun needsAutoCap(): Boolean {
        if (!sentenceCaps || !Prefs.bool(this, Prefs.AUTO_CAP)) return false
        val before = currentInputConnection?.getTextBeforeCursor(3, 0)?.toString() ?: return true
        return before.isBlank() || before.endsWith("\n") || SENTENCE_END.containsMatchIn(before)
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

    // ---------- emoji panel ----------

    private fun emojiPanel(): View {
        val recent = Prefs.str(this, Prefs.RECENT).split(" ").filter { it.isNotEmpty() }
        val cats: List<Pair<String, List<String>>> = listOf("🕘" to recent) + Emoji.CATEGORIES
        emojiCategory = emojiCategory.coerceIn(0, cats.size - 1)

        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tabs.addView(smallKey("ABC") {
            mode = Mode.LETTERS
            render(animated = true)
        }, LinearLayout.LayoutParams(0, dp(38), 1.6f))
        cats.forEachIndexed { i, cat ->
            tabs.addView(TextView(this).apply {
                text = cat.first
                textSize = 18f
                gravity = Gravity.CENTER
                alpha = if (i == emojiCategory) 1f else 0.45f
                setOnClickListener {
                    emojiCategory = i
                    render()
                }
            }, LinearLayout.LayoutParams(0, dp(38), 1f))
        }
        tabs.addView(smallKey("⌫") { deleteOne() }, LinearLayout.LayoutParams(0, dp(38), 1.6f))

        val items = cats[emojiCategory].second
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (items.isEmpty()) {
            grid.addView(TextView(this).apply {
                text = "Здесь будут недавние эмодзи"
                setTextColor(textColor())
                gravity = Gravity.CENTER
                setPadding(0, dp(20), 0, 0)
            })
        }
        items.chunked(8).forEach { chunk ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            chunk.forEach { e ->
                row.addView(TextView(this).apply {
                    text = e
                    textSize = 24f
                    gravity = Gravity.CENTER
                    setOnClickListener { insertEmoji(e) }
                }, LinearLayout.LayoutParams(0, dp(keyHeight), 1f))
            }
            repeat(8 - chunk.size) {
                row.addView(View(this), LinearLayout.LayoutParams(0, dp(keyHeight), 1f))
            }
            grid.addView(row)
        }

        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(tabs, LinearLayout.LayoutParams(-1, dp(38)))
            addView(ScrollView(this@GlassKeyboardService).apply { addView(grid) },
                LinearLayout.LayoutParams(-1, dp(keyHeight * 4 - 38)))
        }
    }

    private fun smallKey(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 14f
        gravity = Gravity.CENTER
        setTextColor(textColor())
        background = InsetDrawable(keyDrawable("123"), dp(3), dp(4), dp(3), dp(4))
        setOnClickListener { onClick() }
    }

    private fun insertEmoji(e: String) {
        tap()
        currentInputConnection?.commitText(e, 1)
        val recent = (listOf(e) + Prefs.str(this, Prefs.RECENT).split(" ").filter { it.isNotEmpty() && it != e })
            .take(24)
        Prefs.setStr(this, Prefs.RECENT, recent.joinToString(" "))
    }

    // ---------- feedback ----------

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
            scaleX = 0.6f
            scaleY = 0.6f
            animate().scaleX(1f).scaleY(1f).setDuration(90L).start()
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
        click?.play()
        val strength = Prefs.int(this, Prefs.HAPTIC)
        if (strength > 0) {
            try {
                val vibrator = getSystemService(Vibrator::class.java) ?: return
                vibrator.vibrate(VibrationEffect.createOneShot(strength.toLong(), VibrationEffect.DEFAULT_AMPLITUDE))
            } catch (_: Exception) {
                // Haptics are optional.
            }
        }
    }

    // ---------- glass styling ----------

    private fun textColor(): Int = if (dark) Color.WHITE else c(0xFF1C1C1E)

    private fun topRadii(r: Int) = floatArrayOf(
        r.toFloat(), r.toFloat(), r.toFloat(), r.toFloat(), 0f, 0f, 0f, 0f
    )

    /** Panel: the chosen tint at the chosen opacity, with a thin lit edge and a soft sheen. */
    private fun panelDrawable(): Drawable {
        val presets = Style.BACKGROUNDS
        val preset = presets[Prefs.int(this, Prefs.BACKGROUND).coerceIn(0, presets.size - 1)]
        val alpha = Prefs.int(this, Prefs.OPACITY) * 255 / 100
        val neutral = if (dark) 0xFF000000L else 0xFFFFFFFFL
        val top = if (preset.top == 0L) neutral else preset.top
        val bottom = if (preset.top == 0L) neutral else preset.bottom

        val glass = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Style.withAlpha(top, alpha), Style.withAlpha(bottom, alpha))
        ).apply {
            cornerRadii = topRadii(dp(24))
            setStroke(dp(1), if (dark) c(0x40FFFFFF) else c(0x80FFFFFF))
        }
        val sheen = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(c(0x33FFFFFF), c(0x00FFFFFF))
        ).apply {
            cornerRadii = topRadii(dp(24))
        }
        return LayerDrawable(arrayOf<Drawable>(glass, sheen))
    }

    private fun keyRadius(): Float = when (keyShape) {
        1 -> dp((keyHeight - 10) / 2).toFloat()
        2 -> dp(3).toFloat()
        else -> dp(12).toFloat()
    }

    private fun fillColors(action: Boolean, special: Boolean): Pair<Int, Int> {
        val accent = Style.accent(this)
        return when {
            action -> Pair(accent, accent)
            keyStyle == 2 -> Pair(Color.TRANSPARENT, Color.TRANSPARENT)
            keyStyle == 1 && dark && special -> Pair(c(0xFF5A5A60), c(0xFF48484E))
            keyStyle == 1 && dark -> Pair(c(0xFF3A3A3E), c(0xFF2C2C2E))
            keyStyle == 1 && special -> Pair(c(0xFFADB5C2), c(0xFF9DA5B3))
            keyStyle == 1 -> Pair(c(0xFFFFFFFF), c(0xFFF2F2F7))
            special && dark -> Pair(c(0x66808A9B), c(0x4D525A66))
            special -> Pair(c(0xCCB8C0CC), c(0x99A3ACBA))
            dark -> Pair(c(0x4DFFFFFF), c(0x1AFFFFFF))
            else -> Pair(c(0xE6FFFFFF), c(0xB3FFFFFF))
        }
    }

    /** Keys: glass body with a lit upper half and a brighter pressed state. Style and shape come from settings. */
    private fun keyDrawable(k: String): Drawable {
        val action = k == "ENTER" && hasEnterAction()
        val special = k in Layouts.SPECIAL
        val accent = Style.accent(this)
        val (top, bottom) = fillColors(action, special)
        val radius = keyRadius()

        val body = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom)).apply {
            cornerRadius = radius
            val stroke = when {
                keyStyle == 2 && action -> accent
                keyStyle == 2 -> textColor()
                dark -> c(0x40FFFFFF)
                else -> c(0x22000000)
            }
            setStroke(dp(if (keyStyle == 2) 2 else 1), stroke)
        }
        val normal: Drawable = if (keyStyle == 0) {
            val sheen = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                if (dark) intArrayOf(c(0x66FFFFFF), c(0x00FFFFFF)) else intArrayOf(c(0x99FFFFFF), c(0x00FFFFFF))
            ).apply { cornerRadius = radius }
            LayerDrawable(arrayOf<Drawable>(body, sheen)).apply {
                setLayerInset(1, dp(1), dp(1), dp(1), dp(keyHeight / 2))
            }
        } else {
            body
        }
        val pressed = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            when {
                keyStyle == 2 -> intArrayOf(c(0x33808080), c(0x33808080))
                dark -> intArrayOf(c(0x99FFFFFF), c(0x66FFFFFF))
                else -> intArrayOf(c(0xFFFFFFFF), c(0xFFE8E8EE))
            }
        ).apply {
            cornerRadius = radius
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

    companion object {
        private val WORD_END = Regex("\\p{L}+$")
        private val SENTENCE_END = Regex("[.!?]\\s+$")
    }
}
