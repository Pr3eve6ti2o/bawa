package com.bawa.wallet.data

import com.bawa.wallet.core.Chain
import com.bawa.wallet.core.DerivedAddress
import com.bawa.wallet.core.Fixtures
import com.bawa.wallet.core.FrozenPayload
import com.bawa.wallet.core.PublicWallet
import com.bawa.wallet.core.TonConfig
import com.bawa.wallet.core.WalletEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** CoreAddressDeriver: a passed gate is cached, a failed gate is retried after the interval (L-18). */
class AddressDeriverTest {

    private class FakeEngine(
        private val gateResults: ArrayDeque<Result<List<Fixtures.FixtureCheck>>>,
        private val derivedAddress: String = "bc1qtestaddress",
    ) : WalletEngine {
        var gateRuns = 0

        override fun runFixtureGate(): Result<List<Fixtures.FixtureCheck>> {
            gateRuns++
            return gateResults.removeFirstOrNull()
                ?: Result.failure(IllegalStateException("no gate result scripted"))
        }

        override val gatePassed: Boolean get() = gateRuns > 0

        override fun createWallet(tonConfig: TonConfig, onPhrase: (List<String>) -> Unit): Result<PublicWallet> =
            Result.failure(UnsupportedOperationException("not used here"))

        override fun unlockWallet(walletId: String, mnemonicWords: List<String>): Result<Unit> =
            Result.failure(UnsupportedOperationException("not used here"))

        override fun lockWallet(walletId: String) = Unit

        override fun previewImport(mnemonicWords: List<String>, passphrase: String): Result<PublicWallet> =
            Result.failure(UnsupportedOperationException("not used here"))

        override fun deriveAddress(chain: Chain, xpub: String, index: Int): Result<DerivedAddress> =
            Result.success(DerivedAddress(chain, index, derivedAddress, "m/84'/0'/0'/0/$index"))

        override fun tonDepositAddress(walletId: String): Result<String> =
            Result.failure(UnsupportedOperationException("not used here"))

        override fun signFrozenPayload(payload: FrozenPayload): Result<ByteArray> =
            Result.failure(UnsupportedOperationException("not used here"))
    }

    private fun gateOk() = Result.success(emptyList<Fixtures.FixtureCheck>())
    private fun gateFail() = Result.failure<List<Fixtures.FixtureCheck>>(IllegalStateException("gate failed"))

    @Test
    fun passedGateRunsOnce() {
        val engine = FakeEngine(ArrayDeque(listOf(gateOk())))
        val deriver = CoreAddressDeriver(engine, gateRetryAfterMs = 60_000L)
        val first = deriver.deriveAddress(Chain.BTC, "zpub-test", 0)
        assertTrue(first is DerivedAddressResult.Available)
        val second = deriver.deriveAddress(Chain.BTC, "zpub-test", 0)
        assertTrue(second is DerivedAddressResult.Available)
        assertEquals(1, engine.gateRuns)
    }

    @Test
    fun failedGateIsRetriedAfterTheInterval() {
        val engine = FakeEngine(ArrayDeque(listOf(gateFail(), gateOk())))
        val deriver = CoreAddressDeriver(engine, gateRetryAfterMs = 0L)
        val first = deriver.deriveAddress(Chain.BTC, "zpub-test", 0)
        assertTrue(first is DerivedAddressResult.Unavailable)
        val second = deriver.deriveAddress(Chain.BTC, "zpub-test", 0)
        assertTrue(second is DerivedAddressResult.Available)
        assertEquals(2, engine.gateRuns)
    }

    @Test
    fun failedGateIsNotRetriedWithinTheInterval() {
        val engine = FakeEngine(ArrayDeque(listOf(gateFail(), gateOk())))
        val deriver = CoreAddressDeriver(engine, gateRetryAfterMs = 60_000L)
        assertTrue(deriver.deriveAddress(Chain.BTC, "zpub-test", 0) is DerivedAddressResult.Unavailable)
        assertTrue(deriver.deriveAddress(Chain.BTC, "zpub-test", 0) is DerivedAddressResult.Unavailable)
        assertEquals(1, engine.gateRuns)
    }
}
