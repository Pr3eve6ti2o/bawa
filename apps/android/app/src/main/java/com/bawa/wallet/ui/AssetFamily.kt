package com.bawa.wallet.ui

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.nonevm.CosmosChains
import com.bawa.wallet.tokens.TokenRegistry
import java.math.BigDecimal
import java.math.BigInteger

/**
 * Batch 2 (minor12h item 7) — the ONE asset-family registry
 * and policy for Home, search, pickers, token detail and
 * hide. It replaces the two disagreeing grouping systems
 * (UnifiedTokenPolicy's symbol fold on Home only, and
 * AssetGroupingPolicy's registry (symbol, name) key on the
 * token page) that left USDC/USDT/ETH as singles everywhere
 * else and whenever only one chain was held.
 *
 * IDENTITY IS AN EXPLICIT MEMBER LIST, NEVER SYMBOL TEXT.
 * A row joins a family only when its exact identity is a
 * bundled member: a built-in chain's native asset (by
 * chainId — a custom network whose native symbol happens to
 * be ETH/USDC/USDT is NOT a member and can never inflate a
 * family), an exact TokenRegistry chain+contract entry, or
 * an exact non-EVM kind/mint (BTC, SOL, the known SPL
 * USDC/USDT/wSOL mints, Noble USDC, Cosmos SEI). Custom
 * tokens and lookalikes copying a symbol+name resolve to no
 * family and stay honest singles. Yield/issuer variants
 * (stETH, cbBTC, mSOL, sDAI, USDe…) are never members.
 *
 * Variants stay visible: bridged members (USDC.e, USD₮0,
 * USDT0, USDT.e, Stable's native USDT0) join the family row
 * tagged Bridged, wrapped members (WETH, WBTC, wSOL, WPOL,
 * WBNB, WAVAX, WMNT, WXDAI) tagged Wrapped; the member's own
 * symbol is what detail, pickers and signing screens show.
 * Aggregation is arithmetic over per-chain positions, never
 * a merged balance; signing only ever sees a member.
 *
 * Grouping is independent of balance, price and RPC health:
 * any present member makes the family row (even a single
 * held chain, even native+wrapped on one chain). Absent
 * members are synthesised for the detail list as display
 * rows only — known-zero only when the caller asserts the
 * last refresh checked them ([groups] absentCheckedZero),
 * otherwise "Couldn't check", never a fabricated zero.
 * Totals are honest: an unpriced held member or an unchecked
 * member marks the total incomplete instead of silently
 * presenting a partial sum as the total.
 */
object AssetFamily {

    enum class Variant { CANONICAL, WRAPPED, BRIDGED }

    /**
     * One bundled family member. [key] is the exact identity:
     * `evm:<chainId>:native`, `evm:<chainId>:<contract-lower>`,
     * `nonevm:<kind>` or `nonevm:SPL:<mint>`.
     */
    data class MemberDef(
        val familyId: String,
        val key: String,
        /** Display/test chain id; non-EVM sentinels match AssetKeys/CosmosChains. */
        val chainId: Long,
        val chainName: String,
        /** The member's own on-chain symbol (USDT0, WETH…), never the family symbol. */
        val memberSymbol: String,
        val variant: Variant,
        val decimals: Int,
        /** EVM contract, SPL mint, or null for a native/non-EVM-native member. */
        val contract: String? = null,
        /** Non-EVM kind (BTC/SOL/SPL/NOBLE/SEI), null for EVM members. */
        val nonEvmKind: String? = null,
    ) {
        val isEvm: Boolean get() = nonEvmKind == null
        /** Distinct-chain identity: native+wrapped on one chain share it. */
        val chainKey: String
            get() = if (isEvm) "evm:$chainId" else when (nonEvmKind) {
                "SPL" -> "nonevm:SOL"
                else -> "nonevm:$nonEvmKind"
            }
    }

    data class Family(
        val id: String,
        val symbol: String,
        val name: String,
        val members: List<MemberDef>,
    ) {
        val chainCount: Int = members.map { it.chainKey }.distinct().size
        /** The hide-store key, everywhere (Home, detail, manage). */
        val hideKey: String get() = "family:$id"
    }

