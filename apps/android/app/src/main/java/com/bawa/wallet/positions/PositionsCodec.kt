package com.bawa.wallet.positions

import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.Multicall3
import java.math.BigInteger

/**
 * G29: the pure ABI layer for the positions readers — call
 * builders (as Multicall3 [Multicall3.Call3]s, so every protocol
 * read batches into aggregate3 exactly like balances do) and
 * return-data decoders. No I/O: PositionsCodecTest pins every
 * selector against its signature with BouncyCastle keccak (the
 * B17 L1Fee discipline) and every decoder against hand-built
 * payloads whose field values are known.
 *
 * All decoders are total: short or malformed data yields null,
 * never a throw — a failed decode must degrade to the
 * protocol's Failed state, never crash the load and never
 * fabricate a figure.
 */
object PositionsCodec {

    // ---- signatures + selectors (keccak-pinned in tests) ----

    const val SIG_BALANCE_OF = "balanceOf(address)"
    const val SELECTOR_BALANCE_OF = "70a08231"

    const val SIG_GET_USER_ACCOUNT_DATA = "getUserAccountData(address)"
    const val SELECTOR_GET_USER_ACCOUNT_DATA = "bf92857c"

    const val SIG_GET_RESERVES_LIST = "getReservesList()"
    const val SELECTOR_GET_RESERVES_LIST = "d1946dbc"

    const val SIG_GET_RESERVE_DATA = "getReserveData(address)"
    const val SELECTOR_GET_RESERVE_DATA = "35ea6a75"

    const val SIG_GET_USER_CONFIGURATION = "getUserConfiguration(address)"
    const val SELECTOR_GET_USER_CONFIGURATION = "4417a583"

    const val SIG_GET_ALL_USER_REWARDS = "getAllUserRewards(address[],address)"
    const val SELECTOR_GET_ALL_USER_REWARDS = "4c0369c3"

    const val SIG_CLAIM_REWARDS = "claimRewards(address[],uint256,address,address)"
    const val SELECTOR_CLAIM_REWARDS = "236300dc"

    const val SIG_ST_ETH_PER_TOKEN = "stEthPerToken()"
    const val SELECTOR_ST_ETH_PER_TOKEN = "035faf82"

    const val SIG_TOKEN_OF_OWNER_BY_INDEX = "tokenOfOwnerByIndex(address,uint256)"
    const val SELECTOR_TOKEN_OF_OWNER_BY_INDEX = "2f745c59"

    const val SIG_NPM_POSITIONS = "positions(uint256)"
    const val SELECTOR_NPM_POSITIONS = "99fbab88"

    const val SIG_GET_POOL = "getPool(address,address,uint24)"
    const val SELECTOR_GET_POOL = "1698ee82"

    const val SIG_SLOT0 = "slot0()"
    const val SELECTOR_SLOT0 = "3850c7bd"

    // BUGFIX B4b (WB-15): emergency-exit calls for the known
    // position contracts. Selectors keccak-pinned in tests.
    const val SIG_AAVE_WITHDRAW = "withdraw(address,uint256,address)"
    const val SELECTOR_AAVE_WITHDRAW = "69328dec"

    const val SIG_WSTETH_UNWRAP = "unwrap(uint256)"
    const val SELECTOR_WSTETH_UNWRAP = "de0e9a3e"

    const val SIG_NPM_DECREASE =
        "decreaseLiquidity((uint256,uint128,uint256,uint256,uint256))"
    const val SELECTOR_NPM_DECREASE = "0c49ccbe"

    const val SIG_NPM_COLLECT = "collect((uint256,address,uint128,uint128))"
    const val SELECTOR_NPM_COLLECT = "fc6f7865"

    const val SIG_NPM_MULTICALL = "multicall(bytes[])"
    const val SELECTOR_NPM_MULTICALL = "ac9650d8"

    // ---- call builders ----

    private fun call(target: String, dataHex: String): Multicall3.Call3 =
        Multicall3.Call3(target, true, Hex.hexToBytes("0x$dataHex"))

