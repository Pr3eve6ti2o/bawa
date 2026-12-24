package com.bawa.wallet.nonevm

import com.bawa.wallet.engine.Bech32
import com.bawa.wallet.engine.KeyEngine
import com.bawa.wallet.engine.SeedMaterial
import org.bouncycastle.asn1.sec.SECNamedCurves
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.params.ECDomainParameters
import org.bouncycastle.crypto.params.ECPrivateKeyParameters
import org.bouncycastle.crypto.params.ECPublicKeyParameters
import org.bouncycastle.crypto.signers.ECDSASigner
import org.bouncycastle.crypto.signers.HMacDSAKCalculator
import java.math.BigInteger
import java.security.MessageDigest
import java.util.Base64

/**
 * CMP-04 / R11 / PB-R11 / OP-R11-ACTIONS: Cosmos staking
 * ACTIONS — delegate, undelegate, redelegate and claim
 * rewards — for the Cosmos chains that run the standard
 * Cosmos SDK staking + distribution modules.
 *
 * Why this is hand-rolled protobuf instead of WalletCore:
 * the shipped send path (NonEvmSigner.signCosmosTransfer)
 * uses WalletCore's Cosmos proto, whose Message oneof has
 * no staking messages in this build, so a MsgDelegate
 * cannot be expressed through it. This file therefore
 * encodes the four staking messages, TxBody, AuthInfo,
 * SignDoc and TxRaw directly on the protobuf wire format
 * and signs SIGN_MODE_DIRECT with the SAME key the send
 * path uses (KeyEngine.utxoPrivateKeyBytes at the chain's
 * path — see [CosmosStaking.signWithSeed]). No new key
 * path, no embedded key, no backend, no memo field at
 * all (a memo is an injection surface staking never
 * needs).
 *
 * Signing digest, per chain family:
 * - secp256k1 chains (ATOM/OSMO/TIA/SEI): the Cosmos SDK
 *   secp256k1 pubkey verifies ECDSA over
 *   SHA-256(SignDoc bytes); the AuthInfo pubkey Any type
 *   is /cosmos.crypto.secp256k1.PubKey.
 * - Injective (ethsecp256k1): the pubkey Any type is
 *   /injective.crypto.v1beta1.ethsecp256k1.PubKey and the
 *   signature is ECDSA over Keccak-256(SignDoc bytes) —
 *   the ethsecp256k1 verification rule, mirroring the
 *   keccak address scheme CosmosChains already documents.
 * The signature is deterministic (RFC 6979 via
 * BouncyCastle's HMacDSAKCalculator), low-S normalised,
 * 64-byte r‖s, and self-verified against the public key
 * before anything is returned — a signature that does
 * not verify never reaches broadcast.
 *
 * Supported chains: ATOM, OSMO, TIA, INJ, SEI. The other
 * three R1 chains are refused with a plain reason, never
 * silently attempted:
 * - RUNE (THORChain) and CACAO (Mayachain) bond through
 *   their own MsgBond node-bonding flow, not the SDK
 *   staking module — MsgDelegate is not a transaction
 *   those chains accept for bonding.
 * - NOBLE (USDC) has no native staking token/module to
 *   delegate into.
 * Their staking READS stay exactly as shipped (a failed
 * read renders failed, never empty).
 *
 * Fees/gas: the send fee pin in CosmosChains is priced
 * for [CosmosChains.SEND_GAS_LIMIT] gas at or above each
 * chain's minimum gas price. A staking action keeps the
 * same gas PRICE and scales the fee to its own gas limit
 * (ceil), so the review screen shows one honest fee and
 * the node is never underpaid relative to the send pin.
 * Gas limits are deliberately above typical SDK
 * consumption (delegate/undelegate ≈ 90–140k, redelegate
 * ≈ 150–200k, withdraw-reward ≈ 70–100k per validator):
 * unused gas is not charged beyond the fee the user saw,
 * and running out of gas mid-action is the worse failure.
 * A node rejection (fee market moved, validator jailed,
 * …) fails closed with the node's wording mapped to
 * plain copy by [CosmosStakingErrors] — never a silent
 * retry at a higher fee.
 *
 * What is proven offline: the wire encoding and the
 * signature are pinned by independent pure-Python golden
 * vectors (CosmosStakingTest). What is NOT proven until a
 * funded account exists: a live mainnet delegate/
 * undelegate/redelegate/claim landing on each chain —
 * the same proof ceiling the MsgSend path shipped under
 * (node rejection of a well-formed signed tx). The UI
 * integration must keep that honesty until a funded
 * proof exists; see the hooks note at the bottom.
 */

