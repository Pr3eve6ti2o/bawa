package com.bawa.wallet.ui

import android.content.SharedPreferences
import com.bawa.wallet.safeGetString
import com.bawa.wallet.qr.AddressValidation
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * G31 / U18 — watch-only accounts: address-only accounts the
 * user adds to *look at* a wallet they do not hold keys for
 * (their own cold wallet, a DAO treasury, a public figure).
 *
 * The model is deliberately separate from B21's derivation
 * accounts: a watch account is NOT an index into the mnemonic,
 * is never written to the vault, and has no signer — there is
 * no code path from a watch account to key material, because
 * none is ever derived or stored for it. The list lives in the
 * plain settings prefs (addresses are public data), exactly
 * like B25's custom networks.
 *
 * Signing refusal is enforced in the ViewModel's signing
 * funnels (currentSigner and every direct-secrets signing
 * entry point) via [WatchOnlyAccountException] — the UI's
 * explanatory states are a courtesy on top of that refusal,
 * never the only barrier.
 */

/** Thrown by every signing entry point while a watch-only
 *  account is selected. The message is the plain explanation
 *  the UI surfaces verbatim. */
class WatchOnlyAccountException(action: String) :
    IllegalStateException(
        "Watch-only account — this account can't sign. " +
            "Switch to one of your own accounts to $action.",
    )

/** One watch-only account, as persisted. */
@Serializable
data class WatchAccountData(
    val address: String,
    val name: String,
    /** The ENS name the user typed, when the target was added
     *  by name — kept so the row can show what they asked for. */
    val ensName: String? = null,
    /** WB-5: the account xpub this watch account was imported
     *  from (hardware wallet), when added that way. Public
     *  data only; [address] is its index-0 receive address. */
    val xpub: String? = null,
)

/** One watch-only account, as the UI consumes it. [id] is the
 *  lowercase address — the identity every selection and
 *  removal keys on. */
data class WatchAccountUi(
    val id: String,
    val name: String,
    val address: String,
    val ensName: String?,
    val xpub: String? = null,
)

fun WatchAccountData.toUi(): WatchAccountUi =
    WatchAccountUi(address.lowercase(), name, address, ensName, xpub)

/** Prefs persistence for the watch list + selection (the
 *  CustomChains pattern: JSON in the settings prefs). */
object WatchAccounts {
    const val KEY_LIST = "watch_accounts"
    const val KEY_SELECTED = "watch_selected"

    private val json = Json { ignoreUnknownKeys = true }

    fun load(prefs: SharedPreferences): List<WatchAccountData> {
        val raw = prefs.safeGetString(KEY_LIST, null) ?: return emptyList()
        // BUG-030: corrupt JSON is quarantined, never silently
        // emptied then overwritten by the next save.
        val decoded = runCatching {
            json.decodeFromString<List<WatchAccountData>>(raw)
        }.getOrElse {
            prefs.edit().putString(KEY_LIST + "_corrupt", raw).apply()
            emptyList()
        }
        return decoded
            // A stored entry that no longer validates is dropped,
            // never rendered as a half-account.
            .filter {
                AddressValidation.isValidEvmAddress(it.address) &&
                    !WatchAccountRules.isZeroAddress(it.address)
            }
            .distinctBy { it.address.lowercase() }
    }

    fun save(prefs: SharedPreferences, accounts: List<WatchAccountData>) {
        prefs.edit().putString(KEY_LIST, json.encodeToString(accounts)).apply()
    }
}

/**
 * Pure add/validate rules for watch targets (unit-tested).
 * Resolution of an ENS name to an address happens in the
 * ViewModel (it is a network read); the rules judge the
 * resolved result and the bookkeeping around it.
 */
object WatchAccountRules {
    const val MAX_NAME_LENGTH = 24

    // FIX-ALL BH-205: the zero address is nobody's wallet.
    // Watching it showed a ~$1.4B phantom total (burned /
    // unclaimed holdings parked there). It is refused at
    // classify, at validate (ENS resolving to zero), and
    // dropped from stored lists on load.
    const val ZERO_ADDRESS = "0x0000000000000000000000000000000000000000"
    const val ZERO_MESSAGE =
        "That's the zero address — nobody owns it, so it can't be watched."

    fun isZeroAddress(address: String): Boolean =
        address.trim().equals(ZERO_ADDRESS, ignoreCase = true)

    sealed interface Target {
        /** A literal EVM address, ready to store. */
        data class Address(val address: String) : Target

