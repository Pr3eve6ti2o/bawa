package com.bawa.wallet.ui

import com.bawa.wallet.chains.BalanceSanity
import com.bawa.wallet.chains.Chain
import com.bawa.wallet.nonevm.CosmosChains
import com.bawa.wallet.nonevm.CosmosEndpoints
import com.bawa.wallet.nonevm.HistoryUnavailable
import com.bawa.wallet.nonevm.MayaPrice
import com.bawa.wallet.nonevm.NonEvmHistory
import com.bawa.wallet.nonevm.NonEvmHistoryParses
import com.bawa.wallet.nonevm.SuiEndpoints
import com.bawa.wallet.nonevm.SuiParses
import com.bawa.wallet.nonevm.TonJettons
import com.bawa.wallet.nonevm.UtxoChains
import com.bawa.wallet.qr.PaymentLinks
import com.bawa.wallet.qr.ScanRoute
import com.bawa.wallet.qr.ScanRouting
import com.bawa.wallet.send.L1Fee
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * RECHECK Step 4 Fix Batch F2: regression tests for the UPSTREAM
 * opens/partials. Each pins behaviour that did not exist (or
 * was wrong) on the pre-F2 tree.
 */
class RecheckFixF2Test {

    private val json = Json { ignoreUnknownKeys = true }
    private fun obj(text: String) = json.parseToJsonElement(text).jsonObject
    private fun arr(text: String) = json.parseToJsonElement(text).jsonArray

    // ---- Item 6 small opens ----

    @Test
    fun mantleIsInL1FeeSet() {
        // Oracle answered getL1Fee non-zero live; pre-F2 the
        // fee was real but unpriced in review/MAX.
        assertTrue(5000L in L1Fee.OP_STACK_CHAIN_IDS)
        assertTrue(L1Fee.appliesTo(Chain.MANTLE))
    }

    @Test
    fun tempoGarbageBalanceIsRejected() {
        // The exact value both Tempo hosts return.
        val garbage = BigInteger(
            "9612084f0316e0ebd5182f398e5195a51b5ca47667d4c9b26c9b26c9b26c9b2", 16,
        )
        assertFalse(BalanceSanity.isPlausible(garbage))
        try {
            BalanceSanity.requirePlausible(garbage, "Tempo")
            fail("garbage balance must throw (fail closed)")
        } catch (expected: Exception) {
            assertTrue(expected.message!!.contains("Implausible"))
        }
        // Real holdings never trip the bound.
        assertTrue(BalanceSanity.isPlausible(BigInteger.ZERO))
        assertTrue(
            BalanceSanity.isPlausible(BigInteger("120000000").shiftLeft(60)),
        )
    }

    @Test
    fun polygonWorkingRpcLeadsFailover() {
        // polygon-rpc.com answers HTTP 401 (tenant disabled).
        assertEquals(
            "https://polygon-bor-rpc.publicnode.com",
            Chain.POLYGON.rpcUrls.first(),
        )
        assertTrue(Chain.POLYGON.rpcUrls.size >= 2)
    }

    @Test
    fun runeAndCacaoHaveSecondHosts() {
        assertEquals(2, CosmosEndpoints.forChain(CosmosChains.THORCHAIN).size)
        assertEquals(2, CosmosEndpoints.forChain(CosmosChains.MAYACHAIN).size)
        assertTrue(
            CosmosEndpoints.forChain(CosmosChains.THORCHAIN)
                .contains("https://lcd-thorchain.keplr.app"),
        )
        assertTrue(
            CosmosEndpoints.forChain(CosmosChains.MAYACHAIN)
                .contains("https://mayanode.mayachain.info"),
        )
    }

    @Test
    fun suiHasSecondHost() {
        assertEquals(2, SuiEndpoints.ALL.size)
        assertTrue(SuiEndpoints.ALL.contains("https://mainnet.suiet.app"))
    }

