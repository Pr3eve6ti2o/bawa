package com.bawa.wallet.data

import com.bawa.wallet.data.network.HttpResult
import com.bawa.wallet.data.network.HttpTransport
import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Live history against a fake transport (Step 5, Lane B). No network
 * is touched. Statuses stay distinct: the fixtures pin Confirmed vs
 * Failed (EVM receipt flags), Pending vs Included vs Confirmed (Solana
 * confirmationStatus) and Pending vs Confirmed (Esplora).
 */
class LiveHistoryRepositoryTest {

    private class Rule(
        val matches: (method: String, url: String, body: String?) -> Boolean,
        val answer: (method: String, url: String, body: String?) -> String,
        val once: Boolean
    )

    private class FakeTransport : HttpTransport {
        private val rules = mutableListOf<Rule>()
        private val statusRules = mutableListOf<Triple<String, Int, String>>()
        val calls = mutableListOf<Triple<String, String, String?>>()

        fun onGet(urlPrefix: String, response: String) {
            rules += Rule(
                { method, url, _ -> method == "GET" && url.startsWith(urlPrefix) },
                { _, _, _ -> response },
                once = false
            )
        }

        /** Answer a GET with a non-200 status (e.g. TonAPI 404). */
        fun onGetStatus(urlPrefix: String, statusCode: Int, response: String) {
            statusRules += Triple(urlPrefix, statusCode, response)
        }

        fun onGetOnce(urlPrefix: String, response: String) {
            rules += Rule(
                { method, url, _ -> method == "GET" && url.startsWith(urlPrefix) },
                { _, _, _ -> response },
                once = true
            )
        }

        fun failGetOnce(urlPrefix: String) {
            rules += Rule(
                { method, url, _ -> method == "GET" && url.startsWith(urlPrefix) },
                { _, _, _ -> throw IOException("fake GET failure for $urlPrefix") },
                once = true
            )
        }

        fun onRpc(urlPrefix: String, rpcMethod: String, response: String) {
            rules += Rule(
                { method, url, body ->
                    method == "POST" && url.startsWith(urlPrefix) &&
                        rpcMethodOf(body) == rpcMethod
                },
                { _, _, _ -> response },
                once = false
            )
        }

        fun failRpcOnce(urlPrefix: String, rpcMethod: String) {
            rules += Rule(
                { method, url, body ->
                    method == "POST" && url.startsWith(urlPrefix) &&
                        rpcMethodOf(body) == rpcMethod
                },
                { _, _, _ -> throw IOException("fake RPC failure for $urlPrefix") },
                once = true
            )
        }

        private fun rpcMethodOf(body: String?): String? {
            if (body == null) return null
            return try {
                Json.parseToJsonElement(body).jsonObject["method"]?.jsonPrimitive?.content
            } catch (e: Exception) {
                null
            }
        }

        private fun dispatch(method: String, url: String, body: String?): String {
            calls += Triple(method, url, body)
            val iterator = rules.iterator()
            while (iterator.hasNext()) {
                val rule = iterator.next()
                if (rule.matches(method, url, body)) {
                    if (rule.once) iterator.remove()
                    return rule.answer(method, url, body)
                }
            }
            throw IOException("No fake rule for $method $url")
        }

        override suspend fun get(url: String): HttpResult {
            val statusRule = statusRules.firstOrNull { url.startsWith(it.first) }
            if (statusRule != null) {
                return HttpResult.Response(statusRule.second, statusRule.third)
            }
            return try {
                HttpResult.Response(200, dispatch("GET", url, null))
            } catch (e: IOException) {
                HttpResult.Failure(e.message ?: "fake failure")
            }
        }

        override suspend fun postJson(url: String, body: String): HttpResult = try {
            HttpResult.Response(200, dispatch("POST", url, body))
        } catch (e: IOException) {
            HttpResult.Failure(e.message ?: "fake failure")
        }
    }

    private fun chainJson(
        id: String,
        evmChainId: Int?,
        decimals: Int,
        rpcEndpoints: List<String>
    ): String {
        val rpcs = rpcEndpoints.joinToString(",") { "\"$it\"" }
        val evm = evmChainId?.toString() ?: "null"
        return """
            {"id":"$id","name":"$id","symbol":"TST","network":"mainnet","coinType":60,
            "assetSlip44":60,"coinTypeName":"test","trustWalletCoinType":60,
            "evmChainId":$evm,"networkId":"test:$id","assetId":"test:$id",
            "profileId":"test-$id","derivationPath":"m/44'/60'/0'/0/0",
            "decimals":$decimals,"rpcEndpoints":[$rpcs],"coingeckoId":"test",
            "priceSources":["coingecko"],"priceFallbackIds":{}}
        """.trimIndent()
    }

    private fun registryWith(vararg chains: String): ChainRegistry {
        val json = """
            {"version":1,"sourceCommit":"test","sourceDirty":false,
            "chainCount":${chains.size},"chains":[${chains.joinToString(",")}],
            "testnets":[]}
        """.trimIndent()
        return ChainRegistry.load(json)
    }

    private fun emptyTokens(): TokenRepository = TokenRepository.load(
        """{"version":1,"sourceCommit":"test","sourceDirty":false,"tokenCount":0,"tokens":[]}"""
    )

    private val address = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"

    private fun rpcResult(resultJson: String): String =
        """{"jsonrpc":"2.0","id":1,"result":$resultJson}"""

    private fun ethRegistry(): ChainRegistry = registryWith(
        chainJson("eth", 1, 18, listOf("https://rpc1.example", "https://rpc2.example")),
        chainJson("bsc", 56, 18, listOf("https://bsc-rpc.example")),
        chainJson("linea", 59144, 18, listOf("https://linea-rpc.example")),
        chainJson("sol", null, 9, listOf("https://solana-rpc.example")),
        chainJson("btc", null, 8, listOf("https://mempool.space/api", "https://blockstream.info/api"))
    )

    // --- EVM txlist ----------------------------------------------------------

