package com.bawa.wallet.send

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/**
 * W2C1 JVM pins: the bump arithmetic (per-field ceil floor vs
 * FAST-quote max), the state-permitting table, eligibility's
 * fail-closed branches, intent construction, sufficiency, and
 * the supersession layer (codec, chain walking, resolution,
 * pruning, Replaced rows, outcome composition). The finality
 * machine is not touched by any of this — these tests pin the
 * layer above it.
 */
class ReplacementPolicyTest {

    private fun bi(v: Long) = BigInteger.valueOf(v)

    private val from = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val to = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266"

    private fun record(
        nonce: Long = 7,
        type: String? = "0x2",
        blockNumber: BigInteger? = null,
        recordFrom: String = from,
        recordTo: String? = to,
        maxFee: Long = 100,
        maxPriority: Long = 10,
    ) = OriginalTxRecord(
        hash = "0xaaa",
        from = recordFrom,
        to = recordTo,
        value = bi(1_000),
        input = "0x",
        nonce = bi(nonce),
        gasLimit = bi(21_000),
        maxFeePerGas = bi(maxFee),
        maxPriorityFeePerGas = bi(maxPriority),
        type = type,
        blockNumber = blockNumber,
    )

    // ---------- original intent (AUD-015) ----------

    @Test
    fun originalIntentMirrorsTheRecord() {
        // AUD-015: the original's L1 fee is priced from an
        // intent that mirrors the on-chain record field for
        // field — same parties, value, calldata, nonce, gas
        // limit and fee caps.
        val rec = record(nonce = 9, maxFee = 120, maxPriority = 12)
        val intent = ReplacementPolicy.originalIntent(8453, rec)
        assertEquals(8453L, intent.chainId)
        assertEquals(rec.from, intent.from)
        assertEquals(rec.to, intent.to)
        assertEquals(rec.value, intent.value)
        assertEquals(rec.nonce, intent.nonce)
        assertEquals(rec.gasLimit, intent.gasLimit)
        assertEquals(rec.maxFeePerGas, intent.maxFeePerGas)
        assertEquals(rec.maxPriorityFeePerGas, intent.maxPriorityFeePerGas)
        assertEquals(0, intent.data.size)
    }

    // ---------- fee bump ----------

    @Test
    fun bumpFloorIsCeilTenPercentPerField() {
        assertEquals(bi(110), ReplacementPolicy.bumpFloor(bi(100)))
        assertEquals(bi(112), ReplacementPolicy.bumpFloor(bi(101))) // 111.1 rounds UP
        assertEquals(bi(2), ReplacementPolicy.bumpFloor(bi(1))) // 1.1 rounds UP
        assertEquals(bi(0), ReplacementPolicy.bumpFloor(bi(0)))
        assertEquals(bi(11), ReplacementPolicy.bumpFloor(bi(10)))
        assertEquals(bi(1099), ReplacementPolicy.bumpFloor(bi(999)))
    }

    @Test
    fun targetFeesTakeTheHigherOfFloorAndFastQuotePerField() {
        val original = record(maxFee = 100, maxPriority = 10)
        // FAST below the maxFee floor but above the priority floor:
        // each field decides independently.
        val fast = FeeQuote(
            maxPriorityFeePerGas = bi(30), maxFeePerGas = bi(90), baseFeePerGas = bi(50),
        )
        val (maxFee, maxPriority) = ReplacementPolicy.targetFees(original, fast)
        assertEquals(bi(110), maxFee)
        assertEquals(bi(30), maxPriority)
        // FAST above both floors: the quote wins outright.
        val fastHigh = FeeQuote(
            maxPriorityFeePerGas = bi(50), maxFeePerGas = bi(200), baseFeePerGas = bi(80),
        )
        val (maxFee2, maxPriority2) = ReplacementPolicy.targetFees(original, fastHigh)
        assertEquals(bi(200), maxFee2)
        assertEquals(bi(50), maxPriority2)
    }

    // ---------- state permission ----------

