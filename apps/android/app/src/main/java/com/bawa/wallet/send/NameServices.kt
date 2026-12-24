package com.bawa.wallet.send

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.chains.RpcClient
import com.bawa.wallet.nonevm.Base58
import com.bawa.wallet.nonevm.SolService
import java.math.BigInteger
import java.security.MessageDigest
import org.bouncycastle.math.ec.rfc8032.Ed25519

/**
 * IMPORTEDB8 (R10): name-service breadth beyond ENS.
 *
 * - SNS `.sns` — resolved on-chain over Solana RPC, following
 *   the SNS-IP 5 precedence in @bonfida/spl-name-service
 *   4.0.1 (`resolveSns`): an active tokenized-domain (NFT)
 *   record's owner first, then a SOL record V2 (with its
 *   staleness / right-of-association checks), then a SOL
 *   record V1 (ed25519 signature verified against the
 *   registry owner), then the registry owner — and only when
 *   that owner is an on-curve key (a PDA owner is refused,
 *   as the SDK refuses it by default). All derivations were
 *   verified live against the SDK on the VM on 10 Dec 2026
 *   (see branches/IMPORTEDB8-reach-hardening.md for the vectors).
 * - SNS `.sol` — BLOCKED, not built: the SDK pauses `.sol`
 *   resolution past finalized slot 452,825,395
 *   (`SOL_SRS_RESOLUTION_ENABLED = false`; SRS-backed
 *   resolution "will be restored in a future SDK update"),
 *   the legacy name accounts return null, and the current
 *   finalized slot (479,752,335, read 10 Dec 2026) is past
 *   the cutoff. [SnsResolver.resolve] returns [SnsOutcome.
 *   Paused] for `.sol` instead of resolving through the
 *   `.sns` namespace, which would conflate the two.
 * - SPACE ID `.bnb` / `.arb` — resolved on-chain over the
 *   app's bundled BSC / Arbitrum RPCs, ENS-style: the SID /
 *   ARBID registry (read from the registrar's public
 *   `sid()` / `arbid()` getter, never hardcoded from a
 *   list) → `resolver(node)` → `addr(node)`. Verified live
 *   10 Dec 2026: spaceid.bnb and spaceid.arb both resolve
 *   to 0xb5932a6b… (the same address — cross-TLD agreement),
 *   irenx.bnb to 0xf8c8cd27… (matches its BscScan holder).
 * - Unstoppable — BLOCKED, not built: the resolution API
 *   answers `{"message":"No API key found in request"}` —
 *   keyed, and the design embeds no keys. No code path here
 *   calls it; [NameServices] refuses those TLDs by name.
 * - ENS on L2 — ALREADY-HAVE in part: ENS names already
 *   resolve on mainnet for sends on ANY chain (the resolved
 *   address is chain-agnostic), so no L2 registry call is
 *   needed. The mainnet registry address pointedly does NOT
 *   hold the registry on Base / Arbitrum / Optimism (probed
 *   10 Dec 2026: different/shorter bytecode, empty or
 *   reverting reads, no code at all on Optimism), so the
 *   resolver is never pointed at it on an L2 RPC. The
 *   remaining gap — multichain `addr(node, coinType)`
 *   records (ENSIP-9) — is recorded in the branch file.
 *
 * No Upstream endpoint is used anywhere; no API key exists.
 * Name resolution is read-only and never signs.
 */
object SnsResolver {

    // @bonfida/spl-name-service 4.0.1 constants.
    const val NAME_PROGRAM_ID = "namesLPneVptA9Z5rqUDD9tMTWEJwofgaYwp8cawRkX"
    const val ROOT_DOMAIN_ACCOUNT = "58PwtjSDuFHuUkYjH9BYnnQKHfwo9reZhC2zMJv9JPkx"
    const val NAME_TOKENIZER_ID = "nftD3vbNkNqfj2Sd3HZwbpw4BxxKWr4AjGb9X38JeZk"
    const val CENTRAL_STATE_SNS_RECORDS = "2pMnqHvei2N5oDcVGCRdZx48gqti199wr5CsyTTafsbo"
    const val SNS_HASH_PREFIX = "SPL Name Service"

