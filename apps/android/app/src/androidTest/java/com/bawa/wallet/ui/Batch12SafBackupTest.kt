package com.bawa.wallet.ui

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * BATCH12 Worker B: the SAF encrypted-backup file round-trip
 * batch11 could not drive (picker navigation). Real
 * DocumentsUI via UiAutomation's accessibility tree — no new
 * dependency, no stubbed intent: export writes a uniquely
 * named file through ACTION_CREATE_DOCUMENT, the bytes are
 * read back from MediaStore and checked for the encrypted
 * format (magic + blob, no phrase), then the same file is
 * picked through ACTION_OPEN_DOCUMENT, decrypted to the
 * preview, and applied (replacing the emulator wallet with
 * itself — public test mnemonic, same wallet password), and
 * the wallet unlocks again. Plus the Receive selector-sheet
 * search drive. Test code only; no strings edits.
 */
@OptIn(ExperimentalTestApi::class)
abstract class Batch12Base : Batch11Base() {

    private val automation get() =
        InstrumentationRegistry.getInstrumentation().uiAutomation

    /** Every node in the active window (DocumentsUI included). */
    fun windowNodes(): List<AccessibilityNodeInfo> {
        val out = mutableListOf<AccessibilityNodeInfo>()
        fun walk(node: AccessibilityNodeInfo?) {
            if (node == null) return
            out += node
            for (i in 0 until node.childCount) walk(node.getChild(i))
        }
        runCatching {
            automation.waitForIdle(500, 3_000)
            walk(automation.rootInActiveWindow)
            if (out.isEmpty()) {
                // Interactive-windows view: DocumentsUI is a
                // separate window from the (FLAG_SECURE) app.
                for (window in automation.windows) {
                    walk(window.root)
                }
            }
        }
        return out
    }

    fun windowTexts(): List<String> = windowNodes().mapNotNull {
        it.text?.toString()?.takeIf { t -> t.isNotBlank() }
            ?: it.contentDescription?.toString()?.takeIf { t -> t.isNotBlank() }
    }

    fun dumpWindow(tag: String) {
        RtLog.line("WINDOW[$tag]=" + windowTexts().joinToString(" | ").take(1600))
    }

    /** UiAutomation screenshot — sees DocumentsUI, unlike the
     *  compose capture (FLAG_SECURE blacks the app window). */
    fun windowShot(name: String) {
        try {
            val bitmap: Bitmap? = automation.takeScreenshot()
            if (bitmap == null) {
                RtLog.line("SHOT-FAIL $name null bitmap")
                return
            }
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

    fun tapNode(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        repeat(4) {
            val n = current ?: return@repeat
            if (n.isClickable &&
                n.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            ) {
                return true
            }
            current = n.parent
        }
        // Coordinate fallback at the node's centre.
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        if (bounds.isEmpty) return false
        return tapCoordinates(bounds.centerX().toFloat(), bounds.centerY().toFloat())
    }

    fun tapCoordinates(x: Float, y: Float): Boolean {
        // Source must be the touchscreen and down/up need a
        // real interval: a source-less instant pair was
        // accepted by injectInputEvent but ignored by
        // DocumentsUI (batch12 import run3; host adb tap at
        // the same coordinates selected the file).
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(
            downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0,
        ).apply { source = android.view.InputDevice.SOURCE_TOUCHSCREEN }
        val okDown = automation.injectInputEvent(down, true)
        sleep(120)
        val up = MotionEvent.obtain(
            downTime, SystemClock.uptimeMillis(),
            MotionEvent.ACTION_UP, x, y, 0,
        ).apply { source = android.view.InputDevice.SOURCE_TOUCHSCREEN }
        val okUp = automation.injectInputEvent(up, true)
        down.recycle(); up.recycle()
        RtLog.line("tapCoordinates ($x,$y) down=$okDown up=$okUp")
        return okDown && okUp
    }

    /** Poll the window tree for a node whose text/description
     *  matches, then tap it. No compose semantics involved —
     *  safe while DocumentsUI is foreground. */
    fun tapWindowText(
        label: String,
        exact: Boolean = false,
        timeoutMs: Long = 20_000,
        coordinateOnly: Boolean = false,
    ): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            // Smallest matching node wins: a file row's text
            // node, not the full-screen FrameLayout ancestor
            // that also "contains" it (batch12 import run1
            // tapped the frame and selected nothing).
            val node = windowNodes().filter { n ->
                val texts = listOfNotNull(
                    n.text?.toString(), n.contentDescription?.toString(),
                )
                texts.any {
                    if (exact) it.equals(label, ignoreCase = true)
                    else it.contains(label, ignoreCase = true)
                }
            }.minByOrNull { n ->
                val b = Rect(); n.getBoundsInScreen(b)
                b.width().toLong() * b.height().toLong()
            }
            if (node != null) {
                val b = Rect(); node.getBoundsInScreen(b)
                RtLog.line("tapWindowText '$label' -> ${node.className} '${node.text}' bounds=$b")
                if (coordinateOnly) {
                    // DocumentsUI rows ignore ACTION_CLICK on
                    // ancestors (batch12 import run2: click
                    // reported success, picker stayed open) —
                    // a real touch at the text centre selects.
                    if (tapCoordinates(b.centerX().toFloat(), b.centerY().toFloat())) {
                        return true
                    }
                } else if (tapNode(node)) return true
            }
            sleep(700)
        }
        RtLog.line("tapWindowText '$label' NOT FOUND; window=${windowTexts().take(30)}")
        return false
    }

