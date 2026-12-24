package com.bawa.wallet.nft

import android.content.SharedPreferences

/**
 * G20 (GPT-05 §1.1): local, reversible collectible hiding.
 *
 * A rule is keyed by (chainId, contract lowercase, tokenId); a
 * rule with tokenId "" hides the WHOLE contract on that chain,
 * including items that arrive after the rule was made — that
 * future-arrivals scope is disclosed in the action's label.
 *
 * The suspected-spam signal is Muse's choice, made under
 * GPT-05 §1.1's requirement that auto-segregation happen only
 * on an "explicit, understood signal": an item is suspected
 * spam ONLY when its collection published no name AND no symbol
 * AND the item itself has no name, no image and no description
 * — the fully-unindexed signal. DR-06: that absence signal
 * only counts on the Blockscout leg, the one indexer that
 * publishes all of those fields; Routescan items are
 * ownership-only (item metadata absent by design) and
 * OpenSea never states a symbol, so a metadata-less item
 * from those legs — or of unknown provenance — is visible,
 * never dressed as spam. DEEPENING D5 adds a second
 * explicit signal: claim-bait (a domain in the name plus
 * claim/reward wording). Anything weaker (missing art
 * alone, an unfamiliar collection, an unpriced item) stays
 * visible. The Hidden screen states this rule in its own words.
 */
data class NftHideKey(
    val chainId: Long,
    val contract: String,
    val tokenId: String,
) {
    val isContractScope: Boolean get() = tokenId.isEmpty()
}

object NftHideRules {

    fun itemKey(item: NftItem): NftHideKey =
        NftHideKey(item.chainId, item.contract.lowercase(), item.tokenId)

    fun contractKey(item: NftItem): NftHideKey =
        NftHideKey(item.chainId, item.contract.lowercase(), "")

    /** True when any rule covers this item (item rule, or a
     *  contract-scope rule for its contract on its chain). */
    fun isHidden(rules: Set<NftHideKey>, item: NftItem): Boolean =
        rules.any { rule ->
            rule.chainId == item.chainId &&
                rule.contract == item.contract.lowercase() &&
                (rule.isContractScope || rule.tokenId == item.tokenId)
        }

    /** Muse's fully-unindexed spam signal (see file header).
     *  Claim-bait is explicit positive evidence and fires on
     *  every leg; absence-of-metadata only fires where the
     *  indexer publishes metadata (DR-06). */
    fun isSuspectedSpam(collection: NftCollection, item: NftItem): Boolean =
        (item.source == NftLeg.BLOCKSCOUT &&
            collection.name.isNullOrBlank() &&
            collection.symbol.isNullOrBlank() &&
            item.name.isNullOrBlank() &&
            item.imageUrl.isNullOrBlank() &&
            item.description.isNullOrBlank()) ||
            isClaimBait(collection, item)

    // DEEPENING D5: claim-bait airdrop spam (the ethrew item
    // stayed visible under the unindexed-only signal). A
    // domain in the collection/item NAME plus claim bait
    // wording anywhere in name/description segregates to
    // the reversible spam bucket. A domain only in a
    // description (legit project links) never segregates,
    // and neither does bait wording without a domain.
    private val domainInName = Regex(
        "(?i)\\b[a-z0-9-]+\\s*\\.\\s*(com|io|xyz|app|net|org|site|online|claim|rewards?)\\b",
    )
    private val spacedDomainInName = Regex(
        "(?i)\\b[a-z0-9-]+\\s+\\.\\s*(com|io|xyz|app|net|org|site|online)\\b",
    )
    private val claimBait = Regex(
        "(?i)\\b(claim|reward|airdrop|bonus|free|visit|redeem|winner|prize)\\b",
    )

    // BH-216: money-amount bait ("1600$ Random Ticket
    // TAKESAGA.com") — a domain plus a cash figure is the
    // same claim-bait signal with the bait word swapped
    // for an amount. Domain alone still never segregates.
    private val moneyBait = Regex(
        "(?i)(\\d[\\d,]*\\s*\\$|\\$\\s*\\d|\\b\\d[\\d,]*\\s*(usd|dollars?)\\b)",
    )

    /** A domain in the collection/item name (ordering demotion). */
    fun hasDomainName(collection: NftCollection, item: NftItem): Boolean =
        listOfNotNull(collection.name, item.name)
            .any { domainInName.containsMatchIn(it) }

    fun hasDomainName(item: NftItem): Boolean =
        listOfNotNull(item.collectionName, item.name)
            .any { domainInName.containsMatchIn(it) }