    /** First finalized slot where legacy `.sol` support is disabled (SDK config). */
    const val SOL_TLD_CUTOFF_SLOT = 452_825_395L

    /** Finalized slot read from mainnet-beta on 10 Dec 2026, when the pause was verified. */
    const val OBSERVED_FINALIZED_SLOT = 479_752_335L

    private val NAME_PROGRAM_BYTES = Base58.decode(NAME_PROGRAM_ID)
    private val ROOT_BYTES = Base58.decode(ROOT_DOMAIN_ACCOUNT)
    private val NAME_TOKENIZER_BYTES = Base58.decode(NAME_TOKENIZER_ID)
    private val CENTRAL_STATE_BYTES = Base58.decode(CENTRAL_STATE_SNS_RECORDS)
    private val ZERO_32 = ByteArray(32)

    // ed25519 curve constants for the PDA off-curve check:
    // p = 2^255 - 19, d = -121665/121666 mod p.
    private val CURVE_P: BigInteger = BigInteger.valueOf(2) /* F5 lint: TWO needs API 33, minSdk 26 */.pow(255).subtract(BigInteger.valueOf(19))
    private val CURVE_D: BigInteger = BigInteger.valueOf(-121665).mod(CURVE_P)
        .multiply(BigInteger.valueOf(121666).modInverse(CURVE_P)).mod(CURVE_P)

    sealed interface SnsOutcome {
        data class Resolved(val address: String) : SnsOutcome
        data object NotFound : SnsOutcome
        data class Paused(val cutoffSlot: Long, val observedFinalizedSlot: Long) : SnsOutcome
        data class Unresolvable(val reason: String) : SnsOutcome
    }

    fun isSnsName(input: String): Boolean = isNameWithTld(input, ".sns")
    fun isSolName(input: String): Boolean = isNameWithTld(input, ".sol")

    /**
     * The DL-038 label discipline from [EnsResolver]: no
     * empty labels, no spaces, at least one label before
     * the TLD. A name that fails this is not a name at all —
     * it is refused before any hashing, so a malformed
     * input can never resolve to a different name's account.
     */
    private fun isNameWithTld(input: String, tld: String): Boolean =
        input.trim().lowercase().let {
            it.endsWith(tld) && it.length > tld.length && !it.contains(" ") &&
                !it.startsWith(".") && !it.endsWith("..") &&
                it.split(".").none { label -> label.isEmpty() }
        }

    /** sha256("SPL Name Service" || name), UTF-8 — `getHashedNameSync`. */
    fun hashedName(name: String): ByteArray =
        MessageDigest.getInstance("SHA-256")
            .digest((SNS_HASH_PREFIX + name).toByteArray(Charsets.UTF_8))

    /** True when the 32 bytes decode to a point on ed25519 (PDA candidates must be OFF-curve). */
    fun isOnCurve(candidate: ByteArray): Boolean {
        require(candidate.size == 32) { "ed25519 point must be 32 bytes" }
        val yBytes = candidate.copyOf()
        yBytes[31] = (yBytes[31].toInt() and 0x7f).toByte()
        val y = BigInteger(1, yBytes.reversedArray())
        val y2 = y.multiply(y).mod(CURVE_P)
        val num = y2.subtract(BigInteger.ONE).mod(CURVE_P)
        val den = CURVE_D.multiply(y2).add(BigInteger.ONE).mod(CURVE_P)
        val xx = num.multiply(den.modInverse(CURVE_P)).mod(CURVE_P)
        if (xx == BigInteger.ZERO) return true
        return xx.modPow(CURVE_P.subtract(BigInteger.ONE).divide(BigInteger.valueOf(2) /* F5 lint: TWO needs API 33, minSdk 26 */), CURVE_P) ==
            BigInteger.ONE
    }

