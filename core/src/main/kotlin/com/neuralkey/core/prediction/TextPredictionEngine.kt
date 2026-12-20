package com.neuralkey.core.prediction

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

/**
 * What the keyboard has learned from the user. New words (names, slang) are offered as
 * completions from the first time, and as corrections once confirmed (typed twice, or picked).
 */
class UserDictionary {
    data class LearnedWord(var display: String, var uses: Int, var isConfirmed: Boolean, var lastUsed: Long)

    val words = HashMap<String, LearnedWord>()
    val bigrams = HashMap<String, HashMap<String, Int>>()

    fun learnedWord(key: String): LearnedWord? = words[key]
    fun uses(key: String): Int = words[key]?.uses ?: 0
    fun bigramUses(previousKey: String, key: String): Int = bigrams[previousKey]?.get(key) ?: 0

    fun confirmedWords(): List<Pair<String, LearnedWord>> = words.filter { it.value.isConfirmed }.map { it.key to it.value }
    fun newWords(): List<Pair<String, LearnedWord>> = words.filter { !it.value.isConfirmed }.map { it.key to it.value }

    fun continuations(previousKey: String): List<Pair<String, Int>> =
        bigrams[previousKey].orEmpty().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key to it.value }

    fun record(
        word: String,
        isKnownWord: Boolean,
        previousWord: String?,
        isSentenceStart: Boolean,
        source: LearningSource,
        now: Long = System.currentTimeMillis(),
    ) {
        val key = WordNormalizer.key(word)
        val entry = words[key] ?: LearnedWord(if (isSentenceStart) key else word, 0, false, now)
        if (!isSentenceStart) entry.display = word
        entry.uses += 1
        entry.lastUsed = now
        entry.isConfirmed = entry.isConfirmed || isKnownWord || source != LearningSource.TYPED ||
            entry.uses >= PredictionConfig.USES_TO_CONFIRM_NEW_WORD
        words[key] = entry
        if (previousWord != null) {
            val previousKey = WordNormalizer.key(previousWord)
            val map = bigrams.getOrPut(previousKey) { HashMap() }
            map[key] = (map[key] ?: 0) + 1
            if (map.size > PredictionConfig.MAX_BIGRAMS_PER_WORD) {
                val kept = map.entries.sortedByDescending { it.value }.take(PredictionConfig.MAX_BIGRAMS_PER_WORD)
                map.clear()
                kept.forEach { map[it.key] = it.value }
            }
        }
        trimIfNeeded()
    }

    /** Forgets a learned word (long-press a suggestion to remove it). */
    fun remove(key: String): Boolean {
        val removed = words.remove(key) != null
        bigrams.remove(key)
        bigrams.values.forEach { it.remove(key) }
        return removed
    }

    private fun trimIfNeeded() {
        val limit = PredictionConfig.MAX_LEARNED_WORDS
        if (words.size <= limit) return
        val removable = words.entries.sortedWith(
            compareBy<Map.Entry<String, LearnedWord>> { it.value.isConfirmed }
                .thenBy { it.value.uses }
                .thenBy { it.value.lastUsed },
        ).take(words.size - limit).map { it.key }
        removable.forEach { words.remove(it); bigrams.remove(it) }
    }

    fun toJson(): String = buildJsonObject {
        put("version", 1)
        put("words", buildJsonObject {
            for ((k, w) in words) put(k, buildJsonObject {
                put("display", w.display); put("uses", w.uses); put("confirmed", w.isConfirmed); put("lastUsed", w.lastUsed)
            })
        })
        put("bigrams", buildJsonObject {
            for ((k, m) in bigrams) put(k, buildJsonObject { for ((n, c) in m) put(n, c) })
        })
    }.toString()

    fun copy(): UserDictionary = fromJson(toJson())

    companion object {
        fun fromJson(text: String?): UserDictionary {
            val dictionary = UserDictionary()
            if (text.isNullOrBlank()) return dictionary
            return try {
                val root = Json.parseToJsonElement(text).jsonObject
                if (root["version"]?.jsonPrimitive?.int != 1) return dictionary
                root["words"]?.jsonObject?.forEach { (k, v) ->
                    val o = v.jsonObject
                    dictionary.words[k] = LearnedWord(
                        o["display"]?.jsonPrimitive?.content ?: k,
                        o["uses"]?.jsonPrimitive?.int ?: 1,
                        o["confirmed"]?.jsonPrimitive?.boolean ?: false,
                        o["lastUsed"]?.jsonPrimitive?.long ?: 0L,
                    )
                }
                root["bigrams"]?.jsonObject?.forEach { (k, v) ->
                    val m = HashMap<String, Int>()
                    (v as? JsonObject)?.forEach { (n, c) -> m[n] = c.jsonPrimitive.int }
                    dictionary.bigrams[k] = m
                }
                dictionary
            } catch (e: Exception) {
                UserDictionary()
            }
        }
    }
}

