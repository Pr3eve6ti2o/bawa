package com.bawa.wallet.nonevm

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * DEEP-FIX nonevm pins: DL-161 (a JSON-null error member is
 * not an error) and DL-163 (the StakeHistory sysvar has one
 * definition; its base58 form is derived from it).
 */
class NonEvmDeepFixTest {

    private fun root(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test
    fun jsonNullErrorMemberIsNotAnError() {
        val result = SolRpcResponse.resultOrThrow(
            root("""{"jsonrpc":"2.0","id":1,"error":null,"result":{"value":42}}"""),
            "getBalance",
        )
        assertEquals("42", result.jsonObject["value"]!!.jsonPrimitive.content)
    }

    @Test
    fun realErrorMemberFailsAndMissingResultFails() {
        assertThrows(IllegalStateException::class.java) {
            SolRpcResponse.resultOrThrow(
                root("""{"jsonrpc":"2.0","id":1,"error":{"code":-32602,"message":"bad"}}"""),
                "getBalance",
            )
        }
        assertThrows(IllegalStateException::class.java) {
            SolRpcResponse.resultOrThrow(
                root("""{"jsonrpc":"2.0","id":1}"""),
                "getBalance",
            )
        }
    }

    @Test
    fun epochForSlotRejectsADegenerateSchedule() {
        val degenerate = SolService.EpochScheduleData(
            slotsPerEpoch = 0,
            leaderScheduleSlotOffset = 0,
            warmup = false,
            firstNormalEpoch = 0,
            firstNormalSlot = 0,
        )
        assertThrows(IllegalArgumentException::class.java) { degenerate.epochForSlot(100) }
        val sane = degenerate.copy(slotsPerEpoch = 432_000, firstNormalSlot = 0)
        assertEquals(2L, sane.epochForSlot(900_000))
    }

    @Test
    fun stakeHistorySysvarHasOneDefinition() {
        assertEquals(
            "SysvarStakeHistory1111111111111111111111111",
            Base58.encode(SolanaPrograms.SYSVAR_STAKE_HISTORY),
        )
    }
}
