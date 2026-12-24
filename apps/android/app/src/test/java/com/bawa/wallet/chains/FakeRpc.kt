package com.bawa.wallet.chains

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.util.concurrent.CopyOnWriteArrayList

/**
 * In-memory JSON-RPC endpoint double for RpcClient tests: an
 * OkHttp application interceptor records every request (url +
 * method + params, in order) and answers from [handler], which
 * returns the JSON-RPC "result" element or throws to simulate
 * an endpoint failure. No network is touched.
 */
class FakeRpc {
    data class Recorded(val url: String, val method: String, val params: JsonArray)

    val requests = CopyOnWriteArrayList<Recorded>()

    @Volatile
    var handler: (Recorded) -> JsonElement = { throw RpcException("FakeRpc: no handler set") }

    /**
     * F5 (DL-051): raw HTTP escape hatch — when set, the
     * interceptor answers with this (status, body) verbatim
     * instead of wrapping [handler]'s result, so tests can
     * drive HTTP errors, JSON-RPC error members, explicit
     * "error": null and missing-result bodies offline.
     */
    @Volatile
    var rawResponse: ((Recorded) -> Pair<Int, String>)? = null

    fun client(rpcChain: Chain): RpcClient {
        val http = OkHttpClient.Builder()
            .addInterceptor(object : Interceptor {
                override fun intercept(chain: Interceptor.Chain): Response {
                    val request = chain.request()
                    val buffer = okio.Buffer()
                    request.body?.writeTo(buffer)
                    val parsed = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
                    val recorded = Recorded(
                        url = request.url.toString(),
                        method = parsed["method"]!!.jsonPrimitive.content,
                        params = parsed["params"]?.jsonArray ?: JsonArray(emptyList()),
                    )
                    requests += recorded
                    rawResponse?.let { raw ->
                        val (code, text) = raw(recorded)
                        return Response.Builder()
                            .request(request)
                            .protocol(Protocol.HTTP_1_1)
                            .code(code)
                            .message("raw")
                            .body(text.toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                    val result = handler(recorded)
                    val body = buildJsonObject {
                        put("jsonrpc", "2.0")
                        put("id", 1)
                        put("result", result)
                    }
                    return Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(
                            Json.encodeToString(JsonObject.serializer(), body)
                                .toResponseBody("application/json".toMediaType()),
                        )
                        .build()
                }
            })
            .build()
        return RpcClient(rpcChain, http)
    }

    fun requestsTo(url: String, method: String? = null): List<Recorded> =
        requests.filter { it.url == url && (method == null || it.method == method) }
}