/** The four staking actions this module can build and sign. */
enum class CosmosStakeAction { DELEGATE, UNDELEGATE, REDELEGATE, CLAIM_REWARDS }

/**
 * One staking action request. Construct through the
 * companion factories — they are the validation boundary
 * together with [CosmosStakingPolicy.validate], which
 * [CosmosStaking.sign] always re-runs (a hand-built
 * request cannot skip validation by bypassing a factory).
 *
 * [amountBaseUnits] is null only for CLAIM_REWARDS (the
 * chain pays out whatever has accrued; there is no
 * amount to choose). [validatorAddress] is the delegate/
 * undelegate target or the redelegate SOURCE;
 * [destinationValidatorAddress] is redelegate-only;
 * [claimValidatorAddresses] is claim-only (one
 * MsgWithdrawDelegatorReward per validator, one tx).
 */
data class CosmosStakeRequest(
    val action: CosmosStakeAction,
    val validatorAddress: String? = null,
    val destinationValidatorAddress: String? = null,
    val claimValidatorAddresses: List<String> = emptyList(),
    val amountBaseUnits: BigInteger? = null,
) {
    companion object {
        fun delegate(validatorAddress: String, amountBaseUnits: BigInteger) =
            CosmosStakeRequest(CosmosStakeAction.DELEGATE, validatorAddress, null, emptyList(), amountBaseUnits)

        fun undelegate(validatorAddress: String, amountBaseUnits: BigInteger) =
            CosmosStakeRequest(CosmosStakeAction.UNDELEGATE, validatorAddress, null, emptyList(), amountBaseUnits)

        fun redelegate(
            sourceValidatorAddress: String,
            destinationValidatorAddress: String,
            amountBaseUnits: BigInteger,
        ) = CosmosStakeRequest(
            CosmosStakeAction.REDELEGATE,
            sourceValidatorAddress,
            destinationValidatorAddress,
            emptyList(),
            amountBaseUnits,
        )

        fun claimRewards(validatorAddresses: List<String>) =
            CosmosStakeRequest(CosmosStakeAction.CLAIM_REWARDS, null, null, validatorAddresses, null)
    }
}

/**
 * A validation refusal with plain, user-showable copy
 * (one line + next step, the house error shape). The
 * message is safe to render as-is; it never carries key
 * material, raw node logs or jargon the user must decode.
 */
class CosmosStakeException(message: String) : IllegalArgumentException(message)

/**
 * A signed staking transaction, ready for the existing
 * [CosmosService.broadcast]. Mirrors NonEvmSigner.
 * CosmosPlan's shape (fee + base64 TxRaw + hash +
 * signature) so the broadcast/confirmation plumbing the
 * send path already uses applies unchanged.
 */
data class CosmosStakePlan(
    val action: CosmosStakeAction,
    val feeBaseUnits: Long,
    val gasLimit: Long,
    val signedTxBase64: String,
    val txHash: String,
    val signatureHex: String,
)

/**
 * The pure policy behind the staking actions: which
 * chains, what gas/fee, and every validation that must
 * pass before a key is touched. JVM-testable, no I/O.
 */
object CosmosStakingPolicy {

    /** Chains running the SDK staking + distribution modules (see file header). */
    val SUPPORTED_KINDS: Set<String> = setOf("ATOM", "OSMO", "TIA", "INJ", "SEI")

    /** Gas limit for a single MsgDelegate. */
    const val DELEGATE_GAS_LIMIT: Long = 250_000L

    /** Gas limit for a single MsgUndelegate. */
    const val UNDELEGATE_GAS_LIMIT: Long = 250_000L

    /** Gas limit for a single MsgBeginRedelegate (two validator writes). */
    const val REDELEGATE_GAS_LIMIT: Long = 350_000L

    /** Gas limit for the first MsgWithdrawDelegatorReward in a claim. */
    const val CLAIM_BASE_GAS_LIMIT: Long = 200_000L

    /** Extra gas per additional validator in the same claim tx. */
    const val CLAIM_EXTRA_VALIDATOR_GAS: Long = 120_000L

    /**
     * Most validators one claim tx may carry. Bounds the
     * gas limit (200k + 9×120k = 1.28M) and the blast
     * radius of one signature; a longer list is claimed
     * in two transactions, said plainly at validation.
     */
    const val MAX_CLAIM_VALIDATORS: Int = 10

    fun isSupported(chain: CosmosChain): Boolean = chain.kind in SUPPORTED_KINDS

