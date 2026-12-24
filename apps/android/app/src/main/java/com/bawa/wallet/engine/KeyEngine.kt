package com.bawa.wallet.engine

import wallet.core.jni.AnyAddress
import wallet.core.jni.CoinType
import wallet.core.jni.HDVersion
import wallet.core.jni.HDWallet
import wallet.core.jni.Mnemonic
import wallet.core.jni.PrivateKey
import wallet.core.jni.Purpose

/**
 * Key engine over Trust Wallet Core (the same C++ core the differential test
 * verified against bip-utils and ethers.js — see branches/B03-engine.md).
 *
 * The seed material is never kept in a field: callers pass it in from the
 * unlocked Vault for the duration of one operation, and the HDWallet handle
 * is scoped to that call. The EVM path is fixed BIP44 m/44'/60'/0'/0/i.
 * BUGFIX B2 (CORE-025/103): the BIP39 passphrase (the "extra word") rides
 * inside [SeedMaterial] — withWallet is the one choke point every
 * derivation in the app passes through, so no chain can silently derive
 * the no-passphrase wallet.
 */
object KeyEngine {
    /**
     * AUD-040: the native library failed to load. Entry points
     * throw this typed failure up front instead of letting a
     * bare UnsatisfiedLinkError surface from whichever JNI
     * call happened to come first.
     */
    class KeyEngineUnavailable(message: String, cause: Throwable?) :
        IllegalStateException(message, cause)

    private var loadFailure: Throwable? = null
    private var libraryLoaded = false

    init {
        // The WalletCore AAR does not auto-load its native library; every
        // JNI call fails with UnsatisfiedLinkError until this runs. Found
        // by the B11 on-device instrumented test (JVM tests never touch
        // the native binding). Name matches bawa's loader and the AAR's
        // bundled libTrustWalletCore.so.
        runCatching { System.loadLibrary("TrustWalletCore") }
            .onSuccess { libraryLoaded = true }
            .onFailure { loadFailure = it }
    }

    private fun requireLoaded() {
        if (!libraryLoaded) {
            throw KeyEngineUnavailable(
                "The wallet's key library failed to load on this device, so keys cannot be used.",
                loadFailure,
            )
        }
    }

    const val EVM_PATH_PREFIX = "m/44'/60'/0'/0"

    fun isValidMnemonic(mnemonic: String): Boolean {
        requireLoaded()
        return Mnemonic.isValid(mnemonic)
    }

    /** Creates a new mnemonic. [strength] 256 = 24 words (default), 128 = 12. */
    fun createMnemonic(strength: Int = 256): String {
        requireLoaded()
        require(strength == 128 || strength == 256) { "strength must be 128 (12 words) or 256 (24 words)" }
        return HDWallet(strength, "").mnemonic()
    }

    fun evmAddress(mnemonic: SeedMaterial, index: Int): String = withWallet(mnemonic) { wallet ->
        addressAt(wallet, index)
    }

    /**
     * RECHECK F3 (CORE-032): the BIP-44 path for a receive/change
     * branch + index under this wallet's account level
     * (m/44'/60'/0'). Branch 0 is the external (receive) chain —
     * the branch every account address lives on; branch 1 is the
     * internal (change) chain. Pure, so the path itself is
     * JVM-pinned.
     */
    fun evmPath(branch: Int, index: Int): String {
        require(branch == 0 || branch == 1) { "branch must be 0 (receive) or 1 (change)" }
        require(index >= 0) { "index out of range" }
        return "m/44'/60'/0'/$branch/$index"
    }

    /** The EVM address at [branch]/[index] (CORE-032 receive index selection). */
    fun evmAddressAt(mnemonic: SeedMaterial, branch: Int, index: Int): String =
        withWallet(mnemonic) { wallet ->
            val key = wallet.getKey(CoinType.ETHEREUM, evmPath(branch, index))
            AnyAddress(key.getPublicKeySecp256k1(false), CoinType.ETHEREUM).description()
        }

    fun evmAddresses(mnemonic: SeedMaterial, count: Int, startIndex: Int = 0): List<String> =
        withWallet(mnemonic) { wallet -> (startIndex until startIndex + count).map { addressAt(wallet, it) } }

    /** Account-level extended public key (m/44'/60'/0') for watch-only export. */
    fun evmAccountXpub(mnemonic: SeedMaterial): String = withWallet(mnemonic) { wallet ->
        wallet.getExtendedPublicKey(Purpose.BIP44, CoinType.ETHEREUM, HDVersion.XPUB)
    }

    /** Signs a 32-byte hash with the key at [index]; returns the 65-byte RSV signature. */
    fun signHash(mnemonic: SeedMaterial, index: Int, hash: ByteArray): ByteArray {
        require(hash.size == 32) { "hash must be 32 bytes" }
        return withWallet(mnemonic) { wallet ->
            keyAt(wallet, index).sign(hash, CoinType.ETHEREUM.curve())
        }
    }

    // ---------- Bitcoin / Solana (B24) ----------

    /**
     * BIP-84 native-segwit address (m/84'/0'/0'/0/index), encoded
     * locally from the key's HASH160 — WalletCore's AnyAddress
     * constructor aborts for Bitcoin public keys (see Bech32.kt).
     * The instrumented B24 test cross-checks index 0 against
     * WalletCore's own getAddressForCoin(BITCOIN).
     */
    fun btcAddress(mnemonic: SeedMaterial, index: Int): String =
        Bech32.encodeSegwit("bc", btcHash160(mnemonic, index))

