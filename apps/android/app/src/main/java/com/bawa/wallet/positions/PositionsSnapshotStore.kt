package com.bawa.wallet.positions

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.math.BigDecimal
import java.math.BigInteger

/**
 * RECHECK F4 (DSGN-091): persisted last-known Positions
 * snapshot. The live read remains the truth; this cache
 * only paints while a fresh read runs (or after it fails),
 * always labelled with its read time by the screen, and
 * never enables a claim. Owner-bound: a snapshot stored
 * for another account decodes to null. Corrupt or
 * schema-drifted payloads decode to null — never a guess.
 */
object PositionsSnapshotStore {
    const val PREF_KEY = "positions_last_known_v1"
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(owner: String, snapshot: PositionsSnapshot): String =
        buildJsonObject {
            put("v", JsonPrimitive(1))
            put("owner", JsonPrimitive(owner.lowercase()))
            put("block", JsonPrimitive(snapshot.blockNumber))
            put("readAt", JsonPrimitive(snapshot.readAtMillis))
            put("aave", encodeOutcome(snapshot.aave) { encodeAave(it) })
            put("lido", encodeOutcome(snapshot.lido) { encodeLido(it) })
            put("uni", encodeOutcome(snapshot.uniswap) { encodeUni(it) })
            put("wrappers", buildJsonArray {
                snapshot.trackedWrappers.forEach { add(JsonPrimitive(it)) }
            })
        }.toString()

