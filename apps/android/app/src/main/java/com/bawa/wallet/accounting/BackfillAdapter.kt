package com.bawa.wallet.accounting

import com.bawa.wallet.data.HistoryEntity
import java.math.BigInteger

/**
 * The backfill adapter (design §7.3): converts the held Blockscout history
 * corpus for one (account, chain) into accounting events. Pure — rows in,
 * events out — so the recorded history shapes are unit-testable without a
 * database or a network.
 *
 * Classification follows the design exactly:
 *  - an inbound transfer from an unknown sender is an ACQUIRE at UNKNOWN
 *    basis (decision Q4 — an external deposit's cost is unknowable; the
 *    ESTIMATED price is attached later by the pricing pass, §4.2);
 *  - an outbound transfer is a DISPOSE;
 *  - a transaction with exactly one outbound asset and one inbound asset is
 *    an INFERRED swap pair (§2.5) — the acquisition leg is left unpriced so
 *    the pairing pass can give both legs the single shared figure;
 *  - flows to/from the wallet's own derived addresses (exact address match
 *    only — never the G14/G18 lookalike heuristics, §5.2) are own-account
 *    transfers, not disposals/acquisitions;
 *  - a transaction whose only effect is a fee (approval, failed send, NFT
 *    transfer, contract call) is a FEE_ONLY event (§2.6);
 *  - a zero-value inbound notification (the poisoning shape) moves nothing
 *    and creates no lot (§5.4); a nonzero inbound from an untracked token
 *    creates an UNKNOWN-basis lot (§5.4).
 *
 * Prices are NOT attached here (all value legs start unpriced/UNKNOWN);
 * AccountingService's pricing pass attaches ESTIMATED prices from daily
 * candles. The fee a transaction actually paid is attached from the corpus's
 * feeWei when — and only when — this account sent the transaction.
 */
object BackfillAdapter {

    private data class Flow(
        val assetKey: String,
        val amountRaw: BigInteger,
        val counterparty: String?,
        val outgoing: Boolean,
    )

    fun eventsForAccount(
        rows: List<HistoryEntity>,
        account: String,
        chainId: Long,
        ownAddresses: Set<String>,
    ): List<AccountingEvent> {
        val acct = account.lowercase()
        val own = ownAddresses.map { it.lowercase() }.toSet()
        val nativeKey = AssetKeys.evm(chainId, null)
        val out = mutableListOf<AccountingEvent>()

        for ((hash, txRows) in rows.groupBy { it.hash.lowercase() }) {
            out += eventsForTx(txRows, acct, own, chainId, nativeKey, hash)
        }
        return out
    }

