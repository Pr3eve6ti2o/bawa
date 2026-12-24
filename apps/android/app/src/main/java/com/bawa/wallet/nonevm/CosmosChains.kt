package com.bawa.wallet.nonevm

import com.bawa.wallet.engine.Bech32
import wallet.core.jni.CoinType
import java.math.BigInteger

/**
 * R1 (UPSTREAM-DATA Batch 4a): the Cosmos family — Cosmos Hub,
 * Osmosis, Celestia, Injective, Sei (Cosmos), THORChain,
 * Mayachain, Noble. Same mnemonic, same account indices,
 * WalletCore signing; per-chain derivation paths, bech32
 * prefixes, on-chain denoms and keyless LCD endpoints.
 *
 * The derivation paths, SLIP-44 coin types, address prefixes
 * and decimals are the T1 data (chains/ImportedChainData.kt, taken
 * from Upstream's MIT core data in Batch 1) — this file is the
 * wiring that makes them usable, not a second copy of the
 * data. The cross-check test pins every field here against
 * ImportedChainData. The on-chain denoms (uatom, uosmo, utia, inj,
 * usei, rune, cacao, uusdc) are the chains' own facts: each
 * was verified live from the VM on 9 Dec 2026 (supply
 * by_denom, or a funded account's balance where the LCD
 * does not implement by_denom — see
 * branches/IMPORTEDB4a-cosmos.md for the full probe log).
 *
 * Address forms — all bech32 of the compressed public key's
 * HASH160, EXCEPT Injective:
 * - ATOM/OSMO/TIA/SEI/RUNE/CACAO/NOBLE: bech32(hrp, hash160)
 *   under the chain's hrp ("cosmos", "osmo", "celestia",
 *   "sei", "thor", "maya", "noble"). The hash160 is the same
 *   function the BTC/UTXO tracks use (KeyEngine.utxoHash160).
 * - INJ: Injective is an ethsecp256k1 chain — its addresses
 *   are the Ethereum address (last 20 bytes of keccak256 of
 *   the uncompressed public key) bech32-encoded under "inj".
 *   The keccak is BouncyCastle's KeccakDigest(256) (the
 *   original Keccak padding, not SHA3), pinned by the known
 *   vectors in the JVM test. The on-device test arbitrates
 *   this against WalletCore's own NATIVEINJECTIVE default.
 *
 * WalletCore coin types: this build's binding has COSMOS,
 * OSMOSIS, NATIVEINJECTIVE, THORCHAIN, SEI and NOBLE — but
 * NO Celestia and NO Mayachain coin type. Those two derive
 * through their path-siblings (Celestia shares Cosmos's
 * m/44'/118'/0'/0 path; Mayachain shares THORChain's
 * m/44'/931'/0'/0 path) and are bech32-encoded under their
 * own hrp. The key material is identical either way — the
 * hrp is the only difference between a Cosmos and a Celestia
 * address from the same key — so the sibling route is exact,
 * not an approximation. It is recorded on the two entries.
 *
 * Sei (Cosmos) vs Sei (EVM): the EVM chain 1329 ("Sei", 18
 * decimals, 0x address) already exists as a built-in (Batch
 * 2). Cosmos-Sei is a different chain (network "pacific-1",
 * 6 decimals, "sei" bech32 address, SLIP-44 118). The two are
 * never conflated: this track's kind is "SEI" with the
 * display name "Sei (Cosmos)", its own sentinel id (-13)
 * and its own LCD; the EVM chain keeps its name "Sei", its
 * chain id 1329 and its own pipeline. A Cosmos-Sei address
 * is never accepted as an EVM-Sei recipient and vice versa.
 *
 * Balances: Cosmos LCD (REST) bank balances, one keyless
 * public endpoint per chain, each probed live (see
 * [CosmosEndpoints]). No Upstream endpoint is used anywhere, and
 * no API key exists or is ever embedded.
 *
 * Fees: a MsgSend costs a fixed gas limit of 200,000 on
 * every chain (the Cosmos ecosystem norm for a bank send)
 * and a per-chain fee pin in the smallest denom, chosen at
 * or above the chain's documented minimum gas price for
 * that gas (Cosmos Hub 0.025 uatom/gas, Osmosis 0.025
 * uosmo/gas, Celestia 0.02 utia/gas, Injective 5e8 inj-wei/
 * gas, Sei 0.1 usei/gas, Noble 0.125 uusdc/gas, THORChain
 * 0.02 RUNE flat, Mayachain 0.02 CACAO flat). The fee is
 * shown at review in native units before anything is
 * signed; a broadcast that the node rejects for fees fails
 * closed with the node's own wording, never a silent retry.
 * The pins are arbitrated live by the broadcast-attempt
 * proofs (see the branch file): a node rejection naming
 * fees would move the pin, not the test.
 *
 * History: unavailable on all eight in this batch. The LCD
 * serves transaction queries, but no Cosmos history reader
 * exists in the app (HistoryService is Blockscout-shaped) —
 * building one is follow-up work, and the Batch 2 precedent
 * is to record the state honestly rather than fake it.
 *
 * Send: signed via WalletCore's Cosmos proto (SIGN_MODE_
 * DIRECT over the LCD-read account number + sequence) and
 * broadcast via the LCD's /cosmos/tx/v1beta1/txs endpoint
 * in BROADCAST_MODE_SYNC. The test-mnemonic accounts hold
 * no funds, so a send can only be proven to the Batch 3
 * standard: the node rejects the well-formed signed
 * transaction with an ante-handler error (insufficient
 * funds / account sequence), which proves the broadcast
 * endpoint is live and the transaction parsed. The
 * signature itself is verified independently in Python
 * against the known public key (see the branch file).
 */
