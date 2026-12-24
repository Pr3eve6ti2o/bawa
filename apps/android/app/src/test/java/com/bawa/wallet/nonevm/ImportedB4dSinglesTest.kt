package com.bawa.wallet.nonevm

import com.bawa.wallet.accounting.AssetKeys
import com.bawa.wallet.chains.ImportedChainData
import java.math.BigInteger
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import wallet.core.jni.CoinType

/**
 * UPSTREAM-DATA Batch 4d (R6): the six remaining singles —
 * XRP, Near, Stellar, Algorand, Polkadot, Cardano —
 * registry cross-check against Upstream's T1 data, addresses
 * pinned against independent test vectors, service parses
 * pinned against live-probe response shapes, availability
 * states, fee pins, price-alert keys, and the
 * no-Upstream-endpoint guard.
 *
 * TEST VECTORS: computed 9 Dec 2026 by an independent
 * pure-Python implementation from the test mnemonic
 * "abandon"×23 + " art" (script
 * ~/workspace/importedb4d-vectors.py, reusing the
 * importedb4b-vectors.py SLIP-10 ed25519 and the importedb3
 * secp256k1 helpers). They are NOT WalletCore output —
 * the instrumented test asserts WalletCore agrees with
 * them on-device. Where no pure-Python path exists
 * (Polkadot's signed-extrinsic assembly, Cardano
 * BIP32-Ed25519), the codec
 * is pinned against published spec vectors instead
 * (the SS58 Alice vectors, the published Cardanoscan
 * address) and the instrumented test arbitrates the
 * derivation against WalletCore's own default — see
 * branches/IMPORTEDB4d-singles.md for the per-chain method.
 *
 * Live-probe fixtures: response shapes as returned by
 * the endpoints on 9 Dec 2026 (rippled s1.ripple.com,
 * NEAR rpc.mainnet.near.org, Horizon, Algonode,
 * Asset Hub RPC, Koios — see
 * branches/IMPORTEDB4d-singles.md for the full probe log);
 * values are fixture values, the shapes are the live
 * ones.
 */
class ImportedB4dSinglesTest {

    // -- independent test vectors (Python, "abandon"×23 + " art") --

    // XRP account 0 (BIP-44 m/44'/144'/0'/0/0): the HASH160
    // of the compressed secp256k1 public key; the address is
    // the Ripple-alphabet base58check of it.
    private val xrpHash1600 = "cfda3a3137d5ea354e52aa053b63e28f248c2710"
    private val xrpAddress0 = "rKxpJQ6hLWYbo7p1oo7WHjrcrRFv1TUQeC"
    // XRP account 1 (m/44'/144'/0'/0/1).
    private val xrpHash1601 = "9f32d5e89f51b28b5076dbff731287865cb6ffd0"
    private val xrpAddress1 = "rEWmLcu69zDU34a4inS1ws5BTEcwU2XJHk"
    // A published XRP address (not ours): its payload decodes
    // to this 20-byte account ID.
    private val xrpPublishedAddress = "r9cZA1mLK5R5Am25ArfXFmqgNwjZgnfk59"
    private val xrpPublishedPayload = "5e7b112523f68d2f5e879db4eac51c6698a69304"

    // NEAR account 0 (SLIP-10 m/44'/397'/0'): the ed25519
    // public key; the address IS the 64 lowercase hex of it.
    private val nearPubkey0 =
        "5cd11aa446d8db56ace1bd3781673e351af6481b86c4660a8acd424973f9827b"
    private val nearAddress0 = nearPubkey0
    // NEAR account 1 (m/44'/397'/1').
    private val nearPubkey1 =
        "a0c3dfd547d0f96cd0bdd6d682c164014dd7a60e9eb3ac7a3342d36f641bdc9d"
    private val nearAddress1 = nearPubkey1

    // Stellar account 0 (SLIP-10 m/44'/148'/0'): the ed25519
    // public key; the address is its StrKey encoding.
    private val xlmPubkey0 =
        "77310902f2978533fa7dfea07a2dc0b4138be38606c2000dfbc6ca6603fd1493"
    private val xlmAddress0 = "GB3TCCIC6KLYKM72PX7KA6RNYC2BHC7DQYDMEAAN7PDMUZQD7UKJGSSY"
    // Stellar account 1 (m/44'/148'/1').
    private val xlmPubkey1 =
        "469e98d6ffb8bb0e6a6e336b956e9ac53416d0192ba399f1908087aeb1576551"
    private val xlmAddress1 = "GBDJ5GGW764LWDTKNYZWXFLOTLCTIFWQDEV2HGPRSCAIPLVRK5SVDXQZ"

    // Algorand account 0 (SLIP-10 m/44'/283'/0'/0'/0'): the
    // ed25519 public key; the address is its base32 encoding
    // with the SHA-512/256 checksum.
    private val algoPubkey0 =
        "d8c47ba953042c1d3e207e3684321ad9789e634cefe828d7990de209c1a04623"
    private val algoAddress0 = "3DCHXKKTAQWB2PRAPY3IIMQ23F4J4Y2M57UCRV4ZBXRATQNAIYR7CPOPG4"
    // Algorand account 1 (m/44'/283'/1'/0'/0').
    private val algoPubkey1 =
        "730d764ec72f6ccbb1fc6915a1a62158c6a82d097770098a902614755e648a6d"
    private val algoAddress1 = "OMGXMTWHF5WMXMP4NEK2DJRBLDDKQLIJO5YATCUQEYKHKXTERJWUC42UVM"
    // The Algorand zero address (32 zero bytes) — the
    // published ZeroAddress vector.
    private val algoZeroAddress = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAY5HFKQ"

    // Polkadot: Alice's public key (the published subkey
    // vector) — prefix 42 (generic Substrate) and prefix 0
    // (Polkadot) encodings.
    private val alicePubkey =
        "d43593c715fdd31c61141abd04a99fd6822c8558854ccde39a5684e7a56da27d"
    private val aliceSs58Generic = "5GrwvaEF5zXb26Fz9rcQpDWS57CtERHpNehXCPcNoHGKutQY"
    private val aliceSs58Polkadot = "15oF4uVJwmo4TdGW7VfQxNLavjCXviqxT9S1MgbjMNHr6Sp5"

    // Cardano: a published Cardanoscan address (not ours):
    // a base address, header 0x01, with these key hashes.
    private val adaPublishedAddress =
        "addr1qxd0fjtrluvcwyp50nlnzjlnagjmp9ef7y7ny6xksjyq4uwjgjyrkamu3ph7tz9shg0fxv6ksyada4se6qvgmwdgkk2s7fetjk"
    private val adaPublishedPaymentHash = "9af4c963ff198710347cff314bf3ea25b09729f13d3268d684880af1"
    private val adaPublishedStakeHash = "d244883b777c886fe588b0ba1e933356813aded619d0188db9a8b595"

    private fun hex(s: String): ByteArray {
        val out = ByteArray(s.length / 2)
        for (i in out.indices) out[i] = s.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        return out
    }

