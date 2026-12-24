package com.glassboard.keyboard

/**
 * Key layouts. Special keys are written as tokens:
 * SHIFT, BACK, GLOBE, SPACE, ENTER, 123, ABC.
 */
object Layouts {
    /** Short code shown in the header, and full name shown on the space bar. */
    val LANGUAGES = listOf("EN" to "English", "RU" to "Русский", "PL" to "Polski")

    const val PL_INDEX = 2

    private val LATIN = listOf(
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
        listOf("SHIFT", "z", "x", "c", "v", "b", "n", "m", "BACK")
    )

    private val CYRILLIC = listOf(
        listOf("й", "ц", "у", "к", "е", "н", "г", "ш", "щ", "з", "х"),
        listOf("ф", "ы", "в", "а", "п", "р", "о", "л", "д", "ж", "э"),
        listOf("SHIFT", "я", "ч", "с", "м", "и", "т", "ь", "б", "ю", "BACK")
    )

    /** Letter layouts, indexed like LANGUAGES. */
    val LETTERS: List<List<List<String>>> = listOf(LATIN, CYRILLIC, LATIN)

    val SYMBOLS = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("@", "#", "$", "%", "&", "-", "+", "(", ")", "/"),
        listOf("=", "*", "\"", "'", ":", ";", "!", "?", "BACK")
    )

    /** Polish diacritics, offered on long-press of the base letter. */
    val ACCENTS: Map<String, List<String>> = mapOf(
        "a" to listOf("ą"),
        "c" to listOf("ć"),
        "e" to listOf("ę"),
        "l" to listOf("ł"),
        "n" to listOf("ń"),
        "o" to listOf("ó"),
        "s" to listOf("ś"),
        "z" to listOf("ź", "ż")
    )

    val SPECIAL = setOf("SHIFT", "BACK", "GLOBE", "SPACE", "ENTER", "123", "ABC")
}
