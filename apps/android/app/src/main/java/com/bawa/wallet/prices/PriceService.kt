package com.bawa.wallet.prices

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.data.PriceEntity
import com.bawa.wallet.data.AppDatabase
import com.bawa.wallet.tokens.TokenRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigDecimal
import java.math.BigInteger

/** One balance to value: [contract] is null for the native asset. */
data class ValuationEntry(
    val chainId: Long,
    val contract: String?,
    val rawAmount: BigInteger,
    val decimals: Int,
)

/**
 * DexScreener prices (keyless). For each token, the deepest-liquidity pair
 * where the token is the base token on the right chain wins, subject to
 * the [PairPriceSanity] cross-pair check. Native assets are priced
 * through their wrapped contracts (WETH / WBNB / WPOL).
 *
 * RP2-5 (audit 2026-12): queries are CHAIN-SCOPED —
 * `tokens/v1/{chain}/{address}` calls, the same chain-scoping discipline
 * MarketService's token-pairs calls proved. The previous pattern
 * (one cross-chain `latest/dex/tokens` call) shared its 30-pair
 * response cap across all chains, and same-address copycat tokens
 * on other chains (PulseChain measured) flooded the window and
 * crowded the real pairs out — prices for high-collision tokens
 * appeared and disappeared between refreshes. On a chain-scoped
 * endpoint the flooding is impossible by construction, and the
 * WB-12 splits the old per-chain batch into one contract
 * per request (grouped, capped, shuffled — see
 * fetchChainPairs); the S8/VU2 stash discipline (changes,
 * sparkline, icons ride the prices payload, zero extra
 * requests) is unchanged.
 */
