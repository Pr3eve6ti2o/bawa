package com.bawa.wallet.ui

/**
 * S6-1 (programme step 6, reference backlog R11): screenshot and
 * screen-recording blocking — the single policy point that
 * decides which surfaces carry FLAG_SECURE.
 *
 * Evidence for the decision (research-scallop/SCALLOP-DEEP-
 * TEARDOWN.md §plugins): reference ships the `no_screenshot`
 * plugin — the FLAG_SECURE equivalent, deliberately chosen —
 * as an app-wide posture, not a per-screen garnish. Our own
 * history agrees: B12 set FLAG_SECURE on the single window in
 * MainActivity and it has been app-wide ever since; B17 added
 * the educational screenshot-attempt warning on top (see
 * ScreenshotDetection.kt). This policy formalises that shipped
 * behaviour into one tested decision point instead of a lone
 * setFlags call — the flag is NOT newly introduced here, and
 * no surface loses it.
 *
 * Why app-wide and not sensitive-only: the app is a single
 * activity with one window; a per-destination flag would have
 * to toggle as navigation changes, and every toggle gap is a
 * frame where a phrase, a review or a balance can be captured
 * (including by the recents thumbnail and by other apps'
 * screen recording). The closed surface set below is total —
 * a future surface is secure by construction, not by someone
 * remembering to flag it.
 *
 * The honest user consequence, stated in Security settings
 * (SETTINGS_LINE): the user cannot screenshot or record ANY
 * screen of this wallet, including the Receive QR. That is
 * the reference posture too. The mitigations that already ship:
 * Receive offers the address as copyable/shareable text, and
 * instrumented tests capture via captureToImage(), which
 * renders the composition directly and is unaffected by
 * FLAG_SECURE.
 */
enum class AppSurface {
    /** Create / import / recovery-phrase backup and reveal. */
    ONBOARDING,

    /** The unlock gate (password / biometric). */
    UNLOCK,

    /** Every signed-in wallet screen. */
    WALLET,

    /** Sheets, dialogs and takeovers over any of the above. */
    OVERLAY,
}

object ScreenProtectionPolicy {

    /** Every surface in the closed set is secure-flagged. */
    fun flagSecure(surface: AppSurface): Boolean = when (surface) {
        AppSurface.ONBOARDING,
        AppSurface.UNLOCK,
        AppSurface.WALLET,
        AppSurface.OVERLAY -> true
    }

    /** The whole-app decision MainActivity applies at window
     *  creation: the single window hosts every surface above,
     *  so the window is flagged iff every surface is. Pinned
     *  by test — if a future surface ever opts out, this
     *  function must stop being a constant first. */
    fun windowFlagSecure(): Boolean =
        AppSurface.entries.all { flagSecure(it) }

    /** The statement Security settings shows for this control.
     *  It is a statement, not a toggle: there is no off. */
    const val SETTINGS_LINE: String =
        "Screenshots and screen recording are blocked on every screen of this wallet, " +
            "including the recovery phrase and signing reviews. This can't be turned off. " +
            "To share your receive address, copy it or use Share on the Receive screen instead of a screenshot."
}
