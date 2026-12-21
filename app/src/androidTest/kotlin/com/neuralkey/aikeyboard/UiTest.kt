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

    protected fun key(desc: String) = waitFor(By.desc(desc), 5_000)

    /** Taps a key or button; the top strip can swap toolbar and suggestions while the finder looks. */
    protected fun tap(desc: String) {
        repeat(4) { attempt ->
            device.waitForIdle(300)
            try { key(desc).click(); return } catch (e: androidx.test.uiautomator.StaleObjectException) { if (attempt == 3) throw e }
        }
    }

    /** Back from suggestions to the toolbar (the x at the end of the suggestion row). */
    protected fun showToolbar() {
        repeat(3) {
            if (has(By.desc("Translate"), 1_500)) return
            if (has(By.desc("Close suggestions"), 1_500)) tap("Close suggestions")
        }
    }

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

    protected fun fieldText(): String = waitFor(By.clazz("android.widget.EditText").pkg(pkg)).text.orEmpty()
}
