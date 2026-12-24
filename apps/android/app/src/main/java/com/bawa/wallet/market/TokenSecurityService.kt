package com.bawa.wallet.market

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.RpcClient
import com.bawa.wallet.nonevm.SplTokens
import com.bawa.wallet.ui.TokenSecurityPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode

/**
 * PR-2 (pipeline plan 2.6 ADAPT): the token Security
 * section's data reads — every one keyless, every one a
 * source the app already trusts for something else:
 *
 *  - EVM holder count + top-10 concentration from the
 *    chain's Blockscout instance (the history source, B10),
 *    on the chains that have one; batch 6 adds the
 *    GeckoTerminal token-info leg (keyless, probed live
 *    19 Dec 2026: holders.count + distribution_percentage
 *    .top_10) for chains Blockscout does not cover — BSC,
 *    Linea, Gnosis, Sonic, World and the rest — and as the
 *    fallback when a Blockscout leg fails (the Ethereum
 *    instance's 500s). Solana holders ride the same GT leg.
 *    GT reads share MarketService's keyless budget at LOW
 *    priority: holders are garnish and shed first.
 *  - EVM contract owner from an `owner()` eth_call through
 *    the chain's public RPC (RpcClient's failover +
 *    wrong-network guard included).
 *  - Solana mint/freeze authority from the mint account
 *    itself via the public Solana RPC (SolService, B24),
 *    parsed exactly by SplTokens.parseMintAuthorities.
 *
 * Each leg fails independently into its own null /
 * UNREADABLE: a dead Blockscout never poisons the owner
 * read, and a reverting owner() never poisons the holder
 * figures. Nothing here estimates — TokenSecurityPolicy
 * turns whatever landed into worded signals or chips.
 */
