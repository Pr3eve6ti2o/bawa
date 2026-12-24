package com.bawa.wallet.nonevm

import java.math.BigInteger
import java.util.Base64
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * PB-R2/OP-TON-V5/OP-TON-CONF/OP-TON-STATEINIT +
 * PB-R4/OP-SUI-SIP58 gap tests.
 *
 * Vectors are independent of the code under test:
 * - V5R1 derivation: the tonutils-rs state-init fixture
 *   (pubkey 97f33453… → data 2810077a…, state-init
 *   b3806b48…, UQCzgGtI…), the same fixture family that
 *   pins V4R2 in ImportedB4bTonTronTest.
 * - BoC fixtures: built by an independent Python cell
 *   builder (synthetic code cell, real V5 data cell);
 *   hashes below are Python's, not TonBoc's.
 * - Sui personal-message digest: Python hashlib.blake2b
 *   over intent [3,0,0] ‖ BCS vector<u8> "hello sui".
 * Signing itself (WalletCore native) is device-proven,
 * as with every other chain here; these tests pin every
 * pure decision around it.
 */
class TonSuiGapTest {

    private val fixturePubkey =
        "97f33453272c2d998585c19687aa9d0981c83be4c7e1fda2d35f1b058a93b8ae"

    private fun hex(s: String): ByteArray = TonAddress.hex(s)
    private fun hexOf(bytes: ByteArray): String = TonAddress.hexOf(bytes)

    // ---------- OP-TON-V5: V5R1 derivation ----------

    @Test
    fun v5Constants() {
        assertEquals(
            "20834b7b72b112147e1b2fb457b84e74d1a30f04f737d4f62a668e9552d2b72f",
            TonWalletDerivation.V5R1_CODE_HASH_HEX,
        )
        assertEquals(6, TonWalletDerivation.V5R1_CODE_DEPTH)
        assertEquals(0x7FFFFF11L, TonWalletDerivation.V5R1_WALLET_ID)
    }

    @Test
    fun v5DataCellHashMatchesFixture() {
        assertEquals(
            "2810077ac4763fae4800f007edcbd22999c4693d7fd488199cb0be3660dfaf9f",
            hexOf(
                TonWalletDerivation.dataCellHash(
                    TonWalletVersion.V5R1, hex(fixturePubkey),
                ),
            ),
        )
    }

    @Test
    fun v5StateInitHashMatchesFixture() {
        assertEquals(
            "b3806b48c4ef72119d573780ccbc4c1066d3516675158331de064cb02b117abb",
            hexOf(
                TonWalletDerivation.stateInitHash(
                    TonWalletVersion.V5R1, hex(fixturePubkey),
                ),
            ),
        )
    }

    @Test
    fun v5AddressMatchesFixture() {
        assertEquals(
            "UQCzgGtIxO9yEZ1XN4DMvEwQZtNRZnUVgzHeBkywKxF6u0Ir",
            TonWalletDerivation.encode(TonWalletVersion.V5R1, hex(fixturePubkey)),
        )
    }

    @Test
    fun v4DerivationUnchangedByVersionApi() {
        // The version API must reproduce the shipped V4R2
        // address exactly (fixture UQCQqH25…).
        assertEquals(
            "UQCQqH256ZpSbHiVgQznxnScA0fc67PntxMZjQzAtFUsslON",
            TonWalletDerivation.encode(TonWalletVersion.V4R2, hex(fixturePubkey)),
        )
        assertEquals(
            TonAddress.encode(hex(fixturePubkey)),
            TonWalletDerivation.encode(TonWalletVersion.V4R2, hex(fixturePubkey)),
        )
    }

    @Test
    fun v5AndV4AddressesDiffer() {
        assertTrue(
            TonWalletDerivation.encode(TonWalletVersion.V5R1, hex(fixturePubkey)) !=
                TonWalletDerivation.encode(TonWalletVersion.V4R2, hex(fixturePubkey)),
        )
    }

    // ---------- OP-TON-STATEINIT: BoC verifier ----------

