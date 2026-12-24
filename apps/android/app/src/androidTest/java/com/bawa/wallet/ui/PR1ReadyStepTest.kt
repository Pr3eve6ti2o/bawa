package com.bawa.wallet.ui

import com.bawa.wallet.engine.SeedMaterial

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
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

/**
 * PR-1 verification harness (branches/PR-1-onboarding-completion.md):
 * the ready step ends both journeys — create lands on "Your
 * wallet is ready", import on "Wallet restored", neither shows
 * the counted "Step N of 4" header; Receive opens the Receive
 * tab, Skip lands in the app. The restored-empty explainer
 * renders on an imported wallet's checked-empty home, never on
 * a created wallet's empty home, and disappears once the
 * imported wallet holds something (funded leg: Anvil Local).
 *
 * Run method-by-method with `pm clear` before each method
 * (every method starts from a fresh install).
 */
@OptIn(ExperimentalTestApi::class)
class PR1ReadyStepTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"
    private val expectedAddress = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val anvilUrl = "http://10.0.2.2:8545"

    private fun save(name: String) = saveRootCapture(rule, name)

    // ---- create corridor (RP1F mechanics, correct picks only) ----

    private fun allTexts(): List<String> {
        val out = mutableListOf<String>()
        fun walk(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            node.children.forEach(::walk)
        }
        walk(rule.onRoot().fetchSemanticsNode())
        return out
    }

    private val cellPattern = Regex("""^(\d+)\.\s+(.+)$""")

    private fun gridCells(): Map<Int, String> =
        allTexts().mapNotNull { text ->
            cellPattern.matchEntire(text)?.let { m ->
                m.groupValues[1].toInt() to m.groupValues[2]
            }
        }.toMap()

    private fun tapChipUntil(text: String, slotIndex: Int, expectedCell: String) {
        val count = rule.onAllNodesWithText(text).fetchSemanticsNodes().size
        for (i in 0 until count) {
            rule.onAllNodesWithText(text)[i].performScrollTo()
            rule.onAllNodesWithText(text)[i].performClick()
            rule.waitForIdle()
            if (gridCells()[slotIndex + 1] == expectedCell) return
            if (rule.onAllNodesWithText("Step 4 of 4").fetchSemanticsNodes().isNotEmpty()) return
        }
        throw AssertionError("chip '$text' never filled slot ${slotIndex + 1}")
    }

    /** Drives the full create corridor and stops ON the ready step. */
    private fun createToReadyStep() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithText("Create new wallet").performClick()
        rule.waitUntilExactlyOneExists(hasText("Step 1 of 4"), 10_000)
        rule.onNodeWithTag("backup-intro-continue").performClick()
        rule.waitUntilExactlyOneExists(hasText("Step 2 of 4"), 10_000)
        rule.onNodeWithTag("backup-reveal").performScrollTo()
        rule.onNodeWithTag("backup-reveal").performClick()
        rule.waitForIdle()
        val words = (1..24).map { pos -> gridCells().getValue(pos) }
        rule.onNodeWithTag("backup-ack").performScrollTo().performClick()
        rule.onNodeWithText("I\'ve written them down").performScrollTo()
        rule.waitUntil(10_000) {
            try {
                rule.onNodeWithText("I've written them down")
                    .assertIsEnabled(); true
            } catch (e: AssertionError) { false }
        }
        rule.onNodeWithText("I've written them down").performClick()
        rule.waitUntilExactlyOneExists(hasText("Step 3 of 4"), 10_000)
        val slots = gridCells().filterValues { it == "?" }.keys.map { it - 1 }.sorted()
        assertEquals(4, slots.size)
        for (slot in slots) {
            tapChipUntil(words[slot], slot, words[slot])
        }
        rule.waitUntilExactlyOneExists(hasText("Step 4 of 4"), 10_000)
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("test-password-1")
        fields[1].performTextInput("test-password-1")
        rule.onNodeWithText("Create wallet").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("ready-receive"), 15_000)
    }

    /** Drives the import journey and stops ON the ready step. */
    private fun importToReadyStep(phrase: String = mnemonic) {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        rule.onNodeWithText("Import recovery phrase").performClick()
        rule.waitUntilExactlyOneExists(hasSetTextAction(), 10_000)
        rule.onNode(hasSetTextAction()).performTextInput(phrase)
        rule.onNodeWithText("Continue").performClick()
        rule.waitUntilExactlyOneExists(hasText("Create wallet"), 10_000)
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("test-password-1")
        fields[1].performTextInput("test-password-1")
        rule.onNodeWithText("Create wallet").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("ready-receive"), 15_000)
    }

    private fun assertNoProgressHeader() {
        assertEquals(
            "the ready step is uncounted — no 'Step N of 4' anywhere",
            0,
            rule.onAllNodesWithText("of 4", substring = true).fetchSemanticsNodes().size,
        )
    }

    private fun skipToPortfolio() {
        rule.onNodeWithTag("ready-skip").performClick()
        rule.waitForHomeTotal(30_000)
    }

    private fun waitForTagCount(tag: String, expected: Int, timeoutMs: Long) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (onAllNodesWithTag(tag).fetchSemanticsNodes().size == expected) return
            Thread.sleep(2_000)
            rule.waitForIdle()
        }
        assertEquals(
            "tag $tag count within ${timeoutMs}ms",
            expected,
            onAllNodesWithTag(tag).fetchSemanticsNodes().size,
        )
    }

    // ---- the drives ----

    @Test
    fun create_readyStep_receiveOpensReceive() {
        createToReadyStep()
        rule.onNodeWithText("Your wallet is ready").assertIsDisplayed()
        assertNoProgressHeader()
        rule.onNodeWithTag("ready-address").assertExists()
        save("pr1-ready-create-light.png")

        // The address block's tap opens the address sheet
        // (full address + Copy), as everywhere in flows. A
        // created wallet's address is its own — the sheet is
        // asserted by its tags and the address shape.
        rule.onNodeWithTag("ready-address").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("address-sheet-full"), 10_000)
        val sheetText = rule.onNodeWithTag("address-sheet-full")
            .fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)
            ?.first()?.text.orEmpty()
        assertTrue(
            "the sheet shows the full unspaced address: $sheetText",
            sheetText.matches(Regex("^0x[0-9a-fA-F]{40}$")),
        )
        rule.onNodeWithTag("address-sheet-copy").assertExists()
        rule.onNodeWithText("Close").performClick()
        rule.waitForIdle()

        rule.onNodeWithTag("ready-receive").performClick()
        // The Receive tab opens (the pendingShortcut one-shot):
        // R2 QR-first receive renders its asset selector.
        rule.waitUntilExactlyOneExists(hasTestTag("receive-asset-selector"), 15_000)
        save("pr1-ready-receive-open.png")
    }

    @Test
    fun create_readyStepSkip_createdEmptyHomeHasNoRestoreNote() {
        createToReadyStep()
        rule.onNodeWithText("Your wallet is ready").assertIsDisplayed()
        assertNoProgressHeader()
        save("pr1-ready-create-dark.png")
        skipToPortfolio()
        // The created wallet reads zero everywhere: the home
        // settles (the asset list publishes — the header count
        // line appears) and the restore explainer must NOT
        // render — CREATED is expected-empty.
        val deadline = System.currentTimeMillis() + 90_000
        while (System.currentTimeMillis() < deadline &&
            rule.onAllNodesWithText("assets", substring = true).fetchSemanticsNodes().isEmpty()
        ) {
            Thread.sleep(2_000)
            rule.waitForIdle()
        }
        assertTrue(
            "the asset list never published",
            rule.onAllNodesWithText("assets", substring = true).fetchSemanticsNodes().isNotEmpty(),
        )
        // Give the settled-zero evaluation a beat past publish.
        Thread.sleep(3_000)
        rule.waitForIdle()
        assertEquals(
            "a created wallet's zero home shows no restore note",
            0,
            onAllNodesWithTag("home-empty-restore-note").fetchSemanticsNodes().size,
        )
        save("pr1-created-empty-home.png")
    }

    @Test
    fun import_readyStepRestored_emptyHomeShowsExplainer() {
        importToReadyStep(com.bawa.wallet.engine.KeyEngine.createMnemonic())
        rule.onNodeWithText("Wallet restored").assertIsDisplayed()
        assertNoProgressHeader()
        save("pr1-ready-import.png")
        skipToPortfolio()
        // The test account reads empty on the AVD's networks:
        // the imported + checked-empty home carries the
        // derivation-path explainer.
        waitForTagCount("home-empty-restore-note", 1, 120_000)
        rule.onNodeWithText("derivation path may differ", substring = true).assertExists()
        save("pr1-home-restore-note.png")
    }

    @Test
    fun import_fundedViaAnvilLocal_noteDisappears() {
        val phrase = com.bawa.wallet.engine.KeyEngine.createMnemonic()
        val address = com.bawa.wallet.engine.KeyEngine.evmAddress(SeedMaterial(phrase), 0)
        importToReadyStep(phrase)
        skipToPortfolio()
        waitForTagCount("home-empty-restore-note", 1, 120_000)

        // Fund the account on the local Anvil chain, then add
        // that chain as a custom network (B25's form): the
        // portfolio is no longer zero, and the explainer —
        // which is a property of the settled zero state —
        // must go.
        rpc("anvil_setBalance", """["$address","0xDE0B6B3A7640000"]""")
        tapNav("Settings")
        rule.waitUntilExactlyOneExists(hasTestTag("settings-hub-networks"), 10_000)
        rule.onNodeWithTag("settings-hub-networks").performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("net-name"), 10_000)
        rule.onNodeWithTag("net-name").performScrollTo()
        rule.onNodeWithTag("net-name").performTextInput("Anvil Local")
        rule.onNodeWithTag("net-chain-id").performTextInput("31337")
        rule.onNodeWithTag("net-rpc").performTextInput(anvilUrl)
        rule.onNodeWithTag("net-symbol").performTextInput("ETH")
        rule.onNodeWithTag("net-add").performScrollTo()
        rule.onNodeWithTag("net-add").performClick()
        rule.waitUntilExactlyOneExists(hasText("Anvil Local"), 15_000)
        tapNav("Portfolio")
        waitForTagCount("home-empty-restore-note", 0, 90_000)
        save("pr1-home-funded.png")
    }

    // ---- helpers ----

    private fun tapNav(label: String) = tapBottomNav(rule, label)

    private fun rpc(method: String, params: String): String {
        val body = """{"jsonrpc":"2.0","id":1,"method":"$method","params":$params}"""
            .toRequestBody("application/json".toMediaType())
        val req = Request.Builder().url(anvilUrl).post(body).build()
        return OkHttpClient().newCall(req).execute().use { it.body!!.string() }
    }

    private fun onAllNodesWithTag(tag: String) =
        rule.onAllNodes(hasTestTag(tag))
}
