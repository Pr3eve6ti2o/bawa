package com.bawa.wallet.nonevm

import com.bawa.wallet.nonevm.TonCells.addressHashOrNull
import com.bawa.wallet.nonevm.TonCells.coins
import com.bawa.wallet.swap.StonFiClient
import java.math.BigInteger

/**
 * Executable-autoroutes: STON.fi swap plan construction
 * and signed-message decode-back verification.
 *
 * Payload layouts (STON.fi/Tact docs, live simulate
 * evidence 19 Dec 2026):
 *  - v1 swap forward payload op 0x25938561:
 *    askJettonWallet, minAsk coins, receiver, referral
 *    maybe-bit (0 = none; this wallet sets no referral).
 *  - v2 swap op 0x6664de2a: otherWallet, refund,
 *    excesses, deadline u64, ref additional-data
 *    (minOut, receiver, fwdGas 0, custom maybe 0,
 *    refundFwdGas 0, refund maybe 0, refFee u16 0,
 *    referral addr_none).
 *  - Jetton offer: TEP-74 transfer op 0x0f8a7ea5 from
 *    the user's offer wallet to the router, response =
 *    owner, custom maybe 0, forwardTon = simulate forward
 *    gas, forward payload Either ref = swap body.
 *  - TON offer, pTON v1: plain jetton-transfer body to
 *    the router's pTON wallet, destination = router,
 *    value = offer + forward gas.
 *  - TON offer, pTON v2: proxy transfer op 0x01f3835d
 *    (queryId, tonAmount, refund, forwardPayload maybe
 *    ref) to the router's pTON wallet, value = offer +
 *    forward gas + 0.01 TON pTON gas constant.
 *  - Jetton offer attached TON = gas budget when stated,
 *    else forward + estimated + buffer, capped.
 *
 * The signed external message is parsed back and its
 * single internal message must prove destination, value,
 * bounce flag and every body field above. Anything else
 * throws before broadcast.
 */
object TonStonSwap {

    const val OP_JETTON_TRANSFER = 0x0f8a7ea5L
    const val OP_SWAP_V1 = 0x25938561L
    const val OP_SWAP_V2 = 0x6664de2aL
    const val OP_PTON_TRANSFER_V2 = 0x01f3835dL
    val PTON_V2_GAS_NANO: BigInteger = BigInteger("10000000")

    data class Plan(
        /** Internal message destination (user offer wallet
         *  or router pTON wallet). */
        val destAddress: String,
        /** TON attached to the internal message (nano). */
        val attachedNano: BigInteger,
        /** Locally built body cell. */
        val body: TonBoc.Cell,
        val queryId: Long,
        val deadlineSec: Long,
        val forwardGasNano: BigInteger,
    ) {
        val bodyBocBase64: String get() = TonCells.bocBase64(body)
    }

