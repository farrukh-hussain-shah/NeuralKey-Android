package com.neuralkey.aikeyboard.ime

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Base64
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.neuralkey.aikeyboard.App
import com.neuralkey.aikeyboard.BuildConfig
import com.neuralkey.aikeyboard.data.KeyboardAppearance
import com.neuralkey.aikeyboard.ui.MainActivity
import com.neuralkey.core.ai.RewriteLanguage
import com.neuralkey.core.keyboard.KeyboardLanguage
import com.neuralkey.core.prediction.Suggestion
import com.neuralkey.core.prediction.TextPredictionEngine
import com.neuralkey.core.prediction.UserDictionary
import com.neuralkey.core.rules.KeyboardBanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * The Neural Key keyboard. Its view: the top strip (toolbar or suggestions, Compose), the keys
 * (Canvas), the panels over both (Compose), and the key previews over everything.
 */
class NeuralKeyIme : InputMethodService(), LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner, KeyListener, ImeActions {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedState = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    private val graph get() = App.graph
    private val prefs get() = graph.prefs
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val ui = ImeUiState()
    private lateinit var controller: KeyboardController
    private lateinit var improve: ImproveSession
    private lateinit var translate: TranslateSession
    private lateinit var clipboardStore: ClipboardStore
    private var voice: VoiceRecorder? = null
    private var voiceTimer: Job? = null
    private var transcribeJob: Job? = null

    private var root: KeyboardFrame? = null
    private var keys: KeysView? = null
    private var stripView: ComposeView? = null
    private var panelView: ComposeView? = null
    private var popup: KeyPopupView? = null
    private val languageWindow = LanguageWindow(this)

    private var lexiconJob: Job? = null
    private var loadedLanguage: KeyboardLanguage? = null
    private var clipboard: ClipboardManager? = null
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { onClipChanged() }

    override fun onCreate() {
        super.onCreate()
        savedState.performAttach()
        savedState.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        controller = KeyboardController(prefs, { currentInputConnection }, ::applyLayout)
        improve = ImproveSession(graph, scope) { ui.showRewritesEmpty = true }
        translate = TranslateSession(graph, scope) { ui.showRewritesEmpty = true }
        clipboardStore = ClipboardStore(graph)
        clipboard = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager
        runCatching { clipboard?.addPrimaryClipChangedListener(clipListener) }
        loadLexicon(controller.language)
        scope.launch { runCatching { graph.remote.refresh(4_000) } }
        // Settings changed in the app reach the keyboard at once.
        scope.launch { prefs.changes.collectLatest { syncFromPrefs() } }
    }

