package com.neuralkey.aikeyboard.data

import android.app.Activity
import android.content.Context
import android.util.Log
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

enum class PremiumPlan(val basePlanId: String, val title: String, val unit: String, val fallbackPrice: String, val weeks: Double, val trialDays: Int) {
    WEEKLY("weekly", "Weekly", "week", "$2.99", 1.0, 3),
    MONTHLY("monthly", "Monthly", "month", "$5.99", 52.0 / 12, 7),
    YEARLY("yearly", "Yearly", "year", "$19.99", 52.0, 7),
}

data class PlanPrice(val formatted: String, val micros: Long, val hasFreeTrial: Boolean, val trialText: String?)

/** Play Billing: one subscription (neural_key_premium) with weekly, monthly and yearly base plans. */
class Billing(context: Context, private val prefs: Prefs) {
    sealed class Event { object Purchased : Event(); object Pending : Event(); data class Failed(val message: String) : Event(); object Restored : Event(); object NothingToRestore : Event() }

    private val _isPremium = MutableStateFlow(prefs.isPremium)
    val isPremium: StateFlow<Boolean> = _isPremium.asStateFlow()
    private val _prices = MutableStateFlow<Map<PremiumPlan, PlanPrice>>(emptyMap())
    val prices: StateFlow<Map<PremiumPlan, PlanPrice>> = _prices.asStateFlow()
    private val _events = MutableSharedFlow<Event>(extraBufferCapacity = 4)
    val events: SharedFlow<Event> = _events.asSharedFlow()
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private var details: ProductDetails? = null
    private var connected = false
    private val pending = ArrayDeque<() -> Unit>()
    private var restoreRequested = false

    private val listener = PurchasesUpdatedListener { result, purchases ->
        _busy.value = false
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> purchases?.forEach { handle(it, fromFlow = true) }
            BillingClient.BillingResponseCode.USER_CANCELED -> {}
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> refreshPurchases()
            else -> _events.tryEmit(Event.Failed(result.debugMessage.ifBlank { "The purchase could not be completed." }))
        }
    }

    private val client: BillingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener(listener)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    fun start() {
        if (connected) return
        runCatching {
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    if (result.responseCode != BillingClient.BillingResponseCode.OK) return
                    connected = true
                    loadProducts()
                    refreshPurchases()
                    while (pending.isNotEmpty()) pending.removeFirst().invoke()
                }
                override fun onBillingServiceDisconnected() { connected = false }
            })
        }.onFailure { Log.w(TAG, "billing unavailable") }
    }

    private fun whenConnected(action: () -> Unit) { if (connected) action() else { pending.addLast(action); start() } }

    private fun loadProducts() {
        val params = QueryProductDetailsParams.newBuilder().setProductList(listOf(
            QueryProductDetailsParams.Product.newBuilder().setProductId(PRODUCT_ID).setProductType(BillingClient.ProductType.SUBS).build(),
        )).build()
        client.queryProductDetailsAsync(params) { result, list ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) return@queryProductDetailsAsync
            val product = list.productDetailsList.firstOrNull() ?: return@queryProductDetailsAsync
            details = product
            _prices.value = PremiumPlan.entries.mapNotNull { plan ->
                val offers = product.subscriptionOfferDetails?.filter { it.basePlanId == plan.basePlanId }.orEmpty()
                val base = offers.firstOrNull { it.offerId == null } ?: offers.firstOrNull() ?: return@mapNotNull null
                val recurring = base.pricingPhases.pricingPhaseList.last()
                val trialOffer = offers.firstOrNull { o -> o.pricingPhases.pricingPhaseList.any { it.priceAmountMicros == 0L } }
                val trialPhase = trialOffer?.pricingPhases?.pricingPhaseList?.firstOrNull { it.priceAmountMicros == 0L }
                plan to PlanPrice(recurring.formattedPrice, recurring.priceAmountMicros, trialPhase != null, trialPhase?.billingPeriod?.let(::periodText))
            }.toMap()
        }
    }

    fun purchase(activity: Activity, plan: PremiumPlan) = whenConnected {
        val product = details ?: run { _events.tryEmit(Event.Failed("Prices are still loading. Please try again in a moment.")); return@whenConnected }
        val offers = product.subscriptionOfferDetails?.filter { it.basePlanId == plan.basePlanId }.orEmpty()
        val offer = offers.firstOrNull { it.offerId != null } ?: offers.firstOrNull()
            ?: run { _events.tryEmit(Event.Failed("This plan is not available right now.")); return@whenConnected }
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(
            BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(product).setOfferToken(offer.offerToken).build(),
        )).build()
        _busy.value = true
        val result = client.launchBillingFlow(activity, params)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            _busy.value = false
            _events.tryEmit(Event.Failed(result.debugMessage.ifBlank { "The purchase could not start." }))
        }
    }

    fun restore() { restoreRequested = true; whenConnected { refreshPurchases() } }

    fun refreshPurchases() {
        if (!connected) return
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()) { result, purchases ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) return@queryPurchasesAsync
            val active = purchases.any { PRODUCT_ID in it.products && it.purchaseState == Purchase.PurchaseState.PURCHASED }
            setPremium(active)
            purchases.forEach { handle(it, fromFlow = false) }
            if (restoreRequested) {
                restoreRequested = false
                _events.tryEmit(if (active) Event.Restored else Event.NothingToRestore)
            }
        }
    }

    private fun handle(purchase: Purchase, fromFlow: Boolean) {
        if (PRODUCT_ID !in purchase.products) return
        when (purchase.purchaseState) {
            Purchase.PurchaseState.PENDING -> if (fromFlow) _events.tryEmit(Event.Pending)
            Purchase.PurchaseState.PURCHASED -> {
                setPremium(true)
                if (fromFlow) _events.tryEmit(Event.Purchased)
                if (!purchase.isAcknowledged) {
                    client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()) {}
                }
            }
            else -> {}
        }
    }

    private fun setPremium(value: Boolean) { _isPremium.value = value; prefs.isPremium = value }

    companion object {
        private const val TAG = "Billing"
        const val PRODUCT_ID = "neural_key_premium"

        /** ISO 8601 period (P3D, P1W, P1M) as "3 days" / "1 month". */
        fun periodText(iso: String): String {
            val m = Regex("P(\\d+)([DWMY])").find(iso) ?: return iso
            val n = m.groupValues[1].toInt()
            return when (m.groupValues[2]) {
                "D" -> "$n day${if (n == 1) "" else "s"}"
                "W" -> "${n * 7} days"
                "M" -> "$n month${if (n == 1) "" else "s"}"
                else -> "$n year${if (n == 1) "" else "s"}"
            }
        }
    }
}