    /**
     * Builds the sealed plan. [offerIsNative] / [askIsNative]
     * select pTON legs; [userOfferWallet] is required for
     * jetton offers (fresh tonapi read, never simulated).
     * [verifiedAskWallet] is the independently read router
     * ask wallet (tonapi) and must equal the simulation's.
     */
    fun buildPlan(
        quote: StonFiClient.Quote,
        ownerAddress: String,
        offerIsNative: Boolean,
        askIsNative: Boolean,
        userOfferWallet: String?,
        verifiedAskWallet: String?,
        queryId: Long,
        nowSec: Long,
    ): Plan {
        require(quote.executable) {
            quote.cross.limitation ?: "STON.fi route is not executable"
        }
        require(TonCells.addressHash(ownerAddress) != null) {
            "invalid TON owner address"
        }
        require(queryId > 0) { "STON.fi query id must be positive" }
        val minAsk = quote.cross.toAmountMin
            ?: throw IllegalArgumentException("STON.fi quote has no minimum")
        val forwardGas = quote.forwardGasNano
            ?: throw IllegalArgumentException("STON.fi quote has no forward gas")
        val askWallet = quote.askJettonWallet
            ?: throw IllegalArgumentException("STON.fi quote has no ask wallet")
        // Independent ask-wallet proof: tonapi's router
        // jetton wallet must be the simulation's. For a
        // native ask the ask wallet is the router pTON
        // wallet, which the simulation states twice.
        if (askIsNative) {
            require(
                quote.ptonWalletAddress != null &&
                    TonCells.sameAddress(askWallet, quote.ptonWalletAddress),
            ) { "STON.fi ask wallet is not the router pTON wallet" }
        } else {
            require(
                verifiedAskWallet != null &&
                    TonCells.sameAddress(askWallet, verifiedAskWallet),
            ) { "STON.fi ask wallet could not be verified" }
        }
        val deadline = nowSec + 600
        val swapBody = when (quote.routerMajor) {
            1 -> TonCells.Builder()
                .uint(OP_SWAP_V1, 32)
                .address(askWallet)
                .coins(minAsk)
                .address(ownerAddress)
                .bit(false) // no referral
                .build()
            2 -> {
                val additional = TonCells.Builder()
                    .coins(minAsk)
                    .address(ownerAddress)
                    .coins(BigInteger.ZERO) // custom payload fwd gas
                    .bit(false) // no custom payload
                    .coins(BigInteger.ZERO) // refund fwd gas
                    .bit(false) // no refund payload
                    .uint(0, 16) // referral fee bps: none
                    .addressNone() // referral: none
                    .build()
                TonCells.Builder()
                    .uint(OP_SWAP_V2, 32)
                    .address(askWallet)
                    .address(ownerAddress) // refund
                    .address(ownerAddress) // excesses
                    .uint(deadline, 64)
                    .ref(additional)
                    .build()
            }
            else -> throw IllegalArgumentException(
                "STON.fi router version is not executable",
            )
        }
        val offerAmount = quote.cross.fromAmount
        return if (offerIsNative) {
            val ptonWallet = quote.ptonWalletAddress
                ?: throw IllegalArgumentException(
                    "STON.fi quote has no pTON wallet",
                )
            when (quote.routerMajor) {
                1 -> Plan(
                    destAddress = ptonWallet,
                    attachedNano = offerAmount + forwardGas,
                    body = jettonTransferBody(
                        queryId, offerAmount, quote.routerAddress,
                        ownerAddress, forwardGas, swapBody,
                    ),
                    queryId = queryId,
                    deadlineSec = deadline,
                    forwardGasNano = forwardGas,
                )
                2 -> Plan(
                    destAddress = ptonWallet,
                    attachedNano = offerAmount + forwardGas + PTON_V2_GAS_NANO,
                    body = TonCells.Builder()
                        .uint(OP_PTON_TRANSFER_V2, 32)
                        .uint(queryId, 64)
                        .coins(offerAmount)
                        .address(ownerAddress) // refund
                        .maybeRef(swapBody)
                        .build(),
                    queryId = queryId,
                    deadlineSec = deadline,
                    forwardGasNano = forwardGas,
                )
                else -> throw IllegalArgumentException(
                    "STON.fi router version is not executable",
                )
            }
        } else {
            val offerWallet = userOfferWallet
                ?: throw IllegalArgumentException(
                    "Jetton wallet couldn't be verified. Refresh and try again.",
                )
            require(TonCells.addressHash(offerWallet) != null) {
                "invalid Jetton wallet address"
            }
            val attached = quote.gasBudgetNano
                ?: (forwardGas + (quote.estimatedGasNano
                    ?: BigInteger("60000000")) + BigInteger("20000000"))
            require(attached <= StonFiClient.MAX_GAS_BUDGET_NANO) {
                "STON.fi gas figure can't be verified"
            }
            require(attached > forwardGas) {
                "STON.fi attached TON does not cover forward gas"
            }
            Plan(
                destAddress = offerWallet,
                attachedNano = attached,
                body = jettonTransferBody(
                    queryId, offerAmount, quote.routerAddress,
                    ownerAddress, forwardGas, swapBody,
                ),
                queryId = queryId,
                deadlineSec = deadline,
                forwardGasNano = forwardGas,
            )
        }
    }

    private fun jettonTransferBody(
        queryId: Long,
        amount: BigInteger,
        destinationOwner: String,
        responseOwner: String,
        forwardTon: BigInteger,
        forwardPayload: TonBoc.Cell,
    ): TonBoc.Cell = TonCells.Builder()
        .uint(OP_JETTON_TRANSFER, 32)
        .uint(queryId, 64)
        .coins(amount)
        .address(destinationOwner)
        .address(responseOwner)
        .bit(false) // no custom payload
        .coins(forwardTon)
        .bit(true) // forward payload Either: ref
        .ref(forwardPayload)
        .build()

