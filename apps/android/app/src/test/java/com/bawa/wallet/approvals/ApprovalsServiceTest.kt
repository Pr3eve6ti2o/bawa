package com.bawa.wallet.approvals

import com.bawa.wallet.tokens.TokenInfo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/** B23: approvals parsing, calldata and entry building (pure parts). */
class ApprovalsServiceTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val owner = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val diamond = "0x1231DEB6f5749EF6cE6943a275A1D3E7486F4EaE"

    private fun topicAddress(address: String): String =
        "0x000000000000000000000000" + address.removePrefix("0x").lowercase()

    @Test
    fun parsesDistinctSpenders() {
        val logs = json.parseToJsonElement(
            """
            [
              {"topics":["${ApprovalsService.APPROVAL_TOPIC}","${topicAddress(owner)}","${topicAddress(diamond)}"],"data":"0x"},
              {"topics":["${ApprovalsService.APPROVAL_TOPIC}","${topicAddress(owner)}","${topicAddress(diamond)}"],"data":"0x"},
              {"topics":["${ApprovalsService.APPROVAL_TOPIC}","${topicAddress(owner)}","${topicAddress("0x3fC91A3afd70395Cd496C647d5a6CC9D4B2b7FAD")}"],"data":"0x"},
              {"topics":["${ApprovalsService.APPROVAL_TOPIC}"],"data":"0x"}
            ]
            """.trimIndent(),
        ).jsonArray
        val spenders = ApprovalsService.parseSpenders(logs)
        assertEquals(2, spenders.size)
        assertTrue(spenders.contains(diamond))
        assertTrue(spenders.contains("0x3fC91A3afd70395Cd496C647d5a6CC9D4B2b7FAD"))
    }

    @Test
    fun calldataShapes() {
        assertEquals(
            "0xdd62ed3e000000000000000000000000f278cf59f82edcf871d630f28ecc8056f25c1cdb" +
                "0000000000000000000000001231deb6f5749ef6ce6943a275a1d3e7486f4eae",
            ApprovalsService.allowanceCalldata(owner, diamond),
        )
        assertEquals(
            "0x095ea7b30000000000000000000000001231deb6f5749ef6ce6943a275a1d3e7486f4eae" +
                "0000000000000000000000000000000000000000000000000000000000000000",
            ApprovalsService.revokeCalldata(diamond),
        )
    }

    @Test
    fun buildsLabelledUnlimitedEntry() {
        val usdc = TokenInfo(8453, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", "USDC", "USD Coin", 6)
        val entry = ApprovalsService.buildEntry(usdc, diamond, ApprovalsService.UINT256_MAX)
        assertTrue(entry.unlimited)
        assertEquals("LI.FI Diamond", entry.spenderLabel)
        val limited = ApprovalsService.buildEntry(usdc, diamond, BigInteger("5000000"))
        assertTrue(!limited.unlimited)
    }

    @Test
    fun malformedLogElementsAreSkippedAndMarkedNotFatal() {
        // JOB5-WAVE1A (F-04): one malformed element used to
        // throw out of parseSpenders and crash the whole scan.
        // Now the well-formed element still parses, the bad
        // ones are skipped AND counted, so the caller can mark
        // the token's scan failed (AUD-009) instead of
        // certifying a possibly partial spender set.
        val logs = json.parseToJsonElement(
            """
            [
              "not-an-object",
              {"topics":["${ApprovalsService.APPROVAL_TOPIC}","${topicAddress(owner)}","0x000000000000000000000000zzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzz"],"data":"0x"},
              {"topics":["${ApprovalsService.APPROVAL_TOPIC}","${topicAddress(owner)}","${topicAddress(diamond)}"],"data":"0x"}
            ]
            """.trimIndent(),
        ).jsonArray
        val result = ApprovalsService.parseSpendersWithReport(logs)
        assertEquals(setOf(diamond), result.spenders)
        assertEquals(2, result.skippedMalformed)
    }

    @Test
    fun parseSpendersSurvivesMalformedLogs() {
        // JOB5-WAVE1A (F-04): the Set-returning entry point
        // keeps its contract over the same malformed input —
        // no throw, the valid spender is returned.
        val logs = json.parseToJsonElement(
            """
            [
              42,
              {"topics":["${ApprovalsService.APPROVAL_TOPIC}","${topicAddress(owner)}","${topicAddress(diamond)}"],"data":"0x"}
            ]
            """.trimIndent(),
        ).jsonArray
        assertEquals(setOf(diamond), ApprovalsService.parseSpenders(logs))
    }

    @Test
    fun nearUnlimitedAllowancesAreUnlimitedClass() {
        // JOB5-WAVE1A (F-03): the exact 2^256-1 sentinel was
        // the only unlimited test — 2^160-1 (the Permit2-family
        // max) and 2^255 rendered as ordinary amounts. At and
        // above the 2^160-1 floor the class is UNLIMITED; one
        // below it is not.
        val usdc = TokenInfo(8453, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", "USDC", "USD Coin", 6)
        val permit2Max = BigInteger.ONE.shiftLeft(160) - BigInteger.ONE
        assertTrue(ApprovalsService.buildEntry(usdc, diamond, permit2Max).unlimited)
        assertTrue(
            ApprovalsService.buildEntry(usdc, diamond, BigInteger.ONE.shiftLeft(255)).unlimited
        )
        assertFalse(
            ApprovalsService.buildEntry(usdc, diamond, permit2Max - BigInteger.ONE).unlimited
        )
    }

    @Test
    fun allowanceReachingTotalSupplyIsUnlimitedClass() {
        // JOB5-WAVE1A (F-03): the supply-relative tier — where
        // the supply is known, an allowance that reaches it can
        // move every token that exists, so it is uncapped in
        // effect even far below the 2^160-1 floor; one unit
        // below the supply is an ordinary (large) allowance.
        val usdc = TokenInfo(8453, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", "USDC", "USD Coin", 6)
        val supply = BigInteger("1000000000000")
        assertTrue(
            ApprovalsService.buildEntry(usdc, diamond, supply, totalSupply = supply).unlimited
        )
        assertFalse(
            ApprovalsService.buildEntry(
                usdc, diamond, supply - BigInteger.ONE, totalSupply = supply,
            ).unlimited
        )
        // No supply known: the same amount is judged on the
        // absolute tiers alone and is not unlimited.
        assertFalse(ApprovalsService.buildEntry(usdc, diamond, supply).unlimited)
    }

    @Test
    fun windowTruncatedScanIsNotComplete() {
        // JOB5-WAVE1A (F-02): with no failed tokens the old
        // `complete` was true even when the discovery window
        // never saw the chain's older history. A truncated
        // scan now carries the fact and reports incomplete.
        val usdc = TokenInfo(8453, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", "USDC", "USD Coin", 6)
        val truncated = ApprovalsService.shapeManagerScan(
            listOf(usdc to TokenApprovalScan.Ok(0, emptyList())),
            windowTruncated = true,
        )
        assertTrue(truncated.windowTruncated)
        assertTrue(truncated.failedTokens.isEmpty())
        assertFalse(truncated.complete)

        val untruncated = ApprovalsService.shapeManagerScan(
            listOf(usdc to TokenApprovalScan.Ok(0, emptyList())),
            windowTruncated = false,
        )
        assertFalse(untruncated.windowTruncated)
        assertTrue(untruncated.complete)
    }

    @Test
    fun windowTruncationStartsOneBlockPastTheWindow() {
        // JOB5-WAVE1A (F-02): at exactly the window height the
        // scan still starts at block 0 — nothing is unseen.
        assertFalse(ApprovalsService.isWindowTruncated(0L))
        assertFalse(ApprovalsService.isWindowTruncated(ApprovalsService.SCAN_WINDOW_BLOCKS))
        assertTrue(ApprovalsService.isWindowTruncated(ApprovalsService.SCAN_WINDOW_BLOCKS + 1))
    }

    @Test
    fun malformedAddressesFailFastInsteadOfMalformedCalldata() {
        // JOB5-WAVE1A (F-06): paddedAddress used to accept any
        // string and silently build malformed calldata. Through
        // the guarded Hex.addressWord path (AUD-041), short,
        // long and non-hex addresses fail at construction.
        assertThrows(IllegalArgumentException::class.java) {
            ApprovalsService.allowanceCalldata(owner, "0x123")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ApprovalsService.allowanceCalldata("0x" + "a".repeat(42), diamond)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ApprovalsService.revokeCalldata("0x" + "z".repeat(40))
        }
    }

    @Test
    fun shapesTokenScanOutcomes() {
        // G12: the footer's scan shaping — a failed read never
        // counts as active; all-reads-failed with spenders
        // observed is Failed (nothing was verified); no
        // spenders observed is an honest empty Ok.
        val usdc = TokenInfo(8453, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", "USDC", "USD Coin", 6)
        val other = "0x3fC91A3afd70395Cd496C647d5a6CC9D4B2b7FAD"

        val mixed = ApprovalsService.shapeTokenScan(
            usdc,
            linkedSetOf(diamond, other),
            mapOf(diamond to ApprovalsService.UINT256_MAX, other to null),
        )
        assertTrue(mixed is TokenApprovalScan.Ok)
        mixed as TokenApprovalScan.Ok
        assertEquals(2, mixed.observedSpenders)
        assertEquals(1, mixed.active.size)
        assertTrue(mixed.active[0].unlimited)

        val allFailed = ApprovalsService.shapeTokenScan(
            usdc, linkedSetOf(diamond), mapOf(diamond to null),
        )
        assertEquals(TokenApprovalScan.Failed, allFailed)

        val noneObserved = ApprovalsService.shapeTokenScan(usdc, emptySet(), emptyMap())
        assertEquals(TokenApprovalScan.Ok(0, emptyList()), noneObserved)

        val zeroAllowance = ApprovalsService.shapeTokenScan(
            usdc, linkedSetOf(diamond), mapOf(diamond to BigInteger.ZERO),
        )
        assertEquals(TokenApprovalScan.Ok(1, emptyList()), zeroAllowance)
    }

    @Test
    fun managerScanAggregatesAndNamesFailures() {
        // AUD-009: the manager scan's aggregation — a token
        // whose log query failed (null) or whose reads all
        // failed (Failed) is named in failedTokens and the
        // scan reports itself incomplete; verified entries
        // from healthy tokens still aggregate, unlimited first.
        val usdc = TokenInfo(8453, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", "USDC", "USD Coin", 6)
        val dai = TokenInfo(8453, "0x50c5725949A6F0c72E6C4a641F24049A917DB0Cb", "DAI", "Dai Stablecoin", 18)
        val weth = TokenInfo(8453, "0x4200000000000000000000000000000000000006", "WETH", "Wrapped Ether", 18)

        val scan = ApprovalsService.shapeManagerScan(
            listOf(
                usdc to TokenApprovalScan.Ok(
                    observedSpenders = 1,
                    active = listOf(
                        ApprovalsService.buildEntry(usdc, diamond, ApprovalsService.UINT256_MAX),
                    ),
                ),
                dai to null,
                weth to TokenApprovalScan.Failed,
            ),
        )
        assertEquals(listOf("DAI", "WETH"), scan.failedTokens)
        assertTrue(!scan.complete)
        assertEquals(1, scan.entries.size)
        assertTrue(scan.entries[0].unlimited)

        val clean = ApprovalsService.shapeManagerScan(
            listOf(usdc to TokenApprovalScan.Ok(0, emptyList())),
        )
        assertTrue(clean.complete)
        assertTrue(clean.entries.isEmpty())
        assertTrue(clean.failedTokens.isEmpty())
    }

    // DEEP-FIX (DL-075): duplicate scan inputs are scanned
    // once — with the endpoint down, the failure path names
    // each duplicated token ONCE in failedTokens (pre-fix it
    // named it twice).
    @Test
    fun scanDeduplicatesDuplicateTokenInputs() {
        val fake = com.bawa.wallet.chains.FakeRpc()
        fake.handler = { throw com.bawa.wallet.chains.RpcException("endpoint down") }
        val service = ApprovalsService(rpcFor = { fake.client(it) })
        val usdc = TokenInfo(8453, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", "USDC", "USD Coin", 6)
        val usdcAgain = TokenInfo(8453, "0x833589fcd6edb6e08f4c7c32d4f71b54bda02913", "USDC", "USD Coin", 6)
        val weth = TokenInfo(8453, "0x4200000000000000000000000000000000000006", "WETH", "Wrapped Ether", 18)
        val scan = kotlinx.coroutines.runBlocking {
            service.scan(com.bawa.wallet.chains.Chain.BASE, owner, listOf(usdc, usdcAgain, weth))
        }
        assertEquals(listOf("USDC", "WETH"), scan.failedTokens)
        assertTrue(scan.entries.isEmpty())
    }

    // ---- BUGFIX B1 (CORE-275 + WB-18) ----

    @Test
    fun eventTopicsAreTheTrueKeccakTopics() {
        // The shipped Approval topic was 62 hex chars — a
        // truncated topic no log can match. Pin both topics
        // at full 32-byte width and exact value.
        assertEquals(
            "0x8c5be1e5ebec7d5bd14f71427d1e84f3dd0314c0f7b2291e5b200ac8c7c3b925",
            ApprovalsService.APPROVAL_TOPIC,
        )
        assertEquals(
            "0x17307eab39ab6107e8899845ad3d59bd9653f200f220920489ca2b5937696c31",
            ApprovalsService.APPROVAL_FOR_ALL_TOPIC,
        )
        assertEquals(66, ApprovalsService.APPROVAL_TOPIC.length)
        assertEquals(66, ApprovalsService.APPROVAL_FOR_ALL_TOPIC.length)
    }

    @Test
    fun discoveryParseExcludesErc721PerTokenApprovals() {
        val untracked = "0x1111111111111111111111111111111111111111"
        val nft = "0x2222222222222222222222222222222222222222"
        val logs = json.parseToJsonElement(
            """
            [
              {"address":"$untracked","topics":["${ApprovalsService.APPROVAL_TOPIC}","${topicAddress(owner)}","${topicAddress(diamond)}"],"data":"0x"},
              {"address":"$nft","topics":["${ApprovalsService.APPROVAL_TOPIC}","${topicAddress(owner)}","${topicAddress(diamond)}","0x0000000000000000000000000000000000000000000000000000000000000007"],"data":"0x"},
              "malformed"
            ]
            """.trimIndent(),
        ).jsonArray
        val result = ApprovalsService.parseDiscoveryLogs(logs, approvalForAll = false)
        // Only the 3-topic ERC-20 shape is a candidate; the
        // 4-topic ERC-721 approval is not an allowance.
        assertEquals(1, result.candidates.size)
        assertEquals(untracked, result.candidates.first().contract)
        assertEquals(diamond, result.candidates.first().spender)
        assertEquals(1, result.skippedMalformed)
    }

    @Test
    fun collectiblesCalldataAndEntry() {
        assertEquals(
            "0xe985e9c5000000000000000000000000f278cf59f82edcf871d630f28ecc8056f25c1cdb" +
                "0000000000000000000000001231deb6f5749ef6ce6943a275a1d3e7486f4eae",
            ApprovalsService.isApprovedForAllCalldata(owner, diamond),
        )
        assertEquals(
            "0xa22cb4650000000000000000000000001231deb6f5749ef6ce6943a275a1d3e7486f4eae" +
                "0000000000000000000000000000000000000000000000000000000000000000",
            ApprovalsService.revokeAllCalldata(diamond),
        )
        val entry = ApprovalsService.buildCollectiblesEntry(
            8453, "0x2222222222222222222222222222222222222222", diamond, "Cool Cats",
        )
        assertEquals(ApprovalKind.ALL_COLLECTIBLES, entry.kind)
        assertTrue(entry.unlimited)
        assertEquals(
            ApprovalsService.revokeAllCalldata(diamond),
            ApprovalsService.revokeCalldata(entry),
        )
    }

    @Test
    fun scanDiscoversUntrackedTokenAndCollectiblesOperator() {
        // Chain-wide discovery end to end over FakeRpc: an
        // untracked token allowance and an ApprovalForAll
        // operator, both live-verified; a revoked (zero/false)
        // pair of each is filtered out.
        val untracked = "0x1111111111111111111111111111111111111111"
        val nft = "0x2222222222222222222222222222222222222222"
        val dead = "0x3333333333333333333333333333333333333333"
        val fake = com.bawa.wallet.chains.FakeRpc()
        fake.handler = { req ->
            when (req.method) {
                "eth_chainId" -> kotlinx.serialization.json.JsonPrimitive("0x2105")
                "eth_blockNumber" -> kotlinx.serialization.json.JsonPrimitive("0x64")
                "eth_getLogs" -> {
                    val filter = req.params[0] as kotlinx.serialization.json.JsonObject
                    val topic = (filter["topics"] as kotlinx.serialization.json.JsonArray)[0]
                        .let { (it as kotlinx.serialization.json.JsonPrimitive).content }
                    val address = (filter["address"] as? kotlinx.serialization.json.JsonPrimitive)?.content
                    fun log(contract: String, spender: String) =
                        kotlinx.serialization.json.buildJsonObject {
                            put("address", kotlinx.serialization.json.JsonPrimitive(contract))
                            put(
                                "topics",
                                kotlinx.serialization.json.buildJsonArray {
                                    add(kotlinx.serialization.json.JsonPrimitive(topic))
                                    add(kotlinx.serialization.json.JsonPrimitive(topicAddress(owner)))
                                    add(kotlinx.serialization.json.JsonPrimitive(topicAddress(spender)))
                                },
                            )
                            put("data", kotlinx.serialization.json.JsonPrimitive("0x"))
                        }
                    when {
                        address != null -> kotlinx.serialization.json.JsonArray(emptyList())
                        topic == ApprovalsService.APPROVAL_TOPIC ->
                            kotlinx.serialization.json.buildJsonArray {
                                add(log(untracked, diamond)); add(log(dead, diamond))
                            }
                        else -> kotlinx.serialization.json.buildJsonArray {
                            add(log(nft, diamond)); add(log(dead, diamond))
                        }
                    }
                }
                "eth_call" -> {
                    val call = req.params[0] as kotlinx.serialization.json.JsonObject
                    val to = (call["to"] as kotlinx.serialization.json.JsonPrimitive).content
                    val data = (call["data"] as kotlinx.serialization.json.JsonPrimitive).content
                    val word = when {
                        to.equals(dead, true) ->
                            "0x" + "0".repeat(64)
                        data.startsWith("0xdd62ed3e") ->
                            "0x" + "f".repeat(64)
                        data.startsWith("0xe985e9c5") ->
                            "0x" + "0".repeat(63) + "1"
                        else -> "0x" + "0".repeat(64)
                    }
                    kotlinx.serialization.json.JsonPrimitive(word)
                }
                else -> throw com.bawa.wallet.chains.RpcException("unexpected " + req.method)
            }
        }
        val service = ApprovalsService(rpcFor = { fake.client(it) })
        val scan = kotlinx.coroutines.runBlocking {
            service.scan(com.bawa.wallet.chains.Chain.BASE, owner, emptyList())
        }
        assertEquals(2, scan.entries.size)
        val token = scan.entries.first { it.kind == ApprovalKind.TOKEN_ALLOWANCE }
        assertEquals(untracked, token.tokenContract)
        assertFalse(token.tracked)
        assertTrue(token.unlimited)
        val collectibles = scan.entries.first { it.kind == ApprovalKind.ALL_COLLECTIBLES }
        assertEquals(nft, collectibles.tokenContract)
        assertTrue(scan.complete)
    }

    @Test
    fun discoveryFailureMarksScanIncompleteButKeepsTracked() {
        // Chain-wide log queries refused (range limits on
        // public endpoints): the scan must say incomplete,
        // never present tracked-only results as the whole.
        val fake = com.bawa.wallet.chains.FakeRpc()
        fake.handler = { req ->
            when (req.method) {
                "eth_chainId" -> kotlinx.serialization.json.JsonPrimitive("0x2105")
                "eth_blockNumber" -> kotlinx.serialization.json.JsonPrimitive("0x64")
                "eth_getLogs" -> {
                    val filter = req.params[0] as kotlinx.serialization.json.JsonObject
                    if (filter["address"] == null) {
                        throw com.bawa.wallet.chains.RpcException("range too large")
                    }
                    kotlinx.serialization.json.JsonArray(emptyList())
                }
                else -> throw com.bawa.wallet.chains.RpcException("unexpected")
            }
        }
        val service = ApprovalsService(rpcFor = { fake.client(it) })
        val usdc = TokenInfo(8453, "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", "USDC", "USD Coin", 6)
        val scan = kotlinx.coroutines.runBlocking {
            service.scan(com.bawa.wallet.chains.Chain.BASE, owner, listOf(usdc))
        }
        assertTrue(scan.discoveryFailed)
        assertFalse(scan.complete)
        assertTrue(scan.entries.isEmpty())
        assertTrue(scan.failedTokens.isEmpty())
    }
}
