package com.bawa.wallet.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import com.bawa.wallet.ui.theme.DepthColors
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import com.bawa.wallet.ui.theme.asDisplay
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.bawa.wallet.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.ui.ClipboardGuard
import com.bawa.wallet.ui.Haptics
import com.bawa.wallet.ui.HouseField
import com.bawa.wallet.ui.LocalAnimatorScale
import com.bawa.wallet.ui.theme.BrandColors
import com.bawa.wallet.ui.Motion
import com.bawa.wallet.ui.OnboardStage
import com.bawa.wallet.ui.OnboardingFlow
import com.bawa.wallet.ui.PassphrasePolicy
import com.bawa.wallet.ui.QuizPolicy
import com.bawa.wallet.ui.QuizSession
import com.bawa.wallet.ui.RevealLatchPolicy
import com.bawa.wallet.ui.StaggeredWordsText
import com.bawa.wallet.ui.rememberHapticPerformer
import com.bawa.wallet.ui.WalletViewModel
import javax.crypto.Cipher
import kotlinx.coroutines.delay
import com.bawa.wallet.ui.theme.Spacing
import com.bawa.wallet.ui.theme.AlphaTokens
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.icons.AppIcons


/** B2 doorway icon disc: one species for choice/consequence
 *  rows. Decorative — the row title carries the meaning. */
@Composable
internal fun DoorwayIcon(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    // Anatomy: grey squircle tile, ink glyph — the
    // HouseMenuDisc species on the flat grey ground.
    HouseMenuDisc(
        icon = icon,
        discColor = MaterialTheme.colorScheme.surfaceVariant,
        tinted = false,
    )
}

/** Fill short forms, but let the content grow past the viewport before
 *  clipping any controls. Weighted artwork only takes the space left over. */
@Composable
internal fun DoorwayScroll(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight),
            content = content,
        )
    }
}

/** The shared wallet mark and wordmark for Welcome, Unlock and Ready. */
@Composable
internal fun DoorwayHero(
    title: String,
    mascotSize: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        // Anatomy loop 5: full-bleed hero field —
        // expands past the doorway page margin.
        modifier = modifier.fillMaxWidth()
            .layout { measurable, constraints ->
                val extra = Spacing.lg.roundToPx() * 2
                val placeable = measurable.measure(
                    constraints.copy(
                        minWidth = constraints.maxWidth + extra,
                        maxWidth = constraints.maxWidth + extra,
                    ),
                )
                layout(constraints.maxWidth, placeable.height) {
                    placeable.place(-extra / 2, 0)
                }
            }
            .background(
                // VA-09: same dark brand ground on Welcome,
                // Unlock and Ready (all DoorwayHero), and the
                // gradient fades into the page ground at the
                // foot — no hard horizontal cut to the sheet.
                Brush.verticalGradient(
                    0.0f to DepthColors.PageDark,
                    0.45f to DepthColors.PageDark,
                    0.72f to BrandColors.HeroMid,
                    0.88f to BrandColors.HeroEnd,
                    1.0f to MaterialTheme.colorScheme.background,
                ),
                // Anatomy loop 3: square field, not an
                // inset rounded card.
                androidx.compose.ui.graphics.RectangleShape,
            )
            .padding(start = Spacing.xl, end = Spacing.xl, top = Spacing.sm, bottom = Spacing.xxl),
        contentAlignment = Alignment.Center,
    ) {
        // Size the wordmark first: a wrapped heading must never compete with
        // the wallet mark for the bottom of a short hero. Ready is in a scroll view.
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val type = MaterialTheme.typography
        // Batch-2+3 review: subtract the hero's xl horizontal
        // padding — measuring against the unpadded width
        // overestimates room by 48dp and mispredicts wrapping.
        val width = (constraints.maxWidth -
            with(density) { (Spacing.xl * 2).roundToPx() }).coerceAtLeast(0)
        val style = remember(title, type, width, maxHeight, measurer) {
            val sizes = if (maxHeight < SizeTokens.MascotSmall) {
                listOf(type.titleLarge)
            } else {
                listOf(type.headlineLarge, type.headlineMedium, type.titleLarge)
            }
            sizes.firstOrNull {
                measurer.measure(title, style = it.asDisplay(), softWrap = false).size.width <= width
            } ?: sizes.last()
        }.asDisplay().copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        val titleHeight = with(density) {
            measurer.measure(title, style, constraints = androidx.compose.ui.unit.Constraints(maxWidth = width))
                .size.height.toDp()
        }
        // Batch-2+3 review: never return an empty gradient
        // slab — the title (and its heading semantics) always
        // renders, even when the hero is squeezed below one
        // title line (short landscape, keyboard up, large
        // font). The wallet mark steps aside first; the title alone
        // degrades, nothing vanishes.
        // BATCH14 B14-05: room must also subtract the hero's
        // own vertical padding (top sm + bottom xxl = 40dp);
        // without it the mark+title column overflowed a
        // short landscape hero and the title's descenders
        // clipped at the gradient foot
        // (batch14-landscape-gate).
        val room = maxHeight - titleHeight - Spacing.lg -
            Spacing.sm - Spacing.xxl
        val face = minOf(mascotSize, maxHeight * 0.60f, maxWidth * 0.85f, room)
        // Wave30: Box ground content ink explicit.
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides com.bawa.wallet.ui.theme.OverlayColors.OnBrand,
        ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // B14-05: with padding honestly subtracted, a
            // landscape hero's room lands ~50-70dp — under the
            // 72dp empty-art floor the mark vanished and
            // left an empty gradient slab
            // (batch14-fix-landscape-gate). A 48dp mark
            // still reads; below that the title alone stands.
            if (face >= SizeTokens.TouchTarget) {
                AnimatedMascot(face)
                Spacer(Modifier.height(Spacing.lg))
            }
            StaggeredWordsText(
                text = title,
                style = style,
                color = com.bawa.wallet.ui.theme.OverlayColors.OnBrand,
                modifier = Modifier.semantics { heading() },
            )
        }
        }
    }
}