    @Test
    fun onlyPendingPermitsReplacement() {
        TxFinalityState.entries.forEach { state ->
            assertEquals(
                "state $state",
                state == TxFinalityState.PENDING,
                ReplacementPolicy.permits(state),
            )
        }
    }

    // ---------- record parsing ----------

    @Test
    fun parseRecordReadsTheReplacementFields() {
        val obj = Json.parseToJsonElement(
            """{
              "from": "$from", "to": "$to", "value": "0x3e8",
              "input": "0xa9059cbb", "nonce": "0x7", "gas": "0x5208",
              "maxFeePerGas": "0x64", "maxPriorityFeePerGas": "0xa",
              "type": "0x2", "blockNumber": null
            }""",
        ).jsonObject
        val parsed = ReplacementPolicy.parseRecord("0xaaa", obj)!!
        assertEquals(from, parsed.from)
        assertEquals(to, parsed.to)
        assertEquals(bi(1_000), parsed.value)
        assertEquals("0xa9059cbb", parsed.input)
        assertEquals(bi(7), parsed.nonce)
        assertEquals(bi(21_000), parsed.gasLimit)
        assertEquals(bi(100), parsed.maxFeePerGas)
        assertEquals(bi(10), parsed.maxPriorityFeePerGas)
        assertNull(parsed.blockNumber)
    }

    @Test
    fun parseRecordFailsClosedOnMissingOrNull() {
        assertNull(ReplacementPolicy.parseRecord("0xaaa", null))
        // No fee fields (a legacy record): nothing is built.
        val legacy = Json.parseToJsonElement(
            """{
              "from": "$from", "to": "$to", "value": "0x3e8",
              "input": "0x", "nonce": "0x7", "gas": "0x5208", "type": "0x0"
            }""",
        ).jsonObject
        assertNull(ReplacementPolicy.parseRecord("0xaaa", legacy))
    }

    // ---------- eligibility ----------

    @Test
    fun eligibilityBranches() {
        assertEquals(
            ReplacementEligibility.NOT_FOUND,
            ReplacementPolicy.eligibility(null, from, bi(7)),
        )
        assertEquals(
            ReplacementEligibility.NOT_ELIGIBLE,
            ReplacementPolicy.eligibility(record(recordFrom = to), from, bi(7)),
        )
        assertEquals(
            ReplacementEligibility.NOT_ELIGIBLE,
            ReplacementPolicy.eligibility(record(type = "0x0"), from, bi(7)),
        )
        assertEquals(
            ReplacementEligibility.NOT_ELIGIBLE,
            ReplacementPolicy.eligibility(record(recordTo = null), from, bi(7)),
        )
        assertEquals(
            ReplacementEligibility.NOT_ELIGIBLE,
            ReplacementPolicy.eligibility(record(blockNumber = bi(123)), from, bi(8)),
        )
        assertEquals(
            ReplacementEligibility.NONCE_CONSUMED,
            ReplacementPolicy.eligibility(record(), from, bi(8)),
        )
        // Mined count AT the nonce: the number is still free.
        assertEquals(
            ReplacementEligibility.ELIGIBLE,
            ReplacementPolicy.eligibility(record(), from, bi(7)),
        )
        assertEquals(
            ReplacementEligibility.ELIGIBLE,
            ReplacementPolicy.eligibility(record(), from, bi(3)),
        )
    }

    // ---------- intent construction ----------

    @Test
    fun speedUpCopiesThePaymentVerbatim() {
        val original = record().copy(
            value = bi(5_000), input = "0xa9059cbb1234", gasLimit = bi(65_000),
        )
        val intent = ReplacementPolicy.buildIntent(1L, original, ReplacementKind.SPEED_UP, bi(200), bi(20))
        assertEquals(to, intent.to)
        assertEquals(bi(5_000), intent.value)
        assertEquals("0xa9059cbb1234", com.bawa.wallet.chains.Hex.bytesToHex(intent.data))
        assertEquals(bi(7), intent.nonce)
        assertEquals(bi(65_000), intent.gasLimit)
        assertEquals(bi(200), intent.maxFeePerGas)
        assertEquals(bi(20), intent.maxPriorityFeePerGas)
    }