    fun balanceOfCall(token: String, account: String): Multicall3.Call3 =
        Multicall3.balanceOfCall(token, account)

    fun userAccountDataCall(pool: String, account: String): Multicall3.Call3 =
        call(pool, SELECTOR_GET_USER_ACCOUNT_DATA + Hex.addressWord(account))

    fun reservesListCall(pool: String): Multicall3.Call3 =
        call(pool, SELECTOR_GET_RESERVES_LIST)

    fun userConfigurationCall(pool: String, account: String): Multicall3.Call3 =
        call(pool, SELECTOR_GET_USER_CONFIGURATION + Hex.addressWord(account))

    fun reserveDataCall(pool: String, reserve: String): Multicall3.Call3 =
        call(pool, SELECTOR_GET_RESERVE_DATA + Hex.addressWord(reserve))

    fun stEthPerTokenCall(wstEth: String): Multicall3.Call3 =
        call(wstEth, SELECTOR_ST_ETH_PER_TOKEN)

    fun tokenOfOwnerByIndexCall(npm: String, account: String, index: Int): Multicall3.Call3 =
        call(
            npm,
            SELECTOR_TOKEN_OF_OWNER_BY_INDEX + Hex.addressWord(account) +
                Hex.uintWord(BigInteger.valueOf(index.toLong())),
        )

    fun npmPositionCall(npm: String, tokenId: BigInteger): Multicall3.Call3 =
        call(npm, SELECTOR_NPM_POSITIONS + Hex.uintWord(tokenId))

    fun getPoolCall(factory: String, token0: String, token1: String, fee: BigInteger): Multicall3.Call3 =
        call(
            factory,
            SELECTOR_GET_POOL + Hex.addressWord(token0) + Hex.addressWord(token1) +
                Hex.uintWord(fee),
        )

    fun slot0Call(pool: String): Multicall3.Call3 =
        call(pool, SELECTOR_SLOT0)

    /**
     * PR-4: standalone calldata for the RewardsController
     * claim — claimRewards(assets, amount, to, reward). The
     * head is the array offset (four head words = 128) then
     * amount / to / reward in signature order; the tail is
     * the length word + one address word per asset. The
     * amount is the exact figure the rewards read proved —
     * the claim never asks the controller for more than the
     * surface showed.
     */
    fun claimRewardsCalldata(
        assets: List<String>,
        amount: BigInteger,
        to: String,
        reward: String,
    ): String {
        val sb = StringBuilder()
        sb.append(SELECTOR_CLAIM_REWARDS)
        sb.append(Hex.uintWord(BigInteger.valueOf(128))) // offset to address[]
        sb.append(Hex.uintWord(amount))
        sb.append(Hex.addressWord(to))
        sb.append(Hex.addressWord(reward))
        sb.append(Hex.uintWord(BigInteger.valueOf(assets.size.toLong())))
        assets.forEach { sb.append(Hex.addressWord(it)) }
        return "0x$sb"
    }

    /**
     * BUGFIX B4b (WB-15): Aave withdraw-all — amount is
     * uint256 max, the Pool's own "everything" convention, and
     * the recipient is always the owner. A position with debt
     * may revert (collateral locked); prepare's simulation
     * gate surfaces that before signing, never a blind send.
     */
    fun aaveWithdrawAllCalldata(asset: String, to: String): String =
        "0x" + SELECTOR_AAVE_WITHDRAW + Hex.addressWord(asset) +
            Hex.uintWord(BigInteger.ONE.shiftLeft(256) - BigInteger.ONE) +
            Hex.addressWord(to)

    /** BUGFIX B4b (WB-15): wstETH unwrap of the exact held amount. */
    fun wstEthUnwrapCalldata(amountRaw: BigInteger): String =
        "0x" + SELECTOR_WSTETH_UNWRAP + Hex.uintWord(amountRaw)

