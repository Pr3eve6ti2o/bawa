# Confirmation-policy enforcement: TRON / TON — policy-to-code mapping

Scope: T16 (W2 gaps). Policy version `trx-ton-1`.
Module: `apps/web/src/engine/confirmation-policy.ts`.
Tests: `apps/web/src/engine/confirmation-policy.test.ts` (65 `it()` total, verified 2026-12-03, fix-remainders R2; was 61: 27 TRX/TON and 34 BTC/ETH).

## Live caller (1C-F01, Lane D 2026-12-02)

The evaluators are wired now: `state/pending-broadcast-reconcile.ts`
feeds real observations from the public-indexer lookups
(`wallet/tracker.ts`) into `assessConfirmation` (BTC/LTC),
`evaluateTron` (TRX) and `transition` (all chains) on boot and after
every history pass, and removes entries the policy confirms. Still
unwired in the reconcile path: `evaluateTon` (no out-message-outcome
source exists — delivery is only visible in the destination's next
transaction) and the ETH finalised flag (Blockscout reports no
finalised state, so EVM chains reconcile on the indexer's own
confirmed status instead). The payment path wires both further (see
"Wiring into the payment pages" below): the EVM chain view fetches
the finalised flag from the pinned RPC, and the TON chain view
assesses with `evaluateTon` — capping at `included`, because the
single-transaction view cannot observe the `delivered` outcome.

## Pinned policies (sources)

| Chain | Policy | Source |
|---|---|---|
| TRX | Confirmed only when the containing block is solidified: at least 19 distinct active Super Representatives of 27 have each produced a block at that height or above. Evidence from the node's solidified / last-irreversible view (`/walletsolidity/*`). Never elapsed time or raw height subtraction. `contractRet` must be `SUCCESS`, checked separately. | TRON developer docs, "Consensus and DPoS" (updated 2026-10-20); MAINNET-GUIDE §12/§16 (M-38) |
| TON | Confirmed only when 1 masterchain seqno anchors the inclusion (a masterchain block references the shardchain block containing the transaction) AND the outgoing message is verified delivered (not bounced, not failed, not aborted). Count masterchain seqno from inclusion, not the wallet account seqno, not wall-clock time. A masterchain head alone, a fee estimate, or a simulation is never confirmation. | TON Docs, payment-processing overview (checked 2026-11-10); MAINNET-GUIDE §12/§16 (M-13) |

Both are confirmation policies, not finality guarantees. BTC (6) and ETH
(finalised + unsourced extra 12) are covered by the BTC/ETH section of the same module (T15).

## Code mapping

| Policy rule | Code |
|---|---|
| TRX threshold 19 of 27 | `TRX_REQUIRED_SUPER_REPRESENTATIVES = 19`, `TRX_TOTAL_SUPER_REPRESENTATIVES = 27`; `evaluateTron` |
| TRX solidified view: solidified block number covers the tx block | `evaluateTron`: `solidifiedBlockNumber >= blockNumber` |
| TRX explicit SR evidence as an alternative path | `evaluateTron`: `distinctSolidifyingSRs >= 19` (either path suffices; both missing is unavailable data, not "unconfirmed") |
| TRX execution success is separate from inclusion | `evaluateTron`: `contractRet === 'SUCCESS'` required; `'FAILED'` yields state `included`, reason `execution-failed` |
| TRX: head height / elapsed time / depth are never evidence | These are not inputs to the module at all; there is no parameter that could carry them |
| TON threshold 1 masterchain seqno | `TON_REQUIRED_MASTERCHAIN_SEQNO = 1`; `evaluateTon` |
| TON anchor: a masterchain block references the shard block | `evaluateTon`: `inclusionAnchorSeqno !== null && currentMasterchainSeqno >= inclusionAnchorSeqno` |
| TON outgoing-message outcome check | `evaluateTon`: `outMessageOutcome === 'delivered'` required; bounced / failed / aborted never confirm |
| TON: head alone, wallet seqno, fee estimate, simulation are never evidence | None of these are inputs to the module |
| Unavailable / stale chain data fails closed | Both evaluators: `!dataAvailable || stale` (or a missing gating fact) yields state `unknown`, `confirmed: false`, reason `unavailable-chain-data`; the last verified state is preserved by `transition` |
| Absence is not proof of non-payment | Available data reporting `included: false` yields state `unknown`, reason `not-included`; the module never returns a "not paid" verdict |
| Reorg: confirmed record removed from the canonical view | `transition('confirmed', not-included evaluation, wasSettled)` yields `reorged`; `manualReview: true` when the record was settled |
| Reorg recovery: re-observation restores eligibility only after re-applying the threshold | `transition('reorged', included evaluation)` yields `included`, never `confirmed` |
| No state may skip inclusion | `transition('seen', confirmed evaluation)` yields `included`, reason `cannot-skip-inclusion` |

## Null-field semantics (why the two evaluators differ)

- TRX: `blockNumber` and `contractRet` are gating facts; a null means the
  lookup did not return the transaction's own record, so the result is
  `unknown`. The two solidification evidence fields are alternatives.
- TON: `shardBlockId` and `currentMasterchainSeqno` are gating facts (they
  identify the inclusion and the head it is measured against). The anchor
  seqno and the message outcome are progressive: with fresh, available
  data, a null anchor means "not yet anchored" and a null outcome means
  "outcome not yet observed", so the result is `included`, reason
  `included-not-anchored`. Only `dataAvailable: false` / `stale: true`
  report genuinely unavailable chain data.

## Observation shapes the payment chain-view fetchers supply