    @Test
    fun evmHistoryParsingKeepsStatusesDistinct() = runBlocking {
        val transport = FakeTransport()
        transport.onGet(
            "https://api.routescan.io/v2/network/mainnet/evm/1/etherscan/api",
            """{"status":"1","message":"OK","result":[
                {"hash":"0xaaa","from":"$address","to":"0x0000000000000000000000000000000000000001",
                 "value":"1000","timeStamp":"1700000000","txreceipt_status":"1","isError":"0"},
                {"hash":"0xbbb","from":"$address","to":"0x0000000000000000000000000000000000000001",
                 "value":"2000","timeStamp":"1700000001","txreceipt_status":"0","isError":"0"},
                {"hash":"0xccc","from":"0x0000000000000000000000000000000000000001","to":"$address",
                 "value":"3000","timeStamp":"1700000002","txreceipt_status":"1","isError":"1"}
            ]}"""
        )
        val repo = LiveHistoryRepository(registryWith(
            chainJson("eth", 1, 18, listOf("https://rpc1.example"))
        ), transport, etherscanRetryDelayMs = 0)
        val result = repo.history("eth", address)
        assertTrue(result is HistoryResult.Available)
        val txs = (result as HistoryResult.Available).transactions
        assertEquals(3, txs.size)
        assertEquals(TransactionStatus.Confirmed, txs[0].status)
        assertEquals(TransactionStatus.Failed, txs[1].status)
        assertEquals(TransactionStatus.Failed, txs[2].status)
        assertEquals("https://eth.blockscout.com/tx/0xaaa", txs[0].explorerUrl)
    }

    @Test
    fun evmHistoryNoTransactionsIsEmptyAvailable() = runBlocking {
        val transport = FakeTransport()
        transport.onGet(
            "https://api.routescan.io/v2/network/mainnet/evm/1/etherscan/api",
            """{"status":"0","message":"No transactions found","result":[]}"""
        )
        val repo = LiveHistoryRepository(registryWith(
            chainJson("eth", 1, 18, listOf("https://rpc1.example"))
        ), transport, etherscanRetryDelayMs = 0)
        val result = repo.history("eth", address)
        assertTrue(result is HistoryResult.Available)
        assertTrue((result as HistoryResult.Available).transactions.isEmpty())
    }

    @Test
    fun evmHistoryChainWithoutIndexerIsUnavailable() = runBlocking {
        val repo = LiveHistoryRepository(ethRegistry(), FakeTransport(), etherscanRetryDelayMs = 0)
        val result = repo.history("bsc", address)
        assertTrue(result is HistoryResult.Unavailable)
        assertTrue((result as HistoryResult.Unavailable).reason.contains("no keyless indexer"))
    }

    /**
     * Still-open §75 (7), Lane 1 follow-up: avax and mantle are two
     * of the six null-explorer chains, and their history already flows
     * through Routescan — but the explorer base was null, so their
     * transaction records carried no explorer link. The bases are now
     * the real explorers (snowscan.xyz, mantlescan.xyz — both verified
     * live 2026-11-30 against a real Routescan tx hash), so the
     * records link out like every other EVM chain's.
     */
    @Test
    fun evmHistoryAvaxCarriesSnowscanLink() = runBlocking {
        val transport = FakeTransport()
        transport.onGet(
            "https://api.routescan.io/v2/network/mainnet/evm/43114/etherscan/api",
            """{"status":"1","message":"OK","result":[
                {"hash":"0xaaa","from":"$address","to":"0x0000000000000000000000000000000000000001",
                 "value":"1000","timeStamp":"1700000000","txreceipt_status":"1","isError":"0"}
            ]}"""
        )
        val repo = LiveHistoryRepository(registryWith(
            chainJson("avax", 43114, 18, listOf("https://rpc1.example"))
        ), transport, etherscanRetryDelayMs = 0)
        val result = repo.history("avax", address)
        assertTrue(result is HistoryResult.Available)
        val txs = (result as HistoryResult.Available).transactions
        assertEquals(1, txs.size)
        assertEquals("https://snowscan.xyz/tx/0xaaa", txs[0].explorerUrl)
    }

    @Test
    fun evmHistoryMantleCarriesMantlescanLink() = runBlocking {
        val transport = FakeTransport()
        transport.onGet(
            "https://api.routescan.io/v2/network/mainnet/evm/5000/etherscan/api",
            """{"status":"1","message":"OK","result":[
                {"hash":"0xbbb","from":"$address","to":"0x0000000000000000000000000000000000000001",
                 "value":"1000","timeStamp":"1700000000","txreceipt_status":"1","isError":"0"}
            ]}"""
        )
        val repo = LiveHistoryRepository(registryWith(
            chainJson("mantle", 5000, 18, listOf("https://rpc1.example"))
        ), transport, etherscanRetryDelayMs = 0)
        val result = repo.history("mantle", address)
        assertTrue(result is HistoryResult.Available)
        val txs = (result as HistoryResult.Available).transactions
        assertEquals(1, txs.size)
        assertEquals("https://mantlescan.xyz/tx/0xbbb", txs[0].explorerUrl)
    }

    /**
     * Still-open §75 (7): the other null-explorer chains that could
     * carry a link — opbnb and metis (bsc is pinned above, fantom by
     * fantomHistoryStaysUnavailableWithTatumRpc) — stay Unavailable.
     * They have no keyless history indexer at all (Routescan "chain
     * not supported"; Etherscan V2 502s opBNB and does not list Metis
     * — re-probed live 2026-11-30), so no transaction record exists
     * to attach an explorer link to. A link needs an indexer first
     * (owner decision: Etherscan API key or another indexer).
     */
    @Test
    fun evmHistoryOpbnbAndMetisStayUnavailableWithoutIndexer() = runBlocking {
        val repo = LiveHistoryRepository(registryWith(
            chainJson("opbnb", 204, 18, listOf("https://opbnb-rpc.example")),
            chainJson("metis", 1088, 18, listOf("https://metis-rpc.example"))
        ), FakeTransport(), etherscanRetryDelayMs = 0)
        for (chainId in listOf("opbnb", "metis")) {
            val result = repo.history(chainId, address)
            assertTrue(result is HistoryResult.Unavailable)
            assertTrue(
                (result as HistoryResult.Unavailable).reason.contains("no keyless indexer")
            )
        }
    }