    fun decode(owner: String, raw: String?): PositionsSnapshot? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val obj = json.parseToJsonElement(raw).jsonObject
            if (obj["v"]?.jsonPrimitive?.contentOrNull != "1") return null
            if (obj["owner"]?.jsonPrimitive?.contentOrNull != owner.lowercase()) return null
            PositionsSnapshot(
                blockNumber = obj["block"]?.jsonPrimitive?.longOrNull ?: return null,
                readAtMillis = obj["readAt"]?.jsonPrimitive?.longOrNull ?: return null,
                aave = decodeOutcome(obj["aave"]?.jsonObject) { decodeAave(it) } ?: return null,
                lido = decodeOutcome(obj["lido"]?.jsonObject) { decodeLido(it) } ?: return null,
                uniswap = decodeOutcome(obj["uni"]?.jsonObject) { decodeUni(it) } ?: return null,
                trackedWrappers = obj["wrappers"]?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList(),
            )
        }.getOrNull()
    }

    /** Stale = shown from cache while/if the fresh read has
     *  not landed. The screen labels it; claims stay off. */
    fun isStale(shown: PositionsSnapshot?, fresh: PositionsSnapshot?): Boolean =
        shown != null && shown !== fresh

    private fun <T> encodeOutcome(
        outcome: ProtocolOutcome<T>,
        encode: (T) -> JsonObject,
    ): JsonObject = when (outcome) {
        is ProtocolOutcome.Ok -> buildJsonObject {
            put("state", JsonPrimitive("ok")); put("value", encode(outcome.value))
        }
        ProtocolOutcome.Empty -> buildJsonObject { put("state", JsonPrimitive("empty")) }
        ProtocolOutcome.Failed -> buildJsonObject { put("state", JsonPrimitive("failed")) }
    }

    private fun <T> decodeOutcome(
        obj: JsonObject?,
        decode: (JsonObject) -> T?,
    ): ProtocolOutcome<T>? = when (obj?.get("state")?.jsonPrimitive?.contentOrNull) {
        "ok" -> obj["value"]?.jsonObject?.let(decode)?.let { ProtocolOutcome.Ok(it) }
        "empty" -> ProtocolOutcome.Empty
        "failed" -> ProtocolOutcome.Failed
        else -> null
    }

    private fun bd(v: BigDecimal?): JsonPrimitive =
        JsonPrimitive(v?.toPlainString())
    private fun bi(v: BigInteger): JsonPrimitive = JsonPrimitive(v.toString())
    private fun dec(obj: JsonObject, key: String): BigDecimal? =
        obj[key]?.jsonPrimitive?.contentOrNull?.let { com.bawa.wallet.net.RemoteDecimal.parse(it) }
    private fun big(obj: JsonObject, key: String): BigInteger? =
        obj[key]?.jsonPrimitive?.contentOrNull?.let { runCatching { BigInteger(it) }.getOrNull() }
    private fun str(obj: JsonObject, key: String): String? =
        obj[key]?.jsonPrimitive?.contentOrNull
    private fun bool(obj: JsonObject, key: String): Boolean? =
        obj[key]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()
    private fun int(obj: JsonObject, key: String): Int? =
        obj[key]?.jsonPrimitive?.contentOrNull?.toIntOrNull()

    private fun encodeAave(a: AavePosition): JsonObject = buildJsonObject {
        put("collateralUsd", bd(a.collateralUsd)); put("debtUsd", bd(a.debtUsd))
        put("health", bi(a.healthFactorRaw)); put("hasDebt", JsonPrimitive(a.hasDebt))
        put("assetsKnown", JsonPrimitive(a.assetsKnown))
        put("assets", buildJsonArray {
            a.assets.forEach { r ->
                add(buildJsonObject {
                    put("contract", JsonPrimitive(r.contract)); put("symbol", JsonPrimitive(r.symbol))
                    put("name", JsonPrimitive(r.name)); put("decimals", JsonPrimitive(r.decimals))
                    put("suppliedRaw", bi(r.suppliedRaw)); put("borrowedRaw", bi(r.borrowedRaw))
                    put("suppliedUsd", bd(r.suppliedUsd)); put("borrowedUsd", bd(r.borrowedUsd))
                    put("supplyRateRay", bi(r.supplyRateRay)); put("borrowRateRay", bi(r.borrowRateRay))
                    put("collateral", JsonPrimitive(r.collateral))
                })
            }
        })
        put("claimable", buildJsonArray {
            a.claimable.forEach { r ->
                add(buildJsonObject {
                    put("contract", JsonPrimitive(r.contract)); put("symbol", JsonPrimitive(r.symbol))
                    put("decimals", JsonPrimitive(r.decimals)); put("rawAmount", bi(r.rawAmount))
                    put("decimalsKnown", JsonPrimitive(r.decimalsKnown))
                })
            }
        })
        put("claimAssets", buildJsonArray { a.claimAssets.forEach { add(JsonPrimitive(it)) } })
        put("receiptContracts", buildJsonArray { a.receiptContracts.forEach { add(JsonPrimitive(it)) } })
    }

    private fun decodeAave(o: JsonObject): AavePosition? {
        val assets = o["assets"]?.jsonArray?.map { el ->
            val r = el.jsonObject
            AaveAssetRow(
                contract = str(r, "contract") ?: return null,
                symbol = str(r, "symbol") ?: return null,
                name = str(r, "name") ?: return null,
                decimals = int(r, "decimals") ?: return null,
                suppliedRaw = big(r, "suppliedRaw") ?: return null,
                borrowedRaw = big(r, "borrowedRaw") ?: return null,
                suppliedUsd = dec(r, "suppliedUsd"),
                borrowedUsd = dec(r, "borrowedUsd"),
                supplyRateRay = big(r, "supplyRateRay") ?: return null,
                borrowRateRay = big(r, "borrowRateRay") ?: return null,
                collateral = bool(r, "collateral"),
            )
        } ?: return null
        val claimable = o["claimable"]?.jsonArray?.map { el ->
            val r = el.jsonObject
            ClaimableReward(
                contract = str(r, "contract") ?: return null,
                symbol = str(r, "symbol") ?: return null,
                decimals = int(r, "decimals") ?: return null,
                rawAmount = big(r, "rawAmount") ?: return null,
                decimalsKnown = bool(r, "decimalsKnown") ?: true,
            )
        } ?: return null
        return AavePosition(
            collateralUsd = dec(o, "collateralUsd") ?: return null,
            debtUsd = dec(o, "debtUsd") ?: return null,
            healthFactorRaw = big(o, "health") ?: return null,
            hasDebt = bool(o, "hasDebt") ?: return null,
            assets = assets,
            assetsKnown = bool(o, "assetsKnown") ?: return null,
            claimable = claimable,
            claimAssets = o["claimAssets"]?.jsonArray
                ?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList(),
            receiptContracts = o["receiptContracts"]?.jsonArray
                ?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList(),
        )
    }

    private fun encodeLido(l: LidoPosition): JsonObject = buildJsonObject {
        put("stEthRaw", bi(l.stEthRaw)); put("wstEthRaw", bi(l.wstEthRaw))
        put("rate", JsonPrimitive(l.stEthPerWstEthRaw?.toString()))
        put("stEthUsd", bd(l.stEthUsd)); put("wstEthUsd", bd(l.wstEthUsd))
    }

    private fun decodeLido(o: JsonObject): LidoPosition? {
        return LidoPosition(
            stEthRaw = big(o, "stEthRaw") ?: return null,
            wstEthRaw = big(o, "wstEthRaw") ?: return null,
            stEthPerWstEthRaw = big(o, "rate"),
            stEthUsd = dec(o, "stEthUsd"),
            wstEthUsd = dec(o, "wstEthUsd"),
        )
    }

    private fun encodeUni(u: UniPositions): JsonObject = buildJsonObject {
        put("truncated", JsonPrimitive(u.truncated))
        put("positions", buildJsonArray {
            u.positions.forEach { p ->
                add(buildJsonObject {
                    put("tokenId", bi(p.tokenId))
                    put("token0", JsonPrimitive(p.token0Contract))
                    put("token1", JsonPrimitive(p.token1Contract))
                    put("symbol0", JsonPrimitive(p.token0Symbol))
                    put("symbol1", JsonPrimitive(p.token1Symbol))
                    put("feeText", JsonPrimitive(p.feeText))
                    put("hasLiquidity", JsonPrimitive(p.hasLiquidity))
                    put("amount0", bd(p.amount0Units)); put("amount1", bd(p.amount1Units))
                    put("inRange", JsonPrimitive(p.inRange))
                    put("owed0", bd(p.owed0Units)); put("owed1", bd(p.owed1Units))
                    put("usdValue", bd(p.usdValue)); put("unpriced", JsonPrimitive(p.unpriced))
                    put("amountsKnown", JsonPrimitive(p.amountsKnown))
                })
            }
        })
    }

    private fun decodeUni(o: JsonObject): UniPositions? {
        val positions = o["positions"]?.jsonArray?.map { el ->
            val p = el.jsonObject
            UniPosition(
                tokenId = big(p, "tokenId") ?: return null,
                token0Contract = str(p, "token0") ?: return null,
                token1Contract = str(p, "token1") ?: return null,
                token0Symbol = str(p, "symbol0") ?: return null,
                token1Symbol = str(p, "symbol1") ?: return null,
                feeText = str(p, "feeText") ?: return null,
                hasLiquidity = bool(p, "hasLiquidity") ?: return null,
                amount0Units = dec(p, "amount0"),
                amount1Units = dec(p, "amount1"),
                inRange = bool(p, "inRange"),
                owed0Units = dec(p, "owed0") ?: return null,
                owed1Units = dec(p, "owed1") ?: return null,
                usdValue = dec(p, "usdValue"),
                unpriced = bool(p, "unpriced") ?: return null,
                amountsKnown = bool(p, "amountsKnown") ?: true,
            )
        } ?: return null
        return UniPositions(positions, bool(o, "truncated") ?: return null)
    }
}
