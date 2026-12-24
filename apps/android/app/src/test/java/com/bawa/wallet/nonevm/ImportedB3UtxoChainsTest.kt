package com.bawa.wallet.nonevm

import com.bawa.wallet.chains.ImportedChainData
import com.bawa.wallet.engine.Bech32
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
 * UPSTREAM-DATA Batch 3 (R7): the five UTXO chains (BCH, LTC,
 * DOGE, DASH, ZEC) — registry cross-check against Upstream's T1
 * data, address encoders pinned against independent
 * test vectors, explorer parses pinned against live-probe
 * response shapes, availability states, and the
 * no-Upstream-endpoint guard.
 *
 * TEST VECTORS: computed 9 Dec 2026 by an independent
 * pure-Python BIP39/BIP32/secp256k1 implementation from the
 * test mnemonic "abandon"×23 + " art", account 0, index 0
 * (script ~/workspace/importedb3-vectors.py). They are NOT
 * WalletCore output — the instrumented test asserts
 * WalletCore agrees with them on-device.
 *
 * Live-probe fixtures: response shapes as returned by the
 * explorers on 9 Dec 2026 (see branches/IMPORTEDB3-utxo-chains.md
 * for the full probe log); values are fixture values, the
 * shapes are the live ones.
 */
class ImportedB3UtxoChainsTest {

    // -- independent test vectors (Python, "abandon"×23 + " art", account 0) --

    private val ltcHash160 = "93cdbc3a2b599104dc42c2565ee0b3704f0d881e"
    private val bchHash160 = "be1e55804af7be246b509973b15f3da16971dffe"
    private val dogeHash160 = "a30c9ec472e0df14f2880ea2ce17cf1671f8185b"
    private val dashHash160 = "7cbd87132f27d3a4841095a9330d7b5e6029f12e"
    private val zecHash160 = "d6f5fd7f04a12701a4b2352906f9b9e6bf55a17e"

    private val ltcAddress = "ltc1qj0xmcw3ttxgsfhzzcft9ac9nwp8smzq778lu3c"
    private val bchAddress = "bitcoincash:qzlpu4vqftmmufrt2zvh8v2l8kskjuwllcmx6mydzm"
    private val dogeAddress = "DL1DoPj4HvpnRT9n3YfCkhHXe5287wMyWD"
    private val dashAddress = "Xn4QfejpcWVkijM1EbPmDaFTLrnAixXUcC"
    private val zecAddress = "t1dUDJ62ANtmebE8drFg7g2MWYwXHQ6Xu3F"

    private fun hex(s: String): ByteArray {
        val out = ByteArray(s.length / 2)
        for (i in out.indices) out[i] = s.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        return out
    }

    private fun obj(json: String): JsonObject = NonEvmHttp.parse(json).jsonObject

    @Test
    fun registryHasFiveChains() {
        assertEquals(
            listOf("BCH", "DASH", "DOGE", "LTC", "ZEC"),
            UtxoChains.ALL.map { it.kind }.sorted(),
        )
        assertEquals(5, UtxoChains.ALL.map { it.symbol }.toSet().size)
    }

    @Test
    fun registryMatchesImportedChainData() {
        val byUpstreamName = mapOf(
            "BCH" to "BitcoinCash",
            "LTC" to "Litecoin",
            "DOGE" to "Doge",
            "DASH" to "Dash",
            "ZEC" to "Zcash",
        )
        val expectedFormat = mapOf(
            "BCH" to ImportedChainData.AddressFormat.CASHADDR,
            "LTC" to ImportedChainData.AddressFormat.BECH32_SEGWIT,
            "DOGE" to ImportedChainData.AddressFormat.BASE58CHECK,
            "DASH" to ImportedChainData.AddressFormat.BASE58CHECK,
            "ZEC" to ImportedChainData.AddressFormat.BASE58CHECK,
        )
        val expectedPrefix = mapOf(
            "BCH" to "bitcoincash:",
            "LTC" to "ltc1q",
            "DOGE" to "D",
            "DASH" to "X",
            "ZEC" to "t1",
        )
        for (chain in UtxoChains.ALL) {
            val upstream = ImportedChainData.byUpstreamName(byUpstreamName.getValue(chain.kind))
            assertNotNull("no Upstream entry for ${chain.kind}", upstream)
            upstream!!
            assertEquals(chain.kind, chain.pathForAccount0(), upstream.derivationPath)
            assertEquals(chain.kind, chain.slip44.toLong(), upstream.slip44)
            assertEquals(chain.kind, chain.symbol, upstream.nativeSymbol)
            assertEquals(chain.kind, chain.decimals, upstream.nativeDecimals)
            assertEquals(chain.kind, expectedFormat.getValue(chain.kind), upstream.addressFormat)
            assertEquals(chain.kind, expectedPrefix.getValue(chain.kind), upstream.addressPrefix)
            assertTrue(chain.kind, upstream.isUtxo)
        }
    }

