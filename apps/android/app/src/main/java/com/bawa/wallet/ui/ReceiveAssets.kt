package com.bawa.wallet.ui

/**
 * G31d (U16, wave-3): the unified Receive entry's asset model.
 * One Receive surface starts from the asset across families —
 * EVM natives and tokens on every chain, Bitcoin, Solana and
 * SPL tokens — instead of an EVM-only screen plus per-family
 * detours. This file is the pure half: the row targets, their
 * stable keys, the list ordering and the local search filter.
 * The composables in Receive.kt map the ViewModel's AssetRow /
 * NonEvmUi lists onto these targets and route a tap back to the
 * existing receive paths (ReceiveContent for EVM, NonEvmScreen
 * for BTC/SOL/SPL) — no receive behaviour lives here.
 */
sealed interface ReceiveAsset {
    /** Stable identity for selection state and test tags. */
    val key: String

    val symbol: String
    val name: String

    /** The network line shown under the name ("Base", "Solana"…). */
    val networkName: String

    /** B3: a known nonzero balance — groups first on Receive. */
    val held: Boolean get() = false

    data class Evm(
        val chainId: Long,
        val contract: String?,
        override val symbol: String,
        override val name: String,
        override val networkName: String,
        // RP2-3: the held row's DexScreener pair image, when
        // the price flow surfaced one — TokenIcon's fallback
        // source, carried from the AssetRow this target maps.
        val iconUrl: String? = null,
        override val held: Boolean = false,
    ) : ReceiveAsset {
        override val key: String =
            if (contract == null) "evm-$chainId-native" else "evm-$chainId-${contract.lowercase()}"
    }

    data class NonEvm(
        /** "BTC", "SOL", "SPL", the five R7 UTXO kinds, or the eight R1 Cosmos kinds. */
        val kind: String,
        /** The SPL mint for kind == "SPL"; null otherwise. */
        val mint: String?,
        override val symbol: String,
        override val name: String,
        override val networkName: String,
        override val held: Boolean = false,
    ) : ReceiveAsset {
        override val key: String = when (kind) {
            "BTC" -> "nonevm-btc"
            "SOL" -> "nonevm-sol"
            "BCH" -> "nonevm-bch"
            "LTC" -> "nonevm-ltc"
            "DOGE" -> "nonevm-doge"
            "DASH" -> "nonevm-dash"
            "ZEC" -> "nonevm-zec"
            // R1: the eight Cosmos chains (never the SPL
            // fallback below — a Cosmos row is not an SPL row).
            "ATOM" -> "cosmos-atom"
            "OSMO" -> "cosmos-osmo"
            "TIA" -> "cosmos-tia"
            "INJ" -> "cosmos-inj"
            "SEI" -> "cosmos-sei"
            "RUNE" -> "cosmos-rune"
            "CACAO" -> "cosmos-cacao"
            "NOBLE" -> "cosmos-noble"
            // R4/R5: Sui and Aptos join under their own keys
            // (never the SPL fallback below).
            "SUI" -> "sui-sui"
            "APT" -> "aptos-apt"
            // R6: the six singles join under their own keys
            // (never the SPL fallback below).
            "XRP" -> "singles-xrp"
            "NEAR" -> "singles-near"
            "XLM" -> "singles-xlm"
            "ALGO" -> "singles-algo"
            "DOT" -> "singles-dot"
            "ADA" -> "singles-ada"
            else -> "nonevm-spl-${mint ?: symbol}"
        }
    }
}

object ReceiveAssets {

    /**
     * Batch 6: system Back on the asset picker returns to
     * Home (the caller's onBack), it does not finish the
     * app. The picker is reached by Back from the QR, so a
     * second Back exiting read as a trap (batch-5 minor).
     * While an asset's QR is showing, Back returns to the
     * picker instead — the two handlers never both fire.
     */
    fun pickerBackReturnsHome(pickerShowing: Boolean): Boolean = pickerShowing