    /**
     * Survey follow-through Lane 4 (2026-11-29): Fantom history
     * stays Unavailable even though the Tatum gateway is now a
     * Fantom RPC endpoint in the registry. The gateway is an RPC
     * node for the eth_getLogs supplement (100-block cap, token
     * transfers only) — NOT a history source — so adding it must
     * not change history: no indexer entry, no network call, the
     * same "no keyless indexer" reason.
     */
    @Test
    fun fantomHistoryStaysUnavailableWithTatumRpc() = runBlocking {
        val transport = FakeTransport()
        val repo = LiveHistoryRepository(
            registryWith(
                chainJson(
                    "fantom", 250, 18,
                    listOf(
                        "https://rpc.fantom.network",
                        "https://rpc2.fantom.network",
                        "https://fantom-mainnet.gateway.tatum.io",
                    ),
                ),
            ),
            transport,
            etherscanRetryDelayMs = 0,
        )
        val result = repo.history("fantom", address)
        assertTrue(result is HistoryResult.Unavailable)
        assertTrue((result as HistoryResult.Unavailable).reason.contains("no keyless indexer"))
        assertTrue(transport.calls.isEmpty())
    }

    @Test
    fun evmHistoryAllSourcesDownIsUnavailable() = runBlocking {
        val transport = FakeTransport()
        transport.failGetOnce("https://api.routescan.io/v2/network/mainnet/evm/1/etherscan/api")
        val repo = LiveHistoryRepository(registryWith(
            chainJson("eth", 1, 18, listOf("https://rpc1.example"))
        ), transport, etherscanRetryDelayMs = 0)
        val result = repo.history("eth", address)
        assertTrue(result is HistoryResult.Unavailable)
    }

    @Test
    fun lineaEtherscanQuotaRetryReturnsRealTransactions() = runBlocking {
        val transport = FakeTransport()
        transport.onGetOnce(
            "https://api.etherscan.io/v2/api",
            """{"status":"0","message":"NOTOK","result":"Missing/Invalid API Key"}"""
        )
        transport.onGet(
            "https://api.etherscan.io/v2/api",
            """{"status":"1","message":"OK","result":[
                {"hash":"0xlineatx","from":"$address","to":"0x0000000000000000000000000000000000000001",
                 "value":"1000","timeStamp":"1700000000","txreceipt_status":"1","isError":"0"}
            ]}"""
        )
        val repo = LiveHistoryRepository(ethRegistry(), transport, etherscanRetryDelayMs = 0)
        val result = repo.history("linea", address)
        assertTrue(result is HistoryResult.Available)
        val txs = (result as HistoryResult.Available).transactions
        assertEquals(1, txs.size)
        assertEquals("0xlineatx", txs[0].hash)
        assertEquals(TransactionStatus.Confirmed, txs[0].status)
        // The quota hit was retried exactly once.
        assertEquals(2, transport.calls.count { it.second.startsWith("https://api.etherscan.io/v2/api") })
    }

    // --- EVM lookup ----------------------------------------------------------

    @Test
    fun evmLookupPendingWithoutReceipt() = runBlocking {
        val transport = FakeTransport()
        transport.onRpc(
            "https://rpc1.example", "eth_chainId",
            rpcResult("\"0x1\"")
        )
        transport.onRpc(
            "https://rpc1.example", "eth_getTransactionByHash",
            rpcResult("""{"hash":"0xpending","from":"$address","to":"0x0000000000000000000000000000000000000001"}""")
        )
        transport.onRpc(
            "https://rpc1.example", "eth_getTransactionReceipt",
            rpcResult("null")
        )
        val repo = LiveHistoryRepository(ethRegistry(), transport, etherscanRetryDelayMs = 0)
        val hash = "0x" + "1".repeat(64)
        val result = repo.lookup("eth", hash)
        assertTrue(result is HistoryResult.Available)
        val txs = (result as HistoryResult.Available).transactions
        assertEquals(1, txs.size)
        assertEquals(TransactionStatus.Pending, txs[0].status)
    }

    @Test
    fun evmLookupReceiptStatusDecidesConfirmedOrFailed() = runBlocking {
        val transport = FakeTransport()
        transport.onRpc(
            "https://rpc1.example", "eth_chainId",
            rpcResult("\"0x1\"")
        )
        transport.onRpc(
            "https://rpc1.example", "eth_getTransactionByHash",
            rpcResult("""{"hash":"0xabc"}""")
        )
        transport.onRpc(
            "https://rpc1.example", "eth_getTransactionReceipt",
            rpcResult("""{"status":"0x0","blockNumber":"0x100"}""")
        )
        val repo = LiveHistoryRepository(ethRegistry(), transport, etherscanRetryDelayMs = 0)
        val hash = "0x" + "2".repeat(64)
        val result = repo.lookup("eth", hash)
        assertTrue(result is HistoryResult.Available)
        assertEquals(
            TransactionStatus.Failed,
            (result as HistoryResult.Available).transactions[0].status
        )
    }

    // 1D-F08: a wrong-chain endpoint must not have its receipt
    // trusted. rpc1 serves BSC (0x38) and would answer Confirmed;
    // rpc2 serves eth (0x1) and answers pending. The lookup must
    // skip rpc1 and report rpc2's Pending, never rpc1's Confirmed.
    @Test
    fun evmLookupSkipsWrongChainEndpoint() = runBlocking {
        val transport = FakeTransport()
        transport.onRpc(
            "https://rpc1.example", "eth_chainId",
            rpcResult("\"0x38\"")
        )
        transport.onRpc(
            "https://rpc1.example", "eth_getTransactionByHash",
            rpcResult("""{"hash":"0xabc"}""")
        )
        transport.onRpc(
            "https://rpc1.example", "eth_getTransactionReceipt",
            rpcResult("""{"status":"0x1","blockNumber":"0x100"}""")
        )
        transport.onRpc(
            "https://rpc2.example", "eth_chainId",
            rpcResult("\"0x1\"")
        )
        transport.onRpc(
            "https://rpc2.example", "eth_getTransactionByHash",
            rpcResult("""{"hash":"0xabc"}""")
        )
        transport.onRpc(
            "https://rpc2.example", "eth_getTransactionReceipt",
            rpcResult("null")
        )
        val repo = LiveHistoryRepository(ethRegistry(), transport, etherscanRetryDelayMs = 0)
        val hash = "0x" + "4".repeat(64)
        val result = repo.lookup("eth", hash)
        assertTrue(result is HistoryResult.Available)
        assertEquals(
            TransactionStatus.Pending,
            (result as HistoryResult.Available).transactions[0].status
        )
    }

