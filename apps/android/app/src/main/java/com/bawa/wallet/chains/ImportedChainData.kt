package com.bawa.wallet.chains

/**
 * UPSTREAM-DATA Batch 1 (T1 + T2) — The upstream MIT-licensed
 * core chain data, transcribed as data (no Upstream code).
 *
 * SOURCES (pinned Upstream commit cc33f7cd, read-only on
 * the build machine, 9 Dec 2026):
 * - chain list + families: core/crates/primitives/src/chain.rs
 *   (57 variants; Blast deprecated, filtered from all())
 * - per-chain config: core/crates/primitives/src/chain_config.rs
 *   (network_id, SLIP-44, denom, chain type, block time, rank,
 *   swap/NFT/UTXO flags, stake config presence)
 * - derivation paths + schemes: core/crates/gem_derivation
 *   (default_derivation_path, derivation_scheme)
 * - native assets: core/crates/primitives/src/asset.rs
 *   (ChainAsset::from_chain — name, symbol, decimals)
 * - Cosmos bech32 prefixes: core/crates/primitives/src/chain_cosmos.rs
 * - explorer templates: core/crates/block_explorers
 *   (get_block_explorers' FIRST entry per chain = the
 *   default explorer; Metadata path styles + the custom
 *   explorers' own paths)
 *
 * LICENCE: the upstream core data is MIT (Copyright (c) 2023
 * Gem Wallet) — see the repo-root THIRD-PARTY-NOTICES and the
 * in-app Licences screen (Settings → Advanced → About →
 * Licences). The full MIT text is bundled at
 * app/src/main/assets/licences/GemWallet-MIT.txt.
 *
 * EXCLUDED, deliberately: every Upstream RPC endpoint / node,
 * the Upstream asset CDN, Upstream brand/name/logos, and Upstream's
 * backend services. Our design is keyless public RPCs
 * only; this file carries no endpoint a wallet could call.
 *
 * STATUS: reference data for the later R1–R6 batches. No
 * new chain family is enabled by this file — the wallet
 * still ships its 29 built-ins (Chain.BUILT_INS, twelve
 * before UPSTREAM-DATA Batch 2) plus custom networks. The derivation paths below VALIDATE the
 * WalletCore table KeyEngine already uses: EVM
 * m/44'/60'/0'/0/i, BTC m/84'/0'/0'/0/i and SOL
 * m/44'/501'/index'/0' all agree with Upstream at account 0
 * (pinned by ImportedChainDataTest).
 *
 * NOTABLE UPSTREAM QUIRKS, transcribed faithfully, not fixed:
 * - Injective is Cosmos-typed but derives on the EVM path
 *   (m/44'/60'/0'/0/0, SLIP-44 60) — Upstream's own choice.
 * - TON's native asset is named "Gram"/"GRAM" (9 decimals)
 *   in Upstream's table; the network is TON.
 * - Tempo has no native asset (rank -1 in Upstream); its asset
 *   row still names "Tempo"/"USD" (6 decimals).
 * - Stable's native asset is "USDT0" (mirrored); Arc's is
 *   "USDC". Both are Upstream's mirrored-native naming.
 * - AvalancheC's default explorer here is SnowScan
 *   (snowscan.xyz); our built-in Chain entry keeps
 *   Snowtrace (snowtrace.io) — this file does not
 *   overwrite shipped built-ins.
 */
object ImportedChainData {

    /** Upstream's 15 chain families (chain_type.rs). */
    enum class UpstreamFamily {
        ETHEREUM, BITCOIN, SOLANA, COSMOS, TON, TRON,
        APTOS, SUI, XRP, NEAR, STELLAR, ALGORAND,
        POLKADOT, CARDANO, HYPER_CORE,
    }

    /** gem_derivation's derivation_scheme. */
    enum class DerivationScheme {
        BIP44, BIP84, SLIP10, CARDANO,
    }

    /**
     * Address encoding per chain, as Upstream's gem_* crates
     * derive it (verified in gem_bitcoin/src/address.rs for
     * the UTXO family, gem_ton/src/address.rs for TON,
     * gem_tron/src/address/mod.rs for Tron, and
     * chain_cosmos.rs for the Cosmos hrps; EVM/Solana
     * match our own KeyEngine/Bech32 code).
     */
    enum class AddressFormat {
        /** 0x + 40 hex, EIP-55 checksummed. */
        EVM_HEX,
        /** BIP-84 native segwit bech32 (bc1q… / ltc1q…). */
        BECH32_SEGWIT,
        /** Legacy prefixed base58check P2PKH. */
        BASE58CHECK,
        /** CashAddr (bitcoincash:q…). */
        CASHADDR,
        /** Cosmos-family bech32; see [Entry.bech32Hrp]. */
        BECH32,
        /** Raw base58 (Solana ed25519). */
        BASE58,
        /** TON user-friendly base64url (EQ…/UQ…). */
        TON_BASE64,
        /** 0x + 64 hex (Aptos / Sui). */
        HEX_32,
        /** XRP classic address (r…). */
        XRP_CLASSIC,
        /** NEAR account id (named or implicit hex). */
        NEAR_ACCOUNT,
        /** Stellar StrKey (G…). */
        STELLAR_STRKEY,
        /** Algorand base32 (58 chars). */
        ALGORAND_BASE32,
        /** Polkadot SS58. */
        SS58,
        /** Cardano bech32 (addr1…). */
        CARDANO_BECH32,
    }

