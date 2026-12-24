package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MAKEOVER III Step 4 D9: third-critique pins. Each asserts
 * the mechanism that carries a D9 fix, so a refactor that
 * drops it fails here instead of silently re-slicing the
 * hub footer or re-inviting a tap into an error.
 */
class Makeover3D9Test {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    @Test fun hubBrandFooterIsCompactRow() {
        // VA-16 (batch 5) supersedes D9: the footer is gone
        // entirely (About carries name + version), so it
        // can never slice below the pinned Lock. Identity
        // name goes through displayName, as Manage/Home.
        val settings = read("ui/screens/Settings.kt")
        assertTrue(!settings.contains("settings-hub-brand-footer"))
        val identity = settings.substringAfter("settings-hub-identity")
            .substringBefore("settings-hub-security")
        assertTrue(identity.contains("ManageWalletPolicy.displayName"))
        assertTrue(!identity.contains("hubAccount?.name"))
    }

    @Test fun contactsAddNamesBlocker() {
        val settings = read("ui/screens/Settings.kt")
        val add = settings.substringAfter("settings_add_to_address_book")
            .take(600)
        // D9: filled primary with empty fields answered a tap
        // with a top-of-screen error. It now stays disabled
        // and names the missing step.
        assertTrue(add.contains("R.string.settings_enter_a_name")) // SA-01
        assertTrue(add.contains("R.string.settings_enter_valid_address")) // SA-01
        assertTrue(add.contains("isValidEvmAddress"))
    }

    @Test fun batchReviewNamesBlankLegBlocker() {
        val batch = read("ui/screens/BatchSend.kt")
        val review = batch.substringAfter("R.string.batch_review_batch").take(800)
        // D9: asset alone enabled Review; empty recipients
        // landed in a review of BLOCKED legs.
        assertTrue(review.contains("R.string.batch_enter_recipients")) // SA-01
        assertTrue(review.contains("R.string.batch_enter_amounts")) // SA-01 batch8
        assertTrue(review.contains("it.recipient.isBlank()"))
    }

    @Test fun settingsSubScreenSystemBackReturnsToHub() {
        val settings = read("ui/screens/Settings.kt")
        // D9: sub-screens compose inside the Settings tab,
        // outside AppRoot's overlay BackHandler — system
        // back exited the app from Security.
        assertTrue(
            settings.contains(
                "BackHandler(enabled = subScreen != null)",
            ),
        )
        // Same class in Send: batch is a stage of the tab.
        val send = read("ui/screens/Send.kt")
        assertTrue(
            send.contains("BackHandler(enabled = showBatch)"),
        )
    }
}