    /** WalletCore's own default Bitcoin address (BIP-84 account 0) — cross-check anchor. */
    fun btcAddressWalletCoreDefault(mnemonic: SeedMaterial): String = withWallet(mnemonic) { wallet ->
        wallet.getAddressForCoin(CoinType.BITCOIN)
    }

    /** HASH160 (RIPEMD160 of SHA256) of the compressed BIP-84 public key. */
    fun btcHash160(mnemonic: SeedMaterial, index: Int): ByteArray =
        hash160OfUncompressed(btcPublicKeyBytes(mnemonic, index))

    /** HASH160 of the compressed form of a 65-byte uncompressed secp256k1 key. */
    fun hash160OfUncompressed(uncompressed: ByteArray): ByteArray {
        require(uncompressed.size == 65 && uncompressed[0] == 4.toByte()) {
            "expected a 65-byte uncompressed public key"
        }
        val compressed = ByteArray(33)
        compressed[0] = (2 + (uncompressed[64].toInt() and 1)).toByte()
        System.arraycopy(uncompressed, 1, compressed, 1, 32)
        val sha = org.bouncycastle.crypto.digests.SHA256Digest().let { d ->
            d.update(compressed, 0, compressed.size)
            ByteArray(d.digestSize).also { d.doFinal(it, 0) }
        }
        return org.bouncycastle.crypto.digests.RIPEMD160Digest().let { d ->
            d.update(sha, 0, sha.size)
            ByteArray(d.digestSize).also { d.doFinal(it, 0) }
        }
    }

    /** The BTC public key (uncompressed-point form from WalletCore) at the BIP-84 path. */
    fun btcPublicKeyBytes(mnemonic: SeedMaterial, index: Int): ByteArray =
        utxoPublicKeyBytes(mnemonic, index, CoinType.BITCOIN, "m/84'/0'/0'/0")

    // ---------- R7 UTXO chains (UPSTREAM-DATA Batch 3) ----------

    /**
     * The HASH160 of the compressed public key at a UTXO
     * chain's path — the single hash every R7 address format
     * encodes (bech32 for LTC, CashAddr for BCH, Base58Check
     * for DOGE/DASH/ZEC). The compression is the same step
     * [hash160OfUncompressed] performs for BTC; this is its
     * compressed-input form, so the two never drift.
     */
    fun utxoHash160(mnemonic: SeedMaterial, index: Int, coin: CoinType, pathPrefix: String): ByteArray {
        val compressed = withWallet(mnemonic) { wallet ->
            wallet.getKey(coin, "$pathPrefix/$index")
                .getPublicKeySecp256k1(true).data()
        }
        require(compressed.size == 33) { "expected a 33-byte compressed public key" }
        val sha = org.bouncycastle.crypto.digests.SHA256Digest().let { d ->
            d.update(compressed, 0, compressed.size)
            ByteArray(d.digestSize).also { d.doFinal(it, 0) }
        }
        return org.bouncycastle.crypto.digests.RIPEMD160Digest().let { d ->
            d.update(sha, 0, sha.size)
            ByteArray(d.digestSize).also { d.doFinal(it, 0) }
        }
    }

    /** A UTXO chain's private key at [pathPrefix]/[index]. Caller MUST wipe after use. */
    fun utxoPrivateKeyBytes(
        mnemonic: SeedMaterial,
        index: Int,
        coin: CoinType,
        pathPrefix: String,
    ): ByteArray = withWallet(mnemonic) { wallet ->
        wallet.getKey(coin, "$pathPrefix/$index").data()
    }

    /** A UTXO chain's public key (uncompressed-point form) at [pathPrefix]/[index]. */
    fun utxoPublicKeyBytes(
        mnemonic: SeedMaterial,
        index: Int,
        coin: CoinType,
        pathPrefix: String,
    ): ByteArray = withWallet(mnemonic) { wallet ->
        wallet.getKey(coin, "$pathPrefix/$index")
            .getPublicKeySecp256k1(false).data()
    }

    /** Litecoin native-segwit address (BIP-84 m/84'/2'/0'/0/index), hrp "ltc". */
    fun ltcAddress(mnemonic: SeedMaterial, index: Int): String =
        Bech32.encodeSegwit("ltc", utxoHash160(mnemonic, index, CoinType.LITECOIN, "m/84'/2'/0'/0"))

    /** WalletCore's own default Litecoin address — cross-check anchor (B24 pattern). */
    fun ltcAddressWalletCoreDefault(mnemonic: SeedMaterial): String = withWallet(mnemonic) { wallet ->
        wallet.getAddressForCoin(CoinType.LITECOIN)
    }

    /** Bitcoin Cash CashAddr address (BIP-44 m/44'/145'/0'/0/index). */
    fun bchAddress(mnemonic: SeedMaterial, index: Int): String =
        com.bawa.wallet.nonevm.CashAddr.encodeP2PKH(
            utxoHash160(mnemonic, index, CoinType.BITCOINCASH, "m/44'/145'/0'/0"),
        )

    /** WalletCore's own default Bitcoin Cash address — cross-check anchor. */
    fun bchAddressWalletCoreDefault(mnemonic: SeedMaterial): String = withWallet(mnemonic) { wallet ->
        wallet.getAddressForCoin(CoinType.BITCOINCASH)
    }

    /** Dogecoin P2PKH address (BIP-44 m/44'/3'/0'/0/index), version 0x1E. */
    fun dogeAddress(mnemonic: SeedMaterial, index: Int): String =
        com.bawa.wallet.nonevm.Base58Check.encode(
            byteArrayOf(0x1e),
            utxoHash160(mnemonic, index, CoinType.DOGECOIN, "m/44'/3'/0'/0"),
        )

