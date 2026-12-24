package com.bawa.wallet.swap

/**
 * B18 — bundled per-chain contract policy for the swap integration
 * (the upstream `Contracts{targets, spenders}` frame, enforced
 * centrally and mandatorily in [SwapService.validateQuote]).
 *
 * - targets  = contracts a swap transaction may CALL.
 * - spenders = contracts that may be APPROVED to spend the user's
 *   tokens. The two are validated independently — neither is ever
 *   derived from the other (Upstream keeps them as separate lists for the
 *   same reason; some routers are targets but must never be spenders).
 *
 * Contents are evidence-based, not remembered: on 1 Dec 2026, live
 * LI.FI quotes were fetched for all six v1 chains (Base, Ethereum,
 * Polygon, Arbitrum, Optimism, BNB Chain — ETH→USDC both directions) and EVERY
 * quote's transactionRequest.to and estimate.approvalAddress was the
 * LI.FI Diamond — LI.FI executes through its Diamond and calls the
 * DEX routers internally. The policy is therefore Diamond-only. If
 * LI.FI ever returns a different target or spender, the quote is
 * refused and the refusal names the address: the policy is updated
 * deliberately, from evidence, never silently widened at runtime.
 *
 * CMP-02 (11 Dec 2026): KyberSwap joins as a second source
 * behind this same policy. Its router
 * (0x6131B5fae19EA4f9D964eAc0408E4408b66337b5) is admitted
 * as BOTH target and spender ONLY on the chains in
 * [KYBER_EVIDENCED_CHAINS] — exactly the chains where a
 * live keyless route named that router on 11 Dec 2026
 * (build outcome per chain in the record:
 * bugfix-ui/fragments/kyber-integration.md). Approvals to
 * it are exact-amount by the existing executor default,
 * never unlimited. A chain with Kyber evidence but no
 * LI.FI evidence admits the Kyber router alone; the
 * Diamond stays refused there, and vice versa.
 * (DL-206 note: BY_CHAIN below also applies this Diamond policy to
 * Avalanche, Scroll and Mantle; unlike Linea — see its note in the
 * map — no per-chain evidence for those three is recorded in this
 * file.)
 * (Bitget's BKRegistry was checked as an alternative source and is
 * not client-usable — on-chain, inside their own aggregator only;
 * deep research 1 Dec 2026.)
 *
 * Unknown chain → empty policy → everything refused (fail closed).
 */
object SpenderPolicy {

    data class Contracts(
        val targets: Set<String>,
        val spenders: Set<String>,
        val names: Map<String, String>,
    )

    sealed interface Result {
        data object Allowed : Result
        data class Refused(val reason: String) : Result
    }

    /**
     * Chains where KyberSwap's router is evidenced (live
     * route naming it, 11 Dec 2026). Must stay in
     * lockstep with KyberClient.CHAIN_SLUGS — the client
     * never queries a chain this policy would refuse, and
     * this policy never admits the router where the
     * client has no evidence. Pinned by test.
     */
    val KYBER_EVIDENCED_CHAINS: Set<Long> = setOf(
        8453L,
        1L, 10L, 56L, 130L, 137L, 143L, 146L, 999L, 4663L, 5042L, 9745L, 42161L, 43114L, 59144L,
    )

    private val kyberRouter = KyberClient.ROUTER.lowercase()

    /** The LI.FI Diamond per chain, where evidenced. */
    private val DIAMOND_BY_CHAIN: Map<Long, String> =
        listOf(1L, 8453L, 42161L, 10L, 137L, 56L, 43114L, 534352L, 5000L)
            .associateWith { SwapService.LIFI_DIAMOND.lowercase() } + mapOf(
            // B25 (2 Dec 2026): Linea's LI.FI Diamond sits at a different
            // address — verified three ways: a live LI.FI quote for Linea
            // returned it as both target and approval address, LI.FI's
            // official contract-address table lists it as Linea's Diamond,
            // and Lineascan labels it "LI.FI: LiFi Diamond". zkSync Era
            // and Gnosis returned no LI.FI quote in the same check and
            // stay OUT of the Diamond policy — swaps there fail closed
            // for LI.FI until evidence exists (Kyber admission there
            // stands or falls on its own evidence above).
            59144L to "0xde1e598b81620773454588b85d6b5d4eec32573e",
        )