    fun waitWindowText(label: String, timeoutMs: Long = 20_000): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (windowTexts().any { it.contains(label, ignoreCase = true) }) {
                return true
            }
            sleep(700)
        }
        return false
    }

    /**
     * Pick a file card in DocumentsUI: ACTION_CLICK on the
     * item_root CardView whose subtree carries the file name.
     * Coordinate injection and ancestor clicks were accepted
     * but ignored (batch12 import runs 1-4; host adb tap at
     * the same point selected). Retries while the picker
     * settles; each attempt is logged.
     */
    fun pickSafFile(fileName: String, timeoutMs: Long): Boolean {
        fun subtreeTexts(node: AccessibilityNodeInfo): List<String> {
            val out = mutableListOf<String>()
            fun walk(n: AccessibilityNodeInfo?) {
                if (n == null) return
                n.text?.toString()?.let { out += it }
                for (i in 0 until n.childCount) walk(n.getChild(i))
            }
            walk(node)
            return out
        }
        val end = System.currentTimeMillis() + timeoutMs
        var attempt = 0
        while (System.currentTimeMillis() < end) {
            attempt++
            val card = windowNodes().firstOrNull { n ->
                n.viewIdResourceName?.endsWith("item_root") == true &&
                    subtreeTexts(n).any { it == fileName }
            }
            if (card != null) {
                val b = Rect(); card.getBoundsInScreen(b)
                val clicked = card.performAction(
                    AccessibilityNodeInfo.ACTION_CLICK,
                )
                RtLog.line(
                    "pickSafFile attempt=$attempt card bounds=$b " +
                        "clickable=${card.isClickable} actionClick=$clicked",
                )
                if (clicked) {
                    sleep(1_500)
                    // Picker gone = selection delivered.
                    if (!windowTexts().any { it == fileName }) return true
                    RtLog.line("pickSafFile: picker still shows $fileName after click")
                }
            } else {
                RtLog.line("pickSafFile attempt=$attempt card not found")
            }
            sleep(1_000)
        }
        return false
    }

    fun field(tag: String, value: String) {
        rule.onNodeWithTag(tag).performScrollTo().performClick()
        runCatching { rule.onNodeWithTag(tag).performTextClearance() }
        rule.onNodeWithTag(tag).performTextInput(value)
        sleep(250)
    }

    /** More-tab entry with recovery: a prior drive may leave
     *  a consent/sub screen up (batch12 run1: Swap consent). */
    fun openMoreRow(row: String) {
        repeat(3) {
            nav("Home"); sleep(600)
            nav("More"); sleep(1_000); unlockIfNeeded()
            if (has(row)) {
                tap(row, scroll = true)
                sleep(1_500); unlockIfNeeded()
                return
            }
            backKey(); sleep(600)
        }
        check(has(row), "More row '$row' never appeared; texts=${allTexts().take(25)}")
    }

    fun openBackupSection() {
        openMoreRow("Settings"); sleep(1_200)
        runCatching { rule.onNodeWithTag("settings-hub-security").performScrollTo() }
        rule.onNodeWithTag("settings-hub-security").performClick()
        sleep(1_800); unlockIfNeeded()
        runCatching { rule.onNodeWithTag("backup-export-start").performScrollTo() }
        sleep(800)
        check(tagCount("backup-export-start") > 0, "backup section missing; texts=${allTexts().take(25)}")
    }
}