    /** WalletCore's own default Dogecoin address — cross-check anchor. */
    fun dogeAddressWalletCoreDefault(mnemonic: SeedMaterial): String = withWallet(mnemonic) { wallet ->
        wallet.getAddressForCoin(CoinType.DOGECOIN)
    }

    /** Dash P2PKH address (BIP-44 m/44'/5'/0'/0/index), version 0x4C. */
    fun dashAddress(mnemonic: SeedMaterial, index: Int): String =
        com.bawa.wallet.nonevm.Base58Check.encode(
            byteArrayOf(0x4c),
            utxoHash160(mnemonic, index, CoinType.DASH, "m/44'/5'/0'/0"),
        )

    /** WalletCore's own default Dash address — cross-check anchor. */
    fun dashAddressWalletCoreDefault(mnemonic: SeedMaterial): String = withWallet(mnemonic) { wallet ->
        wallet.getAddressForCoin(CoinType.DASH)
    }

    /** Zcash transparent P2PKH address (BIP-44 m/44'/133'/0'/0/index), version 0x1CB8. */
    fun zecAddress(mnemonic: SeedMaterial, index: Int): String =
        com.bawa.wallet.nonevm.Base58Check.encode(
            byteArrayOf(0x1c, 0xb8.toByte()),
            utxoHash160(mnemonic, index, CoinType.ZCASH, "m/44'/133'/0'/0"),
        )

    /** WalletCore's own default Zcash address — cross-check anchor. */
    fun zecAddressWalletCoreDefault(mnemonic: SeedMaterial): String = withWallet(mnemonic) { wallet ->
        wallet.getAddressForCoin(CoinType.ZCASH)
    }

    // ---------- Cosmos family (R1, UPSTREAM-DATA Batch 4a) ----------

    /**
     * Keccak-256 (the ORIGINAL Keccak padding, not SHA3 —
     * BouncyCastle's KeccakDigest, as Ethereum uses it).
     * Pinned by the known vectors in the JVM test
     * (keccak256("") and keccak256("abc")).
     */
    fun keccak256(data: ByteArray): ByteArray {
        val digest = org.bouncycastle.crypto.digests.KeccakDigest(256)
        digest.update(data, 0, data.size)
        return ByteArray(digest.digestSize).also { digest.doFinal(it, 0) }
    }

    /**
     * The bech32 address for a Cosmos-family chain from the
     * compressed public key's HASH160 (the standard
     * Cosmos-SDK scheme): [hrp] + HASH160. Used for every
     * R1 chain EXCEPT Injective (ethsecp256k1 — see
     * [injectiveAddress]).
     */
    private fun cosmosBech32Address(
        mnemonic: SeedMaterial,
        index: Int,
        coin: CoinType,
        pathPrefix: String,
        hrp: String,
    ): String = com.bawa.wallet.nonevm.CosmosAddress.encode(
        hrp,
        utxoHash160(mnemonic, index, coin, pathPrefix),
    )

    /** Cosmos Hub address (m/44'/118'/0'/0/index), hrp "cosmos". */
    fun cosmosAddress(mnemonic: SeedMaterial, index: Int): String =
        cosmosBech32Address(mnemonic, index, CoinType.COSMOS, "m/44'/118'/0'/0", "cosmos")

    /** WalletCore's own default Cosmos Hub address — cross-check anchor. */
    fun cosmosAddressWalletCoreDefault(mnemonic: SeedMaterial): String = withWallet(mnemonic) { wallet ->
        wallet.getAddressForCoin(CoinType.COSMOS)
    }

    /** Osmosis address (m/44'/118'/0'/0/index), hrp "osmo". */
    fun osmosisAddress(mnemonic: SeedMaterial, index: Int): String =
        cosmosBech32Address(mnemonic, index, CoinType.OSMOSIS, "m/44'/118'/0'/0", "osmo")

    /** WalletCore's own default Osmosis address — cross-check anchor. */
    fun osmosisAddressWalletCoreDefault(mnemonic: SeedMaterial): String = withWallet(mnemonic) { wallet ->
        wallet.getAddressForCoin(CoinType.OSMOSIS)
    }

    /**
     * Celestia address (m/44'/118'/0'/0/index), hrp
     * "celestia". No CELESTIA coin type exists in this
     * WalletCore build, so the key derives through the
     * path-sibling COSMOS (same path) and is bech32-encoded
     * under "celestia" (see CosmosChains) — the anchor for
     * the instrumented test is the COSMOS default converted
     * by CosmosAddress.convert.
     */
    fun celestiaAddress(mnemonic: SeedMaterial, index: Int): String =
        cosmosBech32Address(mnemonic, index, CoinType.COSMOS, "m/44'/118'/0'/0", "celestia")

    /**
     * Injective address (m/44'/60'/0'/0/index), hrp "inj".
     * Injective is an ethsecp256k1 chain: the address is the
     * Ethereum address — the last 20 bytes of keccak256 of
     * the UNCOMPRESSED public key (without its 0x04 prefix)
     * — bech32-encoded under "inj". The on-device test
     * arbitrates this against WalletCore's own
     * NATIVEINJECTIVE default.
     */
    fun injectiveAddress(mnemonic: SeedMaterial, index: Int): String {
        val uncompressed = utxoPublicKeyBytes(mnemonic, index, CoinType.NATIVEINJECTIVE, "m/44'/60'/0'/0")
        require(uncompressed.size == 65 && uncompressed[0] == 4.toByte()) {
            "expected a 65-byte uncompressed public key"
        }
        val eth20 = keccak256(uncompressed.copyOfRange(1, 65)).copyOfRange(12, 32)
        return com.bawa.wallet.nonevm.CosmosAddress.encode("inj", eth20)
    }

