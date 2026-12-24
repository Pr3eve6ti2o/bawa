package com.bawa.wallet.nonevm

import com.bawa.wallet.accounting.AssetKeys
import com.bawa.wallet.chains.ImportedChainData
import java.math.BigInteger
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import wallet.core.jni.CoinType

/**
 * UPSTREAM-DATA Batch 4c (R4/R5): Sui and Aptos — registry
 * cross-check against Upstream's T1 data, addresses pinned
 * against independent test vectors, service parses pinned
 * against live-probe response shapes, availability states,
 * fee pins, price-alert keys, and the no-Upstream-endpoint guard.
 *
 * TEST VECTORS: computed 9 Dec 2026 by an independent
 * pure-Python implementation from the test mnemonic
 * "abandon"×23 + " art" (script
 * ~/workspace/importedb4c-vectors.py, reusing the
 * importedb4b-vectors.py SLIP-10 ed25519). They are NOT
 * WalletCore output — the instrumented test asserts
 * WalletCore agrees with them on-device. The Aptos
 * vector is additionally confirmed by WalletCore's own
 * default derivation and by the Aptos account model
 * (address = authentication key = SHA3-256(pubkey ||
 * 0x00) for a single-key Ed25519 account) — the first
 * revision of this file used the bare SHA3-256(pubkey)
 * form and the instrumented test caught it (see
 * branches/IMPORTEDB4c-sui-aptos.md).
 *
 * Live-probe fixtures: response shapes as returned by the
 * endpoints on 9 Dec 2026 (Sui GraphQL
 * graphql.mainnet.sui.io; Aptos fullnode
 * fullnode.mainnet.aptoslabs.com — see
 * branches/IMPORTEDB4c-sui-aptos.md for the full probe log,
 * including the Sui JSON-RPC deprecation that moved the
 * Sui leg to GraphQL); values are fixture values, the
 * shapes are the live ones.
 */
class ImportedB4cSuiAptosTest {

    // -- independent test vectors (Python, "abandon"×23 + " art") --

    // Sui account 0 (SLIP-10 m/44'/784'/0'/0'/0'): the ed25519
    // public key; the address is 0x + blake2b-256(0x00 || pub).
    private val suiPubkey0 =
        "205c576e0a4a30626e1470d6b2e88cf44704f03fba15315970ece7be0aeb5796"
    private val suiAddress0 =
        "0xf967e21c16a4757daafec13ee79c0dc5c5329199be5d70c86fd07b8e75db892c"
    // Sui account 1 (m/44'/784'/1'/0'/0').
    private val suiPubkey1 =
        "708c39a25716a1af5b41c4a9633ddb144b1ee028d4131f9153001ee4255c1f4d"
    private val suiAddress1 =
        "0xf7f534201ecf22ce18f0776c860d0d43968f7c7993a3af1788671c73487c43fb"

    // Aptos account 0 (SLIP-10 m/44'/637'/0'/0'/0'): the
    // ed25519 public key; the address is 0x +
    // sha3-256(pub || 0x00) — the authentication-key form
    // (the 0x00 is the Ed25519 scheme byte; address =
    // auth_key for a single-key account). The bare
    // sha3-256(pub) form (0x7fe19fac…) is a different
    // address no key of ours can authenticate as — the
    // first revision of this file used it, and the
    // instrumented test caught it via WalletCore's own
    // default derivation (see branches/
    // IMPORTEDB4c-sui-aptos.md). That address does exist
    // on-chain (sequence 0, auth_key == itself) — any
    // address exists once funded, so that proves nothing
    // about derivation.
    private val aptosPubkey0 =
        "ba489e5562452afe9b4d4b4fdb0a1abcd4ddce7401276675a71715de5d6d16c2"
    private val aptosAddress0 =
        "0x226b5b5c15d19946b1fd26c3e4ad36833fd8c9c11c612b1327e608f824a5f2d4"
    // Aptos account 1 (m/44'/637'/1'/0'/0').
    private val aptosPubkey1 =
        "5ba5dddd21a18488d2f895b10f463c301bc5ed48cf839312915445d450b596ee"
    private val aptosAddress1 =
        "0xf0f12cc090bb526434ecc758b5fd8547f806fe973f4e923f89e481a20b332828"

    private fun hex(s: String): ByteArray {
        val out = ByteArray(s.length / 2)
        for (i in out.indices) out[i] = s.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        return out
    }

