package com.bawa.wallet.chains

/**
 * G31 / W4-14 — the chain directory behind the custom-network
 * form: a bundled, searchable list of well-known networks
 * whose name / chain ID / RPC / explorer prefill the B25 form.
 *
 * PROVENANCE: transcribed 4 Dec 2026 from the public
 * chainid.network dataset (`chains.json`, the dataset behind
 * chainlist.org — ChainId.network, CC0/public dataset used
 * across the ecosystem for exactly this purpose). This is a
 * deliberately small subset: networks with a long-lived public
 * RPC endpoint, excluding every chain the wallet already ships
 * as a built-in (those never appear here — the form's own
 * duplicate check would refuse them anyway).
 *
 * UPSTREAM-DATA Batch 1 (9 Dec 2026): eight more EVM chains
 * from the upstream MIT core data (chains/ImportedChainData.kt):
 * Arc, Manta Pacific, Monad, Plasma, Robinhood Chain,
 * Stable, Tempo, X Layer. Name / chain ID / native symbol /
 * explorer come from Upstream; the RPC URLs come from the same
 * chainid.network dataset (first https endpoint per chain)
 * and were each probed live from the VM on 9 Dec 2026
 * (eth_chainId answered the recorded chain ID for all
 * eight — see branches/IMPORTEDB1-chain-data.md). Robinhood's
 * explorer is Upstream's default (RobinScan); chainid.network
 * lists a different explorer for it, recorded there.
 *
 * UPSTREAM-DATA Batch 2 (9 Dec 2026): the nineteen A2
 * chains joined Chain.BUILT_INS, so their directory
 * entries now overlap the built-ins — deliberately.
 * The entries stay: they are the prefill source the
 * B25 form validates against, and the save-time
 * duplicate check (CustomChains — a built-in chain ID
 * is refused) is the guard, not the directory's
 * membership. The overlap is exactly the nineteen A2
 * chain IDs, pinned by ChainDirectoryTest.
 *
 * TRUST MODEL: a directory entry is a typing convenience,
 * never a trust decision. Prefilling changes nothing about
 * verification — the form still runs B25's live check (the
 * RPC must answer and report the exact chain ID) before the
 * network is saved, so a stale or wrong endpoint in this list
 * fails closed with the existing message. RPC endpoints are
 * the networks' documented public endpoints at transcription
 * time; operators change, and the live check is what catches
 * it.
 */
object ChainDirectory {

    data class Entry(
        val name: String,
        val chainId: Long,
        val nativeSymbol: String,
        val rpcUrl: String,
        val explorerBase: String,
    )