object CosmosChains {

    /** Gas limit for a MsgSend on every chain (see header). */
    const val SEND_GAS_LIMIT: Long = 200_000L

    val COSMOS_HUB = CosmosChain(
        kind = "ATOM", name = "Cosmos Hub", symbol = "ATOM",
        coin = CoinType.COSMOS, pathPrefix = "m/44'/118'/0'/0",
        slip44 = 118, bech32Hrp = "cosmos", decimals = 6,
        denom = "uatom", binancePair = "ATOMUSDT",
        chainId = "cosmoshub-4", feeBaseUnits = 5_000L,
        sendEnabled = true,
        historyAvailable = true, // RECHECK F2: LCD tx-search history reader
    )
    val OSMOSIS = CosmosChain(
        kind = "OSMO", name = "Osmosis", symbol = "OSMO",
        coin = CoinType.OSMOSIS, pathPrefix = "m/44'/118'/0'/0",
        slip44 = 118, bech32Hrp = "osmo", decimals = 6,
        denom = "uosmo", binancePair = "OSMOUSDT",
        chainId = "osmosis-1", feeBaseUnits = 5_000L,
        sendEnabled = true,
        historyAvailable = true, // RECHECK F2: LCD tx-search history reader
    )
    val CELESTIA = CosmosChain(
        kind = "TIA", name = "Celestia", symbol = "TIA",
        // No CELESTIA coin type in this WalletCore build:
        // derives through the path-sibling COSMOS (same
        // m/44'/118'/0'/0 path), bech32-encoded under
        // "celestia" (see the file header).
        coin = CoinType.COSMOS, pathPrefix = "m/44'/118'/0'/0",
        slip44 = 118, bech32Hrp = "celestia", decimals = 6,
        denom = "utia", binancePair = "TIAUSDT",
        chainId = "celestia", feeBaseUnits = 4_000L,
        sendEnabled = true,
        historyAvailable = true, // RECHECK F2: LCD tx-search history reader
    )
    val INJECTIVE = CosmosChain(
        kind = "INJ", name = "Injective", symbol = "INJ",
        coin = CoinType.NATIVEINJECTIVE, pathPrefix = "m/44'/60'/0'/0",
        slip44 = 60, bech32Hrp = "inj", decimals = 18,
        denom = "inj", binancePair = "INJUSDT",
        chainId = "injective-1", feeBaseUnits = 100_000_000_000_000L,
        sendEnabled = true,
        historyAvailable = true, // RECHECK F2: LCD tx-search history reader
    )
    val SEI_COSMOS = CosmosChain(
        // "Sei (Cosmos)" — NOT the EVM chain 1329 (see the
        // file header). Kind "SEI" lives in the NonEvmUi
        // namespace, which never holds EVM chains.
        kind = "SEI", name = "Sei (Cosmos)", symbol = "SEI",
        coin = CoinType.SEI, pathPrefix = "m/44'/118'/0'/0",
        slip44 = 118, bech32Hrp = "sei", decimals = 6,
        denom = "usei", binancePair = "SEIUSDT",
        chainId = "pacific-1", feeBaseUnits = 20_000L,
        sendEnabled = true,
        historyAvailable = true, // RECHECK F2: LCD tx-search history reader
    )
    val THORCHAIN = CosmosChain(
        kind = "RUNE", name = "THORChain", symbol = "RUNE",
        coin = CoinType.THORCHAIN, pathPrefix = "m/44'/931'/0'/0",
        slip44 = 931, bech32Hrp = "thor", decimals = 8,
        denom = "rune", binancePair = "RUNEUSDT",
        chainId = "thorchain-1", feeBaseUnits = 2_000_000L,
        sendEnabled = true,
        historyAvailable = true, // RECHECK F2: LCD tx-search history reader
    )
    val MAYACHAIN = CosmosChain(
        kind = "CACAO", name = "Mayachain", symbol = "CACAO",
        // No MAYACHAIN coin type in this WalletCore build:
        // derives through the path-sibling THORCHAIN (same
        // m/44'/931'/0'/0 path), bech32-encoded under "maya"
        // (see the file header).
        coin = CoinType.THORCHAIN, pathPrefix = "m/44'/931'/0'/0",
        slip44 = 931, bech32Hrp = "maya", decimals = 10,
        denom = "cacao", binancePair = null, // No Binance
        // pair for CACAO (api.binance.com: "Invalid symbol",
        // probed 9 Dec 2026) — Mayachain is unpriced,
        // honestly (the Batch 2 X Layer precedent). The
        // balance still ships.
        chainId = "mayachain-mainnet-v1", feeBaseUnits = 2_000_000_000L,
        sendEnabled = true,
        // historyAvailable stays false: RECHECK F2 — both Mayachain hosts disable unbounded tx search (HTTP 403).
    )
    val NOBLE = CosmosChain(
        kind = "NOBLE", name = "Noble", symbol = "USDC",
        coin = CoinType.NOBLE, pathPrefix = "m/44'/118'/0'/0",
        slip44 = 118, bech32Hrp = "noble", decimals = 6,
        denom = "uusdc", binancePair = "USDCUSDT",
        chainId = "noble-1", feeBaseUnits = 25_000L,
        sendEnabled = true,
        historyAvailable = true, // RECHECK F2: LCD tx-search history reader
    )