- TRON, per transaction: `txid`, `included`, `blockNumber`,
  `contractRet` (from the tx lookup, e.g. `ret[].contractRet`), plus
  either `solidifiedBlockNumber` (from `/walletsolidity/getnowblock`,
  field `block_header.raw_data.number` — verified live 2026-11-12:
  solidified 87932150 vs head 87932169) or `distinctSolidifyingSRs`.
  Supplied by `wallet/payment-confirmation.ts` (`fetchTrxChainView`):
  gettransactionbyid for `contractRet`, gettransactioninfobyid for
  `blockNumber` (gettransactionbyid carries none — verified live
  2026-12-03), getnowblock for the solidified block.
- TON, per transaction: `txid`, `included`, `shardBlockId`,
  `inclusionAnchorSeqno` (seqno of the masterchain block referencing the
  shard block), `currentMasterchainSeqno` (from `getMasterchainInfo`,
  field `result.last.seqno` — verified live 2026-11-12: 104929457),
  `outMessageOutcome` (from the message trace). Supplied by
  `wallet/payment-confirmation.ts` (`fetchTonChainView`): the TonAPI
  transaction by hash for the shard block id and the bounced / failed
  / aborted facts, masterchain-head for the current seqno. The anchor
  and the `delivered` outcome are NOT observed (the shard block's
  min_ref_mc_seqno is a lower bound, not the anchor; delivery is only
  visible in the destination's next transaction), so TON verdicts cap
  at `included`.

## Wiring into the payment pages (C-M07, fix-audit-3 Lane B, 2026-12-02; TRX/TON wired 2026-12-03, fix-remainders R2)

- The BTC/ETH evaluator now has a production caller:
  `apps/web/src/wallet/payment-confirmation.ts` fetches a chain view
  for a payment transaction — BTC from mempool.space (transaction
  record + tip height + canonical block hash at the inclusion
  height), EVM chains from the pinned RPC (receipt + tip +
  finalised block + canonical block hash) — assesses it with
  `assessConfirmation`, and hands the verdict to
  `derivePaymentStatus` (`wallet/payment-pages.ts`), where it rules
  when present: a transfer counts as confirmed only when the pinned
  policy says so. The payer watcher (`screens/payment-page.tsx`)
  fetches verdicts when a success state is at stake. Tests:
  `wallet/payment-confirmation.test.ts` and the C-M07 cases in
  `wallet/payment-pages.test.ts`.
- A verdict of `unavailable` (no chain view, or a failed fetch)
  falls back to the adapter status, as documented in
  `derivePaymentStatus` — the page keeps working where the policy
  cannot be checked yet.
- TRX and TON are wired too (fix-remainders R2, 2026-12-03): the
  TRX fetcher reads Trongrid (gettransactionbyid for the execution
  result, gettransactioninfobyid for the inclusion block,
  walletsolidity/getnowblock for the solidified block) and assesses
  with `evaluateTron`, so a solidified TRX payment confirms; the TON
  fetcher reads TonAPI (transaction by hash + masterchain-head) and
  assesses with `evaluateTon`, capping at `included` because the
  single-transaction view cannot observe the `delivered` outcome or
  the inclusion anchor. A transaction the indexer does not know is
  `unknown`, never `unavailable` — the payment stays settling.

## Explicitly NOT in this patch

- No transaction-reconciliation adapter exists yet (no `reconcileTx`, no
  `NetworkConfig.kt`, no testnet adapters; TON
  `txid` is `null` per MAINNET-GUIDE §12). (Note 2026-11-28, docs-audit-b: "no `NetworkConfig.kt`" refers to this web module — Android `:core` has its own `NetworkConfig.kt` since Step 4, a testnet connectivity config plus adapter contracts, which is a separate port, not this adapter.) Balance/history chain-data
  adapters do exist (`apps/web/src/wallet/adapters/`). Fetching
  observations and wiring the evaluator into a live send/receive
  flow was a separate follow-up at the time of writing; the payment
  pages wiring above (C-M07) now covers the receive side for BTC,
  EVM, TRX and TON chains.
- No live-chain finality test: exercising real solidification /
  anchoring needs a broadcast transaction; broadcasting is out of scope.
  M-35 (funded rehearsal) is not a pending gate: funding was declined
  on 2026-11-13, the rehearsal addresses are retired, and execution is
  not authorised.
- A Kotlin mirror of this evaluator does not exist in the tree: the
  file apps/android/app/src/main/java/com/bawa/wallet/core/ConfirmationPolicy.kt
  was never committed (the Android `DerivationPolicy.kt:26` comment
  names `ConfirmationPolicy` as a concept only, and there is no
  `ConfirmationPolicyTest.kt` either). The evaluator is web-only.
  (Correction 2026-12-02, fix-audit-3 Lane C: the earlier claim that
  the mirror exists was wrong.) The Android constants in
  `DerivationPolicy.kt` are untouched.
- `ai/profiles/web-wallet.md` now states the policies as implemented-but-unwired
  (updated 2026-11-28, docs-currency pass, HEAD 734cfef; current HEAD a3a9a246 (2026-12-04, docs-refresh-2); re-verified 2026-12-02 at base 4f9b33d9); the CLI profiles
  retain the "not enforced in code" statement in their own scope, where it
  still holds. (Note 2026-12-03, fix-remainders R2: that web-wallet line is
  now stale too — the policies ARE wired into the receive flow since C-M07
  and into reconcile since 1C-F01 — but the file is derived ("Do not edit by
  hand"), so it is left for the profile regeneration path, not hand-edited
  here. The same staleness sits in `registry/profiles.json`: "M-38
  confirmation policies are not enforced in code" and the per-chain "not
  enforced code" notes.)
