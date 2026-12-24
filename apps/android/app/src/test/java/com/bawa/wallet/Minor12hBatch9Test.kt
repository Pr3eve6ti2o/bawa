package com.bawa.wallet

import com.bawa.wallet.net.PublicHostPolicy
import com.bawa.wallet.nft.NftEnrichment
import com.bawa.wallet.nft.NftMedia
import com.bawa.wallet.ui.screens.InAppBrowserPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Batch 9 security sweep: SSRF numeric-host spellings,
 * NFT metadata userinfo trick, artwork scheme/host gate,
 * redirect-hop guard wiring, WebView explicit hardening,
 * verify.sh registry pin. No live network.
 */
class Minor12hBatch9Test {

    @Test
    fun browserRefusesEveryLoopbackSpelling() {
        for (url in listOf(
            "https://127.0.0.1/admin",
            "https://127.0.0.1./admin",
            "https://127.1/admin",
            "https://0x7f.0.0.1/admin",
            "https://0177.0.0.1/admin",
            "https://2130706433/admin",
            "https://0x7f000001/admin",
            "https://localhost./admin",
            "https://router.local./admin",
            "https://192.168.1.1/admin",
            "https://10.0.0.5/admin",
            "https://[::1]/admin",
            "https://evil.example.127.1/admin",
            "https://uniswap.org@evil.example/",
        )) {
            assertFalse(url, InAppBrowserPolicy.allowed(url))
        }
        assertTrue(InAppBrowserPolicy.allowed("https://app.uniswap.org/swap"))
        assertTrue(InAppBrowserPolicy.allowed("https://aerodrome.finance:443/swap"))
        // Browser refuses even canonical public IP literals.
        assertFalse(InAppBrowserPolicy.allowed("https://8.8.8.8/"))
    }

    @Test
    fun nftMetadataRefusesUserinfoAndNumericTricks() {
        for (uri in listOf(
            "https://evil.com:443@127.0.0.1/meta",
            "https://evil.com@127.0.0.1/meta",
            "https://127.0.0.1./meta",
            "https://localhost./meta",
            "https://127.1/meta",
            "https://0177.0.0.1/meta",
            "https://0x7f.0.0.1/meta",
            "https://192.168.1.1/meta",
            "https://100.64.0.1/meta",
            "https://169.254.1.1/meta",
            "https://198.18.0.1/meta",
            "https://203.0.113.9/meta",
            "file:///etc/passwd",
        )) {
            assertNull(uri, NftEnrichment.metadataUrl(uri))
        }
        assertEquals(
            "https://example.com/meta.json",
            NftEnrichment.metadataUrl("http://example.com/meta.json"),
        )
        // Canonical public quad art/metadata hosts still pass.
        assertEquals(
            "https://8.8.8.8/meta.json",
            NftEnrichment.metadataUrl("https://8.8.8.8/meta.json"),
        )
        assertTrue(NftEnrichment.isPublicHost("cdn.example.com"))
        assertFalse(NftEnrichment.isPublicHost("127.1"))
    }

    @Test
    fun nftArtworkOnlyResolvesPublicHttps() {
        for (raw in listOf(
            "file:///etc/passwd",
            "content://media/external/images/1",
            "https://127.0.0.1/a.png",
            "https://127.1/a.png",
            "https://192.168.0.9/a.png",
            "https://evil.com@127.0.0.1/a.png",
            "data:image/svg+xml;base64,PHN2Zz48L3N2Zz4=",
            "javascript:alert(1)",
        )) {
            assertNull(raw, NftMedia.resolve(raw))
        }
        assertEquals(
            "https://example.com/a.png",
            NftMedia.resolve("http://example.com/a.png"),
        )
        assertTrue(
            NftMedia.resolve("ipfs://bafy123/a.png")!!
                .startsWith("https://ipfs.io/ipfs/"),
        )
        // Bounded raster data: keeps the in-app decode path.
        val raster = "data:image/png;base64,iVBORw0KGgo="
        assertEquals(raster, NftMedia.resolve(raster))
        assertTrue(NftMedia.fallbackUrls("https://127.0.0.1/a.png").isEmpty())
    }