    /** The eight R1 chains, in Upstream rank order. */
    val ALL: List<CosmosChain> = listOf(
        COSMOS_HUB, OSMOSIS, CELESTIA, INJECTIVE, SEI_COSMOS, THORCHAIN, MAYACHAIN, NOBLE,
    )

    fun byKind(kind: String): CosmosChain? = ALL.firstOrNull { it.kind == kind }

    fun isCosmosKind(kind: String): Boolean = byKind(kind) != null

    /** AssetKeys chain-id sentinels (-1 BTC, -2 SOL, -3 SPL,
     *  -4…-8 the five R7 UTXO chains are taken; the eight
     *  Cosmos chains continue down). */
    fun chainIdFor(kind: String): Long = when (kind) {
        "ATOM" -> -9L
        "OSMO" -> -10L
        "TIA" -> -11L
        "INJ" -> -12L
        "SEI" -> -13L
        "RUNE" -> -14L
        "CACAO" -> -15L
        "NOBLE" -> -16L
        else -> throw IllegalArgumentException("not an R1 Cosmos kind: $kind")
    }
}

data class CosmosChain(
    /** The NonEvmUi kind string ("ATOM", "OSMO", ...). */
    val kind: String,
    /** Display name — "Sei (Cosmos)" disambiguates the EVM
     *  chain "Sei" (see the file header). */
    val name: String,
    val symbol: String,
    /** The WalletCore coin type used for key derivation and
     *  signing. For Celestia and Mayachain this is the
     *  path-sibling (COSMOS / THORCHAIN) — see the header. */
    val coin: CoinType,
    /** Derivation-path prefix with the account/address index
     *  as the trailing component, e.g. "m/44'/118'/0'/0". */
    val pathPrefix: String,
    val slip44: Int,
    /** Bech32 human-readable part ("cosmos", "osmo", ...). */
    val bech32Hrp: String,
    val decimals: Int,
    /** The on-chain bank denom ("uatom", "inj", ...). */
    val denom: String,
    /** Binance spot pair for price + 24h change; null where
     *  no pair exists (CACAO — unpriced, honestly). */
    val binancePair: String?,
    /** The chain-id string the SignDoc carries
     *  ("cosmoshub-4", "pacific-1", ...). */
    val chainId: String,
    /** The send fee pin in the smallest denom (see header). */
    val feeBaseUnits: Long,
    /** False where no live-verifiable broadcast endpoint
     *  exists: the send form explains itself and refuses. */
    val sendEnabled: Boolean,
    /** History availability (Batch 2 precedent: honest). */
    val historyAvailable: Boolean = false,
) {
    /** The full account-0 derivation path (the T1 form). */
    fun pathForAccount0(): String = "$pathPrefix/0"

    /** The derivation path for account/address [index]. */
    fun pathForIndex(index: Int): String = "$pathPrefix/$index"

    /** The send gas limit (one value for every chain). */
    val gasLimit: Long get() = CosmosChains.SEND_GAS_LIMIT

    // Identity is the kind string: the data class's generated
    // equals would compare the CoinType by value (fine) but
    // the kind is the stable identity, as in UtxoChain.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CosmosChain) return false
        return kind == other.kind
    }

    override fun hashCode(): Int = kind.hashCode()
}

