package com.neuralkey.aikeyboard.data

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * AdMob, only for free users and only when Remote Config turns ads on and gives an ad unit:
 * a native ad on Home, an interstitial when the menu opens (at most once per ad_interval_time),
 * and a rewarded ad that adds rewrites. Consent (UMP) is asked before the first request.
 */
class Ads(private val context: Context, private val remote: RemoteConfigRepo, private val prefs: Prefs) {
    private val initialized = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())
    private var interstitial: InterstitialAd? = null
    private var rewarded: RewardedAd? = null
    private var loadingRewarded = false
    private val _native = MutableStateFlow<NativeAd?>(null)
    val native: StateFlow<NativeAd?> = _native.asStateFlow()
    private val _nativeLoading = MutableStateFlow(false)
    val nativeLoading: StateFlow<Boolean> = _nativeLoading.asStateFlow()
    private val _rewardedWaiting = MutableStateFlow(false)
    val rewardedWaiting: StateFlow<Boolean> = _rewardedWaiting.asStateFlow()

    private val enabled: Boolean get() = remote.current.adsEnabled && !prefs.isPremium && !remote.current.isFreeMode

    /** Asks for consent if needed, then starts the SDK. Call from an Activity. */
    fun start(activity: Activity, onReady: () -> Unit = {}) {
        if (initialized.get()) { onReady(); return }
        val info = UserMessagingPlatform.getConsentInformation(activity)
        runCatching {
            info.requestConsentInfoUpdate(activity, ConsentRequestParameters.Builder().build(), {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { _ -> initSdk(onReady) }
            }, { _ -> initSdk(onReady) })
        }.onFailure { initSdk(onReady) }
    }

    private fun initSdk(onReady: () -> Unit) {
        if (!initialized.compareAndSet(false, true)) { onReady(); return }
        runCatching { MobileAds.initialize(context) { onReady() } }.onFailure { onReady() }
    }

    fun loadNative() {
        val id = remote.current.nativeAdId
        if (!enabled || id.isBlank() || !initialized.get() || _native.value != null || _nativeLoading.value) return
        _nativeLoading.value = true
        requestNative(id, 1)
    }

    /** Asks again twice when Google has no ad or a broken one, then gives up until Home is next opened. */
    private fun requestNative(id: String, attempt: Int) {
        runCatching {
            AdLoader.Builder(context, id)
                .forNativeAd { ad ->
                    if (!enabled) { ad.destroy(); return@forNativeAd }
                    _native.value?.destroy(); _native.value = ad; _nativeLoading.value = false
                }
                .withAdListener(object : AdListener() {
                    override fun onAdFailedToLoad(e: LoadAdError) {
                        Log.d(TAG, "native: ${e.code}")
                        if (attempt < 3 && _nativeLoading.value) main.postDelayed({ if (_nativeLoading.value) requestNative(id, attempt + 1) }, 2_000L * attempt)
                        else _nativeLoading.value = false
                    }
                })
                .build().loadAd(AdRequest.Builder().build())
        }.onFailure { _nativeLoading.value = false }
    }

    fun clearNative() { _nativeLoading.value = false; _native.value?.destroy(); _native.value = null }

    fun preloadInterstitial() {
        val id = remote.current.interstitialAdId
        if (!enabled || id.isBlank() || !initialized.get() || interstitial != null) return
        runCatching {
            InterstitialAd.load(context, id, AdRequest.Builder().build(), object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) { interstitial = ad }
                override fun onAdFailedToLoad(e: LoadAdError) { interstitial = null }
            })
        }
    }

    /** Shows the interstitial when one is ready and the interval has passed; [then] runs either way. */
    fun showInterstitial(activity: Activity, then: () -> Unit) {
        val ad = interstitial
        val intervalMs = remote.current.adIntervalSeconds * 1000L
        val now = SystemClock.elapsedRealtime()
        if (!enabled || ad == null || (prefs.lastInterstitialAt != 0L && now - prefs.lastInterstitialAt < intervalMs && now >= prefs.lastInterstitialAt)) {
            then(); preloadInterstitial(); return
        }
        interstitial = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() { prefs.lastInterstitialAt = SystemClock.elapsedRealtime(); then(); preloadInterstitial() }
            override fun onAdFailedToShowFullScreenContent(e: com.google.android.gms.ads.AdError) { then(); preloadInterstitial() }
        }
        runCatching { ad.show(activity) }.onFailure { then() }
    }

    fun preloadRewarded(onLoaded: (() -> Unit)? = null, onFailed: (() -> Unit)? = null) {
        val id = remote.current.rewardedAdId
        if (id.isBlank() || !initialized.get()) { onFailed?.invoke(); return }
        if (rewarded != null) { onLoaded?.invoke(); return }
        if (loadingRewarded) return
        loadingRewarded = true
        runCatching {
            RewardedAd.load(context, id, AdRequest.Builder().build(), object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) { loadingRewarded = false; rewarded = ad; onLoaded?.invoke() }
                override fun onAdFailedToLoad(e: LoadAdError) { loadingRewarded = false; rewarded = null; onFailed?.invoke() }
            })
        }.onFailure { loadingRewarded = false; onFailed?.invoke() }
    }

    sealed class RewardOutcome { data class Rewarded(val amount: Int) : RewardOutcome(); object ClosedEarly : RewardOutcome(); object Unavailable : RewardOutcome() }

    /** Shows a rewarded ad (waiting up to a few seconds for one to load) and adds rewrites when earned. */
    fun showRewarded(activity: Activity, balance: RewriteBalance, done: (RewardOutcome) -> Unit) {
        fun present(ad: RewardedAd) {
            rewarded = null
            var earned = 0
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() {
                    done(if (earned > 0) RewardOutcome.Rewarded(earned) else RewardOutcome.ClosedEarly); preloadRewarded()
                }
                override fun onAdFailedToShowFullScreenContent(e: com.google.android.gms.ads.AdError) { done(RewardOutcome.Unavailable) }
            }
            runCatching { ad.show(activity) { earned = balance.addReward() } }.onFailure { done(RewardOutcome.Unavailable) }
        }
        rewarded?.let { present(it); return }
        _rewardedWaiting.value = true
        val gaveUp = AtomicBoolean(false)
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val timeout = Runnable { if (gaveUp.compareAndSet(false, true)) { _rewardedWaiting.value = false; done(RewardOutcome.Unavailable) } }
        handler.postDelayed(timeout, 8_000)
        val start = { initSdk {} }
        if (!initialized.get()) start()
        preloadRewarded(onLoaded = {
            handler.post {
                handler.removeCallbacks(timeout)
                if (gaveUp.compareAndSet(false, true)) { _rewardedWaiting.value = false; rewarded?.let(::present) ?: done(RewardOutcome.Unavailable) }
            }
        }, onFailed = {
            handler.post { handler.removeCallbacks(timeout); if (gaveUp.compareAndSet(false, true)) { _rewardedWaiting.value = false; done(RewardOutcome.Unavailable) } }
        })
    }

    companion object { private const val TAG = "Ads" }
}
