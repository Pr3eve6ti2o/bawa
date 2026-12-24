package com.bawa.wallet.nft

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.math.BigInteger
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** One NFT attribute from token metadata. */
data class NftAttribute(val traitType: String, val value: String)

/** One NFT instance held by an address (B26). */
data class NftItem(
    val chainId: Long,
    val contract: String,
    val tokenId: String,
    val name: String?,
    val imageUrl: String?,
    val collectionName: String?,
    val collectionSymbol: String?,
    val tokenType: String?,
    val description: String?,
    val attributes: List<NftAttribute>,
    /** G20: animation_url (Blockscout item top-level, or the
     *  metadata field) — used as a poster badge only; playback
     *  is not built (no Media3 in the dependency set). */
    val animationUrl: String? = null,
    /** BUGFIX B2 (CORE-315): copies held, for ERC-1155 items
     *  (Blockscout's item "value"). Null when the indexer did
     *  not state it — the transfer preflight re-reads
     *  balanceOf on-chain either way, never trusts this. */
    val amount: String? = null,
    /** DR-06: which indexer leg produced this item. The
     *  fully-unindexed spam signal may only fire on a leg
     *  that publishes item metadata (Blockscout): Routescan
     *  is ownership-only (name/image/description are always
     *  absent by design) and OpenSea never states a
     *  collection symbol, so metadata absence on those legs
     *  is the leg's normal shape, not a spam signal. Null =
     *  provenance unknown (legacy snapshot / fixture) — also
     *  never enough to segregate on absence alone. */
    val source: NftLeg? = null,
) {
    /** Short contract form for naming (first 6 + last 4,
     *  the AddressFormat.preview shape at list size). */
    val shortContract: String
        get() = contract.trim().let {
            if (it.length <= 13) it else "${it.take(6)}…${it.takeLast(4)}"
        }

    /** Display name: metadata name, else "Collection #id".
     *  DR-06 naming (batch12): the Routescan ERC-1155
     *  endpoint states no collection name/symbol at all
     *  (live-verified 17 Dec 2026: items carry only
     *  chainId/tokenAddress/tokenId/balance; the 721
     *  endpoint does state both), so every such tile read
     *  the identical "Collectible #<id-tail>" and two
     *  collections were indistinguishable. An unnamed
     *  Routescan item is named by its contract instead —
     *  honest identification, no invented collection name
     *  in the data (collectionName stays null, so search,
     *  grouping and the spam signal see the real shape).
     *  Other legs keep "Collectible #id": there, absence
     *  is the unindexed shape, not the leg's normal one. */
    val displayName: String
        get() = name?.takeIf { it.isNotBlank() }
            // DL-145: a blank-but-non-null collection name
            // produced a leading-space " #<id>".
            ?: run {
                val collection = collectionName?.takeIf { it.isNotBlank() }
                    ?: collectionSymbol?.takeIf { it.isNotBlank() }
                when {
                    collection != null -> "$collection #$shortId"
                    source == NftLeg.ROUTESCAN ->
                        "Collectible $shortContract #$shortId"
                    else -> "Collectible #$shortId"
                }
            }

    /** Token IDs can be 70+ digits; show the tail in lists. */
    val shortId: String
        get() = if (tokenId.length > 10) "…" + tokenId.takeLast(8) else tokenId

    val isErc721: Boolean get() = tokenType.equals("ERC-721", ignoreCase = true)

    val isErc1155: Boolean get() = tokenType.equals("ERC-1155", ignoreCase = true)

    /** Sendable in-app: ERC-721, or ERC-1155 (BUGFIX B2). */
    val isSendable: Boolean get() = isErc721 || isErc1155
}

/** A collection (one token contract) with its held instances. */
data class NftCollection(
    val contract: String,
    val name: String?,
    val symbol: String?,
    val tokenType: String?,
    val items: List<NftItem>,
    // AUD-079: the chain this collection lives on. Grouping
    // keyed on the contract address alone merged the same
    // address on two chains into one "collection" — the
    // chain is part of a collection's identity.
    val chainId: Long,
)

/** Media URL resolution: ipfs:// URIs go through a public gateway,
 *  everything else passes through unchanged. */
object NftMedia {
    private const val GATEWAY = "https://ipfs.io/ipfs/"
    private const val ARWEAVE_GATEWAY = "https://arweave.net/"
    /** Batch4: IPFS gateway rotation order. A single gateway
     *  was a dead end (auditC D6): ipfs.io down/slow meant
     *  every ipfs tile failed. Rotation is attempted by the
     *  tile on Coil error, at most these three. */
    val IPFS_GATEWAYS = listOf(
        "https://ipfs.io/ipfs/",
        "https://dweb.link/ipfs/",
        "https://gateway.pinata.cloud/ipfs/",
    )

    fun resolve(raw: String?): String? {
        val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        // DEEP-FIX (DL-146): scheme matching is
        // case-insensitive, ar:// resolves through the
        // Arweave gateway like ipfs:// does through its own,
        // and the gateway path is percent-encoded per segment
        // (spaces and friends used to reach Coil raw and fail
        // as a load error instead of resolving).
        val lower = value.lowercase()
        if (lower.startsWith("ipfs://")) {
            val path = value.substring("ipfs://".length)
                .removePrefix("ipfs/").removePrefix("IPFS/")
            return GATEWAY + encodePath(path)
        }
        if (lower.startsWith("ar://")) {
            return ARWEAVE_GATEWAY + encodePath(value.substring("ar://".length))
        }
        // Batch4: http:// art always failed (cleartext off)
        // with no upgrade attempt (3/44 sampled live). The
        // https form of the same host/path is tried; if the
        // host has no TLS the tile fallback shows, honestly.
        val candidate = if (lower.startsWith("http://")) {
            "https://" + value.substring("http://".length)
        } else {
            value
        }
        // Batch 9: artwork URLs are untrusted (indexer /
        // metadata supplied) and auto-load in the gallery.
        // Only https on a public host resolves — file://,
        // content:// and LAN/loopback art (any IP spelling)
        // return null and the honest fallback tile shows.
        // Bounded raster data: URIs keep their in-app decode
        // path (NftMediaPolicy); SVG/HTML data never does.
        if (candidate.startsWith("data:", ignoreCase = true)) {
            return candidate.takeIf {
                NftMediaPolicy.isBoundedRasterDataUri(it)
            }
        }
        return candidate.takeIf {
            com.bawa.wallet.net.PublicHostPolicy
                .isPublicHttpsUrl(it, allowIpLiteral = true)
        }
    }

    /** Batch4: ordered load attempts for one artwork URL —
     *  the resolved primary, then IPFS gateway rotations
     *  when the URL is ipfs-shaped (raw ipfs:// or any known
     *  gateway host). Non-IPFS URLs get exactly one attempt:
     *  no host guessing. */
    fun fallbackUrls(raw: String?): List<String> {
        val primary = resolve(raw) ?: return emptyList()
        val ipfsPath = ipfsPathOf(raw) ?: ipfsPathOf(primary) ?: return listOf(primary)
        val rotations = IPFS_GATEWAYS.map { it + encodePath(ipfsPath) }
        return (listOf(primary) + rotations).distinct()
    }

    /** The CID/path inside an ipfs:// URI or a known gateway
     *  URL, else null. Path segments are returned decoded
     *  only for %20 so re-encoding is stable. */
    fun ipfsPathOf(raw: String?): String? {
        val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val lower = value.lowercase()
        if (lower.startsWith("ipfs://")) {
            return value.substring("ipfs://".length)
                .removePrefix("ipfs/").removePrefix("IPFS/")
                .replace("%20", " ").takeIf { it.isNotBlank() }
        }
        for (gateway in IPFS_GATEWAYS) {
            if (lower.startsWith(gateway)) {
                return value.substring(gateway.length)
                    .replace("%20", " ").takeIf { it.isNotBlank() }
            }
        }
        return null
    }

    private fun encodePath(path: String): String =
        path.split('/').joinToString("/") { segment ->
            java.net.URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }
}

/** Collectible transfer calldata (ERC-721 + ERC-1155, BUGFIX B2). */
object NftTransfer {
    private const val SELECTOR = "42842e0e"
    // safeTransferFrom(address,address,uint256,uint256,bytes)
    private const val SELECTOR_1155 = "f242432a"
    // balanceOf(address,uint256)
    private const val BALANCE_OF_1155 = "00fdd58e"

    fun safeTransferFromData(from: String, to: String, tokenId: String): ByteArray {
        val id = try {
            BigInteger(tokenId)
        } catch (e: NumberFormatException) {
            throw IllegalArgumentException("Token ID is not numeric")
        }
        require(id.signum() >= 0) { "Token ID must not be negative" }
        fun word(address: String): String {
            // AUD-078: a longer-than-20-byte address passed
            // through unpadded (padStart no-ops) and produced
            // malformed calldata; the tokenId above is
            // validated, the addresses now are too.
            val clean = address.removePrefix("0x").lowercase()
            require(clean.length == 40 && clean.all { it in '0'..'9' || it in 'a'..'f' }) {
                "Not a 20-byte hex address: $address"
            }
            return clean.padStart(64, '0')
        }
        val idWord = id.toString(16).padStart(64, '0')
        return Hex.hexToBytes("0x$SELECTOR${word(from)}${word(to)}$idWord")
    }

    private fun addressWord(address: String): String {
        val clean = address.removePrefix("0x").lowercase()
        require(clean.length == 40 && clean.all { it in '0'..'9' || it in 'a'..'f' }) {
            "Not a 20-byte hex address: $address"
        }
        return clean.padStart(64, '0')
    }

    private fun uintWord(value: BigInteger): String {
        require(value.signum() >= 0) { "Value must not be negative" }
        val hex = value.toString(16)
        require(hex.length <= 64) { "Value does not fit in 32 bytes" }
        return hex.padStart(64, '0')
    }

    private fun tokenIdWord(tokenId: String): String {
        val id = try {
            BigInteger(tokenId)
        } catch (e: NumberFormatException) {
            throw IllegalArgumentException("Token ID is not numeric")
        }
        return uintWord(id)
    }

    /**
     * BUGFIX B2 (CORE-315): ERC-1155
     * safeTransferFrom(from, to, id, amount, "") — the data
     * argument is empty bytes (offset word + zero length).
     * Amount must be at least 1: a zero-copy transfer moves
     * nothing and would only burn the fee.
     */
    fun safeTransferFrom1155Data(
        from: String,
        to: String,
        tokenId: String,
        amount: BigInteger,
    ): ByteArray {
        require(amount.signum() > 0) { "Amount must be at least 1" }
        // Head: from, to, id, amount, offset-to-bytes (5 words
        // = 160). Tail: length 0.
        return Hex.hexToBytes(
            "0x$SELECTOR_1155${addressWord(from)}${addressWord(to)}" +
                "${tokenIdWord(tokenId)}${uintWord(amount)}" +
                "${uintWord(BigInteger.valueOf(160))}${uintWord(BigInteger.ZERO)}",
        )
    }

    /** ERC-1155 balanceOf(owner, id) calldata for the preflight. */
    fun balanceOf1155Data(owner: String, tokenId: String): ByteArray =
        Hex.hexToBytes("0x$BALANCE_OF_1155${addressWord(owner)}${tokenIdWord(tokenId)}")

    /** The one calldata builder both standards share, by item type. */
    fun transferData(
        item: NftItem,
        from: String,
        to: String,
        amount: BigInteger,
    ): ByteArray = when {
        item.isErc721 -> safeTransferFromData(from, to, item.tokenId)
        item.isErc1155 -> safeTransferFrom1155Data(from, to, item.tokenId, amount)
        else -> throw IllegalArgumentException(
            "Sending ${item.tokenType ?: "this type of"} collectibles " +
                "isn't supported — viewing only.",
        )
    }
}

/**
 * NFT reads (B26): Blockscout v2's per-address NFT instance list —
 * keyless, on the chains that run a Blockscout instance (the same
 * availability rule as history). Pagination follows
 * next_page_params, capped so a whale wallet cannot page forever.
 */
/** AUD-026: one gallery fetch — the items plus whether the
 *  page cap cut the listing short. A truncated gallery must
 *  never be presented as the complete set. */
data class NftGallery(
    val items: List<NftItem>,
    val truncated: Boolean,
)