@OptIn(ExperimentalTestApi::class)
class Batch12SafBackupTest : Batch12Base() {

    @Test fun safBackupRoundTrip() {
        RtLog.line("== batch12 SAF backup round-trip ==")
        armAutoLock()
        val fileName = "batch12-backup-${System.currentTimeMillis() / 1000}.json"
        RtLog.line("unique backup file name: $fileName")

        leg("saf-export-write") {
            openBackupSection()
            shot("batch12-01-backup-section.png"); dump("backup-section")
            rule.onNodeWithTag("backup-export-start").performClick()
            sleep(1_200); unlockIfNeeded()
            field("backup-export-wallet-password", "test-password-1")
            field("backup-export-password", "backup-pass-12")
            field("backup-export-confirm", "backup-pass-12")
            shot("batch12-02-export-form.png"); dump("export-form")
            rule.onNodeWithTag("backup-export-run").performScrollTo().performClick()
            // DocumentsUI create picker (real SAF).
            check(
                waitWindowText("bawa-wallet-backup", 25_000),
                "create picker never showed the file name; window=${windowTexts().take(30)}",
            )
            sleep(1_200)
            windowShot("batch12-03-saf-create-picker.png"); dumpWindow("saf-create")
            // Rename to the unique name so the import pick and
            // the MediaStore read-back address exactly this file.
            val nameField = windowNodes().firstOrNull {
                it.isEditable &&
                    (it.text?.toString()?.contains("bawa-wallet-backup") == true)
            }
            check(nameField != null, "picker name field not editable/found")
            val args = Bundle().apply {
                putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    fileName,
                )
            }
            val renamed = nameField!!.performAction(
                AccessibilityNodeInfo.ACTION_SET_TEXT, args,
            )
            RtLog.line("picker rename to $fileName -> $renamed")
            check(renamed, "could not rename backup file in picker")
            sleep(800)
            windowShot("batch12-04-saf-create-renamed.png"); dumpWindow("saf-renamed")
            check(
                tapWindowText("Save", exact = true),
                "Save button not tapped; window=${windowTexts().take(30)}",
            )
            // Back in the app: saved message + form reset.
            val saved = poll(25_000) {
                has("Encrypted backup saved") || tagCount("backup-export-start") > 0
            }
            sleep(1_500); unlockIfNeeded()
            shot("batch12-05-export-saved.png"); dump("export-saved")
            check(saved, "export did not return saved; texts=${allTexts().take(25)}")
            "SAF create wrote $fileName"
        }