    @Test
    fun cacaoPriceFromMayaPoolShape() {
        // Live-probed pool figures (10 Dec 2026).
        val price = MayaPrice.parsePoolPrice(
            obj(
                """{"balance_cacao":"15610275867735900",
                    "balance_asset":"12484589359137",
                    "asset":"ETH.USDC-0XA0B86991C6218B36C1D19D4A2E9EB0CE3606EB48",
                    "status":"Available","decimals":6}""",
            ),
        )
        assertTrue(price != null)
        // ≈ $0.080 — not $8 (the 10^8/10^10 normalisation).
        assertTrue(price!! > BigDecimal("0.07") && price < BigDecimal("0.09"))
        // Suspended pool / garbage shapes price nothing.
        assertNull(
            MayaPrice.parsePoolPrice(
                obj("""{"balance_cacao":"1","balance_asset":"1","status":"Suspended"}"""),
            ),
        )
        assertNull(MayaPrice.parsePoolPrice(obj("""{"status":"Available"}""")))
    }

    @Test
    fun dataRecipientsNoteIsFactualAndComplete() {
        val titles = DataRecipientsPolicy.RECIPIENTS.map { it.title }
        assertTrue(titles.contains("No developer server"))
        assertTrue(titles.contains("Blockchain RPC operators"))
        assertTrue(titles.contains("Block explorers and indexers"))
        assertTrue(titles.contains("Swap aggregators"))
        assertTrue(titles.contains("Address screening"))
        assertTrue(DataRecipientsPolicy.INTRO.contains("IP address"))
        // No recipient claims the phrase/keys leave the device.
        assertTrue(
            DataRecipientsPolicy.RECIPIENTS.first().detail
                .contains("never leave the device"),
        )
    }

    // ---- Items 1+4: payment links + scan routing ----

    @Test
    fun paymentLinkRoundTrips() {
        val cosmos = "cosmos1r5v5srda7xfth3hn2s26txvrcrntldjumt8mhl"
        val link = PaymentLinks.build("ATOM", cosmos, "1.5")
        assertEquals("cosmos:$cosmos?amount=1.5", link)
        val parsed = PaymentLinks.parse(link!!)
        assertTrue(parsed is PaymentLinks.Parsed.Ok)
        parsed as PaymentLinks.Parsed.Ok
        assertEquals("ATOM", parsed.kind)
        assertEquals(cosmos, parsed.address)
        assertEquals("1.5", parsed.amountText)
        // Scan routing reaches the same destination, locked.
        val route = ScanRouting.classify(link)
        assertTrue(route is ScanRoute.NonEvm)
        route as ScanRoute.NonEvm
        assertEquals("ATOM", route.kind)
        assertTrue(route.recipientLocked && route.amountLocked)
    }

    @Test
    fun tonPaymentLinkUsesNanoAmount() {
        val ton = "UQCQqH256ZpSbHiVgQznxnScA0fc67PntxMZjQzAtFUsslON"
        val link = PaymentLinks.build("TON", ton, "0.25")
        assertEquals("ton://transfer/$ton?amount=250000000", link)
        val route = ScanRouting.classify(link!!)
        assertTrue(route is ScanRoute.NonEvm)
        assertEquals("0.25", (route as ScanRoute.NonEvm).amountText)
    }

    @Test
    fun paymentLinkFailsClosed() {
        // Bad checksum, excess precision, zero, req- param,
        // repeated amount: all refused, none re-routed.
        assertNull(PaymentLinks.build("ATOM", "cosmos1invalid", "1"))
        assertNull(
            PaymentLinks.build(
                "ATOM", "cosmos1r5v5srda7xfth3hn2s26txvrcrntldjumt8mhl", "0.0000001",
            ),
        )
        assertTrue(
            ScanRouting.classify(
                "cosmos:cosmos1r5v5srda7xfth3hn2s26txvrcrntldjumt8mhl?amount=0",
            ) is ScanRoute.Unsupported,
        )
        assertTrue(
            ScanRouting.classify(
                "litecoin:ltc1qj0xmcw3ttxgsfhzzcft9ac9nwp8smzq778lu3c?req-x=1",
            ) is ScanRoute.Unsupported,
        )
        assertTrue(
            ScanRouting.classify(
                "dogecoin:DMr31kgb3rWbgT9h7d7iPaqFjVPxheWM38?amount=1&amount=2",
            ) is ScanRoute.Unsupported,
        )
    }

