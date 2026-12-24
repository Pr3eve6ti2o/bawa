package com.bawa.wallet.nonevm

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode

/**
 * SPL tokens (G22): account parsing, identity (bundled known
 * mints + Metaplex metadata), prices, associated-token addresses
 * and transfer construction. Solana stops being a one-coin stub:
 * every token the wallet's SOL address holds in either token
 * program (classic + Token-2022) is listed, priced when a source
 * exists, and sendable through the production signer.
 *
 * Identity honesty: a mint we cannot name is shown as
 * "Unknown token" with its mint address — a name is never
 * invented. Prices come from DexScreener under the B20 rule
 * (deepest-liquidity pair involving the mint; inverted when the
 * mint is the quote side).
 */
data class SplTokenAccount(
    /** The token account's own address (base58). */
    val address: String,
    val mint: String,
    val owner: String,
    val rawAmount: BigInteger,
    val decimals: Int,
    /** The token program that owns the account (classic or 2022). */
    val tokenProgram: String,
    val frozen: Boolean,
)

/**
 * DEEPTEST: a user-added SPL token (add-by-mint, e.g. a
 * pump.fun coin before/without a balance). Persisted by
 * TokenRepository under the Solana sentinel chainId; the mint
 * is case-sensitive base58 and is stored exactly as entered.
 */
data class CustomSplToken(
    val mint: String,
    val symbol: String,
    val name: String,
    val decimals: Int,
    /** False when no metadata named the mint (honest unnamed). */
    val named: Boolean,
)

/** DEEPTEST: add-by-mint preview — identity read from chain,
 *  price attempted (null = honestly unpriced, e.g. a fresh
 *  pump.fun coin with no qualifying DexScreener pair yet). */
data class SplTokenPreview(
    val token: CustomSplToken,
    val tokenProgram: String,
    val usdPrice: BigDecimal?,
)

/** A held SPL token, resolved for display: account + identity + price. */
data class SplHolding(
    val account: SplTokenAccount,
    val symbol: String,
    val name: String,
    /** False when neither the bundled table nor on-chain metadata names the mint. */
    val named: Boolean,
    val usdPrice: BigDecimal?,
    /** DEEPTEST: true when the user added this mint by hand —
     *  the remove affordance keys on exactly this. */
    val custom: Boolean = false,
) {
    val usdValue: BigDecimal?
        get() = usdPrice?.let { price ->
            BigDecimal(account.rawAmount).movePointLeft(account.decimals) * price
        }
}

object SplTokens {

    /** Bundled identities for the majors — offline, instant, and
     *  the fallback when a metadata account cannot be read. */
    val KNOWN_MINTS: Map<String, Pair<String, String>> = mapOf(
        "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v" to ("USDC" to "USD Coin"),
        "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB" to ("USDT" to "Tether USD"),
        "So11111111111111111111111111111111111111112" to ("wSOL" to "Wrapped SOL"),
        "mSoLzYCxHdYgdzU16g5QSh3i5K3z3KZK7ytfqcJm7So" to ("mSOL" to "Marinade Staked SOL"),
        "J1toso1uCk3RLmjorhTtrVwY9HJ7X8V9yYac6Y7kGCPn" to ("jitoSOL" to "Jito Staked SOL"),
        "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN" to ("JUP" to "Jupiter"),
        "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263" to ("BONK" to "Bonk"),
        "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm" to ("WIF" to "dogwifhat"),
        "HZ1JovNiVvGrGNiiYvEozEVgZ58xaU3RKwX8eACQBCt3" to ("PYTH" to "Pyth Network"),
        "4k3Dyjzvzp8eMZWUXbBCjEvwSkkk59S5iCNLY3QrkX6R" to ("RAY" to "Raydium"),
        "orcaEKTdK7LKz57vaAYr9QeNsVEPfiu6QeMU1kektZE" to ("ORCA" to "Orca"),
    )