    // 1D-F08: every endpoint on the wrong chain — nothing to trust,
    // so the lookup reports not found rather than a foreign receipt.
    @Test
    fun evmLookupAllWrongChainEndpointsIsUnavailable() = runBlocking {
        val transport = FakeTransport()
        transport.onRpc(
            "https://rpc1.example", "eth_chainId",
            rpcResult("\"0x38\"")
        )
        transport.onRpc(
            "https://rpc2.example", "eth_chainId",
            rpcResult("\"0x38\"")
        )
        val repo = LiveHistoryRepository(ethRegistry(), transport, etherscanRetryDelayMs = 0)
        val hash = "0x" + "5".repeat(64)
        val result = repo.lookup("eth", hash)
        assertTrue(result is HistoryResult.Unavailable)
    }

    // --- Solana ------------------------------------------------------------

    @Test
    fun solHistoryConfirmationStatusesStayDistinct() = runBlocking {
        val transport = FakeTransport()
        transport.onRpc(
            "https://solana-rpc.example", "getSignaturesForAddress",
            rpcResult("""[
                {"signature":"sigFinal","err":null,"confirmationStatus":"finalized","blockTime":1700000000},
                {"signature":"sigConf","err":null,"confirmationStatus":"confirmed","blockTime":1700000001},
                {"signature":"sigProc","err":null,"confirmationStatus":"processed","blockTime":1700000002},
                {"signature":"sigFail","err":{"InstructionError":[0,{"Custom":1}]},"confirmationStatus":"finalized","blockTime":1700000003}
            ]""")
        )
        val repo = LiveHistoryRepository(ethRegistry(), transport, etherscanRetryDelayMs = 0)
        val result = repo.history("sol", "DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK")
        assertTrue(result is HistoryResult.Available)
        val txs = (result as HistoryResult.Available).transactions
        assertEquals(4, txs.size)
        assertEquals(TransactionStatus.Confirmed, txs[0].status)
        assertEquals(TransactionStatus.Included, txs[1].status)
        assertEquals(TransactionStatus.Pending, txs[2].status)
        assertEquals(TransactionStatus.Failed, txs[3].status)
    }

    // --- BTC (Esplora) -------------------------------------------------------

    @Test
    fun btcHistoryConfirmedVsPending() = runBlocking {
        val transport = FakeTransport()
        transport.onGet(
            "https://mempool.space/api/address/",
            """[
                {"txid":"aaa","status":{"confirmed":true,"block_height":800000}},
                {"txid":"bbb","status":{"confirmed":false}}
            ]"""
        )
        val repo = LiveHistoryRepository(ethRegistry(), transport, etherscanRetryDelayMs = 0)
        val result = repo.history("btc", "bc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq")
        assertTrue(result is HistoryResult.Available)
        val txs = (result as HistoryResult.Available).transactions
        assertEquals(2, txs.size)
        assertEquals(TransactionStatus.Confirmed, txs[0].status)
        assertEquals(TransactionStatus.Pending, txs[1].status)
        assertEquals("https://mempool.space/tx/aaa", txs[0].explorerUrl)
    }

    @Test
    fun btcLookupNotFoundIsUnavailable() = runBlocking {
        val transport = FakeTransport()
        transport.failGetOnce("https://mempool.space/api/tx/")
        transport.failGetOnce("https://blockstream.info/api/tx/")
        val repo = LiveHistoryRepository(ethRegistry(), transport, etherscanRetryDelayMs = 0)
        val result = repo.lookup("btc", "00".repeat(32))
        assertTrue(result is HistoryResult.Unavailable)
    }

    @Test
    fun solLookupRequestsVersion1AndFindsVersionedTransaction() = runBlocking {
        // 1D-F02: maxSupportedTransactionVersion 0 made the RPC fail
        // (-32015) on every versioned transaction, so the lookup
        // misreported existing transactions as not found. The request
        // must ask for 1 (legacy, v0, v1), and a v1 answer must parse.
        val registry = registryWith(
            chainJson("sol", null, 9, listOf("https://solana-rpc.example"))
        )
        val transport = FakeTransport()
        transport.onRpc(
            "https://solana-rpc.example", "getTransaction",
            rpcResult("""{"meta":{"err":null},"transaction":{"message":{},"version":1}}""")
        )
        val repo = LiveHistoryRepository(registry, transport, etherscanRetryDelayMs = 0)
        val hash = "a".repeat(88)
        val result = repo.lookup("sol", hash)
        assertTrue(result is HistoryResult.Available)
        val txs = (result as HistoryResult.Available).transactions
        assertEquals(1, txs.size)
        assertEquals(TransactionStatus.Confirmed, txs[0].status)
        val requestBody = transport.calls.first { it.first == "POST" }.third!!
        assertTrue(requestBody.contains("\"maxSupportedTransactionVersion\":1"))
    }

    @Test
    fun btcLookup404OnFirstEndpointSweepsToSecond() = runBlocking {
        // A 404 on one Esplora mirror is that mirror's answer, not
        // proof the transaction does not exist: the lookup sweeps
        // the next endpoint instead of returning Unavailable.
        val transport = FakeTransport()
        transport.onGetStatus("https://mempool.space/api/tx/", 404, "not found")
        transport.onGet(
            "https://blockstream.info/api/tx/",
            """{"txid":"${"00".repeat(32)}","status":{"confirmed":true}}""",
        )
        val repo = LiveHistoryRepository(ethRegistry(), transport, etherscanRetryDelayMs = 0)
        val result = repo.lookup("btc", "00".repeat(32))
        assertTrue(result is HistoryResult.Available)
        val txs = (result as HistoryResult.Available).transactions
        assertEquals(1, txs.size)
        assertEquals(TransactionStatus.Confirmed, txs[0].status)
        assertEquals("https://mempool.space/tx/${"00".repeat(32)}", txs[0].explorerUrl)
    }