    /** The AuthInfo pubkey Any type URL for [chain] (see file header). */
    fun pubKeyTypeUrl(chain: CosmosChain): String =
        if (chain.kind == "INJ") {
            "/injective.crypto.v1beta1.ethsecp256k1.PubKey"
        } else {
            "/cosmos.crypto.secp256k1.PubKey"
        }

    /** Whether [chain] signs over Keccak-256(SignDoc) instead of SHA-256(SignDoc). */
    fun signsOverKeccak(chain: CosmosChain): Boolean = chain.kind == "INJ"

    /** The validator-operator bech32 hrp for [chain] ("cosmosvaloper", "injvaloper", …). */
    fun validatorHrp(chain: CosmosChain): String = chain.bech32Hrp + "valoper"

    /**
     * Whether [address] is a validator-operator address
     * for exactly [chain]: the chain's valoper hrp, a
     * valid Bech32 checksum, one case, exactly a 20-byte
     * payload. An account address is never a validator,
     * and another chain's validator is never this chain's.
     */
    fun isValidValidator(chain: CosmosChain, address: String): Boolean {
        val text = address.trim()
        if (text != text.lowercase() && text != text.uppercase()) return false
        val decoded = Bech32.decodeBech32(text.lowercase()) ?: return false
        return decoded.first == validatorHrp(chain) && decoded.second.size == 20
    }

    /** The gas limit for [request] (claim scales with validator count). */
    fun gasLimit(request: CosmosStakeRequest): Long = when (request.action) {
        CosmosStakeAction.DELEGATE -> DELEGATE_GAS_LIMIT
        CosmosStakeAction.UNDELEGATE -> UNDELEGATE_GAS_LIMIT
        CosmosStakeAction.REDELEGATE -> REDELEGATE_GAS_LIMIT
        CosmosStakeAction.CLAIM_REWARDS ->
            CLAIM_BASE_GAS_LIMIT +
                CLAIM_EXTRA_VALIDATOR_GAS *
                (request.claimValidatorAddresses.size - 1).coerceAtLeast(0)
    }

    /**
     * The fee for [gasLimit] on [chain]: the send pin's
     * gas price, scaled with ceil so rounding never pays
     * below the pin's price. BigInteger math — the
     * Injective pin (1e14) times a claim gas limit (1.28M)
     * overflows a Long product before the division.
     */
    fun feeBaseUnits(chain: CosmosChain, gasLimit: Long): Long {
        val pin = BigInteger.valueOf(chain.feeBaseUnits)
        val scaled = pin * BigInteger.valueOf(gasLimit)
        val divisor = BigInteger.valueOf(CosmosChains.SEND_GAS_LIMIT)
        val fee = (scaled + divisor - BigInteger.ONE) / divisor
        // Hex.exactLong: BigInteger.longValueExact is API 31 (minSdk 26).
        return com.bawa.wallet.chains.Hex.exactLong(fee)
    }

    /** The fee [request] pays on [chain], for the review screen. */
    fun feeBaseUnits(chain: CosmosChain, request: CosmosStakeRequest): Long =
        feeBaseUnits(chain, gasLimit(request))

    /**
     * The most that can be delegated from [balanceBaseUnits]
     * while still paying [feeBaseUnits] — the MAX line's
     * figure. Never negative.
     */
    fun maxDelegateBaseUnits(balanceBaseUnits: BigInteger, feeBaseUnits: Long): BigInteger =
        (balanceBaseUnits - BigInteger.valueOf(feeBaseUnits)).coerceAtLeast(BigInteger.ZERO)