    private fun hexOf(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    private fun obj(json: String): JsonObject = NonEvmHttp.parse(json).jsonObject

    private fun arr(json: String): JsonArray = NonEvmHttp.parse(json).jsonArray

    // -- registry --

    @Test
    fun xrpRegistryMatchesImportedChainData() {
        assertEquals("XRP", SinglesChains.XRP.kind)
        assertEquals("XRP", SinglesChains.XRP.name)
        assertEquals("XRP", SinglesChains.XRP.symbol)
        assertEquals(CoinType.XRP, SinglesChains.XRP.coin)
        assertEquals(144, SinglesChains.XRP.slip44)
        assertEquals(6, SinglesChains.XRP.decimals)
        assertEquals("XRPUSDT", SinglesChains.XRP.binancePair)
        val upstream = ImportedChainData.byUpstreamName("Xrp")
        assertNotNull("no Upstream entry for Xrp", upstream)
        upstream!!
        assertEquals("XRP", SinglesChains.XRP.pathForAccount0(), upstream.derivationPath)
        assertEquals("XRP", SinglesChains.XRP.slip44.toLong(), upstream.slip44)
        assertEquals("XRP", SinglesChains.XRP.decimals, upstream.nativeDecimals)
        assertEquals("XRP", ImportedChainData.AddressFormat.XRP_CLASSIC, upstream.addressFormat)
        assertEquals("XRP", "0", upstream.networkId)
        assertEquals("XRP", ImportedChainData.UpstreamFamily.XRP, upstream.family)
        assertEquals("XRP", ImportedChainData.DerivationScheme.BIP44, upstream.derivationScheme)
        assertFalse("XRP", upstream.isUtxo)
        assertEquals("XRP", "XRP", upstream.nativeName)
        assertEquals("XRP", "XRP", upstream.nativeSymbol)
    }

    @Test
    fun nearRegistryMatchesImportedChainData() {
        assertEquals("NEAR", SinglesChains.NEAR.kind)
        assertEquals("Near", SinglesChains.NEAR.name)
        assertEquals("NEAR", SinglesChains.NEAR.symbol)
        assertEquals(CoinType.NEAR, SinglesChains.NEAR.coin)
        assertEquals(397, SinglesChains.NEAR.slip44)
        assertEquals(24, SinglesChains.NEAR.decimals)
        assertEquals("NEARUSDT", SinglesChains.NEAR.binancePair)
        val upstream = ImportedChainData.byUpstreamName("Near")
        assertNotNull("no Upstream entry for Near", upstream)
        upstream!!
        assertEquals("NEAR", SinglesChains.NEAR.pathForAccount0(), upstream.derivationPath)
        assertEquals("NEAR", SinglesChains.NEAR.slip44.toLong(), upstream.slip44)
        assertEquals("NEAR", SinglesChains.NEAR.decimals, upstream.nativeDecimals)
        assertEquals("NEAR", ImportedChainData.AddressFormat.NEAR_ACCOUNT, upstream.addressFormat)
        assertEquals("NEAR", "mainnet", upstream.networkId)
        assertEquals("NEAR", ImportedChainData.UpstreamFamily.NEAR, upstream.family)
        assertEquals("NEAR", ImportedChainData.DerivationScheme.SLIP10, upstream.derivationScheme)
        assertFalse("NEAR", upstream.isUtxo)
        assertEquals("NEAR", "Near", upstream.nativeName)
        assertEquals("NEAR", "NEAR", upstream.nativeSymbol)
    }

    @Test
    fun xlmRegistryMatchesImportedChainData() {
        assertEquals("XLM", SinglesChains.XLM.kind)
        assertEquals("Stellar", SinglesChains.XLM.name)
        assertEquals("XLM", SinglesChains.XLM.symbol)
        assertEquals(CoinType.STELLAR, SinglesChains.XLM.coin)
        assertEquals(148, SinglesChains.XLM.slip44)
        assertEquals(7, SinglesChains.XLM.decimals)
        assertEquals("XLMUSDT", SinglesChains.XLM.binancePair)
        val upstream = ImportedChainData.byUpstreamName("Stellar")
        assertNotNull("no Upstream entry for Stellar", upstream)
        upstream!!
        assertEquals("XLM", SinglesChains.XLM.pathForAccount0(), upstream.derivationPath)
        assertEquals("XLM", SinglesChains.XLM.slip44.toLong(), upstream.slip44)
        assertEquals("XLM", SinglesChains.XLM.decimals, upstream.nativeDecimals)
        assertEquals("XLM", ImportedChainData.AddressFormat.STELLAR_STRKEY, upstream.addressFormat)
        assertEquals("XLM", "Public Global Stellar Network ; September 2015", upstream.networkId)
        assertEquals("XLM", ImportedChainData.UpstreamFamily.STELLAR, upstream.family)
        assertEquals("XLM", ImportedChainData.DerivationScheme.SLIP10, upstream.derivationScheme)
        assertFalse("XLM", upstream.isUtxo)
        assertEquals("XLM", "Stellar", upstream.nativeName)
        assertEquals("XLM", "XLM", upstream.nativeSymbol)
    }

    @Test
    fun algoRegistryMatchesImportedChainData() {
        assertEquals("ALGO", SinglesChains.ALGO.kind)
        assertEquals("Algorand", SinglesChains.ALGO.name)
        assertEquals("ALGO", SinglesChains.ALGO.symbol)
        assertEquals(CoinType.ALGORAND, SinglesChains.ALGO.coin)
        assertEquals(283, SinglesChains.ALGO.slip44)
        assertEquals(6, SinglesChains.ALGO.decimals)
        assertEquals("ALGOUSDT", SinglesChains.ALGO.binancePair)
        val upstream = ImportedChainData.byUpstreamName("Algorand")
        assertNotNull("no Upstream entry for Algorand", upstream)
        upstream!!
        assertEquals("ALGO", SinglesChains.ALGO.pathForAccount0(), upstream.derivationPath)
        assertEquals("ALGO", SinglesChains.ALGO.slip44.toLong(), upstream.slip44)
        assertEquals("ALGO", SinglesChains.ALGO.decimals, upstream.nativeDecimals)
        assertEquals("ALGO", ImportedChainData.AddressFormat.ALGORAND_BASE32, upstream.addressFormat)
        assertEquals("ALGO", "mainnet-v1.0", upstream.networkId)
        assertEquals("ALGO", ImportedChainData.UpstreamFamily.ALGORAND, upstream.family)
        assertEquals("ALGO", ImportedChainData.DerivationScheme.SLIP10, upstream.derivationScheme)
        assertFalse("ALGO", upstream.isUtxo)
        assertEquals("ALGO", "Algorand", upstream.nativeName)
        assertEquals("ALGO", "ALGO", upstream.nativeSymbol)
    }

    @Test
    fun dotRegistryMatchesImportedChainData() {
        assertEquals("DOT", SinglesChains.DOT.kind)
        assertEquals("Polkadot", SinglesChains.DOT.name)
        assertEquals("DOT", SinglesChains.DOT.symbol)
        assertEquals(CoinType.POLKADOT, SinglesChains.DOT.coin)
        assertEquals(354, SinglesChains.DOT.slip44)
        assertEquals(10, SinglesChains.DOT.decimals)
        assertEquals("DOTUSDT", SinglesChains.DOT.binancePair)
        val upstream = ImportedChainData.byUpstreamName("Polkadot")
        assertNotNull("no Upstream entry for Polkadot", upstream)
        upstream!!
        assertEquals("DOT", SinglesChains.DOT.pathForAccount0(), upstream.derivationPath)
        assertEquals("DOT", SinglesChains.DOT.slip44.toLong(), upstream.slip44)
        assertEquals("DOT", SinglesChains.DOT.decimals, upstream.nativeDecimals)
        assertEquals("DOT", ImportedChainData.AddressFormat.SS58, upstream.addressFormat)
        assertEquals("DOT", "Polkadot Asset Hub", upstream.networkId)
        assertEquals("DOT", ImportedChainData.UpstreamFamily.POLKADOT, upstream.family)
        assertEquals("DOT", ImportedChainData.DerivationScheme.SLIP10, upstream.derivationScheme)
        assertFalse("DOT", upstream.isUtxo)
        assertEquals("DOT", "Polkadot", upstream.nativeName)
        assertEquals("DOT", "DOT", upstream.nativeSymbol)
    }

    @Test
    fun adaRegistryMatchesImportedChainData() {
        assertEquals("ADA", SinglesChains.ADA.kind)
        assertEquals("Cardano", SinglesChains.ADA.name)
        assertEquals("ADA", SinglesChains.ADA.symbol)
        assertEquals(CoinType.CARDANO, SinglesChains.ADA.coin)
        assertEquals(1815, SinglesChains.ADA.slip44)
        assertEquals(6, SinglesChains.ADA.decimals)
        assertEquals("ADAUSDT", SinglesChains.ADA.binancePair)
        val upstream = ImportedChainData.byUpstreamName("Cardano")
        assertNotNull("no Upstream entry for Cardano", upstream)
        upstream!!
        assertEquals("ADA", SinglesChains.ADA.pathForAccount0(), upstream.derivationPath)
        assertEquals("ADA", SinglesChains.ADA.slip44.toLong(), upstream.slip44)
        assertEquals("ADA", SinglesChains.ADA.decimals, upstream.nativeDecimals)
        assertEquals("ADA", ImportedChainData.AddressFormat.CARDANO_BECH32, upstream.addressFormat)
        assertEquals("ADA", "764824073", upstream.networkId)
        assertEquals("ADA", ImportedChainData.UpstreamFamily.CARDANO, upstream.family)
        assertEquals("ADA", ImportedChainData.DerivationScheme.CARDANO, upstream.derivationScheme)
        // Cardano IS a UTXO chain in Upstream's table (the only
        // one of the six) — the app's Cardano track plans
        // over UTXOs for the same reason.
        assertTrue("ADA", upstream.isUtxo)
        assertEquals("ADA", "Cardano", upstream.nativeName)
        assertEquals("ADA", "ADA", upstream.nativeSymbol)
    }

    @Test
    fun singlesRegistryHasSixChains() {
        assertEquals(6, SinglesChains.ALL.size)
        assertEquals(
            listOf("XRP", "NEAR", "XLM", "ALGO", "DOT", "ADA"),
            SinglesChains.ALL.map { it.kind },
        )
        for (chain in SinglesChains.ALL) {
            assertEquals(chain, SinglesChains.byKind(chain.kind))
            assertTrue(SinglesChains.isSinglesKind(chain.kind))
        }
        assertNull(SinglesChains.byKind("FOO"))
        assertFalse(SinglesChains.isSinglesKind("FOO"))
        assertEquals(-21L, SinglesChains.chainIdFor("XRP"))
        assertEquals(-22L, SinglesChains.chainIdFor("NEAR"))
        assertEquals(-23L, SinglesChains.chainIdFor("XLM"))
        assertEquals(-24L, SinglesChains.chainIdFor("ALGO"))
        assertEquals(-25L, SinglesChains.chainIdFor("DOT"))
        assertEquals(-26L, SinglesChains.chainIdFor("ADA"))
        assertEquals(-21L, AssetKeys.XRP_CHAIN_ID)
        assertEquals(-22L, AssetKeys.NEAR_CHAIN_ID)
        assertEquals(-23L, AssetKeys.XLM_CHAIN_ID)
        assertEquals(-24L, AssetKeys.ALGO_CHAIN_ID)
        assertEquals(-25L, AssetKeys.DOT_CHAIN_ID)
        assertEquals(-26L, AssetKeys.ADA_CHAIN_ID)
        val ids = SinglesChains.ALL.map { SinglesChains.chainIdFor(it.kind) }.toSet()
        assertEquals(6, ids.size)
    }

    @Test
    fun feePins() {
        assertEquals(1_000_000L, SinglesFees.XRP_RESERVE_DROPS)
        assertEquals(12L, SinglesFees.XRP_MIN_FEE_DROPS)
        assertEquals(4_294_967_295L, SinglesFees.XRP_MAX_DESTINATION_TAG)
        assertEquals(1_000_000_000_000L, SinglesFees.NEAR_GAS_FOR_TRANSFER)
        assertEquals(1_000_000L, SinglesFees.XLM_MIN_BALANCE_STROOPS)
        assertEquals(100L, SinglesFees.XLM_MIN_FEE_STROOPS)
        assertEquals(1_000L, SinglesFees.ALGO_MIN_FEE_MICRO)
        assertEquals(100_000L, SinglesFees.ALGO_MIN_BALANCE_MICRO)
        assertEquals(BigInteger.valueOf(1_000_000_000L), SinglesFees.DOT_EXISTENTIAL_DEPOSIT)
        assertEquals(1_000_000L, SinglesFees.ADA_MIN_UTXO_LOVELACE)
    }

    @Test
    fun sendAndHistoryFlags() {
        // All six send (broadcast proven live — see the
        // instrumented test); none has a history reader
        // in this batch — recorded honestly, never faked.
        for (chain in SinglesChains.ALL) {
            assertTrue(chain.kind, chain.sendEnabled)
            // RECHECK F2: Cardano (Koios) reader built;
            // the other five singles remain without one.
            if (chain.kind == "ADA") {
                assertTrue(chain.kind, chain.historyAvailable)
            } else {
                assertFalse(chain.kind, chain.historyAvailable)
            }
        }
    }

    // -- codecs: XRP --

    @Test
    fun xrpAddressAccount0() {
        assertEquals(xrpAddress0, XrpAddress.encode(hex(xrpHash1600)))
    }

    @Test
    fun xrpAddressAccount1() {
        assertEquals(xrpAddress1, XrpAddress.encode(hex(xrpHash1601)))
    }

    @Test
    fun xrpPublishedAddressDecodes() {
        assertEquals(xrpPublishedPayload, hexOf(XrpAddress.decode(xrpPublishedAddress)!!))
    }

    @Test
    fun xrpAddressValidation() {
        assertTrue(XrpAddress.isValid(xrpAddress0))
        assertTrue(XrpAddress.isValid(xrpAddress1))
        assertTrue(XrpAddress.isValid(xrpPublishedAddress))
        // The Bitcoin alphabet produces a "1…" address no
        // XRP wallet recognises — the first revision of the
        // Python vectors made exactly this mistake.
        assertFalse(XrpAddress.isValid("1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa"))
        assertFalse(XrpAddress.isValid("rKxpJQ6hLWYbo7p1oo7WHjrcrRFv1TUQeD"))
        assertFalse(XrpAddress.isValid("not an address"))
        assertFalse(XrpAddress.isValid(""))
    }

    @Test
    fun xrpAddressRoundTrip() {
        assertEquals(xrpHash1600, hexOf(XrpAddress.decode(xrpAddress0)!!))
        assertEquals(xrpHash1601, hexOf(XrpAddress.decode(xrpAddress1)!!))
    }

    // -- codecs: NEAR --

    @Test
    fun nearAddressAccount0() {
        assertEquals(nearAddress0, NearAddress.encode(hex(nearPubkey0)))
    }

    @Test
    fun nearAddressAccount1() {
        assertEquals(nearAddress1, NearAddress.encode(hex(nearPubkey1)))
    }

    @Test
    fun nearAddressValidation() {
        assertTrue(NearAddress.isValid(nearAddress0))
        assertTrue(NearAddress.isValid("alice.near"))
        assertTrue(NearAddress.isValid("poolv1.near"))
        assertFalse(NearAddress.isValid("ALICE.near"))
        assertFalse(NearAddress.isValid("-alice.near"))
        assertFalse(NearAddress.isValid("alice..near"))
        assertFalse(NearAddress.isValid("a"))
        assertFalse(NearAddress.isValid(""))
        assertFalse(NearAddress.isValid("alice near"))
    }

    // -- codecs: Stellar --

    @Test
    fun xlmAddressAccount0() {
        assertEquals(xlmAddress0, StellarAddress.encode(hex(xlmPubkey0)))
    }

    @Test
    fun xlmAddressAccount1() {
        assertEquals(xlmAddress1, StellarAddress.encode(hex(xlmPubkey1)))
    }

    @Test
    fun xlmAddressValidation() {
        assertTrue(StellarAddress.isValid(xlmAddress0))
        assertTrue(StellarAddress.isValid(xlmAddress1))
        // A flipped final character breaks the CRC.
        assertFalse(StellarAddress.isValid(xlmAddress0.dropLast(1) + "T"))
        assertFalse(StellarAddress.isValid("GAAZI4TCR3TY5OJHCTJC2A4QSY6CFSJDNVHQKZJQYHILX2KJX4QFH"))
        assertFalse(StellarAddress.isValid("not an address"))
    }

    @Test
    fun xlmAddressRoundTrip() {
        assertEquals(xlmPubkey0, hexOf(StellarAddress.decode(xlmAddress0)!!))
        assertEquals(xlmPubkey1, hexOf(StellarAddress.decode(xlmAddress1)!!))
    }

    // -- codecs: Algorand --

    @Test
    fun algoAddressAccount0() {
        assertEquals(algoAddress0, AlgorandAddress.encode(hex(algoPubkey0)))
    }

    @Test
    fun algoAddressAccount1() {
        assertEquals(algoAddress1, AlgorandAddress.encode(hex(algoPubkey1)))
    }

    @Test
    fun algoZeroAddressVector() {
        // The published ZeroAddress vector (32 zero bytes).
        assertEquals(algoZeroAddress, AlgorandAddress.encode(ByteArray(32)))
    }

    @Test
    fun algoAddressValidation() {
        assertTrue(AlgorandAddress.isValid(algoAddress0))
        assertTrue(AlgorandAddress.isValid(algoZeroAddress))
        assertFalse(AlgorandAddress.isValid(algoAddress0.dropLast(1) + "A"))
        assertFalse(AlgorandAddress.isValid("not an address"))
    }

    @Test
    fun algoAddressRoundTrip() {
        assertEquals(algoPubkey0, hexOf(AlgorandAddress.decode(algoAddress0)!!))
        assertEquals(algoPubkey1, hexOf(AlgorandAddress.decode(algoAddress1)!!))
    }

    // -- codecs: SS58 --

    @Test
    fun ss58AlicePrefix42() {
        assertEquals(aliceSs58Generic, Ss58Address.encode(42, hex(alicePubkey)))
    }

    @Test
    fun ss58AlicePrefix0() {
        assertEquals(aliceSs58Polkadot, Ss58Address.encode(0, hex(alicePubkey)))
    }

    @Test
    fun ss58Validation() {
        assertTrue(Ss58Address.isValidPolkadot(aliceSs58Polkadot))
        // The generic-prefix form is a valid SS58 address
        // but NOT a Polkadot (prefix 0) address.
        assertFalse(Ss58Address.isValidPolkadot(aliceSs58Generic))
        val decoded = Ss58Address.decode(aliceSs58Polkadot)!!
        assertEquals(0, decoded.first)
        assertEquals(alicePubkey, hexOf(decoded.second))
        val decodedGeneric = Ss58Address.decode(aliceSs58Generic)!!
        assertEquals(42, decodedGeneric.first)
        assertEquals(alicePubkey, hexOf(decodedGeneric.second))
        assertFalse(Ss58Address.isValidPolkadot("not an address"))
        assertFalse(Ss58Address.isValidPolkadot(aliceSs58Polkadot.dropLast(1) + "a"))
    }

    // -- codecs: Cardano --

    @Test
    fun cardanoPublishedAddressDecodes() {
        val decoded = CardanoAddress.decode(adaPublishedAddress)
        assertNotNull(decoded)
        decoded!!
        assertEquals(0x01.toByte(), decoded.first)
        assertEquals(adaPublishedPaymentHash, hexOf(decoded.second))
        assertEquals(adaPublishedStakeHash, hexOf(decoded.third!!))
    }

    @Test
    fun cardanoBaseRoundTrip() {
        // Fixed pubkeys (not mnemonic-derived): the codec
        // itself is what this pins — the derivation is
        // arbitrated on-device by the instrumented test.
        val pay = hex("00".repeat(31) + "01")
        val stake = hex("00".repeat(31) + "02")
        val address = CardanoAddress.encodeBase(pay, stake)
        assertTrue(address.startsWith("addr1"))
        val decoded = CardanoAddress.decode(address)
        assertNotNull(decoded)
        decoded!!
        assertEquals(0x01.toByte(), decoded.first)
        assertEquals(hexOf(SinglesHash.blake2b224(pay)), hexOf(decoded.second))
        assertEquals(hexOf(SinglesHash.blake2b224(stake)), hexOf(decoded.third!!))
    }

    @Test
    fun cardanoEnterpriseRoundTrip() {
        val pay = hex("00".repeat(31) + "03")
        val address = CardanoAddress.encodeEnterprise(pay)
        assertTrue(address.startsWith("addr1"))
        val decoded = CardanoAddress.decode(address)
        assertNotNull(decoded)
        decoded!!
        assertEquals(0x61.toByte(), decoded.first)
        assertEquals(hexOf(SinglesHash.blake2b224(pay)), hexOf(decoded.second))
        assertNull(decoded.third)
    }

    @Test
    fun cardanoAddressValidation() {
        assertTrue(CardanoAddress.isValid(adaPublishedAddress))
        assertFalse(CardanoAddress.isValid(adaPublishedAddress.dropLast(1) + "a"))
        assertFalse(CardanoAddress.isValid("addr1qx2fxv2umyhttkxyxp8x0dlpdt3k6cwng5pxj3jhsydz3jcu5d8ps7zex2k2xt3uqxgjqnnj83ws8lhrn648jjx9wrdfv"))
        assertFalse(CardanoAddress.isValid("not an address"))
    }

    // -- codecs: shared helpers --

    @Test
    fun base32RoundTrip() {
        val bytes = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 255.toByte(), 0, 127)
        val encoded = Base32.encode(bytes)
        assertTrue(encoded.all { it in 'A'..'Z' || it in '2'..'7' })
        assertEquals(hexOf(bytes), hexOf(Base32.decode(encoded)!!))
        assertNull(Base32.decode("not-base32!"))
        assertNull(Base32.decode("MY======"))
    }

