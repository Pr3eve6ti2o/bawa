package com.bawa.wallet.ui
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.bawa.wallet.MainActivity
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
/** Full-screen same-state captures via captureToImage (in-process). */
class RedoScreenCaptureTest {
 @get:Rule val rule = createAndroidComposeRule<MainActivity>()
 private fun save(name: String) {
  rule.waitForIdle(); Thread.sleep(1500); rule.waitForIdle()
  val roots = rule.onAllNodes(isRoot())
  var best: Bitmap? = null; var bestScore = -1
  for (i in 0 until roots.fetchSemanticsNodes().size) {
   val b = roots[i].captureToImage().asAndroidBitmap()
   var score = 0; val px = IntArray(b.width * b.height)
   b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
   for (c in px) if (c != -1 && c != 0) score++
   if (score > bestScore) { bestScore = score; best = b }
  }
  val dir = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
   .targetContext.getExternalFilesDir(null)
  FileOutputStream(File(dir, name)).use { best!!.compress(Bitmap.CompressFormat.PNG, 100, it) }
 }
 private fun tapText(text: String) {
  val nodes = rule.onAllNodesWithText(text)
  nodes[nodes.fetchSemanticsNodes().size - 1].performClick(); rule.waitForIdle()
 }
 @Test fun captureScreens() {
  rule.waitForIdle(); Thread.sleep(2000)
  // Unlock fixture vault if needed.
  runCatching {
   rule.onNodeWithText("Password").performTextInput("Test1234x")
   rule.onNodeWithText("Unlock").performClick()
  }
  rule.waitForIdle(); Thread.sleep(6000); rule.waitForIdle()
  save("screen-home.png")
  // Mid-press Deposit.
  runCatching {
   rule.onNodeWithTag("home-action-receive").performTouchInput { down(center) }
   Thread.sleep(400); save("screen-home-pressed.png")
   rule.onNodeWithTag("home-action-receive").performTouchInput { up() }
   rule.waitForIdle(); Thread.sleep(1000)
   androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
    .sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
   rule.waitForIdle(); Thread.sleep(1500)
  }
  runCatching { tapText("Swap"); Thread.sleep(3000); save("screen-swap.png") }
  runCatching {
   rule.onNodeWithTag("swap-buy-pill").performClick(); rule.waitForIdle()
   Thread.sleep(1500); save("screen-buy-sheet.png")
   androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
    .sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
   rule.waitForIdle(); Thread.sleep(1000)
  }
  runCatching {
   rule.onNodeWithText("ETH").performClick(); rule.waitForIdle(); Thread.sleep(4000)
   save("screen-picker-from.png")
   androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
    .sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
   rule.waitForIdle(); Thread.sleep(1000)
   rule.onNodeWithText("USDC").performClick(); rule.waitForIdle(); Thread.sleep(4000)
   save("screen-picker-to.png")
   androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
    .sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
   rule.waitForIdle(); Thread.sleep(1000)
  }
  runCatching { tapText("More"); Thread.sleep(2000); save("screen-more.png") }
  runCatching {
   rule.onNodeWithTag("more-accounts").performScrollTo().performClick()
   rule.waitForIdle(); Thread.sleep(3000); save("screen-accounts.png")
   androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
    .sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
   rule.waitForIdle(); Thread.sleep(1500)
  }
  runCatching {
   rule.onNodeWithTag("more-nfts").performScrollTo().performClick()
   rule.waitForIdle(); Thread.sleep(5000); save("screen-nfts.png")
  }
 }
}