    @Test
    fun bareAddressesRouteToTheirChain() {
        val cases = mapOf(
            "ltc1qj0xmcw3ttxgsfhzzcft9ac9nwp8smzq778lu3c" to "LTC",
            "DMr31kgb3rWbgT9h7d7iPaqFjVPxheWM38" to "DOGE",
            "Xn4QfejpcWVkijM1EbPmDaFTLrnAixXUcC" to "DASH",
            "t1dUDJ62ANtmebE8drFg7g2MWYwXHQ6Xu3F" to "ZEC",
            "bitcoincash:qzlpu4vqftmmufrt2zvh8v2l8kskjuwllcmx6mydzm" to "BCH",
            "cosmos1r5v5srda7xfth3hn2s26txvrcrntldjumt8mhl" to "ATOM",
            "osmo1r5v5srda7xfth3hn2s26txvrcrntldjuns5tpd" to "OSMO",
            "thor1tzqpazne9ku5ds4jghr94qy2ry2xf7qp33l4kv" to "RUNE",
            "maya1tzqpazne9ku5ds4jghr94qy2ry2xf7qp3xpequ" to "CACAO",
            "UQCQqH256ZpSbHiVgQznxnScA0fc67PntxMZjQzAtFUsslON" to "TON",
            "TEfhiqsW1SdN44DeHrAWVmbyr8ZbvChrtS" to "TRX",
        )
        for ((address, kind) in cases) {
            val route = ScanRouting.classify(address)
            assertTrue("$address -> $route", route is ScanRoute.NonEvm)
            assertEquals(kind, (route as ScanRoute.NonEvm).kind)
            assertEquals(address, route.address)
            assertNull(route.amountText)
        }
    }

    @Test
    fun ambiguousBareFormsAreNotGuessed() {
        // 0x+64hex is Sui/Aptos/a hash — never guessed.
        // Built, not literal: a 64-hex literal trips the secret scan.
        val hex64 = "0x" + "226b5b5c".repeat(8)
        assertNull(PaymentLinks.classifyBare(hex64))
        // Their payment links name the chain explicitly.
        val suiRoute = ScanRouting.classify("sui:$hex64?amount=2")
        assertTrue(suiRoute is ScanRoute.NonEvm)
        assertEquals("SUI", (suiRoute as ScanRoute.NonEvm).kind)
        val aptRoute = ScanRouting.classify("aptos:$hex64")
        assertTrue(aptRoute is ScanRoute.NonEvm)
        assertEquals("APT", (aptRoute as ScanRoute.NonEvm).kind)
    }

    // ---- Item 3: history readers (parse shapes) ----

    @Test
    fun esploraHistoryNetAmount() {
        val addr = "ltc1qj0xmcw3ttxgsfhzzcft9ac9nwp8smzq778lu3c"
        val items = NonEvmHistoryParses.parseEsplora(
            arr(
                """[{"txid":"aa","vin":[{"prevout":{"scriptpubkey_address":"other","value":1000}}],
                    "vout":[{"scriptpubkey_address":"$addr","value":900},
                            {"scriptpubkey_address":"other2","value":50}],
                    "status":{"confirmed":true,"block_time":1700000000}}]""",
            ),
            addr,
        )
        assertEquals(1, items.size)
        assertEquals(BigInteger.valueOf(900), items[0].amountRaw)
        assertEquals(1700000000000L, items[0].timestampMillis)
        assertEquals("Confirmed", items[0].status)
    }

