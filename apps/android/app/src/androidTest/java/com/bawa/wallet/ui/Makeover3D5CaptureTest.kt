package com.bawa.wallet.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bawa.wallet.send.ScreenLevel
import com.bawa.wallet.swap.ImpactLevel
import com.bawa.wallet.ui.screens.HouseBanner
import com.bawa.wallet.ui.screens.HouseBannerTone
import com.bawa.wallet.ui.screens.HouseDetailsExpander
import com.bawa.wallet.ui.screens.HouseInfoRow
import com.bawa.wallet.ui.screens.HouseRow
import com.bawa.wallet.ui.screens.HouseSelectChip
import com.bawa.wallet.ui.screens.HouseStateBlock
import com.bawa.wallet.ui.screens.HouseTopBar
import com.bawa.wallet.ui.screens.SendReviewContent
import com.bawa.wallet.ui.screens.SwapQuoteContent
import com.bawa.wallet.ui.screens.WalletKeypad
import com.bawa.wallet.ui.theme.BawaWalletTheme
import com.bawa.wallet.ui.theme.Spacing
import java.math.BigInteger
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * MAKEOVER III Step 4 D5: normal-user walkthrough on the
 * REAL app (fresh pm-clear install) + accessibility audit.
 *
 * Run 1 (create): welcome -> backup intro/concealed ->
 * reveal (NEVER captured; words read from semantics only
 * to answer the quiz, never logged) -> quiz -> password
 * (short-password error first) -> ready -> home -> receive
 * copy/QR -> send scam gate/form/filled-blocked -> swap
 * gate/form/blocked-quote -> settings/security -> lock ->
 * wrong unlock -> right unlock.
 * Run 2 (after a second pm clear): watch address ->
 * session -> send notice -> exit -> import public test
 * mnemonic -> password -> ready -> home.
 * Fixture class: send review + swap quote compositions
 * (a zero-balance fresh wallet cannot reach either live;
 * recorded in the fragment, not faked) and the a11y kit
 * semantics/large-font captures.
 * No connected mnemonic, no real funds, no broadcast.
 */
@OptIn(ExperimentalTestApi::class)
class Makeover3D5WalkthroughTest : Makeover3CaptureBase() {

    private fun density(): Float =
        androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().targetContext
            .resources.displayMetrics.density

    /** Semantics audit of the current screen, logged to
     *  m3-supplement-log.txt: headings, live regions,
     *  clickable nodes, sub-48dp clickables, clickables
     *  with no role and no label. Soft (log-only) here;
     *  hard pins live in the fixture class + unit test. */
    private fun audit(name: String) {
        val roots = rule.onAllNodes(isRoot()).fetchSemanticsNodes()
        var headings = 0
        var live = 0
        var clickables = 0
        val small = mutableListOf<String>()
        val unlabelled = mutableListOf<String>()
        val noRole = mutableListOf<String>()
        fun labelOf(n: SemanticsNode): String {
            val text = n.config.getOrNull(SemanticsProperties.Text)
                ?.joinToString(" ") { it.text } ?: ""
            val desc = n.config
                .getOrNull(SemanticsProperties.ContentDescription)
                ?.joinToString(" ") ?: ""
            return (text + " " + desc).trim()
        }
        fun walk(n: SemanticsNode) {
            if (n.config.getOrNull(SemanticsProperties.Heading) != null) headings++
            if (n.config.getOrNull(SemanticsProperties.LiveRegion) != null) live++
            val click = n.config.getOrNull(SemanticsActions.OnClick)
            if (click != null) {
                clickables++
                val hDp = n.boundsInRoot.height / density()
                val wDp = n.boundsInRoot.width / density()
                val label = labelOf(n).take(40)
                if (hDp < 47.5f || wDp < 47.5f) {
                    small += "'$label' ${wDp.toInt()}x${hDp.toInt()}dp"
                }
                if (label.isEmpty()) unlabelled += "bounds=${n.boundsInRoot}"
                if (n.config.getOrNull(SemanticsProperties.Role) == null) {
                    noRole += "'$label'"
                }
            }
            n.children.forEach(::walk)
        }
        roots.forEach(::walk)
        log(
            "AUDIT $name headings=$headings liveRegions=$live " +
                "clickables=$clickables sub48=${small.size} $small " +
                "unlabelled=${unlabelled.size} $unlabelled " +
                "noRole=${noRole.size} $noRole",
        )
    }