    // ---- family catalogue (display identity only) ----
    private val FAMILY_META: List<Triple<String, String, String>> = listOf(
        Triple("ETH", "ETH", "Ethereum"),
        Triple("USDC", "USDC", "USD Coin"),
        Triple("USDT", "USDT", "Tether USD"),
        Triple("DAI", "DAI", "Dai Stablecoin"),
        Triple("BTC", "BTC", "Bitcoin"),
        Triple("SOL", "SOL", "Solana"),
        Triple("POL", "POL", "Polygon"),
        Triple("BNB", "BNB", "BNB"),
        Triple("AVAX", "AVAX", "Avalanche"),
        Triple("MNT", "MNT", "Mantle"),
        Triple("XDAI", "xDAI", "Gnosis"),
        Triple("SEI", "SEI", "Sei"),
        // Batch 6: verified registry families (9/26/11 members).
        Triple("AAVE", "AAVE", "Aave"),
        Triple("LINK", "LINK", "Chainlink"),
        Triple("UNI", "UNI", "Uniswap"),
    )

    /**
     * Built-in native members by exact chainId. A chainId not
     * listed here (every custom network, and built-ins whose
     * coin has no multichain family) has no native family —
     * its native symbol is never consulted.
     */
    private val NATIVE_MEMBERS: Map<Long, Pair<String, Variant>> = mapOf(
        // ETH natives (13 built-in chains).
        1L to ("ETH" to Variant.CANONICAL),
        8453L to ("ETH" to Variant.CANONICAL),
        42161L to ("ETH" to Variant.CANONICAL),
        10L to ("ETH" to Variant.CANONICAL),
        59144L to ("ETH" to Variant.CANONICAL),
        324L to ("ETH" to Variant.CANONICAL),
        534352L to ("ETH" to Variant.CANONICAL),
        480L to ("ETH" to Variant.CANONICAL),
        130L to ("ETH" to Variant.CANONICAL),
        57073L to ("ETH" to Variant.CANONICAL),
        2741L to ("ETH" to Variant.CANONICAL),
        169L to ("ETH" to Variant.CANONICAL),
        4663L to ("ETH" to Variant.CANONICAL),
        137L to ("POL" to Variant.CANONICAL),
        56L to ("BNB" to Variant.CANONICAL),
        204L to ("BNB" to Variant.CANONICAL),
        43114L to ("AVAX" to Variant.CANONICAL),
        5000L to ("MNT" to Variant.CANONICAL),
        100L to ("XDAI" to Variant.CANONICAL),
        1329L to ("SEI" to Variant.CANONICAL),
        // Arc's native gas asset is USDC (priced $1 in
        // PriceService, 18 decimals pinned in ImportedB2 tests).
        5042L to ("USDC" to Variant.CANONICAL),
        // Stable's native gas asset is bridged USDT0 — in
        // the USDT family, tagged Bridged, never canonical.
        988L to ("USDT" to Variant.BRIDGED),
    )