        /** An ENS name — the ViewModel resolves it, then the
         *  resolved address comes back through [validateNew]. */
        data class EnsName(val name: String) : Target

        /** WB-5: a hardware-wallet xpub import; [address] is
         *  index 0, [addresses] the derived receive set. */
        data class Xpub(
            val xpub: String,
            val address: String,
            val addresses: List<String>,
        ) : Target

        data class Invalid(val message: String) : Target
    }

    /** Classifies raw user input (an address or an ENS name). */
    fun classifyInput(raw: String): Target {
        val input = raw.trim()
        if (input.isEmpty()) return Target.Invalid("Enter an address, an ENS name, or an xpub to watch.")
        if (com.bawa.wallet.engine.XpubImport.looksLikeExtendedKey(input)) {
            return when (val r = com.bawa.wallet.engine.XpubImport.parse(input)) {
                is com.bawa.wallet.engine.XpubImport.Result.Ok ->
                    Target.Xpub(r.imported.xpub, r.imported.addresses.first(), r.imported.addresses)
                is com.bawa.wallet.engine.XpubImport.Result.Fail -> Target.Invalid(r.reason)
            }
        }
        if (isZeroAddress(input)) return Target.Invalid(ZERO_MESSAGE)
        if (AddressValidation.isValidEvmAddress(input)) return Target.Address(input)
        if (com.bawa.wallet.send.EnsResolver.isEnsName(input)) {
            return Target.EnsName(input.lowercase())
        }
        return Target.Invalid("That isn't a valid Ethereum address, ENS name, or xpub.")
    }

    sealed interface AddResult {
        data class Ok(val data: WatchAccountData) : AddResult
        data class Error(val message: String) : AddResult
    }

    /**
     * Judges a resolved address as a new watch target:
     * it must be a valid address, must not duplicate a derived
     * account (watching your own account is a contradiction —
     * it can already sign), and must not duplicate an existing
     * watch account.
     */
    fun validateNew(
        address: String,
        nameInput: String,
        ensName: String?,
        derivedAddresses: Collection<String>,
        existingWatch: Collection<WatchAccountData>,
        xpub: String? = null,
    ): AddResult {
        if (isZeroAddress(address)) {
            return AddResult.Error(ZERO_MESSAGE)
        }
        if (!AddressValidation.isValidEvmAddress(address)) {
            return AddResult.Error("That address isn't valid, so it can't be watched.")
        }
        if (derivedAddresses.any { it.equals(address, ignoreCase = true) }) {
            return AddResult.Error(
                "That address is one of your own accounts — it doesn't need watching, and it can already sign.",
            )
        }
        if (existingWatch.any { it.address.equals(address, ignoreCase = true) }) {
            return AddResult.Error("That address is already in your watch list.")
        }
        val name = nameInput.trim().take(MAX_NAME_LENGTH)
            .ifBlank { ensName ?: defaultName(address) }
        return AddResult.Ok(WatchAccountData(address = address, name = name, ensName = ensName, xpub = xpub))
    }

    /** The fallback label: the ENS name when added by name
     *  (handled by the caller), else a neutral "Watch" plus the
     *  short address — never a fabricated identity. */
    fun defaultName(address: String): String =
        "Watch ${AddressFormat.preview(address)}"

    /** The short form of an address: first 6 + last 4, the
     *  truncation the hero chip has always used. */
    fun shortAddress(address: String): String =
        com.bawa.wallet.ui.AddressFormat.preview(address)

    /**
     * UI2-1: the hero chip's label for a watch account — the
     * name OR the short address, never both. The stored
     * fallback name ([defaultName]) already embeds the short
     * address, so the chip's old "name · address" composition
     * printed the address twice for every unnamed watch
     * account (rp2fix-watch-portfolio.png). A watch account
     * with a real name — the user's label, or the ENS name it
     * was added by — shows that name alone (the Accounts row
     * carries the address beside the name there); an unnamed
     * one shows the short address alone (the WATCH-ONLY badge
     * beside it carries the watch semantics the fallback's
     * "Watch" prefix used to). Pure, so the composition is
     * pinned by JVM tests.
     */
    fun heroChipLabel(name: String, address: String): String =
        if (name.isBlank() || name == defaultName(address)) {
            shortAddress(address)
        } else {
            name
        }

    /** Cleans a rename the same way B21 cleans account names. */
    fun cleanName(input: String, fallback: String): String =
        input.trim().take(MAX_NAME_LENGTH).ifBlank { fallback }
}
