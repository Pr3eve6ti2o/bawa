package com.bawa.wallet.positions

import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.Multicall3
import org.bouncycastle.jcajce.provider.digest.Keccak
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/**
 * G29: the positions ABI layer — every selector pinned against
 * its signature with BouncyCastle keccak (the B17 L1Fee
 * discipline: a wrong constant fails here, not on a user's
 * screen), and every decoder pinned against hand-built
 * payloads whose field values are known.
 */
class PositionsCodecTest {

    private fun selectorOf(signature: String): String {
        val digest = Keccak.Digest256().digest(signature.toByteArray(Charsets.US_ASCII))
        return digest.take(4).joinToString("") { "%02x".format(it) }
    }

    @Test
    fun selectorsMatchSignatures() {
        val cases = listOf(
            PositionsCodec.SIG_BALANCE_OF to PositionsCodec.SELECTOR_BALANCE_OF,
            PositionsCodec.SIG_GET_USER_ACCOUNT_DATA to PositionsCodec.SELECTOR_GET_USER_ACCOUNT_DATA,
            PositionsCodec.SIG_GET_RESERVES_LIST to PositionsCodec.SELECTOR_GET_RESERVES_LIST,
            PositionsCodec.SIG_GET_RESERVE_DATA to PositionsCodec.SELECTOR_GET_RESERVE_DATA,
            PositionsCodec.SIG_GET_USER_CONFIGURATION to PositionsCodec.SELECTOR_GET_USER_CONFIGURATION,
            PositionsCodec.SIG_GET_ALL_USER_REWARDS to PositionsCodec.SELECTOR_GET_ALL_USER_REWARDS,
            PositionsCodec.SIG_ST_ETH_PER_TOKEN to PositionsCodec.SELECTOR_ST_ETH_PER_TOKEN,
            PositionsCodec.SIG_TOKEN_OF_OWNER_BY_INDEX to PositionsCodec.SELECTOR_TOKEN_OF_OWNER_BY_INDEX,
            PositionsCodec.SIG_NPM_POSITIONS to PositionsCodec.SELECTOR_NPM_POSITIONS,
            PositionsCodec.SIG_GET_POOL to PositionsCodec.SELECTOR_GET_POOL,
            PositionsCodec.SIG_SLOT0 to PositionsCodec.SELECTOR_SLOT0,
            PositionsCodec.SIG_CLAIM_REWARDS to PositionsCodec.SELECTOR_CLAIM_REWARDS,
        )
        cases.forEach { (signature, selector) ->
            assertEquals("$signature selector", selectorOf(signature), selector)
        }
    }

    // ---- payload builders ----

    private fun word(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        val out = ByteArray(32)
        val copy = minOf(raw.size, 32)
        System.arraycopy(raw, raw.size - copy, out, 32 - copy, copy)
        return out
    }

    private fun word(value: Long): ByteArray = word(BigInteger.valueOf(value))

    private fun signedWord(value: Long): ByteArray {
        val mod = BigInteger.valueOf(value).mod(BigInteger.ONE.shiftLeft(256))
        return word(mod)
    }

    private fun addressWord(address: String): ByteArray {
        val bytes = Hex.hexToBytes(address)
        val out = ByteArray(32)
        System.arraycopy(bytes, 0, out, 12, 20)
        return out
    }

    private fun resultOf(vararg words: ByteArray): Multicall3.Result {
        var data = ByteArray(0)
        words.forEach { data += it }
        return Multicall3.Result(true, data)
    }

    private val usdc = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"
    private val weth = "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2"

    // ---- decoders ----

    @Test
    fun decodesUserAccountData() {
        val data = PositionsCodec.decodeUserAccountData(
            resultOf(
                word(BigInteger("500000000000")), // $5,000.00 collateral (8dp)
                word(BigInteger("100000000000")), // $1,000.00 debt
                word(BigInteger("200000000000")),
                word(8500),
                word(8000),
                word(BigInteger("1830000000000000000")), // HF 1.83
            ),
        )!!
        assertEquals(BigInteger("500000000000"), data.totalCollateralBase)
        assertEquals(BigInteger("100000000000"), data.totalDebtBase)
        assertEquals(BigInteger("1830000000000000000"), data.healthFactorRaw)
    }

    @Test
    fun shortOrFailedDataDecodesToNull() {
        assertNull(
            PositionsCodec.decodeUserAccountData(resultOf(word(1), word(2), word(3))),
        )
        assertNull(
            PositionsCodec.decodeUserAccountData(Multicall3.Result(false, ByteArray(32 * 6))),
        )
        assertNull(PositionsCodec.decodeAddressArray(Multicall3.Result(true, ByteArray(0))))
    }

    @Test
    fun decodesReservesList() {
        val list = PositionsCodec.decodeAddressArray(
            resultOf(word(32), word(2), addressWord(usdc), addressWord(weth)),
        )!!
        assertEquals(listOf(usdc.lowercase(), weth.lowercase()), list)
    }