@Composable
private fun WelcomeChoices(
    error: String?,
    onCreate: (Int) -> Unit,
    onImport: () -> Unit,
    onWatch: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(top = Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        error?.let { HouseBanner(it, tone = HouseBannerTone.DANGER) }
        // BH-020: phrase length is a visible choice, 24 default.
        var wordCount by remember { mutableStateOf(24) }
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            modifier = Modifier.fillMaxWidth(),
        ) {
            HouseSelectChip(
                label = stringResource(R.string.onboarding_words_24),
                selected = wordCount == 24,
                testTag = "welcome-words-24",
            ) { wordCount = 24 }
            HouseSelectChip(
                label = stringResource(R.string.onboarding_words_12),
                selected = wordCount == 12,
                testTag = "welcome-words-12",
            ) { wordCount = 12 }
        }
        HousePrimaryButton(
            label = stringResource(R.string.onboarding_create_new_wallet),
            onClick = { onCreate(wordCount) },
        )
        HouseSecondaryButton(
            label = stringResource(R.string.onboarding_import_recovery_phrase),
            modifier = Modifier.fillMaxWidth(),
            onClick = onImport,
        )
        // Watch is a separate, view-only route, not a third wallet button.
        Surface(
            onClick = onWatch,
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.tertiaryContainer,
            // Wave29: watch doorway surface content ink explicit.
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.fillMaxWidth().testTag("welcome-watch") // Wave40: watch doorway align
                .semantics { role = Role.Button },
        ) {
            Row(
                verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md),
            ) {
                DoorwayIcon(AppIcons.Eye)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(
                        stringResource(R.string.onboarding_watch_an_address),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        // Wave40: watch title identity uncapped.
                        maxLines = Int.MAX_VALUE,
                    )
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.background,
                        // Wave29: view-only badge surface content ink explicit.
                        contentColor = MaterialTheme.colorScheme.onBackground,
                    ) {
                        Text(
                            stringResource(R.string.onboarding_view_only_cant_send),
                            // Wave23: view-only safety fact
                            // bodyMedium, not badge small print.
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            // Wave40: view-only badge disclosure uncapped.
                            maxLines = Int.MAX_VALUE,
                            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.xs),
                        )
                    }
                }
                Icon(
                    AppIcons.ChevronRightOutline,
                    // the external model audit: decorative — title/badge/Button role carry it.
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(SizeTokens.GlyphSmall),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    vm: WalletViewModel,
    biometricAvailable: Boolean,
    onRequestBiometricCipher: (onCipher: (Cipher?) -> Unit) -> Unit,
) {
    // PR-1 (plan 1.1b): when this composable is (re)created
    // by AppRoot for a just-created wallet — the gate flipped
    // to UNLOCKED but the ready step is still pending — it
    // opens on the READY stage; a fresh doorway composition
    // (no vault) opens on WELCOME as before.
    var step by remember {
        mutableStateOf(
            if (vm.readyStepPending.value) OnboardStage.READY else OnboardStage.WELCOME,
        )
    }
    var mnemonic by remember { mutableStateOf("") }
    var imported by remember { mutableStateOf("") }
    // BUGFIX B2 (CORE-025/103): the optional extra word
    // (BIP39 passphrase), held above the step switch like the
    // phrase itself — plain remember, never saved state: it
    // is key material and must not ride process-death
    // restoration. Reset whenever a fresh create/import
    // journey starts from Welcome.
    var extraWord by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    // GP-C (§3.2): the watch stage's form state — held here,
    // above the step switch, in rememberSaveable like the
    // Accounts form's (the fields hold only a public address
    // and a label; a watch form never holds key material).
    var watchInput by rememberSaveable { mutableStateOf("") }
    var watchName by rememberSaveable { mutableStateOf("") }
    // B0-CRASH-HARDENING: plain create/import failure words
    // (key library, saved-but-locked, creation failed).
    val lifecycleError by vm.lifecycleError.collectAsState()
    val lifecycleBusy by vm.lifecycleBusy.collectAsState()
    val watchAccounts by vm.watchAccounts.collectAsState()
    val watchMessage by vm.watchMessage.collectAsState()
    // G31a (D12): whether the create path produced this journey
    // — the password step only carries a "Step 4 of 4" count
    // when it did (OnboardingFlow.progressFor).
    var createPath by remember { mutableStateOf(false) }
    // Q1 (Bawa, 7 Dec 2026): the create journey postponed
    // its backup — set at the backup-intro step's "Remind me
    // later", cleared by walking the backup for real. It is
    // the one input the password step adds to createWallet's
    // record when the journey skipped the quiz; the import
    // path never sets it.
    var backupDeferred by remember { mutableStateOf(false) }
    // RP1F (RP1-3): the quiz session is dealt once per
    // generated phrase and held HERE, above the step switch,
    // so "Back to words" and back resumes the same quiz —
    // same slots, same chips, correct picks still in place.
    // A new phrase (a new create tap) deals a fresh session.
    val quizSession = remember(mnemonic) {
        if (mnemonic.isBlank()) null else QuizSession.create(mnemonic.split(" "))
    }
    val animatorScale = LocalAnimatorScale.current

    // Step 4 round 2 robustness: system Back mid-journey
    // walks one stage back (the in-app arrows' mapping),
    // never exits the app from Import/Create. Welcome
    // and Ready keep the platform default.
    // C3 W1-04: leaving import/create for Welcome clears
    // the phrase material — it must not sit plain on
    // re-entry. Back within the journey keeps it.
    // BH-020: discarding a typed phrase asks first.
    var confirmDiscardImport by remember { mutableStateOf(false) }
    fun abandonToWelcome() {
        imported = ""
        mnemonic = ""
        extraWord = ""
        error = null
        backupDeferred = false
        step = OnboardStage.WELCOME
    }
    fun requestAbandonImport() {
        if (com.bawa.wallet.ui.BatchGPolicy
                .importBackNeedsConfirm(imported)
        ) {
            confirmDiscardImport = true
        } else {
            abandonToWelcome()
        }
    }
    androidx.activity.compose.BackHandler(
        enabled = step != OnboardStage.WELCOME &&
            step != OnboardStage.READY,
    ) {
        when (step) {
            OnboardStage.IMPORT -> {
                requestAbandonImport()
                return@BackHandler
            }
            OnboardStage.BACKUP_INTRO -> {
                abandonToWelcome()
                return@BackHandler
            }
            else -> Unit
        }
        step = when (step) {
            OnboardStage.WATCH -> OnboardStage.WELCOME
            OnboardStage.BACKUP_INTRO -> OnboardStage.WELCOME
            OnboardStage.BACKUP -> OnboardStage.BACKUP_INTRO
            OnboardStage.QUIZ -> OnboardStage.BACKUP
            OnboardStage.IMPORT -> OnboardStage.WELCOME
            OnboardStage.PASSWORD -> when {
                backupDeferred -> OnboardStage.BACKUP_INTRO
                createPath -> OnboardStage.QUIZ
                else -> OnboardStage.IMPORT
            }
            else -> OnboardStage.WELCOME
        }
    }

    // MAKEOVER III B2 doorway scaffold: page margin 16, the
    // stage owns the full height (choices/CTA in thumb reach,
    // no dead lower half), keyboard lifts the pinned CTA.
    Column(
        modifier = Modifier.fillMaxSize()
            .imePadding()
            .padding(Spacing.lg),
        verticalArrangement = Arrangement.Top,
    ) {
        OnboardingProgressHeader(step = step, createPath = createPath)
        AnimatedContent(
            targetState = step,
            modifier = Modifier.weight(1f),
            transitionSpec = {
                Motion.sharedAxis(animatorScale, OnboardingFlow.isForward(initialState, targetState))
            },
            label = "onboarding-step",
        ) { animatedStep ->
        Column(modifier = Modifier.fillMaxSize()) {
        when (animatedStep) {
            OnboardStage.WELCOME -> {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    // Anatomy package (VH-601/602): hero field
                    // 66% -> 52% of height, mark 256 -> 192;
                    // choices fit below without scroll. Roomy
                    // gate counts the choices block (chip +
                    // buttons + watch card ~= 4 menu rows).
                    val roomy = maxHeight * 0.48f >= SizeTokens.RowMinHeight * 4 + Spacing.lg &&
                        LocalDensity.current.fontScale <= 1f && lifecycleError == null
                    Column(Modifier.fillMaxSize()) {
                        DoorwayHero(
                            title = stringResource(R.string.app_name),
                            mascotSize = SizeTokens.HeroMarkWelcome,
                            modifier = if (roomy) Modifier.fillMaxHeight(0.52f) else Modifier.weight(1f),
                        )
                        if (roomy) Spacer(Modifier.weight(1f))
                        WelcomeChoices(
                            error = lifecycleError,
                            onCreate = { words ->
                                // B0: null = the key library couldn't
                                // run; lifecycleError above says so in
                                // plain words and we stay on Welcome.
                                val created = vm.newMnemonic(
                                    if (words == 12) 128 else 256,
                                )
                                if (created != null) {
                                    createPath = true
                                    extraWord = ""
                                    mnemonic = created
                                    step = OnboardStage.BACKUP_INTRO
                                }
                            },
                            onImport = {
                                // B2 loop2: reset path so Import shows
                                // its Step 1 of 2 even after a create
                                // journey was backed out of.
                                createPath = false
                                extraWord = ""
                                step = OnboardStage.IMPORT
                            },
                            onWatch = { step = OnboardStage.WATCH },
                        )
                    }
                }
            }

            OnboardStage.WATCH -> {
                // Batch-2+3 review: top bar pinned outside the
                // scroll region — Back never leaves the viewport.
                HouseTopBar(
                    title = stringResource(R.string.onboarding_watch_an_address),
                    // ClickTour W1: no progress header on this
                    // stage, so the bar clears the status bar
                    // itself (same dead-back defect as Unlock
                    // recovery on 0.10.37).
                    modifier = Modifier.statusBarsPadding(),
                    wrapTitle = true,
                    onBack = { step = OnboardStage.WELCOME },
                )
                DoorwayScroll(Modifier.weight(1f)) {
                    Spacer(Modifier.height(Spacing.md))
                    HouseBanner(stringResource(R.string.onboarding_view_only_no_keys))
                    Spacer(Modifier.height(Spacing.xl))
                    if (watchAccounts.isNotEmpty()) {
                        HouseGroupCard(
                            contentPadding = PaddingValues(
                                horizontal = Spacing.lg, vertical = Spacing.xs,
                            ),
                        ) {
                            watchAccounts.forEachIndexed { index, watch ->
                                HouseRow(
                                    title = stringResource(R.string.onboarding_watch_name, watch.name),
                                    titleMaxLines = Int.MAX_VALUE, // Wave20: row identity title uncapped, row grows
                                    leading = { DoorwayIcon(AppIcons.Eye) },
                                    chevron = true,
                                    showDivider = index < watchAccounts.lastIndex,
                                    testTag = "watch-resume-${watch.id}",
                                    onClick = { vm.resumeWatchSession(watch.id) },
                                )
                            }
                        }
                        Spacer(Modifier.height(Spacing.xl))
                    }
                    BoxWithConstraints(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        // Anatomy (VH-601): watch disc 140 -> 112.
                        val mark = minOf(SizeTokens.HeroMarkWatch, maxHeight)
                        if (mark >= SizeTokens.EmptyArtSmall) {
                            // Colour-richness (batch-2+3 minor):
                            // tinted disc behind the wallet mark, as before.
                            Box(
                                modifier = Modifier.size(mark)
                                    .background(
                                        MaterialTheme.colorScheme.tertiaryContainer,
                                        CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Mascot(mark * 0.66f)
                            }
                        }
                    }
                    Spacer(Modifier.height(Spacing.lg))
                    HouseGroupCard(
                        contentPadding = PaddingValues(
                            horizontal = Spacing.lg, vertical = Spacing.lg,
                        ),
                    ) {
                        WatchAddFormContent(
                            input = watchInput,
                            name = watchName,
                            message = watchMessage,
                            onInputChange = { watchInput = it; vm.clearWatchMessage() },
                            onNameChange = { watchName = it; vm.clearWatchMessage() },
                            onAdd = { vm.addWatchAccount(watchInput, watchName) },
                            showSubmit = false,
                        )
                    }
                }
                Spacer(Modifier.height(Spacing.md))
                HousePrimaryButton(
                    label = stringResource(R.string.onboarding_watch_this_address),
                    blockerLabel = stringResource(R.string.onboarding_enter_address),
                    enabled = watchInput.isNotBlank(),
                    testTag = "watch-add",
                    onClick = { vm.addWatchAccount(watchInput, watchName) },
                )
            }

            OnboardStage.BACKUP_INTRO -> {
                BackupIntroContent(
                    onContinue = {
                        backupDeferred = false
                        step = OnboardStage.BACKUP
                    },
                    // Q1: postponement is chosen here, at the
                    // step that explains the stakes — before
                    // the phrase is ever shown. The journey
                    // goes straight to the password step; the
                    // vault records the deferral, and the
                    // reminder ladder (BackupReminderPolicy)
                    // owns what happens until the backup is
                    // completed from Settings.
                    onDefer = {
                        backupDeferred = true
                        step = OnboardStage.PASSWORD
                    },
                    onBack = { abandonToWelcome() },
                )
            }

            OnboardStage.BACKUP -> {
                // C3 W1-03: ack + CTA pinned; words scroll.
                Column(
                    modifier = Modifier.fillMaxSize()
                        .navigationBarsPadding(),
                ) {
                BackupContent(
                    words = mnemonic.split(" "),
                    onContinue = { step = OnboardStage.QUIZ },
                    onBack = { step = OnboardStage.BACKUP_INTRO },
                    pinnedFooter = true,
                )
                }
            }

            OnboardStage.QUIZ -> {
                // quizSession is non-null here: the create
                // path only reaches QUIZ with a phrase dealt.
                val session = quizSession
                if (session != null) {
                    Column(
                        modifier = Modifier.fillMaxSize()
                            .navigationBarsPadding(),
                    ) {
                    QuizContent(
                        words = mnemonic.split(" "),
                        session = session,
                        onPassed = { step = OnboardStage.PASSWORD },
                        onBack = { step = OnboardStage.BACKUP },
                        pinnedFooter = true,
                    )
                    }
                }
            }

            OnboardStage.IMPORT -> {
                // B2 §3 Import: top bar, live word count chip,
                // field + extra word in scroll, Continue pinned.
                // Batch-2+3 review: top bar pinned outside the scroll region.
                HouseTopBar(
                    title = stringResource(R.string.onboarding_import_wallet),
                    wrapTitle = true,
                    onBack = { requestAbandonImport() },
                )
                if (confirmDiscardImport) {
                    HouseDialog(
                        onDismissRequest = { confirmDiscardImport = false },
                        title = stringResource(R.string.onboarding_discard_phrase),
                        text = {
                            Text(
                                stringResource(R.string.onboarding_discard_phrase_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        },
                        confirmButton = {
                            HousePrimaryButton(
                                label = stringResource(R.string.onboarding_discard),
                                fillWidth = false,
                                testTag = "import-discard-confirm",
                                onClick = {
                                    confirmDiscardImport = false
                                    abandonToWelcome()
                                },
                            )
                        },
                        dismissButton = {
                            HouseTextButton(
                                label = stringResource(R.string.common_cancel),
                                testTag = "import-discard-cancel",
                                onClick = { confirmDiscardImport = false },
                            )
                        },
                    )
                }
                Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    Spacer(Modifier.height(Spacing.md))
                    HouseField(
                        value = imported,
                        // BH-602: any edit clears the last
                        // diagnosis — it described the old text,
                        // and must never call a corrected phrase
                        // wrong while Continue works.
                        onValueChange = { imported = it; error = null },
                        label = stringResource(R.string.onboarding_recovery_phrase),
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 8, // Step 4: taller field fills middle; warning pinned below
                        error = error,
                        reserveSupportingSlot = true,
                    )
                    val wordCount = imported.trim()
                        .split(Regex("\\s+")).count { it.isNotEmpty() }
                    Row(
                        verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
                        // D5 a11y: count announces as it changes.
                        modifier = Modifier.semantics(mergeDescendants = true) {
                            liveRegion = LiveRegionMode.Polite
                        },
                    ) {
                        HouseStatusPill(
                            text = pluralStringResource(R.plurals.onboarding_word_count, wordCount, wordCount),
                            tone = if (wordCount in com.bawa.wallet.ui.MnemonicDiagnoser.VALID_LENGTHS) {
                                ChipTone.OK
                            } else {
                                ChipTone.NEUTRAL
                            },
                            // Wave21: word-count status wraps whole.
                            wrapLabel = true,
                        )
                        Spacer(Modifier.width(Spacing.sm))
                        // BH-020: counts are helper text; Paste is
                        // one tap (clipboard read only on tap).
                        Text(
                            com.bawa.wallet.ui.BatchGPolicy
                                .IMPORT_WORD_COUNTS_HINT,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        val clipboard = androidx.compose.ui.platform
                            .LocalClipboardManager.current
                        HouseTextButton(
                            label = stringResource(R.string.onboarding_paste),
                            testTag = "import-paste",
                            onClick = {
                                clipboard.getText()?.text
                                    ?.takeIf { it.isNotBlank() }
                                    ?.let {
                                        imported = it.trim()
                                        error = null
                                    }
                            },
                        )
                    }
                    // MAKEOVER IV B2: entered words as numbered
                    // filled chips — the count made visible,
                    // validation state in the pill above.
                    val enteredWords = imported.trim()
                        .split(Regex("\\s+")).filter { it.isNotEmpty() }
                    if (enteredWords.isNotEmpty()) {
                        Spacer(Modifier.height(Spacing.md))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            enteredWords.forEachIndexed { index, word ->
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = if (wordCount in com.bawa.wallet.ui.MnemonicDiagnoser.VALID_LENGTHS) {
                                        MaterialTheme.colorScheme.primary
                                            .copy(alpha = AlphaTokens.TintSoft)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    // Wave29: seed chip surface content ink explicit.
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                ) {
                                    // Wave14: entered seed words
                                    // are identity, body strength.
                                    Text(
                                        "${index + 1}. $word",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(
                                            horizontal = Spacing.sm,
                                            vertical = Spacing.xs,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(Spacing.md))
                    ExtraWordSection(
                        value = extraWord,
                        onValueChange = { extraWord = it },
                        line = if (PassphrasePolicy.needsNfkdWarning(extraWord)) {
                            PassphrasePolicy.NFKD_LINE
                        } else {
                            PassphrasePolicy.IMPORT_LINE
                        },
                        confirmValue = null,
                        onConfirmChange = {},
                        error = null,
                    )
                }
                Spacer(Modifier.height(Spacing.md))
                // Step 4: warning verbatim, pinned just above
                // the CTA it guards (was mid-scroll over void).
                HouseBanner(
                    stringResource(R.string.onboarding_anyone_with_words),
                    tone = HouseBannerTone.CAUTION,
                )
                Spacer(Modifier.height(Spacing.md))
                // Step 3: Continue reads disabled until the
                // count can pass (was solid at 0 words);
                // diagnosis still runs on tap at 12/24.
                val cleanedImport = com.bawa.wallet.ui.MnemonicDiagnoser.normalize(imported)
                val importWordCount = cleanedImport.split(" ").count { it.isNotEmpty() }
                HousePrimaryButton(
                    label = stringResource(R.string.onboarding_continue),
                    blockerLabel = com.bawa.wallet.ui.BatchGPolicy
                        .importCtaBlocker(
                            importWordCount,
                            com.bawa.wallet.ui.MnemonicDiagnoser
                                .VALID_LENGTHS,
                        ) ?: stringResource(R.string.onboarding_continue),
                    enabled = importWordCount in com.bawa.wallet.ui.MnemonicDiagnoser.VALID_LENGTHS,
                    onClick = {
                        val cleaned = cleanedImport
                        // B17: per-word diagnosis instead of a flat "invalid".
                        val diagnosis = vm.diagnoseMnemonic(cleaned)
                        if (diagnosis == com.bawa.wallet.ui.MnemonicDiagnosis.Valid) {
                            error = null
                            createPath = false
                            mnemonic = cleaned
                            step = OnboardStage.PASSWORD
                        } else {
                            error = com.bawa.wallet.ui.MnemonicDiagnoser.message(diagnosis)
                        }
                    },
                )
            }

            OnboardStage.PASSWORD -> {
                // Bawa 14 Dec 2026: no "Extra word
                // (advanced)" on Set a password. The extra
                // word remains on Import (existing
                // passphrase wallets restore there) and in
                // the engine/vault; a wallet created here
                // never carries one.
                PasswordSetup(
                    // BH-604: the import journey's final button
                    // says Restore, never Create.
                    createPath = createPath,
                    externalError = lifecycleError,
                    busy = lifecycleBusy,
                    biometricAvailable = biometricAvailable,
                    onRequestBiometricCipher = onRequestBiometricCipher,
                    onDone = { password, cipher ->
                        vm.createWalletAsync(
                            mnemonic,
                            password,
                            cipher,
                            if (createPath) {
                                com.bawa.wallet.vault.WalletOrigin.CREATED
                            } else {
                                com.bawa.wallet.vault.WalletOrigin.IMPORTED
                            },
                            backupDeferred = backupDeferred,
                            passphrase = if (createPath) "" else PassphrasePolicy.normalizeNfkd(extraWord),
                        ) { }
                    },
                    onBack = {
                        step = when {
                            backupDeferred -> OnboardStage.BACKUP_INTRO
                            createPath -> OnboardStage.QUIZ
                            else -> OnboardStage.IMPORT
                        }
                    },
                )
            }

            OnboardStage.READY -> {
                // The headline follows the vault's own origin
                // record, not this composition's createPath:
                // AppRoot recomposes this screen fresh after
                // the gate flip, where createPath has reset —
                // the VM's record has not.
                val origin by vm.walletOrigin.collectAsState()
                ReadyContent(
                    imported = origin == com.bawa.wallet.vault.WalletOrigin.IMPORTED,
                    vm = vm,
                )
            }
        }
        }
        }
    }
}

/**
 * BUGFIX B2 (CORE-025/103): the extra-word section — one
 * folded row ("Extra word (advanced)") that opens to the
 * plain-words warning and a masked field. Folded by default
 * so the ordinary create/import journey is unchanged; the
 * warning is never folded once the section is open.
 * [confirmValue] non-null adds the type-it-again field
 * (create path only).
 */
@Composable
fun ExtraWordSection(
    value: String,
    onValueChange: (String) -> Unit,
    line: String,
    confirmValue: String?,
    onConfirmChange: (String) -> Unit,
    error: String?,
) {
    HouseDetailsExpander(
        title = PassphrasePolicy.SECTION_TITLE,
        testTag = "extra-word-section",
        initiallyExpanded = value.isNotEmpty() || error != null,
    ) {
        Text(
            line,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(Spacing.md))
        HouseField(
            value = value,
            onValueChange = onValueChange,
            label = PassphrasePolicy.FIELD_LABEL,
            visualTransformation = PasswordVisualTransformation(),
            passwordField = true,
            modifier = Modifier.fillMaxWidth().testTag("extra-word-field"),
        )
        if (confirmValue != null && value.isNotEmpty()) {
            Spacer(Modifier.height(Spacing.md))
            HouseField(
                value = confirmValue,
                onValueChange = onConfirmChange,
                label = PassphrasePolicy.CONFIRM_LABEL,
                visualTransformation = PasswordVisualTransformation(),
                passwordField = true,
                error = error,
                modifier = Modifier.fillMaxWidth()
                    .testTag("extra-word-confirm"),
            )
        } else if (error != null) {
            Spacer(Modifier.height(Spacing.sm))
            Text(
                error,
                // Wave25: bare error bodyMedium.
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(Spacing.sm))
    }
}

/**
 * PR-1 (plan 1.1b): the ready step — onboarding no longer
 * ends at vault creation. One idea per the onboarding rule
 * (headline + one supporting line + content + one primary
 * at 52 dp): the wallet exists, here is its address, and
 * the first useful act is funding it. Receive is the
 * primary; Skip sits beside it and lands on Portfolio.
 * There is deliberately no Back: the corridor back to the
 * quiz/password steps belongs to the pre-creation journey
 * (RP1F) — the vault this step completes already exists,
 * and both exits are forward. No promotional content: the
 * step sells nothing, it finishes the setup.
 *
 * The address comes from the ViewModel (afterUnlock built
 * the accounts before the gate flipped), rendered as the
 * grouped AddressBlock — the one way addresses are shown
 * in flows; its tap opens the address sheet (QR + Copy).
 */
@Composable
private fun ReadyContent(imported: Boolean, vm: WalletViewModel) {
    val address by vm.address.collectAsState()
    val backupVerifiedAtMs by vm.backupVerifiedAtMs.collectAsState()
    // B2 §5 Ready: face + verdict, address card, checklist
    // group card, Receive pinned low, Skip + Advanced quiet.
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
        ) {
            // MAKEOVER IV B2: verdict on the brand hero.
            DoorwayHero(
                title = if (imported) stringResource(R.string.onboarding_wallet_restored) else stringResource(R.string.onboarding_wallet_ready),
                // Anatomy (VH-601): Ready mark 192 -> 144.
                mascotSize = SizeTokens.HeroMarkReady,
            )
            Spacer(Modifier.height(Spacing.xl))
            HouseSectionLabel(stringResource(R.string.onboarding_your_address))
            Spacer(Modifier.height(Spacing.sm))
            val shownAddress = address
            if (shownAddress != null) {
                AddressBlock(address = shownAddress, testTag = "ready-address")
                Spacer(Modifier.height(Spacing.sm))
                // Wave14: funding-source note full ink.
                Text(
                    stringResource(R.string.onboarding_send_funds_from),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(Spacing.xl))
            HouseGroupCard(
                modifier = Modifier.testTag("ready-checklist"),
                contentPadding = PaddingValues(
                    horizontal = Spacing.lg, vertical = Spacing.xs,
                ),
            ) {
                val items = OnboardingFlow.checklist(imported, backupVerifiedAtMs > 0)
                items.forEachIndexed { index, item ->
                    HouseRow(
                        title = item.label,
                        titleMaxLines = Int.MAX_VALUE,
                        leading = {
                            Box(
                                modifier = Modifier.size(SizeTokens.IconDisc)
                                    .background(
                                        if (item.done) {
                                            com.bawa.wallet.ui.theme.successColor()
                                                .copy(alpha = AlphaTokens.Tint)
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                                .copy(alpha = AlphaTokens.TintSoft)
                                        },
                                        CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    if (item.done) {
                                        AppIcons.CheckOutline
                                    } else {
                                        AppIcons.ChevronRightOutline
                                    },
                                    contentDescription = if (item.done) stringResource(R.string.onboarding_done) else stringResource(R.string.onboarding_next),
                                    tint = if (item.done) {
                                        com.bawa.wallet.ui.theme.successColor()
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    modifier = Modifier.size(SizeTokens.GlyphSmall),
                                )
                            }
                        },
                        showDivider = index < items.lastIndex,
                    )
                }
            }
            Spacer(Modifier.height(Spacing.md))
            // IMPORTEDB8 (WB #16): optional Advanced RPC step,
            // collapsed; same verified save path as Settings.
            var advancedOpen by remember { mutableStateOf(false) }
            HouseTextButton(
                label = if (advancedOpen) stringResource(R.string.onboarding_hide_advanced) else stringResource(R.string.onboarding_advanced),
                testTag = "ready-advanced",
                onClick = { advancedOpen = !advancedOpen },
            )
            if (advancedOpen) {
                val overrides by vm.rpcOverrides.collectAsState()
                val message by vm.rpcOverrideMessage.collectAsState()
                var chain by remember {
                    mutableStateOf(com.bawa.wallet.chains.Chain.ETHEREUM)
                }
                var chainMenuOpen by remember { mutableStateOf(false) }
                // Wave14: endpoint trust note full ink.
                Text(
                    stringResource(R.string.onboarding_endpoint_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(Spacing.sm))
                Box {
                    HouseSecondaryButton(
                        label = stringResource(R.string.onboarding_network_name, chain.name),
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "ready-rpc-chain",
                        onClick = { chainMenuOpen = true },
                    )
                    HouseMenu(
                        expanded = chainMenuOpen,
                        onDismissRequest = { chainMenuOpen = false },
                    ) {
                        com.bawa.wallet.chains.Chain.BUILT_INS.forEach { candidate ->
                            HouseMenuItem(
                                text = {
                                    // Wave25: chain menu identity
                                    // bodyMedium full ink.
                                    Text(
                                        candidate.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                },
                                onClick = { chain = candidate; chainMenuOpen = false },
                            
            /* Wave26: menu full ink */ strongColors = true,
)
                        }
                    }
                }
                Spacer(Modifier.height(Spacing.sm))
                RpcOverrideEditor(vm, chain, overrides[chain.chainId])
                message?.let {
                    Spacer(Modifier.height(Spacing.sm))
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.primary,
                        // Wave14: RPC result message body strength.
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        Spacer(Modifier.height(Spacing.md))
        HousePrimaryButton(
            label = stringResource(R.string.common_receive),
            testTag = "ready-receive",
            onClick = { vm.finishReadyStep(openReceive = true) },
        )
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            HouseTextButton(
                label = stringResource(R.string.onboarding_skip),
                testTag = "ready-skip",
                onClick = { vm.finishReadyStep(openReceive = false) },
            )
        }
    }
}

/**
 * G31a (D12): the onboarding progress header — extracted so
 * the harness can render it without a wallet. Renders nothing
 * for steps outside the counted create path (the policy's
 * call). The bar's fill animates between steps on V1's content
 * tier; at animator scale 0 the fill snaps (Motion.effectiveMs
 * collapses the tween to 0 ms).
 */
@Composable
fun OnboardingProgressHeader(step: OnboardStage, createPath: Boolean) {
    val progress = OnboardingFlow.progressFor(step, createPath) ?: return
    // B2: segmented progress (Phoenix initwallet pattern) —
    // one segment per step, filled to the current step; the
    // count stays as text for screen readers and glance.
    // BATCH14 B14-01: the gate renders edge-to-edge outside
    // the scaffold; the header (unlike the full-bleed hero)
    // must clear the status bar / cutout.
    Column(modifier = Modifier.statusBarsPadding()) {
        Row(
            verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                stringResource(R.string.onboarding_step_of, progress.first, progress.second),
                // Wave22: progress identity bodyMedium.
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                // Wave40: progress identity uncapped.
                maxLines = Int.MAX_VALUE,
                modifier = Modifier.testTag("onboarding-progress-label"),
            )
            Spacer(Modifier.weight(1f))
            Text(
                when (step) {
                    OnboardStage.BACKUP_INTRO -> stringResource(R.string.onboarding_stage_backup)
                    OnboardStage.BACKUP -> stringResource(R.string.onboarding_stage_words)
                    OnboardStage.QUIZ -> stringResource(R.string.onboarding_stage_check)
                    OnboardStage.IMPORT -> stringResource(R.string.onboarding_stage_phrase)
                    else -> stringResource(R.string.onboarding_stage_password)
                },
                // Wave22: stage identity bodyMedium.
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                // Wave40: progress step/stage align; stage uncapped.
                maxLines = Int.MAX_VALUE,
            )
        }
        Spacer(Modifier.height(Spacing.sm))
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            modifier = Modifier.fillMaxWidth().testTag("onboarding-progress"),
        ) {
            repeat(progress.second) { index ->
                Box(
                    modifier = Modifier.weight(1f)
                        .height(Spacing.xs)
                        .background(
                            if (index < progress.first) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            },
                            androidx.compose.foundation.shape.CircleShape,
                        ),
                )
            }
        }
        Spacer(Modifier.height(Spacing.lg))
    }
}

/** DS-3 (X6): which slot a PasswordSetup error renders in. */
private enum class PasswordErrorSlot { PASSWORD, CONFIRM, FORM }

@Composable
private fun PasswordSetup(
    createPath: Boolean = true,
    // B0-CRASH-HARDENING: plain creation-failure words
    // (form slot) — crash diagnostic copy stays verbatim.
    externalError: String? = null,
    busy: Boolean = false,
    biometricAvailable: Boolean,
    onRequestBiometricCipher: (onCipher: (Cipher?) -> Unit) -> Unit,
    onDone: (CharArray, Cipher?) -> Unit,
    onBack: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var useBiometric by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var errorSlot by remember { mutableStateOf(PasswordErrorSlot.FORM) }
    // SA-01: callback-set error copy resolves via context.
    val context = LocalContext.current

    Column(modifier = Modifier.fillMaxSize()) {
        // Batch-2+3 review: title pinned outside the scroll
        // region (Back already sits pinned below the CTA).
        Text(
            stringResource(R.string.onboarding_set_a_password),
            // VA-27: Poppins is the DoorwayHero face only
            // (Welcome/Unlock/Ready). Step titles are Inter
            // headlineSmall, matching every HouseTopBar
            // step title in this flow — this was the one
            // Poppins step title, a face change mid-flow.
// Wave25: explicit full ink.
            color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        DoorwayScroll(Modifier.weight(1f)) {
            Spacer(Modifier.height(Spacing.md))
            HouseGroupCard(contentPadding = PaddingValues(horizontal = Spacing.lg)) {
                HouseRow(
                    title = stringResource(R.string.onboarding_encrypts_on_device),
                    titleMaxLines = Int.MAX_VALUE,
                    leading = { DoorwayIcon(AppIcons.WalletOutline) },
                    showDivider = true,
                )
                HouseRow(
                    title = stringResource(R.string.onboarding_not_your_phrase),
                    titleMaxLines = Int.MAX_VALUE,
                    leading = { DoorwayIcon(AppIcons.Key) },
                )
            }
            Spacer(Modifier.height(Spacing.lg))
            if (errorSlot == PasswordErrorSlot.FORM) {
                (error ?: externalError)?.let {
                    HouseBanner(it, tone = HouseBannerTone.DANGER)
                    Spacer(Modifier.height(Spacing.md))
                }
            }
            HouseField(
                value = password,
                onValueChange = {
                    password = it
                    if (errorSlot == PasswordErrorSlot.PASSWORD) error = null
                },
                label = stringResource(R.string.onboarding_password_8_plus),
                visualTransformation = PasswordVisualTransformation(),
                passwordField = true,
                error = error?.takeIf { errorSlot == PasswordErrorSlot.PASSWORD },
                reserveSupportingSlot = true,
                modifier = Modifier.fillMaxWidth(),
            )
            // BH-022: strength feedback only — policy stays 8+.
            if (password.isNotEmpty()) {
                val strength = com.bawa.wallet.ui.BatchGPolicy
                    .passwordStrength(password)
                Spacer(Modifier.height(Spacing.sm))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                        .testTag("password-strength"),
                ) {
                    repeat(4) { index ->
                        Box(
                            modifier = Modifier.weight(1f)
                                .height(Spacing.xs)
                                .background(
                                    if (index < strength.score) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme
                                            .outlineVariant
                                    },
                                    androidx.compose.foundation.shape
                                        .CircleShape,
                                ),
                        )
                    }
                    Text(
                        strength.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Spacer(Modifier.height(Spacing.md))
            HouseField(
                value = confirm,
                onValueChange = {
                    confirm = it
                    if (errorSlot == PasswordErrorSlot.CONFIRM) error = null
                },
                label = stringResource(R.string.onboarding_confirm_password),
                visualTransformation = PasswordVisualTransformation(),
                passwordField = true,
                error = error?.takeIf { errorSlot == PasswordErrorSlot.CONFIRM },
                reserveSupportingSlot = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (biometricAvailable) {
                Spacer(Modifier.height(Spacing.md))
                // D5 a11y: one toggleable switch node.
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(min = SizeTokens.RowMinHeight)
                        // Wave31: biometric toggle ripple
                        // clipped + paired onSurface ink.
                        .clip(MaterialTheme.shapes.medium)
                        .toggleable(
                            value = useBiometric,
                            interactionSource = null,
                            indication = androidx.compose.material3.ripple(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            role = Role.Switch,
                        ) { useBiometric = it }
                        .semantics(mergeDescendants = true) {},
                    // Wave34: biometric switch aligns with
                    // the first line at large font.
                    verticalAlignment = if (
                        androidx.compose.ui.platform
                            .LocalDensity.current.fontScale > 1.15f
                    ) {
                        Alignment.Top
                    } else {
                        Alignment.CenterVertically
                    },
                ) {
                    DoorwayIcon(AppIcons.Eye)
                    Spacer(Modifier.width(Spacing.md))
                    Text(
                        stringResource(R.string.onboarding_also_unlock_fingerprint),
// Wave25: explicit full ink.
                        color = MaterialTheme.colorScheme.onSurface,
                                                style = MaterialTheme.typography.titleMedium,
                        // Wave40: biometric label disclosure uncapped.
                        maxLines = Int.MAX_VALUE,
                        modifier = Modifier.weight(1f),
                    )
                    // Wave27: biometric switch explicit
                    // house colours, not library defaults.
                    Switch(
                        checked = useBiometric,
                        onCheckedChange = null,
                        colors = androidx.compose.material3.SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                checkedBorderColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                uncheckedBorderColor = MaterialTheme.colorScheme.outline,
                disabledCheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                disabledCheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                disabledUncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                disabledUncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                // Wave34: switch disabled border/icon
                // explicit, not library defaults.
                disabledCheckedBorderColor = MaterialTheme.colorScheme.outline,
                disabledUncheckedBorderColor = MaterialTheme.colorScheme.outline,
                checkedIconColor = MaterialTheme.colorScheme.primary,
                uncheckedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                disabledCheckedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                disabledUncheckedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
                    )
                }
            }
        }
        Spacer(Modifier.height(Spacing.md))
        HousePrimaryButton(
            label = when {
                busy && createPath -> stringResource(R.string.onboarding_creating)
                busy -> stringResource(R.string.onboarding_restoring)
                createPath -> stringResource(R.string.onboarding_create_wallet)
                else -> stringResource(R.string.onboarding_restore_wallet)
            },
            // BH-022: live only when it can succeed; blocker
            // names the missing step. Policy unchanged (8+).
            blockerLabel = com.bawa.wallet.ui.BatchGPolicy
                .passwordCtaBlocker(password, confirm),
            enabled = com.bawa.wallet.ui.BatchGPolicy
                .passwordCtaEnabled(password, confirm, busy),
            working = busy,
            onClick = {
                when {
                    password.length < 8 -> {
                        error = context.getString(R.string.onboarding_password_too_short)
                        errorSlot = PasswordErrorSlot.PASSWORD
                    }
                    password != confirm -> {
                        error = context.getString(R.string.onboarding_passwords_dont_match)
                        errorSlot = PasswordErrorSlot.CONFIRM
                    }
                    useBiometric -> onRequestBiometricCipher { cipher ->
                        if (cipher != null) onDone(password.toCharArray(), cipher)
                        else {
                            error = context.getString(R.string.onboarding_fingerprint_setup_failed)
                            errorSlot = PasswordErrorSlot.FORM
                        }
                    }
                    else -> onDone(password.toCharArray(), null)
                }
            },
        )
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            HouseTextButton(label = stringResource(R.string.onboarding_back), onClick = onBack)
        }
    }
}

/**
 * Numbered word grid shared by the backup, quiz and settings-reveal
 * screens. Size columns from the type scale, never by measuring secrets.
 */
@Composable
fun WordGrid(
    cells: List<String>,
    highlighted: Set<Int> = emptySet(),
    onCellClick: ((Int) -> Unit)? = null,
    // D5 a11y: only these cells are tappable (quiz filled
    // slots). Null = legacy all-cells behaviour; the quiz
    // passes its filled slots so masked/empty cells are not
    // dead TalkBack stops that do nothing when activated.
    clickableCells: Set<Int>? = null,
) {
    val em = with(LocalDensity.current) { MaterialTheme.typography.bodyMedium.fontSize.toDp() }
    // SA-01: semantics descriptions resolve via context.
    val context = LocalContext.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Allow for a two-digit index and a long word. No ellipsis or one-line
        // clip, even when a fallback font needs more than this estimate.
        // Batch-2+3 review: ~5.5em fits "12. " + the longest
        // BIP39 word at bodyMedium, restoring 3 columns at
        // normal phone widths; words still wrap, never clip.
        val cellWidth = em * 5.5f + Spacing.sm * 2
        val columns = ((maxWidth + Spacing.sm) / (cellWidth + Spacing.sm)).toInt().coerceIn(1, 3)
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            cells.chunked(columns).forEachIndexed { rowIndex, rowCells ->
                // Wave42: word cell row align top at large font.
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically) {
                    rowCells.forEachIndexed { colIndex, cell ->
                        val index = rowIndex * columns + colIndex
                        val hot = index in highlighted
                        Surface(
                            modifier = Modifier.weight(1f)
                                .heightIn(min = SizeTokens.TouchTarget).then(
                                    if (onCellClick != null &&
                                        (clickableCells == null || index in clickableCells)
                                    ) {
                                        // Wave31: word-cell ripple
                                        // clipped to cell + paired ink.
                                        Modifier.clip(MaterialTheme.shapes.small)
                                            .clickable(
                                                interactionSource = null,
                                                indication = androidx.compose.material3.ripple(
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                ),
                                                role = Role.Button,
                                                onClickLabel = context.getString(R.string.onboarding_clear_word, index + 1),
                                            ) { onCellClick(index) }
                                    } else {
                                        Modifier
                                    },
                                ),
                            // MAKEOVER IV B2: filled cells, no
                            // outline spreadsheet; tested slots
                            // take the primary tint.
                            shape = MaterialTheme.shapes.small,
                            color = if (hot) {
                                MaterialTheme.colorScheme.primary
                                    .copy(alpha = AlphaTokens.Tint)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            // Wave29: seed cell surface content ink explicit.
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ) {
                            // One semantics node "N. word" (RP1F pins
                            // it; screen readers read position+word).
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                            ) {
                                Text(
                                    "${index + 1}. $cell",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    // Wave42: word cell identity uncapped.
                                    maxLines = Int.MAX_VALUE,
                                    // D5 a11y: masked/missing cells
                                    // speak words, not bullets/"?".
                                    modifier = when (cell) {
                                        "••••••" -> Modifier.semantics {
                                            contentDescription =
                                                context.getString(R.string.onboarding_hidden_word, index + 1)
                                        }
                                        "?" -> Modifier.semantics {
                                            contentDescription =
                                                context.getString(R.string.onboarding_missing_word, index + 1)
                                        }
                                        else -> Modifier
                                    },
                                )
                            }
                        }
                    }
                    repeat(columns - rowCells.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/**
 * W2-1 — "Why your backup matters": a short presentation step
 * immediately before the concealed backup. It explains the stakes
 * in plain language and then hands over to the unchanged B16
 * backup (conceal/reveal, screenshot warning, quiz). It holds no
 * phrase material itself and changes no backup behaviour.
 */
@Composable
fun BackupIntroContent(
    onContinue: () -> Unit,
    onBack: () -> Unit = {},
    onDefer: () -> Unit = {},
) {
    // B2 §2 backup intro: three pinned points verbatim,
    // chunked as icon rows in one group card (consequence
    // first), Continue pinned low, defer/back quiet row.
    Column(
        modifier = Modifier.fillMaxSize().testTag("backup-intro"),
    ) {
        // Batch-2+3 review: top bar pinned outside the scroll region.
        HouseTopBar(title = stringResource(R.string.onboarding_backup_matters), onBack = onBack, wrapTitle = true)
        DoorwayScroll(Modifier.weight(1f)) {
            Spacer(Modifier.height(Spacing.lg))
            Spacer(Modifier.weight(1f))
            HouseGroupCard(
                contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.xs),
            ) {
                BackupPoint(
                    AppIcons.Key,
                    stringResource(R.string.onboarding_backup_point_lost_phone),
                )
                BackupPoint(
                    AppIcons.AlertOutline,
                    stringResource(R.string.onboarding_backup_point_no_recovery),
                )
                BackupPoint(
                    AppIcons.EyeOffOutline,
                    stringResource(R.string.onboarding_backup_point_anyone_sees),
                    last = true,
                )
            }
            Spacer(Modifier.weight(1f))
        }
        Spacer(Modifier.height(Spacing.lg))
        HousePrimaryButton(
            label = stringResource(R.string.onboarding_continue),
            testTag = "backup-intro-continue",
            onClick = onContinue,
        )
        // Wave42: backup defer row align top at large font.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
        ) {
            HouseTextButton(label = stringResource(R.string.onboarding_back), onClick = onBack)
            HouseTextButton(
                label = stringResource(R.string.onboarding_remind_me_later),
                testTag = "backup-intro-defer",
                onClick = onDefer,
            )
        }
    }
}

@Composable
private fun BackupPoint(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    last: Boolean = false,
) {
    // Wave42: backup point disc/text align top at large font.
    Row(
        modifier = Modifier.fillMaxWidth()
            .padding(vertical = Spacing.md),
        verticalAlignment = if (LocalDensity.current.fontScale > 1.15f) Alignment.Top else Alignment.CenterVertically,
    ) {
        DoorwayIcon(icon)
        Spacer(Modifier.width(Spacing.md))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            // Wave42: backup point safety disclosure uncapped.
            maxLines = Int.MAX_VALUE,
            modifier = Modifier.weight(1f),
        )
    }
    if (!last) {
        androidx.compose.material3.HorizontalDivider(
                // Wave34: divider thickness house hairline.
                thickness = Spacing.hairline,
            color = MaterialTheme.colorScheme.outlineVariant,
        )
    }
}

/**
 * Backup step (B16, RP1F): the phrase stays concealed until
 * the user deliberately taps "Reveal words"; the reveal
 * LATCHES — the words stay visible while the user copies
 * them — and re-covers on "Hide words", on leaving the step
 * (this content leaves composition, and its state with it),
 * or when [RevealLatchPolicy.RELOCK_MS] elapses. "I've
 * written them down" stays disabled until the words have
 * actually been shown once (B16's rule: nobody taps through
 * unseen) — the latch is *seen*, never *shown now*.
 *
 * This replaces G31b's press-and-hold (RP1-1/RP1-2/RP1-7):
 * the hold made transcription a one-handed sustained press
 * inside a scroll parent that silently stole the gesture,
 * and exposed no semantics action, so TalkBack and switch
 * users could not reveal at all. The reveal here is a real
 * Button — a proper click semantics action any assistive
 * technology can invoke. The exposure model is the Settings
 * reveal's (RP1-9): deliberate act → visible while needed →
 * explicit or automatic re-cover. Concealed by default, the
 * screenshot warning while visible and FLAG_SECURE are
 * unchanged. DEEPTEST fix A2 (Bawa explicit override of
 * the former no-clipboard rule): while revealed, tapping the
 * words copies the full phrase through
 * ClipboardGuard.copySensitive — IS_SENSITIVE preview masking
 * plus a 30 s auto-clear — with a visible hint, copied
 * feedback and a plain warning beside the grid. Copying
 * changes no gate: the seen-latch, ack and quiz still govern
 * Continue, and a paste proves nothing about an offline copy.
 */
@Composable
fun BackupContent(
    words: List<String>,
    onContinue: () -> Unit,
    onBack: () -> Unit = {},
    relockMs: Long = RevealLatchPolicy.RELOCK_MS,
    // C3 W1-03: onboarding pins ack+CTA below a scrolling
    // word grid; Settings host keeps plain scroll flow.
    pinnedFooter: Boolean = false,
) {
    // BUGFIX B4b (DSGN-295): the seen-latch is timestamped and
    // saveable (rotation/back no longer resets it), and
    // Continue needs the reveal to have stood for
    // OnboardingLatchPolicy.MIN_SEEN_MS — an instant tap-through
    // has not copied the words. The quiz remains the proof;
    // this binds the latch to time instead of a bare boolean.
    // Bound to this phrase (hash only): a new phrase never
    // inherits a previous phrase's seen/ack latch.
    var seenAtMs by androidx.compose.runtime.saveable.rememberSaveable(words.hashCode()) {
        mutableStateOf<Long?>(null)
    }
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(seenAtMs) {
        if (seenAtMs != null) {
            while (!com.bawa.wallet.ui.OnboardingLatchPolicy
                    .canContinue(seenAtMs, System.currentTimeMillis())
            ) {
                delay(200)
                nowMs = System.currentTimeMillis()
            }
            nowMs = System.currentTimeMillis()
        }
    }
    var revealed by remember { mutableStateOf(false) }
    // DEEPTEST fix A2: tap-to-copy feedback; reset whenever
    // the words re-cover or are revealed afresh, so "Copied"
    // never outlives the reveal it belongs to.
    var copied by remember { mutableStateOf(false) }
    val copyContext = LocalContext.current
    // R4 (gap #10, reference-style ack): the consequence is
    // ticked, not just shown — an ADDITIONAL gate on
    // Continue; the seen-latch and quiz are unchanged.
    var acked by rememberSaveable(words.hashCode()) { mutableStateOf(false) }
    // UI2-12 (G7 amendment, Bawa 7 Dec 2026): the reveal
    // earns the map's REVEAL click — fired below at the one
    // transition where the phrase becomes visible, never on
    // hide. This component is also the Settings backup
    // completion's words step (Q1), so the same act carries
    // the same tick there by construction.
    val haptics = rememberHapticPerformer()
    // B17: screenshot-attempt education while the phrase is visible.
    if (revealed) com.bawa.wallet.ui.ScreenshotWarningEffect(stringResource(R.string.onboarding_recovery_phrase_lower))
    // RP1F: the auto-relock. The delay is the latch's own
    // timer (RevealLatchPolicy owns the duration); hiding
    // manually cancels it, and a fresh reveal restarts it.
    LaunchedEffect(revealed) {
        if (revealed) {
            delay(relockMs)
            revealed = false
            copied = false
        }
    }
    // B2 §2 words: title + consequence banner (same facts),
    // grid, reveal/hide, ack gate, blocker-labelled CTA.
    // Latch/ack/quiz gates above are byte-for-byte behaviour.
    Column(
        modifier = if (pinnedFooter) Modifier.fillMaxSize() else Modifier,
    ) {
        HouseTopBar(title = stringResource(R.string.onboarding_your_recovery_phrase), onBack = onBack, wrapTitle = true)
        Column(
            modifier = if (pinnedFooter) {
                Modifier.weight(1f).verticalScroll(rememberScrollState())
            } else {
                Modifier
            },
        ) {
        Spacer(Modifier.height(Spacing.md))
        HouseBanner(
            stringResource(R.string.onboarding_write_down_words, words.size),
            tone = HouseBannerTone.CAUTION,
        )
        Spacer(Modifier.height(Spacing.lg))
        if (revealed) {
            // DEEPTEST fix A2 (Bawa override): tapping the
            // revealed words copies the full phrase via the
            // sensitive clipboard path (IS_SENSITIVE masking +
            // 30 s auto-clear). clickable with a label gives
            // TalkBack/switch users the same copy action.
            Box(
                modifier = Modifier.fillMaxWidth()
                    // Wave31: phrase copy ripple clipped
                    // to card radius + paired ink.
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(
                        interactionSource = null,
                        indication = androidx.compose.material3.ripple(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        role = Role.Button,
                        onClickLabel = copyContext.getString(R.string.onboarding_copy_recovery_phrase),
                    ) {
                        ClipboardGuard.copySensitive(
                            copyContext,
                            copyContext.getString(R.string.onboarding_recovery_phrase_lower),
                            words.joinToString(" "),
                        )
                        copied = true
                    }
                    .testTag("backup-copy-words"),
            ) {
                WordGrid(cells = words)
            }
        } else {
            WordGrid(cells = List(words.size) { "••••••" })
        }
        }
        // BH-003/BH-019: Reveal/Hide lives in the pinned
        // footer, never below the 24-word grid — on a tall
        // phone the button used to sit off-screen with no
        // scroll hint and the flow looked stuck.
        Spacer(Modifier.height(Spacing.md))
        if (revealed) {
            HouseSecondaryButton(
                label = stringResource(R.string.onboarding_hide_words),
                modifier = Modifier.fillMaxWidth(),
                testTag = "backup-hide",
                onClick = { revealed = false; copied = false },
            )
            Spacer(Modifier.height(Spacing.sm))
            Text(
                stringResource(R.string.onboarding_tap_words_to_copy),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("backup-copy-hint"),
            )
            if (copied) {
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    stringResource(R.string.onboarding_copied_clears),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .testTag("backup-copied"),
                )
            }
        } else {
            HouseSecondaryButton(
                label = stringResource(R.string.onboarding_reveal_words),
                modifier = Modifier.fillMaxWidth(),
                testTag = "backup-reveal",
                onClick = {
                    revealed = true
                    copied = false
                    if (seenAtMs == null) seenAtMs = System.currentTimeMillis()
                    haptics.perform(Haptics.Action.REVEAL)
                },
            )
        }
        Spacer(Modifier.height(Spacing.lg))
        // Coordinator loop-1 critique: order reads reveal ->
        // write -> ack -> continue; ack is disabled (with the
        // CTA blocker naming why) until words have been seen.
        Row(
            // Wave34: backup ack checkbox aligns with
            // the first safety line at large font.
            verticalAlignment = if (
                androidx.compose.ui.platform.LocalDensity
                    .current.fontScale > 1.15f
            ) {
                Alignment.Top
            } else {
                Alignment.CenterVertically
            },
            modifier = Modifier.fillMaxWidth()
                .heightIn(min = SizeTokens.TouchTarget)
                // Wave31: backup ack ripple clipped +
                // paired onSurface ink.
                .clip(MaterialTheme.shapes.medium)
                .toggleable(
                    value = acked,
                    interactionSource = null,
                    indication = androidx.compose.material3.ripple(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    enabled = seenAtMs != null,
                    role = Role.Checkbox,
                ) { acked = it }
                .semantics(mergeDescendants = true) {}
                .testTag("backup-ack"),
        ) {
            // Wave27: backup ack checkbox explicit
            // house colours, not library defaults.
            Checkbox(
                checked = acked,
                onCheckedChange = null,
                enabled = seenAtMs != null,
                colors = androidx.compose.material3.CheckboxDefaults.colors(
                checkedColor = MaterialTheme.colorScheme.primary,
                checkmarkColor = MaterialTheme.colorScheme.onPrimary,
                uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                disabledCheckedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                disabledUncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                disabledIndeterminateColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
            )
            Text(
                stringResource(R.string.onboarding_ack_anyone_can_take),
                style = MaterialTheme.typography.bodyMedium,
                color = if (seenAtMs != null) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                // Wave36: ack label wraps in the width
                // left of the checkbox.
                // Wave40: ack safety disclosure uncapped.
                maxLines = Int.MAX_VALUE,
                modifier = Modifier.weight(1f)
                    .padding(start = Spacing.sm),
            )
        }
        Spacer(Modifier.height(Spacing.md))
        val canContinue = acked && com.bawa.wallet.ui.OnboardingLatchPolicy
            .canContinue(seenAtMs, nowMs)
        HousePrimaryButton(
            label = stringResource(R.string.onboarding_written_them_down),
            blockerLabel = when {
                seenAtMs == null -> stringResource(R.string.onboarding_reveal_words_first)
                !acked -> stringResource(R.string.onboarding_tick_to_continue)
                else -> stringResource(R.string.onboarding_copy_the_words)
            },
            enabled = canContinue,
            onClick = onContinue,
        )
    }
}

/**
 * Backup quiz, harness entry (B16): deals its own session.
 * The real flow uses the session-taking overload below with
 * a session hoisted above the step switch (RP1F).
 */
@Composable
fun QuizContent(words: List<String>, onPassed: () -> Unit, onBack: () -> Unit) {
    val session = remember(words) { QuizSession.create(words) }
    QuizContent(words = words, session = session, onPassed = onPassed, onBack = onBack)
}

/**
 * Backup quiz (B16 mechanics, RP1F rules): masked grid + word
 * chips. Four stratified slots are emptied; their words plus
 * two decoys are offered as shuffled chips, dealt ONCE per
 * session ([QuizSession]). Tapping a chip fills the next
 * empty slot; tapping a filled slot clears it. A complete
 * answer auto-validates: a wrong set clears ONLY the wrong
 * picks — correct picks stay in place — and the feedback
 * names the wrong positions (QuizPolicy). The slots never
 * move and the state survives "Back to words", because the
 * session is the caller's. Passing still requires all four
 * words correct.
 *
 * RP1F (RP1-4): the words the quiz is not testing are MASKED
 * on this grid — the concealment story is one story with the
 * backup step's; only the tested words appear, as chips.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuizContent(
    words: List<String>,
    session: QuizSession,
    onPassed: () -> Unit,
    onBack: () -> Unit,
    // C3 W1-02: onboarding pins chips below a scrolling
    // grid, so the wrong-answer banner cannot push chips
    // into the gesture bar.
    pinnedFooter: Boolean = false,
) {
    val usedLabel = stringResource(R.string.onboarding_used)
    LaunchedEffect(session.picks) {
        if (session.picks.size == session.slots.size && !session.passed) {
            val evaluation = QuizPolicy.evaluate(words, session.slots, session.chips, session.picks)
            if (evaluation.passed) {
                session.passed = true
                onPassed()
            } else {
                session.attempts++
                if (QuizPolicy.clearsAllPicks(session.attempts)) {
                    // BH-601: repeated failure clears the whole
                    // set — no per-slot oracle — and the banner
                    // below says so instead of silently
                    // re-asking one slot.
                    session.wrongSlots = emptySet()
                    session.picks = emptyMap()
                } else {
                    session.wrongSlots = evaluation.wrongSlots
                    session.picks = QuizPolicy.survivingPicks(session.picks, evaluation)
                }
            }
        }
    }

    // B2 §2 quiz: title + one instruction line, wrong-answer
    // banner, masked grid, house chips (48dp, readable used
    // state). Mechanics above unchanged.
    Column(
        modifier = if (pinnedFooter) Modifier.fillMaxSize() else Modifier,
    ) {
        HouseTopBar(
            title = stringResource(R.string.onboarding_check_your_backup),
            onBack = onBack,
            backContentDescription = stringResource(R.string.onboarding_back_to_words),
            wrapTitle = true,
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.onboarding_recovery_rehearsal),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(Spacing.md))
        // Loop 2: filled-slot progress (Forma PIN dots
        // pattern) — picks so far, no words added.
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier = Modifier.fillMaxWidth(),
        ) {
            repeat(session.slots.size) { index ->
                Box(
                    modifier = Modifier.size(Spacing.md)
                        .background(
                            if (index < session.picks.size) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            CircleShape,
                        ),
                )
            }
        }
        // BH-601: failure feedback is pinned above the grid
        // (never inside the scroll), tagged, and announced —
        // a wrong set is never silently re-asked.
        // BH-020: the banner slot is reserved — its arrival
        // must not push the grid/chips down mid-quiz.
        Box(
            modifier = Modifier.fillMaxWidth()
                .heightIn(min = SizeTokens.RowMinHeight + Spacing.md),
        ) {
        if (session.wrongSlots.isNotEmpty() ||
            QuizPolicy.clearsAllPicks(session.attempts)
        ) {
            HouseBanner(
                if (QuizPolicy.clearsAllPicks(session.attempts) &&
                    session.wrongSlots.isEmpty()
                ) {
                    QuizPolicy.clearAllMessage()
                } else {
                    QuizPolicy.wrongMessage(session.wrongSlots)
                },
                tone = HouseBannerTone.DANGER,
                testTag = "quiz-wrong-banner",
            )
        }
        }
        Spacer(Modifier.height(Spacing.lg))
        val cells = words.mapIndexed { index, _ ->
            when {
                index !in session.slots -> "••••••"
                session.picks.containsKey(index) -> session.chips[session.picks.getValue(index)]
                // BH-601: a cleared wrong slot is marked in
                // the grid itself until it is re-picked.
                index in session.wrongSlots -> "? ✕"
                else -> "?"
            }
        }
        Column(
            modifier = if (pinnedFooter) {
                Modifier.weight(1f).verticalScroll(rememberScrollState())
            } else {
                Modifier
            },
        ) {
        WordGrid(
            cells = cells,
            highlighted = session.slots.toSet(),
            clickableCells = session.picks.keys.toSet(),
            onCellClick = { index ->
                if (index in session.slots && session.picks.containsKey(index)) {
                    session.picks = session.picks - index
                }
            },
        )
        }
        Spacer(Modifier.height(Spacing.lg))
        if (session.passed) {
            HousePrimaryButton(label = stringResource(R.string.onboarding_continue), onClick = onPassed)
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                session.chips.forEachIndexed { chipIndex, chip ->
                    val used = chipIndex in session.picks.values
                    Surface(
                        onClick = {
                            val nextSlot = QuizPolicy.nextEmptySlot(session.slots, session.picks)
                                ?: return@Surface
                            session.picks = session.picks + (nextSlot to chipIndex)
                            if (nextSlot in session.wrongSlots) {
                                session.wrongSlots = session.wrongSlots - nextSlot
                            }
                        },
                        enabled = !used,
                        // D5 a11y: button role; used chips say so.
                        modifier = Modifier.semantics {
                            role = Role.Button
                            if (used) stateDescription = usedLabel
                        },
                        shape = MaterialTheme.shapes.extraLarge,
                        color = if (used) {
                            MaterialTheme.colorScheme.surfaceVariant
                        } else {
                            MaterialTheme.colorScheme.primary
                                .copy(alpha = AlphaTokens.TintSoft)
                        },
                        contentColor = if (used) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    ) {
                        Text(
                            chip,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                            ),
                            // Wave26: word chip explicit ink
                            // (used stays grey by design).
                            color = if (used) {
                                MaterialTheme.colorScheme
                                    .onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            // Wave36: quiz word centred
                            // uncapped inside its pill.
                            maxLines = Int.MAX_VALUE,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier
                                .heightIn(min = SizeTokens.TouchTarget)
                                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                        )
                    }
                }
            }
        }
    }
}