    @Test
    fun blake2bKnownVector() {
        // Blake2b-256 of the empty string (RFC 7693 vector).
        assertEquals(
            "0e5751c026e543b2e8ab2eb06099daa1d1e5df47778f7787faab45cdf12fe3a8",
            hexOf(SinglesHash.blake2b256(ByteArray(0))),
        )
    }

    @Test
    fun xxhash64EmptyVector() {
        // The xxhash64 empty-input vector (seed 0).
        assertEquals(
            "ef46db3751d8e999",
            java.lang.Long.toHexString(XxHash64.hash(ByteArray(0), 0L)),
        )
    }

    @Test
    fun twox128KnownConstants() {
        // The well-known Substrate storage-prefix constants.
        assertEquals(
            "26aa394eea5630e07c48ae0c9558cef7",
            hexOf(PolkadotStorage.twox128("System".toByteArray(Charsets.UTF_8))),
        )
        assertEquals(
            "b99d880ec681799c0cf30e8886371da9",
            hexOf(PolkadotStorage.twox128("Account".toByteArray(Charsets.UTF_8))),
        )
    }

    @Test
    fun polkadotAccountKeyShape() {
        val key = PolkadotStorage.accountKey(hex(alicePubkey))
        assertTrue(key.startsWith("0x"))
        assertEquals(2 + 160, key.length)
        assertTrue(key.startsWith("0x26aa394eea5630e07c48ae0c9558cef7b99d880ec681799c0cf30e8886371da9"))
        assertTrue(key.endsWith(alicePubkey))
    }