    fun isClaimBait(collection: NftCollection, item: NftItem): Boolean {
        val names = listOfNotNull(collection.name, item.name)
        if (names.none { domainInName.containsMatchIn(it) }) return false
        // Spaced-dot domains ("ethrew . com") exist only to
        // evade filters — that pattern alone segregates.
        if (names.any { spacedDomainInName.containsMatchIn(it) }) {
            return true
        }
        val haystack = (names + listOfNotNull(item.description))
            .joinToString(" ")
        return claimBait.containsMatchIn(haystack) ||
            names.any { moneyBait.containsMatchIn(it) }
    }

    data class Partition(
        val visible: List<NftCollection>,
        val hiddenByYou: List<NftCollection>,
        val suspectedSpam: List<NftCollection>,
    )

    /**
     * Split collections into the three buckets. Hidden-by-you
     * wins over suspected spam (an item the user hid is theirs
     * to unhide, whatever the spam signal says). [revealedSpam]
     * holds item keys the user unhid from the spam bucket in
     * this session — they stay visible until the app restarts.
     * Empty collections are dropped from every bucket.
     */
    fun partition(
        collections: List<NftCollection>,
        rules: Set<NftHideKey>,
        revealedSpam: Set<NftHideKey> = emptySet(),
    ): Partition {
        val visible = mutableListOf<NftCollection>()
        val hidden = mutableListOf<NftCollection>()
        val spam = mutableListOf<NftCollection>()
        for (collection in collections) {
            val v = mutableListOf<NftItem>()
            val h = mutableListOf<NftItem>()
            val s = mutableListOf<NftItem>()
            for (item in collection.items) {
                when {
                    isHidden(rules, item) -> h += item
                    isSuspectedSpam(collection, item) &&
                        itemKey(item) !in revealedSpam -> s += item
                    else -> v += item
                }
            }
            if (v.isNotEmpty()) visible += collection.copy(items = v)
            if (h.isNotEmpty()) hidden += collection.copy(items = h)
            if (s.isNotEmpty()) spam += collection.copy(items = s)
        }
        return Partition(visible, hidden, spam)
    }

    fun addItemHide(rules: Set<NftHideKey>, item: NftItem): Set<NftHideKey> =
        rules + itemKey(item)

    fun addContractHide(rules: Set<NftHideKey>, item: NftItem): Set<NftHideKey> =
        rules + contractKey(item)

    /** Remove every rule covering this item (its item rule and
     *  a contract-scope rule alike) — the Hidden screen's
     *  Unhide, and the snackbar Undo. */
    fun removeForItem(rules: Set<NftHideKey>, item: NftItem): Set<NftHideKey> =
        rules.filterNot { rule ->
            rule.chainId == item.chainId &&
                rule.contract == item.contract.lowercase() &&
                (rule.isContractScope || rule.tokenId == item.tokenId)
        }.toSet()

    /** Prefs encoding: one rule per line, `chainId|contract|tokenId`.
     *  DL-148: encode normalises (lowercased contract,
     *  trimmed tokenId) instead of relying on every key
     *  having been built via itemKey/contractKey — a direct
     *  NftHideKey with a checksummed contract used to encode
     *  a rule that isHidden could never match. */
    fun encode(rules: Set<NftHideKey>): String =
        rules.sortedWith(compareBy({ it.chainId }, { it.contract }, { it.tokenId }))
            .joinToString("\n") { "${it.chainId}|${it.contract.lowercase()}|${it.tokenId.trim()}" }

    fun decode(raw: String?): Set<NftHideKey> {
        if (raw.isNullOrBlank()) return emptySet()
        return raw.lines().mapNotNull { line ->
            val parts = line.split("|")
            if (parts.size != 3) return@mapNotNull null
            val chainId = parts[0].toLongOrNull() ?: return@mapNotNull null
            val contract = parts[1].trim().lowercase()
            if (contract.isEmpty()) return@mapNotNull null
            NftHideKey(chainId, contract, parts[2].trim())
        }.toSet()
    }
}

/**
 * Prefs-backed hide-rule store, scoped per owner address (the
 * CustomChains.save(prefs, …) precedent: stores in this app are
 * prefs-backed, no ViewModel involvement).
 */
class NftHideStore(
    private val prefs: SharedPreferences,
    owner: String,
) {
    private val key = "nft_hidden_" + owner.lowercase()

    fun load(): Set<NftHideKey> = NftHideRules.decode(prefs.getString(key, null))

    fun save(rules: Set<NftHideKey>) {
        prefs.edit().putString(key, NftHideRules.encode(rules)).apply()
    }

    fun hideItem(item: NftItem): Set<NftHideKey> =
        NftHideRules.addItemHide(load(), item).also { save(it) }

    fun hideContract(item: NftItem): Set<NftHideKey> =
        NftHideRules.addContractHide(load(), item).also { save(it) }

    fun unhideFor(item: NftItem): Set<NftHideKey> =
        NftHideRules.removeForItem(load(), item).also { save(it) }
}
