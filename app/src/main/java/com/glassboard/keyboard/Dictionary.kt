package com.glassboard.keyboard

import android.content.Context
import java.util.concurrent.ConcurrentHashMap

/**
 * Word list for one language: a bundled base list (most common words first)
 * plus the words the user types. Each time the user types a word it moves up.
 */
class Dictionary(context: Context, private val code: String, private val alphabet: String) {
    private val base = HashMap<String, Int>()
    private val learned = ConcurrentHashMap<String, Int>()
    @Volatile private var ordered: List<String> = emptyList()
    private val priorCache = ConcurrentHashMap<String, Map<Char, Double>>()
    @Volatile private var firstLetterBuckets: Map<Char, List<String>> = emptyMap()
    @Volatile private var twoLetterBuckets: Map<String, List<String>> = emptyMap()
    private val store = context.getSharedPreferences("learned_words", Context.MODE_PRIVATE)
    private val storeKey = "words_$code"

    init {
        try {
            context.assets.open("dict/$code.txt").bufferedReader().useLines { lines ->
                var rank = 0
                lines.forEach { raw ->
                    val w = raw.trim().lowercase()
                    if (w.isNotEmpty() && !base.containsKey(w)) {
                        base[w] = 100_000 - rank
                        rank++
                    }
                }
            }
        } catch (_: Exception) {
            // No bundled list: learned words still work.
        }
        store.getString(storeKey, "")?.split("|")?.forEach { entry ->
            val parts = entry.split(":")
            if (parts.size == 2) parts[1].toIntOrNull()?.let { learned[parts[0]] = it }
        }
        rebuild()
    }

    private fun score(w: String): Int = (base[w] ?: 0) + (learned[w] ?: 0) * 300

    private fun rebuild() {
        // Publish an immutable snapshot atomically. Touch scoring can keep reading
        // the previous snapshot while a newly learned dictionary is being ranked.
        val rebuilt = (base.keys + learned.keys).toSet().sortedByDescending { score(it) }
        val first = HashMap<Char, MutableList<String>>()
        val pairs = HashMap<String, MutableList<String>>()
        rebuilt.forEach { word ->
            if (word.isNotEmpty()) first.getOrPut(word[0]) { ArrayList() }.add(word)
            if (word.length >= 2) pairs.getOrPut(word.substring(0, 2)) { ArrayList() }.add(word)
        }
        firstLetterBuckets = first.mapValues { it.value.toList() }
        twoLetterBuckets = pairs.mapValues { it.value.toList() }
        ordered = rebuilt
        priorCache.clear()
    }

    /**
     * How likely each letter is to come next after [prefix], from the most common
     * words that continue it. With an empty prefix it gives the usual first letters.
     * Values sum to 1. Cached per prefix until the word list changes.
     */
    fun nextLetters(prefix: String): Map<Char, Double> {
        val lower = prefix.lowercase()
        priorCache[lower]?.let { return it }
        val at = lower.length
        val words = if (at == 0) ordered.take(400) else completions(lower, 60)
        val weights = HashMap<Char, Double>()
        var total = 0.0
        words.forEachIndexed { rank, w ->
            if (at < w.length) {
                val weight = 1.0 / (rank + 4)
                weights[w[at]] = (weights[w[at]] ?: 0.0) + weight
                total += weight
            }
        }
        val result: Map<Char, Double> =
            if (total == 0.0) emptyMap() else weights.mapValues { it.value / total }
        if (priorCache.size > 64) priorCache.clear()
        priorCache[lower] = result
        return result
    }

    fun contains(word: String): Boolean = base.containsKey(word) || learned.containsKey(word)

    fun top(limit: Int): List<String> = ordered.take(limit)