    @Test
    fun decodesReserveDataFields() {
        // configuration: LTV 8000 (bits 0–15) + 6 decimals (bits 48–55)
        val config = BigInteger.valueOf(8000) or (BigInteger.valueOf(6) shl 48)
        val data = PositionsCodec.decodeReserveData(
            resultOf(
                word(config),
                word(BigInteger("1000000000000000000000000000")), // liquidityIndex
                word(BigInteger("32100000000000000000000000")), // liquidityRate 3.21%
                word(BigInteger("999000000000000000000000000")),
                word(BigInteger("50200000000000000000000000")), // variableBorrowRate 5.02%
                word(BigInteger.ZERO),
                word(1700000000),
                word(3), // reserve id
                addressWord("0x98C23E9d8f34FEFb1B7BD6a91B7FF122F4e16F5c"), // aToken
                addressWord("0x00000000000000000000000000000000000000a1"),
                addressWord("0x00000000000000000000000000000000000000a2"),
                addressWord("0x00000000000000000000000000000000000000a3"),
                word(BigInteger.ZERO),
                word(BigInteger.ZERO),
                word(BigInteger.ZERO),
            ),
        )!!
        assertEquals(8000, data.ltvBps)
        assertEquals(6, data.decimals)
        assertEquals(3, data.reserveId)
        assertEquals("0x98c23e9d8f34fefb1b7bd6a91b7ff122f4e16f5c", data.aToken)
        assertEquals(BigInteger("32100000000000000000000000"), data.liquidityRateRay)
        assertEquals(BigInteger("50200000000000000000000000"), data.variableBorrowRateRay)
    }

    @Test
    fun hostileReserveIdDecodesToNull() {
        // DL-150: reserveId narrowed with toInt() — 2^32 + 3
        // wrapped to 3 and fed the collateral bitmap shift.
        val config = BigInteger.valueOf(8000) or (BigInteger.valueOf(6) shl 48)
        val data = PositionsCodec.decodeReserveData(
            resultOf(
                word(config),
                word(BigInteger("1000000000000000000000000000")),
                word(BigInteger("32100000000000000000000000")),
                word(BigInteger("999000000000000000000000000")),
                word(BigInteger("50200000000000000000000000")),
                word(BigInteger.ZERO),
                word(1700000000),
                word(BigInteger.ONE.shiftLeft(32).add(BigInteger.valueOf(3))),
                addressWord("0x98C23E9d8f34FEFb1B7BD6a91B7FF122F4e16F5c"),
                addressWord("0x00000000000000000000000000000000000000a1"),
                addressWord("0x00000000000000000000000000000000000000a2"),
                addressWord("0x00000000000000000000000000000000000000a3"),
                word(BigInteger.ZERO),
                word(BigInteger.ZERO),
                word(BigInteger.ZERO),
            ),
        )
        assertNull(data)
    }

    @Test
    fun userConfigurationBitmapBits() {
        // Reserve 3 used as collateral (bit 7), reserve 1 borrowing (bit 2).
        val bitmap = BigInteger.ONE.shiftLeft(7) or BigInteger.ONE.shiftLeft(2)
        assertTrue(PositionsCodec.usesAsCollateral(bitmap, 3))
        assertFalse(PositionsCodec.usesAsCollateral(bitmap, 1))
        assertTrue(PositionsCodec.isBorrowing(bitmap, 1))
        assertFalse(PositionsCodec.isBorrowing(bitmap, 3))
    }

    @Test
    fun decodesAllUserRewards() {
        val aave = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"
        // Layout: [offsetA=64][offsetB=128][lenA=1][addr][lenB=1][amount]
        val hex = "0x" +
            Hex.uintWord(BigInteger.valueOf(64)) +
            Hex.uintWord(BigInteger.valueOf(128)) +
            Hex.uintWord(BigInteger.ONE) +
            Hex.addressWord(aave) +
            Hex.uintWord(BigInteger.ONE) +
            Hex.uintWord(BigInteger("42000000000000000000"))
        val rewards = PositionsCodec.decodeAllUserRewards(hex)!!
        assertEquals(1, rewards.size)
        assertEquals(aave.lowercase(), rewards[0].first)
        assertEquals(BigInteger("42000000000000000000"), rewards[0].second)
    }

    @Test
    fun hostileTickDecodesToNull() {
        // DL-150: a tick word of 2^31 wrapped to Int.MIN_VALUE
        // under toInt() and fed UniV3Math. Out-of-Int-range is
        // malformed — null decode, like every other shape
        // failure in the codec.
        val data = PositionsCodec.decodeNpmPosition(
            resultOf(
                word(7),
                addressWord("0x0000000000000000000000000000000000000000"),
                addressWord(weth),
                addressWord(usdc),
                word(3000),
                word(BigInteger.ONE.shiftLeft(31)),
                signedWord(-199000),
                word(BigInteger("1000000000000000000")),
                word(BigInteger.ZERO),
                word(BigInteger.ZERO),
                word(BigInteger("500000")),
                word(BigInteger.ZERO),
            ),
        )
        assertNull(data)
    }

