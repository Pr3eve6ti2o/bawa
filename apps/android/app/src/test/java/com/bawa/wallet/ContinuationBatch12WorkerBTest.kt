package com.bawa.wallet

import com.bawa.wallet.nft.NftItem
import com.bawa.wallet.nft.NftLeg
import com.bawa.wallet.nft.NftService
import com.bawa.wallet.ui.ReceiveAsset
import com.bawa.wallet.ui.ReceiveAssets
import com.bawa.wallet.ui.screens.InAppBrowserPolicy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Continuation batch 12, Worker B: Receive selector-sheet
 * search (batch11 capture finding), InAppBrowser redirect
 * scheme check (batch11 audit Low), DR-06 Routescan
 * ERC-1155 naming (live shape: no collection name/symbol
 * fields at all). No strings.xml edit — existing receive /
 * browser strings only. SAF round-trip is the instrumented
 * Batch12SafBackupTest drive.
 */
class ContinuationBatch12WorkerBTest {

    private fun mainFile(path: String): File = listOf(
        File("app/src/main/java/com/bawa/wallet/$path"),
        File("src/main/java/com/bawa/wallet/$path"),
    ).first { it.isFile }

    // ---------- Receive selector search ----------

    private fun asset(symbol: String, name: String, network: String) =
        ReceiveAsset.NonEvm(
            kind = symbol, mint = null, symbol = symbol,
            name = name, networkName = network,
        )

    @Test
    fun receiveMatchesIsTheFilterPredicate() {
        val targets = listOf(
            asset("ETH", "Ethereum", "Ethereum"),
            asset("BTC", "Bitcoin", "Bitcoin"),
            asset("SOL", "Solana", "Solana"),
            asset("USDC", "USD Coin", "Base"),
        )
        // matches() and filter() agree on every query shape.
        for (query in listOf("", "  ", "btc", "BIT", "base", "coin", "zzz")) {
            assertEquals(
                "query=$query",
                ReceiveAssets.filter(targets, query),
                targets.filter { ReceiveAssets.matches(it, query) },
            )
        }
        // The batch11 pain: BTC/SOL findable by name/symbol
        // without scrolling the whole column.
        assertEquals(listOf("BTC"), ReceiveAssets.filter(targets, "bitcoin").map { it.symbol })
        assertEquals(listOf("SOL"), ReceiveAssets.filter(targets, "sol").map { it.symbol })
    }

    @Test
    fun receiveSelectorSheetSearchKeepsOriginalIndices() {
        val receive = mainFile("ui/screens/Receive.kt").readText()
        val sheet = receive.substringAfter("private fun ReceiveSelectorSheet")
            .substringBefore("private fun ReceiveAssetRow")
        assertTrue(sheet.contains("testTag = \"receive-selector-search\""))
        assertTrue(sheet.contains("R.string.receive_search_assets"))
        // Filtered taps address the UNFILTERED list.
        assertTrue(sheet.contains("assets.withIndex().filter"))
        assertTrue(sheet.contains("onSelect(indexed.index)"))
        // Empty search is a state with a clear action, not a
        // blank sheet.
        assertTrue(sheet.contains("receive-selector-search-empty"))
        assertTrue(sheet.contains("R.string.receive_clear_search"))
        // Short selectors stay title + rows (no search bloat).
        assertTrue(sheet.contains("if (total > 8)"))
    }

    // ---------- InAppBrowser redirect scheme check ----------

    @Test
    fun redirectBlockStopsNonHttpsRedirects() {
        val block = InAppBrowserPolicy::redirectBlock
        assertEquals(
            InAppBrowserPolicy.RedirectBlock.INSECURE,
            block("http://app.uniswap.org/swap"),
        )
        assertEquals(
            InAppBrowserPolicy.RedirectBlock.INSECURE,
            block("https://uniswap.org@evil.example/"),
        )
        assertEquals(
            InAppBrowserPolicy.RedirectBlock.INSECURE,
            block("https://127.0.0.1/admin"),
        )
        assertEquals(
            InAppBrowserPolicy.RedirectBlock.INSECURE,
            block("wc:abc@2?relay-protocol=irn"),
        )
        assertNull(block("https://app.uniswap.org/swap"))
        assertNull(block("HTTPS://app.uniswap.org/swap"))
        // The WebView's own empty document is not a navigation.
        assertNull(block("about:blank"))
        assertNull(block(""))
        assertNull(block(null))
    }