    /**
     * Registry entries join by exact chain+contract; this map
     * only says which family a verified registry symbol
     * belongs to. ARB/OP have one verified chain each and
     * stay singles until more members are verified — a
     * family is never claimed from a symbol alone.
     */
    private val REGISTRY_FAMILY: Map<String, Pair<String, Variant>> = mapOf(
        "USDC" to ("USDC" to Variant.CANONICAL),
        "USDC.e" to ("USDC" to Variant.BRIDGED),
        "USDT" to ("USDT" to Variant.CANONICAL),
        "USD₮0" to ("USDT" to Variant.BRIDGED),
        "USDT0" to ("USDT" to Variant.BRIDGED),
        "USDT.e" to ("USDT" to Variant.BRIDGED),
        "DAI" to ("DAI" to Variant.CANONICAL),
        "WETH" to ("ETH" to Variant.WRAPPED),
        "WBTC" to ("BTC" to Variant.WRAPPED),
        "WPOL" to ("POL" to Variant.WRAPPED),
        "WBNB" to ("BNB" to Variant.WRAPPED),
        "WAVAX" to ("AVAX" to Variant.WRAPPED),
        "WMNT" to ("MNT" to Variant.WRAPPED),
        "WXDAI" to ("XDAI" to Variant.WRAPPED),
        // Batch 6: .e symbols are the bridged deployments
        // (Avalanche AAVE.e/LINK.e/UNI.e, verified on-chain);
        // USDt/USD₮ are Tether's own symbol spellings on
        // Avalanche/Celo (CG tether platform, verified).
        "AAVE" to ("AAVE" to Variant.CANONICAL),
        "AAVE.e" to ("AAVE" to Variant.BRIDGED),
        "LINK" to ("LINK" to Variant.CANONICAL),
        "LINK.e" to ("LINK" to Variant.BRIDGED),
        "UNI" to ("UNI" to Variant.CANONICAL),
        "UNI.e" to ("UNI" to Variant.BRIDGED),
        "USDt" to ("USDT" to Variant.CANONICAL),
        "USD₮" to ("USDT" to Variant.BRIDGED),
    )

    /**
     * Batch 6: plain-symbol bridged deployments — the
     * contract's own symbol is USDC/USDT, but the listing
     * (LI.FI coinKey USDCe / name) and on-chain name prove
     * the bridged variant. Exact (chainId, contract) only,
     * never symbol text: these four are tagged Bridged in
     * the family row instead of posing as canonical.
     */
    private val REGISTRY_OVERRIDES: Map<Pair<Long, String>, Pair<String, Variant>> = mapOf(
        (10L to "0x7f5c764cbc14f9669b88837ca1490cca17c31607") to ("USDC" to Variant.BRIDGED),
        (137L to "0x2791bca1f2de4661ed88a30c99a7a9449aa84174") to ("USDC" to Variant.BRIDGED),
        (42161L to "0xff970a61a04b1ca14834a43f5de4533ebddb5cc8") to ("USDC" to Variant.BRIDGED),
        (1329L to "0xb75d0b03c06a926e488e2659df1a861f860bd3d1") to ("USDT" to Variant.BRIDGED),
    )

    /** Exact non-EVM members: kind, or SPL mint. */
    private fun nonEvmMembers(): List<MemberDef> = listOf(
        MemberDef("BTC", "nonevm:BTC", -1L, "Bitcoin", "BTC", Variant.CANONICAL, 8, nonEvmKind = "BTC"),
        MemberDef("SOL", "nonevm:SOL", -2L, "Solana", "SOL", Variant.CANONICAL, 9, nonEvmKind = "SOL"),
        MemberDef(
            "SOL", "nonevm:SPL:So11111111111111111111111111111111111111112",
            -2L, "Solana", "wSOL", Variant.WRAPPED, 9,
            contract = "So11111111111111111111111111111111111111112", nonEvmKind = "SPL",
        ),
        MemberDef(
            "USDC", "nonevm:SPL:EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
            -2L, "Solana", "USDC", Variant.CANONICAL, 6,
            contract = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v", nonEvmKind = "SPL",
        ),
        MemberDef(
            "USDT", "nonevm:SPL:Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB",
            -2L, "Solana", "USDT", Variant.CANONICAL, 6,
            contract = "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB", nonEvmKind = "SPL",
        ),
        MemberDef(
            "USDC", "nonevm:NOBLE", CosmosChains.chainIdFor("NOBLE"),
            "Noble", "USDC", Variant.CANONICAL, 6, nonEvmKind = "NOBLE",
        ),
        MemberDef(
            "SEI", "nonevm:SEI", CosmosChains.chainIdFor("SEI"),
            "Sei (Cosmos)", "SEI", Variant.CANONICAL, 6, nonEvmKind = "SEI",
        ),
    )

