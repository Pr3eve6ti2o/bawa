package com.bawa.wallet

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Eip55
import com.bawa.wallet.chains.FakeRpc
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.RpcException
import com.bawa.wallet.engine.Bech32
import com.bawa.wallet.send.Rlp
import com.bawa.wallet.ui.AddressFormat
import com.bawa.wallet.ui.AmountEntryPolicy
import com.bawa.wallet.ui.AmountEntryState
import java.io.File
import java.math.BigInteger
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * RECHECK Fix Batch F5 — tests that would have failed before:
 * DL-051 RpcClient offline remainder, A4 property targets
 * 8..13 (Hex, Eip55, Bech32, RLP, AmountEntry, AddressFormat),
 * PRACTICES #44 log hygiene, #39 contentDescription budget,
 * #33 version scheme.
 */
class RecheckFixF5Test {

    private fun mainRoot(): File = listOf(
        File("app/src/main/java/com/bawa/wallet"),
        File("src/main/java/com/bawa/wallet"),
    ).first { it.isDirectory }

    private fun projectRoot(): File =
        if (File("app/src/main").isDirectory) File(".") else File("..")

    // ---- DL-051: RpcClient paths Wave 2A did not cover ----

    private val urlA = "https://a.example/rpc"

    private fun testChain() = Chain(
        chainId = 1, name = "Test Chain", nativeSymbol = "ETH",
        rpcUrls = listOf(urlA), blockscoutBase = "", explorerBase = "",
    )

    private fun okFake(result: (String) -> kotlinx.serialization.json.JsonElement): FakeRpc {
        val fake = FakeRpc()
        fake.handler = { rec ->
            if (rec.method == "eth_chainId") JsonPrimitive("0x1") else result(rec.method)
        }
        return fake
    }

    @Test
    fun rpcEthCallEncodesFromValueAndBlockTag() {
        val fake = okFake { JsonPrimitive("0xdead") }
        val rpc = fake.client(testChain())
        val out = runBlocking {
            rpc.ethCall(
                to = "0x1111111111111111111111111111111111111111",
                data = "0x1234",
                from = "0x2222222222222222222222222222222222222222",
                value = BigInteger.valueOf(255),
                block = "0x10",
            )
        }
        assertEquals("0xdead", out)
        val params = fake.requestsTo(urlA, "eth_call").single().params
        val callObj = params[0].jsonObject
        assertEquals("0x1111111111111111111111111111111111111111", callObj["to"]!!.jsonPrimitive.content)
        assertEquals("0x2222222222222222222222222222222222222222", callObj["from"]!!.jsonPrimitive.content)
        assertEquals("0xff", callObj["value"]!!.jsonPrimitive.content)
        assertEquals("0x10", params[1].jsonPrimitive.content)
    }

    @Test
    fun rpcFeeHistorySendsCallerPercentiles() {
        val fake = okFake { JsonObject(emptyMap()) }
        val rpc = fake.client(testChain())
        runBlocking { rpc.feeHistory(blockCount = 4, percentiles = listOf(10.0, 50.0, 90.0)) }
        val params = fake.requestsTo(urlA, "eth_feeHistory").single().params
        assertEquals("0x4", params[0].jsonPrimitive.content)
        assertEquals("latest", params[1].jsonPrimitive.content)
        assertEquals(
            listOf(10.0, 50.0, 90.0),
            params[2].jsonArray.map { it.jsonPrimitive.content.toDouble() },
        )
    }

    @Test
    fun rpcReceiptAndTxNullResultsAreNullNotCrash() {
        val fake = okFake { JsonNull }
        val rpc = fake.client(testChain())
        assertNull(runBlocking { rpc.getTransactionReceipt("0xabc") })
        assertNull(runBlocking { rpc.getTransactionByHash("0xabc") })
    }

    @Test
    fun rpcErrorMemberFailsTheCall() {
        val fake = FakeRpc()
        fake.rawResponse = { rec ->
            if (rec.method == "eth_chainId") {
                200 to """{"jsonrpc":"2.0","id":1,"result":"0x1"}"""
            } else {
                200 to """{"jsonrpc":"2.0","id":1,"error":{"code":-32000,"message":"boom"}}"""
            }
        }
        val rpc = fake.client(testChain())
        assertThrows(RpcException::class.java) {
            runBlocking { rpc.blockNumber() }
        }
    }

