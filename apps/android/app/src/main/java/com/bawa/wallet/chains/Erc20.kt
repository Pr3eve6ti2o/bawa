package com.bawa.wallet.chains

import java.math.BigInteger

/** ERC-20 calldata builders and result decoders (single source, reused by B07/B09). */
object Erc20 {
    const val TRANSFER_SELECTOR = "a9059cbb"
    const val APPROVE_SELECTOR = "095ea7b3"
    const val ALLOWANCE_SELECTOR = "dd62ed3e"
    const val BALANCE_OF_SELECTOR = "70a08231"

    fun transferData(recipient: String, amount: BigInteger): ByteArray =
        Hex.hexToBytes("0x$TRANSFER_SELECTOR${Hex.addressWord(recipient)}${Hex.uintWord(amount)}")

    /** approve(spender, amount) — callers must pass the EXACT amount, never unlimited. */
    fun approveData(spender: String, amount: BigInteger): ByteArray =
        Hex.hexToBytes("0x$APPROVE_SELECTOR${Hex.addressWord(spender)}${Hex.uintWord(amount)}")

    fun allowanceData(owner: String, spender: String): String =
        "0x$ALLOWANCE_SELECTOR${Hex.addressWord(owner)}${Hex.addressWord(spender)}"

    fun balanceOfData(owner: String): String =
        "0x$BALANCE_OF_SELECTOR${Hex.addressWord(owner)}"

    fun decodeUint256(resultHex: String): BigInteger =
        // DL-093: delegates to the one shared decode; this
        // variant's contract (throw on short data) is preserved.
        Multicall3.decodeUint256(Hex.hexToBytes(resultHex))
            ?: throw IllegalArgumentException("uint256 result too short")
}