    @Test
    fun btcLookup404OnEveryEndpointIsUnavailable() = runBlocking {
        val transport = FakeTransport()
        transport.onGetStatus("https://mempool.space/api/tx/", 404, "not found")
        transport.onGetStatus("https://blockstream.info/api/tx/", 404, "not found")
        val repo = LiveHistoryRepository(ethRegistry(), transport, etherscanRetryDelayMs = 0)
        val result = repo.lookup("btc", "00".repeat(32))
        assertTrue(result is HistoryResult.Unavailable)
        assertTrue((result as HistoryResult.Unavailable).reason.contains("not found"))    }

    @Test
    fun solLookupSweepsPastNullResult() = runBlocking {
        val registry = registryWith(
            chainJson("sol", null, 9, listOf("https://solana-rpc.example", "https://solana2.example"))
        )
        val transport = FakeTransport()
        transport.onRpc("https://solana-rpc.example", "getTransaction", rpcResult("null"))
        transport.onRpc(
            "https://solana2.example", "getTransaction",
            rpcResult("""{"meta":{"err":null},"transaction":{"message":{}}}""")
        )
        val repo = LiveHistoryRepository(registry, transport, etherscanRetryDelayMs = 0)
        val hash = "a".repeat(88)
        val result = repo.lookup("sol", hash)
        assertTrue(result is HistoryResult.Available)
        val txs = (result as HistoryResult.Available).transactions
        assertEquals(1, txs.size)
        assertEquals(TransactionStatus.Confirmed, txs[0].status)
    }

    @Test
    fun esploraLookupInvalidJsonSweepsToSecondEndpoint() = runBlocking {
        val transport = FakeTransport()
        transport.onGet("https://mempool.space/api/tx/", "this is not json")
        transport.onGet(
            "https://blockstream.info/api/tx/",
            """{"txid":"abc","status":{"confirmed":true,"block_height":800000}}"""
        )
        val repo = LiveHistoryRepository(ethRegistry(), transport, etherscanRetryDelayMs = 0)
        val result = repo.lookup("btc", "00".repeat(32))
        assertTrue(result is HistoryResult.Available)
        val txs = (result as HistoryResult.Available).transactions
        assertEquals(1, txs.size)
        assertEquals(TransactionStatus.Confirmed, txs[0].status)
        assertEquals("https://mempool.space/tx/" + "00".repeat(32), txs[0].explorerUrl)
    }

    // 1D-F09: a 404 is one endpoint's miss, not a verdict — the
    // first Esplora 404s a transaction the second holds, and the
    // lookup must sweep on and report it, not "not found".
    @Test
    fun esploraLookup404SweepsToSecondEndpoint() = runBlocking {
        val transport = FakeTransport()
        transport.onGetStatus("https://mempool.space/api/tx/", 404, "not found")
        transport.onGet(
            "https://blockstream.info/api/tx/",
            """{"txid":"abc","status":{"confirmed":true,"block_height":800000}}"""
        )
        val repo = LiveHistoryRepository(ethRegistry(), transport, etherscanRetryDelayMs = 0)
        val result = repo.lookup("btc", "00".repeat(32))
        assertTrue(result is HistoryResult.Available)
        val txs = (result as HistoryResult.Available).transactions
        assertEquals(1, txs.size)
        assertEquals(TransactionStatus.Confirmed, txs[0].status)
        assertEquals("https://mempool.space/tx/" + "00".repeat(32), txs[0].explorerUrl)
    }

    // 1D-F09: every endpoint 404s — only then is "not found" the answer.
    @Test
    fun esploraLookupAll404IsUnavailable() = runBlocking {
        val transport = FakeTransport()
        transport.onGetStatus("https://mempool.space/api/tx/", 404, "not found")
        transport.onGetStatus("https://blockstream.info/api/tx/", 404, "not found")
        val repo = LiveHistoryRepository(ethRegistry(), transport, etherscanRetryDelayMs = 0)
        val result = repo.lookup("btc", "00".repeat(32))
        assertTrue(result is HistoryResult.Unavailable)
    }

    // --- DOGE (SoChain) ------------------------------------------------------

    @Test
    fun dogeHistoryMergesInAndOutNewestFirst() = runBlocking {
        val registry = registryWith(
            chainJson("doge", null, 8, listOf("https://sochain.com/api/v3"))
        )
        val dogeAddress = "D8r8y7n8testaddress1234567890abcd"
        val transport = FakeTransport()
        transport.onGet(
            "https://sochain.com/api/v3/transactions/DOGE/$dogeAddress?direction=in",
            """{"status":"success","data":{"transactions":[
                {"hash":"${"a".repeat(64)}","time":100,"confirmations":6},
                {"hash":"${"b".repeat(64)}","time":300,"confirmations":6}
            ]}}"""
        )
        transport.onGet(
            "https://sochain.com/api/v3/transactions/DOGE/$dogeAddress?direction=out",
            """{"status":"success","data":{"transactions":[
                {"hash":"${"c".repeat(64)}","time":200,"confirmations":6},
                {"hash":"${"d".repeat(64)}","time":400,"confirmations":6}
            ]}}"""
        )
        val repo = LiveHistoryRepository(registry, transport, etherscanRetryDelayMs = 0)
        val result = repo.history("doge", dogeAddress)
        assertTrue(result is HistoryResult.Available)
        val hashes = (result as HistoryResult.Available).transactions.map { it.hash }
        assertEquals(
            listOf("d".repeat(64), "b".repeat(64), "c".repeat(64), "a".repeat(64)),
            hashes
        )
    }

    // --- TON -----------------------------------------------------------------

    @Test
    fun tonHistorySweepsToSecondEndpoint() = runBlocking {
        val registry = registryWith(
            chainJson("ton", null, 9, listOf("https://toncenter1.example", "https://toncenter2.example"))
        )
        val tonAddress = "EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs" // Real CRC-valid address (USDT jetton master); the old "EQ"+"A"*46 fixture had no valid CRC
        val transport = FakeTransport()
        transport.failRpcOnce("https://toncenter1.example", "getTransactions")
        transport.onRpc(
            "https://toncenter2.example", "getTransactions",
            rpcResult("""[{"transaction_id":{"lt":"1","hash":"AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="},"utime":1700000000}]""")
        )
        val repo = LiveHistoryRepository(registry, transport, etherscanRetryDelayMs = 0)
        val result = repo.history("ton", tonAddress)
        assertTrue(result is HistoryResult.Available)
        val txs = (result as HistoryResult.Available).transactions
        assertEquals(1, txs.size)
        assertEquals("00".repeat(32), txs[0].hash)
    }