class PriceService(
    private val db: AppDatabase? = null,
    private val getElement: suspend (String) -> JsonElement = ::defaultGetElement,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    /** S8: 24h changes, cached in memory under the ChangeCache discipline. */
    private val changeCache = ChangeCache<Pair<Long, String>>(nowMillis = nowMillis)

    // Price resilience (15 Dec 2026): one fan-out at a time,
    // a short payload TTL, and a failure cooldown. Before
    // this, the balance observer and refreshAll could run
    // duplicate per-contract fan-outs concurrently, and a
    // failed fetchPrices was re-fired in full by the
    // changes/sparkline/icon legs (four fan-outs against a
    // rate limiter, then blank rows). The mutex serialises
    // the fan-out; the second caller lands on the TTL cache;
    // after a failure the cooldown short-circuits with a
    // typed 429 instead of touching the network, honouring
    // the server's Retry-After (FetchBackoff).
    private val fetchMutex = Mutex()
    private var lastPairsWanted: Set<Pair<Long, String>>? = null
    private var lastPairs: List<JsonObject> = emptyList()
    private var lastPairsAtMillis: Long = 0L
    private var consecutiveFailures: Int = 0
    private var cooldownUntilMillis: Long = 0L

    /**
     * Diagnosability: the last DexScreener fan-out failure
     * (typed HTTP code when there is one), cleared by the
     * next clean fan-out. A dead price source previously
     * left no trace anywhere.
     */
    @Volatile
    // SA-05: diagnostics only, never a user sink.
    internal var lastPriceFailure: String? = null
        private set

    /**
     * Batch 9: keys (contract + native view) whose
     * uncorroborated single-pool Dex price the last
     * fetchPrices dropped. The publish merge subtracts
     * these so cached/previous figures cannot resurrect
     * a dropped broken price within the session.
     */
    @Volatile
    var lastDroppedUncorroborated: Set<Pair<Long, String>> = emptySet()
        private set

    /**
     * Batch 10: keys (plus native views) whose Dex figure
     * corroboration refused or replaced in the last
     * fetchPrices. Their change pill / sparkline came from
     * the same broken pool, so the cold fetchChanges /
     * fetchSparkSeries paths filter them too — a refused
     * pool must not resurrect through the side legs.
     */
    @Volatile
    var lastRefusedViews: Set<Pair<Long, String>> = emptySet()
        private set

    // VU2: sparkline series, cached under the same discipline as
    // the changes (ChangeCache's TTL + freshness rule; the class
    // itself stores BigDecimal values, so the series cache keeps
    // its own three fields and borrows the companion's isFresh).
    private var sparkValues: Map<Pair<Long, String>, List<BigDecimal>> = emptyMap()
    private var sparkWantedKey: Set<Pair<Long, String>>? = null
    private var sparkFetchedAtMillis: Long = 0L

    @Synchronized
    private fun getSpark(key: Set<Pair<Long, String>>): Map<Pair<Long, String>, List<BigDecimal>>? =
        if (sparkWantedKey == key &&
            ChangeCache.isFresh(sparkFetchedAtMillis, nowMillis(), ChangeCache.TTL_MS)
        ) {
            sparkValues
        } else {
            null
        }

    @Synchronized
    private fun putSpark(key: Set<Pair<Long, String>>, values: Map<Pair<Long, String>, List<BigDecimal>>) {
        // F-03 (AUD-058): never cache an empty map — see putChanges.
        if (values.isEmpty()) return
        sparkWantedKey = key
        sparkValues = values
        sparkFetchedAtMillis = nowMillis()
    }

    // RP2-3: DexScreener icon URLs, stashed under the exact
    // discipline of the spark stash above (same TTL rule):
    // fetchPrices/fetchChanges/fetchSparkSeries payloads carry
    // pair info images, so in the normal refresh flow fetchIcons
    // is a memory read with zero extra requests.
    private var iconValues: Map<Pair<Long, String>, String> = emptyMap()
    private var iconWantedKey: Set<Pair<Long, String>>? = null
    private var iconFetchedAtMillis: Long = 0L

    @Synchronized
    private fun getIcons(key: Set<Pair<Long, String>>): Map<Pair<Long, String>, String>? =
        if (iconWantedKey == key &&
            ChangeCache.isFresh(iconFetchedAtMillis, nowMillis(), ChangeCache.TTL_MS)
        ) {
            iconValues
        } else {
            null
        }

    @Synchronized
    private fun putIcons(key: Set<Pair<Long, String>>, values: Map<Pair<Long, String>, String>) {
        // F-03 (AUD-058): never cache an empty map — see putChanges.
        if (values.isEmpty()) return
        iconWantedKey = key
        iconValues = values
        iconFetchedAtMillis = nowMillis()
    }

    /**
     * AUD-058: an EMPTY parsed-changes map is never cached.
     * Caching one stamped the wanted set fresh for the TTL
     * with no data, so one response that happened to carry
     * no priceChange windows suppressed every change pill
     * for five minutes — SpotPrices.changesH24 already
     * follows this rule; the three PriceService stash sites
     * now share it (F-03: putSpark/putIcons gained the same
     * guard — the claim previously covered putChanges only).
     */
    private fun putChanges(
        key: Set<Pair<Long, String>>,
        values: Map<Pair<Long, String>, BigDecimal>,
    ) {
        if (values.isNotEmpty()) changeCache.put(key, values)
    }
    companion object {
        const val NATIVE_KEY = "native"

        /**
         * Price resilience: a fetched pair payload serves
         * the same wanted set for this long. Long enough to
         * absorb the observer+refreshAll duplicate and the
         * four-leg refresh sequence, short enough that a
         * deliberate pull-to-refresh a few seconds later
         * still reads fresh prices.
         */
        const val PAIRS_TTL_MS: Long = 20_000L

        private val DEX_CHAIN_IDS = com.bawa.wallet.market.DexChainIds.BY_CHAIN

        /**
         * Wrapped-native contract used to price each chain's native asset.
         *
         * DSGN-307 (Mantle): native MNT is priced from the
         * WMNT pair. That parity is no longer an assumption
         * — proven on-chain 11 Dec 2026 (bugfix-ui/
         * fragments/fixall-probes.md): WMNT
         * 0x78c1b0C915c4FAA5FffA6CAbf0219DA63d7f4cb8
         * totalSupply and the contract's native MNT balance
         * were exactly equal (11,753,197,419,062,401,885,
         * 806,164 base units, ratio 1.0), so 1 WMNT is
         * backed by 1 MNT held in the contract and the
         * WMNT pair price IS the MNT price by construction.
         * [nativePriceSourceLabel] states that source
         * wherever a native price's provenance is shown.
         */
        /**
         * Noob hunt (15 Dec 2026): wrapped natives for chains
         * the bundled registry carries no tokens for — the
         * reason most native rows showed no price at all
         * (18 of 31 chains; Bawa: "price was not loading
         * for any token"). Each contract verified live
         * 15 Dec 2026: DexScreener pair on the chain's own
         * slug + on-chain symbol()/decimals() via the
         * chain's bundled RPC (WSEI, CELO native-asset
         * contract, WETH World/Manta, wS, WXPL).
         * Kept here, not in TokenRegistry, so the registry
         * digest pin and its live-verification contract are
         * untouched; these are price sources only, never
         * offered as sendable registry tokens.
         */
        private val EXTRA_WRAPPED_NATIVES: Map<Long, String> = mapOf(
            1329L to "0xE30feDd158A2e3b13e9badaeABaFc5516e95e8C7", // WSEI
            42220L to "0x471EcE3750Da237f93B8E339c536989b8978a438", // CELO
            480L to "0x4200000000000000000000000000000000000006", // WETH
            146L to "0x039e2fB66102314Ce7b64Ce5Ce3E5183bc94aD38", // wS
            9745L to "0x6100E367285b01F48D07953803A2d8dCA5D19873", // WXPL
            169L to "0x0Dc808adcE2099A9F62AA87D9670745AbA741746", // WETH
            // LAUNCH: MON/HYPE/OKB were honestly
            // unpriced — wrapped contracts now registered
            // (canonical addresses, research 15 Dec 2026);
            // MON/HYPE price via DexScreener/GT slugs that
            // already existed, OKB via OKX public ticker
            // + DefiLlama.
            143L to "0x3bd359C1119dA7Da1D913D1C4D2B7c461115433A", // WMON
            999L to "0x5555555555555555555555555555555555555555", // WHYPE
            196L to "0xe538905cf8410324e03a5a23c1c177a474d59b2b", // WOKB
        )

        fun wrappedNative(chainId: Long): String? {
            val preferred = when (chainId) {
                137L -> "WPOL"
                56L -> "WBNB"
                43114L -> "WAVAX"
                5000L -> "WMNT"
                100L -> "WXDAI"
                1329L -> "WSEI"
                42220L -> "CELO"
                146L -> "wS"
                9745L -> "WXPL"
                143L -> "WMON"
                999L -> "WHYPE"
                196L -> "WOKB"
                else -> "WETH"
            }
            return TokenRegistry.forChain(chainId)
                .firstOrNull { it.symbol == preferred }?.contract
                ?: EXTRA_WRAPPED_NATIVES[chainId]
        }

        /**
         * Same-asset reference for native pricing when a
         * chain has no wrapped-native contract to read:
         * ETH is ETH on Abstract/Ink/Unichain/Robinhood,
         * BNB is BNB on opBNB. The reference contract's
         * price IS the native asset's price; the label
         * below states the source. Stable natives
         * (Arc USDC, Stable USDT0, Tempo USD) are dollar
         * tokens by construction and price at $1.
         */
        fun nativeReference(chain: Chain): Pair<Long, String>? = when {
            wrappedNative(chain.chainId) != null -> null
            chain.nativeSymbol == "ETH" ->
                1L to TokenRegistry.forChain(1L)
                    .first { it.symbol == "WETH" }.contract.lowercase()
            chain.nativeSymbol == "BNB" ->
                56L to TokenRegistry.forChain(56L)
                    .first { it.symbol == "WBNB" }.contract.lowercase()
            else -> null
        }

        fun isStableNative(chain: Chain): Boolean =
            wrappedNative(chain.chainId) == null &&
                chain.nativeSymbol in setOf("USDC", "USDT0", "USD")

        /**
         * DSGN-307: the stated source of a chain's native
         * price, for any surface that shows provenance.
         * Mantle names the proven WMNT parity explicitly;
         * other wrapped-native chains name their wrapped
         * pair; a chain with no wrapped contract in the
         * registry has no native price source here and
         * the label says so rather than inventing one.
         */
        fun nativePriceSourceLabel(chainId: Long): String = when {
            chainId == 5000L ->
                "MNT priced from the WMNT pair (1 WMNT = 1 MNT, fully backed)"
            wrappedNative(chainId) != null -> {
                val symbol = TokenRegistry.forChain(chainId)
                    .firstOrNull {
                        it.contract.equals(wrappedNative(chainId), ignoreCase = true)
                    }?.symbol ?: when (chainId) {
                        1329L -> "WSEI"
                        42220L -> "CELO"
                        146L -> "wS"
                        9745L -> "WXPL"
                        143L -> "WMON"
                        999L -> "WHYPE"
                        196L -> "WOKB"
                        else -> "WETH"
                    }
                "Priced from the $symbol pair"
            }
            else -> {
                val chain = Chain.byIdOrNull(chainId)
                when {
                    chain == null ->
                        "No wrapped-native price source on this network"
                    isStableNative(chain) ->
                        "Dollar token — priced at $1"
                    nativeReference(chain) != null ->
                        "Priced from the ${chain.nativeSymbol} reference pair"
                    else -> "No wrapped-native price source on this network"
                }
            }
        }

        /**
         * Normalises a DexScreener response to its pair objects:
         * the chain-scoped endpoints return a bare array, the
         * legacy cross-chain endpoint an object with a `pairs`
         * key. Anything else is no pairs, never a guess.
         */
        fun pairsOf(root: JsonElement): List<JsonObject> = when (root) {
            // AUD-048: one non-object element in a response
            // array used to fail the WHOLE parse (the
            // .jsonObject cast throws), zeroing every price
            // from that response. Skip the bad element, keep
            // the rest — the pattern SplTokens already used.
            is JsonArray -> root.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            is JsonObject -> root["pairs"]?.jsonArray
                ?.mapNotNull { runCatching { it.jsonObject }.getOrNull() } ?: emptyList()
            else -> emptyList()
        }

        /** Pure parse: (chainId, lowercase contract) -> USD price. */
        fun parsePrices(root: JsonObject, wanted: Set<Pair<Long, String>>): Map<Pair<Long, String>, BigDecimal> =
            parsePrices(pairsOf(root), wanted)

        /**
         * The pairs-list core of [parsePrices]. Every pair that
         * prices a wanted token contributes a candidate (base
         * side at priceUsd; quote side inverted through
         * priceNative — stables usually sit there); the winner
         * per token is [PairPriceSanity]'s selection over the
         * candidates, NOT a raw deepest-wins: RP2-8's broken
         * pool must not set the price when the cluster of other
         * pairs disagrees.
         */
        fun parsePrices(pairs: List<JsonObject>, wanted: Set<Pair<Long, String>>): Map<Pair<Long, String>, BigDecimal> =
            parsePricesWithCounts(pairs, wanted).first

        /**
         * Batch 10: [parsePrices] plus the VALID candidate
         * count per key (pairs that actually contributed a
         * positive price observation, base or inverted
         * quote). The corroborate-or-drop gate judges
         * cluster size by this count — counting raw pair
         * appearances (the batch-9 form) credited pairs
         * whose price was missing/corrupt or whose quote
         * side could not invert, inflating a broken
         * single pool into a fake cluster.
         */
        fun parsePricesWithCounts(
            pairs: List<JsonObject>,
            wanted: Set<Pair<Long, String>>,
        ): Pair<Map<Pair<Long, String>, BigDecimal>, Map<Pair<Long, String>, Int>> {
            val candidates = mutableMapOf<Pair<Long, String>, MutableList<PairPriceSanity.Candidate>>()
            for (pair in pairs) {
                val dexChain = pair["chainId"]?.jsonPrimitive?.content ?: continue
                val chainId = DEX_CHAIN_IDS.entries.firstOrNull { it.value == dexChain }?.key ?: continue
                // Batch 3 fault fix: non-positive is not a
                // price; a corrupt pair must not win selection
                // (or invert into a negative quote price).
                val priceUsd = pair["priceUsd"]?.jsonPrimitive?.content
                    ?.let { com.bawa.wallet.net.RemoteDecimal.parse(it) }
                    ?.takeIf { it.signum() > 0 } ?: continue
                val liquidity = pair["liquidity"]?.jsonObject?.get("usd")?.jsonPrimitive?.content
                    ?.let { com.bawa.wallet.net.RemoteDecimal.parse(it) } ?: BigDecimal.ZERO
                fun consider(address: String?, price: BigDecimal) {
                    val addr = address?.lowercase() ?: return
                    val key = chainId to addr
                    if (key !in wanted) return
                    candidates.getOrPut(key) { mutableListOf() }
                        .add(PairPriceSanity.Candidate(price, liquidity))
                }
                // Token as base: priceUsd is its price directly.
                consider(pair["baseToken"]?.jsonObject?.get("address")?.jsonPrimitive?.content, priceUsd)
                // Token as quote (stables usually sit here): price = baseUsd / basePriceInQuote.
                val priceNative = pair["priceNative"]?.jsonPrimitive?.content
                    ?.let { com.bawa.wallet.net.RemoteDecimal.parse(it) }
                if (priceNative != null && priceNative.signum() > 0) {
                    val quotePrice = priceUsd.divide(priceNative, 12, java.math.RoundingMode.HALF_UP)
                    consider(pair["quoteToken"]?.jsonObject?.get("address")?.jsonPrimitive?.content, quotePrice)
                }
            }
            // SA-06: a list that selects nothing contributes
            // no price (honest absence), never a crash.
            val prices = candidates.entries.mapNotNull { (key, list) ->
                PairPriceSanity.select(list)?.let { key to it.price }
            }.toMap()
            return prices to candidates.mapValues { it.value.size }
        }

        /**
         * RP2-3, pure parse: (chainId, lowercase contract) ->
         * the DexScreener pair image for the token, from the
         * same payloads [parsePrices] reads. A pair's `info`
         * block describes its BASE token's project, so only
         * base-side pairs contribute — a quote-side token never
         * wears the base token's image. Among base-side pairs
         * carrying an image, the deepest liquidity wins. This
         * is the fallback source [TokenIconPolicy] walks to
         * when the Trust Wallet path misses.
         */
        fun parseIcons(root: JsonObject, wanted: Set<Pair<Long, String>>): Map<Pair<Long, String>, String> =
            parseIcons(pairsOf(root), wanted)

        fun parseIcons(pairs: List<JsonObject>, wanted: Set<Pair<Long, String>>): Map<Pair<Long, String>, String> {
            val best = mutableMapOf<Pair<Long, String>, Pair<BigDecimal, String>>() // key -> (liquidity, imageUrl)
            for (pair in pairs) {
                val dexChain = pair["chainId"]?.jsonPrimitive?.content ?: continue
                val chainId = DEX_CHAIN_IDS.entries.firstOrNull { it.value == dexChain }?.key ?: continue
                val baseAddr = pair["baseToken"]?.jsonObject?.get("address")
                    ?.jsonPrimitive?.content?.lowercase() ?: continue
                val key = chainId to baseAddr
                if (key !in wanted) continue
                val imageUrl = pair["info"]?.jsonObject?.get("imageUrl")
                    ?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: continue
                val liquidity = pair["liquidity"]?.jsonObject?.get("usd")?.jsonPrimitive?.content
                    ?.let { com.bawa.wallet.net.RemoteDecimal.parse(it) } ?: BigDecimal.ZERO
                val current = best[key]
                if (current == null || liquidity > current.first) best[key] = liquidity to imageUrl
            }
            return best.mapValues { it.value.second }
        }

        /**
         * RP2-6, pure parse: a GeckoTerminal token response
         * (`GET /networks/{network}/tokens/{address}`) -> its
         * USD price. The fallback for tokens DexScreener has
         * no pairs for at all (the Gnosis registry tokens are
         * the measured case). Anything malformed is null —
         * no price, never an estimate.
         */
        /** LAUNCH pure parse: Binance ticker/price. */
        fun parseBinanceTicker(root: JsonObject): BigDecimal? =
            root["price"]?.jsonPrimitive?.content
                ?.let { com.bawa.wallet.net.RemoteDecimal.parse(it) }
                ?.takeIf { it.signum() > 0 }

        /** LAUNCH pure parse: OKX public ticker (data[0].last). */
        fun parseOkxTicker(root: JsonObject): BigDecimal? =
            (root["data"] as? JsonArray)?.firstOrNull()
                ?.let { it as? JsonObject }?.get("last")
                ?.jsonPrimitive?.content
                ?.let { com.bawa.wallet.net.RemoteDecimal.parse(it) }
                ?.takeIf { it.signum() > 0 }

        /** LAUNCH pure parse: DefiLlama coins current price. */
        fun parseDefiLlamaPrice(root: JsonObject): BigDecimal? =
            root["coins"]?.jsonObject?.values?.firstOrNull()
                ?.let { it as? JsonObject }?.get("price")
                ?.jsonPrimitive?.content
                ?.let { com.bawa.wallet.net.RemoteDecimal.parse(it) }
                ?.takeIf { it.signum() > 0 }

        fun parseGtTokenPrice(root: JsonObject): BigDecimal? =
            root["data"]?.jsonObject?.get("attributes")?.jsonObject
                ?.get("price_usd")?.jsonPrimitive?.content
                ?.let { com.bawa.wallet.net.RemoteDecimal.parse(it) }
                ?.takeIf { it.signum() > 0 }

        /** Dex vs GT reconciliation: agreement keeps Dex;
         * >2x disagreement takes GT (broken-pool guard). */
        fun reconciledPrice(dex: BigDecimal?, gt: BigDecimal): BigDecimal =
            if (dex == null || dex.signum() <= 0) gt
            else if (dex > gt.multiply(BigDecimal(2)) ||
                gt > dex.multiply(BigDecimal(2))
            ) gt else dex

        /** Batch 9 pure parse: CoinGecko simple/price spot
         *  for one native id ({id:{usd:…}}). */
        fun parseCoinGeckoSpot(root: JsonObject, id: String): BigDecimal? =
            root[id]?.jsonObject?.get("usd")?.jsonPrimitive?.content
                ?.let { com.bawa.wallet.net.RemoteDecimal.parse(it) }
                ?.takeIf { it.signum() > 0 }

        /**
         * Batch 9 (live-found on Home): CELO showed $800.39
         * vs real $0.049 — DexScreener's single Ubeswap pair
         * reports an inverted priceUsd, and when the GT
         * cross-check leg failed (keyless 429) the broken
         * figure published as fact and cached. Rule for
         * extra wrapped natives: a Dex price from a pair
         * cluster (>=3 candidates) stands; below that it
         * needs an independent reference (GT, else
         * CoinGecko native spot) and reconciles against it;
         * with NO reference the price is dropped — honest
         * absence, never a possibly-inverted pool figure.
         */
        fun corroboratedNativePrice(
            dex: BigDecimal?,
            candidateCount: Int,
            gt: BigDecimal?,
            coinGecko: BigDecimal?,
        ): BigDecimal? {
            if (dex != null && dex.signum() > 0 && candidateCount >= 3) {
                return dex
            }
            val reference = gt?.takeIf { it.signum() > 0 }
                ?: coinGecko?.takeIf { it.signum() > 0 }
                ?: return null
            return reconciledPrice(dex, reference)
        }

        /**
         * Batch 10 generalisation of the batch-9 CELO rule.
         * Live sweep (minor12h/batch10/price-sweep.py, all
         * 114 registry + 9 extra wrapped + natives vs
         * DefiLlama): DexScreener tokens/v1 returns ONE
         * pair per contract, so a pair cluster almost
         * never forms from the fan-out alone — Linea USDC
         * priced $3.04 and Scroll USDC $2.33 from single
         * broken SyncSwap pools, Celo USD₮ $0.918 and
         * Mantle USDT0 $0.940 from thin pools, all
         * publishable under the extra-natives-only rule.
         * Every registry / wrapped-native / extra-native
         * key is therefore corroborate-or-drop: cluster
         * >=3 stands; below that an independent reference
         * (CoinGecko canonical id, else GeckoTerminal
         * token price) reconciles at the 2x gate; no
         * reference = dropped, never a possibly-inverted
         * pool figure. Custom/user tokens are out of
         * scope by design: a newest memecoin's single
         * pool is its only market and has no canonical
         * reference to corroborate against.
         */
        fun corroboratedPrice(
            dex: BigDecimal?,
            candidateCount: Int,
            reference: BigDecimal?,
        ): BigDecimal? {
            if (dex != null && dex.signum() > 0 && candidateCount >= 3) {
                return dex
            }
            val ref = reference?.takeIf { it.signum() > 0 } ?: return null
            return reconciledPrice(dex, ref)
        }

        /** Batch 10: keys under corroborate-or-drop — every
         *  bundled registry entry and every extra wrapped
         *  native (registry wrapped natives are registry
         *  entries). Exact identity only, never symbol. */
        fun isCorroborationScoped(chainId: Long, contract: String): Boolean =
            TokenRegistry.find(chainId, contract) != null ||
                EXTRA_WRAPPED_NATIVES[chainId]
                    ?.equals(contract, ignoreCase = true) == true

        /**
         * Batch 10: the CoinGecko canonical id whose spot
         * corroborates one scoped key. Registry entries
         * resolve through CoinGeckoPolicy's registry
         * identity map (all 114 covered); extra wrapped
         * natives through the chain's native id (WSEI is
         * SEI, the CELO contract is CELO). Null = no
         * canonical reference; the GT leg decides.
         */
        fun referenceIdFor(chainId: Long, contract: String): String? =
            if (EXTRA_WRAPPED_NATIVES[chainId]
                    ?.equals(contract, ignoreCase = true) == true
            ) {
                com.bawa.wallet.market.CoinGeckoPolicy
                    .idForEvm(chainId, null)
            } else {
                com.bawa.wallet.market.CoinGeckoPolicy
                    .idForEvm(chainId, contract)
            }

        /** Batch 10 pure parse: CoinGecko simple/price for
         *  many ids at once ({id:{usd:…},…}) -> id -> spot.
         *  One ids-only call names no address at all, so
         *  the WB-12 per-address splitting rule is kept
         *  while every scoped key corroborates. */
        fun parseCoinGeckoSpots(root: JsonObject): Map<String, BigDecimal> =
            root.entries.mapNotNull { (id, value) ->
                (value as? JsonObject)?.get("usd")?.jsonPrimitive?.content
                    ?.let { com.bawa.wallet.net.RemoteDecimal.parse(it) }
                    ?.takeIf { it.signum() > 0 }
                    ?.let { id to it }
            }.toMap()

        /**
         * S8, pure parse: (chainId, lowercase contract) -> 24h price
         * change in percent, from the same batched payload [parsePrices]
         * reads. Only pairs where the wanted token is the BASE token
         * contribute: a pair's priceChange describes its base token
         * (the MarketService rule), so a token that trades only as a
         * quote token gets NO figure rather than another asset's
         * number. Among base-side pairs the deepest liquidity wins.
         * A pair whose priceChange is missing or has no h24 entry
         * contributes nothing.
         */
        fun parseChanges(root: JsonObject, wanted: Set<Pair<Long, String>>): Map<Pair<Long, String>, BigDecimal> =
            parseChanges(pairsOf(root), wanted)

        fun parseChanges(pairs: List<JsonObject>, wanted: Set<Pair<Long, String>>): Map<Pair<Long, String>, BigDecimal> {
            val best = mutableMapOf<Pair<Long, String>, Pair<BigDecimal, BigDecimal>>() // key -> (liquidity, change)
            for (pair in pairs) {
                val dexChain = pair["chainId"]?.jsonPrimitive?.content ?: continue
                val chainId = DEX_CHAIN_IDS.entries.firstOrNull { it.value == dexChain }?.key ?: continue
                val baseAddr = pair["baseToken"]?.jsonObject?.get("address")
                    ?.jsonPrimitive?.content?.lowercase() ?: continue
                val key = chainId to baseAddr
                if (key !in wanted) continue
                val change = pair["priceChange"]?.jsonObject?.get("h24")
                    ?.jsonPrimitive?.content
                    ?.let { com.bawa.wallet.net.RemoteDecimal.parse(it) } ?: continue
                val liquidity = pair["liquidity"]?.jsonObject?.get("usd")?.jsonPrimitive?.content
                    ?.let { com.bawa.wallet.net.RemoteDecimal.parse(it) } ?: BigDecimal.ZERO
                val current = best[key]
                if (current == null || liquidity > current.first) best[key] = liquidity to change
            }
            return best.mapValues { it.value.second }
        }

        /**
         * VU2, pure parse: (chainId, lowercase contract) -> the
         * sparkline series for the token, derived from the SAME
         * pair [parseChanges] selects (base-side only, deepest
         * liquidity) so the series' h24 checkpoint is the pill's
         * own figure. The pair's priceChange windows feed
         * [SparklinePolicy.series]; a pair carrying too few
         * windows yields no entry — never a partial invention.
         */
        fun parseSparkSeries(
            root: JsonObject,
            wanted: Set<Pair<Long, String>>,
        ): Map<Pair<Long, String>, List<BigDecimal>> = parseSparkSeries(pairsOf(root), wanted)

        fun parseSparkSeries(
            pairs: List<JsonObject>,
            wanted: Set<Pair<Long, String>>,
        ): Map<Pair<Long, String>, List<BigDecimal>> {
            val best = mutableMapOf<Pair<Long, String>, Pair<BigDecimal, List<BigDecimal>>>() // key -> (liquidity, series)
            for (pair in pairs) {
                val dexChain = pair["chainId"]?.jsonPrimitive?.content ?: continue
                val chainId = DEX_CHAIN_IDS.entries.firstOrNull { it.value == dexChain }?.key ?: continue
                val baseAddr = pair["baseToken"]?.jsonObject?.get("address")
                    ?.jsonPrimitive?.content?.lowercase() ?: continue
                val key = chainId to baseAddr
                if (key !in wanted) continue
                val changes = pair["priceChange"]?.jsonObject ?: continue
                val windows = SparklinePolicy.Window.entries.mapNotNull { window ->
                    changes[window.dexKey]?.jsonPrimitive?.content
                        ?.let { com.bawa.wallet.net.RemoteDecimal.parse(it) }
                        ?.let { window to it }
                }.toMap()
                val series = SparklinePolicy.series(windows) ?: continue
                val liquidity = pair["liquidity"]?.jsonObject?.get("usd")?.jsonPrimitive?.content
                    ?.let { com.bawa.wallet.net.RemoteDecimal.parse(it) } ?: BigDecimal.ZERO
                val current = best[key]
                if (current == null || liquidity > current.first) best[key] = liquidity to series
            }
            return best.mapValues { it.value.second }
        }

        /** Pure valuation: sum raw balances x prices, in USD. Missing prices count as 0. */
        fun totalUsd(entries: List<ValuationEntry>, prices: Map<Pair<Long, String>, BigDecimal>): BigDecimal {
            var total = BigDecimal.ZERO
            for (entry in entries) {
                val contractKey = entry.contract?.lowercase()
                    ?: if ((entry.chainId to NATIVE_KEY) in prices) NATIVE_KEY
                    else wrappedNative(entry.chainId)?.lowercase() ?: continue
                val price = prices[entry.chainId to contractKey]
                    ?.takeIf { it.signum() > 0 } ?: continue
                val amount = BigDecimal(entry.rawAmount).divide(BigDecimal.TEN.pow(entry.decimals))
                total += amount.multiply(price)
            }
            return total
        }

        private val json = Json { ignoreUnknownKeys = true }
        private val http = com.bawa.wallet.net.HouseHttp.client(10, 30)

        private suspend fun defaultGetElement(url: String): JsonElement = withContext(Dispatchers.IO) {
            val request = com.bawa.wallet.net.MarketHttp.request(url)
            http.newCall(request).execute().use { response ->
                com.bawa.wallet.net.MarketHttp.ensureSuccess(
                    response.code, response.header("Retry-After"), url,
                    System.currentTimeMillis(),
                )
                val text = com.bawa.wallet.net.HouseHttp.cappedBodyText(
                    response.body,
                    com.bawa.wallet.net.HouseHttp.STANDARD_BODY_BYTES,
                ) ?: throw IllegalStateException("empty response")
                json.parseToJsonElement(text)
            }
        }
    }

    /** The wanted set + wrapped-native map every fetch builds. */
    private fun buildWanted(
        chains: List<Chain>,
        contracts: Set<Pair<Long, String>>,
    ): Pair<MutableSet<Pair<Long, String>>, MutableMap<Long, String>> {
        val wanted = contracts.map { (it.first to it.second.lowercase()) }.toMutableSet()
        val nativeContracts = mutableMapOf<Long, String>()
        for (chain in chains) {
            wrappedNative(chain.chainId)?.let {
                wanted.add(chain.chainId to it.lowercase())
                nativeContracts[chain.chainId] = it.lowercase()
            }
            // Same-asset reference contract rides the same
            // fetch (one extra contract, chain-scoped).
            nativeReference(chain)?.let { wanted.add(it) }
        }
        return wanted to nativeContracts
    }

    /**
     * RP2-5 + WB-12: the chain-scoped pair fetch behind
     * every public fetch. Chain-scoping stands (RP2-5: a
     * cross-chain response window floods with copycats),
     * but the batch no longer names several token
     * contracts in one request: work is grouped by
     * (price host + chain scope, contract) through
     * [com.bawa.wallet.net.PrivacySplitting], so each
     * request covers exactly one contract and the endpoint
     * is never handed the user's holdings set as one list.
     * Fan-out is capped and shuffled per refresh
     * (PrivacySplitting.mapCapped); pair objects accumulate
     * across groups. A failed group contributes nothing
     * (that token stays unpriced and falls to the GT
     * fallback or honest absence); if EVERY attempted
     * group fails, the first failure is rethrown, so
     * callers keep the old all-or-nothing failure semantics
     * and no cache is ever poisoned with an empty result.
     * Price resilience (15 Dec 2026): the fan-out runs
     * under [fetchMutex] with a [PAIRS_TTL_MS] payload
     * cache (duplicate concurrent refreshes share one
     * fan-out) and a failure cooldown (FetchBackoff,
     * Retry-After honoured) during which it throws a typed
     * 429 without touching the network.
     */
    private suspend fun fetchChainPairs(wanted: Set<Pair<Long, String>>): List<JsonObject> =
        fetchMutex.withLock {
            val now = nowMillis()
            if (lastPairsWanted == wanted &&
                ChangeCache.isFresh(lastPairsAtMillis, now, PAIRS_TTL_MS)
            ) {
                return@withLock lastPairs
            }
            if (now < cooldownUntilMillis) {
                // Backing off: no network touch. The typed
                // 429 lets fetchPrices fall through to the
                // GeckoTerminal fallback and the caller merge
                // cached prices instead of blanking rows.
                throw com.bawa.wallet.net.HttpStatusException(
                    code = 429,
                    retryAfterMillis = cooldownUntilMillis - now,
                    host = "api.dexscreener.com",
                )
            }
            val scoped = wanted.mapNotNull { (chainId, contract) ->
                DEX_CHAIN_IDS[chainId]?.let { dexChain -> dexChain to contract.lowercase() }
            }.distinct()
            val groups = com.bawa.wallet.net.PrivacySplitting.grouped(
                scoped,
                host = { (dexChain, _) -> "api.dexscreener.com/tokens/v1/$dexChain" },
                address = { (_, contract) -> contract },
            )
            val outcomes = com.bawa.wallet.net.PrivacySplitting.mapCapped(
                groups, nowMillis(),
            ) { group ->
                // One group = one (chain scope, contract) by
                // construction; the request names that contract
                // alone (WB-12: never a holdings list).
                val (dexChain, contract) = group.first()
                try {
                    Result.success(
                        pairsOf(
                            getElement(
                                "https://api.dexscreener.com/tokens/v1/$dexChain/$contract",
                            ),
                        ),
                    )
                } catch (e: CancellationException) {
                    // JOB5-WAVE4A: cancellation is not a chain
                    // failure — it propagates (house pattern)
                    // instead of being banked as a failure while
                    // the remaining groups keep fetching.
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
            val failures = outcomes.mapNotNull { it.exceptionOrNull() }
            if (failures.isEmpty()) {
                consecutiveFailures = 0
                cooldownUntilMillis = 0L
                lastPriceFailure = null
            } else {
                consecutiveFailures += 1
                val retryAfter = failures
                    .filterIsInstance<com.bawa.wallet.net.HttpStatusException>()
                    .mapNotNull { it.retryAfterMillis }
                    .maxOrNull()
                cooldownUntilMillis = nowMillis() +
                    com.bawa.wallet.net.FetchBackoff
                        .cooldownMillis(consecutiveFailures, retryAfter)
                lastPriceFailure = failures.first().message
                    ?: failures.first().javaClass.simpleName
            }
            if (outcomes.isNotEmpty() && outcomes.none { it.isSuccess }) {
                throw failures.first()
            }
            val pairs = outcomes.flatMap { it.getOrDefault(emptyList()) }
            lastPairsWanted = wanted
            lastPairs = pairs
            lastPairsAtMillis = nowMillis()
            pairs
        }

    /**
     * Fetches prices for [contracts] (plus wrapped natives for [chains]),
     * caches them in Room when a database is attached, and returns
     * (chainId, contract-or-"native") -> USD price.
     */
    suspend fun fetchPrices(
        chains: List<Chain>,
        contracts: Set<Pair<Long, String>>,
    ): Map<Pair<Long, String>, BigDecimal> {
        val (wanted, nativeContracts) = buildWanted(chains, contracts)
        if (wanted.isEmpty()) return emptyMap()
        // Price resilience (15 Dec 2026): a DexScreener
        // THROW (429/403/timeout — or the cooldown's typed
        // 429) used to escape here, so the GeckoTerminal
        // fallback below only ever ran on answered-empty
        // and a rate-limited refresh blanked every row.
        // The failure is captured, the fallback runs for
        // everything DexScreener did not price, and the
        // original failure is rethrown only when neither
        // source priced anything — FAILED stays distinct
        // from answered-empty, and the caller merges its
        // cached prices over the failure.
        var dexFailure: Exception? = null
        val pairs = try {
            fetchChainPairs(wanted)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            dexFailure = e
            emptyList()
        }
        val (parsedPrices, candidateCounts) =
            parsePricesWithCounts(pairs, wanted)
        val byContract = parsedPrices.toMutableMap()
        // Batch 10: corroborate-or-drop for EVERY scoped
        // key (registry + wrapped/extra natives), not only
        // extra natives — see corroboratedPrice for the
        // live Linea/Scroll USDC evidence. Thin keys
        // (Dex price, <3 valid candidates) need a
        // reference; scoped keys Dex did not price at all
        // may take the canonical reference after the GT
        // leg (LINK has no Dex pair on 17 registry
        // chains; the same-asset reference precedent is
        // nativeReference). One CoinGecko ids-only call
        // covers both sets and names no address (WB-12).
        val scopedKeys = wanted.filter {
            isCorroborationScoped(it.first, it.second)
        }
        val thinKeys = scopedKeys.filter {
            it in byContract && (candidateCounts[it] ?: 0) < 3
        }
        val missingScopedKeys = scopedKeys.filter { it !in byContract }
        // When DexScreener itself threw, the canonical
        // reference must not mask the outage as a fresh
        // publish: the typed failure + cached merge +
        // stale banner is the honest surface (price
        // resilience contract). Corroboration/fill only
        // run on an answered Dex payload.
        val referenceIds = (if (dexFailure == null) {
            thinKeys + missingScopedKeys
        } else {
            emptyList()
        })
            .mapNotNull { referenceIdFor(it.first, it.second) }
            .toSet()
        val cgReferences = if (referenceIds.isEmpty()) {
            emptyMap()
        } else {
            coinGeckoReferences(referenceIds)
        }
        val dropped = mutableSetOf<Pair<Long, String>>()
        // Keys whose Dex figure was refused/replaced: their
        // change pill and sparkline came from the same
        // broken pool and must not publish either.
        val refused = mutableSetOf<Pair<Long, String>>()
        for (key in thinKeys) {
            val dexPrice = byContract[key] ?: continue
            val candidates = candidateCounts[key] ?: 0
            var reference = referenceIdFor(key.first, key.second)
                ?.let { cgReferences[it] }
            if (reference == null) {
                // CoinGecko leg down or no canonical id:
                // GeckoTerminal token price, one contract
                // per request (WB-12), as batch 9 did.
                val network = com.bawa.wallet.market.MarketService
                    .gtNetwork(key.first)
                reference = network?.let { net ->
                    runCatching {
                        parseGtTokenPrice(
                            getElement(
                                "https://api.geckoterminal.com/api/v2/networks/$net/tokens/${key.second}",
                            ).jsonObject,
                        )
                    }.onFailure {
                        if (it is CancellationException) throw it
                    }.getOrNull()
                }
            }
            val settled = corroboratedPrice(
                dexPrice, candidates, reference,
            )
            if (settled != null) {
                if (settled.compareTo(dexPrice) != 0) refused += key
                byContract[key] = settled
            } else {
                byContract.remove(key)
                refused += key
                dropped += key
                // The native view of a wrapped-native key is
                // the same figure; drop it too so the merge
                // floor cannot resurrect it under "native".
                if (nativeContracts[key.first] == key.second) {
                    dropped += key.first to NATIVE_KEY
                }
                db?.let { database ->
                    runCatching {
                        database.priceDao().deleteFor(key.first, key.second)
                        if (nativeContracts[key.first] == key.second) {
                            database.priceDao()
                                .deleteFor(key.first, NATIVE_KEY)
                        }
                    }.onFailure {
                        if (it is CancellationException) throw it
                    }
                }
            }
        }
        lastDroppedUncorroborated = dropped
        // S8/VU2/RP2-3: the same payloads carry priceChange, the
        // sparkline windows and the pair images — collect all
        // three alongside prices and stash them for
        // fetchChanges/fetchSparkSeries/fetchIcons. This costs
        // no extra requests. Batch 10: stashed AFTER
        // corroboration so a refused pool's change/sparkline
        // is filtered out with its price (icons are identity,
        // not figures, and stay).
        val refusedViews = refused +
            refused.filter { nativeContracts[it.first] == it.second }
                .map { it.first to NATIVE_KEY }
        lastRefusedViews = refusedViews
        putChanges(
            wanted,
            remapNatives(parseChanges(pairs, wanted), nativeContracts, chains)
                .filterKeys { it !in refusedViews },
        )
        putSpark(
            wanted,
            remapNativesSeries(parseSparkSeries(pairs, wanted), nativeContracts, chains)
                .filterKeys { it !in refusedViews },
        )
        putIcons(wanted, parseIcons(pairs, wanted))
        // RP2-6: a wanted token DexScreener has no pairs for on
        // its chain (the Gnosis registry tokens are the measured
        // case) falls back to GeckoTerminal's token price — the
        // integration the charts already use. Only missing
        // tokens are asked, one call each; a GT miss or failure
        // leaves the token unpriced, never estimated.
        for (key in wanted) {
            if (key in byContract) continue
            val network = com.bawa.wallet.market.MarketService.gtNetwork(key.first) ?: continue
            val price = runCatching {
                parseGtTokenPrice(
                    getElement(
                        "https://api.geckoterminal.com/api/v2/networks/$network/tokens/${key.second}",
                    ).jsonObject,
                )
            }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: continue
            byContract[key] = price
        }
        // Batch 10: scoped keys still unpriced after GT
        // take the canonical CoinGecko reference already
        // fetched above (same asset, other venue — the
        // nativeReference rule), instead of an honest-but-
        // needless blank on a known asset.
        for (key in missingScopedKeys) {
            if (dexFailure != null) break
            if (key in byContract) continue
            val reference = referenceIdFor(key.first, key.second)
                ?.let { cgReferences[it] } ?: continue
            byContract[key] = reference
        }

        // LAUNCH native spot leg: MON/HYPE via Binance
        // public ticker, OKB via OKX public ticker with
        // DefiLlama fallback — only when DexScreener/GT
        // left the native unpriced. Price-only queries,
        // no address disclosed.
        for (chain in chains) {
            val wrapped = nativeContracts[chain.chainId] ?: continue
            if ((chain.chainId to wrapped) in byContract) continue
            val spot = nativeSpotPrice(chain.chainId) ?: continue
            byContract[chain.chainId to wrapped] = spot
        }

        val result = withStableNatives(
            remapNatives(byContract, nativeContracts, chains),
            chains,
        ).toMutableMap()
        if (dexFailure != null && byContract.isEmpty()) {
            // Neither source priced anything: surface the
            // typed failure instead of an empty success the
            // caller would publish as blank rows. (Stable
            // natives alone do not rescue a dead source —
            // they are $1 by construction, not a reading.)
            throw dexFailure
        }

        db?.let { database ->
            // DL-136: the injected clock, like every other
            // timestamp in this class — the wall clock here made
            // the Room stamp untestable and skew-inconsistent.
            val now = nowMillis()
            database.priceDao().upsertAll(result.map { (key, price) ->
                PriceEntity(chainId = key.first, contract = key.second, usdPrice = price.toPlainString(), updatedAtMillis = now)
            })
        }
        return result
    }

    // Batch 10: CoinGecko reference cache. The ids-only
    // corroboration call runs on most refreshes (thin
    // keys are the norm); a 60s cache absorbs duplicate
    // refreshes, and a failed fetch falls back to the
    // last good references for five minutes — a minutes-
    // old reference still decides a 2x gate honestly,
    // and the GT leg covers beyond that.
    private var cgReferenceCache: Map<String, BigDecimal> = emptyMap()
    private var cgReferenceAtMillis: Long = 0L

    private suspend fun coinGeckoReferences(
        ids: Set<String>,
    ): Map<String, BigDecimal> {
        val now = nowMillis()
        if (cgReferenceCache.keys.containsAll(ids) &&
            ChangeCache.isFresh(cgReferenceAtMillis, now, 60_000L)
        ) {
            return cgReferenceCache
        }
        val fetched = runCatching {
            parseCoinGeckoSpots(
                getElement(
                    "https://api.coingecko.com/api/v3/simple/price" +
                        "?ids=${ids.sorted().joinToString(",")}" +
                        "&vs_currencies=usd",
                ).jsonObject,
            )
        }.onFailure {
            if (it is CancellationException) throw it
        }.getOrNull()
        if (!fetched.isNullOrEmpty()) {
            cgReferenceCache = cgReferenceCache + fetched
            cgReferenceAtMillis = now
            return cgReferenceCache
        }
        return if (ChangeCache.isFresh(cgReferenceAtMillis, now, 300_000L)) {
            cgReferenceCache
        } else {
            emptyMap()
        }
    }

    private suspend fun nativeSpotPrice(chainId: Long): BigDecimal? {
        // Continuation SA-08: legacy chains (Berachain /
        // Fantom) get no spot leg — history only.
        val binancePair = when (chainId) {
            143L -> "MONUSDT"
            999L -> "HYPEUSDT"
            else -> null
        }
        if (binancePair != null) {
            return runCatching {
                parseBinanceTicker(
                    getElement(
                        "https://api.binance.com/api/v3/ticker/price?symbol=$binancePair",
                    ).jsonObject,
                )
            }.onFailure { if (it is CancellationException) throw it }.getOrNull()
        }
        if (chainId == 196L) {
            val okx = runCatching {
                parseOkxTicker(
                    getElement(
                        "https://www.okx.com/api/v5/market/ticker?instId=OKB-USDT",
                    ).jsonObject,
                )
            }.onFailure { if (it is CancellationException) throw it }.getOrNull()
            if (okx != null) return okx
            return runCatching {
                parseDefiLlamaPrice(
                    getElement(
                        "https://coins.llama.fi/prices/current/coingecko:wrapped-okb",
                    ).jsonObject,
                )
            }.onFailure { if (it is CancellationException) throw it }.getOrNull()
        }
        return null
    }

    /** Adds the (chainId, "native") view of each chain's wrapped-native entry. */
    private fun remapNatives(
        byContract: Map<Pair<Long, String>, BigDecimal>,
        nativeContracts: Map<Long, String>,
        chains: List<Chain> = emptyList(),
    ): Map<Pair<Long, String>, BigDecimal> {
        val result = byContract.toMutableMap()
        for ((chainId, nativeContract) in nativeContracts) {
            byContract[chainId to nativeContract]?.let { result[chainId to NATIVE_KEY] = it }
        }
        for (chain in chains) {
            if ((chain.chainId to NATIVE_KEY) in result) continue
            nativeReference(chain)?.let { ref ->
                byContract[ref]?.let { result[chain.chainId to NATIVE_KEY] = it }
            }
        }
        return result
    }

    /** Stable natives price at $1 (dollar tokens by
     *  construction); applied to prices only, never to
     *  changes/sparklines (no figure beats a fake 0%). */
    private fun withStableNatives(
        prices: Map<Pair<Long, String>, BigDecimal>,
        chains: List<Chain>,
    ): Map<Pair<Long, String>, BigDecimal> {
        val result = prices.toMutableMap()
        for (chain in chains) {
            if (isStableNative(chain) &&
                (chain.chainId to NATIVE_KEY) !in result
            ) {
                result[chain.chainId to NATIVE_KEY] = BigDecimal.ONE
            }
        }
        return result
    }

    /** VU2: [remapNatives] for sparkline series values. */
    private fun remapNativesSeries(
        byContract: Map<Pair<Long, String>, List<BigDecimal>>,
        nativeContracts: Map<Long, String>,
        chains: List<Chain> = emptyList(),
    ): Map<Pair<Long, String>, List<BigDecimal>> {
        val result = byContract.toMutableMap()
        for ((chainId, nativeContract) in nativeContracts) {
            byContract[chainId to nativeContract]?.let { result[chainId to NATIVE_KEY] = it }
        }
        for (chain in chains) {
            if ((chain.chainId to NATIVE_KEY) in result) continue
            nativeReference(chain)?.let { ref ->
                byContract[ref]?.let { result[chain.chainId to NATIVE_KEY] = it }
            }
        }
        return result
    }

    /**
     * S8: 24h changes for [contracts] (plus wrapped natives for
     * [chains]), keyed exactly like [fetchPrices]' result —
     * (chainId, contract-or-"native") -> change percent.
     *
     * Request discipline: [fetchPrices] stashes changes from the
     * payload it already downloaded, so in the normal refresh flow
     * this is served from the in-memory cache with ZERO extra
     * requests. On a cold or stale cache it makes the WB-12 grouped
     * chain-scoped fetch (one contract per request; a token
     * the response doesn't
     * cover simply gets no figure). A failed fetch stores
     * nothing and propagates, so rows show no change rather
     * than a stale one.
     */
    suspend fun fetchChanges(
        chains: List<Chain>,
        contracts: Set<Pair<Long, String>>,
    ): Map<Pair<Long, String>, BigDecimal> {
        val (wanted, nativeContracts) = buildWanted(chains, contracts)
        if (wanted.isEmpty()) return emptyMap()
        changeCache.get(wanted)?.let { return it }
        val pairs = fetchChainPairs(wanted)
        val result = remapNatives(parseChanges(pairs, wanted), nativeContracts, chains)
            .filterKeys { it !in lastRefusedViews }
        putChanges(wanted, result)
        // VU2/RP2-3: this payload carries the sparkline windows
        // and the pair images too — stash both under the same
        // discipline while we're here.
        putSpark(
            wanted,
            remapNativesSeries(parseSparkSeries(pairs, wanted), nativeContracts, chains)
                .filterKeys { it !in lastRefusedViews },
        )
        putIcons(wanted, parseIcons(pairs, wanted))
        return result
    }

    /**
     * VU2: sparkline series for [contracts] (plus wrapped
     * natives for [chains]), keyed exactly like [fetchChanges]'
     * result — (chainId, contract-or-"native") -> relative
     * price checkpoints, oldest first, "now" = 1 last.
     *
     * Request discipline, identical to [fetchChanges]:
     * [fetchPrices] and the [fetchChanges] cold path stash
     * series from payloads they already downloaded, so in the
     * normal refresh flow this is a cache read with ZERO extra
     * requests. On a cold or stale cache it makes the grouped
     * call per chain (never a per-address fan-out — a token
     * the chain's response doesn't cover simply gets no
     * series). A failed fetch stores nothing and propagates,
     * so the caller's runCatching shows no sparkline rather
     * than a stale one.
     */
    suspend fun fetchSparkSeries(
        chains: List<Chain>,
        contracts: Set<Pair<Long, String>>,
    ): Map<Pair<Long, String>, List<BigDecimal>> {
        val (wanted, nativeContracts) = buildWanted(chains, contracts)
        if (wanted.isEmpty()) return emptyMap()
        getSpark(wanted)?.let { return it }
        val pairs = fetchChainPairs(wanted)
        val result = remapNativesSeries(parseSparkSeries(pairs, wanted), nativeContracts, chains)
            .filterKeys { it !in lastRefusedViews }
        putSpark(wanted, result)
        // RP2-3: the pair images ride the same payload — stash
        // them while we're here, like fetchChanges does.
        putIcons(wanted, parseIcons(pairs, wanted))
        return result
    }

    /**
     * RP2-3: DexScreener pair images for [contracts] (plus
     * wrapped natives for [chains]), keyed (chainId, lowercase
     * contract) — the fallback icon source [com.bawa.wallet.ui.screens.TokenIconPolicy]
     * walks to when the Trust Wallet path misses.
     *
     * Request discipline identical to [fetchChanges]:
     * [fetchPrices] stashes images from the payloads it
     * already downloaded, so in the normal refresh flow this
     * is a memory read with ZERO extra requests. On a cold or
     * stale stash it makes the WB-12 grouped fetch. A
     * failed fetch stores nothing and propagates, so the
     * caller's runCatching shows the initials avatar rather
     * than a stale image URL.
     */
    suspend fun fetchIcons(
        chains: List<Chain>,
        contracts: Set<Pair<Long, String>>,
    ): Map<Pair<Long, String>, String> {
        val (wanted, nativeContracts) = buildWanted(chains, contracts)
        if (wanted.isEmpty()) return emptyMap()
        getIcons(wanted)?.let { return it }
        val pairs = fetchChainPairs(wanted)
        val result = parseIcons(pairs, wanted)
        putIcons(wanted, result)
        // The same payload carries changes and sparkline
        // windows — stash both while we're here, the
        // fetchChanges discipline.
        putChanges(wanted, remapNatives(parseChanges(pairs, wanted), nativeContracts, chains))
        putSpark(wanted, remapNativesSeries(parseSparkSeries(pairs, wanted), nativeContracts, chains))
        return result
    }

    /** Cache read: prices previously stored by [fetchPrices]. */
    suspend fun cachedPrices(chain: Chain): Map<Pair<Long, String>, BigDecimal> {
        val database = db ?: return emptyMap()
        // DEEP-FIX (DL-135): a corrupt stored row is skipped,
        // never fatal — one bad row must not take down the
        // whole chain's cached prices.
        return database.priceDao().forChain(chain.chainId)
            .mapNotNull { row ->
                // Batch 3 fault fix: "0"/"-5" parses fine but
                // is not a price — a corrupt stored row is
                // skipped like an unparseable one (DL-135).
                row.usdPrice.toBigDecimalOrNull()
                    ?.takeIf { it.signum() > 0 }
                    ?.let { (row.chainId to row.contract) to it }
            }
            .toMap()
    }
}