    /**
     * Solana PDA derivation: the first bump in 255..0 whose
     * sha256(seeds || bump || programId || "ProgramDerivedAddress")
     * is OFF the ed25519 curve. Pure Kotlin — the same
     * arithmetic the Python probe used to reproduce the SDK's
     * vectors byte-for-byte.
     */
    fun findProgramAddress(seeds: List<ByteArray>, programId: ByteArray): Pair<ByteArray, Int> {
        for (bump in 255 downTo 0) {
            val digest = MessageDigest.getInstance("SHA-256")
            seeds.forEach { digest.update(it) }
            digest.update(byteArrayOf(bump.toByte()))
            digest.update(programId)
            digest.update("ProgramDerivedAddress".toByteArray(Charsets.US_ASCII))
            val candidate = digest.digest()
            if (!isOnCurve(candidate)) return candidate to bump
        }
        throw IllegalStateException("No PDA bump found")
    }

    data class SnsDomainKey(
        val pubkey: ByteArray,
        val hashed: ByteArray,
        val parent: ByteArray?,
        val isSub: Boolean,
        val isSubRecord: Boolean = false,
    )

    private fun deriveSync(
        name: String,
        parent: ByteArray = ROOT_BYTES,
        classKey: ByteArray? = null,
    ): SnsDomainKey {
        val hashed = hashedName(name)
        val pubkey = findProgramAddress(
            listOf(hashed, classKey ?: ZERO_32, parent),
            NAME_PROGRAM_BYTES,
        ).first
        return SnsDomainKey(pubkey, hashed, parent, isSub = false)
    }

    /**
     * Mirrors `getSnsDomainKeySync(domain, record)`: [domain]
     * is TLD-trimmed ("bonfida", "sub.bonfida"); [record] is
     * null, 1 (V1) or 2 (V2). A single label derives under
     * the root account; a two-label domain derives the parent
     * first and the sub-label with a 0x00 prefix byte; a
     * three-label domain with a record version derives the
     * sub-record under the sub-domain. Longer inputs throw,
     * exactly as the SDK throws InvalidInputError.
     */
    fun snsDomainKey(trimmedDomain: String, record: Int? = null): SnsDomainKey {
        val recordClass: ByteArray? = if (record == 2) CENTRAL_STATE_BYTES else null
        val parts = trimmedDomain.split(".")
        if (parts.size == 2) {
            val prefix = if (record != null) record.toChar().toString() else "\u0000"
            val sub = prefix + parts[0]
            val parentKey = deriveSync(parts[1])
            val result = deriveSync(sub, parentKey.pubkey, recordClass)
            return SnsDomainKey(result.pubkey, result.hashed, parentKey.pubkey, isSub = true)
        }
        if (parts.size == 3 && record != null) {
            val parentKey = deriveSync(parts[2])
            val subKey = deriveSync("\u0000" + parts[1], parentKey.pubkey)
            val recordPrefix = if (record == 2) "\u0002" else "\u0001"
            val result = deriveSync(recordPrefix + parts[0], subKey.pubkey, recordClass)
            return SnsDomainKey(
                result.pubkey, result.hashed, parentKey.pubkey,
                isSub = true, isSubRecord = true,
            )
        }
        if (parts.size >= 3) throw IllegalArgumentException("The domain is malformed")
        val result = deriveSync(trimmedDomain, ROOT_BYTES)
        return SnsDomainKey(result.pubkey, result.hashed, null, isSub = false)
    }

    /** The legacy V1 SOL record key: getSnsDomainKeySync("SOL." + domain, V1). */
    fun v1RecordKey(trimmedDomain: String): ByteArray =
        snsDomainKey("SOL.$trimmedDomain", record = 1).pubkey

    /**
     * The V2 SOL record key: getNameAccountKeySync(
     * getHashedNameSync("\x02SOL"), CENTRAL_STATE_SNS_RECORDS,
     * domainKey) — the record lives under the domain account
     * with the records central-state as its class.
     */
    fun v2RecordKey(trimmedDomain: String): ByteArray {
        val domainKey = snsDomainKey(trimmedDomain).pubkey
        return findProgramAddress(
            listOf(hashedName("\u0002SOL"), CENTRAL_STATE_BYTES, domainKey),
            NAME_PROGRAM_BYTES,
        ).first
    }

