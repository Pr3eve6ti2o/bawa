package com.bawa.wallet.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTextInput
import org.junit.Test

/**
 * Set-a-password section: capture + create flow end to end.
 * Logs whether "Extra word (advanced)" is present so the
 * before/after runs are comparable artefacts.
 */
@OptIn(ExperimentalTestApi::class)
class PasswordSectionCaptureTest : Makeover3CaptureBase() {
    @Test
    fun passwordSectionTour() {
        rule.waitUntilExactlyOneExists(hasText("Create new wallet"), 30_000)
        Thread.sleep(1_000)
        clickText("Create new wallet")
        Thread.sleep(1_500)
        // Backup intro: defer (phrase never shown/captured).
        if (hasTextNow("Remind me later")) clickText("Remind me later")
        rule.waitUntilExactlyOneExists(hasText("Set a password"), 15_000)
        Thread.sleep(1_500)
        log(
            "PW extraWordPresent=" +
                rule.onAllNodesWithText("Extra word (advanced)")
                    .fetchSemanticsNodes().isNotEmpty(),
        )
        save("di-password.png")
        // Complete create end to end.
        val inputs = rule.onAllNodes(hasSetTextAction())
        inputs[0].performTextInput(password)
        inputs[1].performTextInput(password)
        clickText("Create wallet")
        rule.waitUntilExactlyOneExists(hasTestTag("ready-skip"), 30_000)
        save("di-ready.png")
        clickTag("ready-skip")
        Thread.sleep(3_000)
        save("di-home-after-create.png")
        log("PW DONE home=" + hasTextNow("Browser"))
    }
}