    @Test
    fun rpcExplicitErrorNullIsSuccess() {
        // DL-100 leg, offline: "error": null must not discard
        // a good result.
        val fake = FakeRpc()
        fake.rawResponse = { rec ->
            val result = if (rec.method == "eth_chainId") "\"0x1\"" else "\"0x2a\""
            200 to """{"jsonrpc":"2.0","id":1,"error":null,"result":$result}"""
        }
        val rpc = fake.client(testChain())
        assertEquals(42L, runBlocking { rpc.blockNumber() })
    }

    @Test
    fun rpcHttpErrorAndMissingResultFail() {
        val httpFake = FakeRpc()
        httpFake.rawResponse = { 500 to "server error" }
        assertThrows(RpcException::class.java) {
            runBlocking { httpFake.client(testChain()).blockNumber() }
        }
        val noResult = FakeRpc()
        noResult.rawResponse = { 200 to """{"jsonrpc":"2.0","id":1}""" }
        assertThrows(RpcException::class.java) {
            runBlocking { noResult.client(testChain()).blockNumber() }
        }
    }

    @Test
    fun rpcImplausibleBalanceIsRefused() {
        // A hash-like balance (>2^128) must throw, never render.
        val fake = okFake { JsonPrimitive("0x" + "ff".repeat(32)) }
        val rpc = fake.client(testChain())
        assertThrows(RpcException::class.java) {
            runBlocking {
                rpc.getBalance("0x1111111111111111111111111111111111111111")
            }
        }
    }

    @Test
    fun rpcEstimateGasAndNonceEncode() {
        val fake = okFake { JsonPrimitive("0x5208") }
        val rpc = fake.client(testChain())
        val gas = runBlocking {
            rpc.estimateGas(
                "0x1111111111111111111111111111111111111111",
                "0x2222222222222222222222222222222222222222",
                BigInteger.ZERO,
            )
        }
        assertEquals(BigInteger.valueOf(21000), gas)
        val params = fake.requestsTo(urlA, "eth_estimateGas").single().params
        assertEquals("0x0", params[0].jsonObject["value"]!!.jsonPrimitive.content)
        assertEquals(
            BigInteger.valueOf(21000),
            runBlocking {
                rpc.getTransactionCount("0x1111111111111111111111111111111111111111")
            },
        )
    }

    // ---- A4: property targets 8..13 (seeded, deterministic) ----

    private val rng = Random(0xF5A4)

    @Test
    fun propertyHexRoundTripsAndRefusesGarbage() {
        repeat(500) {
            val bytes = ByteArray(rng.nextInt(0, 40)) { rng.nextInt(256).toByte() }
            assertTrue(bytes.contentEquals(Hex.hexToBytes(Hex.bytesToHex(bytes))))
            val value = BigInteger(rng.nextInt(0, 256), java.util.Random(rng.nextLong()))
            assertEquals(value, Hex.parseQuantity(Hex.toQuantity(value)))
        }
        repeat(200) {
            val garbage = buildString {
                repeat(rng.nextInt(1, 20)) { append("ghijz!@# "[rng.nextInt(9)]) }
            }
            try {
                Hex.hexToBytes(garbage)
                // Only acceptable if it was actually valid hex.
                assertTrue(garbage.trim().removePrefix("0x").all {
                    it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F'
                })
            } catch (expected: IllegalArgumentException) {
                // classified refusal
            }
        }
    }

    @Test
    fun propertyEip55ChecksumIsIdempotentAndCaseStable() {
        repeat(300) {
            val bytes = ByteArray(20) { rng.nextInt(256).toByte() }
            val lower = "0x" + bytes.joinToString("") { "%02x".format(it) }
            val checksummed = Eip55.checksum(lower)
            assertEquals(checksummed, Eip55.checksum(checksummed))
            assertEquals(checksummed, Eip55.checksum(lower.uppercase().replace("0X", "0x")))
            assertEquals(lower, checksummed.lowercase())
        }
        // Non-addresses pass through unchanged (rendering boundary).
        assertEquals("not-an-address", Eip55.checksum("not-an-address"))
    }