    /** The name-tokenizer record key: PDA(["nft_record", domainKey], NAME_TOKENIZER_ID). */
    fun nftRecordKey(domainKey: ByteArray): ByteArray =
        findProgramAddress(
            listOf("nft_record".toByteArray(Charsets.US_ASCII), domainKey),
            NAME_TOKENIZER_BYTES,
        ).first

    /** The tokenized domain's NFT mint: PDA(["tokenized_name", domainKey], NAME_TOKENIZER_ID). */
    fun domainMint(domainKey: ByteArray): ByteArray =
        findProgramAddress(
            listOf("tokenized_name".toByteArray(Charsets.US_ASCII), domainKey),
            NAME_TOKENIZER_BYTES,
        ).first

    /** The 96-byte name-registry header: parent | owner | class. */
    data class NameRegistry(val parent: ByteArray, val owner: ByteArray, val classKey: ByteArray)

    fun parseNameRegistry(data: ByteArray): NameRegistry {
        require(data.size >= 96) { "SNS name account is shorter than the 96-byte header" }
        return NameRegistry(
            parent = data.copyOfRange(0, 32),
            owner = data.copyOfRange(32, 64),
            classKey = data.copyOfRange(64, 96),
        )
    }

    /** The 98-byte name-tokenizer record: tag | nonce | nameAccount | owner | nftMint. */
    data class NftRecord(
        val tag: Int,
        val nonce: Int,
        val nameAccount: ByteArray,
        val owner: ByteArray,
        val nftMint: ByteArray,
    )

    fun parseNftRecord(data: ByteArray): NftRecord {
        require(data.size >= 98) { "SNS NFT record is shorter than 98 bytes" }
        return NftRecord(
            tag = data[0].toInt() and 0xff,
            nonce = data[1].toInt() and 0xff,
            nameAccount = data.copyOfRange(2, 34),
            owner = data.copyOfRange(34, 66),
            nftMint = data.copyOfRange(66, 98),
        )
    }

    /**
     * The V2 SOL record (sns-records `Record`): a 96-byte
     * registry header, then an 8-byte RecordHeader
     * (stalenessValidation u16 LE, rightOfAssociationValidation
     * u16 LE, contentLength u32 LE), then stalenessId,
     * rightOfAssociationId and content. Both validations must
     * be Solana (1); the staleness id must equal the registry
     * owner; the RoA id must equal the content; the content
     * must be exactly 32 bytes and match contentLength.
     * A stale record (staleness mismatch) is NotApplicable —
     * the SDK breaks out of the V2 leg and falls through —
     * while a malformed record is Broken: the SDK throws and
     * the resolution fails rather than falling back.
     */
    sealed interface V2Outcome {
        data class Valid(val content: ByteArray) : V2Outcome
        data object NotApplicable : V2Outcome
        data class Broken(val reason: String) : V2Outcome
    }

    fun parseSolRecordV2(data: ByteArray, registryOwner: ByteArray): V2Outcome {
        if (data.size < 104) return V2Outcome.Broken("The SNS SOL record is shorter than its header.")
        val stalenessValidation = u16Le(data, 96)
        val roaValidation = u16Le(data, 98)
        val contentLength = u32Le(data, 100)
        if (stalenessValidation != 1 || roaValidation != 1) {
            return V2Outcome.Broken("The SNS SOL record uses an unsupported validation type.")
        }
        val body = data.copyOfRange(104, data.size)
        if (body.size < 64) return V2Outcome.Broken("The SNS SOL record is truncated.")
        val stalenessId = body.copyOfRange(0, 32)
        val roaId = body.copyOfRange(32, 64)
        val content = body.copyOfRange(64, body.size)
        if (!stalenessId.contentEquals(registryOwner)) return V2Outcome.NotApplicable
        if (content.size != 32) {
            return V2Outcome.Broken("The SNS SOL record content is not a 32-byte address.")
        }
        if (contentLength != 32L) {
            return V2Outcome.Broken("The SNS SOL record length does not match its header.")
        }
        if (!roaId.contentEquals(content)) {
            return V2Outcome.Broken("The SNS SOL record's owner proof does not match its address.")
        }
        return V2Outcome.Valid(content)
    }

