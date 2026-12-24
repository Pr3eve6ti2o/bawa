package com.bawa.wallet.nft

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode

/**
 * NFT marketplace listings for the empty gallery (connect3h,
 * 19 Dec 2026). When the wallet holds no collectibles, the
 * gallery shows real listed NFTs instead of a dead end:
 *
 * - OpenSea (EVM): listings via the per-device instant key
 *   (NftService.openSeaJson — the same key manager as the
 *   gallery leg; no embedded key, no backend). Buying is
 *   end-to-end in the in-app browser: exact item page,
 *   EIP-1193 connect, gated signing, gallery refresh on
 *   return.
 * - Magic Eden (Solana): keyless public listings API
 *   (live-verified 19 Dec 2026). Display + exact item page;
 *   this wallet injects no Solana browser provider yet, so
 *   the detail says so instead of promising a buy.
 * - Getgems (TON): Getgems' own API is paid-key and its
 *   internal GraphQL is explicitly not for third parties,
 *   so listings are read keyless from TON Center v3
 *   (on-sale Getgems/Fragment sale contracts + sale price)
 *   and redirect to the exact Getgems item page. No TON
 *   account/provider in this wallet yet — same honest line.
 * - Rarible: API is key-required (403 live-verified) with
 *   no per-device mint, and embedding a key is forbidden —
 *   redirect-only. NEAR: Paras/Mintbase are defunct
 *   (contracts answer MethodNotFound, Paras API is
 *   Cloudflare-challenged); HOT Craft is the active NEAR
 *   market — redirect-only. Both are marketplace chips in
 *   the UI, never faked listings.
 *
 * Listing data is untrusted indexer/marketplace data: buy
 * URLs are built here from validated parts and re-checked
 * against a host allowlist before the browser sees them;
 * artwork/metadata URLs must be https after resolution.
 */

enum class Marketplace(val displayName: String) {
    OPENSEA("OpenSea"),
    MAGIC_EDEN("Magic Eden"),
    GETGEMS("Getgems"),
}

/** One listed NFT for sale, display-ready. */
data class MarketListing(
    val marketplace: Marketplace,
    /** Chain badge identity: EVM chainId, Solana -2, TON -17. */
    val chainId: Long,
    val chainName: String,
    val name: String,
    val collectionName: String?,
    val imageUrl: String?,
    /** Figure-first price, e.g. "5.324 SOL". */
    val priceText: String,
    val contract: String,
    val tokenId: String,
    val seller: String?,
    /** Exact item page on the marketplace. */
    val buyUrl: String,
    /** True only where the in-app browser can connect this
     *  wallet (EVM EIP-1193) and complete the buy. */
    val canConnectInApp: Boolean,
    val description: String? = null,
    val attributes: List<NftAttribute> = emptyList(),
    /** Alternate marketplace page for the same item
     *  (Rarible for EVM listings), when one exists. */
    val altBuyUrl: String? = null,
    val altMarketplaceName: String? = null,
    /** Wave3 listing↔tx binding: exact price + payment
     *  token (zero address = native), when the source
     *  states them. Null = binding cannot match price. */
    val priceRaw: java.math.BigInteger? = null,
    val priceDecimals: Int = 18,
    val priceCurrency: String = "",
    val paymentToken: String? = null,
) {
    val id: String get() = "${marketplace.name}:$contract:$tokenId"
}

/** A marketplace with no keyless listings route: an honest
 *  redirect chip, never fabricated listings. */
data class MarketRedirect(
    val name: String,
    val chainName: String,
    val url: String,
    val canConnectInApp: Boolean,
)

data class MarketResult(
    val listings: List<MarketListing>,
    /** Legs that failed/timed out — named quietly in UI. */
    val failed: Set<Marketplace>,
)

object NftMarketplacePolicy {
    const val TON_CHAIN_ID: Long = -17L // Wallet TON sentinel; -4 is BCH.

    val REDIRECTS: List<MarketRedirect> = listOf(
        MarketRedirect(
            name = "Rarible",
            chainName = "Ethereum",
            url = "https://rarible.com",
            canConnectInApp = true,
        ),
        MarketRedirect(
            name = "HOT Craft",
            chainName = "NEAR",
            url = "https://hotcraft.art",
            canConnectInApp = false,
        ),
    )