    /** WalletCore's own default Injective address — the arbiter for the keccak scheme. */
    fun injectiveAddressWalletCoreDefault(mnemonic: SeedMaterial): String = withWallet(mnemonic) { wallet ->
        wallet.getAddressForCoin(CoinType.NATIVEINJECTIVE)
    }

    /** Cosmos-Sei address (m/44'/118'/0'/0/index), hrp "sei" — NOT the EVM chain 1329. */
    fun seiCosmosAddress(mnemonic: SeedMaterial, index: Int): String =
        cosmosBech32Address(mnemonic, index, CoinType.SEI, "m/44'/118'/0'/0", "sei")

    /** WalletCore's own default Cosmos-Sei address — cross-check anchor. */
    fun seiCosmosAddressWalletCoreDefault(mnemonic: SeedMaterial): String = withWallet(mnemonic) { wallet ->
        wallet.getAddressForCoin(CoinType.SEI)
    }

    /** THORChain address (m/44'/931'/0'/0/index), hrp "thor". */
    fun thorchainAddress(mnemonic: SeedMaterial, index: Int): String =
        cosmosBech32Address(mnemonic, index, CoinType.THORCHAIN, "m/44'/931'/0'/0", "thor")

    /** WalletCore's own default THORChain address — cross-check anchor. */
    fun thorchainAddressWalletCoreDefault(mnemonic: SeedMaterial): String = withWallet(mnemonic) { wallet ->
        wallet.getAddressForCoin(CoinType.THORCHAIN)
    }

    /**
     * Mayachain address (m/44'/931'/0'/0/index), hrp "maya".
     * No MAYACHAIN coin type exists in this WalletCore
     * build, so the key derives through the path-sibling
     * THORCHAIN (same path) and is bech32-encoded under
     * "maya" — the anchor for the instrumented test is the
     * THORCHAIN default converted by CosmosAddress.convert.
     */
    fun mayachainAddress(mnemonic: SeedMaterial, index: Int): String =
        cosmosBech32Address(mnemonic, index, CoinType.THORCHAIN, "m/44'/931'/0'/0", "maya")

    /** Noble address (m/44'/118'/0'/0/index), hrp "noble". */
    fun nobleAddress(mnemonic: SeedMaterial, index: Int): String =
        cosmosBech32Address(mnemonic, index, CoinType.NOBLE, "m/44'/118'/0'/0", "noble")

    /** WalletCore's own default Noble address — cross-check anchor. */
    fun nobleAddressWalletCoreDefault(mnemonic: SeedMaterial): String = withWallet(mnemonic) { wallet ->
        wallet.getAddressForCoin(CoinType.NOBLE)
    }

    /** The R1 Cosmos address for [kind] ("ATOM", "OSMO", "TIA", "INJ", "SEI", "RUNE", "CACAO", "NOBLE"). */
    fun cosmosAddressForKind(mnemonic: SeedMaterial, index: Int, kind: String): String = when (kind) {
        "ATOM" -> cosmosAddress(mnemonic, index)
        "OSMO" -> osmosisAddress(mnemonic, index)
        "TIA" -> celestiaAddress(mnemonic, index)
        "INJ" -> injectiveAddress(mnemonic, index)
        "SEI" -> seiCosmosAddress(mnemonic, index)
        "RUNE" -> thorchainAddress(mnemonic, index)
        "CACAO" -> mayachainAddress(mnemonic, index)
        "NOBLE" -> nobleAddress(mnemonic, index)
        else -> throw IllegalArgumentException("not an R1 Cosmos kind: $kind")
    }

    // ---------- TON (R2) + Tron (R3, UPSTREAM-DATA Batch 4b) ----------

    /**
     * TON's derivation path for account [index]: the T1
     * form is m/44'/607'/0' (account 0); further accounts
     * move the BIP-44 account axis (m/44'/607'/N'). The
     * path is hardened-only — ed25519 (SLIP-10) has no
     * non-hardened derivation.
     */
    fun tonPathForIndex(index: Int): String = "m/44'/607'/$index'"

    /** The TON ed25519 public key (32 bytes) at the account path. */
    fun tonPublicKeyBytes(mnemonic: SeedMaterial, index: Int): ByteArray = withWallet(mnemonic) { wallet ->
        wallet.getKey(CoinType.TON, tonPathForIndex(index))
            .getPublicKeyEd25519().data()
    }

    /** The TON private key (32-byte ed25519 seed). Caller MUST wipe after use. */
    fun tonPrivateKeyBytes(mnemonic: SeedMaterial, index: Int): ByteArray = withWallet(mnemonic) { wallet ->
        wallet.getKey(CoinType.TON, tonPathForIndex(index)).data()
    }

    /**
     * TON address (UQ… non-bounceable user-friendly form)
     * for account [index]: the V4R2 state-init hash of the
     * ed25519 public key, encoded by TonAddress. The
     * instrumented test arbitrates this against the
     * independent Python vector and WalletCore's own
     * default (which must be the same V4R2 address).
     */
    fun tonAddress(mnemonic: SeedMaterial, index: Int): String =
        com.bawa.wallet.nonevm.TonAddress.encode(tonPublicKeyBytes(mnemonic, index))

