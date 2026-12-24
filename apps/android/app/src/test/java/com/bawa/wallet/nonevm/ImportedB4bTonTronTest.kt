package com.bawa.wallet.nonevm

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

/**
 * UPSTREAM-DATA Batch 4b (R2/R3): TON and Tron — registry
 * cross-check against Upstream's T1 data, addresses pinned
 * against independent test vectors, service parses pinned
 * against live-probe response shapes, the Tron fee model,
 * availability states, and the no-Upstream-endpoint guard.
 *
 * TEST VECTORS: computed 9 Dec 2026 by an independent
 * pure-Python implementation from the test mnemonic
 * "abandon"×23 + " art", account 0 (script
 * ~/workspace/importedb4b-vectors.py). They are NOT WalletCore
 * output — the instrumented test asserts WalletCore agrees
 * with them on-device. The TON vector is additionally
 * confirmed by the live network and by a third
 * implementation: WalletCore's own signer produces the
 * same state init (code hash + data hash verified
 * off-device), and the tonutils-rs V4R2 fixture
 * (public_key 97f33453…, data hash 0e79af07…, state-init
 * hash 90a87db9…) reproduces exactly under the same
 * formula. (An earlier revision hashed a 0-bit state-init
 * cell — 23868cd5… — which tonapi merely echoed back when
 * queried; the instrumented test caught it. See
 * branches/IMPORTEDB4b-ton-tron.md.) The Tron vector is
 * additionally confirmed by the chain itself: TronGrid
 * reports the account hex 4133891d… for
 * TEfhiqsW1SdN44DeHrAWVmbyr8ZbvChrtS — exactly the
 * vector's keccak-derived address.
 *
 * Live-probe fixtures: response shapes as returned by the
 * endpoints on 9 Dec 2026 (see
 * branches/IMPORTEDB4b-ton-tron.md for the full probe log);
 * values are fixture values, the shapes are the live ones.
 */
class ImportedB4bTonTronTest {

    // -- independent test vectors (Python, "abandon"×23 + " art", account 0) --

    // The TON ed25519 public key (SLIP-10 m/44'/607'/0').
    private val tonPubkey = "c6d2c947e552974c9f739fd7a02652519b8eef8cb9eef7867ac2e8f85777f244"
    // The V4R2 data-cell hash for that key.
    private val tonDataHash = "2dafc6063dd397a8b558d7dd4338481d7a507083d5ab9a2795c1b440b63db330"
    // The V4R2 state-init hash — the address hash. The
    // state-init cell carries the 5-bit StateInit header
    // (split_depth 0, special 0, code 1, data 1, library 0),
    // stored as the byte 0x34 — NOT a 0-bit cell (the 0-bit
    // form hashes to 23868cd5…, an address no wallet
    // recognises; see the header note).
    private val tonStateInitHash = "ce4c65a8758632ad391f18f10247b23dfc1d7edc16c5e96cef829d0522899d72"
    private val tonAddressUq = "UQDOTGWodYYyrTkfGPECR7I9_B1-3BbF6Wzvgp0FIomdctqZ"
    private val tonAddressEq = "EQDOTGWodYYyrTkfGPECR7I9_B1-3BbF6Wzvgp0FIomdcodc"
    // The tonutils-rs documented fixture (V4R2, mainnet).
    private val fixtureAddress = "UQCQqH256ZpSbHiVgQznxnScA0fc67PntxMZjQzAtFUsslON"
    private val fixtureHash = "90a87db9e99a526c7895810ce7c6749c0347dcebb3e7b713198d0cc0b4552cb2"

    // The Tron Ethereum address (keccak256 of the
    // m/44'/195'/0'/0 uncompressed key, last 20 bytes).
    private val tronEth20 = "33891dbfb99d5dbe0588f891efc61ac3347f7b74"
    private val tronAddress = "TEfhiqsW1SdN44DeHrAWVmbyr8ZbvChrtS"
    private val tronHex = "4133891dbfb99d5dbe0588f891efc61ac3347f7b74"

    private fun hex(s: String): ByteArray {
        val out = ByteArray(s.length / 2)
        for (i in out.indices) out[i] = s.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        return out
    }

