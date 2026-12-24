package com.bawa.wallet.ui

/**
 * S6-2 (programme step 6, reference backlog R11): device trust —
 * in the spirit of reference's `device_trust` plugin (root /
 * integrity attestation, SCALLOP-DEEP-TEARDOWN.md), rebuilt
 * for this wallet's constraints: NO backend and NO embedded
 * keys, so every signal is collected and judged on the device
 * itself (see DeviceTrustProbe). Play Integrity is therefore
 * OUT OF SCOPE, recorded honestly: its verdict is only
 * trustworthy when a server verifies the token against a
 * server-issued nonce; this wallet has no server, and a
 * client-only integrity token checked by the client proves
 * nothing. The local signal set below is what can be truthful
 * without one.
 *
 * The verdict is a ladder, never a silent act:
 * - OK — no adverse signal found.
 * - WARN — at least one adverse signal; signing still works,
 *   the finding is shown in Security settings and as a banner
 *   on signing reviews.
 * - BLOCK_SIGNING — the strongest tamper combination (below);
 *   signing refuses through the ViewModel's requireSignable
 *   funnel with a plain explanation (DeviceTrustBlocked-
 *   Exception). Viewing, receiving and exporting nothing
 *   change; the recovery route (restore on an unmodified
 *   device from the recovery phrase) is stated in the message
 *   itself. Funds access is never blocked silently.
 *
 * Two calibration rules, both deliberate:
 * - Emulator cap: on an emulator the verdict never exceeds
 *   WARN. Emulator system images are userdebug builds that
 *   legitimately carry su and test-keys; treating the test
 *   environment as a tampered funds device would be a false
 *   verdict, and the emulator finding is still shown.
 * - The app's own debuggable flag is INFORMATION ONLY and
 *   never moves the verdict: the only build ever delivered to
 *   the user of this wallet is a debug APK, so counting it as
 *   tamper evidence would cry wolf on every screen forever.
 *   It is listed in Security settings so the fact is visible,
 *   not hidden.
 */
data class DeviceTrustSignals(
    val suBinaryFound: Boolean = false,
    val rootManagerFound: Boolean = false,
    val selinuxPermissive: Boolean = false,
    val testKeysBuild: Boolean = false,
    val emulator: Boolean = false,
    val debuggerAttached: Boolean = false,
    /** Info only — see the calibration note above. */
    val debuggableBuild: Boolean = false,
)

enum class DeviceTrustVerdict { OK, WARN, BLOCK_SIGNING }

data class DeviceTrustReport(
    val signals: DeviceTrustSignals,
    val verdict: DeviceTrustVerdict,
    /** One plain line per adverse signal, in display order. */
    val findings: List<String>,
    /** Info lines that never affect the verdict. */
    val info: List<String>,
)

object DeviceTrustPolicy {

    const val FINDING_SU: String =
        "Root access (an su binary) is present on this device."
    const val FINDING_ROOT_MANAGER: String =
        "A root manager app (such as Magisk or SuperSU) is installed."
    const val FINDING_SELINUX: String =
        "SELinux is permissive — the system sandbox that isolates apps is weakened."
    const val FINDING_TEST_KEYS: String =
        "This device is running a test-keys system build."
    const val FINDING_EMULATOR: String =
        "This device looks like an emulator, not physical hardware."
    const val FINDING_DEBUGGER: String =
        "A debugger is attached to the app right now."
    const val INFO_DEBUGGABLE: String =
        "This is a debug build of the app, not a store build."

    const val SETTINGS_OK_LINE: String =
        "No problems detected on this device."
    const val SETTINGS_WARN_LINE: String =
        "Warning — check the findings below before you sign."
    const val SETTINGS_BLOCK_LINE: String =
        "Signing is blocked on this device."
    const val SETTINGS_HOW_LINE: String =
        "Checks run on this device only, when the app starts and again before every " +
            "signature. Nothing about your device is sent anywhere."

    fun evaluate(signals: DeviceTrustSignals): DeviceTrustReport {
        val findings = buildList {
            if (signals.suBinaryFound) add(FINDING_SU)
            if (signals.rootManagerFound) add(FINDING_ROOT_MANAGER)
            if (signals.selinuxPermissive) add(FINDING_SELINUX)
            if (signals.testKeysBuild) add(FINDING_TEST_KEYS)
            if (signals.emulator) add(FINDING_EMULATOR)
            if (signals.debuggerAttached) add(FINDING_DEBUGGER)
        }
        val info = buildList {
            if (signals.debuggableBuild) add(INFO_DEBUGGABLE)
        }
        // The strongest tamper combination: root tooling the
        // user (or an attacker) can drive, or a weakened
        // sandbox together with any root path. Never on an
        // emulator (the cap above), where these signals are
        // properties of the test image itself.
        val strongTamper = !signals.emulator &&
            (
                (signals.suBinaryFound && signals.rootManagerFound) ||
                    (signals.selinuxPermissive && (signals.suBinaryFound || signals.rootManagerFound))
                )
        val verdict = when {
            strongTamper -> DeviceTrustVerdict.BLOCK_SIGNING
            findings.isNotEmpty() -> DeviceTrustVerdict.WARN
            else -> DeviceTrustVerdict.OK
        }
        return DeviceTrustReport(
            signals = signals,
            verdict = verdict,
            findings = findings,
            info = info,
        )
    }

    fun settingsHeadline(report: DeviceTrustReport): String = when (report.verdict) {
        DeviceTrustVerdict.OK -> SETTINGS_OK_LINE
        DeviceTrustVerdict.WARN -> SETTINGS_WARN_LINE
        DeviceTrustVerdict.BLOCK_SIGNING -> SETTINGS_BLOCK_LINE
    }

    /**
     * The signing-time banner: null when the verdict is OK
     * (reviews stay byte-for-byte the pre-S6 composition),
     * otherwise one line naming the first finding and where
     * the full list lives. Shown on the review surfaces; the
     * BLOCK verdict is additionally enforced by the signing
     * funnel itself.
     */
    fun signingBannerText(report: DeviceTrustReport): String? = when (report.verdict) {
        DeviceTrustVerdict.OK -> null
        DeviceTrustVerdict.WARN ->
            "Device warning: ${report.findings.firstOrNull().orEmpty()} " +
                "Details: Settings → Security & privacy → Device trust."
        DeviceTrustVerdict.BLOCK_SIGNING ->
            "Signing is blocked on this device: ${report.findings.firstOrNull().orEmpty()} " +
                "Details: Settings → Security & privacy → Device trust."
    }

    /** The refusal the signing funnel throws on BLOCK — the
     *  explanation travels with the refusal, and the recovery
     *  route is part of it. */
    fun blockMessage(action: String, report: DeviceTrustReport): String =
        "Signing is blocked on this device, so this wallet won't $action here. " +
            "Findings: ${report.findings.joinToString(" ")} " +
            "You can still view your wallet and receive. To sign again, restore this " +
            "wallet from its recovery phrase on an unmodified device."
}

/**
 * S6-2: thrown by the ViewModel's signing funnel when the
 * device-trust verdict is BLOCK_SIGNING — the device-side
 * sibling of WatchOnlyAccountException, with the explanation
 * (and the recovery route) in the message itself.
 */
class DeviceTrustBlockedException(action: String, report: DeviceTrustReport) :
    IllegalStateException(DeviceTrustPolicy.blockMessage(action, report))