    @Test
    fun propertyBech32RoundTripsAndMutationFailsChecksum() {
        repeat(200) {
            val payload = ByteArray(20) { rng.nextInt(256).toByte() }
            val encoded = Bech32.encodeBech32("cosmos", payload)
            val decoded = Bech32.decodeBech32(encoded)
            assertTrue(decoded != null)
            assertEquals("cosmos", decoded!!.first)
            assertTrue(payload.contentEquals(decoded.second))
            // Flip one data character: checksum must refuse.
            val pos = encoded.length - 8
            val flipped = encoded.substring(0, pos) +
                (if (encoded[pos] == 'q') 'p' else 'q') +
                encoded.substring(pos + 1)
            assertNull(Bech32.decodeBech32(flipped))
        }
        repeat(200) {
            val garbage = buildString {
                repeat(rng.nextInt(0, 60)) { append("abc1qpz! "[rng.nextInt(9)]) }
            }
            // Totality: never throws.
            Bech32.decodeBech32(garbage)
            Bech32.isValidBech32(garbage)
        }
    }

    @Test
    fun propertyRlpRoundTripsAndRefusesTrailingBytes() {
        fun randomItem(depth: Int): Rlp.Item =
            if (depth == 0 || rng.nextBoolean()) {
                Rlp.Item.Bytes(ByteArray(rng.nextInt(0, 70)) { rng.nextInt(256).toByte() })
            } else {
                Rlp.Item.List(List(rng.nextInt(0, 5)) { randomItem(depth - 1) })
            }
        repeat(300) {
            val item = randomItem(3)
            assertEquals(item, Rlp.decode(Rlp.encode(item)))
        }
        repeat(100) {
            val encoded = Rlp.encode(randomItem(2))
            assertThrows(IllegalArgumentException::class.java) {
                Rlp.decode(encoded + byteArrayOf(0x00))
            }
        }
    }

    @Test
    fun propertyAmountEntryNeverProducesMalformedBuffer() {
        repeat(200) {
            var state = AmountEntryState()
            repeat(40) {
                state = when (rng.nextInt(4)) {
                    0 -> AmountEntryPolicy.pressDigit(state, '0' + rng.nextInt(10))
                    1 -> AmountEntryPolicy.pressDot(state)
                    2 -> AmountEntryPolicy.backspace(state)
                    else -> AmountEntryPolicy.pressDigit(state, '0' + rng.nextInt(10))
                }
                val buffer = state.buffer(state.mode)
                assertTrue(buffer.count { it == '.' } <= 1)
                assertTrue(buffer.all { it.isDigit() || it == '.' })
            }
        }
    }

    @Test
    fun propertyAddressFormatChunksReassemble() {
        repeat(300) {
            val bytes = ByteArray(20) { rng.nextInt(256).toByte() }
            val address = "0x" + bytes.joinToString("") { "%02x".format(it) }
            val chunks = AddressFormat.chunks(address)
            assertEquals(address, chunks.joinToString(""))
            val preview = AddressFormat.preview(address)
            assertTrue(preview.length <= address.length)
        }
    }

    // ---- PRACTICES #44: no sensitive data in logs ----

    @Test
    fun noLogStatementCarriesExceptionMessageOrIdentifiers() {
        val offenders = mutableListOf<String>()
        mainRoot().walkTopDown().filter { it.extension == "kt" }.forEach { file ->
            val lines = file.readLines()
            lines.forEachIndexed { i, line ->
                if (line.contains("Log.w(") || line.contains("Log.e(") ||
                    line.contains("Log.d(") || line.contains("Log.i(")
                ) {
                    // The statement may span following string-
                    // literal lines only (the next statement's
                    // error presentation is not log content).
                    val window = (listOf(line) + lines.drop(i + 1)
                        .takeWhile { it.trim().startsWith("\"") })
                        .joinToString("\n")
                    if (window.contains(".message") || window.contains("\$hash") ||
                        window.contains("\$key") || window.contains("expectedHash")
                    ) {
                        offenders += "${file.name}:${i + 1}"
                    }
                }
            }
        }
        assertTrue("log statements leaking detail: $offenders", offenders.isEmpty())
    }

    // ---- PRACTICES #39: contentDescription=null budget ----