    @Test
    fun tonHistoryFallsBackToTonApi() = runBlocking {
        val registry = registryWith(
            chainJson("ton", null, 9, listOf("https://toncenter.com/api/v2/jsonRPC"))
        )
        val tonAddress = "EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs" // Real CRC-valid address (USDT jetton master); the old "EQ"+"A"*46 fixture had no valid CRC
        val transport = FakeTransport()
        transport.failRpcOnce("https://toncenter.com", "getTransactions")
        transport.onGet(
            "https://tonapi.io/v2/blockchain/accounts/",
            """{"transactions":[
                {"transaction_id":{"lt":"1","hash":"AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="},"utime":1700000000}
            ]}"""
        )
        val repo = LiveHistoryRepository(registry, transport, etherscanRetryDelayMs = 0)
        val result = repo.history("ton", tonAddress)
        assertTrue(result is HistoryResult.Available)
        val txs = (result as HistoryResult.Available).transactions
        assertEquals(1, txs.size)
        assertEquals("00".repeat(32), txs[0].hash)
        assertEquals("https://tonviewer.com/transaction/" + "00".repeat(32), txs[0].explorerUrl)
    }

    @Test
    fun tonHistoryTonApiAcceptsHexHash() = runBlocking {
        val registry = registryWith(
            chainJson("ton", null, 9, listOf("https://toncenter.com/api/v2/jsonRPC"))
        )
        val tonAddress = "EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs" // Real CRC-valid address (USDT jetton master); the old "EQ"+"A"*46 fixture had no valid CRC
        val transport = FakeTransport()
        transport.failRpcOnce("https://toncenter.com", "getTransactions")
        transport.onGet(
            "https://tonapi.io/v2/blockchain/accounts/",
            """{"transactions":[{"hash":"${"AB".repeat(32)}","utime":1700000000}]}"""
        )
        val repo = LiveHistoryRepository(registry, transport, etherscanRetryDelayMs = 0)
        val result = repo.history("ton", tonAddress)
        assertTrue(result is HistoryResult.Available)
        val txs = (result as HistoryResult.Available).transactions
        assertEquals(1, txs.size)
        assertEquals("ab".repeat(32), txs[0].hash)
    }

    // --- TON lookup by hash (TonAPI) -----------------------------------------

    // Real hash from TonCenter getTransactions for the TON fixture
    // address (probed live 2026-12-01): the same hash answers 200 on
    // TonAPI GET /v2/blockchain/transactions/{hex} with success true.
    private val tonTxHashHex =
        "088cbcac96e2b64f8d90dca1d80235d3e8eab32d249bea774a4b1c96c6b46177"
    private val tonTxHashBase64 = "CIy8rJbitk+NkNyh2AI10+jqsy0km+p3Sksclsa0YXc="

    private fun tonRegistry(): ChainRegistry = registryWith(
        chainJson("ton", null, 9, listOf("https://toncenter.com/api/v2/jsonRPC"))
    )

    @Test
    fun tonLookupByHashFindsConfirmedTransaction() = runBlocking {
        val transport = FakeTransport()
        transport.onGet(
            "https://tonapi.io/v2/blockchain/transactions/$tonTxHashHex",
            """{"hash":"$tonTxHashHex","lt":42954571000001,"success":true,"utime":1701461634}"""
        )
        val repo = LiveHistoryRepository(tonRegistry(), transport, etherscanRetryDelayMs = 0)
        val result = repo.lookup("ton", tonTxHashHex)
        assertTrue(result is HistoryResult.Available)
        val tx = (result as HistoryResult.Available).transactions.single()
        assertEquals(tonTxHashHex, tx.hash)
        assertEquals(TransactionStatus.Confirmed, tx.status)
        assertEquals("https://tonviewer.com/transaction/$tonTxHashHex", tx.explorerUrl)
    }

    @Test
    fun tonLookupBase64HashIsNormalisedToHex() = runBlocking {
        // The hash as TonCenter returns it (base64) must hit the same
        // TonAPI URL as the hex form.
        val transport = FakeTransport()
        transport.onGet(
            "https://tonapi.io/v2/blockchain/transactions/$tonTxHashHex",
            """{"hash":"$tonTxHashHex","lt":42954571000001,"success":true,"utime":1701461634}"""
        )
        val repo = LiveHistoryRepository(tonRegistry(), transport, etherscanRetryDelayMs = 0)
        val result = repo.lookup("ton", tonTxHashBase64)
        assertTrue(result is HistoryResult.Available)
        val tx = (result as HistoryResult.Available).transactions.single()
        assertEquals(tonTxHashHex, tx.hash)
        assertEquals(TransactionStatus.Confirmed, tx.status)
    }

    @Test
    fun tonLookupFailedTransactionIsFailed() = runBlocking {
        val transport = FakeTransport()
        transport.onGet(
            "https://tonapi.io/v2/blockchain/transactions/$tonTxHashHex",
            """{"hash":"$tonTxHashHex","lt":42954571000001,"success":false,"utime":1701461634}"""
        )
        val repo = LiveHistoryRepository(tonRegistry(), transport, etherscanRetryDelayMs = 0)
        val result = repo.lookup("ton", tonTxHashHex)
        assertTrue(result is HistoryResult.Available)
        val tx = (result as HistoryResult.Available).transactions.single()
        assertEquals(TransactionStatus.Failed, tx.status)
    }

    @Test
    fun tonLookupNotFoundIsUnavailable() = runBlocking {
        val transport = FakeTransport()
        transport.onGetStatus(
            "https://tonapi.io/v2/blockchain/transactions/",
            404,
            """{"error":"transaction not found"}"""
        )
        val repo = LiveHistoryRepository(tonRegistry(), transport, etherscanRetryDelayMs = 0)
        val result = repo.lookup("ton", tonTxHashHex)
        assertTrue(result is HistoryResult.Unavailable)
    }

    @Test
    fun tonLookupInvalidHashIsUnavailable() = runBlocking {
        val repo = LiveHistoryRepository(tonRegistry(), FakeTransport(), etherscanRetryDelayMs = 0)
        val result = repo.lookup("ton", "not-a-hash")
        assertTrue(result is HistoryResult.Unavailable)
    }

