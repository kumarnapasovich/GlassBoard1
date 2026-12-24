package com.glassboard.keyboard

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
            box.addView(label("Языки для переключения кнопкой 🌐", 13f, muted(dark)))
            box.addView(spacer())
            box.addView(multiChipRow(dark))
        }

        card(dark, "Тема") { box ->
            box.addView(
                chipRow(listOf("Системная", "Светлая", "Тёмная"), Prefs.int(this, Prefs.THEME), dark) { i ->
                    Prefs.setInt(this, Prefs.THEME, i)
                    recreate()
                }
            )
        }

        card(dark, "Фон стекла") { box ->
            box.addView(
                chipRow(Style.BACKGROUNDS.map { it.name }, Prefs.int(this, Prefs.BACKGROUND), dark) { i ->
                    Prefs.setInt(this, Prefs.BACKGROUND, i)
                }
            )
            box.addView(seekRow("Прозрачность", Prefs.OPACITY, 100, "%", dark))
            box.addView(seekRow("Размытие фона (Android 12+)", Prefs.BLUR, 100, "%", dark))
        }

        card(dark, "Акцент") { box ->
            box.addView(
                chipRow(Style.ACCENTS.map { it.first }, Prefs.int(this, Prefs.ACCENT), dark) { i ->
                    Prefs.setInt(this, Prefs.ACCENT, i)
                    recreate()
                }
            )
        }

        card(dark, "Кнопки") { box ->
            box.addView(label("Размер", 15f, primary(dark)))
            box.addView(spacer())
            box.addView(
                chipRow(listOf("Малые", "Средние", "Большие"), Prefs.int(this, Prefs.KEY_HEIGHT), dark) { i ->
                    Prefs.setInt(this, Prefs.KEY_HEIGHT, i)
                }
            )
            box.addView(spacer())
            box.addView(label("Стиль", 15f, primary(dark)))
            box.addView(spacer())
            box.addView(
                chipRow(listOf("Стекло", "Матовые", "Контур"), Prefs.int(this, Prefs.KEY_STYLE), dark) { i ->
                    Prefs.setInt(this, Prefs.KEY_STYLE, i)
                }
            )
            box.addView(spacer())
            box.addView(label("Форма", 15f, primary(dark)))
            box.addView(spacer())
            box.addView(
                chipRow(listOf("Скругл.", "Капсула", "Квадрат"), Prefs.int(this, Prefs.KEY_SHAPE), dark) { i ->
                    Prefs.setInt(this, Prefs.KEY_SHAPE, i)
                }
            )
            box.addView(seekRow("Размер шрифта", Prefs.KEY_FONT, 30, " sp", dark, minValue = 14))
        }

        card(dark, "Текст") { box ->
            box.addView(switchRow("Подсказки слов", Prefs.SUGGEST, dark))
            box.addView(switchRow("Автоисправление опечаток", Prefs.AUTOCORRECT, dark))
            box.addView(switchRow("Предпросмотр буквы", Prefs.POPUP, dark))
            box.addView(switchRow("Заглавная после точки", Prefs.AUTO_CAP, dark))
            box.addView(switchRow("Двойной пробел ставит точку", Prefs.DOUBLE_SPACE, dark))
        }

        card(dark, "Отклик") { box ->
            box.addView(switchRow("Звук нажатия", Prefs.SOUND, dark))
            box.addView(seekRow("Вибрация (0 — выкл.)", Prefs.HAPTIC, 30, " мс", dark))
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
                "Изменения фона и клавиш применяются при следующем открытии клавиатуры. " +
                    "Словари базовые; клавиатура учит слова, которые вы печатаете. " +
                    "GlassBoard не использует интернет.",
                13f,
                muted(dark)
            ).apply {
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(4), dp(8), 0)
            }
        )
    }

    // ---------- building blocks ----------

    /** A glass card. The body lambda receives the card's inner layout. */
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

    /** Single choice: one chip is selected. */
    private fun chipRow(labels: List<String>, selected: Int, dark: Boolean, onSelect: (Int) -> Unit): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val chips = labels.map { text -> makeChip(text, dark) }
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

    /** Several languages can be on at once. The last enabled language cannot be turned off. */
    private fun multiChipRow(dark: Boolean): View {
        val selected = Prefs.str(this, Prefs.LANGS).split(",").filter { it.isNotEmpty() }.toMutableSet()
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val codes = Layouts.ALL.keys.toList()
        val chips = codes.map { code -> makeChip(Layouts.ALL.getValue(code).title, dark) }
        chips.forEachIndexed { i, chip ->
            val code = codes[i]
            paintChip(chip, code in selected, dark)
            chip.setOnClickListener {
                if (code in selected) {
                    if (selected.size > 1) selected.remove(code)
                } else {
                    selected.add(code)
                }
                Prefs.setStr(this, Prefs.LANGS, Layouts.ALL.keys.filter { it in selected }.joinToString(","))
                chips.forEachIndexed { j, c -> paintChip(c, codes[j] in selected, dark) }
            }
            row.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, 0, dp(8), 0) })
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
    }

    private fun makeChip(text: String, dark: Boolean): TextView = TextView(this).apply {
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

    private fun seekRow(
        title: String,
        key: String,
        maxValue: Int,
        unit: String,
        dark: Boolean,
        minValue: Int = 0
    ): View {
        val value = label("", 14f, muted(dark))
        val bar = SeekBar(this).apply {
            max = maxValue - minValue
            progress = Prefs.int(this@MainActivity, key) - minValue
        }
        value.text = "${bar.progress + minValue}$unit"
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                value.text = "${p + minValue}$unit"
                if (fromUser) Prefs.setInt(this@MainActivity, key, p + minValue)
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
            setOnCheckedChangeListener { _, on -> Prefs.setBool(this@MainActivity, key, on) }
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
