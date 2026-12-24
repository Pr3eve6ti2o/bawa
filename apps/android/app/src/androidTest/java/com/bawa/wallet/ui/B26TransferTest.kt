package com.bawa.wallet.ui

import com.bawa.wallet.engine.SeedMaterial

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.nft.NftTransfer
import com.bawa.wallet.send.SendService
import com.bawa.wallet.send.WalletCoreSigner
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/**
 * B26 transfer proof: an ERC-721 (Bored Ape Yacht Club on an
 * Ethereum-mainnet fork, port 8546) is moved INTO the test wallet
 * by impersonating its current owner (test setup only), then the
 * wallet sends it onward through the production SendService
 * pipeline — simulation, signing, post-sign verification,
 * broadcast — and ownership is asserted on-chain after each hop.
 */
class B26TransferTest {

    private val forkUrl = "http://10.0.2.2:8546"
    // All-lowercase: the wallet's EIP-55 validation (correctly)
    // rejects a mixed-case address whose checksum casing is wrong.
    private val bayc = "0xbc4ca0eda7647a8ab7c2061c2e118a18a936f13d"
    private val wallet = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"

    // A fresh, codeless address. The famous test addresses (the
    // wallet's own and Anvil #0) carry 23 bytes of code on real
    // mainnet — an EIP-7702 delegation designator — so
    // safeTransferFrom's receiver check reverts into them on a
    // mainnet fork. The production recipient must be a plain EOA.
    private val recipient = "0x1234567890AbcdEF1234567890aBcdef12345678"
    private val mnemonic = List(23) { "abandon" }.joinToString(" ") + " art"
    private val http = OkHttpClient()
    private val json = Json { ignoreUnknownKeys = true }

    private fun rpc(method: String, params: String): String {
        val body = """{"jsonrpc":"2.0","id":1,"method":"$method","params":$params}"""
            .toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url(forkUrl).post(body).build()
        http.newCall(request).execute().use { response ->
            val text = response.body!!.string()
            val root = json.parseToJsonElement(text).jsonObject
            root["error"]?.let { throw IllegalStateException("$method error: $it") }
            return root["result"]!!.jsonPrimitive.content
        }
    }

    private fun ownerOf(tokenId: String): String {
        val data = "0x6352211e" + BigInteger(tokenId).toString(16).padStart(64, '0')
        val result = rpc(
            "eth_call",
            """[{"to":"$bayc","data":"$data"},"latest"]""",
        )
        return "0x" + result.takeLast(40)
    }

    @Test
    fun erc721TransferThroughProductionPipeline() = runBlocking {
        val tokenId = "0"
        val owner = ownerOf(tokenId)
        assertTrue("BAYC #0 should have an owner", owner.length == 42)

        // Setup (impersonation): current owner -> test wallet.
        // Plain transferFrom for the setup hop: safeTransferFrom's
        // receiver check reverts into the wallet's mainnet
        // delegation designator (see recipient note above). The
        // production hop below uses safeTransferFrom as shipped.
        rpc("anvil_setBalance", """["$owner","0xDE0B6B3A7640000"]""")
        rpc("anvil_impersonateAccount", """["$owner"]""")
        val setupData = "0x23b872dd" + Hex.bytesToHex(
            NftTransfer.safeTransferFromData(owner, wallet, tokenId),
        ).removePrefix("0x42842e0e")
        rpc(
            "eth_sendTransaction",
            """[{"from":"$owner","to":"$bayc","data":"$setupData","value":"0x0"}]""",
        )
        rpc("anvil_stopImpersonatingAccount", """["$owner"]""")
        assertEquals(wallet.lowercase(), ownerOf(tokenId).lowercase())

        // The wallet's own transfer, through the production pipeline.
        rpc("anvil_setBalance", """["$wallet","0xDE0B6B3A7640000"]""")
        val forkChain = Chain(
            chainId = 1, name = "Ethereum (fork)", nativeSymbol = "ETH",
            rpcUrls = listOf(forkUrl), blockscoutBase = "", explorerBase = "",
        )
        val service = SendService()
        val data = NftTransfer.safeTransferFromData(wallet, recipient, tokenId)
        val intent = service.prepare(forkChain, wallet, bayc, BigInteger.ZERO, data)
        val hash = service.execute(forkChain, intent, WalletCoreSigner(SeedMaterial(mnemonic), 0))
        assertTrue(hash.startsWith("0x") && hash.length == 66)
        assertEquals(recipient.lowercase(), ownerOf(tokenId).lowercase())
        println("B26 transfer tx: $hash")
    }
}
