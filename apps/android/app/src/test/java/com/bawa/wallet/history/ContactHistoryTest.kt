package com.bawa.wallet.history

import com.bawa.wallet.chains.Chain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * G28: the contact-history join over the U11 corpus. Pins:
 * exact counterparty match only (a lookalike is NOT the
 * contact — the G14/G18 distinction this join must never
 * blur), only LOADED sections contribute, ordering is the
 * feed's, fiat comes from ActivityFeed.fiatFor's guard, and
 * the direction totals count what the page claims they count.
 */
class ContactHistoryTest {

    private val contact = "0x1234567890abcdef1234567890abcdef12345678"
    private val other = "0x9999999999999999999999999999999999999999"

    private fun item(
        chainId: Long = 1L,
        hash: String,
        ts: Long,
        direction: Direction,
        counterparty: String?,
        valueRaw: String = "1000000000000000000",
        tokenTransfer: Boolean = false,
        tokenContract: String? = null,
        tokenSymbol: String? = null,
        tokenDecimals: Int? = null,
    ) = historyItemFixture(
        chainId = chainId,
        hash = hash,
        timestampMillis = ts,
        direction = direction,
        counterparty = counterparty,
        valueRaw = valueRaw,
        isTokenTransfer = tokenTransfer,
        tokenContract = tokenContract,
        tokenSymbol = tokenSymbol,
        tokenDecimals = tokenDecimals,
        pending = false,
    )

    private fun section(
        chain: Chain,
        status: ChainLoadStatus,
        items: List<HistoryItem>,
    ) = ChainFeedSection(chain, status, items)

    @Test
    fun joinsExactCounterpartyAcrossLoadedChainsNewestFirst() {
        val sections = listOf(
            section(
                Chain.ETHEREUM, ChainLoadStatus.LOADED,
                listOf(
                    item(hash = "0x1", ts = 100, direction = Direction.OUT, counterparty = contact),
                    item(hash = "0x2", ts = 300, direction = Direction.IN, counterparty = other),
                ),
            ),
            section(
                Chain.BASE, ChainLoadStatus.LOADED,
                listOf(
                    item(chainId = 8453, hash = "0x3", ts = 200, direction = Direction.IN, counterparty = contact.uppercase()),
                ),
            ),
        )
        val entries = ContactHistory.entriesFor(listOf(contact), sections, emptyMap())
        // Case-insensitive exact match on both chains; the
        // other-counterparty item is out; newest first.
        assertEquals(listOf("0x3", "0x1"), entries.map { it.item.hash })
    }

    @Test
    fun lookalikeCounterpartyDoesNotMatch() {
        // Same first/last shape as the contact, different middle:
        // a poisoning lookalike must never read as the contact.
        val lookalike = "0x1234567890abcdef1234567890abcdef12349999"
        val sections = listOf(
            section(
                Chain.ETHEREUM, ChainLoadStatus.LOADED,
                listOf(item(hash = "0x1", ts = 100, direction = Direction.IN, counterparty = lookalike)),
            ),
        )
        assertTrue(ContactHistory.entriesFor(listOf(contact), sections, emptyMap()).isEmpty())
    }

    @Test
    fun nonLoadedSectionsContributeNothing() {
        val sections = listOf(
            section(
                Chain.ETHEREUM, ChainLoadStatus.FAILED,
                listOf(item(hash = "0x1", ts = 100, direction = Direction.OUT, counterparty = contact)),
            ),
            section(
                Chain.BASE, ChainLoadStatus.LOADING,
                listOf(item(chainId = 8453, hash = "0x2", ts = 200, direction = Direction.OUT, counterparty = contact)),
            ),
            section(Chain.ARBITRUM, ChainLoadStatus.UNAVAILABLE, emptyList()),
        )
        assertTrue(ContactHistory.entriesFor(listOf(contact), sections, emptyMap()).isEmpty())
    }