    /** Every bundled family with its exact members. */
    val FAMILIES: List<Family> by lazy {
        val members = mutableListOf<MemberDef>()
        for (chain in Chain.BUILT_INS) {
            val (familyId, variant) = NATIVE_MEMBERS[chain.chainId] ?: continue
            members += MemberDef(
                familyId = familyId,
                key = "evm:${chain.chainId}:native",
                chainId = chain.chainId,
                chainName = chain.name,
                memberSymbol = chain.nativeSymbol,
                variant = variant,
                decimals = chain.nativeDecimals,
            )
        }
        for (info in TokenRegistry.BUNDLED) {
            val (familyId, variant) =
                REGISTRY_OVERRIDES[info.chainId to info.contract.lowercase()]
                    ?: REGISTRY_FAMILY[info.symbol] ?: continue
            members += MemberDef(
                familyId = familyId,
                key = "evm:${info.chainId}:${info.contract.lowercase()}",
                chainId = info.chainId,
                chainName = Chain.BUILT_INS.firstOrNull { it.chainId == info.chainId }?.name
                    ?: "Chain ${info.chainId}",
                memberSymbol = info.symbol,
                variant = variant,
                decimals = info.decimals,
                contract = info.contract,
            )
        }
        members += nonEvmMembers()
        FAMILY_META.map { (id, symbol, name) ->
            Family(id, symbol, name, members.filter { it.familyId == id })
        }.filter { it.members.isNotEmpty() }
    }

    private val byKey: Map<String, MemberDef> by lazy {
        FAMILIES.flatMap { it.members }.associateBy { it.key }
    }
    private val byId: Map<String, Family> by lazy { FAMILIES.associateBy { it.id } }

    fun family(id: String): Family? = byId[id]

    /** The exact member for an EVM identity, or null (custom/lookalike/custom-chain). */
    fun memberForEvm(chainId: Long, contract: String?): MemberDef? =
        byKey["evm:$chainId:${contract?.lowercase() ?: "native"}"]

    fun familyIdForEvm(chainId: Long, contract: String?): String? =
        memberForEvm(chainId, contract)?.familyId

    /** The exact member for a non-EVM entry (kind + SPL mint). */
    fun memberForNonEvm(kind: String, mint: String?): MemberDef? =
        if (kind == "SPL") mint?.let { byKey["nonevm:SPL:$it"] } else byKey["nonevm:$kind"]

    fun familyIdForNonEvm(kind: String, mint: String?): String? =
        memberForNonEvm(kind, mint)?.familyId

    fun familyOf(row: AssetRow): Family? =
        familyIdForEvm(row.chain.chainId, row.contract)?.let { byId[it] }

    fun familyOf(entry: WalletViewModel.NonEvmUi): Family? =
        familyIdForNonEvm(entry.kind, entry.mint)?.let { byId[it] }

    /** Variant tag for pickers/detail; null for canonical members. */
    fun variantTag(variant: Variant): String? = when (variant) {
        Variant.CANONICAL -> null
        Variant.WRAPPED -> "Wrapped"
        Variant.BRIDGED -> "Bridged"
    }

    fun variantTagForEvm(chainId: Long, contract: String?): String? =
        memberForEvm(chainId, contract)?.let { variantTag(it.variant) }

    fun variantTagForNonEvm(kind: String, mint: String?): String? =
        memberForNonEvm(kind, mint)?.let { variantTag(it.variant) }

    // ---- holdings ----

    /**
     * One member's position. [present] = a real balance row
     * backs it; absent members are synthesised display rows
     * ([known] false unless the caller asserted checked-zero).
     */
    data class Member(
        val chainId: Long,
        val chainName: String,
        /** The member's own symbol (WETH, USDT0…), verbatim. */
        val symbol: String,
        val amount: BigDecimal,
        val usdValue: BigDecimal?,
        val usdPrice: BigDecimal?,
        val evm: AssetRow?,
        val nonEvm: WalletViewModel.NonEvmUi?,
        val variant: Variant = Variant.CANONICAL,
        val memberKey: String = "",
        val present: Boolean = true,
        /** False = balance unchecked/failed; amount is a placeholder, never shown as zero. */
        val known: Boolean = true,
    ) {
        val held: Boolean get() = known && amount.signum() > 0
    }