    @Test
    fun cancelIsAZeroValueSelfTransferAtTheSameNonce() {
        val intent = ReplacementPolicy.buildIntent(1L, record(), ReplacementKind.CANCEL, bi(200), bi(20))
        assertEquals(from, intent.to)
        assertEquals(BigInteger.ZERO, intent.value)
        assertEquals(0, intent.data.size)
        assertEquals(bi(21_000), intent.gasLimit)
        assertEquals(bi(7), intent.nonce)
    }

    // ---------- sufficiency ----------

    @Test
    fun sufficiencyMirrorsPrepareArithmetic() {
        val speedIntent = ReplacementPolicy.buildIntent(1L, record(), ReplacementKind.SPEED_UP, bi(2), bi(1))
        // value 1000 + 21000*2 = 43000 exactly: covered.
        assertNull(ReplacementPolicy.sufficiencyError(ReplacementKind.SPEED_UP, bi(43_000), speedIntent, bi(0)))
        val err = ReplacementPolicy.sufficiencyError(ReplacementKind.SPEED_UP, bi(42_999), speedIntent, bi(0))
        assertTrue(err!!.startsWith("Insufficient balance: need value 1000 + up to 42000 wei fees"))
        // With an L1 fee the total grows and the wording names it.
        val errL1 = ReplacementPolicy.sufficiencyError(ReplacementKind.SPEED_UP, bi(43_000), speedIntent, bi(500))
        assertTrue(errL1!!.contains("+ 500 wei L1 fee"))
        val cancelIntent = ReplacementPolicy.buildIntent(1L, record(), ReplacementKind.CANCEL, bi(2), bi(1))
        assertNull(ReplacementPolicy.sufficiencyError(ReplacementKind.CANCEL, bi(42_000), cancelIntent, bi(0)))
        assertTrue(
            ReplacementPolicy.sufficiencyError(ReplacementKind.CANCEL, bi(41_999), cancelIntent, bi(0))!!
                .startsWith("Insufficient balance: need up to 42000 wei fees"),
        )
    }

    // ---------- supersession links ----------

    private val linkAB = SupersedeLink("0xaaa", "0xbbb", 1_000L, ReplacementKind.SPEED_UP)
    private val linkBC = SupersedeLink("0xbbb", "0xccc", 2_000L, ReplacementKind.CANCEL)
    private val chain = listOf(linkAB, linkBC)

    @Test
    fun linkCodecRoundTripsAndDropsMalformed() {
        assertEquals("0xaaa|0xbbb|1000|SPEED_UP", SupersedeLinks.encode(linkAB))
        val parsed = SupersedeLinks.parse(
            listOf(
                "0xaaa|0xbbb|1000|SPEED_UP",
                "garbage",
                "0x1|0x2|notanumber|CANCEL",
                "0x1|0x2|5|NOPE",
                "0xccc|0xddd|3000|CANCEL",
            ),
        )
        assertEquals(2, parsed.size)
        assertEquals(linkAB, parsed[0])
        assertEquals(ReplacementKind.CANCEL, parsed[1].kind)
    }

    @Test
    fun chainWalkingFindsRootLiveAndKinds() {
        assertEquals("0xaaa", SupersedeLinks.rootOf(chain, "0xccc"))
        assertEquals("0xaaa", SupersedeLinks.rootOf(chain, "0xaaa"))
        assertEquals(listOf("0xaaa", "0xbbb", "0xccc"), SupersedeLinks.chainHashes(chain, "0xaaa"))
        assertEquals("0xccc", SupersedeLinks.liveAttempt(chain, "0xaaa"))
        assertEquals(ReplacementKind.SPEED_UP, SupersedeLinks.kindOf(chain, "0xbbb"))
        assertEquals(ReplacementKind.CANCEL, SupersedeLinks.kindOf(chain, "0xccc"))
        assertNull(SupersedeLinks.kindOf(chain, "0xaaa"))
        assertEquals(listOf("0xaaa"), SupersedeLinks.roots(chain))
    }

