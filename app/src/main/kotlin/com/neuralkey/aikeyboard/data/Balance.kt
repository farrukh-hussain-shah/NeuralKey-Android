package com.neuralkey.aikeyboard.data

/**
 * Rewrites left: starts at initial_free_words, Improve costs 3, Translate 1, a rewarded ad adds
 * rewarded_ad_words. Premium or free mode: unlimited (iOS RewriteBalance).
 */
class RewriteBalance(private val prefs: Prefs, private val remote: RemoteConfigRepo) {
    val isUnlimited: Boolean get() = prefs.isPremium || remote.current.isFreeMode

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
}
