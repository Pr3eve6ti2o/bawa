package com.bawa.wallet.dapp

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.staticCompositionLocalOf
import com.bawa.wallet.SettingsPrefs
import com.bawa.wallet.safeGetBoolean
import com.bawa.wallet.send.DefenseSettings
import com.bawa.wallet.send.Signer
import com.bawa.wallet.ui.Gate
import com.bawa.wallet.ui.StepUpValue
import com.bawa.wallet.ui.WalletViewModel

/**
 * CONNECT3H wiring: AppRoot provides the WalletViewModel
 * through this local so InAppBrowserScreen's existing call
 * sites (Discover/Learn/Portfolio/NonEvm) keep their shape.
 * Null (previews, isolated tests) = no provider, view-only
 * exactly as before.
 */
val LocalWalletViewModel = staticCompositionLocalOf<WalletViewModel?> { null }

/** Adapts the view model to the session's host contract.
 *  Signing goes through currentSigner()/requireStepUp() —
 *  the existing funnels — never around them. */
class WalletDappHost(
    private val vm: WalletViewModel,
    private val prefs: SharedPreferences,
) : DappSession.Host {
    override fun accounts(): List<DappSession.Account> =
        vm.accounts.value.map {
            DappSession.Account(it.index, it.name, it.address)
        }

    override fun currentAccount(): DappSession.Account? {
        if (vm.watchAccount.value != null) return null
        val index = vm.accountIndex.value
        return accounts().firstOrNull { it.index == index }
            ?: accounts().firstOrNull()
    }

    override fun isWatch(): Boolean =
        vm.watchAccount.value != null || vm.gate.value == Gate.WATCH

    override fun isUnlocked(): Boolean = vm.gate.value == Gate.UNLOCKED

    override fun selectAccount(index: Int) = vm.selectAccount(index)

    override fun signer(): Signer = vm.currentSigner()

    override fun requireStepUp(action: String, value: StepUpValue) =
        vm.requireStepUp(action, value)

    override fun screeningOn(): Boolean =
        prefs.safeGetBoolean(DefenseSettings.KEY_SCREENING, true)

    override fun allowlistOn(): Boolean =
        prefs.safeGetBoolean(DefenseSettings.KEY_ALLOWLIST, false)
}

/** Per-origin permissions in the settings prefs (public
 *  facts only: origin, address, chain). */
class PrefsDappStore(context: Context) : DappSession.Store {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(SettingsPrefs.NAME, Context.MODE_PRIVATE)

    override fun loadPermissions(): Map<String, DappPermission> =
        DappPermissionCodec.decode(
            runCatching { prefs.getString(KEY_PERMISSIONS, null) }.getOrNull(),
        )

    override fun savePermissions(permissions: Map<String, DappPermission>) {
        prefs.edit()
            .putString(KEY_PERMISSIONS, DappPermissionCodec.encode(permissions.values))
            .apply()
    }

    override fun firstUseAcked(): Boolean =
        prefs.safeGetBoolean(KEY_FIRST_USE, false)

    override fun markFirstUseAcked() {
        prefs.edit().putBoolean(KEY_FIRST_USE, true).apply()
    }

    companion object {
        const val KEY_PERMISSIONS = "dapp_permissions_v1"
        const val KEY_FIRST_USE = "dapp_first_connect_acked"
    }
}