    @Test
    fun polkadotAccountInfoParse() {
        // An 80-byte AccountInfo: nonce 296, consumers 0,
        // providers 1, sufficients 0, free 1234567890123,
        // reserved 0, frozen 0, flags 0.
        val bytes = ByteArray(80)
        fun u32(offset: Int, value: Long) {
            for (i in 0 until 4) bytes[offset + i] = ((value shr (8 * i)) and 0xff).toByte()
        }
        fun u128(offset: Int, value: Long) {
            for (i in 0 until 8) bytes[offset + i] = ((value shr (8 * i)) and 0xff).toByte()
        }
        u32(0, 296L)
        u32(4, 0L)
        u32(8, 1L)
        u32(12, 0L)
        u128(16, 1_234_567_890_123L)
        val account = PolkadotParses.parseAccountInfo(
            obj("""{"result":"0x${hexOf(bytes)}"}"""),
        )
        assertEquals(296L, account.nonce)
        assertEquals(BigInteger.valueOf(1_234_567_890_123L), account.freePlancks)
        assertTrue(account.exists)
    }

    @Test
    fun scaleCompactVectors() {
        // SCALE compact integers, hand-computed from the
        // Substrate spec (mode boundaries at 64, 16384
        // and 2^30).
        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
        assertEquals("00", hex(NonEvmSigner.scaleCompact(BigInteger.ZERO)))
        assertEquals("04", hex(NonEvmSigner.scaleCompact(BigInteger.ONE)))
        assertEquals("fc", hex(NonEvmSigner.scaleCompact(BigInteger.valueOf(63))))
        assertEquals("0101", hex(NonEvmSigner.scaleCompact(BigInteger.valueOf(64))))
        assertEquals("fdff", hex(NonEvmSigner.scaleCompact(BigInteger.valueOf(16383))))
        assertEquals("02000100", hex(NonEvmSigner.scaleCompact(BigInteger.valueOf(16384))))
        assertEquals("feffffff", hex(NonEvmSigner.scaleCompact(BigInteger.valueOf((1 shl 30) - 1))))
        assertEquals(
            "0300000040",
            hex(NonEvmSigner.scaleCompact(BigInteger.valueOf(1L shl 30))),
        )
        // A whole-DOT-scale value (10^10 plancks) takes
        // the big-integer mode: header 0x07 + 5 LE bytes.
        assertEquals(
            "0700e40b5402",
            hex(NonEvmSigner.scaleCompact(BigInteger.valueOf(10_000_000_000L))),
        )
    }

