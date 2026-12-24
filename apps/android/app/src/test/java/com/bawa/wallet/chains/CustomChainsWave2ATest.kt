package com.bawa.wallet.chains

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DEEP-LEVEL Job 5, Wave 2A — CustomChains Mediums F-04
 * (corrupt persistence surfaces as an explicit error state and
 * the stored data is left intact) and F-05 (the load path
 * validates and dedupes like the add-network form path).
 */
class CustomChainsWave2ATest {

    /** Minimal in-memory SharedPreferences: only the String
     *  surface CustomChains uses is real; the rest is inert
     *  (SearchRecentsStoreTest precedent). */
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

    @Test
    fun corruptJsonSurfacesErrorAndLeavesStoredDataIntact() {
        val prefs = FakePrefs()
        prefs.strings["custom_chains"] = "{not json"
        val result = CustomChains.load(prefs)
        // Explicit empty-with-error state — pre-fix this was a
        // silent emptyList(), indistinguishable from "no custom
        // networks", and every saved network vanished.
        assertTrue(result.chains.isEmpty())
        assertNotNull(result.error)
        // Reading must never destroy the stored data.
        assertEquals("{not json", prefs.strings["custom_chains"])
    }

    @Test
    fun absentKeyIsACleanEmptyResult() {
        val result = CustomChains.load(FakePrefs())
        assertTrue(result.chains.isEmpty())
        assertNull(result.error)
    }

    @Test
    fun loadValidatesAndDedupesStoredEntries() {
        val prefs = FakePrefs()
        prefs.strings["custom_chains"] = """
            [
              {"chainId":31337,"name":"Anvil","nativeSymbol":"ETH","rpcUrl":"https://rpc.example.com","explorerBase":""},
              {"chainId":31337,"name":"Anvil Again","nativeSymbol":"ETH","rpcUrl":"https://other.example.com","explorerBase":""},
              {"chainId":1,"name":"Fake ETH","nativeSymbol":"ETH","rpcUrl":"https://evil.example.com","explorerBase":""},
              {"chainId":-5,"name":"Negative","nativeSymbol":"NEG","rpcUrl":"https://neg.example.com","explorerBase":""},
              {"chainId":999,"name":"Cleartext","nativeSymbol":"CLR","rpcUrl":"http://rpc.example.com","explorerBase":""},
              {"chainId":31338,"name":"Local","nativeSymbol":"ETH","rpcUrl":"http://127.0.0.1:8545","explorerBase":""}
            ]
        """.trimIndent()
        val result = CustomChains.load(prefs)
        // Kept: the first 31337 (first occurrence wins) and the
        // host-exact loopback entry. Dropped: the duplicate, the
        // built-in collision, the non-positive ID and the
        // cleartext non-loopback RPC — all of which the old load
        // path installed verbatim.
        assertEquals(listOf(31337L, 31338L), result.chains.map { it.chainId })
        assertEquals("Anvil", result.chains[0].name)
        assertNotNull(result.error)
        assertTrue(result.error!!.contains("4"))
    }

    @Test
    fun saveLoadRoundTripIsClean() {
        val prefs = FakePrefs()
        val chain = Chain(
            chainId = 31337, name = "Anvil", nativeSymbol = "ETH",
            rpcUrls = listOf("https://rpc.example.com"),
            blockscoutBase = "", explorerBase = "",
        )
        CustomChains.save(prefs, listOf(chain))
        val result = CustomChains.load(prefs)
        assertNull(result.error)
        assertEquals(listOf(31337L), result.chains.map { it.chainId })
        assertEquals("Anvil", result.chains[0].name)
    }

    // DEEP-FIX (DL-097): save() skips a chain with an empty
    // RPC list instead of throwing on first() (pre-fix:
    // NoSuchElementException, nothing persisted).
    @Test
    fun saveSkipsAChainWithNoRpcUrlsInsteadOfThrowing() {
        val prefs = FakePrefs()
        val degenerate = Chain(
            chainId = 999001, name = "NoRpc", nativeSymbol = "NR",
            rpcUrls = emptyList(), blockscoutBase = "", explorerBase = "",
        )
        val healthy = Chain(
            chainId = 999002, name = "Fine", nativeSymbol = "FN",
            rpcUrls = listOf("https://rpc.example.com"), blockscoutBase = "",
            explorerBase = "",
        )
        CustomChains.save(prefs, listOf(degenerate, healthy))
        val loaded = CustomChains.load(prefs)
        assertNull(loaded.error)
        assertEquals(listOf(999002L), loaded.chains.map { it.chainId })
    }

    @Test
    fun installSurfacesCorruptionAndInstallsNothing() {
        val prefs = FakePrefs()
        prefs.strings["custom_chains"] = "[{\"chainId\":\"oops\"}]"
        try {
            val result = CustomChains.install(prefs)
            assertNotNull(result.error)
            assertTrue(result.chains.isEmpty())
            assertTrue(Chain.customs.isEmpty())
        } finally {
            Chain.installCustoms(emptyList())
        }
    }
}
