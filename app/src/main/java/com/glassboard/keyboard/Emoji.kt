package com.glassboard.keyboard

import android.content.Context

/**
 * Full Unicode Emoji catalog. The bundled data is generated from Unicode Emoji 18.0
 * emoji-test.txt and keeps fully-qualified sequences (flags, professions, families,
 * ZWJ combinations and skin-tone variants) intact.
 *
 * Glyph artwork is rendered by the Android system emoji font. Newer sequences may
 * display as fallback glyphs on Android versions whose font predates that sequence.
 */
object Emoji {
    private data class Entry(val group: String, val value: String, val name: String)

    @Volatile private var loaded = false
    @Volatile private var entries: List<Entry> = emptyList()
    @Volatile private var categories: List<Pair<String, List<String>>> = emptyList()
    @Volatile private var russianNames: Map<String, String> = emptyMap()

    val CATEGORIES: List<Pair<String, List<String>>>
        get() = categories

    /** Call once from the IME service before showing the emoji panel. */
    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        val parsed = ArrayList<Entry>(4000)
        try {
            context.applicationContext.assets.open("emoji-catalog.tsv").bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.forEach { line ->
                    if (line.isBlank() || line.startsWith("#")) return@forEach
                    val parts = line.split('\t', limit = 3)
                    if (parts.size == 3) parsed += Entry(parts[0], parts[1], parts[2])
                }
            }
        } catch (_: Exception) {
            // Keep the keyboard usable if an OEM build strips the optional catalog asset.
        }
        entries = parsed
        val ru = HashMap<String, String>(2200)
        try {
            context.applicationContext.assets.open("emoji-names-ru.tsv").bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.forEach { line ->
                    if (line.isBlank() || line.startsWith("#")) return@forEach
                    val parts = line.split('\t', limit = 2)
                    if (parts.size == 2) ru[parts[0].replace("\uFE0F", "")] = parts[1]
                }
            }
        } catch (_: Exception) {
            // English CLDR names remain searchable if localized annotations are unavailable.
        }
        russianNames = ru
        val icons = mapOf(
            "Smileys & Emotion" to "😀",
            "People & Body" to "👋",
            "Animals & Nature" to "🐶",
            "Food & Drink" to "🍎",
            "Travel & Places" to "🚗",
            "Activities" to "⚽",
            "Objects" to "💡",
            "Symbols" to "❤️",
            "Flags" to "🏁"
        )
        val order = icons.keys.toList()
        val byGroup = parsed.groupBy { it.group }
        categories = order.mapNotNull { group ->
            val values = byGroup[group].orEmpty().map { it.value }.distinct()
            if (values.isEmpty()) null else icons.getValue(group) to values
        }
        loaded = true
    }

    /** Prefix search over CLDR short names; matching is locale-independent. */
    fun search(query: String): List<String> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return entries.asSequence()
            .filter { entry ->
                val localized = russianNames[entry.value.replace("\uFE0F", "")].orEmpty()
                (entry.name + " " + localized).lowercase()
                    .split(Regex("[^\\p{L}\\p{N}]+"))
                    .any { it.startsWith(q) }
            }
            .map { it.value }
            .distinct()
            .take(200)
            .toList()
    }

    /** Skin-tone choices for a single base emoji; the catalog itself also contains full sequences. */
    fun toneVariants(e: String): List<String>? {
        if (e.codePointCount(0, e.length) != 1) return null
        val cp = e.codePointAt(0)
        val toned = cp == 0x261D || cp == 0x1F4AA || cp in 0x270A..0x270D ||
            cp in 0x1F446..0x1F450 || cp in 0x1F466..0x1F478 && cp !in 0x1F46A..0x1F46D && cp != 0x1F46F ||
            cp in 0x1F481..0x1F483 || cp in 0x1F485..0x1F487 || cp in 0x1F645..0x1F64F ||
            cp in 0x1F9D1..0x1F9DD
        if (!toned) return null
        return (0 until 5).map { e + String(Character.toChars(0x1F3FB + it)) }
    }
}
