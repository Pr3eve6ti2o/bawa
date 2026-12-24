package com.bawa.wallet.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MAKEOVER III Step 4 D6: performance + visual polish pins.
 * Source-shape pins in the D1-D5 style: each asserts the
 * mechanism that carries the win, so a refactor that drops
 * it fails here instead of silently regressing.
 */
class Makeover3D6Test {

    private fun root(): File {
        val a = File("src/main/java/com/bawa/wallet")
        val b = File("app/src/main/java/com/bawa/wallet")
        return if (a.exists()) a else b
    }

    private fun read(rel: String): String = File(root(), rel).readText()

    @Test fun tokenIconDecodeBoundedAndRemembered() {
        val widgets = read("ui/screens/Widgets.kt")
        // Bounded decode (QA-009 discipline) for the disc.
        assertTrue(widgets.contains("coil.size.Size(160, 160)"))
        assertTrue(widgets.contains("coil.size.Precision.INEXACT"))
        // Request + candidates remembered, not rebuilt per
        // recomposition.
        assertTrue(widgets.contains("val request = remember(current)"))
        assertTrue(
            widgets.contains(
                "remember(chainId, contract, dexImageUrl)",
            ),
        )
    }

    @Test fun homePipelineRememberedAndRowsStable() {
        val portfolio = read("ui/screens/Portfolio.kt")
        assertTrue(portfolio.contains("val pipeline = remember("))
        assertTrue(portfolio.contains("contentType = { _, row -> row::class }"))
        val conf = listOf(
            File("compose_compiler_config.conf"),
            File("../compose_compiler_config.conf"),
            File("app/../compose_compiler_config.conf"),
        ).firstOrNull { it.exists() }?.readText().orEmpty()
        assertTrue(conf.contains("com.bawa.wallet.ui.AssetRow"))
        assertTrue(conf.contains("com.bawa.wallet.ui.FiatDisplay"))
    }

    @Test fun applicationServicesLazy() {
        val app = read("WalletApplication.kt")
        // No eager service construction in Application init.
        assertTrue(!app.contains("val sendService = SendService()"))
        assertTrue(app.contains("val sendService by lazy"))
        assertTrue(app.contains("val cosmosServiceByKind"))
        assertTrue(app.contains("by lazy"))
        // db-bound services stay lateinit in onCreate (they
        // need the Room instance built there).
        assertTrue(app.contains("lateinit var db: AppDatabase"))
    }

    @Test fun fieldAndNestedRadiiOnGrammar() {
        val field = read("ui/FieldComposition.kt")
        // Makeover IV F0: filled field — resting indicator
        // transparent (fill separates), focus/error carry
        // the edge; shape is control radius.
        assertTrue(field.contains("else -> androidx.compose.ui.graphics.Color.Transparent"))
        assertTrue(field.contains("focusedContainerColor = scheme.surfaceVariant"))
        assertTrue(field.contains("shape = androidx.compose.material3.MaterialTheme.shapes.medium")) // anatomy grey pill field
        val address = read("ui/screens/AddressBlock.kt")
        // Concentric: small inside the QR card, medium alone.
        assertTrue(address.contains("if (onLightCard)"))
        assertTrue(address.contains("MaterialTheme.shapes.small"))
        val kit = read("ui/screens/HouseKit.kt")
        assertTrue(kit.contains("edgeAligned"))
    }
}
