package com.neuralkey.core.prediction

import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Spelling correction with the Symmetric Delete algorithm (SymSpell).
 * Each delete of a dictionary word's prefix is stored as a 32-bit hash packed with the word index
 * in one sorted LongArray, so the index stays small. A hash collision only adds a candidate that
 * the edit-distance check rejects, so results stay exact.
 */
class SymSpellIndex(
    words: List<String>,
    private val maxEditDistance: Int = PredictionConfig.MAX_EDIT_DISTANCE,
    private val prefixLength: Int = PredictionConfig.PREFIX_LENGTH,
) {
    data class Match(val wordIndex: Int, val distance: Int)

    private val words: Array<IntArray> = Array(words.size) { words[it].codePointArray() }
    private val entries: LongArray

    init {
        var buffer = LongArray(maxOf(16, words.size * 24))
        var count = 0
        val deletes = HashList()
        for ((index, word) in this.words.withIndex()) {
            deletes.size = 0
            collectDeletes(word.copyOf(minOf(word.size, prefixLength)), deletes)
            if (count + deletes.size > buffer.size) buffer = buffer.copyOf(maxOf(buffer.size * 2, count + deletes.size))
            for (i in 0 until deletes.size) buffer[count++] = pack(deletes.items[i], index)
        }
        entries = buffer.copyOf(count)
    }

    fun lookup(term: String, maxDistance: Int): List<Match> {
        val input = term.codePointArray()
        val max = minOf(maxDistance, maxEditDistance)
        if (input.isEmpty() || max < 0) return emptyList()
        val inputPrefix = input.copyOf(minOf(input.size, prefixLength))
        val matches = ArrayList<Match>()
        val checkedWords = HashSet<Int>()
        val checkedDeletes = hashSetOf(hash(inputPrefix))
        val queue = ArrayList<IntArray>().apply { add(inputPrefix) }
        var next = 0
        while (next < queue.size) {
            val candidate = queue[next++]
            val deleted = inputPrefix.size - candidate.size
            if (deleted > max) break
            forEachWordSharing(hash(candidate)) { wordIndex ->
                if (checkedWords.add(wordIndex)) {
                    EditDistance.damerauLevenshtein(input, words[wordIndex], max)?.let {
                        matches.add(Match(wordIndex, it))
                    }
                }
            }
            if (deleted < max && candidate.isNotEmpty()) {
                for (p in candidate.indices) {
                    val shorter = removeAt(candidate, p)
                    if (checkedDeletes.add(hash(shorter))) queue.add(shorter)
                }
            }
        }
        matches.sortBy { it.distance }
        return matches
    }

    private inline fun forEachWordSharing(hash: Int, action: (Int) -> Unit) {
        val lowest = pack(hash, 0)
        var low = 0
        var high = entries.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (java.lang.Long.compareUnsigned(entries[mid], lowest) < 0) low = mid + 1 else high = mid
        }
        var p = low
        while (p < entries.size && (entries[p] ushr 32).toInt() == hash) {
            action((entries[p] and 0xFFFFFFFFL).toInt())
            p++
        }
    }

    /** The different hashes of one word: a few dozen at most, so a plain scan beats a hash set. */
    private class HashList {
        var items = IntArray(64)
        var size = 0
        fun add(hash: Int): Boolean {
            for (i in 0 until size) if (items[i] == hash) return false
            if (size == items.size) items = items.copyOf(size * 2)
            items[size++] = hash
            return true
        }
    }

    private fun collectDeletes(word: IntArray, hashes: HashList) {
        hashes.add(hash(word))
        var level = listOf(word)
        repeat(maxEditDistance) {
            val shorter = ArrayList<IntArray>()
            for (candidate in level) {
                if (candidate.isEmpty()) continue
                for (p in candidate.indices) {
                    val d = removeAt(candidate, p)
                    if (hashes.add(hash(d))) shorter.add(d)
                }
            }
            level = shorter
        }
    }

    private fun removeAt(a: IntArray, p: Int): IntArray {
        val r = IntArray(a.size - 1)
        System.arraycopy(a, 0, r, 0, p)
        System.arraycopy(a, p + 1, r, p, a.size - p - 1)
        return r
    }

    private companion object {
        /** FNV-1a over the letters. */
        fun hash(letters: IntArray): Int {
            var h = 0x811C9DC5.toInt()
            for (l in letters) h = (h xor l) * 16_777_619
            return h
        }

        /** Unsigned ordering: the hash's bits sit in the high half, compared unsigned. */
        fun pack(hash: Int, index: Int): Long = (hash.toLong() shl 32) or (index.toLong() and 0xFFFFFFFFL)
    }

    init {
        // LongArray.sort() is signed; re-sort unsigned so lookups by hash work for every hash.
        sortUnsigned(entries)
    }
}