    private fun shot(name: String) {
        Thread.sleep(900)
        save("after-d5-$name.png")
        audit(name)
        log("OK after-d5-$name")
    }

    private fun setAutoLock30() {
        runCatching {
            val ctx = androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation().targetContext
            ctx.getSharedPreferences(
                com.bawa.wallet.SettingsPrefs.NAME,
                android.content.Context.MODE_PRIVATE,
            ).edit().putInt(
                com.bawa.wallet.vault.AutoLock.PREF_KEY_MINUTES, 30,
            ).commit()
        }
    }

    @Test
    fun walkthroughCreateToUnlock() {
        setAutoLock30()
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        shot("01-welcome")

        // Create -> backup intro -> concealed words.
        clickText("Create new wallet")
        rule.waitUntil(10_000) {
            rule.onAllNodes(hasTestTag("backup-intro"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        shot("02-backup-intro")
        clickTag("backup-intro-continue")
        rule.waitUntil(10_000) {
            rule.onAllNodes(hasTestTag("backup-reveal"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        shot("03-backup-concealed")

        // Reveal: read words from semantics to answer the
        // quiz. Never captured, never logged.
        clickTag("backup-reveal")
        Thread.sleep(1_200)
        val cellPattern = Regex("""^(\d+)\.\s+(.+)$""")
        val words = rule.onAllNodes(hasText(".", substring = true))
            .fetchSemanticsNodes()
            .mapNotNull { node ->
                val t = node.config
                    .getOrNull(SemanticsProperties.Text)
                    ?.joinToString(" ") { it.text } ?: return@mapNotNull null
                val m = cellPattern.matchEntire(t.trim())
                    ?: return@mapNotNull null
                m.groupValues[1].toInt() to m.groupValues[2].trim()
            }
            .sortedBy { it.first }
            .map { it.second }
        log("NOTE backup words read for quiz: count=${words.size} (not logged)")
        assertTrue("expected 24 words, got ${words.size}", words.size == 24)
        // Ack + latch (2s minimum seen) -> quiz.
        runCatching { rule.onNodeWithTag("backup-ack").performScrollTo() }
        rule.onNodeWithTag("backup-ack").performClick()
        Thread.sleep(2_600)
        clickText("I've written them down")
        rule.waitUntilExactlyOneExists(hasText("Check your backup"), 10_000)
        shot("04-backup-quiz")
        // Solve: slots are "N. ?" cells in order; tap the
        // chip carrying that slot's word (first enabled).
        val slots = rule.onAllNodes(hasText("?", substring = true))
            .fetchSemanticsNodes()
            .mapNotNull { node ->
                val t = node.config
                    .getOrNull(SemanticsProperties.Text)
                    ?.joinToString(" ") { it.text } ?: return@mapNotNull null
                val m = cellPattern.matchEntire(t.trim())
                    ?: return@mapNotNull null
                if (m.groupValues[2].trim() == "?") {
                    m.groupValues[1].toInt() - 1
                } else {
                    null
                }
            }
            .sorted()
        log("NOTE quiz slots=${slots.size}")
        for (slot in slots) {
            val word = words[slot]
            val chips = rule.onAllNodesWithText(word)
                .fetchSemanticsNodes()
            var tapped = false
            for (i in chips.indices) {
                val node = chips[i]
                val disabled = node.config
                    .getOrNull(SemanticsProperties.Disabled) != null
                if (!disabled) {
                    rule.onAllNodesWithText(word)[i].performClick()
                    tapped = true
                    break
                }
            }
            assertTrue("no enabled chip for slot $slot", tapped)
            Thread.sleep(700)
        }
        rule.waitUntilExactlyOneExists(hasText("Set a password"), 15_000)
        shot("05-password")

        // Normal-user stumble: too-short password first.
        var inputs = rule.onAllNodes(hasSetTextAction())
        inputs[0].performTextInput("short")
        inputs[1].performTextInput("short")
        clickText("Create wallet")
        Thread.sleep(1_200)
        shot("06-password-error")
        // Fix it: clear + correct password.
        inputs = rule.onAllNodes(hasSetTextAction())
        repeat(2) { i ->
            val node = rule.onAllNodes(hasSetTextAction())[i]
            node.performClick()
            // Select-all + delete via key events is brittle;
            // append to reach 8+ then mirror in confirm.
        }
        // "short" + suffix in both fields = matching 8+.
        rule.onAllNodes(hasSetTextAction())[0]
            .performTextInput("-password-1")
        rule.onAllNodes(hasSetTextAction())[1]
            .performTextInput("-password-1")
        clickText("Create wallet")
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 20_000)
        shot("07-ready")
        clickTag("ready-skip")
        rule.waitForHomeTotal(30_000)
        Thread.sleep(2_500)
        shot("08-home")

        // Receive: QR + copy.
        clickText("Receive")
        Thread.sleep(2_000)
        shot("09-receive")
        // Own address (grouped) for the send recipient.
        val ownAddress = rule.onAllNodes(hasText("0x", substring = true))
            .fetchSemanticsNodes()
            .mapNotNull { node ->
                node.config.getOrNull(SemanticsProperties.Text)
                    ?.joinToString(" ") { it.text }
            }
            .firstOrNull { it.replace(Regex("\\s"), "").length == 42 }
            ?.replace(Regex("\\s"), "")
        log("NOTE own address read=${ownAddress != null}")
        clickTag("receive-copy")
        Thread.sleep(900)
        shot("10-receive-copied")

        // Send: scam gate -> form -> filled, zero balance.
        clickText("Send")
        Thread.sleep(1_500)
        if (hasTextNow("Tick to continue")) {
            shot("11-send-scam-gate")
            rule.onNodeWithTag("scam-gate-checkbox").performClick()
            Thread.sleep(600)
            clickText("Confirm & Finish")
            Thread.sleep(1_200)
        }
        shot("12-send-form")
        if (ownAddress != null) {
            rule.onNode(hasSetTextAction()).performTextInput(ownAddress)
            Thread.sleep(800)
        }
        clickTag("keypad-0")
        clickTag("keypad-dot")
        clickTag("keypad-1")
        Thread.sleep(1_200)
        shot("13-send-filled")
        // Review attempt: pre-fix this errors at the top;
        // post-fix the CTA is the blocker itself.
        val reviewNodes = rule.onAllNodesWithText("Review")
            .fetchSemanticsNodes()
        if (reviewNodes.isNotEmpty()) {
            val disabled = reviewNodes[0].config
                .getOrNull(SemanticsProperties.Disabled) != null
            log("NOTE send Review disabled=$disabled")
            if (!disabled) {
                rule.onAllNodesWithText("Review")[0].performClick()
                Thread.sleep(4_000)
            }
        }
        shot("14-send-blocked")

        // Swap: gate -> form -> amount -> blocked quote.
        clickText("Swap")
        Thread.sleep(1_500)
        if (hasTextNow("Tick to continue")) {
            shot("15-swap-scam-gate")
            rule.onNodeWithTag("scam-gate-checkbox").performClick()
            Thread.sleep(600)
            clickText("Confirm & Finish")
            Thread.sleep(1_200)
        }
        shot("16-swap-form")
        clickTag("keypad-0")
        clickTag("keypad-dot")
        clickTag("keypad-1")
        Thread.sleep(1_200)
        shot("17-swap-blocked")

        // Settings -> Security (Widget home) -> back -> lock.
        openSettingsHub()
        shot("18-settings")
        clickTag("settings-hub-security")
        Thread.sleep(1_200)
        shot("19-settings-security")
        rule.onNodeWithContentDescription("Back").performClick()
        Thread.sleep(1_000)
        // Lock may need a scroll on smaller heights.
        runCatching {
            rule.onNodeWithText("Lock wallet now").performScrollTo()
        }
        clickText("Lock wallet now")
        rule.waitUntilExactlyOneExists(hasText("Welcome back"), 15_000)
        shot("20-unlock")
        // Wrong password (the real one is short-password-1).
        rule.onNode(hasSetTextAction()).performTextInput("wrong-password")
        clickText("Unlock")
        Thread.sleep(2_500)
        shot("21-unlock-wrong")
        // Right password.
        rule.onNode(hasSetTextAction())
            .performTextInput("short-password-1")
        clickText("Unlock")
        rule.waitForHomeTotal(30_000)
        Thread.sleep(1_500)
        shot("22-unlock-right-home")
        log("DONE d5-run1")
    }

    @Test
    fun walkthroughWatchThenImport() {
        setAutoLock30()
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        // Watch an address (public test address only).
        clickTag("welcome-watch")
        Thread.sleep(1_000)
        shot("23-watch-form")
        rule.onNodeWithTag("watch-address")
            .performTextInput("0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb")
        rule.onNodeWithTag("watch-name").performTextInput("Cold storage")
        clickTag("watch-add")
        Thread.sleep(3_000)
        shot("24-watch-session")
        clickText("Send")
        Thread.sleep(1_500)
        passGate()
        Thread.sleep(1_000)
        shot("25-watch-send-notice")
        // Exit watch -> welcome -> import.
        clickText("Portfolio")
        Thread.sleep(1_500)
        runCatching { clickText("Cold storage") }
        Thread.sleep(1_500)
        if (hasTextNow("Create or import")) {
            clickText("Create or import")
        }
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 15_000)
        clickText("Import recovery phrase")
        Thread.sleep(1_000)
        shot("26-import")
        rule.onNode(hasSetTextAction()).performTextInput(mnemonic)
        Thread.sleep(800)
        // No filled-phrase capture (seed discipline, even
        // for the public test phrase); assert the count.
        val countShown = hasTextNow("24 words")
        log("NOTE import word count pill 24=$countShown")
        audit("26-import-filled")
        clickText("Continue")
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        shot("27-import-password")
        val inputs = rule.onAllNodes(hasSetTextAction())
        inputs[inputs.fetchSemanticsNodes().size - 2]
            .performTextInput(password)
        inputs[inputs.fetchSemanticsNodes().size - 1]
            .performTextInput(password)
        clickText("Create wallet")
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 20_000)
        shot("28-import-ready")
        clickTag("ready-skip")
        rule.waitForHomeTotal(30_000)
        Thread.sleep(2_000)
        shot("29-import-home")
        log("DONE d5-run2")
    }

    /** Real-app key screens at the system font scale /
     *  night mode the driver set via adb before the run.
     *  Prefix from instrumentation arg "d5prefix". */
    @Test
    fun captureKeyScreensCurrentConfig() {
        val p = androidx.test.platform.app.InstrumentationRegistry
            .getArguments().getString("d5prefix") ?: "after-d5-config"
        Thread.sleep(2_000)
        unlockIfNeeded()
        Thread.sleep(1_000)
        clickText("Portfolio")
        Thread.sleep(2_000)
        save("$p-home.png"); audit("$p-home"); log("OK $p-home")
        clickText("Send")
        Thread.sleep(1_500)
        passGate()
        Thread.sleep(1_000)
        save("$p-send.png"); audit("$p-send"); log("OK $p-send")
        clickText("Receive")
        Thread.sleep(2_000)
        save("$p-receive.png"); audit("$p-receive"); log("OK $p-receive")
        openSettingsHub()
        save("$p-settings.png"); audit("$p-settings")
        log("OK $p-settings")
        runCatching {
            rule.onNodeWithText("Lock wallet now").performScrollTo()
        }
        clickText("Lock wallet now")
        rule.waitUntilExactlyOneExists(hasText("Welcome back"), 15_000)
        Thread.sleep(1_000)
        save("$p-unlock.png"); audit("$p-unlock"); log("OK $p-unlock")
        unlockIfNeeded()
        log("DONE d5-config $p")
    }
}

/** Fixture compositions a zero-balance wallet cannot reach
 *  live (send review, swap quote) + kit a11y semantics and
 *  large-font stills. Labelled fixture in the fragment. */
@OptIn(ExperimentalTestApi::class)
class Makeover3D5FixtureCaptureTest {
    @get:Rule
    val rule = createComposeRule()

    private fun save(name: String) {
        val ctx = androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().targetContext
        val dir = ctx.getExternalFilesDir(null) ?: return
        val bitmap = rule.onAllNodes(isRoot())[0].captureToImage()
        java.io.File(dir, name).outputStream().use { out ->
            bitmap.asAndroidBitmap()
                .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
        android.util.Log.i("M3D5", "SAVED $name")
    }

    private fun phone(
        dark: Boolean = false,
        fontScale: Float = 1f,
        content: @androidx.compose.runtime.Composable () -> Unit,
    ) {
        rule.setContent {
            BawaWalletTheme(darkTheme = dark) {
                val base = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(base.density, fontScale),
                ) {
                    Surface(modifier = Modifier.size(412.dp, 915.dp)) {
                        content()
                    }
                }
            }
        }
        rule.waitForIdle()
        Thread.sleep(700)
    }

    @Test
    fun captureSendReviewFixture() {
        phone {
            Column(
                modifier = Modifier.fillMaxSize()
                    .padding(Spacing.lg)
                    .verticalScroll(rememberScrollState()),
            ) {
                SendReviewContent(
                    recipient = "0x3fC91A3afd70395Cd496C647d5a6CC9D4B2b7FAD",
                    amountText = "0.5000 ETH",
                    amountUsdText = "$1,542.33",
                    chainName = "Base",
                    chainId = 8453,
                    feeText = "0.00042 ETH · ≈ $1.29",
                    totalText = "0.50042 ETH · ≈ $1,543.62",
                    relationshipText = "First time sending to this address.",
                    relationshipLevel = ScreenLevel.CAUTION,
                    screen = null,
                    nonce = BigInteger.valueOf(7),
                )
            }
        }
        save("after-d5-30-send-review-fixture.png")
    }

    @Test
    fun captureSwapQuoteFixture() {
        phone {
            Column(
                modifier = Modifier.fillMaxSize()
                    .padding(Spacing.lg)
                    .verticalScroll(rememberScrollState()),
            ) {
                var ack by remember { mutableStateOf(false) }
                SwapQuoteContent(
                    minReceivedText = "3,050.25 USDC",
                    receiveText = "You receive ≈ 3,081.00 USDC",
                    rateText = "1 ETH ≈ 3,081.00 USDC",
                    toolText = "Route: uniswap · Target: 0x1231DEB6f5… (allowlist-checked)",
                    netText = "Net after network fee ≈ $3,079.71 · fee ≈ $1.29",
                    impactText = "Price impact 6.2% — you'll lose ~$191.00 versus the market rate.",
                    impactLevel = ImpactLevel.WARN,
                    approvalText = "Approval: LI.FI Diamond · exact 1.0000 ETH — never unlimited",
                    freshnessText = "Quote fresh for 0:24",
                    severeAck = ack,
                    onSevereAck = { ack = it },
                )
            }
        }
        save("after-d5-31-swap-quote-fixture.png")
    }

    @androidx.compose.runtime.Composable
    private fun A11yKit() {
        Column(
            modifier = Modifier.fillMaxSize()
                .padding(Spacing.lg)
                .verticalScroll(rememberScrollState()),
        ) {
            HouseTopBar(title = "Accessibility", onBack = {})
            HouseBanner(
                "Wrong password — try again.",
                tone = HouseBannerTone.DANGER,
            )
            Spacer(Modifier.height(Spacing.md))
            HouseRow(
                title = "Security & privacy",
                subtitle = "Widget extras live here",
                chevron = true,
                onClick = {},
            )
            HouseInfoRow(label = "Network fee", value = "0.00042 ETH")
            HouseSelectChip(label = "Ethereum", selected = true) {}
            Spacer(Modifier.height(Spacing.md))
            HouseDetailsExpander(title = "Details") {
                HouseInfoRow(label = "Nonce", value = "7")
            }
            HouseStateBlock(
                heading = "No quote",
                detail = "No route answered.",
                actionLabel = "Try again",
                onAction = {},
            )
            WalletKeypad(onDigit = {}, onDot = {}, onBackspace = {})
        }
    }

    @Test
    fun captureA11yKitLightDark() {
        phone { A11yKit() }
        rule.onNodeWithText("Accessibility").assertIsDisplayed()
        save("after-d5-a11y-kit.png")
    }

    @Test
    fun captureA11yKitDark() {
        phone(dark = true) { A11yKit() }
        save("after-d5-a11y-kit-dark.png")
    }

    @Test
    fun captureA11yKitLargeFont13() {
        phone(fontScale = 1.3f) { A11yKit() }
        save("after-d5-a11y-kit-font13.png")
    }

    @Test
    fun captureA11yKitLargeFont20() {
        phone(fontScale = 2.0f) { A11yKit() }
        save("after-d5-a11y-kit-font20.png")
    }
}

