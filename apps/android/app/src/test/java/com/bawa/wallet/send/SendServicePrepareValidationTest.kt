package com.bawa.wallet.send

import com.bawa.wallet.chains.Chain
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/**
 * DEEP-FIX (DL-177): SendService.prepare validates the value
 * up front — a negative amount used to flow into estimateGas
 * and the RLP encoder and was stopped only downstream.
 */
class SendServicePrepareValidationTest {

    @Test
    fun negativeValueIsRefusedBeforeAnyRpc() {
        val service = SendService { error("RPC must not be reached for a negative value") }
        val error = assertThrows(SendBlockedException::class.java) {
            runBlocking {
                service.prepare(
                    chain = Chain.ETHEREUM,
                    from = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
                    to = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266",
                    value = BigInteger.valueOf(-1),
                )
            }
        }
        assertTrue(error.message!!.contains("negative"))
    }
}
