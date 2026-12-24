package com.bawa.wallet

import com.bawa.wallet.ui.theme.SizeTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * RETEST10H static-gates regression pins (16 Dec 2026):
 * R-06 lint baseline, R-07 unused resources, R-08 spotless
 * parse error, R-09 clickable roles, SA-27 dp tokens.
 * Source pins only — no emulator, no behaviour change.
 */
class StaticGatesRetest10hTest {

    private fun root(): File {
        var dir = File(System.getProperty("user.dir"))
        repeat(4) {
            if (File(dir, "app/src/main").isDirectory) return dir
            if (File(dir, "src/main").isDirectory) return dir.parentFile
            dir = dir.parentFile ?: dir
        }
        error("project root not found")
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    private fun mainKt(rel: String): String =
        read("app/src/main/java/com/bawa/wallet/$rel")

    @Test
    fun audfFilesHaveNoStackedKDoc() {
        // R-08: a KDoc preceded by a KDoc is a ktlint
        // parse-level error that aborts spotlessCheck.
        for (name in listOf(
            "AUDFBatchRunnerTest", "AUDFHarnessTest",
            "AUDFNonEvmOwnershipTest", "AUDFSolanaEncodingSendTest",
        )) {
            val src = read(
                "app/src/androidTest/java/com/bawa/wallet/ui/$name.kt",
            )
            assertFalse(name, src.contains("*/\n\n/** AUD-002"))
            assertTrue(name, src.contains("AUD-002: the runner's"))
        }
    }

    @Test
    fun unusedResourcesStayRemoved() {
        // R-07: zero-reference resources removed; the widget
        // colours/drawable were already gone.
        val deadStrings = listOf(
            "gastracker_gwei", "gastracker_reading_fees",
            "settings_app", "settings_wallet",
            "positions_your_positions",
            "gastracker_live_network_fees_read_from_the_network_itself_the_same_figu",
        )
        for (rel in listOf(
            "app/src/main/res/values/strings.xml",
        )) {
            val xml = read(rel)
            for (name in deadStrings) {
                assertFalse("$rel $name", xml.contains("name=\"$name\""))
            }
        }
        for (name in listOf(
            "empty_activity", "empty_approvals", "empty_positions",
            "empty_search", "empty_watch",
        )) {
            assertFalse(
                name,
                File(
                    root(),
                    "app/src/main/res/drawable-nodpi/$name.webp",
                ).exists(),
            )
        }
        val colors = read("app/src/main/res/values/colors.xml")
        assertFalse(colors.contains("widget_row"))
        assertFalse(colors.contains("widget_accent"))
    }

    @Test
    fun fixedClickablesCarryRoles() {
        // R-09: bare clickable{} exposes no Role to TalkBack.
        // Wave30: contact chip clickable gained clip +
        // paired ripple; role assertion follows the form.
        assertTrue(
            mainKt("ui/screens/Send.kt").contains(
                "role = androidx.compose.ui.semantics.Role.Button,\n" +
                    "                            ) { onPick(entry) }",
            ),
        )
        // Wave6: Xpub rows are HouseRow species; the role
        // lives in HouseKit's clickable (Integration2 pin).
        assertTrue(
            mainKt("ui/screens/XpubAddresses.kt").contains(
                "onClick = { selected = item }",
            ),
        )
        // Wave32: HouseRow role is an opt-in parameter
        // (default Role.Button); assertion follows form.
        // Wave34: HouseRow clickable gained paired
        // ripple; role assertion follows the form.
        assertTrue(
            mainKt("ui/screens/HouseKit.kt").contains(
                "enabled = enabled, role = role,",
            ),
        )
        // Wave36: NonEvm QR clickable gained no-ripple +
        // onClickLabel; role assertion follows the form.
        assertTrue(
            mainKt("ui/screens/NonEvm.kt").contains(
                "role = androidx.compose.ui.semantics.Role.Button,\n" +
                    "                onClickLabel = stringResource(R.string.receive_enlarge_qr),",
            ),
        )
        assertTrue(
            mainKt("ui/screens/Activity.kt").contains("role = Role.Button,"),
        )
        // Cosmos validator rows are a radio choice, not a button.
        val positions = mainKt("ui/screens/Positions.kt")
        assertTrue(positions.contains(".selectable("))
        assertTrue(positions.contains("Role.RadioButton"))
        assertTrue(positions.contains("enabled = !validator.jailed"))
    }

    @Test
    fun lintBaselineNoLongerHidesFixedErrors() {
        // R-06: real errors fixed in source, stale entries pruned.
        val baseline = read("app/lint-baseline.xml")
        for (id in listOf(
            "MissingPermission", "UnsafeOptInUsageError",
            "RememberReturnType", "StateFlowValueCalledInComposition",
            "LogNotTimber", "IconDuplicates", "InlinedApi",
        )) {
            assertFalse(id, baseline.contains("id=\"$id\""))
        }
        assertTrue(
            read("app/src/main/AndroidManifest.xml")
                .contains("android.permission.VIBRATE"),
        )
        assertTrue(
            mainKt("ui/screens/Scan.kt")
                .contains("androidx.camera.core.ExperimentalGetImage::class"),
        )
        assertTrue(mainKt("ui/screens/Send.kt").contains("vm.pendingScanned = null"))
    }

    @Test
    fun tokenisedClustersHaveNoDpLiterals() {
        // SA-27: value-identical token substitutions.
        val dpLiteral = Regex("""\d+(\.\d+)?\.dp""")
        for (rel in listOf(
            "ui/screens/LearnLiveUi.kt",
            "ui/screens/PriceChart.kt",
            "ui/screens/XpubAddresses.kt",
        )) {
            assertFalse(rel, dpLiteral.containsMatchIn(mainKt(rel)))
        }
        assertEquals(2f, SizeTokens.ChartLineStroke.value)
        assertEquals(1.5f, SizeTokens.ChartLineStrokeThin.value)
        assertEquals(3.5f, SizeTokens.ChartMarkerRadius.value)
        assertEquals(56f, SizeTokens.LearnThumb.value)
        assertEquals(200f, SizeTokens.ArticleHeroHeight.value)
    }
}