    // --- TRON ---------------------------------------------------------------

    @Test
    fun tronHistoryTrongridMapsContractRet() = runBlocking {
        val registry = registryWith(
            chainJson("trx", null, 6, listOf("https://api.trongrid.io", "https://tron-rpc.publicnode.com"))
        )
        val transport = FakeTransport()
        transport.onGet(
            "https://api.trongrid.io/v1/accounts/",
            """{"data":[
                {"txID":"txok","ret":[{"contractRet":"SUCCESS"}]},
                {"txID":"txbad","ret":[{"contractRet":"REVERT"}]}
            ],"success":true}"""
        )
        val repo = LiveHistoryRepository(registry, transport, etherscanRetryDelayMs = 0)
        val result = repo.history("trx", "TU3kjFuhtEo42tsCBtfYUAZxoqQ4yuSLQ5")
        assertTrue(result is HistoryResult.Available)
        val txs = (result as HistoryResult.Available).transactions
        assertEquals(2, txs.size)
        assertEquals(TransactionStatus.Confirmed, txs[0].status)
        assertEquals(TransactionStatus.Failed, txs[1].status)
    }

    // --- Blockscout v2 (F4) -------------------------------------------------

    @Test
    fun blockscoutV2HistoryReturnsTransactions() = runBlocking {
        val registry = registryWith(
            chainJson("manta", 169, 18, listOf("https://pacific-rpc.manta.network/http"))
        )
        val transport = FakeTransport()
        transport.onGet(
            "https://pacific-explorer.manta.network/api/v2/addresses/",
            """{"items":[
                {"hash":"${"a".repeat(64)}","status":"ok","value":"1000","from":{"hash":"$address"},"to":{"hash":"0x0000000000000000000000000000000000000001"},"timestamp":"2026-01-01T00:00:00.000000Z"},
                {"hash":"${"b".repeat(64)}","status":"error","value":"2000","from":{"hash":"$address"},"to":{"hash":"0x0000000000000000000000000000000000000001"},"timestamp":"2026-01-02T00:00:00.000000Z"}
            ]}"""
        )
        val repo = LiveHistoryRepository(registry, transport, etherscanRetryDelayMs = 0)
        val result = repo.history("manta", address)
        assertTrue(result is HistoryResult.Available)
        val txs = (result as HistoryResult.Available).transactions
        assertEquals(2, txs.size)
        assertEquals(TransactionStatus.Confirmed, txs[0].status)
        assertEquals(TransactionStatus.Failed, txs[1].status)
        assertEquals("https://pacific-explorer.manta.network/tx/" + "a".repeat(64), txs[0].explorerUrl)
        assertTrue(
            transport.calls.any {
                it.second.startsWith(
                    "https://pacific-explorer.manta.network/api/v2/addresses/$address/transactions?items_count=20"
                )
            }
        )
    }

    @Test
    fun blockscoutV2EmptyItemsIsAvailable() = runBlocking {
        val registry = registryWith(
            chainJson("ronin", 2020, 18, listOf("https://api.roninchain.com/rpc"))
        )
        val transport = FakeTransport()
        transport.onGet(
            "https://explorer.roninchain.com/api/v2/addresses/",
            """{"items":[]}"""
        )
        val repo = LiveHistoryRepository(registry, transport, etherscanRetryDelayMs = 0)
        val result = repo.history("ronin", address)
        assertTrue(result is HistoryResult.Available)
        assertEquals(0, (result as HistoryResult.Available).transactions.size)
    }

    @Test
    fun blockscoutV2PulsechainUsesApiHost() = runBlocking {
        val registry = registryWith(
            chainJson("pulsechain", 369, 18, listOf("https://rpc.pulsechain.com"))
        )
        val transport = FakeTransport()
        transport.onGet(
            "https://api.scan.pulsechain.com/api/v2/addresses/",
            """{"items":[{"hash":"${"c".repeat(64)}","status":"ok"}]}"""
        )
        val repo = LiveHistoryRepository(registry, transport, etherscanRetryDelayMs = 0)
        val result = repo.history("pulsechain", address)
        assertTrue(result is HistoryResult.Available)
        val txs = (result as HistoryResult.Available).transactions
        assertEquals(1, txs.size)
        assertEquals("https://scan.pulsechain.com/tx/" + "c".repeat(64), txs[0].explorerUrl)
    }

    // --- TRON lookup fallback (F5) ------------------------------------------

    // Real hash from the live TronScan probe (2026-12-01): a USDT
    // transfer whose transaction-info answers contractRet SUCCESS.
    private val tronTxHash = "f255647911d4e524b95834a871bcb36fa790a720f84cf529301c10870d321bd9"

    private fun trxRegistry(): ChainRegistry = registryWith(
        chainJson("trx", null, 6, listOf("https://api.trongrid.io", "https://tron-rpc.publicnode.com"))
    )

    @Test
    fun tronLookupFallsBackToTronScan() = runBlocking {
        val transport = FakeTransport()
        transport.failGetOnce("https://api.trongrid.io/v1/transactions/")
        transport.onGet(
            "https://apilist.tronscanapi.com/api/transaction-info",
            """{"contractRet":"SUCCESS","hash":"$tronTxHash"}"""
        )
        val repo = LiveHistoryRepository(trxRegistry(), transport, etherscanRetryDelayMs = 0)
        val result = repo.lookup("trx", tronTxHash)
        assertTrue(result is HistoryResult.Available)
        val tx = (result as HistoryResult.Available).transactions.single()
        assertEquals(tronTxHash, tx.hash)
        assertEquals(TransactionStatus.Confirmed, tx.status)
        assertEquals("https://tronscan.org/#/transaction/$tronTxHash", tx.explorerUrl)
    }

    @Test
    fun tronLookupTronScanFailedTransactionIsFailed() = runBlocking {
        val transport = FakeTransport()
        transport.failGetOnce("https://api.trongrid.io/v1/transactions/")
        transport.onGet(
            "https://apilist.tronscanapi.com/api/transaction-info",
            """{"contractRet":"REVERT","hash":"$tronTxHash"}"""
        )
        val repo = LiveHistoryRepository(trxRegistry(), transport, etherscanRetryDelayMs = 0)
        val result = repo.lookup("trx", tronTxHash)
        assertTrue(result is HistoryResult.Available)
        val tx = (result as HistoryResult.Available).transactions.single()
        assertEquals(TransactionStatus.Failed, tx.status)
    }