    @Test
    fun blockCypherHistoryGroupsRefs() {
        // Live-probed shape: input ref (tx_output_n -1) is a spend.
        val items = NonEvmHistoryParses.parseBlockCypher(
            obj(
                """{"address":"D","txrefs":[
                    {"tx_hash":"h1","tx_input_n":0,"tx_output_n":-1,"value":500,
                     "confirmations":4,"confirmed":"2026-12-10T16:53:52Z"},
                    {"tx_hash":"h1","tx_input_n":-1,"tx_output_n":1,"value":200,
                     "confirmations":4,"confirmed":"2026-12-10T16:53:52Z"},
                    {"tx_hash":"h2","tx_input_n":-1,"tx_output_n":0,"value":700,
                     "confirmations":0}]}""",
            ),
        )
        assertEquals(2, items.size)
        val h1 = items.first { it.hash == "h1" }
        assertEquals(BigInteger.valueOf(-300), h1.amountRaw)
        assertEquals("Confirmed", h1.status)
        val h2 = items.first { it.hash == "h2" }
        assertEquals(BigInteger.valueOf(700), h2.amountRaw)
        assertEquals("Pending", h2.status)
        // No txrefs key = the empty attestation, not an error.
        assertTrue(
            NonEvmHistoryParses.parseBlockCypher(obj("""{"address":"D"}""")).isEmpty(),
        )
    }

    @Test
    fun soChainHistoryBalanceChange() {
        val items = NonEvmHistoryParses.parseSoChain(
            obj(
                """{"status":"success","data":{"transactions":[
                    {"hash":"0343","value_sent":"0.00212977","value_received":"0.0",
                     "balance_change":"-0.00212977","time":1765519703,"block":3166377}]}}""",
            ),
        )
        assertEquals(BigInteger.valueOf(-212977), items[0].amountRaw)
        assertEquals("Confirmed", items[0].status)
    }

    @Test
    fun cosmosHistoryNetFromTransferEvents() {
        val addr = "cosmos1r5v5srda7xfth3hn2s26txvrcrntldjumt8mhl"
        val items = NonEvmHistoryParses.parseCosmosTxs(
            obj(
                """{"tx_responses":[{
                    "txhash":"ABC","code":0,"timestamp":"2026-12-10T10:00:00Z",
                    "tx":{"body":{"messages":[{
                        "@type":"/cosmos.bank.v1beta1.MsgSend",
                        "from_address":"cosmos1sender","to_address":"$addr"}]}},
                    "events":[{"type":"transfer","attributes":[
                        {"key":"recipient","value":"$addr"},
                        {"key":"sender","value":"cosmos1sender"},
                        {"key":"amount","value":"1500000uatom"}]}]}],
                   "txs":[],"pagination":null,"total":"1"}""",
            ),
            CosmosChains.COSMOS_HUB,
            addr,
        )
        assertEquals(BigInteger.valueOf(1500000), items[0].amountRaw)
        assertEquals("cosmos1sender", items[0].counterparty)
        assertEquals("Confirmed", items[0].status)
        // Multi-coin amount strings pick the native leg only.
        assertEquals(
            BigInteger.valueOf(5),
            NonEvmHistoryParses.parseCosmosCoin("5uatom,7uusdc", "uatom"),
        )
        assertNull(NonEvmHistoryParses.parseCosmosCoin("7uusdc", "uatom"))
    }

    @Test
    fun cacaoHistoryIsNamedUnavailable() = runBlocking {
        try {
            NonEvmHistory.history(
                "CACAO", "maya1tzqpazne9ku5ds4jghr94qy2ry2xf7qp3xpequ",
            )
            fail("CACAO history must be unavailable, not empty")
        } catch (expected: HistoryUnavailable) {
            assertTrue(expected.message!!.contains("403"))
        }
    }

