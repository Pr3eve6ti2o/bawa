package com.bawa.wallet.ui

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * G27: the recents store over a map-backed SharedPreferences
 * fake. The pins: order survives a round trip (most recent
 * first), and a raw address can never be written — the store
 * refuses non-token keys at the door, so a pasted query is
 * unpersistable by construction.
 */
class SearchRecentsStoreTest {

    /** Minimal in-memory SharedPreferences: only the String
     *  surface the store uses is real; the rest is inert. */
    private class FakePrefs : SharedPreferences {
        val strings = mutableMapOf<String, String>()

        override fun getString(key: String, defValue: String?): String? =
            strings[key] ?: defValue

        override fun edit(): SharedPreferences.Editor = Editor()

        inner class Editor : SharedPreferences.Editor {
            private val puts = mutableMapOf<String, String>()
            private val removes = mutableSetOf<String>()
            override fun putString(
                key: String,
                value: String?,
            ): SharedPreferences.Editor {
                if (value == null) removes += key else puts[key] = value
                return this
            }

            override fun remove(key: String): SharedPreferences.Editor {
                removes += key
                return this
            }

            override fun apply() {
                removes.forEach { strings.remove(it) }
                strings.putAll(puts)
            }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun clear(): SharedPreferences.Editor = this
            override fun putStringSet(
                key: String,
                values: MutableSet<String>?,
            ): SharedPreferences.Editor = this

            override fun putInt(key: String, value: Int): SharedPreferences.Editor = this
            override fun putLong(key: String, value: Long): SharedPreferences.Editor = this
            override fun putFloat(key: String, value: Float): SharedPreferences.Editor = this
            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = this
        }

        override fun getAll(): MutableMap<String, *> =
            throw UnsupportedOperationException("not used by the store")
        override fun getStringSet(
            key: String,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? = defValues

        override fun getInt(key: String, defValue: Int): Int = defValue
        override fun getLong(key: String, defValue: Long): Long = defValue
        override fun getFloat(key: String, defValue: Float): Float = defValue
        override fun getBoolean(key: String, defValue: Boolean): Boolean = defValue
        override fun contains(key: String): Boolean = key in strings
        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit
    }

    private val usdcKey = "8453:0x833589fcd6edb6e08f4c7c32d4f71b54bda02913"
    private val ethKey = "1:native"

    @Test
    fun orderSurvivesARoundTrip() {
        val prefs = FakePrefs()
        val store = SearchRecentsStore(prefs)
        store.record(usdcKey)
        store.record(ethKey)
        // A fresh store over the same prefs reads the same order.
        assertEquals(listOf(ethKey, usdcKey), SearchRecentsStore(prefs).keys())
        // The persisted form is one ordered string, not a set.
        assertEquals("$ethKey\n$usdcKey", prefs.strings[SearchRecentsStore.KEY])
    }

    @Test
    fun rawAddressesAndGarbageAreRefused() {
        val prefs = FakePrefs()
        val store = SearchRecentsStore(prefs)
        store.record("0x833589fcd6edb6e08f4c7c32d4f71b54bda02913")
        store.record("hello")
        assertTrue(store.keys().isEmpty())
        assertTrue(prefs.strings.isEmpty())
    }

    @Test
    fun removeAndClear() {
        val prefs = FakePrefs()
        val store = SearchRecentsStore(prefs)
        store.record(usdcKey)
        store.record(ethKey)
        assertEquals(listOf(usdcKey), store.remove(ethKey))
        assertEquals(emptyList<String>(), store.clear())
        assertTrue(prefs.strings.isEmpty())
    }

    @Test
    fun corruptStoredValuesAreFilteredOnRead() {
        val prefs = FakePrefs()
        prefs.strings[SearchRecentsStore.KEY] =
            "$usdcKey\n0x833589fcd6edb6e08f4c7c32d4f71b54bda02913\n$ethKey"
        assertEquals(listOf(usdcKey, ethKey), SearchRecentsStore(prefs).keys())
    }
}
