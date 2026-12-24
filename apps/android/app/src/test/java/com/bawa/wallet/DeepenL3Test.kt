package com.bawa.wallet

import com.bawa.wallet.approvals.ApprovalsService
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** DEEPENING L3: Blockscout approvals-log fallback shaping. */
class DeepenL3Test {
    private val ownerTopic =
        "0x" + "0".repeat(24) + "5050e08626c499411b5d0e0b5af0e83d3fd82edf"
    private val spenderTopic =
        "0x" + "0".repeat(24) + "836951eb21f3df98273517b7249dceff270d34bf"
    private val tokenIdTopic = "0x" + "0".repeat(63) + "7"

    private fun logsJson(fourth: String) = Json.parseToJsonElement(
        """[{"address":"0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48",
        "topics":["0x8c5be1e5","$ownerTopic","$spenderTopic",$fourth],
        "data":"0x00"}]""",
    ).jsonArray

    @Test fun trailingNullTopicsStripped() {
        val out = ApprovalsService.normalizeIndexerLogs(logsJson("null"))
        val topics = out[0].jsonObject["topics"]!!.jsonArray
        assertEquals(3, topics.size)
        val parsed = ApprovalsService.parseDiscoveryLogs(out, false)
        assertEquals(1, parsed.candidates.size)
        assertEquals(0, parsed.skippedMalformed)
    }

    @Test fun realFourthTopicKept() {
        val out = ApprovalsService.normalizeIndexerLogs(
            logsJson("\"$tokenIdTopic\""),
        )
        assertEquals(
            4,
            out[0].jsonObject["topics"]!!.jsonArray.size,
        )
        assertEquals(
            0,
            ApprovalsService.parseDiscoveryLogs(out, false)
                .candidates.size,
        )
    }

    @Test fun indexerUrlShape() {
        val url = ApprovalsService.indexerLogsUrl(
            "https://eth.blockscout.com/", null, "0xtopic",
            "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb", 100, 200,
        )
        assertTrue(url.startsWith("https://eth.blockscout.com/api?"))
        assertTrue(url.contains("fromBlock=100"))
        assertTrue(url.contains("toBlock=200"))
        assertTrue(url.contains("topic0=0xtopic"))
        assertTrue(
            url.contains(
                "topic1=0x" + "0".repeat(24) +
                    "f278cf59f82edcf871d630f28ecc8056f25c1cdb",
            ),
        )
    }
}