    @Test
    fun cashAddrEncodesVector() {
        assertEquals(bchAddress, CashAddr.encodeP2PKH(hex(bchHash160)))
    }

    @Test
    fun cashAddrDecodeRoundTrip() {
        val decoded = CashAddr.decode(bchAddress)
        assertNotNull(decoded)
        assertEquals(0, decoded!!.first)
        assertEquals(bchHash160, decoded.second.joinToString("") { "%02x".format(it) })
        // The bare payload (no prefix) also decodes — the app
        // accepts pasted CashAddr with or without the prefix.
        val bare = bchAddress.removePrefix("bitcoincash:")
        assertNotNull(CashAddr.decode(bare))
        assertEquals(
            bchHash160,
            CashAddr.decode(bare)!!.second.joinToString("") { "%02x".format(it) },
        )
    }

    @Test
    fun cashAddrRejectsBadChecksum() {
        val bad = bchAddress.dropLast(1) + if (bchAddress.last() == 'm') 'n' else 'm'
        assertNull(CashAddr.decode(bad))
    }

    @Test
    fun cashAddrRejectsWrongPrefix() {
        assertNull(CashAddr.decode("bitcoin:qzlpu4vqftmmufrt2zvh8v2l8kskjuwllcmx6mydzm"))
        assertNull(CashAddr.decode("bitcoincash:qzlpu4vqftmmufrt2zvh8v2l8kskjuwllcmx6mydzn"))
    }

    @Test
    fun base58CheckEncodesVectors() {
        assertEquals(
            dogeAddress,
            Base58Check.encode(byteArrayOf(0x1E), hex(dogeHash160)),
        )
        assertEquals(
            dashAddress,
            Base58Check.encode(byteArrayOf(0x4C), hex(dashHash160)),
        )
        assertEquals(
            zecAddress,
            Base58Check.encode(byteArrayOf(0x1C.toByte(), 0xB8.toByte()), hex(zecHash160)),
        )
    }

    @Test
    fun base58CheckRejectsBadChecksum() {
        assertFalse(Base58Check.isValid(dogeAddress.dropLast(1) + "X", byteArrayOf(0x1E)))
        assertFalse(Base58Check.isValid(dashAddress, byteArrayOf(0x1E)))
    }

    @Test
    fun litecoinBech32Vector() {
        assertEquals(ltcAddress, Bech32.encodeSegwit("ltc", hex(ltcHash160)))
    }

    @Test
    fun addressValidationAcceptsOwnVectors() {
        assertTrue(UtxoAddress.isValid("LTC", ltcAddress))
        assertTrue(UtxoAddress.isValid("BCH", bchAddress))
        assertTrue(UtxoAddress.isValid("DOGE", dogeAddress))
        assertTrue(UtxoAddress.isValid("DASH", dashAddress))
        assertTrue(UtxoAddress.isValid("ZEC", zecAddress))
        // BCH legacy P2PKH (0x00) and P2SH (0x05) are also valid.
        assertTrue(UtxoAddress.isValid("BCH", "1JLFj6EgYfabubmc6YAVq3LophY2jhrF56"))
        // LTC legacy P2PKH (0x30) — the Python vector's hash160
        // encoded as a legacy address (independently computed).
        assertTrue(UtxoAddress.isValid("LTC", "LYhU49abLDub5JUwDvGbDPADCNGXSid4xB"))
    }

    @Test
    fun addressValidationRejectsCrossChain() {
        // A DOGE address is not a DASH address (0x1E vs 0x4C).
        assertFalse(UtxoAddress.isValid("DASH", dogeAddress))
        assertFalse(UtxoAddress.isValid("DOGE", dashAddress))
        // A ZEC address is not a DOGE address (0x1CB8 vs 0x1E).
        assertFalse(UtxoAddress.isValid("DOGE", zecAddress))
        // A BTC bech32 address is not an LTC address (hrp bc vs ltc).
        assertFalse(UtxoAddress.isValid("LTC", "bc1qzmtrqsfuaf6l6kkcsseumq26ukaphfj9skkug6"))
        // Garbage and empty are never valid anywhere.
        assertFalse(UtxoAddress.isValid("LTC", "not-an-address"))
        assertFalse(UtxoAddress.isValid("ZEC", ""))
        assertFalse(UtxoAddress.isValid("UNKNOWN", dogeAddress))
    }

