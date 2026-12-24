package com.bawa.wallet.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.PrimaryKey

// DEEP-FIX (DL-116): split out of BalanceStore.kt — contents identical, same package.
/**
 * The legacy address-book shape — one (address, name) pair.
 * No longer a Room entity: since G28 the book is stored as
 * contacts (below) and this pair is DERIVED from them
 * ([ContactShaping.deriveAddressBook]) for the consumers that
 * predate contact pages (Send picker, poisoning corpus,
 * Activity names, global search). Field order is the old
 * entity's, so those call sites are untouched.
 */
data class AddressBookEntity(
    /** Lowercase EVM address. */
    val address: String,
    val name: String,
)

/**
 * G28: one contact (person) in the book. Addresses live in
 * [ContactAddressEntity]; a contact with no addresses is never
 * stored (the writers delete it — an empty contact is a
 * leftover, not a person).
 */
@Entity(tableName = "contacts")
data class ContactEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    /** Free-text note, "" for none. Local only, like tx_notes. */
    val note: String,
    val createdAtMillis: Long,
)

/** G28: one address belonging to one contact. */
@Entity(tableName = "contact_addresses", primaryKeys = ["contactId", "address"])
data class ContactAddressEntity(
    val contactId: Long,
    /** Lowercase EVM address. */
    val address: String,
    /** Chain this address is for; null = every EVM chain. */
    val chainId: Long?,
)

@Dao
interface ContactDao {
    @Query("SELECT * FROM contacts ORDER BY name")
    suspend fun allContacts(): List<ContactEntity>

    @Query("SELECT * FROM contact_addresses ORDER BY address")
    suspend fun allAddresses(): List<ContactAddressEntity>

    @Insert
    suspend fun insertContact(contact: ContactEntity): Long

    @Query("UPDATE contacts SET name = :name, note = :note WHERE id = :id")
    suspend fun updateContact(id: Long, name: String, note: String)

    @Query("DELETE FROM contacts WHERE id = :id")
    suspend fun deleteContact(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAddress(entry: ContactAddressEntity)

    @Query("DELETE FROM contact_addresses WHERE contactId = :contactId AND address = :address")
    suspend fun deleteAddress(contactId: Long, address: String)

    @Query("DELETE FROM contact_addresses WHERE contactId = :contactId")
    suspend fun deleteAddressesFor(contactId: Long)

    // AUD-044: the schema puts no uniqueness rule on
    // contact_addresses.address, so duplicates are possible;
    // the single-owner lookup is at least deterministic
    // (lowest contactId), and detach uses the plural form.
    @Query("SELECT contactId FROM contact_addresses WHERE address = :address ORDER BY contactId ASC LIMIT 1")
    suspend fun contactIdForAddress(address: String): Long?

    @Query("SELECT contactId FROM contact_addresses WHERE address = :address ORDER BY contactId ASC")
    suspend fun contactIdsForAddress(address: String): List<Long>

    @Query("SELECT COUNT(*) FROM contact_addresses WHERE contactId = :contactId")
    suspend fun addressCount(contactId: Long): Int
}
