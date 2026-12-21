package com.neuralkey.core

import com.neuralkey.core.prediction.EditDistance
import com.neuralkey.core.prediction.FrequencyListParser
import com.neuralkey.core.prediction.LearningSource
import com.neuralkey.core.prediction.Lexicon
import com.neuralkey.core.prediction.Prediction
import com.neuralkey.core.prediction.Suggestion
import com.neuralkey.core.prediction.SuggestionStrip
import com.neuralkey.core.prediction.TextContext
import com.neuralkey.core.prediction.TextPredictionEngine
import com.neuralkey.core.prediction.UserDictionary
import com.neuralkey.core.prediction.codePointArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// iOS test13WordPrediction / test45LanguagePacks / test46OwnWordsAndLearning
class PredictionTest {
    private val words = """
        the 1000000
        hello 50000
        help 80000
        helping 20000
        world 40000
        thanks 30000
        there 90000
        their 70000
        how 85000
        are 95000
        you 99000
        I 120000
        I'm 40000
    """.trimIndent()
    private val bigrams = """
        how are 5000
        are you 6000
        thank you 4000
        hello world 3000
    """.trimIndent()

    private fun engine() = TextPredictionEngine(Lexicon.load(words, bigrams))

    @Test fun editDistance() {
        assertEquals(1, EditDistance.damerauLevenshtein("teh".codePointArray(), "the".codePointArray(), 2))
        assertEquals(1, EditDistance.damerauLevenshtein("helo".codePointArray(), "hello".codePointArray(), 2))
        assertNull(EditDistance.damerauLevenshtein("abc".codePointArray(), "xyzw".codePointArray(), 2))
    }

    @Test fun completions() {
        val p = engine().predictions(TextContext.of("hel"), 3)
        assertTrue(p.isNotEmpty())
        assertTrue(p.all { it.text.startsWith("hel") })
        assertEquals("help", p.first().text)
    }

    @Test fun readsUntidyLines() {
        assertEquals(
            listOf("a" to 96, "don't" to 5),
            FrequencyListParser.words("a 96\r\n\n  don't \t 5  \nalone\ntoo many 3\nbad x").map { it.word to it.frequency },
        )
        val b = FrequencyListParser.bigrams("how  are 7\nhow are you 8\nnone here 0\nshort 1").map { Triple(it.previous, it.next, it.frequency) }
        assertEquals(listOf(Triple("how", "are", 7), Triple("how", "are you", 8)), b)
    }

    @Test fun completesBeforeEverythingIsLoaded() {
        var early: List<Prediction> = emptyList()
        val full = Lexicon.load(words, bigrams, onWordsReady = { early = TextPredictionEngine(it).predictions(TextContext.of("hel"), 3) })
        assertTrue(early.any { it.text == "help" })
        assertTrue(TextPredictionEngine(full).predictions(TextContext.of("Wrld"), 3).any { it.text == "World" })
    }

    @Test fun corrections() {
        val p = engine().predictions(TextContext.of("Wrld"), 3)
        assertTrue(p.any { it.text == "World" && it.kind == Prediction.Kind.CORRECTION })
    }

    @Test fun nextWords() {
        val p = engine().predictions(TextContext.of("how "), 3)
        assertEquals("are", p.first().text)
    }

    @Test fun stripAutocorrects() {
        val strip = SuggestionStrip.build(TextContext.of("wrld"), engine(), true)
        assertEquals("world", strip.autocorrection)
        assertEquals(Suggestion.Kind.VERBATIM, strip.slots[0]!!.kind)
        assertEquals("wrld", strip.slots[0]!!.displayText)
        val off = SuggestionStrip.build(TextContext.of("wrld"), engine(), false)
        assertNull(off.autocorrection)
        val known = SuggestionStrip.build(TextContext.of("help"), engine(), true)
        assertNull(known.autocorrection)
        val next = SuggestionStrip.build(TextContext.of("are "), engine(), true)
        assertEquals("you", next.slots[1]!!.text)
    }

    @Test fun learnsOwnWords() {
        val e = engine()
        repeat(3) { e.learn("Zorblax", TextContext.of("hello "), LearningSource.TYPED) }
        assertTrue(e.isKnownWord("zorblax"))
        val p = e.predictions(TextContext.of("Zorb"), 3)
        assertTrue(p.any { it.text == "Zorblax" })
        val copy = UserDictionary.fromJson(e.userDictionary.toJson())
        assertNotNull(copy.learnedWord("zorblax"))
    }

    @Test fun noPackStillWorks() {
        val e = TextPredictionEngine(null)
        val strip = SuggestionStrip.build(TextContext.of("hi"), e, true)
        assertNull(strip.autocorrection)
    }
}