    @Test
    fun blockchairParseDashboard() {
        val address = "bitcoincash:qzlpu4vqftmmufrt2zvh8v2l8kskjuwllcmx6mydzm"
        val txid = "aa".repeat(32)
        val (balance, utxos) = Blockchair.parseDashboard(
            obj(
                """{"data":{"$address":{"address":{"balance":123456,"balance_usd":22.93},"utxo":[{"tx_hash":"${txid.reversed()}","tx_hash_big_endian":"$txid","tx_output_n":0,"value":123456,"confirmations":42},{"tx_hash":"bb","tx_hash_big_endian":"${"bb".repeat(32)}","tx_output_n":1,"value":5000,"confirmations":0}],"transactions":[]}}}""",
            ),
            address,
        )
        assertEquals(BigInteger.valueOf(123456), balance)
        assertEquals(2, utxos.size)
        // The txid used is the big-endian form, never the
        // little-endian tx_hash field.
        assertEquals(txid, utxos[0].txid)
        assertTrue(utxos[0].confirmed)
        assertFalse(utxos[1].confirmed)
        assertEquals(5000L, utxos[1].valueSats)
    }

    @Test
    fun blockchairParseBroadcast() {
        assertEquals(
            "cc".repeat(32),
            Blockchair.parseBroadcast(
                obj("""{"data":{"transaction_hash":"${"cc".repeat(32)}"}}"""),
            ),
        )
    }

    @Test
    fun blockCypherParseBalance() {
        // Live shape (DOGE, BlockCypher address read, 9 Dec 2026).
        val balance = BlockCypher.parseBalance(
            obj("""{"address":"DMr31kgb3rWbgT9h7d7iPaqFjVPxheWM38","final_balance":732407086934459,"unconfirmed_balance":0}"""),
        )
        assertEquals(BigInteger.valueOf(732407086934459L), balance)
    }

    @Test
    fun blockCypherParseUtxos() {
        val utxos = BlockCypher.parseUtxos(
            obj(
                """{"txrefs":[
                    {"tx_hash":"${"aa".repeat(32)}","tx_output_n":1,"value":1000000,"confirmations":120,"spent":false},
                    {"tx_hash":"${"bb".repeat(32)}","tx_output_n":0,"value":500000,"confirmations":0,"spent":false},
                    {"tx_hash":"${"cc".repeat(32)}","tx_output_n":2,"value":999,"confirmations":3,"spent":true}
                ]}""",
            ),
        )
        assertEquals(2, utxos.size)
        assertEquals("aa".repeat(32), utxos[0].txid)
        assertTrue(utxos[0].confirmed)
        assertFalse(utxos[1].confirmed)
        // The spent ref never reaches the planner.
        assertTrue(utxos.none { it.txid == "cc".repeat(32) })
    }

    @Test
    fun blockCypherParseFeeRate() {
        // Live values (9 Dec 2026): DOGE 46,866,578 sat/kB,
        // DASH 13,400 sat/kB — ceiling division, floored at 1.
        assertEquals(
            46867L,
            BlockCypher.parseFeeRateSatPerVb(obj("""{"medium_fee_per_kb":46866578}""")),
        )
        assertEquals(
            14L,
            BlockCypher.parseFeeRateSatPerVb(obj("""{"medium_fee_per_kb":13400}""")),
        )
        assertEquals(
            1L,
            BlockCypher.parseFeeRateSatPerVb(obj("""{"medium_fee_per_kb":0}""")),
        )
    }

    @Test
    fun blockCypherParseBroadcast() {
        assertEquals(
            "dd".repeat(32),
            BlockCypher.parseBroadcast(obj("""{"tx":{"hash":"${"dd".repeat(32)}"}}""")),
        )
    }

    @Test
    fun soChainParseBalance() {
        // Confirmed leg only — unconfirmed is never counted.
        assertEquals(
            BigInteger.valueOf(150_000_000L),
            SoChain.parseBalance(
                obj("""{"status":"success","data":{"confirmed":"1.50000000","unconfirmed":"0.25000000"}}"""),
            ),
        )
        assertEquals(
            BigInteger.ZERO,
            SoChain.parseBalance(
                obj("""{"status":"success","data":{"confirmed":"0.00000000","unconfirmed":"0.00000000"}}"""),
            ),
        )
        runCatching {
            SoChain.parseBalance(obj("""{"status":"fail","data":{}}"""))
        }.onSuccess { throw AssertionError("a failed SoChain read must throw, not return zero") }
    }