    @Test
    fun tonHistoryFromEvents() {
        val addr = "UQCQqH256ZpSbHiVgQznxnScA0fc67PntxMZjQzAtFUsslON"
        val raw = com.bawa.wallet.nonevm.TonAddress.toRaw(addr)!!
        val items = NonEvmHistoryParses.parseTonEvents(
            obj(
                """{"events":[{"event_id":"ev1","timestamp":1727907339,"actions":[{
                    "type":"TonTransfer","status":"ok",
                    "TonTransfer":{"sender":{"address":"0:aaaa"},
                                   "recipient":{"address":"$raw"},
                                   "amount":2256704}}]}]}""",
            ),
            addr,
        )
        assertEquals(BigInteger.valueOf(2256704), items[0].amountRaw)
        assertEquals("0:aaaa", items[0].counterparty)
    }

    @Test
    fun tronHistoryFromTronGrid() {
        val addr = "TEfhiqsW1SdN44DeHrAWVmbyr8ZbvChrtS"
        val hex = com.bawa.wallet.nonevm.TronAddress.toHex(addr)!!
        val items = NonEvmHistoryParses.parseTronGrid(
            obj(
                """{"data":[{"txID":"be32","block_timestamp":1796798307000,
                    "ret":[{"contractRet":"SUCCESS"}],
                    "raw_data":{"contract":[{
                        "type":"TransferContract",
                        "parameter":{"value":{
                            "amount":32000,
                            "owner_address":"$hex",
                            "to_address":"41a33891dbfb99d5dbe0588f891efc61ac3347f7b7"}}}]}}]}""",
            ),
            addr,
        )
        assertEquals(BigInteger.valueOf(-32000), items[0].amountRaw)
        assertEquals("Confirmed", items[0].status)
        assertTrue(items[0].counterparty!!.startsWith("T"))
    }

    @Test
    fun suiHistoryFromBalanceChanges() {
        val addr = "0x" + "226b5b5c".repeat(8)
        val items = NonEvmHistoryParses.parseSuiTransactions(
            obj(
                """{"address":{"transactions":{"nodes":[{
                    "digest":"dg1","sender":{"address":"0xsender"},
                    "effects":{"timestamp":"2026-12-10T10:00:00Z","status":"SUCCESS",
                        "balanceChanges":{"nodes":[
                            {"amount":"5000000000","owner":{"address":"$addr"},
                             "coinType":{"repr":"0x2::sui::SUI"}},
                            {"amount":"999","owner":{"address":"$addr"},
                             "coinType":{"repr":"0x2::coin::Coin"}}]}}}]}}}""",
            ),
            addr,
        )
        // Only the SUI leg counts.
        assertEquals(BigInteger("5000000000"), items[0].amountRaw)
        assertEquals("Confirmed", items[0].status)
    }

    @Test
    fun aptosHistoryFromActivities() {
        val items = NonEvmHistoryParses.parseAptosActivities(
            obj(
                """{"fungible_asset_activities":[
                    {"transaction_version":123,"amount":100000000,"asset_type":"0xa",
                     "type":"0x1::fungible_asset::Deposit",
                     "transaction_timestamp":"2026-12-10T10:00:00"},
                    {"transaction_version":122,"amount":500,"asset_type":"0xdead",
                     "type":"0x1::fungible_asset::Deposit"},
                    {"transaction_version":121,"amount":200000000,"asset_type":"0xa",
                     "type":"0x1::fungible_asset::Withdraw"}]}""",
            ),
        )
        // Non-APT activity dropped; deposit +, withdraw −.
        assertEquals(2, items.size)
        assertEquals(BigInteger("100000000"), items[0].amountRaw)
        assertEquals(BigInteger("-200000000"), items[1].amountRaw)
    }

