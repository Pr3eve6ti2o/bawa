package com.bawa.wallet.chains

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** B25: custom-network validation rules + the live registry view. */
class CustomChainsTest {

    private fun validate(
        name: String = "Anvil Local",
        chainId: String = "31337",
        rpc: String = "https://rpc.example.com",
        explorer: String = "",
        symbol: String = "ETH",
        existing: Set<Long> = Chain.BUILT_INS.map { it.chainId }.toSet(),
        local: Boolean = false,
    ) = CustomChainRules.validate(name, chainId, rpc, explorer, symbol, existing, local)

    @Test
    fun validInputPasses() {
        val r = validate()
        assertTrue(r is CustomChainRules.Result.Ok)
        val data = (r as CustomChainRules.Result.Ok).data
        assertEquals(31337L, data.chainId)
        assertEquals("ETH", data.nativeSymbol)
    }

    @Test
    fun builtinCollisionRefused() {
        val r = validate(chainId = "8453")
        assertTrue(r is CustomChainRules.Result.Error)
    }

    @Test
    fun httpRpcRefusedUnlessLocalDebug() {
        assertTrue(validate(rpc = "http://rpc.example.com") is CustomChainRules.Result.Error)
        assertTrue(
            validate(rpc = "http://10.0.2.2:8545", local = true) is CustomChainRules.Result.Ok,
        )
        assertTrue(
            validate(rpc = "http://10.0.2.2:8545", local = false) is CustomChainRules.Result.Error,
        )
    }

    // DEEP-FIX (DL-098): a prefix is not a URL — hostless or
    // whitespace-carrying URLs are refused for BOTH the RPC
    // and the explorer (pre-fix both passed startsWith).
    @Test
    fun hostlessOrSpacedUrlsRefused() {
        assertTrue(validate(rpc = "https://") is CustomChainRules.Result.Error)
        assertTrue(validate(rpc = "https://exa mple.com") is CustomChainRules.Result.Error)
        assertTrue(validate(explorer = "https://") is CustomChainRules.Result.Error)
        assertTrue(validate(explorer = "https://scan example.com") is CustomChainRules.Result.Error)
        // A real explorer with host + path still passes.
        assertTrue(validate(explorer = "https://scan.example.com/") is CustomChainRules.Result.Ok)
    }

    // DEEP-FIX (DL-097): legacy stored entries (no decimals
    // field) decode as 18; a stored non-18 value round-trips
    // through toChain.
    @Test
    fun nativeDecimalsDefaultAndRoundTrip() {
        val legacy = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
            .decodeFromString<CustomChainData>(
                """{"chainId":999,"name":"Old","nativeSymbol":"OLD","rpcUrl":"https://rpc.example.com"}""",
            )
        assertEquals(18, legacy.nativeDecimals)
        assertEquals(18, legacy.toChain().nativeDecimals)
        val custom = CustomChainData(999, "New", "NEW", "https://rpc.example.com", "", 8)
        assertEquals(8, custom.toChain().nativeDecimals)
    }

    @Test
    fun badChainIdAndSymbolRefused() {
        assertTrue(validate(chainId = "abc") is CustomChainRules.Result.Error)
        assertTrue(validate(chainId = "-5") is CustomChainRules.Result.Error)
        assertTrue(validate(symbol = "") is CustomChainRules.Result.Error)
        assertTrue(validate(name = "") is CustomChainRules.Result.Error)
    }

    @Test
    fun registryViewExcludesBuiltinCollisions() {
        val custom = Chain(
            chainId = 999999, name = "Mine", nativeSymbol = "MYN",
            rpcUrls = listOf("https://rpc.example.com"),
            blockscoutBase = "", explorerBase = "https://example.com",
        )
        val colliding = Chain(
            chainId = 1, name = "Fake ETH", nativeSymbol = "ETH",
            rpcUrls = listOf("https://rpc.example.com"),
            blockscoutBase = "", explorerBase = "",
        )
        Chain.installCustoms(listOf(custom, colliding))
        try {
            assertEquals(Chain.BUILT_INS.size + 1, Chain.ALL.size)
            assertEquals("Mine", Chain.byIdOrNull(999999)!!.name)
            assertEquals("Ethereum", Chain.byIdOrNull(1)!!.name)
        } finally {
            Chain.installCustoms(emptyList())
        }
    }

    @Test
    fun newBuiltinsPresent() {
        // UPSTREAM-DATA Batch 2 (A2): twelve v1/B25
        // built-ins plus the nineteen A2 chains.
        assertEquals(29, Chain.BUILT_INS.size)
        assertEquals("AVAX", Chain.byIdOrNull(43114)!!.nativeSymbol)
        assertEquals("xDAI", Chain.byIdOrNull(100)!!.nativeSymbol)
        assertEquals("", Chain.byIdOrNull(43114)!!.blockscoutBase)
        assertEquals("https://zksync.blockscout.com", Chain.byIdOrNull(324)!!.blockscoutBase)
        // RC2: scroll.blockscout.com 301s to scrollscan.com (live 15 Dec 2026).
        assertEquals("https://scrollscan.com", Chain.byIdOrNull(534352)!!.blockscoutBase)
        // A2 spot checks: a Blockscout-covered new chain,
        // an uncovered one, and Tempo's 6-decimal native.
        assertEquals("https://celo.blockscout.com", Chain.byIdOrNull(42220)!!.blockscoutBase)
        assertEquals("", Chain.byIdOrNull(146)!!.blockscoutBase)
        assertEquals("S", Chain.byIdOrNull(146)!!.nativeSymbol)
        assertEquals(6, Chain.byIdOrNull(4217)!!.nativeDecimals)
        assertEquals("USD", Chain.byIdOrNull(4217)!!.nativeSymbol)
    }

    @Test
    fun loopbackHttpRequiresAnExactLoopbackHost() {
        // AUD-037: the cleartext exception is host-exact —
        // lookalike hosts and userinfo tricks do not qualify.
        assertTrue(CustomChainRules.isLoopbackHttp("http://127.0.0.1:8545"))
        assertTrue(CustomChainRules.isLoopbackHttp("http://localhost:8545"))
        assertTrue(CustomChainRules.isLoopbackHttp("http://10.0.2.2:8545"))
        assertFalse(CustomChainRules.isLoopbackHttp("http://127.0.0.1.evil.com:8545"))
        assertFalse(CustomChainRules.isLoopbackHttp("http://127.0.0.1@evil.com:8545"))
        assertFalse(CustomChainRules.isLoopbackHttp("http://localhost.evil.com"))
        assertFalse(CustomChainRules.isLoopbackHttp("https://127.0.0.1:8545"))
        assertFalse(CustomChainRules.isLoopbackHttp("http://192.168.1.10:8545"))
    }
}
