package com.bawa.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * UI2-4 (AUD-093): the paste policy — a blank clipboard is a
 * no-op (it must never clear a typed recipient), real
 * content is trimmed (clipboard owners append newlines the
 * user never typed) and otherwise passed through VERBATIM:
 * no URI stripping, no case folding, no address extraction.
 * Verbatim pass-through is the point — whatever lands in the
 * recipient state is validated, classified and screened by
 * the exact code that handles typed input, so a string the
 * policy "helpfully" rewrote would be a string no typed
 * path could produce.
 */
class PastePolicyTest {

    @Test
    fun nullClipboardIsANoOp() {
        assertNull(PastePolicy.pastedRecipient(null))
    }

    @Test
    fun emptyAndBlankClipboardAreNoOps() {
        assertNull(PastePolicy.pastedRecipient(""))
        assertNull(PastePolicy.pastedRecipient("   "))
        assertNull(PastePolicy.pastedRecipient(" \n\t "))
    }

    @Test
    fun addressPassesThroughVerbatim() {
        val address = "0x3fC91A3afd70395Cd496C647d5a6CC9D4B2b7FAD"
        assertEquals(address, PastePolicy.pastedRecipient(address))
    }

    @Test
    fun surroundingWhitespaceAndNewlinesAreTrimmed() {
        val address = "0x3fC91A3afd70395Cd496C647d5a6CC9D4B2b7FAD"
        assertEquals(address, PastePolicy.pastedRecipient("  $address\n"))
        assertEquals(address, PastePolicy.pastedRecipient("\t$address "))
    }

    @Test
    fun ensNamePassesThroughVerbatim() {
        assertEquals("vitalik.eth", PastePolicy.pastedRecipient(" vitalik.eth "))
    }

    @Test
    fun uriPayloadIsNotStripped() {
        // The Scan screen owns URI payloads; the Send field's
        // validation treats this as an invalid recipient,
        // exactly as it does when typed.
        val uri = "ethereum:0x3fC91A3afd70395Cd496C647d5a6CC9D4B2b7FAD"
        assertEquals(uri, PastePolicy.pastedRecipient(uri))
    }

    @Test
    fun interiorWhitespaceIsPreserved() {
        // Only the ends are trimmed — a value with interior
        // spaces reaches validation unchanged and fails there,
        // as typed input does.
        assertEquals("0x3fC9 1A3a", PastePolicy.pastedRecipient(" 0x3fC9 1A3a "))
    }
}
