package com.bawa.wallet.ui

import java.math.BigInteger

/**
 * RETEST fix (16 Dec 2026): a user-added custom token at zero
 * balance (the memecoin case: PEPE/SHIB/BRETT added before
 * buying any) was filtered out of the home asset list and
 * absent from global search, so the token the user had just
 * added could not be seen, opened, or removed. Zero-balance
 * registry tokens stay hidden (that filter is deliberate);
 * zero-balance CUSTOM tokens — ones the user explicitly
 * added — stay visible, like natives.
 */
object CustomTokenVisibility {
    fun keepRow(rawBalance: BigInteger, contract: String?, isCustom: Boolean): Boolean =
        rawBalance.signum() > 0 || contract == null || isCustom
}
