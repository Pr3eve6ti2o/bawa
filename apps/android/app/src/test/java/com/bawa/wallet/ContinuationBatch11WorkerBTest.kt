package com.bawa.wallet

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Continuation batch 11, Worker B (THOROUGH P5/P6 re-drive):
 * the EVM add-token preview now mirrors the SPL already-added
 * state. Found live on the build machine: re-adding saved PEPE said
 * "Add PEPE" again with no hint it was already in the wallet,
 * while the SPL preview said Added / Already added and
 * disabled. Same existing strings; no strings.xml edit.
 */
class ContinuationBatch11WorkerBTest {

    private fun mainFile(path: String): File = listOf(
        File("app/src/main/java/com/bawa/wallet/$path"),
        File("src/main/java/com/bawa/wallet/$path"),
    ).first { it.isFile }

    @Test
    fun evmPreviewChecksAlreadyAdded() {
        val addToken = mainFile("ui/screens/AddToken.kt").readText()
        assertTrue(
            "EVM preview must check isCustomToken",
            addToken.contains("vm.isCustomToken(p.info.chainId, p.info.contract)"),
        )
        assertTrue(
            "already-added state must reach the preview content",
            addToken.contains("alreadyAdded = alreadyAddedEvm"),
        )
    }

    @Test
    fun evmPreviewButtonMirrorsSplGrammar() {
        val addToken = mainFile("ui/screens/AddToken.kt").readText()
        // Both previews (SPL + EVM) use the Added label and the
        // Already added blocker; the EVM button is disabled in
        // that state exactly like the SPL one.
        assertTrue(addToken.split("R.string.addtoken_added").size - 1 >= 2)
        assertTrue(addToken.split("R.string.addtoken_already_added").size - 1 >= 2)
        assertTrue(addToken.contains("enabled = !saving && !alreadyAdded &&"))
    }
}
