package com.bawa.wallet.ui

import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R

import androidx.activity.compose.BackHandler
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.bawa.wallet.qr.ScanRoute
import com.bawa.wallet.ui.icons.AppIcons
import com.bawa.wallet.ui.screens.ActivityScreen
import com.bawa.wallet.ui.screens.AddTokenScreen
import com.bawa.wallet.ui.screens.AssetDetailScreen
import com.bawa.wallet.ui.screens.NonEvmScreen
import com.bawa.wallet.ui.screens.OnboardingScreen
import com.bawa.wallet.ui.screens.AboutScreen
import com.bawa.wallet.ui.screens.AdditionalFeaturesScreen
import com.bawa.wallet.ui.screens.MoreScreen
import com.bawa.wallet.ui.screens.PortfolioScreen
import com.bawa.wallet.ui.screens.PortfolioSegment
import com.bawa.wallet.ui.screens.ReceiveScreen
import com.bawa.wallet.ui.screens.HouseDialog
import com.bawa.wallet.ui.screens.HousePrimaryButton
import com.bawa.wallet.ui.screens.HouseTextButton
import com.bawa.wallet.ui.screens.StepUpChallengeDialog
import com.bawa.wallet.ui.screens.ScanScreen
import com.bawa.wallet.ui.screens.SendScreen
import com.bawa.wallet.ui.screens.SettingsScreen
import com.bawa.wallet.ui.screens.SwapScreen
import com.bawa.wallet.ui.screens.UnlockScreen
import javax.crypto.Cipher

private enum class Tab { PORTFOLIO, SEND, SWAP, RECEIVE, SETTINGS, MORE, BROWSER }

/**
 * UI2-11 fix round 2: the Accounts overlay's saveable-state
 * key. A SaveableStateProvider key must be storable in a
 * Bundle; Destination.Accounts is a data object — neither
 * Serializable nor Parcelable — and keying the provider by
 * it crashed on first composition (re-verification record
 * in the UI2-11 branch file). The Settings branches key on
 * SettingsSubScreen entries, which are saveable as enum
 * constants; this destination has no enum form, so it keys
 * on this dedicated string instead. The value is the
 * destination's own name and is a persistence key: keep it
 * stable — renaming it would orphan drafts saved under the
 * old key (they would simply not restore, with no other
 * effect).
 */
private const val ACCOUNTS_FORM_STATE_KEY = "Accounts"

/**
 * V1: the visible destination inside MainScaffold, modelled as
 * one value so a single AnimatedContent transitions between tabs
 * and overlays alike. The priority order matches the state flags
 * exactly as the pre-V1 `when` did — first match wins.
 */
private sealed interface Destination {
    data class TabDest(val tab: Tab) : Destination
    data class Detail(val asset: AssetRow) : Destination
    data object Search : Destination
    data object AddToken : Destination
    data object Accounts : Destination

    /** G28: the contact pages (list / page / editor live inside
     *  the screen, the Activity pattern). */
    data object Contacts : Destination
    data object Approvals : Destination

    /** G29: the scoped DeFi positions screen. */
    data object Positions : Destination
    data object Defense : Destination
    data object Activity : Destination

    /** UPSTREAM-DATA Batch 1: the Licences screen — an
     *  AppRoot-level destination (the Defense precedent:
     *  it must NOT be a hub row or a SettingsSubScreen
     *  enum value — the hub inventory is pinned). */
    data object Licences : Destination

    /** DEEPTEST E: the About screen from More — an
     *  AppRoot overlay like Licences, so Licences opened
     *  from About stacks above it and back returns here. */
    data object About : Destination

    /** C2: Additional features > Mini features (from More). */
    data object AdditionalFeatures : Destination

    /** C3 NEW-A: explorer page, view-only in-app. */
    data class Explorer(val url: String) : Destination

    data object Discover : Destination

    data object Scan : Destination

    /** G15: a scanned BTC/SOL payment request, opened on that
     *  family's NonEvm detail with its fields locked. */
    data class NonEvmImport(
        val entry: WalletViewModel.NonEvmUi,
        val recipient: String,
        val amountText: String?,
        // RECHECK F3: BIP-21 label/message context.
        val label: String? = null,
        val message: String? = null,
    ) : Destination
}

/** G15: what a BTC/SOL scan asked for, before it is matched to
 *  the loaded NonEvm entry it will prefill. [amountText] is in
 *  the destination form's own denomination (decimal BTC / SOL). */
private data class ScannedNonEvmImport(
    val kind: String,
    val recipient: String,
    val amountText: String?,
    val label: String? = null,
    val message: String? = null,
)

/** Navigation depth for the shared-axis direction: tabs are 0, everything above them 1. */
private fun depthOf(destination: Destination): Int = when (destination) {
    is Destination.TabDest -> 0
    else -> 1
}

