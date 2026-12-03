package com.bawa.wallet.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-M41: the wallet store's JSON shape. Pure encode/decode, so
 * these run on plain JVM tests without Robolectric — the
 * SharedPreferences half is exercised through the ViewModel's fake
 * store, and the real store is a thin wrapper over these two
 * functions.
 */
class WalletStoreTest {

    @Test
    fun roundTripsWallets() {
        val wallets = listOf(
            StoredWallet(chain = "eth", xpub = "xpub6Test", label = "My ETH"),
            StoredWallet(chain = "btc", xpub = "zpub6Test", label = "Savings"),
        )
        val decoded = decodeStoredWallets(encodeStoredWallets(wallets))
        assertEquals(wallets, decoded)
    }

    @Test
    fun emptyListEncodesAndDecodes() {
        assertEquals(emptyList<StoredWallet>(), decodeStoredWallets(encodeStoredWallets(emptyList())))
        assertEquals(emptyList<StoredWallet>(), decodeStoredWallets(null))
        assertEquals(emptyList<StoredWallet>(), decodeStoredWallets(""))
        assertEquals(emptyList<StoredWallet>(), decodeStoredWallets("   "))
    }

    @Test
    fun malformedJsonDecodesToEmpty() {
        for (bad in listOf(
            "not json",
            "{",
            "[{\"chain\": \"eth\"",
            "[1, 2, 3]",
            "{\"chain\": \"eth\"}",
        )) {
            assertEquals("expected empty: $bad", emptyList<StoredWallet>(), decodeStoredWallets(bad))
        }
    }

    @Test
    fun unknownFieldsAreIgnored() {
        val decoded = decodeStoredWallets(
            "[{\"chain\": \"eth\", \"xpub\": \"xpub6Test\", \"label\": \"L\", \"future\": 1}]",
        )
        assertEquals(
            listOf(StoredWallet(chain = "eth", xpub = "xpub6Test", label = "L")),
            decoded,
        )
    }

    @Test
    fun labelsWithQuotesAndUnicodeRoundTrip() {
        val wallets = listOf(
            StoredWallet(chain = "eth", xpub = "xpub6Test", label = "My \"quoted\" wallet — café"),
        )
        assertEquals(wallets, decodeStoredWallets(encodeStoredWallets(wallets)))
    }
}