    /** WalletCore's own default TON address — cross-check anchor. */
    fun tonAddressWalletCoreDefault(mnemonic: SeedMaterial): String = withWallet(mnemonic) { wallet ->
        wallet.getAddressForCoin(CoinType.TON)
    }

    /**
     * Tron address (T… Base58Check) for account [index]:
     * the Ethereum address of the m/44'/195'/0'/0 key —
     * the last 20 bytes of keccak256 of the uncompressed
     * public key — with the 0x41 version byte. The same key
     * as the EVM test account 0xF278…1cdb, as the shared key
     * requires.
     */
    fun tronAddress(mnemonic: SeedMaterial, index: Int): String {
        val uncompressed = utxoPublicKeyBytes(mnemonic, index, CoinType.TRON, "m/44'/195'/0'/0")
        require(uncompressed.size == 65 && uncompressed[0] == 4.toByte()) {
            "expected a 65-byte uncompressed public key"
        }
        val eth20 = keccak256(uncompressed.copyOfRange(1, 65)).copyOfRange(12, 32)
        return com.bawa.wallet.nonevm.TronAddress.encode(eth20)
    }

    /** WalletCore's own default Tron address — cross-check anchor. */
    fun tronAddressWalletCoreDefault(mnemonic: SeedMaterial): String = withWallet(mnemonic) { wallet ->
        wallet.getAddressForCoin(CoinType.TRON)
    }

    /** The TON / Tron address for [kind] ("TON" or "TRX"). */
    fun tonTronAddressForKind(mnemonic: SeedMaterial, index: Int, kind: String): String = when (kind) {
        "TON" -> tonAddress(mnemonic, index)
        "TRX" -> tronAddress(mnemonic, index)
        else -> throw IllegalArgumentException("not an R2/R3 kind: $kind")
    }

    // ---------- Sui (R4) + Aptos (R5, UPSTREAM-DATA Batch 4c) ----------

    /**
     * Sui's derivation path for account [index]: the T1
     * form is m/44'/784'/0'/0'/0' (account 0); further
     * accounts move the BIP-44 account axis
     * (m/44'/784'/N'/0'/0'), the T1 pathForAccount rule.
     * The path is hardened-only — ed25519 (SLIP-10) has no
     * non-hardened derivation.
     */
    fun suiPathForIndex(index: Int): String = "m/44'/784'/$index'/0'/0'"

    /** The Sui ed25519 public key (32 bytes) at the account path. */
    fun suiPublicKeyBytes(mnemonic: SeedMaterial, index: Int): ByteArray = withWallet(mnemonic) { wallet ->
        wallet.getKey(CoinType.SUI, suiPathForIndex(index))
            .getPublicKeyEd25519().data()
    }

    /** The Sui private key (32-byte ed25519 seed). Caller MUST wipe after use. */
    fun suiPrivateKeyBytes(mnemonic: SeedMaterial, index: Int): ByteArray = withWallet(mnemonic) { wallet ->
        wallet.getKey(CoinType.SUI, suiPathForIndex(index)).data()
    }

    /**
     * Sui address ("0x" + 64 hex) for account [index]:
     * Blake2b-256 of (0x00 || ed25519 public key). The
     * instrumented test arbitrates this against the
     * independent Python vector and WalletCore's own
     * default (which must be the same address).
     */
    fun suiAddress(mnemonic: SeedMaterial, index: Int): String =
        com.bawa.wallet.nonevm.SuiAddress.encode(suiPublicKeyBytes(mnemonic, index))

    /** WalletCore's own default Sui address — cross-check anchor. */
    fun suiAddressWalletCoreDefault(mnemonic: SeedMaterial): String = withWallet(mnemonic) { wallet ->
        wallet.getAddressForCoin(CoinType.SUI)
    }

    /**
     * Aptos's derivation path for account [index]: the T1
     * form is m/44'/637'/0'/0'/0' (account 0); further
     * accounts move the BIP-44 account axis
     * (m/44'/637'/N'/0'/0'), the T1 pathForAccount rule.
     * Hardened-only, as for Sui.
     */
    fun aptosPathForIndex(index: Int): String = "m/44'/637'/$index'/0'/0'"

    /** The Aptos ed25519 public key (32 bytes) at the account path. */
    fun aptosPublicKeyBytes(mnemonic: SeedMaterial, index: Int): ByteArray = withWallet(mnemonic) { wallet ->
        wallet.getKey(CoinType.APTOS, aptosPathForIndex(index))
            .getPublicKeyEd25519().data()
    }

    /** The Aptos private key (32-byte ed25519 seed). Caller MUST wipe after use. */
    fun aptosPrivateKeyBytes(mnemonic: SeedMaterial, index: Int): ByteArray = withWallet(mnemonic) { wallet ->
        wallet.getKey(CoinType.APTOS, aptosPathForIndex(index)).data()
    }

    /**
     * Aptos address ("0x" + 64 hex) for account [index]:
     * SHA3-256 of (ed25519 public key || 0x00 scheme byte)
     * — the authentication-key form. The instrumented
     * test arbitrates this against the independent Python
     * vector and WalletCore's own default — and the
     * fullnode reports the same value as the test
     * account's authentication key.
     */
    fun aptosAddress(mnemonic: SeedMaterial, index: Int): String =
        com.bawa.wallet.nonevm.AptosAddress.encode(aptosPublicKeyBytes(mnemonic, index))

    /** WalletCore's own default Aptos address — cross-check anchor. */
    fun aptosAddressWalletCoreDefault(mnemonic: SeedMaterial): String = withWallet(mnemonic) { wallet ->
        wallet.getAddressForCoin(CoinType.APTOS)
    }