    data class Unified(
        val symbol: String,
        val name: String,
        val members: List<Member>,
        val familyId: String = symbol,
        /** Chains the family spans (registry fact), not just present rows. */
        val familyChainCount: Int = members.map { it.chainId }.distinct().size,
    ) {
        /**
         * Chain holdings, highest first: priced held by fiat,
         * then unpriced held (above zero chains — an unpriced
         * holding is still money), then known-zero, then
         * unchecked; chain name breaks ties deterministically.
         */
        val sortedMembers: List<Member> = members.sortedWith(
            compareBy<Member> { member ->
                when {
                    !member.known -> 3
                    member.amount.signum() > 0 && member.usdValue != null -> 0
                    member.amount.signum() > 0 -> 1
                    else -> 2
                }
            }.thenByDescending { it.usdValue ?: BigDecimal.ZERO }
                .thenByDescending { it.amount }
                // BH-505: all-zero ties must not default the
                // action member to Abstract by alphabet —
                // Ethereum mainnet first, then chain name.
                .thenBy { if (it.chainId == 1L) 0 else 1 }
                .thenBy { it.chainName.lowercase() }
                .thenBy { it.symbol.lowercase() },
        )
        val chainCount: Int get() = familyChainCount
        val presentMembers: List<Member> get() = members.filter { it.present }
        val heldCount: Int get() = members.count { it.held }
        val totalAmount: BigDecimal =
            members.filter { it.known }
                .fold(BigDecimal.ZERO) { acc, m -> acc + m.amount }
        /**
         * Priced sum; null when nothing held is priced. Never
         * silently complete: [pricedComplete] is false when a
         * held member is unpriced or any member is unchecked.
         */
        val totalUsd: BigDecimal? = run {
            val priced = members.mapNotNull { it.usdValue }
            when {
                priced.isNotEmpty() -> priced.fold(BigDecimal.ZERO) { a, v -> a + v }
                members.all { it.known && it.amount.signum() == 0 } -> BigDecimal.ZERO
                else -> null
            }
        }
        val pricedComplete: Boolean =
            members.all { it.known && (it.amount.signum() == 0 || it.usdValue != null) }
        /** Canonical vs bridged subtotals (detail honesty when both are held). */
        val bridgedUsd: BigDecimal? = members
            .filter { it.variant == Variant.BRIDGED }
            .mapNotNull { it.usdValue }
            .takeIf { it.isNotEmpty() }
            ?.fold(BigDecimal.ZERO) { a, v -> a + v }
        val hasBridgedHeld: Boolean =
            members.any { it.variant == Variant.BRIDGED && it.held }
        val hasCanonicalHeld: Boolean =
            members.any { it.variant != Variant.BRIDGED && it.held }

        fun sharePercent(member: Member): Int? {
            val total = totalUsd ?: return null
            val value = member.usdValue ?: return null
            if (total.signum() <= 0 || value.signum() < 0) return null
            return value.multiply(BigDecimal(100))
                .divide(total, 0, java.math.RoundingMode.HALF_UP)
                .toInt().coerceIn(0, 100)
        }

        /** Highest held member, else the first present member. */
        val primary: Member =
            sortedMembers.firstOrNull { it.held }
                ?: sortedMembers.firstOrNull { it.present }
                ?: sortedMembers.first()
        /**
         * Unit price from a canonical member's market
         * (preferring a present canonical), never a bridged
         * variant's depegged print when a canonical exists.
         */
        val price: BigDecimal? =
            sortedMembers.firstOrNull {
                it.variant == Variant.CANONICAL && it.usdPrice != null
            }?.usdPrice ?: sortedMembers.firstNotNullOfOrNull { it.usdPrice }
        val hideKey: String get() = "family:$familyId"
    }