    @Test
    fun tronLookupTrongridSuccessDoesNotCallTronScan() = runBlocking {
        val transport = FakeTransport()
        transport.onGet(
            "https://api.trongrid.io/v1/transactions/",
            """{"data":[{"txID":"$tronTxHash","ret":[{"contractRet":"SUCCESS"}]}]}"""
        )
        val repo = LiveHistoryRepository(trxRegistry(), transport, etherscanRetryDelayMs = 0)
        val result = repo.lookup("trx", tronTxHash)
        assertTrue(result is HistoryResult.Available)
        assertEquals(
            TransactionStatus.Confirmed,
            (result as HistoryResult.Available).transactions.single().status
        )
        assertTrue(transport.calls.none { it.second.contains("tronscanapi.com") })
    }

    // --- Fail-open statuses (F14) -------------------------------------------

    @Test
    fun evmLookupReceiptWithoutStatusIsIncluded() = runBlocking {
        val transport = FakeTransport()
        transport.onRpc(
            "https://rpc1.example", "eth_chainId",
            rpcResult("\"0x1\"")
        )
        transport.onRpc(
            "https://rpc1.example", "eth_getTransactionByHash",
            rpcResult("""{"hash":"0xabc"}""")
        )
        transport.onRpc(
            "https://rpc1.example", "eth_getTransactionReceipt",
            rpcResult("""{"blockNumber":"0x100"}""")
        )
        val repo = LiveHistoryRepository(ethRegistry(), transport, etherscanRetryDelayMs = 0)
        val hash = "0x" + "3".repeat(64)
        val result = repo.lookup("eth", hash)
        assertTrue(result is HistoryResult.Available)
        assertEquals(
            TransactionStatus.Included,
            (result as HistoryResult.Available).transactions[0].status
        )
    }

    @Test
    fun solHistoryUnknownConfirmationStatusIsIncluded() = runBlocking {
        val transport = FakeTransport()
        transport.onRpc(
            "https://solana-rpc.example", "getSignaturesForAddress",
            rpcResult("""[
                {"signature":"sigUnknown","err":null,"confirmationStatus":"weird","blockTime":1700000000}
            ]""")
        )
        val repo = LiveHistoryRepository(ethRegistry(), transport, etherscanRetryDelayMs = 0)
        val result = repo.history("sol", "DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK")
        assertTrue(result is HistoryResult.Available)
        val txs = (result as HistoryResult.Available).transactions
        assertEquals(1, txs.size)
        assertEquals(TransactionStatus.Included, txs[0].status)
    }

    // --- Registry-driven DOGE / TRON bases (F16) ----------------------------

    @Test
    fun dogeHistoryUsesRegistryEndpoints() = runBlocking {
        val registry = registryWith(
            chainJson("doge", null, 8, listOf("https://api.sochain.com/api/v3", "https://api.blockcypher.com/v1/doge/main"))
        )
        val dogeAddress = "D8r8y7n8testaddress1234567890abcd"
        val transport = FakeTransport()
        transport.onGet(
            "https://api.sochain.com/api/v3/transactions/DOGE/$dogeAddress?direction=in",
            """{"status":"success","data":{"transactions":[{"hash":"${"a".repeat(64)}","time":100,"confirmations":6}]}}"""
        )
        transport.onGet(
            "https://api.sochain.com/api/v3/transactions/DOGE/$dogeAddress?direction=out",
            """{"status":"success","data":{"transactions":[]}}"""
        )
        val repo = LiveHistoryRepository(registry, transport, etherscanRetryDelayMs = 0)
        val result = repo.history("doge", dogeAddress)
        assertTrue(result is HistoryResult.Available)
        assertEquals(1, (result as HistoryResult.Available).transactions.size)
        assertTrue(
            transport.calls.any {
                it.second.startsWith("https://api.sochain.com/api/v3/transactions/DOGE/")
            }
        )
    }

    @Test
    fun dogeHistoryFallsBackToRegistryBlockcypher() = runBlocking {
        val registry = registryWith(
            chainJson("doge", null, 8, listOf("https://sochain.com/api/v3", "https://api.blockcypher.com/v1/doge/main"))
        )
        val dogeAddress = "D8r8y7n8testaddress1234567890abcd"
        val transport = FakeTransport()
        transport.failGetOnce("https://sochain.com/api/v3/transactions/DOGE/")
        transport.onGet(
            "https://api.blockcypher.com/v1/doge/main/addrs/$dogeAddress/full?limit=20",
            """{"txs":[{"hash":"${"e".repeat(64)}","confirmations":6}]}"""
        )
        val repo = LiveHistoryRepository(registry, transport, etherscanRetryDelayMs = 0)
        val result = repo.history("doge", dogeAddress)
        assertTrue(result is HistoryResult.Available)
        val txs = (result as HistoryResult.Available).transactions
        assertEquals(1, txs.size)
        assertEquals("e".repeat(64), txs[0].hash)
        assertEquals(TransactionStatus.Confirmed, txs[0].status)
        assertEquals("https://live.blockcypher.com/doge/tx/" + "e".repeat(64), txs[0].explorerUrl)
    }

    @Test
    fun tronHistoryUsesRegistryTrongridBase() = runBlocking {
        val registry = registryWith(
            chainJson("trx", null, 6, listOf("https://trongrid.io", "https://tron-rpc.publicnode.com"))
        )
        val transport = FakeTransport()
        transport.onGet(
            "https://trongrid.io/v1/accounts/",
            """{"data":[
                {"txID":"txok","ret":[{"contractRet":"SUCCESS"}]}
            ],"success":true}"""
        )
        val repo = LiveHistoryRepository(registry, transport, etherscanRetryDelayMs = 0)
        val result = repo.history("trx", "TU3kjFuhtEo42tsCBtfYUAZxoqQ4yuSLQ5")
        assertTrue(result is HistoryResult.Available)
        assertEquals(1, (result as HistoryResult.Available).transactions.size)
        assertTrue(
            transport.calls.any { it.second.startsWith("https://trongrid.io/v1/accounts/") }
        )
    }
}