    @Test
    fun contentDescriptionNullSitesStayWithinAuditedBudget() {
        // F5 audit: every remaining null is a decorative icon
        // inside a labelled row/button (the row carries the
        // semantics). The budget is mechanical: a NEW null site
        // fails here until it is audited and the budget moved
        // deliberately. Frozen Defense.kt's site is included.
        // 11 Dec restore audit: 31st site is the Receive
        // asset-row chevron — decorative inside a row whose
        // title/subtitle carry the semantics; a spoken "open"
        // would duplicate the row. All 31 re-audited.
        // 12 Dec R1: 32nd site is HouseStatusChip's leading
        // icon — decorative inside a merged-semantics chip
        // whose label carries the meaning. Audited.
        // 12 Dec Makeover III F0: net +2 (34). New kit sites
        // audited: HouseRow chevron and HouseSelectorRow
        // chevron (decorative inside merged-semantics rows
        // whose title/value carry the meaning),
        // HouseSearchField glyph (placeholder/field carries
        // it), HouseBanner alert icon (consequence text
        // carries it; icon duplicates tone only). Offset by
        // duplicate-implementation sites deleted when
        // UiKit2/Widgets wrappers delegated to HouseKit.
        // 12 Dec Makeover III B1 loop 2: +5 (39) — Scan pill
        // glyph beside its "Scan" word and the four home
        // footer-row leading icons, all decorative inside
        // labelled merged-semantics rows. Audited.
        // 12 Dec Makeover III B2: +1 (40) — DoorwayIcon disc
        // glyph, decorative inside labelled doorway rows whose
        // titles carry the meaning. Audited.
        // 12 Dec Makeover III B4: +3 (43) — DApps Scan QR
        // glyph beside its label, a permission check beside
        // its plain-language label, Accounts
        // row chevron inside a merged-semantics row. All
        // decorative; adjacent text carries the meaning.
        // Audited.
        // 12 Dec Makeover III B6: +2 (45) — Settings hub row
        // disc glyph and Safety report disc glyph, decorative
        // inside merged-semantics HouseRows whose titles carry
        // the meaning. Audited.
        // 12 Dec Makeover III D5: +11 (56) — chevrons that
        // previously polluted merged TalkBack labels with
        // "Open details"/"Show…"/"Change…" now decorative
        // inside merged, role-carrying rows whose label +
        // Expanded/Collapsed state carry the meaning:
        // HouseStatusChip, StripCell, HouseDetailsExpander,
        // home account chip + zero-balances, Receive amount
        // + which-address, Send fee line, Swap selector +
        // tolerance + fees-&-route. Audited.
        // 13 Dec Makeover IV B2: net +1 (57) — Watch eye
        // panel glyph and Password shield panel glyph,
        // decorative; the consequence banner/rows beside
        // them carry the meaning in words. Audited.
        // 13 Dec Makeover IV B5: +2 (59) — Non-EVM history
        // direction-disc glyph (row title says Received/Sent)
        // and replacement-cancelled medallion check (headline
        // carries the verdict). Decorative. Audited.
        // 13 Dec Makeover IV B6: net +4 (63) — settings
        // identity-disc glyph, security toggle-row disc
        // glyph, alerts bell disc, paper disc / licence
        // chevron (offset by the retired hub disc site).
        // All decorative inside labelled rows/panels whose
        // titles carry the meaning. Audited.
        // 13 Dec Makeover IV B7: +1 (64) — snackbar check
        // glyph, decorative beside the message text which
        // carries the verdict. Audited.
        // 13 Dec Makeover IV Step 4 round 3: +1 (65) —
        // accounts honesty-inset caution glyph, decorative
        // beside the verbatim partial-data lines which
        // carry the meaning. Audited.
        // 14 Dec the external model polish + WC removal: net +3 (68).
        // the external model added 4 sites, each audited decorative /
        // duplicate, none meaningful alone: GlobalSearch
        // collectible thumb (the merged HouseRow title is
        // the same displayName the image used to repeat),
        // Onboarding watch-row chevron (title + "View only"
        // badge + Button role carry it), and the Receive
        // Copy/Share glyphs (visible Copy/Share text inside
        // buttons whose semantics are the full copyFull /
        // shareFull labels; the old icon descriptions
        // triple-spoke them). Giving any of the four a real
        // description would duplicate the merged label, not
        // add information, so they stay null. WC screen
        // deletion removed its 1 site (69 -> 68). Audited;
        // budget re-pinned at 68 deliberately.
        // 14 Dec DApps website icons: +1 (69) — the site
        // icon in DappDisc, decorative inside rows/sheets
        // whose name + host text carry the identity; a
        // spoken "<name> icon" would duplicate the row.
        // Audited; budget re-pinned at 69 deliberately.
        // 15 Dec Learn library: net +1 (70) — article-row
        // chevron, decorative inside a merged row whose
        // title + category/minutes carry the meaning; the
        // retired placeholder-row chevron offset one.
        // Audited; budget re-pinned at 70 deliberately.
        // 15 Dec ICON-QR unified Receive: +2 (72) — the
        // non-EVM Copy/Share glyphs, same audited rationale
        // as the EVM pair above (visible text + full button
        // semantics carry the meaning). Budget 72.
        // 17 Dec unit-triage audit: +1 (73) — About rebuild
        // row icon (About.kt), decorative beside the bold
        // title + subtitle in the merged row. Audited;
        // budget re-pinned at 73 deliberately.
        // 17 Dec continuation batch 4 VA-19: +1 (74) —
        // chain-member row chevron (Portfolio.kt),
        // decorative inside the merged row whose chain
        // name + balance carry the meaning. Audited;
        // budget re-pinned at 74 deliberately.
        var count = 0
        mainRoot().walkTopDown().filter { it.extension == "kt" }.forEach { file ->
            count += file.readText().split("contentDescription = null").size - 1
        }
        // 19 Dec connect3h visual: +1 (76) — NFT tile
        // options-disc glyph, decorative inside the
        // labelled options button whose semantics name
        // the collectible. Audited; budget 76.
        // 19 Dec Integration2 audit: +1 (77) — cross-result
        // medallion Clock (ResultScreen), decorative like
        // the pending/failed medallion glyphs beside it;
        // the headline + supporting line carry the state,
        // a spoken label would duplicate them. Budget 77.
        // 19 Dec Integration2 audit 2: +1 (78) — wave4 Learn
        // guide-row thumb glyph (LearnLiveUi), decorative
        // placeholder beside title + meta in the merged row,
        // same rationale as live-row thumbs. Budget 78.
        // 20 Dec Wave32: +1 (79) — GlobalSearch family
        // expander chevron, decorative inside the merged
        // row whose title/value/state carry the meaning.
        // Audited; budget 79.
        // 20 Dec Wave33: +2 (81) — Learn search glyphs
        // (both header forms), decorative inside the
        // merged search row whose contentDescription
        // carries "Search articles". Audited; budget 85.
        // 23 Dec fix-all: +8 (93) — integration a11y pass
        // (NFT artwork x2, Swap chain chevron x2, name/chain
        // text beside them) plus batch decorative glyphs
        // inside merged-semantics rows. Audited; budget 93.
        assertTrue(
            "contentDescription=null count $count exceeds audited budget 93",
            count <= 93,
        )
    }