    override fun onCreateInputView(): View {
        val ctx = this
        val decor = window?.window?.decorView
        // In landscape the keyboard's background also fills the area beside the camera cutout.
        if (Build.VERSION.SDK_INT >= 28) window?.window?.let { w ->
            w.attributes = w.attributes.apply {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                else android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        decor?.setViewTreeLifecycleOwner(this)
        decor?.setViewTreeViewModelStoreOwner(this)
        decor?.setViewTreeSavedStateRegistryOwner(this)

        val popupView = KeyPopupView(ctx)
        val keysView = KeysView(ctx, popupView).also { it.listener = this }
        val strip = ComposeView(ctx).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent { Themed { TopStrip(controller, ui, this@NeuralKeyIme) } }
        }
        val panel = ComposeView(ctx).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            visibility = View.GONE
            setContent { Themed { PanelHost(controller, ui, improve, translate, clipboardStore, ui.languages, this@NeuralKeyIme) } }
        }
        val column = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(strip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, stripHeight()))
            addView(keysView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val above = popupRoom()
        val frame = KeyboardFrame(ctx, column, above).apply {
            addView(column, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = above })
            addView(panel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT).apply { topMargin = above })
            addView(popupView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            setViewTreeLifecycleOwner(this@NeuralKeyIme)
            setViewTreeViewModelStoreOwner(this@NeuralKeyIme)
            setViewTreeSavedStateRegistryOwner(this@NeuralKeyIme)
        }
        fun makeRoom(insets: WindowInsetsCompat) {
            val bars = insets.getInsets(WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.displayCutout())
            var bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            // Android 15+ reports only the thin gesture bar, but still draws its hide and switch buttons
            // above it: leave room, so they do not touch the last row.
            if (Build.VERSION.SDK_INT >= 35 && bottom > 0) bottom = maxOf(bottom, (40 * resources.displayMetrics.density).roundToInt())
            frame.setPadding(bars.left, 0, bars.right, bottom)
        }
        ViewCompat.setOnApplyWindowInsetsListener(frame) { _, insets -> makeRoom(insets); insets }
        // Android 15+ draws the keyboard behind the system bar, and can report that bar only after the
        // keyboard is on screen: start with the room it will need, so the keys do not jump up.
        if (Build.VERSION.SDK_INT >= 35) runCatching {
            val now = getSystemService(android.view.WindowManager::class.java).currentWindowMetrics.windowInsets
            makeRoom(WindowInsetsCompat.toWindowInsetsCompat(now))
        }
        root = frame; keys = keysView; stripView = strip; panelView = panel; popup = popupView
        popupView.keyboardTop = above.toFloat()
        popupView.keysOffsetY = (above + stripHeight()).toFloat()
        applyTheme()
        applyLayout()
        // Show the panel view only while a panel or dialog is open (so it never blocks the keys).
        scope.launch {
            snapshotFlow { ui.panel != Panel.NONE || ui.showRewritesEmpty }.collectLatest { open ->
                panel.visibility = if (open) View.VISIBLE else View.GONE
                if (open) keysView.cancelTouches()
            }
        }
        scope.launch { snapshotFlow { hasSomethingToClose() }.collectLatest { updateBackCallback() } }
        return frame
    }

    /**
     * As tall as the toolbar and keys, plus see-through room [above] for the key popups. A plain FrameLayout would take the whole screen,
     * because the panel and the key previews fill whatever height they are offered.
     */
    private class KeyboardFrame(context: android.content.Context, private val column: View, private val above: Int) : FrameLayout(context) {
        private val background = android.graphics.Paint()

        init { setWillNotDraw(false) }

        fun setPanelColor(color: Int) { background.color = color; invalidate() }

        override fun onDraw(canvas: android.graphics.Canvas) {
            canvas.drawRect(0f, above.toFloat(), width.toFloat(), height.toFloat(), background)
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val width = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
            column.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(above + column.measuredHeight + paddingTop + paddingBottom, MeasureSpec.EXACTLY))
        }
    }

    @androidx.compose.runtime.Composable
    private fun Themed(content: @androidx.compose.runtime.Composable () -> Unit) {
        val d = resources.displayMetrics
        KbTheming(ui.theme, KeyboardMetrics.sizes(d).panelScale, content)
    }

    private fun stripHeight(): Int = KeyboardMetrics.sizes(resources.displayMetrics).strip.roundToInt()

    /** The long-press grid of the top row rises this far above the toolbar, over the app. */
    private fun popupRoom(): Int = (72 * resources.displayMetrics.density).roundToInt()

    /** The room for popups belongs to the app: it is laid out and touched as if it were not there. */
    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        val frame = root ?: return
        if (!frame.isShown || frame.height == 0) return
        val at = IntArray(2)
        frame.getLocationInWindow(at)
        val top = at[1] + popupRoom()
        outInsets.contentTopInsets = top
        outInsets.visibleTopInsets = top
        outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_VISIBLE
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    /** Back closes an open panel first, then the keyboard. */
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_BACK && isInputViewShown && hasSomethingToClose()) {
            closeTopmost()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun hasSomethingToClose() = ui.panel != Panel.NONE || ui.showRewritesEmpty || ui.voice != VoiceState.Idle

    private var closedByBackAt = 0L

    /** One Back can arrive twice on Android 16 (key down, then the callback): the second must not close one layer more. */
    private fun closeTopmost() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - closedByBackAt < BACK_REPEAT_MILLIS) return
        closedByBackAt = now
        if (languageWindow.isOpen) languageWindow.close() else if (ui.voice != VoiceState.Idle) stopVoice(false) else closePanel()
    }

    /** The new back system (the back gesture on Android 13+, every Back on 16) sends no key: it calls this instead. */
    private var backCallback: android.window.OnBackInvokedCallback? = null

    private fun updateBackCallback(shown: Boolean = isInputViewShown) {
        if (Build.VERSION.SDK_INT < 33) return
        val dispatcher = window?.onBackInvokedDispatcher ?: return
        val wanted = shown && hasSomethingToClose()
        val current = backCallback
        if (wanted && current == null) {
            val callback = android.window.OnBackInvokedCallback { closeTopmost() }
            dispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY, callback)
            backCallback = callback
        } else if (!wanted && current != null) {
            val release = Runnable {
                if (backCallback === current && (!shown || !hasSomethingToClose())) {
                    dispatcher.unregisterOnBackInvokedCallback(current)
                    backCallback = null
                }
            }
            // One Back can arrive twice on Android 16 (key down, then key up). Closing the panel on the
            // first must not leave the second to hide the whole keyboard, so let go a moment later.
            val view = root
            if (shown && view != null) view.postDelayed(release, BACK_REPEAT_MILLIS) else release.run()
        }
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        if (lifecycleRegistry.currentState < Lifecycle.State.STARTED) lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        updateBackCallback(shown = true)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        if (!restarting) closePanelState()
        syncFromPrefs()
        ui.suggestionsHidden = false
        controller.startInput(info, restarting)
        updateBanner()
        clipboardStore.refresh()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        keys?.cancelTouches()
        languageWindow.close()
        if (ui.voice != VoiceState.Idle) stopVoice(false)
        updateBackCallback(shown = false)
        saveDictionary()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
    }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        controller.selectionChanged(newSelStart, newSelEnd)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        languageWindow.close()
        super.onConfigurationChanged(newConfig)
        applyTheme()
    }

    override fun onDestroy() {
        languageWindow.close()
        saveDictionary()
        runCatching { clipboard?.removePrimaryClipChangedListener(clipListener) }
        voice?.cancel()
        scope.cancel()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
        super.onDestroy()
    }

    // ---------- State ----------

    private fun syncFromPrefs() {
        if (!::controller.isInitialized) return
        keys?.hapticsEnabled = prefs.haptics
        ui.selectedTones = prefs.selectedTones
        val enabled = prefs.keyboardLanguages
        ui.languages = enabled
        val current = prefs.currentKeyboardLanguage.takeIf { it in enabled } ?: enabled.first()
        if (current != controller.language) {
            controller.changeLanguage(current)
            loadLexicon(current)
        }
        applyTheme()
        applyLayout()
        updateBanner()
    }

    private fun applyTheme() {
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val dark = when (prefs.appearance) {
            KeyboardAppearance.SYSTEM -> night
            KeyboardAppearance.DARK -> true
            KeyboardAppearance.LIGHT -> false
        }
        val theme = if (dark) KbTheme.DARK else KbTheme.LIGHT
        ui.theme = theme
        keys?.theme = theme
        root?.setPanelColor(theme.panel)
        window?.window?.navigationBarColor = theme.panel
        // The phone's own hide and switch-keyboard icons sit on our panel: dark ones on the light theme.
        window?.window?.let { androidx.core.view.WindowCompat.getInsetsController(it, it.decorView).isAppearanceLightNavigationBars = !dark }
    }

    private fun applyLayout() {
        val k = keys ?: return
        if (!::controller.isInitialized) return
        val f = controller.field
        val config = LayoutConfig(controller.language, f.kind, f.returnKind, showsGlobeBadge = true)
        k.setLayout(controller.layer, config)
        k.shift = controller.shift
        // Like Gboard, the space bar names the language only when there are several to switch between.
        k.spaceLabel = if (ui.languages.size > 1) controller.language.nativeName else ""
        k.returnLabel = when (f.returnKind) {
            ReturnKind.RETURN -> null
            ReturnKind.GO -> "go"
            ReturnKind.SEARCH -> "search"
            ReturnKind.SEND -> "send"
            ReturnKind.NEXT -> "next"
            ReturnKind.DONE -> "done"
            ReturnKind.PREVIOUS -> "previous"
        }
    }

    private fun updateBanner() {
        val r = graph.remote.current
        ui.banner = KeyboardBanner.resolve(r.latestVersionCode, r.isForceUpdate, r.minimumRewrite, BuildConfig.VERSION_CODE, graph.balance.left, graph.balance.isUnlimited)
    }

    private fun loadLexicon(language: KeyboardLanguage) {
        if (loadedLanguage == language && controller.engine.lexicon != null) return
        saveDictionary()
        loadedLanguage = language
        val dictionary = UserDictionary.fromJson(prefs.userDictionaryJson(language.code))
        controller.engine = TextPredictionEngine(null, dictionary, language.code)
        lexiconJob?.cancel()
        // Completions start as soon as the words are read; next words and corrections follow.
        val wordsReady: (com.neuralkey.core.prediction.Lexicon) -> Unit = { words ->
            scope.launch(Dispatchers.Main) {
                if (loadedLanguage == language && controller.engine.lexicon == null) { controller.engine.lexicon = words; controller.refresh() }
            }
        }
        lexiconJob = scope.launch {
            val lexicon = withContext(Dispatchers.IO) { runCatching { graph.packs.load(language, wordsReady) }.getOrNull() }
            if (lexicon != null && loadedLanguage == language) {
                controller.engine.lexicon = lexicon
                controller.refresh()
            } else if (lexicon == null && language.packLocale != null) {
                // Not downloaded yet: fetch it, then load.
                val outcome = runCatching { graph.packs.sync() }.getOrNull()
                if (outcome != null && loadedLanguage == language) {
                    val again = withContext(Dispatchers.IO) { runCatching { graph.packs.load(language, wordsReady) }.getOrNull() }
                    if (again != null && loadedLanguage == language) { controller.engine.lexicon = again; controller.refresh() }
                }
            }
        }
    }

    private fun saveDictionary() {
        if (!::controller.isInitialized || !controller.dictionaryChanged) return
        val language = loadedLanguage ?: return
        controller.dictionaryChanged = false
        val json = runCatching { controller.engine.userDictionary.toJson() }.getOrNull() ?: return
        prefs.setUserDictionaryJson(language.code, json)
    }

    private fun onClipChanged() {
        // Never keep what was copied from a password or incognito field.
        if (::controller.isInitialized && controller.field.isPrivate && isInputViewShown) return
        val clip = runCatching { clipboard?.primaryClip }.getOrNull() ?: return
        if (clip.description?.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) return
        val text = clip.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString() ?: return
        clipboardStore.add(text)
    }

    // ---------- KeyListener ----------

    override fun onKeyDown(key: Key) {
        if (ui.suggestionsHidden && key.action is KeyAction.Text) ui.suggestionsHidden = false
    }

    override fun onText(text: String) { controller.onText(text); afterInput() }
    override fun onBackspace(wholeWord: Boolean) { controller.onBackspace(wholeWord); afterInput() }
    override fun onSpace() { controller.onSpace(); afterInput() }

    override fun onShift() {
        val k = keys ?: return
        k.shift = controller.shift
        controller.onShift(k.shiftTapped())
    }

    override fun onReturn() { controller.onReturn(); afterInput() }
    override fun onLayer(layer: Layer) { controller.changeLayer(layer); applyLayout() }
    override fun onEmoji() { ui.panel = Panel.EMOJI }
    override fun onLanguages() { ui.panel = Panel.LANGUAGES }
    override fun onCursorSlide(characters: Int) { controller.moveCursor(characters) }
    override fun onCursorSlideEnd() { controller.refresh() }

    private fun afterInput() {
        keys?.shift = controller.shift
        if (controller.dictionaryChanged && SystemClock.uptimeMillis() % 8 == 0L) saveDictionary()
    }

    // ---------- ImeActions ----------

    override fun improve() {
        if (!graph.balance.canSpend(com.neuralkey.core.rules.RewriteCost.IMPROVE)) { ui.showRewritesEmpty = true; return }
        improve.start(controller.fieldText())
        ui.panel = Panel.IMPROVE
    }

    override fun translate() {
        if (!graph.balance.canSpend(com.neuralkey.core.rules.RewriteCost.TRANSLATE)) { ui.showRewritesEmpty = true; return }
        translate.start(controller.fieldText())
        ui.panel = Panel.TRANSLATE
    }

    override fun voice() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            runCatching { startActivity(Intent(this, MicPermissionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return
        }
        val recorder = VoiceRecorder(this)
        if (!recorder.start()) { toast("Microphone is busy. Please try again."); return }
        voice = recorder
        val started = SystemClock.elapsedRealtime()
        ui.voice = VoiceState.Recording(started)
        ui.voiceElapsed = 0
        voiceTimer?.cancel()
        voiceTimer = scope.launch {
            while (isActive) {
                ui.voiceElapsed = SystemClock.elapsedRealtime() - started
                if (ui.voiceElapsed >= VoiceRecorder.MAX_MILLIS) { stopVoice(true); break }
                delay(250)
            }
        }
    }

    override fun stopVoice(send: Boolean) {
        voiceTimer?.cancel()
        val recorder = voice ?: run { ui.voice = VoiceState.Idle; return }
        voice = null
        if (!send) { recorder.cancel(); transcribeJob?.cancel(); ui.voice = VoiceState.Idle; return }
        val file: File? = recorder.stop()
        if (file == null) { ui.voice = VoiceState.Idle; toast("Nothing was recorded."); return }
        ui.voice = VoiceState.Transcribing
        val languageName = controller.language.englishName
        transcribeJob = scope.launch {
            try {
                val audio = withContext(Dispatchers.IO) { Base64.encodeToString(file.readBytes(), Base64.NO_WRAP) }
                val text = graph.ai.transcribe(audio, "audio/mp4", languageName).trim()
                if (text.isNotEmpty()) {
                    val before = currentInputConnection?.getTextBeforeCursor(1, 0)?.toString().orEmpty()
                    controller.insert(if (before.isNotEmpty() && !before.last().isWhitespace()) " $text" else text)
                    graph.analytics.log("voice_typing")
                } else toast("Nothing was heard. Please try again.")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                toast(e.message ?: "Voice typing failed. Please try again.")
            } finally {
                file.delete()
                ui.voice = VoiceState.Idle
            }
        }
    }

    override fun chooseLanguage(selected: RewriteLanguage, includeDetect: Boolean, onSelect: (RewriteLanguage) -> Unit) {
        val anchor = root ?: return
        languageWindow.show(anchor, ui.theme, RewriteLanguage.ALL.filter { includeDetect || !it.isDetect }, selected, onSelect)
    }

    override fun clipboard() { clipboardStore.refresh(); ui.panel = Panel.CLIPBOARD }
    override fun emoji() = onEmoji()
    override fun settings() { openApp(null) }

    override fun closePanel() { closePanelState(); controller.refresh() }

    private fun closePanelState() {
        improve.cancel()
        translate.cancel()
        languageWindow.close()
        clipboardStore.pinning = false
        clipboardStore.confirmClear = false
        ui.panel = Panel.NONE
        ui.showRewritesEmpty = false
    }

    override fun pick(s: Suggestion) { haptic(); controller.pick(s); afterInput() }
    override fun hideSuggestions() { ui.suggestionsHidden = true }

    override fun bannerAction() {
        when (ui.banner) {
            KeyboardBanner.Update -> openUrl(graph.remote.current.playStoreUrl)
            is KeyboardBanner.LowRewrites -> openApp(MainActivity.OPEN_REWARD)
            null -> {}
        }
    }

    override fun applyText(text: String) {
        controller.replaceFieldText(text)
        closePanelState()
        updateBanner()
    }

    override fun copy(text: String) {
        runCatching { clipboard?.setPrimaryClip(ClipData.newPlainText("Neural Key", text)) }
        // Android 13+ shows its own copied notice.
        if (Build.VERSION.SDK_INT < 33) toast("Copied")
    }

    override fun insert(text: String) { haptic(); controller.insert(text) }
    override fun backspace() { haptic(); controller.onBackspace(false) }

    override fun switchLanguage(l: KeyboardLanguage) {
        controller.changeLanguage(l)
        loadLexicon(l)
        applyLayout()
        ui.panel = Panel.NONE
        graph.analytics.log("keyboard_language_switch", "language" to l.code)
    }

    override fun addLanguages() { closePanelState(); openApp(MainActivity.OPEN_KEYBOARDS) }
    override fun addTone() { closePanelState(); openApp(MainActivity.OPEN_TONES) }
    override fun getMoreRewrites() { ui.showRewritesEmpty = false; closePanelState(); openApp(MainActivity.OPEN_REWARD) }
    override fun dismissRewritesEmpty() { ui.showRewritesEmpty = false; if (ui.panel == Panel.IMPROVE || ui.panel == Panel.TRANSLATE) closePanelState() }

    override fun haptic() {
        if (prefs.haptics) root?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)
    }

    private fun toast(text: String) { scope.launch { showToast(ui, text) } }

    private fun openApp(open: String?) {
        runCatching { startActivity(MainActivity.intent(this, open)) }
        requestHideSelf(0)
    }

    private fun openUrl(url: String) {
        if (url.isBlank()) return
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private companion object { const val BACK_REPEAT_MILLIS = 350L }
}
