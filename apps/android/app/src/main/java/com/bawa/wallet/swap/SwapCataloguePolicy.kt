package com.bawa.wallet.swap

/** REDO C3 catalogue policy (A15/A18 X5-X8,X13,X20; probes 22 Dec).
 * LI.FI 26/29 chains; Abstract/Manta/opBNB no source. Payload verified
 * is not wallet-verified. Flagged demoted+labelled, never hidden. */
object SwapCataloguePolicy {
    val NO_CATALOGUE_CHAINS: Set<Long> = setOf(2741L, 169L, 204L)
    fun catalogueSupported(chainId: Long): Boolean = chainId !in NO_CATALOGUE_CHAINS
    enum class Venue { EXECUTABLE, NOT_YET }
    fun venue(chainId: Long): Venue =
        if (SpenderPolicy.forChain(chainId).targets.isNotEmpty()) Venue.EXECUTABLE else Venue.NOT_YET
    fun notYetChains(builtIns: Collection<Long>): List<Long> = builtIns.filter { venue(it) == Venue.NOT_YET }
    fun lifiNativeAddress(chainId: Long): String = when (chainId) {
        42220L -> "0x471EcE3750Da237f93B8E339c536989b8978a438"
        5042L -> "0x3600000000000000000000000000000000000000"
        988L -> "0x779Ded0c9e1022225f8E0630b35a9b54bE713736"
        4217L -> "0x20C0000000000000000000000000000000000000"
        else -> "0x0000000000000000000000000000000000000000"
    }
    fun isNativeRestatement(chainId: Long, contract: String?): Boolean =
        contract != null && contract.equals(lifiNativeAddress(chainId), true) &&
            lifiNativeAddress(chainId) != "0x0000000000000000000000000000000000000000"
    /** Denomination conversion native<->contract form (X20): Arc/Stable 18<->6. */
    fun nativeFormDecimals(chainId: Long): Int = when(chainId){5042L,988L->18;4217L->6;42220L->18;else->18}
    fun contractFormDecimals(chainId: Long): Int = when(chainId){5042L,988L,4217L->6;42220L->18;else->18}
    fun convertFormAmount(raw: java.math.BigInteger, fromDecimals: Int, toDecimals: Int): java.math.BigInteger =
        if (toDecimals>=fromDecimals) raw.multiply(java.math.BigInteger.TEN.pow(toDecimals-fromDecimals))
        else raw.divide(java.math.BigInteger.TEN.pow(fromDecimals-toDecimals))

