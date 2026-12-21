package com.neuralkey.aikeyboard.data

/**
 * Rewrites left: starts at initial_free_words, Improve costs 3, Translate 1, a rewarded ad adds
 * rewarded_ad_words. Premium or free mode: unlimited (iOS RewriteBalance).
 */
class RewriteBalance(private val prefs: Prefs, private val remote: RemoteConfigRepo) {
    val isUnlimited: Boolean get() = prefs.hasPremium || remote.current.isFreeMode

    val left: Int
        get() {
            if (prefs.balance < 0) prefs.balance = remote.current.initialFreeWords
            return prefs.balance
        }

    fun canSpend(cost: Int): Boolean = isUnlimited || left >= cost

    /** Takes [cost] after the AI answered. */
    fun spend(cost: Int) { if (!isUnlimited) prefs.balance = (left - cost).coerceAtLeast(0) }

    fun addReward(): Int {
        val amount = remote.current.rewardedAdWords
        prefs.balance = left + amount
        return amount
    }

    /** Counts an ad watched on the Premium screen; the last one starts a week of Premium. True when it starts. */
    fun addPremiumAd(): Boolean {
        val watched = prefs.premiumAds + 1
        if (watched < PREMIUM_ADS) { prefs.premiumAds = watched; return false }
        prefs.premiumAds = 0
        prefs.adPremiumUntil = System.currentTimeMillis() + PREMIUM_DAYS * 24L * 60 * 60 * 1000
        return true
    }

    companion object {
        const val PREMIUM_ADS = 5
        const val PREMIUM_DAYS = 7
    }
}
