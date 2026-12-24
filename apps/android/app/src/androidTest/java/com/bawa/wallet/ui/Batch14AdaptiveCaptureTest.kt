package com.bawa.wallet.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * BATCH14 all-phones adaptive matrix (Worker A): the REAL app
 * at one window geometry per instrumentation run. The VM
 * driver sets wm size/density + font_scale, passes -e label,
 * and this captures Home/Send/Swap/More (or the gate screen
 * when locked/onboarding) plus metrics + system insets +
 * nav-label bounds to rt-results.txt. Sleep+poll only, no
 * waitForIdle (batch8 NFT ComposeNotIdle lesson). Test code
 * only; public test password only.
 */
@OptIn(ExperimentalTestApi::class)
class Batch14AdaptiveCaptureTest : RtBase() {

    private fun sleep(ms: Long) = Thread.sleep(ms)

    private fun shot(name: String) {
        try {
            val roots = rule.onAllNodes(isRoot()).fetchSemanticsNodes()
            val idx = roots.indices.maxByOrNull {
                roots[it].boundsInWindow.width * roots[it].boundsInWindow.height
            } ?: 0
            val bitmap = rule.onAllNodes(isRoot())[idx]
                .captureToImage().asAndroidBitmap()
            val dir = InstrumentationRegistry.getInstrumentation()
                .targetContext.getExternalFilesDir(null)
            FileOutputStream(File(dir, name)).use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            RtLog.line("SHOT $name ${bitmap.width}x${bitmap.height}")
        } catch (t: Throwable) {
            RtLog.line("SHOT-FAIL $name ${t.javaClass.simpleName}: ${t.message?.take(140)}")
        }
    }

    private fun metrics(label: String) {
        val c = rule.activity.resources.configuration
        val dm = rule.activity.resources.displayMetrics
        val insets = rule.activity.window.decorView.rootWindowInsets
        fun ins(type: Int): String {
            val i = insets?.getInsets(type)
            return if (i == null) "?" else "${i.left},${i.top},${i.right},${i.bottom}"
        }
        RtLog.line(
            "METRICS[$label] densityDpi=${c.densityDpi} fontScale=${c.fontScale} " +
                "dp=${c.screenWidthDp}x${c.screenHeightDp} px=${dm.widthPixels}x${dm.heightPixels} " +
                "statusBars=${ins(android.view.WindowInsets.Type.statusBars())} " +
                "navBars=${ins(android.view.WindowInsets.Type.navigationBars())} " +
                "cutout=${ins(android.view.WindowInsets.Type.displayCutout())}",
        )
    }

    private fun unlockIfNeeded() {
        if (has("Welcome back")) {
            runCatching {
                rule.onNode(hasSetTextAction()).performTextInput("test-password-1")
                tapText("Unlock")
            }
            sleep(2_500)
        }
    }

    private fun nav(tag: String) {
        unlockIfNeeded()
        runCatching { rule.onNodeWithTag(tag).performClick() }
        sleep(1_600)
        unlockIfNeeded()
    }

    @Test
    fun matrix() {
        val label = InstrumentationRegistry.getArguments()
            .getString("label") ?: "geom"
        runCatching {
            rule.activity.getSharedPreferences(
                com.bawa.wallet.SettingsPrefs.NAME,
                android.content.Context.MODE_PRIVATE,
            ).edit().putInt("autolock_minutes", 30).apply()
        }
        sleep(2_500)
        metrics(label)
        if (has("Welcome back") || has("Create new wallet")) {
            shot("batch14-$label-gate.png")
            dump("gate-$label")
        }
        unlockIfNeeded()
        sleep(1_500)
        shot("batch14-$label-home.png")
        dump("home-$label")
        nav("nav-send"); shot("batch14-$label-send.png")
        nav("nav-swap"); shot("batch14-$label-swap.png")
        nav("nav-more"); shot("batch14-$label-more.png")
        dump("more-$label")
        nav("nav-home"); shot("batch14-$label-home2.png")
        metrics(label)
        RtLog.line("DONE $label")
    }
}
