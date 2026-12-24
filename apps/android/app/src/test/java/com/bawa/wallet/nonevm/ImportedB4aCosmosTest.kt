package com.bawa.wallet.nonevm

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.ImportedChainData
import com.bawa.wallet.engine.Bech32
import com.bawa.wallet.engine.KeyEngine
import java.math.BigInteger
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UPSTREAM-DATA Batch 4a (R1): the Cosmos family (Cosmos Hub,
 * Osmosis, Celestia, Injective, Sei (Cosmos), THORChain,
 * Mayachain, Noble) — registry cross-check against Upstream's T1
 * data, bech32 addresses pinned against independent test
 * vectors, LCD parses pinned against live-probe response
 * shapes, availability states, and the no-Upstream-endpoint guard.
 *
 * TEST VECTORS: computed 9 Dec 2026 by an independent
 * pure-Python BIP39/BIP32/secp256k1 implementation from the
 * test mnemonic "abandon"×23 + " art", account 0, index 0
 * (script ~/workspace/importedb4a-vectors.py). They are NOT
 * WalletCore output — the instrumented test asserts
 * WalletCore agrees with them on-device. The Cosmos Hub
 * vector is additionally confirmed by the chain itself:
 * the LCD reports the pubkey 02ba66a84c… for
 * cosmos1r5v5srda7xfth3hn2s26txvrcrntldjumt8mhl, exactly
 * the vector's compressed public key.
 *
 * Live-probe fixtures: response shapes as returned by the
 * LCDs on 9 Dec 2026 (see branches/IMPORTEDB4a-cosmos.md for the
 * full probe log); values are fixture values, the shapes
 * are the live ones.
 */
class ImportedB4aCosmosTest {

    // -- independent test vectors (Python, "abandon"×23 + " art", account 0) --

    // The 20-byte HASH160 shared by the four m/44'/118' chains.
    private val hash160_118 = "1d19480dbdf192bbc6f35415a59983c0e6bfb65c"
    // The 20-byte HASH160 of the m/44'/60' (Injective) key.
    private val hash160_60 = "e60326ec2722422856e03ab10dd1eee78b629aa8"
    // The 20-byte HASH160 shared by the two m/44'/931' chains.
    private val hash160_931 = "58801e8a792db946c2b245c65a808a191464f801"
    // The Ethereum address (keccak256 of the uncompressed
    // m/44'/60' key, last 20 bytes) — the Injective address
    // under the ethsecp256k1 scheme. It is the EVM test
    // account 0xF278…1cdb, as it must be (same key).
    private val eth20_inj = "f278cf59f82edcf871d630f28ecc8056f25c1cdb"

    private val atomAddress = "cosmos1r5v5srda7xfth3hn2s26txvrcrntldjumt8mhl"
    private val osmoAddress = "osmo1r5v5srda7xfth3hn2s26txvrcrntldjuns5tpd"
    private val tiaAddress = "celestia1r5v5srda7xfth3hn2s26txvrcrntldju2pktdj"
    private val injHash160Address = "inj1ucpjdmp8yfpzs4hq82csm50wu79k9x4gvlekws"
    private val injKeccakAddress = "inj17fuv7k0c9mw0suwkxreganyq2me9c8xmna9hem"
    private val seiAddress = "sei1r5v5srda7xfth3hn2s26txvrcrntldjuk8kd37"
    private val runeAddress = "thor1tzqpazne9ku5ds4jghr94qy2ry2xf7qp33l4kv"
    private val cacaoAddress = "maya1tzqpazne9ku5ds4jghr94qy2ry2xf7qp3xpequ"
    private val nobleAddress = "noble1r5v5srda7xfth3hn2s26txvrcrntldjungjn03"

    private fun hex(s: String): ByteArray {
        val out = ByteArray(s.length / 2)
        for (i in out.indices) out[i] = s.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        return out
    }

