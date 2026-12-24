package com.bawa.wallet.data

/**
 * G28: contacts — the address book grown into pages.
 *
 * Storage is two Room tables (see BalanceStore.kt): `contacts`
 * (one row per person: name + optional note) and
 * `contact_addresses` (one row per address a contact has, with
 * an optional chain scope — null means the address serves every
 * EVM chain, which is the normal case: one address, all chains).
 * An address belongs to exactly one contact at a time, the
 * legacy book's global-uniqueness rule (its PRIMARY KEY was the
 * address) carried into the new model.
 *
 * This file is the pure layer: the record shapes the UI
 * consumes, the legacy-book migration shaping, and the
 * derivation that keeps every pre-G28 consumer (Send picker,
 * poisoning corpus, Activity contact names, G27 search) reading
 * the same name+address pairs it always read. No Android, no
 * Room runtime — JVM-testable.
 */

/** One address of a contact. [chainId] null = all EVM chains. */
data class ContactAddressRecord(
    /** Lowercase EVM address. */
    val address: String,
    val chainId: Long? = null,
)

/** One contact as the UI consumes it. */
data class ContactRecord(
    val id: Long,
    val name: String,
    /** Free-text note, "" for none. Never leaves the device. */
    val note: String,
    val addresses: List<ContactAddressRecord>,
)

/** A not-yet-stored contact, produced by the migration shaping. */
data class ContactDraft(
    val name: String,
    /** Lowercase addresses, sorted, chain scope null (all EVM). */
    val addresses: List<String>,
)

object ContactShaping {

    /** Contact names cap where the book's own add form is the
     *  loosest writer; the cap matches the TxNotes note cap's
     *  spirit — bounded local metadata, never synced. */
    const val NAME_MAX = 40
    const val NOTE_MAX = 200

    // Bidi/zero-width spoof characters never enter labels
    // poisoning defence relies on.
    private fun stripSpoof(raw: String): String = raw.filterNot {
        it in '\u200B'..'\u200F' || it in '\u202A'..'\u202E' ||
            it in '\u2066'..'\u2069' || it == '\uFEFF'
    }

    fun cleanName(raw: String): String = stripSpoof(raw).trim().take(NAME_MAX)

    fun cleanNote(raw: String): String = stripSpoof(raw).trim().take(NOTE_MAX)

    /**
     * The v6 -> v7 migration shaping: legacy book rows (one per
     * address, name attached) become contacts grouped by exact
     * name — two legacy entries that shared a name were always
     * the same person in the picker's rendering, and the contact
     * model says so outright. Deterministic: contacts sorted by
     * name (case-insensitive, exact name as tie-break), each
     * contact's addresses lowercased, deduplicated and sorted.
     * Nothing is dropped: every legacy address lands on exactly
     * one contact.
     */
    fun shapeLegacyBook(entries: List<AddressBookEntity>): List<ContactDraft> =
        entries
            .groupBy { it.name }
            .map { (name, rows) ->
                ContactDraft(
                    name = name,
                    addresses = rows.map { it.address.lowercase() }.distinct().sorted(),
                )
            }
            .sortedWith(compareBy({ it.name.lowercase() }, { it.name }))

    /**
     * The legacy view of the contacts, for every consumer that
     * predates pages: one (address, contact name) pair per
     * contact address, ordered by name then address (the legacy
     * DAO's ORDER BY name, with a deterministic tie-break).
     * Poisoning classification reads exactly this list, so an
     * exact contact match stays clear and a contact lookalike
     * stays the G14/G18 danger case — the model change does not
     * move the defence.
     */
    fun deriveAddressBook(contacts: List<ContactRecord>): List<AddressBookEntity> =
        contacts
            .flatMap { contact ->
                contact.addresses.map { AddressBookEntity(it.address, contact.name) }
            }
            .sortedWith(compareBy({ it.name.lowercase() }, { it.address }))
}
