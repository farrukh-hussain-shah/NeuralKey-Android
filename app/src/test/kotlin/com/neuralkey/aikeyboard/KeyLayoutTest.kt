package com.neuralkey.aikeyboard

import com.neuralkey.aikeyboard.ime.FieldKind
import com.neuralkey.aikeyboard.ime.HeldChoices
import com.neuralkey.aikeyboard.ime.KeyAction
import com.neuralkey.aikeyboard.ime.KeyLayout
import com.neuralkey.aikeyboard.ime.KeyboardMetrics
import com.neuralkey.aikeyboard.ime.Layer
import com.neuralkey.aikeyboard.ime.LayoutConfig
import com.neuralkey.aikeyboard.ime.ReturnKind
import com.neuralkey.core.keyboard.KeyboardLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every layer keeps to Gboard's grid of 10 columns. */
class KeyLayoutTest {
    private fun config(language: KeyboardLanguage, field: FieldKind = FieldKind.TEXT) =
        LayoutConfig(language, field, ReturnKind.RETURN, showsGlobeBadge = true)

    private val allLayers = Layer.entries

    @Test fun everyRowOfEveryLayoutFitsTheKeyboard() {
        for (language in KeyboardLanguage.entries) for (field in FieldKind.entries) for (layer in allLayers) {
            val rows = KeyLayout.rows(layer, config(language, field))
            assertEquals("$language $field $layer has 4 rows", 4, rows.size)
            rows.forEachIndexed { i, row ->
                val end = row.inset + row.keys.sumOf { it.width.toDouble() }.toFloat()
                assertTrue("$language $field $layer row $i ends at column $end", end <= KeyLayout.COLUMNS + 0.01f)
                if (layer != Layer.NUMBER_PAD) assertEquals("$language $field $layer row $i is centred", row.inset, KeyLayout.COLUMNS - end, 0.01f)
                else assertEquals("$language $field $layer row $i", KeyLayout.COLUMNS, end, 0.01f)
                assertTrue("$language $field $layer row $i has a key too narrow", row.keys.all { it.width >= 0.9f })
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
        assertEquals(listOf("/", ".com", "."), bottom(FieldKind.URL))
        assertEquals(listOf(",", "."), bottom(FieldKind.SEARCH))
        assertEquals(listOf(",", "."), bottom(FieldKind.TEXT))
    }

    @Test fun numberPadHasTheCalculatorSigns() {
        val keys = KeyLayout.rows(Layer.NUMBER_PAD, config(KeyboardLanguage.ENGLISH)).flatMap { it.keys } + KeyLayout.sideColumn(Layer.NUMBER_PAD)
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
        assertTrue("é" in held(KeyboardLanguage.ENGLISH, "e"))
        assertTrue("É" in held(KeyboardLanguage.ENGLISH, "e", shifted = true))
        assertTrue("¿" in held(KeyboardLanguage.ENGLISH, "?", layer = Layer.NUMBERS))
    }

    private fun held(language: KeyboardLanguage, value: String, shifted: Boolean = false, layer: Layer = Layer.LETTERS): List<String> =
        HeldChoices.of(KeyLayout.rows(layer, config(language)).flatMap { it.keys }.first { it.id == "key.$value" }, shifted, language)

    /** No key of any language is without choices, and none offers itself, nothing or the same thing twice. */
    @Test fun everyCharacterOfEveryLanguageOffersSomethingWhenHeld() {
        for (language in KeyboardLanguage.entries) for (field in FieldKind.entries) for (layer in listOf(Layer.LETTERS, Layer.NUMBERS, Layer.SYMBOLS)) for (shifted in listOf(false, true)) {
            for (key in KeyLayout.rows(layer, config(language, field)).flatMap { it.keys }) {
                val value = (key.action as? KeyAction.Text)?.value ?: continue
                val shown = if (shifted && layer == Layer.LETTERS && value in language.letterRows.flatten()) language.shifted(value) else value
                val choices = HeldChoices.of(key, shifted && layer == Layer.LETTERS, language)
                assertTrue("$language $layer $value offers nothing", choices.isNotEmpty())
                assertTrue("$language $layer $value offers itself: $choices", shown !in choices)
                assertTrue("$language $layer $value has an empty choice", choices.none { it.isBlank() })
                assertEquals("$language $layer $value: $choices", choices.toSet().size, choices.size)
                if (layer == Layer.LETTERS && value in language.letterRows.flatten()) assertEquals("$language $value corner", choices.first(), HeldChoices.corner(key, shifted, language))
            }
        }
    }

    @Test fun lettersOfferTheSignAtTheirPlaceAndTheLanguagesOwnLetters() {
        assertEquals("_", held(KeyboardLanguage.ENGLISH, "f").first())
        assertEquals("@", held(KeyboardLanguage.ENGLISH, "a").first())
        assertEquals("0", held(KeyboardLanguage.ENGLISH, "p").first())
        assertEquals(listOf("@", "á", "ã", "à", "â"), held(KeyboardLanguage.PORTUGUESE, "a").take(5))
        assertEquals("ß", held(KeyboardLanguage.GERMAN, "s")[1])
        assertEquals("ẞ", held(KeyboardLanguage.GERMAN, "s", shifted = true)[1])
        assertEquals("ڈ", held(KeyboardLanguage.URDU, "د").first())
        assertEquals("د", held(KeyboardLanguage.URDU, "د", shifted = true).first())
        assertEquals(listOf("۴", "ڑ"), held(KeyboardLanguage.URDU, "ر").take(2))
        assertEquals("أ", held(KeyboardLanguage.ARABIC, "ا").first())
        assertEquals(listOf("ख", "क़"), held(KeyboardLanguage.HINDI, "क").take(2))
        assertEquals("ъ", held(KeyboardLanguage.RUSSIAN, "ь").first())
        assertTrue("ё" in held(KeyboardLanguage.RUSSIAN, "е"))
        assertEquals("1", held(KeyboardLanguage.HINDI, "१", layer = Layer.NUMBERS).first())
    }

    @Test fun phoneKeysOfferOnlyThePlus() {
        val keys = KeyLayout.rows(Layer.PHONE, config(KeyboardLanguage.ENGLISH)).flatMap { it.keys }
        assertEquals(listOf("+"), HeldChoices.of(keys.first { it.id == "key.0" }, false, KeyboardLanguage.ENGLISH))
        assertTrue(HeldChoices.of(keys.first { it.id == "key.5" }, false, KeyboardLanguage.ENGLISH).isEmpty())
    }

    @Test fun spaceIsTheWidestKey() {
        for (language in KeyboardLanguage.entries) {
            val bottom = KeyLayout.rows(Layer.LETTERS, config(language)).last().keys
            val space = bottom.first { it.action == KeyAction.Space }
            assertTrue(language.name, bottom.all { it === space || it.width <= space.width })
            assertTrue(space.width >= 3f)
        }
    }

    @Test fun holdingATopRowKeyOffersItsDigitFirst() {
        val e = KeyLayout.rows(Layer.LETTERS, config(KeyboardLanguage.ENGLISH)).first().keys.first { it.id == "key.e" }
        assertEquals("3", e.hint)
        assertEquals(listOf("3", "é", "è"), HeldChoices.of(e, false, KeyboardLanguage.ENGLISH).take(3))
    }

    /** Gboard measured on real screens: row pitch, key height and toolbar, in dp. */
    @Test fun sizesMatchGboard() {
        fun check(w: Int, h: Int, d: Float, row: Float, key: Float, strip: Float) {
            val s = KeyboardMetrics.sizes(w, h, d)
            assertEquals("${w}x$h row", row, s.row / d, 0.6f)
            assertEquals("${w}x$h key", key, (s.row - s.rowGap) / d, 0.8f)
            assertEquals("${w}x$h toolbar", strip, s.strip / d, 1.2f)
        }
        check(1080, 2400, 2.625f, 58.86f, 47f, 46.3f)
        check(720, 1600, 1.75f, 58.86f, 47f, 46.3f)
        check(720, 1600, 2f, 50.5f, 40.5f, 47f)
        check(720, 1280, 2f, 50.5f, 40.5f, 47f)
        check(480, 800, 1.5f, 48f, 38f, 41.5f)
        check(2400, 1080, 2.625f, 43.2f, 35.5f, 43f)
    }

    /** Phones, tablets and landscape: the keyboard keeps to its share of the screen. */
    @Test fun keyboardNeverTakesTooMuchOfTheScreen() {
        for ((w, h, d) in listOf(Triple(480, 800, 1.5f), Triple(720, 1280, 2f), Triple(1080, 2400, 2.625f), Triple(1600, 2560, 2f), Triple(2400, 1080, 2.625f), Triple(1280, 720, 2f), Triple(2560, 1600, 2f))) {
            val share = KeyboardMetrics.sizes(w, h, d).total / h
            assertTrue("${w}x$h: $share", share <= if (w > h) 0.561f else 0.501f)
        }
    }
}
