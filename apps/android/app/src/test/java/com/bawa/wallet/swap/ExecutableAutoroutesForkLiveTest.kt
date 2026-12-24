package com.bawa.wallet.swap

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.RpcClient
import com.bawa.wallet.send.BcSigner
import com.bawa.wallet.send.SendService
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger

/**
 * Executable-autoroutes FORK proof: live Relay and
 * gas.zip quotes for the Anvil test signer, validated
 * through CrossExecution, signed and broadcast on the
 * Base mainnet fork (127.0.0.1:8546), receipt-confirmed.
 * Origin leg only — destination fill is provider-side
 * and covered by status parsers/live unknown probes.
 * No real funds: fork state, test key.
 */
class ExecutableAutoroutesForkLiveTest {

    @org.junit.Before fun requireFork() =
        com.bawa.wallet.LiveAnvilGuard.requirePort(8546)

    private val forkBase = Chain(
        chainId = 8453, name = "Base (anvil fork)",
        nativeSymbol = "ETH",
        rpcUrls = listOf("http://127.0.0.1:8546"),
        blockscoutBase = "", explorerBase = "",
    )
    // Fresh deterministic test key: Anvil's well-known
    // default accounts are flagged by gas.zip screening.
    private val signer = BcSigner(
        "0x" + java.security.MessageDigest.getInstance("SHA-256")
            .digest("autoroutes-fork-test".toByteArray())
            .joinToString("") { "%02x".format(it) },
    )
    private val native = "0x0000000000000000000000000000000000000000"
    private val amount = BigInteger("10000000000000000")

    private suspend fun fund(rpc: RpcClient) {
        rpc.call("anvil_setBalance", buildJsonArray {
            add(JsonPrimitive(signer.address))
            add(JsonPrimitive("0x8ac7230489e80000"))
        })
    }

    private suspend fun broadcastFork(quote: SwapQuote): String {
        val forkRpc: (Chain) -> RpcClient = { RpcClient(forkBase) }
        val swap = SwapService(SendService(forkRpc), forkRpc)
        val request = CrossUserRequest(
            8453, 42161, native, native, amount, signer.address,
        )
        CrossExecution.validate(Chain.BASE, quote, request)
        swap.verifyCalldata(quote, signer.address)
        val intent = SendService(forkRpc).prepare(
            chain = forkBase, from = signer.address,
            to = quote.txTo, value = quote.txValue,
            data = Hex.hexToBytes(quote.txData),
            gasLimitOverride = BigInteger.valueOf(300_000),
        )
        val hash = swap.executeIntent(forkBase, intent, signer)
        val receipt = swap.awaitConfirmation(forkBase, hash)
        println(
            "FORK ${quote.source} tx=$hash ok=${receipt.statusOk} " +
                "to=${quote.txTo} value=${quote.txValue}",
        )
        assertTrue("${quote.source} fork receipt", receipt.statusOk)
        return hash
    }

    @Test fun relayDepositOnBaseFork() = runBlocking {
        val rpc = RpcClient(forkBase)
        fund(rpc)
        val parsed = RelayClient.getQuote(
            RelayClient.QuoteRequest(
                user = signer.address, originChainId = 8453,
                destinationChainId = 42161,
                originCurrency = native, destinationCurrency = native,
                amount = amount, recipient = signer.address,
                fromNetwork = "Base", toNetwork = "Arbitrum",
                fromSymbol = "ETH", toSymbol = "ETH",
            ),
        )
        println(
            "FORK relay exec=${parsed.cross.executable} " +
                "limit=${parsed.cross.limitation}",
        )
        assertTrue(parsed.cross.executable)
        broadcastFork(parsed.swapQuote!!)
        // Status for a fork-only deposit: provider has no
        // mainnet deposit, so it must stay non-terminal.
        val status = RelayClient.getStatus(
            parsed.requestId!!, 8453, 42161,
        )
        println("FORK relay status=${status.state} sub=${status.substatus}")
        assertTrue(status.state != LifiStatus.State.DONE)
        Unit
    }

    @Test fun gasZipDepositOnBaseFork() = runBlocking {
        val rpc = RpcClient(forkBase)
        fund(rpc)
        val parsed = GasZipClient.getQuote(
            GasZipClient.QuoteRequest(
                depositChainId = 8453, outboundChainId = 42161,
                depositWei = amount,
                fromAddress = signer.address,
                toAddress = signer.address,
                fromNetwork = "Base", toNetwork = "Arbitrum",
                fromSymbol = "ETH", toSymbol = "ETH",
                originGasUsd = BigDecimal("0.01"),
                depositUsd = BigDecimal("15.7"),
            ),
        )
        println(
            "FORK gaszip exec=${parsed.cross.executable} " +
                "limit=${parsed.cross.limitation}",
        )
        assertTrue(parsed.cross.executable)
        val hash = broadcastFork(parsed.swapQuote!!)
        val status = GasZipClient.getStatus(
            hash, 8453, 42161, signer.address,
        )
        println("FORK gaszip status=${status.state} sub=${status.substatus}")
        assertTrue(status.state != LifiStatus.State.DONE)
        Unit
    }
}