    private fun evmMember(def: MemberDef, row: AssetRow): Member = Member(
        chainId = def.chainId,
        chainName = def.chainName,
        symbol = row.symbol.ifBlank { def.memberSymbol },
        amount = BigDecimal(row.rawBalance).movePointLeft(row.decimals),
        usdValue = row.usdValue
            ?: if (row.rawBalance.signum() == 0) BigDecimal.ZERO else null,
        usdPrice = row.usdPrice,
        evm = row,
        nonEvm = null,
        variant = def.variant,
        memberKey = def.key,
        present = true,
        known = true,
    )

    private fun nonEvmMember(def: MemberDef, entry: WalletViewModel.NonEvmUi): Member = Member(
        chainId = def.chainId,
        chainName = def.chainName,
        symbol = entry.symbol.ifBlank { def.memberSymbol },
        amount = BigDecimal(entry.balanceRaw).movePointLeft(entry.decimals),
        usdValue = entry.usdValue
            ?: if (entry.balanceKnown && entry.balanceRaw.signum() == 0) {
                BigDecimal.ZERO
            } else {
                null
            },
        usdPrice = entry.usdPrice,
        evm = null,
        nonEvm = entry,
        variant = def.variant,
        memberKey = def.key,
        present = true,
        known = entry.balanceKnown,
    )

    private fun absentMember(def: MemberDef, checkedZero: Boolean): Member = Member(
        chainId = def.chainId,
        chainName = def.chainName,
        symbol = def.memberSymbol,
        amount = BigDecimal.ZERO,
        usdValue = if (checkedZero) BigDecimal.ZERO else null,
        usdPrice = null,
        evm = null,
        nonEvm = null,
        variant = def.variant,
        memberKey = def.key,
        present = false,
        known = checkedZero,
    )

    /** A zero-balance EVM row for an absent member (detail/search tap target). */
    fun zeroRow(def: MemberDef): AssetRow? {
        if (!def.isEvm) return null
        val chain = Chain.BUILT_INS.firstOrNull { it.chainId == def.chainId } ?: return null
        val info = def.contract?.let { TokenRegistry.find(def.chainId, it) }
        return AssetRow(
            chain = chain,
            token = info,
            symbol = def.memberSymbol,
            name = info?.name ?: chain.name,
            contract = def.contract,
            rawBalance = BigInteger.ZERO,
            decimals = def.decimals,
            usdPrice = null,
            usdValue = null,
        )
    }

    fun defFor(member: Member): MemberDef? = byKey[member.memberKey]

    /**
     * Family groups for the rows present. A family appears
     * when ANY member row is present — one held chain, a
     * zero native, native+wrapped on one chain — so the row
     * never flickers between single and unified as balances,
     * prices or RPC legs come and go. Members list every
     * family chain (absent synthesised per [absentCheckedZero]).
     */
    fun groups(
        evm: List<AssetRow>,
        nonEvm: List<WalletViewModel.NonEvmUi>,
        absentCheckedZero: Boolean = false,
    ): Map<String, Unified> {
        val present = mutableMapOf<String, MutableMap<String, Member>>()
        for (row in evm) {
            val def = memberForEvm(row.chain.chainId, row.contract) ?: continue
            present.getOrPut(def.familyId) { mutableMapOf() }[def.key] = evmMember(def, row)
        }
        for (entry in nonEvm) {
            val def = memberForNonEvm(entry.kind, entry.mint) ?: continue
            present.getOrPut(def.familyId) { mutableMapOf() }[def.key] =
                nonEvmMember(def, entry)
        }
        return present.mapNotNull { (familyId, byMemberKey) ->
            val family = byId[familyId] ?: return@mapNotNull null
            val members = family.members.map { def ->
                byMemberKey[def.key] ?: absentMember(def, absentCheckedZero)
            }
            familyId to Unified(
                symbol = family.symbol,
                name = family.name,
                members = members,
                familyId = family.id,
                familyChainCount = family.chainCount,
            )
        }.toMap()
    }

    /** One family recomputed from live rows (detail never holds a stale snapshot). */
    fun group(
        familyId: String,
        evm: List<AssetRow>,
        nonEvm: List<WalletViewModel.NonEvmUi>,
        absentCheckedZero: Boolean = false,
    ): Unified? = groups(evm, nonEvm, absentCheckedZero)[familyId]