    /** The Sui / Aptos address for [kind] ("SUI" or "APT"). */
    fun suiAptosAddressForKind(mnemonic: SeedMaterial, index: Int, kind: String): String = when (kind) {
        "SUI" -> suiAddress(mnemonic, index)
        "APT" -> aptosAddress(mnemonic, index)
        else -> throw IllegalArgumentException("not an R4/R5 kind: $kind")
    }

    // ---- R6 (UPSTREAM-DATA Batch 4d): XRP, NEAR, XLM, ALGO, DOT, ADA ----

    /**
     * XRP derivation path for account [index]: the T1 form
     * is m/44'/144'/0'/0/0 (account 0); further accounts
     * move the BIP-44 address axis (m/44'/144'/0'/0/N),
     * the T1 pathForAccount rule. secp256k1, BIP-44.
     */
    fun xrpPathForIndex(index: Int): String = "m/44'/144'/0'/0/$index"

    /** The XRP HASH160 (of the compressed secp256k1 key) at the account path. */
    fun xrpHash160(mnemonic: SeedMaterial, index: Int): ByteArray =
        utxoHash160(mnemonic, index, CoinType.XRP, "m/44'/144'/0'/0")

    /** The XRP private key (32-byte secp256k1 seed). Caller MUST wipe after use. */
    fun xrpPrivateKeyBytes(mnemonic: SeedMaterial, index: Int): ByteArray =
        utxoPrivateKeyBytes(mnemonic, index, CoinType.XRP, "m/44'/144'/0'/0")

    /** The XRP compressed secp256k1 public key (33 bytes) at the account path. */
    fun xrpPublicKeyBytes(mnemonic: SeedMaterial, index: Int): ByteArray = withWallet(mnemonic) { wallet ->
        wallet.getKey(CoinType.XRP, xrpPathForIndex(index))
            .getPublicKeySecp256k1(true).data()
    }

    /**
     * XRP address ("r…") for account [index]: the Ripple-
     * alphabet base58check of the HASH160. The instrumented
     * test arbitrates this against the independent Python
     * vector and WalletCore's own default.
     */
    fun xrpAddress(mnemonic: SeedMaterial, index: Int): String =
        com.bawa.wallet.nonevm.XrpAddress.encode(xrpHash160(mnemonic, index))

    /** WalletCore's own default XRP address — cross-check anchor. */
    fun xrpAddressWalletCoreDefault(mnemonic: SeedMaterial): String = withWallet(mnemonic) { wallet ->
        wallet.getAddressForCoin(CoinType.XRP)
    }

    /**
     * NEAR derivation path for account [index]: the T1 form
     * is m/44'/397'/0' (account 0); further accounts move
     * the account axis (m/44'/397'/N'), the T1
     * pathForAccount rule. ed25519, SLIP-10, hardened-only.
     */
    fun nearPathForIndex(index: Int): String = "m/44'/397'/$index'"

    /** The NEAR ed25519 public key (32 bytes) at the account path. */
    fun nearPublicKeyBytes(mnemonic: SeedMaterial, index: Int): ByteArray = withWallet(mnemonic) { wallet ->
        wallet.getKey(CoinType.NEAR, nearPathForIndex(index))
            .getPublicKeyEd25519().data()
    }

    /** The NEAR private key (32-byte ed25519 seed). Caller MUST wipe after use. */
    fun nearPrivateKeyBytes(mnemonic: SeedMaterial, index: Int): ByteArray = withWallet(mnemonic) { wallet ->
        wallet.getKey(CoinType.NEAR, nearPathForIndex(index)).data()
    }

    /**
     * NEAR address for account [index]: the implicit account
     * — 64 lowercase hex of the ed25519 public key. The
     * instrumented test arbitrates this against the
     * independent Python vector and WalletCore's own default.
     */
    fun nearAddress(mnemonic: SeedMaterial, index: Int): String =
        com.bawa.wallet.nonevm.NearAddress.encode(nearPublicKeyBytes(mnemonic, index))

    /** WalletCore's own default NEAR address — cross-check anchor. */
    fun nearAddressWalletCoreDefault(mnemonic: SeedMaterial): String = withWallet(mnemonic) { wallet ->
        wallet.getAddressForCoin(CoinType.NEAR)
    }

    /**
     * Stellar derivation path for account [index]: the T1
     * form is m/44'/148'/0' (account 0); further accounts
     * move the account axis (m/44'/148'/N'), the T1
     * pathForAccount rule. ed25519, SLIP-10, hardened-only.
     */
    fun xlmPathForIndex(index: Int): String = "m/44'/148'/$index'"

    /** The Stellar ed25519 public key (32 bytes) at the account path. */
    fun xlmPublicKeyBytes(mnemonic: SeedMaterial, index: Int): ByteArray = withWallet(mnemonic) { wallet ->
        wallet.getKey(CoinType.STELLAR, xlmPathForIndex(index))
            .getPublicKeyEd25519().data()
    }

    /** The Stellar private key (32-byte ed25519 seed). Caller MUST wipe after use. */
    fun xlmPrivateKeyBytes(mnemonic: SeedMaterial, index: Int): ByteArray = withWallet(mnemonic) { wallet ->
        wallet.getKey(CoinType.STELLAR, xlmPathForIndex(index)).data()
    }