    val ENTRIES: List<Entry> = listOf(
        Entry("Abstract", 2741, "ETH", "https://api.mainnet.abs.xyz", "https://abscan.org"),
        Entry("Arc", 5042, "USDC", "https://rpc.mainnet.arc.io", "https://explorer.arc.io"),
        Entry("Arbitrum Nova", 42170, "ETH", "https://nova.arbitrum.io/rpc", "https://nova.arbiscan.io"),
        Entry("Aurora", 1313161554, "ETH", "https://mainnet.aurora.dev", "https://aurorascan.dev"),
        Entry("Blast", 81457, "ETH", "https://rpc.blast.io", "https://blastscan.io"),
        Entry("Boba", 288, "ETH", "https://mainnet.boba.network", "https://bobascan.com"),
        Entry("Celo", 42220, "CELO", "https://forno.celo.org", "https://celoscan.io"),
        Entry("Cronos", 25, "CRO", "https://evm.cronos.org", "https://cronoscan.com"),
        Entry("Evmos", 9001, "EVMOS", "https://eth.bd.evmos.org:8545", "https://escan.live"),
        Entry("Fuse", 122, "FUSE", "https://rpc.fuse.io", "https://explorer.fuse.io"),
        Entry("Harmony", 1666600000, "ONE", "https://api.harmony.one", "https://explorer.harmony.one"),
        Entry("HyperEVM", 999, "HYPE", "https://rpc.hyperliquid.xyz/evm", "https://hyperevmscan.io"),
        Entry("Ink", 57073, "ETH", "https://rpc-gel.inkonchain.com", "https://explorer.inkonchain.com"),
        Entry("Kaia (Klaytn)", 8217, "KAIA", "https://public-en.node.kaia.io", "https://kaiascan.io"),
        Entry("Kava", 2222, "KAVA", "https://evm.kava.io", "https://kavascan.com"),
        Entry("Manta Pacific", 169, "ETH", "https://pacific-rpc.manta.network/http", "https://pacific-explorer.manta.network"),
        Entry("Metis Andromeda", 1088, "METIS", "https://andromeda.metis.io", "https://andromeda-explorer.metis.io"),
        Entry("Mode", 34443, "ETH", "https://mainnet.mode.network", "https://explorer.mode.network"),
        Entry("Monad", 143, "MON", "https://rpc.monad.xyz", "https://monadscan.com"),
        Entry("Moonbeam", 1284, "GLMR", "https://rpc.api.moonbeam.network", "https://moonscan.io"),
        Entry("Moonriver", 1285, "MOVR", "https://rpc.api.moonriver.moonbeam.network", "https://moonriver.moonscan.io"),
        Entry("opBNB", 204, "BNB", "https://opbnb-mainnet-rpc.bnbchain.org", "https://opbnbscan.com"),
        Entry("Polygon zkEVM", 1101, "ETH", "https://polygon-zkevm.drpc.org", "https://zkevm.polygonscan.com"),
        Entry("Plasma", 9745, "XPL", "https://rpc.plasma.to", "https://plasmascan.to"),
        Entry("Public Goods Network", 424, "ETH", "https://rpc.publicgoods.network", "https://explorer.publicgoods.network"),
        Entry("Robinhood Chain", 4663, "ETH", "https://rpc.mainnet.chain.robinhood.com", "https://robin.etherscan.io"),
        Entry("Sei", 1329, "SEI", "https://evm-rpc.sei-apis.com", "https://seistream.app"),
        Entry("Soneium", 1868, "ETH", "https://rpc.soneium.org", "https://soneium.blockscout.com"),
        Entry("Sonic", 146, "S", "https://rpc.soniclabs.com", "https://sonicscan.org"),
        Entry("Stable", 988, "USDT0", "https://rpc.stable.xyz", "https://stablescan.xyz"),
        Entry("Taiko", 167000, "ETH", "https://rpc.mainnet.taiko.xyz", "https://taikoscan.io"),
        Entry("Tempo", 4217, "USD", "https://rpc.mainnet.tempo.xyz", "https://explore.tempo.xyz"),
        Entry("Unichain", 130, "ETH", "https://mainnet.unichain.org", "https://uniscan.xyz"),
        Entry("World Chain", 480, "ETH", "https://worldchain-mainnet.g.alchemy.com/public", "https://worldscan.org"),
        Entry("X Layer", 196, "OKB", "https://rpc.xlayer.tech", "https://www.okx.com/web3/explorer/xlayer"),
        Entry("Zora", 7777777, "ETH", "https://rpc.zora.energy", "https://explorer.zora.energy"),
    )

    /**
     * Local search over the bundled list: name, symbol or the
     * chain ID as text, case-insensitive substring. A blank
     * query returns the whole directory (the picker shows it
     * as a browsable list). Results keep directory order
     * (alphabetical by name, as transcribed).
     */
    fun search(query: String): List<Entry> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return ENTRIES
        return ENTRIES.filter { entry ->
            entry.name.lowercase().contains(q) ||
                entry.nativeSymbol.lowercase().contains(q) ||
                entry.chainId.toString().contains(q)
        }
    }

    /** The form prefill for one entry — the same shape the
     *  manual form validates and live-verifies, unchanged. */
    fun prefill(entry: Entry): CustomChainData = CustomChainData(
        chainId = entry.chainId,
        name = entry.name,
        nativeSymbol = entry.nativeSymbol,
        rpcUrl = entry.rpcUrl,
        explorerBase = entry.explorerBase,
    )
}
