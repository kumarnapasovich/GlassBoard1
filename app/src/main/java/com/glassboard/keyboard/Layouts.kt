package com.glassboard.keyboard

/**
 * Keyboard layouts. Special keys are tokens: SHIFT, BACK, GLOBE, SPACE, ENTER,
 * 123, ABC, #+=, EMOJI.
 */
object Layouts {
    class Lang(
        val code: String,
        val short: String,
        val title: String,
        val rows: List<List<String>>,
        val accents: Map<String, List<String>> = emptyMap()
    ) {
        /** Letters on the keyboard, used for typo correction. */
        val alphabet: String
            get() = rows.flatten().filter { it.length == 1 && it[0].isLetter() }.joinToString("")
    }

    private val QWERTY = listOf(
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
        row3(listOf("z", "x", "c", "v", "b", "n", "m"))
    )

    private fun row3(letters: List<String>): List<String> = listOf("SHIFT") + letters + listOf("BACK")

    private val ALL_LANGS = listOf(
        Lang("en", "EN", "English", QWERTY),
        Lang(
            "ru", "RU", "Русский",
            listOf(
                listOf("й", "ц", "у", "к", "е", "н", "г", "ш", "щ", "з", "х"),
                listOf("ф", "ы", "в", "а", "п", "р", "о", "л", "д", "ж", "э"),
                row3(listOf("я", "ч", "с", "м", "и", "т", "ь", "б", "ю"))
            )
        ),
        Lang(
            "pl", "PL", "Polski", QWERTY,
            mapOf(
                "a" to listOf("ą"), "c" to listOf("ć"), "e" to listOf("ę"), "l" to listOf("ł"),
                "n" to listOf("ń"), "o" to listOf("ó"), "s" to listOf("ś"), "z" to listOf("ź", "ż")
            )
        ),
        Lang(
            "uk", "UK", "Українська",
            listOf(
                listOf("й", "ц", "у", "к", "е", "н", "г", "ш", "щ", "з", "х"),
                listOf("ф", "і", "в", "а", "п", "р", "о", "л", "д", "ж", "є"),
                row3(listOf("я", "ч", "с", "м", "и", "т", "ь", "б", "ю", "ї"))
            )
        ),
        Lang(
            "de", "DE", "Deutsch",
            listOf(
                listOf("q", "w", "e", "r", "t", "z", "u", "i", "o", "p", "ü"),
                listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "ö", "ä"),
                row3(listOf("y", "x", "c", "v", "b", "n", "m"))
            ),
            mapOf("s" to listOf("ß"))
        ),
        Lang(
            "es", "ES", "Español",
            listOf(
                listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
                listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "ñ"),
                row3(listOf("z", "x", "c", "v", "b", "n", "m"))
            ),
            mapOf(
                "a" to listOf("á"), "e" to listOf("é"), "i" to listOf("í"),
                "o" to listOf("ó"), "u" to listOf("ú", "ü")
            )
        ),
        Lang(
            "fr", "FR", "Français",
            listOf(
                listOf("a", "z", "e", "r", "t", "y", "u", "i", "o", "p"),
                listOf("q", "s", "d", "f", "g", "h", "j", "k", "l", "m"),
                row3(listOf("w", "x", "c", "v", "b", "n"))
            ),
            mapOf(
                "a" to listOf("à", "â", "æ"), "e" to listOf("é", "è", "ê", "ë"), "i" to listOf("î", "ï"),
                "o" to listOf("ô", "œ"), "u" to listOf("ù", "û", "ü"), "c" to listOf("ç"), "y" to listOf("ÿ")
            )
        )
    )

    val ALL: Map<String, Lang> = ALL_LANGS.associateBy { it.code }

    /** Languages enabled in settings, in the fixed display order. Never empty. */
    fun enabled(codes: String): List<Lang> {
        val wanted = codes.split(",").map { it.trim() }.toSet()
        val list = ALL_LANGS.filter { it.code in wanted }
        return if (list.isEmpty()) listOf(ALL.getValue("en")) else list
    }

    val SYMBOLS1 = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("@", "#", "$", "%", "&", "-", "+", "(", ")", "/"),
        listOf("#+=", ".", ",", "?", "!", "'", "BACK")
    )

    val SYMBOLS2 = listOf(
        listOf("~", "`", "|", "•", "√", "π", "÷", "×", "¶", "∆"),
        listOf("£", "¢", "€", "¥", "^", "°", "=", "{", "}", "\\"),
        listOf("123", ".", ",", "?", "!", "'", "BACK")
    )

    /** Extra characters revealed by holding punctuation keys. */
    val LONG_PRESS_ALT: Map<String, List<String>> = mapOf(
        "." to listOf("…", "•", "·", "。"),
        "," to listOf("؛", "、", "，"),
        "?" to listOf("¿", "⁇"),
        "!" to listOf("¡", "‼"),
        "-" to listOf("—", "–", "‑", "−", "_"),
        "'" to listOf("’", "‘", "´", "ˈ"),
        "\"" to listOf("“", "”", "„", "‟"),
        "(" to listOf("[", "{", "〈", "《"),
        ")" to listOf("]", "}", "〉", "》"),
        "/" to listOf("\\", "|", "÷", "⁄"),
        "@" to listOf("©", "®", "™", "℠"),
        "$" to listOf("€", "£", "¥", "₽", "₹", "₩", "₺", "₴", "₫", "₦", "₱"),
        "#" to listOf("№", "§"),
        "%" to listOf("‰", "‱"),
        "+" to listOf("±", "∓"),
        "=" to listOf("≠", "≈", "≡", "≃"),
        "<" to listOf("≤", "≪", "«"),
        ">" to listOf("≥", "≫", "»"),
        "^" to listOf("↑", "↓", "↔", "⇧"),
        "|" to listOf("¦", "‖"),
        "~" to listOf("≈", "∼", "˜"),
        "\`" to listOf("´", "ˋ"),
        "€" to listOf("£", "¥", "₽", "₹", "₩", "₺", "₴")
    )

    /** Digit or symbol shown first when a letter is held down, as in Gboard. */
    val ALT: Map<String, String> = mapOf(
        "q" to "1", "w" to "2", "e" to "3", "r" to "4", "t" to "5",
        "y" to "6", "u" to "7", "i" to "8", "o" to "9", "p" to "0",
        "a" to "@", "s" to "#", "d" to "$", "f" to "_", "g" to "&",
        "h" to "-", "j" to "+", "k" to "(", "l" to ")", "z" to "*",
        "x" to "\"", "c" to "'", "v" to ":", "b" to ";", "n" to "!", "m" to "?",
        "й" to "1", "ц" to "2", "у" to "3", "к" to "4", "е" to "5", "н" to "6",
        "г" to "7", "ш" to "8", "щ" to "9", "з" to "0", "х" to "-", "ф" to "@",
        "ы" to "#", "в" to "$", "а" to "&", "п" to "(", "р" to ")", "о" to "/",
        "л" to "+", "д" to "=", "ж" to "*", "э" to "\"", "я" to "%", "ч" to "?",
        "с" to "!", "м" to ",", "и" to ":", "т" to ";", "ь" to "~", "б" to "'", "ю" to "!"
    )

    val SPECIAL = setOf("SHIFT", "BACK", "GLOBE", "SPACE", "ENTER", "123", "ABC", "#+=", "EMOJI")
}
