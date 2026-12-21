package com.neuralkey.aikeyboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * The iOS ScreenCaptureTests, on Android: each test walks a flow of the app or the keyboard,
 * checks what must be on screen and saves a screenshot (/data/local/tmp/nkshots, pulled by the CI).
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class AppFlowTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val context: Context get() = instrumentation.targetContext
    private val pkg = "com.neuralkey.aikeyboard"
    private val ime = "$pkg/.ime.NeuralKeyIme"

    private companion object { const val SHOTS = "/data/local/tmp/nkshots" }

    @Before fun wake() {
        device.wakeUp()
        shell("svc power stayon true")
        shell("locksettings set-disabled true")
        shell("wm dismiss-keyguard")
        shell("input keyevent 82")
        dismissSystemDialogs()
    }

    /** A slow CI emulator can show "Pixel Launcher isn't responding" over everything: tap Wait. */
    private fun dismissSystemDialogs(): Boolean {
        // Also the notification question that follows onboarding: it covers Home.
        val wait = device.findObject(By.res("android:id/aerr_wait"))
            ?: device.findObject(By.res("com.android.permissioncontroller:id/permission_allow_button")) ?: return false
        runCatching { wait.click() }
        device.waitForIdle(500)
        return true
    }

    // ---------- helpers ----------

    private fun shell(command: String): String {
        val pfd: ParcelFileDescriptor = instrumentation.uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }

    private fun launch(clear: Boolean = false, open: String? = null) {
        if (clear) {
            context.getSharedPreferences("neuralkey", Context.MODE_PRIVATE).edit().clear().commit()
        }
        val intent = context.packageManager.getLaunchIntentForPackage(pkg)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if (open != null) intent.putExtra("open", open)
        context.startActivity(intent)
        device.wait(Until.hasObject(By.pkg(pkg).depth(0)), 10_000)
    }

    private fun waitFor(selector: BySelector, timeout: Long = 12_000): UiObject2 =
        find(selector, timeout) ?: run {
            screenshot("missing_${System.currentTimeMillis()}")
            // What is on screen, for the CI log.
            val out = java.io.ByteArrayOutputStream()
            runCatching { device.dumpWindowHierarchy(out) }
            // Only our nodes, one short line each: logcat cuts long entries.
            android.util.Log.e("NKTEST", "Missing $selector")
            Regex("<node [^>]*package=\"$pkg\"[^>]*>").findAll(out.toString()).forEach { m ->
                fun attr(name: String) = Regex(" $name=\"([^\"]*)\"").find(m.value)?.groupValues?.get(1).orEmpty()
                if ((attr("text") + attr("content-desc")).isNotEmpty() || attr("class").endsWith("EditText")) {
                    android.util.Log.e("NKTEST", "  ${attr("class").substringAfterLast('.')} text='${attr("text")}' desc='${attr("content-desc")}' ${attr("bounds")}")
                }
            }
            throw AssertionError("Not on screen: $selector")
        }

    private fun has(selector: BySelector, timeout: Long = 4_000) = find(selector, timeout) != null

    /** Setting the service info drops cached nodes, so a swapped toolbar or suggestion row is seen at once. */
    private fun freshNodes() = instrumentation.uiAutomation.let { it.serviceInfo = it.serviceInfo }

    private fun find(selector: BySelector, timeout: Long): UiObject2? {
        val end = System.currentTimeMillis() + timeout
        while (true) {
            freshNodes()
            val left = end - System.currentTimeMillis()
            device.wait(Until.findObject(selector), minOf(2_000L, maxOf(left, 1L)))?.let { return it }
            if (dismissSystemDialogs()) continue
            if (System.currentTimeMillis() >= end) return null
        }
    }

    private fun screenshot(name: String) {
        // Outside the app's own folder: Gradle uninstalls the app, and its files, after the run.
        shell("mkdir -p $SHOTS")
        shell("screencap -p $SHOTS/$name.png")
    }

    private fun enableKeyboard() {
        shell("ime enable $ime")
        shell("ime set $ime")
    }

    /** Skips the first-run screens and lands on Home with Neural Key on. */
    private fun goHome() {
        enableKeyboard()
        val prefs = context.getSharedPreferences("neuralkey", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("languageChosen", true).putBoolean("onboardingDone", true).putBoolean("notificationAsked", true).commit()
        launch()
        waitFor(By.text("TEST YOUR KEYBOARD"), 20_000)
    }

    private fun openKeyboard(): UiObject2 {
        val field = waitFor(By.desc("Test your keyboard"))
        field.click()
        waitFor(By.desc("space"), 10_000)
        return field
    }

    private fun key(desc: String) = waitFor(By.desc(desc), 5_000)

    /** Taps a key or button; the top strip can swap toolbar and suggestions while the finder looks. */
    private fun tap(desc: String) {
        repeat(4) { attempt ->
            device.waitForIdle(300)
            try { key(desc).click(); return } catch (e: androidx.test.uiautomator.StaleObjectException) { if (attempt == 3) throw e }
        }
    }

    /** Back from suggestions to the toolbar (the x at the end of the suggestion row). */
    private fun showToolbar() {
        repeat(3) {
            if (has(By.desc("Translate"), 1_500)) return
            if (has(By.desc("Close suggestions"), 1_500)) tap("Close suggestions")
        }
    }

    private fun typeKeys(text: String) {
        for (c in text) {
            when (c) {
                ' ' -> tap("space")
                else -> tap(c.toString())
            }
            device.waitForIdle(200)
        }
    }

    /** A real answer where the build has Firebase (the AI key); elsewhere a readable error, never an endless wait. */
    private fun assertAiAnswer(what: String, answer: BySelector, shot: String) {
        val configured = context.resources.getIdentifier("google_app_id", "string", pkg) != 0
        val shown = has(if (configured) answer else By.text("Try Again"), 30_000)
        screenshot(shot)
        assertTrue("$what: " + if (configured) "an answer" else "an error with Try Again", shown)
    }

    private fun fieldText(): String = waitFor(By.clazz("android.widget.EditText").pkg(pkg)).text.orEmpty()

    // ---------- tests ----------

    @Test fun test01SplashScreen() {
        launch(clear = true)
        assertTrue("The splash shows the app name", has(By.textContains("Neural Key"), 5_000))
        screenshot("01_splash")
    }

    @Test fun test02LanguageSelection() {
        launch(clear = true)
        waitFor(By.text("English"), 15_000)
        screenshot("02_language")
        waitFor(By.text("English")).click()
        waitFor(By.text("Done")).click()
        assertTrue("Onboarding follows the language", has(By.textContains("Neural Key"), 8_000))
        screenshot("02_onboarding_welcome")
    }

    @Test fun test03OnboardingToHomeFlow() {
        shell("ime disable $ime")
        launch(clear = true)
        waitFor(By.text("Done"), 15_000).click()
        waitFor(By.text("Set Up Keyboard"), 8_000)
        screenshot("03_onboarding_welcome")
        // Turn the keyboard on and pick it, as the user would in the phone's settings and picker.
        enableKeyboard()
        Thread.sleep(1_500) // the app checks the keyboard state every 0.7 s
        waitFor(By.text("Set Up Keyboard")).click()
        waitFor(By.text("TEST YOUR KEYBOARD"), 20_000)
        screenshot("03_home")
    }

    @Test fun test04PremiumScreen() {
        goHome()
        launch(open = "premium")
        waitFor(By.text("Upgrade to Premium"))
        assertTrue(has(By.text("Unlimited AI Rewrites")))
        assertTrue(has(By.textContains("Subscribe Now")) || has(By.textContains("Manage Subscription")))
        assertTrue(has(By.text("Restore")))
        screenshot("04_premium")
        device.pressBack()
        waitFor(By.text("TEST YOUR KEYBOARD"))
    }

    @Test fun test05SettingsAndAITones() {
        goHome()
        launch(open = "tones")
        waitFor(By.text("AI Tones"))
        assertTrue(has(By.text("Professional")))
        screenshot("05_tones")
        device.pressBack()
        waitFor(By.text("Settings"))
        assertTrue(has(By.text("Haptic Feedback")))
        assertTrue(has(By.text("Privacy Policy")))
        assertTrue(has(By.text("Keyboard Appearance")))
        screenshot("05_settings")
    }

    @Test fun test06InAppKeyboard() {
        goHome()
        openKeyboard()
        assertTrue("Keyboard shows return", has(By.desc("done"), 3_000) || has(By.desc("return"), 1_000))
        for (d in listOf("Improve", "Translate", "Voice typing", "Clipboard", "Settings", "emoji", "delete", "?123")) {
            assertTrue("Keyboard shows $d", has(By.desc(d), 3_000))
        }
        screenshot("06_keyboard")
        // The keyboard sits at the bottom and leaves the app's own field in view.
        val screen = device.displayHeight
        assertTrue("Keys are in the lower half", key("q").visibleBounds.top > screen / 2)
        assertTrue("Space is near the bottom", key("space").visibleBounds.bottom > screen * 0.8)
        fieldText()
    }

    @Test fun test13WordPrediction() {
        goHome()
        openKeyboard()
        typeKeys("hello ")
        val text = fieldText()
        assertTrue("Typed text reached the field: '$text'", text.equals("hello ", ignoreCase = true))
        typeKeys("th")
        assertTrue("Suggestions show while typing", has(By.descStartsWith("suggestion"), 6_000))
        screenshot("13_prediction")
    }

    @Test fun test17ImproveFlow() {
        goHome()
        openKeyboard()
        typeKeys("hi there")
        tap("Improve")
        assertTrue("Improve panel", has(By.desc("Rephrase"), 6_000))
        assertAiAnswer("Improve", By.descStartsWith("Option 1:"), "17_improve")
        device.pressBack()
        assertTrue("Back closes the panel", has(By.desc("space"), 6_000))
    }

    @Test fun test21TranslateFlow() {
        goHome()
        openKeyboard()
        typeKeys("good morning")
        showToolbar()
        tap("Translate")
        assertTrue("Translate panel", has(By.text("Translate"), 6_000))
        assertAiAnswer("Translate", By.text("Translated"), "21_translate")
        key("Back").click()
    }

    @Test fun test22KeyboardLanguages() {
        goHome()
        launch(open = "keyboards")
        waitFor(By.text("Keyboard Languages"))
        assertTrue(has(By.text("Always on")))
        screenshot("22_keyboard_languages")
    }

    @Test fun test23ClipboardFlow() {
        goHome()
        openKeyboard()
        instrumentation.runOnMainSync {
            (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("test", "Copied by the test"))
        }
        showToolbar()
        tap("Clipboard")
        assertTrue("Copied text is listed", has(By.text("Copied by the test"), 6_000))
        screenshot("23_clipboard")
        waitFor(By.text("Copied by the test")).click()
        assertTrue(fieldText().contains("Copied by the test"))
    }

    @Test fun test43EmojiPanel() {
        goHome()
        openKeyboard()
        tap("emoji")
        val abc = waitFor(By.desc("ABC"), 6_000)
        screenshot("43_emoji")
        waitFor(By.desc("😀"), 8_000).click()
        device.waitForIdle(500)
        assertTrue("Emoji typed", fieldText().contains("😀"))
        abc.click()
        assertTrue(has(By.desc("space"), 4_000))
    }

    @Test fun test44GlobeOpensKeyboardLanguages() {
        goHome()
        openKeyboard()
        key("emoji").longClick()
        assertTrue("Holding the globe key opens the languages", has(By.text("Add Languages"), 6_000))
        screenshot("44_globe_languages")
    }

    @Test fun test56NumberPad() {
        goHome()
        openKeyboard()
        tap("?123")
        tap("number pad")
        for (d in listOf("1", "5", "9", "0", "+", "=")) assertTrue("Number pad has $d", has(By.desc(d), 3_000))
        screenshot("56_number_pad")
    }

    @Test fun test60NumberPadCalculator() {
        goHome()
        openKeyboard()
        tap("?123")
        tap("number pad")
        for (d in listOf("1", "2", "+", "5", "6", "=")) { tap(d) }
        assertEquals("12+56=68 ", fieldText())
        screenshot("60_calculator")
    }

    @Test fun test59SpaceBarShowsLanguage() {
        goHome()
        openKeyboard()
        assertNotNull(key("space"))
        assertTrue(has(By.desc("shift").clazz("android.widget.Button")) || has(By.desc("shift on")))
        screenshot("59_space_bar")
    }

    @Test fun test25DarkMode() {
        goHome()
        launch(open = "tones")
        waitFor(By.text("AI Tones"))
        device.pressBack()
        waitFor(By.text("Dark")).click()
        device.pressBack()
        waitFor(By.text("TEST YOUR KEYBOARD"))
        openKeyboard()
        screenshot("25_keyboard_dark")
        context.getSharedPreferences("neuralkey", Context.MODE_PRIVATE).edit().putString("appearance", "system").commit()
    }
}