/**
 * Turns what the user is typing into suggestions and learns from what they type and pick.
 * A port of the iOS TextPredictionEngine (same scoring), see docs/TextPrediction.md in the iOS repo.
 * Not thread-safe: use one engine from one thread.
 */
class TextPredictionEngine(
    @Volatile var lexicon: Lexicon? = null,
    val userDictionary: UserDictionary = UserDictionary(),
    val language: String = "en",
) {
    fun predictions(context: TextContext, limit: Int): List<Prediction> {
        if (limit <= 0) return emptyList()
        return if (context.currentWord.isEmpty()) nextWords(context, limit) else wordSuggestions(context, limit)
    }

    fun learn(word: String, context: TextContext, source: LearningSource) {
        if (!WordNormalizer.isLearnable(word)) return
        val key = WordNormalizer.key(word)
        userDictionary.record(
            word,
            isKnownWord = lexicon?.contains(key) == true,
            previousWord = context.previousWord?.takeIf { WordNormalizer.isLearnable(it) },
            isSentenceStart = context.isSentenceStart,
            source = source,
        )
    }

    fun isKnownWord(key: String): Boolean =
        lexicon?.contains(key) == true || userDictionary.learnedWord(key)?.isConfirmed == true

    fun frequency(key: String): Int? {
        val base = lexicon?.word(key)?.frequency
            ?: if (userDictionary.learnedWord(key)?.isConfirmed == true) PredictionConfig.NEW_WORD_FREQUENCY else return null
        return boost(base, userDictionary.uses(key), PredictionConfig.USAGE_WEIGHT)
    }

    private data class Candidate(val key: String, val kind: Prediction.Kind, val score: Int)

    private fun wordSuggestions(context: TextContext, limit: Int): List<Prediction> {
        val typed = context.currentWord
        val typedKey = WordNormalizer.key(typed)
        val previousKey = context.previousWord?.let { WordNormalizer.key(it) }
        val firstKey = context.wordBeforePrevious?.let { WordNormalizer.key(it) }
        val best = HashMap<String, Candidate>()

        fun offer(key: String, kind: Prediction.Kind, adjustment: Int = 0, newWordUses: Int? = null) {
            if (key == typedKey) return
            val freq = frequency(key)
                ?: newWordUses?.let { boost(PredictionConfig.NEW_WORD_FREQUENCY, it, PredictionConfig.USAGE_WEIGHT) }
                ?: return
            val score = freq + contextBonus(previousKey, firstKey, key) + adjustment
            val existing = best[key]
            if (existing != null && existing.score >= score) return
            best[key] = Candidate(key, kind, score)
        }

        lexicon?.wordsWithPrefix(typedKey, PredictionConfig.MAX_COMPLETIONS_SCANNED)?.forEach {
            offer(it.key, Prediction.Kind.COMPLETION)
        }
        for ((key, _) in userDictionary.confirmedWords()) if (key.hasLetterPrefix(typedKey)) offer(key, Prediction.Kind.COMPLETION)
        val typedLength = typedKey.codePointCount(0, typedKey.length)
        if (typedLength >= PredictionConfig.NEW_WORD_PREFIX_LENGTH) {
            for ((key, w) in userDictionary.newWords()) {
                if (key.hasLetterPrefix(typedKey) && key != typedKey) offer(key, Prediction.Kind.COMPLETION, newWordUses = w.uses)
            }
        }
        val isMidWord = best.isNotEmpty()

        if (typedLength >= PredictionConfig.MINIMUM_CORRECTION_LENGTH && !isKnownWord(typedKey)) {
            val typedLetters = typedKey.codePointArray()
            for ((key, distance) in corrections(typedKey)) {
                val letters = key.codePointArray()
                val typo = if (distance == 1) TypoModel.kind(typedLetters, letters) else TypoModel.Kind.OTHER
                var penalty = distance * PredictionConfig.PENALTY_PER_EDIT - TypoModel.bonus(typo)
                if (letters.size < typedLetters.size && typo != TypoModel.Kind.DOUBLED_LETTER) penalty += PredictionConfig.SHORTER_CORRECTION_PENALTY
                if (isMidWord) penalty += PredictionConfig.MID_WORD_CORRECTION_PENALTY
                offer(key, Prediction.Kind.CORRECTION, -penalty)
            }
        }
        return best.values
            .sortedWith(compareByDescending<Candidate> { it.score }.thenBy { it.key })
            .take(limit)
            .map { Prediction(WordNormalizer.applyCasing(typed, display(it.key)), it.kind, it.score) }
    }

    private fun corrections(typedKey: String): List<Pair<String, Int>> {
        val typedLength = typedKey.codePointCount(0, typedKey.length)
        val max = if (typedLength <= PredictionConfig.SINGLE_EDIT_MAX_LENGTH) 1 else PredictionConfig.MAX_EDIT_DISTANCE
        val result = ArrayList<Pair<String, Int>>()
        lexicon?.corrections(typedKey, max)?.forEach { (w, d) -> result.add(w.key to d) }
        val typedLetters = typedKey.codePointArray()
        for ((key, _) in userDictionary.confirmedWords()) {
            if (lexicon?.contains(key) == true) continue
            EditDistance.damerauLevenshtein(typedLetters, key.codePointArray(), max)?.let { result.add(key to it) }
        }
        return result
    }

    private fun nextWords(context: TextContext, limit: Int): List<Prediction> {
        val scores = LinkedHashMap<String, Int>()
        val displays = HashMap<String, String>()
        val previous = context.previousWord
        if (previous != null) {
            val previousKey = WordNormalizer.key(previous)
            val firstKey = context.wordBeforePrevious?.let { WordNormalizer.key(it) }
            if (firstKey != null) {
                lexicon?.continuations(firstKey, previousKey)?.forEach {
                    scores[it.key] = contextBonus(previousKey, firstKey, it.key)
                    displays[it.key] = it.display
                }
            }
            lexicon?.continuations(previousKey)?.forEach {
                if (!scores.containsKey(it.key)) {
                    scores[it.key] = contextBonus(previousKey, firstKey, it.key)
                    displays[it.key] = it.display
                }
            }
            for ((key, _) in userDictionary.continuations(previousKey)) {
                if (!scores.containsKey(key) && isKnownWord(key)) {
                    scores[key] = contextBonus(previousKey, firstKey, key)
                    displays[key] = display(key)
                }
            }
        }
        val texts = scores.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(limit)
            .mapNotNull { displays[it.key] }
            .toMutableList()
        val fallback = when {
            language != "en" -> emptyList()
            context.isSentenceStart -> PredictionConfig.SENTENCE_START_WORDS
            else -> PredictionConfig.MID_SENTENCE_WORDS
        }
        for (word in fallback) {
            if (texts.size >= limit) break
            val key = WordNormalizer.key(word)
            if (texts.none { WordNormalizer.key(it) == key }) texts.add(word)
        }
        return texts.map {
            Prediction(if (context.isSentenceStart) WordNormalizer.capitalizeFirst(it) else it, Prediction.Kind.NEXT_WORD)
        }
    }

    private fun contextBonus(previousKey: String?, firstKey: String?, key: String): Int {
        if (previousKey == null) return 0
        var bonus = 0
        if (firstKey != null) {
            lexicon?.continuation(firstKey, previousKey, key)?.let { bonus += it.frequency + PredictionConfig.TRIGRAM_BONUS }
        }
        val downloaded = lexicon?.continuation(previousKey, key)?.frequency
        val uses = userDictionary.bigramUses(previousKey, key)
        if (downloaded == null && uses == 0) return bonus
        return bonus + boost(downloaded ?: PredictionConfig.NEW_BIGRAM_FREQUENCY, uses, PredictionConfig.BIGRAM_USAGE_WEIGHT)
    }

    private fun display(key: String): String =
        lexicon?.word(key)?.display ?: userDictionary.learnedWord(key)?.display ?: key

    private fun boost(base: Int, uses: Int, weight: Int): Int =
        minOf(base + uses * weight, maxOf(base, PredictionConfig.MAX_FREQUENCY))
}