@Composable
fun AppRoot(
    vm: WalletViewModel,
    biometricAvailable: Boolean,
    onRequestBiometricCipher: (onCipher: (Cipher?) -> Unit) -> Unit,
    onRequestBiometricUnwrap: (onResult: (Cipher?, Int?) -> Unit) -> Unit,
    // BUGFIX B4b (OP-DEVICE-CIPHER): authenticated wrap cipher
    // for the legacy device-blob re-seal offer below.
    onRequestBiometricReseal: (onCipher: (Cipher?) -> Unit) -> Unit = { it(null) },
) {
    val gateState = vm.gate.collectAsState()
    val gate by gateState
    // Batch 13: reportFullyDrawn safe slice (batch-12 perf
    // gap). The predicate reads the State objects directly
    // so ReportDrawnWhen's snapshot observer sees the settle
    // flip; FullyDrawnPolicy owns the gate-aware decision
    // (unlock/onboarding report as drawn — password time is
    // not app time; a watch/unlocked Home reports once the
    // first refresh settles, success or honest failure).
    // This is also the done signal a future device-generated
    // baseline profile journey needs; no profile file is
    // hand-written here.
    val refreshingState = vm.refreshing.collectAsState()
    val lastRefreshAtState = vm.lastRefreshAt.collectAsState()
    val lastRefreshFailedState = vm.lastRefreshFailed.collectAsState()
    ReportDrawnWhen {
        FullyDrawnPolicy.shouldReport(
            gate = gateState.value,
            refreshing = refreshingState.value,
            refreshSettled = lastRefreshAtState.value != null ||
                lastRefreshFailedState.value,
        )
    }
    // PR-1 (plan 1.1b): a just-created wallet's ready step.
    // While the flag is set, the UNLOCKED branch below keeps
    // the onboarding composable (which opens on its READY
    // stage) instead of the scaffold.
    val readyStepPending by vm.readyStepPending.collectAsState()
    // Error-fix 2026-12-25: POST_NOTIFICATIONS was declared and
    // checked but never requested, so settle notifications could
    // never post on API 33+. Ask once, in context: wallet
    // unlocked with a transaction actually pending (the settle
    // observer announces its confirmation). Never cold, never
    // repeated — SettleNotificationPolicy owns the decision.
    val pendingCount by vm.pendingCount.collectAsState()
    val notificationContext = androidx.compose.ui.platform.LocalContext.current
    val notificationLauncher =
        androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
        ) { }
    LaunchedEffect(gate, pendingCount) {
        if (gate != Gate.UNLOCKED || pendingCount <= 0) return@LaunchedEffect
        val app = notificationContext.applicationContext
            as? com.bawa.wallet.WalletApplication ?: return@LaunchedEffect
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            notificationContext,
            android.Manifest.permission.POST_NOTIFICATIONS,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val asked = app.prefs.getBoolean(
            com.bawa.wallet.history.SettleNotificationPolicy.PERMISSION_ASKED_KEY,
            false,
        )
        if (
            com.bawa.wallet.history.SettleNotificationPolicy
                .shouldRequestPermission(
                    android.os.Build.VERSION.SDK_INT, granted, asked,
                )
        ) {
            app.prefs.edit().putBoolean(
                com.bawa.wallet.history.SettleNotificationPolicy
                    .PERMISSION_ASKED_KEY,
                true,
            ).apply()
            notificationLauncher.launch(
                android.Manifest.permission.POST_NOTIFICATIONS,
            )
        }
    }
    // VU4: the user's appearance choice, resolved against the
    // system setting here — the one place the theme is applied —
    // so the explicit choice wins app-wide, Unlock included.
    val appearanceMode by vm.appearanceMode.collectAsState()
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    // V1: the one read of the system animator-duration scale;
    // every transition in the app consults it via LocalAnimatorScale.
    val systemAnimatorScale = rememberAnimatorDurationScale()
    // R4 (gap #8): the in-app reduce-motion choice forces
    // scale 0; it can never override a system animations-off
    // back on (FeedbackPolicy.effectiveAnimatorScale).
    val reduceMotion by vm.reduceMotion.collectAsState()
    val animatorScale = FeedbackPolicy.effectiveAnimatorScale(systemAnimatorScale, reduceMotion)
    com.bawa.wallet.ui.theme.BawaWalletTheme(
        darkTheme = Appearance.resolveDark(appearanceMode, systemDark),
        nightTheme = Appearance.resolveNight(appearanceMode),
    ) {
        // CONNECT3H: the in-app browser's EIP-1193 session
        // reads the view model through this local; existing
        // browser call sites keep their shape.
        CompositionLocalProvider(
            LocalAnimatorScale provides animatorScale,
            com.bawa.wallet.dapp.LocalWalletViewModel provides vm,
            com.bawa.wallet.ui.LocalExplorerOpener provides
                { url: String -> vm.openExplorer(url) },
        ) {
            // CONNECT3H (auditor C C8): auto-lock flips the
            // gate without lockNow(), so browser storage is
            // cleared here on every transition to locked —
            // a locked wallet leaves no DApp state behind.
            LaunchedEffect(gate) {
                if (gate == Gate.LOCKED) {
                    com.bawa.wallet.ui.screens.clearInAppBrowserStorage()
                }
            }
            Surface(
                // Wave28: root surface ink explicit,
                // not library defaults.
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxSize(),
            ) {
                // Gate changes are phase changes (onboarding →
                // unlock → app), so they take the fade-through
                // pattern at content duration, like tab switches.
                // BH-301 exception: INTO the lock there is no
                // fade — a fade-through keeps the unlocked Home
                // composed (visible + in the hierarchy) while
                // Welcome back fades in over a locked vault.
                AnimatedContent(
                    targetState = gate,
                    transitionSpec = {
                        if (targetState == Gate.LOCKED) {
                            androidx.compose.animation.ContentTransform(
                                androidx.compose.animation.EnterTransition.None,
                                androidx.compose.animation.ExitTransition.None,
                            )
                        } else {
                            Motion.fadeThrough(animatorScale)
                        }
                    },
                    label = "gate",
                ) { g ->
                    when (g) {
                        Gate.NEEDS_WALLET -> GateFrame {
                            OnboardingScreen(vm, biometricAvailable, onRequestBiometricCipher)
                        }
                        Gate.LOCKED -> GateFrame {
                            UnlockScreen(vm, onRequestBiometricUnwrap)
                        }
                        // PR-1: the ready step is a continuation
                        // of onboarding past the gate flip — the
                        // vault exists and is unlocked, but the
                        // completion step (address + Fund) shows
                        // before the scaffold until the user
                        // takes one of its two exits.
                        Gate.UNLOCKED ->
                            if (readyStepPending) {
                                GateFrame {
                                    OnboardingScreen(vm, biometricAvailable, onRequestBiometricCipher)
                                }
                            } else {
                                MainScaffold(vm, biometricAvailable, onRequestBiometricReseal)
                            }
                        // GP-C (§3.2): the watch-only session —
                        // the same scaffold, entered without a
                        // vault. The watch selection drives the
                        // address and every signing funnel
                        // refuses (G31); no unlock is ever
                        // demanded for a vault that doesn't exist.
                        Gate.WATCH -> MainScaffold(vm, biometricAvailable, onRequestBiometricReseal)
                    }
                }
                // BH-004: pre-lock warning. A timed auto-lock
                // no longer lands without notice mid-task: this
                // banner appears ~15 s ahead; tapping anywhere
                // (or Stay unlocked) re-arms the timer.
                val lockWarningDeadline by vm.lockWarningDeadline.collectAsState()
                if (gate == Gate.UNLOCKED && lockWarningDeadline != null) {
                    Box(
                        modifier = Modifier.fillMaxSize()
                            .padding(horizontal = com.bawa.wallet.ui.theme.Spacing.lg)
                            .padding(bottom = com.bawa.wallet.ui.theme.Spacing.xxl * 3),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        com.bawa.wallet.ui.screens.HouseBanner(
                            text = "Locking soon — tap to stay unlocked.",
                            tone = com.bawa.wallet.ui.screens.HouseBannerTone.CAUTION,
                            actionLabel = "Stay unlocked",
                            actionTestTag = "lock-warning-stay",
                            testTag = "lock-warning",
                            onAction = { vm.onUserActivity() },
                        )
                    }
                }
                // PR-8: the step-up challenge, raised by the
                // signing funnel over whichever review is
                // showing. It renders only while a challenge
                // is in flight (the dialog itself returns
                // early on a null state), so every other app
                // state is exactly as shipped. Gated to the
                // unlocked gates: a challenge raised just
                // before an auto-lock waits, still raised,
                // behind the unlock — never above it.
                if (gate == Gate.UNLOCKED || gate == Gate.WATCH) {
                    StepUpChallengeDialog(vm, onRequestBiometricCipher)
                }
                // BUGFIX B4b (OP-DEVICE-CIPHER): one-tap re-seal
                // offer after a legacy device unlock. Later
                // keeps the old blob (still opens); Update runs
                // one more fingerprint check and re-seals.
                val resealPending by vm.deviceResealPending.collectAsState()
                if (gate == Gate.UNLOCKED && resealPending) {
                    HouseDialog(
                        onDismissRequest = { vm.dismissDeviceReseal() },
                        title = stringResource(R.string.approot_update_fingerprint_unlock),
                        text = {
                            Text(
                                "This wallet's fingerprint unlock uses an older " +
                                    "format. Update it now with one fingerprint check.",
                                // Wave25: dialog safety body
                                // explicit bodyMedium full ink.
                                style = androidx.compose.material3.MaterialTheme
                                    .typography.bodyMedium,
                                color = androidx.compose.material3.MaterialTheme
                                    .colorScheme.onSurface,
                            )
                        },
                        confirmButton = {
                            // B7 §38: filled confirm, text dismiss.
                            HousePrimaryButton(
                                label = stringResource(R.string.approot_update),
                                fillWidth = false,
                                onClick = {
                                    onRequestBiometricReseal { cipher ->
                                        if (cipher == null) {
                                            vm.discardPendingDeviceResealKey()
                                            vm.dismissDeviceReseal()
                                        } else {
                                            vm.resealDeviceWrap(cipher)
                                        }
                                    }
                                },
                            )
                        },
                        dismissButton = {
                            HouseTextButton(
                                label = stringResource(R.string.common_later),
                                onClick = { vm.dismissDeviceReseal() },
                            )
                        },
                    )
                }
            }
        }
    }
}