    @Test
    fun litecoinspaceFeeParse() {
        // The LTC leg reuses the esplora fee parse; the live
        // litecoinspace shape (9 Dec 2026) carries economyFee 1.
        val parsed = BtcFees.parseEconomyFee(obj("""{"economyFee":1,"fastestFee":3}"""))
        assertEquals(BtcFees.FeeRateResult.Parsed(1L), parsed)
        assertTrue(BtcFees.parseEconomyFee(obj("""{}""")) is BtcFees.FeeRateResult.Fallback)
    }

    @Test
    fun explorerEndpointsContainNoUpstreamHost() {
        val forbidden = listOf(
            "gemnodes", "api.gemwallet.com", "gemwallet.com",
            "assets.gemwallet.com", "gemwallet",
        )
        for (url in UtxoExplorerEndpoints.ALL) {
            assertTrue("endpoint must be https: $url", url.startsWith("https://"))
            for (bad in forbidden) {
                assertFalse("Upstream endpoint string in $url", url.contains(bad))
            }
        }
        // The LTC leg is the esplora family, not an upstream node.
        assertEquals("https://litecoinspace.org/api", UtxoExplorerEndpoints.LITECOINSPACE)
    }

    @Test
    fun chainIdsDistinct() {
        val ids = UtxoChains.ALL.map { UtxoChains.chainIdFor(it.kind) }
        assertEquals(5, ids.toSet().size)
        // Distinct from the BTC (-1), SOL (-2) and SPL (-3) sentinels.
        assertTrue(ids.none { it in listOf(-1L, -2L, -3L) })
        assertEquals(-4L, UtxoChains.chainIdFor("BCH"))
        assertEquals(-5L, UtxoChains.chainIdFor("LTC"))
        assertEquals(-6L, UtxoChains.chainIdFor("DOGE"))
        assertEquals(-7L, UtxoChains.chainIdFor("DASH"))
        assertEquals(-8L, UtxoChains.chainIdFor("ZEC"))
    }

    @Test
    fun sendEnabledFlags() {
        assertTrue(UtxoChains.byKind("LTC")!!.sendEnabled)
        assertTrue(UtxoChains.byKind("BCH")!!.sendEnabled)
        assertTrue(UtxoChains.byKind("DOGE")!!.sendEnabled)
        assertTrue(UtxoChains.byKind("DASH")!!.sendEnabled)
        // RECHECK F2: ZEC send stays DISABLED. Broadcast
        // exists (Blockchair push, probed live) but the
        // signing probe (10 Dec 2026, tour-fix2/f2-log.txt)
        // proved WalletCore emits a v4 Sapling-branch tx
        // the NU7 network rejects: "bad-tx-v4-after-nu7".
        // Enabling would broadcast unconfirmable txs.
        assertFalse(UtxoChains.byKind("ZEC")!!.sendEnabled)
    }

    @Test
    fun historyUnavailableOnAllFive() {
        // RECHECK F2: history readers built for all five
        // (NonEvmHistory) — the flag now says so.
        for (chain in UtxoChains.ALL) {
            assertTrue(chain.kind, chain.historyAvailable)
        }
    }


    @Test
    fun btcReferenceChainNotInAll() {
        // BTC is the reference chain the signer generalises
        // from — it is NOT one of the five new chains.
        assertEquals("BTC", UtxoChains.BTC.kind)
        assertFalse(UtxoChains.ALL.any { it.kind == "BTC" })
        assertEquals("m/84'/0'/0'/0/0", UtxoChains.BTC.pathForAccount0())
    }

    @Test
    fun p2pkhScriptShape() {
        // The generator point G as an uncompressed public key.
        // hash160OfUncompressed hashes the COMPRESSED key (the
        // form addresses use), so the pinned hash is the
        // compressed-G hash160 from the independent Python
        // implementation (751e76e8…), not the uncompressed one
        // (91b24bf9…) — this pins both the compression and the
        // script template against it.
        val gUncompressed = hex(
            "04" +
                "79be667ef9dcbbac55a06295ce870b07029bfcdb2dce28d959f2815b16f81798" +
                "483ada7726a3c4655da4fbfc0e1108a8fd17b448a68554199c47d08ffb10d4b8",
        )
        val script = NonEvmSigner.p2pkhScript(gUncompressed)
        assertEquals(
            "76a914751e76e8199196d454941c45d1b3a323f1433bd688ac",
            script.joinToString("") { "%02x".format(it) },
        )
        assertEquals(25, script.size)
    }
}