    /** First-viewport order: held(value) -> native+max4 majors -> catalogue
     * unflagged -> remaining local -> flagged tail. Guarantees catalogue in
     * first 14 on Ethereum empty/holder fixtures (X5), not buried at row 142. */
    fun merge(local: List<PickerOption>, catalogue: List<PickerOption>): List<PickerOption> {
        val localKeys = local.map { it.key.chainId to it.key.contract?.lowercase() }.toSet()
        val extra = catalogue.filter { o ->
            (o.key.chainId to o.key.contract?.lowercase()) !in localKeys &&
                !isNativeRestatement(o.key.chainId, o.key.contract)
        }.distinctBy { it.key.chainId to it.key.contract?.lowercase() }
        val held = local.filter { (it.heldRaw?.signum() ?: 0) > 0 }
            .sortedWith(compareByDescending<PickerOption>{it.usdValue ?: java.math.BigDecimal.ZERO}.thenBy{it.symbol.lowercase()})
        val restLocal = local.filter { it !in held }
        val majors = restLocal.filter { it.verified }.take(5)
        val remainingLocal = restLocal.filter { it !in majors }
        // BH-102: wallet-verified (registry/native) first.
        // Payload sourceVerified is only a tie-break below
        // that — it must never crown an impostor over the
        // canonical token (the policy header's own rule).
        val catGood = extra.filter { !it.flagged }.sortedWith(compareByDescending<PickerOption>{it.verified}.thenByDescending{it.sourceVerified}.thenBy{it.symbol.lowercase()}.thenBy{it.key.contract?.lowercase()?:""})
        val catFlagged = extra.filter { it.flagged }.sortedBy { it.symbol.lowercase() }
        return held + majors + catGood + remainingLocal + catFlagged
    }
    fun contractPreview(option: PickerOption, visible: List<PickerOption>): String? {
        val contract = option.key.contract ?: return null
        val clash = visible.any { o -> o !== option && o.key.chainId==option.key.chainId &&
            o.symbol.equals(option.symbol,true) && !o.key.sameToken(option.key) }
        return if (clash) contract.take(6)+"…"+contract.takeLast(4) else null
    }
    /** Precomputed lowercase index; clash set once per filtered list. */
    class Index(val options: List<PickerOption>) {
        private val hay = options.map { (it.symbol+" "+it.name+" "+(it.key.contract?:"")).lowercase() }
        fun search(query: String, cap: Int = 500): List<PickerOption> {
            val q=query.trim().lowercase(); if(q.isEmpty()) return options
            // BH-102/701: substring hits are RANKED, not kept
            // in catalogue order — exact contract, then
            // wallet-verified, then exact symbol / symbol
            // prefix / name prefix / containment, flagged
            // last. Before, a payload-verified impostor
            // (0xbe04…5bd6 "PEPE") outranked canonical PEPE
            // and canonical SHIB sat 4th as "Unverified".
            // Payload sourceVerified never lifts a row above
            // a wallet-verified one; it is not a rank input
            // at all here.
            fun tier(o: PickerOption): Int {
                val s=o.symbol.lowercase(); val n=o.name.lowercase()
                return when {
                    o.key.contract?.lowercase()==q -> 0
                    s==q -> 1
                    s.startsWith(q) -> 2
                    n.startsWith(q) -> 3
                    else -> 4
                }
            }
            val hits=ArrayList<PickerOption>()
            for(i in options.indices){ if(hay[i].contains(q)) hits+=options[i] }
            return hits.sortedWith(
                compareBy<PickerOption>{tier(it)}
                    .thenByDescending{it.verified}
                    .thenBy{it.flagged}
                    .thenByDescending{(it.heldRaw?.signum()?:0)>0}
                    .thenBy{it.symbol.lowercase()}
                    .thenBy{it.key.contract?.lowercase()?:""},
            ).take(cap)
        }
        fun clashKeys(filtered: List<PickerOption>): Set<String> {
            val counts=filtered.groupingBy{it.key.chainId.toString()+":"+it.symbol.lowercase()}.eachCount()
            return filtered.filter{(counts[it.key.chainId.toString()+":"+it.symbol.lowercase()]?:0)>1}
                .map{it.key.chainId.toString()+":"+(it.key.contract?.lowercase()?:"native")}.toSet()
        }
    }
    enum class CatalogueState { LOCAL_ONLY, LOADING, LOADED, UNAVAILABLE, NO_SOURCE }
    fun state(chainId: Long?, loading: Boolean, loaded: Boolean, failed: Boolean): CatalogueState = when {
        chainId!=null && !catalogueSupported(chainId) -> CatalogueState.NO_SOURCE
        loading -> CatalogueState.LOADING
        failed -> CatalogueState.UNAVAILABLE
        loaded -> CatalogueState.LOADED
        else -> CatalogueState.LOCAL_ONLY
    }
    /** Anatomy B: only a loaded LI.FI EVM catalogue may
     *  claim "All tokens on <chain>". Solana (-2, Jupiter
     *  trending 50 + search) and TON (-3, STON.fi popular
     *  50) are partial lists — their count line must say
     *  how many are shown, never "all". BNB (56) is a
     *  normal LI.FI catalogue chain and may claim all. */
    fun claimsAllTokens(chainId: Long?, state: CatalogueState): Boolean =
        state == CatalogueState.LOADED && chainId != null &&
            chainId > 0 && catalogueSupported(chainId)
    fun countLine(state: CatalogueState, count: Int, chainName: String): String = when(state){
        CatalogueState.LOADED -> "$count tokens · All tokens on $chainName"
        CatalogueState.LOADING -> "Loading tokens…" // BH-S05: no chain narration
        CatalogueState.NO_SOURCE -> "$count tokens · $chainName"
        CatalogueState.UNAVAILABLE -> "$count tokens · $chainName"
        CatalogueState.LOCAL_ONLY -> "$count tokens · $chainName"
    }
    /** BH-102: the Unverified chip decision. Payload
     *  sourceVerified must NOT suppress it (that hid the
     *  label on the PEPE impostor while canonical PEPE wore
     *  it). The chip shows where identity is actually in
     *  doubt: an unverified row whose symbol clashes with
     *  another visible row on the chain, or a search-merged
     *  row (market identity, never registry-checked by the
     *  catalogue). A lone catalogue row keeps the pick-time
     *  interstitial as its gate instead of a chip on every
     *  one of thousands of rows. */
    fun showUnverifiedChip(option: PickerOption, symbolClash: Boolean): Boolean =
        !option.verified && !option.flagged &&
            (symbolClash || option.source == "search")

    /** Search merge, deduped and RE-RANKED as one list
     *  (BH-102 live 23 Dec: canonical PEPE arrived only via
     *  search rows and sat under catalogue impostors
     *  pepecoin/PPBLZ because catalogue hits always came
     *  first). Same tier order as Index.search. */
    fun mergeSearch(
        catalogueHits: List<PickerOption>,
        searchRows: List<PickerOption>,
        query: String = "",
    ): List<PickerOption> {
        val seen=catalogueHits.map{it.key.chainId to it.key.contract?.lowercase()}.toMutableSet()
        val all=catalogueHits + searchRows.filter{ seen.add(it.key.chainId to it.key.contract?.lowercase()) }
        val q=query.trim().lowercase(); if(q.isEmpty()) return all
        fun tier(o: PickerOption): Int {
            val s=o.symbol.lowercase(); val n=o.name.lowercase()
            return when {
                o.key.contract?.lowercase()==q -> 0
                s==q -> 1
                s.startsWith(q) -> 2
                n.startsWith(q) -> 3
                else -> 4
            }
        }
        return all.sortedWith(
            compareBy<PickerOption>{tier(it)}
                .thenByDescending{it.verified}
                .thenBy{it.flagged}
                .thenByDescending{(it.heldRaw?.signum()?:0)>0}
                .thenBy{it.symbol.lowercase()}
                .thenBy{it.key.contract?.lowercase()?:""},
        )
    }
}
class SwapCatalogueCache(private val ttlMillis: Long=24L*3600*1000, private val maxEntries:Int=8){
    private data class Entry(val at:Long,val options:List<PickerOption>)
    private val entries=LinkedHashMap<Long,Entry>()
    @Synchronized fun get(chainId:Long,now:Long):List<PickerOption>?{val e=entries[chainId]?:return null
        if(now-e.at>7*ttlMillis){entries.remove(chainId);return null};return e.options}
    @Synchronized fun isFresh(chainId:Long,now:Long):Boolean{val e=entries[chainId]?:return false;return now-e.at<=ttlMillis}
    @Synchronized fun put(chainId:Long,options:List<PickerOption>,now:Long){if(options.isEmpty())return
        entries[chainId]=Entry(now,options);while(entries.size>maxEntries)entries.remove(entries.keys.first())}
    @Synchronized fun size()=entries.size
}