    // Python-built fixtures (see header). Synthetic code
    // cell hash d0699942…, real V5 data cell, dest =
    // state-init hash 661c8dd7….
    private val bocWithInit =
        "te6ccgEBBQEAZQACRYgAzDkbr27DqU8egDJuilEmXv7s0K9ZpQyed2xQDiMJW14eAQQCATQCAwAK3q2+7wcAUYAAAAA///+Iy/maKZOWFszCwuDLQ9VOhMDkHfJj8P7Raa+NgsVJ3FcgAApzaWduAQ=="
    private val bocNoInit =
        "te6ccgEBAgEALQABRYgAzDkbr27DqU8egDJuilEmXv7s0K9ZpQyed2xQDiMJW14MAQAKc2lnbgE="
    private val bocWrongDest =
        "te6ccgEBBQEAZQACRYgAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAeAQQCATQCAwAK3q2+7wcAUYAAAAA///+Iy/maKZOWFszCwuDLQ9VOhMDkHfJj8P7Raa+NgsVJ3FcgAApzaWduAQ=="
    private val syntheticDest =
        "661c8dd7b761d4a78f4019374528932f7f766857acd2864f3bb628071184adaf"
    private val syntheticCode =
        "d0699942eec058ae0366f04cdc4d3584c0bd64d579573393a525b791ac583b89"
    private val fixtureData =
        "2810077ac4763fae4800f007edcbd22999c4693d7fd488199cb0be3660dfaf9f"

    @Test
    fun bocRootHashMatchesPython() {
        assertEquals(
            "919f1206a7a43ade655fb65205f5893877d90d69c3a7d7525945a0294b6d7f9b",
            hexOf(TonBoc.parseRoot(bocWithInit).hash()),
        )
    }

    @Test
    fun inspectWithStateInit() {
        val message = TonStateInitVerifier.inspect(bocWithInit)
        assertTrue(message.hasStateInit)
        assertEquals(syntheticDest, hexOf(message.destHash))
        assertEquals(syntheticDest, hexOf(message.stateInitHash!!))
        assertEquals(syntheticCode, hexOf(message.codeHash!!))
        assertEquals(fixtureData, hexOf(message.dataHash!!))
    }

    @Test
    fun inspectWithoutStateInit() {
        val message = TonStateInitVerifier.inspect(bocNoInit)
        assertFalse(message.hasStateInit)
        assertEquals(syntheticDest, hexOf(message.destHash))
        assertNull(message.stateInitHash)
    }

    @Test
    fun verifySeqno0WithInitPasses() {
        TonStateInitVerifier.verify(
            bocWithInit, hex(syntheticDest), true,
            hex(syntheticCode), hex(fixtureData),
        )
    }

    @Test
    fun verifySeqno0WithoutInitRefuses() {
        expectFailure {
            TonStateInitVerifier.verify(
                bocNoInit, hex(syntheticDest), true,
                hex(syntheticCode), hex(fixtureData),
            )
        }
    }

    @Test
    fun verifyDeployedWithInitRefuses() {
        expectFailure {
            TonStateInitVerifier.verify(
                bocWithInit, hex(syntheticDest), false,
                hex(syntheticCode), hex(fixtureData),
            )
        }
    }

    @Test
    fun verifyWrongDestRefuses() {
        expectFailure {
            TonStateInitVerifier.verify(
                bocWrongDest, hex(syntheticDest), true,
                hex(syntheticCode), hex(fixtureData),
            )
        }
    }

    @Test
    fun verifyWrongCodeRefuses() {
        expectFailure {
            TonStateInitVerifier.verify(
                bocWithInit, hex(syntheticDest), true,
                hex(TonWalletDerivation.V5R1_CODE_HASH_HEX), hex(fixtureData),
            )
        }
    }