    /**
     * Every check that must pass before signing, in plain
     * copy. [availableBalanceBaseUnits] (delegate: amount
     * + fee must fit; claim: fee must fit) and
     * [bondedBaseUnits] (undelegate/redelegate: amount
     * must fit the bonded position at the source
     * validator) are enforced when the caller supplies
     * them — the integration reads them fresh from
     * [CosmosService] at prepare time; null means "not
     * read", and the node remains the final arbiter,
     * never a guessed figure.
     *
     * Throws [CosmosStakeException] on the first failure.
     */
    fun validate(
        chain: CosmosChain,
        delegatorAddress: String,
        request: CosmosStakeRequest,
        availableBalanceBaseUnits: BigInteger? = null,
        bondedBaseUnits: BigInteger? = null,
    ) {
        if (!isSupported(chain)) {
            throw CosmosStakeException(
                "Staking isn't available for ${chain.symbol} in this wallet.",
            )
        }
        if (!CosmosAddress.isValid(chain.kind, delegatorAddress)) {
            throw CosmosStakeException(
                "That isn't a valid ${chain.name} account address. Check the account and try again.",
            )
        }
        val fee = BigInteger.valueOf(feeBaseUnits(chain, request))
        when (request.action) {
            CosmosStakeAction.DELEGATE,
            CosmosStakeAction.UNDELEGATE,
            -> {
                requireValidator(chain, request.validatorAddress)
                val amount = requireAmount(request)
                if (request.action == CosmosStakeAction.DELEGATE &&
                    availableBalanceBaseUnits != null &&
                    amount + fee > availableBalanceBaseUnits
                ) {
                    throw CosmosStakeException(
                        "Not enough ${chain.symbol} for that amount plus the network fee. " +
                            "Lower the amount and try again.",
                    )
                }
                if (request.action == CosmosStakeAction.UNDELEGATE &&
                    bondedBaseUnits != null && amount > bondedBaseUnits
                ) {
                    throw CosmosStakeException(
                        "That's more than you have staked with this validator. " +
                            "Lower the amount and try again.",
                    )
                }
            }
            CosmosStakeAction.REDELEGATE -> {
                val sourceValidator = requireValidator(chain, request.validatorAddress)
                val destinationValidator =
                    requireValidator(chain, request.destinationValidatorAddress)
                if (sourceValidator.trim().lowercase() ==
                    destinationValidator.trim().lowercase()
                ) {
                    throw CosmosStakeException(
                        "Pick a different validator to move your stake to.",
                    )
                }
                val amount = requireAmount(request)
                if (bondedBaseUnits != null && amount > bondedBaseUnits) {
                    throw CosmosStakeException(
                        "That's more than you have staked with this validator. " +
                            "Lower the amount and try again.",
                    )
                }
            }
            CosmosStakeAction.CLAIM_REWARDS -> {
                val validators = request.claimValidatorAddresses
                if (validators.isEmpty()) {
                    throw CosmosStakeException(
                        "No rewards to claim yet. Rewards appear here once they build up.",
                    )
                }
                if (validators.size > MAX_CLAIM_VALIDATORS) {
                    throw CosmosStakeException(
                        "Claim from up to $MAX_CLAIM_VALIDATORS validators at a time. " +
                            "Claim the rest in a second transaction.",
                    )
                }
                val seen = mutableSetOf<String>()
                for (validator in validators) {
                    requireValidator(chain, validator)
                    if (!seen.add(validator.trim().lowercase())) {
                        throw CosmosStakeException(
                            "That validator is listed twice. Remove the duplicate and try again.",
                        )
                    }
                }
                if (availableBalanceBaseUnits != null && fee > availableBalanceBaseUnits) {
                    throw CosmosStakeException(
                        "Not enough ${chain.symbol} to pay the network fee for claiming. " +
                            "Add a little ${chain.symbol} and try again.",
                    )
                }
            }
        }
        // Undelegate/redelegate still pay the fee from the
        // liquid balance — an empty account cannot even
        // exit. Checked whenever the balance was read.
        if ((request.action == CosmosStakeAction.UNDELEGATE ||
                request.action == CosmosStakeAction.REDELEGATE) &&
            availableBalanceBaseUnits != null && fee > availableBalanceBaseUnits
        ) {
            throw CosmosStakeException(
                "Not enough ${chain.symbol} to pay the network fee. " +
                    "Add a little ${chain.symbol} and try again.",
            )
        }
    }

    private fun requireValidator(chain: CosmosChain, address: String?): String {
        if (address == null || !isValidValidator(chain, address)) {
            throw CosmosStakeException(
                "That isn't a valid ${chain.name} validator address. Pick a validator and try again.",
            )
        }
        return address
    }

    private fun requireAmount(request: CosmosStakeRequest): BigInteger {
        val amount = request.amountBaseUnits
        if (amount == null || amount.signum() <= 0) {
            throw CosmosStakeException("Enter an amount above zero.")
        }
        return amount
    }
}

/**
 * Plain-copy mapping for node rejections of a staking
 * broadcast (the raw_log CosmosService throws with). The
 * UI shows this line; the node's own wording stays
 * available to the caller for a Details affordance —
 * never the primary copy, never swallowed.
 */
object CosmosStakingErrors {

