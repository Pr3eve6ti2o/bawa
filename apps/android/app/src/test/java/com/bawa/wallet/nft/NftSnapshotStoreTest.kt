package com.bawa.wallet.nft

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-1 (deep-level nft/positions, JOB5-WAVE2E): the snapshot
 * store's contract is "the last COMPLETE ownership snapshot" —
 * a truncated (page-capped) gallery must never overwrite it.
 * Before the fix, save() took no completeness input and any
 * non-error publish replaced the saved copy.
 */
class NftSnapshotStoreTest {

    /** Minimal in-memory SharedPreferences: only the String
     *  surface the store uses is real (the StepUpPolicyTest
     *  fake's shape). */
    private class FakePrefs : SharedPreferences {
        val strings = mutableMapOf<String, String>()

        override fun getString(key: String, defValue: String?): String? =
            strings[key] ?: defValue

        override fun edit(): SharedPreferences.Editor = Editor()

        inner class Editor : SharedPreferences.Editor {
            private val putStrings = mutableMapOf<String, String>()
            override fun putString(
                key: String,
                value: String?,
            ): SharedPreferences.Editor {
                if (value != null) putStrings[key] = value
                return this
            }

            override fun apply() {
                strings.putAll(putStrings)
            }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun clear(): SharedPreferences.Editor = this
            override fun remove(key: String): SharedPreferences.Editor = this
            override fun putStringSet(
                key: String,
                values: MutableSet<String>?,
            ): SharedPreferences.Editor = this

            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = this
            override fun putInt(key: String, value: Int): SharedPreferences.Editor = this
            override fun putLong(key: String, value: Long): SharedPreferences.Editor = this
            override fun putFloat(key: String, value: Float): SharedPreferences.Editor = this
        }

        override fun getAll(): MutableMap<String, *> =
            throw UnsupportedOperationException("not used by the store")
        override fun getStringSet(
            key: String,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? = defValues

        override fun getBoolean(key: String, defValue: Boolean): Boolean = defValue
        override fun getInt(key: String, defValue: Int): Int = defValue
        override fun getLong(key: String, defValue: Long): Long = defValue
        override fun getFloat(key: String, defValue: Float): Float = defValue
        override fun contains(key: String): Boolean = key in strings

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit
    }

    private val owner = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"
    private val contract = "0x00000000000000000000000000000000000000aa"

    private fun item(tokenId: String) = NftItem(
        chainId = 1,
        contract = contract,
        tokenId = tokenId,
        name = "Item $tokenId",
        imageUrl = null,
        collectionName = "Collection",
        collectionSymbol = "COL",
        tokenType = "ERC721",
        description = null,
        attributes = emptyList(),
    )

    private fun collections(vararg tokenIds: String): List<NftCollection> =
        NftService.group(tokenIds.map { item(it) })

    @Test
    fun truncatedSaveIsRefusedAndCompleteSnapshotSurvives() {
        val prefs = FakePrefs()
        val store = NftSnapshotStore(prefs, owner)

        // A complete gallery saves and loads back.
        assertTrue(store.save(1, collections("1", "2", "3"), complete = true))
        assertEquals(3, store.load(1)?.sumOf { it.items.size })

        // A truncated refresh (fewer items, page-capped) is
        // refused: it returns false, writes nothing, and the
        // last complete snapshot is still what a later chain
        // failure would render.
        assertFalse(store.save(1, collections("1"), complete = false))
        assertEquals(3, store.load(1)?.sumOf { it.items.size })
        assertEquals(
            listOf("1", "2", "3"),
            store.load(1)?.flatMap { it.items }?.map { it.tokenId },
        )

        // A later COMPLETE refresh still replaces it — the
        // gate is completeness, not first-write-wins.
        assertTrue(store.save(1, collections("7", "8"), complete = true))
        assertEquals(2, store.load(1)?.sumOf { it.items.size })
    }

    @Test
    fun truncatedSaveToAnEmptyStoreLeavesNoSnapshot() {
        // A chain whose only ever publish was truncated has
        // NO snapshot: the degraded fallback must keep the
        // plain error state (missing never reads as zero),
        // not a partial set presented with snapshot authority.
        val store = NftSnapshotStore(FakePrefs(), owner)
        assertFalse(store.save(1, collections("1", "2"), complete = false))
        assertNull(store.load(1))
    }
}