/** One slot of the three-slot suggestion strip. */
data class Suggestion(val text: String, val kind: Kind) {
    enum class Kind { VERBATIM, COMPLETION, CORRECTION, NEXT_WORD }
    val displayText: String get() = if (kind == Kind.VERBATIM) "“$text”" else text
}

/**
 * The strip's three slots, Gboard style: left, middle (bold, the best), right.
 * While typing: the typed word in quotes is kept on the left when something better exists, so a
 * tap keeps what was typed. [autocorrection] is the word a space would put in its place.
 */
data class SuggestionStrip(val slots: List<Suggestion?>, val autocorrection: String?) {
    companion object {
        val EMPTY = SuggestionStrip(listOf(null, null, null), null)

        fun build(context: TextContext, engine: TextPredictionEngine, autocorrectEnabled: Boolean): SuggestionStrip {
            if (context.currentWord.isEmpty()) {
                val next = engine.predictions(context, 3).map { Suggestion(it.text, Suggestion.Kind.NEXT_WORD) }
                return SuggestionStrip(arrange(next), null)
            }
            val typed = context.currentWord
            val typedKey = WordNormalizer.key(typed)
            val predictions = engine.predictions(context, 2)
            val verbatim = Suggestion(typed, Suggestion.Kind.VERBATIM)
            val others = predictions.map {
                Suggestion(it.text, if (it.kind == Prediction.Kind.CORRECTION) Suggestion.Kind.CORRECTION else Suggestion.Kind.COMPLETION)
            }
            val typedIsKnown = engine.isKnownWord(typedKey)
            val top = predictions.firstOrNull()
            val autocorrection = if (
                autocorrectEnabled && !typedIsKnown && top != null && top.kind == Prediction.Kind.CORRECTION &&
                typed.codePointCount(0, typed.length) >= PredictionConfig.MINIMUM_CORRECTION_LENGTH &&
                engine.lexicon != null
            ) top.text else null
            // Middle: the correction a space would apply, else the typed word.
            val slots: List<Suggestion?> = if (autocorrection != null) {
                listOf(verbatim, others.getOrNull(0), others.getOrNull(1))
            } else {
                listOf(others.getOrNull(0), verbatim, others.getOrNull(1))
            }
            return SuggestionStrip(slots, autocorrection)
        }

        /** Best in the middle, then left, then right. */
        private fun arrange(items: List<Suggestion>): List<Suggestion?> =
            listOf(items.getOrNull(1), items.getOrNull(0), items.getOrNull(2))
    }
}
