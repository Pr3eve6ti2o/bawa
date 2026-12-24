package com.bawa.wallet.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * U11: note + category policy — cleaning, the length cap, the
 * fixed category set, and key normalisation (the storage key is
 * the lowercase hash, so a checksummed hash from the UI and the
 * stored row always meet).
 */
class TxNotesTest {

    @Test
    fun cleanNoteTrimsAndCaps() {
        assertEquals("Rent money", TxNotes.cleanNote("  Rent money  "))
        assertEquals("", TxNotes.cleanNote("   "))
        val long = "x".repeat(TxNotes.MAX_NOTE_CHARS + 50)
        assertEquals(TxNotes.MAX_NOTE_CHARS, TxNotes.cleanNote(long).length)
    }

    @Test
    fun cleanCategoryAcceptsOnlyTheFixedSet() {
        assertEquals("Expense", TxNotes.cleanCategory("Expense"))
        assertEquals("Expense", TxNotes.cleanCategory(" Expense "))
        assertEquals("", TxNotes.cleanCategory("expense")) // case-sensitive set
        assertEquals("", TxNotes.cleanCategory("Air Travel")) // Edge-style free text is not a category here
        assertEquals("", TxNotes.cleanCategory(""))
        assertEquals("", TxNotes.cleanCategory(null))
    }

    @Test
    fun categoriesAreTheFixedSet() {
        assertEquals(
            listOf("Payment", "Expense", "Income", "Gift", "Business", "Personal", "Other"),
            TxNotes.CATEGORIES,
        )
    }

    @Test
    fun keyLowercasesTheHash() {
        val key = TxNotes.key(8453, "0xABCDEF0123")
        assertEquals(8453L, key.chainId)
        assertEquals("0xabcdef0123", key.txHash)
    }

    @Test
    fun isEmptyOnlyWhenBothFieldsBlank() {
        assertTrue(TxNotes.isEmpty("", ""))
        assertFalse(TxNotes.isEmpty("note", ""))
        assertFalse(TxNotes.isEmpty("", "Other"))
    }
}