    /**
     * Executable-autoroutes (19 Dec 2026): Relay depository
     * per built-in chain from GET api.relay.link/chains
     * (depositEnabled=true for every built-in; Mantle/Linea
     * carry the alternate depository). Admitted as target
     * AND spender only behind RelayClient's sealed deposit
     * decode + orderData binding — this list alone never
     * authorises a call.
     */
    val RELAY_DEPOSITORY_BY_CHAIN: Map<Long, String> =
        listOf(
            1L, 10L, 56L, 130L, 137L, 143L, 146L, 999L, 4663L,
            5042L, 9745L, 8453L, 42161L, 43114L, 534352L,
        ).associateWith { RelayClient.DEPOSITORY } + mapOf(
            5000L to "0x59916da825d2d2ec1bf878d71c88826f6633ecca",
            59144L to "0x59916da825d2d2ec1bf878d71c88826f6633ecca",
        )

    /**
     * gas.zip deposit contract per ORIGIN chain, only where
     * a live ~$5 native quote named it (19 Dec 2026 matrix:
     * Ethereum/Optimism/BNB/Unichain/Sonic/Base/Arbitrum/
     * Avalanche standard, Linea alternate). Polygon/Monad/
     * HyperEVM/Robinhood/Mantle/Scroll answered source
     * disabled and stay refused. Target only — gas.zip
     * never receives an approval (native deposit).
     */
    val GASZIP_DEPOSIT_BY_CHAIN: Map<Long, String> =
        listOf(1L, 10L, 56L, 130L, 146L, 8453L, 42161L, 43114L)
            .associateWith { GasZipClient.DEPOSIT_CONTRACT } + mapOf(
            59144L to "0xa60768b03eb14d940f6c9a8553329b7f9037c91b",
        )

    private val BY_CHAIN: Map<Long, Contracts> =
        (DIAMOND_BY_CHAIN.keys + KYBER_EVIDENCED_CHAINS +
            RELAY_DEPOSITORY_BY_CHAIN.keys +
            GASZIP_DEPOSIT_BY_CHAIN.keys).associateWith { chainId ->
            val admitted = buildMap {
                DIAMOND_BY_CHAIN[chainId]?.let { put(it, "LI.FI Diamond") }
                if (chainId in KYBER_EVIDENCED_CHAINS) {
                    put(kyberRouter, "KyberSwap Router")
                }
                RELAY_DEPOSITORY_BY_CHAIN[chainId]?.let {
                    put(it.lowercase(), "Relay Depository")
                }
            }
            val targets = admitted.keys +
                listOfNotNull(GASZIP_DEPOSIT_BY_CHAIN[chainId]?.lowercase())
            Contracts(
                targets = targets,
                spenders = admitted.keys,
                names = admitted + listOfNotNull(
                    GASZIP_DEPOSIT_BY_CHAIN[chainId]?.let {
                        it.lowercase() to "gas.zip Deposit"
                    },
                ).toMap(),
            )
        }

    fun forChain(chainId: Long): Contracts =
        BY_CHAIN[chainId] ?: Contracts(emptySet(), emptySet(), emptyMap())

    /** Display name for a bundled contract, or null when unknown. */
    fun nameFor(chainId: Long, address: String?): String? =
        address?.let { forChain(chainId).names[it.lowercase()] }

    fun isKnownSpender(chainId: Long, address: String?): Boolean =
        address != null && address.lowercase() in forChain(chainId).spenders

    /**
     * Validates the call target and the approval spender
     * independently against the chain's policy.
     */
    fun check(chainId: Long, txTo: String, approvalAddress: String?): Result {
        val policy = forChain(chainId)
        if (txTo.lowercase() !in policy.targets) {
            return Result.Refused(
                "Swap target $txTo is not in the contract policy for chain $chainId — refused. " +
                    "Known targets: ${policy.targets.joinToString().ifEmpty { "(none)" }}",
            )
        }
        if (approvalAddress != null && approvalAddress.lowercase() !in policy.spenders) {
            return Result.Refused(
                "Approval spender $approvalAddress is not a known spender for chain $chainId — refused.",
            )
        }
        return Result.Allowed
    }
}
