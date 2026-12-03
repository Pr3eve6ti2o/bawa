package com.bawa.wallet.data

import com.bawa.wallet.data.network.HttpResult
import com.bawa.wallet.data.network.HttpTransport
import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Live balances against a fake transport (Step 5, Lane B). No network
 * is touched: every provider answer is scripted here, including the
 * failover orders the web verified live (registry RPC sweep,
 * Trongrid -> PublicNode, TonCenter -> TonAPI).
 */
class LiveBalanceRepositoryTest {

    // --- Fake transport ---------------------------------------------------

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

        fun onPost(urlPrefix: String, response: String) {
            rules += Rule(
                { method, url, _ -> method == "POST" && url.startsWith(urlPrefix) },
                { _, _, _ -> response },
                once = false
            )
        }

        fun failPostOnce(urlPrefix: String) {
            rules += Rule(
                { method, url, _ -> method == "POST" && url.startsWith(urlPrefix) },
                { _, _, _ -> throw IOException("fake POST failure for $urlPrefix") },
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

    // --- Fixtures ----------------------------------------------------------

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

    private fun tokensWith(vararg tokens: String): TokenRepository {
        val json = """
            {"version":1,"sourceCommit":"test","sourceDirty":false,
            "tokenCount":${tokens.size},"tokens":[${tokens.joinToString(",")}]}
        """.trimIndent()
        return TokenRepository.load(json)
    }

    private fun ethRegistry(): ChainRegistry = registryWith(
        chainJson("eth", 1, 18, listOf("https://rpc1.example", "https://rpc2.example")),
        chainJson("bsc", 56, 18, listOf("https://bsc-rpc.example")),
        chainJson("kaspa", null, 8, listOf("https://kaspa.example"))
    )

    private fun emptyTokens(): TokenRepository = tokensWith()

    private val usdc = """
        {"chain":"eth","contract":"0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
        "tokenKey":"eth:0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48",
        "name":"USD Coin","symbol":"USDC","decimals":6,"coingeckoId":"usd-coin",
        "coingeckoPlatform":"ethereum","verifiedSource":"test","priceSource":"test",
        "priceFallback":"test"}
    """.trimIndent()

    private val trxUsdt = """
        {"chain":"trx","contract":"TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t",
        "tokenKey":"trx:tr7nhqjekqxgtci8q8zy4pl8otszgjlj6t",
        "name":"Tether USD","symbol":"USDT","decimals":6,"coingeckoId":"tether",
        "coingeckoPlatform":"tron","verifiedSource":"test","priceSource":"test",
        "priceFallback":"test"}
    """.trimIndent()

    // Fixtures mirror the real registry export (tokenKeys are
    // lowercased there): sol USDC EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v,
    // ton USD₮ EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs.
    private val solUsdc = """
        {"chain":"sol","contract":"EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
        "tokenKey":"sol:epjfwdd5aufqssqem2qn1xzybapc8g4weggkzwytdt1v",
        "name":"USD Coin","symbol":"USDC","decimals":6,"coingeckoId":"usd-coin",
        "coingeckoPlatform":"solana","verifiedSource":"test","priceSource":"test",
        "priceFallback":"test"}
    """.trimIndent()

    private val tonUsdt = """
        {"chain":"ton","contract":"EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs",
        "tokenKey":"ton:eqcxe6mutqjkfngfarotkot1lzbdiix1kcixrv7nw2id_sds",
        "name":"Tether USD","symbol":"USD₮","decimals":6,"coingeckoId":"tether",
        "coingeckoPlatform":"the-open-network","verifiedSource":"test","priceSource":"test",
        "priceFallback":"test"}
    """.trimIndent()

    private fun solToken(): TokenRecord = TokenRepository.load(
        """{"version":1,"sourceCommit":"test","sourceDirty":false,"tokenCount":1,"tokens":[$solUsdc]}"""
    ).tokenByKey("sol:epjfwdd5aufqssqem2qn1xzybapc8g4weggkzwytdt1v")!!

    private fun tonToken(): TokenRecord = TokenRepository.load(
        """{"version":1,"sourceCommit":"test","sourceDirty":false,"tokenCount":1,"tokens":[$tonUsdt]}"""
    ).tokenByKey("ton:eqcxe6mutqjkfngfarotkot1lzbdiix1kcixrv7nw2id_sds")!!

    private val address = "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"

    private fun rpcResult(resultJson: String): String =
        """{"jsonrpc":"2.0","id":1,"result":$resultJson}"""

    // --- EVM ---------------------------------------------------------------

    @Test
    fun evmBalanceSuccess() = runBlocking {
        val transport = FakeTransport()
        transport.onRpc("https://rpc1.example", "eth_getBalance", rpcResult("\"0xde0b6b3a7640000\""))
        transport.onRpc("https://rpc1.example", "eth_chainId", rpcResult("\"0x1\""))
        val repo = LiveBalanceRepository(ethRegistry(), emptyTokens(), transport)
        val result = repo.balance("eth", address)
        assertTrue(result is BalanceResult.Available)
        assertEquals("1000000000000000000", (result as BalanceResult.Available).rawAmount)
        assertEquals(18, result.decimals)
    }

    @Test
    fun evmBalanceWrongChainIdSweepsOn() = runBlocking {
        val transport = FakeTransport()
        transport.onRpc("https://rpc1.example", "eth_getBalance", rpcResult("\"0xde0b6b3a7640000\""))
        // The primary answers balances — but for BSC (chain 56), not ETH.
        transport.onRpc("https://rpc1.example", "eth_chainId", rpcResult("\"0x38\""))
        transport.onRpc("https://rpc2.example", "eth_getBalance", rpcResult("\"0x1\""))
        transport.onRpc("https://rpc2.example", "eth_chainId", rpcResult("\"0x1\""))
        val repo = LiveBalanceRepository(ethRegistry(), emptyTokens(), transport)
        val result = repo.balance("eth", address)
        assertTrue(result is BalanceResult.Available)
        assertEquals("1", (result as BalanceResult.Available).rawAmount)
    }

    @Test
    fun evmBalanceWrongChainIdOnAllEndpointsIsUnavailable() = runBlocking {
        val transport = FakeTransport()
        transport.onRpc("https://rpc1.example", "eth_getBalance", rpcResult("\"0x1\""))
        transport.onRpc("https://rpc1.example", "eth_chainId", rpcResult("\"0x38\""))
        transport.onRpc("https://rpc2.example", "eth_getBalance", rpcResult("\"0x1\""))
        transport.onRpc("https://rpc2.example", "eth_chainId", rpcResult("\"0x38\""))
        val repo = LiveBalanceRepository(ethRegistry(), emptyTokens(), transport)
        val result = repo.balance("eth", address)
        assertTrue(result is BalanceResult.Unavailable)
    }

    @Test
    fun evmBalanceSweepsToSecondEndpoint() = runBlocking {
        val transport = FakeTransport()
        transport.failRpcOnce("https://rpc1.example", "eth_getBalance")
        transport.onRpc("https://rpc2.example", "eth_getBalance", rpcResult("\"0x1\""))
        transport.onRpc("https://rpc2.example", "eth_chainId", rpcResult("\"0x1\""))
        val repo = LiveBalanceRepository(ethRegistry(), emptyTokens(), transport)
        val result = repo.balance("eth", address)
        assertTrue(result is BalanceResult.Available)
        assertEquals("1", (result as BalanceResult.Available).rawAmount)
        // The dead primary was tried exactly once, then the backup won.
        val rpc1Calls = transport.calls.count { it.second.startsWith("https://rpc1.example") }
        assertEquals(1, rpc1Calls)
    }

    @Test
    fun evmBalanceAllEndpointsDownIsUnavailable() = runBlocking {
        val transport = FakeTransport()
        transport.failRpcOnce("https://rpc1.example", "eth_getBalance")
        transport.failRpcOnce("https://rpc2.example", "eth_getBalance")
        val repo = LiveBalanceRepository(ethRegistry(), emptyTokens(), transport)
        val result = repo.balance("eth", address)
        assertTrue(result is BalanceResult.Unavailable)
        assertTrue((result as BalanceResult.Unavailable).reason.contains("All RPC endpoints failed"))
    }

    @Test
    fun evmBalanceInvalidAddressIsUnavailable() = runBlocking {
        val repo = LiveBalanceRepository(ethRegistry(), emptyTokens(), FakeTransport())
        val result = repo.balance("eth", "not-an-address")
        assertTrue(result is BalanceResult.Unavailable)
    }

    @Test
    fun unknownChainIsUnavailable() = runBlocking {
        val repo = LiveBalanceRepository(ethRegistry(), emptyTokens(), FakeTransport())
        val result = repo.balance("nope", address)
        assertTrue(result is BalanceResult.Unavailable)
    }

    @Test
    fun chainWithoutKeylessSourceIsUnavailable() = runBlocking {
        val repo = LiveBalanceRepository(ethRegistry(), emptyTokens(), FakeTransport())
        val result = repo.balance("kaspa", "kaspa:qpztestaddress")
        assertTrue(result is BalanceResult.Unavailable)
        assertTrue((result as BalanceResult.Unavailable).reason.contains("No keyless balance source"))
    }

    // --- ERC-20 ------------------------------------------------------------

    @Test
    fun erc20BalanceOfDecoding() = runBlocking {
        val transport = FakeTransport()
        // balanceOf returns 1,000,000 base units (1 USDC at 6 decimals).
        val encoded = "0x" + "0".repeat(58) + "0f4240"
        transport.onRpc("https://rpc1.example", "eth_call", rpcResult("\"$encoded\""))
        transport.onRpc("https://rpc1.example", "eth_chainId", rpcResult("\"0x1\""))
        val repo = LiveBalanceRepository(ethRegistry(), tokensWith(usdc), transport)
        val token = repo.let {
            TokenRepository.load(
                """{"version":1,"sourceCommit":"test","sourceDirty":false,"tokenCount":1,"tokens":[$usdc]}"""
            ).tokenByKey("eth:0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48")!!
        }
        val result = repo.tokenBalance(token, address)
        assertTrue(result is BalanceResult.Available)
        assertEquals("1000000", (result as BalanceResult.Available).rawAmount)
        assertEquals(6, result.decimals)
        // The calldata carried the balanceOf selector and the padded owner.
        val callBody = transport.calls.first { it.first == "POST" }.third!!
        assertTrue(callBody.contains("70a08231"))
        assertTrue(callBody.contains(address.removePrefix("0x").lowercase().padStart(64, '0')))
    }

    // --- Solana ------------------------------------------------------------

    @Test
    fun solBalanceSuccess() = runBlocking {
        val registry = registryWith(
            chainJson("sol", null, 9, listOf("https://solana-rpc.example", "https://solana2.example"))
        )
        val transport = FakeTransport()
        transport.onRpc(
            "https://solana-rpc.example",
            "getBalance",
            rpcResult("""{"context":{"slot":1},"value":2368210}""")
        )
        val repo = LiveBalanceRepository(registry, emptyTokens(), transport)
        val result = repo.balance("sol", "DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK")
        assertTrue(result is BalanceResult.Available)
        assertEquals("2368210", (result as BalanceResult.Available).rawAmount)
        assertEquals(9, result.decimals)
    }

    @Test
    fun solBalanceRejectsInvalidAddress() = runBlocking {
        val registry = registryWith(
            chainJson("sol", null, 9, listOf("https://solana-rpc.example", "https://solana2.example"))
        )
        val transport = FakeTransport()
        val repo = LiveBalanceRepository(registry, emptyTokens(), transport)
        val result = repo.balance("sol", "not-a-solana-address")
        assertTrue(result is BalanceResult.Unavailable)
        // Nothing went to the RPC: the address refused before any call.
        assertTrue(transport.calls.isEmpty())
    }

    // --- TRON --------------------------------------------------------------

    @Test
    fun tronBalanceTrongridSuccess() = runBlocking {
        val registry = registryWith(
            chainJson("trx", null, 6, listOf("https://api.trongrid.io", "https://tron-rpc.publicnode.com"))
        )
        val transport = FakeTransport()
        transport.onGet(
            "https://api.trongrid.io/v1/accounts/",
            """{"data":[{"balance":20032755932541,"address":"TU3kjFuhtEo42tsCBtfYUAZxoqQ4yuSLQ5"}],"success":true}"""
        )
        val repo = LiveBalanceRepository(registry, emptyTokens(), transport)
        val result = repo.balance("trx", "TU3kjFuhtEo42tsCBtfYUAZxoqQ4yuSLQ5")
        assertTrue(result is BalanceResult.Available)
        assertEquals("20032755932541", (result as BalanceResult.Available).rawAmount)
        assertEquals(6, result.decimals)
    }

    @Test
    fun tronBalanceFallsBackToPublicNode() = runBlocking {
        val registry = registryWith(
            chainJson("trx", null, 6, listOf("https://api.trongrid.io", "https://tron-rpc.publicnode.com"))
        )
        val transport = FakeTransport()
        transport.failGetOnce("https://api.trongrid.io/v1/accounts/")
        transport.onPost(
            "https://tron-rpc.publicnode.com/wallet/getaccount",
            """{"balance":20032755932541,"address":"TU3kjFuhtEo42tsCBtfYUAZxoqQ4yuSLQ5"}"""
        )
        val repo = LiveBalanceRepository(registry, emptyTokens(), transport)
        val result = repo.balance("trx", "TU3kjFuhtEo42tsCBtfYUAZxoqQ4yuSLQ5")
        assertTrue(result is BalanceResult.Available)
        assertEquals("20032755932541", (result as BalanceResult.Available).rawAmount)
        assertTrue(transport.calls.any { it.second.startsWith("https://tron-rpc.publicnode.com") })
    }

    @Test
    fun tronBalanceNeverFundedIsExactZero() = runBlocking {
        val registry = registryWith(
            chainJson("trx", null, 6, listOf("https://api.trongrid.io", "https://tron-rpc.publicnode.com"))
        )
        val transport = FakeTransport()
        transport.onGet(
            "https://api.trongrid.io/v1/accounts/",
            """{"data":[],"success":true}"""
        )
        val repo = LiveBalanceRepository(registry, emptyTokens(), transport)
        val result = repo.balance("trx", "TU3kjFuhtEo42tsCBtfYUAZxoqQ4yuSLQ5")
        assertTrue(result is BalanceResult.Available)
        assertEquals("0", (result as BalanceResult.Available).rawAmount)
    }

    @Test
    fun tronGridMissingBalanceFallsBackToPublicNode() = runBlocking {
        val registry = registryWith(
            chainJson("trx", null, 6, listOf("https://api.trongrid.io", "https://tron-rpc.publicnode.com"))
        )
        val transport = FakeTransport()
        // An account object with no balance field is malformed, not a
        // zero: the sweep must try PublicNode instead of reporting "0".
        transport.onGet(
            "https://api.trongrid.io/v1/accounts/",
            """{"data":[{"address":"TU3kjFuhtEo42tsCBtfYUAZxoqQ4yuSLQ5"}],"success":true}"""
        )
        transport.onPost(
            "https://tron-rpc.publicnode.com/wallet/getaccount",
            """{"balance":20032755932541,"address":"TU3kjFuhtEo42tsCBtfYUAZxoqQ4yuSLQ5"}"""
        )
        val repo = LiveBalanceRepository(registry, emptyTokens(), transport)
        val result = repo.balance("trx", "TU3kjFuhtEo42tsCBtfYUAZxoqQ4yuSLQ5")
        assertTrue(result is BalanceResult.Available)
        assertEquals("20032755932541", (result as BalanceResult.Available).rawAmount)
    }

    @Test
    fun tronPublicNodeEmptyObjectIsExactZero() = runBlocking {
        val registry = registryWith(
            chainJson("trx", null, 6, listOf("https://api.trongrid.io", "https://tron-rpc.publicnode.com"))
        )
        val transport = FakeTransport()
        transport.failGetOnce("https://api.trongrid.io/v1/accounts/")
        transport.onPost("https://tron-rpc.publicnode.com/wallet/getaccount", """{}""")
        val repo = LiveBalanceRepository(registry, emptyTokens(), transport)
        val result = repo.balance("trx", "TU3kjFuhtEo42tsCBtfYUAZxoqQ4yuSLQ5")
        assertTrue(result is BalanceResult.Available)
        assertEquals("0", (result as BalanceResult.Available).rawAmount)
    }

    // --- DA-017: TRC-20 must query the right account ---------------------

    @Test
    fun tronAddressToHexStripsTheChecksum() {
        // DA-017: 42 hex chars (0x41 + 20 address bytes) — never the
        // 50-char decode with the 4 checksum bytes still attached.
        assertEquals(
            "41a614f803b6fd780986a42c78ec9c7f77e6ded13c",
            LiveBalanceRepository.tronAddressToHex(
                "TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t",
            ),
        )
        assertEquals(
            "410011223344556677889900aabbccddeeff001122",
            LiveBalanceRepository.tronAddressToHex(
                "T9yZXXENpbqxic5x9cpDXgfy32MeMezZT8",
            ),
        )
        // A bad checksum is not an address at all.
        assertNull(
            LiveBalanceRepository.tronAddressToHex(
                "T9yZXXENpbqxic5x9cpDXgfy32MeMezZT9",
            ),
        )
        assertNull(LiveBalanceRepository.tronAddressToHex("not an address"))
    }

    @Test
    fun isTonAddressRejectsBadCrc() {
        // 1D-F01: the friendly form is CRC16-checked now — a single
        // mistyped character no longer passes the gate (the DA-017
        // TRON lesson, same file).
        assertTrue(
            LiveBalanceRepository.isTonAddress(
                "EQCD39VS5jcptHL8vMjEXrzGaRcCVYto7HUn4bpAOg8xqB2N",
            ),
        )
        assertTrue(
            LiveBalanceRepository.isTonAddress(
                "EQB6GAOYDXeH-mbkLsP7OoXF1a8RUCPIajHI1QDF9TGg-68I",
            ),
        )
        // The guide fixture (CRC-valid friendly form) passes.
        assertTrue(
            LiveBalanceRepository.isTonAddress(
                "UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn",
            ),
        )
        // Same shape, flipped last character: the CRC fails.
        assertTrue(
            !LiveBalanceRepository.isTonAddress(
                "EQCD39VS5jcptHL8vMjEXrzGaRcCVYto7HUn4bpAOg8xqB2M",
            ),
        )
        // Same 48-char EQ shape, flipped last character: the CRC
        // fails, so it is not an address. The old length-48 +
        // prefix check accepted this.
        assertTrue(
            !LiveBalanceRepository.isTonAddress(
                "EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDt",
            ),
        )
        // 48 chars with the right prefix but no valid CRC at all.
        assertTrue(
            !LiveBalanceRepository.isTonAddress("EQ" + "A".repeat(46)),
        )
        // The raw form still validates; a short hex tail does not.
        assertTrue(
            LiveBalanceRepository.isTonAddress(
                "0:" + "ab".repeat(32),
            ),
        )
        assertTrue(LiveBalanceRepository.isTonAddress("0:" + "00".repeat(32)))
        assertTrue(!LiveBalanceRepository.isTonAddress("0:" + "00".repeat(31)))
        assertTrue(
            !LiveBalanceRepository.isTonAddress("not an address"),
        )
    }

    @Test
    fun isTronAddressRejectsBadChecksum() {
        assertTrue(
            LiveBalanceRepository.isTronAddress(
                "T9yZXXENpbqxic5x9cpDXgfy32MeMezZT8",
            ),
        )
        assertTrue(
            LiveBalanceRepository.isTronAddress(
                "TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t",
            ),
        )
        // Same shape, flipped last character: the checksum fails.
        assertTrue(
            !LiveBalanceRepository.isTronAddress(
                "T9yZXXENpbqxic5x9cpDXgfy32MeMezZT9",
            ),
        )
    }


    @Test
    fun tronTokenBalanceQueriesTheRightAccount() = runBlocking {
        // DA-017 end to end: the balanceOf parameter must be the
        // OWNER's 20 address bytes as a 64-char ABI word — not the old
        // buggy word (last 16 address bytes + the 4 checksum bytes).
        val owner = "T9yZXXENpbqxic5x9cpDXgfy32MeMezZT8"
        val registry = registryWith(
            chainJson("trx", null, 6, listOf("https://tron-rpc.example")),
        )
        val transport = FakeTransport()
        transport.onPost(
            "https://tron-rpc.example/wallet/triggerconstantcontract",
            """{"result":{"result":true},"constant_result":["000000000000000000000000000000000000000000000000000000000f4240"]}""",
        )
        val repo = LiveBalanceRepository(registry, tokensWith(trxUsdt), transport)
        val token = TokenRepository.load(
            """{"version":1,"sourceCommit":"test","sourceDirty":false,"tokenCount":1,"tokens":[$trxUsdt]}""",
        ).tokenByKey("trx:tr7nhqjekqxgtci8q8zy4pl8otszgjlj6t")!!
        val result = repo.tokenBalance(token, owner)
        assertTrue(result is BalanceResult.Available)
        assertEquals("1000000", (result as BalanceResult.Available).rawAmount)
        assertEquals(6, result.decimals)
        val callBody = transport.calls.first { it.first == "POST" }.third!!
        // The right account: 24 zero bytes + the 20 owner bytes.
        assertTrue(
            callBody.contains(
                "\"parameter\":\"0000000000000000000000000011223344556677889900aabbccddeeff001122\"",
            ),
        )
        // The old buggy word (checksum bytes 607c7f63 in the low bytes)
        // must not appear anywhere in the request.
        assertTrue(!callBody.contains("607c7f63"))
        // owner_address / contract_address are the 42-char hex forms
        // TronGrid expects with visible=false.
        assertTrue(
            callBody.contains(
                "\"owner_address\":\"410011223344556677889900aabbccddeeff001122\"",
            ),
        )
        assertTrue(
            callBody.contains(
                "\"contract_address\":\"41a614f803b6fd780986a42c78ec9c7f77e6ded13c\"",
            ),
        )
    }

    @Test
    fun tronPublicNodeMissingBalanceIsUnavailable() = runBlocking {
        val registry = registryWith(
            chainJson("trx", null, 6, listOf("https://api.trongrid.io", "https://tron-rpc.publicnode.com"))
        )
        val transport = FakeTransport()
        transport.failGetOnce("https://api.trongrid.io/v1/accounts/")
        // A non-empty object with no balance field is malformed, not a zero.
        transport.onPost(
            "https://tron-rpc.publicnode.com/wallet/getaccount",
            """{"address":"TU3kjFuhtEo42tsCBtfYUAZxoqQ4yuSLQ5"}"""
        )
        val repo = LiveBalanceRepository(registry, emptyTokens(), transport)
        val result = repo.balance("trx", "TU3kjFuhtEo42tsCBtfYUAZxoqQ4yuSLQ5")
        assertTrue(result is BalanceResult.Unavailable)
    }

    @Test
    fun trc20BalanceViaTriggerConstantContract() = runBlocking {
        val registry = registryWith(
            chainJson("trx", null, 6, listOf("https://api.trongrid.io", "https://tron-rpc.publicnode.com"))
        )
        val transport = FakeTransport()
        // balanceOf for the owner: 1,000,000 base units (1.000000 USDT, 6 decimals).
        val encoded = "0f4240".let { "0x" + "0".repeat(58) + "0f4240" }
        transport.onPost(
            "https://api.trongrid.io/wallet/triggerconstantcontract",
            """{"result":{"result":true},"constant_result":["$encoded"]}"""
        )
        val repo = LiveBalanceRepository(registry, tokensWith(trxUsdt), transport)
        val token = TokenRepository.load(
            """{"version":1,"sourceCommit":"test","sourceDirty":false,"tokenCount":1,"tokens":[$trxUsdt]}"""
        ).tokenByKey("trx:tr7nhqjekqxgtci8q8zy4pl8otszgjlj6t")!!
        val result = repo.tokenBalance(token, "TU3kjFuhtEo42tsCBtfYUAZxoqQ4yuSLQ5")
        assertTrue(result is BalanceResult.Available)
        assertEquals("1000000", (result as BalanceResult.Available).rawAmount)
        assertEquals(6, result.decimals)
        val callBody = transport.calls.first { it.first == "POST" }.third!!
        assertTrue(callBody.contains("balanceOf(address)"))
    }

    // --- TON ---------------------------------------------------------------

    @Test
    fun tonBalanceTonCenterThenTonApiFallback() = runBlocking {
        val registry = registryWith(
            chainJson("ton", null, 9, listOf("https://toncenter.com/api/v2/jsonRPC"))
        )
        // 1D-F01: the fixture must be a CRC-valid friendly address —
        // the old "EQ" + "A"*46 shape has no valid CRC and the fixed
        // gate rejects it before any fetch.
        val tonAddress = "EQCD39VS5jcptHL8vMjEXrzGaRcCVYto7HUn4bpAOg8xqB2N"
        // TonCenter down: fall through to TonAPI.
        val transport = FakeTransport()
        transport.failRpcOnce("https://toncenter.com", "getAddressBalance")
        transport.onGet(
            "https://tonapi.io/v2/accounts/",
            """{"balance":"5000000000","address":"$tonAddress"}"""
        )
        val repo = LiveBalanceRepository(registry, emptyTokens(), transport)
        val result = repo.balance("ton", tonAddress)
        assertTrue(result is BalanceResult.Available)
        assertEquals("5000000000", (result as BalanceResult.Available).rawAmount)
        assertEquals(9, result.decimals)
    }

    @Test
    fun tonBalanceTonCenterSuccess() = runBlocking {
        val registry = registryWith(
            chainJson("ton", null, 9, listOf("https://toncenter.com/api/v2/jsonRPC"))
        )
        // 1D-F01: CRC-valid fixture (see the fallback test above).
        val tonAddress = "EQCD39VS5jcptHL8vMjEXrzGaRcCVYto7HUn4bpAOg8xqB2N"
        val transport = FakeTransport()
        transport.onRpc(
            "https://toncenter.com",
            "getAddressBalance",
            rpcResult("\"5000000000\"")
        )
        val repo = LiveBalanceRepository(registry, emptyTokens(), transport)
        val result = repo.balance("ton", tonAddress)
        assertTrue(result is BalanceResult.Available)
        assertEquals("5000000000", (result as BalanceResult.Available).rawAmount)
    }

    @Test
    fun tonBalanceAcceptsRawAddress() = runBlocking {
        val registry = registryWith(
            chainJson("ton", null, 9, listOf("https://toncenter.com/api/v2/jsonRPC"))
        )
        // Raw form ("0:" + 64 hex chars) identifies the same account
        // as the friendly form; TonCenter accepts both.
        val rawAddress = "0:" + "ab".repeat(32)
        val transport = FakeTransport()
        transport.onRpc(
            "https://toncenter.com",
            "getAddressBalance",
            rpcResult("\"5000000000\"")
        )
        val repo = LiveBalanceRepository(registry, emptyTokens(), transport)
        val result = repo.balance("ton", rawAddress)
        assertTrue(result is BalanceResult.Available)
        assertEquals("5000000000", (result as BalanceResult.Available).rawAmount)
    }

    // --- BTC / DOGE ----------------------------------------------------------

    @Test
    fun btcEsploraBalanceIsFundedMinusSpent() = runBlocking {
        val registry = registryWith(
            chainJson("btc", null, 8, listOf("https://mempool.space/api", "https://blockstream.info/api"))
        )
        val transport = FakeTransport()
        transport.onGet(
            "https://mempool.space/api/address/",
            """{"chain_stats":{"funded_txo_count":2,"funded_txo_sum":150000,"spent_txo_count":1,"spent_txo_sum":50000,"tx_count":2}}"""
        )
        val repo = LiveBalanceRepository(registry, emptyTokens(), transport)
        val result = repo.balance("btc", "bc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq")
        assertTrue(result is BalanceResult.Available)
        assertEquals("100000", (result as BalanceResult.Available).rawAmount)
        assertEquals(8, result.decimals)
    }

    @Test
    fun dogeBalanceSochainDecimalConversion() = runBlocking {
        val registry = registryWith(
            chainJson("doge", null, 8, listOf("https://sochain.com/api/v3", "https://api.blockcypher.com/v1/doge/main"))
        )
        val transport = FakeTransport()
        transport.onGet(
            "https://sochain.com/api/v3/balance/DOGE/",
            """{"status":"success","data":{"confirmed":"12.34567890","unconfirmed":"0"}}"""
        )
        val repo = LiveBalanceRepository(registry, emptyTokens(), transport)
        val result = repo.balance("doge", "D8r8y7n8testaddress1234567890abcd")
        assertTrue(result is BalanceResult.Available)
        assertEquals("1234567890", (result as BalanceResult.Available).rawAmount)
        assertEquals(8, result.decimals)
    }

    // --- SPL (Solana associated token accounts) --------------------------

    // OWNER_B from the web's ATA oracle vectors
    // (token-balances.test.ts): its derived USDC ATA is
    // 6wzzozWHyumGXyBgFpxnYkpoPN2fserASyYW3Yj882Br.
    private val splOwnerB = "DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK"
    private val splOwnerBAta = "6wzzozWHyumGXyBgFpxnYkpoPN2fserASyYW3Yj882Br"

    private fun solRegistry(): ChainRegistry = registryWith(
        chainJson("sol", null, 9, listOf("https://solana-rpc.example", "https://solana2.example"))
    )

    /**
     * A getAccountInfo (jsonParsed) account value in the exact shape
     * PublicNode returned live for 6wzzozWHyumGXyBgFpxnYkpoPN2fserASyYW3Yj882Br
     * (amount "0", owner usdc8UkQMkuhJmcceTmrJBcW5P2V5LRZGy9MCGvH6Lw);
     * amount/owner substituted per test.
     */
    private fun splAccountValue(owner: String, amount: String): String =
        """{"data":{"parsed":{"info":{"owner":"$owner","tokenAmount":{"amount":"$amount","decimals":6,"uiAmount":0}},"type":"account"},"program":"spl-token","space":165},"executable":false,"lamports":2039280,"owner":"TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA","rentEpoch":18446744073709551615}"""

    @Test
    fun splBalanceMissingAccountIsExactZero() = runBlocking {
        val transport = FakeTransport()
        transport.onRpc(
            "https://solana-rpc.example",
            "getAccountInfo",
            rpcResult("""{"context":{"slot":1},"value":null}""")
        )
        val repo = LiveBalanceRepository(solRegistry(), tokensWith(solUsdc), transport)
        val result = repo.tokenBalance(solToken(), splOwnerB)
        assertTrue(result is BalanceResult.Available)
        assertEquals("0", (result as BalanceResult.Available).rawAmount)
        assertEquals(6, result.decimals)
        // The call really went to the derived ATA, not the owner.
        val callBody = transport.calls.first { it.first == "POST" }.third!!
        assertTrue(callBody.contains(splOwnerBAta))
        assertTrue(callBody.contains("jsonParsed"))
    }

    @Test
    fun splBalanceMalformedAnswerWithoutValueIsUnavailable() = runBlocking {
        // L-18: an answer with no `value` key at all is malformed, not
        // "no account" — it must never read as an exact zero.
        val transport = FakeTransport()
        transport.onRpc(
            "https://solana-rpc.example",
            "getAccountInfo",
            rpcResult("""{"context":{"slot":1}}""")
        )
        val repo = LiveBalanceRepository(solRegistry(), tokensWith(solUsdc), transport)
        val result = repo.tokenBalance(solToken(), splOwnerB)
        assertTrue(result is BalanceResult.Unavailable)
    }

    @Test
    fun splBalanceExistingAccountReadsAmount() = runBlocking {
        val transport = FakeTransport()
        transport.onRpc(
            "https://solana-rpc.example",
            "getAccountInfo",
            rpcResult(
                """{"context":{"slot":1},"value":${splAccountValue(splOwnerB, "1234567")}}"""
            )
        )
        val repo = LiveBalanceRepository(solRegistry(), tokensWith(solUsdc), transport)
        val result = repo.tokenBalance(solToken(), splOwnerB)
        assertTrue(result is BalanceResult.Available)
        assertEquals("1234567", (result as BalanceResult.Available).rawAmount)
        assertEquals(6, result.decimals)
    }

    @Test
    fun splBalanceOwnerMismatchIsUnavailable() = runBlocking {
        // The live anomaly (probed 2026-12-01): OWNER_B's derived ATA
        // exists on chain but its parsed owner is
        // usdc8UkQMkuhJmcceTmrJBcW5P2V5LRZGy9MCGvH6Lw, not OWNER_B.
        // That is a derivation drift, not a balance — it fails loudly,
        // exactly like the web's rule, never a wrong number.
        // Corroborated, not just pinned: the web derives the same ATA
        // for OWNER_B from an independent @solana/spl-token 0.4.9
        // oracle (apps/web/src/wallet/adapters/token-balances.test.ts
        // :1201-1209, "matches @solana/spl-token
        // getAssociatedTokenAddressSync"), so the pinned ATA is not
        // the Android code's own word. The parsed-owner value is the
        // 2026-12-01 live probe itself.
        val transport = FakeTransport()
        transport.onRpc(
            "https://solana-rpc.example",
            "getAccountInfo",
            rpcResult(
                """{"context":{"slot":1},"value":${splAccountValue("usdc8UkQMkuhJmcceTmrJBcW5P2V5LRZGy9MCGvH6Lw", "0")}}"""
            )
        )
        val repo = LiveBalanceRepository(solRegistry(), tokensWith(solUsdc), transport)
        val result = repo.tokenBalance(solToken(), splOwnerB)
        assertTrue(result is BalanceResult.Unavailable)
    }

    @Test
    fun splBalanceSweepsToSecondEndpoint() = runBlocking {
        val transport = FakeTransport()
        transport.failRpcOnce("https://solana-rpc.example", "getAccountInfo")
        transport.onRpc(
            "https://solana2.example",
            "getAccountInfo",
            rpcResult("""{"context":{"slot":1},"value":null}""")
        )
        val repo = LiveBalanceRepository(solRegistry(), tokensWith(solUsdc), transport)
        val result = repo.tokenBalance(solToken(), splOwnerB)
        assertTrue(result is BalanceResult.Available)
        assertEquals("0", (result as BalanceResult.Available).rawAmount)
    }

    @Test
    fun splBalanceAllEndpointsDownIsUnavailable() = runBlocking {
        val transport = FakeTransport()
        transport.failRpcOnce("https://solana-rpc.example", "getAccountInfo")
        transport.failRpcOnce("https://solana2.example", "getAccountInfo")
        val repo = LiveBalanceRepository(solRegistry(), tokensWith(solUsdc), transport)
        val result = repo.tokenBalance(solToken(), splOwnerB)
        assertTrue(result is BalanceResult.Unavailable)
    }

    @Test
    fun splBalanceInvalidOwnerIsUnavailable() = runBlocking {
        val repo = LiveBalanceRepository(solRegistry(), tokensWith(solUsdc), FakeTransport())
        val result = repo.tokenBalance(solToken(), "not-an-address")
        assertTrue(result is BalanceResult.Unavailable)
    }

    // --- Jetton (TON) ------------------------------------------------------

    private fun tonRegistry(): ChainRegistry = registryWith(
        chainJson("ton", null, 9, listOf("https://toncenter.com/api/v2/jsonRPC"))
    )

    // The TON fixture address TonCenter/TonAPI were probed live with
    // (2026-12-01): it holds no USD₮ jetton wallet, so TonAPI 404s.
    private val tonFixture = "UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn"

    @Test
    fun jettonBalanceSuccess() = runBlocking {
        val transport = FakeTransport()
        transport.onGet(
            "https://tonapi.io/v2/accounts/$tonFixture/jettons/",
            """{"balance":"258880897"}"""
        )
        val repo = LiveBalanceRepository(tonRegistry(), tokensWith(tonUsdt), transport)
        val result = repo.tokenBalance(tonToken(), tonFixture)
        assertTrue(result is BalanceResult.Available)
        assertEquals("258880897", (result as BalanceResult.Available).rawAmount)
        assertEquals(6, result.decimals)
    }

    @Test
    fun jettonBalanceMissingWalletIsExactZero() = runBlocking {
        // TonAPI 404s an account with no jetton wallet for the master
        // (probed live 2026-12-01 for the fixture address): a real
        // zero, not an error.
        val transport = FakeTransport()
        transport.onGetStatus(
            "https://tonapi.io/v2/accounts/$tonFixture/jettons/",
            404,
            """{"error":"account $tonFixture has no jetton wallet for EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs"}"""
        )
        val repo = LiveBalanceRepository(tonRegistry(), tokensWith(tonUsdt), transport)
        val result = repo.tokenBalance(tonToken(), tonFixture)
        assertTrue(result is BalanceResult.Available)
        assertEquals("0", (result as BalanceResult.Available).rawAmount)
        assertEquals(6, result.decimals)
    }

    @Test
    fun jettonBalanceMalformedIsUnavailable() = runBlocking {
        val transport = FakeTransport()
        transport.onGet(
            "https://tonapi.io/v2/accounts/$tonFixture/jettons/",
            """{"balance":"not-a-number"}"""
        )
        val repo = LiveBalanceRepository(tonRegistry(), tokensWith(tonUsdt), transport)
        val result = repo.tokenBalance(tonToken(), tonFixture)
        assertTrue(result is BalanceResult.Unavailable)
    }

    @Test
    fun jettonBalanceServerErrorIsUnavailable() = runBlocking {
        val transport = FakeTransport()
        transport.onGetStatus(
            "https://tonapi.io/v2/accounts/$tonFixture/jettons/",
            500,
            """{"error":"internal"}"""
        )
        val repo = LiveBalanceRepository(tonRegistry(), tokensWith(tonUsdt), transport)
        val result = repo.tokenBalance(tonToken(), tonFixture)
        assertTrue(result is BalanceResult.Unavailable)
    }

    @Test
    fun jettonBalanceInvalidAddressIsUnavailable() = runBlocking {
        val repo = LiveBalanceRepository(tonRegistry(), tokensWith(tonUsdt), FakeTransport())
        val result = repo.tokenBalance(tonToken(), "not-a-ton-address")
        assertTrue(result is BalanceResult.Unavailable)
    }

    @Test
    fun dogeBalanceUsesRegistryEndpoints() = runBlocking {
        // The SoChain base is a registry endpoint, not the old hardcoded
        // constant: api.sochain.com answers, sochain.com has no rule (F16).
        val registry = registryWith(
            chainJson("doge", null, 8, listOf("https://api.sochain.com/api/v3", "https://api.blockcypher.com/v1/doge/main"))
        )
        val transport = FakeTransport()
        transport.onGet(
            "https://api.sochain.com/api/v3/balance/DOGE/",
            """{"status":"success","data":{"confirmed":"1.5","unconfirmed":"0"}}"""
        )
        val repo = LiveBalanceRepository(registry, emptyTokens(), transport)
        val result = repo.balance("doge", "D8r8y7n8testaddress1234567890abcd")
        assertTrue(result is BalanceResult.Available)
        assertEquals("150000000", (result as BalanceResult.Available).rawAmount)
        assertTrue(
            transport.calls.any {
                it.second.startsWith("https://api.sochain.com/api/v3/balance/DOGE/")
            }
        )
    }
}
