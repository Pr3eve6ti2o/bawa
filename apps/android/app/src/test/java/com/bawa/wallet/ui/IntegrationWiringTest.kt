package com.bawa.wallet.ui

import com.bawa.wallet.accounting.Family
import com.bawa.wallet.nonevm.CosmosStakingPolicy
import com.bawa.wallet.nonevm.CosmosValidatorReward
import java.io.File
import java.math.BigDecimal
import java.math.BigInteger
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Integration batch wiring logic: the pure helpers behind
 * Cosmos staking actions, TON confirmation persistence and
 * the Sui SIP-58 caller figures. The gated flows themselves
 * (requireSignable / requireStepUp / broadcast) are the
 * ViewModel's existing funnels, exercised on device.
 */
class IntegrationWiringTest {

    // ---------- Cosmos claim selection ----------

    @Test
    fun claimSelectionLargestFirstCappedWithRemainder() {
        val rewards = (1..12).map {
            CosmosValidatorReward("val$it", BigDecimal(it))
        }
        val (selected, remainder) = cosmosClaimSelection(rewards)
        assertEquals(CosmosStakingPolicy.MAX_CLAIM_VALIDATORS, selected.size)
        assertEquals(2, remainder)
        // Largest first: 12 down to 3.
        assertEquals(BigDecimal(12), selected.first().rawAmount)
        assertEquals(BigDecimal(3), selected.last().rawAmount)
    }

    @Test
    fun claimSelectionDropsZeroAndNegative() {
        val (selected, remainder) = cosmosClaimSelection(
            listOf(
                CosmosValidatorReward("a", BigDecimal.ZERO),
                CosmosValidatorReward("b", BigDecimal("-1")),
                CosmosValidatorReward("c", BigDecimal("5")),
            ),
        )
        assertEquals(listOf("c"), selected.map { it.validatorAddress })
        assertEquals(0, remainder)
    }

    @Test
    fun claimSelectionEmpty() {
        val (selected, remainder) = cosmosClaimSelection(emptyList())
        assertTrue(selected.isEmpty())
        assertEquals(0, remainder)
    }

    // ---------- Cosmos journal family ----------

    @Test
    fun cosmosFamilyMapping() {
        assertEquals(Family.ATOM, cosmosFamilyForKind("ATOM"))
        assertEquals(Family.OSMO, cosmosFamilyForKind("OSMO"))
        assertEquals(Family.TIA, cosmosFamilyForKind("TIA"))
        assertEquals(Family.INJ, cosmosFamilyForKind("INJ"))
        assertEquals(Family.SEI_COSMOS, cosmosFamilyForKind("SEI"))
        assertNull(cosmosFamilyForKind("TON"))
        assertNull(cosmosFamilyForKind(""))
    }

    @Test
    fun stakeVerbsArePlain() {
        // SA-01 batch5: cosmosStakeVerb is @Composable over
        // EN/ES resources; pin the resource refs + the plain
        // EN verbs verbatim (ES parity is I18nSliceTest's).
        fun read(rel: String): String {
            val a = File("src/main/$rel")
            val b = File("app/src/main/$rel")
            return (if (a.exists()) a else b).readText()
        }
        val positions = read(
            "java/com/bawa/wallet/ui/screens/Positions.kt",
        )
        val en = read("res/values/strings.xml")
        for ((ref, copy) in listOf(
            "R.string.positions_stake" to ">Stake<",
            "R.string.positions_unstake" to ">Unstake<",
            "R.string.positions_move_stake" to ">Move stake<",
            "R.string.positions_claim_rewards" to ">Claim rewards<",
            "R.string.positions_swipe_stake" to ">Swipe to stake<",
            "R.string.positions_swipe_claim_rewards" to
                ">Swipe to claim rewards<",
        )) {
            assertTrue(ref, positions.contains(ref))
            assertTrue(copy, en.contains(copy))
        }
    }

    // ---------- TON confirmation persistence ----------

    @Test
    fun tonConfirmationCodecRoundTrips() {
        val encoded = TonConfirmationStore.encode("UQabc", 7L)
        assertEquals("UQabc" to 7L, TonConfirmationStore.decode(encoded))
        assertEquals("UQabc" to 0L, TonConfirmationStore.decode("UQabc|0"))
    }

    @Test
    fun tonConfirmationCodecRejectsMalformed() {
        assertNull(TonConfirmationStore.decode(null))
        assertNull(TonConfirmationStore.decode(""))
        assertNull(TonConfirmationStore.decode("UQabc"))
        assertNull(TonConfirmationStore.decode("|7"))
        assertNull(TonConfirmationStore.decode("UQabc|-1"))
        assertNull(TonConfirmationStore.decode("UQabc|x"))
        assertNull(TonConfirmationStore.decode("a|1|2"))
    }

    @Test
    fun tonConfirmationIndexCapsAndEvictsOldest() {
        val existing = (1..TonConfirmationStore.MAX_ENTRIES).map { "h$it" }
        val (kept, evicted) =
            TonConfirmationStore.updatedIndex(existing, "new")
        assertEquals(TonConfirmationStore.MAX_ENTRIES, kept.size)
        assertEquals("new", kept.last())
        assertEquals(listOf("h1"), evicted)
        // Re-adding an existing hash moves it newest, evicts none.
        val (kept2, evicted2) =
            TonConfirmationStore.updatedIndex(existing, "h1")
        assertEquals(existing.size, kept2.size)
        assertEquals("h1", kept2.last())
        assertTrue(evicted2.isEmpty())
    }

    // ---------- Sui coin-object total ----------

    @Test
    fun suiCoinObjectTotalSumsBalances() {
        val result = Json.parseToJsonElement(
            """{"data":[{"balance":"100"},{"balance":"250"}],"nextCursor":null}""",
        )
        assertEquals(BigInteger.valueOf(350L), suiCoinObjectTotalMist(result))
    }

    @Test
    fun suiCoinObjectTotalEmptyIsZero() {
        val result = Json.parseToJsonElement("""{"data":[]}""")
        assertEquals(BigInteger.ZERO, suiCoinObjectTotalMist(result))
    }

    @Test
    fun suiCoinObjectTotalMissingFigureIsUnknown() {
        assertNull(suiCoinObjectTotalMist(Json.parseToJsonElement("""{}""")))
        assertNull(
            suiCoinObjectTotalMist(
                Json.parseToJsonElement("""{"data":[{"coinObjectId":"0x1"}]}"""),
            ),
        )
        assertNull(
            suiCoinObjectTotalMist(
                Json.parseToJsonElement("""{"data":[{"balance":"-5"}]}"""),
            ),
        )
        assertNull(
            suiCoinObjectTotalMist(
                Json.parseToJsonElement("""{"data":[{"balance":"x"}]}"""),
            ),
        )
    }
}
