package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.bawa.wallet.MainActivity
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.math.BigInteger

/**
 * Q2 (Bawa, 7 Dec 2026) verification drives — written
 * for the VM verification run, per branches/
 * Q2-stepup-default.md's list:
 *  - fresh install, NO stored preference: the step-up
 *    renders ON with the $1,000 picker, and a fresh
 *    vault's first unpriceable (Anvil) send raises the
 *    challenge — the new default operating as intended;
 *  - a stored OFF survives the flip AND a process death:
 *    Q2StoredOffSetupTest stores it, the driver
 *    force-stops the app with NO pm clear, and
 *    Q2StoredOffRelaunchTest finds it still OFF after
 *    relaunch and lands a send with no challenge.
 * The Anvil helpers are PR8StepUpTest's, verbatim where
 * the choreography is shared. Methods run one per
 * process with a pm clear between (except the
 * setup -> relaunch pair, which the driver sequences).
 */
@OptIn(ExperimentalTestApi::class)
abstract class Q2DriveBase {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    protected val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"
    protected val myAddress = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    protected val anvilAccount0 = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266"
    protected val rpcUrl = "http://10.0.2.2:8545"
    private val http = OkHttpClient()

    fun rpc(method: String, params: String): String {
        val body = """{"jsonrpc":"2.0","id":1,"method":"$method","params":$params}"""
            .toRequestBody("application/json".toMediaType())
        val req = Request.Builder().url(rpcUrl).post(body).build()
        return http.newCall(req).execute().use { it.body!!.string() }
    }

    fun balanceWei(who: String): BigInteger {
        val out = rpc("eth_getBalance", """["$who","latest"]""")
        val hex = Regex(""""result":"(0x[0-9a-fA-F]+)"""").find(out)?.groupValues?.get(1)
            ?: error("no balance in $out")
        return BigInteger(hex.removePrefix("0x"), 16)
    }

    fun save(name: String) {
        val roots = rule.onAllNodes(isRoot())
        val count = roots.fetchSemanticsNodes().size
        val bitmap = roots[count - 1].captureToImage().asAndroidBitmap()
        val dir = androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, name)).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    fun tapNav(label: String) {
        val nodes = rule.onAllNodesWithText(label).fetchSemanticsNodes()
        val navIndex = nodes.indices.maxByOrNull { nodes[it].boundsInWindow.bottom } ?: 0
        rule.onAllNodesWithText(label)[navIndex].performClick()
    }

    fun passGateIfPresent() {
        val gates = rule.onAllNodesWithText("Tick to continue").fetchSemanticsNodes()
        if (gates.isNotEmpty()) {
            rule.onNodeWithTag("scam-gate-checkbox").performClick()
            rule.onNodeWithTag("scam-gate-confirm").performClick()
        }
    }