    // ---- PRACTICES #33: version scheme ----

    @Test
    fun versionPropertiesCarryMonotonicScheme() {
        val props = File(projectRoot(), "version.properties").readText()
        val code = Regex("(?m)^versionCode=(\\d+)").find(props)!!.groupValues[1].toInt()
        val name = Regex("(?m)^versionName=(\\S+)").find(props)!!.groupValues[1]
        // F5 shipped build: code bumped past the long-lived 1,
        // name is semver-shaped. Every shipped build bumps code
        // by >=1 (recorded in version.properties header).
        assertTrue("versionCode $code must be > 1", code > 1)
        assertTrue(name.matches(Regex("\\d+\\.\\d+\\.\\d+")))
    }

    // ---- PRACTICES #12/#37/#47 + A9/A12 artefacts exist ----

    @Test
    fun practiceArtefactsAreInTree() {
        val root = projectRoot()
        val expected = listOf(
            "compose_compiler_config.conf",
            "config/detekt/detekt.yml",
            "Dockerfile",
            "fastlane/metadata/android/en-US/title.txt",
            ".github/workflows/verify.yml",
            ".github/workflows/codeql.yml",
        )
        val missing = expected.filter { !File(root, it).isFile }
        if (missing.isNotEmpty()) fail("missing F5 artefacts: $missing")
    }
}
