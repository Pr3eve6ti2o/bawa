package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ICON-QR: logo backing/mark boxes are dead-centre. */
class HouseQrGeometryTest {
    @Test
    fun backingAndMarkAreCentred() {
        for (fraction in listOf(HouseQrStyle.BACKING_FRACTION, HouseQrStyle.MARK_FRACTION)) {
            val box = HouseQrGeometry.centreBox(HouseQrStyle.CANVAS, fraction)
            assertEquals(HouseQrStyle.CANVAS, box[0] + box[2])
            assertEquals(HouseQrStyle.CANVAS, box[1] + box[3])
            assertEquals(box[2] - box[0], box[3] - box[1])
        }
        assertTrue(HouseQrStyle.MARK_FRACTION < HouseQrStyle.BACKING_FRACTION)
        // FINAL: noticeably bigger medallion/mark, pinned so a
        // silent shrink (or an unproven grow past EC-H decode
        // headroom) fails here. Decode itself is proven on
        // device by IconQrCaptureTest (ETH/USDC-longest/BTC/SOL).
        assertEquals(0.25f, HouseQrStyle.BACKING_FRACTION, 0.0001f)
        assertEquals(0.19f, HouseQrStyle.MARK_FRACTION, 0.0001f)
        // White ring around the mark stays visible.
        assertTrue(HouseQrStyle.BACKING_FRACTION - HouseQrStyle.MARK_FRACTION >= 0.05f)
    }
}
