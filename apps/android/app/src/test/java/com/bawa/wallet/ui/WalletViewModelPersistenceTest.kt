package com.bawa.wallet.ui

import com.bawa.wallet.core.Chain
import com.bawa.wallet.core.ValidationResult
import com.bawa.wallet.data.StoredWallet
import com.bawa.wallet.data.WalletStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-M41: imported wallets persist across restarts. The store is a
 * fake in-memory implementation — the production store is
 * SharedPreferences over the same interface, and its JSON shape is
 * covered by WalletStoreTest. Fixture xpubs are the same public
 * test vectors WalletViewModelTest uses.
 */
class WalletViewModelPersistenceTest {

    private val ethXpub =
        "xpub6BsRBaXawwf5vGydzpBSDXrQJ5rZKrZQGPTWkXRTWXz1KZ11D8TixEwX3uBWHwZE1DzQJuyLT9hgZcp4bFKfYNCx5cYCYBQqP5jbxcVQumc"
    private val btcZpub =
        "zpub6rNUNtxSa9Gxvm4Bdxf1MPMwrvkzwDx6vP96Hkzw3jiQKdg3fhXBStxjn12YixQB8h88B3RMSRscRstf9AEVaYr3MAqVBEWBDuEJU4PGaT9"

    private class FakeWalletStore(
        initial: List<StoredWallet> = emptyList(),
    ) : WalletStore {
        var stored: List<StoredWallet> = initial
        override fun load(): List<StoredWallet> = stored
        override fun save(wallets: List<StoredWallet>) {
            stored = wallets
        }
    }

    @Test
    fun restoresStoredWalletsOnConstruction() {
        val store = FakeWalletStore(
            listOf(
                StoredWallet(chain = "eth", xpub = ethXpub, label = "My ETH"),
                StoredWallet(chain = "btc", xpub = btcZpub, label = "Savings"),
            ),
        )
        val vm = WalletViewModel(walletStore = store)

        assertEquals(ethXpub, vm.wallets.value[Chain.ETH]?.xpub)
        assertEquals("My ETH", vm.wallets.value[Chain.ETH]?.label)
        assertEquals(UiState.Ready, vm.uiState.value[Chain.ETH])
        assertEquals(btcZpub, vm.wallets.value[Chain.BTC]?.xpub)
        assertEquals(UiState.Ready, vm.uiState.value[Chain.BTC])
    }

    @Test
    fun skipsStoredWalletsThatNoLongerValidate() {
        val store = FakeWalletStore(
            listOf(
                StoredWallet(chain = "eth", xpub = "xpub6Bad", label = "Bad key"),
                StoredWallet(chain = "nope", xpub = ethXpub, label = "Unknown chain"),
                StoredWallet(chain = "eth", xpub = ethXpub, label = "x".repeat(41)),
                StoredWallet(chain = "eth", xpub = ethXpub, label = "Good"),
            ),
        )
        val vm = WalletViewModel(walletStore = store)

        assertEquals("Good", vm.wallets.value[Chain.ETH]?.label)
        assertEquals(ethXpub, vm.wallets.value[Chain.ETH]?.xpub)
        assertNull(vm.wallets.value[Chain.BTC])
    }

    @Test
    fun addWalletPersistsAndRemoveWalletDropsIt() {
        val store = FakeWalletStore()
        val vm = WalletViewModel(walletStore = store)

        assertEquals(ValidationResult.Valid, vm.addWallet(Chain.ETH, ethXpub, "My ETH"))
        assertEquals(
            listOf(StoredWallet(chain = "eth", xpub = ethXpub, label = "My ETH")),
            store.stored,
        )
        vm.addWallet(Chain.BTC, btcZpub, "Savings")
        assertEquals(2, store.stored.size)

        vm.removeWallet(Chain.ETH)
        assertEquals(
            listOf(StoredWallet(chain = "btc", xpub = btcZpub, label = "Savings")),
            store.stored,
        )
        assertNull(vm.wallets.value[Chain.ETH])
    }

    @Test
    fun reAddingAChainReplacesTheStoredWallet() {
        val store = FakeWalletStore()
        val vm = WalletViewModel(walletStore = store)

        vm.addWallet(Chain.ETH, ethXpub, "First")
        vm.addWallet(Chain.ETH, ethXpub, "Second")

        assertEquals(
            listOf(StoredWallet(chain = "eth", xpub = ethXpub, label = "Second")),
            store.stored,
        )
    }

    @Test
    fun aFailingStoreNeverFailsAnImport() {
        val store = object : WalletStore {
            override fun load(): List<StoredWallet> = throw IllegalStateException("no storage")
            override fun save(wallets: List<StoredWallet>) {
                throw IllegalStateException("no storage")
            }
        }
        val vm = WalletViewModel(walletStore = store)

        assertEquals(ValidationResult.Valid, vm.addWallet(Chain.ETH, ethXpub, "My ETH"))
        assertEquals(ethXpub, vm.wallets.value[Chain.ETH]?.xpub)
    }

    @Test
    fun aSecondViewModelRestoresWhatTheFirstPersisted() {
        // The restart: a fresh ViewModel over the same store sees the
        // wallets the previous one saved.
        val store = FakeWalletStore()
        val first = WalletViewModel(walletStore = store)
        first.addWallet(Chain.ETH, ethXpub, "My ETH")

        val second = WalletViewModel(walletStore = store)
        assertEquals(ethXpub, second.wallets.value[Chain.ETH]?.xpub)
        assertEquals("My ETH", second.wallets.value[Chain.ETH]?.label)
        assertEquals(UiState.Ready, second.uiState.value[Chain.ETH])
    }
}
