package com.bawa.wallet.nft

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.RpcClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.math.BigInteger
import java.util.Base64

/**
 * Batch4 metadata enrichment (auditC D5/D6): an item an
 * indexer left unnamed/artless — Routescan ownership-only
 * tiles above all — is enriched from chain: tokenURI
 * (ERC-721) / uri (ERC-1155, {id} substituted) via the
 * existing RPC failover, then the metadata JSON it points
 * at. Metadata is UNTRUSTED: size/depth capped by the house
 * HTTP layer, https/ipfs/ar/data only, private/loopback
 * hosts refused (a tokenURI must not turn the wallet into
 * an SSRF client against the user's LAN), every field
 * length-capped. Failure returns null and the honest
 * placeholder stays — nothing is invented.
 */
object NftEnrichment {

    private const val TOKEN_URI_SELECTOR = "c87b56dd"
    private const val URI_1155_SELECTOR = "0e89341c"
    private const val MAX_FIELD_CHARS = 2_000
    private const val MAX_ATTRIBUTES = 64

    /** Production enricher wired in WalletApplication. */
    suspend fun enrich(chain: Chain, item: NftItem): NftItem? {
        val uri = tokenUri(chain, item) ?: return null
        val metadata = fetchMetadata(uri) ?: return null
        return applyMetadata(item, metadata)
    }

    suspend fun tokenUri(chain: Chain, item: NftItem): String? {
        val tokenId = runCatching { BigInteger(item.tokenId) }.getOrNull()
            ?: return null
        if (tokenId.signum() < 0) return null
        val selector = when {
            item.isErc1155 -> URI_1155_SELECTOR
            item.isErc721 -> TOKEN_URI_SELECTOR
            else -> return null
        }
        val data = "0x$selector${Hex.uintWord(tokenId)}"
        val result = runCatching {
            RpcClient(chain).ethCall(item.contract, data)
        }.getOrNull() ?: return null
        val decoded = decodeAbiString(result) ?: return null
        return substitute1155Id(decoded, tokenId)
    }

    /** ERC-1155 uri template: {id} is the lowercase hex id
     *  zero-padded to 64 chars (EIP-1155). */
    fun substitute1155Id(uri: String, tokenId: BigInteger): String =
        uri.replace(
            "{id}",
            tokenId.toString(16).padStart(64, '0'),
        )

    /** Decode an ABI-encoded string return (offset, length,
     *  bytes), bounded. Also accepts a bare bytes32-ish hex
     *  only when it decodes as printable text. */
    fun decodeAbiString(hex: String): String? {
        val clean = hex.removePrefix("0x").removePrefix("0X")
        if (clean.length < 128 || clean.length % 2 != 0) return null
        if (!clean.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            return null
        }
        val bytes = runCatching { Hex.hexToBytes("0x$clean") }.getOrNull()
            ?: return null
        fun word(offset: Int): BigInteger? {
            if (offset + 32 > bytes.size) return null
            return BigInteger(1, bytes.copyOfRange(offset, offset + 32))
        }
        val dataOffset = word(0)?.toInt() ?: return null
        if (dataOffset < 0 || dataOffset + 32 > bytes.size) return null
        val length = word(dataOffset)?.toInt() ?: return null
        if (length < 0 || length > 8_192) return null
        val start = dataOffset + 32
        if (start + length > bytes.size) return null
        val text = String(
            bytes.copyOfRange(start, start + length), Charsets.UTF_8,
        ).trim()
        return text.takeIf { it.isNotBlank() }
    }

    /** Fetch + parse metadata JSON from a tokenURI. */
    suspend fun fetchMetadata(uri: String): JsonObject? {
        val resolved = metadataUrl(uri) ?: return null
        if (resolved.startsWith("data:", ignoreCase = true)) {
            return parseDataJson(resolved)
        }
        val request = Request.Builder().url(resolved).get()
            .header("Accept", "application/json")
            .header("User-Agent", "BawaWallet/1.0 (Android)")
            .build()
        val element = runCatching {
            // Batch 9: guarded client — a public metadata
            // host must not 302 the fetch onto the LAN.
            NftService.httpJson(
                request,
                com.bawa.wallet.net.HouseHttp.STANDARD_BODY_BYTES,
                "NFT metadata",
                publicHostsOnly = true,
            )
        }.getOrNull() ?: return null
        return element as? JsonObject
    }