    /**
     * BUGFIX B4b (WB-15): Uniswap v3 full exit as one NPM
     * multicall — decreaseLiquidity(all liquidity, min amounts
     * zero: an emergency exit accepts the pool's current
     * amounts, stated on the confirm row) then collect
     * everything owed to the owner. Deadline is the caller's
     * (prepare time + a short window).
     */
    fun uniExitCalldata(
        tokenId: BigInteger,
        liquidity: BigInteger,
        to: String,
        deadlineSeconds: Long,
    ): String {
        val decrease = SELECTOR_NPM_DECREASE +
            Hex.uintWord(tokenId) + Hex.uintWord(liquidity) +
            Hex.uintWord(BigInteger.ZERO) + Hex.uintWord(BigInteger.ZERO) +
            Hex.uintWord(BigInteger.valueOf(deadlineSeconds))
        val max128 = BigInteger.ONE.shiftLeft(128) - BigInteger.ONE
        val collect = SELECTOR_NPM_COLLECT +
            Hex.uintWord(tokenId) + Hex.addressWord(to) +
            Hex.uintWord(max128) + Hex.uintWord(max128)
        fun bytesTail(hex: String): String {
            val byteCount = hex.length / 2
            val padded = hex.padEnd(((byteCount + 31) / 32) * 64, '0')
            return Hex.uintWord(BigInteger.valueOf(byteCount.toLong())) + padded
        }
        val tail0 = bytesTail(decrease)
        val tail1 = bytesTail(collect)
        val headWords = 2
        val offset0 = 32 * (1 + headWords)
        val offset1 = offset0 + tail0.length / 2
        return "0x" + SELECTOR_NPM_MULTICALL +
            Hex.uintWord(BigInteger.valueOf(32)) +
            Hex.uintWord(BigInteger.valueOf(2)) +
            Hex.uintWord(BigInteger.valueOf(offset0.toLong())) +
            Hex.uintWord(BigInteger.valueOf(offset1.toLong())) +
            tail0 + tail1
    }

    /** Standalone calldata (not a Multicall3 call) for the rewards read. */
    fun allUserRewardsCalldata(assets: List<String>, account: String): String {
        val sb = StringBuilder()
        sb.append(SELECTOR_GET_ALL_USER_REWARDS)
        sb.append(Hex.uintWord(BigInteger.valueOf(64))) // offset to address[]
        sb.append(Hex.addressWord(account))
        sb.append(Hex.uintWord(BigInteger.valueOf(assets.size.toLong())))
        assets.forEach { sb.append(Hex.addressWord(it)) }
        return "0x$sb"
    }

    // ---- word readers ----

    /** Unsigned word at [index]; null when the data is too short. */
    fun word(data: ByteArray, index: Int): BigInteger? {
        val start = index * 32
        if (start < 0 || start + 32 > data.size) return null
        return BigInteger(1, data.copyOfRange(start, start + 32))
    }

    /** Signed word (two's complement over the full 32 bytes). */
    fun signedWord(data: ByteArray, index: Int): BigInteger? {
        val start = index * 32
        if (start < 0 || start + 32 > data.size) return null
        return BigInteger(data.copyOfRange(start, start + 32))
    }

    // DL-157: one implementation — the word-index form
    // delegates to the byte-offset form.
    fun addressWord(data: ByteArray, index: Int): String? =
        addressAtByteOffset(data, index * 32)

    /** A uint256 return; null on failure/short data (Multicall3's own rule). */
    fun uint256(result: Multicall3.Result): BigInteger? = Multicall3.decodeUint256(result)

    // ---- protocol decoders ----

    /** Pool.getUserAccountData — six static words, base currency 8dp (v3 Core). */
    data class UserAccountData(
        val totalCollateralBase: BigInteger,
        val totalDebtBase: BigInteger,
        val availableBorrowsBase: BigInteger,
        val liquidationThresholdBps: BigInteger,
        val ltvBps: BigInteger,
        val healthFactorRaw: BigInteger,
    )