    data class Entry(
        /** Upstream's Chain variant name (chain.rs). */
        val upstreamName: String,
        val family: UpstreamFamily,
        /** Upstream's network_id verbatim (EVM decimal, Cosmos
         *  chain-id, Tron hex, Solana genesis hash, …). */
        val networkId: String,
        /** The EVM chain id, parsed from [networkId];
         *  null for every non-EVM chain (Tron's hex
         *  network id is not an EVM chain id). */
        val evmChainId: Long?,
        /** SLIP-44 coin type (chain_config.rs). */
        val slip44: Long,
        /** Upstream's default derivation path (account 0,
         *  index 0) — see [pathForAccount]/[pathForIndex]
         *  for the other axes. */
        val derivationPath: String,
        val derivationScheme: DerivationScheme,
        /** Upstream's native asset (asset.rs). */
        val nativeName: String,
        val nativeSymbol: String,
        val nativeDecimals: Int,
        val addressFormat: AddressFormat,
        /** Cosmos-family bech32 human-readable part;
         *  null for every other family. */
        val bech32Hrp: String?,
        /** The single literal prefix an address starts
         *  with, where one exists (0x, bc1q, thor, G,
         *  T, r, addr1, …); null where the format has
         *  no fixed prefix (Solana, TON, NEAR, …). */
        val addressPrefix: String?,
        /** Upstream's DEFAULT explorer for the chain
         *  (block_explorers' first entry). */
        val explorerName: String,
        val explorerBase: String,
        /** Path segments, e.g. "/tx", "/transaction",
         *  "/extrinsic" — joined as base + path + "/" +
         *  value, exactly as Upstream's Metadata does. */
        val explorerTxPath: String,
        val explorerAddressPath: String,
        /** Null where Upstream's explorer has no token page. */
        val explorerTokenPath: String?,
        val isSwapSupported: Boolean,
        val isNftSupported: Boolean,
        val isUtxo: Boolean,
        val isStakeSupported: Boolean,
        /** Blast only — Upstream's deprecated() list. */
        val isDeprecated: Boolean = false,
        /** False only for Tempo (rank -1 in Upstream). */
        val hasNativeAsset: Boolean = true,
        /** RuneScan/MayaScan strip a leading "0x" from
         *  tx hashes; every other explorer takes the
         *  hash verbatim. */
        val strip0xFromTxHash: Boolean = false,
        /** Upstream's block_time, milliseconds. */
        val blockTimeMs: Long,
        /** Upstream's rank (display ordering weight). */
        val rank: Int,
    ) {
        /** The explorer's transaction URL for [hash]. */
        fun txUrl(hash: String): String {
            val h = if (strip0xFromTxHash) hash.removePrefix("0x") else hash
            return "$explorerBase$explorerTxPath/$h"
        }

        /** The explorer's address URL for [address]. */
        fun addressUrl(address: String): String =
            "$explorerBase$explorerAddressPath/$address"

        /** The explorer's token URL, or null where the
         *  explorer has no token page. */
        fun tokenUrl(token: String): String? =
            explorerTokenPath?.let { "$explorerBase$it/$token" }

        /**
         * The derivation path for [account]: the account
         * component (always the component after the
         * coin type in Upstream's table) is replaced, the
         * rest of the path untouched.
         */
        fun pathForAccount(account: Int): String {
            val parts = derivationPath.split("/").toMutableList()
            require(parts.size >= 4) { "no account component in $derivationPath" }
            // parts[0] = "m", [1] = purpose, [2] = coin type,
            // [3] = the account — the component after the
            // coin type, keeping its hardened marker.
            val current = parts[3]
            parts[3] = if (current.endsWith("'")) "$account'" else "$account"
            return parts.joinToString("/")
        }

        /**
         * The derivation path for address [index]: the
         * trailing component is replaced, keeping its
         * hardened marker. Null for SLIP-10 chains
         * (Solana, TON, Aptos, Sui, NEAR, Stellar,
         * Algorand, Polkadot) — their paths have no
         * address-index axis; accounts vary instead
         * (see [pathForAccount]).
         */
        fun pathForIndex(index: Int): String? {
            if (derivationScheme == DerivationScheme.SLIP10) return null
            val parts = derivationPath.split("/").toMutableList()
            val last = parts.last()
            parts[parts.lastIndex] =
                if (last.endsWith("'")) "$index'" else "$index"
            return parts.joinToString("/")
        }
    }