    private fun hexOf(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    private fun obj(json: String): JsonObject = NonEvmHttp.parse(json).jsonObject

    @Test
    fun suiRegistryMatchesImportedChainData() {
        assertEquals("SUI", SuiChains.SUI.kind)
        assertEquals("Sui", SuiChains.SUI.name)
        assertEquals("SUI", SuiChains.SUI.symbol)
        assertEquals(CoinType.SUI, SuiChains.SUI.coin)
        assertEquals(784, SuiChains.SUI.slip44)
        assertEquals(9, SuiChains.SUI.decimals)
        assertEquals("SUIUSDT", SuiChains.SUI.binancePair)
        val upstream = ImportedChainData.byUpstreamName("Sui")
        assertNotNull("no Upstream entry for Sui", upstream)
        upstream!!
        assertEquals("SUI", SuiChains.SUI.pathForAccount0(), upstream.derivationPath)
        assertEquals("SUI", SuiChains.SUI.slip44.toLong(), upstream.slip44)
        assertEquals("SUI", SuiChains.SUI.decimals, upstream.nativeDecimals)
        assertEquals("SUI", ImportedChainData.AddressFormat.HEX_32, upstream.addressFormat)
        assertEquals("SUI", "35834a8a", upstream.networkId)
        assertEquals("SUI", ImportedChainData.UpstreamFamily.SUI, upstream.family)
        assertEquals("SUI", ImportedChainData.DerivationScheme.SLIP10, upstream.derivationScheme)
        assertFalse("SUI", upstream.isUtxo)
        // Upstream's table names the native asset "Sui" (native
        // name) with symbol "SUI" — the app displays the
        // market symbol "SUI", which is the same string
        // here, so no divergence to record (unlike TON's
        // GRAM in Batch 4b).
        assertEquals("SUI", "Sui", upstream.nativeName)
        assertEquals("SUI", "SUI", upstream.nativeSymbol)
    }

    @Test
    fun aptosRegistryMatchesImportedChainData() {
        assertEquals("APT", AptosChains.APTOS.kind)
        assertEquals("Aptos", AptosChains.APTOS.name)
        assertEquals("APT", AptosChains.APTOS.symbol)
        assertEquals(CoinType.APTOS, AptosChains.APTOS.coin)
        assertEquals(637, AptosChains.APTOS.slip44)
        assertEquals(8, AptosChains.APTOS.decimals)
        assertEquals("APTUSDT", AptosChains.APTOS.binancePair)
        assertEquals(1, AptosChains.CHAIN_ID)
        val upstream = ImportedChainData.byUpstreamName("Aptos")
        assertNotNull("no Upstream entry for Aptos", upstream)
        upstream!!
        assertEquals("APT", AptosChains.APTOS.pathForAccount0(), upstream.derivationPath)
        assertEquals("APT", AptosChains.APTOS.slip44.toLong(), upstream.slip44)
        assertEquals("APT", AptosChains.APTOS.decimals, upstream.nativeDecimals)
        assertEquals("APT", ImportedChainData.AddressFormat.HEX_32, upstream.addressFormat)
        assertEquals("APT", "1", upstream.networkId)
        assertEquals("APT", ImportedChainData.UpstreamFamily.APTOS, upstream.family)
        assertEquals("APT", ImportedChainData.DerivationScheme.SLIP10, upstream.derivationScheme)
        assertFalse("APT", upstream.isUtxo)
        // Upstream's table names the native asset "Aptos"
        // (native name) with symbol "APT" — the app
        // displays the market symbol "APT", the same
        // string here, so no divergence to record.
        assertEquals("APT", "Aptos", upstream.nativeName)
        assertEquals("APT", "APT", upstream.nativeSymbol)
    }

    @Test
    fun suiAddressAccount0() {
        assertEquals(suiAddress0, SuiAddress.encode(hex(suiPubkey0)))
    }

    @Test
    fun suiAddressAccount1() {
        assertEquals(suiAddress1, SuiAddress.encode(hex(suiPubkey1)))
    }

    @Test
    fun aptosAddressAccount0() {
        assertEquals(aptosAddress0, AptosAddress.encode(hex(aptosPubkey0)))
    }

    @Test
    fun aptosAddressAccount1() {
        assertEquals(aptosAddress1, AptosAddress.encode(hex(aptosPubkey1)))
    }

    @Test
    fun sha3KnownVectors() {
        // NIST SHA3-256 (not Keccak): the empty string and
        // "abc" are the standard test vectors.
        assertEquals(
            "a7ffc6f8bf1ed76651c14756a061d662f580ff4de43b49fa82d80a4b80f8434a",
            hexOf(AptosAddress.sha3_256(ByteArray(0))),
        )
        assertEquals(
            "3a985da74fe225b2045c172d6bd390bd855f086e3e9d525b46bfe24511431532",
            hexOf(AptosAddress.sha3_256("abc".toByteArray(Charsets.UTF_8))),
        )
    }

    @Test
    fun blake2bKnownVector() {
        // Blake2b-256 of the empty string (RFC 7693 vector).
        assertEquals(
            "0e5751c026e543b2e8ab2eb06099daa1d1e5df47778f7787faab45cdf12fe3a8",
            hexOf(SuiAddress.blake2b256(ByteArray(0))),
        )
    }

    @Test
    fun suiTxDigestFixedVector() {
        // base58(blake2b-256(0x00 0x00 0x00 || 01 02 … 08)) —
        // computed by the independent Python implementation
        // (hashlib.blake2b + the same base58 alphabet).
        val txBytes = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        assertEquals(
            "GVWfA3YP322iYY4gkxV7XnGgznBHYh25g99tN4dajNMc",
            SuiAddress.txDigest(txBytes),
        )
    }

    @Test
    fun suiAddressValidation() {
        assertTrue(SuiAddress.isValid(suiAddress0))
        // Short, unprefixed and non-hex forms are not Sui
        // addresses (Sui is strict: exactly 0x + 64 hex).
        assertFalse(SuiAddress.isValid("0xf967e21c16a4757daafec13ee79c0dc5"))
        assertFalse(SuiAddress.isValid(suiAddress0.removePrefix("0x")))
        assertFalse(SuiAddress.isValid("0x" + "zz".repeat(32)))
        assertFalse(SuiAddress.isValid("0x" + "ab".repeat(33)))
    }

    @Test
    fun aptosAddressValidation() {
        assertTrue(AptosAddress.isValid(aptosAddress0))
        // Aptos accepts short forms ("0x1" is a real
        // address); it rejects empty, unprefixed and
        // over-long forms.
        assertTrue(AptosAddress.isValid("0x1"))
        assertTrue(AptosAddress.isValid("0x00000000000000000000000000000001"))
        assertFalse(AptosAddress.isValid("0x"))
        assertFalse(AptosAddress.isValid("7fe19fac48fe17f4e7b7537093c9a8415ec4d87d89895addbee016964d12c609"))
        assertFalse(AptosAddress.isValid("0x" + "ab".repeat(33)))
        assertFalse(AptosAddress.isValid("0xzz"))
    }

    @Test
    fun aptosAddressNormalise() {
        assertEquals(
            "0x0000000000000000000000000000000000000000000000000000000000000001",
            AptosAddress.normalise("0x1"),
        )
        assertEquals(aptosAddress0, AptosAddress.normalise(aptosAddress0))
        assertNull(AptosAddress.normalise("not an address"))
    }

    @Test
    fun aptosLocalPlanIdIsNotAHash() {
        // OP-APTOS-HASH (11 Dec 2026): the old local
        // "txHash" formula was disproven live and removed.
        // The signer's local value is a correlation id —
        // prefixed, never 0x+64hex, never the bare digest
        // of the signed bytes, stable for the same bytes
        // and different for different bytes.
        val bytes = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val id = AptosAddress.localPlanId(bytes)
        assertTrue(id.startsWith("local-plan-"))
        assertFalse(id.startsWith("0x"))
        assertFalse(id == "0x" + hexOf(AptosAddress.sha3_256(bytes)))
        assertEquals(id, AptosAddress.localPlanId(bytes.copyOf()))
        assertFalse(id == AptosAddress.localPlanId(byteArrayOf(9, 9, 9)))
    }

    @Test
    fun suiParseBalanceZero() {
        // The live shape for the test address on 9 Dec 2026
        // (unfunded: coinBalance "0").
        val balance = SuiParses.parseBalance(
            obj("""{"address":{"balance":{"coinBalance":"0"}}}"""),
        )
        assertEquals(BigInteger.ZERO, balance)
    }

    @Test
    fun suiParseCoins() {
        val coins = SuiParses.parseCoins(
            obj(
                """{"address":{"objects":{"nodes":[{"address":"0x${"ab".repeat(32)}","version":62,"digest":"6Wo5F3S48T33u9rMta9KTRnM5qDibtpBskgkydbWuLMp"}]}}}""",
            ),
        )
        assertEquals(1, coins.size)
        assertEquals("0x" + "ab".repeat(32), coins[0].objectId)
        assertEquals(62L, coins[0].version)
        assertEquals("6Wo5F3S48T33u9rMta9KTRnM5qDibtpBskgkydbWuLMp", coins[0].digest)
    }

    @Test
    fun suiParseEpoch() {
        // The live epoch on 9 Dec 2026 (epoch 1336, reference
        // gas price 100 MIST).
        val epoch = SuiParses.parseEpoch(
            obj("""{"epoch":{"epochId":1336,"referenceGasPrice":"100"}}"""),
        )
        assertEquals(1336L, epoch.epochId)
        assertEquals(100L, epoch.referenceGasPrice)
    }

    @Test
    fun suiParseExecuteSuccess() {
        // A SUCCESS effects block parses without throwing.
        SuiParses.parseExecute(
            obj("""{"executeTransaction":{"effects":{"status":"SUCCESS"}}}"""),
        )
    }

    @Test
    fun suiParseExecuteFailureThrows() {
        try {
            SuiParses.parseExecute(
                obj("""{"executeTransaction":{"effects":{"status":"FAILURE"}}}"""),
            )
            throw AssertionError("expected parseExecute to throw on FAILURE")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("FAILURE"))
        }
    }

