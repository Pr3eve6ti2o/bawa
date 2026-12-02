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

    /** Repository root: the first ancestor (or the cwd itself) that holds registry/chains.json. */
    private fun repoRoot(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            if (File(dir, "registry/chains.json").isFile) return dir
            dir = dir.parentFile
        }
        error("repository root not found from ${File(".").absolutePath}")
    }

    /** The generator's own output: the canonical registry/chains.json. */
    private fun canonicalRegistry(): ChainRegistry =
        ChainRegistry.load(File(repoRoot(), "registry/chains.json").readText())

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
        // Fix-audit-2 L-24: the expected stamp used to be a hardcoded
        // hash in this test, updated by hand on every regen (the stamp
        // moved 56e5dfab -> a52e126d -> 4619c09c -> 2b8b1bf3, each time by
        // a manual edit — the 2b8b1bf3 step was fix-audit-2 Lane A's
        // regen, 2026-12-02, stamp-only after the UI-programme merges).
        // The expectation now comes from the generator's own
        // output — the canonical registry/chains.json — so a regen can
        // never leave this test asserting the previous stamp.
        // Byte-identity between the bundled copy and the canonical file
        // is separately gated by RegistryDriftTest; this test pins the
        // stamp value itself (and that the export is clean).
        assertEquals(canonicalRegistry().sourceCommit, registry.sourceCommit)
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