    /**
     * The fetchable form of a tokenURI, or null when it must
     * not be fetched: https (http upgraded), ipfs:// and
     * ar:// through gateways, data:application/json inline.
     * Private/loopback/link-local hosts and non-http schemes
     * are refused.
     */
    fun metadataUrl(uri: String): String? {
        val value = uri.trim().takeIf { it.isNotEmpty() } ?: return null
        val lower = value.lowercase()
        if (lower.startsWith("data:application/json")) return value
        val resolved = NftMedia.resolve(value) ?: return null
        // Batch 9: URI-parse, never string-slice. The old
        // slice read https://evil.com:443@127.0.0.1/meta as
        // host evil.com (public) while OkHttp connected to
        // 127.0.0.1; trailing-dot/short/hex/octal spellings
        // of loopback also passed. One shared rule now,
        // userInfo refused.
        if (!com.bawa.wallet.net.PublicHostPolicy
                .isPublicHttpsUrl(resolved, allowIpLiteral = true)
        ) {
            return null
        }
        return resolved
    }

    /** Pure SSRF guard (batch 9: shared PublicHostPolicy):
     *  no localhost/private names, no private/reserved or
     *  non-canonical IP spellings, no bare single labels. */
    fun isPublicHost(host: String): Boolean =
        com.bawa.wallet.net.PublicHostPolicy
            .isPublicHost(host, allowIpLiteral = true)

    /** data:application/json[;base64],<payload> bounded. */
    fun parseDataJson(uri: String): JsonObject? {
        val comma = uri.indexOf(',')
        if (comma < 0) return null
        val header = uri.substring(0, comma).lowercase()
        val payload = uri.substring(comma + 1)
        if (payload.length > 512 * 1024) return null
        val text = if (";base64" in header) {
            runCatching {
                String(Base64.getDecoder().decode(payload), Charsets.UTF_8)
            }.getOrNull() ?: return null
        } else {
            runCatching {
                java.net.URLDecoder.decode(payload, "UTF-8")
            }.getOrNull() ?: payload
        }
        return runCatching {
            Json { ignoreUnknownKeys = true }
                .parseToJsonElement(text).jsonObject
        }.getOrNull()
    }

    /** Apply parsed metadata to an item: only missing
     *  fields fill, everything length-capped, image through
     *  the same media resolution as indexer art. */
    fun applyMetadata(item: NftItem, metadata: JsonObject): NftItem? {
        fun field(vararg names: String): String? =
            names.firstNotNullOfOrNull {
                metadata[it]?.jsonPrimitive?.contentOrNull
                    ?.trim()?.takeIf { v -> v.isNotBlank() }
                    ?.take(MAX_FIELD_CHARS)
            }
        val name = field("name")
        val image = NftMedia.resolve(field("image", "image_url", "imageUrl"))
        if (name == null && image == null) return null
        val attributes = (metadata["attributes"] as? JsonArray)
            ?.mapNotNull { attr ->
                val a = attr as? JsonObject ?: return@mapNotNull null
                val trait = a["trait_type"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() }?.take(200)
                    ?: return@mapNotNull null
                NftAttribute(
                    trait,
                    (a["value"]?.jsonPrimitive?.contentOrNull ?: "")
                        .take(500),
                )
            }?.take(MAX_ATTRIBUTES) ?: emptyList()
        return item.copy(
            name = item.name?.takeIf { it.isNotBlank() } ?: name,
            imageUrl = item.imageUrl?.takeIf { it.isNotBlank() } ?: image,
            description = item.description?.takeIf { it.isNotBlank() }
                ?: field("description"),
            attributes = item.attributes.ifEmpty { attributes },
            animationUrl = item.animationUrl
                ?: NftMedia.resolve(field("animation_url")),
        )
    }
}