    /**
     * All 57 chains, in Upstream's chain.rs declaration order.
     * Count pinned by ImportedChainDataTest (57, Blast included
     * and flagged deprecated).
     */
    val ALL: List<Entry> = listOf(
        Entry(
            upstreamName = "Bitcoin", family = UpstreamFamily.BITCOIN,
            networkId = "000000000019d6689c085ae165831e934ff763ae46a2a6c172b3f1b60a8ce26f",
            evmChainId = null, slip44 = 0,
            derivationPath = "m/84'/0'/0'/0/0",
            derivationScheme = DerivationScheme.BIP84,
            nativeName = "Bitcoin", nativeSymbol = "BTC", nativeDecimals = 8,
            addressFormat = AddressFormat.BECH32_SEGWIT,
            bech32Hrp = null, addressPrefix = "bc1q",
            explorerName = "Blockchair",
            explorerBase = "https://blockchair.com/bitcoin",
            explorerTxPath = "/transaction", explorerAddressPath = "/address",
            explorerTokenPath = null,
            isSwapSupported = true, isNftSupported = false, isUtxo = true,
            isStakeSupported = false, blockTimeMs = 600_000, rank = 100,
        ),
        Entry(
            upstreamName = "BitcoinCash", family = UpstreamFamily.BITCOIN,
            networkId = "000000000019d6689c085ae165831e934ff763ae46a2a6c172b3f1b60a8ce26f",
            evmChainId = null, slip44 = 145,
            derivationPath = "m/44'/145'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Bitcoin Cash", nativeSymbol = "BCH", nativeDecimals = 8,
            addressFormat = AddressFormat.CASHADDR,
            bech32Hrp = null, addressPrefix = "bitcoincash:",
            explorerName = "Blockchair",
            explorerBase = "https://blockchair.com/bitcoin-cash",
            explorerTxPath = "/transaction", explorerAddressPath = "/address",
            explorerTokenPath = null,
            isSwapSupported = true, isNftSupported = false, isUtxo = true,
            isStakeSupported = false, blockTimeMs = 600_000, rank = 40,
        ),
        Entry(
            upstreamName = "Litecoin", family = UpstreamFamily.BITCOIN,
            networkId = "12a765e31ffd4059bada1e25190f6e98c99d9714d334efa41a195a7e7e04bfe2",
            evmChainId = null, slip44 = 2,
            derivationPath = "m/84'/2'/0'/0/0",
            derivationScheme = DerivationScheme.BIP84,
            nativeName = "Litecoin", nativeSymbol = "LTC", nativeDecimals = 8,
            addressFormat = AddressFormat.BECH32_SEGWIT,
            bech32Hrp = null, addressPrefix = "ltc1q",
            explorerName = "Blockchair",
            explorerBase = "https://blockchair.com/litecoin",
            explorerTxPath = "/transaction", explorerAddressPath = "/address",
            explorerTokenPath = null,
            isSwapSupported = true, isNftSupported = false, isUtxo = true,
            isStakeSupported = false, blockTimeMs = 150_000, rank = 30,
        ),
        Entry(
            upstreamName = "Ethereum", family = UpstreamFamily.ETHEREUM,
            networkId = "1", evmChainId = 1, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Ethereum", nativeSymbol = "ETH", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "Etherscan",
            explorerBase = "https://etherscan.io",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = true, isUtxo = false,
            isStakeSupported = true, blockTimeMs = 12_000, rank = 85,
        ),
        Entry(
            upstreamName = "SmartChain", family = UpstreamFamily.ETHEREUM,
            networkId = "56", evmChainId = 56, slip44 = 9006,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "BNB Chain", nativeSymbol = "BNB", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "BscScan",
            explorerBase = "https://bscscan.com",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = true, isUtxo = false,
            isStakeSupported = true, blockTimeMs = 450, rank = 80,
        ),
        Entry(
            upstreamName = "Solana", family = UpstreamFamily.SOLANA,
            networkId = "5eykt4UsFv8P8NJdTREpY1vzqKqZKvdpKuc147dw2N9d",
            evmChainId = null, slip44 = 501,
            derivationPath = "m/44'/501'/0'/0'",
            derivationScheme = DerivationScheme.SLIP10,
            nativeName = "Solana", nativeSymbol = "SOL", nativeDecimals = 9,
            addressFormat = AddressFormat.BASE58,
            bech32Hrp = null, addressPrefix = null,
            explorerName = "Solscan",
            explorerBase = "https://solscan.io",
            explorerTxPath = "/tx", explorerAddressPath = "/account",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = true, isUtxo = false,
            isStakeSupported = true, blockTimeMs = 500, rank = 80,
        ),
        Entry(
            upstreamName = "Polygon", family = UpstreamFamily.ETHEREUM,
            networkId = "137", evmChainId = 137, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Polygon", nativeSymbol = "POL", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "PolygonScan",
            explorerBase = "https://polygonscan.com",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = true, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 1_500, rank = 30,
        ),
        Entry(
            upstreamName = "Thorchain", family = UpstreamFamily.COSMOS,
            networkId = "thorchain-1", evmChainId = null, slip44 = 931,
            derivationPath = "m/44'/931'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "THORChain", nativeSymbol = "RUNE", nativeDecimals = 8,
            addressFormat = AddressFormat.BECH32,
            bech32Hrp = "thor", addressPrefix = "thor",
            explorerName = "RuneScan",
            explorerBase = "https://runescan.io",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = null, strip0xFromTxHash = true,
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 6_000, rank = 30,
        ),
        Entry(
            upstreamName = "Mayachain", family = UpstreamFamily.COSMOS,
            networkId = "mayachain-mainnet-v1", evmChainId = null, slip44 = 931,
            derivationPath = "m/44'/931'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Maya", nativeSymbol = "CACAO", nativeDecimals = 10,
            addressFormat = AddressFormat.BECH32,
            bech32Hrp = "maya", addressPrefix = "maya",
            explorerName = "MayaScan",
            explorerBase = "https://www.mayascan.org",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = null, strip0xFromTxHash = true,
            isSwapSupported = false, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 6_000, rank = 30,
        ),
        Entry(
            upstreamName = "Cosmos", family = UpstreamFamily.COSMOS,
            networkId = "cosmoshub-4", evmChainId = null, slip44 = 118,
            derivationPath = "m/44'/118'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Cosmos", nativeSymbol = "ATOM", nativeDecimals = 6,
            addressFormat = AddressFormat.BECH32,
            bech32Hrp = "cosmos", addressPrefix = "cosmos",
            explorerName = "Mintscan",
            explorerBase = "https://www.mintscan.io/cosmos",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/assets",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = true, blockTimeMs = 6_000, rank = 40,
        ),
        Entry(
            upstreamName = "Osmosis", family = UpstreamFamily.COSMOS,
            networkId = "osmosis-1", evmChainId = null, slip44 = 118,
            derivationPath = "m/44'/118'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Osmosis", nativeSymbol = "OSMO", nativeDecimals = 6,
            addressFormat = AddressFormat.BECH32,
            bech32Hrp = "osmo", addressPrefix = "osmo",
            explorerName = "Mintscan",
            explorerBase = "https://www.mintscan.io/osmosis",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/assets",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = true, blockTimeMs = 900, rank = 50,
        ),
        Entry(
            upstreamName = "Arbitrum", family = UpstreamFamily.ETHEREUM,
            networkId = "42161", evmChainId = 42161, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Arbitrum ETH", nativeSymbol = "ETH", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "ArbiScan",
            explorerBase = "https://arbiscan.io",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 250, rank = 30,
        ),
        Entry(
            upstreamName = "Ton", family = UpstreamFamily.TON,
            networkId = "-239", evmChainId = null, slip44 = 607,
            derivationPath = "m/44'/607'/0'",
            derivationScheme = DerivationScheme.SLIP10,
            nativeName = "Gram", nativeSymbol = "GRAM", nativeDecimals = 9,
            addressFormat = AddressFormat.TON_BASE64,
            bech32Hrp = null, addressPrefix = null,
            explorerName = "TonViewer",
            explorerBase = "https://tonviewer.com",
            explorerTxPath = "/transaction", explorerAddressPath = "/address",
            explorerTokenPath = null,
            isSwapSupported = true, isNftSupported = true, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 400, rank = 50,
        ),
        Entry(
            upstreamName = "Tron", family = UpstreamFamily.TRON,
            networkId = "0x2b6653dc", evmChainId = null, slip44 = 195,
            derivationPath = "m/44'/195'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "TRON", nativeSymbol = "TRX", nativeDecimals = 6,
            addressFormat = AddressFormat.BASE58CHECK,
            bech32Hrp = null, addressPrefix = "T",
            explorerName = "TRONSCAN",
            explorerBase = "https://tronscan.org/#",
            explorerTxPath = "/transaction", explorerAddressPath = "/address",
            explorerTokenPath = null,
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = true, blockTimeMs = 3_000, rank = 70,
        ),
        Entry(
            upstreamName = "Doge", family = UpstreamFamily.BITCOIN,
            networkId = "1a91e3dace36e2be3bf030a65679fe821aa1d6ef92e7c9902eb318182c355691",
            evmChainId = null, slip44 = 3,
            derivationPath = "m/44'/3'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Dogecoin", nativeSymbol = "DOGE", nativeDecimals = 8,
            addressFormat = AddressFormat.BASE58CHECK,
            bech32Hrp = null, addressPrefix = "D",
            explorerName = "Blockchair",
            explorerBase = "https://blockchair.com/dogecoin",
            explorerTxPath = "/transaction", explorerAddressPath = "/address",
            explorerTokenPath = null,
            isSwapSupported = true, isNftSupported = false, isUtxo = true,
            isStakeSupported = false, blockTimeMs = 60_000, rank = 30,
        ),
        Entry(
            upstreamName = "Dash", family = UpstreamFamily.BITCOIN,
            networkId = "00000ffd590b1485b3caadc19b22e6379c733355108f107a430458cdf3407ab6",
            evmChainId = null, slip44 = 5,
            derivationPath = "m/44'/5'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Dash", nativeSymbol = "DASH", nativeDecimals = 8,
            addressFormat = AddressFormat.BASE58CHECK,
            bech32Hrp = null, addressPrefix = "X",
            explorerName = "Blockchair",
            explorerBase = "https://blockchair.com/dash",
            explorerTxPath = "/transaction", explorerAddressPath = "/address",
            explorerTokenPath = null,
            isSwapSupported = true, isNftSupported = false, isUtxo = true,
            isStakeSupported = false, blockTimeMs = 150_000, rank = 30,
        ),
        Entry(
            upstreamName = "Zcash", family = UpstreamFamily.BITCOIN,
            networkId = "00040fe8ec8471911baa1db1266ea15dd06b4a8a5c453883c000b031973dce08",
            evmChainId = null, slip44 = 133,
            derivationPath = "m/44'/133'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Zcash", nativeSymbol = "ZEC", nativeDecimals = 8,
            addressFormat = AddressFormat.BASE58CHECK,
            bech32Hrp = null, addressPrefix = "t1",
            explorerName = "3xpl",
            explorerBase = "https://3xpl.com/zcash",
            explorerTxPath = "/transaction", explorerAddressPath = "/address",
            explorerTokenPath = null,
            isSwapSupported = true, isNftSupported = false, isUtxo = true,
            isStakeSupported = false, blockTimeMs = 25_000, rank = 30,
        ),
        Entry(
            upstreamName = "Optimism", family = UpstreamFamily.ETHEREUM,
            networkId = "10", evmChainId = 10, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Optimism ETH", nativeSymbol = "ETH", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "Etherscan",
            explorerBase = "https://optimistic.etherscan.io",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 2_000, rank = 30,
        ),
        Entry(
            upstreamName = "Aptos", family = UpstreamFamily.APTOS,
            networkId = "1", evmChainId = null, slip44 = 637,
            derivationPath = "m/44'/637'/0'/0'/0'",
            derivationScheme = DerivationScheme.SLIP10,
            nativeName = "Aptos", nativeSymbol = "APT", nativeDecimals = 8,
            addressFormat = AddressFormat.HEX_32,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "AptosExplorer",
            explorerBase = "https://explorer.aptoslabs.com",
            explorerTxPath = "/txn", explorerAddressPath = "/account",
            explorerTokenPath = "/coin",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = true, blockTimeMs = 500, rank = 40,
        ),
        Entry(
            upstreamName = "Base", family = UpstreamFamily.ETHEREUM,
            networkId = "8453", evmChainId = 8453, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Base ETH", nativeSymbol = "ETH", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "BaseScan",
            explorerBase = "https://basescan.org",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 200, rank = 30,
        ),
        Entry(
            upstreamName = "AvalancheC", family = UpstreamFamily.ETHEREUM,
            networkId = "43114", evmChainId = 43114, slip44 = 9005,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Avalanche", nativeSymbol = "AVAX", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "SnowScan",
            explorerBase = "https://snowscan.xyz",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 900, rank = 30,
        ),
        Entry(
            upstreamName = "Sui", family = UpstreamFamily.SUI,
            networkId = "35834a8a", evmChainId = null, slip44 = 784,
            derivationPath = "m/44'/784'/0'/0'/0'",
            derivationScheme = DerivationScheme.SLIP10,
            nativeName = "Sui", nativeSymbol = "SUI", nativeDecimals = 9,
            addressFormat = AddressFormat.HEX_32,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "SuiScan",
            explorerBase = "https://suiscan.xyz/mainnet",
            explorerTxPath = "/tx", explorerAddressPath = "/account",
            explorerTokenPath = "/coin",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = true, blockTimeMs = 250, rank = 40,
        ),
        Entry(
            upstreamName = "Xrp", family = UpstreamFamily.XRP,
            networkId = "0", evmChainId = null, slip44 = 144,
            derivationPath = "m/44'/144'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "XRP", nativeSymbol = "XRP", nativeDecimals = 6,
            addressFormat = AddressFormat.XRP_CLASSIC,
            bech32Hrp = null, addressPrefix = "r",
            explorerName = "XrpScan",
            explorerBase = "https://xrpscan.com",
            explorerTxPath = "/tx", explorerAddressPath = "/account",
            explorerTokenPath = "/account",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 4_000, rank = 40,
        ),
        Entry(
            upstreamName = "OpBNB", family = UpstreamFamily.ETHEREUM,
            networkId = "204", evmChainId = 204, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "opBNB", nativeSymbol = "BNB", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "opBNBScan",
            explorerBase = "https://opbnb.bscscan.com",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 250, rank = 30,
        ),
        Entry(
            upstreamName = "Fantom", family = UpstreamFamily.ETHEREUM,
            networkId = "250", evmChainId = 250, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Fantom", nativeSymbol = "FTM", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "Fantom Explorer",
            explorerBase = "https://explorer.fantom.network",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = null,
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 1_000, rank = 30,
        ),
        Entry(
            upstreamName = "Gnosis", family = UpstreamFamily.ETHEREUM,
            networkId = "100", evmChainId = 100, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Gnosis Chain", nativeSymbol = "xDai", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "GnosisScan",
            explorerBase = "https://gnosisscan.io",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 5_000, rank = 30,
        ),
        Entry(
            upstreamName = "Celestia", family = UpstreamFamily.COSMOS,
            networkId = "celestia", evmChainId = null, slip44 = 118,
            derivationPath = "m/44'/118'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Celestia", nativeSymbol = "TIA", nativeDecimals = 6,
            addressFormat = AddressFormat.BECH32,
            bech32Hrp = "celestia", addressPrefix = "celestia",
            explorerName = "Mintscan",
            explorerBase = "https://www.mintscan.io/celestia",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/assets",
            isSwapSupported = false, isNftSupported = false, isUtxo = false,
            isStakeSupported = true, blockTimeMs = 2_800, rank = 40,
        ),
        Entry(
            upstreamName = "Injective", family = UpstreamFamily.COSMOS,
            networkId = "injective-1", evmChainId = null, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Injective", nativeSymbol = "INJ", nativeDecimals = 18,
            addressFormat = AddressFormat.BECH32,
            bech32Hrp = "inj", addressPrefix = "inj",
            explorerName = "Mintscan",
            explorerBase = "https://www.mintscan.io/injective",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/assets",
            isSwapSupported = false, isNftSupported = false, isUtxo = false,
            isStakeSupported = true, blockTimeMs = 600, rank = 40,
        ),
        Entry(
            upstreamName = "Sei", family = UpstreamFamily.COSMOS,
            networkId = "pacific-1", evmChainId = null, slip44 = 118,
            derivationPath = "m/44'/118'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Sei", nativeSymbol = "SEI", nativeDecimals = 6,
            addressFormat = AddressFormat.BECH32,
            bech32Hrp = "sei", addressPrefix = "sei",
            explorerName = "Mintscan",
            explorerBase = "https://www.mintscan.io/sei",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/assets",
            isSwapSupported = false, isNftSupported = false, isUtxo = false,
            isStakeSupported = true, blockTimeMs = 400, rank = 30,
        ),
        Entry(
            upstreamName = "SeiEvm", family = UpstreamFamily.ETHEREUM,
            networkId = "1329", evmChainId = 1329, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Sei EVM", nativeSymbol = "SEI", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "Seiscan",
            explorerBase = "https://seiscan.io",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 400, rank = 30,
        ),
        Entry(
            upstreamName = "Manta", family = UpstreamFamily.ETHEREUM,
            networkId = "169", evmChainId = 169, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Manta ETH", nativeSymbol = "ETH", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "Pacific Explorer",
            explorerBase = "https://pacific-explorer.manta.network",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 10_000, rank = 30,
        ),
        Entry(
            upstreamName = "Blast", family = UpstreamFamily.ETHEREUM,
            networkId = "81457", evmChainId = 81457, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Blast ETH", nativeSymbol = "ETH", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "BlastScan",
            explorerBase = "https://blastscan.io",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, isDeprecated = true,
            blockTimeMs = 2_000, rank = 30,
        ),
        Entry(
            upstreamName = "Noble", family = UpstreamFamily.COSMOS,
            networkId = "noble-1", evmChainId = null, slip44 = 118,
            derivationPath = "m/44'/118'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Noble", nativeSymbol = "USDC", nativeDecimals = 6,
            addressFormat = AddressFormat.BECH32,
            bech32Hrp = "noble", addressPrefix = "noble",
            explorerName = "Mintscan",
            explorerBase = "https://www.mintscan.io/noble",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/assets",
            isSwapSupported = false, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 1_000, rank = 20,
        ),
        Entry(
            upstreamName = "ZkSync", family = UpstreamFamily.ETHEREUM,
            networkId = "324", evmChainId = 324, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "zkSync ETH", nativeSymbol = "ETH", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "zkSync Era Explorer",
            explorerBase = "https://explorer.zksync.io",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/address",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 5_000, rank = 30,
        ),
        Entry(
            upstreamName = "Linea", family = UpstreamFamily.ETHEREUM,
            networkId = "59144", evmChainId = 59144, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Linea ETH", nativeSymbol = "ETH", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "LineaScan",
            explorerBase = "https://lineascan.build",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 9_000, rank = 30,
        ),
        Entry(
            upstreamName = "Mantle", family = UpstreamFamily.ETHEREUM,
            networkId = "5000", evmChainId = 5000, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Mantle", nativeSymbol = "MNT", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "Mantle Explorer",
            explorerBase = "https://explorer.mantle.xyz",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 2_000, rank = 30,
        ),
        Entry(
            upstreamName = "Celo", family = UpstreamFamily.ETHEREUM,
            networkId = "42220", evmChainId = 42220, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Celo", nativeSymbol = "CELO", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "BlockScout",
            explorerBase = "https://celo.blockscout.com",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 1_000, rank = 30,
        ),
        Entry(
            upstreamName = "Near", family = UpstreamFamily.NEAR,
            networkId = "mainnet", evmChainId = null, slip44 = 397,
            derivationPath = "m/44'/397'/0'",
            derivationScheme = DerivationScheme.SLIP10,
            nativeName = "Near", nativeSymbol = "NEAR", nativeDecimals = 24,
            addressFormat = AddressFormat.NEAR_ACCOUNT,
            bech32Hrp = null, addressPrefix = null,
            explorerName = "NEAR Blocks",
            explorerBase = "https://nearblocks.io",
            explorerTxPath = "/txns", explorerAddressPath = "/address",
            explorerTokenPath = null,
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 600, rank = 30,
        ),
        Entry(
            upstreamName = "World", family = UpstreamFamily.ETHEREUM,
            networkId = "480", evmChainId = 480, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "World ETH", nativeSymbol = "ETH", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "WorldScan",
            explorerBase = "https://worldscan.org",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 2_000, rank = 30,
        ),
        Entry(
            upstreamName = "Stellar", family = UpstreamFamily.STELLAR,
            networkId = "Public Global Stellar Network ; September 2015",
            evmChainId = null, slip44 = 148,
            derivationPath = "m/44'/148'/0'",
            derivationScheme = DerivationScheme.SLIP10,
            nativeName = "Stellar", nativeSymbol = "XLM", nativeDecimals = 7,
            addressFormat = AddressFormat.STELLAR_STRKEY,
            bech32Hrp = null, addressPrefix = "G",
            explorerName = "StellarExpert",
            explorerBase = "https://stellar.expert/explorer/public",
            explorerTxPath = "/tx", explorerAddressPath = "/account",
            explorerTokenPath = "/asset",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 5_000, rank = 30,
        ),
        Entry(
            upstreamName = "Sonic", family = UpstreamFamily.ETHEREUM,
            networkId = "146", evmChainId = 146, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Sonic", nativeSymbol = "S", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "SonicScan",
            explorerBase = "https://sonicscan.org",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 1_500, rank = 30,
        ),
        Entry(
            upstreamName = "Algorand", family = UpstreamFamily.ALGORAND,
            networkId = "mainnet-v1.0", evmChainId = null, slip44 = 283,
            derivationPath = "m/44'/283'/0'/0'/0'",
            derivationScheme = DerivationScheme.SLIP10,
            nativeName = "Algorand", nativeSymbol = "ALGO", nativeDecimals = 6,
            addressFormat = AddressFormat.ALGORAND_BASE32,
            bech32Hrp = null, addressPrefix = null,
            explorerName = "Allo",
            explorerBase = "https://allo.info",
            explorerTxPath = "/tx", explorerAddressPath = "/account",
            explorerTokenPath = null,
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 2_800, rank = 30,
        ),
        Entry(
            upstreamName = "Polkadot", family = UpstreamFamily.POLKADOT,
            networkId = "Polkadot Asset Hub", evmChainId = null, slip44 = 354,
            derivationPath = "m/44'/354'/0'/0'/0'",
            derivationScheme = DerivationScheme.SLIP10,
            nativeName = "Polkadot", nativeSymbol = "DOT", nativeDecimals = 10,
            addressFormat = AddressFormat.SS58,
            bech32Hrp = null, addressPrefix = null,
            explorerName = "SubScan",
            explorerBase = "https://assethub-polkadot.subscan.io",
            explorerTxPath = "/extrinsic", explorerAddressPath = "/account",
            explorerTokenPath = null,
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 2_000, rank = 40,
        ),
        Entry(
            upstreamName = "Plasma", family = UpstreamFamily.ETHEREUM,
            networkId = "9745", evmChainId = 9745, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Plasma", nativeSymbol = "XPL", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "PlasmaScan",
            explorerBase = "https://plasmascan.to",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 1_000, rank = 30,
        ),
        Entry(
            upstreamName = "Cardano", family = UpstreamFamily.CARDANO,
            networkId = "764824073", evmChainId = null, slip44 = 1815,
            derivationPath = "m/1852'/1815'/0'/0/0",
            derivationScheme = DerivationScheme.CARDANO,
            nativeName = "Cardano", nativeSymbol = "ADA", nativeDecimals = 6,
            addressFormat = AddressFormat.CARDANO_BECH32,
            bech32Hrp = null, addressPrefix = "addr1",
            explorerName = "CardanoScan",
            explorerBase = "https://cardanoscan.io",
            explorerTxPath = "/transaction", explorerAddressPath = "/address",
            explorerTokenPath = null,
            isSwapSupported = true, isNftSupported = false, isUtxo = true,
            isStakeSupported = false, blockTimeMs = 20_000, rank = 30,
        ),
        Entry(
            upstreamName = "Abstract", family = UpstreamFamily.ETHEREUM,
            networkId = "2741", evmChainId = 2741, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Abstract", nativeSymbol = "ETH", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "Abscan",
            explorerBase = "https://abscan.org",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 1_000, rank = 35,
        ),
        Entry(
            upstreamName = "Berachain", family = UpstreamFamily.ETHEREUM,
            networkId = "80094", evmChainId = 80094, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Berachain", nativeSymbol = "BERA", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "Berascan",
            explorerBase = "https://berascan.com",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 2_000, rank = 35,
        ),
        Entry(
            upstreamName = "Ink", family = UpstreamFamily.ETHEREUM,
            networkId = "57073", evmChainId = 57073, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Ink ETH", nativeSymbol = "ETH", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "RouteScan",
            explorerBase = "https://57073.routescan.io",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 1_000, rank = 35,
        ),
        Entry(
            upstreamName = "Unichain", family = UpstreamFamily.ETHEREUM,
            networkId = "130", evmChainId = 130, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Unichain ETH", nativeSymbol = "ETH", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "Uniscan",
            explorerBase = "https://uniscan.xyz",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 1_000, rank = 35,
        ),
        Entry(
            upstreamName = "Hyperliquid", family = UpstreamFamily.ETHEREUM,
            networkId = "999", evmChainId = 999, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "HyperEVM", nativeSymbol = "HYPE", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "HyperEvmScan",
            explorerBase = "https://hyperevmscan.io",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 1_000, rank = 40,
        ),
        Entry(
            upstreamName = "HyperCore", family = UpstreamFamily.HYPER_CORE,
            networkId = "1337", evmChainId = null, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Hyperliquid", nativeSymbol = "HYPE", nativeDecimals = 8,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "Hyperliquid",
            explorerBase = "https://app.hyperliquid.xyz/explorer",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = true, blockTimeMs = 2_000, rank = 40,
        ),
        Entry(
            upstreamName = "Monad", family = UpstreamFamily.ETHEREUM,
            networkId = "143", evmChainId = 143, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Monad", nativeSymbol = "MON", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "Monadscan",
            explorerBase = "https://monadscan.com",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = true, blockTimeMs = 300, rank = 40,
        ),
        Entry(
            upstreamName = "XLayer", family = UpstreamFamily.ETHEREUM,
            networkId = "196", evmChainId = 196, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "X Layer", nativeSymbol = "OKB", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "OKX Explorer",
            explorerBase = "https://www.okx.com/web3/explorer/xlayer",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 1_000, rank = 30,
        ),
        Entry(
            upstreamName = "Robinhood", family = UpstreamFamily.ETHEREUM,
            networkId = "4663", evmChainId = 4663, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Robinhood ETH", nativeSymbol = "ETH", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "RobinScan",
            explorerBase = "https://robin.etherscan.io",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 100, rank = 30,
        ),
        Entry(
            upstreamName = "Stable", family = UpstreamFamily.ETHEREUM,
            networkId = "988", evmChainId = 988, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Stable", nativeSymbol = "USDT0", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "Stablescan",
            explorerBase = "https://stablescan.xyz",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 700, rank = 30,
        ),
        Entry(
            upstreamName = "Tempo", family = UpstreamFamily.ETHEREUM,
            networkId = "4217", evmChainId = 4217, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Tempo", nativeSymbol = "USD", nativeDecimals = 6,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "TempoExplorer",
            explorerBase = "https://explore.tempo.xyz",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = false, isUtxo = false,
            isStakeSupported = false, hasNativeAsset = false,
            blockTimeMs = 500, rank = -1,
        ),
        Entry(
            upstreamName = "Arc", family = UpstreamFamily.ETHEREUM,
            networkId = "5042", evmChainId = 5042, slip44 = 60,
            derivationPath = "m/44'/60'/0'/0/0",
            derivationScheme = DerivationScheme.BIP44,
            nativeName = "Arc", nativeSymbol = "USDC", nativeDecimals = 18,
            addressFormat = AddressFormat.EVM_HEX,
            bech32Hrp = null, addressPrefix = "0x",
            explorerName = "Arc Explorer",
            explorerBase = "https://explorer.arc.io",
            explorerTxPath = "/tx", explorerAddressPath = "/address",
            explorerTokenPath = "/token",
            isSwapSupported = true, isNftSupported = true, isUtxo = false,
            isStakeSupported = false, blockTimeMs = 500, rank = 30,
        ),
    )

    /** The EVM entry for [chainId], or null (non-EVM /
     *  unknown ids are not a crash — AUD-043). */
    fun byEvmChainId(chainId: Long): Entry? =
        ALL.firstOrNull { it.evmChainId == chainId }

    /** The entry for Upstream's Chain variant name, or null. */
    fun byUpstreamName(name: String): Entry? =
        ALL.firstOrNull { it.upstreamName == name }
}
