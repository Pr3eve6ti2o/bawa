package com.bawa.wallet.ui

import com.bawa.wallet.engine.XpubDerivation
import com.bawa.wallet.engine.XpubImport

/**
 * WB-5 integration: surfacing an xpub watch account's
 * derived receive addresses beyond index 0.
 *
 * Import stored only the xpub and its index-0 address
 * (WatchAccounts); every further address derives here, on
 * demand, from the public key alone — no private material
 * exists in this flow, and selecting an address only ever
 * shows it for receiving. Paging is bounded
 * ([MAX_SURFACED]) so a tap-loop cannot derive forever.
 */
object XpubAddressPolicy {

    const val PAGE_SIZE = 20
    const val MAX_SURFACED = 100

    data class Row(val index: Int, val address: String) {
        /** Short form for the title-only row. */
        val shortAddress: String =
            com.bawa.wallet.ui.AddressFormat.preview(address)
    }

    sealed interface Rows {
        data class Ok(val rows: List<Row>, val canShowMore: Boolean) : Rows
        data class Fail(val reason: String) : Rows
    }

    /**
     * The first [count] external-chain rows for [xpub]
     * (index 0 first), count clamped to [MAX_SURFACED].
     * A stored xpub that no longer parses fails plainly —
     * never a half-derived list.
     */
    fun rows(xpub: String, count: Int = PAGE_SIZE): Rows {
        val wanted = count.coerceIn(1, MAX_SURFACED)
        return when (val parsed = XpubImport.parse(xpub, deriveCount = 1)) {
            is XpubImport.Result.Fail -> Rows.Fail(parsed.reason)
            is XpubImport.Result.Ok -> {
                val addresses = runCatching {
                    XpubDerivation.evmAddresses(parsed.imported.xpub, wanted)
                }.getOrElse {
                    return Rows.Fail("Those addresses couldn't be derived.")
                }
                Rows.Ok(
                    rows = addresses.mapIndexed { index, address ->
                        Row(index, address)
                    },
                    canShowMore = wanted < MAX_SURFACED,
                )
            }
        }
    }

    /** Next page size after "Show more", clamped. */
    fun nextCount(current: Int): Int =
        (current + PAGE_SIZE).coerceAtMost(MAX_SURFACED)
}