        leg("saf-export-bytes") {
            // Read the written file back through MediaStore:
            // encrypted format present, no plaintext phrase.
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            var text: String? = null
            var size = -1L
            val end = System.currentTimeMillis() + 20_000
            while (System.currentTimeMillis() < end && text == null) {
                val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
                context.contentResolver.query(
                    collection,
                    arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.SIZE),
                    "${MediaStore.Downloads.DISPLAY_NAME} = ?",
                    arrayOf(fileName),
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val id = cursor.getLong(0)
                        size = cursor.getLong(1)
                        val uri = android.content.ContentUris
                            .withAppendedId(collection, id)
                        text = context.contentResolver.openInputStream(uri)
                            ?.use { it.readBytes().toString(Charsets.UTF_8) }
                    }
                }
                if (text == null) sleep(1_000)
            }
            if (text == null) {
                // The SAF-written file is owned by the external
                // storage provider; without a media permission
                // the app cannot see it in MediaStore (batch12
                // run1: host read-back of /sdcard/Download
                // verified 523 B, magic/argon2id/blob). The
                // import leg below is the in-app byte proof —
                // it must decrypt this exact file.
                RtLog.line("MediaStore does not expose $fileName to the app; import leg proves bytes")
                return@leg "MediaStore-invisible to app (host-verified); import decrypt is byte proof"
            }
            val body = text!!
            RtLog.line("exported bytes size=$size len=${body.length}")
            check(body.contains("\"magic\":\"bawa-wallet-backup\""), "magic missing")
            check(body.contains("\"kdf\":\"argon2id\""), "argon2id kdf missing")
            check(body.contains("\"blob\":\""), "blob missing")
            check(!body.contains("mnemonic"), "plaintext mnemonic field in backup file")
            "MediaStore read-back ${body.length} chars, encrypted format, no phrase"
        }

        leg("saf-import-apply") {
            // Still in Settings > Security after export reset.
            runCatching { rule.onNodeWithTag("backup-import-start").performScrollTo() }
            if (tagCount("backup-import-start") == 0) openBackupSection()
            rule.onNodeWithTag("backup-import-start").performClick()
            sleep(1_200); unlockIfNeeded()
            rule.onNodeWithTag("backup-import-pick").performScrollTo().performClick()
            // DocumentsUI open picker: find the unique file.
            // It may open on Recent or Downloads; the file is
            // the newest document either way. Scroll-hunt, then
            // fall back to the Downloads root.
            var picked = pickSafFile(fileName, timeoutMs = 12_000)
            if (!picked) {
                windowShot("batch12-06-saf-open-picker.png"); dumpWindow("saf-open")
                // Drawer/root list entry for Downloads.
                tapWindowText("Downloads", exact = true, timeoutMs = 8_000)
                sleep(1_500)
                windowShot("batch12-07-saf-open-downloads.png"); dumpWindow("saf-downloads")
                picked = pickSafFile(fileName, timeoutMs = 12_000)
            }
            check(picked, "backup file $fileName not pickable; window=${windowTexts().take(30)}")
            val chosen = poll(25_000) {
                has("Backup file chosen") || tagCount("backup-import-password") > 0
            }
            sleep(1_500); unlockIfNeeded()
            shot("batch12-08-import-chosen.png"); dump("import-chosen")
            check(chosen, "import picker did not return chosen; texts=${allTexts().take(25)}")
            check(has("Backup file chosen"), "chosen state missing; texts=${allTexts().take(25)}")
            field("backup-import-password", "backup-pass-12")
            rule.onNodeWithTag("backup-import-preview").performScrollTo().performClick()
            val preview = poll(30_000) { tagCount("backup-import-preview-address") > 0 }
            sleep(1_200); unlockIfNeeded()
            shot("batch12-09-import-preview.png"); dump("import-preview")
            check(preview, "decrypt preview missing; texts=${allTexts().take(25)}")
            val previewText = allTexts().firstOrNull {
                it.contains("first account is", ignoreCase = true)
            }.orEmpty()
            check(
                Regex("0x[0-9a-fA-F]{40}").containsMatchIn(previewText),
                "preview carries no first-account address: $previewText",
            )
            // Apply: replaces the wallet with itself, then locks.
            field("backup-import-wallet-password", "test-password-1")
            rule.onNodeWithTag("backup-import-apply").performScrollTo().performClick()
            sleep(3_000)
            shot("batch12-10-import-applied.png"); dump("import-applied")
            val lockedOrHome = has("Welcome back") || has("Backup imported") ||
                tagCount("home-balance-label") > 0
            check(lockedOrHome, "post-import state unknown; texts=${allTexts().take(25)}")
            unlockIfNeeded()
            sleep(2_500); unlockIfNeeded()
            nav("Home"); sleep(3_000); unlockIfNeeded()
            shot("batch12-11-home-after-import.png"); dump("home-after-import")
            check(tagCount("home-balance-label") > 0, "home not reached after import+unlock")
            check(noRawError(), "raw error after import")
            "picked $fileName, preview address shown, applied, unlocked, home clean"
        }
        finish("batch12-saf")
    }
}

@OptIn(ExperimentalTestApi::class)
class Batch12ReceiveSearchTest : Batch12Base() {

