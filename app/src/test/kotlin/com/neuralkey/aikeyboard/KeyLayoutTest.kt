package com.neuralkey.aikeyboard

import com.neuralkey.aikeyboard.ime.FieldKind
import com.neuralkey.aikeyboard.ime.KeyAction
import com.neuralkey.aikeyboard.ime.KeyLayout
import com.neuralkey.aikeyboard.ime.Layer
import com.neuralkey.aikeyboard.ime.LayoutConfig
import com.neuralkey.aikeyboard.ime.ReturnKind
import com.neuralkey.core.keyboard.KeyboardLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Ports of the iOS layout tests (test12KeyTouchAreasCoverGaps, test40FieldTypesAndLayers, test42EveryLayout, test56NumberPad). */
class KeyLayoutTest {
    private fun config(language: KeyboardLanguage, field: FieldKind = FieldKind.TEXT) =
        LayoutConfig(language, field, ReturnKind.RETURN, primaryReturn = false, showsGlobeBadge = true)

    private val allLayers = Layer.entries

    @Test fun everyRowOfEveryLayoutFitsTheKeyboard() {
        for (language in KeyboardLanguage.entries) for (field in FieldKind.entries) for (layer in allLayers) {
            val rows = KeyLayout.rows(layer, config(language, field))
            assertEquals("$language $field $layer has 4 rows", 4, rows.size)
            rows.forEachIndexed { i, row ->
                val used = row.leadingInset + row.keys.sumOf { (it.width + it.gapAfter).toDouble() }.toFloat()
                val trailing = KeyLayout.DESIGN_WIDTH - used
                assertTrue("$language $field $layer row $i overflows by ${-trailing}", trailing >= -0.5f)
                assertTrue("$language $field $layer row $i leaves a ${trailing}pt hole", trailing <= row.leadingInset + 30f)
                assertTrue("$language $field $layer row $i has a key without width", row.keys.all { it.width > 10f })
                assertEquals("$language $field $layer row $i: the last key has no gap after it", 0f, row.keys.last().gapAfter)
            }
        }
    }

    @Test fun keyIdsAreUniqueInALayout() {
        for (language in KeyboardLanguage.entries) for (layer in allLayers) {
            val ids = KeyLayout.rows(layer, config(language)).flatMap { r -> r.keys.map { it.id } }
            assertEquals("$language $layer", ids.size, ids.toSet().size)
        }
    }

    @Test fun lettersHaveTheEmojiKeyWithTheGlobeAndTheOtherLayersDoNot() {
        for (language in KeyboardLanguage.entries) {
            val letters = KeyLayout.rows(Layer.LETTERS, config(language)).flatMap { it.keys }
            assertEquals(1, letters.count { it.action == KeyAction.Emoji })
            for (layer in listOf(Layer.NUMBERS, Layer.SYMBOLS, Layer.NUMBER_PAD, Layer.PHONE)) {
                assertFalse("$language $layer", KeyLayout.rows(layer, config(language)).flatMap { it.keys }.any { it.action == KeyAction.Emoji })
            }
        }
    }

    @Test fun lettersMatchTheLanguage() {
        for (language in KeyboardLanguage.entries) {
            val rows = KeyLayout.rows(Layer.LETTERS, config(language))
            val typed = rows.take(3).flatMap { r -> r.keys.mapNotNull { (it.action as? KeyAction.Text)?.value } }
            assertEquals(language.letterRows.flatten(), typed)
            assertEquals(language.hasShiftKey, rows[2].keys.any { it.action == KeyAction.Shift })
        }
    }

    @Test fun fieldTypesChangeTheBottomRow() {
        fun bottom(field: FieldKind) = KeyLayout.rows(Layer.LETTERS, config(KeyboardLanguage.ENGLISH, field)).last().keys
            .mapNotNull { (it.action as? KeyAction.Text)?.value }
        assertEquals(listOf("@", "."), bottom(FieldKind.EMAIL))
        assertEquals(listOf(".", "/", ".com"), bottom(FieldKind.URL))
        assertEquals(listOf("."), bottom(FieldKind.SEARCH))
        assertEquals(emptyList<String>(), bottom(FieldKind.TEXT))
    }

    @Test fun numberPadHasTheCalculatorSigns() {
        val keys = KeyLayout.rows(Layer.NUMBER_PAD, config(KeyboardLanguage.ENGLISH)).flatMap { it.keys }
        val values = keys.mapNotNull { (it.action as? KeyAction.Text)?.value }
        for (v in listOf("0", "1", "2", "3", "4", "5", "6", "7", "8", "9", "+", "-", "*", "/", "=", ".", ",")) assertTrue(v, v in values)
        assertTrue(keys.any { it.action == KeyAction.Backspace })
        assertTrue(keys.any { it.action == KeyAction.Return })
    }

    @Test fun numbersLayerOpensTheNumberPad() {
        val keys = KeyLayout.rows(Layer.NUMBERS, config(KeyboardLanguage.ENGLISH)).flatMap { it.keys }
        assertTrue(keys.any { it.action == KeyAction.SwitchLayer(Layer.NUMBER_PAD) })
        assertTrue(keys.any { it.action == KeyAction.SwitchLayer(Layer.SYMBOLS) })
        assertTrue(keys.any { it.action == KeyAction.SwitchLayer(Layer.LETTERS) })
    }

    @Test fun accentsOnLongPress() {
        assertTrue("é" in KeyLayout.alternatesFor("e", shifted = false))
        assertTrue("É" in KeyLayout.alternatesFor("e", shifted = true))
        assertTrue(KeyLayout.alternatesFor("q", shifted = false).isEmpty())
        assertTrue("¿" in KeyLayout.alternatesFor("?", shifted = false))
    }

    @Test fun spaceIsTheWidestKey() {
        for (language in KeyboardLanguage.entries) {
            val bottom = KeyLayout.rows(Layer.LETTERS, config(language)).last().keys
            val space = bottom.first { it.action == KeyAction.Space }
            assertTrue(language.name, bottom.all { it === space || it.width <= space.width })
            assertTrue(abs(space.width) >= 90f)
        }
    }

    /** Phones, tablets and landscape: the keyboard keeps to its share of the screen. */
    @Test fun keyboardNeverTakesTooMuchOfTheScreen() {
        val m = com.neuralkey.aikeyboard.ime.KeyboardMetrics
        for ((w, h, d) in listOf(Triple(480, 800, 1.5f), Triple(720, 1280, 2f), Triple(1080, 2400, 2.625f), Triple(1600, 2560, 2f), Triple(2400, 1080, 2.625f), Triple(1280, 720, 2f))) {
            val share = m.unit(w, h, d) * (m.STRIP + m.KEYS) / h
            org.junit.Assert.assertTrue("${w}x$h: $share", share <= if (w > h) 0.561f else 0.441f)
        }
    }
}