/**
 * BATCH14 B14-01: the gate screens (onboarding, unlock,
 * ready step) render outside MainScaffold, so they never
 * received its insets or its ContentMaxWidth cap: the bottom
 * CTA sat under the gesture/3-button navigation bar, a
 * landscape side cutout could overlap content, and on
 * foldable/tablet windows the doorway stretched full-width
 * while the app itself centred at 640dp. GateFrame is the
 * one wrapper: centred column capped like the scaffold,
 * navigation-bar + display-cutout insets on the horizontal
 * and bottom edges. The top edge stays unpadded — the
 * doorway hero is full-bleed behind the status bar by
 * design; the onboarding progress header pads itself.
 */
@Composable
private fun GateFrame(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier = Modifier
                .widthIn(
                    max = com.bawa.wallet.ui.theme
                        .SizeTokens.ContentMaxWidth,
                )
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.navigationBars
                        .union(WindowInsets.displayCutout)
                        .only(
                            WindowInsetsSides.Horizontal +
                                WindowInsetsSides.Bottom,
                        ),
                ),
        ) {
            content()
        }
    }
}

@Composable
private fun MainScaffold(
    vm: WalletViewModel,
    biometricAvailable: Boolean = false,
    onRequestBiometricReseal: (onCipher: (Cipher?) -> Unit) -> Unit = { it(null) },
) {
    // BH-004: restore the tab an auto-lock interrupted
    // (in-memory VM state; a cold start still opens Home).
    var tab by remember {
        mutableStateOf(
            Tab.entries.firstOrNull { it.name == vm.preservedNavTab }
                ?: Tab.PORTFOLIO,
        )
    }
    var portfolioSegment by remember { mutableStateOf(PortfolioSegment.ASSETS) }
    // Batch9: NFTs-from-More origin, so system Back returns
    // to More instead of exiting (NavPolicy rule).
    var nftsFromMore by remember { mutableStateOf(false) }
    var selectedAsset by remember { mutableStateOf<AssetRow?>(null) }
    var sendAsset by remember { mutableStateOf<AssetRow?>(vm.preservedSendAsset) }
    // S3: the asset a token page asked Receive for; null = the plain
    // tab receive (native on the chosen chain).
    var receiveAsset by remember { mutableStateOf<AssetRow?>(null) }
    // S7: the asset a token page asked Swap for; null = the plain
    // tab swap (From defaults to the first held asset).
    var swapAsset by remember { mutableStateOf<AssetRow?>(null) }
    var showScan by remember { mutableStateOf(false) }
    // RETEST10H VA-27: WebView open hides bottom nav.
    var webViewOpen by remember { mutableStateOf(false) }
    // G27: global search + the deep links its results produce.
    // Each deep link is consumed by its destination screen (the
    // manual route's own state), then cleared here.
    var showSearch by remember { mutableStateOf(false) }
    // BH-010: a token opened from Search backs to Search
    // (query saveable in GlobalSearch), not to Home.
    var detailReturnToSearch by remember { mutableStateOf(false) }
    var activityDeepLink by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var nftDeepLink by remember {
        mutableStateOf<Pair<com.bawa.wallet.chains.Chain, com.bawa.wallet.nft.NftItem>?>(null)
    }
    var discoverDeepLink by remember { mutableStateOf<String?>(null) }
    var settingsFocus by remember { mutableStateOf<String?>(null) }
    var addTokenPrefill by remember { mutableStateOf<Pair<Long?, String>?>(null) }
    // G15: a scanned BTC/SOL payment request awaiting its detail.
    var scannedNonEvm by remember { mutableStateOf<ScannedNonEvmImport?>(null) }
    val nonEvmEntries by vm.nonEvm.collectAsState()
    var showAddToken by remember { mutableStateOf(false) }
    var showAccounts by remember { mutableStateOf(false) }
    // G28: the contact pages overlay + the Settings row tap's
    // address deep link into one contact's page.
    var showContacts by remember { mutableStateOf(false) }
    var contactDeepLink by remember { mutableStateOf<String?>(null) }
    var showApprovals by remember { mutableStateOf(false) }
    // G29: the scoped DeFi positions overlay.
    var showPositions by remember { mutableStateOf(false) }
    // G5: the Defense System report overlay.
    var showDefense by remember { mutableStateOf(false) }
    // BH-209: whether the safety report was opened from
    // Security & privacy, so Back returns there instead of
    // skipping to the Settings hub.
    var defenseFromSettings by remember { mutableStateOf(false) }
    // BH-210: a Settings sub-screen hides the bottom nav,
    // like every other sub-screen/overlay.
    var settingsSubScreenOpen by remember { mutableStateOf(false) }
    // UPSTREAM-DATA Batch 1: the Licences screen overlay.
    var showLicences by remember { mutableStateOf(false) }
    // DEEPTEST E: the About screen overlay (from More).
    var showAbout by remember { mutableStateOf(false) }
    // C2: the Additional features overlay (from More).
    var showAdditionalFeatures by remember { mutableStateOf(false) }
    // C2: Mini features gating at the routing layer — off
    // closes deep state, not just entry rows.
    val miniFeatures by vm.miniFeatures.collectAsState()
    val positionsOn = MiniFeaturesPolicy.showPositions(miniFeatures)
    val nftsOn = MiniFeaturesPolicy.showNfts(miniFeatures)
    LaunchedEffect(positionsOn, nftsOn) {
        if (!positionsOn) showPositions = false
        if (!nftsOn) {
            if (portfolioSegment == PortfolioSegment.COLLECTIBLES) {
                portfolioSegment = PortfolioSegment.ASSETS
            }
            nftsFromMore = false
            nftDeepLink = null
        }
    }
    // U11: the wallet-level activity feed overlay.
    var showActivity by remember { mutableStateOf(false) }
    // G21: the Discover directory overlay.
    var showDiscover by remember { mutableStateOf(false) }

    // G31 / W4-15: a launcher shortcut's target, consumed once
    // here — this scaffold only composes after unlock, so a
    // shortcut tapped at the lock screen routes once the
    // wallet opens, never around the gate.
    LaunchedEffect(Unit) {
        when (vm.pendingShortcut) {
            "send" -> {
                sendAsset = null
                tab = Tab.SEND
            }
            "receive" -> {
                receiveAsset = null
                tab = Tab.RECEIVE
            }
            // MK-3: Swap joined the launcher shortcuts —
            // same post-unlock routing discipline as Send.
            "swap" -> {
                swapAsset = null
                tab = Tab.SWAP
            }
            "scan" -> showScan = true
        }
        vm.pendingShortcut = null
    }

    // BH-004: keep the preserved navigation current so a lock
    // at any moment re-unlocks onto this same screen.
    LaunchedEffect(tab, sendAsset) {
        vm.preservedNavTab = tab.name
        vm.preservedSendAsset = sendAsset
    }

    // UI2-11 fix round: the saveable-state holder for the
    // form drafts that live behind this scaffold's disposal
    // boundaries — the Accounts overlay below and, through
    // the parameter on SettingsScreen, the Settings
    // sub-screen switch. Bare rememberSaveable in those
    // forms did not survive disposal (VM-verified: a
    // leaving branch is disposed unsaved); the holder is
    // remembered here, one level above every switch that
    // disposes them, and its providers are what save a
    // leaving branch and restore it on re-entry. Only
    // rememberSaveable state is retained — the credential
    // forms are plain remember and still die with their
    // screens. The holder itself is saveable, so the
    // drafts also survive recreation; it is disposed with
    // this scaffold at the gate, so no draft outlives a
    // lock.
    val formStateHolder = rememberSaveableStateHolder()
    // BH-706/804: a bottom-nav tap must land on the tab
    // root even from an in-tab sub-screen (News search,
    // token/NFT detail) whose state lives inside the tab
    // composable. Bumping this epoch remounts tab content
    // on every nav tap, so no in-tab sub-state can swallow
    // the tap and leave the nav looking dead.
    var navEpoch by remember { mutableStateOf(0) }

    // V1: collapse the overlay flags + tab into the one visible
    // destination the AnimatedContent below transitions between.
    // Priority matches the pre-V1 `when` branch order exactly.
    val animatorScale = LocalAnimatorScale.current
    // SA-06: snapshot delegated state into local vals so the
    // routing branches below smart-cast instead of
    // force-unwrapping a var a recomposition could clear
    // (scanned recipient/amount are money-path data).
    val scanned = scannedNonEvm
    val scannedEntry = scanned?.let { s ->
        nonEvmEntries.firstOrNull { it.kind == s.kind }
    }
    val detailAsset = selectedAsset
    val explorerUrlState by vm.explorerUrl.collectAsState()
    // BH-S11: snapshot like scanned/detailAsset (SA-06) —
    // no force-unwrap of delegated state.
    val explorerUrl = explorerUrlState
    val destination: Destination = when {
        explorerUrl != null -> Destination.Explorer(explorerUrl)
        showSearch -> Destination.Search
        showAddToken -> Destination.AddToken
        showAccounts -> Destination.Accounts
        showContacts -> Destination.Contacts
        showApprovals -> Destination.Approvals
        showPositions && positionsOn -> Destination.Positions
        showDefense -> Destination.Defense
        showLicences -> Destination.Licences
        showAdditionalFeatures -> Destination.AdditionalFeatures
        showAbout -> Destination.About
        showActivity -> Destination.Activity
        showDiscover -> Destination.Discover
        showScan -> Destination.Scan
        scanned != null && scannedEntry != null ->
            Destination.NonEvmImport(
                entry = scannedEntry,
                recipient = scanned.recipient,
                amountText = scanned.amountText,
                label = scanned.label,
                message = scanned.message,
            )
        detailAsset != null && tab == Tab.PORTFOLIO -> Destination.Detail(detailAsset)
        else -> Destination.TabDest(tab)
    }

    // G8 (wave-4 V15): explicit system-back behaviour for every
    // AppRoot overlay — back dismisses the visible overlay (in
    // the destination's own priority order) instead of falling
    // through to whatever the activity would do. Tab-level
    // destinations keep the platform default.
    BackHandler(enabled = destination !is Destination.TabDest) {
        when (destination) {
            is Destination.Explorer -> vm.closeExplorer()
            Destination.Search -> showSearch = false
            Destination.AddToken -> {
                showAddToken = false
                addTokenPrefill = null
            }
            Destination.Accounts -> showAccounts = false
            Destination.Contacts -> {
                showContacts = false
                contactDeepLink = null
            }
            Destination.Approvals -> showApprovals = false
            Destination.Positions -> showPositions = false
            Destination.Defense -> {
                showDefense = false
                if (defenseFromSettings) {
                    settingsFocus = "privacy"
                    tab = Tab.SETTINGS
                }
            }
            Destination.Licences -> showLicences = false
            Destination.AdditionalFeatures -> showAdditionalFeatures = false
            Destination.About -> showAbout = false
            Destination.Activity -> {
                showActivity = false
                activityDeepLink = null
            }
            Destination.Discover -> {
                showDiscover = false
                discoverDeepLink = null
            }
            Destination.Scan -> showScan = false
            is Destination.NonEvmImport -> scannedNonEvm = null
            is Destination.Detail -> {
                selectedAsset = null
                if (detailReturnToSearch) {
                    detailReturnToSearch = false
                    showSearch = true
                }
            }
            is Destination.TabDest -> Unit
        }
    }

    // C1: Back from Browser/Send/Swap/More tab roots goes
    // Home, never exits the app (Phase B: Browser Back
    // exited). Registered before the NFT/Settings rules
    // below and before in-tab handlers, which compose later
    // and win first.
    BackHandler(
        enabled = destination is Destination.TabDest &&
            NavPolicy.tabBackReturnsHome(tab == Tab.PORTFOLIO),
    ) {
        nftsFromMore = false
        portfolioSegment = PortfolioSegment.ASSETS
        tab = Tab.PORTFOLIO
    }

    // Batch9: the Collectibles segment entered from More is
    // not a tab root for Back purposes — return to More.
    BackHandler(
        enabled = destination is Destination.TabDest &&
            tab == Tab.PORTFOLIO &&
            NavPolicy.nftBackReturnsToMore(
                nftsFromMore,
                portfolioSegment == PortfolioSegment.COLLECTIBLES,
            ),
    ) {
        nftsFromMore = false
        portfolioSegment = PortfolioSegment.ASSETS
        tab = Tab.MORE
    }

    // Batch11: the Settings hub is not a tab root for Back
    // purposes either — return to More, its parent (see
    // NavPolicy.settingsHubBackReturnsToMore). A sub-screen
    // BackHandler inside SettingsScreen composes later and
    // takes the first Back to the hub.
    BackHandler(
        enabled = destination is Destination.TabDest &&
            NavPolicy.settingsHubBackReturnsToMore(tab == Tab.SETTINGS),
    ) {
        tab = Tab.MORE
    }

    fun resetOverlays() {
        selectedAsset = null
        sendAsset = TabEntryPolicy.sendAssetOnPlainTabEntry(sendAsset)
        receiveAsset = null
        swapAsset = null
        showScan = false
        showAddToken = false
        showDefense = false
        showLicences = false
        showAbout = false
        showAdditionalFeatures = false
        showDiscover = false
        scannedNonEvm = null
        showSearch = false
        activityDeepLink = null
        nftDeepLink = null
        discoverDeepLink = null
        settingsFocus = null
        addTokenPrefill = null
        showContacts = false
        contactDeepLink = null
        showPositions = false
        showAccounts = false
        showApprovals = false
        showActivity = false
    }

    fun openNavSlot(slot: NavSlot) {
        nftsFromMore = false
        resetOverlays()
        navEpoch += 1
        when (slot) {
            NavSlot.HOME -> {
                portfolioSegment = PortfolioSegment.ASSETS
                tab = Tab.PORTFOLIO
            }
            NavSlot.SEND -> tab = Tab.SEND
            NavSlot.SWAP -> tab = Tab.SWAP
            NavSlot.BROWSER -> tab = Tab.BROWSER
            NavSlot.MORE -> tab = Tab.MORE
        }
    }

    Scaffold(
        // Wave32: shell ground/ink explicit, not library.
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        // BATCH14 B14-02: the Scaffold default insets
        // (systemBars) exclude the display cutout, so in
        // landscape a side notch/punch-hole could overlap
        // content. Union the cutout in; edge-to-edge
        // guidance is safeDrawing-style coverage for
        // content that must not be obscured.
        contentWindowInsets = WindowInsets.systemBars
            .union(WindowInsets.displayCutout),
        bottomBar = {
            // Makeover round 2: overlays own the thumb zone.
            // The tab bar renders on tab roots only, so its
            // highlight never lies on Activity/Approvals/etc.
            // and the overlay's primary action gets the space.
            // Every overlay carries its own Back affordance
            // (and the BackHandler above).
            if (destination is Destination.TabDest && !webViewOpen &&
                !(tab == Tab.SETTINGS && settingsSubScreenOpen)
            ) Surface(
                // Makeover IV F0: raised filled nav bar (shadow
                // wrapper; NavigationBar has no shadow param in
                // this M3), container selection pill,
                // ink labels.
                color = MaterialTheme.colorScheme.surface,
                // Wave28: nav surface content ink explicit.
                contentColor = MaterialTheme.colorScheme.onSurface,
                shadowElevation = com.bawa.wallet.ui.theme.Spacing.sm,
            ) {
            // BATCH14 B14-03: the bar's ground spans the
            // window, but its five slots cap to the content
            // column — at tablet width they otherwise drift
            // a thumb-span apart while content centres at
            // 640dp (AdaptiveLayoutPolicy.navBarWidthDp).
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
            // Anatomy package (VH-128): bar 80 -> 68dp
            // (NavBarHeight; glyph 26, label 13sp kept).
            // M3 NavigationBar fixes its own 80dp height,
            // so the bar is a plain Row of NavigationBarItems
            // on the same Surface ground; the system/IME/
            // cutout insets ride below the 68dp row exactly
            // as NavigationBar's windowInsets did (B14-02,
            // BH-706: bar stays above the keyboard).
            Row(
                modifier = Modifier
                    .widthIn(
                        max = com.bawa.wallet.ui.theme
                            .SizeTokens.ContentMaxWidth,
                    )
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.navigationBars
                            .union(WindowInsets.ime)
                            .union(
                                WindowInsets.displayCutout.only(
                                    WindowInsetsSides.Horizontal +
                                        WindowInsetsSides.Bottom,
                                ),
                            ),
                    )
                    .height(
                        com.bawa.wallet.ui.theme
                            .SizeTokens.NavBarHeight,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NavPolicy.items().forEach { slot ->
                    val selected = when (slot) {
                        NavSlot.HOME -> tab == Tab.PORTFOLIO && portfolioSegment == PortfolioSegment.ASSETS
                        NavSlot.BROWSER -> tab == Tab.BROWSER
                        NavSlot.SEND -> tab == Tab.SEND
                        NavSlot.SWAP -> tab == Tab.SWAP
                        NavSlot.MORE -> tab == Tab.MORE || tab == Tab.SETTINGS
                    }
                    NavigationBarItem(
                        modifier = Modifier.testTag(
                            when (slot) {
                                NavSlot.HOME -> "nav-home"
                                NavSlot.SEND -> "nav-send"
                                NavSlot.SWAP -> "nav-swap"
                                NavSlot.BROWSER -> "nav-browser"
                                NavSlot.MORE -> "nav-more"
                            },
                        ),
                        colors = NavigationBarItemDefaults.colors(
                            // Nav-icons (Bawa, 15 Dec 2026):
                            // the icon stays the SAME when
                            // selected — same glyph, same tint.
                            // Selection is shown only by the
                            // pill ground (primaryContainer)
                            // and the label emphasis below.
                            // Supersedes B7 §39 solid pill.
                            selectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            // Wave28: nav disabled ink explicit.
                            disabledIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            disabledTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                        selected = selected,
                        onClick = { openNavSlot(slot) },
                        icon = {
                            // One outline glyph per tab in
                            // both states; nothing swaps.
                            // The content description string
                            // is unchanged.
                            val icon = when (slot) {
                                NavSlot.HOME -> AppIcons.WalletOutline
                                NavSlot.SEND -> AppIcons.SendOutline
                                NavSlot.SWAP -> AppIcons.SwapOutline
                                NavSlot.BROWSER -> AppIcons.GlobeOutline
                                NavSlot.MORE -> AppIcons.MoreHorizOutline
                            }
                            // BH-S22: label Text already names
                            // the tab; icon CD would duplicate
                            // it ("Home, Home").
                            com.bawa.wallet.ui.screens.NavTabIcon(
                                icon = icon,
                                contentDescription = null,
                            )
                        },
                        label = {
                            // D5 large-font: one line, never
                            // mid-word wrap at font_scale 2.0.
                            // DEEPENING D1: damped label size
                            // (LabelScalePolicy) so the whole
                            // word fits instead of "Bro...".
                            Text(
                                stringResource(navLabelRes(slot)),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = androidx.compose.ui.unit.TextUnit(
                                        LabelScalePolicy.cappedSp(
                                            13f,
                                            androidx.compose.ui.platform
                                                .LocalDensity.current.fontScale,
                                            androidx.compose.ui.platform
                                                .LocalConfiguration.current
                                                .screenWidthDp,
                                        ),
                                        androidx.compose.ui.unit.TextUnitType.Sp,
                                    ),
                                    fontWeight = if (selected) {
                                        androidx.compose.ui.text.font.FontWeight.SemiBold
                                    } else {
                                        androidx.compose.ui.text.font.FontWeight.Medium
                                    },
                                ),
                                // Wave27: nav label explicit
                                // ink matching declared item
                                // colours (selected primary,
                                // unselected variant).
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme
                                        .onSurfaceVariant
                                },
                                maxLines = 1,
                                softWrap = false,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
            }
            }
        },
    ) { padding ->
        // VA-21: the ContentMaxWidth cap lives HERE, in the
        // root scaffold — it existed only on Home, so every
        // other screen stretched full-width on landscape /
        // tablet / foldable-open while Home centred at
        // 640dp. One centred column for all destinations;
        // the open WebView stays edge-to-edge (browser
        // containment pass), so the cap lifts while it is
        // up. Sheets/dialogs are separate windows, uncapped
        // by construction. Bottom-nav ground stays
        // full-width; its slots cap to this column (B14-03).
        Box(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
        Box(
            // widthIn OUTSIDE fillMaxSize: the cap bounds
            // the constraints fillMaxSize then fills.
            modifier = Modifier
                .widthIn(
                    max = if (webViewOpen) {
                        Dp.Unspecified
                    } else {
                        com.bawa.wallet.ui.theme.SizeTokens.ContentMaxWidth
                    },
                )
                .fillMaxSize(),
        ) {
            // DEEP-FIX (DL-056): the ONE GlobalSearch wiring.
            // Both doors — the full-screen destination and the
            // home search popup (P-C1) — render this body; only
            // the close operation differs (the destination
            // clears showSearch, the popup runs its own close),
            // and it is the single parameter. Before this
            // extraction the wiring existed twice, kept in sync
            // by a MAINTENANCE comment alone.
            val searchContent: @Composable (closeSearch: () -> Unit) -> Unit =
                { closeSearch ->
            com.bawa.wallet.ui.screens.GlobalSearchScreen(
                vm = vm,
                onBack = closeSearch,
                onOpenAsset = { row ->
                    detailReturnToSearch = true
                    closeSearch()
                    selectedAsset = row
                    tab = Tab.PORTFOLIO
                },
                onOpenNonEvm = { entry ->
                    vm.pendingNonEvmKind = entry.kind
                    vm.pendingNonEvmMint = entry.mint
                    closeSearch()
                    tab = Tab.PORTFOLIO
                },
                onOpenMarketCandidate = { candidate ->
                    // BH-504: held/registry candidates open
                    // the token page (decimals known, never
                    // guessed); the rest keep the Add Token
                    // door (on-chain metadata + screening).
                    val detail = GlobalSearchPolicy.marketDetailRow(
                        candidate, vm.assets.value,
                    )
                    if (detail != null) {
                        detailReturnToSearch = true
                        closeSearch()
                        selectedAsset = detail
                        tab = Tab.PORTFOLIO
                    } else {
                        addTokenPrefill = candidate.chainId to candidate.contract
                        closeSearch()
                        showAddToken = true
                    }
                },
                onPasteAddToken = { contract ->
                    addTokenPrefill = null to contract
                    closeSearch()
                    showAddToken = true
                },
                onPasteAddMint = { mint ->
                    // Batch 1: mint paste -> Add Token Solana
                    // flow (sentinel chain -2).
                    addTokenPrefill =
                        com.bawa.wallet.tokens.TokenRepository
                            .SOLANA_CHAIN_ID to mint
                    closeSearch()
                    showAddToken = true
                },
                onOpenActivity = { chainId, hash ->
                    activityDeepLink = chainId to hash
                    closeSearch()
                    showActivity = true
                },
                onOpenContact = { entry ->
                    // A contact result starts the manual
                    // send to them: the recipient prefilled
                    // and editable, no chain inherited
                    // (the G15 bare-address rule).
                    vm.pendingScanned =
                        com.bawa.wallet.qr.PaymentRequest(
                            chainId = com.bawa.wallet.chains.Chain.ETHEREUM.chainId,
                            recipient = entry.address,
                            chainSpecified = false,
                        )
                    sendAsset = null
                    closeSearch()
                    tab = Tab.SEND
                },
                onOpenAccount = {
                    closeSearch()
                    showAccounts = true
                },
                onOpenCollectible = { chain, item ->
                    // C2: no collectible deep link while NFTs off.
                    if (nftsOn) nftDeepLink = chain to item
                    closeSearch()
                    tab = Tab.PORTFOLIO
                },
                onOpenDapp = { entry ->
                    discoverDeepLink = entry.id
                    closeSearch()
                    showDiscover = true
                },
                onAction = { action ->
                    closeSearch()
                    when (val route = action.route) {
                        GlobalSearchPolicy.ActionRoute.Approvals ->
                            showApprovals = true
                        GlobalSearchPolicy.ActionRoute.Discover ->
                            showDiscover = true
                        GlobalSearchPolicy.ActionRoute.Defense -> {
                            defenseFromSettings = false
                            showDefense = true
                        }
                        GlobalSearchPolicy.ActionRoute.Activity ->
                            showActivity = true
                        GlobalSearchPolicy.ActionRoute.Accounts ->
                            showAccounts = true
                        GlobalSearchPolicy.ActionRoute.AddToken ->
                            showAddToken = true
                        GlobalSearchPolicy.ActionRoute.Scan ->
                            showScan = true
                        is GlobalSearchPolicy.ActionRoute.SettingsSection -> {
                            settingsFocus = route.key
                            tab = Tab.SETTINGS
                        }
                    }
                },
                onAddToken = {
                    closeSearch()
                    showAddToken = true
                },
            )
                }

            // V1: tab ↔ tab is a lateral move (fade-through);
            // anything involving an overlay is forward/back
            // navigation (shared-axis vertical, direction from
            // navigation depth). All specs come from Motion and
            // consult the system animator scale — reduced motion
            // collapses both patterns to an instant cut.
            // BH-706/804: keyed by nav epoch (above).
            key(navEpoch) {
            AnimatedContent(
                targetState = destination,
                transitionSpec = {
                    if (initialState is Destination.TabDest && targetState is Destination.TabDest) {
                        Motion.fadeThrough(animatorScale)
                    } else {
                        Motion.sharedAxis(
                            animatorScale,
                            forward = depthOf(targetState) >= depthOf(initialState),
                        )
                    }
                },
                modifier = Modifier.fillMaxSize(),
                label = "destination",
            ) { dest ->
                when (dest) {
                    Destination.Search -> searchContent { showSearch = false }

                    Destination.AddToken -> AddTokenScreen(
                        vm = vm,
                        onBack = { showAddToken = false; addTokenPrefill = null },
                        onDone = {
                            // BH-004: a completed add clears
                            // its draft; Back keeps it.
                            vm.preservedAddTokenContract = ""
                            vm.preservedAddTokenChainIndex = null
                            showAddToken = false; addTokenPrefill = null
                        },
                        initialChainId = addTokenPrefill?.first,
                        initialContract = addTokenPrefill?.second ?: "",
                    )

                    Destination.Accounts -> formStateHolder.SaveableStateProvider(ACCOUNTS_FORM_STATE_KEY) {
                        com.bawa.wallet.ui.screens.AccountsScreen(
                            vm = vm,
                            onBack = { showAccounts = false },
                        )
                    }

                    Destination.Contacts -> com.bawa.wallet.ui.screens.ContactsScreen(
                        vm = vm,
                        onBack = { showContacts = false; contactDeepLink = null },
                        onSendToAddress = { address, chainId ->
                            // The contact page's Send is the
                            // manual send to that address: the
                            // recipient prefilled and editable
                            // through pendingScanned (the G27
                            // contact route's own mechanism). A
                            // chain-scoped address names its
                            // chain; an unscoped one inherits
                            // none (the G15 bare-address rule).
                            vm.pendingScanned =
                                com.bawa.wallet.qr.PaymentRequest(
                                    chainId = chainId
                                        ?: com.bawa.wallet.chains.Chain.ETHEREUM.chainId,
                                    recipient = address,
                                    chainSpecified = chainId != null,
                                )
                            sendAsset = null
                            showContacts = false
                            contactDeepLink = null
                            tab = Tab.SEND
                        },
                        onOpenActivityEntry = { chainId, hash ->
                            activityDeepLink = chainId to hash
                            showContacts = false
                            contactDeepLink = null
                            showActivity = true
                        },
                        initialAddress = contactDeepLink,
                    )


                    Destination.Discover -> com.bawa.wallet.ui.screens.DiscoverScreen(
                        newsEnabled = MiniFeaturesPolicy.showNews(miniFeatures),
                        onBack = { showDiscover = false; discoverDeepLink = null },
                        onScan = { showDiscover = false; discoverDeepLink = null; showScan = true },
                        initialDappId = discoverDeepLink,
                        onWebViewOpenChange = { webViewOpen = it },
                    )

                    Destination.Approvals -> com.bawa.wallet.ui.screens.ApprovalsScreen(
                        vm = vm,
                        onBack = { showApprovals = false },
                    )

                    Destination.Positions -> com.bawa.wallet.ui.screens.PositionsScreen(
                        vm = vm,
                        onBack = { showPositions = false },
                    )

                    Destination.Defense -> com.bawa.wallet.ui.screens.DefenseScreen(
                        vm = vm,
                        onBack = {
                            showDefense = false
                            if (defenseFromSettings) {
                                settingsFocus = "privacy"
                                tab = Tab.SETTINGS
                            }
                        },
                        onApprovals = {
                            showDefense = false
                            showApprovals = true
                        },
                    )

                    Destination.Licences -> com.bawa.wallet.ui.screens.LicencesScreen(
                        onBack = { showLicences = false },
                    )

                    Destination.About -> AboutScreen(
                        onBack = { showAbout = false },
                        // Reuse the existing Security &
                        // privacy sub-screen via its focus
                        // route — no second copy of it.
                        onSecurity = {
                            showAbout = false
                            settingsFocus = "privacy"
                            tab = Tab.SETTINGS
                        },
                        // Stacks above About (destination
                        // priority), so back returns here.
                        onLicences = { showLicences = true },
                    )

                    is Destination.Explorer ->
                        com.bawa.wallet.ui.screens.InAppBrowserScreen(
                            title = androidx.compose.ui.res.stringResource(
                                com.bawa.wallet.R.string.portfolio_explorer,
                            ),
                            url = explorerUrl.orEmpty(),
                            viewOnlyNote = null,
                            onBack = { vm.closeExplorer() },
                            // View-only: no provider on explorer
                            // pages (auditor C C5 stands).
                            enableProvider = false,
                        )

                    Destination.AdditionalFeatures -> AdditionalFeaturesScreen(
                        vm = vm,
                        onBack = { showAdditionalFeatures = false },
                    )

                    Destination.Activity -> ActivityScreen(
                        vm = vm,
                        onBack = { showActivity = false; activityDeepLink = null },
                        initialSelection = activityDeepLink,
                        onInitialSelectionConsumed = { activityDeepLink = null },
                        // GP-A (§3.23): the empty scene's Receive
                        // action — the plain tab receive, the
                        // token page's own route (line above).
                        onReceive = {
                            showActivity = false
                            activityDeepLink = null
                            receiveAsset = null
                            tab = Tab.RECEIVE
                        },
                    )

                    Destination.Scan -> ScanScreen(
                        onScanned = { request ->
                            vm.pendingScanned = request
                            showScan = false
                            sendAsset = null
                            tab = Tab.SEND
                        },
                        onNonEvmRequest = { route ->
                            showScan = false
                            scannedNonEvm = when (route) {
                                is ScanRoute.Bitcoin -> ScannedNonEvmImport(
                                    kind = "BTC",
                                    recipient = route.address,
                                    // The BTC form denominates in decimal
                                    // BTC; the route carries exact sats.
                                    amountText = route.amountSats?.let {
                                        java.math.BigDecimal(it).movePointLeft(8)
                                            .stripTrailingZeros().toPlainString()
                                    },
                                    label = route.label,
                                    message = route.message,
                                )
                                is ScanRoute.SolanaPay -> ScannedNonEvmImport(
                                    kind = "SOL",
                                    recipient = route.recipient,
                                    // A Solana Pay amount for an SPL token is
                                    // in token units, not SOL — it is NOT
                                    // prefilled into the native-SOL form
                                    // (that would re-denominate it silently).
                                    amountText = if (route.splToken == null) route.amountText else null,
                                )
                                // RECHECK F2: payment links and
                                // bare addresses for the other
                                // chains open that chain's send
                                // form, fields locked as every
                                // import is.
                                is ScanRoute.NonEvm -> ScannedNonEvmImport(
                                    kind = route.kind,
                                    recipient = route.address,
                                    amountText = route.amountText,
                                    label = route.label,
                                    message = route.message,
                                )
                                else -> null
                            }
                        },
                        onBack = { showScan = false },
                    )

                    is Destination.NonEvmImport -> NonEvmScreen(
                        vm = vm,
                        item = dest.entry,
                        onBack = { scannedNonEvm = null },
                        initialRecipient = dest.recipient,
                        initialAmountText = dest.amountText,
                        importedLocked = true,
                        importedLabel = dest.label,
                        importedMessage = dest.message,
                    )

                    is Destination.Detail -> {
                        val asset = dest.asset
                        LaunchedEffect(asset) { vm.loadHistory(asset.chain) }
                        AssetDetailScreen(
                            vm = vm,
                            asset = asset,
                            onBack = {
                                selectedAsset = null
                                if (detailReturnToSearch) {
                                    detailReturnToSearch = false
                                    showSearch = true
                                }
                            },
                            onSendAsset = { sendAsset = TabEntryPolicy.sendAssetOnTokenPageEntry(it); tab = Tab.SEND },
                            onReceive = { receiveAsset = asset; tab = Tab.RECEIVE },
                            onSwapAsset = { swapAsset = it; tab = Tab.SWAP },
                            onSeeAllActivity = { showActivity = true },
                            // PR-3: the grouped page's network
                            // switcher swaps the detail
                            // destination to the tapped variant.
                            onSelectVariant = { selectedAsset = it },
                        )
                    }

                    is Destination.TabDest -> when (dest.tab) {
                        Tab.PORTFOLIO -> PortfolioScreen(
                            vm = vm,
                            onAssetClick = { detailReturnToSearch = false; selectedAsset = it },
                            onSend = { sendAsset = null; tab = Tab.SEND },
                            onSwap = { swapAsset = null; tab = Tab.SWAP },
                            onReceive = { receiveAsset = null; tab = Tab.RECEIVE },
                            // Batch 2: unified-detail actions
                            // preselect the exact chain member,
                            // as the token page's actions do.
                            onSendAsset = { sendAsset = TabEntryPolicy.sendAssetOnTokenPageEntry(it); tab = Tab.SEND },
                            onReceiveAsset = { receiveAsset = it; tab = Tab.RECEIVE },
                            onSwapAsset = { swapAsset = it; tab = Tab.SWAP },
                            onScan = { showScan = true },
                            onAddToken = { showAddToken = true },
                            onAccounts = { showAccounts = true },
                            onActivity = { showActivity = true },
                            onApprovals = { showApprovals = true },
                            onPositions = { if (positionsOn) showPositions = true },
                            onDapps = { showDiscover = true },
                            // Q1: the backup reminder's action
                            // lands on the sub-screen that holds
                            // the completion flow — the shipped
                            // focus route for the recovery phrase
                            // ("recovery-phrase" → SECURITY).
                            onBackupNow = {
                                settingsFocus = "recovery-phrase"
                                tab = Tab.SETTINGS
                            },
                            onSearch = { showSearch = true },
                            onMore = { nftsFromMore = false; resetOverlays(); tab = Tab.MORE },
                            segment = portfolioSegment,
                            onSegmentChange = {
                                // A hand-tapped segment is Home-
                                // entered, whatever came before.
                                nftsFromMore = false
                                portfolioSegment = it
                            },
                            nftDeepLink = nftDeepLink,
                            onNftDeepLinkConsumed = { nftDeepLink = null },
                            // POLISH-1 / P-C1: the search popup
                            // renders the ONE shared search
                            // wiring (DL-056) with its own close
                            // in place of the destination’s
                            // showSearch clear.
                            searchOverlay = { close -> searchContent(close) },
                            onWebViewOpenChange = { webViewOpen = it },
                        )

                        Tab.SEND -> SendScreen(
                            vm = vm,
                            initialAsset = sendAsset,
                            onBack = { tab = Tab.PORTFOLIO },
                            onScanRequest = { showScan = true },
                            onAddNote = { showActivity = true },
                            onDefense = {
                                defenseFromSettings = false
                                showDefense = true
                            },
                            // QA2-007: hosted as a tab root —
                            // no "← Back" on the root.
                            isTabRoot = true,
                        )

                        Tab.SWAP -> SwapScreen(
                            vm,
                            onBack = { tab = Tab.PORTFOLIO },
                            preselectedAsset = swapAsset,
                            isTabRoot = true,
                            onReceiveAsset = { receiveAsset = it; tab = Tab.RECEIVE },
                        )
                        Tab.RECEIVE -> ReceiveScreen(vm, onBack = { tab = Tab.PORTFOLIO }, preselectedAsset = receiveAsset, isTabRoot = receiveAsset == null)
                        Tab.BROWSER -> com.bawa.wallet.ui.screens.DiscoverScreen(
                            newsEnabled = MiniFeaturesPolicy.showNews(miniFeatures),
                            onBack = null,
                            onScan = { showScan = true },
                            onWebViewOpenChange = { webViewOpen = it },
                        )
                        Tab.MORE -> MoreScreen(
                            vm = vm,
                            onReceive = { resetOverlays(); receiveAsset = null; tab = Tab.RECEIVE },
                            onScan = { resetOverlays(); showScan = true },
                            onActivity = { resetOverlays(); showActivity = true },
                            onDapps = { resetOverlays(); showDiscover = true },
                            onNfts = {
                                if (nftsOn) {
                                    resetOverlays()
                                    nftsFromMore = true
                                    portfolioSegment = PortfolioSegment.COLLECTIBLES
                                    tab = Tab.PORTFOLIO
                                }
                            },
                            onPositions = {
                                if (positionsOn) {
                                    resetOverlays(); showPositions = true
                                }
                            },
                            onAccounts = { resetOverlays(); showAccounts = true },
                            onContacts = { resetOverlays(); showContacts = true },
                            onApprovals = { resetOverlays(); showApprovals = true },
                            onSettings = { resetOverlays(); tab = Tab.SETTINGS },
                            onAbout = { resetOverlays(); showAbout = true },
                            onAdditionalFeatures = {
                                resetOverlays(); showAdditionalFeatures = true
                            },
                        )
                        Tab.SETTINGS -> SettingsScreen(
                            vm = vm,
                            onBack = { tab = Tab.PORTFOLIO },
                            // QA2-007: hosted as a tab root —
                            // the hub renders no "← Back".
                            isTabRoot = true,
                            onApprovals = { showApprovals = true },
                            onDefense = {
                                defenseFromSettings = true
                                showDefense = true
                            },
                            onLicences = { showLicences = true },
                            onDiscover = { showDiscover = true },
                            onContacts = { showContacts = true },
                            onOpenContact = { address ->
                                contactDeepLink = address
                                showContacts = true
                            },
                            onAccounts = { showAccounts = true },
                            focusSection = settingsFocus,
                            onFocusConsumed = { settingsFocus = null },
                            saveableStateHolder = formStateHolder,
                            biometricAvailable = biometricAvailable,
                            onRequestBiometricReseal = onRequestBiometricReseal,
                            onSubScreenOpenChange = { settingsSubScreenOpen = it },
                        )
                    }
                }
            }
            } // key(navEpoch)
        }
        } // VA-21 centred column
    }
}

/** CMP-06/R16: nav labels are resources, not enum names. */
private fun navLabelRes(slot: NavSlot): Int = when (slot) {
    NavSlot.HOME -> R.string.nav_home
    NavSlot.SEND -> R.string.nav_send
    NavSlot.SWAP -> R.string.nav_swap
    NavSlot.BROWSER -> R.string.nav_browser
    NavSlot.MORE -> R.string.nav_more
}