    private fun hexOf(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    private fun obj(json: String): JsonObject = NonEvmHttp.parse(json).jsonObject

    @Test
    fun registryHasTwoChains() {
        assertEquals("TON", TonChains.TON.kind)
        assertEquals("TRX", TronChains.TRON.kind)
        assertEquals(607, TonChains.TON.slip44)
        assertEquals(195, TronChains.TRON.slip44)
        assertEquals(9, TonChains.TON.decimals)
        assertEquals(6, TronChains.TRON.decimals)
        assertEquals("TONUSDT", TonChains.TON.binancePair)
        assertEquals("TRXUSDT", TronChains.TRON.binancePair)
    }

    @Test
    fun registryMatchesImportedChainData() {
        val ton = ImportedChainData.byUpstreamName("Ton")
        assertNotNull("no Upstream entry for Ton", ton)
        ton!!
        assertEquals("TON", TonChains.TON.pathForAccount0(), ton.derivationPath)
        assertEquals("TON", TonChains.TON.slip44.toLong(), ton.slip44)
        assertEquals("TON", TonChains.TON.decimals, ton.nativeDecimals)
        assertEquals("TON", ImportedChainData.AddressFormat.TON_BASE64, ton.addressFormat)
        assertEquals("TON", "-239", ton.networkId)
        assertEquals("TON", ImportedChainData.UpstreamFamily.TON, ton.family)
        assertEquals("TON", ImportedChainData.DerivationScheme.SLIP10, ton.derivationScheme)
        assertFalse("TON", ton.isUtxo)
        // Upstream's table names the native asset "Gram" (the
        // original Telegram name); the live market symbol
        // is "TON" (Binance TONUSDT, TonViewer). The app
        // displays the market symbol — the divergence is
        // recorded here, not papered over by equating them.
        assertEquals("GRAM", ton.nativeSymbol)
        assertEquals("TON", TonChains.TON.symbol)

        val tron = ImportedChainData.byUpstreamName("Tron")
        assertNotNull("no Upstream entry for Tron", tron)
        tron!!
        assertEquals("TRX", TronChains.TRON.pathForAccount0(), tron.derivationPath)
        assertEquals("TRX", TronChains.TRON.slip44.toLong(), tron.slip44)
        assertEquals("TRX", TronChains.TRON.symbol, tron.nativeSymbol)
        assertEquals("TRX", TronChains.TRON.decimals, tron.nativeDecimals)
        assertEquals("TRX", ImportedChainData.AddressFormat.BASE58CHECK, tron.addressFormat)
        assertEquals("TRX", "T", tron.addressPrefix)
        assertEquals("TRX", "0x2b6653dc", tron.networkId)
        assertEquals("TRX", ImportedChainData.UpstreamFamily.TRON, tron.family)
        assertEquals("TRX", ImportedChainData.DerivationScheme.BIP44, tron.derivationScheme)
        assertFalse("TRX", tron.isUtxo)
        assertTrue("TRX", tron.isStakeSupported)
    }

    @Test
    fun tonV4r2Constants() {
        assertEquals(
            "feb5ff6820e2ff0d9483e7e0d62c817d846789fb4ae580c878866d959dabd5c0",
            TonChains.V4R2_CODE_HASH_HEX,
        )
        assertEquals(7, TonChains.V4R2_CODE_DEPTH)
        assertEquals(0x29a9a317L, TonChains.V4R2_WALLET_ID)
        assertEquals(3, TonChains.SEND_MODE)
        assertEquals(50_000_000L, TonChains.TON_FEE_FALLBACK_NANO)
    }

    @Test
    fun tonDataCellHashMatchesVector() {
        assertEquals(tonDataHash, hexOf(TonAddress.dataCellHash(hex(tonPubkey))))
    }

    @Test
    fun tonStateInitHashMatchesVector() {
        assertEquals(tonStateInitHash, hexOf(TonAddress.stateInitHash(hex(tonPubkey))))
        // The 0-bit state-init form is NOT the address: it
        // hashes to 23868cd5…, an address no wallet
        // recognises. The tonutils-rs V4R2 fixture pins the
        // 5-bit form independently: public_key 97f33453…,
        // data hash 0e79af07…, state-init hash 90a87db9… —
        // reproduced here from the same formula (the fixture
        // address re-encodes from it in
        // tonUserFriendlyEncodesVectors).
        val fixturePubkey = "97f33453272c2d998585c19687aa9d0981c83be4c7e1fda2d35f1b058a93b8ae"
        assertEquals(
            "0e79af074dccc566e40da4b836fd0d6374cb04d2b819a021ed65145259d8d27d",
            hexOf(TonAddress.dataCellHash(hex(fixturePubkey))),
        )
        assertEquals(
            "90a87db9e99a526c7895810ce7c6749c0347dcebb3e7b713198d0cc0b4552cb2",
            hexOf(TonAddress.stateInitHash(hex(fixturePubkey))),
        )
    }

    @Test
    fun tonUserFriendlyEncodesVectors() {
        assertEquals(tonAddressUq, TonAddress.encode(hex(tonPubkey)))
        assertEquals(tonAddressEq, TonAddress.encode(hex(tonPubkey), bounceable = true))
        assertEquals(tonAddressUq, TonAddress.userFriendly(hex(tonStateInitHash)))
        assertEquals(tonAddressEq, TonAddress.userFriendly(hex(tonStateInitHash), bounceable = true))
        // The tonutils-rs documented fixture: its hash is
        // the documented V4R2 state-init hash, and the
        // address re-encodes from that hash.
        assertEquals(fixtureAddress, TonAddress.userFriendly(hex(fixtureHash)))
    }

    @Test
    fun tonUserFriendlyDecodesVectors() {
        val decoded = TonAddress.decodeUserFriendly(tonAddressUq)
        assertNotNull(decoded)
        assertEquals(TonAddress.FLAG_NON_BOUNCEABLE, decoded!!.first)
        assertEquals(0, decoded.second)
        assertEquals(tonStateInitHash, hexOf(decoded.third))
        val decodedEq = TonAddress.decodeUserFriendly(tonAddressEq)
        assertNotNull(decodedEq)
        assertEquals(TonAddress.FLAG_BOUNCEABLE, decodedEq!!.first)
        assertEquals(tonStateInitHash, hexOf(decodedEq.third))
        val fixture = TonAddress.decodeUserFriendly(fixtureAddress)
        assertNotNull(fixture)
        assertEquals(TonAddress.FLAG_NON_BOUNCEABLE, fixture!!.first)
        assertEquals(fixtureHash, hexOf(fixture.third))
        // A bad checksum never decodes.
        assertNull(TonAddress.decodeUserFriendly(tonAddressUq.dropLast(1) + "x"))
        // A wrong length never decodes.
        assertNull(TonAddress.decodeUserFriendly(tonAddressUq.dropLast(1) + "r"))
        assertNull(TonAddress.decodeUserFriendly("not-an-address"))
        assertNull(TonAddress.decodeUserFriendly(""))
    }

    @Test
    fun tonCrc16MatchesFixture() {
        // CRC-16/XMODEM of the fixture's first 34 bytes is
        // 0x538d, stored big-endian as the tail bytes.
        val raw = TonAddress.base64UrlDecode(fixtureAddress)
        assertEquals(36, raw.size)
        assertEquals(0x538d, TonAddress.crc16Xmodem(raw.copyOfRange(0, 34)))
        assertEquals(0x53, raw[34].toInt() and 0xff)
        assertEquals(0x8d, raw[35].toInt() and 0xff)
        // The known vectors: empty input and "123456789".
        assertEquals(0x0000, TonAddress.crc16Xmodem(ByteArray(0)))
        assertEquals(0x31c3, TonAddress.crc16Xmodem("123456789".toByteArray()))
    }

    @Test
    fun tonBase64UrlRoundTrip() {
        val bytes = TonAddress.base64UrlDecode(tonAddressUq)
        assertEquals(36, bytes.size)
        assertEquals(tonAddressUq, TonAddress.base64UrlEncode(bytes))
        assertEquals(fixtureAddress, TonAddress.base64UrlEncode(TonAddress.base64UrlDecode(fixtureAddress)))
        // URL-safe alphabet: no '+' or '/' anywhere.
        assertFalse(TonAddress.base64UrlEncode(ByteArray(36) { 0xff.toByte() }).contains("+"))
        assertFalse(TonAddress.base64UrlEncode(ByteArray(36) { 0xff.toByte() }).contains("/"))
    }

    @Test
    fun tonRawForm() {
        assertEquals("0:$tonStateInitHash", TonAddress.toRaw(tonAddressUq))
        assertEquals("0:$tonStateInitHash", TonAddress.toRaw(tonAddressEq))
        assertEquals("0:$fixtureHash", TonAddress.toRaw(fixtureAddress))
        assertNull(TonAddress.toRaw("not-an-address"))
    }

    @Test
    fun tonAddressValidation() {
        assertTrue(TonAddress.isValid(tonAddressUq))
        assertTrue(TonAddress.isValid(tonAddressEq))
        assertTrue(TonAddress.isValid(fixtureAddress))
        assertTrue(TonAddress.isValid("0:$tonStateInitHash"))
        assertTrue(TonAddress.isValid("0:${tonStateInitHash.uppercase()}"))
        // A Tron address is never a TON recipient, and vice versa.
        assertFalse(TonAddress.isValid(tronAddress))
        assertFalse(TonAddress.isValid("cosmos1r5v5srda7xfth3hn2s26txvrcrntldjumt8mhl"))
        assertFalse(TonAddress.isValid("0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"))
        // A bad checksum, a short raw hash, a wrong workchain.
        assertFalse(TonAddress.isValid(tonAddressUq.dropLast(1) + "x"))
        assertFalse(TonAddress.isValid("0:${tonStateInitHash.drop(2)}"))
        assertFalse(TonAddress.isValid("1:$tonStateInitHash"))
        assertFalse(TonAddress.isValid(""))
        // Bounceable: EQ… true, UQ… false, raw defaults true.
        assertTrue(TonAddress.isBounceable(tonAddressEq))
        assertFalse(TonAddress.isBounceable(tonAddressUq))
        assertTrue(TonAddress.isBounceable("0:$tonStateInitHash"))
    }

    @Test
    fun tronAddressEncodesVector() {
        assertEquals(tronAddress, TronAddress.encode(hex(tronEth20)))
        assertEquals(tronHex, TronAddress.toHex(tronAddress))
        assertEquals(tronEth20, hexOf(TronAddress.payload(tronAddress)!!))
    }

    @Test
    fun tronAddressValidation() {
        assertTrue(TronAddress.isValid(tronAddress))
        // A bad checksum never validates.
        assertFalse(TronAddress.isValid(tronAddress.dropLast(1) + "x"))
        // A Bitcoin P2PKH address (same Base58Check shape,
        // different version byte) is never a Tron recipient.
        assertFalse(TronAddress.isValid("1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa"))
        // A TON address is never a Tron recipient.
        assertFalse(TronAddress.isValid(tonAddressUq))
        assertFalse(TronAddress.isValid(""))
        assertNull(TronAddress.payload(tronAddress.dropLast(1) + "x"))
        assertNull(TronAddress.toHex("not-an-address"))
    }

    @Test
    fun parseToncenterBalance() {
        // Live shape (test address, 9 Dec 2026).
        assertEquals(
            BigInteger.ZERO,
            TonParses.parseToncenterBalance(obj("""{"ok":true,"result":"0","@extra":"1796808950:2:13.31"}""")),
        )
        assertEquals(
            BigInteger("123456789"),
            TonParses.parseToncenterBalance(obj("""{"ok":true,"result":"123456789"}""")),
        )
        runCatching { TonParses.parseToncenterBalance(obj("""{"ok":false,"error":"bad address","code":400}""")) }
            .onSuccess { throw AssertionError("a rejected balance read must throw") }
        runCatching { TonParses.parseToncenterBalance(obj("""{}""")) }
            .onSuccess { throw AssertionError("a missing result must throw") }
    }

    @Test
    fun parseTonapiBalanceAndSeqno() {
        // Live shape (test address, 9 Dec 2026 — a
        // never-deployed wallet: status nonexist, balance 0).
        assertEquals(
            BigInteger.ZERO,
            TonParses.parseTonapiBalance(
                obj("""{"address":"0:$tonStateInitHash","balance":0,"last_activity":0,"status":"nonexist","get_methods":[],"is_wallet":true}"""),
            ),
        )
        assertEquals(
            BigInteger("5000000000"),
            TonParses.parseTonapiBalance(obj("""{"address":"0:aa","balance":5000000000,"status":"active"}""")),
        )
        assertEquals(0L, TonParses.parseTonapiSeqno(obj("""{"seqno":0}""")))
        assertEquals(137L, TonParses.parseTonapiSeqno(obj("""{"seqno":137}""")))
        runCatching { TonParses.parseTonapiBalance(obj("""{}""")) }
            .onSuccess { throw AssertionError("a missing balance must throw") }
        runCatching { TonParses.parseTonapiSeqno(obj("""{}""")) }
            .onSuccess { throw AssertionError("a missing seqno must throw") }
    }

    @Test
    fun parseToncenterSeqno() {
        // runGetMethod seqno: the stack entry is ["num","0x<hex>"].
        assertEquals(
            0L,
            TonParses.parseToncenterSeqno(
                obj("""{"ok":true,"result":{"gas_used":1000,"stack":[["num","0x0"]],"exit_code":0}}"""),
            ),
        )
        assertEquals(
            137L,
            TonParses.parseToncenterSeqno(
                obj("""{"ok":true,"result":{"stack":[["num","0x89"]],"exit_code":0}}"""),
            ),
        )
        // A non-zero exit code is a FAILED read, never a
        // seqno: the live fixture for the undeployed test
        // wallet answers exit_code -13 with a meaningless
        // stack (0x14c97) — reading it would sign seqno
        // 84119, a message that can never succeed.
        runCatching {
            TonParses.parseToncenterSeqno(
                obj("""{"ok":true,"result":{"gas_used":0,"stack":[["num","0x14c97"]],"exit_code":-13}}"""),
            )
        }.onSuccess { throw AssertionError("a non-zero exit_code must throw, not return the garbage stack") }
        runCatching {
            TonParses.parseToncenterSeqno(obj("""{"ok":false,"error":"nope"}"""))
        }.onSuccess { throw AssertionError("a rejected runGetMethod must throw") }
        runCatching { TonParses.parseToncenterSeqno(obj("""{"ok":true,"result":{}}""")) }
            .onSuccess { throw AssertionError("a missing stack must throw") }
    }

    @Test
    fun parseEstimateFee() {
        // Live shape (toncenter estimateFee): the total is
        // the sum of the four source fees.
        assertEquals(
            10_600_000L,
            TonParses.parseEstimateFee(
                obj("""{"ok":true,"result":{"source_fees":{"in_fwd_fee":1000000,"storage_fee":100000,"gas_fee":5000000,"fwd_fee":4500000},"destination_fees":[]}}"""),
            ),
        )
        runCatching {
            TonParses.parseEstimateFee(obj("""{"ok":false,"error":"bad boc","code":500}"""))
        }.onSuccess { throw AssertionError("a rejected estimateFee must throw") }
        runCatching {
            TonParses.parseEstimateFee(obj("""{"ok":true,"result":{"source_fees":{"in_fwd_fee":1}}}"""))
        }.onSuccess { throw AssertionError("a partial source_fees must throw") }
    }

    @Test
    fun parseTonBroadcast() {
        // A success returns the hash — and it must equal the
        // signer's message hash.
        assertEquals(
            "aa".repeat(32),
            TonParses.parseSendBocReturnHash(
                obj("""{"ok":true,"result":"${"aa".repeat(32)}"}"""),
                "aa".repeat(32),
            ),
        )
        // A node rejection throws with the node's wording.
        val thrown = runCatching {
            TonParses.parseSendBocReturnHash(
                obj("""{"ok":false,"error":"INVALID_BAG_OF_CELLS: body cannot deserialize bag-of-cells","code":500}"""),
                "aa".repeat(32),
            )
        }.exceptionOrNull()
        assertNotNull(thrown)
        assertTrue(thrown!!.message!!.contains("INVALID_BAG_OF_CELLS"))
        // A hash mismatch is a hard failure, never a silent substitution.
        runCatching {
            TonParses.parseSendBocReturnHash(
                obj("""{"ok":true,"result":"${"bb".repeat(32)}"}"""),
                "aa".repeat(32),
            )
        }.onSuccess { throw AssertionError("a mismatched broadcast hash must throw") }
        // sendBoc (no hash): ok:true accepts.
        TonParses.parseSendBoc(obj("""{"ok":true}"""))
        runCatching { TonParses.parseSendBoc(obj("""{"ok":false,"error":"nope"}""")) }
            .onSuccess { throw AssertionError("a rejected sendBoc must throw") }
        // The HTTP-500 form: toncenter answers a rejected
        // message with HTTP 500 + the same JSON body (live
        // garbage-BOC fixture, 9 Dec 2026) — the broadcast
        // client extracts the rejection from NonEvmHttp's
        // "HTTP 500: {…}" throw instead of treating it as a
        // dead host (the Batch 4a Celestia precedent).
        assertEquals(
            "TON broadcast rejected: INVALID_BAG_OF_CELLS: bodycannot deserialize bag-of-cells: not enough bytes (3 present, 10 required)",
            TonParses.parseHttp500Rejection(
                """{"ok":false,"error":"INVALID_BAG_OF_CELLS: bodycannot deserialize bag-of-cells: not enough bytes (3 present, 10 required)","code":500,"@extra":"1796810564:5,13,6,7,12:0.07"}""",
            ),
        )
        assertNull(TonParses.parseHttp500Rejection("""{"ok":true}"""))
        assertNull(TonParses.parseHttp500Rejection("""{"ok":false}"""))
        assertNull(TonParses.parseHttp500Rejection("not json"))
    }

    @Test
    fun parseTronBalances() {
        // Live shape (Trongrid v1 accounts, test address, 9 Dec 2026).
        assertEquals(
            BigInteger.ZERO,
            TronParses.parseTrongridBalance(
                obj("""{"data":[{"address":"$tronHex","balance":0}],"success":true}"""),
            ),
        )
        assertEquals(
            BigInteger("123456789"),
            TronParses.parseTrongridBalance(
                obj("""{"data":[{"address":"$tronHex","balance":123456789}],"success":true}"""),
            ),
        )
        // No account yet: an empty data array is a zero
        // balance, honestly (the address has never been used).
        assertEquals(
            BigInteger.ZERO,
            TronParses.parseTrongridBalance(obj("""{"data":[],"success":true}""")),
        )
        assertTrue(TronParses.parseTrongridExists(obj("""{"data":[{"address":"$tronHex","balance":0}],"success":true}""")))
        assertFalse(TronParses.parseTrongridExists(obj("""{"data":[],"success":true}""")))
        // Live shape (TronScan /api/account, test address).
        assertEquals(
            BigInteger.ZERO,
            TronParses.parseTronscanBalance(obj("""{"balance":"0","address":"$tronAddress"}""")),
        )
        assertEquals(
            BigInteger.ZERO,
            TronParses.parseTronscanBalance(obj("""{}""")),
        )
        runCatching { TronParses.parseTrongridBalance(obj("""{}""")) }
            .onSuccess { throw AssertionError("a missing data array must throw") }
    }

    @Test
    fun parseTronAccountResource() {
        // Live shape (TronStack getaccountresource, test
        // address, 9 Dec 2026 — 342 of 600 free units used,
        // no stake).
        val bandwidth = TronParses.parseAccountResource(
            obj("""{"freeNetUsed":342,"freeNetLimit":600,"TotalNetLimit":43200000000,"TotalNetWeight":26609181608}"""),
        )
        assertEquals(258L, bandwidth.freeRemaining)
        assertEquals(0L, bandwidth.stakedRemaining)
        val staked = TronParses.parseAccountResource(
            obj("""{"freeNetUsed":0,"freeNetLimit":600,"NetLimit":10000,"NetUsed":2500}"""),
        )
        assertEquals(600L, staked.freeRemaining)
        assertEquals(7500L, staked.stakedRemaining)
        runCatching { TronParses.parseAccountResource(obj("""{}""")) }
            .onSuccess { throw AssertionError("a missing freeNetUsed must throw") }
    }

    @Test
    fun parseTronChainParameters() {
        // Live shape (TronStack getchainparameters, 9 Dec 2026).
        val params = TronParses.parseChainParameters(
            obj("""{"chainParameter":[{"key":"getTransactionFee","value":1000},{"key":"getEnergyFee","value":100},{"key":"getFreeNetLimit","value":600},{"key":"getCreateAccountFee","value":100000},{"key":"getCreateNewAccountFeeInSystemContract","value":1000000},{"key":"getMemoFee","value":1000000}]}"""),
        )
        assertEquals(1000L, params.transactionFeeSunPerUnit)
        assertEquals(600L, params.freeNetLimit)
        assertEquals(100000L, params.createAccountFeeSun)
        assertEquals(1000000L, params.createNewAccountFeeSun)
        // A missing key falls back to the documented value.
        val partial = TronParses.parseChainParameters(
            obj("""{"chainParameter":[{"key":"getTransactionFee","value":2000}]}"""),
        )
        assertEquals(2000L, partial.transactionFeeSunPerUnit)
        assertEquals(600L, partial.freeNetLimit)
        assertEquals(1000000L, partial.createNewAccountFeeSun)
        runCatching { TronParses.parseChainParameters(obj("""{}""")) }
            .onSuccess { throw AssertionError("a missing chainParameter array must throw") }
    }

    @Test
    fun parseTronNowBlock() {
        // Live shape (TronStack getnowblock, block 88,711,243, 9 Dec 2026).
        val block = TronParses.parseNowBlock(
            obj("""{"blockID":"00000000054a2c1b00000000000000000000000000000000000000000000000000","block_header":{"raw_data":{"number":88711243,"timestamp":1796800000000,"txTrieRoot":"aa","parentHash":"bb","witness_address":"cc","version":1},"witness_signature":"dd"}}"""),
        )
        assertEquals(88_711_243L, block.number)
        assertEquals(1_796_800_000_000L, block.timestampMs)
        assertEquals("aa", block.txTrieRootHex)
        assertEquals("bb", block.parentHashHex)
        assertEquals("cc", block.witnessAddressHex)
        assertEquals(1, block.version)
        runCatching { TronParses.parseNowBlock(obj("""{}""")) }
            .onSuccess { throw AssertionError("a missing blockID must throw") }
    }

    @Test
    fun parseTronBroadcast() {
        // A success returns the txid — and it must equal the
        // signer's id.
        assertEquals(
            "aa".repeat(32),
            TronParses.parseBroadcast(
                obj("""{"result":true,"txid":"${"aa".repeat(32)}"}"""),
                "aa".repeat(32),
            ),
        )
        // A node rejection throws with the node's wording.
        val thrown = runCatching {
            TronParses.parseBroadcast(
                obj("""{"result":false,"code":"BANDWIDTH","message":"bandwidth is not enough"}"""),
                "aa".repeat(32),
            )
        }.exceptionOrNull()
        assertNotNull(thrown)
        assertTrue(thrown!!.message!!.contains("bandwidth is not enough"))
        // A txid mismatch is a hard failure.
        runCatching {
            TronParses.parseBroadcast(
                obj("""{"result":true,"txid":"${"bb".repeat(32)}"}"""),
                "aa".repeat(32),
            )
        }.onSuccess { throw AssertionError("a mismatched broadcast txid must throw") }
        // The live rejection shapes carry NO "result" field
        // at all (9 Dec 2026): a malformed body answers
        // {"Error":"…"}; a well-formed but unacceptable
        // transaction answers {"code":"…","message":"<hex>",
        // "txid":"…"} with the message hex-encoded. Both
        // must throw as rejections, never as "carried no
        // result" (the earlier revision misread them as
        // dead hosts — the instrumented test caught it).
        val expired = runCatching {
            TronParses.parseBroadcast(
                obj("""{"code":"TRANSACTION_EXPIRATION_ERROR","message":"5472616e73616374696f6e2065787069726564","txid":"${"aa".repeat(32)}"}"""),
                "aa".repeat(32),
            )
        }.exceptionOrNull()
        assertNotNull(expired)
        assertTrue(expired!!.message!!.contains("TRANSACTION_EXPIRATION_ERROR"))
        assertTrue(expired.message!!.contains("Transaction expired"))
        val malformed = runCatching {
            TronParses.parseBroadcast(
                obj("""{"Error":"class java.lang.NullPointerException : null"}"""),
                "aa".repeat(32),
            )
        }.exceptionOrNull()
        assertNotNull(malformed)
        assertTrue(malformed!!.message!!.contains("NullPointerException"))
        // A body with neither shape is still unknown, never
        // a fabricated success.
        runCatching {
            TronParses.parseBroadcast(obj("""{}"""), "aa".repeat(32))
        }.onSuccess { throw AssertionError("an empty broadcast body must throw") }
    }

    @Test
    fun parseTronTxInfo() {
        val info = TronParses.parseTxInfo(
            obj("""{"id":"${"aa".repeat(32)}","blockNumber":88711243,"blockTimeStamp":1796800000000,"net_usage":268}"""),
        )
        assertNotNull(info)
        assertEquals(88_711_243L, info!!.blockNumber)
        assertEquals(268L, info.netUsage)
        // An empty object means the node has no record yet.
        assertNull(TronParses.parseTxInfo(obj("""{}""")))
    }

    @Test
    fun tronFeeModel() {
        // A standard transfer is ~265-270 units (raw_data +
        // framing + the 64 result units).
        val units = TronFees.unitsFor(130)
        assertEquals(130L + 70L + 64L, units)
        assertTrue("a standard transfer must land in the documented 257-275 band", units in 257L..275L)
        // Free allowance covers it: no burn.
        assertEquals(
            0L,
            TronFees.feeSun(units, true, TronFees.Bandwidth(freeRemaining = 600L, stakedRemaining = 0L)),
        )
        // Staked bandwidth covers it: no burn.
        assertEquals(
            0L,
            TronFees.feeSun(units, true, TronFees.Bandwidth(freeRemaining = 0L, stakedRemaining = 10_000L)),
        )
        // Neither covers it: burn for ALL units (no partial
        // combination — the network burns the whole amount).
        assertEquals(
            units * 1_000L,
            TronFees.feeSun(units, true, TronFees.Bandwidth(freeRemaining = 258L, stakedRemaining = 0L)),
        )
        // The test account's live position (258 free units
        // remaining at probe time) does not cover a
        // ~268-unit transfer — the fee is the full burn.
        assertEquals(
            268_000L,
            TronFees.feeSun(268L, true, TronFees.Bandwidth(freeRemaining = 258L, stakedRemaining = 0L)),
        )
        // A new account: 1 TRX creation + 0.1 TRX bandwidth
        // (no staked bandwidth covers it).
        assertEquals(
            1_100_000L,
            TronFees.feeSun(units, false, TronFees.Bandwidth(freeRemaining = 600L, stakedRemaining = 0L)),
        )
        // A new account with staked bandwidth covering the
        // transfer: the creation fee only.
        assertEquals(
            1_000_000L,
            TronFees.feeSun(units, false, TronFees.Bandwidth(freeRemaining = 0L, stakedRemaining = 10_000L)),
        )
        // The documented fallback parameters are the live ones.
        val defaults = TronFees.ChainParameters()
        assertEquals(1_000L, defaults.transactionFeeSunPerUnit)
        assertEquals(600L, defaults.freeNetLimit)
        assertEquals(1_000_000L, defaults.createNewAccountFeeSun)
        assertEquals(100_000L, defaults.createAccountFeeSun)
    }

    @Test
    fun explorerEndpointsContainNoUpstreamHost() {
        val forbidden = listOf(
            "gemnodes", "api.gemwallet.com", "gemwallet.com",
            "assets.gemwallet.com", "gemwallet",
        )
        for (url in TonEndpoints.ALL + TronEndpoints.ALL) {
            assertTrue("endpoint must be https: $url", url.startsWith("https://"))
            for (bad in forbidden) {
                assertFalse("Upstream endpoint string in $url", url.contains(bad))
            }
        }
        assertEquals("https://toncenter.com/api/v2", TonEndpoints.TONCENTER)
        assertEquals("https://tonapi.io/v2", TonEndpoints.TONAPI)
        assertEquals("https://api.tronstack.io", TronEndpoints.TRONSTACK)
        assertEquals("https://api.trongrid.io", TronEndpoints.TRONGRID)
        assertEquals("https://apilist.tronscanapi.com", TronEndpoints.TRONSCAN_API)
    }

    @Test
    fun chainIdsDistinct() {
        assertEquals(-17L, TonChains.chainIdFor("TON"))
        assertEquals(-18L, TronChains.chainIdFor("TRX"))
        // Distinct from the BTC (-1), SOL (-2), SPL (-3),
        // R7 UTXO (-4…-8) and R1 Cosmos (-9…-16) sentinels.
        val taken = listOf(-1L, -2L, -3L, -4L, -5L, -6L, -7L, -8L,
            -9L, -10L, -11L, -12L, -13L, -14L, -15L, -16L)
        assertTrue(taken.none { it == TonChains.chainIdFor("TON") })
        assertTrue(taken.none { it == TronChains.chainIdFor("TRX") })
        assertEquals(-17L, com.bawa.wallet.accounting.AssetKeys.TON_CHAIN_ID)
        assertEquals(-18L, com.bawa.wallet.accounting.AssetKeys.TRON_CHAIN_ID)
        runCatching { TonChains.chainIdFor("TRX") }
            .onSuccess { throw AssertionError("TonChains must not answer for TRX") }
        runCatching { TronChains.chainIdFor("TON") }
            .onSuccess { throw AssertionError("TronChains must not answer for TON") }
    }

    @Test
    fun sendEnabledFlags() {
        assertTrue(TonChains.TON.sendEnabled)
        assertTrue(TronChains.TRON.sendEnabled)
    }

    @Test
    fun historyUnavailableOnBoth() {
        // RECHECK F2: tonapi-events + TronGrid readers built.
        assertTrue(TonChains.TON.historyAvailable)
        assertTrue(TronChains.TRON.historyAvailable)
    }


    @Test
    fun tronTxExpiration() {
        assertEquals(60_000L, TronChains.TX_EXPIRATION_MS)
    }
}