    @Test
    fun mortalEraVectors() {
        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
        // The era bytes inside the B4d proof extrinsic:
        // period 64 at block 24187775 (phase 63).
        assertEquals("f503", hex(NonEvmSigner.mortalEraBytes(64, 24187775)))
        // The era of the reconciliation's hand-built
        // extrinsic: period 64 at block 24196183
        // (phase 23) — accepted by the live node up to
        // the fee check.
        assertEquals("7501", hex(NonEvmSigner.mortalEraBytes(64, 24196183)))
        // Period 4 at block 5: phase 1, encoded
        // (2-1) + (1<<4) = 17.
        assertEquals("1100", hex(NonEvmSigner.mortalEraBytes(4, 5)))
    }

    @Test
    fun stellarTxHashRejectsGarbage() {
        try {
            NonEvmSigner.stellarTxHash(ByteArray(0), StellarService.NETWORK_PASSPHRASE)
            throw AssertionError("expected stellarTxHash to throw on empty bytes")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.isNotEmpty())
        }
    }

    @Test
    fun algorandTxIdRejectsGarbage() {
        assertEquals("", NonEvmSigner.algorandTxId(ByteArray(0)))
        assertEquals("", NonEvmSigner.algorandTxId(byteArrayOf(1, 2, 3, 4, 5)))
    }

    @Test
    fun stellarTxHashV0Envelope() {
        // A hand-built V0 envelope (WalletCore signs V0,
        // not v1 — found by the B4d instrumented run).
        // In V0 only the transaction source is a bare
        // key; the payment destination is an AccountID
        // union (discriminant 0 + 32-byte key). The
        // expected hash is computed independently in
        // Python (hashlib SHA-256 over networkId || 2 ||
        // the V1 conversion of the V0 tx — the canonical
        // Stellar hash, per the XDR spec rule "Use
        // ENVELOPE_TYPE_TX to sign ENVELOPE_TYPE_TX_V0"),
        // not by the code under test.
        val envelopeBase64 =
            "AAAAAAABAgMEBQYHCAkKCwwNDg8QERITFBUWFxgZGhscHR4fAAAAZAAAAAAAAAAHAAAAAAAAAAAAAAABAAAAAAAAAAEAAAAAq6urq6urq6urq6urq6urq6urq6urq6urq6urq6urq6sAAAAAAAAAAAAPQkAAAAAAAAAAAd6tvu8RERERERERERERERERERERERERERERERERERERERERERERERERERERERERERERERERERERERERERERERERERER"
        val envelope = java.util.Base64.getDecoder().decode(envelopeBase64)
        assertEquals(
            "9ad693f5dd476ed7d626b5a62b46469bccb8f1b8a1062731fe79fe2deec357d3",
            NonEvmSigner.stellarTxHash(envelope, StellarService.NETWORK_PASSPHRASE),
        )
    }

    @Test
    fun algorandTxIdTwoEntryMap() {
        // A hand-built signed blob: the 2-entry fixmap
        // {sig, txn} the signer actually produces. The
        // expected txid is computed independently in
        // Python (hashlib SHA-512/256 over "TX" || the
        // raw "txn" value, Base32), not by the code
        // under test.
        val txn = byteArrayOf(0x89.toByte()) +
            byteArrayOf(0xa3.toByte(), 'a'.code.toByte(), 'm'.code.toByte(), 't'.code.toByte(), 0xcc.toByte(), 0x64.toByte()) +
            byteArrayOf(0xa3.toByte(), 'f'.code.toByte(), 'e'.code.toByte(), 'e'.code.toByte(), 0xcc.toByte(), 0xe8.toByte()) +
            byteArrayOf(0xa2.toByte(), 'f'.code.toByte(), 'v'.code.toByte(), 0xcd.toByte(), 0x01.toByte(), 0x00.toByte()) +
            byteArrayOf(0xa2.toByte(), 'l'.code.toByte(), 'v'.code.toByte(), 0xcd.toByte(), 0x02.toByte(), 0x00.toByte()) +
            byteArrayOf(0xa3.toByte(), 's'.code.toByte(), 'n'.code.toByte(), 'd'.code.toByte(), 0xc4.toByte(), 0x20.toByte()) + ByteArray(32) { it.toByte() } +
            byteArrayOf(0xa3.toByte(), 'r'.code.toByte(), 'c'.code.toByte(), 'v'.code.toByte(), 0xc4.toByte(), 0x20.toByte()) + ByteArray(32) { 0xab.toByte() } +
            byteArrayOf(0xa4.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(), 'e'.code.toByte(), 0xa3.toByte(), 'p'.code.toByte(), 'a'.code.toByte(), 'y'.code.toByte()) +
            byteArrayOf(0xa3.toByte(), 'g'.code.toByte(), 'e'.code.toByte(), 'n'.code.toByte(), 0xa7.toByte()) + "mainnet".toByteArray(Charsets.UTF_8) +
            byteArrayOf(0xa2.toByte(), 'g'.code.toByte(), 'h'.code.toByte(), 0xc4.toByte(), 0x20.toByte()) + ByteArray(32) { 0x55.toByte() }
        val signed = byteArrayOf(0x82.toByte()) +
            byteArrayOf(0xa3.toByte(), 's'.code.toByte(), 'i'.code.toByte(), 'g'.code.toByte(), 0xc4.toByte(), 0x40.toByte()) + ByteArray(64) { 0x11.toByte() } +
            byteArrayOf(0xa3.toByte(), 't'.code.toByte(), 'x'.code.toByte(), 'n'.code.toByte()) + txn
        assertEquals(
            "3DSUT6RFNEXVPWBGXPR4AURTQ2MFVU2CO7CWBS6RMQJ3IAN5AWHQ",
            NonEvmSigner.algorandTxId(signed),
        )
    }

    // -- parses: XRP --

    @Test
    fun xrpParseAccountInfo() {
        // The live test-account read on 9 Dec 2026 (below
        // the 1-XRP reserve, master key disabled).
        val account = XrpParses.parseAccountInfo(
            obj(
                """{"result":{"account_data":{"Account":"$xrpAddress0","Balance":"999964","Flags":1048576,"LedgerEntryType":"AccountRoot","Sequence":106198852},"ledger_current_index":108871304,"status":"success","validated":true}}""",
            ),
        )
        assertEquals(BigInteger.valueOf(999_964L), account.balanceDrops)
        assertEquals(106198852, account.sequence)
        assertEquals(108871304L, account.ledgerIndex)
        assertTrue(account.exists)
    }

    @Test
    fun xrpParseAccountInfoNotFound() {
        val account = XrpParses.parseAccountInfo(
            obj(
                """{"result":{"error":"actNotFound","error_code":19,"error_message":"Account not found.","ledger_current_index":108871304,"status":"error","validated":false}}""",
            ),
        )
        assertEquals(BigInteger.ZERO, account.balanceDrops)
        assertEquals(0, account.sequence)
        assertFalse(account.exists)
    }

    @Test
    fun xrpParseFee() {
        val fee = XrpParses.parseFee(
            obj(
                """{"result":{"drops":{"base_fee":"10","median_fee":"5000","minimum_fee":"10","open_ledger_fee":"10"},"ledger_current_index":108871304,"status":"success"}}""",
            ),
        )
        assertEquals(10L, fee.baseFeeDrops)
        assertEquals(10L, fee.openLedgerFeeDrops)
        assertEquals(108871304L, fee.ledgerIndex)
    }

    @Test
    fun xrpParseBroadcastSuccess() {
        val hash = "AB".repeat(32)
        assertEquals(
            hash,
            XrpParses.parseBroadcast(
                obj(
                    """{"result":{"engine_result":"tesSUCCESS","engine_result_code":0,"engine_result_message":"The transaction was applied.","tx_json":{"hash":"$hash","Account":"$xrpAddress0"},"status":"success"}}""",
                ),
            ),
        )
    }

    @Test
    fun xrpParseBroadcastRejectionThrows() {
        try {
            XrpParses.parseBroadcast(
                obj(
                    """{"result":{"engine_result":"tefPAST_SEQ","engine_result_code":-100,"engine_result_message":"This sequence number has already passed.","status":"success"}}""",
                ),
            )
            throw AssertionError("expected parseBroadcast to throw on tefPAST_SEQ")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("tefPAST_SEQ"))
        }
    }

    @Test
    fun xrpParseTx() {
        val tx = XrpParses.parseTx(
            obj(
                """{"result":{"Account":"$xrpAddress0","hash":"${"AB".repeat(32)}","ledger_index":108871000,"validated":true}}""",
            ),
        )
        assertEquals(108871000L, tx.ledgerIndex)
        assertTrue(tx.validated)
        assertEquals(xrpAddress0, tx.account)
    }

    // -- parses: NEAR --

    @Test
    fun nearParseViewAccount() {
        // The live test-account read on 9 Dec 2026 (~1.405 NEAR).
        val account = NearParses.parseViewAccount(
            obj(
                """{"jsonrpc":"2.0","id":"wallet","result":{"amount":"1405805612499999999999","locked":"0","block_height":228264703,"block_hash":"EQDeCrLKp6Tcf3BKkGedxqF33z3tFq9Lg2p7DyjNDwpp","code_hash":"11111111111111111111111111111111","storage_usage":182,"storage_paid_at":0}}""",
            ),
        )
        assertEquals(BigInteger("1405805612499999999999"), account.amountYocto)
        assertTrue(account.exists)
    }

    @Test
    fun nearParseViewAccessKey() {
        val key = NearParses.parseViewAccessKey(
            obj(
                """{"jsonrpc":"2.0","id":"wallet","result":{"nonce":42,"permission":"FullAccess","block_height":228264703,"block_hash":"EQDeCrLKp6Tcf3BKkGedxqF33z3tFq9Lg2p7DyjNDwpp"}}""",
            ),
        )
        assertEquals(42L, key.nonce)
        assertEquals(228264703L, key.blockHeight)
    }

    @Test
    fun nearParseViewAccessKeyList() {
        // The live shape: the public test account holds
        // three FullAccess keys (probed 9 Dec 2026).
        val keys = NearParses.parseViewAccessKeyList(
            obj(
                """{"jsonrpc":"2.0","id":"wallet","result":{"keys":[{"public_key":"ed25519:5h896eezjkUXWgXqGmiQcUU499H7KXw2A9T78f6CDfWT","access_key":{"nonce":127669935000000,"permission":"FullAccess"}},{"public_key":"ed25519:7CDph8A9V2fJApmZkLMx2jJtw4kxZEksgLTDbAAjRWo8","access_key":{"nonce":127670413000000,"permission":"FullAccess"}}]}}""",
            ),
        )
        assertEquals(2, keys.size)
        assertEquals("ed25519:5h896eezjkUXWgXqGmiQcUU499H7KXw2A9T78f6CDfWT", keys[0].publicKey)
        assertEquals(127669935000000L, keys[0].nonce)
        assertEquals("FullAccess", keys[0].permission)
        assertEquals(127670413000000L, keys[1].nonce)
    }

    @Test
    fun nearParseViewAccessKeyMissingKeyThrows() {
        // A missing key is reported inside result as an
        // error object (HTTP 200, no nonce) — the parse
        // must surface its wording.
        try {
            NearParses.parseViewAccessKey(
                obj(
                    """{"jsonrpc":"2.0","id":"wallet","result":{"error":{"name":"UnknownAccessKey","cause":{"name":"UnknownAccessKey"},"info":{"error_message":"access key ed25519:7FKSaAUy1QBdM4Q4BwjcBPUDmgHgXz4S4Xb2Ao11bk5x does not exist while viewing"}}}}""",
                ),
            )
            fail("Expected a node-rejection exception for a missing access key")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("UnknownAccessKey"))
            assertTrue(e.message!!.contains("does not exist"))
        }
    }

    @Test
    fun nearParseGasPrice() {
        assertEquals(
            BigInteger.valueOf(100_000_000L),
            NearParses.parseGasPrice(
                obj("""{"jsonrpc":"2.0","id":"wallet","result":{"gas_price":"100000000"}}"""),
            ),
        )
    }

    @Test
    fun nearParseBroadcastSuccess() {
        val hash = "EQDeCrLKp6Tcf3BKkGedxqF33z3tFq9Lg2p7DyjNDwpp"
        assertEquals(
            hash,
            NearParses.parseBroadcast(
                obj(
                    """{"jsonrpc":"2.0","id":"wallet","result":{"status":{"SuccessValue":""},"transaction":{"hash":"$hash"}}}""",
                ),
            ),
        )
    }

    @Test
    fun nearParseBroadcastFailureThrows() {
        try {
            NearParses.parseBroadcast(
                obj(
                    """{"jsonrpc":"2.0","id":"wallet","result":{"status":{"Failure":{"ActionError":{"index":0,"kind":{"LackBalanceForState":{"account_id":"$nearAddress0","balance":"1405805612499999999999","cost":"100000000000000000000000000"}}}}},"transaction":{"hash":"EQDeCrLKp6Tcf3BKkGedxqF33z3tFq9Lg2p7DyjNDwpp"}}}""",
                ),
            )
            throw AssertionError("expected parseBroadcast to throw on Failure")
        } catch (e: IllegalStateException) {
            // SA-05 (batch2): clean verdict only — no raw
            // provider text (kind, account, balances) leaks.
            assertEquals("NEAR broadcast rejected", e.message)
            assertFalse(e.message!!.contains("LackBalanceForState"))
            assertFalse(e.message!!.contains(nearAddress0))
            assertFalse(e.message!!.contains("1405805612499999999999"))
        }
    }

    @Test
    fun nearParseRpcErrorThrows() {
        try {
            NearParses.parseViewAccount(
                obj(
                    """{"jsonrpc":"2.0","id":"wallet","error":{"code":-32000,"message":"Server error","data":"account $nearAddress0 does not exist while viewing"}}""",
                ),
            )
            throw AssertionError("expected parseViewAccount to throw on an RPC error")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("does not exist"))
        }
    }

    // -- parses: Stellar --

    @Test
    fun stellarParseAccount() {
        // A funded account (12.3456789 XLM) plus an
        // unrelated credit balance the parse must ignore.
        val account = StellarParses.parseAccount(
            obj(
                """{"account_id":"$xlmAddress0","sequence":"123456789","balances":[{"balance":"12.3456789","asset_type":"native"},{"balance":"0.0000000","asset_type":"credit_alphanum4","asset_code":"USDC","asset_issuer":"GA5ZSEJYB37JRC5AVCIA5MOP4RHTM335X2KGX3IHOJAPP5RE34K4KZVV"}]}""",
            ),
        )
        assertEquals(123456789L, account.sequence)
        assertEquals(123456789L, account.balanceStroops)
        assertTrue(account.exists)
    }

    @Test
    fun stellarParseBaseFeeAndLastLedger() {
        val root = obj(
            """{"last_ledger":"65906164","last_ledger_base_fee":"100","ledger_capacity_usage":"0.05","fee_charged":{"max":"100","min":"100","mode":"100","p10":"100","p20":"100","p50":"100","p80":"100","p90":"100","p95":"100","p99":"100"},"max_fee":{"max":"100","min":"100","mode":"100","p10":"100","p20":"100","p50":"100","p80":"100","p90":"100","p95":"100","p99":"100"}}""",
        )
        assertEquals(100L, StellarParses.parseBaseFee(root))
        assertEquals(65906164L, StellarParses.parseLastLedger(root))
    }

    @Test
    fun stellarParseBroadcast() {
        val hash = "ab".repeat(32)
        assertEquals(hash, StellarParses.parseBroadcast(obj("""{"hash":"$hash","ledger":65906164}""")))
        try {
            StellarParses.parseBroadcast(obj("""{"hash":"short"}"""))
            throw AssertionError("expected parseBroadcast to throw on a malformed hash")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("malformed hash"))
        }
    }

    @Test
    fun stellarParseBroadcastRejection() {
        // The live rejection shape for a submit from an
        // unfunded account on 9 Dec 2026.
        val message = StellarParses.parseBroadcastRejection(
            """{"type":"https://stellar.org/horizon-errors/transaction-failed","title":"Transaction Failed","status":400,"detail":"The transaction failed when submitted to the stellar network.","extras":{"envelope_xdr":"AAAA...","result_codes":{"transaction":"tx_no_source_account","operations":["op_no_source_account"]},"result_xdr":"AAAAAAAAAAD/////AAAAAA=="}}""",
        )
        assertNotNull(message)
        assertTrue(message!!.contains("tx_no_source_account"))
        assertTrue(message.contains("op_no_source_account"))
        assertNull(StellarParses.parseBroadcastRejection("""{"not":"a rejection"}"""))
    }

    @Test
    fun stellarParseTx() {
        val hash = "ab".repeat(32)
        val tx = StellarParses.parseTx(
            obj("""{"hash":"$hash","ledger":65906164,"successful":true}"""),
        )
        assertEquals(65906164L, tx.ledger)
        assertTrue(tx.successful)
    }

    // -- parses: Algorand --

    @Test
    fun algorandParseAccount() {
        // The live test-account read on 9 Dec 2026 (0 ALGO,
        // 100,000 microAlgo minimum balance).
        val account = AlgorandParses.parseAccount(
            obj(
                """{"address":"$algoAddress0","amount":0,"amount-without-pending-rewards":0,"min-balance":100000,"pending-rewards":0,"reward-base":0,"rewards":0,"round":67721913,"status":"Offline"}""",
            ),
        )
        assertEquals(0L, account.amountMicroAlgos)
        assertEquals(100000L, account.minBalanceMicroAlgos)
        assertTrue(account.exists)
    }

    @Test
    fun algorandParseTxParams() {
        val params = AlgorandParses.parseTxParams(
            obj(
                """{"consensus-version":"https://github.com/algorand/spec/tree/123","fee":0,"genesis-hash":"wGHE2Pwdvd7S12BL5FaOP20EGYesN73ktiC1qzkkit8=","genesis-id":"mainnet-v1.0","last-round":67721913,"min-fee":1000}""",
            ),
        )
        assertEquals(1000L, params.minFeeMicroAlgos)
        assertEquals(67721913L, params.lastRound)
        assertEquals("mainnet-v1.0", params.genesisId)
        assertEquals("wGHE2Pwdvd7S12BL5FaOP20EGYesN73ktiC1qzkkit8=", params.genesisHashBase64)
    }

    @Test
    fun algorandParseBroadcast() {
        val txId = "A".repeat(52)
        assertEquals(txId, AlgorandParses.parseBroadcast(obj("""{"txId":"$txId"}""")))
        try {
            AlgorandParses.parseBroadcast(obj("""{"txId":"short"}"""))
            throw AssertionError("expected parseBroadcast to throw on a malformed txId")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("malformed txId"))
        }
    }

    @Test
    fun algorandParseTx() {
        val txId = "A".repeat(52)
        val tx = AlgorandParses.parseTx(
            obj(
                """{"current-round":67721914,"transaction":{"id":"$txId","confirmed-round":67721913}}""",
            ),
        )
        assertEquals(txId, tx.txId)
        assertEquals(67721913L, tx.confirmedRound)
    }

    // -- parses: Polkadot --

    @Test
    fun polkadotParseRuntimeVersion() {
        // The live Asset Hub runtime on 9 Dec 2026.
        val runtime = PolkadotParses.parseRuntimeVersion(
            obj(
                """{"jsonrpc":"2.0","id":"wallet","result":{"specName":"statemint","implName":"parity-polkadot","authoringVersion":0,"specVersion":2007000,"implVersion":0,"apis":[],"transactionVersion":15,"stateVersion":1}}""",
            ),
        )
        assertEquals(2007000, runtime.specVersion)
        assertEquals(15, runtime.transactionVersion)
    }

    @Test
    fun polkadotParseBlockHash() {
        assertEquals(
            "0x68d56f15f85d3136970ec16946040bc1752654e906147f7e43e9d539d7c3de2f",
            PolkadotParses.parseBlockHash(
                obj(
                    """{"jsonrpc":"2.0","id":"wallet","result":"0x68d56f15f85d3136970ec16946040bc1752654e906147f7e43e9d539d7c3de2f"}""",
                ),
            ),
        )
    }

    @Test
    fun polkadotParseAccountInfoNull() {
        // A JSON null result IS the absent account.
        val account = PolkadotParses.parseAccountInfo(
            obj("""{"jsonrpc":"2.0","id":"wallet","result":null}"""),
        )
        assertEquals(0L, account.nonce)
        assertEquals(BigInteger.ZERO, account.freePlancks)
        assertFalse(account.exists)
    }

    @Test
    fun polkadotParseQueryFee() {
        assertEquals(
            BigInteger.valueOf(123_456_789L),
            PolkadotParses.parseQueryFee(
                obj(
                    """{"jsonrpc":"2.0","id":"wallet","result":{"weight":{"refTime":"1000000000","proofSize":"10000"},"class":"normal","partialFee":"123456789"}}""",
                ),
            ),
        )
    }

    @Test
    fun polkadotParseBroadcast() {
        val hash = "0x" + "ab".repeat(32)
        assertEquals(
            hash,
            PolkadotParses.parseBroadcast(
                obj("""{"jsonrpc":"2.0","id":"wallet","result":"$hash"}"""),
            ),
        )
    }

    @Test
    fun polkadotParseRpcErrorThrows() {
        try {
            PolkadotParses.parseBroadcast(
                obj(
                    """{"jsonrpc":"2.0","id":"wallet","error":{"code":1010,"message":"Invalid Transaction: Inability to pay some fees (e.g. account balance too low)","data":"0x00000000"}}""",
                ),
            )
            throw AssertionError("expected parseBroadcast to throw on an RPC error")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("1010"))
        }
    }

    // -- parses: Cardano --

    @Test
    fun cardanoParseAddressInfo() {
        // The live published-address read on 9 Dec 2026
        // (5,962,885 lovelace).
        val info = CardanoParses.parseAddressInfo(
            arr(
                """[{"address":"$adaPublishedAddress","balance":"5962885","stake_address":"stake1uxd0fjtrluvcwyp50nlnzjlnagjmp9ef7y7ny6xksjyq4uwjgjyrkamu3ph7tz9shg0fxv6ksyada4se6qvgmwdgkk2s7fetjk","script_address":false}]""",
            ),
        )
        assertEquals(5962885L, info.balanceLovelace)
        assertTrue(info.exists)
        val absent = CardanoParses.parseAddressInfo(arr("[]"))
        assertEquals(0L, absent.balanceLovelace)
        assertFalse(absent.exists)
    }

    @Test
    fun cardanoParseAddressUtxos() {
        val utxos = CardanoParses.parseAddressUtxos(
            arr(
                """[{"tx_hash":"${"ab".repeat(32)}","tx_index":0,"value":"5000000","address":"$adaPublishedAddress","stake_address":"stake1uxd0fjtrluvcwyp50nlnzjlnagjmp9ef7y7ny6xksjyq4uwjgjyrkamu3ph7tz9shg0fxv6ksyada4se6qvgmwdgkk2s7fetjk"}]""",
            ),
        )
        assertEquals(1, utxos.size)
        assertEquals("ab".repeat(32), utxos[0].txHashHex)
        assertEquals(0L, utxos[0].outputIndex)
        assertEquals(5000000L, utxos[0].amountLovelace)
        assertEquals(adaPublishedAddress, utxos[0].address)
        assertEquals(0, CardanoParses.parseAddressUtxos(arr("[]")).size)
    }

    @Test
    fun cardanoParseTip() {
        // Koios returns the absolute slot as "abs_slot"
        // (no "slot_no" field — the live shape probed
        // 9 Dec 2026); the fixture matches the live shape.
        val tip = CardanoParses.parseTip(
            arr(
                """[{"hash":"${"ab".repeat(32)}","block_no":14306770,"abs_slot":205260720,"epoch_no":672}]""",
            ),
        )
        assertEquals(205260720L, tip.slot)
        assertEquals(14306770L, tip.blockNo)
    }

    @Test
    fun cardanoParseEpochParams() {
        // The live epoch parameters on 9 Dec 2026.
        // Koios returns a one-element array, not an
        // object (probed live 9 Dec 2026).
        val params = CardanoParses.parseEpochParams(
            arr(
                """[{"min_fee_a":44,"min_fee_b":155381,"key_deposit":2000000,"pool_deposit":500000000}]""",
            ),
        )
        assertEquals(44L, params.minFeeA)
        assertEquals(155381L, params.minFeeB)
        assertEquals(2000000L, params.keyDeposit)
    }

    @Test
    fun cardanoParseBroadcast() {
        val hash = "0x" + "ab".repeat(32)
        assertEquals(hash, CardanoParses.parseBroadcast(hash))
        try {
            CardanoParses.parseBroadcast("Transaction rejected: bad inputs")
            throw AssertionError("expected parseBroadcast to throw on a rejection")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("rejected"))
        }
    }

    @Test
    fun cardanoParseTxInfo() {
        val info = CardanoParses.parseTxInfo(
            arr(
                """[{"tx_hash":"0x${"ab".repeat(32)}","block_no":14306770}]""",
            ),
        )
        assertNotNull(info)
        assertEquals(14306770L, info!!.blockNo)
        assertNull(CardanoParses.parseTxInfo(arr("[]")))
    }

    // -- alerts --


    // -- no-Upstream-endpoint guard --

    @Test
    fun noUpstreamEndpointsInSingles() {
        // The licence guard: no Upstream endpoint string may
        // appear in any of the six singles' endpoint lists.
        val all = XrpEndpoints.ALL + NearEndpoints.ALL + StellarEndpoints.ALL +
            AlgorandEndpoints.ALL + PolkadotEndpoints.ALL + CardanoEndpoints.ALL
        assertEquals(2 + 2 + 1 + 1 + 1 + 1, all.size)
        for (endpoint in all) {
            assertFalse(endpoint, endpoint.contains("gemwallet", ignoreCase = true))
            assertFalse(endpoint, endpoint.contains("gemnodes", ignoreCase = true))
            assertFalse(endpoint, endpoint.contains("api.gemwallet", ignoreCase = true))
        }
        assertEquals("https://s1.ripple.com:51234/", XrpEndpoints.RIPPLED)
        assertEquals("https://xrplcluster.com/", XrpEndpoints.CLUSTER)
        assertEquals("https://rpc.mainnet.near.org", NearEndpoints.RPC)
        assertEquals("https://archival-rpc.mainnet.near.org", NearEndpoints.ARCHIVAL)
        assertEquals("https://horizon.stellar.org", StellarEndpoints.HORIZON)
        assertEquals("https://mainnet-api.algonode.cloud", AlgorandEndpoints.ALGOD)
        assertEquals("https://polkadot-asset-hub-rpc.polkadot.io", PolkadotEndpoints.RPC)
        assertEquals("https://api.koios.rest/api/v1", CardanoEndpoints.KOIOS)
    }
}