/** RETEST10H NFT route fix: an HTTP failure with its status
 *  code (and any provider-stated retry delay) attached, so
 *  retry/rotation/backoff decisions read facts, not message
 *  substrings. Message keeps the old "… HTTP <code>" shape. */
class NftHttpException(
    val code: Int,
    val retryAfterMs: Long? = null,
    message: String,
) : IllegalStateException(message)

/** RETEST10H: the chain honestly cannot be checked (no route,
 *  or the provider rejected the chain slug with 400) — an
 *  unavailable state, never an error state. */
open class NftUnavailableException(message: String) : IllegalStateException(message)

/** DR-03: the OpenSea instant-key mint is rate-limited and
 *  cooling down (persisted across process restarts). A chain
 *  whose only leg needs a mint is honestly UNAVAILABLE until
 *  [untilMs] — not an error, and never a reason to re-hammer
 *  the mint endpoint. Carries no key material. */
class NftMintCooldownException(val untilMs: Long) :
    NftUnavailableException("Collectibles aren't available yet — key mint cooling down.")

/** One indexer leg a chain's gallery can be read through. */
enum class NftLeg { BLOCKSCOUT, OPENSEA, ROUTESCAN, SOLANA_DAS, MAGIC_EDEN }

/** Batch4 (auditC D4): an indexer answered HTTP 200 with a
 *  shape this app cannot read (items key missing / wrong
 *  type / error envelope). That is a leg FAILURE, never a
 *  complete empty gallery — a shape change must not read
 *  as "you own nothing" and get cached as such. */
class NftShapeException(message: String) : IllegalStateException(message)

/** One parsed page: kept items plus how many entries were
 *  dropped as unidentifiable (null token/contract/id).
 *  Dropped entries make the gallery truncated, not silent. */
data class NftPage(val items: List<NftItem>, val dropped: Int = 0)

