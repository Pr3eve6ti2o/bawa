package com.bawa.wallet.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bundled export parses and matches the Step 1 counts.
 * Reads the asset copies the app ships (src/main/assets/registry/),
 * so a broken copy fails the build here, not on a phone.
 */
class RegistryParsingTest {

    private fun registry(): ChainRegistry =
        ChainRegistry.load(File("src/main/assets/registry/chains.json").readText())

    @Test
    fun exportCountsMatchStep1() {
        val registry = registry()
        assertEquals(1, registry.version)
        assertEquals(87, registry.allChains.size)
        assertEquals(4, registry.testnets.size)
        assertEquals(174, registry.allChains.sumOf { it.rpcEndpoints.size })
        assertEquals(87, registry.allChains.map { it.id }.toSet().size)
    }

    @Test
    fun exportIsNotDirty() {
        val registry = registry()
        // Phase 4 merge (2026-12-01): stamp moved from the Phase 1 stamp
        // 56e5dfab — Lane 4A (3A F9) corrected the Filecoin f1 pattern in
        // chains.ts and the export was regenerated at the merge.
        // Phase 11 Lane A regen (2026-12-01): stamp moved to a52e126d —
        // Phase 8 commit 8B touched a registry data source; export regenerated.
        // DA programme regen (2026-12-02): stamp moved to 4619c09c — the
        // DA-012 comment and Group A source changes (address-codecs,
        // boundary, coin-type-keys, watch-only-families) moved the source
        // stamp; the export was regenerated (stamp-only, data unchanged).
        // fix-audit-2 Lane A regen (2026-12-02): stamp moved to 2b8b1bf3 —
        // the UI-programme merges moved the source stamp; the export was
        // regenerated (stamp-only, data unchanged) and the Android asset
        // copies refreshed with it.
        assertEquals("2b8b1bf3279d9472873a315a52f52ea2fef5e9a4", registry.sourceCommit)
        assertEquals(false, registry.sourceDirty)
    }

    /**
     * Survey follow-through Lane 4 (2026-11-29): Tatum's free Fantom
     * gateway is a third Fantom RPC endpoint, probed live keyless
     * (eth_chainId returns 0xfa). It is an RPC node for the
     * eth_getLogs supplement only — the 100-block cap is pinned by
     * the live probe in the lane report, not by this test.
     */
    @Test
    fun fantomHasTatumGatewayAsThirdRpc() {
        val fantom = registry().chainById("fantom")
        assertNotNull(fantom)
        fantom!!
        assertEquals(
            listOf(
                "https://rpc.fantom.network",
                "https://rpc2.fantom.network",
                "https://fantom-mainnet.gateway.tatum.io",
            ),
            fantom.rpcEndpoints,
        )
        // No explorer: Fantom history stays blocked (see
        // LiveHistoryRepositoryTest.fantomHistoryStaysUnavailable).
        assertNull(fantom.explorerUrl)
    }

    @Test
    fun bitcoinRecordFields() {
        val btc = registry().chainById("btc")
        assertNotNull(btc)
        btc!!
        assertEquals("Bitcoin", btc.name)
        assertEquals("BTC", btc.symbol)
        assertEquals("mainnet", btc.network)
        assertEquals(0, btc.coinType)
        assertEquals(8, btc.decimals)
        assertEquals("m/84'/0'/0'/0/0", btc.derivationPath)
        assertEquals("bitcoin", btc.coingeckoId)
        assertTrue(btc.rpcEndpoints.contains("https://mempool.space/api"))
        assertTrue(btc.priceSources.contains("CoinGecko"))
    }

    @Test
    fun everyChainHasAtLeastOneRpcAndACoingeckoId() {
        for (chain in registry().allChains) {
            assertTrue("no RPC for ${chain.id}", chain.rpcEndpoints.isNotEmpty())
            assertTrue("no coingecko id for ${chain.id}", chain.coingeckoId.isNotEmpty())
        }
    }

    @Test
    fun explorerTxUrlBuildsFromPattern() {
        val registry = registry()
        assertEquals(
            "https://explorer.zksync.io/tx/0xabc",
            registry.explorerTxUrl("zksync", "0xabc")
        )
        // Filecoin's placeholder is {messageCid}, not {hash}.
        assertEquals(
            "https://filfox.info/en/message/bafy1",
            registry.explorerTxUrl("filecoin", "bafy1")
        )
        // Bitcoin has no explorer transaction-URL pattern.
        assertNull(registry.explorerTxUrl("btc", "0xabc"))
        assertNull(registry.explorerTxUrl("no-such-chain", "0xabc"))
    }

    @Test
    fun derivationTemplatesPresentExceptSolAndTon() {
        val registry = registry()
        assertEquals("m/84'/0'/{account}'/0/{index}", registry.derivationTemplate("btc"))
        assertEquals("m/44'/60'/{account}'/0/{index}", registry.derivationTemplate("eth"))
        assertNull(registry.derivationTemplate("sol"))
        assertNull(registry.derivationTemplate("ton"))
    }

    @Test
    fun testnetsAreFourWithDevnetNames() {
        val testnets = registry().testnets
        assertEquals(
            listOf("Bitcoin testnet4", "Ethereum Sepolia", "TRON Nile", "TON testnet"),
            testnets.map { it.devnetName }
        )
        assertEquals("https://mempool.space/testnet4/api", registry().testnetById("btc")?.apiBaseUrl)
    }

    @Test
    fun allChainsAreMainnet() {
        assertTrue(registry().allChains.all { it.network == "mainnet" })
    }
}
