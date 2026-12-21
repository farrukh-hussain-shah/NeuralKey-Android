package com.neuralkey.aikeyboard

import android.graphics.Rect
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The keyboard and the main screens on small, normal, large and tablet screens, in landscape and
 * with large fonts. The CI runs it on every Android version we support. It measures the keyboard
 * (nothing cut off, no overlaps, not too tall) and saves pictures to look at.
 */
@RunWith(AndroidJUnit4::class)
class ScreenSizesTest : UiTest() {
    private data class Screen(val name: String, val w: Int, val h: Int, val dpi: Int, val font: Float = 1f, val landscape: Boolean = false)

    @After fun restore() {
        shell("wm size reset"); shell("wm density reset")
        shell("settings put system font_scale 1.0")
        device.setOrientationNatural(); device.unfreezeRotation()
    }

    @Test fun tiny() = check(Screen("tiny_480x800", 480, 800, 240))
    @Test fun small() = check(Screen("small_720x1280", 720, 1280, 320))
    @Test fun smallBigFont() = check(Screen("small_bigfont", 720, 1280, 320, font = 1.3f))
    @Test fun tallHd() = check(Screen("hd_720x1600", 720, 1600, 280))
    @Test fun fullHd() = check(Screen("fhd_1080x2400", 1080, 2400, 420))
    @Test fun large() = check(Screen("large_1440x3120", 1440, 3120, 560))
    @Test fun tablet() = check(Screen("tablet_1600x2560", 1600, 2560, 320))
    @Test fun landscape() = check(Screen("landscape", 1080, 2400, 420, landscape = true))

    private fun check(s: Screen) {
        shell("wm size ${s.w}x${s.h}"); shell("wm density ${s.dpi}")
        shell("settings put system font_scale ${s.font}")
        if (s.landscape) device.setOrientationLeft() else device.setOrientationNatural()
        Thread.sleep(2_500)
        val tag = "api${Build.VERSION.SDK_INT}_${s.name}"
        goHome()
        // Some versions drop the first rotation request.
        for (i in 0 until 4) {
            if (!s.landscape || device.displayWidth > device.displayHeight) break
            device.setOrientationNatural(); Thread.sleep(700); device.setOrientationLeft(); Thread.sleep(2_000)
        }
        if (s.landscape) assertTrue("The screen turned", device.displayWidth > device.displayHeight)
        screenshot("${tag}_1home")
        openKeyboard()
        Thread.sleep(700)
        screenshot("${tag}_2letters")
        measure(s, "letters", listOf("Improve", "Translate", "Voice typing", "Clipboard", "Emoji panel", "Settings"),
            "qwertyuiopasdfghjklzxcvbnm".map { it.toString() } + listOf("delete", "?123", "emoji", "space", "done"))
        dismissSystemDialogs()
        // Again only when the system moved the keyboard: a letter lost on a keyboard that stood still must fail.
        for (attempt in 1..3) {
            val moved = typeKeysWatching("hello th")
            if (!moved || fieldText().startsWith("hello", ignoreCase = true) || attempt == 3) break
            clearField()
        }
        Thread.sleep(700)
        screenshot("${tag}_3typing")
        measure(s, "typing", listOf("Improve", "Show toolbar"), listOf("q", "p", "space", "done"))
        assertTrue("${s.name}: the text arrives", fieldText().startsWith("hello", ignoreCase = true))
        val field = fieldOnScreen()
        val top = key("q").visibleBounds.top
        android.util.Log.i("NKSIZE", "api${Build.VERSION.SDK_INT} ${s.name} field $field, keys from $top")
        assertTrue("${s.name}: the field stays in view: $field, keys from $top", field != null && field.bottom <= top)
        tap("emoji")
        if (!has(By.desc("ABC"), 8_000)) { android.util.Log.w("NKSIZE", "${s.name}: emoji needed a second tap"); tap("emoji") }
        assertTrue("${s.name}: emoji", has(By.desc("ABC"), 8_000))
        Thread.sleep(1_200)
        screenshot("${tag}_4emoji")
        tap("ABC")
        tap("?123"); tap("number pad")
        Thread.sleep(500)
        screenshot("${tag}_5numbers")
        measure(s, "numbers", emptyList(), listOf("1", "5", "9", "0", "+", "=", "delete", "done"))
        if (s.name.startsWith("small") || s.landscape || s.name.startsWith("tablet")) {
            launch(open = "premium"); waitFor(By.text("Upgrade to Premium")); Thread.sleep(900); screenshot("${tag}_6premium")
            // Phones and tablets upright: the button is there without scrolling.
            if (!s.landscape && s.font == 1f) assertTrue("${s.name}: Subscribe is in view", has(By.text("Subscribe Now"), 3_000))
        }
    }

    /** Every part is on screen, nothing overlaps, and the keyboard leaves room for the app. */
    private fun measure(s: Screen, what: String, strip: List<String>, keys: List<String>) {
        freshNodes()
        val w = device.displayWidth
        val h = device.displayHeight
        fun bounds(d: String): Rect {
            repeat(5) { try { return key(d).visibleBounds } catch (_: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(300) } }
            return key(d).visibleBounds
        }
        val keyRects = keys.associateWith(::bounds)
        val stripRects = strip.associateWith(::bounds)
        val all = keyRects + stripRects
        for ((d, r) in all) {
            assertTrue("${s.name} $what: '$d' is on screen: $r in ${w}x$h", r.left >= 0 && r.top >= 0 && r.right <= w && r.bottom <= h && r.width() > 0 && r.height() > 0)
        }
        val list = all.entries.toList()
        for (i in list.indices) for (j in i + 1 until list.size) {
            assertTrue("${s.name} $what: '${list[i].key}' and '${list[j].key}' overlap", !Rect.intersects(list[i].value, list[j].value))
        }
        val top = all.values.minOf { it.top }
        val bottom = keyRects.values.maxOf { it.bottom }
        val share = (bottom - top) * 100 / h
        android.util.Log.i("NKSIZE", "api${Build.VERSION.SDK_INT} ${s.name} $what: keyboard $share% of ${w}x$h, key ${keyRects.values.minOf { it.width() }}x${keyRects.values.minOf { it.height() }}")
        assertTrue("${s.name} $what: the keyboard takes $share% of the screen", share <= if (s.landscape) 58 else 51)
        assertTrue("${s.name} $what: the keyboard sits at the bottom", bottom > h * (if (s.landscape) 0.75 else 0.82))
    }
}