    @Test
    fun resolutionAndPrunePlanCoverTheWholeChain() {
        assertTrue(SupersedeLinks.resolutions(chain, emptySet()).isEmpty())
        assertEquals(
            mapOf("0xaaa" to "0xccc"),
            SupersedeLinks.resolutions(chain, setOf("0xccc")),
        )
        // Every hash of a resolved chain leaves the pending sets.
        assertEquals(
            setOf("0xaaa", "0xbbb", "0xccc"),
            SupersedeLinks.prunePlan(chain, setOf("0xbbb")),
        )
        assertTrue(SupersedeLinks.prunePlan(chain, emptySet()).isEmpty())
    }

    @Test
    fun replacedRowsOpenRaceAndResolved() {
        // Race open: the live attempt (0xccc) has its own pending
        // row; both superseded attempts are losers with no winner.
        val open = SupersedeLinks.replacedRows(chain, emptySet())
        assertEquals(listOf("0xaaa", "0xbbb"), open.map { it.loserHash })
        assertTrue(open.all { it.winnerHash == null })
        // Resolved: every non-winner is a loser naming the winner.
        val resolved = SupersedeLinks.replacedRows(chain, setOf("0xccc"))
        assertEquals(listOf("0xaaa", "0xbbb"), resolved.map { it.loserHash })
        assertTrue(resolved.all { it.winnerHash == "0xccc" })
    }

    @Test
    fun composeOutcomes() {
        val pending = TxFinalityState.PENDING
        val confirmed = TxFinalityState.CONFIRMED
        // Nothing settled: keep tracking the tracked hash.
        assertEquals(
            ReplacementPolicy.IntentPresentation.TRACK_OWN,
            ReplacementPolicy.compose("0xaaa", chain, mapOf("0xaaa" to pending)).first,
        )
        // The cancel link won while watching the original.
        val (presC, winnerC) = ReplacementPolicy.compose(
            "0xaaa", chain, mapOf("0xccc" to confirmed),
        )
        assertEquals(ReplacementPolicy.IntentPresentation.CANCELLED, presC)
        assertEquals("0xccc", winnerC)
        // The speed-up won while watching the original: a plain
        // confirmation of the payment.
        val (presS, winnerS) = ReplacementPolicy.compose(
            "0xaaa", chain, mapOf("0xbbb" to confirmed),
        )
        assertEquals(ReplacementPolicy.IntentPresentation.CONFIRMED, presS)
        assertEquals("0xbbb", winnerS)
        // The original won while watching the replacement: §5.3's
        // sentence, not a plain confirmation.
        val (presO, winnerO) = ReplacementPolicy.compose(
            "0xbbb", chain, mapOf("0xaaa" to confirmed),
        )
        assertEquals(ReplacementPolicy.IntentPresentation.ORIGINAL_FIRST, presO)
        assertEquals("0xaaa", winnerO)
    }

    @Test
    fun speedUpOfACreationRecordIsRefusedDescriptively() {
        // DL-183: buildIntent used original.to!! — a creation
        // record (to == null) crashed with an NPE. It now
        // refuses with a typed, descriptive error; a CANCEL of
        // the same record still works (it sends to self).
        val creation = record(recordTo = null)
        val error = org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            ReplacementPolicy.buildIntent(1L, creation, ReplacementKind.SPEED_UP, bi(200), bi(20))
        }
        assertTrue(error.message!!.contains("recipient"))
        val cancel = ReplacementPolicy.buildIntent(1L, creation, ReplacementKind.CANCEL, bi(200), bi(20))
        assertEquals(creation.from, cancel.to)
    }

    @Test
    fun rootOfTerminatesOnACorruptLinkCycle() {
        // AUD-065: A replaced B and B replaced A (corrupt
        // prefs) walked rootOf forever; it now stops at the
        // first repeat, like chainHashes already did.
        val links = listOf(
            SupersedeLink("0xaaa", "0xbbb", 1L, ReplacementKind.SPEED_UP),
            SupersedeLink("0xbbb", "0xaaa", 2L, ReplacementKind.SPEED_UP),
        )
        val root = SupersedeLinks.rootOf(links, "0xaaa")
        assertTrue(root == "0xaaa" || root == "0xbbb")
    }
}