    fun isFolded(row: AssetRow, groups: Map<String, Unified>): Boolean =
        familyIdForEvm(row.chain.chainId, row.contract)?.let { it in groups } == true

    fun isFolded(entry: WalletViewModel.NonEvmUi, groups: Map<String, Unified>): Boolean =
        familyIdForNonEvm(entry.kind, entry.mint)?.let { it in groups } == true

    // ---- hide-key migration ----

    /**
     * Map a stored hide key to its current form: old
     * `unified:<SYMBOL>`, member `evm:<chain>:<contract|native>`
     * and `nonevm:<kind>` / `nonevm:SPL:<mint>` keys for a
     * family member become `family:<id>`; anything else is
     * returned unchanged. Applied on load and on every
     * hide/unhide so Home, detail and manage agree.
     */
    fun migrateHideKey(key: String): String {
        if (key.startsWith("family:")) return key
        if (key.startsWith("unified:")) {
            val symbol = key.removePrefix("unified:")
            val family = FAMILIES.firstOrNull {
                it.id.equals(symbol, ignoreCase = true) ||
                    it.symbol.equals(symbol, ignoreCase = true)
            }
            return family?.hideKey ?: key
        }
        if (key.startsWith("evm:")) {
            val parts = key.split(":")
            if (parts.size == 3) {
                val chainId = parts[1].toLongOrNull() ?: return key
                val contract = parts[2].takeUnless { it == "native" }
                familyIdForEvm(chainId, contract)?.let { return "family:$it" }
            }
            return key
        }
        if (key.startsWith("nonevm:")) {
            val rest = key.removePrefix("nonevm:")
            val familyId = if (rest.startsWith("SPL:")) {
                familyIdForNonEvm("SPL", rest.removePrefix("SPL:"))
            } else {
                familyIdForNonEvm(rest, null)
            }
            familyId?.let { return "family:$it" }
            return key
        }
        return key
    }

    fun migrateHideKeys(keys: Set<String>): Set<String> =
        keys.map { migrateHideKey(it) }.toSet()

    /** The hide key for a row: its family, else its own member id. */
    fun hideKeyFor(row: AssetRow): String =
        familyOf(row)?.hideKey
            ?: "evm:${row.chain.chainId}:${row.contract?.lowercase() ?: "native"}"

    fun hideKeyFor(entry: WalletViewModel.NonEvmUi): String =
        familyOf(entry)?.hideKey
            ?: if (entry.kind == "SPL") "nonevm:SPL:${entry.mint}" else "nonevm:${entry.kind}"

    // ---- picker ordering ----

    /**
     * Picker order: family members contiguous (family ranked
     * by its largest held fiat, then first appearance),
     * highest holding first inside the family; singles keep
     * their relative order among themselves by the same rank.
     * Selection still returns the exact member row — signing
     * never sees a family.
     */
    fun orderForPicker(rows: List<AssetRow>): List<AssetRow> {
        val groupKey = rows.map { row ->
            familyIdForEvm(row.chain.chainId, row.contract)
                ?.let { "family:$it" }
                ?: "single:${row.chain.chainId}:${row.contract?.lowercase() ?: "native"}"
        }
        val groupRank = mutableMapOf<String, BigDecimal>()
        val groupFirst = mutableMapOf<String, Int>()
        rows.forEachIndexed { index, row ->
            val key = groupKey[index]
            groupFirst.putIfAbsent(key, index)
            val value = row.usdValue ?: BigDecimal.ZERO
            if (value > (groupRank[key] ?: BigDecimal.ZERO)) groupRank[key] = value
        }
        return rows.indices.sortedWith(
            compareByDescending<Int> { groupRank[groupKey[it]] ?: BigDecimal.ZERO }
                .thenBy { groupFirst[groupKey[it]] ?: it }
                .thenByDescending { rows[it].usdValue ?: BigDecimal.ZERO }
                .thenByDescending { rows[it].rawBalance }
                .thenBy { it },
        ).map { rows[it] }
    }
}