    @Test
    fun bocRejectsGarbage() {
        expectFailure { TonBoc.parseRoot("not-base64!!") }
        expectFailure {
            TonBoc.parseRoot(Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3)))
        }
        // Truncated fixture.
        expectFailure { TonBoc.parseRoot(bocWithInit.dropLast(8)) }
    }

    // ---------- PB-R2: Jetton read + send policy ----------

    private fun jettonJson(walletAddress: String?): String {
        val wallet = walletAddress?.let {
            ""","wallet_address":{"address":"$it","is_scam":false,"is_wallet":true}"""
        } ?: ""
        return """{"balances":[{"balance":"5000000"$wallet,"jetton":{"address":"0:master","name":"Tether USD","symbol":"USD₮","decimals":6,"verification":"whitelist"}}]}"""
    }

    @Test
    fun jettonParseCarriesWalletAddress() {
        val parsed = TonJettons.parse(
            NonEvmHttp.parse(jettonJson("UQCzgGtIxO9yEZ1XN4DMvEwQZtNRZnUVgzHeBkywKxF6u0Ir"))
                .jsonObject,
        )
        assertEquals(1, parsed.size)
        assertEquals(
            "UQCzgGtIxO9yEZ1XN4DMvEwQZtNRZnUVgzHeBkywKxF6u0Ir",
            parsed[0].walletAddress,
        )
        assertEquals(BigInteger("5000000"), parsed[0].balanceRaw)
        assertTrue(parsed[0].verified)
    }

    @Test
    fun jettonParseWithoutWalletAddressIsEmptyNotGuessed() {
        val parsed = TonJettons.parse(NonEvmHttp.parse(jettonJson(null)).jsonObject)
        assertEquals("", parsed[0].walletAddress)
    }

    private fun jetton(balance: Long = 5_000_000L, wallet: String =
        "UQCzgGtIxO9yEZ1XN4DMvEwQZtNRZnUVgzHeBkywKxF6u0Ir") = JettonBalance(
        symbol = "USD₮", name = "Tether USD", decimals = 6,
        balanceRaw = BigInteger.valueOf(balance), verified = true,
        masterAddress = "0:master", walletAddress = wallet,
    )

    @Test
    fun jettonPolicyAllowsFundedSend() {
        assertNull(
            TonJettonSendPolicy.refusal(
                jetton(), BigInteger.valueOf(1_000_000L),
                BigInteger.valueOf(1_000_000_000L),
            ),
        )
    }

    @Test
    fun jettonPolicyRefusesOverBalance() {
        assertNotNull(
            TonJettonSendPolicy.refusal(
                jetton(), BigInteger.valueOf(5_000_001L),
                BigInteger.valueOf(1_000_000_000L),
            ),
        )
    }

    @Test
    fun jettonPolicyRefusesUnknownTonBalance() {
        assertNotNull(
            TonJettonSendPolicy.refusal(
                jetton(), BigInteger.ONE, null,
            ),
        )
    }

    @Test
    fun jettonPolicyRefusesMissingWalletAddress() {
        assertNotNull(
            TonJettonSendPolicy.refusal(
                jetton(wallet = ""), BigInteger.ONE,
                BigInteger.valueOf(1_000_000_000L),
            ),
        )
    }

    @Test
    fun jettonPolicyRefusesInsufficientAttachedTon() {
        // Attached 0.05 + fee reserve 0.05 = 0.1 TON needed.
        assertNotNull(
            TonJettonSendPolicy.refusal(
                jetton(), BigInteger.ONE,
                BigInteger.valueOf(99_999_999L),
            ),
        )
        assertNull(
            TonJettonSendPolicy.refusal(
                jetton(), BigInteger.ONE,
                BigInteger.valueOf(100_000_000L),
            ),
        )
    }

    @Test
    fun broadcastableBocCheck() {
        assertTrue(TonJettonSendPolicy.isBroadcastableBoc(bocWithInit))
        assertFalse(TonJettonSendPolicy.isBroadcastableBoc("aGVsbG8="))
        assertFalse(TonJettonSendPolicy.isBroadcastableBoc(""))
    }

    // ---------- OP-TON-CONF: confirmations ----------

    @Test
    fun confirmationParseSuccess() {
        val parsed = TonConfirmationParses.parseMessageTransaction(
            NonEvmHttp.parse(
                """{"hash":"abc","success":true,"aborted":false,"lt":123}""",
            ).jsonObject,
        )
        assertEquals(TonTxState.CONFIRMED, parsed!!.state)
        assertEquals(1L, parsed.confirmations)
        assertEquals("abc", parsed.transactionHash)
    }

    @Test
    fun confirmationParseAbortedIsFailed() {
        val parsed = TonConfirmationParses.parseMessageTransaction(
            NonEvmHttp.parse(
                """{"hash":"abc","success":false,"aborted":true}""",
            ).jsonObject,
        )
        assertEquals(TonTxState.FAILED, parsed!!.state)
        assertEquals(0L, parsed.confirmations)
    }

    @Test
    fun confirmationParseAbsentIsNull() {
        assertNull(
            TonConfirmationParses.parseMessageTransaction(
                NonEvmHttp.parse("""{}""").jsonObject,
            ),
        )
    }

    @Test
    fun confirmationFromSeqno() {
        assertEquals(
            TonTxState.PENDING,
            TonConfirmationParses.fromSeqno(2L, 2L).state,
        )
        assertEquals(
            TonTxState.CONFIRMED,
            TonConfirmationParses.fromSeqno(2L, 3L).state,
        )
    }

    @Test
    fun confirmationPollStopsAtConfirmed() = runBlocking {
        var calls = 0
        val reader = TonConfirmationReader(
            fetchMessageTransaction = {
                calls++
                if (calls < 3) null
                else TonConfirmation(TonTxState.CONFIRMED, "abc", 1L)
            },
            readSeqno = { 2L },
        )
        val result = reader.poll(
            "msg", "addr", signedSeqno = 2L,
            maxAttempts = 10, sleeper = {},
        )
        assertEquals(TonTxState.CONFIRMED, result.state)
        assertEquals(3, calls)
    }

    @Test
    fun confirmationSeqnoProofCoversIndexerLag() = runBlocking {
        val reader = TonConfirmationReader(
            fetchMessageTransaction = { null },
            readSeqno = { 3L },
        )
        val result = reader.status("msg", "addr", signedSeqno = 2L)
        assertEquals(TonTxState.CONFIRMED, result.state)
    }

    @Test
    fun confirmationUnknownWhenBothReadsFail() = runBlocking {
        val reader = TonConfirmationReader(
            fetchMessageTransaction = { throw IllegalStateException("down") },
            readSeqno = { throw IllegalStateException("down") },
        )
        val result = reader.status("msg", "addr", signedSeqno = 2L)
        assertEquals(TonTxState.UNKNOWN, result.state)
        assertNull(result.confirmations)
    }

    // ---------- PB-R4/OP-SUI-SIP58: message signing ----------

    @Test
    fun suiPersonalMessageDigestMatchesPython() {
        assertEquals(
            "b9a4606583ec89eefdfbd84e71eab6bb73db78b7fb76b3dbb071e3e6fbf14a11",
            hexOf(SuiMessageSigner.personalMessageDigest("hello sui".toByteArray())),
        )
    }

    @Test
    fun suiUleb128() {
        assertTrue(SuiMessageSigner.uleb128(0).contentEquals(byteArrayOf(0)))
        assertTrue(SuiMessageSigner.uleb128(127).contentEquals(byteArrayOf(127)))
        assertTrue(
            SuiMessageSigner.uleb128(128)
                .contentEquals(byteArrayOf(0x80.toByte(), 1)),
        )
        assertTrue(
            SuiMessageSigner.uleb128(16_384)
                .contentEquals(byteArrayOf(0x80.toByte(), 0x80.toByte(), 1)),
        )
    }

    @Test
    fun suiVerifyAcceptsRealSignatureAndRejectsTampering() {
        val seed = ByteArray(32) { it.toByte() }
        val priv = Ed25519PrivateKeyParameters(seed, 0)
        val pub = priv.generatePublicKey().encoded
        val message = "hello sui".toByteArray()
        val signer = Ed25519Signer()
        signer.init(true, priv)
        val digest = SuiMessageSigner.personalMessageDigest(message)
        signer.update(digest, 0, digest.size)
        val signature = byteArrayOf(0) + signer.generateSignature() + pub
        val encoded = Base64.getEncoder().encodeToString(signature)
        assertTrue(SuiMessageSigner.verify(message, encoded, pub))
        assertFalse(SuiMessageSigner.verify("hello sui!".toByteArray(), encoded, pub))
        assertFalse(SuiMessageSigner.verify(message, encoded, ByteArray(32)))
        assertFalse(SuiMessageSigner.verify(message, "aGVsbG8=", pub))
    }

    // ---------- OP-SUI-SIP58: address-balance policy ----------

    @Test
    fun suiPolicyAllowsCoinFundedSend() {
        assertNull(
            SuiAddressBalancePolicy.refusal(
                amountMist = BigInteger.valueOf(1_000_000L),
                gasBudgetMist = SuiChains.GAS_BUDGET_MIST,
                totalBalanceMist = BigInteger.valueOf(100_000_000L),
                coinObjectTotalMist = BigInteger.valueOf(100_000_000L),
                coinObjectCount = 1,
            ),
        )
    }

    @Test
    fun suiPolicyRefusesAddressBalanceOnly() {
        val refusal = SuiAddressBalancePolicy.refusal(
            amountMist = BigInteger.valueOf(1_000_000L),
            gasBudgetMist = SuiChains.GAS_BUDGET_MIST,
            totalBalanceMist = BigInteger.valueOf(100_000_000L),
            coinObjectTotalMist = BigInteger.ZERO,
            coinObjectCount = 0,
        )
        assertNotNull(refusal)
        assertTrue(refusal!!.contains("address balance"))
    }

    @Test
    fun suiPolicyRefusesUnknownAndInsufficient() {
        assertNotNull(
            SuiAddressBalancePolicy.refusal(
                BigInteger.ONE, SuiChains.GAS_BUDGET_MIST, null, null, 0,
            ),
        )
        assertNotNull(
            SuiAddressBalancePolicy.refusal(
                BigInteger.valueOf(200_000_000L), SuiChains.GAS_BUDGET_MIST,
                BigInteger.valueOf(100_000_000L),
                BigInteger.valueOf(100_000_000L), 1,
            ),
        )
    }

    @Test
    fun suiAddressBalanceDerived() {
        assertEquals(
            BigInteger.valueOf(40L),
            SuiAddressBalancePolicy.addressBalanceMist(
                BigInteger.valueOf(100L), BigInteger.valueOf(60L),
            ),
        )
        assertEquals(
            BigInteger.ZERO,
            SuiAddressBalancePolicy.addressBalanceMist(
                BigInteger.valueOf(60L), BigInteger.valueOf(100L),
            ),
        )
    }

    @Test
    fun suiValidDuringWindowRules() {
        val window = SuiAddressBalancePolicy.validDuring(100L, "chain-id", 7L)
        assertEquals(100L, window.minEpoch)
        assertEquals(101L, window.maxEpoch)
        expectFailure {
            SuiAddressBalancePolicy.ValidDuring(100L, 102L, "chain-id", 7L)
        }
        expectFailure {
            SuiAddressBalancePolicy.ValidDuring(100L, 101L, "", 7L)
        }
        expectFailure {
            SuiAddressBalancePolicy.ValidDuring(100L, 101L, "chain-id", -1L)
        }
    }

    @Test
    fun suiWalletCoreValidDuringUnsupportedPin() {
        // Evidence pin: flipping this requires a WalletCore
        // whose Sui.SigningInput carries valid_during (see
        // SuiSip58.kt header). The test exists so the flip
        // is a deliberate, reviewed change.
        assertFalse(SuiAddressBalancePolicy.WALLET_CORE_SUPPORTS_VALID_DURING)
    }

    private fun expectFailure(block: () -> Unit) {
        try {
            block()
            fail("expected failure")
        } catch (expected: Exception) {
            // require/check/parse failures all count.
        }
    }
}
