package com.getbeamlink.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/*
 * 개발 후원
 *
 * 변경 전 정책 - 앱에 결제가 없었다.
 * 변경 후 정책 - 설정에서 Google Play 로 개발을 후원할 수 있다. 원하면 여러 번 낼 수 있게 결제마다 바로 소비한다. 후원해도
 *   열리는 기능은 없고 모든 기능은 그대로 무료다. Play 에서 가격을 받지 못하면 설정에 아무것도 보이지 않는다.
 * 변경 이유 - 무료로 쓰면서 개발을 응원하고 싶은 사람에게 길을 연다.
 * 영향 범위 - 설정의 후원 카드. Play 에는 설정을 열 때와, 끝나지 않은 후원이 남아 있을 때 앱을 켜면 연결한다.
 */
class Sponsor private constructor(context: Context) {
    enum class Outcome { THANKS, PENDING, FAILED }

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val client = BillingClient.newBuilder(context)
        .setListener { result, purchases -> onPurchases(result, purchases.orEmpty()) }
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    private val _product = MutableStateFlow<ProductDetails?>(null)
    private val _price = MutableStateFlow<String?>(null)

    /** As Play writes it for this account; null until Play offers the product. */
    val price: StateFlow<String?> = _price.asStateFlow()

    private val _outcomes = MutableSharedFlow<Outcome>(extraBufferCapacity = 4)
    val outcomes: SharedFlow<Outcome> = _outcomes.asSharedFlow()

    private var connecting = false

    /** Settings opened: learn the price and finish what was left open. */
    @Synchronized
    fun load() {
        if (client.isReady) {
            if (_price.value == null) queryProduct()
            if (prefs.getBoolean(KEY_OPEN, false)) finishOpenPurchases()
            return
        }
        if (connecting) return
        connecting = true
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                connecting = false
                if (result.responseCode != BillingResponseCode.OK) return
                queryProduct()
                finishOpenPurchases()
            }

            override fun onBillingServiceDisconnected() {
                connecting = false
            }
        })
    }

    /** Play refunds a purchase that is not finished within three days: do it even if settings stay closed. */
    fun finishAtStart() {
        if (prefs.getBoolean(KEY_OPEN, false)) load()
    }

    fun launch(activity: Activity) {
        val product = _product.value ?: return
        prefs.edit().putBoolean(KEY_OPEN, true).apply()
        val result = client.launchBillingFlow(
            activity,
            BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(
                    listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(product).build()),
                )
                .build(),
        )
        if (result.responseCode != BillingResponseCode.OK) _outcomes.tryEmit(Outcome.FAILED)
    }

    private fun queryProduct() {
        val wanted = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(PRODUCT_ID)
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(listOf(wanted)).build()) { result, found ->
            if (result.responseCode != BillingResponseCode.OK) return@queryProductDetailsAsync
            val product = found.productDetailsList.firstOrNull { it.productId == PRODUCT_ID }
            _product.value = product
            _price.value = product?.oneTimePurchaseOfferDetails?.formattedPrice
        }
    }

    private fun finishOpenPurchases() {
        client.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(),
        ) { result, purchases ->
            if (result.responseCode != BillingResponseCode.OK) return@queryPurchasesAsync
            val (paid, waiting) = ours(purchases)
            if (paid.isEmpty() && waiting.isEmpty()) prefs.edit().putBoolean(KEY_OPEN, false).apply()
            paid.forEach { consume(it) }
        }
    }

    private fun onPurchases(result: BillingResult, purchases: List<Purchase>) {
        when (result.responseCode) {
            BillingResponseCode.OK -> {
                val (paid, waiting) = ours(purchases)
                paid.forEach { consume(it) }
                if (waiting.isNotEmpty()) _outcomes.tryEmit(Outcome.PENDING)
            }
            BillingResponseCode.USER_CANCELED -> prefs.edit().putBoolean(KEY_OPEN, false).apply()
            // One from before was never finished: finish it, and the next press buys again.
            BillingResponseCode.ITEM_ALREADY_OWNED -> finishOpenPurchases()
            else -> _outcomes.tryEmit(Outcome.FAILED)
        }
    }

    /** Consuming both confirms the purchase and lets the same account sponsor again. */
    private fun consume(purchase: Purchase) {
        client.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()) { result, _ ->
            // Left open it is tried again at the next start.
            if (result.responseCode != BillingResponseCode.OK) return@consumeAsync
            prefs.edit().putBoolean(KEY_OPEN, false).apply()
            _outcomes.tryEmit(Outcome.THANKS)
        }
    }

    companion object {
        /** The one-time product in Play Console. */
        const val PRODUCT_ID = "beamlink_sponsor"
        private const val PREFS = "beamlink_sponsor"
        private const val KEY_OPEN = "open"

        @Volatile
        private var instance: Sponsor? = null

        fun get(context: Context): Sponsor =
            instance ?: synchronized(this) { instance ?: Sponsor(context.applicationContext).also { instance = it } }

        /** This product's purchases: (paid for, still waiting for the payment). */
        internal fun ours(purchases: List<Purchase>): Pair<List<Purchase>, List<Purchase>> {
            val own = purchases.filter { PRODUCT_ID in it.products }
            return own.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED } to
                own.filter { it.purchaseState == Purchase.PurchaseState.PENDING }
        }
    }
}