    fun plain(chain: CosmosChain, nodeMessage: String): String {
        val text = nodeMessage.lowercase()
        return when {
            "insufficient funds" in text || "insufficient balance" in text ->
                "Not enough ${chain.symbol} for that amount plus the network fee. " +
                    "Lower the amount and try again."
            "insufficient fee" in text || "fee" in text && "gas" in text ->
                "The network fee was too low this time. Nothing was sent — try again."
            "out of gas" in text ->
                "The transaction ran out of gas. Nothing was sent — try again."
            "validator" in text && ("not found" in text || "does not exist" in text) ->
                "That validator couldn't be found on ${chain.name}. Pick another validator."
            "jailed" in text ->
                "That validator is jailed and can't take stake right now. Pick another validator."
            "no delegation" in text || "delegation not found" in text ||
                "not delegated" in text ->
                "You have nothing staked with that validator."
            "insufficient shares" in text || "invalid shares" in text ||
                "not enough" in text && "delegat" in text ->
                "That's more than you have staked with this validator. " +
                    "Lower the amount and try again."
            "redelegation" in text && ("too many" in text || "already" in text) ->
                "That stake was moved recently and can't move again yet. " +
                    "Wait for the unbonding period to finish."
            "unbonding" in text && "too many" in text ->
                "Too many unstakes are already in progress with this validator. " +
                    "Wait for one to finish."
            "account sequence mismatch" in text || "sequence" in text && "mismatch" in text ->
                "Another transaction is still settling. Wait a moment and try again."
            "no rewards" in text || "no reward" in text ->
                "No rewards to claim from that validator yet."
            else ->
                "The network rejected the transaction. Nothing was sent — try again."
        }
    }
}

/**
 * Transaction building + signing for the staking
 * actions. Pure construction: broadcast and confirmation
 * stay in [CosmosService] (broadcast / txStatus /
 * confirmations / awaitTxStatus), exactly as the send
 * path splits signer from service.
 */
object CosmosStaking {

    /**
     * Signs [request] for the wallet's account
     * [accountIndex] on [chain] — the production entry
     * point. The key comes from the existing Cosmos key
     * path (KeyEngine.utxoPrivateKeyBytes at the chain's
     * derivation path, the same call signCosmosTransfer
     * makes) and is wiped after use; the public key is
     * derived from it inside [sign], so no second key
     * read can disagree with the first.
     *
     * The caller (ViewModel integration) MUST run the
     * existing signing gates first — requireSignable and
     * requireStepUp at prepare, as cosmosPrepare does.
     * This function deliberately does not re-implement
     * them; it also cannot weaken them.
     */
    fun signWithSeed(
        mnemonic: SeedMaterial,
        accountIndex: Int,
        chain: CosmosChain,
        delegatorAddress: String,
        request: CosmosStakeRequest,
        accountNumber: Long,
        sequence: Long,
        availableBalanceBaseUnits: BigInteger? = null,
        bondedBaseUnits: BigInteger? = null,
    ): CosmosStakePlan {
        val priv = KeyEngine.utxoPrivateKeyBytes(
            mnemonic, accountIndex, chain.coin, chain.pathPrefix,
        )
        try {
            return sign(
                chain, delegatorAddress, request, accountNumber, sequence,
                priv, availableBalanceBaseUnits, bondedBaseUnits,
            )
        } finally {
            priv.fill(0)
        }
    }

    /**
     * Signs [request] with a raw 32-byte secp256k1
     * [privateKey] (caller wipes it; it is never retained
     * or copied into the plan). The compressed public key
     * is derived from the private key and cross-checked
     * against [delegatorAddress] under the chain's
     * address scheme (HASH160, or keccak-eth20 for
     * Injective) — signing for an address the key does
     * not own is refused before any signature exists.
     *
     * [accountNumber]/[sequence] come from
     * [CosmosService.account], read fresh at prepare time
     * (the send path's discipline).
     */
    fun sign(
        chain: CosmosChain,
        delegatorAddress: String,
        request: CosmosStakeRequest,
        accountNumber: Long,
        sequence: Long,
        privateKey: ByteArray,
        availableBalanceBaseUnits: BigInteger? = null,
        bondedBaseUnits: BigInteger? = null,
    ): CosmosStakePlan {
        CosmosStakingPolicy.validate(
            chain, delegatorAddress, request,
            availableBalanceBaseUnits, bondedBaseUnits,
        )
        if (accountNumber < 0L || sequence < 0L) {
            throw CosmosStakeException(
                "Couldn't read your account from the network. Try again.",
            )
        }
        val delegator = delegatorAddress.trim().lowercase()
        val (domain, d) = privateKeyScalar(privateKey)
        val publicPoint = domain.g.multiply(d).normalize()
        val compressedPub = publicPoint.getEncoded(true)
        requireDelegatorMatchesKey(chain, delegator, compressedPub, publicPoint.getEncoded(false))

        val gas = CosmosStakingPolicy.gasLimit(request)
        val fee = CosmosStakingPolicy.feeBaseUnits(chain, gas)
        val body = txBody(chain, delegator, request)
        val authInfo = authInfo(chain, compressedPub, sequence, fee, gas)
        val signDoc = ProtoWriter()
            .bytesField(1, body)
            .bytesField(2, authInfo)
            .stringField(3, chain.chainId)
            .varintField(4, accountNumber)
            .toByteArray()
        val digest = if (CosmosStakingPolicy.signsOverKeccak(chain)) {
            KeyEngine.keccak256(signDoc)
        } else {
            MessageDigest.getInstance("SHA-256").digest(signDoc)
        }
        val signature = signDigest(domain, d, digest)
        // Self-verify before returning: a signature that
        // does not verify against our own public key must
        // never reach broadcast (the PostSignVerifier
        // discipline, applied at the source).
        check(verifyDigest(domain, publicPoint, digest, signature)) {
            "${chain.symbol} staking signature failed self-verification"
        }
        val txRaw = ProtoWriter()
            .bytesField(1, body)
            .bytesField(2, authInfo)
            .bytesField(3, signature)
            .toByteArray()
        val txHash = MessageDigest.getInstance("SHA-256")
            .digest(txRaw).joinToString("") { "%02X".format(it) }
        return CosmosStakePlan(
            action = request.action,
            feeBaseUnits = fee,
            gasLimit = gas,
            signedTxBase64 = Base64.getEncoder().encodeToString(txRaw),
            txHash = txHash,
            signatureHex = signature.joinToString("") { "%02x".format(it) },
        )
    }