    private val BUY_HOSTS = setOf(
        "opensea.io", "rarible.com", "magiceden.io",
        "getgems.io", "hotcraft.art",
    )

    /** A buy/redirect URL may reach the in-app browser only
     *  if it is https on an exact marketplace host, with no
     *  userinfo phishing shape. */
    fun allowedBuyUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.any { it.isWhitespace() || it.isISOControl() }) {
            return false
        }
        val uri = runCatching { java.net.URI(trimmed) }.getOrNull()
            ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (uri.userInfo != null) return false
        // A marketplace page never needs a non-standard port
        // or a fragment; both are phishing/redirect dressing.
        if (uri.port != -1 && uri.port != 443) return false
        if (uri.fragment != null) return false
        val host = uri.host?.lowercase() ?: return false
        return host in BUY_HOSTS
    }

    /** Artwork/metadata URL: ipfs/ar resolved, https only. */
    fun httpsUrl(raw: String?): String? =
        NftMedia.resolve(raw)?.takeIf {
            it.startsWith("https://", ignoreCase = true)
        }

    /**
     * Exact price figure from raw units — BigDecimal only,
     * never float. Adaptive precision so a tiny price never
     * rounds to "0": >=1000 whole, >=1 three places, >=0.01
     * four, below that six significant decimals trimmed.
     */
    fun formatPrice(raw: BigInteger, decimals: Int, symbol: String): String {
        if (raw.signum() <= 0 || decimals !in 0..36) return "0 $symbol"
        val value = BigDecimal(raw).movePointLeft(decimals)
        val scaled = when {
            value >= BigDecimal(1000) ->
                value.setScale(0, RoundingMode.HALF_UP)
            value >= BigDecimal.ONE ->
                value.setScale(3, RoundingMode.HALF_UP)
            value >= BigDecimal("0.01") ->
                value.setScale(4, RoundingMode.HALF_UP)
            else -> {
                // Keep six significant decimals even below
                // 0.000001: a positive price must never render
                // as zero (1 wei is small, not free).
                val adjustedExponent =
                    value.precision() - value.scale() - 1
                val scale = (5 - adjustedExponent).coerceIn(6, 36)
                value.setScale(scale, RoundingMode.HALF_UP)
            }
        }
        val text = scaled.stripTrailingZeros().toPlainString()
        return "$text $symbol"
    }

    /** C1: a listing tile may render only when it can
     *  actually display — real https artwork, a price, a
     *  name and an allowed exact-item buy page. Anything
     *  else is a broken/random tile (Bawa: only
     *  displayable NFTs), so it never reaches the grid. */
    fun isDisplayable(listing: MarketListing): Boolean =
        listing.name.isNotBlank() &&
            listing.priceText.isNotBlank() &&
            httpsUrl(listing.imageUrl) != null &&
            allowedBuyUrl(listing.buyUrl)

    fun displayable(listings: List<MarketListing>): List<MarketListing> =
        listings.filter { isDisplayable(it) }

    /** Search over listings: name, collection, marketplace,
     *  chain, contract, token — what the tile shows. */
    fun filter(listings: List<MarketListing>, query: String): List<MarketListing> {
        val q = query.trim()
        if (q.isEmpty()) return listings
        return listings.filter {
            it.name.contains(q, ignoreCase = true) ||
                (it.collectionName ?: "").contains(q, ignoreCase = true) ||
                it.marketplace.displayName.contains(q, ignoreCase = true) ||
                it.chainName.contains(q, ignoreCase = true) ||
                it.contract.contains(q, ignoreCase = true) ||
                it.tokenId.contains(q, ignoreCase = true)
        }
    }

    /**
     * BH-212: the Listed chips are the marketplaces the
     * wallet supports, always — never derived from whichever
     * listings happened to arrive. A leg that failed keeps
     * its chip and says so; it does not silently vanish and
     * read as "not supported".
     */
    fun chipMarkets(): List<Marketplace> = Marketplace.entries

    /**
     * BH-212: a partial result (a leg failed) is never
     * cached — caching it froze "no OpenSea" in place for
     * the cache TTL after one transient mint/rate failure.
     */
    fun shouldCache(result: MarketResult): Boolean =
        result.listings.isNotEmpty() && result.failed.isEmpty()

    /** BH-214: Buy only where the in-app browser can
     *  connect this wallet; View + honest line elsewhere. */
    enum class BuyKind { BUY_CONNECT, VIEW_ONLY }

    fun buyKind(listing: MarketListing): BuyKind =
        if (listing.canConnectInApp && allowedBuyUrl(listing.buyUrl)) {
            BuyKind.BUY_CONNECT
        } else {
            BuyKind.VIEW_ONLY
        }

    /** Round-robin by marketplace so one leg's cheapest
     *  eight never bury the others below the fold. */
    fun interleave(listings: List<MarketListing>): List<MarketListing> {
        val queues = Marketplace.entries.map { market ->
            listings.filter { it.marketplace == market }
        }.filter { it.isNotEmpty() }
        val out = mutableListOf<MarketListing>()
        var round = 0
        while (out.size < listings.size) {
            for (queue in queues) queue.getOrNull(round)?.let { out += it }
            round++
        }
        return out
    }
}

