package com.bawa.wallet.chains

import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.ui.LicencesPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UPSTREAM-DATA Batch 1 — pins the Upstream MIT chain data
 * (chains/ImportedChainData.kt): all 57 chains, the
 * derivation paths, the metadata fields, the explorer
 * templates, the agreement with our own KeyEngine, and
 * the licence gate (no Upstream endpoint anywhere in the
 * new data). The directory cross-check pins the eight
 * entries Batch 1 added to the bundled directory.
 */
class ImportedChainDataTest {

    @Test
    fun `chain count is 57`() {
        assertEquals(57, ImportedChainData.ALL.size)
        assertEquals(57, ImportedChainData.ALL.map { it.upstreamName }.toSet().size)
    }

    @Test
    fun `derivation paths spot-checked against Upstream`() {
        val expected = mapOf(
            "Ethereum" to "m/44'/60'/0'/0/0",
            "Bitcoin" to "m/84'/0'/0'/0/0",
            "BitcoinCash" to "m/44'/145'/0'/0/0",
            "Litecoin" to "m/84'/2'/0'/0/0",
            "Solana" to "m/44'/501'/0'/0'",
            "Ton" to "m/44'/607'/0'",
            "Tron" to "m/44'/195'/0'/0/0",
            "Doge" to "m/44'/3'/0'/0/0",
            "Aptos" to "m/44'/637'/0'/0'/0'",
            "Sui" to "m/44'/784'/0'/0'/0'",
            "Xrp" to "m/44'/144'/0'/0/0",
            "Near" to "m/44'/397'/0'",
            "Stellar" to "m/44'/148'/0'",
            "Algorand" to "m/44'/283'/0'/0'/0'",
            "Polkadot" to "m/44'/354'/0'/0'/0'",
            "Cardano" to "m/1852'/1815'/0'/0/0",
            "Cosmos" to "m/44'/118'/0'/0/0",
            "Thorchain" to "m/44'/931'/0'/0/0",
            "Injective" to "m/44'/60'/0'/0/0",
        )
        for ((upstreamName, path) in expected) {
            val entry = ImportedChainData.byUpstreamName(upstreamName)
            assertTrue("missing chain $upstreamName", entry != null)
            assertEquals(upstreamName, path, entry!!.derivationPath)
        }
    }

    @Test
    fun `metadata fields present on every chain`() {
        for (entry in ImportedChainData.ALL) {
            assertTrue(entry.upstreamName.isNotBlank())
            assertTrue(entry.networkId.isNotBlank())
            assertTrue(entry.nativeSymbol.isNotBlank())
            assertTrue(entry.nativeName.isNotBlank())
            assertTrue(
                "${entry.upstreamName} decimals ${entry.nativeDecimals}",
                entry.nativeDecimals in 0..24,
            )
            assertTrue(entry.blockTimeMs > 0)
            assertTrue(entry.rank >= -1)
            assertTrue(entry.explorerBase.startsWith("https://"))
            assertTrue(entry.explorerTxPath.startsWith("/"))
            assertTrue(entry.explorerAddressPath.startsWith("/"))
        }
        // Upstream's own quirks, transcribed not fixed:
        // Blast alone is deprecated; Tempo alone has no
        // native asset (rank -1).
        assertEquals(listOf("Blast"), ImportedChainData.ALL.filter { it.isDeprecated }.map { it.upstreamName })
        assertEquals(listOf("Tempo"), ImportedChainData.ALL.filter { !it.hasNativeAsset }.map { it.upstreamName })
        assertEquals(-1, ImportedChainData.byUpstreamName("Tempo")!!.rank)
    }

    @Test
    fun `explorer templates well-formed`() {
        for (entry in ImportedChainData.ALL) {
            val tx = entry.txUrl("deadbeef")
            assertTrue(tx.startsWith("https://"))
            assertFalse("${entry.upstreamName} tx url $tx", tx.removePrefix("https://").contains("//"))
            assertFalse(tx.contains(" "))
            val addr = entry.addressUrl("0xabc")
            assertTrue(addr.startsWith("https://"))
            assertFalse(addr.removePrefix("https://").contains("//"))
            entry.explorerTokenPath?.let {
                val token = entry.tokenUrl("0xtoken")!!
                assertTrue(token.startsWith("https://"))
                assertFalse(token.removePrefix("https://").contains("//"))
            }
        }
        // Spot checks on the custom templates.
        assertEquals(
            "https://etherscan.io/tx/0xabc",
            ImportedChainData.byUpstreamName("Ethereum")!!.txUrl("0xabc"),
        )
        assertEquals(
            "https://blockchair.com/bitcoin/transaction/abc",
            ImportedChainData.byUpstreamName("Bitcoin")!!.txUrl("abc"),
        )
        // RuneScan / MayaScan strip a leading 0x.
        assertEquals(
            "https://runescan.io/tx/abc",
            ImportedChainData.byUpstreamName("Thorchain")!!.txUrl("0xabc"),
        )
        assertEquals(
            "https://www.mayascan.org/tx/abc",
            ImportedChainData.byUpstreamName("Mayachain")!!.txUrl("0xabc"),
        )
        // Chains without a token page report null.
        assertNull(ImportedChainData.byUpstreamName("Fantom")!!.tokenUrl("0xtoken"))
        assertNull(ImportedChainData.byUpstreamName("Bitcoin")!!.tokenUrl("0xtoken"))
        assertEquals(
            "https://www.mintscan.io/cosmos/assets/uatom",
            ImportedChainData.byUpstreamName("Cosmos")!!.tokenUrl("uatom"),
        )
    }