    @Test
    fun publicHostPolicyLabelRules() {
        assertTrue(PublicHostPolicy.isPublicHost("a-b.example.co.uk", false))
        assertFalse(PublicHostPolicy.isPublicHost("a..example.com", false))
        assertFalse(PublicHostPolicy.isPublicHost("-bad.example.com", false))
        assertFalse(PublicHostPolicy.isPublicHost("bad-.example.com", false))
        assertFalse(PublicHostPolicy.isPublicHost("under_score.example.com", false))
        assertFalse(PublicHostPolicy.isPublicHost("example.123", false))
        assertFalse(PublicHostPolicy.isPublicHost("example.0x7f", false))
        assertFalse(PublicHostPolicy.isPublicHost(null, true))
        assertTrue(PublicHostPolicy.isPublicHost("8.8.4.4", true))
        assertFalse(PublicHostPolicy.isPublicHost("8.8.4.4", false))
        assertFalse(PublicHostPolicy.isPublicHost("08.8.4.4", true))
    }

    @Test
    fun redirectGuardAndWebViewHardeningWired() {
        fun src(path: String): String {
            val candidates = listOf(
                File("src/main/java/com/bawa/wallet/$path"),
                File("app/src/main/java/com/bawa/wallet/$path"),
            )
            return candidates.first { it.exists() }.readText()
        }
        val house = src("net/HouseHttp.kt")
        assertTrue(house.contains("addNetworkInterceptor"))
        assertTrue(house.contains("publicHostsOnly"))
        val app = src("WalletApplication.kt")
        assertTrue(app.contains("publicHostsOnly = true"))
        val enrichment = src("nft/NftEnrichment.kt")
        assertTrue(enrichment.contains("publicHostsOnly = true"))
        val browser = src("ui/screens/InAppBrowser.kt")
        assertTrue(browser.contains("setSupportMultipleWindows(false)"))
        assertTrue(browser.contains("javaScriptCanOpenWindowsAutomatically = false"))
        assertTrue(browser.contains("setGeolocationEnabled(false)"))
        assertTrue(browser.contains("onGeolocationPermissionsShowPrompt"))
        // CONNECT3H: the only JS bridge is the token-bound
        // EIP-1193 bridge (per-document closure token,
        // native origin+generation binding) — never bare.
        assertTrue(browser.contains("addJavascriptInterface"))
        assertTrue(browser.contains("MessageDigest.isEqual"))
        assertTrue(browser.contains("SecureRandom"))
    }

    @Test
    fun uncorroboratedSinglePoolNativePriceDrops() {
        // Live CELO: Dex single pair $800.39, real $0.049.
        val dex = java.math.BigDecimal("800.39")
        // No reference + no cluster: dropped, not published.
        assertNull(
            com.bawa.wallet.prices.PriceService
                .corroboratedNativePrice(dex, 1, null, null),
        )
        // GT reference wins over the inverted pool.
        assertEquals(
            java.math.BigDecimal("0.0488"),
            com.bawa.wallet.prices.PriceService
                .corroboratedNativePrice(
                    dex, 1, java.math.BigDecimal("0.0488"), null,
                ),
        )
        // CoinGecko reference when GT is down.
        assertEquals(
            java.math.BigDecimal("0.0488"),
            com.bawa.wallet.prices.PriceService
                .corroboratedNativePrice(
                    dex, 1, null, java.math.BigDecimal("0.0488"),
                ),
        )
        // Pair cluster stands without a reference.
        assertEquals(
            dex,
            com.bawa.wallet.prices.PriceService
                .corroboratedNativePrice(dex, 3, null, null),
        )
        // Agreement keeps Dex.
        assertEquals(
            java.math.BigDecimal("0.050"),
            com.bawa.wallet.prices.PriceService
                .corroboratedNativePrice(
                    java.math.BigDecimal("0.050"), 1,
                    java.math.BigDecimal("0.0488"), null,
                ),
        )
        // CG spot parse.
        val root = kotlinx.serialization.json.Json
            .parseToJsonElement("""{"celo":{"usd":0.0488}}""")
            .let { it as kotlinx.serialization.json.JsonObject }
        assertEquals(
            java.math.BigDecimal("0.0488"),
            com.bawa.wallet.prices.PriceService
                .parseCoinGeckoSpot(root, "celo"),
        )
    }

    @Test
    fun verifyScriptRegistryPinMatchesDigestPins() {
        val verify = listOf(
            File("../scripts/verify.sh"), File("scripts/verify.sh"),
        ).first { it.exists() }.readText()
        val pins = listOf(
            File("src/main/java/com/bawa/wallet/data/DigestPins.kt"),
            File("app/src/main/java/com/bawa/wallet/data/DigestPins.kt"),
        ).first { it.exists() }.readText()
        val scriptPin = Regex("""PINNED_REGISTRY_SHA256="([0-9a-f]{64})"""")
            .find(verify)!!.groupValues[1]
        val codePin = Regex("""REGISTRY_SHA256 = "([0-9a-f]{64})"""")
            .find(pins)!!.groupValues[1]
        assertEquals(codePin, scriptPin)
    }
}