    /**
     * Stellar address ("G…") for account [index]: the
     * StrKey encoding of the ed25519 public key. The
     * instrumented test arbitrates this against the
     * independent Python vector and WalletCore's own default.
     */
    fun xlmAddress(mnemonic: SeedMaterial, index: Int): String =
        com.bawa.wallet.nonevm.StellarAddress.encode(xlmPublicKeyBytes(mnemonic, index))

    /** WalletCore's own default Stellar address — cross-check anchor. */
    fun xlmAddressWalletCoreDefault(mnemonic: SeedMaterial): String = withWallet(mnemonic) { wallet ->
        wallet.getAddressForCoin(CoinType.STELLAR)
    }

    /**
     * Algorand derivation path for account [index]: the T1
     * form is m/44'/283'/0'/0'/0' (account 0); further
     * accounts move the account axis (m/44'/283'/N'/0'/0'),
     * the T1 pathForAccount rule. ed25519, SLIP-10,
     * hardened-only.
     */
    fun algoPathForIndex(index: Int): String = "m/44'/283'/$index'/0'/0'"

    /** The Algorand ed25519 public key (32 bytes) at the account path. */
    fun algoPublicKeyBytes(mnemonic: SeedMaterial, index: Int): ByteArray = withWallet(mnemonic) { wallet ->
        wallet.getKey(CoinType.ALGORAND, algoPathForIndex(index))
            .getPublicKeyEd25519().data()
    }

    /** The Algorand private key (32-byte ed25519 seed). Caller MUST wipe after use. */
    fun algoPrivateKeyBytes(mnemonic: SeedMaterial, index: Int): ByteArray = withWallet(mnemonic) { wallet ->
        wallet.getKey(CoinType.ALGORAND, algoPathForIndex(index)).data()
    }

    /**
     * Algorand address for account [index]: the base32
     * encoding of the ed25519 public key with its
     * SHA-512/256 checksum. The instrumented test
     * arbitrates this against the independent Python
     * vector and WalletCore's own default.
     */
    fun algoAddress(mnemonic: SeedMaterial, index: Int): String =
        com.bawa.wallet.nonevm.AlgorandAddress.encode(algoPublicKeyBytes(mnemonic, index))

    /** WalletCore's own default Algorand address — cross-check anchor. */
    fun algoAddressWalletCoreDefault(mnemonic: SeedMaterial): String = withWallet(mnemonic) { wallet ->
        wallet.getAddressForCoin(CoinType.ALGORAND)
    }

    /**
     * Polkadot derivation path for account [index]: the T1
     * form is m/44'/354'/0'/0'/0' (account 0); further
     * accounts move the account axis (m/44'/354'/N'/0'/0'),
     * the T1 pathForAccount rule. ed25519, SLIP-10,
     * hardened-only. (WalletCore derives Polkadot keys
     * as SLIP-0010 ed25519, NOT sr25519 — proven by the
     * B4d reconciliation probe: the key's
     * getPublicKeyEd25519() and getPublicKey(POLKADOT)
     * are byte-identical, and the resulting Asset Hub
     * extrinsic carries an ed25519 MultiSignature.)
     */
    fun dotPathForIndex(index: Int): String = "m/44'/354'/$index'/0'/0'"

    /**
     * The Polkadot ed25519 public key (32 bytes) at the
     * account path, from getPublicKey(CoinType.POLKADOT)
     * — the instrumented test arbitrates it by
     * SS58-encoding it and comparing with WalletCore's
     * own default address.
     */
    fun dotPublicKeyBytes(mnemonic: SeedMaterial, index: Int): ByteArray = withWallet(mnemonic) { wallet ->
        wallet.getKey(CoinType.POLKADOT, dotPathForIndex(index))
            .getPublicKey(CoinType.POLKADOT).data()
    }

    /** The Polkadot private key (32-byte ed25519 seed, SLIP-0010). Caller MUST wipe after use. */
    fun dotPrivateKeyBytes(mnemonic: SeedMaterial, index: Int): ByteArray = withWallet(mnemonic) { wallet ->
        wallet.getKey(CoinType.POLKADOT, dotPathForIndex(index)).data()
    }

    /**
     * Polkadot address for account [index]: the SS58
     * (prefix 0) encoding of the ed25519 public key.
     * The instrumented test arbitrates this against
     * WalletCore's own default and the published SS58
     * spec vectors (the JVM test pins the codec itself).
     */
    fun dotAddress(mnemonic: SeedMaterial, index: Int): String =
        com.bawa.wallet.nonevm.Ss58Address.encode(
            com.bawa.wallet.nonevm.Ss58Address.POLKADOT_PREFIX,
            dotPublicKeyBytes(mnemonic, index),
        )

    /** WalletCore's own default Polkadot address — cross-check anchor. */
    fun dotAddressWalletCoreDefault(mnemonic: SeedMaterial): String = withWallet(mnemonic) { wallet ->
        wallet.getAddressForCoin(CoinType.POLKADOT)
    }

    /**
     * Cardano payment derivation path for account [index]:
     * the T1 form is m/1852'/1815'/0'/0/0 (account 0);
     * further accounts move the account axis
     * (m/1852'/1815'/N'/0/0), the T1 pathForAccount rule.
     * The stake key lives at m/1852'/1815'/N'/2/0.
     * ed25519, BIP32-Ed25519.
     */
    fun adaPaymentPathForIndex(index: Int): String = "m/1852'/1815'/$index'/0/0"

    fun adaStakePathForIndex(index: Int): String = "m/1852'/1815'/$index'/2/0"

