package com.bawa.wallet

import com.bawa.wallet.swap.SwapPickerPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

/** Batch 13: swap-picker subtitle duplication. Native rows
 *  carry chain name as token name, so "name · chain" rendered
 *  "Unichain · Unichain" (batch 11 live minor). */
class Minor12hBatch13Test {
    @Test fun nativeNameEqualsChainNotDuplicated() {
        assertEquals("Unichain", SwapPickerPolicy.subtitle("Unichain", "Unichain"))
        assertEquals("Ethereum", SwapPickerPolicy.subtitle("Ethereum", "Ethereum"))
        assertEquals("base", SwapPickerPolicy.subtitle(" base ", "Base"))
    }
    @Test fun distinctNameKeepsChain() {
        assertEquals("Ether · Base", SwapPickerPolicy.subtitle("Ether", "Base"))
        assertEquals("USD Coin · Bridged · Base",
            SwapPickerPolicy.subtitle("USD Coin · Bridged", "Base"))
        assertEquals("USD Coin · Base",
            SwapPickerPolicy.subtitle("USD Coin · Base", "Base"))
    }
    @Test fun emptySides() {
        assertEquals("Ether", SwapPickerPolicy.subtitle("Ether", ""))
        assertEquals("Base", SwapPickerPolicy.subtitle("", "Base"))
    }
}