    fun importWallet() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithText("Import recovery phrase").performClick()
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        rule.onNode(hasSetTextAction()).performTextInput(mnemonic)
        rule.onNodeWithText("Continue").performClick()
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("test-password-1")
        fields[1].performTextInput("test-password-1")
        rule.onNodeWithText("Create wallet").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 10_000)
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitForHomeTotal(30_000)
        Thread.sleep(2_000)
    }

    fun addAnvilNetwork() {
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Networks"), 10_000)
        rule.onNodeWithTag("settings-hub-networks").performClick()
        rule.waitUntilExactlyOneExists(hasText("Built in", substring = true), 10_000)
        rule.onNodeWithTag("net-name").performScrollTo()
        rule.onNodeWithTag("net-name").performTextInput("Anvil Local")
        rule.onNodeWithTag("net-chain-id").performTextInput("31337")
        rule.onNodeWithTag("net-rpc").performTextInput(rpcUrl)
        rule.onNodeWithTag("net-symbol").performTextInput("ETH")
        rule.onNodeWithTag("net-add").performScrollTo()
        rule.onNodeWithTag("net-add").performClick()
        rule.waitUntilExactlyOneExists(hasText("Anvil Local added."), 30_000)
    }

    /** From the Networks sub-screen (addAnvilNetwork's end
     *  state): Back to the hub, into Security & privacy. */
    fun openSecurityFromNetworks() {
        rule.onNodeWithText("← Back").performScrollTo()
        rule.onNodeWithText("← Back").performClick()
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
        rule.onNodeWithTag("settings-hub-security").performScrollTo()
        rule.onNodeWithTag("settings-hub-security").performClick()
        rule.waitUntilExactlyOneExists(
            hasText("Defense System report", substring = true), 10_000,
        )
    }

    fun openSecurityFromHome() {
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
        rule.onNodeWithTag("settings-hub-security").performScrollTo()
        rule.onNodeWithTag("settings-hub-security").performClick()
        rule.waitUntilExactlyOneExists(
            hasText("Defense System report", substring = true), 10_000,
        )
    }

    fun stepUpState(): ToggleableState {
        rule.onNodeWithTag("stepup-enabled").performScrollTo()
        return rule.onNodeWithTag("stepup-enabled").fetchSemanticsNode()
            .config[SemanticsProperties.ToggleableState]
    }

    /** State-aware, as in PR8StepUpTest's Q2 adaptation:
     *  read the switch, click only on a mismatch. */
    fun setStepUpToggle(wantOn: Boolean) {
        if ((stepUpState() == ToggleableState.On) != wantOn) {
            rule.onNodeWithTag("stepup-enabled").performClick()
            Thread.sleep(500)
        }
        assertEquals(wantOn, stepUpState() == ToggleableState.On)
    }

    fun clickAnvilEthRow() {
        Thread.sleep(4_000)
        var found = rule.onAllNodesWithText("Anvil Local").fetchSemanticsNodes().isNotEmpty()
        if (!found) {
            val scrollables = rule.onAllNodes(
                androidx.compose.ui.test.hasScrollAction(),
            ).fetchSemanticsNodes().size
            for (i in 0 until scrollables) {
                runCatching {
                    rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[i]
                        .performScrollToNode(hasText("Anvil Local"))
                }
                if (rule.onAllNodesWithText("Anvil Local").fetchSemanticsNodes().isNotEmpty()) {
                    found = true
                    break
                }
            }
        }
        assertTrue("custom chain row never appeared in Portfolio", found)
        Thread.sleep(1_000)
        rule.onNodeWithText("Anvil Local").performClick()
        Thread.sleep(2_000)
    }

    fun driveSendToReviewConfirm(digits: String, sendLabel: String) {
        tapNav("Portfolio")
        rule.waitUntilExactlyOneExists(hasText("Assets"), 20_000)
        clickAnvilEthRow()
        val sendDeadline = System.currentTimeMillis() + 20_000
        while (rule.onAllNodesWithText("Send").fetchSemanticsNodes().isEmpty() &&
            System.currentTimeMillis() < sendDeadline
        ) {
            Thread.sleep(250)
        }
        val sendNodes = rule.onAllNodesWithText("Send").fetchSemanticsNodes()
        assertTrue("token page Send action never appeared", sendNodes.isNotEmpty())
        val sendIndex = sendNodes.indices.minByOrNull { sendNodes[it].boundsInWindow.bottom } ?: 0
        rule.onAllNodesWithText("Send")[sendIndex].performClick()
        Thread.sleep(1_500)
        passGateIfPresent()
        rule.waitUntilExactlyOneExists(hasText("Review"), 15_000)
        rule.onAllNodes(hasSetTextAction())[0].performTextInput(anvilAccount0)
        digits.forEach { c ->
            val tag = if (c == '.') "keypad-dot" else "keypad-$c"
            rule.onNodeWithTag(tag).performScrollTo()
            rule.onNodeWithTag(tag).performClick()
            Thread.sleep(300)
        }
        rule.onNodeWithText("Review").performScrollTo()
        rule.onNodeWithText("Review").performClick()
        Thread.sleep(2_000)
        passGateIfPresent()
        rule.waitUntilExactlyOneExists(hasText(sendLabel), 20_000)
        rule.onNodeWithText(sendLabel).performScrollTo().performClick()
    }

    fun challengePresent(): Boolean =
        rule.onAllNodesWithTag("stepup-password").fetchSemanticsNodes().isNotEmpty()
}