    /**
     * The protobuf `Any` bytes for each message in
     * [request] — exposed for golden-vector tests and for
     * a review screen that wants the exact message count.
     * Assumes [CosmosStakingPolicy.validate] has passed
     * (sign() always runs it first). SA-06: a hand-built
     * unvalidated request still gets the plain refusal
     * copy, never a NullPointerException.
     */
    fun messageAnys(
        chain: CosmosChain,
        delegatorAddress: String,
        request: CosmosStakeRequest,
    ): List<ByteArray> {
        val delegator = delegatorAddress.trim().lowercase()
        fun validator(address: String?): String = address
            ?: throw CosmosStakeException(
                "That isn't a valid ${chain.name} validator address. Pick a validator and try again.",
            )
        fun amount(): BigInteger = request.amountBaseUnits
            ?.takeIf { it.signum() > 0 }
            ?: throw CosmosStakeException("Enter an amount above zero.")
        return when (request.action) {
            CosmosStakeAction.DELEGATE -> listOf(
                any(
                    "/cosmos.staking.v1beta1.MsgDelegate",
                    ProtoWriter()
                        .stringField(1, delegator)
                        .stringField(2, validator(request.validatorAddress).trim().lowercase())
                        .bytesField(3, coin(chain.denom, amount()))
                        .toByteArray(),
                ),
            )
            CosmosStakeAction.UNDELEGATE -> listOf(
                any(
                    "/cosmos.staking.v1beta1.MsgUndelegate",
                    ProtoWriter()
                        .stringField(1, delegator)
                        .stringField(2, validator(request.validatorAddress).trim().lowercase())
                        .bytesField(3, coin(chain.denom, amount()))
                        .toByteArray(),
                ),
            )
            CosmosStakeAction.REDELEGATE -> listOf(
                any(
                    "/cosmos.staking.v1beta1.MsgBeginRedelegate",
                    ProtoWriter()
                        .stringField(1, delegator)
                        .stringField(2, validator(request.validatorAddress).trim().lowercase())
                        .stringField(3, validator(request.destinationValidatorAddress).trim().lowercase())
                        .bytesField(4, coin(chain.denom, amount()))
                        .toByteArray(),
                ),
            )
            CosmosStakeAction.CLAIM_REWARDS -> request.claimValidatorAddresses.map { validator ->
                any(
                    "/cosmos.distribution.v1beta1.MsgWithdrawDelegatorReward",
                    ProtoWriter()
                        .stringField(1, delegator)
                        .stringField(2, validator.trim().lowercase())
                        .toByteArray(),
                )
            }
        }
    }

    /** TxBody: field 1 = repeated message Any; no memo, ever. */
    private fun txBody(
        chain: CosmosChain,
        delegator: String,
        request: CosmosStakeRequest,
    ): ByteArray {
        val writer = ProtoWriter()
        for (message in messageAnys(chain, delegator, request)) {
            writer.bytesField(1, message)
        }
        return writer.toByteArray()
    }

