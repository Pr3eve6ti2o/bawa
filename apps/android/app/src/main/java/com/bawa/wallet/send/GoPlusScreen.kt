package com.bawa.wallet.send

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.Request

/**
 * DEEP-FIX (DL-175): the one GoPlus fetch + envelope walk,
 * shared by [TokenScreen] and [AddressScreen]. The two
 * screens used to carry near-identical copies (client,
 * timeouts, envelope walk, UNAVAILABLE mapping, and a private
 * `max` each) — a fix to the walk had to be made twice,
 * identically, and could silently drift. The per-screen
 * verdict mappings ([TokenScreen.evaluate],
 * [AddressScreen.evaluate]) stay in their own files; this
 * object owns only getting the entry out of the envelope.
 *
 * Failure semantics are exactly the screens' own: any
 * network, HTTP or envelope failure degrades to UNAVAILABLE
 * with the B17 failure taxonomy attached — never a false SAFE.
 */
internal object GoPlusScreen {

    private val json = Json { ignoreUnknownKeys = true }
    private val http = com.bawa.wallet.net.HouseHttp.client(8, 12)

    sealed interface Fetch {
        data class Entry(val entry: JsonObject) : Fetch
        data class Unavailable(val result: ScreenResult) : Fetch
    }

    private fun unavailable(flags: List<String>, failure: FailureKind) =
        Fetch.Unavailable(ScreenResult(ScreenLevel.UNAVAILABLE, flags, failure))

    suspend fun fetchEntry(url: String, resultKey: String, notIndexedMessage: String): Fetch =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder().url(url).get().build()
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext unavailable(
                            listOf("screen unavailable"),
                            FailureTaxonomy.classifyHttp(response.code),
                        )
                    }
                    val text = com.bawa.wallet.net.HouseHttp.cappedBodyText(
                        response.body,
                        com.bawa.wallet.net.HouseHttp.SMALL_BODY_BYTES,
                    ) ?: return@withContext unavailable(
                        listOf("screen unavailable"),
                        FailureTaxonomy.classifyUnusableResult(),
                    )
                    val root = json.parseToJsonElement(text).jsonObject
                    val result = root["result"]?.jsonObject ?: return@withContext unavailable(
                        listOf(notIndexedMessage),
                        FailureTaxonomy.classifyUnusableResult(),
                    )
                    val entry = result[resultKey]?.jsonObject ?: return@withContext unavailable(
                        listOf(notIndexedMessage),
                        FailureTaxonomy.classifyUnusableResult(),
                    )
                    Fetch.Entry(entry)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e // DEEP-FIX (DL-036): cancellation is not a failure — rethrow it.
            } catch (e: Exception) {
                unavailable(
                    listOf("screen unavailable"),
                    FailureTaxonomy.classifyError(e),
                )
            }
        }
}

/** The one ScreenLevel max (DL-175: both screens had a copy). */
internal fun maxScreenLevel(a: ScreenLevel, b: ScreenLevel): ScreenLevel =
    if (a.ordinal >= b.ordinal) a else b