    @Test
    fun suiParseTxStatus() {
        val status = SuiParses.parseTxStatus(
            obj(
                """{"transaction":{"digest":"GVWfA3YP322iYY4gkxV7XnGgznBHYh25g99tN4dajNMc","effects":{"status":"success","checkpoint":{"sequenceNumber":354047851}}}}""",
            ),
        )
        assertNotNull(status)
        status!!
        assertEquals("GVWfA3YP322iYY4gkxV7XnGgznBHYh25g99tN4dajNMc", status.digest)
        assertEquals("success", status.status)
        assertEquals(354047851L, status.checkpointSequence)
    }

    @Test
    fun suiParseTxStatusAbsentIsNull() {
        // A null transaction IS the attestation that the
        // service has no record of the digest yet.
        assertNull(
            SuiParses.parseTxStatus(obj("""{"transaction":null}""")),
        )
    }

    @Test
    fun suiParseCheckpoint() {
        // The live tip checkpoint on 9 Dec 2026.
        assertEquals(
            354047851L,
            SuiParses.parseCheckpoint(
                obj("""{"checkpoint":{"sequenceNumber":354047851}}"""),
            ),
        )
    }

    @Test
    fun aptosParseAccount() {
        // The live test-account read on 9 Dec 2026: the
        // vector address exists with sequence 0.
        val account = AptosParses.parseAccount(
            obj(
                """{"sequence_number":"0","authentication_key":"$aptosAddress0"}""",
            ),
        )
        assertEquals(0L, account.sequence)
        assertTrue(account.exists)
    }

