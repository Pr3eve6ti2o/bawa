package com.bawa.wallet.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * C-M41: persistence for the imported watch-only wallets. Before
 * this, WalletViewModel held them in memory only — every imported
 * wallet vanished on restart, and the import UI never said so.
 * Stored values are public keys only (chain id + xpub + label);
 * a private extended key must never be stored here, and the
 * ViewModel re-validates every restored entry before trusting it.
 *
 * The store is a small interface so the ViewModel stays unit-testable
 * on plain JVM tests with a fake; the production implementation is
 * SharedPreferences (no new dependency). The JSON shape is one
 * array under the `wallets-v1` key; malformed data decodes to an
 * empty list, never a crash.
 */
@Serializable
data class StoredWallet(
    /** Chain id ("btc" / "eth" / "trx" / "ton"). */
    val chain: String,
    val xpub: String,
    val label: String,
)

interface WalletStore {
    fun load(): List<StoredWallet>
    fun save(wallets: List<StoredWallet>)
}

private val walletsJson = Json { ignoreUnknownKeys = true }

/** Pure encode: one JSON array of stored wallets. */
fun encodeStoredWallets(wallets: List<StoredWallet>): String =
    walletsJson.encodeToString(wallets)

/** Pure decode: an empty list for blank or malformed input, never a throw. */
fun decodeStoredWallets(raw: String?): List<StoredWallet> {
    if (raw.isNullOrBlank()) return emptyList()
    return try {
        walletsJson.decodeFromString(raw)
    } catch (_: Exception) {
        emptyList()
    }
}

/** SharedPreferences-backed [WalletStore]. */
class SharedPreferencesWalletStore(context: Context) : WalletStore {
    private val prefs =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): List<StoredWallet> =
        decodeStoredWallets(prefs.getString(KEY_WALLETS, null))

    override fun save(wallets: List<StoredWallet>) {
        prefs.edit().putString(KEY_WALLETS, encodeStoredWallets(wallets)).apply()
    }

    companion object {
        const val PREFS_NAME = "bawa-wallets"
        const val KEY_WALLETS = "wallets-v1"
    }
}
