package com.bawa.wallet.nft

import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * G20 (GPT-05 §1.5): the last complete ownership snapshot per
 * (owner, chain), persisted as JSON in prefs (the app's store
 * precedent). Saved on every successful gallery publish; read
 * back only when a chain's refresh fails, so a failed page can
 * never be read as zero holdings — the snapshot's collections
 * render under a degraded row instead, and keep their counts.
 */
@Serializable
data class NftAttributeDto(val traitType: String, val value: String)

@Serializable
data class NftItemDto(
    val chainId: Long,
    val contract: String,
    val tokenId: String,
    val name: String? = null,
    val imageUrl: String? = null,
    val animationUrl: String? = null,
    val collectionName: String? = null,
    val collectionSymbol: String? = null,
    val tokenType: String? = null,
    val description: String? = null,
    val attributes: List<NftAttributeDto> = emptyList(),
    /** DR-06: indexer leg name, so a restored Routescan/
     *  OpenSea item keeps its provenance and is not
     *  re-segregated as spam for metadata its leg never
     *  publishes. Null in legacy snapshots = unknown. */
    val source: String? = null,
    /** Batch4: ERC-1155 copies survived the snapshot now
     *  (they were silently dropped on restore). */
    val amount: String? = null,
) {
    fun toItem(): NftItem = NftItem(
        chainId = chainId,
        contract = contract,
        tokenId = tokenId,
        name = name,
        imageUrl = imageUrl,
        collectionName = collectionName,
        collectionSymbol = collectionSymbol,
        tokenType = tokenType,
        description = description,
        attributes = attributes.map { NftAttribute(it.traitType, it.value) },
        animationUrl = animationUrl,
        source = source?.let {
            runCatching { NftLeg.valueOf(it) }.getOrNull()
        },
        amount = amount,
    )

    companion object {
        fun from(item: NftItem): NftItemDto = NftItemDto(
            chainId = item.chainId,
            contract = item.contract,
            tokenId = item.tokenId,
            name = item.name,
            imageUrl = item.imageUrl,
            animationUrl = item.animationUrl,
            collectionName = item.collectionName,
            collectionSymbol = item.collectionSymbol,
            tokenType = item.tokenType,
            description = item.description,
            attributes = item.attributes.map { NftAttributeDto(it.traitType, it.value) },
            source = item.source?.name,
            amount = item.amount,
        )
    }
}

@Serializable
data class NftSnapshotDto(val items: List<NftItemDto> = emptyList())

class NftSnapshotStore(
    private val prefs: SharedPreferences,
    owner: String,
) {
    private val ownerKey = owner.lowercase()
    private val json = Json { ignoreUnknownKeys = true }

    private fun key(chainId: Long) = "nft_snapshot_${ownerKey}_$chainId"

    private fun provisionalKey(chainId: Long) =
        "nft_snapshot_prov_${ownerKey}_$chainId"

    /**
     * Persist [collections] as the chain's authoritative
     * snapshot — ONLY when [complete] is true. N-1 (deep-level
     * nft/positions): this store's contract is "the last
     * COMPLETE ownership snapshot", but the old save took no
     * completeness input, so a gallery cut short by the page
     * cap (NftService MAX_PAGES, surfaced as the state's
     * `truncated` flag) overwrote the previous genuinely
     * complete snapshot and was later rendered, on a chain
     * failure, with snapshot authority. A truncated result is
     * now refused here (returns false, nothing written): the
     * live truncated gallery still renders in its own state
     * with its AUD-026 truncation note — it simply never
     * becomes the saved copy. Returns true when written.
     */
    fun save(chainId: Long, collections: List<NftCollection>, complete: Boolean): Boolean {
        if (!complete) return false
        // RETEST10H empty-snapshot guard: a successful EMPTY
        // gallery never overwrites a non-empty snapshot — an
        // indexer erroneously returning zero items used to
        // destroy the saved copy. Empty-over-empty (or no
        // snapshot yet) still saves, so a genuinely empty
        // chain keeps an honest empty snapshot.
        if (collections.all { it.items.isEmpty() }) {
            val existing = load(chainId)
            if (existing != null && existing.any { it.items.isNotEmpty() }) {
                return false
            }
        }
        val dto = NftSnapshotDto(collections.flatMap { it.items }.map { NftItemDto.from(it) })
        prefs.edit().putString(key(chainId), json.encodeToString(NftSnapshotDto.serializer(), dto)).apply()
        return true
    }

    /** The saved collections for this chain, or null when no
     *  snapshot exists (a chain with none keeps the plain error
     *  state — missing never reads as zero). */
    fun load(chainId: Long): List<NftCollection>? {
        val raw = prefs.getString(key(chainId), null) ?: return null
        val dto = runCatching {
            json.decodeFromString(NftSnapshotDto.serializer(), raw)
        }.getOrNull() ?: return null
        return NftService.group(dto.items.map { it.toItem() })
    }

    /**
     * Batch4 provisional slot: a TRUNCATED gallery (page cap,
     * partial leg) is saved separately so disk first paint
     * can show it labelled saved/updating, without ever
     * overwriting the last complete snapshot's authority.
     * The empty-over-nonempty guard applies here too.
     */
    fun saveProvisional(
        chainId: Long,
        collections: List<NftCollection>,
    ): Boolean {
        if (collections.all { it.items.isEmpty() }) {
            val existing = loadProvisional(chainId)
            if (existing != null && existing.any { it.items.isNotEmpty() }) {
                return false
            }
        }
        val dto = NftSnapshotDto(
            collections.flatMap { it.items }.map { NftItemDto.from(it) },
        )
        prefs.edit().putString(
            provisionalKey(chainId),
            json.encodeToString(NftSnapshotDto.serializer(), dto),
        ).apply()
        return true
    }

    fun loadProvisional(chainId: Long): List<NftCollection>? {
        val raw = prefs.getString(provisionalKey(chainId), null) ?: return null
        val dto = runCatching {
            json.decodeFromString(NftSnapshotDto.serializer(), raw)
        }.getOrNull() ?: return null
        return NftService.group(dto.items.map { it.toItem() })
    }

    /** Best disk copy for first paint: complete snapshot
     *  first, else provisional. Second = is-provisional. */
    fun loadBest(chainId: Long): Pair<List<NftCollection>, Boolean>? {
        load(chainId)?.let { return it to false }
        loadProvisional(chainId)?.let { return it to true }
        return null
    }
}