    @Test
    fun aptosParseCoinStore() {
        assertEquals(
            BigInteger.valueOf(12_345_678L),
            AptosParses.parseCoinStore(
                obj("""{"data":{"coin":{"value":"12345678"}}}"""),
            ),
        )
        assertEquals(
            BigInteger.ZERO,
            AptosParses.parseCoinStore(obj("""{"data":{"coin":{"value":"0"}}}""")),
        )
    }

    @Test
    fun aptosParseGasPrice() {
        // The live estimate_gas_price shape on 9 Dec 2026.
        assertEquals(
            100L,
            AptosParses.parseGasPrice(
                obj(
                    """{"deprioritized_gas_estimate":100,"gas_estimate":100,"prioritized_gas_estimate":150}""",
                ),
            ),
        )
    }

    @Test
    fun aptosParseLedger() {
        // The live ledger-info shape on 9 Dec 2026.
        assertEquals(
            8_432_760_631L,
            AptosParses.parseLedger(
                obj(
                    """{"chain_id":1,"epoch":"18295","ledger_version":"8432760631","block_height":"1240134864"}""",
                ),
            ),
        )
    }

    @Test
    fun aptosParseBroadcast() {
        val hash = "0x" + "ab".repeat(32)
        assertEquals(hash, AptosParses.parseBroadcast(obj("""{"hash":"$hash"}""")))
        try {
            AptosParses.parseBroadcast(obj("""{"hash":"short"}"""))
            throw AssertionError("expected parseBroadcast to throw on a malformed hash")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("malformed hash"))
        }
    }

    @Test
    fun aptosParseBroadcastRejection() {
        // The live rejection shape for a garbage submission
        // on 9 Dec 2026 (vm_error, INVALID_SIGNATURE).
        assertEquals(
            "Aptos broadcast rejected (vm_error): Invalid transaction: Type: Validation Code: INVALID_SIGNATURE",
            AptosParses.parseBroadcastRejection(
                """{"message":"Invalid transaction: Type: Validation Code: INVALID_SIGNATURE","error_code":"vm_error","vm_error_code":0}""",
            ),
        )
        assertNull(AptosParses.parseBroadcastRejection("""{"not":"a rejection"}"""))
    }

    @Test
    fun aptosParseTxByHash() {
        val hash = "0x" + "cd".repeat(32)
        val tx = AptosParses.parseTxByHash(
            obj("""{"version":"8432760631","hash":"$hash","success":true}"""),
        )
        assertEquals(8_432_760_631L, tx.version)
        assertEquals(hash, tx.hash)
        assertTrue(tx.success)
    }

    @Test
    fun noUpstreamEndpointsInSui() {
        // The licence guard: no Upstream endpoint string may
        // appear in the Sui endpoint list (or anywhere in
        // the new code — the instrumented test covers the
        // wider sweep; this pins the list itself).
        for (endpoint in SuiEndpoints.ALL) {
            assertFalse(endpoint, endpoint.contains("gemwallet", ignoreCase = true))
            assertFalse(endpoint, endpoint.contains("gemnodes", ignoreCase = true))
            assertFalse(endpoint, endpoint.contains("api.gemwallet", ignoreCase = true))
        }
        assertEquals("https://graphql.mainnet.sui.io/graphql", SuiEndpoints.GRAPHQL)
    }

    @Test
    fun noUpstreamEndpointsInAptos() {
        for (endpoint in AptosEndpoints.ALL) {
            assertFalse(endpoint, endpoint.contains("gemwallet", ignoreCase = true))
            assertFalse(endpoint, endpoint.contains("gemnodes", ignoreCase = true))
            assertFalse(endpoint, endpoint.contains("api.gemwallet", ignoreCase = true))
        }
        assertEquals("https://fullnode.mainnet.aptoslabs.com/v1", AptosEndpoints.FULLNODE)
        assertEquals("https://api.mainnet.aptoslabs.com/v1", AptosEndpoints.API_MAINNET)
    }

    @Test
    fun sentinelsDistinct() {
        assertEquals(-19L, SuiChains.chainIdFor("SUI"))
        assertEquals(-20L, AptosChains.chainIdFor("APT"))
        assertEquals(-19L, AssetKeys.SUI_CHAIN_ID)
        assertEquals(-20L, AssetKeys.APTOS_CHAIN_ID)
        assertEquals(-17L, TonChains.chainIdFor("TON"))
        assertEquals(-18L, TronChains.chainIdFor("TRX"))
        val ids = setOf(
            SuiChains.chainIdFor("SUI"), AptosChains.chainIdFor("APT"),
            TonChains.chainIdFor("TON"), TronChains.chainIdFor("TRX"),
        )
        assertEquals(4, ids.size)
    }

    @Test
    fun sendAndHistoryFlags() {
        // Both chains send (broadcast proven live — see the
        // instrumented test); neither has a history reader
        // in this batch — recorded honestly, never faked.
        assertTrue(SuiChains.SUI.sendEnabled)
        assertTrue(AptosChains.APTOS.sendEnabled)
        // RECHECK F2: GraphQL + indexer readers built.
        assertTrue(SuiChains.SUI.historyAvailable)
        assertTrue(AptosChains.APTOS.historyAvailable)
    }


    @Test
    fun feePins() {
        // The Sui gas-budget cap (0.01 SUI) and the Aptos
        // max-gas cap (20,000 units — the node rejects
        // 2,000–5,100 as below the intrinsic minimum for
        // a transfer) with its 600 s TTL.
        assertEquals(10_000_000L, SuiChains.GAS_BUDGET_MIST)
        assertEquals(10, SuiChains.MAX_INPUT_COINS)
        assertEquals(20_000L, AptosChains.MAX_GAS_AMOUNT)
        assertEquals(600L, AptosChains.TX_TTL_SECONDS)
    }
}