    fun decodeUserAccountData(result: Multicall3.Result): UserAccountData? {
        if (!result.success) return null
        val d = result.returnData
        return UserAccountData(
            totalCollateralBase = word(d, 0) ?: return null,
            totalDebtBase = word(d, 1) ?: return null,
            availableBorrowsBase = word(d, 2) ?: return null,
            liquidationThresholdBps = word(d, 3) ?: return null,
            ltvBps = word(d, 4) ?: return null,
            healthFactorRaw = word(d, 5) ?: return null,
        )
    }

    /**
     * AUD-077: a word narrowed to an Int offset/length only
     * when it actually fits. toInt() on a hostile word wraps
     * (2^32 + 64 → 64) and the wrapped value then indexes
     * the payload as if it were honest; an out-of-range word
     * is a malformed payload — null, like every other shape
     * failure in this codec.
     */
    private fun checkedIndex(word: BigInteger?): Int? =
        if (word == null || word.signum() < 0 ||
            word > BigInteger.valueOf(Int.MAX_VALUE.toLong())
        ) {
            null
        } else {
            word.toInt()
        }

    /** DL-150: the signed sibling of [checkedIndex] (ticks). */
    private fun checkedSignedInt(word: BigInteger?): Int? =
        if (word == null ||
            word < BigInteger.valueOf(Int.MIN_VALUE.toLong()) ||
            word > BigInteger.valueOf(Int.MAX_VALUE.toLong())
        ) {
            null
        } else {
            word.toInt()
        }

    /** Pool.getReservesList — one dynamic address array. */
    fun decodeAddressArray(result: Multicall3.Result): List<String>? {
        if (!result.success) return null
        val d = result.returnData
        val offset = checkedIndex(word(d, 0)) ?: return null
        if (offset % 32 != 0) return null
        val length = checkedIndex(wordAtByteOffset(d, offset)) ?: return null
        if (length < 0 || length > 512) return null
        val out = mutableListOf<String>()
        for (i in 0 until length) {
            out.add(addressAtByteOffset(d, offset + 32 + i * 32) ?: return null)
        }
        return out
    }

    private fun wordAtByteOffset(data: ByteArray, byteOffset: Int): BigInteger? {
        if (byteOffset < 0 || byteOffset + 32 > data.size) return null
        return BigInteger(1, data.copyOfRange(byteOffset, byteOffset + 32))
    }

    private fun addressAtByteOffset(data: ByteArray, byteOffset: Int): String? {
        if (byteOffset < 0 || byteOffset + 32 > data.size) return null
        val bytes = data.copyOfRange(byteOffset + 12, byteOffset + 32)
        return "0x" + bytes.joinToString("") { "%02x".format(it) }
    }

    /**
     * Pool.getReserveData — the ReserveData struct, all static
     * words. Field order is the v3 struct order; the ones the
     * reader uses are named, the rest are skipped by position.
     * configuration carries the reserve decimals at bits 48–55
     * and the LTV at bits 0–15 (ReserveConfiguration packing).
     */
    data class ReserveData(
        val configuration: BigInteger,
        val liquidityRateRay: BigInteger,
        val variableBorrowRateRay: BigInteger,
        val reserveId: Int,
        val aToken: String,
        val stableDebtToken: String,
        val variableDebtToken: String,
    ) {
        val ltvBps: Int get() = (configuration and BigInteger("65535")).toInt()
        val decimals: Int get() = ((configuration shr 48) and BigInteger("255")).toInt()
    }

    fun decodeReserveData(result: Multicall3.Result): ReserveData? {
        if (!result.success) return null
        val d = result.returnData
        return ReserveData(
            configuration = word(d, 0) ?: return null,
            liquidityRateRay = word(d, 2) ?: return null,
            variableBorrowRateRay = word(d, 4) ?: return null,
            // DL-150: checked narrowing (AUD-077 discipline) —
            // a wrapped reserveId fed the collateral bitmap
            // shift and could fabricate a collateral flag.
            reserveId = checkedIndex(word(d, 7)) ?: return null,
            aToken = addressWord(d, 8) ?: return null,
            stableDebtToken = addressWord(d, 9) ?: return null,
            variableDebtToken = addressWord(d, 10) ?: return null,
        )
    }

