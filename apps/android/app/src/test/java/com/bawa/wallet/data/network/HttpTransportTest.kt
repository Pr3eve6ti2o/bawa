package com.bawa.wallet.data.network

import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** HttpTransport (L-19): 2xx text, User-Agent, 1 MiB body cap, 30 s call timeout. No network is touched: the OkHttp client answers from an interceptor. */
class HttpTransportTest {

    private class FakeTransport(private val result: HttpResult) : HttpTransport {
        override suspend fun get(url: String): HttpResult = result
        override suspend fun postJson(url: String, body: String): HttpResult = result
    }

    @Test
    fun getTextAcceptsAny2xx() = runBlocking {
        assertEquals("created", FakeTransport(HttpResult.Response(201, "created")).getText("https://x.example"))
        assertEquals("", FakeTransport(HttpResult.Response(204, "")).getText("https://x.example"))
        assertEquals("ok", FakeTransport(HttpResult.Response(200, "ok")).getText("https://x.example"))
    }

    @Test
    fun getTextRejectsNon2xxAsHttpStatusException() = runBlocking {
        try {
            FakeTransport(HttpResult.Response(404, "missing")).getText("https://x.example")
            fail("expected HttpStatusException")
        } catch (e: HttpStatusException) {
            assertEquals(404, e.statusCode)
        }
        try {
            FakeTransport(HttpResult.Response(500, "boom")).postJsonText("https://x.example", "{}")
            fail("expected HttpStatusException")
        } catch (e: HttpStatusException) {
            assertEquals(500, e.statusCode)
        }
    }

    @Test
    fun getTextFailureBecomesIOException() = runBlocking {
        try {
            FakeTransport(HttpResult.Failure("dns down")).getText("https://x.example")
            fail("expected IOException")
        } catch (e: IOException) {
            assertEquals("dns down", e.message)
        }
    }

    private fun clientAnswering(body: String, code: Int = 200): Pair<OkHttpClient, MutableList<Request>> {
        val seen = mutableListOf<Request>()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                seen += chain.request()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
        return client to seen
    }

    @Test
    fun getSendsUserAgent() = runBlocking {
        val (client, seen) = clientAnswering("{}")
        val result = OkHttpHttpTransport(client).get("https://x.example")
        assertTrue(result is HttpResult.Response)
        assertEquals(OkHttpHttpTransport.USER_AGENT, seen.single().header("User-Agent"))
    }

    // 1D-F20: the User-Agent carries the app version from
    // BuildConfig.VERSION_NAME (the versionName in
    // build.gradle.kts), not a hardcoded literal.
    @Test
    fun userAgentDerivesFromBuildConfigVersion() {
        assertEquals(
            "BawaWallet/${com.bawa.wallet.BuildConfig.VERSION_NAME} (Android)",
            OkHttpHttpTransport.USER_AGENT
        )
    }

    @Test
    fun getRejectsOversizeBody() = runBlocking {
        val (client, _) = clientAnswering("x".repeat(2 * 1024 * 1024))
        val result = OkHttpHttpTransport(client).get("https://x.example")
        assertTrue(result is HttpResult.Failure)
        assertTrue((result as HttpResult.Failure).message.contains("exceeds"))
    }

    @Test
    fun getAcceptsBodyAtCap() = runBlocking {
        val body = "x".repeat(1024 * 1024)
        val (client, _) = clientAnswering(body)
        val result = OkHttpHttpTransport(client).get("https://x.example")
        assertTrue(result is HttpResult.Response)
        assertEquals(body, (result as HttpResult.Response).body)
    }

    @Test
    fun defaultClientHasThirtySecondCallTimeout() {
        assertEquals(30_000, OkHttpHttpTransport.defaultClient().callTimeoutMillis)
    }
}
