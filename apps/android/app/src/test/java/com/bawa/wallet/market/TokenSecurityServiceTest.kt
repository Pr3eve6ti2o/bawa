package com.bawa.wallet.market

import com.bawa.wallet.ui.TokenSecurityPolicy
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * PR-2 (pipeline plan 2.6): the Security section's pure
 * parsers — Blockscout token info, the top-10 holder share,
 * and the owner() word. The honesty rules under test: an
 * absent field stays null (never zero), one unparseable
 * holder value voids the whole share (a partial sum is not
 * a top-10 share), a top-10 sum above the total supply
 * voids it too (the reads disagree), and only a full
 * 32-byte address word settles the owner read.
 */
class TokenSecurityServiceTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun element(text: String) = json.parseToJsonElement(text)

    @Test
    fun tokenInfoParsesHoldersAndSupply() {
        val info = TokenSecurityService.parseTokenInfo(
            element(
                """{"address":"0xabc","holders_count":"12483",""" +
                    """"total_supply":"1000000000000000000000000","decimals":"18"}""",
            ),
        )
        assertEquals(12_483L, info.holdersCount)
        assertEquals(BigInteger("1000000000000000000000000"), info.totalSupply)
    }

    @Test
    fun tokenInfoMissingFieldsStayNull() {
        val info = TokenSecurityService.parseTokenInfo(element("""{"address":"0xabc"}"""))
        assertNull(info.holdersCount)
        assertNull(info.totalSupply)
        // A zero supply is not a supply — the share divides by it.
        val zero = TokenSecurityService.parseTokenInfo(
            element("""{"holders_count":"0","total_supply":"0"}"""),
        )
        assertEquals(0L, zero.holdersCount)
        assertNull(zero.totalSupply)
    }

    private fun holdersJson(values: List<String>): String =
        values.joinToString(prefix = """{"items":[""", postfix = "]}") { """{"value":"$it"}""" }

    @Test
    fun topShareSumsTheTenLargest() {
        // Deliberately unordered: the parse sorts, so the
        // top-10 claim does not trust payload order.
        val values = listOf(
            "2500", "200000", "500", "100000", "30000", "150000",
            "5000", "1000", "50000", "10000", "40000", "20000",
        )
        val pct = TokenSecurityService.parseTop10Share(
            element(holdersJson(values)), BigInteger("1000000"),
        )
        // Top 10: 200000+150000+100000+50000+40000+30000+20000+10000+5000+2500.
        assertTrue(pct!!.compareTo(BigDecimal("60.75")) == 0)
    }

    @Test
    fun topShareFewerThanTenHoldersSumsAll() {
        val pct = TokenSecurityService.parseTop10Share(
            element(holdersJson(listOf("300000", "200000", "100000"))),
            BigInteger("1000000"),
        )
        assertTrue(pct!!.compareTo(BigDecimal("60")) == 0)
    }

    @Test
    fun topShareSumAboveSupplyIsNotAFact() {
        val pct = TokenSecurityService.parseTop10Share(
            element(holdersJson(listOf("600000", "500000"))),
            BigInteger("1000000"),
        )
        assertNull(pct)
    }

    @Test
    fun topShareUnparseableValueVoidsTheFigure() {
        val pct = TokenSecurityService.parseTop10Share(
            element(holdersJson(listOf("600000", "not-a-number"))),
            BigInteger("1000000"),
        )
        assertNull(pct)
    }

    @Test
    fun topShareEmptyOrMissingItemsIsNull() {
        assertNull(
            TokenSecurityService.parseTop10Share(
                element("""{"items":[]}"""), BigInteger("1000000"),
            ),
        )
        assertNull(
            TokenSecurityService.parseTop10Share(
                element("""{}"""), BigInteger("1000000"),
            ),
        )
    }

    @Test
    fun ownerZeroAddressIsRenounced() {
        assertEquals(
            TokenSecurityPolicy.OwnerRead.RENOUNCED,
            TokenSecurityService.parseOwnerResult("0x" + "0".repeat(64)),
        )
    }

    @Test
    fun ownerNonZeroAddressIsHeld() {
        assertEquals(
            TokenSecurityPolicy.OwnerRead.HELD,
            TokenSecurityService.parseOwnerResult(
                "0x" + "0".repeat(24) + "1".repeat(40),
            ),
        )
    }

    @Test
    fun ownerEmptyReturnIsUnreadable() {
        assertEquals(
            TokenSecurityPolicy.OwnerRead.UNREADABLE,
            TokenSecurityService.parseOwnerResult("0x"),
        )
    }

    @Test
    fun ownerGarbageWordIsUnreadable() {
        assertEquals(
            TokenSecurityPolicy.OwnerRead.UNREADABLE,
            TokenSecurityService.parseOwnerResult("0x" + "z".repeat(64)),
        )
        assertEquals(
            TokenSecurityPolicy.OwnerRead.UNREADABLE,
            TokenSecurityService.parseOwnerResult("0x1234"),
        )
    }

    @Test
    fun ownerAddressReadsTheHeldWordLowercased() {
        // SIMP: the address inside the word parseOwnerResult
        // judges HELD — mixed-case input lands lowercase.
        assertEquals(
            "0x1111111111111111111111111111111111111111",
            TokenSecurityService.parseOwnerAddress(
                "0x" + "0".repeat(24) + "1".repeat(40),
            ),
        )
        assertEquals(
            "0xabcdefabcdefabcdefabcdefabcdefabcdefabcd",
            TokenSecurityService.parseOwnerAddress(
                "0x" + "0".repeat(24) + "ABCDEF".repeat(6) + "ABCD",
            ),
        )
    }

    @Test
    fun ownerAddressRenouncedWordHasNone() {
        // The all-zero word is the renounced verdict itself —
        // no address row stands behind it.
        assertNull(
            TokenSecurityService.parseOwnerAddress("0x" + "0".repeat(64)),
        )
    }

    @Test
    fun ownerAddressUnreadableWordsHaveNone() {
        // Exactly parseOwnerResult's UNREADABLE inputs —
        // the two reads can never disagree.
        assertNull(TokenSecurityService.parseOwnerAddress("0x"))
        assertNull(TokenSecurityService.parseOwnerAddress("0x1234"))
        assertNull(
            TokenSecurityService.parseOwnerAddress("0x" + "z".repeat(64)),
        )
    }
}