    /** Pool.getUserConfiguration — one uint256 bitmap word. */
    fun decodeUserConfiguration(result: Multicall3.Result): BigInteger? =
        if (result.success) word(result.returnData, 0) else null

    /**
     * One reserve's collateral flag from the user configuration
     * bitmap: reserve id i uses bit 2i for borrowing and bit
     * 2i+1 for use-as-collateral (Aave v3 UserConfiguration).
     */
    fun usesAsCollateral(bitmap: BigInteger, reserveId: Int): Boolean =
        ((bitmap shr (reserveId * 2 + 1)) and BigInteger.ONE) == BigInteger.ONE

    fun isBorrowing(bitmap: BigInteger, reserveId: Int): Boolean =
        ((bitmap shr (reserveId * 2)) and BigInteger.ONE) == BigInteger.ONE

    /**
     * RewardsController.getAllUserRewards — two dynamic arrays
     * (reward token addresses, unclaimed amounts), positionally
     * paired. Null when the shape is not exactly that.
     */
    fun decodeAllUserRewards(resultHex: String): List<Pair<String, BigInteger>>? {
        val d = Hex.hexToBytes(resultHex)
        val offA = checkedIndex(word(d, 0)) ?: return null
        val offB = checkedIndex(word(d, 1)) ?: return null
        val lenA = checkedIndex(wordAtByteOffset(d, offA)) ?: return null
        val lenB = checkedIndex(wordAtByteOffset(d, offB)) ?: return null
        if (lenA < 0 || lenA > 64 || lenA != lenB) return null
        val out = mutableListOf<Pair<String, BigInteger>>()
        for (i in 0 until lenA) {
            val reward = addressAtByteOffset(d, offA + 32 + i * 32) ?: return null
            val amount = wordAtByteOffset(d, offB + 32 + i * 32) ?: return null
            out.add(reward to amount)
        }
        return out
    }

    /** NonfungiblePositionManager.positions — twelve static words. */
    data class NpmPosition(
        val token0: String,
        val token1: String,
        val fee: BigInteger,
        val tickLower: Int,
        val tickUpper: Int,
        val liquidity: BigInteger,
        val tokensOwed0: BigInteger,
        val tokensOwed1: BigInteger,
    )

    fun decodeNpmPosition(result: Multicall3.Result): NpmPosition? {
        if (!result.success) return null
        val d = result.returnData
        return NpmPosition(
            token0 = addressWord(d, 2) ?: return null,
            token1 = addressWord(d, 3) ?: return null,
            fee = word(d, 4) ?: return null,
            // DL-150: ticks are signed, so the checked
            // narrowing must accept the Int range, not just
            // non-negative values — out-of-range is malformed.
            tickLower = checkedSignedInt(signedWord(d, 5)) ?: return null,
            tickUpper = checkedSignedInt(signedWord(d, 6)) ?: return null,
            liquidity = word(d, 7) ?: return null,
            tokensOwed0 = word(d, 10) ?: return null,
            tokensOwed1 = word(d, 11) ?: return null,
        )
    }

    /** Pool.slot0 — sqrtPriceX96 (word 0) and the current tick (word 1, signed). */
    data class Slot0(val sqrtPriceX96: BigInteger, val tick: Int)

    fun decodeSlot0(result: Multicall3.Result): Slot0? {
        if (!result.success) return null
        val d = result.returnData
        return Slot0(
            sqrtPriceX96 = word(d, 0) ?: return null,
            tick = (signedWord(d, 1) ?: return null).toInt(),
        )
    }

    /** A bare address return (Factory.getPool); the zero address means no pool. */
    fun decodeAddressResult(result: Multicall3.Result): String? =
        if (result.success) addressWord(result.returnData, 0) else null
}