private fun sortUnsigned(a: LongArray) {
    // Flip the sign bit, sort signed, flip back: same as an unsigned sort.
    for (i in a.indices) a[i] = a[i] xor Long.MIN_VALUE
    a.sort()
    for (i in a.indices) a[i] = a[i] xor Long.MIN_VALUE
}

/** Reads the language packs' word lists: "word freq", "prev next freq", "a b next freq". */
object FrequencyListParser {
    data class WordEntry(val word: String, val frequency: Int)
    data class BigramEntry(val previous: String, val next: String, val frequency: Int)
    data class TrigramEntry(val first: String, val second: String, val next: String, val frequency: Int)
    data class Supplement(
        val words: List<WordEntry> = emptyList(),
        val bigrams: List<BigramEntry> = emptyList(),
        val trigrams: List<TrigramEntry> = emptyList(),
    )

    /** The words of a line. Written by hand: a regular expression per line takes seconds on a phone. */
    private fun fields(line: String): List<String> {
        val result = ArrayList<String>(4)
        var i = 0
        while (i < line.length) {
            while (i < line.length && line[i] <= ' ') i++
            val start = i
            while (i < line.length && line[i] > ' ') i++
            if (i > start) result.add(line.substring(start, i))
        }
        return result
    }

    fun words(text: String): List<WordEntry> = text.lineSequence().mapNotNull { line ->
        val f = fields(line)
        if (f.size != 2) return@mapNotNull null
        val freq = f[1].toIntOrNull() ?: return@mapNotNull null
        WordEntry(f[0], freq)
    }.toList()

    fun bigrams(text: String): List<BigramEntry> = text.lineSequence().mapNotNull { line ->
        val f = fields(line)
        if (f.size < 3) return@mapNotNull null
        val freq = f.last().toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
        BigramEntry(f[0], f.subList(1, f.size - 1).joinToString(" "), freq)
    }.toList()

    fun trigrams(text: String): List<TrigramEntry> = text.lineSequence().mapNotNull { line ->
        val f = fields(line)
        if (f.size < 4) return@mapNotNull null
        val freq = f.last().toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
        TrigramEntry(f[0], f[1], f.subList(2, f.size - 1).joinToString(" "), freq)
    }.toList()

    fun supplement(text: String): Supplement {
        val words = ArrayList<WordEntry>()
        val bigrams = ArrayList<BigramEntry>()
        val trigrams = ArrayList<TrigramEntry>()
        for (line in text.lineSequence()) {
            if (line.startsWith("#")) continue
            val f = fields(line)
            if (f.size < 2) continue
            val value = f.last().toIntOrNull() ?: continue
            val score = value.coerceIn(10, 99)
            val w = f.dropLast(1)
            when (w.size) {
                1 -> words.add(WordEntry(w[0], score))
                2 -> bigrams.add(BigramEntry(w[0], w[1], score))
                3 -> trigrams.add(TrigramEntry(w[0], w[1], w[2], score))
            }
        }
        return Supplement(words, bigrams, trigrams)
    }
}

/** Maps raw counts onto the 10..99 ranking scale (lists already on it are kept). */
class FrequencyScale(frequencies: List<Int>) {
    private val maximum = frequencies.maxOrNull() ?: 0
    fun scaled(f: Int): Int {
        if (maximum <= 99) return f
        val v = maxOf(f, 1)
        return 10 + (89 * ln(v.toDouble()) / ln(maximum.toDouble())).roundToInt()
    }
}

/**
 * The vocabulary of one language, indexed for corrections (SymSpell), completions (by prefix)
 * and next words (trigrams, then bigrams). Build it off the main thread with [load]. The words
 * come first, so completions work at once; next words and corrections are filled in after them.
 */