    /** Words that start with [prefix] (already lowercase), most common first. */
    fun completions(prefix: String, limit: Int): List<String> {
        if (prefix.isEmpty()) return emptyList()
        val candidates = if (prefix.length >= 2) {
            twoLetterBuckets[prefix.substring(0, 2)].orEmpty()
        } else {
            firstLetterBuckets[prefix[0]].orEmpty()
        }
        return candidates.asSequence()
            .filter { it.length > prefix.length && it.startsWith(prefix) }
            .take(limit)
            .toList()
    }

    data class CorrectionMatch(val word: String, val edits: Int, val frequency: Int)

    /**
     * Finds known words one edit away, then expands to two edits only when the
     * first pass has no match. The bounded expansion avoids scanning the full
     * dictionary on every space press.
     */
    fun correctionCandidates(word: String, limit: Int = 12): List<CorrectionMatch> {
        if (word.length < 2 || limit <= 0) return emptyList()

        val oneEdit = edits1(word)
            .asSequence()
            .filter { contains(it) }
            .distinct()
            .map { CorrectionMatch(it, 1, score(it)) }
            .sortedByDescending { it.frequency }
            .take(limit)
            .toList()
        if (oneEdit.isNotEmpty()) return oneEdit

        val twoEdit = LinkedHashSet<String>()
        for (intermediate in edits1(word)) {
            for (candidate in edits1(intermediate)) {
                if (candidate != word && contains(candidate)) {
                    twoEdit.add(candidate)
                    if (twoEdit.size >= 3000) break
                }
            }
            if (twoEdit.size >= 3000) break
        }
        return twoEdit
            .map { CorrectionMatch(it, 2, score(it)) }
            .sortedByDescending { it.frequency }
            .take(limit)
    }

    /** Backwards-compatible best one-edit correction. */
    fun correction(word: String): String? =
        correctionCandidates(word, 1).firstOrNull()?.takeIf { it.edits == 1 }?.word

    /** Swipe typing: the most common word that starts and ends where the path does and follows its letters. */
    fun glide(path: String): String? {
        if (path.length < 3) return null
        val first = path.first()
        val last = path.last()
        val pathLetters = path.toSet().size
        return ordered.asSequence()
            .filter { it.length >= 2 && it.first() == first && it.last() == last }
            .filter { isSubsequence(it, path) && it.toSet().size * 10 >= pathLetters * 7 }
            .firstOrNull()
    }

    private fun isSubsequence(word: String, path: String): Boolean {
        var i = 0
        for (ch in path) {
            if (i < word.length && word[i] == ch) i++
        }
        return i == word.length
    }

    /** Most frequently used words added by the user, for the personal dictionary screen. */
    fun learnedWords(limit: Int = 100): List<String> =
        learned.entries.sortedByDescending { it.value }.take(limit).map { it.key }

    /** Removes a learned boost. A word in the bundled base dictionary remains valid. */
    fun forget(word: String) {
        if (learned.remove(word.lowercase()) != null) {
            rebuild()
            persistLearned()
        }
    }

    fun learn(word: String) {
        val w = word.lowercase()
        if (w.length < 2 || w.any { !it.isLetter() }) return
        learned[w] = (learned[w] ?: 0) + 1
        rebuild()
        persistLearned()
    }

    private fun persistLearned() {
        store.edit().putString(
            storeKey,
            learned.entries.sortedByDescending { it.value }.take(2000)
                .joinToString("|") { "${it.key}:${it.value}" }
        ).apply()
    }

    private fun edits1(w: String): Set<String> {
        val out = HashSet<String>()
        for (i in 0..w.length) {
            for (ch in alphabet) out.add(w.substring(0, i) + ch + w.substring(i))
        }
        for (i in w.indices) {
            out.add(w.substring(0, i) + w.substring(i + 1))
            for (ch in alphabet) out.add(w.substring(0, i) + ch + w.substring(i + 1))
        }
        for (i in 0 until w.length - 1) {
            out.add(w.substring(0, i) + w[i + 1] + w[i] + w.substring(i + 2))
        }
        return out
    }
}