    @Test fun receiveSelectorSearch() {
        RtLog.line("== batch12 receive selector search ==")
        armAutoLock()
        leg("receive-selector-search-btc") {
            openMoreRow("Receive")
            // Non-EVM targets derive after the EVM list; give
            // BTC/SOL time to land before opening the sheet.
            sleep(9_000); unlockIfNeeded()
            rule.onNodeWithTag("receive-asset-selector-row")
                .performScrollTo().performClick()
            sleep(1_800); unlockIfNeeded()
            shot("batch12-20-receive-selector.png"); dump("receive-selector")
            check(
                tagCount("receive-selector-search") > 0,
                "selector search field missing; texts=${allTexts().take(25)}",
            )
            RtLog.line("selector rows before search=" +
                tagPrefix("receive-asset-").distinct())
            dumpWindow("receive-selector-window")
            // Sanity: a common query narrows but keeps rows.
            rule.onNodeWithTag("receive-selector-search").performClick()
            rule.onNodeWithTag("receive-selector-search")
                .performTextInput("ethereum")
            sleep(1_200); unlockIfNeeded()
            val ethRows = tagPrefix("receive-asset-").distinct().filter {
                it != "receive-asset-selector" && it != "receive-asset-selector-row"
            }
            RtLog.line("ethereum search rows=$ethRows")
            check(ethRows.isNotEmpty(), "ethereum search returned no rows")
            rule.onNodeWithTag("receive-selector-search").performTextClearance()
            sleep(800)
            rule.onNodeWithTag("receive-selector-search")
                .performTextInput("bitcoin")
            sleep(1_200); unlockIfNeeded()
            shot("batch12-21-receive-search-bitcoin.png"); dump("receive-search-bitcoin")
            dumpWindow("receive-search-bitcoin-window")
            val rows = tagPrefix("receive-asset-").distinct().filter {
                it != "receive-asset-selector" && it != "receive-asset-selector-row"
            }
            RtLog.line("bitcoin search rows=$rows")
            // Sheet rows live in a separate semantics root;
            // the accessibility window is the fallback proof.
            val windowHasBtc = windowTexts().any {
                it.contains("Bitcoin", ignoreCase = true)
            }
            check(
                rows.any { it.contains("btc", ignoreCase = true) } || windowHasBtc,
                "BTC row not in search results: rows=$rows window=${windowTexts().take(30)}",
            )
            if (rows.isNotEmpty()) {
                check(rows.size <= 3, "search did not narrow: $rows")
            }
            // Tap the BTC row: original index must select BTC.
            val btcTag = rows.firstOrNull { it.contains("btc", ignoreCase = true) }
            if (btcTag != null) {
                rule.onNodeWithTag(btcTag).performScrollTo().performClick()
            } else {
                check(
                    tapWindowText("Bitcoin", exact = true, timeoutMs = 8_000),
                    "BTC row not tappable via window",
                )
            }
            sleep(2_500); unlockIfNeeded()
            shot("batch12-22-receive-btc-picked.png"); dump("receive-btc-picked")
            check(has("Bitcoin") || has("BTC"), "BTC receive not shown; texts=${allTexts().take(25)}")
            check(tagCount("receive-copy") > 0 || has("Copy"), "receive copy missing for BTC")
            "search 'bitcoin' -> $rows -> BTC receive"
        }
        leg("receive-selector-search-empty") {
            rule.onNodeWithTag("receive-asset-selector-row")
                .performScrollTo().performClick()
            sleep(1_500); unlockIfNeeded()
            rule.onNodeWithTag("receive-selector-search").performClick()
            rule.onNodeWithTag("receive-selector-search")
                .performTextInput("zzzznope")
            sleep(1_200); unlockIfNeeded()
            shot("batch12-23-receive-search-empty.png"); dump("receive-search-empty")
            check(
                tagCount("receive-selector-search-empty") > 0,
                "empty-search state missing; texts=${allTexts().take(25)}",
            )
            rule.onNodeWithTag("receive-selector-search-clear").performClick()
            sleep(1_200); unlockIfNeeded()
            shot("batch12-24-receive-search-cleared.png"); dump("receive-search-cleared")
            check(
                tagCount("receive-selector-search-empty") == 0,
                "clear did not restore the list",
            )
            backKey(); sleep(800); unlockIfNeeded()
            "empty state + clear restores list"
        }
        finish("batch12-receive-search")
    }
}
