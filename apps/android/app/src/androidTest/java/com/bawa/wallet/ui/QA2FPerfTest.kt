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

import android.os.Handler
import android.os.HandlerThread
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.bawa.wallet.MainActivity
import java.io.File
import org.junit.After
import org.junit.Rule
import org.junit.Test

/**
 * QA2-F (v2): scripted scroll drives with an in-process FrameMetrics
 * collector (the app process dies after each instrument run, so
 * post-hoc adb gfxinfo reads nothing). Metrics land in
 * qa2/perf-<surface>.txt: total frames, janky (>16.7 ms), severe
 * (>50 ms), p50/p95/max total duration. Emulator-observed only.
 */
@OptIn(ExperimentalTestApi::class)
class QA2FPerfTest {

    @After
    fun assertNoSwallowedFailures() {
        qaAssertNoNavFailures("QA2FPerfTest")
    }

    // JOB5-WAVE3J2 (F-01): class-level teardown — a tour
    // that recorded any failed step/save fails here even
    // if it never reached its QA2.flushLog call.
    @After
    fun qa2AssertNoRecordedStepFailures() {
        QA2.assertNoFailures("QA2FPerfTest")
    }
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val durationsNs = mutableListOf<Long>()
    private var thread: HandlerThread? = null
    private val listener = Window.OnFrameMetricsAvailableListener { _, fm, _ ->
        synchronized(durationsNs) {
            durationsNs.add(fm.getMetric(FrameMetrics.TOTAL_DURATION))
        }
    }

    private fun resumedActivity(): MainActivity? {
        var result: MainActivity? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val acts = ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(Stage.RESUMED)
            result = acts.firstOrNull() as? MainActivity
        }
        return result
    }

    private fun startCollecting() {
        thread = HandlerThread("qa2-frames").apply { start() }
        val handler = Handler(thread!!.looper)
        val activity = resumedActivity()
        QA2.note("perf activity=${activity != null}")
        activity?.let {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                it.window.addOnFrameMetricsAvailableListener(listener, handler)
            }
        }
    }

    private fun stopAndWrite(name: String) {
        resumedActivity()?.let { activity ->
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                qaRunCatching("QA2FPerfTest.kt:82") {
                    activity.window.removeOnFrameMetricsAvailableListener(listener)
                }
            }
        }
        thread?.quitSafely()
        val sorted = synchronized(durationsNs) { durationsNs.sorted() }
        if (sorted.isEmpty()) {
            File(QA2.dir(), "perf-$name.txt").writeText("no frames recorded\n")
            return
        }
        val ms = sorted.map { it / 1_000_000.0 }
        val janky = ms.count { it > 16.7 }
        val severe = ms.count { it > 50.0 }
        fun pct(p: Double) = ms[minOf(ms.size - 1, (ms.size * p).toInt())]
        val text = buildString {
            append("surface=").append(name).append('\n')
            append("frames=").append(ms.size).append('\n')
            append("janky>16.7ms=").append(janky)
            append(" (").append(String.format("%.1f", 100.0 * janky / ms.size)).append("%)\n")
            append("severe>50ms=").append(severe).append('\n')
            append("p50ms=").append(String.format("%.2f", pct(0.50))).append('\n')
            append("p95ms=").append(String.format("%.2f", pct(0.95))).append('\n')
            append("maxms=").append(String.format("%.2f", ms.last())).append('\n')
        }
        File(QA2.dir(), "perf-$name.txt").writeText(text)
    }

    private fun fling(n: Int) {
        repeat(n) {
            rule.onRoot().performTouchInput { swipeUp() }
            QA2.sleep(350)
        }
        rule.waitForIdle()
    }

    @Test
    fun perfPortfolio() {
        QA2.unlockIfNeeded(rule)
        startCollecting()
        QA2.tapNav(rule, "Portfolio")
        rule.waitForHomeTotal(15_000)
        QA2.sleep(4_000)
        rule.waitForIdle()
        fling(8)
        QA2.save(rule, "perf-portfolio-end")
        stopAndWrite("portfolio")
        QA2.flushLog("F-portfolio")
    }

    @Test
    fun perfActivity() {
        QA2.unlockIfNeeded(rule)
        startCollecting()
        QA2.tapNav(rule, "Portfolio")
        rule.waitForHomeTotal(15_000)
        rule.onNode(androidx.compose.ui.test.hasScrollAction())
            .performScrollToNode(hasTestTag("activity-open"))
        rule.onNodeWithTag("activity-open").performClick()
        QA2.sleep(10_000)
        rule.waitForIdle()
        fling(8)
        QA2.save(rule, "perf-activity-end")
        stopAndWrite("activity")
        QA2.flushLog("F-activity")
    }

    @Test
    fun perfTokenPage() {
        QA2.unlockIfNeeded(rule)
        startCollecting()
        QA2.tapNav(rule, "Portfolio")
        rule.waitForHomeTotal(15_000)
        QA2.sleep(3_000)
        // The ETH row may sit below the fold (the list re-sorts
        // live); scroll it into composition before tapping.
        rule.onNode(androidx.compose.ui.test.hasScrollAction())
            .performScrollToNode(hasText("Ethereum"))
        rule.onAllNodesWithText("Ethereum")[0].performClick()
        // The chart may sit in its unavailable state in this
        // environment; the position card is the stable landmark.
        rule.waitUntilExactlyOneExists(hasText("Your position", substring = true), 20_000)
        QA2.sleep(4_000)
        rule.waitForIdle()
        qaRunCatching("QA2FPerfTest.kt:166") { rule.onNodeWithText("7D").performClick() }
        QA2.sleep(1_500)
        qaRunCatching("QA2FPerfTest.kt:168") { rule.onNodeWithText("30D").performClick() }
        QA2.sleep(1_500)
        qaRunCatching("QA2FPerfTest.kt:170") { rule.onNodeWithText("24H").performClick() }
        QA2.sleep(1_000)
        fling(5)
        QA2.save(rule, "perf-token-end")
        stopAndWrite("token")
        QA2.flushLog("F-token")
    }

    @Test
    fun perfCollectibles() {
        QA2.unlockIfNeeded(rule)
        startCollecting()
        QA2.tapNav(rule, "Portfolio")
        rule.waitForHomeTotal(15_000)
        QA2.sleep(2_000)
        val seg = rule.onAllNodesWithText("Collectibles").fetchSemanticsNodes()
        if (seg.isNotEmpty()) {
            rule.onAllNodesWithText("Collectibles")[0].performClick()
        }
        QA2.sleep(4_000)
        rule.waitForIdle()
        fling(6)
        QA2.save(rule, "perf-collectibles-end")
        stopAndWrite("collectibles")
        QA2.flushLog("F-collectibles")
    }

    @Test
    fun perfSettingsHub() {
        QA2.unlockIfNeeded(rule)
        startCollecting()
        QA2.tapNav(rule, "Settings")
        rule.waitUntilExactlyOneExists(hasText("Security & privacy"), 10_000)
        QA2.sleep(1_500)
        rule.waitForIdle()
        fling(4)
        QA2.save(rule, "perf-hub-end")
        stopAndWrite("hub")
        QA2.flushLog("F-hub")
    }
}