class Lexicon private constructor(
    entries: List<FrequencyListParser.WordEntry>,
    private val language: String,
    private val supplement: FrequencyListParser.Supplement,
) {
    data class Word(val key: String, val display: String, val frequency: Int)
    data class Continuation(val key: String, val display: String, val frequency: Int)

    private val words: List<Word>
    private val indexByKey: HashMap<String, Int>
    @Volatile private var spelling: SymSpellIndex? = null
    @Volatile private var continuationsByKey: Map<String, List<Continuation>> = emptyMap()
    @Volatile private var continuationsByPair: Map<String, List<Continuation>> = emptyMap()

    init {
        val scale = FrequencyScale(entries.map { it.frequency })
        // Keeps the file's order, which is alphabetical already, so the sort below has little to do.
        val byKey = LinkedHashMap<String, Word>(entries.size * 2)
        for (w in mergeCaseVariants(entries)) {
            byKey[w.key] = Word(w.key, WordNormalizer.displayForm(w.display, language), scale.scaled(w.frequency))
        }
        for (e in supplement.words) {
            val key = WordNormalizer.key(e.word)
            if (key.isEmpty()) continue
            val existing = byKey[key]
            byKey[key] = if (existing != null) {
                val isName = e.word != e.word.lowercase()
                Word(
                    key,
                    if (isName && existing.display == existing.display.lowercase()) e.word else existing.display,
                    maxOf(existing.frequency, e.frequency),
                )
            } else {
                Word(key, WordNormalizer.displayForm(e.word, language), e.frequency)
            }
        }
        words = byKey.values.sortedBy { it.key }
        indexByKey = HashMap<String, Int>(words.size * 2).apply { words.forEachIndexed { i, w -> putIfAbsent(w.key, i) } }
    }

    private fun addCorrections() { spelling = SymSpellIndex(words.map { it.key }) }

    private fun addNextWords(bigrams: List<FrequencyListParser.BigramEntry>, trigrams: List<FrequencyListParser.TrigramEntry>) {
        val bigramScale = FrequencyScale(bigrams.map { it.frequency })
        continuationsByKey = group(
            bigrams.map { Triple(WordNormalizer.key(it.previous), it.next, bigramScale.scaled(it.frequency)) } +
                supplement.bigrams.map { Triple(WordNormalizer.key(it.previous), it.next, it.frequency) },
            language,
        )
        val trigramScale = FrequencyScale(trigrams.map { it.frequency })
        continuationsByPair = group(
            trigrams.map { Triple(pairKey(WordNormalizer.key(it.first), WordNormalizer.key(it.second)), it.next, trigramScale.scaled(it.frequency)) } +
                supplement.trigrams.map { Triple(pairKey(WordNormalizer.key(it.first), WordNormalizer.key(it.second)), it.next, it.frequency) },
            language,
        )
    }

    val wordCount: Int get() = words.size

    fun word(key: String): Word? = indexByKey[key]?.let { words[it] }

    fun contains(key: String): Boolean = indexByKey.containsKey(key)

    /** Words starting with [prefix], alphabetical, at most [limit]. */
    fun wordsWithPrefix(prefix: String, limit: Int): List<Word> {
        var low = 0
        var high = words.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (words[mid].key < prefix) low = mid + 1 else high = mid
        }
        var end = low
        while (end < words.size && end - low < limit && words[end].key.hasLetterPrefix(prefix)) end++
        return words.subList(low, end)
    }

    fun corrections(key: String, maxDistance: Int): List<Pair<Word, Int>> =
        spelling?.lookup(key, maxDistance).orEmpty().map { words[it.wordIndex] to it.distance }

    fun continuations(previousKey: String): List<Continuation> = continuationsByKey[previousKey].orEmpty()

    fun continuation(previousKey: String, key: String): Continuation? =
        continuationsByKey[previousKey]?.firstOrNull { it.key == key }

    fun continuations(firstKey: String, secondKey: String): List<Continuation> =
        continuationsByPair[pairKey(firstKey, secondKey)].orEmpty()

    fun continuation(firstKey: String, secondKey: String, key: String): Continuation? =
        continuationsByPair[pairKey(firstKey, secondKey)]?.firstOrNull { it.key == key }

    companion object {
        fun pairKey(a: String, b: String) = "$a $b"

        fun load(
            wordsText: String,
            bigramsText: String,
            trigramsText: String = "",
            supplementText: String = "",
            language: String = "en",
            onWordsReady: (Lexicon) -> Unit = {},
        ): Lexicon {
            val lexicon = Lexicon(FrequencyListParser.words(wordsText), language, FrequencyListParser.supplement(supplementText))
            onWordsReady(lexicon)
            lexicon.addNextWords(FrequencyListParser.bigrams(bigramsText), FrequencyListParser.trigrams(trigramsText))
            lexicon.addCorrections()
            return lexicon
        }

        private fun mergeCaseVariants(entries: List<FrequencyListParser.WordEntry>): Collection<Word> {
            val merged = LinkedHashMap<String, Word>(entries.size * 2)
            for (e in entries) {
                val key = WordNormalizer.key(e.word)
                val existing = merged[key]
                if (existing == null) {
                    merged[key] = Word(key, e.word, e.frequency)
                    continue
                }
                val existingLower = existing.display == existing.display.lowercase()
                val entryLower = e.word == e.word.lowercase()
                val prefersEntry = if (entryLower != existingLower) entryLower else e.frequency > existing.frequency
                merged[key] = Word(key, if (prefersEntry) e.word else existing.display, maxOf(existing.frequency, e.frequency))
            }
            return merged.values
        }

        private fun group(entries: List<Triple<String, String, Int>>, language: String): Map<String, List<Continuation>> {
            val grouped = HashMap<String, HashMap<String, Continuation>>()
            for ((context, next, freq) in entries) {
                val key = WordNormalizer.key(next)
                val bucket = grouped.getOrPut(context) { HashMap() }
                val existing = bucket[key]
                if (existing != null && existing.frequency >= freq) continue
                bucket[key] = Continuation(key, WordNormalizer.displayForm(next, language), freq)
            }
            return grouped.mapValues { (_, v) ->
                v.values.sortedWith(compareByDescending<Continuation> { it.frequency }.thenBy { it.key })
            }
        }
    }
}