    /**
     * AuthInfo: one SignerInfo (pubkey Any, ModeInfo
     * single = SIGN_MODE_DIRECT (1), sequence) + Fee
     * (one Coin in the chain denom, gas_limit). Sequence
     * is written even when 0 — explicit wire form, valid
     * protobuf, and the SignDoc signs these exact bytes.
     */
    private fun authInfo(
        chain: CosmosChain,
        compressedPub: ByteArray,
        sequence: Long,
        feeBaseUnits: Long,
        gasLimit: Long,
    ): ByteArray {
        val pubKeyAny = any(
            CosmosStakingPolicy.pubKeyTypeUrl(chain),
            ProtoWriter().bytesField(1, compressedPub).toByteArray(),
        )
        val modeInfo = ProtoWriter()
            .bytesField(1, ProtoWriter().varintField(1, 1L).toByteArray())
            .toByteArray()
        val signerInfo = ProtoWriter()
            .bytesField(1, pubKeyAny)
            .bytesField(2, modeInfo)
            .varintField(3, sequence)
            .toByteArray()
        val fee = ProtoWriter()
            .bytesField(1, coin(chain.denom, BigInteger.valueOf(feeBaseUnits)))
            .varintField(2, gasLimit)
            .toByteArray()
        return ProtoWriter()
            .bytesField(1, signerInfo)
            .bytesField(2, fee)
            .toByteArray()
    }

    /** cosmos.base.v1beta1.Coin: 1 = denom, 2 = amount (decimal string). */
    private fun coin(denom: String, amount: BigInteger): ByteArray =
        ProtoWriter().stringField(1, denom).stringField(2, amount.toString()).toByteArray()

    /** google.protobuf.Any: 1 = type_url, 2 = value. */
    private fun any(typeUrl: String, value: ByteArray): ByteArray =
        ProtoWriter().stringField(1, typeUrl).bytesField(2, value).toByteArray()

    private fun requireDelegatorMatchesKey(
        chain: CosmosChain,
        delegator: String,
        compressedPub: ByteArray,
        uncompressedPub: ByteArray,
    ) {
        val payload = CosmosAddress.payload(delegator)
            ?: throw CosmosStakeException(
                "That isn't a valid ${chain.name} account address. Check the account and try again.",
            )
        val expected = if (chain.kind == "INJ") {
            // ethsecp256k1: last 20 bytes of keccak256 of
            // the uncompressed key without its 0x04 prefix
            // (KeyEngine.injectiveAddress's scheme).
            KeyEngine.keccak256(uncompressedPub.copyOfRange(1, 65)).copyOfRange(12, 32)
        } else {
            // HASH160 of the compressed key, via the one
            // compression+hash implementation the address
            // paths already use.
            KeyEngine.hash160OfUncompressed(uncompressedPub)
        }
        check(compressedPub.size == 33) { "expected a 33-byte compressed public key" }
        if (!payload.contentEquals(expected)) {
            throw CosmosStakeException(
                "That account doesn't match this wallet's key. Nothing was signed.",
            )
        }
    }

    private fun privateKeyScalar(
        privateKey: ByteArray,
    ): Pair<ECDomainParameters, BigInteger> {
        if (privateKey.size != 32) {
            throw CosmosStakeException("Couldn't use this wallet's key. Nothing was signed.")
        }
        val params = SECNamedCurves.getByName("secp256k1")
        val domain = ECDomainParameters(params.curve, params.g, params.n, params.h)
        val d = BigInteger(1, privateKey)
        if (d.signum() <= 0 || d >= domain.n) {
            throw CosmosStakeException("Couldn't use this wallet's key. Nothing was signed.")
        }
        return domain to d
    }

    /** Deterministic (RFC 6979), low-S, 64-byte r‖s over a 32-byte [digest]. */
    private fun signDigest(
        domain: ECDomainParameters,
        d: BigInteger,
        digest: ByteArray,
    ): ByteArray {
        val signer = ECDSASigner(HMacDSAKCalculator(SHA256Digest()))
        signer.init(true, ECPrivateKeyParameters(d, domain))
        val (r, sRaw) = signer.generateSignature(digest)
        val s = if (sRaw > domain.n.shiftRight(1)) domain.n - sRaw else sRaw
        return fixed32(r) + fixed32(s)
    }

    private fun verifyDigest(
        domain: ECDomainParameters,
        publicPoint: org.bouncycastle.math.ec.ECPoint,
        digest: ByteArray,
        signature: ByteArray,
    ): Boolean {
        if (signature.size != 64) return false
        val r = BigInteger(1, signature.copyOfRange(0, 32))
        val s = BigInteger(1, signature.copyOfRange(32, 64))
        val verifier = ECDSASigner()
        verifier.init(false, ECPublicKeyParameters(publicPoint, domain))
        return verifier.verifySignature(digest, r, s)
    }