    /**
     * List order: see [order] — family-contiguous.
     */
    /**
     * Batch 2: family members contiguous (EVM USDC next to
     * SPL/Noble USDC), families in first-appearance order,
     * members in given order inside the family. Selection
     * still returns the exact chain target.
     */
    fun order(evm: List<ReceiveAsset.Evm>, nonEvm: List<ReceiveAsset.NonEvm>): List<ReceiveAsset> {
        val all: List<ReceiveAsset> = evm + nonEvm
        val groupKey = all.map { target ->
            val familyId = when (target) {
                is ReceiveAsset.Evm ->
                    AssetFamily.familyIdForEvm(target.chainId, target.contract)
                is ReceiveAsset.NonEvm ->
                    AssetFamily.familyIdForNonEvm(target.kind, target.mint)
            }
            familyId?.let { "family:$it" } ?: "single:${target.key}"
        }
        val groupFirst = mutableMapOf<String, Int>()
        groupKey.forEachIndexed { index, key -> groupFirst.putIfAbsent(key, index) }
        val familyOrdered = all.indices
            .sortedWith(compareBy<Int> { groupFirst[groupKey[it]] ?: it }.thenBy { it })
            .map { all[it] }
        // BH-012: the selector opened on minor EVM networks
        // with BTC/SOL buried deep. Held assets first, then
        // the major natives, then the family order — stable
        // within each band, nothing dropped or duplicated.
        fun band(target: ReceiveAsset): Int = when {
            target.held -> 0
            target is ReceiveAsset.NonEvm &&
                target.kind in setOf("BTC", "SOL") -> 1
            target is ReceiveAsset.Evm && target.contract == null &&
                target.chainId in DEPOSIT_CHAIN_PRIORITY -> 1
            else -> 2
        }
        return familyOrdered.withIndex()
            .sortedWith(compareBy({ band(it.value) }, { it.index }))
            .map { it.value }
    }

    /**
     * Makeover round 2: Receive opens on the QR, not the
     * picker. Default = held native first (NFT-TOUR low: a
     * held token such as DAI must not outrank held ETH as
     * the Receive default), else held EVM, else Ethereum
     * native, else first EVM, else first target. The picker
     * is one Back/selector tap away.
     */
    // C3 PB-06: held-native priority — dust on a minor
    // chain (Manta Pacific ETH) must not outrank Ethereum
    // as the Deposit default. Major chains first, then
    // Ethereum native, then any held asset.
    private val DEPOSIT_CHAIN_PRIORITY =
        listOf(1L, 8453L, 42161L, 10L, 137L, 56L)

    fun defaultKey(targets: List<ReceiveAsset>): String? =
        (DEPOSIT_CHAIN_PRIORITY.firstNotNullOfOrNull { chainId ->
            targets.firstOrNull {
                it is ReceiveAsset.Evm && it.held &&
                    it.contract == null && it.chainId == chainId
            }
        }
            ?: DEPOSIT_CHAIN_PRIORITY.firstNotNullOfOrNull { chainId ->
                targets.firstOrNull {
                    it is ReceiveAsset.Evm && it.held &&
                        it.chainId == chainId
                }
            }
            ?: targets.firstOrNull {
                it is ReceiveAsset.Evm && it.chainId == 1L && it.contract == null
            }
            ?: targets.firstOrNull {
                it is ReceiveAsset.Evm && it.held && it.contract == null
            }
            ?: targets.firstOrNull { it is ReceiveAsset.Evm && it.held }
            ?: targets.firstOrNull { it is ReceiveAsset.Evm }
            ?: targets.firstOrNull())?.key

    /**
     * UI2-10 (DEEP-UI #6): the Receive screen's account line —
     * which account the address being handed out belongs to.
     * The label source is the VM's current account, rendered
     * as the hero chip and the token page's scope line already
     * render it: the account's name, or — the token page's
     * fallback, kept — its short address when the name is
     * blank. The lookup is by the account's own index field
     * (the hero's form), not by list position. No matching
     * account, no line: the screen never invents a label (the
     * DEEP-UI closing register's §0.3 rule — the reason this
     * item stayed open until the source existed).
     */
    fun accountLabel(accounts: List<AccountUi>, currentIndex: Int): String? {
        val account = accounts.firstOrNull { it.index == currentIndex } ?: return null
        return account.name.ifBlank { WatchAccountRules.shortAddress(account.address) }
    }

    /**
     * The local search: a blank query returns the list whole;
     * otherwise a case-insensitive substring match over name,
     * symbol and network. Local only — the list is what's
     * loaded, never a network lookup.
     */
    fun filter(targets: List<ReceiveAsset>, query: String): List<ReceiveAsset> =
        targets.filter { matches(it, query) }

    /**
     * BATCH12: the one match predicate behind [filter], so
     * the selector sheet can filter with original indices
     * attached (a filtered tap must select the asset the
     * user saw, not the row at that position unfiltered).
     */
    fun matches(target: ReceiveAsset, query: String): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        return target.name.lowercase().contains(q) ||
            target.symbol.lowercase().contains(q) ||
            target.networkName.lowercase().contains(q)
    }
}
