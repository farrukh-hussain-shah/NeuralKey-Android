package com.neuralkey.aikeyboard.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.play.core.review.ReviewManagerFactory
import com.neuralkey.aikeyboard.App
import com.neuralkey.aikeyboard.BuildConfig
import com.neuralkey.aikeyboard.data.RewriteBalance
import com.neuralkey.aikeyboard.data.Ads
import com.neuralkey.aikeyboard.data.Billing
import com.neuralkey.core.ai.AiToneCategory
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

enum class Route { SPLASH, LANGUAGE, ONBOARDING, HOME }
enum class Page { TONES, KEYBOARDS, PREMIUM, LANGUAGE }

/** Where the user is. Android rebuilds the screen when the phone turns or changes its theme; this outlives that. */
class Place : ViewModel() {
    val route = mutableStateOf(Route.SPLASH)
    val pages = mutableStateOf(listOf<Page>())
    var menuOpen = false
}

class MainActivity : ComponentActivity() {
    private val place by viewModels<Place>()
    private val graph get() = App.graph
    private val enabled = MutableStateFlow(false)
    private val selected = MutableStateFlow(false)
    private val pendingOpen = MutableStateFlow<String?>(null)
    private val notificationLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        // The app is always dark, so the clock and battery icons stay white in the phone's light mode.
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        super.onCreate(savedInstanceState)
        graph.start()
        if (savedInstanceState == null) pendingOpen.value = intent?.getStringExtra(EXTRA_OPEN)
        refreshKeyboardState()
        // The keyboard picker closing does not resume the activity: check while the screen is shown.
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { refreshKeyboardState(); delay(700) } } }
        setContent { ProvideAppScale { Root() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pendingOpen.value = intent.getStringExtra(EXTRA_OPEN)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) refreshKeyboardState()
    }

    private fun refreshKeyboardState() {
        enabled.value = isKeyboardEnabled(this)
        selected.value = isKeyboardSelected(this)
    }

    @Composable private fun Root() {
        val prefs = graph.prefs
        val changes by prefs.changes.collectAsState()
        val remote by graph.remote.settings.collectAsState()
        val subscribed by graph.billing.isPremium.collectAsState()
        val prices by graph.billing.prices.collectAsState()
        val busy by graph.billing.busy.collectAsState()
        val isEnabled by enabled.collectAsState()
        val isSelected by selected.collectAsState()
        val open by pendingOpen.collectAsState()
        val native by graph.ads.native.collectAsState()
        val nativeLoading by graph.ads.nativeLoading.collectAsState()
        val rewardWaiting by graph.ads.rewardedWaiting.collectAsState()

        var route by place.route
        val menu = rememberSideMenuState(place.menuOpen)
        SideEffect { place.menuOpen = menu.isOpen }
        var pages by place.pages
        var reward by remember { mutableStateOf<Int?>(null) }
        var toast by remember { mutableStateOf<String?>(null) }
        var updateDeferred by remember { mutableStateOf(false) }
        var alert by remember { mutableStateOf<String?>(null) }
        @Suppress("UNUSED_EXPRESSION") changes
        val isPremium = subscribed || prefs.hasPremium

        fun push(p: Page) { pages = pages + p }
        fun pop() { pages = pages.dropLast(1) }
        fun showToast(text: String) { toast = text; lifecycleScope.launch { delay(3_000); if (toast == text) toast = null } }
        fun watchReward() {
            graph.ads.showRewarded(this@MainActivity, graph.balance::addReward) { outcome ->
                when (outcome) {
                    is Ads.RewardOutcome.Rewarded -> { reward = outcome.amount; graph.analytics.log("rewarded_ad_earned") }
                    Ads.RewardOutcome.ClosedEarly -> {}
                    Ads.RewardOutcome.Unavailable -> showToast("Ad not available right now. Please try again in a moment.")
                }
            }
        }

        /** Five watched ads give a week of Premium, as in the first app. */
        fun watchForPremium() {
            var started = false
            graph.ads.showRewarded(this@MainActivity, { started = graph.balance.addPremiumAd(); 1 }) { outcome ->
                when (outcome) {
                    is Ads.RewardOutcome.Rewarded -> {
                        graph.analytics.log("premium_ad_earned")
                        if (started) { pages = pages.filter { it != Page.PREMIUM }; showToast("Premium unlocked for ${RewriteBalance.PREMIUM_DAYS} days!") }
                    }
                    Ads.RewardOutcome.ClosedEarly -> {}
                    Ads.RewardOutcome.Unavailable -> showToast("Ad not available right now. Please try again in a moment.")
                }
            }
        }

        LaunchedEffect(Unit) {
            graph.billing.events.collect { e ->
                when (e) {
                    Billing.Event.Purchased -> { pages = pages.filter { it != Page.PREMIUM }; showToast("Welcome to Premium!") }
                    Billing.Event.Pending -> alert = "Premium starts as soon as the purchase is approved."
                    is Billing.Event.Failed -> alert = e.message
                    Billing.Event.Restored -> alert = "Premium restored. Your subscription is active again."
                    Billing.Event.NothingToRestore -> alert = "No active subscription was found for this Google account."
                }
            }
        }
        LaunchedEffect(open, route) {
            val target = open ?: return@LaunchedEffect
            if (route != Route.HOME) return@LaunchedEffect
            pendingOpen.value = null
            when (target) {
                OPEN_TONES -> { menu.jump(true); pages = listOf(Page.TONES) }
                OPEN_KEYBOARDS -> pages = listOf(Page.KEYBOARDS)
                OPEN_PREMIUM -> pages = listOf(Page.PREMIUM)
                OPEN_REWARD -> { pages = emptyList(); menu.jump(false); watchReward() }
            }
        }
        LaunchedEffect(route) {
            if (route == Route.HOME) {
                graph.ads.start(this@MainActivity) { graph.ads.loadNative(); graph.ads.preloadInterstitial(); graph.ads.preloadRewarded() }
                if (Build.VERSION.SDK_INT >= 33 && !prefs.notificationAsked &&
                    ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    prefs.notificationAsked = true
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
        LaunchedEffect(isPremium) { if (isPremium) graph.ads.clearNative() }

        BackHandler(enabled = pages.isNotEmpty() || menu.isOpen || route == Route.LANGUAGE) {
            if (pages.isNotEmpty()) pop() else if (menu.isOpen) menu.close() else if (route == Route.LANGUAGE) { prefs.languageChosen = true; route = Route.ONBOARDING }
        }

        Box(Modifier.fillMaxSize()) {
            AnimatedContent(route, transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(300)) }, label = "route") { r ->
                when (r) {
                    Route.SPLASH -> SplashScreen(load = { graph.remote.refresh(5_000) }) {
                        route = when {
                            !prefs.languageChosen -> Route.LANGUAGE
                            !prefs.onboardingDone && !(isKeyboardEnabled(this@MainActivity) && isKeyboardSelected(this@MainActivity)) -> Route.ONBOARDING
                            else -> Route.HOME
                        }
                    }
                    Route.LANGUAGE -> LanguageScreen(AppLanguage.of(prefs.appLanguage), onSelect = { prefs.appLanguage = it.code }) {
                        chooseAppLanguage(AppLanguage.of(prefs.appLanguage))
                        prefs.languageChosen = true
                        route = Route.ONBOARDING
                    }
                    Route.ONBOARDING -> OnboardingScreen(
                        isEnabled, isSelected, remote.termsUrl, remote.privacyPolicyUrl,
                        onOpenInputSettings = { openInputSettings() },
                        onShowPicker = { showPicker() },
                        onOpenUrl = { openUrl(it) },
                        onFinished = { prefs.onboardingDone = true; graph.analytics.log("onboarding_done"); route = Route.HOME },
                    )
                    Route.HOME -> SideMenu(menu, onDragStart = { hideKeyboard() }, menu = {
                        MenuScreen(
                            primaryTone = (AiToneCategory.PROFESSIONAL.tones.firstOrNull { it in prefs.selectedTones } ?: prefs.selectedTones.firstOrNull())?.title,
                            haptics = prefs.haptics, keyboardLanguages = prefs.keyboardLanguages.joinToString(", ") { it.nativeName },
                            language = AppLanguage.of(prefs.appLanguage).title, appearance = prefs.appearance, isPremium = isPremium,
                            onUpgrade = { push(Page.PREMIUM) }, onTones = { push(Page.TONES) },
                            onHaptics = { prefs.haptics = it }, onKeyboards = { push(Page.KEYBOARDS) }, onLanguage = { push(Page.LANGUAGE) },
                            onRate = { rateApp() }, onShare = { shareApp() }, onPrivacy = { openUrl(remote.privacyPolicyUrl) },
                            onSupport = { contactSupport() }, onAppearance = { prefs.appearance = it },
                        )
                    }) {
                        HomeScreen(
                            HomeState(isEnabled, isSelected, graph.balance.left, graph.balance.isUnlimited, rewardWaiting && reward == null),
                            nativeAd = { if (!isPremium && pages.isEmpty()) native.let { if (it != null) NativeAdCard(it) else if (nativeLoading) NativeAdPlaceholder() } },
                            onPremium = { push(Page.PREMIUM) },
                            onMenu = { hideKeyboard(); graph.ads.showInterstitial(this@MainActivity) { menu.open() } },
                            onEnable = { openInputSettings() },
                            onSelect = { if (isEnabled) showPicker() else openInputSettings() },
                            onSwitch = { showPicker() },
                            onGetMore = { watchReward() },
                        )
                    }
                }
            }

            pages.forEachIndexed { index, page ->
                AnimatedVisibility(remember(page, index) { androidx.compose.animation.core.MutableTransitionState(false).apply { targetState = true } }, enter = if (page == Page.PREMIUM) slideInVertically(tween(320)) { it } else slideInHorizontally(tween(280)) { it }) {
                    Box(Modifier.fillMaxSize()) {
                        when (page) {
                            Page.TONES -> TonesScreen(prefs.selectedTones, onBack = { pop() }) { tones ->
                                tones.filter { it !in prefs.selectedTones }.forEach { graph.analytics.log("tone_added", "tone" to it.id) }
                                prefs.selectedTones = tones
                                pop()
                            }
                            Page.KEYBOARDS -> KeyboardLanguagesScreen(prefs.keyboardLanguages, AppLanguage.of(prefs.appLanguage), onToggle = { kb, on ->
                                prefs.keyboardLanguages = if (on) prefs.keyboardLanguages + kb else prefs.keyboardLanguages - kb
                                if (on) { graph.analytics.log("keyboard_language_added", "language" to kb.code); lifecycleScope.launch { graph.packs.sync() } }
                            }) { pop() }
                            Page.PREMIUM -> PremiumScreen(prices, subscribed, busy, onClose = { pop() },
                                adsWatched = if (graph.ads.enabled) prefs.premiumAds else null, isAdLoading = rewardWaiting, onWatchAd = { watchForPremium() },
                                onSubscribe = { graph.billing.purchase(this@MainActivity, it) },
                                onManage = { openUrl("https://play.google.com/store/account/subscriptions?sku=${Billing.PRODUCT_ID}&package=$packageName") },
                                onRestore = { graph.billing.restore() }, onTerms = { openUrl(remote.termsUrl) }, onPrivacy = { openUrl(remote.privacyPolicyUrl) })
                            Page.LANGUAGE -> LanguageScreen(AppLanguage.of(prefs.appLanguage), onSelect = { prefs.appLanguage = it.code }) { pop() }
                        }
                    }
                }
                @Suppress("UNUSED_EXPRESSION") index
            }

            val (showUpdate, forced) = remote.update(BuildConfig.VERSION_CODE)
            if (route == Route.HOME && showUpdate && (!updateDeferred || forced)) {
                UpdateDialog(remote.latestVersionName, forced, onUpdate = { openUrl(remote.playStoreUrl) }, onLater = { updateDeferred = true })
            }
            reward?.let { amount ->
                RewardDialog(amount, graph.balance.left, remote.rewardedAdWords, rewardWaiting, onGetMore = { watchReward() }, onClose = { reward = null })
            }
            if (rewardWaiting && reward == null) AdLoadingDialog()
            alert?.let { message ->
                DialogScrim(onDismiss = { alert = null }) { AlertCard(message) { alert = null } }
            }
            Toast(toast, Modifier.align(Alignment.BottomCenter).padding(bottom = 150.dp))
        }
    }

    private fun chooseAppLanguage(language: AppLanguage) {
        val prefs = graph.prefs
        // A new install types in the app's language too (iOS: region language first).
        if (!prefs.keyboardLanguagesChosen) {
            val extra = listOfNotNull(language.keyboard, AppLanguage.forRegion(AppLanguage.deviceRegion)?.keyboard)
            prefs.keyboardLanguages = prefs.keyboardLanguages + extra
            lifecycleScope.launch { graph.packs.sync() }
        }
    }

    private fun openInputSettings() {
        runCatching { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) } }
    }

    private fun hideKeyboard() {
        val focused = currentFocus ?: return
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(focused.windowToken, 0)
        focused.clearFocus()
    }

    private fun showPicker() {
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
    }

    fun openUrl(url: String) {
        if (url.isBlank()) return
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: ActivityNotFoundException) {}
    }

    private fun rateApp() {
        val manager = ReviewManagerFactory.create(this)
        manager.requestReviewFlow().addOnCompleteListener { task ->
            if (task.isSuccessful) manager.launchReviewFlow(this, task.result)
            else openUrl(graph.remote.current.playStoreUrl)
        }
    }

    private fun shareApp() {
        val text = "Neural Key AI Keyboard: smart typing with AI rewrites and translation.\n${graph.remote.current.playStoreUrl}"
        runCatching { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share Neural Key")) }
    }

    private fun contactSupport() {
        val email = graph.remote.current.supportEmail
        val body = "\n\n—\nApp ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}), Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}"
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(email))
            putExtra(Intent.EXTRA_SUBJECT, "Neural Key Android Support")
            putExtra(Intent.EXTRA_TEXT, body)
        }
        try { startActivity(intent) } catch (_: ActivityNotFoundException) { openUrl("mailto:$email") }
    }

    companion object {
        const val EXTRA_OPEN = "open"
        const val OPEN_TONES = "tones"
        const val OPEN_KEYBOARDS = "keyboards"
        const val OPEN_PREMIUM = "premium"
        const val OPEN_REWARD = "reward"

        fun isKeyboardEnabled(context: Context): Boolean = runCatching {
            (context.getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).enabledInputMethodList.any { it.packageName == context.packageName }
        }.getOrDefault(false)

        fun isKeyboardSelected(context: Context): Boolean = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith(context.packageName + "/") == true
        }.getOrDefault(false)

        fun intent(context: Context, open: String?): Intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .apply { if (open != null) putExtra(EXTRA_OPEN, open) }
    }
}

@Composable private fun AlertCard(message: String, onOk: () -> Unit) {
    androidx.compose.foundation.layout.Column(
        Modifier.androidxClipCard().padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        androidx.compose.material3.Text(message, style = textStyle(15f, ref = 'n', lineHeight = 21f), color = AppColors.textPrimary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        VSpace(18.dp)
        Box(Modifier.pressable(onClick = onOk).padding(horizontal = 24.dp, vertical = 8.dp)) {
            androidx.compose.material3.Text("OK", style = textStyle(15f, androidx.compose.ui.text.font.FontWeight.SemiBold, 'n'), color = AppColors.royal)
        }
    }
}

@Composable private fun Modifier.androidxClipCard(): Modifier {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp)
    return this.card(shape, AppColors.groupedSurface, androidx.compose.ui.graphics.Color.White.copy(alpha = 0.08f))
}
