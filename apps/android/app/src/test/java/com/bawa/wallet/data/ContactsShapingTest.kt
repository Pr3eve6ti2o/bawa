package com.bawa.wallet.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * G28: the legacy-book migration shaping + the derived legacy
 * view. The shaping is what MIGRATION_6_7 runs over real rows,
 * so these pins are the migration's contract: every legacy
 * address lands on exactly one contact, grouped by the name it
 * always displayed under, and the derived book the pre-G28
 * consumers read (Send picker, poisoning corpus, search) is
 * the same pairs the legacy table held.
 */
class ContactsShapingTest {

    @Test
    fun legacyRowsGroupByExactName() {
        val drafts = ContactShaping.shapeLegacyBook(
            listOf(
                AddressBookEntity("0xbbb", "Mom"),
                AddressBookEntity("0xaaa", "Mom"),
                AddressBookEntity("0xccc", "Bob"),
            ),
        )
        assertEquals(2, drafts.size)
        // Sorted by name: Bob before Mom.
        assertEquals("Bob", drafts[0].name)
        assertEquals(listOf("0xccc"), drafts[0].addresses)
        assertEquals("Mom", drafts[1].name)
        // Addresses sorted within the contact.
        assertEquals(listOf("0xaaa", "0xbbb"), drafts[1].addresses)
    }

    @Test
    fun shapingLowercasesAndDedupesAddresses() {
        val drafts = ContactShaping.shapeLegacyBook(
            listOf(
                AddressBookEntity("0xAAA", "Mom"),
                AddressBookEntity("0xaaa", "Mom"),
            ),
        )
        assertEquals(1, drafts.size)
        assertEquals(listOf("0xaaa"), drafts[0].addresses)
    }

    @Test
    fun emptyBookShapesToNoContacts() {
        assertTrue(ContactShaping.shapeLegacyBook(emptyList()).isEmpty())
    }

    @Test
    fun deriveFlattensContactsBackToPairs() {
        val contacts = listOf(
            ContactRecord(2, "Mom", "", listOf(ContactAddressRecord("0xbbb"), ContactAddressRecord("0xaaa"))),
            ContactRecord(1, "Bob", "note", listOf(ContactAddressRecord("0xccc"))),
        )
        val book = ContactShaping.deriveAddressBook(contacts)
        assertEquals(
            listOf(
                AddressBookEntity("0xccc", "Bob"),
                AddressBookEntity("0xaaa", "Mom"),
                AddressBookEntity("0xbbb", "Mom"),
            ),
            book,
        )
    }

    @Test
    fun shapeThenDeriveRoundTripsTheLegacyBook() {
        val legacy = listOf(
            AddressBookEntity("0xbbb", "Mom"),
            AddressBookEntity("0xaaa", "Mom"),
            AddressBookEntity("0xccc", "Bob"),
            AddressBookEntity("0xddd", "alice"),
        )
        val contacts = ContactShaping.shapeLegacyBook(legacy).mapIndexed { i, draft ->
            ContactRecord(
                id = (i + 1).toLong(),
                name = draft.name,
                note = "",
                addresses = draft.addresses.map { ContactAddressRecord(it) },
            )
        }
        val derived = ContactShaping.deriveAddressBook(contacts)
        // Same pairs, in the derived order (name, then address).
        assertEquals(
            legacy.sortedWith(compareBy({ it.name.lowercase() }, { it.address })),
            derived,
        )
    }

    @Test
    fun cleanNameAndNoteAreTrimmedAndCapped() {
        assertEquals("Mom", ContactShaping.cleanName("  Mom  "))
        assertEquals(
            ContactShaping.NAME_MAX,
            ContactShaping.cleanName("x".repeat(100)).length,
        )
        assertEquals(
            ContactShaping.NOTE_MAX,
            ContactShaping.cleanNote("y".repeat(300)).length,
        )
    }
}