    @Test
    fun cardanoHistoryNetFromOutputsAndInputs() {
        val addr = "addr1qxd0fjtrluvcwyp50nlnzjlnagjmp9ef7y7ny6xksjyq4uwjgjyrkamu3ph7tz9shg0fxv6ksyada4se6qvgmwdgkk2s7fetjk"
        val stubs = NonEvmHistoryParses.parseKoiosAddressTxs(
            arr("""[{"tx_hash":"h1","block_time":1790263639}]"""),
        )
        val items = NonEvmHistoryParses.parseKoiosTxInfos(
            arr(
                """[{"tx_hash":"h1","tx_timestamp":1790263639,
                    "inputs":[{"value":"3000000","payment_addr":{"bech32":"$addr"}}],
                    "outputs":[{"value":"1000000","payment_addr":{"bech32":"$addr"}},
                               {"value":"1900000","payment_addr":{"bech32":"addr1other"}}]}]""",
            ),
            stubs,
            addr,
        )
        assertEquals(BigInteger.valueOf(-2000000), items[0].amountRaw)
        assertEquals(1790263639000L, items[0].timestampMillis)
    }

    @Test
    fun historyKindsCoverTheRecordedOpens() {
        for (kind in listOf(
            "BCH", "LTC", "DOGE", "DASH", "ZEC", "ATOM", "OSMO", "TIA",
            "INJ", "SEI", "RUNE", "CACAO", "NOBLE", "TON", "TRX",
            "SUI", "APT", "ADA",
        )) {
            assertTrue(kind, kind in NonEvmHistory.KINDS)
        }
        assertTrue(UtxoChains.ALL.all { it.historyAvailable })
        assertFalse(CosmosChains.MAYACHAIN.historyAvailable)
    }

    // ---- Item 7: Jettons + ZEC ----

    @Test
    fun jettonBalancesParseAndDropZero() {
        // Live-probed tonapi shape (Tether treasury).
        val items = TonJettons.parse(
            obj(
                """{"balances":[
                    {"balance":"954188090649245",
                     "jetton":{"address":"0:b113","name":"Tether USD",
                               "symbol":"USD₮","decimals":6,
                               "verification":"whitelist"}},
                    {"balance":"0",
                     "jetton":{"address":"0:dead","name":"Drained",
                               "symbol":"DRN","decimals":9,
                               "verification":"none"}}]}""",
            ),
        )
        assertEquals(1, items.size)
        assertEquals("USD₮", items[0].symbol)
        assertEquals(6, items[0].decimals)
        assertTrue(items[0].verified)
        assertEquals(BigInteger("954188090649245"), items[0].balanceRaw)
    }

    @Test
    fun zecSendDisabledAfterNu7Probe() {
        // Probe evidence: tour-fix2/f2-log.txt —
        // "bad-tx-v4-after-nu7" from Blockchair push.
        assertFalse(UtxoChains.ZCASH.sendEnabled)
        // ZIP-317 conventional floor headroom.
        assertTrue(UtxoChains.ZEC_FEE_ZAT_PER_BYTE >= 40L)
    }

    // ---- Sui fallback parses ----

    @Test
    fun suiFallbackParses() {
        assertEquals(
            BigInteger.ZERO,
            SuiParses.parseRpcBalance(obj("""{"totalBalance":"0"}""")),
        )
        val coins = SuiParses.parseRpcCoins(
            obj(
                """{"data":[{"coinObjectId":"0xabc","version":"7","digest":"dg"}]}""",
            ),
        )
        assertEquals("0xabc", coins[0].objectId)
        assertEquals(7L, coins[0].version)
        assertEquals(
            42L,
            SuiParses.parseRpcCheckpoint(
                json.parseToJsonElement("\"42\""),
            ),
        )
        // A failed execute throws with the status.
        try {
            SuiParses.parseRpcExecute(
                obj("""{"effects":{"status":{"status":"failure"}}}"""),
            )
            fail("failed execute must throw")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message!!.contains("failure"))
        }
    }

    @Test
    fun historyDeadlineIsFinite() {
        assertTrue(LoadDeadlinePolicy.HISTORY_MS in 5_000L..30_000L)
    }
}
