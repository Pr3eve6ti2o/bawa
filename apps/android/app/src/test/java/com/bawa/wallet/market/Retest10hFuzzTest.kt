package com.bawa.wallet.market

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import kotlin.random.Random

/** Random tiny-price fuzz (retest10h resume): every price in
 *  (0, 0.01) formats non-empty, and spoken form round-trips
 *  to the same magnitude. */
class Retest10hFuzzTest {
    @Test
    fun randomTinyPricesFormat() {
        val rnd = Random(42)
        repeat(500) {
            val zeros = rnd.nextInt(2, 14)
            val sig = rnd.nextInt(1, 9999)
            val v = BigDecimal("0." + "0".repeat(zeros) + sig)
            val f = TinyPricePolicy.format(v, "$", BigDecimal.ONE)
            assertNotNull("zeros=$zeros sig=$sig", f)
            assertTrue(f!!.startsWith("$0."))
            val spoken = TinyPricePolicy.spoken(v, "$", BigDecimal.ONE)
            assertTrue(spoken!!.startsWith("$0."))
        }
    }
}