    /**
     * Pure parse of a `getTokenAccountsByOwner` result requested
     * with encoding jsonParsed. Malformed entries are skipped, not
     * guessed at; zero-balance accounts are kept (the UI decides
     * what to show — a zero balance is a fact, not an error).
     */
    fun parseTokenAccounts(result: JsonElement): List<SplTokenAccount> {
        val values = result.jsonObject["value"]?.jsonArray ?: return emptyList()
        return values.mapNotNull { entry ->
            runCatching {
                val obj = entry.jsonObject
                val address = obj["pubkey"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val account = obj["account"]?.jsonObject ?: return@mapNotNull null
                val program = account["owner"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val info = account["data"]?.jsonObject?.get("parsed")?.jsonObject
                    ?.get("info")?.jsonObject ?: return@mapNotNull null
                val amount = info["tokenAmount"]?.jsonObject ?: return@mapNotNull null
                SplTokenAccount(
                    address = address,
                    mint = info["mint"]?.jsonPrimitive?.content ?: return@mapNotNull null,
                    owner = info["owner"]?.jsonPrimitive?.content ?: return@mapNotNull null,
                    rawAmount = amount["amount"]?.jsonPrimitive?.content
                        ?.toBigIntegerOrNull() ?: return@mapNotNull null,
                    decimals = amount["decimals"]?.jsonPrimitive?.content
                        ?.toIntOrNull() ?: return@mapNotNull null,
                    tokenProgram = program,
                    frozen = info["state"]?.jsonPrimitive?.content == "frozen",
                )
            }.getOrNull()
        }
    }

    /** The associated token address for (owner, mint) under [tokenProgram]. */
    fun ataAddress(owner: String, mint: String, tokenProgram: String): String {
        val (address, _) = ProgramAddress.findProgramAddress(
            listOf(
                Base58.decode(owner),
                Base58.decode(tokenProgram),
                Base58.decode(mint),
            ),
            SolanaPrograms.ASSOCIATED_TOKEN,
        )
        return Base58.encode(address)
    }

    /**
     * Metaplex metadata PDA contents → (name, symbol). Layout:
     * key(1) ‖ updateAuthority(32) ‖ mint(32) ‖ name ‖ symbol ‖ …
     * where each string is a u32-LE length prefix + bytes, legacy
     * accounts padded with NULs to their fixed maxima — trimmed.
     * Returns null when the bytes do not parse; never a guess.
     */
    fun parseMetadata(data: ByteArray): Pair<String, String>? = runCatching {
        if (data.size < 65) return null
        var cursor = 65
        fun readString(): String {
            require(cursor + 4 <= data.size) { "metadata truncated" }
            val length = (data[cursor].toInt() and 0xff) or
                ((data[cursor + 1].toInt() and 0xff) shl 8) or
                ((data[cursor + 2].toInt() and 0xff) shl 16) or
                ((data[cursor + 3].toInt() and 0xff) shl 24)
            cursor += 4
            require(length in 0..1000 && cursor + length <= data.size) { "metadata string overruns" }
            val text = String(data, cursor, length, Charsets.UTF_8)
            cursor += length
            return text.trimEnd('\u0000', ' ').trim()
        }
        val name = readString()
        val symbol = readString()
        if (name.isEmpty() || symbol.isEmpty()) null else name to symbol
    }.getOrNull()

    /** An SPL mint's two authorities (PR-2): a null field is
     *  an EXACT read — the mint account itself says no such
     *  authority exists (a revoked mint authority means the
     *  supply is fixed; a missing freeze authority means
     *  balances cannot be frozen). */
    data class MintAuthorities(
        val mintAuthority: String?,
        val freezeAuthority: String?,
    )

    /**
     * PR-2: pure parse of an SPL mint account's raw data (the
     * base mint layout, identical for Token and Token-2022
     * before any extensions): mint-authority COption at 0
     * (u32-LE tag + 32-byte key), supply at 36, decimals at
     * 44, isInitialized at 45, freeze-authority COption at
     * 46. Returns null on anything that does not parse
     * exactly — short data, an uninitialised mint, a COption
     * tag other than 0/1 — never a partial guess.
     */
    fun parseMintAuthorities(data: ByteArray): MintAuthorities? {
        if (data.size < 82) return null
        if (data[45].toInt() != 1) return null // isInitialized
        fun coption(tagOffset: Int, keyOffset: Int): Pair<Boolean, String?> {
            val tag = (data[tagOffset].toInt() and 0xff) or
                ((data[tagOffset + 1].toInt() and 0xff) shl 8) or
                ((data[tagOffset + 2].toInt() and 0xff) shl 16) or
                ((data[tagOffset + 3].toInt() and 0xff) shl 24)
            return when (tag) {
                0 -> true to null
                1 -> true to Base58.encode(data.copyOfRange(keyOffset, keyOffset + 32))
                else -> false to null
            }
        }
        val (mintOk, mintAuthority) = coption(0, 4)
        if (!mintOk) return null
        val (freezeOk, freezeAuthority) = coption(46, 50)
        if (!freezeOk) return null
        return MintAuthorities(mintAuthority, freezeAuthority)
    }

    /** The metadata program address for a mint (for the account read). */
    fun metadataAddress(mint: String): String {
        val program = Base58.decode(METADATA_PROGRAM_B58)
        val (address, _) = ProgramAddress.findProgramAddress(
            listOf(
                "metadata".toByteArray(Charsets.US_ASCII),
                program,
                Base58.decode(mint),
            ),
            program,
        )
        return Base58.encode(address)
    }

    const val METADATA_PROGRAM_B58 = "metaqbxxUerdq28cj1RbAWkYQm3ybzjb6a8bt518x1s"

    /**
     * DexScreener tokens-endpoint price for a mint: the deepest
     * solana pair involving the mint. Base side → priceUsd
     * directly; quote side → derived from the base token's USD
     * price and priceNative. Null when no pair qualifies — the
     * holding then shows no figure rather than a stale one.
     */
    fun parseDexPrice(root: JsonObject, mint: String): BigDecimal? {
        val pairs = root["pairs"]?.jsonArray ?: return null
        var bestBase: Pair<BigDecimal, BigDecimal>? = null // liquidity -> price
        var bestQuote: Triple<BigDecimal, BigDecimal, BigDecimal>? = null // liquidity, baseUsd, priceNative
        for (el in pairs) {
            val pair = runCatching { el.jsonObject }.getOrNull() ?: continue
            if (pair["chainId"]?.jsonPrimitive?.content != "solana") continue
            val liquidity = pair["liquidity"]?.jsonObject?.get("usd")?.jsonPrimitive?.content
                ?.toBigDecimalOrNull() ?: BigDecimal.ZERO
            val baseAddress = pair["baseToken"]?.jsonObject?.get("address")
                ?.jsonPrimitive?.content
            val quoteAddress = pair["quoteToken"]?.jsonObject?.get("address")
                ?.jsonPrimitive?.content
            val priceUsd = pair["priceUsd"]?.jsonPrimitive?.content?.toBigDecimalOrNull()
            when (mint) {
                baseAddress -> if (priceUsd != null) {
                    // SA-06: local snapshot, no force-unwrap.
                    val currentBest = bestBase
                    if (currentBest == null || liquidity > currentBest.first) {
                        bestBase = liquidity to priceUsd
                    }
                }
                quoteAddress -> {
                    val priceNative = pair["priceNative"]?.jsonPrimitive?.content
                        ?.toBigDecimalOrNull()
                    if (priceUsd != null && priceNative != null && priceNative.signum() > 0) {
                        val currentBest = bestQuote
                        if (currentBest == null || liquidity > currentBest.first) {
                            bestQuote = Triple(liquidity, priceUsd, priceNative)
                        }
                    }
                }
            }
        }
        bestBase?.let { return it.second }
        bestQuote?.let { return it.second.divide(it.third, 12, RoundingMode.HALF_UP) }
        return null
    }

    // ---------- Instructions ----------

    /** Create the recipient's ATA if it does not exist yet (idempotent). */
    fun createAtaIdempotentInstruction(
        payer: ByteArray,
        ata: ByteArray,
        owner: ByteArray,
        mint: ByteArray,
        tokenProgram: ByteArray,
    ): SolanaInstruction = SolanaInstruction(
        programId = SolanaPrograms.ASSOCIATED_TOKEN,
        accounts = listOf(
            AccountMeta(payer, isSigner = true, isWritable = true),
            AccountMeta(ata, isSigner = false, isWritable = true),
            AccountMeta(owner, isSigner = false, isWritable = false),
            AccountMeta(mint, isSigner = false, isWritable = false),
            AccountMeta(SolanaPrograms.SYSTEM, isSigner = false, isWritable = false),
            AccountMeta(tokenProgram, isSigner = false, isWritable = false),
        ),
        data = byteArrayOf(1),
    )

    /** SPL TransferChecked: moves [rawAmount] of [mint] source → destination. */
    fun transferCheckedInstruction(
        source: ByteArray,
        mint: ByteArray,
        destination: ByteArray,
        owner: ByteArray,
        rawAmount: BigInteger,
        decimals: Int,
        tokenProgram: ByteArray,
    ): SolanaInstruction {
        require(rawAmount.signum() > 0) { "transfer amount must be positive" }
        require(rawAmount <= BigInteger("18446744073709551615")) { "amount exceeds u64" }
        return SolanaInstruction(
            programId = tokenProgram,
            accounts = listOf(
                AccountMeta(source, isSigner = false, isWritable = true),
                AccountMeta(mint, isSigner = false, isWritable = false),
                AccountMeta(destination, isSigner = false, isWritable = true),
                AccountMeta(owner, isSigner = true, isWritable = false),
            ),
            data = byteArrayOf(12) + LeWriter.u64(rawAmount.toLong()) + byteArrayOf(decimals.toByte()),
        )
    }

    /** Display label for an unnamed mint: "Token · EPjF…t1v". */
    fun unnamedLabel(mint: String): String =
        "Token · ${mint.take(4)}…${mint.takeLast(4)}"

    /** BH-702: the honest symbol for an unnamed mint.
     *  Never the mint prefix dressed as a ticker
     *  ("DTCI" for DtcicPCK…pump — an invented identity
     *  the wallet then used everywhere). */
    const val UNKNOWN_SYMBOL: String = "Unknown"

    // ---------- DEEPTEST: add-by-mint ----------

    /**
     * A mint address is canonical base58 for exactly 32 bytes.
     * Re-encoding must reproduce the input — that rejects
     * non-canonical padding variants of the same key, and the
     * length bound rejects EVM hex pasted into the mint field.
     */
    fun isValidMint(text: String): Boolean {
        val mint = text.trim()
        if (mint.length !in 32..44) return false
        val decoded = runCatching { Base58.decode(mint) }.getOrNull() ?: return false
        return decoded.size == 32 && Base58.encode(decoded) == mint
    }

    /** What a mint account read proves: decimals + token program. */
    data class MintInfo(val decimals: Int, val tokenProgram: String)

    /**
     * Pure parse of a jsonParsed getAccountInfo `value` for a
     * mint. Null unless the account is owned by a token
     * program (classic or Token-2022), parses as type "mint",
     * is initialized, and carries sane decimals — a wallet
     * address or a token ACCOUNT pasted as a "mint" refuses
     * here instead of being added as a fake token.
     */
    fun parseMintInfo(value: JsonElement?): MintInfo? {
        val obj = runCatching { value?.jsonObject }.getOrNull() ?: return null
        val owner = obj["owner"]?.jsonPrimitive?.content ?: return null
        if (owner != SolanaPrograms.TOKEN_B58 && owner != SolanaPrograms.TOKEN_2022_B58) {
            return null
        }
        val parsed = obj["data"]?.jsonObject?.get("parsed")?.jsonObject ?: return null
        if (parsed["type"]?.jsonPrimitive?.content != "mint") return null
        val info = parsed["info"]?.jsonObject ?: return null
        if (info["isInitialized"]?.jsonPrimitive?.content == "false") return null
        val decimals = info["decimals"]?.jsonPrimitive?.content?.toIntOrNull()
            ?: return null
        if (decimals !in 0..18) return null
        return MintInfo(decimals, owner)
    }

    /**
     * Merge user-added mints into the discovered holdings:
     * a custom mint already held keeps its real account (and
     * is flagged custom so it can be removed); a custom mint
     * with no token account yet appears as an honest zero
     * holding — balance 0 is a fact, price may be null
     * (unpriced, never a fake $0.00-as-real). [priceFor] is
     * consulted only for the zero holdings.
     */
    fun mergeCustomHoldings(
        discovered: List<SplHolding>,
        customs: List<CustomSplToken>,
        owner: String,
        priceFor: (String) -> BigDecimal?,
    ): List<SplHolding> {
        if (customs.isEmpty()) return discovered
        val customMints = customs.map { it.mint }.toSet()
        val flagged = discovered.map {
            if (it.account.mint in customMints) it.copy(custom = true) else it
        }
        val heldMints = discovered.map { it.account.mint }.toSet()
        val zeroHoldings = customs.filter { it.mint !in heldMints }.map { token ->
            SplHolding(
                account = SplTokenAccount(
                    // No token account exists yet; the ATA is
                    // where a balance would land, so it is the
                    // honest address to show/receive to.
                    address = runCatching {
                        ataAddress(owner, token.mint, SolanaPrograms.TOKEN_B58)
                    }.getOrDefault(token.mint),
                    mint = token.mint,
                    owner = owner,
                    rawAmount = BigInteger.ZERO,
                    decimals = token.decimals,
                    tokenProgram = SolanaPrograms.TOKEN_B58,
                    frozen = false,
                ),
                symbol = token.symbol,
                name = token.name,
                named = token.named,
                usdPrice = priceFor(token.mint),
                custom = true,
            )
        }
        return flagged + zeroHoldings
    }
}