class TokenSecurityService(
    private val getElement: suspend (String) -> JsonElement = ::defaultGetElement,
    private val rpcFor: (Chain) -> RpcClient = { RpcClient(it) },
    private val solAccountData: suspend (String) -> ByteArray? = { mint ->
        com.bawa.wallet.nonevm.SolService().accountData(mint)
    },
    private val solTokenSupply: suspend (String) -> Pair<BigInteger, Int>? = { mint ->
        com.bawa.wallet.nonevm.SolService().tokenSupply(mint)
    },
    // Batch 6: the shared keyless budget (MarketService's),
    // so GT holder reads pace/cool with chart/search legs.
    // Null in fixtures that inject getElement directly.
    private val budget: KeylessBudget? = null,
) {

    /** GT token-info holders for one identity, or null. */
    private suspend fun gtHolders(
        network: String,
        address: String,
        caseSensitive: Boolean,
    ): GtHolders? {
        if (budget != null &&
            !budget.acquire(KeylessHost.GECKOTERMINAL, KeylessPriority.LOW)
        ) {
            return null
        }
        return try {
            val root = getElement(
                "https://api.geckoterminal.com/api/v2/networks/$network" +
                    "/tokens/$address/info",
            )
            budget?.recordSuccess(KeylessHost.GECKOTERMINAL)
            parseGtHolders(root, address, caseSensitive)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            budget?.recordFailure(KeylessHost.GECKOTERMINAL, e)
            null
        }
    }

    suspend fun evmFacts(chain: Chain, contract: String): TokenSecurityPolicy.EvmFacts {
        val blockscout = chain.blockscoutBase.isNotBlank()
        val gtNetwork = MarketService.gtNetwork(chain.chainId)
        // Combined holder coverage for the policy gate.
        val covered = blockscout || gtNetwork != null
        var holdersCount: Long? = null
        var topShare: BigDecimal? = null
        var totalSupply: BigInteger? = null
        if (blockscout) {
            // JOB5-WAVE4A: cancellation propagates out of the
            // suspend wrappers in this class (house pattern) —
            // a cancelled read must not be shaped into an
            // "unreadable" fact set.
            val info = runCatching {
                getElement("${chain.blockscoutBase}/api/v2/tokens/$contract")
            }.onFailure { if (it is CancellationException) throw it }.getOrNull()
            val parsed = info?.let { parseTokenInfo(it) }
            holdersCount = parsed?.holdersCount
            totalSupply = parsed?.totalSupply
        }
        // Batch 3: totalSupply() eth_call — supply on every
        // EVM chain, not only Blockscout-covered ones (BSC
        // had no supply row at all). Same RPC discipline as
        // owner(); a revert/absent word stays null.
        if (totalSupply == null) {
            val supplyWord = runCatching {
                rpcFor(chain).ethCall(contract, TOTAL_SUPPLY_SELECTOR)
            }.onFailure { if (it is CancellationException) throw it }.getOrNull()
            totalSupply = supplyWord?.let { parseUint256Result(it) }
        }
        if (blockscout && totalSupply != null) {
            val holders = runCatching {
                getElement("${chain.blockscoutBase}/api/v2/tokens/$contract/holders")
            }.onFailure { if (it is CancellationException) throw it }.getOrNull()
            topShare = holders?.let { parseTop10Share(it, totalSupply) }
        }
        // Batch 6: GT fills whichever holder fact Blockscout
        // could not (uncovered chain, failed leg, missing
        // field). A fact already read is never overwritten.
        if ((holdersCount == null || topShare == null) && gtNetwork != null) {
            val gt = gtHolders(gtNetwork, contract.lowercase(), caseSensitive = false)
            if (holdersCount == null) holdersCount = gt?.count
            if (topShare == null) topShare = gt?.top10SharePct
        }
        val ownerWord = runCatching {
            rpcFor(chain).ethCall(contract, OWNER_SELECTOR)
        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
        val owner = ownerWord?.let { parseOwnerResult(it) }
            ?: TokenSecurityPolicy.OwnerRead.UNREADABLE
        // SIMP: the address behind a HELD verdict — the same
        // word parseOwnerResult judged, read again as an
        // address. Only a held owner has one to show; a
        // renounced owner is the zero address, which is the
        // verdict itself, not a fact row.
        val ownerAddress = if (owner == TokenSecurityPolicy.OwnerRead.HELD) {
            ownerWord?.let { parseOwnerAddress(it) }
        } else {
            null
        }
        return TokenSecurityPolicy.EvmFacts(
            covered, holdersCount, topShare, owner,
            totalSupplyRaw = totalSupply,
            ownerAddress = ownerAddress,
        )
    }

    suspend fun solFacts(mint: String): TokenSecurityPolicy.SolFacts {
        val data = runCatching { solAccountData(mint) }
            .onFailure { if (it is CancellationException) throw it }.getOrNull()
        val parsed = data?.let { SplTokens.parseMintAuthorities(it) }
        // Batch 3: supply leg fails independently.
        val supply = runCatching { solTokenSupply(mint) }
            .onFailure { if (it is CancellationException) throw it }.getOrNull()
        // Batch 6: GT holders leg fails independently too.
        val gt = gtHolders("solana", mint, caseSensitive = true)
        return if (parsed == null) {
            TokenSecurityPolicy.SolFacts(
                mintRead = false, mintAuthority = null, freezeAuthority = null,
                totalSupplyRaw = supply?.first,
                supplyDecimals = supply?.second,
                holdersCount = gt?.count,
                top10SharePct = gt?.top10SharePct,
            )
        } else {
            TokenSecurityPolicy.SolFacts(
                mintRead = true,
                mintAuthority = parsed.mintAuthority,
                freezeAuthority = parsed.freezeAuthority,
                totalSupplyRaw = supply?.first,
                supplyDecimals = supply?.second,
                holdersCount = gt?.count,
                top10SharePct = gt?.top10SharePct,
            )
        }
    }

    companion object {
        /** `owner()` — the one ownership read the section makes. */
        const val OWNER_SELECTOR = "0x8da5cb5b"

        /** `totalSupply()` — batch 3 supply read. */
        const val TOTAL_SUPPLY_SELECTOR = "0x18160ddd"

        /** Pure read of a uint256 eth_call word; null on
         *  anything that is not a full 32-byte hex word or
         *  is zero (zero supply is not a fact row). */
        fun parseUint256Result(hex: String): BigInteger? {
            val clean = hex.trim()
            if (clean.length != 66 || !clean.startsWith("0x")) return null
            val body = clean.substring(2)
            if (!body.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
                return null
            }
            return runCatching { BigInteger(body, 16) }.getOrNull()
                ?.takeIf { it.signum() > 0 }
        }

        /** The two facts the Blockscout token record carries
         *  for this section; either may be absent. */
        data class TokenInfo(val holdersCount: Long?, val totalSupply: BigInteger?)

        /**
         * Pure parse of `GET /api/v2/tokens/{address}`:
         * `holders_count` and `total_supply` (decimal strings
         * in the payload; read through content so a numeric
         * rendering parses too). Absent or malformed fields
         * stay null — never zero.
         */
        fun parseTokenInfo(root: JsonElement): TokenInfo {
            val obj = runCatching { root.jsonObject }.getOrNull() ?: return TokenInfo(null, null)
            val holders = obj["holders_count"]?.jsonPrimitive?.content?.toLongOrNull()
            val supply = obj["total_supply"]?.jsonPrimitive?.content
                ?.let { runCatching { BigInteger(it) }.getOrNull() }
                ?.takeIf { it.signum() > 0 }
            return TokenInfo(holders, supply)
        }

        /**
         * Pure parse of `GET /api/v2/tokens/{address}/holders`
         * → the top-10 share of [totalSupply] in percent. The
         * page is sorted here rather than trusted (the
         * endpoint returns the largest holders first; the
         * sort makes the top-10 claim independent of payload
         * order). A holder row whose value does not parse
         * voids the whole figure — a partial sum dressed as
         * a top-10 share would be an invented number — as
         * does a top-10 sum above the total supply (the two
         * reads then disagree, which is not a fact either).
         */
        fun parseTop10Share(root: JsonElement, totalSupply: BigInteger): BigDecimal? {
            if (totalSupply.signum() <= 0) return null
            val items = runCatching { root.jsonObject["items"]?.jsonArray }.getOrNull()
                ?: return null
            if (items.isEmpty()) return null
            val values = ArrayList<BigInteger>(items.size)
            for (item in items) {
                val raw = runCatching {
                    item.jsonObject["value"]?.jsonPrimitive?.content
                }.getOrNull() ?: return null
                values += runCatching { BigInteger(raw) }.getOrNull() ?: return null
            }
            val topSum = values.sortedDescending().take(10)
                .fold(BigInteger.ZERO) { acc, v -> acc + v }
            if (topSum > totalSupply) return null
            return BigDecimal(topSum).multiply(BigDecimal(100))
                .divide(BigDecimal(totalSupply), 4, RoundingMode.HALF_UP)
        }

        /** GT token-info holder facts; either may be absent. */
        data class GtHolders(val count: Long?, val top10SharePct: BigDecimal?)

        /**
         * Pure parse of GT `GET /networks/{n}/tokens/{a}/info`
         * holders: `attributes.holders.count` and
         * `distribution_percentage.top_10`. Identity is
         * checked against the asked address (exact case for a
         * Solana mint, lowercased for EVM) — a payload about
         * another token is no fact. Count must be positive,
         * top-10 within 0..100; anything else stays null.
         */
        fun parseGtHolders(
            root: JsonElement,
            address: String,
            caseSensitive: Boolean,
        ): GtHolders? {
            val attrs = runCatching {
                root.jsonObject["data"]?.jsonObject
                    ?.get("attributes")?.jsonObject
            }.getOrNull() ?: return null
            val payloadAddress = runCatching {
                attrs["address"]?.jsonPrimitive?.content
            }.getOrNull() ?: return null
            val matches = if (caseSensitive) {
                payloadAddress == address
            } else {
                payloadAddress.equals(address, ignoreCase = true)
            }
            if (!matches) return null
            val holders = runCatching {
                attrs["holders"]?.jsonObject
            }.getOrNull() ?: return null
            val count = runCatching {
                holders["count"]?.jsonPrimitive?.content
            }.getOrNull()?.toLongOrNull()?.takeIf { it > 0 }
            val top10 = runCatching {
                holders["distribution_percentage"]?.jsonObject
                    ?.get("top_10")?.jsonPrimitive?.content
            }.getOrNull()?.let { runCatching { BigDecimal(it) }.getOrNull() }
                ?.takeIf { it >= BigDecimal.ZERO && it <= BigDecimal(100) }
            if (count == null && top10 == null) return null
            return GtHolders(count, top10)
        }

        /**
         * Pure read of an `owner()` eth_call result: a full
         * 32-byte word whose low 20 bytes are the address.
         * All-zero = RENOUNCED; any other address = HELD.
         * Anything else — "0x", a short return, non-hex — is
         * UNREADABLE: the contract does not expose a readable
         * owner(), which is a couldn't-check, not a verdict.
         */
        fun parseOwnerResult(hex: String): TokenSecurityPolicy.OwnerRead {
            val clean = hex.trim()
            if (clean.length != 66 || !clean.startsWith("0x")) {
                return TokenSecurityPolicy.OwnerRead.UNREADABLE
            }
            val body = clean.substring(2)
            if (!body.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
                return TokenSecurityPolicy.OwnerRead.UNREADABLE
            }
            val address = body.substring(24)
            return if (address.all { it == '0' }) {
                TokenSecurityPolicy.OwnerRead.RENOUNCED
            } else {
                TokenSecurityPolicy.OwnerRead.HELD
            }
        }

        /**
         * SIMP: the address inside an `owner()` word, as a
         * lowercase 0x address — the fact [parseOwnerResult]
         * judges but does not keep. Null on exactly the
         * inputs parseOwnerResult calls UNREADABLE, and on
         * the all-zero word (renounced has no address to
         * show), so the two reads can never disagree.
         */
        fun parseOwnerAddress(hex: String): String? {
            val clean = hex.trim()
            if (clean.length != 66 || !clean.startsWith("0x")) return null
            val body = clean.substring(2)
            if (!body.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
                return null
            }
            val address = body.substring(24)
            if (address.all { it == '0' }) return null
            return "0x" + address.lowercase()
        }

        private val json = Json { ignoreUnknownKeys = true }
        private val http = com.bawa.wallet.net.HouseHttp.client(10, 30)

        private suspend fun defaultGetElement(url: String): JsonElement =
            withContext(Dispatchers.IO) {
                val request = Request.Builder().url(url)
                    .header("Accept", "application/json").get().build()
                http.newCall(request).execute().use { response ->
                    val text = com.bawa.wallet.net.HouseHttp.cappedBodyText(
                        response.body,
                        com.bawa.wallet.net.HouseHttp.STANDARD_BODY_BYTES,
                    )
                        ?: throw IllegalStateException("empty response")
                    if (!response.isSuccessful) {
                        throw IllegalStateException("HTTP ${response.code}") // SA-05: no URL
                    }
                    json.parseToJsonElement(text)
                }
            }
    }
}