    /**
     * The V1 SOL record: a 96-byte registry header, then the
     * 32-byte content and a 64-byte ed25519 signature. The
     * signed message is the UTF-8 bytes of the lowercase hex
     * of (content || recordKey) — the SDK's exact
     * construction — verified against the registry owner.
     * Null when the record is absent, short, or its
     * signature does not verify (the SDK then falls through
     * to the registry-owner leg).
     */
    fun verifySolRecordV1(data: ByteArray, registryOwner: ByteArray, recordKey: ByteArray): ByteArray? {
        if (data.size < 192) return null
        val content = data.copyOfRange(96, 128)
        val signature = data.copyOfRange(128, 192)
        val messageHex = lowerHex(content + recordKey)
        val message = messageHex.toByteArray(Charsets.UTF_8)
        val valid = runCatching {
            Ed25519.verify(signature, 0, registryOwner, 0, message, 0, message.size)
        }.getOrDefault(false)
        return if (valid) content else null
    }

    /** The SPL Token account layout's owner + amount check: amount must be exactly 1 token. */
    fun parseSplTokenAccountOwner(data: ByteArray): ByteArray? {
        if (data.size < 72) return null
        val amount = u64Le(data, 64)
        if (amount != 1L) return null
        return data.copyOfRange(32, 64)
    }

    private fun u16Le(data: ByteArray, off: Int): Int =
        (data[off].toInt() and 0xff) or ((data[off + 1].toInt() and 0xff) shl 8)

    private fun u32Le(data: ByteArray, off: Int): Long {
        var v = 0L
        for (i in 0 until 4) v = v or ((data[off + i].toLong() and 0xff) shl (8 * i))
        return v
    }

    private fun u64Le(data: ByteArray, off: Int): Long {
        var v = 0L
        for (i in 0 until 8) v = v or ((data[off + i].toLong() and 0xff) shl (8 * i))
        return v
    }