/**
 * The keyless public LCD (Cosmos REST) endpoints, one
 * auditable place. Every base URL was probed live from the
 * VM on 9 Dec 2026 (full log in
 * branches/IMPORTEDB4a-cosmos.md): each answered its chain's
 * node_info with the expected network id and its bank
 * balances endpoint for the test-mnemonic address. No Upstream
 * endpoint is used anywhere, and no API key exists or is
 * ever embedded.
 *
 * Fallbacks are a second, independently probed LCD host
 * for the same chain. THORChain and Mayachain have only
 * one verifiable host each: their own thornode/mayanode
 * hosts do not resolve from the VM (DNS NXDOMAIN there;
 * sinkholed locally), and PublicNode serves no
 * thorchain/maya REST (HTTP 404) — a failed read is an
 * unknown balance under the AUD-016 discipline, never a
 * fabricated zero.
 */
object CosmosEndpoints {
    const val COSMOSHUB_PRIMARY = "https://rest.cosmos.directory/cosmoshub"
    const val COSMOSHUB_FALLBACK = "https://cosmos-rest.publicnode.com"
    const val OSMOSIS_PRIMARY = "https://lcd-osmosis.keplr.app"
    const val OSMOSIS_FALLBACK = "https://lcd.osmosis.zone"
    const val CELESTIA_PRIMARY = "https://celestia-rest.publicnode.com"
    const val CELESTIA_FALLBACK = "https://rest.cosmos.directory/celestia"
    const val INJECTIVE_PRIMARY = "https://lcd.injective.network"
    const val INJECTIVE_FALLBACK = "https://injective-rest.publicnode.com"
    const val SEI_PRIMARY = "https://rest.cosmos.directory/sei"
    const val SEI_FALLBACK = "https://sei-rest.publicnode.com"
    const val THORCHAIN_PRIMARY = "https://rest.cosmos.directory/thorchain"
    // RECHECK F2: second hosts probed live from the VM
    // 10 Dec 2026 — Keplr's THORChain LCD answered
    // node_info (network thorchain-1) and balances;
    // Mayachain's own mayanode answered node_info
    // (mayachain-mainnet-v1) and balances. The earlier
    // single-host record (thornode/mayanode DNS-dead,
    // PublicNode 404) no longer holds for these two.
    const val THORCHAIN_FALLBACK = "https://lcd-thorchain.keplr.app"
    const val MAYACHAIN_PRIMARY = "https://rest.cosmos.directory/mayachain"
    const val MAYACHAIN_FALLBACK = "https://mayanode.mayachain.info"
    const val NOBLE_PRIMARY = "https://rest.cosmos.directory/noble"
    const val NOBLE_FALLBACK = "https://noble-api.polkachu.com"