    /**
     * Decode-back proof of a signed external message
     * against [plan] + quote terms. Wallet v4/v5 body
     * layouts differ, so instead of assuming one, the
     * internal message is located structurally: exactly
     * one cell in the tree must parse as the planned
     * internal message (bounceable, dest, value, body
     * hash), and the external destination must be owner.
     * The body hash equality binds every payload field;
     * [verifyBody] additionally decodes the body fields
     * so a hash-only match is never the sole evidence in
     * tests.
     */
    fun verifySigned(
        bocBase64: String,
        ownerAddress: String,
        plan: Plan,
    ) {
        val root = TonBoc.parseRoot(bocBase64)
        val reader = root.reader()
        require(reader.uint(2) == 2L) { "TON message is not external-in" }
        require(reader.uint(2) == 0L) { "TON external source is not addr_none" }
        val destHash = reader.addressHashOrNull()
            ?: throw IllegalArgumentException("TON destination missing")
        val ownerHash = TonCells.addressHash(ownerAddress)
            ?: throw IllegalArgumentException("invalid TON owner address")
        require(destHash.contentEquals(ownerHash)) {
            "TON message destination is not our wallet address"
        }
        val cells = ArrayList<TonBoc.Cell>()
        fun walk(cell: TonBoc.Cell) {
            cells += cell
            cell.refs.forEach(::walk)
        }
        walk(root)
        val matches = cells.count { cell ->
            runCatching { internalMessageMatches(cell, plan) }
                .getOrDefault(false)
        }
        require(matches == 1) {
            "TON signed message does not carry exactly the planned swap"
        }
    }

    /** Internal message: ihr_disabled, bounce, bounced,
     *  src addr_none, dest, value coins, extra flags,
     *  fwd fee, created lt/at, init maybe, body either. */
    private fun internalMessageMatches(
        cell: TonBoc.Cell,
        plan: Plan,
    ): Boolean {
        val reader = cell.reader()
        if (reader.uint(1) != 0L) return false // int_msg_info
        reader.bit() // ihr_disabled
        if (!reader.bit()) return false // bounce must be set
        if (reader.bit()) return false // bounced must be clear
        if (reader.addressHashOrNull() != null) return false // src none
        val dest = reader.addressHashOrNull() ?: return false
        val plannedDest = TonCells.addressHash(plan.destAddress)
            ?: return false
        if (!dest.contentEquals(plannedDest)) return false
        if (reader.coins() != plan.attachedNano) return false
        // extra currencies dict: empty bit
        if (reader.bit()) return false
        reader.coins() // ihr fee
        reader.coins() // fwd fee
        reader.uint(64) // created lt
        reader.uint(32) // created at
        // state-init maybe
        if (reader.bit()) {
            if (reader.bit()) {
                if (cell.refs.isEmpty()) return false
            }
            return false // swap internal message carries no init
        }
        // body Either: inline (0) or ref (1)
        val bodyCell = if (reader.bit()) {
            cell.refs.lastOrNull() ?: return false
        } else {
            // Inline body: remaining bits + refs are the body.
            TonBoc.Cell(
                cell.bits.copyOfRange(reader.pos, cell.bits.size),
                cell.refs,
            )
        }
        return bodyCell.hash().contentEquals(plan.body.hash())
    }