    private fun lowerHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    /**
     * Resolves a `.sns` name over Solana RPC in the SNS-IP 5
     * precedence (NFT record → SOL record V2 → SOL record V1
     * → on-curve registry owner). `.sol` returns [SnsOutcome.
     * Paused]: the SDK's pause is a property of the ecosystem
     * today, not of the network state, so it is answered from
     * the verified cutoff instead of a live slot read that
     * would imply the old derivation still applies. Anything
     * else returns [SnsOutcome.Unresolvable] with the reason.
     * A network failure is Unresolvable too — never a
     * fabricated address, never a silent null.
     */
    suspend fun resolve(name: String, solService: SolService = SolService()): SnsOutcome {
        val trimmed = name.trim().lowercase()
        if (isSolName(trimmed)) {
            return SnsOutcome.Paused(SOL_TLD_CUTOFF_SLOT, OBSERVED_FINALIZED_SLOT)
        }
        if (!isSnsName(trimmed)) {
            return SnsOutcome.Unresolvable("Not an SNS name.")
        }
        val label = trimmed.removeSuffix(".sns")
        val parts = label.split(".")
        if (parts.size > 2 || parts.any { it.isEmpty() }) {
            return SnsOutcome.Unresolvable("The SNS name is malformed.")
        }
        val domainKey = try {
            snsDomainKey(label)
        } catch (e: Exception) {
            return SnsOutcome.Unresolvable("The SNS name is malformed.")
        }
        val nftKey = nftRecordKey(domainKey.pubkey)
        val v1Key = v1RecordKey(label)
        val v2Key = v2RecordKey(label)
        val keys = listOf(nftKey, v1Key, v2Key, domainKey.pubkey).map { Base58.encode(it) }
        val accounts = try {
            solService.multipleAccountData(keys)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // RETEST10H: the reason renders verbatim in the
            // send form — no raw RPC/HTTP/host text in it.
            return SnsOutcome.Unresolvable(
                "The SNS lookup failed. Check your connection and try again.",
            )
        }
        val nftData = accounts.getOrNull(0)
        val v1Data = accounts.getOrNull(1)
        val v2Data = accounts.getOrNull(2)
        val registryData = accounts.getOrNull(3)
            ?: return SnsOutcome.NotFound
        val registry = try {
            parseNameRegistry(registryData)
        } catch (e: IllegalArgumentException) {
            // B10: parseNameRegistry fails only via its
            // 96-byte require (IAE); plain line preserved.
            return SnsOutcome.Unresolvable("The SNS name account could not be read.")
        }
        // NFT record first: a tokenized domain's owner is the
        // NFT holder, and the registry owner may be stale or a
        // program — falling back to it would send funds to the
        // wrong address, so a tokenized domain that cannot be
        // read through its NFT is unresolvable, never fallback.
        if (nftData != null) {
            val nft = runCatching { parseNftRecord(nftData) }.getOrNull()
            if (nft != null && nft.tag == 2) {
                val mint = domainMint(domainKey.pubkey)
                val owner = runCatching {
                    val largest = solService.tokenLargestAccounts(Base58.encode(mint))
                    val largestAddress = largest.firstOrNull()?.address
                        ?: return@runCatching null
                    val accountData = solService.accountData(largestAddress) ?: return@runCatching null
                    parseSplTokenAccountOwner(accountData)
                }.getOrNull()
                return if (owner != null) {
                    SnsOutcome.Resolved(Base58.encode(owner))
                } else {
                    SnsOutcome.Unresolvable(
                        "This domain is tokenized and its current owner could not be read, so it is not resolved.",
                    )
                }
            }
        }
        if (v2Data != null) {
            when (val v2 = parseSolRecordV2(v2Data, registry.owner)) {
                is V2Outcome.Valid -> return SnsOutcome.Resolved(Base58.encode(v2.content))
                is V2Outcome.Broken -> return SnsOutcome.Unresolvable(v2.reason)
                V2Outcome.NotApplicable -> Unit
            }
        }
        if (v1Data != null) {
            val content = verifySolRecordV1(v1Data, registry.owner, v1Key)
            if (content != null) return SnsOutcome.Resolved(Base58.encode(content))
        }
        return if (isOnCurve(registry.owner)) {
            SnsOutcome.Resolved(Base58.encode(registry.owner))
        } else {
            SnsOutcome.Unresolvable(
                "The domain's owner is a program address, which cannot receive SOL directly.",
            )
        }
    }
}

/**
 * SPACE ID `.bnb` (BNB Chain) and `.arb` (Arbitrum One):
 * the ENS-style registry → resolver → addr read over the
 * app's bundled keyless RPCs. The registry address is read
 * from the registrar's own public getter in the probe
 * record — it is pinned here as a deployment constant
 * (registries do not move), while the resolver is ALWAYS
 * read live per name, never assumed: a name's resolver is
 * per-name state and the TLD's PublicResolver is only the
 * common case.
 */
object SpaceIdResolver {

    /** SID registry on BNB Chain (registrar `sid()` getter, 10 Dec 2026). */
    const val BNB_REGISTRY = "0x08ced32a7f3eec915ba84415e9c07a7286977956"

    /** ARBID registry on Arbitrum One (registrar `arbid()` getter, 10 Dec 2026). */
    const val ARB_REGISTRY = "0x4a067ee58e73ac5e4a43722e008dfdf65b2bf348"

    fun isBnbName(input: String): Boolean = isNameWithTld(input, ".bnb")
    fun isArbName(input: String): Boolean = isNameWithTld(input, ".arb")

    private fun isNameWithTld(input: String, tld: String): Boolean =
        input.trim().lowercase().let {
            it.endsWith(tld) && it.length > tld.length && !it.contains(" ") &&
                !it.startsWith(".") && !it.endsWith("..") &&
                it.split(".").none { label -> label.isEmpty() }
        }