class NftMarketplaceService(
    /** OpenSea read through NftService's per-device key. */
    private val openSeaJson: suspend (String) -> JsonObject,
    /** Keyless JSON GET seam (fixtures inject fakes). */
    private val getJson: suspend (String) -> JsonElement = ::defaultGetJson,
) {

    /** All legs in parallel, each bounded and fail-soft:
     *  one marketplace down never blanks the others. */
    suspend fun fetchListings(): MarketResult = coroutineScope {
        val legs = listOf(
            Marketplace.OPENSEA to async { leg { fetchOpenSea() } },
            Marketplace.MAGIC_EDEN to async { leg { fetchMagicEden() } },
            Marketplace.GETGEMS to async { leg { fetchGetgems() } },
        )
        val listings = mutableListOf<MarketListing>()
        val failed = mutableSetOf<Marketplace>()
        for ((market, deferred) in legs) {
            val result = deferred.await()
            if (result == null) failed += market else listings += result
        }
        MarketResult(
            listings = NftMarketplacePolicy.interleave(
                listings.distinctBy { it.buyUrl }
                    .filter { NftMarketplacePolicy.isDisplayable(it) },
            ),
            failed = failed,
        )
    }

    private suspend fun leg(
        block: suspend () -> List<MarketListing>,
    ): List<MarketListing>? = try {
        withTimeoutOrNull(LEG_BUDGET_MS) { block() }
            ?.takeIf { it.isNotEmpty() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    // ---------- OpenSea (EVM, connectable) ----------

    private suspend fun fetchOpenSea(): List<MarketListing> =
        coroutineScope {
            // Collections and metadata joins run in parallel;
            // NftService's gate still caps OpenSea reads at 2
            // concurrent, so this bounds wall time without
            // hammering the per-device key's rate limit.
            OPENSEA_COLLECTIONS.map { collection ->
                async {
                    val root = try {
                        openSeaJson(
                            "/api/v2/listings/collection/" +
                                "${collection.slug}/all?limit=20",
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        return@async emptyList()
                    }
                    // BH-212: join metadata for more
                    // candidates than will show, retry a
                    // failed join once, and keep the first
                    // displayable ones — one metadata failure
                    // used to zero a collection (image-less
                    // listings are filtered as undisplayable).
                    parseOpenSeaListings(root, collection)
                        .take(PER_COLLECTION * 2)
                        .map { listing ->
                            async {
                                var meta: JsonObject? = null
                                for (attempt in 0..1) {
                                    try {
                                        meta = openSeaJson(
                                            "/api/v2/chain/" +
                                                "${collection.chainSlug}" +
                                                "/contract/${listing.contract}" +
                                                "/nfts/${listing.tokenId}",
                                        )
                                        break
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        if (attempt == 1) meta = null
                                    }
                                }
                                if (meta == null) {
                                    listing
                                } else {
                                    applyOpenSeaMetadata(listing, meta)
                                }
                            }
                        }
                        .map { it.await() }
                        .filter { NftMarketplacePolicy.isDisplayable(it) }
                        .take(PER_COLLECTION)
                }
            }.flatMap { it.await() }
        }

    // ---------- Magic Eden (Solana, keyless) ----------

    private suspend fun fetchMagicEden(): List<MarketListing> {
        val out = mutableListOf<MarketListing>()
        for (symbol in MAGIC_EDEN_COLLECTIONS) {
            val root = try {
                getJson(
                    "https://api-mainnet.magiceden.dev/v2/collections/" +
                        "$symbol/listings?offset=0&limit=8",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                continue
            }
            out += parseMagicEdenListings(root).take(PER_COLLECTION)
        }
        return out
    }

    // ---------- Getgems (TON, via TON Center keyless) ----------

    /** TON Center keyless reads are rate-limited to about
     *  one request per second per IP (live-proven 19 Dec:
     *  items+items+sales in one burst -> sales HTTP 429,
     *  whole leg empty). Pace TON calls and retry a 429
     *  once, honouring Retry-After when sent. */
    private suspend fun tonGetJson(url: String): JsonElement {
        var last: Exception? = null
        for (attempt in 0..1) {
            try {
                return getJson(url)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                last = e
                val http = e as? NftHttpException
                if (http?.code != 429 || attempt == 1) throw e
                delay(
                    (http.retryAfterMs ?: TON_PACE_MS)
                        .coerceIn(TON_PACE_MS, 10_000L),
                )
            }
        }
        throw last ?: IllegalStateException("TON read failed")
    }

    private suspend fun fetchGetgems(): List<MarketListing> {
        val candidates = mutableListOf<JsonObject>()
        for ((index, offset) in listOf(0, 100).withIndex()) {
            if (index > 0) delay(TON_PACE_MS)
            val root = try {
                tonGetJson(
                    "https://toncenter.com/api/v3/nft/items" +
                        "?include_on_sale=true&limit=100&offset=$offset",
                ).jsonObject
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                break
            }
            candidates += tonOnSaleItems(root)
            if (candidates.size >= TON_CANDIDATES) break
        }
        if (candidates.isEmpty()) return emptyList()
        val saleContracts = candidates.mapNotNull {
            it["sale_contract_address"]?.jsonPrimitive?.contentOrNull
        }.distinct().take(TON_CANDIDATES)
        if (saleContracts.isEmpty()) return emptyList()
        delay(TON_PACE_MS)
        val salesRoot = tonGetJson(
            "https://toncenter.com/api/v3/nft/sales?" +
                saleContracts.joinToString("&") { "address=$it" },
        ).jsonObject
        val sales = parseTonSales(salesRoot)
        val priced = candidates.mapNotNull { item ->
            val address = item["address"]?.jsonPrimitive?.contentOrNull
                ?: return@mapNotNull null
            val sale = sales[address] ?: return@mapNotNull null
            Triple(item, address, sale)
        }.sortedBy { it.third.priceNano }
        val out = mutableListOf<MarketListing>()
        for ((item, address, sale) in priced) {
            if (out.size >= PER_MARKETPLACE) break
            val uri = (item["content"] as? JsonObject)
                ?.get("uri")?.jsonPrimitive?.contentOrNull
            val metaUrl = NftMarketplacePolicy.httpsUrl(uri) ?: continue
            val meta = try {
                getJson(metaUrl).jsonObject
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                continue
            }
            parseTonListing(address, sale, meta)?.let { out += it }
        }
        return out
    }

    companion object {
        const val LEG_BUDGET_MS: Long = 25_000L
        const val PER_COLLECTION: Int = 4
        const val PER_MARKETPLACE: Int = 8
        const val TON_CANDIDATES: Int = 24
        const val TON_PACE_MS: Long = 1_100L

        /** One curated OpenSea collection + its chain. */
        data class OpenSeaCollection(
            val slug: String,
            val name: String,
            val chainSlug: String,
            val chainId: Long,
            val chainName: String,
        )

        /** Curated, recognisable collections (slugs from
         *  opensea.io collection URLs, checked 19 Dec 2026;
         *  onchain-gaias gives an affordable Base floor so
         *  the connect-and-buy path is not blue-chip-only).
         *  A slug that stops answering drops quietly —
         *  never a guessed replacement. */
        val OPENSEA_COLLECTIONS: List<OpenSeaCollection> = listOf(
            OpenSeaCollection(
                "boredapeyachtclub", "Bored Ape Yacht Club",
                "ethereum", 1L, "Ethereum",
            ),
            OpenSeaCollection(
                "pudgypenguins", "Pudgy Penguins",
                "ethereum", 1L, "Ethereum",
            ),
            OpenSeaCollection(
                "azuki", "Azuki", "ethereum", 1L, "Ethereum",
            ),
            OpenSeaCollection(
                "onchain-gaias", "onchain gaias",
                "base", 8453L, "Base",
            ),
        )
        val MAGIC_EDEN_COLLECTIONS: List<String> = listOf(
            "okay_bears", "mad_lads",
        )

        private suspend fun defaultGetJson(url: String): JsonElement =
            NftService.httpJson(
                Request.Builder().url(url).get()
                    .header("Accept", "application/json")
                    .header("User-Agent", "BawaWallet/1.0 (Android)")
                    .build(),
                com.bawa.wallet.net.HouseHttp.STANDARD_BODY_BYTES,
                "NFT marketplace",
                // TON metadata URIs are marketplace-supplied;
                // never let one point the wallet at a LAN or
                // loopback address. Fixed endpoints are public.
                publicHostsOnly = true,
            )

        private fun str(obj: JsonObject?, field: String): String? =
            obj?.get(field)?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }

        /** Listing text is untrusted: strip controls and cap
         *  lengths before it reaches Compose or semantics. */
        private fun cleanText(value: String?, max: Int): String? =
            value?.filter { !it.isISOControl() }
                ?.trim()?.take(max)?.takeIf { it.isNotBlank() }

        private fun cleanDescription(value: String?): String? =
            value?.filter { it == '\n' || !it.isISOControl() }
                ?.trim()?.take(1_000)?.takeIf { it.isNotBlank() }

        private fun attributesOf(array: JsonArray?): List<NftAttribute> =
            array?.take(24)?.mapNotNull { element ->
                val attr = element as? JsonObject ?: return@mapNotNull null
                val trait = cleanText(str(attr, "trait_type"), 48)
                    ?: return@mapNotNull null
                NftAttribute(
                    trait,
                    cleanText(str(attr, "value"), 96) ?: "",
                )
            } ?: emptyList()

        private val EVM_ADDRESS = Regex("0x[0-9a-fA-F]{40}")
        private val SOLANA_ADDRESS =
            Regex("[1-9A-HJ-NP-Za-km-z]{32,44}")
        private val TON_RAW_ADDRESS =
            Regex("-?[0-9]+:[0-9a-fA-F]{64}")

        /**
         * Pure parse: OpenSea collection listings, cheapest
         * first (the endpoint sorts by best price; re-sorted
         * here so the tile order never trusts the wire).
         * Bundle/criteria offers (itemType 4/5) and
         * non-active orders are dropped — the redirect must
         * land on one buyable NFT.
         */
        fun parseOpenSeaListings(
            root: JsonObject,
            collection: OpenSeaCollection,
        ): List<MarketListing> {
            val collectionName = collection.name
            val array = root["listings"] as? JsonArray ?: return emptyList()
            val parsed = array.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val status = str(obj, "status")
                if (status != null && !status.equals("ACTIVE", true)) {
                    return@mapNotNull null
                }
                val chain = str(obj, "chain")
                if (chain != null &&
                    !chain.equals(collection.chainSlug, true)
                ) {
                    return@mapNotNull null
                }
                val current = (obj["price"] as? JsonObject)
                    ?.get("current") as? JsonObject
                    ?: return@mapNotNull null
                val raw = str(current, "value")?.toBigIntegerOrNull()
                    ?: return@mapNotNull null
                if (raw.signum() <= 0) return@mapNotNull null
                val decimals = current["decimals"]?.jsonPrimitive
                    ?.contentOrNull?.toIntOrNull() ?: 18
                if (decimals !in 0..36) return@mapNotNull null
                val currency = str(current, "currency") ?: "ETH"
                if (!currency.matches(Regex("[A-Za-z0-9]{1,12}"))) {
                    return@mapNotNull null
                }
                val params = (obj["protocol_data"] as? JsonObject)
                    ?.get("parameters") as? JsonObject
                    ?: return@mapNotNull null
                val offer = (params["offer"] as? JsonArray)
                    ?.firstOrNull() as? JsonObject
                    ?: return@mapNotNull null
                val itemType = offer["itemType"]?.jsonPrimitive
                    ?.contentOrNull?.toIntOrNull()
                // Require a concrete ERC-721/1155 offer. A
                // missing type could be a criteria order whose
                // identifier is not one buyable token.
                if (itemType !in setOf(2, 3)) {
                    return@mapNotNull null
                }
                val contract = str(offer, "token") ?: return@mapNotNull null
                val tokenId = str(offer, "identifierOrCriteria")
                    ?: return@mapNotNull null
                if (!contract.matches(EVM_ADDRESS) ||
                    !tokenId.matches(Regex("[0-9]{1,78}"))
                ) {
                    return@mapNotNull null
                }
                // Sort by normalized value, never raw units:
                // mixed-decimal payment tokens would otherwise
                // rank a dearer listing as the floor.
                BigDecimal(raw).movePointLeft(decimals) to MarketListing(
                    marketplace = Marketplace.OPENSEA,
                    chainId = collection.chainId,
                    chainName = collection.chainName,
                    name = "$collectionName #$tokenId",
                    collectionName = collectionName,
                    imageUrl = null,
                    priceText = NftMarketplacePolicy.formatPrice(
                        raw, decimals, currency,
                    ),
                    contract = contract,
                    tokenId = tokenId,
                    seller = str(params, "offerer")
                        ?.takeIf { it.matches(EVM_ADDRESS) },
                    buyUrl = "https://opensea.io/item/" +
                        "${collection.chainSlug}/$contract/$tokenId",
                    canConnectInApp = true,
                    // Rarible's bare token URL is its
                    // Ethereum form; other chains get no
                    // guessed alternate page.
                    altBuyUrl = if (collection.chainId == 1L) {
                        "https://rarible.com/token/$contract:$tokenId"
                    } else {
                        null
                    },
                    altMarketplaceName = if (collection.chainId == 1L) {
                        "Rarible"
                    } else {
                        null
                    },
                    priceRaw = raw,
                    priceDecimals = decimals,
                    priceCurrency = currency,
                    // Seaport consideration token: zero =
                    // native, otherwise the ERC-20 (WETH…).
                    paymentToken = ((params["consideration"] as? JsonArray)
                        ?.firstOrNull() as? JsonObject)
                        ?.let { str(it, "token") }
                        ?.takeIf { it.matches(EVM_ADDRESS) },
                )
            }
            return parsed.sortedBy { it.first }
                .distinctBy { it.second.contract.lowercase() to it.second.tokenId }
                .map { it.second }
        }

        /** Pure: fold OpenSea NFT metadata into a listing. */
        fun applyOpenSeaMetadata(
            listing: MarketListing,
            root: JsonObject,
        ): MarketListing {
            val nft = (root["nft"] as? JsonObject) ?: root
            return listing.copy(
                name = cleanText(str(nft, "name"), 120) ?: listing.name,
                imageUrl = NftMarketplacePolicy.httpsUrl(
                    str(nft, "display_image_url") ?: str(nft, "image_url"),
                ),
                description = cleanDescription(str(nft, "description")),
                attributes = attributesOf(
                    (nft["traits"] as? JsonArray)
                        ?: (nft["attributes"] as? JsonArray),
                ),
            )
        }

        /** Pure parse: Magic Eden Solana listings page. */
        fun parseMagicEdenListings(root: JsonElement): List<MarketListing> {
            val array = root as? JsonArray ?: return emptyList()
            val parsed = array.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val mint = str(obj, "tokenMint") ?: return@mapNotNull null
                if (!mint.matches(SOLANA_ADDRESS)) {
                    return@mapNotNull null
                }
                val raw = ((obj["priceInfo"] as? JsonObject)
                    ?.get("solPrice") as? JsonObject)
                    ?.let { str(it, "rawAmount") }?.toBigIntegerOrNull()
                    ?: return@mapNotNull null
                if (raw.signum() <= 0) return@mapNotNull null
                val token = obj["token"] as? JsonObject
                raw to MarketListing(
                    marketplace = Marketplace.MAGIC_EDEN,
                    chainId = NftService.SOLANA_CHAIN_ID,
                    chainName = "Solana",
                    name = cleanText(str(token, "name"), 120)
                        ?: "Collectible",
                    collectionName = cleanText(
                        str(token, "collectionName"), 80,
                    ),
                    imageUrl = NftMarketplacePolicy.httpsUrl(
                        str(token, "image"),
                    ),
                    priceText = NftMarketplacePolicy.formatPrice(
                        raw, 9, "SOL",
                    ),
                    contract = mint,
                    tokenId = mint,
                    seller = str(obj, "seller")
                        ?.takeIf { it.matches(SOLANA_ADDRESS) },
                    buyUrl = "https://magiceden.io/item-details/$mint",
                    canConnectInApp = false,
                    description = cleanDescription(
                        str(token, "description"),
                    ),
                    attributes = attributesOf(
                        token?.get("attributes") as? JsonArray,
                    ),
                )
            }
            return parsed.sortedBy { it.first }
                .distinctBy { it.second.tokenId }
                .map { it.second }
        }

        /** Pure: TON Center items that are actually on sale
         *  through a sale contract (include_on_sale only
         *  flags; it does not filter). */
        fun tonOnSaleItems(root: JsonObject): List<JsonObject> {
            val array = root["nft_items"] as? JsonArray ?: return emptyList()
            return array.mapNotNull { it as? JsonObject }.filter { item ->
                item["on_sale"]?.jsonPrimitive?.contentOrNull == "true" &&
                    str(item, "address")?.matches(TON_RAW_ADDRESS) == true &&
                    str(item, "sale_contract_address")
                        ?.matches(TON_RAW_ADDRESS) == true
            }
        }

        data class TonSale(
            val priceNano: BigInteger,
            val friendlyAddress: String?,
            val seller: String?,
        )

        /** Pure parse: TON Center sales, keyed by NFT raw
         *  address. Completed sales are dropped. */
        fun parseTonSales(root: JsonObject): Map<String, TonSale> {
            val array = root["nft_sales"] as? JsonArray ?: return emptyMap()
            val book = root["address_book"] as? JsonObject
            val out = mutableMapOf<String, TonSale>()
            for (element in array) {
                val obj = element as? JsonObject ?: continue
                val nftAddress = str(obj, "nft_address")
                    ?.takeIf { it.matches(TON_RAW_ADDRESS) } ?: continue
                val details = obj["details"] as? JsonObject ?: continue
                if (details["is_complete"]?.jsonPrimitive
                        ?.contentOrNull == "true"
                ) {
                    continue
                }
                val price = str(details, "full_price")
                    ?.toBigIntegerOrNull() ?: continue
                if (price.signum() <= 0) continue
                val friendly = (book?.get(nftAddress) as? JsonObject)
                    ?.let { str(it, "user_friendly") }
                out[nftAddress] = TonSale(
                    priceNano = price,
                    friendlyAddress = friendly,
                    seller = str(obj, "nft_owner_address")
                        ?.takeIf { it.matches(TON_RAW_ADDRESS) },
                )
            }
            return out
        }

        /** Pure: one TON listing from sale + metadata JSON.
         *  Requires a real name, https art and a friendly
         *  address for the exact Getgems page — a listing
         *  that cannot be shown or opened is not shown. */
        fun parseTonListing(
            rawAddress: String,
            sale: TonSale,
            metadata: JsonObject,
        ): MarketListing? {
            if (!rawAddress.matches(TON_RAW_ADDRESS)) return null
            val name = cleanText(str(metadata, "name"), 120)
                ?: return null
            val image = NftMarketplacePolicy.httpsUrl(
                str(metadata, "image"),
            ) ?: return null
            val friendly = sale.friendlyAddress
                ?.takeIf { it.matches(Regex("[A-Za-z0-9_\\-]{48}")) }
                ?: return null
            return MarketListing(
                marketplace = Marketplace.GETGEMS,
                chainId = NftMarketplacePolicy.TON_CHAIN_ID,
                chainName = "TON",
                name = name,
                collectionName = cleanText(
                    str(metadata, "collection"), 80,
                ),
                imageUrl = image,
                priceText = NftMarketplacePolicy.formatPrice(
                    sale.priceNano, 9, "TON",
                ),
                contract = friendly,
                tokenId = rawAddress,
                seller = sale.seller,
                buyUrl = "https://getgems.io/nft/$friendly",
                canConnectInApp = false,
                description = cleanDescription(
                    str(metadata, "description"),
                ),
                attributes = attributesOf(
                    metadata["attributes"] as? JsonArray,
                ),
            )
        }
    }
}