    /**
     * Field-level decode of a swap body cell (the plan
     * body or a parsed-back one). Throws on any deviation
     * from the reviewed terms.
     */
    fun verifyBody(
        body: TonBoc.Cell,
        quote: StonFiClient.Quote,
        ownerAddress: String,
        offerIsNative: Boolean,
        queryId: Long,
        deadlineSec: Long,
    ) {
        val ownerHash = TonCells.addressHash(ownerAddress)
            ?: throw IllegalArgumentException("invalid TON owner address")
        val minAsk = quote.cross.toAmountMin
            ?: throw IllegalArgumentException("STON.fi quote has no minimum")
        val askHash = quote.askJettonWallet?.let {
            TonCells.addressHash(it)
        } ?: throw IllegalArgumentException("STON.fi quote has no ask wallet")
        val reader = body.reader()
        val swapCell: TonBoc.Cell = when (val op = reader.uint(32)) {
            OP_JETTON_TRANSFER -> {
                require(reader.uint(64) == queryId) { "swap query id mismatch" }
                require(reader.coins() == quote.cross.fromAmount) {
                    "swap offer amount mismatch"
                }
                val dest = reader.addressHashOrNull()
                val routerHash = TonCells.addressHash(quote.routerAddress)
                require(dest != null && routerHash != null &&
                    dest.contentEquals(routerHash)) {
                    "swap destination is not the router"
                }
                val response = reader.addressHashOrNull()
                require(response != null && response.contentEquals(ownerHash)) {
                    "swap response address is not the owner"
                }
                require(!reader.bit()) { "swap custom payload present" }
                require(reader.coins() == quote.forwardGasNano) {
                    "swap forward gas mismatch"
                }
                require(reader.bit()) { "swap forward payload must be a ref" }
                require(reader.remaining == 0) { "swap body trailing bits" }
                body.refs.singleOrNull()
                    ?: throw IllegalArgumentException("swap payload ref missing")
            }
            OP_PTON_TRANSFER_V2 -> {
                require(offerIsNative) { "pTON transfer for jetton offer" }
                require(reader.uint(64) == queryId) { "swap query id mismatch" }
                require(reader.coins() == quote.cross.fromAmount) {
                    "swap offer amount mismatch"
                }
                val refund = reader.addressHashOrNull()
                require(refund != null && refund.contentEquals(ownerHash)) {
                    "swap refund address is not the owner"
                }
                require(reader.bit()) { "swap forward payload missing" }
                require(reader.remaining == 0) { "swap body trailing bits" }
                body.refs.singleOrNull()
                    ?: throw IllegalArgumentException("swap payload ref missing")
            }
            else -> throw IllegalArgumentException(
                "swap body op ${op.toString(16)} refused",
            )
        }
        val swap = swapCell.reader()
        when (val op = swap.uint(32)) {
            OP_SWAP_V1 -> {
                require(quote.routerMajor == 1) { "swap v1 body for v2 router" }
                val ask = swap.addressHashOrNull()
                require(ask != null && ask.contentEquals(askHash)) {
                    "swap ask wallet mismatch"
                }
                require(swap.coins() == minAsk) { "swap minimum mismatch" }
                val receiver = swap.addressHashOrNull()
                require(receiver != null && receiver.contentEquals(ownerHash)) {
                    "swap receiver is not the owner"
                }
                require(!swap.bit()) { "swap referral present" }
                require(swap.remaining == 0 && swapCell.refs.isEmpty()) {
                    "swap payload trailing data"
                }
            }
            OP_SWAP_V2 -> {
                require(quote.routerMajor == 2) { "swap v2 body for v1 router" }
                val ask = swap.addressHashOrNull()
                require(ask != null && ask.contentEquals(askHash)) {
                    "swap ask wallet mismatch"
                }
                val refund = swap.addressHashOrNull()
                require(refund != null && refund.contentEquals(ownerHash)) {
                    "swap refund is not the owner"
                }
                val excesses = swap.addressHashOrNull()
                require(excesses != null && excesses.contentEquals(ownerHash)) {
                    "swap excesses is not the owner"
                }
                require(swap.uint(64) == deadlineSec) {
                    "swap deadline mismatch"
                }
                require(swap.remaining == 0) { "swap payload trailing bits" }
                val additional = swapCell.refs.singleOrNull()
                    ?: throw IllegalArgumentException(
                        "swap additional data missing",
                    )
                val add = additional.reader()
                require(add.coins() == minAsk) { "swap minimum mismatch" }
                val receiver = add.addressHashOrNull()
                require(receiver != null && receiver.contentEquals(ownerHash)) {
                    "swap receiver is not the owner"
                }
                require(add.coins() == BigInteger.ZERO) {
                    "swap custom forward gas present"
                }
                require(!add.bit()) { "swap custom payload present" }
                require(add.coins() == BigInteger.ZERO) {
                    "swap refund forward gas present"
                }
                require(!add.bit()) { "swap refund payload present" }
                require(add.uint(16) == 0L) { "swap referral fee present" }
                require(add.addressHashOrNull() == null) {
                    "swap referral present"
                }
                require(add.remaining == 0 && additional.refs.isEmpty()) {
                    "swap additional data trailing data"
                }
            }
            else -> throw IllegalArgumentException(
                "swap payload op ${op.toString(16)} refused",
            )
        }
    }
}