    /** Every LCD base URL the R1 services use — pinned by
     *  test to contain no Upstream service string. */
    val ALL = listOf(
        COSMOSHUB_PRIMARY, COSMOSHUB_FALLBACK,
        OSMOSIS_PRIMARY, OSMOSIS_FALLBACK,
        CELESTIA_PRIMARY, CELESTIA_FALLBACK,
        INJECTIVE_PRIMARY, INJECTIVE_FALLBACK,
        SEI_PRIMARY, SEI_FALLBACK,
        THORCHAIN_PRIMARY, THORCHAIN_FALLBACK,
        MAYACHAIN_PRIMARY, MAYACHAIN_FALLBACK,
        NOBLE_PRIMARY, NOBLE_FALLBACK,
    )

    /** The LCD hosts for [chain], primary first. */
    fun forChain(chain: CosmosChain): List<String> = when (chain.kind) {
        "ATOM" -> listOf(COSMOSHUB_PRIMARY, COSMOSHUB_FALLBACK)
        "OSMO" -> listOf(OSMOSIS_PRIMARY, OSMOSIS_FALLBACK)
        "TIA" -> listOf(CELESTIA_PRIMARY, CELESTIA_FALLBACK)
        "INJ" -> listOf(INJECTIVE_PRIMARY, INJECTIVE_FALLBACK)
        "SEI" -> listOf(SEI_PRIMARY, SEI_FALLBACK)
        "RUNE" -> listOf(THORCHAIN_PRIMARY, THORCHAIN_FALLBACK)
        "CACAO" -> listOf(MAYACHAIN_PRIMARY, MAYACHAIN_FALLBACK)
        "NOBLE" -> listOf(NOBLE_PRIMARY, NOBLE_FALLBACK)
        else -> throw IllegalArgumentException("not an R1 Cosmos kind: ${chain.kind}")
    }
}

/**
 * Cosmos bech32 addresses: encode a 20-byte HASH160 under
 * a chain's hrp, validate a recipient address for exactly
 * one chain, and re-encode an address under another hrp
 * (the same 20 bytes — the hrp is the only difference
 * between a Cosmos and a Celestia address from the same
 * key, which is how the sibling-coin anchors are derived).
 */
object CosmosAddress {

    /** Encodes a 20-byte HASH160 as a bech32 address under [hrp]. */
    fun encode(hrp: String, hash160: ByteArray): String =
        Bech32.encodeBech32(hrp, hash160)

    /**
     * Whether [address] is a valid address for [kind]: the
     * chain's hrp, a valid Bech32 checksum, and exactly a
     * 20-byte payload. A Cosmos address is never a valid
     * Osmosis recipient (the hrp differs) and an Injective
     * address is never a valid Cosmos recipient.
     */
    fun isValid(kind: String, address: String): Boolean {
        val chain = CosmosChains.byKind(kind) ?: return false
        val text = address.trim()
        if (text != text.lowercase() && text != text.uppercase()) return false
        val decoded = Bech32.decodeBech32(text.lowercase()) ?: return false
        return decoded.first == chain.bech32Hrp && decoded.second.size == 20
    }

    /**
     * Re-encodes [address] under [newHrp] (same 20 payload
     * bytes). Null when the input is not a valid Bech32
     * address with a 20-byte payload. Used for the
     * Celestia/Mayachain WalletCore anchors (convert the
     * sibling coin's default address) and never for a
     * recipient — a recipient is validated, not converted.
     */
    fun convert(address: String, newHrp: String): String? {
        val decoded = Bech32.decodeBech32(address.trim().lowercase()) ?: return null
        if (decoded.second.size != 20) return null
        return Bech32.encodeBech32(newHrp, decoded.second)
    }

    /** The 20 payload bytes of a valid bech32 address, or null. */
    fun payload(address: String): ByteArray? {
        val decoded = Bech32.decodeBech32(address.trim().lowercase()) ?: return null
        return decoded.second.takeIf { it.size == 20 }
    }
}