    private fun fixed32(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        val out = ByteArray(32)
        val srcPos = maxOf(0, raw.size - 32)
        val length = minOf(raw.size, 32)
        System.arraycopy(raw, srcPos, out, 32 - length, length)
        return out
    }
}

/**
 * Minimal protobuf wire writer — only the two wire types
 * Cosmos transactions use here (varint, length-delimited).
 * Field order is the caller's; every message above writes
 * fields in ascending order, the canonical form.
 */
internal class ProtoWriter {
    private val out = java.io.ByteArrayOutputStream()

    fun varintField(field: Int, value: Long): ProtoWriter {
        writeVarint(((field.toLong() shl 3) or 0L))
        writeVarint(value)
        return this
    }

    fun bytesField(field: Int, data: ByteArray): ProtoWriter {
        writeVarint(((field.toLong() shl 3) or 2L))
        writeVarint(data.size.toLong())
        out.write(data)
        return this
    }

    fun stringField(field: Int, value: String): ProtoWriter =
        bytesField(field, value.toByteArray(Charsets.UTF_8))

    fun toByteArray(): ByteArray = out.toByteArray()

    private fun writeVarint(value: Long) {
        var v = value
        while (true) {
            val b = (v and 0x7FL).toInt()
            v = v ushr 7
            if (v == 0L) {
                out.write(b)
                return
            }
            out.write(b or 0x80)
        }
    }
}

/*
 * INTEGRATION HOOKS (shared UI/ViewModel — deliberately
 * NOT edited in this scope; the parent wires these):
 *
 * 1. WalletViewModel.cosmosStakePrepare(kind, request):
 *    mirror cosmosPrepare exactly — requireSignable(
 *    "stake") FIRST, requireStepUp priced at the action
 *    amount (delegate/undelegate/redelegate) or the
 *    claimable total (claim), StepUpValue.Unpriceable
 *    when the chain has no spot; then fresh reads via
 *    app.cosmosServiceByKind[kind]: account(address),
 *    balanceBaseUnits(address), and for undelegate/
 *    redelegate the bonded figure from delegations(
 *    address) at the source validator; then
 *    Dispatchers.Default {
 *      CosmosStaking.signWithSeed(secrets().seedMaterial(),
 *        _accountIndex.value, chain, address, request,
 *        account.accountNumber, account.sequence,
 *        balance, bonded) }
 *    Return (feeBaseUnits, gasLimit, signedTxBase64,
 *    txHash) for the review screen. A CosmosStakeException
 *    message is already plain copy — render it as-is.
 * 2. Broadcast: CosmosService.broadcast(signedTxBase64)
 *    unchanged (BROADCAST_MODE_SYNC, transport-only
 *    failover, node rejection thrown). On throw, render
 *    CosmosStakingErrors.plain(chain, e.message) as the
 *    primary line. Journal: delegate/undelegate/
 *    redelegate are NOT sends/disposals and claim is
 *    reward income — the accounting event shape needs
 *    the parent's decision before wiring; do not reuse
 *    PendingCosmosJournal/JournalEvents.send for these.
 * 3. Confirmation: cosmosConfirmations(kind, txHash)
 *    unchanged, or CosmosService.awaitTxStatus(txHash)
 *    for a settle loop; then refreshNonEvm() +
 *    loadCosmosStaking() so Positions re-reads.
 * 4. Validator picker: CosmosService.validators()
 *    (bonded only, moniker + commission + tokens for
 *    ordering — no preselection, the SolanaStake house
 *    rule). Claim list: CosmosService.
 *    rewardsByValidator(address); pass its validator
 *    addresses (≤ CosmosStakingPolicy.MAX_CLAIM_
 *    VALIDATORS per tx) to CosmosStakeRequest.
 *    claimRewards. Unbonding state:
 *    CosmosService.unbondingDelegations(address).
 * 5. Entry points: Positions CosmosStakingSection rows
 *    (delegate / claim) and per-delegation rows
 *    (undelegate / redelegate); review screen shows
 *    action, validator, amount, fee (plan.feeBaseUnits)
 *    and the unbonding-period warning for undelegate
 *    (funds locked ~21 days on Hub-class chains — read
 *    per chain before wording it as a number), swipe-
 *    to-confirm only fully gated + tap alternative, per
 *    the standing rule. Unsupported kinds (RUNE/CACAO/
 *    NOBLE) show no action affordance; the policy
 *    refusal is the backstop, not the UI.
 */
