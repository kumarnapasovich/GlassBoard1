package com.glassboard.keyboard

import android.content.Context

/**
 * Word list for one language: a bundled base list (most common words first)
 * plus the words the user types. Each time the user types a word it moves up.
 *
 * Lookups are cheap on every key press:
 * - [completions] binary-searches a sorted word index instead of scanning the list.
 * - Frequency order is recomputed lazily, only when something needs it, so
 *   committing a word does not re-sort the whole dictionary.
 */
class Dictionary(context: Context, private val code: String, private val alphabet: String) {
    private val base = HashMap<String, Int>()
    private val learned = HashMap<String, Int>()
    private val allWords = HashSet<String>()

    // Frequency order (most common first). Rebuilt lazily after a change.
    private var ordered: List<String> = emptyList()
    private var orderDirty = true

    // Lexicographic index for prefix lookups. Rebuilt only when a new word appears.
    private var lex: Array<String> = emptyArray()
    private var lexDirty = true

    private val priorCache = HashMap<String, Map<Char, Double>>()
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
        allWords.addAll(base.keys)
        allWords.addAll(learned.keys)
    }

    private fun score(w: String): Int = (base[w] ?: 0) + (learned[w] ?: 0) * 300

    /** Most common first. Sorted on demand, once per change. */
    private fun words(): List<String> {
        if (orderDirty) {
            ordered = allWords.sortedByDescending { score(it) }
            orderDirty = false
        }
        return ordered
    }

    /** Sorted index of all words for binary-search prefix lookups. */
    private fun index(): Array<String> {
        if (lexDirty) {
            lex = allWords.sorted().toTypedArray()
            lexDirty = false
        }
        return lex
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
        val found = if (at == 0) words().take(400) else completions(lower, 60)
        val weights = HashMap<Char, Double>()
        var total = 0.0
        found.forEachIndexed { rank, w ->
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

    fun contains(word: String): Boolean = allWords.contains(word)

    fun top(limit: Int): List<String> = words().take(limit)

    /** Words that start with [prefix] (already lowercase), most common first. */
    fun completions(prefix: String, limit: Int): List<String> {
        if (prefix.isEmpty()) return emptyList()
        val idx = index()
        // First index whose word is >= prefix, then walk the run of words that start with it.
        var lo = 0
        var hi = idx.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (idx[mid] < prefix) lo = mid + 1 else hi = mid
        }
        val matches = ArrayList<String>()
        var i = lo
        while (i < idx.size && idx[i].startsWith(prefix)) {
            if (idx[i].length > prefix.length) matches.add(idx[i])
            i++
        }
        return matches.sortedByDescending { score(it) }.take(limit)
    }

    data class CorrectionMatch(val word: String, val edits: Int, val frequency: Int)

    /**
     * Finds known words one edit away, then expands to two edits only when the
     * first pass has no match and [allowTwoEdits] is set. The two-edit pass is
     * expensive, so callers only ask for it on words long enough to accept it.
     */
    fun correctionCandidates(word: String, limit: Int = 12, allowTwoEdits: Boolean = true): List<CorrectionMatch> {
        if (word.length < 2 || limit <= 0) return emptyList()

        val oneEdit = edits1(word)
            .asSequence()
            .filter { contains(it) }
            .distinct()
            .map { CorrectionMatch(it, 1, score(it)) }
            .sortedByDescending { it.frequency }
            .take(limit)
            .toList()
        if (oneEdit.isNotEmpty() || !allowTwoEdits) return oneEdit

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

    /**
     * Glide decoder. It ranks every plausible path match instead of returning the
     * first dictionary entry. Extra crossed keys are tolerated but penalized, so
     * smooth paths with a little finger drift still resolve to the intended word.
     */
    fun glide(path: String): String? {
        if (path.length < 3) return null
        val compact = buildString {
            path.forEach { ch -> if (isEmpty() || last() != ch) append(ch) }
        }
        if (compact.length < 3) return null

        val first = compact.first()
        val last = compact.last()
        val uniquePath = compact.toSet().size
        var best: String? = null
        var bestScore = Int.MIN_VALUE

        for (word in words()) {
            if (word.length < 2 || word.first() != first || word.last() != last) continue
            if (word.length > compact.length + 1 || !isSubsequence(word, compact)) continue
            val uniqueWord = word.toSet().size
            if (uniqueWord * 10 < uniquePath * 6) continue

            // Fewer skipped path keys means a closer geometric trace. Word frequency
            // remains important, but no longer decides every ambiguous glide alone.
            val skipped = compact.length - word.length
            val repeatedBonus = if (word.length >= 4 && word.any { ch -> word.count { it == ch } > 1 }) 180 else 0
            val candidateScore = score(word) - skipped * 900 + repeatedBonus
            if (candidateScore > bestScore) {
                bestScore = candidateScore
                best = word
            }
        }
        return best
    }

    private fun isSubsequence(word: String, path: String): Boolean {
        var i = 0
        for (ch in path) {
            if (i < word.length && word[i] == ch) i++
        }
        return i == word.length
    }

    fun learn(word: String) {
        val w = word.lowercase()
        if (w.length < 2 || w.any { !it.isLetter() }) return
        if (allWords.add(w)) lexDirty = true
        learned[w] = (learned[w] ?: 0) + 1
        // Only the order and the prior change; nothing is re-sorted until it is needed.
        orderDirty = true
        priorCache.clear()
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
