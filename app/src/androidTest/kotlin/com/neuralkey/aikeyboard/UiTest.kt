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

/** What the UI tests share: launching, finding, typing and screenshots. */
abstract class UiTest {
    protected val instrumentation = InstrumentationRegistry.getInstrumentation()
    protected val device = UiDevice.getInstance(instrumentation)
    protected val context: Context get() = instrumentation.targetContext
    protected val pkg = "com.neuralkey.aikeyboard"
    protected val ime = "$pkg/.ime.NeuralKeyIme"

    protected companion object { const val SHOTS = "/data/local/tmp/nkshots" }

    @Before fun wake() {
        device.wakeUp()
        shell("svc power stayon true")
        shell("locksettings set-disabled true")
        shell("wm dismiss-keyguard")
        shell("input keyevent 82")
        dismissSystemDialogs()
    }

    /** A slow CI emulator can show "Pixel Launcher isn't responding" over everything: tap Wait. */
    protected fun dismissSystemDialogs(): Boolean {
        // Also the notification question that follows onboarding: it covers Home.
        val wait = device.findObject(By.res("android:id/aerr_wait"))
            ?: device.findObject(By.res("com.android.permissioncontroller:id/permission_allow_button")) ?: return false
        runCatching { wait.click() }
        device.waitForIdle(500)
        return true
    }

    // ---------- helpers ----------

    protected fun shell(command: String): String {
        val pfd: ParcelFileDescriptor = instrumentation.uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }

    protected fun launch(clear: Boolean = false, open: String? = null) {
        if (clear) {
            context.getSharedPreferences("neuralkey", Context.MODE_PRIVATE).edit().clear().commit()
        }
        val intent = context.packageManager.getLaunchIntentForPackage(pkg)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if (open != null) intent.putExtra("open", open)
        context.startActivity(intent)
        device.wait(Until.hasObject(By.pkg(pkg).depth(0)), 10_000)
    }

    protected fun waitFor(selector: BySelector, timeout: Long = 12_000): UiObject2 =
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

    protected fun has(selector: BySelector, timeout: Long = 4_000) = find(selector, timeout) != null

    /** Setting the service info drops cached nodes, so a swapped toolbar or suggestion row is seen at once. */
    protected fun freshNodes() = instrumentation.uiAutomation.let { it.serviceInfo = it.serviceInfo }

    protected fun find(selector: BySelector, timeout: Long): UiObject2? {
        val end = System.currentTimeMillis() + timeout
        while (true) {
            freshNodes()
            val left = end - System.currentTimeMillis()
            device.wait(Until.findObject(selector), minOf(2_000L, maxOf(left, 1L)))?.let { return it }
            if (dismissSystemDialogs()) continue
            if (System.currentTimeMillis() >= end) return null
        }
    }

    protected fun screenshot(name: String) {
        // Outside the app's own folder: Gradle uninstalls the app, and its files, after the run.
        shell("mkdir -p $SHOTS")
        shell("screencap -p $SHOTS/$name.png")
    }

    protected fun enableKeyboard() {
        shell("ime enable $ime")
        shell("ime set $ime")
    }

