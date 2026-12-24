package com.bawa.wallet.nonevm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * DEEP-FIX (DL-164): the Solana airdrop helper lives in the
 * TEST tree — it is a devnet/local-validator funding tool,
 * not a production capability, and shipping it on the
 * production SolService presented it as one. It speaks the
 * same JSON-RPC the service's private rpc() did, directly.
 */
object SolTestAirdrop {

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun requestAirdrop(rpcUrl: String, address: String, lamports: Long): String =
        withContext(Dispatchers.IO) {
            val body = """{"jsonrpc":"2.0","id":1,"method":"requestAirdrop","params":["$address",$lamports]}"""
            val request = Request.Builder()
                .url(rpcUrl)
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                val root = Json.parseToJsonElement(text).jsonObject
                root["error"]?.let { throw IllegalStateException("airdrop failed: $it") }
                root["result"]?.jsonPrimitive?.content
                    ?: throw IllegalStateException("airdrop: no result in $text")
            }
        }
}