@OptIn(ExperimentalTestApi::class)
class Q2FreshDefaultTest : Q2DriveBase() {

    @Test
    fun freshInstallDefaultOnAndFirstSendChallenges() {
        rpc("anvil_setBalance", """["$myAddress","0xDE0B6B3A7640000"]""")
        importWallet()
        addAnvilNetwork()
        openSecurityFromNetworks()
        // No stored preference anywhere in this drive: the
        // Q2 default itself must render the step-up ON,
        // with the $1,000 threshold picker.
        assertEquals(ToggleableState.On, stepUpState())
        rule.onNodeWithText("Step-up above (US dollars): $1000")
            .performScrollTo()
        rule.onNodeWithText("Step-up above (US dollars): $1000").assertExists()
        save("q2-fresh-default-on.png")

        // And the default operates: a fresh vault's first
        // unpriceable send raises the challenge before
        // anything signs.
        val before = balanceWei(anvilAccount0)
        driveSendToReviewConfirm(".1", "Send 0.1 ETH")
        rule.waitUntilExactlyOneExists(hasTestTag("stepup-password"), 30_000)
        Thread.sleep(500)
        save("q2-fresh-first-send-challenge.png")
        rule.onNodeWithTag("stepup-cancel").performClick()
        assertEquals("the cancelled send must sign nothing", before, balanceWei(anvilAccount0))
    }
}

@OptIn(ExperimentalTestApi::class)
class Q2StoredOffSetupTest : Q2DriveBase() {

    @Test
    fun storeExplicitOff() {
        importWallet()
        openSecurityFromHome()
        // The default renders ON; the user's explicit OFF
        // is the act this leg stores.
        assertEquals(ToggleableState.On, stepUpState())
        setStepUpToggle(false)
        save("q2-stored-off-setup.png")
    }
}

@OptIn(ExperimentalTestApi::class)
class Q2StoredOffRelaunchTest : Q2DriveBase() {

    @Test
    fun storedOffSurvivesRelaunchAndSendLands() {
        // Cold start after the driver's force-stop: the
        // vault is locked, the stored OFF must still load.
        rule.waitUntilExactlyOneExists(hasText("Welcome back"), 20_000)
        rule.onNode(hasSetTextAction()).performTextInput("test-password-1")
        rule.onNodeWithText("Unlock").performClick()
        rule.waitForHomeTotal(30_000)
        Thread.sleep(2_000)

        openSecurityFromHome()
        assertEquals(
            "a stored OFF must survive the Q2 flip and a relaunch",
            ToggleableState.Off, stepUpState(),
        )
        save("q2-stored-off-relaunch.png")

        // Back to the hub first: addAnvilNetwork starts
        // from the hub, and the Security sub-screen does
        // not pop back on a nav tap (verification fix).
        rule.onNodeWithText("← Back").performScrollTo()
        rule.onNodeWithText("← Back").performClick()
        rule.waitUntilExactlyOneExists(hasText("Networks"), 10_000)

        rpc("anvil_setBalance", """["$myAddress","0xDE0B6B3A7640000"]""")
        addAnvilNetwork()
        val before = balanceWei(anvilAccount0)
        driveSendToReviewConfirm(".1", "Send 0.1 ETH")
        Thread.sleep(2_500)
        assertTrue("no challenge may appear with a stored OFF", !challengePresent())
        rule.waitUntilExactlyOneExists(hasText("Payment confirmed"), 60_000)
        assertEquals(
            before + BigInteger("100000000000000000"), balanceWei(anvilAccount0),
        )
    }
}
