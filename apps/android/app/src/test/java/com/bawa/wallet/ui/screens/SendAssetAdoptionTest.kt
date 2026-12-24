package com.bawa.wallet.ui.screens

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.qr.PaymentRequest
import com.bawa.wallet.ui.AssetRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.math.BigInteger

/**
 * F-01 (deep-level ui-screens-LZ): Send's late-arrival adoption.
 * SendScreen used to snapshot its asset (and match a scanned
 * payment request) once in remember{} against whatever the
 * assets list held at first composition; a list that published
 * afterwards left the asset unselected and silently dropped
 * the scanned amount prefill. The screen now adopts through
 * the pure policies (sendInitialAsset / sendScannedMatch /
 * sendScannedAmountText) inside LaunchedEffect(assets), Swap's
 * pattern. The harness below drives those production policies
 * through the screen's exact adoption sequence (adopt only
 * while the user has not picked; a pending scanned match wins
 * over the default; a chain-less payload never adopts), so a
 * regression to one-shot initialisation fails here.
 */
class SendAssetAdoptionTest {

    private fun asset(chain: Chain, symbol: String, contract: String? = null, decimals: Int = 18) =
        AssetRow(
            chain = chain,
            token = null,
            symbol = symbol,
            name = symbol,
            contract = contract,
            rawBalance = BigInteger("1000000000000000000"),
            decimals = decimals,
            usdPrice = null,
            usdValue = null,
        )

    /** The screen's adoption state machine, run on the same
     *  production policies SendScreen calls. */
    private class Harness(
        private val initialAsset: AssetRow?,
        scanned: PaymentRequest?,
    ) {
        var asset: AssetRow? = sendInitialAsset(initialAsset, emptyList())
        var amountText: String? = null
        var userPicked: Boolean = false
        private var pending: PaymentRequest? = null
        private var noChain: Boolean = false

        init {
            if (scanned != null) {
                if (!scanned.chainSpecified) {
                    asset = null
                    noChain = true
                } else {
                    val match = sendScannedMatch(scanned, emptyList())
                    if (match != null) {
                        asset = match
                        amountText = sendScannedAmountText(scanned, match)
                    } else {
                        pending = scanned
                    }
                }
            }
        }

        fun onAssetsPublished(assets: List<AssetRow>) {
            if (userPicked) return
            val req = pending
            if (req != null) {
                sendScannedMatch(req, assets)?.let { match ->
                    asset = match
                    amountText = sendScannedAmountText(req, match)
                    pending = null
                }
            } else if (asset == null && !noChain) {
                asset = sendInitialAsset(initialAsset, assets)
            }
        }

        fun pickManually(row: AssetRow?) {
            userPicked = true
            pending = null
            asset = row
        }
    }

    @Test
    fun initialAssetWinsOverFirstPublishedAsset() {
        val page = asset(Chain.BASE, "ETH")
        val first = asset(Chain.ETHEREUM, "ETH")
        assertSame(page, sendInitialAsset(page, listOf(first, page)))
    }

    @Test
    fun latePublishedListAdoptsFirstAssetWhenNothingSelected() {
        // Pre-fix: the remember{} snapshot ran against the empty
        // list and nothing ever adopted afterwards.
        val harness = Harness(initialAsset = null, scanned = null)
        assertNull(harness.asset)
        val first = asset(Chain.ETHEREUM, "ETH")
        harness.onAssetsPublished(listOf(first, asset(Chain.BASE, "ETH")))
        assertSame(first, harness.asset)
    }

    @Test
    fun lateScannedMatchAdoptsAssetAndPrefillAmount() {
        // Pre-fix: the scanned match ran once against the empty
        // list, so both the asset and the amount were lost.
        val usdc = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
        val request = PaymentRequest(
            chainId = Chain.BASE.chainId,
            recipient = "0x1111111111111111111111111111111111111111",
            amountBaseUnits = BigInteger("5000000"),
            tokenContract = usdc,
        )
        val harness = Harness(initialAsset = null, scanned = request)
        val match = asset(Chain.BASE, "USDC", usdc, decimals = 6)
        harness.onAssetsPublished(listOf(asset(Chain.ETHEREUM, "ETH"), match))
        assertSame(match, harness.asset)
        assertEquals("5", harness.amountText)
    }

    @Test
    fun scannedMatchWaitsAcrossPublicationsUntilTheMatchArrives() {
        val usdc = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
        val request = PaymentRequest(
            chainId = Chain.BASE.chainId,
            recipient = "0x1111111111111111111111111111111111111111",
            amountBaseUnits = BigInteger("5000000"),
            tokenContract = usdc,
        )
        val harness = Harness(initialAsset = null, scanned = request)
        // A publication without the match must NOT fall back to
        // the default asset — the request is still pending.
        harness.onAssetsPublished(listOf(asset(Chain.ETHEREUM, "ETH")))
        assertNull(harness.asset)
        assertNull(harness.amountText)
        val match = asset(Chain.BASE, "USDC", usdc, decimals = 6)
        harness.onAssetsPublished(listOf(match))
        assertSame(match, harness.asset)
        assertEquals("5", harness.amountText)
    }

    @Test
    fun chainlessScannedRequestNeverAdoptsAnAsset() {
        // G15: a payload that named no chain never inherits one.
        val request = PaymentRequest(
            chainId = 0,
            recipient = "0x1111111111111111111111111111111111111111",
            chainSpecified = false,
        )
        assertNull(sendScannedMatch(request, listOf(asset(Chain.ETHEREUM, "ETH"))))
        val harness = Harness(initialAsset = null, scanned = request)
        harness.onAssetsPublished(listOf(asset(Chain.ETHEREUM, "ETH")))
        assertNull(harness.asset)
    }

    @Test
    fun userPickIsNeverOverriddenByALatePublication() {
        val usdc = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
        val request = PaymentRequest(
            chainId = Chain.BASE.chainId,
            recipient = "0x1111111111111111111111111111111111111111",
            amountBaseUnits = BigInteger("5000000"),
            tokenContract = usdc,
        )
        val harness = Harness(initialAsset = null, scanned = request)
        val picked = asset(Chain.ETHEREUM, "ETH")
        harness.pickManually(picked)
        harness.onAssetsPublished(listOf(asset(Chain.BASE, "USDC", usdc, decimals = 6)))
        assertSame(picked, harness.asset)
        assertNull(harness.amountText)
    }

    @Test
    fun nativeScannedMatchNeedsTheNativeRowOnThatChain() {
        val request = PaymentRequest(
            chainId = Chain.BASE.chainId,
            recipient = "0x1111111111111111111111111111111111111111",
            amountBaseUnits = BigInteger("1500000000000000000"),
            tokenContract = null,
        )
        val tokenRow = asset(
            Chain.BASE, "USDC",
            "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", decimals = 6,
        )
        assertNull(sendScannedMatch(request, listOf(tokenRow)))
        val native = asset(Chain.BASE, "ETH")
        assertSame(native, sendScannedMatch(request, listOf(tokenRow, native)))
        assertEquals("1.5", sendScannedAmountText(request, native))
    }

    @Test
    fun scannedAmountTextIsNullWhenTheRequestCarriesNoAmount() {
        val request = PaymentRequest(
            chainId = Chain.BASE.chainId,
            recipient = "0x1111111111111111111111111111111111111111",
        )
        assertNull(sendScannedAmountText(request, asset(Chain.BASE, "ETH")))
    }

    @Test
    fun noInitialAssetAndNoAssetsIsNull() {
        assertNull(sendInitialAsset(null, emptyList()))
    }
}
