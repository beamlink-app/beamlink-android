package com.getbeamlink.billing

import com.android.billingclient.api.Purchase
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SponsorTest {
    private fun purchase(token: String, product: String = Sponsor.PRODUCT_ID, pending: Boolean = false) = Purchase(
        """{"productIds":["$product"],"purchaseToken":"$token","purchaseState":${if (pending) 4 else 0}}""",
        "signature",
    )

    @Test
    fun onlyPaidPurchasesOfThisProductAreFinished() {
        val (paid, waiting) = Sponsor.ours(listOf(purchase("a"), purchase("b", pending = true), purchase("c", product = "other")))
        assertEquals(listOf("a"), paid.map { it.purchaseToken })
        assertEquals(listOf("b"), waiting.map { it.purchaseToken })
    }
}