    @Test
    fun blockedRedirectNeverBecomesCurrentPage() {
        assertFalse(InAppBrowserPolicy.adoptableAsCurrent("http://evil.example/"))
        assertFalse(InAppBrowserPolicy.adoptableAsCurrent("about:blank"))
        assertFalse(InAppBrowserPolicy.adoptableAsCurrent(null))
        assertTrue(InAppBrowserPolicy.adoptableAsCurrent("https://app.uniswap.org/"))
        // Wiring: onPageStarted stops + names both blocks, and
        // finished/history only adopt allowed pages.
        val browser = mainFile("ui/screens/InAppBrowser.kt").readText()
        assertTrue(browser.contains("InAppBrowserPolicy.redirectBlock(pageUrl)"))
        assertTrue(browser.contains("RedirectBlock.INSECURE"))
        assertTrue(browser.contains("R.string.browser_insecure_link"))
        // CONNECT3H: +2 provider-binding checks (page start
        // origin bind, page finish re-inject guard).
        assertEquals(
            5,
            browser.split("adoptableAsCurrent(pageUrl)").size - 1,
        )
    }

    // ---------- DR-06 Routescan 1155 naming ----------

    private fun routescan1155(contract: String, tokenId: String) =
        NftService.parseRoutescan(
            Json.parseToJsonElement(
                """{"items":[{"chainId":"1","tokenAddress":"$contract",""" +
                    """"tokenId":"$tokenId","balance":"4"}]}""",
            ).jsonObject,
            chainId = 1, erc1155 = true,
        ).single()

    @Test
    fun routescan1155UnnamedItemIsNamedByContract() {
        // Live shape (17 Dec 2026, vitalik ETH page 1): no
        // collectionName/collectionSymbol keys at all.
        val item = routescan1155(
            "0x326490A8f5dCaEAa4a2Ad9ea902990c5b0834D9B",
            "1154176857723061535322065504370124660086513746726",
        )
        assertNull(item.collectionName)
        assertEquals(NftLeg.ROUTESCAN, item.source)
        assertEquals("Collectible 0x3264…4D9B #…13746726", item.displayName)
        // Two unnamed collections are distinguishable.
        val other = routescan1155(
            "0x915A22A152654714FcecA3f4704fCf6bd314624c", "0",
        )
        assertEquals("Collectible 0x915A…624c #0", other.displayName)
        assertTrue(item.displayName != other.displayName)
    }

    @Test
    fun namedAndOtherLegNamingUnchanged() {
        // Routescan 721 states a collection name: untouched.
        val named = NftService.parseRoutescan(
            Json.parseToJsonElement(
                """{"items":[{"tokenAddress":"0x0000000000696760E15f265e828DB644A0c242EB",""" +
                    """"tokenId":"9","collectionName":"Wei Name Service",""" +
                    """"collectionSymbol":"WEI"}]}""",
            ).jsonObject,
            chainId = 1, erc1155 = false,
        ).single()
        assertEquals("Wei Name Service #9", named.displayName)
        // Symbol-only collection names by symbol, not contract.
        val symbolOnly = named.copy(collectionName = null)
        assertEquals("WEI #9", symbolOnly.displayName)
        // Non-Routescan unnamed keeps the DL-145 fallback.
        val blockscout = NftItem(
            chainId = 1,
            contract = "0x1111111111111111111111111111111111111111",
            tokenId = "7", name = null, imageUrl = null,
            collectionName = "  ", collectionSymbol = null,
            tokenType = "ERC-721", description = null,
            attributes = emptyList(), source = NftLeg.BLOCKSCOUT,
        )
        assertEquals("Collectible #7", blockscout.displayName)
        // Metadata name still wins over everything.
        assertEquals(
            "Real Name",
            routescan1155("0x326490A8f5dCaEAa4a2Ad9ea902990c5b0834D9B", "1")
                .copy(name = "Real Name").displayName,
        )
    }
}