    @Test
    fun decodesNpmPositionWithNegativeTicks() {
        val data = PositionsCodec.decodeNpmPosition(
            resultOf(
                word(7), // nonce
                addressWord("0x0000000000000000000000000000000000000000"), // operator
                addressWord(weth),
                addressWord(usdc),
                word(3000), // fee
                signedWord(-200000),
                signedWord(-199000),
                word(BigInteger("1000000000000000000")), // liquidity
                word(BigInteger.ZERO),
                word(BigInteger.ZERO),
                word(BigInteger("500000")), // owed0
                word(BigInteger.ZERO), // owed1
            ),
        )!!
        assertEquals(weth.lowercase(), data.token0)
        assertEquals(usdc.lowercase(), data.token1)
        assertEquals(BigInteger.valueOf(3000), data.fee)
        assertEquals(-200000, data.tickLower)
        assertEquals(-199000, data.tickUpper)
        assertEquals(BigInteger("500000"), data.tokensOwed0)
    }

    @Test
    fun decodesSlot0() {
        val slot0 = PositionsCodec.decodeSlot0(
            resultOf(word(BigInteger.ONE.shiftLeft(96)), signedWord(-201234), word(0)),
        )!!
        assertEquals(BigInteger.ONE.shiftLeft(96), slot0.sqrtPriceX96)
        assertEquals(-201234, slot0.tick)
    }

    // ---- calldata shapes ----

    @Test
    fun calldataShapes() {
        val owner = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
        val data = PositionsCodec.userAccountDataCall(PositionsDeployments.AAVE_V3_POOL, owner)
        assertEquals(PositionsDeployments.AAVE_V3_POOL, data.target)
        assertEquals(
            "0x" + PositionsCodec.SELECTOR_GET_USER_ACCOUNT_DATA +
                "000000000000000000000000f278cf59f82edcf871d630f28ecc8056f25c1cdb",
            Hex.bytesToHex(data.callData),
        )
        val rewards = PositionsCodec.allUserRewardsCalldata(listOf(usdc), owner)
        assertTrue(rewards.startsWith("0x" + PositionsCodec.SELECTOR_GET_ALL_USER_REWARDS))
        // offset word (64) + address word + length word (1) + one address word
        assertEquals(2 + 8 + 64 * 4, rewards.length)
    }

    @Test
    fun claimRewardsCalldataLayout() {
        // PR-4: claimRewards(address[],uint256,address,address)
        // — the head is the array offset (four head words =
        // 128), the amount, the recipient and the reward
        // token, in signature order; the tail is the length
        // word + one address word per asset. Every word is
        // pinned by position so a transposed argument fails
        // here, not against the live controller.
        val owner = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
        val aToken = "0x00000000000000000000000000000000000000bb"
        val amount = BigInteger("123456789")
        val data = PositionsCodec.claimRewardsCalldata(
            assets = listOf(aToken, usdc),
            amount = amount,
            to = owner,
            reward = usdc,
        )
        val bytes = Hex.hexToBytes(data)
        assertEquals(4 + 32 * 7, bytes.size)
        assertEquals(
            PositionsCodec.SELECTOR_CLAIM_REWARDS,
            Hex.bytesToHex(bytes.copyOfRange(0, 4)).removePrefix("0x"),
        )
        fun wordAt(index: Int): BigInteger? =
            PositionsCodec.word(bytes.copyOfRange(4, bytes.size), index)
        assertEquals(BigInteger.valueOf(128), wordAt(0))
        assertEquals(amount, wordAt(1))
        assertEquals(owner.lowercase(), PositionsCodec.addressWord(bytes.copyOfRange(4, bytes.size), 2))
        assertEquals(usdc.lowercase(), PositionsCodec.addressWord(bytes.copyOfRange(4, bytes.size), 3))
        assertEquals(BigInteger.valueOf(2), wordAt(4))
        assertEquals(aToken, PositionsCodec.addressWord(bytes.copyOfRange(4, bytes.size), 5))
        assertEquals(usdc.lowercase(), PositionsCodec.addressWord(bytes.copyOfRange(4, bytes.size), 6))
    }

    @Test
    fun wrappedOffsetWordsDecodeToNull() {
        // AUD-077: an offset word of 2^32 + 32 used to wrap
        // through toInt() to a plausible 32 and decode as if
        // honest. Out-of-range words are malformed payloads.
        val huge = BigInteger.ONE.shiftLeft(32) + BigInteger.valueOf(32)
        assertNull(
            PositionsCodec.decodeAddressArray(
                resultOf(word(huge), word(1), addressWord(usdc)),
            ),
        )
        // Same for the rewards offsets: offA = 2^32 + 64.
        val hex = "0x" +
            Hex.uintWord(BigInteger.ONE.shiftLeft(32) + BigInteger.valueOf(64)) +
            Hex.uintWord(BigInteger.valueOf(128)) +
            Hex.uintWord(BigInteger.ONE) +
            Hex.addressWord(usdc) +
            Hex.uintWord(BigInteger.ONE) +
            Hex.uintWord(BigInteger.ONE)
        assertNull(PositionsCodec.decodeAllUserRewards(hex))
    }
}
