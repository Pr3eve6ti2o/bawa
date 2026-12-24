package com.bawa.wallet.tokens

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.Multicall3
import com.bawa.wallet.chains.RpcClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/**
 * LIVE verification of the bundled registry: for every bundled token, the
 * on-chain symbol() and decimals() must match the registry entry exactly.
 * F5 (DL-104): name() is arbitrated too — the registry name may carry a
 * parenthetical annotation the chain does not ("USD Coin (bridged)"), so
 * the rule is: on-chain name non-blank, and it equals the registry name,
 * or the registry name starts with it, or it starts with the registry
 * name's pre-parenthetical stem, or it equals the symbol
 * (some contracts return the symbol as name() — Linea USDC
 * arbitrated live in F5: name()="USDC", registry "USD Coin";
 * the registry is digest-pinned, so the display name stands
 * and this rule records the on-chain reality). A renamed or
 * repurposed contract still fails.
 * One aggregate3 call per chain keeps this to six RPC calls total.
 */
class TokenRegistryLiveTest {

    @Test
    fun everyBundledTokenMatchesChain() = runBlocking {
        val nameMismatches = mutableListOf<String>()
        for (chain in Chain.ALL) {
            val tokens = TokenRegistry.forChain(chain.chainId)
            // UPSTREAM-DATA Batch 2 (A2): the nineteen new
            // built-ins carry no registry entries (frozen
            // registry) — there is nothing to
            // verify on them, so they are skipped, not
            // failed. The gate still binds every bundled
            // token on every chain that has one.
            if (tokens.isEmpty()) {
                println("registry: no bundled tokens on ${chain.name}, skipped")
                continue
            }
            val calls = tokens.flatMap { token ->
                listOf(
                    Multicall3.Call3(token.contract, false, Hex.hexToBytes("0x95d89b41")),
                    Multicall3.Call3(token.contract, false, Hex.hexToBytes("0x313ce567")),
                    // DL-104: name() selector.
                    Multicall3.Call3(token.contract, false, Hex.hexToBytes("0x06fdde03")),
                )
            }
            val rpc = RpcClient(chain)
            val results = Multicall3.decodeAggregate3Result(
                rpc.ethCall(Multicall3.ADDRESS, Multicall3.encodeAggregate3(calls)),
            )
            assertEquals(calls.size, results.size)
            tokens.forEachIndexed { i, token ->
                val symbolResult = results[i * 3]
                val decimalsResult = results[i * 3 + 1]
                val nameResult = results[i * 3 + 2]
                assertTrue("symbol() failed for ${token.symbol} on ${chain.name}", symbolResult.success)
                assertTrue("decimals() failed for ${token.symbol} on ${chain.name}", decimalsResult.success)
                val symbol = TokenMetadata.decodeString(symbolResult.returnData)
                val decimals = BigInteger(1, decimalsResult.returnData).toInt()
                assertEquals("symbol mismatch for ${token.contract} on ${chain.name}", token.symbol, symbol)
                assertEquals("decimals mismatch for ${token.symbol} on ${chain.name}", token.decimals, decimals)
                assertTrue("name() failed for ${token.symbol} on ${chain.name}", nameResult.success)
                val onChainName = TokenMetadata.decodeString(nameResult.returnData)
                val stem = token.name.substringBefore(" (")
                // Batch 6: case-insensitive stem — LINK's
                // on-chain name is "ChainLink Token" on 25
                // chains, registry display "Chainlink"; case
                // alone is not a rename. A different name
                // still fails every comparison below.
                val nameOk = onChainName.isNotBlank() && (
                    onChainName.equals(token.name, ignoreCase = true) ||
                        onChainName == token.symbol ||
                        token.name.startsWith(onChainName, ignoreCase = true) ||
                        onChainName.startsWith(stem, ignoreCase = true) ||
                        KNOWN_NAME_ALIASES[token.contract.lowercase()] == onChainName
                    )
                if (!nameOk) {
                    nameMismatches += "${token.contract} on ${chain.name}: " +
                        "registry '${token.name}' vs on-chain '$onChainName'"
                }
            }
            println("registry OK on ${chain.name}: ${tokens.size} tokens")
        }
        assertTrue(
            "name() mismatches (DL-104):\n" + nameMismatches.joinToString("\n"),
            nameMismatches.isEmpty(),
        )
    }

    private companion object {
        /**
         * DL-104 (F5): arbitrated name() aliases — contracts
         * whose on-chain name legitimately differs from the
         * digest-pinned registry display name. Exact-match:
         * any further rename still fails. Entries are added
         * only from a live arbitration run, never guessed.
         */
        val KNOWN_NAME_ALIASES: Map<String, String> = mapOf(
            // zkSync bridged USDC.e (arbitrated live F5).
            "0x3355df6d4c9c3035724fd0e3914de96a5a83aaf4" to "Bridged USDC (zkSync)",
            // Gnosis USDC (arbitrated live F5).
            "0xddafbb505ad214d7b80b1f830fccc89b60fb7a83" to "USD//C on xDai",
            // Batch 6 (arbitrated live 19 Dec 2026).
            "0x2a22f9c3b484c3629090feed35f17ff8f88f76f0" to "Bridged USDC (Gnosis)",
            "0xf1815bd50389c46847f0bda824eC8da914045d14".lowercase() to "Bridged USDC (Stargate)",
            "0x9702230a8ea53601f5cd2dc00fdbc13d4df4a8c7" to "TetherToken",
            "0xb75d0b03c06a926e488e2659df1a861f860bd3d1" to "USDT.kava",
        )
    }
}
