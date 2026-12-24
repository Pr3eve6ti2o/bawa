package com.bawa.wallet

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.bawa.wallet.ui.AppRoot
import com.bawa.wallet.ui.WalletViewModel
import javax.crypto.Cipher

class MainActivity : FragmentActivity() {
    private val vm: WalletViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // G31 / W4-15: a launcher shortcut's target rides the
        // launch intent; the ViewModel holds it until AppRoot
        // (post-unlock) consumes it.
        // MFT-02: this activity is exported, so the extra is
        // untrusted input — ShortcutTargetPolicy admits only
        // the closed set of known targets; anything else is
        // ignored (null = no navigation).
        vm.pendingShortcut =
            ShortcutTargetPolicy.validated(intent?.getStringExtra(EXTRA_SHORTCUT_TARGET))
        // G8 (wave-4 V15): edge-to-edge — the Scaffold's insets
        // (status/navigation bars, bottom nav) are the app's own
        // to consume; content draws behind the system bars.
        enableEdgeToEdge()
        // S6-1: screenshot / screen-recording blocking — the
        // decision lives in ScreenProtectionPolicy (one tested
        // policy point, app-wide per the reference posture); this
        // is its only application site. B12 introduced the flag
        // here; S6-1 formalises it, it does not newly add it.
        if (com.bawa.wallet.ui.ScreenProtectionPolicy.windowFlagSecure()) {
            window.setFlags(
                android.view.WindowManager.LayoutParams.FLAG_SECURE,
                android.view.WindowManager.LayoutParams.FLAG_SECURE,
            )
        }
        val app = application as WalletApplication
        // B0-CRASH-HARDENING: an OEM fingerprint-HAL fault
        // here used to crash before the first frame. Any
        // failure reads as "no fingerprint" — password
        // unlock always remains.
        val biometricAvailable = runCatching {
            BiometricManager.from(this)
                .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
                BiometricManager.BIOMETRIC_SUCCESS
        }.getOrDefault(false)

        setContent {
            AppRoot(
                vm = vm,
                biometricAvailable = biometricAvailable,
                onRequestBiometricCipher = { onCipher ->
                    promptBiometric(
                        cipher = runCatching { app.keystoreProvider.wrapCipher() }.getOrNull(),
                        onResult = { cipher, _ -> onCipher(cipher) },
                    )
                },
                onRequestBiometricReseal = { onCipher ->
                    promptBiometric(
                        cipher = runCatching { app.keystoreProvider.wrapCipherForReseal() }.getOrNull(),
                        onResult = { cipher, _ -> onCipher(cipher) },
                    )
                },
                onRequestBiometricUnwrap = { onResult ->
                    val iv = runCatching { vm.loadedVault()?.deviceWrapIv() }.getOrNull()
                    promptBiometric(
                        cipher = iv?.let { runCatching { app.keystoreProvider.unwrapCipher(it) }.getOrNull() },
                        onResult = onResult,
                    )
                },
            )
        }
    }

    /** G31 / W4-15: warm-start shortcut delivery (the activity
     *  is singleTop, so a shortcut tap while running lands here). */
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // MFT-02: same validation as onCreate — a warm-start
        // intent from another app gets no more trust than a
        // cold one.
        vm.pendingShortcut =
            ShortcutTargetPolicy.validated(intent.getStringExtra(EXTRA_SHORTCUT_TARGET))
    }

    /**
     * BH-301/BH-118: re-check the auto-lock deadline on every
     * foreground return, synchronously in onResume — before
     * the resumed frame draws — so a process frozen past its
     * deadline never flashes the unlocked UI.
     */
    override fun onResume() {
        super.onResume()
        vm.onAppResumed()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        vm.onUserActivity()
    }

    /**
     * S5: leaving the foreground is the "Immediately" auto-lock
     * signal. Timed options ignore it (their inactivity countdown
     * keeps governing); see AutoLock.onBackgrounded.
     */
    override fun onStop() {
        super.onStop()
        vm.onAppBackgrounded()
    }

    /**
     * Runs the biometric prompt. [onResult] receives the authenticated
     * cipher on success; on failure it receives a null cipher plus the
     * BiometricPrompt error code (null when no prompt could be shown),
     * so callers can word the failure precisely (B16).
     */
    private fun promptBiometric(cipher: Cipher?, onResult: (Cipher?, Int?) -> Unit) {
        if (cipher == null) {
            onResult(null, null)
            return
        }
        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onResult(result.cryptoObject?.cipher, null)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onResult(null, errorCode)
                }

                override fun onAuthenticationFailed() {
                    // Single failed attempt: the prompt stays open for a retry.
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Bawa wallet")
            .setSubtitle("Authenticate to use your fingerprint")
            .setNegativeButtonText("Cancel")
            .build()
        // B0-CRASH-HARDENING (H-P2 leg): authenticate() itself
        // was unguarded — an OEM biometric-service/fragment
        // throw crashed the tap. It now reads as "prompt
        // didn't complete" and the caller shows plain copy.
        try {
            prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
        } catch (e: Throwable) {
            android.util.Log.w(
                "MainActivity", "biometric prompt failed: ${e.javaClass.simpleName}",
            )
            onResult(null, null)
        }
    }

    companion object {
        /** The shortcuts.xml extra name (kept in sync by hand —
         *  the XML is the only other place it appears). */
        const val EXTRA_SHORTCUT_TARGET = "shortcut_target"
    }
}