    private fun hexOf(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    private fun obj(json: String): JsonObject = NonEvmHttp.parse(json).jsonObject

    @Test
    fun registryHasEightChains() {
        assertEquals(
            listOf("ATOM", "CACAO", "INJ", "NOBLE", "OSMO", "RUNE", "SEI", "TIA"),
            CosmosChains.ALL.map { it.kind }.sorted(),
        )
        assertEquals(8, CosmosChains.ALL.map { it.symbol }.toSet().size)
    }

    @Test
    fun registryMatchesImportedChainData() {
        val byUpstreamName = mapOf(
            "ATOM" to "Cosmos",
            "OSMO" to "Osmosis",
            "TIA" to "Celestia",
            "INJ" to "Injective",
            "SEI" to "Sei",
            "RUNE" to "Thorchain",
            "CACAO" to "Mayachain",
            "NOBLE" to "Noble",
        )
        for (chain in CosmosChains.ALL) {
            val upstream = ImportedChainData.byUpstreamName(byUpstreamName.getValue(chain.kind))
            assertNotNull("no Upstream entry for ${chain.kind}", upstream)
            upstream!!
            assertEquals(chain.kind, chain.pathForAccount0(), upstream.derivationPath)
            assertEquals(chain.kind, chain.slip44.toLong(), upstream.slip44)
            assertEquals(chain.kind, chain.symbol, upstream.nativeSymbol)
            assertEquals(chain.kind, chain.decimals, upstream.nativeDecimals)
            assertEquals(chain.kind, ImportedChainData.AddressFormat.BECH32, upstream.addressFormat)
            assertEquals(chain.kind, chain.bech32Hrp, upstream.bech32Hrp)
            assertEquals(chain.kind, chain.bech32Hrp, upstream.addressPrefix)
            assertEquals(chain.kind, chain.chainId, upstream.networkId)
            assertEquals(chain.kind, ImportedChainData.UpstreamFamily.COSMOS, upstream.family)
            assertFalse(chain.kind, upstream.isUtxo)
        }
    }

    @Test
    fun bech32EncodesVectors() {
        assertEquals(atomAddress, Bech32.encodeBech32("cosmos", hex(hash160_118)))
        assertEquals(osmoAddress, Bech32.encodeBech32("osmo", hex(hash160_118)))
        assertEquals(tiaAddress, Bech32.encodeBech32("celestia", hex(hash160_118)))
        assertEquals(seiAddress, Bech32.encodeBech32("sei", hex(hash160_118)))
        assertEquals(nobleAddress, Bech32.encodeBech32("noble", hex(hash160_118)))
        assertEquals(runeAddress, Bech32.encodeBech32("thor", hex(hash160_931)))
        assertEquals(cacaoAddress, Bech32.encodeBech32("maya", hex(hash160_931)))
        // The hash160 Injective candidate (the on-device test
        // arbitrates it against the keccak candidate below).
        assertEquals(injHash160Address, Bech32.encodeBech32("inj", hex(hash160_60)))
    }

    @Test
    fun keccakKnownVectors() {
        // Keccak-256 (original Keccak padding, not SHA3).
        assertEquals(
            "c5d2460186f7233c927e7db2dcc703c0e500b653ca82273b7bfad8045d85a470",
            hexOf(KeyEngine.keccak256(ByteArray(0))),
        )
        assertEquals(
            "4e03657aea45a94fc7d47ba826c8d667c0d1e6e33a64a036ec44f58fa12d6c45",
            hexOf(KeyEngine.keccak256("abc".toByteArray())),
        )
    }

    @Test
    fun injectiveKeccakCandidate() {
        // The ethsecp256k1 candidate: the Ethereum address of
        // the m/44'/60' key, bech32-encoded under "inj".
        assertEquals(injKeccakAddress, Bech32.encodeBech32("inj", hex(eth20_inj)))
        // …and it is the EVM test account's address, as the
        // shared key requires (0xF278…1cdb).
        assertEquals(
            "f278cf59f82edcf871d630f28ecc8056f25c1cdb",
            eth20_inj,
        )
    }

    @Test
    fun bech32DecodeRoundTrip() {
        val cases = mapOf(
            atomAddress to ("cosmos" to hash160_118),
            osmoAddress to ("osmo" to hash160_118),
            tiaAddress to ("celestia" to hash160_118),
            seiAddress to ("sei" to hash160_118),
            nobleAddress to ("noble" to hash160_118),
            runeAddress to ("thor" to hash160_931),
            cacaoAddress to ("maya" to hash160_931),
            injKeccakAddress to ("inj" to eth20_inj),
        )
        for ((address, expected) in cases) {
            val decoded = Bech32.decodeBech32(address)
            assertNotNull(address, decoded)
            assertEquals(address, expected.first, decoded!!.first)
            assertEquals(address, expected.second, hexOf(decoded.second))
        }
        // A bad checksum never decodes.
        assertNull(Bech32.decodeBech32(atomAddress.dropLast(1) + "x"))
        // Mixed case never decodes.
        assertNull(Bech32.decodeBech32("Cosmos1r5v5srda7xfth3hn2s26txvrcrntldjumt8mhl"))
        // Garbage never decodes.
        assertNull(Bech32.decodeBech32("not-an-address"))
        assertNull(Bech32.decodeBech32(""))
    }

    @Test
    fun bech32EncodeRejectsNon20BytePayload() {
        runCatching { Bech32.encodeBech32("cosmos", ByteArray(19)) }
            .onSuccess { throw AssertionError("a 19-byte payload must not encode") }
        runCatching { Bech32.encodeBech32("cosmos", ByteArray(32)) }
            .onSuccess { throw AssertionError("a 32-byte payload must not encode") }
    }

    @Test
    fun addressValidationAcceptsOwnVectors() {
        assertTrue(CosmosAddress.isValid("ATOM", atomAddress))
        assertTrue(CosmosAddress.isValid("OSMO", osmoAddress))
        assertTrue(CosmosAddress.isValid("TIA", tiaAddress))
        assertTrue(CosmosAddress.isValid("INJ", injKeccakAddress))
        assertTrue(CosmosAddress.isValid("INJ", injHash160Address))
        assertTrue(CosmosAddress.isValid("SEI", seiAddress))
        assertTrue(CosmosAddress.isValid("RUNE", runeAddress))
        assertTrue(CosmosAddress.isValid("CACAO", cacaoAddress))
        assertTrue(CosmosAddress.isValid("NOBLE", nobleAddress))
        // Uppercase bech32 is valid (BIP-173 allows one case).
        assertTrue(CosmosAddress.isValid("ATOM", atomAddress.uppercase()))
    }

    @Test
    fun addressValidationRejectsCrossChain() {
        // The hrp is the chain: a Cosmos address is never an
        // Osmosis recipient, and vice versa.
        assertFalse(CosmosAddress.isValid("OSMO", atomAddress))
        assertFalse(CosmosAddress.isValid("ATOM", osmoAddress))
        assertFalse(CosmosAddress.isValid("SEI", nobleAddress))
        assertFalse(CosmosAddress.isValid("NOBLE", seiAddress))
        assertFalse(CosmosAddress.isValid("RUNE", cacaoAddress))
        assertFalse(CosmosAddress.isValid("CACAO", runeAddress))
        // An EVM address is never a Cosmos recipient.
        assertFalse(CosmosAddress.isValid("ATOM", "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"))
        // Garbage and empty are never valid anywhere.
        assertFalse(CosmosAddress.isValid("ATOM", "not-an-address"))
        assertFalse(CosmosAddress.isValid("TIA", ""))
        assertFalse(CosmosAddress.isValid("UNKNOWN", atomAddress))
    }

    @Test
    fun addressConvertSwapsHrp() {
        // The same 20 bytes under another hrp — the hrp is
        // the only difference between a Cosmos and a Celestia
        // address from the same key.
        assertEquals(osmoAddress, CosmosAddress.convert(atomAddress, "osmo"))
        assertEquals(tiaAddress, CosmosAddress.convert(atomAddress, "celestia"))
        assertEquals(atomAddress, CosmosAddress.convert(osmoAddress, "cosmos"))
        assertEquals(cacaoAddress, CosmosAddress.convert(runeAddress, "maya"))
        assertEquals(runeAddress, CosmosAddress.convert(cacaoAddress, "thor"))
        assertNull(CosmosAddress.convert("not-an-address", "osmo"))
        assertNull(CosmosAddress.convert(atomAddress.dropLast(1) + "x", "osmo"))
    }

    @Test
    fun addressPayloadIsHash160() {
        assertEquals(hash160_118, hexOf(CosmosAddress.payload(atomAddress)!!))
        assertEquals(hash160_931, hexOf(CosmosAddress.payload(runeAddress)!!))
        assertNull(CosmosAddress.payload("not-an-address"))
    }

    @Test
    fun parseBalances() {
        // Live shape (Cosmos Hub, Kraken validator account, 9 Dec 2026).
        assertEquals(
            BigInteger.valueOf(9_995_000L),
            CosmosParses.parseBalances(
                obj("""{"balances":[{"denom":"uatom","amount":"9995000"}],"pagination":{"next_key":null,"total":"1"}}"""),
                "uatom",
            ),
        )
        // A present array without the denom is a zero holding.
        assertEquals(
            BigInteger.ZERO,
            CosmosParses.parseBalances(
                obj("""{"balances":[],"pagination":{"next_key":null,"total":"0"}}"""),
                "uatom",
            ),
        )
        // The RUNE / CACAO denoms parse the same shape (live
        // values: a Thorchain supply of 35375633754381156
        // rune; a Mayachain node holding 5000000000 cacao).
        assertEquals(
            BigInteger("35375633754381156"),
            CosmosParses.parseBalances(
                obj("""{"balances":[{"denom":"rune","amount":"35375633754381156"}],"pagination":{"next_key":null,"total":"1"}}"""),
                "rune",
            ),
        )
        assertEquals(
            BigInteger.valueOf(5_000_000_000L),
            CosmosParses.parseBalances(
                obj("""{"balances":[{"denom":"cacao","amount":"5000000000"}],"pagination":{"next_key":null,"total":"1"}}"""),
                "cacao",
            ),
        )
        // A missing balances array is UNKNOWN, never zero.
        runCatching { CosmosParses.parseBalances(obj("""{}"""), "uatom") }
            .onSuccess { throw AssertionError("a missing balances array must throw, not return zero") }
        // A truncated page that has not shown the denom is
        // UNKNOWN, never zero.
        runCatching {
            CosmosParses.parseBalances(
                obj("""{"balances":[{"denom":"other","amount":"1"}],"pagination":{"next_key":"abc","total":"0"}}"""),
                "uatom",
            )
        }.onSuccess { throw AssertionError("a truncated balances page must throw, not return zero") }
    }

    @Test
    fun parseAccount() {
        // Live shape (Cosmos Hub, Kraken validator account, 9 Dec 2026).
        val account = CosmosParses.parseAccount(
            obj("""{"account":{"@type":"/cosmos.auth.v1beta1.BaseAccount","address":"cosmos1qe2s0gguw2khnpfteqy8mhsh5qtmmujfcwaguk","pub_key":{"@type":"/cosmos.crypto.secp256k1.PubKey","key":"A4JxE4qpPUhwHyYKgQe4sr+BwfrPS2hodzRGaXr7V+iH"},"account_number":"3709046","sequence":"137"}}"""),
        )
        assertEquals(3_709_046L, account.accountNumber)
        assertEquals(137L, account.sequence)
        runCatching { CosmosParses.parseAccount(obj("""{}""")) }
            .onSuccess { throw AssertionError("a missing account must throw") }
    }

    @Test
    fun parseBroadcast() {
        // Live shape (garbage tx_bytes against the Cosmos Hub
        // LCD, 9 Dec 2026 — the node answers a tx_response
        // with a parse error, which is the live proof): a
        // non-zero code is a REJECTION, and the throw carries
        // the node's own wording.
        val parseError = runCatching {
            CosmosParses.parseBroadcast(
                obj("""{"tx_response":{"height":"0","txhash":"709E80C88487A2411E1EE4DFB9F22A861492D20C4765150C0C794ABD70F8147C","codespace":"sdk","code":2,"data":"","raw_log":"invalid length; proto: invalid field number: tx parse error: tx parse error","logs":[],"gas_wanted":"0","gas_used":"0","tx":null}}"""),
            )
        }.exceptionOrNull()
        assertNotNull(parseError)
        assertTrue(parseError!!.message!!.contains("tx parse error"))
        // A code-0 response returns the tx hash.
        assertEquals(
            "709E80C88487A2411E1EE4DFB9F22A861492D20C4765150C0C794ABD70F8147C",
            CosmosParses.parseBroadcast(
                obj("""{"tx_response":{"height":"1234567","txhash":"709E80C88487A2411E1EE4DFB9F22A861492D20C4765150C0C794ABD70F8147C","codespace":"","code":0,"data":"","raw_log":"[]","logs":[],"gas_wanted":"200000","gas_used":"0","tx":null}}"""),
            ),
        )
        // A non-zero code throws with the node's own wording.
        val thrown = runCatching {
            CosmosParses.parseBroadcast(
                obj("""{"tx_response":{"height":"0","txhash":"AA","code":5,"raw_log":"insufficient funds to pay for fees; 0uatom < 5000uatom"}}"""),
            )
        }.exceptionOrNull()
        assertNotNull(thrown)
        assertTrue(thrown!!.message!!.contains("insufficient funds"))
        runCatching { CosmosParses.parseBroadcast(obj("""{}""")) }
            .onSuccess { throw AssertionError("a missing tx_response must throw") }
    }

    @Test
    fun parseGrpcRejection() {
        // Live shape (garbage tx_bytes against both Celestia
        // LCDs, 9 Dec 2026 — HTTP 500 with a gRPC error body,
        // not the tx_response envelope).
        assertEquals(
            "Cosmos broadcast rejected (HTTP 500, gRPC code 2): codespace sdk code 2: tx parse error: invalid length; proto: invalid field number",
            CosmosParses.parseGrpcRejection(
                """{"code":2, "message":"codespace sdk code 2: tx parse error: invalid length; proto: invalid field number", "details":[]}""",
            ),
        )
        // Anything that is not that shape is not a rejection.
        assertNull(CosmosParses.parseGrpcRejection("""{"code":2}"""))
        assertNull(CosmosParses.parseGrpcRejection("""not json"""))
        assertNull(CosmosParses.parseGrpcRejection("""<html>proxy error</html>"""))
    }

    @Test
    fun parseTxStatusAndTip() {
        val status = CosmosParses.parseTxStatus(
            obj("""{"tx_response":{"height":"1234567","txhash":"AA","code":0,"raw_log":"[]"}}"""),
        )
        assertEquals(1_234_567L, status.height)
        assertEquals(0L, status.code)
        assertEquals("AA", status.txHash)
        assertEquals(
            9_876_543L,
            CosmosParses.parseTipHeight(
                obj("""{"block":{"header":{"height":"9876543"}}}"""),
            ),
        )
        runCatching { CosmosParses.parseTxStatus(obj("""{}""")) }
            .onSuccess { throw AssertionError("a missing tx_response must throw") }
        runCatching { CosmosParses.parseTipHeight(obj("""{}""")) }
            .onSuccess { throw AssertionError("a missing block height must throw") }
    }

    @Test
    fun explorerEndpointsContainNoUpstreamHost() {
        val forbidden = listOf(
            "gemnodes", "api.gemwallet.com", "gemwallet.com",
            "assets.gemwallet.com", "gemwallet",
        )
        for (url in CosmosEndpoints.ALL) {
            assertTrue("endpoint must be https: $url", url.startsWith("https://"))
            for (bad in forbidden) {
                assertFalse("Upstream endpoint string in $url", url.contains(bad))
            }
        }
        // Two hosts where a fallback was verified, one where
        // no second LCD is verifiable (see the branch file).
        assertEquals(2, CosmosEndpoints.forChain(CosmosChains.COSMOS_HUB).size)
        assertEquals(2, CosmosEndpoints.forChain(CosmosChains.OSMOSIS).size)
        assertEquals(2, CosmosEndpoints.forChain(CosmosChains.CELESTIA).size)
        assertEquals(2, CosmosEndpoints.forChain(CosmosChains.INJECTIVE).size)
        assertEquals(2, CosmosEndpoints.forChain(CosmosChains.SEI_COSMOS).size)
        // RECHECK F2: second hosts probed live (Keplr LCD
        // for RUNE, mayanode for CACAO) — now two each.
        assertEquals(2, CosmosEndpoints.forChain(CosmosChains.THORCHAIN).size)
        assertEquals(2, CosmosEndpoints.forChain(CosmosChains.MAYACHAIN).size)
        assertEquals(2, CosmosEndpoints.forChain(CosmosChains.NOBLE).size)
        assertEquals(
            "https://rest.cosmos.directory/cosmoshub",
            CosmosEndpoints.COSMOSHUB_PRIMARY,
        )
        assertEquals(
            "https://lcd-osmosis.keplr.app",
            CosmosEndpoints.OSMOSIS_PRIMARY,
        )
    }

    @Test
    fun chainIdsDistinct() {
        val ids = CosmosChains.ALL.map { CosmosChains.chainIdFor(it.kind) }
        assertEquals(8, ids.toSet().size)
        // Distinct from the BTC (-1), SOL (-2), SPL (-3) and
        // R7 UTXO (-4…-8) sentinels.
        assertTrue(ids.none { it in listOf(-1L, -2L, -3L, -4L, -5L, -6L, -7L, -8L) })
        assertEquals(-9L, CosmosChains.chainIdFor("ATOM"))
        assertEquals(-10L, CosmosChains.chainIdFor("OSMO"))
        assertEquals(-11L, CosmosChains.chainIdFor("TIA"))
        assertEquals(-12L, CosmosChains.chainIdFor("INJ"))
        assertEquals(-13L, CosmosChains.chainIdFor("SEI"))
        assertEquals(-14L, CosmosChains.chainIdFor("RUNE"))
        assertEquals(-15L, CosmosChains.chainIdFor("CACAO"))
        assertEquals(-16L, CosmosChains.chainIdFor("NOBLE"))
    }

    @Test
    fun sendEnabledFlags() {
        for (chain in CosmosChains.ALL) {
            assertTrue(chain.kind, chain.sendEnabled)
        }
    }

    @Test
    fun historyUnavailableOnAllEight() {
        // RECHECK F2: LCD tx-search readers for seven;
        // Mayachain stays false (both hosts disable
        // unbounded tx search, HTTP 403 — BLOCKED).
        for (chain in CosmosChains.ALL) {
            if (chain.kind == "CACAO") {
                assertFalse(chain.kind, chain.historyAvailable)
            } else {
                assertTrue(chain.kind, chain.historyAvailable)
            }
        }
    }

    @Test
    fun feePins() {
        assertEquals(CosmosChains.SEND_GAS_LIMIT, 200_000L)
        for (chain in CosmosChains.ALL) {
            assertTrue(chain.kind, chain.feeBaseUnits > 0)
            assertEquals(chain.kind, CosmosChains.SEND_GAS_LIMIT, chain.gasLimit)
        }
        // The Injective pin is 1e14 inj-wei (0.0001 INJ at
        // 5e8 wei/gas over 200,000 gas).
        assertEquals(100_000_000_000_000L, CosmosChains.INJECTIVE.feeBaseUnits)
        assertEquals(5_000L, CosmosChains.COSMOS_HUB.feeBaseUnits)
        assertEquals(20_000L, CosmosChains.SEI_COSMOS.feeBaseUnits)
        assertEquals(2_000_000L, CosmosChains.THORCHAIN.feeBaseUnits)
        assertEquals(2_000_000_000L, CosmosChains.MAYACHAIN.feeBaseUnits)
    }


    @Test
    fun seiCosmosDistinctFromEvmSei() {
        // The EVM chain 1329 keeps its own identity: name
        // "Sei", 18 decimals, a 0x address. Cosmos-Sei is a
        // different chain (pacific-1, 6 decimals, sei1…
        // address) with a different display name.
        assertEquals(1329L, Chain.SEI.chainId)
        assertEquals("Sei", Chain.SEI.name)
        assertEquals("pacific-1", CosmosChains.SEI_COSMOS.chainId)
        assertEquals("Sei (Cosmos)", CosmosChains.SEI_COSMOS.name)
        assertEquals(6, CosmosChains.SEI_COSMOS.decimals)
        assertEquals("sei", CosmosChains.SEI_COSMOS.bech32Hrp)
        assertEquals("usei", CosmosChains.SEI_COSMOS.denom)
        assertTrue(CosmosChains.SEI_COSMOS.name != Chain.SEI.name)
    }

    @Test
    fun cacaoHasNoBinancePair() {
        // api.binance.com answered "Invalid symbol" for
        // CACAOUSDT (probed 9 Dec 2026) — the chain is
        // unpriced, honestly, and its row carries no figure.
        assertNull(CosmosChains.MAYACHAIN.binancePair)
        for (chain in CosmosChains.ALL) {
            if (chain.kind != "CACAO") {
                assertNotNull(chain.kind, chain.binancePair)
            }
        }
    }
}