class NftService(
    // LAUNCH: OpenSea instant-key leg for chains whose
    // Blockscout instance is Cloudflare-challenged
    // (Base/Arbitrum/Polygon) or absent (BNB). Key is
    // minted lazily per device, stored in prefs, rotated
    // on 401; any failure degrades to the next leg or the
    // honest error state — never an open raw error.
    // Address disclosure to api.opensea.io and
    // api.routescan.io is in DataRecipientsPolicy.
    // RETEST10H: the stored value is "<key>|<mintedAtMs>"
    // so expiry is known without a second pref; a legacy
    // plain key is migrated on first sight (mintedAt = now,
    // reactive 401 rotation still covers real expiry).
    // Clearing the dead key writes "" through the same seam.
    private val openSeaKey: () -> String? = { null },
    private val saveOpenSeaKey: (String) -> Unit = {},
    // DR-03: mint-cooldown persistence seams. The stored
    // value is a bare epoch-ms deadline — no key material —
    // so it lives in plain prefs beside (not inside) the
    // sealed key. Defaults keep fixtures memory-only.
    private val loadMintCooldownUntilMs: () -> Long = { 0L },
    private val saveMintCooldownUntilMs: (Long) -> Unit = {},
    private val openSeaGet: suspend (String, String) -> JsonObject = ::defaultOpenSeaGet,
    private val mintOpenSeaKey: suspend () -> String = ::defaultMintOpenSeaKey,
    private val routescanGet: suspend (String) -> JsonObject = ::defaultRoutescanGet,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val sleepMs: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) },
    // DR-04 test seam: production always uses the const;
    // fixtures shrink the deadline so weighted-budget
    // behaviour is provable without 25s of real delay.
    private val chainDeadlineMs: Long = CHAIN_DEADLINE_MS,
    // Batch4 slug discovery seams. Null discovery = bundled
    // fallback slugs only (fixtures stay offline); production
    // wiring passes the keyless GET /api/v2/chains reader and
    // prefs cache ("<atMs>|slug,slug"). No key is ever sent
    // to the discovery endpoint.
    private val slugDiscovery: (suspend () -> Set<String>)? = null,
    private val loadSlugCache: () -> String? = { null },
    private val saveSlugCache: (String) -> Unit = {},
    // Batch4 Solana legs (keyless DAS + Magic Eden). Defaults
    // are the production readers; fixtures inject fakes.
    private val dasPost: suspend (String) -> JsonObject = ::defaultDasPost,
    private val magicEdenGet: suspend (String) -> JsonElement = ::defaultMagicEdenGet,
    // Batch4 metadata enrichment for ownership-only /
    // metadata-less EVM items (tokenURI/uri -> metadata JSON).
    // Null = disabled (fixtures); production wiring passes
    // NftEnrichment.enrich. Results cache 30d via the seams
    // below (keyed chain:contract:token, public metadata
    // only — name/image/description/collection).
    private val metadataEnricher: (suspend (Chain, NftItem) -> NftItem?)? = null,
    private val loadEnrichCache: () -> String? = { null },
    private val saveEnrichCache: (String) -> Unit = {},
    // Last so trailing-lambda test fixtures bind here.
    private val getJson: suspend (String) -> JsonObject = ::defaultGetJson,
) {
    // RETEST10H key manager: one mint at a time however many
    // chains ask (four concurrent mints used to race and burn
    // the per-IP hourly mint budget), at most 2 OpenSea reads
    // in flight, Routescan paced to its 2 rps free tier.
    private val keyMutex = kotlinx.coroutines.sync.Mutex()
    private val openSeaGate = kotlinx.coroutines.sync.Semaphore(MAX_OPENSEA_CONCURRENT)
    private val routescanMutex = kotlinx.coroutines.sync.Mutex()
    private var routescanLastAtMs = 0L
    // DR-03: seeded from prefs so a rate-limited user who
    // restarts the app does not re-hammer the mint endpoint.
    @Volatile private var mintCooldownUntilMs: Long =
        runCatching { loadMintCooldownUntilMs() }.getOrDefault(0L)

    // Batch4: effective OpenSea slugs — persisted discovery
    // cache when present, else the bundled measured list.
    // Discovery refreshes at most weekly, single-flight.
    private val slugMutex = kotlinx.coroutines.sync.Mutex()
    @Volatile private var effectiveSlugs: Map<Long, String> = run {
        val cached = runCatching { loadSlugCache() }.getOrNull()
        parseSlugCache(cached)?.second ?: OPENSEA_SLUGS
    }
    @Volatile private var slugCacheAtMs: Long =
        runCatching { parseSlugCache(loadSlugCache())?.first }.getOrNull() ?: 0L

    /** The slugs routing currently uses (discovery-refreshed). */
    fun currentSlugs(): Map<Long, String> = effectiveSlugs

    /** Mint-cooldown deadline for Retry labelling, 0 = none. */
    fun mintCooldownUntil(): Long = mintCooldownUntilMs

    /**
     * Batch4: refresh OpenSea slugs from the keyless
     * GET /api/v2/chains (200, no key, measured 0.67-0.87s
     * 18 Dec 2026) when the cache is older than
     * [SLUG_CACHE_TTL_MS]. Candidate slugs are enabled ONLY
     * when listed — never guessed; a slug that disappears
     * (abstract, absent 18 Dec) drops its route to honest
     * unavailable. A failed/garbage discovery keeps the
     * previous set: routes never vanish on a bad read.
     */
    suspend fun refreshSlugs() {
        val discover = slugDiscovery ?: return
        if (slugCacheAtMs > 0 &&
            com.bawa.wallet.prices.ChangeCache.isFresh(
                slugCacheAtMs, nowMs(), SLUG_CACHE_TTL_MS,
            )
        ) {
            return
        }
        slugMutex.withLock {
            if (slugCacheAtMs > 0 &&
                com.bawa.wallet.prices.ChangeCache.isFresh(
                    slugCacheAtMs, nowMs(), SLUG_CACHE_TTL_MS,
                )
            ) {
                return
            }
            val listed = runCatching {
                withTimeoutOrNull(SLUG_DISCOVERY_BUDGET_MS) { discover() }
            }.getOrNull() ?: return
            val enabled = slugsFromListed(listed) ?: return
            effectiveSlugs = enabled
            slugCacheAtMs = nowMs()
            runCatching {
                saveSlugCache(
                    "$slugCacheAtMs|" + enabled.values.sorted().joinToString(","),
                )
            }
        }
    }

    /** Batch4 mint pre-warm: mint once off the gallery path
     *  (single-flight with the legs) so segment entry rarely
     *  waits on it. Failure/cooldown is silent here — the
     *  legs label it honestly when they run. Never rotates
     *  on 403, never mints inside a cooldown. */
    suspend fun prewarmOpenSeaKey() {
        runCatching { ensureOpenSeaKey() }
    }

    /**
     * Marketplace listings read (connect3h NFT marketplace):
     * one OpenSea API GET through the SAME per-device
     * instant-key manager as the gallery leg — single-flight
     * mint, 2-concurrent gate, 429 backoff, 401 rotate once,
     * 403 mint-cooldown. No second key path, no embedded key.
     * [path] is an api.opensea.io path starting "/api/v2/".
     */
    suspend fun openSeaJson(path: String): JsonObject {
        require(path.startsWith("/api/v2/")) { "OpenSea path" }
        var key = ensureOpenSeaKey()
        var rotated = false
        while (true) {
            try {
                return openSeaRead("https://api.opensea.io$path", key)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                when (httpCode(e)) {
                    403 -> {
                        if (nowMs() >= mintCooldownUntilMs) {
                            setMintCooldown(nowMs() + MINT_COOLDOWN_MS)
                        }
                        throw e
                    }
                    401 -> {
                        if (rotated) throw e
                        rotated = true
                        key = rotateOpenSeaKey(key)
                    }
                    else -> throw e
                }
            }
        }
    }

    private fun setMintCooldown(untilMs: Long) {
        mintCooldownUntilMs = untilMs
        runCatching { saveMintCooldownUntilMs(untilMs) }
    }

    /**
     * One chain's gallery through its route (see [routeFor]):
     * legs race IN PARALLEL (Batch4, auditC D1), pages merge
     * and paint progressively, a complete metadata leg wins
     * and cancels the rest, ownership-only paints
     * provisionally and is upgraded/enriched. All legs
     * failing is the honest error — or
     * [NftUnavailableException] when every leg said "can't
     * check this chain".
     */
    suspend fun fetchGallery(
        chain: Chain,
        address: String,
        onPage: ((NftGallery) -> Unit)? = null,
    ): NftGallery {
        refreshSlugs()
        val legs = routeFor(chain, effectiveSlugs)
        if (legs.isEmpty()) {
            throw NftUnavailableException(
                "Collectibles aren't available on ${chain.name} yet.",
            )
        }
        val raced = raceLegs(chain, legs, onPage) { leg, page ->
            when (leg) {
                NftLeg.BLOCKSCOUT -> fetchBlockscoutGallery(chain, address, page)
                NftLeg.OPENSEA -> fetchOpenSeaGallery(chain, address, page)
                NftLeg.ROUTESCAN -> fetchRoutescanGallery(chain, address, page)
                else -> throw NftUnavailableException(
                    "Collectibles aren't available on ${chain.name} yet.",
                )
            }
        }
        return enrichGallery(chain, raced, onPage)
    }

    /**
     * Batch4 Solana gallery: DAS getAssetsByOwner (keyless,
     * measured 0.81s, total+named+art) races Magic Eden
     * wallet tokens (keyless, measured 6.27s) in parallel.
     * DAS settling complete cancels Magic Eden; DAS failing
     * leaves the Magic Eden result. Identity is the mint on
     * both legs so merging/hiding is stable across legs.
     * View-only: Solana sends are not built here.
     */
    suspend fun fetchSolanaGallery(
        address: String,
        onPage: ((NftGallery) -> Unit)? = null,
    ): NftGallery = raceLegs(
        SOLANA_CHAIN,
        listOf(NftLeg.SOLANA_DAS, NftLeg.MAGIC_EDEN),
        onPage,
    ) { leg, page ->
        when (leg) {
            NftLeg.SOLANA_DAS -> fetchDasGallery(address, page)
            else -> fetchMagicEdenGallery(address, page)
        }
    }

    private sealed interface LegEvent {
        data object GraceTick : LegEvent
        data class Page(val leg: NftLeg, val gallery: NftGallery) : LegEvent
        data class Done(
            val leg: NftLeg,
            val gallery: NftGallery?,
            val error: Throwable?,
        ) : LegEvent
    }

    /**
     * Batch4 core (auditC D1): legs run IN PARALLEL, each
     * with a budget sized from measured latency (see
     * [legBudgetMs]), not sequentially inside one deadline
     * where the slow primary starved the fallbacks and
     * painted nothing. Pages publish progressively as a
     * MERGED union (identity-keyed, richer metadata wins),
     * so a fast ownership-only page paints first and is
     * upgraded in place when a metadata leg lands — never
     * shrunk, never replaced by placeholders. A metadata
     * leg settling complete (or at the item cap) with no
     * painted extras outside it wins the chain and cancels
     * the losers for real (socket cancel in the HTTP layer).
     * Ownership-only settling waits for metadata legs.
     * Complete is claimed only when a complete leg's
     * identity set equals the merged set; every other
     * outcome with items is labelled truncated.
     */
    private suspend fun raceLegs(
        chain: Chain,
        legs: List<NftLeg>,
        onPage: ((NftGallery) -> Unit)?,
        runLeg: suspend (NftLeg, (NftGallery) -> Unit) -> NftGallery,
    ): NftGallery = coroutineScope {
        val events = Channel<LegEvent>(Channel.UNLIMITED)
        val jobs = legs.map { leg ->
            launch {
                val budget = legBudgetMs(leg, chainDeadlineMs)
                val result = try {
                    withTimeoutOrNull(budget) {
                        runLeg(leg) { page ->
                            events.trySend(LegEvent.Page(leg, page))
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    events.trySend(LegEvent.Done(leg, null, e))
                    return@launch
                }
                if (result == null) {
                    events.trySend(
                        LegEvent.Done(
                            leg, null,
                            IllegalStateException("leg timed out"),
                        ),
                    )
                } else {
                    events.trySend(LegEvent.Done(leg, result, null))
                }
            }
        }
        val painted = mutableMapOf<NftLeg, NftGallery>()
        val done = mutableMapOf<NftLeg, LegEvent.Done>()
        var publishedScore = -1
        fun mergedGallery(): NftGallery {
            val sources = (painted.values + done.values.mapNotNull { it.gallery })
            val items = mergeItems(sources.map { it.items })
            return NftGallery(items, truncated = true)
        }
        fun publishMerged() {
            val merged = mergedGallery()
            if (merged.items.isEmpty()) return
            val score = galleryScore(merged.items)
            if (score > publishedScore) {
                publishedScore = score
                onPage?.invoke(merged)
            }
        }
        // Grace window: a fast complete leg must not win
        // before a slower metadata leg has had a chance to
        // paint its first page — indexers disagree, and a
        // fast "complete" that a painted page contradicts
        // is false-complete. 3s at production scale (fast
        // legs still settle in ~3s, not the slow leg's 21s+);
        // scaled for fixture deadlines.
        val graceMs = minOf(3_000L, chainDeadlineMs / 10).coerceAtLeast(1L)
        val startedAt = nowMs()
        var deferredWinner: LegEvent.Done? = null
        fun extrasBeyond(g: NftGallery): Set<String> =
            mergedGallery().items.map { identityKey(it) }.toSet() -
                g.items.map { identityKey(it) }.toSet()
        fun extrasOnlyFromOwnership(extras: Set<String>): Boolean {
            val sources = painted.entries.map { it.key to it.value } +
                done.values.mapNotNull { d ->
                    d.gallery?.let { d.leg to it }
                }
            return sources.all { (leg, gallery) ->
                !isMetadataLeg(leg) ||
                    gallery.items.none { identityKey(it) in extras }
            }
        }
        fun canSettle(event: LegEvent.Done): Boolean {
            val g = event.gallery ?: return false
            val extras = extrasBeyond(g)
            if (extras.isNotEmpty()) return extrasOnlyFromOwnership(extras)
            val otherMetadataPending = legs.any { leg ->
                leg != event.leg && isMetadataLeg(leg) &&
                    leg !in done && leg !in painted
            }
            return !otherMetadataPending ||
                nowMs() - startedAt >= graceMs
        }
        val graceJob = launch {
            kotlinx.coroutines.delay(graceMs)
            events.trySend(LegEvent.GraceTick)
        }
        try {
            while (done.size < legs.size) {
                val event = withTimeoutOrNull(chainDeadlineMs + 5_000L) {
                    events.receive()
                } ?: break
                when (event) {
                    is LegEvent.GraceTick -> {
                        val deferred = deferredWinner
                        if (deferred != null && canSettle(deferred)) break
                    }
                    is LegEvent.Page -> {
                        // Per-leg pages are monotonic: a restart
                        // (401 rotation) painting smaller never
                        // shrinks what this leg already showed.
                        val prior = painted[event.leg]
                        if (prior == null ||
                            galleryScore(event.gallery.items) >=
                            galleryScore(prior.items)
                        ) {
                            painted[event.leg] = event.gallery
                        }
                        publishMerged()
                        val deferred = deferredWinner
                        if (deferred != null && canSettle(deferred)) break
                    }
                    is LegEvent.Done -> {
                        done[event.leg] = event
                        publishMerged()
                        val g = event.gallery
                        if (g != null && isMetadataLeg(event.leg) &&
                            (!g.truncated || g.items.size >= MAX_ITEMS)
                        ) {
                            if (canSettle(event)) break
                            // Defer: another metadata leg may
                            // paint contradicting extras inside
                            // the grace window.
                            if (deferredWinner == null) {
                                deferredWinner = event
                            }
                        }
                        if (g != null && !isMetadataLeg(event.leg) &&
                            legs.none { isMetadataLeg(it) }
                        ) {
                            break
                        }
                        val deferred = deferredWinner
                        if (deferred != null && canSettle(deferred)) break
                    }
                }
            }
        } finally {
            graceJob.cancel()
            jobs.forEach { it.cancel() }
        }
        val merged = mergedGallery()
        val successes = done.values.mapNotNull { it.gallery }
        if (merged.items.isNotEmpty() || successes.isNotEmpty()) {
            val mergedIds = merged.items.map { identityKey(it) }.toSet()
            val provenComplete = successes.any { g ->
                !g.truncated &&
                    g.items.map { identityKey(it) }.toSet() == mergedIds
            }
            return@coroutineScope NftGallery(
                merged.items,
                truncated = !provenComplete,
            )
        }
        val errors = done.values.mapNotNull { it.error }
        val cooldown = errors.filterIsInstance<NftMintCooldownException>()
            .firstOrNull()
        if (errors.isNotEmpty() && errors.all { it is NftUnavailableException }) {
            throw cooldown ?: NftUnavailableException(
                "Collectibles aren't available on ${chain.name} yet.",
            )
        }
        throw IllegalStateException(
            "Collectibles couldn't load on ${chain.name} right now.",
            errors.firstOrNull(),
        )
    }

    /**
     * Batch4 Routescan/metadata enrichment: items an indexer
     * left unnamed/artless (ownership-only leg, unindexed
     * Blockscout rows) are enriched via tokenURI/uri ->
     * metadata JSON, bounded (cap, concurrency 4, per-item
     * and overall budgets, 30d disk cache). Enriched tiles
     * publish progressively. Failure keeps the honest
     * placeholder — enrichment never fails the gallery and
     * never invents a name/image.
     */
    private suspend fun enrichGallery(
        chain: Chain,
        gallery: NftGallery,
        onPage: ((NftGallery) -> Unit)?,
    ): NftGallery {
        val enricher = metadataEnricher ?: return gallery
        if (chain.chainId == SOLANA_CHAIN_ID) return gallery
        val needy = gallery.items.filter {
            it.name.isNullOrBlank() || it.imageUrl.isNullOrBlank()
        }.take(MAX_ENRICH_ITEMS)
        if (needy.isEmpty()) return gallery
        val cache = loadEnrichCacheMap()
        val byKey = gallery.items.associateBy { identityKey(it) }
            .toMutableMap()
        var changed = false
        val gate = kotlinx.coroutines.sync.Semaphore(MAX_ENRICH_CONCURRENT)
        val budget = minOf(ENRICH_BUDGET_MS, chainDeadlineMs)
        withTimeoutOrNull(budget) {
            coroutineScope {
                needy.map { item ->
                    async {
                        gate.withPermit {
                            val key = enrichCacheKey(item)
                            val cached = cache[key]
                            val enriched = when {
                                cached != null &&
                                    com.bawa.wallet.prices.ChangeCache.isFresh(
                                        cached.atMs, nowMs(), ENRICH_CACHE_TTL_MS,
                                    ) -> applyEnrichment(item, cached)
                                else -> {
                                    val fresh = runCatching {
                                        withTimeoutOrNull(ENRICH_ITEM_BUDGET_MS) {
                                            enricher(chain, item)
                                        }
                                    }.getOrNull()
                                    if (fresh != null &&
                                        (!fresh.name.isNullOrBlank() ||
                                            !fresh.imageUrl.isNullOrBlank())
                                    ) {
                                        synchronized(cache) {
                                            cache[key] = EnrichEntry(
                                                nowMs(), fresh.name,
                                                fresh.imageUrl,
                                                fresh.collectionName,
                                                fresh.description,
                                            )
                                        }
                                        fresh
                                    } else {
                                        null
                                    }
                                }
                            }
                            if (enriched != null) {
                                synchronized(byKey) {
                                    byKey[identityKey(item)] =
                                        mergeItemPair(item, enriched)
                                    changed = true
                                }
                                val items = gallery.items.map {
                                    byKey[identityKey(it)] ?: it
                                }
                                onPage?.invoke(
                                    NftGallery(items, truncated = true),
                                )
                            }
                        }
                    }
                }.awaitAll()
            }
        }
        if (changed) saveEnrichCacheMap(cache)
        if (!changed) return gallery
        return NftGallery(
            gallery.items.map { byKey[identityKey(it)] ?: it },
            truncated = gallery.truncated,
        )
    }

    private data class EnrichEntry(
        val atMs: Long,
        val name: String?,
        val imageUrl: String?,
        val collectionName: String?,
        val description: String?,
    )

    private fun enrichCacheKey(item: NftItem): String =
        "${item.chainId}:${item.contract.lowercase()}:${item.tokenId}"

    private fun applyEnrichment(item: NftItem, e: EnrichEntry): NftItem =
        item.copy(
            name = item.name?.takeIf { it.isNotBlank() } ?: e.name,
            imageUrl = item.imageUrl?.takeIf { it.isNotBlank() } ?: e.imageUrl,
            collectionName = item.collectionName?.takeIf { it.isNotBlank() }
                ?: e.collectionName,
            description = item.description?.takeIf { it.isNotBlank() }
                ?: e.description,
        )

    // Enrich cache wire format: one entry per line,
    // key|atMs|name|image|collection|description with
    // %-escaping for | and newline in values.
    private fun loadEnrichCacheMap(): MutableMap<String, EnrichEntry> {
        val raw = runCatching { loadEnrichCache() }.getOrNull()
            ?: return mutableMapOf()
        val map = mutableMapOf<String, EnrichEntry>()
        for (line in raw.lines()) {
            val parts = line.split("|")
            if (parts.size != 6) continue
            val atMs = parts[1].toLongOrNull() ?: continue
            fun un(v: String): String? = v.replace("%7C", "|")
                .replace("%0A", "\n").takeIf { it.isNotBlank() }
            map[parts[0]] = EnrichEntry(
                atMs, un(parts[2]), un(parts[3]), un(parts[4]), un(parts[5]),
            )
        }
        return map
    }

    private fun saveEnrichCacheMap(cache: Map<String, EnrichEntry>) {
        fun esc(v: String?): String = (v ?: "")
            .replace("|", "%7C").replace("\n", "%0A")
        val kept = cache.entries.sortedByDescending { it.value.atMs }
            .take(MAX_ENRICH_CACHE_ENTRIES)
        runCatching {
            saveEnrichCache(
                kept.joinToString("\n") { (k, e) ->
                    "$k|${e.atMs}|${esc(e.name)}|${esc(e.imageUrl)}|" +
                        "${esc(e.collectionName)}|${esc(e.description)}"
                },
            )
        }
    }

    // ---------- OpenSea leg + instant-key manager ----------

    private data class StoredKey(val key: String, val mintedAtMs: Long?)

    private fun storedKey(): StoredKey? {
        val raw = openSeaKey()?.takeIf { it.isNotBlank() } ?: return null
        val sep = raw.lastIndexOf('|')
        if (sep > 0) {
            val mintedAt = raw.substring(sep + 1).toLongOrNull()
            if (mintedAt != null) return StoredKey(raw.substring(0, sep), mintedAt)
        }
        return StoredKey(raw, null)
    }

    private fun persistKey(key: String) = saveOpenSeaKey("$key|${nowMs()}")

    /**
     * The usable instant key, minting single-flight when there
     * is none or the stored one is older than [KEY_REMINT_MS]
     * (~6 days, inside the documented 7-day expiry). A failed
     * proactive re-mint falls back to the still-stored key
     * (it may live 30 days); a failed first mint is the leg's
     * honest failure and never blocks other legs/chains.
     */
    private suspend fun ensureOpenSeaKey(): String = keyMutex.withLock {
        val stored = storedKey()
        if (stored != null) {
            val mintedAt = stored.mintedAtMs
            if (mintedAt == null) {
                // Legacy plain key: stamp it now so proactive
                // re-mint has a clock; 401 rotation covers an
                // already-dead key.
                persistKey(stored.key)
                return@withLock stored.key
            }
            // B7-04: a future mint stamp is stale, not fresh —
            // re-mint instead of trusting it until clock catch-up.
            if (com.bawa.wallet.prices.ChangeCache.isFresh(
                    mintedAt, nowMs(), KEY_REMINT_MS,
                )
            ) {
                return@withLock stored.key
            }
            // Proactive re-mint; keep the old key if it fails.
            return@withLock try {
                mintWithBackoff().also { persistKey(it) }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                stored.key
            }
        }
        mintWithBackoff().also { persistKey(it) }
    }

    /** 401 only (DR-03): clear the dead key (only if it is still the
     *  stored one — a concurrent chain may already have
     *  rotated) and mint a fresh one, single-flight. */
    private suspend fun rotateOpenSeaKey(deadKey: String): String =
        keyMutex.withLock {
            val stored = storedKey()
            if (stored != null && stored.key != deadKey) {
                return@withLock stored.key
            }
            saveOpenSeaKey("")
            mintWithBackoff().also { persistKey(it) }
        }

    /** Mint, honouring one 429 backoff (capped) before giving
     *  up — minting is per-IP rate-limited, hammering it only
     *  extends the lockout. */
    private suspend fun mintWithBackoff(): String {
        // 17 Dec live proof: mint answered 429 on the build machine
        // egress (per-IP budget). Retrying at once only burns
        // budget; cool down and let other legs/chains proceed.
        // Next load after the cooldown mints again.
        if (nowMs() < mintCooldownUntilMs) {
            throw NftMintCooldownException(mintCooldownUntilMs)
        }
        try {
            val minted = mintOpenSeaKey()
            if (mintCooldownUntilMs != 0L) setMintCooldown(0L)
            return minted
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            if (httpCode(e) == 429) {
                val stated = (e as? NftHttpException)?.retryAfterMs
                val until = nowMs() +
                    (stated ?: MINT_COOLDOWN_MS).coerceIn(60_000L, 30L * 60 * 1000)
                setMintCooldown(until)
                // Honest labelling: a mint rate-limit makes
                // mint-dependent chains unavailable for the
                // cooldown, not "couldn't load" errors.
                throw NftMintCooldownException(until)
            }
            throw e
        }
    }

    /** One OpenSea read: ≤2 concurrent, 429 backoff honouring
     *  Retry-After / X-RateLimit-Reset (capped), twice. */
    private suspend fun openSeaRead(url: String, key: String): JsonObject {
        var attempt = 0
        while (true) {
            try {
                return openSeaGate.withPermit { openSeaGet(url, key) }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                if (httpCode(e) != 429 || attempt >= MAX_429_RETRIES) throw e
                sleepMs(backoffMs(e, attempt))
                attempt++
            }
        }
    }

    private fun backoffMs(e: Exception, attempt: Int): Long {
        val stated = (e as? NftHttpException)?.retryAfterMs
        val wanted = stated ?: (2_000L shl attempt)
        return wanted.coerceIn(250L, MAX_BACKOFF_MS)
    }

    private suspend fun fetchOpenSeaGallery(
        chain: Chain,
        address: String,
        onPage: ((NftGallery) -> Unit)?,
    ): NftGallery {
        val slug = effectiveSlugs[chain.chainId]
            ?: throw NftUnavailableException(
                "Collectibles aren't available on ${chain.name} yet.",
            )
        var key = ensureOpenSeaKey()
        var rotated = false
        while (true) {
            // RETEST10H SA-05: follow the `next` cursor,
            // bounded at MAX_PAGES pages / MAX_ITEMS items.
            // A cursor (or the item cap) still outstanding
            // when the bound is hit means truncated — the
            // count is then labelled partial in the gallery,
            // never presented as the total.
            val items = mutableListOf<NftItem>()
            val seen = mutableSetOf<Pair<String, String>>()
            val seenCursors = mutableSetOf<String>()
            var cursor: String? = null
            var truncated = false
            var pages = 0
            try {
                while (pages < MAX_PAGES && items.size < MAX_ITEMS) {
                    val base = "https://api.opensea.io/api/v2/chain/$slug" +
                        "/account/$address/nfts?limit=$OPENSEA_LIMIT"
                    val url = if (cursor == null) {
                        base
                    } else {
                        base + "&next=" +
                            java.net.URLEncoder.encode(cursor, "UTF-8")
                    }
                    val root = openSeaRead(url, key)
                    pages++
                    val parsedPage = parseOpenSeaPage(root, chain.chainId)
                    if (parsedPage.dropped > 0) truncated = true
                    val pageItems = parsedPage.items
                        .filter { seen.add(it.contract.lowercase() to it.tokenId) }
                    val room = MAX_ITEMS - items.size
                    items += pageItems.take(room)
                    if (pageItems.size > room) truncated = true
                    cursor = openSeaNextCursor(root)
                    val more = cursor != null &&
                        pages < MAX_PAGES && items.size < MAX_ITEMS
                    onPage?.invoke(
                        NftGallery(items.toList(), truncated = truncated || more),
                    )
                    if (cursor == null) {
                        // A full final page with no cursor may
                        // still hide more (openSeaTruncated's
                        // rule); anything less is complete.
                        if (openSeaTruncated(root)) truncated = true
                        break
                    }
                    if (!seenCursors.add(cursor)) {
                        // Indexer repeating a cursor: stop
                        // rather than page forever, honestly.
                        truncated = true
                        break
                    }
                    if (pages >= MAX_PAGES || items.size >= MAX_ITEMS) {
                        truncated = true
                    }
                }
                return NftGallery(items, truncated = truncated)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                if (items.isNotEmpty()) {
                    // A later page failed: what loaded is
                    // real, and it is labelled partial.
                    return NftGallery(items, truncated = true)
                }
                when (httpCode(e)) {
                    // Unknown/unsupported chain slug: this
                    // chain can't be checked here — unavailable,
                    // not an error, and no key rotation.
                    400 -> throw NftUnavailableException(
                        "Collectibles aren't available on ${chain.name} yet.",
                    )
                    // DR-03: only 401 proves the key is dead.
                    // A 403 is as likely WAF/rate-limiting as a
                    // dead key — rotating would destroy a
                    // working key and burn mint budget. It is
                    // a leg failure, and minting cools down
                    // (persisted) so no path re-mints into it.
                    403 -> {
                        if (nowMs() >= mintCooldownUntilMs) {
                            setMintCooldown(nowMs() + MINT_COOLDOWN_MS)
                        }
                        throw e
                    }
                    401 -> {
                        if (rotated) throw e
                        rotated = true
                        key = rotateOpenSeaKey(key)
                    }
                    else -> throw e
                }
            }
        }
    }

    // ---------- Blockscout leg ----------

    /** One Blockscout read with the RETEST10H retry rule:
     *  403 (Cloudflare challenge) / 404 (REST switched off) /
     *  other 4xx are never retried — a retry cannot pass a
     *  challenge. 429 / 5xx / timeout-IO retry once, jittered. */
    private suspend fun blockscoutRead(url: String): JsonObject {
        // Batch4: a truncated body (Optimism/Ink measured:
        // headers 200, body cut mid-stream, twice in a row)
        // fails FAST, so it earns up to two fresh retries
        // inside the leg's 30s budget; other retryable
        // failures (429/5xx/IO) retry once. Every attempt is
        // a fresh socket; cancellation cancels it for real.
        var attempt = 0
        while (true) {
            try {
                return getJson(url)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                if (!isRetryableBlockscout(e)) throw e
                val maxAttempts = if (isTruncatedBody(e)) 3 else 2
                attempt++
                if (attempt >= maxAttempts) throw e
                sleepMs(800L + (nowMs() % 800L))
            }
        }
    }

    private suspend fun fetchBlockscoutGallery(
        chain: Chain,
        address: String,
        onPage: ((NftGallery) -> Unit)?,
    ): NftGallery {
        val items = mutableListOf<NftItem>()
        // DL-144: an indexer that repeats a page used to
        // duplicate its items (inflating collection counts
        // and the persisted snapshot). Identity is
        // (contract, tokenId) on the chain.
        val seen = mutableSetOf<Pair<String, String>>()
        var query = ""
        var pages = 0
        var truncated = false
        // RETEST10H SA-05: bounded at MAX_PAGES pages /
        // MAX_ITEMS items (was 3 pages, silently capping
        // larger galleries); hitting either bound with a
        // further page on offer is truncated, and the
        // gallery labels its count partial.
        try {
            while (pages < MAX_PAGES && items.size < MAX_ITEMS) {
                val root = blockscoutRead(
                    "${chain.blockscoutBase}/api/v2/addresses/$address/nft$query",
                )
                pages++
                val parsedPage = parsePage(root, chain.chainId)
                if (parsedPage.dropped > 0) truncated = true
                val pageItems = parsedPage.items.filter { item ->
                    seen.add(item.contract.lowercase() to item.tokenId)
                }
                val room = MAX_ITEMS - items.size
                items += pageItems.take(room)
                if (pageItems.size > room) truncated = true
                val next = root["next_page_params"] as? JsonObject
                val more = next != null && next.isNotEmpty() &&
                    pages < MAX_PAGES && items.size < MAX_ITEMS
                onPage?.invoke(
                    NftGallery(items.toList(), truncated = truncated || more),
                )
                if (next == null || next.isEmpty()) break
                if (pages >= MAX_PAGES || items.size >= MAX_ITEMS) {
                    truncated = true
                    break
                }
                // AUD-026: param values are URL-encoded (the old
                // concatenation could corrupt the query), and a
                // non-primitive value stops paging instead of
                // degrading to an empty string that re-requests a
                // page and duplicates items.
                val encoded = next.entries.map { (k, v) ->
                    val value = (v as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
                        ?: return NftGallery(items, truncated = true)
                    "${java.net.URLEncoder.encode(k, "UTF-8")}=" +
                        java.net.URLEncoder.encode(value, "UTF-8")
                }
                query = "?" + encoded.joinToString("&")
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            // A later page failed: page 1 already painted;
            // keep it, labelled partial, instead of losing
            // the chain to the fallback leg's empty/error.
            if (items.isNotEmpty()) return NftGallery(items, truncated = true)
            throw e
        }
        return NftGallery(items, truncated = truncated)
    }

    // ---------- Routescan leg (keyless ownership fallback) ----------

    /** Routescan free tier is 2 rps keyless: pace every read
     *  at least 500ms after the previous one, process-wide
     *  for this service instance. */
    private suspend fun routescanRead(url: String): JsonObject {
        routescanMutex.withLock {
            val wait = routescanLastAtMs + ROUTESCAN_PACING_MS - nowMs()
            if (wait > 0) sleepMs(wait)
            routescanLastAtMs = nowMs()
        }
        return routescanGet(url)
    }

    private suspend fun fetchRoutescanGallery(
        chain: Chain,
        address: String,
        onPage: ((NftGallery) -> Unit)?,
    ): NftGallery {
        // Ownership only: no image/metadata on this leg, so
        // tiles render the honest placeholder (collection
        // initial + name) — never invented art.
        val items = mutableListOf<NftItem>()
        val seen = mutableSetOf<Pair<String, String>>()
        var truncated = false
        var failures = 0
        var lastError: Exception? = null
        for ((endpoint, erc1155) in listOf(
            "erc721-holdings" to false,
            "erc1155-holdings" to true,
        )) {
            var cursor: String? = null
            var pages = 0
            try {
                while (pages < MAX_PAGES && items.size < MAX_ITEMS) {
                    val base = "https://api.routescan.io/v2/network/mainnet" +
                        "/evm/${chain.chainId}/address/$address/$endpoint" +
                        "?limit=$ROUTESCAN_LIMIT"
                    val url = if (cursor == null) {
                        base
                    } else if (cursor.startsWith("http")) {
                        cursor
                    } else {
                        base + "&next=" +
                            java.net.URLEncoder.encode(cursor, "UTF-8")
                    }
                    val root = routescanRead(url)
                    pages++
                    val parsedPage =
                        parseRoutescanPage(root, chain.chainId, erc1155)
                    if (parsedPage.dropped > 0) truncated = true
                    val pageItems = parsedPage.items
                        .filter { seen.add(it.contract.lowercase() to it.tokenId) }
                    val room = MAX_ITEMS - items.size
                    items += pageItems.take(room)
                    if (pageItems.size > room) truncated = true
                    cursor = routescanNextCursor(root)
                    onPage?.invoke(
                        NftGallery(items.toList(), truncated = true),
                    )
                    if (cursor == null) break
                    if (pages >= MAX_PAGES || items.size >= MAX_ITEMS) {
                        truncated = true
                        break
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                failures++
                lastError = e
                if (items.isNotEmpty()) truncated = true
            }
        }
        if (failures > 0 && items.isEmpty()) {
            // DR-05: throw only when nothing was loaded —
            // one standard answering empty while the other
            // failed is not proof of zero holdings, and both
            // failing empty is unreachable. Items already in
            // hand are returned below, labelled truncated.
            throw lastError ?: IllegalStateException("Routescan unreachable")
        }
        // Any endpoint failure with items in hand = partial.
        return NftGallery(items, truncated = truncated || failures > 0)
    }

    // ---------- Solana legs (Batch4, keyless) ----------

    /** Truncated-body retry (DAS measured IncompleteRead
     *  18 Dec 2026): one fresh attempt, jittered. */
    private suspend fun <T> retryTruncated(block: suspend () -> T): T =
        try {
            block()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            if (!isTruncatedBody(e)) throw e
            sleepMs(800L + (nowMs() % 800L))
            block()
        }

    /** DAS getAssetsByOwner, paged. total is stated by the
     *  indexer: fewer kept than total = truncated, honestly. */
    private suspend fun fetchDasGallery(
        address: String,
        onPage: ((NftGallery) -> Unit)?,
    ): NftGallery {
        val items = mutableListOf<NftItem>()
        val seen = mutableSetOf<String>()
        var truncated = false
        var total: Int? = null
        var rawSeen = 0
        var page = 1
        try {
            while (page <= MAX_PAGES && items.size < MAX_ITEMS) {
                val body = """{"jsonrpc":"2.0","id":1,"method":"getAssetsByOwner",""" +
                    """"params":{"ownerAddress":"$address","page":$page,""" +
                    """"limit":$DAS_LIMIT,"displayOptions":{"showFungible":false,""" +
                    """"showCollectionMetadata":true}}}"""
                val root = retryTruncated { dasPost(body) }
                val parsed = parseDasPage(root)
                total = parsed.total ?: total
                rawSeen += parsed.rawCount
                if (parsed.dropped > 0) truncated = true
                val fresh = parsed.items.filter { seen.add(it.tokenId) }
                val room = MAX_ITEMS - items.size
                items += fresh.take(room)
                if (fresh.size > room) truncated = true
                // DAS total counts fungible assets too (filtered
                // by design): completeness is raw entries seen
                // vs total, never kept NFTs vs total.
                val more = total != null && rawSeen < total &&
                    page < MAX_PAGES && items.size < MAX_ITEMS
                onPage?.invoke(
                    NftGallery(items.toList(), truncated = truncated || more),
                )
                if (parsed.rawCount < DAS_LIMIT) break
                if (total != null && rawSeen >= total) break
                page++
                if (page > MAX_PAGES) truncated = true
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            if (items.isNotEmpty()) return NftGallery(items, truncated = true)
            throw e
        }
        if (total != null && rawSeen < total &&
            (page > MAX_PAGES || items.size >= MAX_ITEMS)
        ) {
            truncated = true
        }
        return NftGallery(items, truncated = truncated)
    }

    /** Magic Eden wallet tokens, offset-paged. A full final
     *  page at the cap = truncated; a short page = complete
     *  as far as this leg states. */
    private suspend fun fetchMagicEdenGallery(
        address: String,
        onPage: ((NftGallery) -> Unit)?,
    ): NftGallery {
        val items = mutableListOf<NftItem>()
        val seen = mutableSetOf<String>()
        var truncated = false
        var offset = 0
        var pages = 0
        try {
            while (pages < MAX_PAGES && items.size < MAX_ITEMS) {
                val root = retryTruncated {
                    magicEdenGet(
                        "https://api-mainnet.magiceden.dev/v2/wallets/" +
                            "$address/tokens?offset=$offset&limit=$MAGIC_EDEN_LIMIT",
                    )
                }
                pages++
                val parsed = parseMagicEdenPage(root)
                if (parsed.dropped > 0) truncated = true
                val fresh = parsed.items.filter { seen.add(it.tokenId) }
                val room = MAX_ITEMS - items.size
                items += fresh.take(room)
                if (fresh.size > room) truncated = true
                val full = parsed.rawCount >= MAGIC_EDEN_LIMIT
                onPage?.invoke(
                    NftGallery(
                        items.toList(),
                        truncated = truncated || full,
                    ),
                )
                if (!full) break
                offset += MAGIC_EDEN_LIMIT
                if (pages >= MAX_PAGES || items.size >= MAX_ITEMS) {
                    truncated = true
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            if (items.isNotEmpty()) return NftGallery(items, truncated = true)
            throw e
        }
        return NftGallery(items, truncated = truncated)
    }

    /**
     * RETEST10H incremental fan-out: each chain settles on its
     * own per-chain deadline ([CHAIN_DEADLINE_MS]) and is
     * published through [onChain] the moment it settles (page
     * 1 earlier still, via [onPage]) — one slow/hanging chain
     * can neither hold nor fail the rest of the gallery, and
     * there is no all-fail path. Concurrency is capped and
     * order shuffled per refresh (WB-12); privacy grouping is
     * by the REAL first-leg host (api.opensea.io chains group
     * together, not by their unused Blockscout base). The
     * returned map mirrors what was published, for callers
     * and tests that want the settled whole.
     */
    suspend fun fetchGalleries(
        chains: List<Chain>,
        address: String,
        onChain: (Long, Result<NftGallery>) -> Unit = { _, _ -> },
        onPage: (Long, NftGallery) -> Unit = { _, _ -> },
        // Batch4: chains the user actually holds on (saved
        // snapshot / known holdings) go first; the rest keep
        // the WB-12 per-refresh shuffle within their tier.
        priorityChainIds: Set<Long> = emptySet(),
    ): Map<Long, Result<NftGallery>> {
        refreshSlugs()
        val usable = chains.filter { routeFor(it, effectiveSlugs).isNotEmpty() }
        val groups = com.bawa.wallet.net.PrivacySplitting.grouped(
            usable,
            host = { hostFor(it, effectiveSlugs) },
            address = { address },
        )
        // Batch4: gate 4 -> 6 (auditC D2: 17 chains at 4-wide
        // was up to 5 waves; legs now race per chain and
        // cancel for real, so wider fan-out is safe). Per-host
        // caps stay (OpenSea 2, Routescan pacing).
        val gate = kotlinx.coroutines.sync.Semaphore(MAX_FANOUT_CONCURRENT)
        val flat = groups.flatten()
        val ordered =
            com.bawa.wallet.net.PrivacySplitting.shuffled(
                flat.filter { it.chainId in priorityChainIds }, nowMs(),
            ) + com.bawa.wallet.net.PrivacySplitting.shuffled(
                flat.filter { it.chainId !in priorityChainIds }, nowMs() + 1,
            )
        return coroutineScope {
            ordered.map { chain ->
                async {
                    gate.withPermit {
                        val result = fetchChainBounded(chain, address, onPage)
                        onChain(chain.chainId, result)
                        chain.chainId to result
                    }
                }
            }.awaitAll().toMap()
        }
    }

    /** One chain under its outer deadline. Batch4: no
     *  abandonable IO deferred — cancellation propagates
     *  into the HTTP layer and cancels the socket, so no
     *  orphan holds the mint mutex / OpenSea semaphore /
     *  bandwidth after the chain settles (auditC D1). */
    private suspend fun fetchChainBounded(
        chain: Chain,
        address: String,
        onPage: (Long, NftGallery) -> Unit,
    ): Result<NftGallery> = try {
        val value = withTimeoutOrNull(OUTER_DEADLINE_MS) {
            fetchGallery(chain, address) { page -> onPage(chain.chainId, page) }
        }
        if (value == null) {
            Result.failure(
                IllegalStateException(
                    "Timed out after ${OUTER_DEADLINE_MS / 1000}s — no answer.",
                ),
            )
        } else {
            Result.success(value)
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        if (!kotlinx.coroutines.currentCoroutineContext().isActive) throw e
        Result.failure(
            IllegalStateException("The read was interrupted — try again."),
        )
    } catch (e: Throwable) {
        Result.failure(e)
    }

    companion object {
        /** SA-05 bound: pages followed per gallery fetch. */
        const val MAX_PAGES = 5

        /** SA-05 bound: items kept per gallery fetch. */
        const val MAX_ITEMS = 1000

        /** Batch4: one chain's leg-race deadline. Legs run
         *  in parallel now; Ethereum Blockscout page 1
         *  measured 14.3s / 20.1s / 21.3s / 23.9s (18 Dec
         *  2026, auditC + batch4 matrix) — the old sequential
         *  12.5s share timed out before painting. 35s covers
         *  the slowest measured page plus paging; first paint
         *  is progressive (fast leg / disk snapshot), so the
         *  deadline bounds settling, never first paint. */
        const val CHAIN_DEADLINE_MS: Long = 35_000L

        /** DR-02 + Batch4: OUTER bound strictly greater than
         *  the race deadline plus the enrichment budget, so a
         *  settled partial is never discarded by an equal
         *  outer deadline firing first. */
        const val OUTER_DEADLINE_MS: Long = 50_000L

        /** Batch4 fan-out width (was PrivacySplitting's 4). */
        const val MAX_FANOUT_CONCURRENT = 6

        /** Solana pseudo-chain id (BrandIcons SOL convention). */
        const val SOLANA_CHAIN_ID: Long = -2L

        /** Solana as a gallery section. Not in Chain.ALL:
         *  EVM surfaces never see it; NFT detail is view-only
         *  for its items (tokenType is not ERC-721/1155). */
        val SOLANA_CHAIN = Chain(
            chainId = SOLANA_CHAIN_ID,
            name = "Solana",
            nativeSymbol = "SOL",
            nativeDecimals = 9,
            rpcUrls = listOf("https://api.mainnet-beta.solana.com"),
            blockscoutBase = "",
            explorerBase = "https://solscan.io",
        )

        const val DAS_LIMIT = 200
        const val MAGIC_EDEN_LIMIT = 100

        /** Slug discovery cache lifetime (weekly). */
        const val SLUG_CACHE_TTL_MS: Long = 7L * 24 * 60 * 60 * 1000
        const val SLUG_DISCOVERY_BUDGET_MS: Long = 4_000L

        /** Enrichment bounds (auditC §6). */
        const val MAX_ENRICH_ITEMS = 48
        const val MAX_ENRICH_CONCURRENT = 4
        const val ENRICH_BUDGET_MS: Long = 12_000L
        const val ENRICH_ITEM_BUDGET_MS: Long = 6_000L
        const val ENRICH_CACHE_TTL_MS: Long = 30L * 24 * 60 * 60 * 1000
        const val MAX_ENRICH_CACHE_ENTRIES = 500

        /** DR-02 (pure): a failure publish keeps the
         *  currently-shown partial gallery when it holds
         *  more than the cache — painted items are never
         *  blanked back to cache/empty by a late failure. */
        fun keepShownOnFailure(shownCount: Int, cachedCount: Int): Boolean =
            shownCount > cachedCount

        /** Proactive instant-key re-mint age (~6 days, inside
         *  the documented 7-day expiry; docs also say 30). */
        const val KEY_REMINT_MS: Long = 6L * 24 * 60 * 60 * 1000

        const val MAX_OPENSEA_CONCURRENT = 2
        const val MAX_429_RETRIES = 2
        const val MAX_BACKOFF_MS: Long = 30_000L
        const val MINT_COOLDOWN_MS: Long = 15L * 60 * 1000

        /**
         * Batch4 per-leg budget (pure), sized >= measured
         * page-1 latency (18 Dec 2026 matrix + auditC):
         * Blockscout Ethereum page 1 up to 23.9s -> 30s
         * (paging included, pages publish progressively);
         * OpenSea 200/page -> 15s; Routescan 0.69-1.68s
         * measured -> 8s; Solana DAS 0.62-0.81s -> 12s
         * (paging); Magic Eden 6.27s measured -> 10s.
         * Legs race in parallel, so budgets overlap instead
         * of summing inside one deadline. Scaled
         * proportionally for shrunken fixture deadlines.
         */
        fun legBudgetMs(
            leg: NftLeg,
            deadlineMs: Long = CHAIN_DEADLINE_MS,
        ): Long {
            val full = when (leg) {
                NftLeg.BLOCKSCOUT -> 30_000L
                NftLeg.OPENSEA -> 15_000L
                NftLeg.ROUTESCAN -> 8_000L
                NftLeg.SOLANA_DAS -> 12_000L
                NftLeg.MAGIC_EDEN -> 10_000L
            }
            if (deadlineMs >= CHAIN_DEADLINE_MS) return full
            return (full * deadlineMs / CHAIN_DEADLINE_MS).coerceAtLeast(1L)
        }

        /** Metadata legs publish name/art; Routescan is
         *  ownership-only and paints provisionally. */
        fun isMetadataLeg(leg: NftLeg): Boolean = leg != NftLeg.ROUTESCAN

        /** Identity across legs: Solana mint is both contract
         *  and tokenId on both its legs; EVM identity is
         *  (contract, tokenId). */
        fun identityKey(item: NftItem): String =
            if (item.chainId == SOLANA_CHAIN_ID) {
                "sol:${item.tokenId}"
            } else {
                "${item.chainId}:${item.contract.lowercase()}:${item.tokenId}"
            }

        /** How much real metadata an item carries. */
        fun itemQuality(item: NftItem): Int =
            (if (!item.name.isNullOrBlank()) 2 else 0) +
                (if (!item.imageUrl.isNullOrBlank()) 3 else 0) +
                (if (!item.collectionName.isNullOrBlank()) 1 else 0) +
                (if (!item.description.isNullOrBlank()) 1 else 0) +
                (if (item.attributes.isNotEmpty()) 1 else 0)

        fun galleryScore(items: List<NftItem>): Int =
            items.size * 10 + items.sumOf { itemQuality(it) }

        /** Richer item wins; missing fields fill from the
         *  poorer copy (e.g. Routescan amount/collection
         *  under Blockscout art). */
        fun mergeItemPair(a: NftItem, b: NftItem): NftItem {
            val (rich, poor) =
                if (itemQuality(a) >= itemQuality(b)) a to b else b to a
            return rich.copy(
                name = rich.name?.takeIf { it.isNotBlank() } ?: poor.name,
                imageUrl = rich.imageUrl?.takeIf { it.isNotBlank() }
                    ?: poor.imageUrl,
                collectionName = rich.collectionName
                    ?.takeIf { it.isNotBlank() } ?: poor.collectionName,
                collectionSymbol = rich.collectionSymbol
                    ?.takeIf { it.isNotBlank() } ?: poor.collectionSymbol,
                tokenType = rich.tokenType?.takeIf { it.isNotBlank() }
                    ?: poor.tokenType,
                description = rich.description?.takeIf { it.isNotBlank() }
                    ?: poor.description,
                attributes = rich.attributes.ifEmpty { poor.attributes },
                animationUrl = rich.animationUrl ?: poor.animationUrl,
                amount = rich.amount ?: poor.amount,
                source = rich.source ?: poor.source,
            )
        }

        /** Union of leg item lists by identity, order of
         *  first sight kept, metadata merged per identity. */
        fun mergeItems(lists: List<List<NftItem>>): List<NftItem> {
            val byKey = linkedMapOf<String, NftItem>()
            for (list in lists) {
                for (item in list) {
                    val key = identityKey(item)
                    val prior = byKey[key]
                    byKey[key] =
                        if (prior == null) item else mergeItemPair(prior, item)
                }
            }
            return byKey.values.toList()
        }

        /** Truncated-body signal (headers fine, body cut):
         *  EOF / unexpected-end IO failures. */
        fun isTruncatedBody(e: Throwable): Boolean {
            if (e is java.io.EOFException) return true
            val msg = e.message.orEmpty().lowercase()
            return "unexpected end" in msg || "incomplete" in msg ||
                e.javaClass.simpleName.contains("Incomplete", ignoreCase = true)
        }

        /** Routescan free tier: 2 requests/second keyless. */
        const val ROUTESCAN_PACING_MS: Long = 500L
        const val ROUTESCAN_LIMIT = 100

        private val json = Json { ignoreUnknownKeys = true }
        private val http = com.bawa.wallet.net.HouseHttp.client(15, 25)

        // Batch 9: untrusted-URL variant (NFT metadata) —
        // every redirect hop stays https on a public host.
        private val httpPublicOnly =
            com.bawa.wallet.net.HouseHttp.client(
                15, 25, publicHostsOnly = true,
            )

        /** Status code of a leg failure, from the typed
         *  exception or the legacy "… HTTP <code>" message
         *  shape injected fixtures still throw. */
        fun httpCode(e: Throwable): Int? =
            (e as? NftHttpException)?.code
                ?: Regex("""HTTP (\d{3})""").find(e.message.orEmpty())
                    ?.groupValues?.get(1)?.toIntOrNull()

        /** Blockscout retry rule (pure): only 429 / 5xx /
         *  timeout-IO (no HTTP code) may retry, once. */
        fun isRetryableBlockscout(e: Throwable): Boolean {
            val code = httpCode(e) ?: return true
            return code == 429 || code >= 500
        }

        private fun retryAfterMs(response: okhttp3.Response): Long? {
            response.header("Retry-After")?.toLongOrNull()?.let {
                return it * 1000
            }
            val reset = response.header("X-RateLimit-Reset")?.toLongOrNull()
                ?: return null
            // Epoch seconds (far future) vs delta seconds.
            val deltaSec = if (reset > 1_000_000_000L) {
                reset - System.currentTimeMillis() / 1000
            } else {
                reset
            }
            return (deltaSec * 1000).takeIf { it > 0 }
        }

        /**
         * Batch4 socket-cancellable HTTP: OkHttp enqueue +
         * suspendCancellableCoroutine, invokeOnCancellation
         * cancels the call. The old blocking execute() ignored
         * coroutine cancellation until socket timeout, so a
         * timed-out leg orphaned its socket, the mint mutex
         * and the OpenSea semaphore (auditC D1). Now a leg
         * timeout / race loss / screen exit kills the call.
         */
        internal suspend fun httpJson(
            request: Request,
            maxBytes: Long,
            label: String,
            publicHostsOnly: Boolean = false,
        ): JsonElement = suspendCancellableCoroutine { cont ->
            val call = (if (publicHostsOnly) httpPublicOnly else http)
                .newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(
                    call: Call,
                    response: okhttp3.Response,
                ) {
                    try {
                        response.use {
                            if (!it.isSuccessful) {
                                throw NftHttpException(
                                    it.code, retryAfterMs(it),
                                    "$label HTTP ${it.code}",
                                )
                            }
                            val text =
                                com.bawa.wallet.net.HouseHttp
                                    .cappedBodyText(it.body, maxBytes)
                                    .orEmpty()
                            if (cont.isActive) {
                                cont.resume(json.parseToJsonElement(text))
                            }
                        }
                    } catch (e: Throwable) {
                        if (cont.isActive) cont.resumeWithException(e)
                    }
                }
            })
        }

        private fun getRequest(url: String): Request =
            Request.Builder().url(url).get()
                .header("Accept", "application/json")
                .header("User-Agent", "BawaWallet/1.0 (Android)")
                .build()

        private suspend fun defaultGetJson(url: String): JsonObject =
            httpJson(
                getRequest(url),
                com.bawa.wallet.net.HouseHttp.LARGE_BODY_BYTES,
                "Blockscout",
            ).jsonObject

        private suspend fun defaultRoutescanGet(url: String): JsonObject =
            httpJson(
                getRequest(url),
                com.bawa.wallet.net.HouseHttp.LARGE_BODY_BYTES,
                "Routescan",
            ).jsonObject

        /** Batch4 keyless slug discovery reader (production
         *  wiring seam). No API key header is sent. */
        suspend fun fetchOpenSeaChainSlugs(): Set<String> {
            val root = httpJson(
                getRequest("https://api.opensea.io/api/v2/chains"),
                com.bawa.wallet.net.HouseHttp.STANDARD_BODY_BYTES,
                "OpenSea chains",
            )
            return parseOpenSeaChainSlugs(root)
        }

        /** Pure: slug set from a /chains response
         *  ({chains:[{chain:"ethereum",...}]} or a bare list). */
        fun parseOpenSeaChainSlugs(root: JsonElement): Set<String> {
            val array = when (root) {
                is JsonArray -> root
                is JsonObject -> root["chains"] as? JsonArray
                else -> null
            } ?: throw NftShapeException("OpenSea chains shape")
            return array.mapNotNull { el ->
                when (el) {
                    is JsonObject ->
                        el["chain"]?.jsonPrimitive?.contentOrNull
                    else -> el.jsonPrimitive.contentOrNull
                }?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
            }.toSet()
        }

        /** Candidate slug per chain: enabled ONLY when the
         *  discovery endpoint lists it (or it is in the
         *  bundled measured set). A candidate alone never
         *  enables a route — no guessed slug ships. */
        val OPENSEA_CANDIDATE_SLUGS: Map<Long, String> = mapOf(
            1L to "ethereum", 8453L to "base", 42161L to "arbitrum",
            10L to "optimism", 137L to "polygon", 56L to "bsc",
            43114L to "avalanche", 59144L to "linea", 324L to "zksync",
            534352L to "scroll", 5000L to "mantle", 100L to "gnosis",
            1329L to "sei", 42220L to "celo", 480L to "world",
            146L to "sonic", 130L to "unichain", 143L to "monad",
            57073L to "ink", 2741L to "abstract", 196L to "xlayer",
            9745L to "plasma", 169L to "manta", 204L to "opbnb",
            5042L to "arc", 4663L to "robinhood", 988L to "stable",
            4217L to "tempo", 999L to "hyperevm",
        )

        /**
         * Bundled fallback slugs, measured against keyless
         * GET /api/v2/chains 18 Dec 2026 (batch4 matrix):
         * robinhood + arc listed (enabled), abstract +
         * stable NOT listed (abstract route dropped to
         * honest unavailable; it was mint-dependent and
         * dead). Discovery refreshes this weekly in
         * production; a 400 still settles unavailable.
         */
        val OPENSEA_SLUGS: Map<Long, String> = mapOf(
            8453L to "base",
            42161L to "arbitrum",
            137L to "polygon",
            56L to "bsc",
            1L to "ethereum",
            10L to "optimism",
            130L to "unichain",
            57073L to "ink",
            43114L to "avalanche",
            1329L to "sei",
            143L to "monad",
            999L to "hyperevm",
            4663L to "robinhood",
            5042L to "arc",
        )

        /** Candidates discovery has not listed: NOT enabled. */
        val OPENSEA_UNVERIFIED_DISABLED: Set<Long> =
            OPENSEA_CANDIDATE_SLUGS.keys - OPENSEA_SLUGS.keys

        /** Enabled slugs from a discovered listed set, or
         *  null when the set is implausibly small (garbage
         *  read — keep the previous routes). */
        fun slugsFromListed(listed: Set<String>): Map<Long, String>? {
            if (listed.size < 5) return null
            return OPENSEA_CANDIDATE_SLUGS.filterValues { it in listed }
        }

        /** Slug cache wire format "<atMs>|slug,slug". */
        fun parseSlugCache(raw: String?): Pair<Long, Map<Long, String>>? {
            val value = raw?.takeIf { it.isNotBlank() } ?: return null
            val sep = value.indexOf('|')
            if (sep <= 0) return null
            val atMs = value.substring(0, sep).toLongOrNull() ?: return null
            val listed = value.substring(sep + 1).split(',')
                .map { it.trim().lowercase() }.filter { it.isNotBlank() }
                .toSet()
            val slugs = slugsFromListed(listed) ?: return null
            return atMs to slugs
        }

        /** Chains whose Blockscout instance must not be used
         *  for NFTs: Cloudflare-challenged (Base/Arbitrum/
         *  Polygon, re-confirmed 403 18 Dec 2026) or absent
         *  (BNB). Their blockscoutBase stays for history. */
        val OPENSEA_ONLY: Set<Long> = setOf(8453L, 42161L, 137L, 56L)

        /** Routescan keyless holdings answered live for these
         *  chains only — all 29 probed 18 Dec 2026, the
         *  other 26 answered 400. */
        val ROUTESCAN_CHAINS: Set<Long> = setOf(1L, 43114L, 5000L)

        /**
         * The legs for a chain (pure routing matrix), raced
         * in parallel: Blockscout where it provably answers,
         * OpenSea where its slug is listed, Routescan
         * ownership as provisional/enrichment source.
         * Empty = honestly unavailable.
         */
        fun routeFor(
            chain: Chain,
            slugs: Map<Long, String> = OPENSEA_SLUGS,
        ): List<NftLeg> {
            if (chain.chainId == SOLANA_CHAIN_ID) {
                return listOf(NftLeg.SOLANA_DAS, NftLeg.MAGIC_EDEN)
            }
            val legs = mutableListOf<NftLeg>()
            val blockscoutUsable = chain.blockscoutBase.isNotBlank() &&
                chain.chainId !in OPENSEA_ONLY
            if (blockscoutUsable) legs += NftLeg.BLOCKSCOUT
            if (chain.chainId in slugs) legs += NftLeg.OPENSEA
            if (chain.chainId in ROUTESCAN_CHAINS) legs += NftLeg.ROUTESCAN
            return legs
        }

        fun isReadable(chain: Chain): Boolean = routeFor(chain).isNotEmpty()

        /** DR-07 + Batch4: built-ins with no keyless NFT
         *  route (11 of 29 after robinhood/arc enabled and
         *  abstract dropped). The gallery names them in its
         *  partial line; no guessed slug shrinks this list. */
        fun unreadableChains(chains: List<Chain>): List<Chain> =
            chains.filter { routeFor(it).isEmpty() }

        /** Real first-leg host, for privacy grouping. */
        fun hostFor(
            chain: Chain,
            slugs: Map<Long, String> = OPENSEA_SLUGS,
        ): String = when (routeFor(chain, slugs).firstOrNull()) {
            NftLeg.OPENSEA -> "api.opensea.io"
            NftLeg.ROUTESCAN -> "api.routescan.io"
            NftLeg.SOLANA_DAS -> "api.mainnet-beta.solana.com"
            NftLeg.MAGIC_EDEN -> "api-mainnet.magiceden.dev"
            NftLeg.BLOCKSCOUT, null ->
                com.bawa.wallet.net.PrivacySplitting.hostOf(chain.blockscoutBase)
        }

        const val OPENSEA_LIMIT = 200

        /**
         * DEEPTEST (pure): an OpenSea page is truncated when it
         * carries a non-blank `next` cursor OR filled the
         * requested limit exactly (cap reached — a further
         * page may exist even if the cursor is absent).
         */
        fun openSeaTruncated(root: JsonObject): Boolean {
            val next = root["next"]?.jsonPrimitive?.contentOrNull
            if (!next.isNullOrBlank()) return true
            val count = (root["nfts"] as? kotlinx.serialization.json.JsonArray)?.size ?: 0
            return count >= OPENSEA_LIMIT
        }

        private suspend fun defaultOpenSeaGet(url: String, key: String): JsonObject =
            httpJson(
                Request.Builder().url(url).get()
                    .header("Accept", "application/json")
                    .header("User-Agent", "BawaWallet/1.0 (Android)")
                    .header("x-api-key", key)
                    .build(),
                com.bawa.wallet.net.HouseHttp.LARGE_BODY_BYTES,
                "OpenSea",
            ).jsonObject

        private suspend fun defaultMintOpenSeaKey(): String {
            val root = httpJson(
                Request.Builder()
                    .url("https://api.opensea.io/api/v2/auth/keys")
                    .post("{}".toRequestBody("application/json".toMediaType()))
                    .header("Accept", "application/json")
                    .header("User-Agent", "BawaWallet/1.0 (Android)")
                    .build(),
                com.bawa.wallet.net.HouseHttp.SMALL_BODY_BYTES,
                "OpenSea key",
            ).jsonObject
            return root["api_key"]?.jsonPrimitive?.contentOrNull
                ?: root["key"]?.jsonPrimitive?.contentOrNull
                ?: root["apiKey"]?.jsonPrimitive?.contentOrNull
                ?: throw IllegalStateException("OpenSea key missing")
        }

        /** Batch4 Solana DAS reader: keyless JSON-RPC on the
         *  already-used public Solana endpoint. */
        private suspend fun defaultDasPost(body: String): JsonObject =
            httpJson(
                Request.Builder()
                    .url("https://api.mainnet-beta.solana.com")
                    .post(body.toRequestBody("application/json".toMediaType()))
                    .header("Accept", "application/json")
                    .header("User-Agent", "BawaWallet/1.0 (Android)")
                    .build(),
                com.bawa.wallet.net.HouseHttp.LARGE_BODY_BYTES,
                "Solana DAS",
            ).jsonObject

        /** Batch4 Magic Eden Solana reader (keyless). */
        private suspend fun defaultMagicEdenGet(url: String): JsonElement =
            httpJson(
                getRequest(url),
                com.bawa.wallet.net.HouseHttp.LARGE_BODY_BYTES,
                "Magic Eden",
            )

        /**
         * The Routescan cursor of a page, if any. DR-01
         * (measured live 17 Dec 2026): the real shape is
         * `link: {next: "/v2/...&next=<token>", nextToken:
         * "<token>"}` — `next` is a RELATIVE path, not a
         * token; URL-encoding it into `&next=` 400s
         * ("Invalid cursor"). Prefer `link.nextToken` (the
         * caller sends it as `&next=<token>`); a relative
         * `next`/`href` path is prefixed with the API origin
         * so the caller loads it as the absolute URL it is.
         * Shape-tolerant: string link, or object carrying
         * nextToken/next/cursor/href.
         */
        fun routescanNextCursor(root: JsonObject): String? {
            val link = root["link"] ?: return null
            fun resolve(value: String?): String? {
                val v = value?.trim()?.takeIf { it.isNotBlank() } ?: return null
                return if (v.startsWith("/")) "https://api.routescan.io$v" else v
            }
            val direct = (link as? kotlinx.serialization.json.JsonPrimitive)
                ?.contentOrNull
            if (!direct.isNullOrBlank()) return resolve(direct)
            val obj = link as? JsonObject ?: return null
            // nextToken first: it is the token the endpoint
            // itself accepts as `next` on the following page.
            resolve(obj["nextToken"]?.jsonPrimitive?.contentOrNull)
                ?.let { return it }
            for (field in listOf("next", "cursor", "href")) {
                resolve(obj[field]?.jsonPrimitive?.contentOrNull)
                    ?.let { return it }
            }
            return null
        }

        /** Batch4 shape gate: the items array must exist.
         *  Missing/wrong-shaped/error-envelope = leg failure
         *  (NftShapeException), never empty-complete. */
        fun requireItemsArray(
            root: JsonObject,
            key: String,
            leg: String,
        ): JsonArray {
            val array = root[key] as? JsonArray
            if (array != null) return array
            throw NftShapeException("$leg response shape: no $key array")
        }

        /** Solana page: items + raw entry count (paging) +
         *  DAS-stated total when present. */
        data class SolanaPage(
            val items: List<NftItem>,
            val dropped: Int,
            val rawCount: Int,
            val total: Int? = null,
        )

        /**
         * Pure parse: Routescan holdings page (ownership
         * only — collection name/symbol and, for 1155, the
         * balance; no item name/image, so tiles show the
         * honest placeholder).
         */
        fun parseRoutescan(
            root: JsonObject,
            chainId: Long,
            erc1155: Boolean,
        ): List<NftItem> = parseRoutescanPage(root, chainId, erc1155).items

        fun parseRoutescanPage(
            root: JsonObject,
            chainId: Long,
            erc1155: Boolean,
        ): NftPage {
            val array = requireItemsArray(root, "items", "Routescan")
            val items = array.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                fun field(vararg names: String): String? =
                    names.firstNotNullOfOrNull {
                        obj[it]?.jsonPrimitive?.contentOrNull
                            ?.takeIf { v -> v.isNotBlank() }
                    }
                val contract = field("tokenAddress", "contract", "address")
                    ?: return@mapNotNull null
                val tokenId = field("tokenId", "id") ?: return@mapNotNull null
                NftItem(
                    chainId = chainId,
                    contract = contract,
                    tokenId = tokenId,
                    name = null,
                    imageUrl = null,
                    collectionName = field("collectionName", "name"),
                    collectionSymbol = field("collectionSymbol", "symbol"),
                    tokenType = if (erc1155) "ERC-1155" else "ERC-721",
                    description = null,
                    attributes = emptyList(),
                    amount = if (erc1155) field("balance", "amount", "value") else null,
                    source = NftLeg.ROUTESCAN,
                )
            }
            return NftPage(dedupeItems(items), dropped = array.size - items.size)
        }

        fun openSeaNextCursor(root: JsonObject): String? =
            root["next"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }

        /**
         * RETEST10H SA-32: an OpenSea collection slug as a
         * display name — "bored-ape_yacht-club" reads
         * "Bored Ape Yacht Club", never the raw slug. A
         * single-word slug is capitalised as-is (its word
         * boundaries are unknowable; inventing them would
         * be worse). Blank stays blank.
         */
        fun prettifyCollectionSlug(slug: String?): String? {
            val raw = slug?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return raw.split('-', '_', ' ')
                .filter { it.isNotEmpty() }
                .joinToString(" ") { word ->
                    word.lowercase().replaceFirstChar { it.uppercaseChar() }
                }
                .takeIf { it.isNotBlank() }
        }

        /** SA-32: identity dedupe, (contract, tokenId),
         *  first occurrence wins, order kept. */
        fun dedupeItems(items: List<NftItem>): List<NftItem> {
            val seen = mutableSetOf<Pair<String, String>>()
            return items.filter { seen.add(it.contract.lowercase() to it.tokenId) }
        }

        /** Pure parse: OpenSea account NFTs page. */
        fun parseOpenSea(root: JsonObject, chainId: Long): List<NftItem> =
            parseOpenSeaPage(root, chainId).items

        fun parseOpenSeaPage(root: JsonObject, chainId: Long): NftPage {
            val array = requireItemsArray(root, "nfts", "OpenSea")
            val items = array.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val contract = obj["contract"]?.jsonPrimitive?.contentOrNull
                    ?: return@mapNotNull null
                val tokenId = obj["identifier"]?.jsonPrimitive?.contentOrNull
                    ?: return@mapNotNull null
                val standard = obj["token_standard"]?.jsonPrimitive?.contentOrNull
                // SA-32: `collection` is a slug string on
                // this endpoint; an object form (name/slug)
                // is read too, and the slug is prettified
                // for display either way.
                val collectionName = when (val collection = obj["collection"]) {
                    is JsonObject ->
                        collection["name"]?.jsonPrimitive?.contentOrNull
                            ?.takeIf { it.isNotBlank() }
                            ?: prettifyCollectionSlug(
                                collection["slug"]?.jsonPrimitive?.contentOrNull,
                            )
                    else -> prettifyCollectionSlug(
                        collection?.jsonPrimitive?.contentOrNull,
                    )
                }
                // SA-32: traits ride the page when present
                // (`traits`, or `attributes` on some shapes);
                // values may be numbers/booleans, not only
                // strings — JsonPrimitive content covers all.
                val traitArray = (obj["traits"] as? kotlinx.serialization.json.JsonArray)
                    ?: (obj["attributes"] as? kotlinx.serialization.json.JsonArray)
                val attributes = traitArray?.mapNotNull { attr ->
                    val a = attr as? JsonObject ?: return@mapNotNull null
                    val trait = a["trait_type"]?.jsonPrimitive?.contentOrNull
                        ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val value = a["value"]?.jsonPrimitive?.contentOrNull ?: ""
                    NftAttribute(trait, value)
                } ?: emptyList()
                NftItem(
                    chainId = chainId,
                    contract = contract,
                    tokenId = tokenId,
                    name = obj["name"]?.jsonPrimitive?.contentOrNull
                        ?.takeIf { it.isNotBlank() },
                    imageUrl = NftMedia.resolve(
                        obj["display_image_url"]?.jsonPrimitive?.contentOrNull
                            ?: obj["image_url"]?.jsonPrimitive?.contentOrNull,
                    ),
                    collectionName = collectionName,
                    collectionSymbol = null,
                    tokenType = when (standard?.lowercase()) {
                        "erc721" -> "ERC-721"
                        "erc1155" -> "ERC-1155"
                        else -> standard
                    },
                    description = obj["description"]?.jsonPrimitive?.contentOrNull
                        ?.takeIf { it.isNotBlank() },
                    attributes = attributes,
                    animationUrl = NftMedia.resolve(
                        obj["animation_url"]?.jsonPrimitive?.contentOrNull,
                    ),
                    amount = obj["quantity"]?.jsonPrimitive?.contentOrNull,
                    source = NftLeg.OPENSEA,
                )
            }
            return NftPage(dedupeItems(items), dropped = array.size - items.size)
        }

        /** Pure parse of one page — fixture-tested. */
        fun parse(root: JsonObject, chainId: Long): List<NftItem> =
            parsePage(root, chainId).items

        fun parsePage(root: JsonObject, chainId: Long): NftPage {
            val array = requireItemsArray(root, "items", "Blockscout")
            val items = array.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                // Real pages contain items whose token/metadata are
                // JSON null (unindexed contracts) — skip or degrade,
                // never throw.
                val token = obj["token"] as? JsonObject
                val contract = token?.get("address_hash")?.jsonPrimitive?.contentOrNull
                    ?: return@mapNotNull null
                val tokenId = obj["id"]?.jsonPrimitive?.contentOrNull
                    ?: return@mapNotNull null
                val metadata = obj["metadata"] as? JsonObject
                val attributes = (metadata?.get("attributes") as? kotlinx.serialization.json.JsonArray)
                    ?.mapNotNull { attr ->
                        val a = attr as? JsonObject ?: return@mapNotNull null
                        val trait = a["trait_type"]?.jsonPrimitive?.contentOrNull
                            ?: return@mapNotNull null
                        val value = a["value"]?.jsonPrimitive?.contentOrNull ?: ""
                        NftAttribute(trait, value)
                    } ?: emptyList()
                NftItem(
                    chainId = chainId,
                    contract = contract,
                    tokenId = tokenId,
                    name = metadata?.get("name")?.jsonPrimitive?.contentOrNull,
                    imageUrl = NftMedia.resolve(
                        obj["image_url"]?.jsonPrimitive?.contentOrNull
                            ?: metadata?.get("image")?.jsonPrimitive?.contentOrNull,
                    ),
                    collectionName = token["name"]?.jsonPrimitive?.contentOrNull,
                    collectionSymbol = token["symbol"]?.jsonPrimitive?.contentOrNull,
                    tokenType = token["type"]?.jsonPrimitive?.contentOrNull,
                    description = metadata?.get("description")?.jsonPrimitive?.contentOrNull,
                    attributes = attributes,
                    // G20: the real Blockscout shape carries
                    // animation_url at the item top level (see
                    // the blockscout-nft fixture); metadata is
                    // the fallback some indexers use.
                    amount = obj["value"]?.jsonPrimitive?.contentOrNull,
                    animationUrl = NftMedia.resolve(
                        obj["animation_url"]?.jsonPrimitive?.contentOrNull
                            ?: metadata?.get("animation_url")?.jsonPrimitive?.contentOrNull,
                    ),
                    source = NftLeg.BLOCKSCOUT,
                )
            }
            return NftPage(items, dropped = array.size - items.size)
        }

        /** DAS interfaces that are collectibles. Fungible
         *  interfaces are excluded by showFungible=false and
         *  filtered again here; unknown interfaces with real
         *  metadata are kept (indexer adds types over time),
         *  unknown without metadata count as dropped. */
        val DAS_NFT_INTERFACES = setOf(
            "V1_NFT", "V1_PRINT", "ProgrammableNFT", "MplCoreAsset",
            "MplBubblegumV2", "Custom",
        )
        val DAS_FUNGIBLE_INTERFACES = setOf(
            "FungibleAsset", "FungibleToken", "Identity",
        )

        /**
         * Pure parse: DAS getAssetsByOwner page. Shape:
         * result{total,items[{id,interface,content{metadata
         * {name,description,attributes},links{image},files[]},
         * grouping[{group_key,group_value}],
         * collection_metadata{name},compression{compressed}}]}
         * (live-verified 18 Dec 2026). Identity = mint id on
         * both Solana legs. An error envelope / missing
         * result is a leg failure, never empty-complete.
         */
        fun parseDasPage(root: JsonObject): SolanaPage {
            if (root["error"] != null) {
                throw NftShapeException("Solana DAS error envelope")
            }
            val result = root["result"] as? JsonObject
                ?: throw NftShapeException("Solana DAS shape: no result")
            val array = requireItemsArray(result, "items", "Solana DAS")
            val total = result["total"]?.jsonPrimitive?.contentOrNull
                ?.toIntOrNull()
            var dropped = 0
            val items = array.mapNotNull { element ->
                val obj = element as? JsonObject
                if (obj == null) { dropped++; return@mapNotNull null }
                val mint = obj["id"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() }
                if (mint == null) { dropped++; return@mapNotNull null }
                val iface = obj["interface"]?.jsonPrimitive?.contentOrNull
                if (iface in DAS_FUNGIBLE_INTERFACES) {
                    return@mapNotNull null // excluded by design
                }
                val content = obj["content"] as? JsonObject
                val metadata = content?.get("metadata") as? JsonObject
                val name = metadata?.get("name")?.jsonPrimitive
                    ?.contentOrNull?.takeIf { it.isNotBlank() }
                val links = content?.get("links") as? JsonObject
                val files = content?.get("files") as? JsonArray
                val fileImage = files?.firstNotNullOfOrNull { f ->
                    (f as? JsonObject)?.get("uri")?.jsonPrimitive
                        ?.contentOrNull?.takeIf { it.isNotBlank() }
                }
                val image = links?.get("image")?.jsonPrimitive
                    ?.contentOrNull?.takeIf { it.isNotBlank() } ?: fileImage
                if (iface !in DAS_NFT_INTERFACES && name == null &&
                    image == null
                ) {
                    dropped++; return@mapNotNull null
                }
                val collectionMeta = obj["collection_metadata"] as? JsonObject
                val grouping = obj["grouping"] as? JsonArray
                val collectionName = collectionMeta?.get("name")
                    ?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: metadata?.get("collection")?.let { c ->
                        (c as? JsonObject)?.get("name")?.jsonPrimitive
                            ?.contentOrNull
                    }?.takeIf { it.isNotBlank() }
                val compressed = (obj["compression"] as? JsonObject)
                    ?.get("compressed")?.jsonPrimitive?.contentOrNull == "true" ||
                    iface == "MplBubblegumV2"
                val attributes = (metadata?.get("attributes") as? JsonArray)
                    ?.mapNotNull { attr ->
                        val a = attr as? JsonObject ?: return@mapNotNull null
                        val trait = a["trait_type"]?.jsonPrimitive
                            ?.contentOrNull?.takeIf { it.isNotBlank() }
                            ?: return@mapNotNull null
                        NftAttribute(
                            trait,
                            a["value"]?.jsonPrimitive?.contentOrNull ?: "",
                        )
                    } ?: emptyList()
                NftItem(
                    chainId = SOLANA_CHAIN_ID,
                    contract = mint,
                    tokenId = mint,
                    name = name,
                    imageUrl = NftMedia.resolve(image),
                    collectionName = collectionName,
                    collectionSymbol = metadata?.get("symbol")
                        ?.jsonPrimitive?.contentOrNull
                        ?.takeIf { it.isNotBlank() },
                    tokenType = if (compressed) {
                        "Compressed NFT"
                    } else {
                        "Solana NFT"
                    },
                    description = metadata?.get("description")
                        ?.jsonPrimitive?.contentOrNull
                        ?.takeIf { it.isNotBlank() },
                    attributes = attributes,
                    animationUrl = NftMedia.resolve(
                        links?.get("animation_url")?.jsonPrimitive
                            ?.contentOrNull,
                    ),
                    source = NftLeg.SOLANA_DAS,
                )
            }
            return SolanaPage(
                dedupeItems(items), dropped = dropped,
                rawCount = array.size, total = total,
            )
        }

        /**
         * Pure parse: Magic Eden wallet tokens page (bare
         * array of {mintAddress,name,image,collectionName,
         * attributes[{trait_type,value}],isCompressed} —
         * live-verified 18 Dec 2026). Non-array = shape
         * failure, never empty-complete.
         */
        fun parseMagicEdenPage(root: JsonElement): SolanaPage {
            val array = root as? JsonArray
                ?: throw NftShapeException("Magic Eden shape: no array")
            var dropped = 0
            val items = array.mapNotNull { element ->
                val obj = element as? JsonObject
                if (obj == null) { dropped++; return@mapNotNull null }
                val mint = obj["mintAddress"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() }
                    ?: obj["mint"]?.jsonPrimitive?.contentOrNull
                        ?.takeIf { it.isNotBlank() }
                if (mint == null) { dropped++; return@mapNotNull null }
                val attributes = (obj["attributes"] as? JsonArray)
                    ?.mapNotNull { attr ->
                        val a = attr as? JsonObject ?: return@mapNotNull null
                        val trait = a["trait_type"]?.jsonPrimitive
                            ?.contentOrNull?.takeIf { it.isNotBlank() }
                            ?: return@mapNotNull null
                        NftAttribute(
                            trait,
                            a["value"]?.jsonPrimitive?.contentOrNull ?: "",
                        )
                    } ?: emptyList()
                NftItem(
                    chainId = SOLANA_CHAIN_ID,
                    contract = mint,
                    tokenId = mint,
                    name = obj["name"]?.jsonPrimitive?.contentOrNull
                        ?.takeIf { it.isNotBlank() },
                    imageUrl = NftMedia.resolve(
                        obj["image"]?.jsonPrimitive?.contentOrNull,
                    ),
                    collectionName = obj["collectionName"]
                        ?.jsonPrimitive?.contentOrNull
                        ?.takeIf { it.isNotBlank() },
                    collectionSymbol = null,
                    tokenType = if (
                        obj["isCompressed"]?.jsonPrimitive
                            ?.contentOrNull == "true"
                    ) {
                        "Compressed NFT"
                    } else {
                        "Solana NFT"
                    },
                    description = obj["description"]?.jsonPrimitive
                        ?.contentOrNull?.takeIf { it.isNotBlank() },
                    attributes = attributes,
                    source = NftLeg.MAGIC_EDEN,
                )
            }
            return SolanaPage(
                dedupeItems(items), dropped = dropped,
                rawCount = array.size,
            )
        }

        /** Group items by contract ON ITS CHAIN, largest first. */
        fun group(items: List<NftItem>): List<NftCollection> =
            items.groupBy {
                if (it.chainId == SOLANA_CHAIN_ID) {
                    // Solana identity is the mint; collections
                    // group by their stated collection name.
                    it.chainId to
                        (it.collectionName?.lowercase() ?: it.contract.lowercase())
                } else {
                    it.chainId to it.contract.lowercase()
                }
            }
                .map { (_, groupItems) ->
                    val first = groupItems.first()
                    // SA-32: collection facts come from the
                    // first item that actually states them —
                    // a leading item with a blank name/type
                    // no longer blanks the whole collection.
                    NftCollection(
                        contract = first.contract,
                        name = groupItems.firstNotNullOfOrNull {
                            it.collectionName?.takeIf { n -> n.isNotBlank() }
                        },
                        symbol = groupItems.firstNotNullOfOrNull {
                            it.collectionSymbol?.takeIf { n -> n.isNotBlank() }
                        },
                        tokenType = groupItems.firstNotNullOfOrNull {
                            it.tokenType?.takeIf { n -> n.isNotBlank() }
                        },
                        items = groupItems,
                        chainId = first.chainId,
                    )
                }
                .sortedWith(
                    compareByDescending<NftCollection> { it.items.size }
                        .thenBy { it.name ?: it.contract },
                )
    }
}