    @Test
    fun `no Upstream endpoint anywhere in the new data`() {
        // LICENCE-GATE: Upstream's RPC endpoints/nodes are
        // never used — gemnodes, api.gemwallet.com, and
        // the wider gemwallet.com service family. This
        // greps the data objects themselves (every
        // field, via toString), not the source files.
        val forbidden = listOf("gemnodes", "api.gemwallet.com", "gemwallet.com")
        val haystack = buildString {
            append(ImportedChainData.ALL.joinToString("\n") { it.toString() })
            append("\n")
            append(ChainDirectory.ENTRIES.joinToString("\n") { it.toString() })
            append("\n")
            append(LicencesPolicy.ENTRIES.joinToString("\n") { it.toString() })
        }
        for (needle in forbidden) {
            assertFalse(
                "forbidden Upstream endpoint in new data: $needle",
                haystack.contains(needle),
            )
        }
    }

    @Test
    fun `paths agree with KeyEngine at account 0`() {
        // T1's validation leg: Upstream's account-0 paths
        // must match the paths KeyEngine already derives
        // with (engine/KeyEngine.kt).
        assertEquals(
            KeyEngine.EVM_PATH_PREFIX + "/0",
            ImportedChainData.byUpstreamName("Ethereum")!!.derivationPath,
        )
        assertEquals(
            "m/84'/0'/0'/0/0",
            ImportedChainData.byUpstreamName("Bitcoin")!!.derivationPath,
        )
        assertEquals(
            "m/44'/501'/0'/0'",
            ImportedChainData.byUpstreamName("Solana")!!.derivationPath,
        )
    }

    @Test
    fun `pathForAccount substitutes the account component`() {
        assertEquals(
            "m/44'/60'/2'/0/0",
            ImportedChainData.byUpstreamName("Ethereum")!!.pathForAccount(2),
        )
        assertEquals(
            "m/84'/0'/1'/0/0",
            ImportedChainData.byUpstreamName("Bitcoin")!!.pathForAccount(1),
        )
        assertEquals(
            "m/44'/501'/3'/0'",
            ImportedChainData.byUpstreamName("Solana")!!.pathForAccount(3),
        )
        assertEquals(
            "m/44'/607'/1'",
            ImportedChainData.byUpstreamName("Ton")!!.pathForAccount(1),
        )
        assertEquals(
            "m/1852'/1815'/1'/0/0",
            ImportedChainData.byUpstreamName("Cardano")!!.pathForAccount(1),
        )
    }

    @Test
    fun `pathForIndex substitutes the trailing component, null for SLIP-10 chains`() {
        assertEquals(
            "m/44'/60'/0'/0/5",
            ImportedChainData.byUpstreamName("Ethereum")!!.pathForIndex(5),
        )
        assertEquals(
            "m/84'/0'/0'/0/7",
            ImportedChainData.byUpstreamName("Bitcoin")!!.pathForIndex(7),
        )
        // SLIP-10 chains carry the index in the account
        // component, not the trailing one — there is no
        // trailing index to substitute (KeyEngine derives
        // Solana as m/44'/501'/index'/0').
        for (upstreamName in listOf("Solana", "Ton", "Aptos", "Sui", "Near", "Stellar", "Algorand", "Polkadot")) {
            assertNull(upstreamName, ImportedChainData.byUpstreamName(upstreamName)!!.pathForIndex(2))
        }
    }

    @Test
    fun `directory cross-check for the eight new entries`() {
        assertEquals(36, ChainDirectory.ENTRIES.size)
        val expected = listOf(
            Triple("Manta", 169L, "https://pacific-explorer.manta.network"),
            Triple("Plasma", 9745L, "https://plasmascan.to"),
            Triple("Monad", 143L, "https://monadscan.com"),
            Triple("XLayer", 196L, "https://www.okx.com/web3/explorer/xlayer"),
            Triple("Robinhood", 4663L, "https://robin.etherscan.io"),
            Triple("Stable", 988L, "https://stablescan.xyz"),
            Triple("Tempo", 4217L, "https://explore.tempo.xyz"),
            Triple("Arc", 5042L, "https://explorer.arc.io"),
        )
        for ((upstreamName, chainId, explorer) in expected) {
            val upstream = ImportedChainData.byUpstreamName(upstreamName)!!
            val dir = ChainDirectory.ENTRIES.firstOrNull { it.chainId == chainId }
            assertTrue("directory missing chain $chainId ($upstreamName)", dir != null)
            // The directory's symbol and explorer are
            // Upstream's own values for the chain.
            assertEquals(upstreamName, upstream.nativeSymbol, dir!!.nativeSymbol)
            assertEquals(upstreamName, explorer, dir.explorerBase)
            assertEquals(upstreamName, upstream.evmChainId, dir.chainId)
            assertTrue(dir.rpcUrl.startsWith("https://"))
        }
    }
}