    /**
     * Resolves a `.bnb` or `.arb` name. Returns the
     * checksummed address, or null when the name has no
     * resolver or no address record. Throws on an RPC
     * failure — the caller turns that into the named
     * "could not be read" refusal, never a silent null.
     */
    suspend fun resolve(
        name: String,
        rpcFor: (Chain) -> RpcClient = { RpcClient(it) },
    ): String? {
        val trimmed = name.trim().lowercase()
        val (registry, chain) = when {
            isBnbName(trimmed) -> BNB_REGISTRY to Chain.BNB
            isArbName(trimmed) -> ARB_REGISTRY to Chain.ARBITRUM
            else -> throw IllegalArgumentException("Not a SPACE ID name.")
        }
        val rpc = rpcFor(chain)
        val nodeHex = Hex.bytesToHex(EnsResolver.namehash(trimmed)).removePrefix("0x")
        val resolverResult = rpc.ethCall(registry, "0x0178b8bf$nodeHex")
        val resolver = extractAddress(resolverResult) ?: return null
        if (resolver == "0x0000000000000000000000000000000000000000") return null
        val addrResult = rpc.ethCall(resolver, "0x3b3b57de$nodeHex")
        val address = extractAddress(addrResult) ?: return null
        if (address == "0x0000000000000000000000000000000000000000") return null
        return com.bawa.wallet.engine.XpubDerivation.toChecksumAddress(Hex.hexToBytes(address))
    }

    private fun extractAddress(resultHex: String): String? {
        val bytes = Hex.hexToBytes(resultHex)
        if (bytes.size < 32) return null
        return "0x" + bytes.copyOfRange(12, 32).joinToString("") { "%02x".format(it) }
    }
}

/**
 * The name-service dispatcher for the send flows. Routes
 * strictly by TLD, so a name can never resolve through the
 * wrong service's namespace:
 *
 * - `.eth` → ENS (mainnet registry, the existing resolver;
 *   the same call serves sends on every chain).
 * - `.bnb` / `.arb` → SPACE ID (BSC / Arbitrum registries).
 * - `.sns` / `.sol` → refused in an EVM send: they resolve
 *   to Solana addresses, which are not EVM recipients. The
 *   Solana send form resolves them through [SnsResolver].
 * - Unstoppable TLDs (`.crypto`, `.nft`, `.x`, `.wallet`,
 *   …) → refused by name: the resolution API is keyed (see
 *   the file header) and no key is embedded.
 *
 * [resolveForEvm] throws [IllegalStateException] with the
 * human reason on every failure — the send flows already
 * classify thrown reasons into their prepare lines, and a
 * name with no record keeps its existing wording.
 */
object NameServices {

    fun isName(input: String): Boolean =
        EnsResolver.isEnsName(input) || SnsResolver.isSnsName(input) ||
            SnsResolver.isSolName(input) || SpaceIdResolver.isBnbName(input) ||
            SpaceIdResolver.isArbName(input)

    suspend fun resolveForEvm(
        name: String,
        chain: Chain,
        rpcFor: (Chain) -> RpcClient = { RpcClient(it) },
    ): String {
        val trimmed = name.trim()
        return when {
            EnsResolver.isEnsName(trimmed) -> {
                EnsResolver.resolve(trimmed, rpcFor(Chain.ETHEREUM))
                    ?: throw IllegalStateException("ENS name has no address record.")
            }
            SpaceIdResolver.isBnbName(trimmed) || SpaceIdResolver.isArbName(trimmed) -> {
                SpaceIdResolver.resolve(trimmed, rpcFor)
                    ?: throw IllegalStateException("SPACE ID name has no address record.")
            }
            SnsResolver.isSnsName(trimmed) || SnsResolver.isSolName(trimmed) -> {
                throw IllegalStateException(
                    "$trimmed is a Solana name — it resolves to a Solana address, not an EVM address.",
                )
            }
            else -> throw IllegalStateException("Recipient is not a valid address or name.")
        }
    }

    /** The user-facing reason for an Unstoppable name, which has no keyless resolution path. */
    fun unstoppableRefusal(name: String): String =
        "$name is an Unstoppable Domains name, and its resolution service needs an API key this wallet does not use — it cannot be resolved here."
}