    private fun eventsForTx(
        rows: List<HistoryEntity>,
        acct: String,
        own: Set<String>,
        chainId: Long,
        nativeKey: String,
        hash: String,
    ): List<AccountingEvent> {
        val txRow = rows.firstOrNull { it.kind == "TX" }
        // AUD-050: rows may carry no timestamp (the source gave
        // none). A transaction NO row dates cannot be journaled
        // honestly — stamping it at an invented instant (the old
        // ?: 0L) would misdate every lot it opens and sort it as
        // the account's oldest activity, the epoch fabrication
        // one layer down. It contributes no events for now; the
        // corpus rows stay, so a later refresh that dates it
        // lets a later backfill pick it up.
        val ts = txRow?.timestampMillis
            ?: rows.mapNotNull { it.timestampMillis }.minOrNull()
            ?: return emptyList()

        fun event(
            kind: EventKind,
            assetKey: String,
            amount: BigInteger,
            provenance: Provenance,
            fee: Triple<String, BigInteger, java.math.BigDecimal?>? = null,
        ) = AccountingEvent(
            account = acct,
            family = Family.EVM,
            chainId = chainId,
            txHash = hash,
            legIndex = 0,
            timestampMillis = ts,
            kind = kind,
            assetKey = assetKey,
            amountRaw = amount,
            unitPriceUsd = null,
            priceTier = PriceTier.UNKNOWN,
            provenance = provenance,
            feeAssetKey = fee?.first,
            feeAmountRaw = fee?.second,
            feeUsd = fee?.third,
        )

        // The fee is ours only when this account sent the transaction
        // (feeWei on an inbound transfer was paid by the sender, not us).
        val feeWei = txRow
            ?.takeIf { it.fromAddr.lowercase() == acct }
            ?.feeWei?.let { runCatching { BigInteger(it) }.getOrNull() }
            ?.takeIf { it.signum() > 0 }
        val fee = feeWei?.let { Triple(nativeKey, it, null as java.math.BigDecimal?) }

        // A failed transaction moved nothing but its fee (§2.6).
        // JOB5-WAVE1A (F-01): "failed" is the house taxonomy's
        // mined-and-failed predicate (RevertedFeePolicy) — a
        // pending transaction has not moved nothing, it has not
        // mined yet, so its value flows convert normally; a
        // blank or differently cased "ok" is a success.
        if (txRow != null &&
            com.bawa.wallet.history.RevertedFeePolicy.isMinedAndFailed(txRow.status)
        ) {
            return if (fee != null) {
                AccountingEvents.assignLegIndexes(
                    listOf(event(EventKind.FEE_ONLY, nativeKey, fee.second, Provenance.BACKFILL, fee))
                )
            } else emptyList()
        }

        val flows = mutableListOf<Flow>()
        if (txRow != null) {
            val value = runCatching { BigInteger(txRow.valueRaw) }.getOrNull() ?: BigInteger.ZERO
            if (value.signum() > 0) {
                val from = txRow.fromAddr.lowercase()
                val to = txRow.toAddr?.lowercase()
                when {
                    from == acct && to == acct -> Unit // self-transfer: no basis movement (§2.4)
                    from == acct -> flows.add(Flow(nativeKey, value, to, outgoing = true))
                    to == acct -> flows.add(Flow(nativeKey, value, from, outgoing = false))
                }
            }
        }
        for (row in rows) {
            if (row.kind != "TOKEN_TRANSFER") continue
            val contract = row.tokenContract?.lowercase()?.takeIf { it.isNotBlank() } ?: continue
            val value = runCatching { BigInteger(row.valueRaw) }.getOrNull() ?: BigInteger.ZERO
            if (value.signum() <= 0) continue // §5.4: zero-value spam moves nothing.
            val from = row.fromAddr.lowercase()
            val to = row.toAddr?.lowercase()
            when {
                from == acct && to == acct -> Unit // self transfer of a token: no movement of basis
                from == acct -> flows.add(Flow(AssetKeys.evm(chainId, contract), value, to, outgoing = true))
                to == acct -> flows.add(Flow(AssetKeys.evm(chainId, contract), value, from, outgoing = false))
            }
        }

        if (flows.isEmpty()) {
            // Approvals, NFT transfers, plain contract calls, self-transfers:
            // the fee is the only accounting effect (§2.4/§2.6).
            return if (fee != null) {
                AccountingEvents.assignLegIndexes(
                    listOf(event(EventKind.FEE_ONLY, nativeKey, fee.second, Provenance.BACKFILL, fee))
                )
            } else emptyList()
        }
        val outs = flows.filter { it.outgoing }
        val ins = flows.filter { !it.outgoing }
        val isOwnCounterparty = { f: Flow -> f.counterparty != null && f.counterparty in own }

        val events = mutableListOf<AccountingEvent>()
        val swapPair = outs.size == 1 && ins.size == 1 &&
            outs[0].assetKey != ins[0].assetKey &&
            !isOwnCounterparty(outs[0]) && !isOwnCounterparty(ins[0])

        if (swapPair) {
            // §2.5 inferred pairing: both legs INFERRED; the disposal leg
            // carries the fee; the acquisition leg stays unpriced for the
            // pairing identity.
            events.add(event(EventKind.DISPOSE, outs[0].assetKey, outs[0].amountRaw, Provenance.INFERRED, fee))
            events.add(event(EventKind.ACQUIRE, ins[0].assetKey, ins[0].amountRaw, Provenance.INFERRED))
        } else {
            var feeAttached = false
            for (flow in outs) {
                val kind = if (isOwnCounterparty(flow)) EventKind.OWN_TRANSFER_OUT else EventKind.DISPOSE
                events.add(
                    event(
                        kind, flow.assetKey, flow.amountRaw, Provenance.BACKFILL,
                        if (!feeAttached && kind == EventKind.DISPOSE) fee.also { feeAttached = true } else null,
                    )
                )
            }
            for (flow in ins) {
                val kind = if (isOwnCounterparty(flow)) EventKind.OWN_TRANSFER_IN else EventKind.ACQUIRE
                events.add(
                    event(
                        kind, flow.assetKey, flow.amountRaw, Provenance.BACKFILL,
                        // A claim-style transaction (we paid the fee, value
                        // only flowed in): the fee rides the acquisition so
                        // the pairing/cost pass can fold it into basis (§2.6).
                        if (!feeAttached && outs.isEmpty()) fee.also { feeAttached = true } else null,
                    )
                )
            }
            if (!feeAttached && fee != null) {
                // Own-account transfers still paid a real fee (§2.6).
                events.add(event(EventKind.FEE_ONLY, nativeKey, fee.second, Provenance.BACKFILL, fee))
            }
        }
        return AccountingEvents.assignLegIndexes(events)
    }
}
