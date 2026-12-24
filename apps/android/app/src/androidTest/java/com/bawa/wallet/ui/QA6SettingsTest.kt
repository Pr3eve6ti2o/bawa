package com.bawa.wallet.ui

/**
 * Fixture protocol (F5, DL-210): REAL-APP class. It assumes
 * the starting state its first wait/assert names (vault-less
 * Welcome for import/create drives, an existing vault for
 * unlock/watch drives). Run it after `pm clear` unless the
 * class KDoc records a paired-class protocol; running it
 * after a class that leaves a different vault state fails
 * at the first wait, by design — that failure is fixture
 * mismatch, not necessarily a product regression.
 */

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.bawa.wallet.MainActivity
import org.junit.After
import org.junit.Rule
import org.junit.Test

/**
 * QA pass: Settings hub (light), Security & privacy (Defense,
 * Device, Backup states), Widget section + enabling the three
 * widget features, Alerts, Gas tracker, Appearance, Networks,
 * Contacts, Advanced (API keys / about).
 */
@OptIn(ExperimentalTestApi::class)
class QA6SettingsTest {

    // JOB5-WAVE3J2 (F-01): class-level teardown — this tour
    // fails at completion if any qaBack / in-app-back
    // navigation failure was swallowed and recorded.
    @After
    fun qaAssertNoRecordedNavFailures() {
        qaAssertNoNavFailures("QA6SettingsTest")
    }

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun scrollToText(text: String, substring: Boolean = false) {
        // Scroll the container until the text composes —
        // performScrollTo on an uncomposed node silently
        // no-ops (run 3's qa-41..43 duplicated the top).
        qaRunCatching("QA6SettingsTest.kt:42") {
            rule.onAllNodes(hasScrollAction())[0]
                .performScrollToNode(hasText(text, substring = substring))
        }
        qaSleep(700)
    }

    @Test
    fun settingsJourney() {
        qaImport(rule)
        qaOpenSettingsHub(rule)
        qaSleep(1_500)
        qaSave(rule, "qa-39-settings-hub-light.png")

        // Security & privacy.
        qaOpenSettingsSub(rule, "settings-hub-security")
        qaSleep(1_500)
        qaSave(rule, "qa-40-security-top.png")
        scrollToText("Defense System report", substring = true)
        qaSave(rule, "qa-41-security-defense.png")
        qaRunCatching("QA6SettingsTest.kt:62") {
            rule.onAllNodes(hasScrollAction())[0]
                .performScrollToNode(hasTestTag("device-trust-headline"))
        }
        qaSleep(800)
        qaSave(rule, "qa-42-security-device.png")
        // Backup state line lives in the same screen (PR-8/Q1).
        scrollToText("Backed up", substring = true)
        qaSave(rule, "qa-43-security-backup.png")
        if (!qaTapInAppBack(rule)) qaBack()

        // Appearance.
        qaRunCatching("QA6SettingsTest.kt:106") {
            qaOpenSettingsSub(rule, "settings-hub-appearance")
            qaSleep(1_200)
            qaSave(rule, "qa-47-appearance.png")
            if (!qaTapInAppBack(rule)) qaBack()
        }

        // Networks.
        qaRunCatching("QA6SettingsTest.kt:114") {
            qaOpenSettingsSub(rule, "settings-hub-networks")
            qaSleep(1_500)
            qaSave(rule, "qa-48-networks.png")
            if (!qaTapInAppBack(rule)) qaBack()
        }

        // Contacts live in More only (current IA).
        qaRunCatching("QA6SettingsTest.kt:122") {
            qaOpenMoreRow(rule, "more-contacts")
            qaSleep(1_500)
            qaSave(rule, "qa-49-contacts.png")
            if (!qaTapInAppBack(rule)) qaBack()
        }

        // Advanced (scrolled). Re-enter the hub first:
        // Contacts is an overlay over More.
        qaRunCatching("QA6SettingsTest.kt:138") {
            qaOpenSettingsHub(rule)
            qaOpenSettingsSub(rule, "settings-hub-advanced")
            qaSleep(1_500)
            qaSave(rule, "qa-51-advanced-apikeys.png")
            scrollToText("About", substring = true)
            qaSave(rule, "qa-52-advanced-scrolled.png")
            if (!qaTapInAppBack(rule)) qaBack()
        }

        // Approvals via More (empty/populated state as-is).
        qaRunCatching("QA6SettingsTest.kt:148") {
            qaOpenMoreRow(rule, "more-approvals")
            qaSleep(3_000)
            qaSave(rule, "qa-53-approvals.png")
            if (!qaTapInAppBack(rule)) qaBack()
        }
    }
}
