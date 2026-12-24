package com.bawa.wallet.history

import com.bawa.wallet.chains.Chain
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LIVE Blockscout checks against a fixture address with public history
 * (vitalik.eth). The list endpoint and the transaction-detail endpoint
 * must agree — the same cross-check the B10 exit asks for against the UI.
 */
class HistoryLiveTest {
    private val vitalik = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"

    @Test
    fun liveHistoryParsesAndDetailAgrees() = runBlocking {
        val client = BlockscoutClient()
        val list = client.transactions(Chain.ETHEREUM, vitalik)
        val items = list["items"]?.jsonArray
        assertTrue("expected a non-empty history page", items != null && items.isNotEmpty())

        val first = items!!.first().jsonObject
        val hash = first["hash"]?.jsonPrimitive?.content!!
        assertTrue(hash.startsWith("0x") && hash.length == 66)

        val detail = client.transactionDetail(Chain.ETHEREUM, hash)
        assertEquals(hash, detail["hash"]?.jsonPrimitive?.content)
        assertEquals(
            first["value"]?.jsonPrimitive?.content,
            detail["value"]?.jsonPrimitive?.content,
        )
        println("Blockscout live OK: ${items.size} txs, first $hash verified against detail endpoint")

        val transfers = client.tokenTransfers(Chain.ETHEREUM, vitalik)
        val transferItems = transfers["items"]?.jsonArray
        assertTrue("expected token transfers", transferItems != null && transferItems.isNotEmpty())
    }
}