    /** Skips the first-run screens and lands on Home with Neural Key on. */
    protected fun goHome() {
        enableKeyboard()
        val prefs = context.getSharedPreferences("neuralkey", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("languageChosen", true).putBoolean("onboardingDone", true).putBoolean("notificationAsked", true).commit()
        launch()
        waitFor(By.text("TEST YOUR KEYBOARD"), 20_000)
    }

    protected fun openKeyboard(): UiObject2 {
        val field = waitFor(By.desc("Test your keyboard"))
        field.click()
        waitFor(By.desc("space"), 10_000)
        return field
    }

    /**
     * True once the panel with [selector] has closed. Android 8 and 9 can keep reporting it after it left
     * the screen, so there the picture decides: the blue Improve button is back in the strip above the keys.
     */
    protected fun panelClosed(selector: BySelector): Boolean {
        repeat(6) { if (!has(selector, 300)) return true; Thread.sleep(500) }
        return android.os.Build.VERSION.SDK_INT <= 28 && improveOnScreen() != null
    }

    /** Ours only: Android's own "copied" pop-up is called Clipboard too. */
    protected fun key(desc: String) = waitFor(By.desc(desc).pkg(pkg), 5_000)

    /** Taps a key or button; the top strip can swap toolbar and suggestions while the finder looks. */
    protected fun tap(desc: String) {
        repeat(8) { attempt ->
            device.waitForIdle(300)
            if (attempt > 0) Thread.sleep(300)
            try { key(desc).click(); return } catch (e: androidx.test.uiautomator.StaleObjectException) { if (attempt == 7) {
                // Android 8 can keep handing out a stale node; this finder looks and taps in one step.
                screenshot("stale_${desc}_${System.currentTimeMillis()}")
                if (!device.findObject(androidx.test.uiautomator.UiSelector().description(desc)).click()) throw e
                return
            } }
        }
    }

    /** Back from suggestions to the toolbar (the round cross after the suggestions). */
    protected fun showToolbar() {
        repeat(3) {
            if (has(By.desc("Translate"), 1_500)) return
            if (has(By.desc("Show toolbar"), 1_500)) tap("Show toolbar")
        }
    }

    /** The blue Improve button as it is on screen now: old Android versions keep reporting where it used to be. */
    private fun improveOnScreen(): android.graphics.Rect? {
        val shot = instrumentation.uiAutomation.takeScreenshot() ?: return null
        val firstRow = key("q").visibleBounds
        val strip = (60 * context.resources.displayMetrics.density).toInt()
        val found = android.graphics.Rect()
        for (y in maxOf(0, firstRow.top - strip) until firstRow.top step 3) for (x in 0 until (40 * context.resources.displayMetrics.density).toInt() step 3) {
            if (isBlue(shot.getPixel(x, y))) found.union(x, y, x + 1, y + 1)
        }
        return found.takeIf { it.width() > 20 }
    }

    private fun isBlue(c: Int) = kotlin.math.abs(android.graphics.Color.red(c) - 0x0D) < 12 && kotlin.math.abs(android.graphics.Color.green(c) - 0x59) < 12 &&
        kotlin.math.abs(android.graphics.Color.blue(c) - 0xF2) < 12

    /** Opens Improve or Translate and waits for [shown]; taps what is really on screen if the finder is out of date. */
    protected fun openPanel(desc: String, shown: BySelector) {
        runCatching { tap(desc) }
        if (has(shown, 6_000)) return
        screenshot("retry_$desc")
        val density = context.resources.displayMetrics.density
        val blue = improveOnScreen() ?: throw AssertionError("No Improve button on screen")
        if (desc == "Translate") {
            // The next blue button after Improve; while suggestions show, the cross at the right end brings the toolbar back.
            if (runCatching { key("Show toolbar") }.isSuccess) { device.click(device.displayWidth - (24 * density).toInt(), blue.centerY()); Thread.sleep(1_500) }
            val shot = instrumentation.uiAutomation.takeScreenshot() ?: throw AssertionError("No picture of the screen")
            val y = blue.top + (4 * density).toInt() // above the icon and the word
            var x = blue.centerX()
            while (x < shot.width - 1 && isBlue(shot.getPixel(x, y))) x++
            while (x < shot.width - 1 && !isBlue(shot.getPixel(x, y))) x++
            device.click(x + (12 * density).toInt(), blue.centerY())
        } else device.click(blue.centerX(), blue.centerY())
        assertTrue("$desc panel", has(shown, 8_000))
    }

    /**
     * Types [text] and returns true if the whole keyboard moved meanwhile. After a change of screen size the emulator's
     * navigation bar can come and go; the keyboard makes room for it, and a tap on its way then lands beside the key.
     */
    protected fun typeKeysWatching(text: String): Boolean {
        fun name(c: Char) = if (c == ' ') "space" else c.toString()
        val places = text.toSet().associateWith { key(name(it)).visibleBounds }
        var moved = false
        for (c in text) {
            device.waitForIdle(300)
            // The very place that is tapped is the one compared.
            val at = key(name(c)).visibleBounds
            if (at != places[c]) { moved = true; android.util.Log.w("NKSIZE", "the keyboard moved: ${name(c)} at $at, was ${places[c]}") }
            device.click(at.centerX(), at.centerY())
            device.waitForIdle(200)
        }
        return moved || places.any { (c, at) -> key(name(c)).visibleBounds != at }
    }

    /** Holds the key, saves a picture of its choices and lets go, which types the first one. */
    protected fun hold(desc: String, shot: String) {
        val at = key(desc).visibleBounds
        val down = android.os.SystemClock.uptimeMillis()
        fun send(action: Int) {
            val e = android.view.MotionEvent.obtain(down, android.os.SystemClock.uptimeMillis(), action, at.exactCenterX(), at.exactCenterY(), 0)
            e.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            instrumentation.uiAutomation.injectInputEvent(e, true)
            e.recycle()
        }
        send(android.view.MotionEvent.ACTION_DOWN)
        try { Thread.sleep(1_200); screenshot(shot) } finally { send(android.view.MotionEvent.ACTION_UP) }
        Thread.sleep(700)
    }

    protected fun clearField() { onField { it.text.clear() }; Thread.sleep(700) }

    protected fun typeKeys(text: String) {
        for (c in text) {
            when (c) {
                ' ' -> tap("space")
                else -> tap(c.toString())
            }
            device.waitForIdle(200)
        }
    }

    /** A real answer where the build has Firebase (the AI key); elsewhere a readable error, never an endless wait. */
    protected fun assertAiAnswer(what: String, answer: BySelector, shot: String) {
        val configured = context.resources.getIdentifier("google_app_id", "string", pkg) != 0
        val shown = has(if (configured) answer else By.text("Try Again"), 30_000)
        screenshot(shot)
        assertTrue("$what: " + if (configured) "an answer" else "an error with Try Again", shown)
    }

    /** The app's own text field, read in the app itself: the accessibility tree sometimes leaves it out. */
    private fun <T> onField(read: (android.widget.EditText) -> T): T {
        var result: Result<T>? = null
        for (i in 0 until 20) {
            instrumentation.runOnMainSync {
                val activity = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).firstOrNull()
                fun search(v: android.view.View?): android.widget.EditText? = when (v) {
                    is android.widget.EditText -> v
                    is android.view.ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { search(v.getChildAt(it)) }
                    else -> null
                }
                search(activity?.window?.decorView)?.let { result = Result.success(read(it)) }
            }
            result?.let { return it.getOrThrow() }
            Thread.sleep(300)
        }
        throw AssertionError("The app's text field is not there")
    }

    protected fun fieldText(): String = onField { it.text.toString() }

    /** Where the field really shows on screen; null when it is scrolled away. */
    protected fun fieldOnScreen(): android.graphics.Rect? = onField { v ->
        val r = android.graphics.Rect()
        if (!v.getGlobalVisibleRect(r)) null else r.takeIf { it.height() >= v.height * 0.9 }
    }
}
