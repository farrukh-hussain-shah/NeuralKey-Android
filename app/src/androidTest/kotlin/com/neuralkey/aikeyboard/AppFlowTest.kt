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
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.nativead.NativeAd
import com.neuralkey.core.ai.AiService
import com.neuralkey.core.ai.AiSettings
import com.neuralkey.core.ai.GeminiClient
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The iOS ScreenCaptureTests, on Android: each test walks a flow of the app or the keyboard,
 * checks what must be on screen and saves a screenshot (/data/local/tmp/nkshots, pulled by the CI).
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class AppFlowTest : UiTest() {
    // ---------- tests ----------

    @Test fun test01SplashScreen() {
        // Looks from the moment the app is started: on a slow emulator the splash is over before launch() returns.
        var shown = false
        for (attempt in 1..3) {
            context.getSharedPreferences("neuralkey", Context.MODE_PRIVATE).edit().clear().commit()
            context.startActivity(context.packageManager.getLaunchIntentForPackage(pkg)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            val end = System.currentTimeMillis() + 10_000
            while (!shown && System.currentTimeMillis() < end) shown = runCatching { device.hasObject(By.textContains("Neural Key")) }.getOrDefault(false)
            if (shown) break
            screenshot("01_no_splash_$attempt")
        }
        assertTrue("The splash shows the app name", shown)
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
        assertTrue(has(By.text("Unlimited Rewrites")))
        assertTrue(has(By.textContains("Subscribe Now")) || has(By.textContains("Manage Subscription")))
        assertTrue(has(By.text("Restore")))
        screenshot("04_premium")
        device.pressBack()
        waitFor(By.text("TEST YOUR KEYBOARD"))
    }

    @Test fun test04WatchedAdsGivePremium() {
        goHome()
        val graph = (context.applicationContext as App).graph
        graph.prefs.premiumAds = 0
        try {
            repeat(4) { assertTrue("Ad ${it + 1} is not enough", !graph.balance.addPremiumAd() && !graph.prefs.hasPremium) }
            assertTrue("The fifth ad starts Premium", graph.balance.addPremiumAd() && graph.balance.isUnlimited)
            waitFor(By.textContains("Unlimited Pro Rewrites"))
            screenshot("04_home_premium")
        } finally {
            graph.prefs.adPremiumUntil = 0
        }
        waitFor(By.textContains("Rewrites left"))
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

    @Test fun test06SideMenuSlides() {
        goHome()
        val w = device.displayWidth; val y = device.displayHeight / 2
        fun slideIn() { device.swipe(w * 9 / 10, y, w / 5, y, 12) }
        slideIn()
        waitFor(By.text("Support & Legal"))
        assertTrue("Home is covered", !has(By.text("TEST YOUR KEYBOARD"), 500))
        screenshot("06_menu")
        device.swipe(w / 4, y, w * 9 / 10, y, 12)
        waitFor(By.text("TEST YOUR KEYBOARD"))
        assertTrue("The menu is gone", !has(By.text("Support & Legal"), 500))
        slideIn()
        waitFor(By.text("Support & Legal"))
        device.pressBack()
        waitFor(By.text("TEST YOUR KEYBOARD"))
        // From the very edge: with gesture navigation the system would take it for Back.
        device.swipe(w - 3, y, w / 3, y, 25)
        waitFor(By.text("Support & Legal"))
    }

    @Test fun test06SideMenuWhileTyping() {
        goHome()
        openKeyboard()
        val w = device.displayWidth; val y = device.displayHeight / 4
        for (i in 1..8) {
            device.swipe(w * 9 / 10, y, w / 5, y, 6)
            assertTrue("Quick slide $i opens the menu", has(By.text("Support & Legal"), 6_000))
            if (i == 1) assertTrue("The keyboard makes room", !has(By.desc("space"), 1_000))
            device.swipe(w / 5, y, w * 9 / 10, y, 6)
            assertTrue("Quick slide $i closes the menu", has(By.text("TEST YOUR KEYBOARD"), 6_000))
        }
    }

    /** The ad card with Google's public sample ad. Without an answer from Google there is nothing to check. */
    @Test fun test07HomeAdCard() {
        goHome()
        var ad: NativeAd? = null
        for (attempt in 1..4) {
            val answered = CountDownLatch(1)
            instrumentation.runOnMainSync {
                AdLoader.Builder(context, "ca-app-pub-3940256099942544/" + if (attempt % 2 == 1) "1044960115" else "2247696110") // with video, without
                    .forNativeAd { ad = it; answered.countDown() }
                    .withAdListener(object : AdListener() {
                        override fun onAdFailedToLoad(e: LoadAdError) { android.util.Log.i("NKTEST", "sample ad: $e"); answered.countDown() }
                    })
                    .build().loadAd(AdRequest.Builder().build())
            }
            answered.await(30, TimeUnit.SECONDS)
            if (ad != null) break
            Thread.sleep(3_000)
        }
        assumeTrue("Google sent no sample ad", ad != null)
        val ads = (context.applicationContext as App).graph.ads
        @Suppress("UNCHECKED_CAST")
        val shown = ads.javaClass.getDeclaredField("_native").apply { isAccessible = true }.get(ads) as MutableStateFlow<NativeAd?>
        instrumentation.runOnMainSync { shown.value = ad }
        waitFor(By.textContains(ad!!.headline!!.take(20)))
        Thread.sleep(1_500)
        screenshot("07_home_ad")
        assertTrue("The setup card stays in view", has(By.text("Switch Keyboard")))
        instrumentation.runOnMainSync { shown.value = null; ad!!.destroy() }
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
        openPanel("Improve", By.desc("Rephrase"))
        assertAiAnswer("Improve", By.descStartsWith("Option 1:"), "17_improve")
        device.pressBack()
        assertTrue("Back closes the panel", has(By.desc("space"), 6_000))
        Thread.sleep(1_000)
        screenshot("17_after_back")
        assertTrue("The keyboard stays after Back", has(By.desc("space"), 1_000))
        assertTrue("The panel is gone", panelClosed(By.desc("Rephrase")))
        device.pressBack()
        Thread.sleep(1_500)
        assertTrue("A second Back hides the keyboard", !has(By.desc("space"), 500))
    }

    @Test fun test21TranslateFlow() {
        goHome()
        openKeyboard()
        typeKeys("good morning")
        showToolbar()
        openPanel("Translate", By.text("Translate"))
        assertAiAnswer("Translate", By.text("Translated"), "21_translate")
        waitFor(By.descStartsWith("Language ")).click()
        waitFor(By.text("Select language"))
        Thread.sleep(700)
        screenshot("21_languages")
        device.pressBack()
        Thread.sleep(1_000)
        assertTrue("Back closes only the languages", !has(By.text("Select language"), 500) && has(By.descStartsWith("Language "), 4_000))
        waitFor(By.descStartsWith("Language ")).click()
        waitFor(By.desc("Choose French (France)")).click()
        assertTrue("The chosen language shows", has(By.descStartsWith("Language French"), 4_000))
        assertTrue("The languages are gone", !has(By.text("Select language"), 500))
        key("Back").click()
    }

    /** Canned answers, so the cards show without an AI key: a request for a translation gets one, any other three rewrites. */
    @Test fun test21TranslateCards() {
        goHome()
        val graph = (context.applicationContext as App).graph
        val real = graph.ai
        val answer = { json: String -> """{"candidates":[{"content":{"parts":[{"text":${kotlinx.serialization.json.JsonPrimitive(json)}}]}}]}""" }
        graph.ai = AiService(GeminiClient({ _, _, body, _ ->
            kotlinx.coroutines.delay(1_500)
            200 to answer(if ("good morning" in body && "translation" in body) """{"translation":"Buenos días a todos"}"""
                else """{"options":["Good morning, everyone.","Good morning to you all!","Morning, everybody."]}""")
        }, object : AiSettings {
            override val apiKey = "test"
            override val models = listOf("test")
            override val packageName = pkg
        }))
        try {
            openKeyboard()
            typeKeys("good morning everyone")
            showToolbar()
            openPanel("Translate", By.text("Translate"))
            assertTrue("The translation shows", has(By.text("Buenos días a todos"), 10_000))
            screenshot("21_translate_cards")
            key("Swap").click()
            Thread.sleep(700)
            screenshot("21_translate_swapped")
            key("Swap").click()
            key("Replace").click()
            Thread.sleep(1_000)
            assertEquals("Buenos días a todos", fieldText().trim())
        } finally {
            graph.ai = real
        }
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
        for (text in listOf("https://neuralkey.app/invite", "Meeting moved to 4 pm. Please bring the signed papers and the two copies we talked about.", "+1 555 0100",
            "Thank you so much for your help today, it really made a difference for the whole team!", "Copied by the test")) {
            instrumentation.runOnMainSync {
                (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("test", text))
            }
            Thread.sleep(400)
        }
        showToolbar()
        tap("Clipboard")
        assertTrue("Copied text is listed", has(By.text("Copied by the test").pkg(pkg), 6_000))
        screenshot("23_clipboard")
        val first = waitFor(By.text("Copied by the test").pkg(pkg)).visibleBounds
        val second = waitFor(By.textStartsWith("Thank you").pkg(pkg)).visibleBounds
        assertTrue("Two columns: $first $second", first.top == second.top && second.left > first.right)
        waitFor(By.text("+1 555 0100").pkg(pkg)).longClick()
        waitFor(By.desc("Delete"))
        screenshot("23_clipboard_menu")
        waitFor(By.desc("Pin")).click()
        assertTrue("The menu closes", !has(By.desc("Delete"), 500))
        waitFor(By.text("+1 555 0100").pkg(pkg)).longClick()
        waitFor(By.desc("Unpin"))
        waitFor(By.desc("Delete")).click()
        Thread.sleep(800)
        assertTrue("The text is deleted", !has(By.text("+1 555 0100").pkg(pkg), 500))
        waitFor(By.text("Copied by the test").pkg(pkg)).click()
        val end = System.currentTimeMillis() + 5_000
        while (!fieldText().contains("Copied by the test") && System.currentTimeMillis() < end) Thread.sleep(200)
        assertTrue("The clip is in the field: '${fieldText()}'", fieldText().contains("Copied by the test"))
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

    /** Holding a key offers its sign and the language's own letters; letting go types the first. */
    @Test fun test45HoldingKeysInEveryLanguage() {
        val prefs = context.getSharedPreferences("neuralkey", Context.MODE_PRIVATE)
        try {
            for ((code, key, first) in listOf(
                Triple("en", "f", "_"), Triple("pt", "a", "@"), Triple("es", "ñ", "/"), Triple("fr", "e", "3"), Triple("de", "s", "#"),
                Triple("ur", "د", "ڈ"), Triple("ar", "ا", "أ"), Triple("hi", "क", "ख"), Triple("ru", "ь", "ъ"),
            )) {
                prefs.edit().putString("keyboardLanguages", listOf("en", code).distinct().joinToString(",")).putString("currentKeyboardLanguage", code).commit()
                goHome()
                openKeyboard()
                clearField()
                // Capitals would show other letters.
                if (has(By.desc("shift on"), 500)) tap("shift on")
                hold(key, "45_hold_$code")
                assertEquals("$code: holding $key", first, fieldText())
            }
        } finally {
            prefs.edit().putString("keyboardLanguages", "en").putString("currentKeyboardLanguage", "en").commit()
        }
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
