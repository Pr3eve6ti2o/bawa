package com.bawa.wallet.history

/**
 * DEEP-FIX (DL-219): the ONE shared [HistoryItem] fixture
 * builder for the unit-test tree. Six test files used to
 * re-implement this builder with near-identical signatures
 * (drift risk: a HistoryItem field added in main had to be
 * patched into six places). The per-file `item(...)` helpers
 * now delegate here, keeping their own parameter shapes and
 * defaults; the HistoryItem construction itself lives once.
 */
fun historyItemFixture(
    chainId: Long = 8453,
    hash: String = "0x" + "ab".repeat(32),
    timestampMillis: Long? = 1_700_000_000_000,
    direction: Direction = Direction.IN,
    counterparty: String? = "0x1234567890abcdef1234567890abcdef12345678",
    valueRaw: String = "1000000000000000000",
    feeWei: String? = null,
    status: String = "ok",
    method: String? = null,
    isTokenTransfer: Boolean = false,
    tokenContract: String? = null,
    tokenSymbol: String? = null,
    tokenDecimals: Int? = null,
    pending: Boolean = false,
): HistoryItem = HistoryItem(
    chainId = chainId,
    hash = hash,
    timestampMillis = timestampMillis,
    direction = direction,
    counterparty = counterparty,
    valueRaw = valueRaw,
    feeWei = feeWei,
    status = status,
    method = method,
    isTokenTransfer = isTokenTransfer,
    tokenContract = tokenContract,
    tokenSymbol = tokenSymbol,
    tokenDecimals = tokenDecimals,
    pending = pending,
)