    /**
     * The 128-byte Cardano account extended-public-key
     * blob for account [index]:
     * paymentXpub(64) ‖ stakeXpub(64), each half being
     * publicKey(32) ‖ chainCode(32). This is what
     * getPublicKeyEd25519Cardano() returns on the
     * payment derived key (getDerivedKey(CARDANO,
     * account, 0, 0)). Found by the B4d reconciliation
     * probe (10 Dec 2026): bytes [0..32] Blake2b-224 to
     * the payment hash inside WalletCore's own default
     * address, and bytes [64..96] to its stake hash.
     * The two routes this replaced were both wrong:
     * getPublicKeyEd25519() on the derived key returns
     * a plain-ed25519 public key from a DIFFERENT
     * scheme whose hash is not the address's payment
     * hash, and getKeyByCurve(ED25519EXTENDEDCARDANO, …)
     * returns null outright (as does getDerivedKey for
     * the stake change value 2, and getKey(CARDANO, …)
     * for any path).
     */
    private fun adaAccountXpubBlob(wallet: HDWallet, index: Int): ByteArray {
        val blob = wallet.getDerivedKey(CoinType.CARDANO, index, 0, 0)
            .getPublicKeyEd25519Cardano().data()
        require(blob.size == 128) {
            "Cardano account xpub blob is ${blob.size} bytes, expected 128"
        }
        return blob
    }

    /** The Cardano payment ed25519 public key (32 bytes) at the account path. */
    fun adaPaymentPublicKeyBytes(mnemonic: SeedMaterial, index: Int): ByteArray = withWallet(mnemonic) { wallet ->
        adaAccountXpubBlob(wallet, index).copyOfRange(0, 32)
    }

    /** The Cardano stake ed25519 public key (32 bytes) at the account path. */
    fun adaStakePublicKeyBytes(mnemonic: SeedMaterial, index: Int): ByteArray = withWallet(mnemonic) { wallet ->
        adaAccountXpubBlob(wallet, index).copyOfRange(64, 96)
    }

    /** The Cardano payment private key. Caller MUST wipe after use. */
    fun adaPrivateKeyBytes(mnemonic: SeedMaterial, index: Int): ByteArray = withWallet(mnemonic) { wallet ->
        wallet.getDerivedKey(CoinType.CARDANO, index, 0, 0).data()
    }

    /**
     * Cardano address ("addr1…") for account [index]: the
     * CIP-19 base address from the payment and stake
     * public keys. The instrumented test arbitrates this
     * against WalletCore's own default and the published
     * Cardanoscan address the JVM test decodes.
     */
    fun adaAddress(mnemonic: SeedMaterial, index: Int): String =
        com.bawa.wallet.nonevm.CardanoAddress.encodeBase(
            adaPaymentPublicKeyBytes(mnemonic, index),
            adaStakePublicKeyBytes(mnemonic, index),
        )

    /** WalletCore's own default Cardano address — cross-check anchor. */
    fun adaAddressWalletCoreDefault(mnemonic: SeedMaterial): String = withWallet(mnemonic) { wallet ->
        wallet.getAddressForCoin(CoinType.CARDANO)
    }

    /** The R6 singles address for [kind] (one of
     *  "XRP", "NEAR", "XLM", "ALGO", "DOT", "ADA"). */
    fun singlesAddressForKind(mnemonic: SeedMaterial, index: Int, kind: String): String = when (kind) {
        "XRP" -> xrpAddress(mnemonic, index)
        "NEAR" -> nearAddress(mnemonic, index)
        "XLM" -> xlmAddress(mnemonic, index)
        "ALGO" -> algoAddress(mnemonic, index)
        "DOT" -> dotAddress(mnemonic, index)
        "ADA" -> adaAddress(mnemonic, index)
        else -> throw IllegalArgumentException("not an R6 singles kind: $kind")
    }

    /** Solana address (Phantom derivation m/44'/501'/index'/0'). */
    fun solAddress(mnemonic: SeedMaterial, index: Int): String = withWallet(mnemonic) { wallet ->
        val key = wallet.getKey(CoinType.SOLANA, "m/44'/501'/$index'/0'")
        AnyAddress(key.getPublicKeyEd25519(), CoinType.SOLANA).description()
    }

    /** The SOL private key (32-byte ed25519 seed). Caller MUST wipe after use. */
    fun solPrivateKeyBytes(mnemonic: SeedMaterial, index: Int): ByteArray = withWallet(mnemonic) { wallet ->
        wallet.getKey(CoinType.SOLANA, "m/44'/501'/$index'/0'").data()
    }

    private fun keyAt(wallet: HDWallet, index: Int): PrivateKey =
        wallet.getKey(CoinType.ETHEREUM, "$EVM_PATH_PREFIX/$index")

    private fun addressAt(wallet: HDWallet, index: Int): String {
        val key = keyAt(wallet, index)
        return AnyAddress(key.getPublicKeySecp256k1(false), CoinType.ETHEREUM).description()
    }

    private inline fun <T> withWallet(mnemonic: SeedMaterial, block: (HDWallet) -> T): T {
        requireLoaded()
        require(Mnemonic.isValid(mnemonic.mnemonic)) { "invalid mnemonic" }
        // The 4.8.4 Java binding has no explicit delete(): JNI handles are
        // released by the binding's own cleaners. We keep the wallet scoped to
        // this call so no handle outlives the operation.
        // BUGFIX B2: the extra word goes to WalletCore exactly as typed —
        // BIP39 applies NFKD inside the seed derivation; trimming or
        // case-folding here would derive a different wallet than every
        // other BIP39 wallet derives from the same word.
        return block(HDWallet(mnemonic.mnemonic, mnemonic.passphrase))
    }
}