    @Test
    fun fiatFollowsTheFeedGuard() {
        val usdc = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
        val sections = listOf(
            section(
                Chain.ETHEREUM, ChainLoadStatus.LOADED,
                listOf(
                    item(
                        hash = "0x1", ts = 100, direction = Direction.OUT, counterparty = contact,
                        valueRaw = "5000000", tokenTransfer = true,
                        tokenContract = usdc, tokenSymbol = "USDC", tokenDecimals = 6,
                    ),
                    item(hash = "0x2", ts = 200, direction = Direction.IN, counterparty = contact),
                ),
            ),
        )
        val prices = mapOf(
            PriceKey(1L, usdc) to BigDecimal.ONE,
            // No native price: the ETH row stays unpriced.
        )
        val entries = ContactHistory.entriesFor(listOf(contact), sections, prices)
        val byHash = entries.associateBy { it.item.hash }
        assertEquals(0, BigDecimal("5").compareTo(byHash["0x1"]!!.fiatUsd!!))
        assertNull(byHash["0x2"]!!.fiatUsd)
    }

    @Test
    fun totalsCountDirectionsAndLastInteraction() {
        val sections = listOf(
            section(
                Chain.ETHEREUM, ChainLoadStatus.LOADED,
                listOf(
                    item(hash = "0x1", ts = 100, direction = Direction.OUT, counterparty = contact),
                    item(hash = "0x2", ts = 400, direction = Direction.IN, counterparty = contact),
                    item(hash = "0x3", ts = 300, direction = Direction.OUT, counterparty = contact),
                    item(hash = "0x4", ts = 500, direction = Direction.SELF, counterparty = contact),
                ),
            ),
        )
        val totals = ContactHistory.totals(
            ContactHistory.entriesFor(listOf(contact), sections, emptyMap()),
        )
        assertEquals(2, totals.sentCount)
        assertEquals(1, totals.receivedCount)
        assertEquals(1, totals.selfCount)
        assertEquals(500L, totals.lastInteractionMillis)
    }

    @Test
    fun emptyCorpusTotalsAreZeroWithNoLastInteraction() {
        val totals = ContactHistory.totals(emptyList())
        assertEquals(0, totals.sentCount)
        assertEquals(0, totals.receivedCount)
        assertNull(totals.lastInteractionMillis)
    }

    @Test
    fun unknownTimestampsSortLastAndNeverPoseAsTheLastInteraction() {
        // AUD-050: the undated entry keeps its row, LAST — it is
        // not the oldest interaction, it is an undated one — and
        // the last-interaction figure is the newest KNOWN time.
        val undated = item(hash = "0x9", ts = 999, direction = Direction.IN, counterparty = contact)
            .copy(timestampMillis = null)
        val sections = listOf(
            section(
                Chain.ETHEREUM, ChainLoadStatus.LOADED,
                listOf(
                    item(hash = "0x1", ts = 100, direction = Direction.OUT, counterparty = contact),
                    undated,
                    item(hash = "0x2", ts = 300, direction = Direction.IN, counterparty = contact),
                ),
            ),
        )
        val entries = ContactHistory.entriesFor(listOf(contact), sections, emptyMap())
        assertEquals(listOf("0x2", "0x1", "0x9"), entries.map { it.item.hash })
        val totals = ContactHistory.totals(entries)
        assertEquals(300L, totals.lastInteractionMillis)
        assertEquals(2, totals.receivedCount)
        assertEquals(1, totals.sentCount)
    }

    @Test
    fun allUnknownTimestampsGiveNoLastInteraction() {
        val sections = listOf(
            section(
                Chain.ETHEREUM, ChainLoadStatus.LOADED,
                listOf(
                    item(hash = "0x1", ts = 100, direction = Direction.OUT, counterparty = contact)
                        .copy(timestampMillis = null),
                ),
            ),
        )
        val totals = ContactHistory.totals(
            ContactHistory.entriesFor(listOf(contact), sections, emptyMap()),
        )
        assertEquals(1, totals.sentCount)
        assertNull(totals.lastInteractionMillis)
    }

    @Test
    fun multipleContactAddressesAllMatch() {
        val second = "0xabcdefabcdefabcdefabcdefabcdefabcdefabcd"
        val sections = listOf(
            section(
                Chain.ETHEREUM, ChainLoadStatus.LOADED,
                listOf(
                    item(hash = "0x1", ts = 100, direction = Direction.OUT, counterparty = contact),
                    item(hash = "0x2", ts = 200, direction = Direction.IN, counterparty = second),
                ),
            ),
        )
        val entries = ContactHistory.entriesFor(listOf(contact, second), sections, emptyMap())
        assertEquals(2, entries.size)
    }
}
