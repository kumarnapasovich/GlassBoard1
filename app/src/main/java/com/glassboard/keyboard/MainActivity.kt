package com.glassboard.keyboard

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var content: LinearLayout
    private lateinit var previewBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dark = Style.isDark(this)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                if (dark) intArrayOf(c(0xFF0B1020), c(0xFF1C1538))
                else intArrayOf(c(0xFFEAF2FF), c(0xFFF3EBFF))
            )
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(44), dp(18), dp(32))
        }
        scroll.addView(content)
        setContentView(scroll)
        buildUi(dark)
    }

    override fun onResume() {
        super.onResume()
        if (::status.isInitialized) updateStatus()
    }

    private fun buildUi(dark: Boolean) {
        content.addView(label("GlassBoard", 34f, primary(dark), bold = true))
        content.addView(
            label("Клавиатура со стеклянным интерфейсом", 15f, muted(dark)).apply {
                setPadding(0, dp(4), 0, dp(18))
            }
        )

        card(dark, "Предпросмотр") { box ->
            previewBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            box.addView(previewBox)
            buildPreview()
            box.addView(
                label("Так будет выглядеть клавиатура. Изменения видны сразу.", 13f, muted(dark)).apply {
                    setPadding(0, dp(10), 0, 0)
                }
            )
        }

        card(dark, "Установка") { box ->
            status = label("", 14f, primary(dark)).apply { gravity = Gravity.CENTER }
            box.addView(status)
            box.addView(spacer())
            box.addView(actionButton("1. Включить GlassBoard") {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            })
            box.addView(spacer())
            box.addView(actionButton("2. Выбрать GlassBoard") {
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showInputMethodPicker()
            })
        }

        card(dark, "Языки") { box ->
            box.addView(label("Языки для кнопки 🌐 (можно несколько)", 13f, muted(dark)))
            box.addView(spacer())
            box.addView(multiChipRow(dark))
        }

        card(dark, "Тема и фон") { box ->
            box.addView(sub("Тема", dark))
            box.addView(
                chipRow(listOf("Системная", "Светлая", "Тёмная"), Prefs.int(this, Prefs.THEME), dark) { i ->
                    Prefs.setInt(this, Prefs.THEME, i)
                    recreate()
                }
            )
            box.addView(spacer())
            box.addView(sub("Фон стекла", dark))
            box.addView(
                chipRow(Style.BACKGROUNDS.map { it.name }, Prefs.int(this, Prefs.BACKGROUND), dark) { i ->
                    Prefs.setInt(this, Prefs.BACKGROUND, i)
                    refreshPreview()
                }
            )
            box.addView(seekRow("Прозрачность панели", Prefs.OPACITY, 0, 100, "%", dark))
            box.addView(seekRow("Размытие фона (Android 12+)", Prefs.BLUR, 0, 100, "%", dark))
        }

        card(dark, "Акцент") { box ->
            box.addView(
                chipRow(Style.ACCENT_NAMES, Prefs.int(this, Prefs.ACCENT), dark) { i ->
                    Prefs.setInt(this, Prefs.ACCENT, i)
                    recreate()
                }
            )
            box.addView(seekRow("Оттенок своего цвета", Prefs.ACCENT_HUE, 0, 359, "°", dark))
        }

        card(dark, "Клавиши") { box ->
            box.addView(seekRow("Высота", Prefs.KEY_HEIGHT, 36, 60, " dp", dark))
            box.addView(seekRow("Скругление", Prefs.KEY_RADIUS, 0, 30, " dp", dark))
            box.addView(seekRow("Промежуток между клавишами", Prefs.KEY_GAP, 0, 8, " dp", dark))
            box.addView(sub("Стиль", dark))
            box.addView(
                chipRow(listOf("Стекло", "Матовые", "Контур", "iOS"), Prefs.int(this, Prefs.KEY_STYLE), dark) { i ->
                    Prefs.setInt(this, Prefs.KEY_STYLE, i)
                    refreshPreview()
                }
            )
            box.addView(switchRow("Ряд цифр над буквами", Prefs.NUMBER_ROW, dark))
            box.addView(seekRow("Обводка", Prefs.KEY_STROKE, 0, 3, " dp", dark))
            box.addView(seekRow("Блик на стекле", Prefs.KEY_HIGHLIGHT, 0, 100, "%", dark))
            box.addView(seekRow("Размер шрифта", Prefs.KEY_FONT, 14, 30, " sp", dark))
            box.addView(sub("Цвет букв", dark))
            box.addView(
                chipRow(listOf("Авто", "Светлые", "Тёмные"), Prefs.int(this, Prefs.TEXT_COLOR), dark) { i ->
                    Prefs.setInt(this, Prefs.TEXT_COLOR, i)
                    refreshPreview()
                }
            )
            box.addView(
                label("«Авто» подбирает цвет по контрасту с клавишей и фоном темы.", 12f, muted(dark)).apply {
                    setPadding(0, dp(4), 0, 0)
                }
            )
        }

        card(dark, "Адаптивный цвет по экрану") { box ->
            box.addView(label("Клавиатура смотрит на яркость экрана под собой и сама выбирает светлую или тёмную тему. Нужна служба доступности: она только считает яркость и ничего не сохраняет.", 13f, muted(dark)))
            box.addView(switchRow("Подстраивать под экран", Prefs.ADAPTIVE, dark))
            box.addView(switchRow("Живая линза (Android 13 и выше)", Prefs.LIVE_GLASS, dark))
            box.addView(label(if (ScreenProbe.connected) "Служба включена" else "Служба выключена", 13f, muted(dark)))
            box.addView(actionButton("Открыть настройки доступности") {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            })
        }

        card(dark, "Текст") { box ->
            box.addView(switchRow("Подсказки слов", Prefs.SUGGEST, dark))
            box.addView(switchRow("Автоисправление опечаток", Prefs.AUTOCORRECT, dark))
            box.addView(switchRow("Умная пунктуация и парные скобки", Prefs.SMART_PUNCTUATION, dark))
            box.addView(switchRow("История буфера обмена (до 20 записей)", Prefs.CLIPBOARD_HISTORY, dark))
            box.addView(label("История хранится только на устройстве. Android помечает чувствительный текст, и GlassBoard его пропускает.", 12f, muted(dark)).apply {
                setPadding(0, dp(2), 0, dp(6))
            })
            box.addView(switchRow("Предпросмотр буквы", Prefs.POPUP, dark))
            box.addView(switchRow("Заглавная после точки", Prefs.AUTO_CAP, dark))
            box.addView(switchRow("Двойной пробел ставит точку", Prefs.DOUBLE_SPACE, dark))
            box.addView(seekRow("Долгое нажатие", Prefs.LONG_PRESS, 200, 700, " мс", dark))
        }

        card(dark, "Личный словарь") { box ->
            box.addView(label("GlassBoard запоминает слова, которые ты часто используешь. Здесь их можно просмотреть и удалить.", 13f, muted(dark)))
            box.addView(spacer())
            personalDictionaryContent(box, dark)
        }

        card(dark, "Звук и отклик") { box ->
            box.addView(switchRow("Звук нажатия", Prefs.SOUND, dark))
            box.addView(
                label("Буквы, Shift/123, Enter, пробел и Backspace звучат по-разному.", 12f, muted(dark))
            )
            box.addView(seekRow("Громкость", Prefs.SOUND_VOLUME, 0, 100, "%", dark))
            box.addView(seekRow("Вибрация (0 — выкл.)", Prefs.HAPTIC, 0, 30, " мс", dark))
        }

        card(dark, "Проверка") { box ->
            box.addView(
                EditText(this).apply {
                    hint = "Нажми сюда и попробуй печатать"
                    minLines = 2
                    textSize = 16f
                    setTextColor(primary(dark))
                    setHintTextColor(muted(dark))
                    background = roundRect(if (dark) c(0x33FFFFFF) else c(0xCCFFFFFF), 14)
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                }
            )
        }

        content.addView(
            label(
                "Внешний вид применяется при следующем открытии клавиатуры. " +
                    "Словарь учится на ваших словах. GlassBoard не использует интернет.",
                13f,
                muted(dark)
            ).apply {
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(4), dp(8), 0)
            }
        )
    }


    /** Shows words learned locally for enabled languages, with one-tap removal. */
    private fun personalDictionaryContent(box: LinearLayout, dark: Boolean) {
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val dictionaries = Layouts.enabled(Prefs.str(this, Prefs.LANGS))
            .associate { it.code to (it to Dictionary(this, it.code, it.alphabet)) }

        fun refresh() {
            list.removeAllViews()
            var count = 0
            dictionaries.values.forEach { (language, dictionary) ->
                val words = dictionary.learnedWords(60)
                if (words.isEmpty()) return@forEach
                list.addView(label(language.title, 14f, primary(dark), bold = true).apply {
                    setPadding(0, dp(8), 0, dp(4))
                })
                words.forEach { word ->
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        addView(label(word, 15f, primary(dark)), LinearLayout.LayoutParams(0, dp(38), 1f))
                        addView(TextView(this@MainActivity).apply {
                            text = "Удалить"
                            textSize = 12f
                            gravity = Gravity.CENTER
                            setTextColor(muted(dark))
                            setPadding(dp(10), dp(6), dp(10), dp(6))
                            setOnClickListener {
                                dictionary.forget(word)
                                refresh()
                            }
                        })
                    }
                    list.addView(row)
                    count++
                }
            }
            if (count == 0) {
                list.addView(label("Пока нет сохранённых пользовательских слов.", 13f, muted(dark)).apply {
                    setPadding(0, dp(8), 0, dp(4))
                })
            }
        }

        refresh()
        box.addView(list)
    }

    // ---------- live preview ----------

    private fun refreshPreview() {
        if (::previewBox.isInitialized) buildPreview()
    }

    /** Draws a small keyboard with the current settings, using the same drawables as the real one. */
    private fun buildPreview() {
        previewBox.removeAllViews()
        val look = Look(this)
        val f = KeyFactory(look)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(3), dp(4), dp(3), dp(8))
            background = f.panel()
        }
        val suggest = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Привет", "Приветик", "Приветствую").forEachIndexed { i, s ->
            suggest.addView(
                TextView(this).apply {
                    text = s
                    textSize = 15f
                    gravity = Gravity.CENTER
                    setTextColor(look.textColor)
                    typeface = if (i == 1) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                },
                LinearLayout.LayoutParams(0, -1, 1f)
            )
        }
        panel.addView(suggest, LinearLayout.LayoutParams(-1, dp(36)))
        listOf(
            listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
            listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
            listOf("SHIFT", "z", "x", "c", "v", "b", "n", "m", "BACK"),
            listOf("123", "EMOJI", ",", "SPACE", ".", "GLOBE", "ENTER")
        ).forEach { keys ->
            panel.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                val indent = keys.size == 9 && keys.all { it.length == 1 && it[0].isLetter() }
                if (indent) addView(View(this@MainActivity), LinearLayout.LayoutParams(0, 1, 0.5f))
                keys.forEach { k -> addView(previewKey(k, look, f), LinearLayout.LayoutParams(0, dp(look.keyHeight), weightOf(k))) }
                if (indent) addView(View(this@MainActivity), LinearLayout.LayoutParams(0, 1, 0.5f))
            })
        }
        previewBox.addView(panel, LinearLayout.LayoutParams(-1, -2))
    }

    private fun previewKey(k: String, look: Look, f: KeyFactory): View {
        val action = k == "ENTER"
        val color = if (action) Color.WHITE else look.textColor
        val icon = when (k) {
            "SHIFT" -> f.icon(KeyIcon.Kind.SHIFT, color, 1)
            "BACK" -> f.icon(KeyIcon.Kind.BACK, color)
            "GLOBE" -> f.icon(KeyIcon.Kind.GLOBE, color)
            "EMOJI" -> f.icon(KeyIcon.Kind.EMOJI, color)
            "ENTER" -> f.icon(KeyIcon.Kind.GO, color)
            else -> null
        }
        return TextView(this).apply {
            gravity = Gravity.CENTER
            isSingleLine = true
            setTextColor(color)
            textSize = when (k) {
                "SPACE" -> 13f
                "123", "ENTER" -> 16f
                "SHIFT", "BACK", "GLOBE", "EMOJI" -> 16f
                else -> look.font
            }
            text = when {
                icon != null -> ""
                k == "SPACE" -> "Русский"
                else -> k
            }
            background = f.key(action, special = k.length > 1 || k == "," || k == ".")
            if (icon != null) setCompoundDrawablesWithIntrinsicBounds(icon, null, null, null)
        }
    }

    private fun weightOf(k: String): Float = when (k) {
        "SPACE" -> 4.2f
        "SHIFT", "BACK", "123", "ABC", "#+=", "ENTER" -> 1.45f
        "GLOBE", "EMOJI" -> 0.95f
        "," , "." -> 0.8f
        else -> 1f
    }

    // ---------- building blocks ----------

    private fun card(dark: Boolean, title: String, body: (LinearLayout) -> Unit) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(16))
            background = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                setColor(if (dark) c(0x26FFFFFF) else c(0x80FFFFFF))
                setStroke(dp(1), if (dark) c(0x33FFFFFF) else c(0xB3FFFFFF))
            }
        }
        box.addView(
            label(title.uppercase(), 11f, muted(dark)).apply {
                letterSpacing = 0.12f
                setPadding(0, 0, 0, dp(8))
            }
        )
        body(box)
        content.addView(box, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
    }

    private fun sub(text: String, dark: Boolean): TextView =
        label(text, 15f, primary(dark)).apply { setPadding(0, dp(8), 0, dp(6)) }

    /** Single choice. */
    private fun chipRow(labels: List<String>, selected: Int, dark: Boolean, onSelect: (Int) -> Unit): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val chips = labels.map { text -> makeChip(text) }
        fun paint(sel: Int) {
            chips.forEachIndexed { i, chip -> paintChip(chip, i == sel, dark) }
        }
        chips.forEachIndexed { i, chip ->
            chip.setOnClickListener {
                paint(i)
                onSelect(i)
            }
            row.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, 0, dp(8), 0) })
        }
        paint(selected)
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
    }

    /** Several languages can be on at once. At least one stays on. */
    private fun multiChipRow(dark: Boolean): View {
        val selected = Prefs.str(this, Prefs.LANGS).split(",").filter { it.isNotEmpty() }.toMutableSet()
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val codes = Layouts.ALL.keys.toList()
        val chips = codes.map { code -> makeChip(Layouts.ALL.getValue(code).title) }
        chips.forEachIndexed { i, chip ->
            val code = codes[i]
            paintChip(chip, code in selected, dark)
            chip.setOnClickListener {
                if (code in selected) {
                    if (selected.size > 1) selected.remove(code)
                } else {
                    selected.add(code)
                }
                Prefs.setStr(this, Prefs.LANGS, codes.filter { it in selected }.joinToString(","))
                chips.forEachIndexed { j, other -> paintChip(other, codes[j] in selected, dark) }
            }
            row.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, 0, dp(8), 0) })
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
    }

    private fun makeChip(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 14f
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(8), dp(14), dp(8))
    }

    private fun paintChip(chip: TextView, on: Boolean, dark: Boolean) {
        chip.setTextColor(if (on) Color.WHITE else primary(dark))
        chip.background = if (on) roundRect(Style.accent(this), 20)
        else roundRect(if (dark) c(0x26FFFFFF) else c(0x66FFFFFF), 20)
    }

    /** Slider with a live value label. Every change updates the preview. */
    private fun seekRow(title: String, key: String, min: Int, max: Int, unit: String, dark: Boolean): View {
        val value = label("", 14f, muted(dark))
        val bar = SeekBar(this).apply {
            this.max = max - min
            progress = Prefs.int(this@MainActivity, key) - min
        }
        value.text = "${bar.progress + min}$unit"
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                value.text = "${p + min}$unit"
                if (fromUser) {
                    Prefs.setInt(this@MainActivity, key, p + min)
                    refreshPreview()
                }
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(label(title, 15f, primary(dark)), LinearLayout.LayoutParams(0, -2, 1f))
            addView(value)
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, dp(4))
            addView(header)
            addView(bar)
        }
    }

    private fun switchRow(title: String, key: String, dark: Boolean): View {
        val sw = Switch(this).apply {
            isChecked = Prefs.bool(this@MainActivity, key)
            setOnCheckedChangeListener { _, on ->
                Prefs.setBool(this@MainActivity, key, on)
                refreshPreview()
            }
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
            addView(label(title, 15f, primary(dark)), LinearLayout.LayoutParams(0, -2, 1f))
            addView(sw)
        }
    }

    private fun actionButton(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        gravity = Gravity.CENTER
        textSize = 16f
        setTextColor(Color.WHITE)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        background = roundRect(Style.accent(this@MainActivity), 14)
        setOnClickListener { onClick() }
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false): TextView = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun spacer(): View = View(this).apply { minimumHeight = dp(8) }

    private fun roundRect(color: Int, radiusDp: Int) = GradientDrawable().apply {
        cornerRadius = dp(radiusDp).toFloat()
        setColor(color)
    }

    private fun primary(dark: Boolean): Int = if (dark) Color.WHITE else c(0xFF182333)
    private fun muted(dark: Boolean): Int = if (dark) c(0xFFB8C2D6) else c(0xFF64748B)

    // ---------- status ----------

    private fun updateStatus() {
        val component = ComponentName(this, GlassKeyboardService::class.java).flattenToString()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = imm.enabledInputMethodList.any { it.id == component }
        val selected = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD
        ) == component

        status.text = when {
            selected -> "✓ GlassBoard включена и выбрана"
            enabled -> "✓ GlassBoard включена. Осталось выбрать её"
            else -> "○ GlassBoard пока не включена"
        }
    }

    private fun c(argb: Long): Int = argb.toInt()

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
