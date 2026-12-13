# Payment tracking

## Contents

- [Who this chapter is for](#who-this-chapter-is-for)
- [Terminology](#terminology)
- [1. Wallet tracking vs payment tracking](#1-wallet-tracking-vs-payment-tracking)
- [2. A generic payment-tracking example](#2-a-generic-payment-tracking-example)
- [3. Reconciliation](#3-reconciliation)
- [4. Bitcoin descriptors and PSBT](#4-bitcoin-descriptors-and-psbt)
- [5. Payment requests are not payments](#5-payment-requests-are-not-payments)
- [6. Source-of-truth drift](#6-source-of-truth-drift)
- [7. What this means for the whole architecture](#7-what-this-means-for-the-whole-architecture)
- [8. Asset identity and Trust Wallet metadata](#8-asset-identity-and-trust-wallet-metadata)
- [9. From payment request to allocation](#9-from-payment-request-to-allocation)
- [10. Observation, confirmation, reconciliation](#10-observation-confirmation-reconciliation)
- [11. Payment requests describe intent](#11-payment-requests-describe-intent)
- [12. Observation and chain-specific matching](#12-observation-and-chain-specific-matching)
- [13. Duplicate payments, disputes and refunds](#13-duplicate-payments-disputes-and-refunds)
- [14. Watcher and reconciler](#14-watcher-and-reconciler)
- [15. Derivation ownership and token identity](#15-derivation-ownership-and-token-identity)
- [16. Sources](#16-sources)

## Who this chapter is for

This chapter is for a reader who builds the payment side of a wallet application — deciding whether an observed blockchain event satisfies a particular payment request, and what to do when it does not. After reading it you will be able to tell wallet tracking apart from payment tracking, run a watcher loop with separate error boundaries, reconcile payments idempotently, handle underpayments, top-ups, expiry and late payments, and diagnose duplicates, disputes and refunds without double-fulfilling an order.

**Prerequisites.** Read [docs/06](../06-tracking/README.md) first: payment tracking includes wallet tracking and adds an application state machine around it, so the RPC-versus-indexer distinction, the reorg and finality rules, and the gap limit all apply here unchanged. You should also know the derivation policy ([docs/01](../01-fundamentals/README.md), [docs/02](../02-chains/README.md)) and the allocation rules ([docs/05](../05-watch-only/README.md) §5), because a payment request that does not record its allocation cannot be matched reliably.

**Scope.** This chapter covers payment tracking: matching, confirmation, reconciliation, payment requests, allocation, the watcher and the reconciler. It is application design, not Bawa behaviour — the terms "payment matcher", "reconciler" and "price-feed subsystem" are labels coined by this guide, not Bawa components, and the live wallet's payment flows live in [docs/13](../13-wallet-app-architecture/README.md) and [docs/14](../14-wallet-app-implementation/README.md). It does not cover signing or broadcasting ([docs/09](../09-signing-and-hardware/README.md)) or the send flow ([SEND-FLOW.md](../SEND-FLOW.md)).

## Terminology

- **Wallet tracking:** answering what an address owns — balance, history, tokens. A question about state.
- **Payment tracking:** deciding whether an observed blockchain event satisfies a particular payment request. A question about intent versus event, with a state machine around it.
- **Payment request:** the application's record of what was asked for — asset, network, amount, destination, expiry. It describes intent; it is not a payment.
- **Payment matcher:** the application logic that compares observed chain events against open payment requests.
- **Reconciler:** the application logic that turns a matched, confirmed payment into a fulfilled order — exactly once.
- **Idempotent finalisation:** fulfilling an order in a way that a repeated run produces the same outcome, never a second fulfilment.
- **Allocation:** reserving a specific address (and index) for a specific payment request before the address is shown. Without it, two requests can share one address and their payments become indistinguishable.
- **Confirmation policy:** the per-chain rule for when an observed payment counts as settled (confirmations, finalised blocks, commitment level). It is application policy, not a blockchain constant.
- **Source-of-truth drift:** the state where the application's record and the chain's record disagree — and the application does not know which is right.

## 1. Wallet tracking vs payment tracking

In this section you will learn the distinction the chapter turns on: wallet tracking answers what an address owns, payment tracking decides whether an event satisfies a request — and why the second includes the first plus a state machine.

Use wallet tracking to answer what an address owns: its balance, history, tokens and NFTs.

Use payment tracking to decide whether an observed blockchain event satisfies a particular payment request. Check what was asked for, where to pay, which asset and network were specified, and when the request expired. Then check which on-chain event matched, whether the amount was sufficient, whether it reached the required finality and whether you have already fulfilled the order.

Treat payment tracking as the broader problem: it includes wallet tracking, then adds an application state machine around it.


Next: §2 works a generic example end to end.
## 2. A generic payment-tracking example

In this section you will learn the generic architecture — layers, watcher loop, underpayments and top-ups, expiry and late payments, idempotency, chain-specific matching, confirmation, price quotes and atomic units.

### Architecture and watcher loop

Arrange the layers from top to bottom:

```text
Bawa wallet/derivation layer
    ↓
application backend
    ↓
address allocation and blockchain data
    ↓
payment matcher
    ↓
reconciler
    ↓
confirmation policy
    ↓
idempotent finalisation
    ↓
application/database
```

The terms "payment matcher", "reconciler" and "price-feed subsystem" are application-design labels coined by this guide, not Bawa components.

Run the watcher as a 60-second background loop. Keep separate error boundaries within each cycle, including around individual deposit checks, so a failure while checking one deposit does not terminate the whole watcher.

Process these branches in each cycle:

1. **Pending and underpaid direct deposits:** fetch chain data, match the expected payment, total matching payments, check confirmation, claim atomically, then fulfil the order.
2. **Expired deposits:** run a short late-payment scan, then move the deposit to the manual-review state, `manual_review`.
3. **External invoice recovery:** query paid invoices and recover their fulfilment through idempotent finalisation.
4. **Slow-path pending payments:** run the slow-path lookup (a fallback search of chain history for payments still pending in your database).

Keep the invoice-recovery and slow-path branches separate because they provide different evidence with different timing, not extra chain feeds. Do not let either branch bypass payment matching or confirmation. Require each to satisfy both checks before the common idempotent finalisation gate can complete the order.

Use this stateful flow rather than “address, get transactions, if transaction exists, paid”.

### Underpayments and top-ups

Sum matching payments to a deposit instead of assuming one exact transaction. For an expected amount of 100, two matching payments can reach the total: 60 + 40 = 100.

Allow the deposit to remain in an `underpaid` state until the total reaches your configured acceptance threshold. Set that threshold as application policy: it is not part of BIP-32, BIP-44, Ethereum JSON-RPC or Bitcoin Core.

### Expiry and late payments

Treat a payment deadline as an application rule, not a blockchain rule. Distinguish pending, expired, late payment found and manual review in your payment state. Here, "late payment found" is an alias for `late`, and "manual review" is an alias for `manual_review`.

Keep expired payment records so you can still match an on-chain payment that appears afterwards. Do not delete a record and assume expiry prevents a payment from arriving.

### Idempotency

Assume you can observe the same event more than once. Account for polling, retries, process restarts, duplicated webhook deliveries, rescans, multiple workers and indexer replays.

Use this finalisation pipeline:

```text
observe → identify event/payment uniquely → atomically claim uniqueness → fulfil idempotently → record final state
```

Make the uniqueness claim atomic using a unique constraint with an insert or an atomic insert-if-absent operation; an atomic write alone is insufficient. Persist pending claim state so recovery can resume unfinished work after a crash. If fulfilment and the final-state write are not one transaction, use a stable downstream idempotency key or reconcile the outcome before retrying; an existing claim alone does not prove fulfilment. Choose a chain-specific uniqueness key:

- UTXO payments: `chain + network + watch_scope + txid + output_index`
- EVM token events: `chain_id + tx_hash + transaction_event_index`

Derive `transaction_event_index` deterministically within the transaction’s complete event list (docs/06:697); never use a block-wide log index, which can shift across a reorg.

Use the same idempotent finalisation gate for every payment path. Do not let a repeated observation fulfil an order again.

### Chain-specific matching

#### Bitcoin

Match a payment to a UTXO/output paying the assigned address. Follow [Bitcoin's developer guide recommendation](https://developer.bitcoin.org/devguide/payment_processing.html#requesting-payments) to use a unique address per payment request: associate the address with the request, then scan for transactions involving it.

For free/manual tracking, use Mempool.space and Blockstream Esplora. Treat a hosted explorer as a convenience, not as your application's canonical database.

#### EVM tokens

For an ERC-20 payment, track the network/chain ID, token contract, `Transfer` event, sender, recipient, amount, transaction hash, transaction event index and block number.

Use the ERC-20 `Transfer` event as the normal low-level primitive ([EIP-20](https://eips.ethereum.org/EIPS/eip-20)). Fetch logs with Ethereum JSON-RPC's `eth_getLogs`, and query `eth_getBlockByNumber("latest", false)`, `eth_getBlockByNumber("safe", false)` and `eth_getBlockByNumber("finalized", false)` to obtain the latest, safe and finalized heads. A payment is safe or finalized when its block is on the canonical chain and its block number is at or below the corresponding safe or finalized head.

#### Tron

Use the hosted TRON ecosystem's indexed transaction and event data. For a small application, this often avoids the need to run a full TRON indexer yourself.

Retain the general matching model: network, contract, transaction-event (the specific payment transfer or event within a transaction, identified by transaction hash and log index rather than transaction hash alone), sender, recipient, amount, block reference (block number and hash) and confirmation/finality status.

#### TON

Use a unique address, or a shared address plus a unique comment/memo. With a shared address, include the memo/comment in the payment-matching key.

Retain the exact wallet configuration. A TON wallet address depends on its wallet contract type and wallet ID ([TEP-3](https://github.com/ton-blockchain/TEPs/blob/master/text/0003-wallets.md)); do not treat it as the result of a generic Bitcoin-like path alone.

### Confirmation is not one universal number

Choose chain-specific confirmation settings as application policy. Do not blindly copy another application's numbers.

Model the evidence each chain exposes:

- **Ethereum:** distinguish its different chain-head/finality views.
- **Solana:** use the explicit commitment levels `processed`, `confirmed`, `finalized` ([Solana RPC commitment documentation](https://solana.com/docs/rpc)).
- **TRON:** verify confirmation against the node's solidified/last-irreversible view; do not treat the 19-confirmation policy as a universal rule for event API fields ([TRON event API documentation](https://developers.tron.network/)).

Support richer states in your payment database: `seen` (detected by your application, with block inclusion not yet verified), `included` (present in a block on the current canonical chain), `confirmed`, `finalized`, `reorged` (previous block inclusion invalidated by a chain reorganization), `expired`, `late`, `manual_review`, `paid`. Do not force every blockchain into one integer called `confirmations`.

### Price quote policy overview

For canonical price quote policy rules, see section 12, [Price quote policy and state handling](#price-quote-policy-and-state-handling).

Cache recent prices in a separate price-feed subsystem. Keep the flow explicit:

```text
market-data provider → quote snapshot → expected payment amount → payment request → blockchain watcher
```

Preserve at least these fields so you can reconstruct how you calculated and accepted a payment:

- Quote timestamp
- Price source
- Quoted price
- Quoted atomic amount
- Expiry
- Rounding rule
- Acceptance/tolerance rule

Do not re-price an order at payment-check time unless your business rules explicitly say to do so.

### Atomic units, not floats

Use integers for stored monetary state:

- **BTC:** satoshis
- **EVM:** token base units
- **TRON:** sun for native TRX (1 TRX = 1,000,000 sun); token base units
- **TON:** nanotons
- **Solana:** lamports
- **XRPL:** drops
- **Cosmos:** base denominations

Convert to human-readable decimal strings for display, APIs or interchange as needed, while keeping integer base units as the canonical stored representation.

Next: §3 defines reconciliation.
## 3. Reconciliation

In this section you will learn what reconciliation is and why it is the step that turns an observed payment into a fulfilled order without ever fulfilling twice.

A watcher tells you what it currently sees; a reconciler checks whether your database still agrees with the chain. Use both:

- Frequent watcher → new activity → database.
- Periodic reconciler → re-scan a known range (an explicit start-to-end interval of block heights or other chain-specific positions) → compare with database → repair missing/stale records (add missed payment records and correct records that disagree with current chain data).

Retain a chain-native cursor:

- **Bitcoin** — last fully processed block; retain any endpoint-specific transaction/pagination continuation state separately.
- **EVM** — last fully processed block; retain any endpoint-specific transaction/pagination continuation state separately.
- **Solana** — last fully processed slot; retain any endpoint-specific signature/pagination continuation state separately.
- **XRPL** — index of the last fully processed ledger; retain any endpoint-specific transaction/pagination continuation state separately ([XRPL documentation](https://xrpl.org/docs/)).
- **Cosmos** — height of the last fully processed block; retain any endpoint-specific pagination continuation state separately ([Cosmos documentation](https://docs.cosmos.network/)).

The exact cursor depends on the chain. Do not rely only on wall-clock timestamps. Record successful reconciliation checkpoints so that, after an outage, your application can report "Last successfully reconciled height = H" and resume from a safe boundary (a verified chain position at or before that checkpoint, with enough overlap to re-scan potentially missed or reorg-affected blocks).


Next: §4 covers descriptors and PSBTs.
## 4. Bitcoin descriptors and PSBT

In this section you will learn how Bitcoin descriptors and PSBTs carry the spending context a payment needs, and how they fit the watch-only hand-off.

Use an xpub-to-address script for learning; well-engineered xpub-based designs can also be suitable for production. Consider output descriptors as a useful option for a Bitcoin watch-only design, not a requirement. Bitcoin Core descriptors can preserve derivation origin, script policy and ranged public-key derivation — particularly useful for watch-only wallets and external signers.

For offline or hardware signing, study [BIP-174 (PSBT format)](https://github.com/bitcoin/bips/blob/master/bip-0174.mediawiki) and [BIP-371 (Taproot-related PSBT fields)](https://github.com/bitcoin/bips/blob/master/bip-0371.mediawiki). Use this architecture:

```text
WATCH-ONLY → known UTXOs → unsigned transaction/PSBT → OFFLINE OR HARDWARE SIGNER → signed transaction → broadcast
```

The online tracker must never hold spending keys, including when building or monitoring the transaction.

[Bitcoin Core output descriptors](https://github.com/bitcoin/bitcoin/blob/master/doc/descriptors.md) can record:

- **Derivation origin:** the master-key fingerprint and derivation path.
- **Script policy:** the output type and spending requirements, such as single-key SegWit or a multisignature threshold.
- **Ranged derivation:** wildcard paths from which the tracker derives successive public keys and addresses.

Use public-only descriptors covering the wallet's receiving and change branches. These let the watch-only side determine which addresses belong to the wallet and what policy governs their outputs, without holding private keys.

Enumerate addresses within the tracker's configured ranges and match their output scripts against chain data to identify wallet outputs. Determining which are unspent transaction outputs (UTXOs) also requires spend-state information. Track a defined address set rather than guessing wallet ownership from one address. Keep those ranges current: on each branch, scan a configured number of extra indices (lookahead) beyond the highest issued or observed-used index, and advance the range when higher-index addresses are issued or activity is found in the lookahead. Whenever a range is extended, rescan the newly included scripts from the wallet's earliest possible use height (or genesis if unknown) through the current tip to recover historical payments and spends. A descriptor does not automatically reveal payments to addresses beyond the scanned range.

BIP-174 specifies the partially signed Bitcoin transaction (PSBT) format; BIP-371 adds Taproot-specific PSBT fields. As this guide's recommendation, not a BIP-174 requirement, use a separate PSBT-capable Bitcoin wallet or coordinator to move a transaction through this flow:

1. **Build online.** Select known wallet UTXOs and construct an unsigned transaction with the intended destinations, amounts and fee. Package it as an unsigned PSBT with the previous-output information the signer needs and, if required by that signer, derivation information.
2. **Sign offline or on hardware.** Transfer the PSBT to the signer, where the spending keys remain. Treat the online proposal as untrusted; this is guide policy, not a BIP-174 requirement. Verify the destinations, amounts and fee through the trusted signing interface against the intended payment before approving.
3. **Combine if needed.** If parallel or multisignature signing produces separate PSBTs for the same unsigned transaction, use a Combiner to merge them into a single PSBT before finalisation.
4. **Finalise.** Return the signed PSBT to the coordinator. Once the required signatures are present, finalise it and extract the signed transaction.
5. **Broadcast online.** Send only the signed transaction to the Bitcoin network. The PSBT is a hand-off format for signing, not the object broadcast.

The online tracker and watcher never touch a spending key. A watcher compromise alone cannot spend funds, but it can suppress or fabricate reports, stop reporting, or disclose information available to it. The record comparison in section 10 cannot independently establish that reported events occurred; a fabricated event consistent across the records can pass reconciliation.

Descriptors and PSBT are Bitcoin ecosystem standards, not Bawa features; Bawa's tools do not build or sign PSBTs.

Next: §5 corrects the most common category error.
## 5. Payment requests are not payments

In this section you will learn the most common category error in payment systems: treating a request, an instruction or a QR code as evidence that money moved.

Separate the payment request you give the payer from the transaction you later observe. A payment request is not on-chain settlement.

For Bitcoin payment URIs, use [BIP-321](https://github.com/bitcoin/bips/blob/master/bip-0321.mediawiki), where amounts are denominated in BTC. For Ethereum, use ERC-681 payment-request URLs, which can represent chain and token information; native-asset amounts are integer wei and token amounts are integers in the token's smallest unit.

Build an explicit payment request with the asset, network, recipient, amount, optional application-defined expiry and memo/tag when required. BIP-321 has no expiry parameter; keep expiry in application metadata and omit it for an unbounded request. An absent expiry field means no time limit. Later, verify the payment independently against the blockchain. Do not treat the request itself as proof of payment.


Next: §6 covers source-of-truth drift.
## 6. Source-of-truth drift

In this section you will learn how the application's record and the chain's record drift apart, how to detect it, and what it costs when it goes unnoticed.

Keep Bawa as the canonical reference and single source of truth for wallet-generation and derivation code. Package and deploy that code into the application.

If you copy wallet tooling into the application’s own tools directory, treat the copied deployment artefacts as generated outputs where practical. Do not edit the Bawa copy and the application copy independently: they can eventually derive or validate addresses differently.

Keep application-specific payment tracking in the application: orders, payment records, quoting, allocation, matching, confirmations, reconciliation and fulfilment.


Next: §7 draws the architectural consequences.
## 7. What this means for the whole architecture

In this section you will learn the architectural consequences of everything above — which components exist, what each one owns, and where the boundaries fall.

Use a two-layer mental model for your HD-wallet architecture.

**WALLET / KEY LAYER**

```text
entropy → mnemonic → deterministic key tree → account-level public root
```

**APPLICATION LAYER**

```text
public root → payment request → address allocation → blockchain observation
  → payment matching → confirmation/finality → idempotent finalisation
  → fulfilment → reconciliation
```

Keep wallet and key derivation separate from application payment tracking.

Model at least these payment states. The arrows are guarded transitions, not unconditional progression. Matching requires the observed transfer's chain, asset, recipient, and required memo/tag to agree with the request; amount sufficiency is checked against the frozen quote's expected atomic amount. Confirmation/finality progresses independently of matching and amount sufficiency. Claim only when the payment is matched, sufficient, and meets the configured confirmation/finality policy. Fulfillment requires a successful claim; reconciliation requires agreement between settlement, fulfillment, and ledger records.

```text
requested → address/memo assigned → observed
  ├─ matched → underpaid/sufficient
  └─ confirmation/finality
matched + sufficient + required confirmation/finality + exclusive, durable fulfilment reservation → claimed
  → fulfilled → reconciled
```

Treat an on-chain observation as evidence to validate. Do not treat it as automatic authorisation to fulfil an application order.

Next: §8 covers asset identity.
## 8. Asset identity and Trust Wallet metadata

In this section you will learn how an asset is identified (chain plus contract, never ticker alone) and what Trust Wallet metadata does and does not prove.

For all payments, do not use a symbol alone as the asset identity. Persist at least:

- Network/chain ID.
- Asset type.
- Chain-specific asset identity, e.g. native BTC on the specified Bitcoin network, a token contract address, an exact Cosmos denomination (including `ibc/<hash>` and its denomination trace for IBC assets), or XRPL currency + issuer for issued assets.
- Expected decimals.
- Recipient.
- Amount in atomic units.
- Memo/tag where required.
- Frozen quote snapshot for the payment request: the fields above, quote timestamp and expiry, and any pricing amount/currency and conversion rate/source. Keep this snapshot immutable and use it for matching and amount-sufficiency checks instead of current rates or mutable asset metadata.

Treat [Trust Wallet Assets](https://github.com/trustwallet/assets) as an optional metadata source for presentation, token lists and logos, not as the source of truth for observed payment settlement. Make your payment matcher verify the actual chain event against your application's requested network and asset identity.

The shared identity policy is to identify an asset by the requested network and token contract or equivalent asset address (or explicitly as that network's native asset), never by symbol, name or logo. For tokens, verify decimal precision from the token contract or chain-defined asset data for that exact network and asset; use the same verified identity and precision for payment requests and settlement matching.

See `docs/12` (Chain Registry and Asset Metadata) for the registry treatment.


Next: §9 turns a request into an allocation.
## 9. From payment request to allocation

In this section you will learn to turn a payment request into an allocation: define the request, then set the allocation policy that reserves an address for it.

Use wallet tracking to determine what an address owns; use payment tracking to determine whether an observed blockchain event satisfies a particular request. Holdings are not payments, and allocation is not payment evidence.

Follow this flow: **request → allocation → observation → confirmation → reconciliation**.

### Define the request

Represent the following information in each request. These are conceptual fields, **not documented Bawa API keys**; Bawa does not define a payment API.

| Conceptual field | Required information |
| --- | --- |
| network | The request's network. |
| asset | The requested asset. |
| recipient | The intended recipient. |
| amount | The requested amount **in atomic units**. |
| memo/tag | The request's memo or tag information, where the chain supports one (Bitcoin has no XRP/Stellar-style memo/tag field). For matching, an explicit `null` must not be interpreted as requiring a payment to contain a memo/tag equal to `null`. |
| expiry | The request's expiry. |
| expected decimal precision | For token payments, record the expected decimal precision, verified under the shared identity policy. |

Before accepting payments, define your application's request schema: field types, network/asset identifier formats, amount validation and conversion, memo/tag optionality and how to represent its absence, and expiry format and exact boundary rules. Bawa does not document these schema details. Represent the memo/tag field explicitly even when it does not apply.

Decide whether the caller provides the recipient or your application assigns it, and define how selection relates to address allocation. Bawa does not document who selects the recipient. Represent the recipient,the intended payee or allocation target, not the receiving address assigned during allocation,unambiguously in the request before allocation.

### Set the allocation policy

Put these application policies in place before accepting payments. They are not Bawa features.

| Condition | Application policy |
| --- | --- |
| Request information represented | Validate against your application's schema, then allocate. Treat allocation as the next application stage, not a payment conclusion. |
| A field missing or ambiguous | Reject rather than choosing a default. Define how callers can correct and resubmit; Bawa does not document correction behaviour. |
| Recipient already has holdings | Do not treat holdings alone as evidence that an event satisfies this request. |
| Recipient shared or previously allocated | Use one address per request where possible. If you share an address, distinguish requests with a memo/tag or use a unique address instead. Never use holdings alone. Define further address-reuse and exclusivity rules. |
| Allocation retried or attempted concurrently | Make allocation idempotent with a request/allocation identifier and atomic reservation (an indivisible, race-safe operation that reserves one allocation and binds it to the request identifier), so a retry reuses the same allocation. |
| Expiry reached | Treat events after expiry as late payments for manual review, not automatic finalisation. Define an allocation cut-off; Bawa does not document one. |
| A blockchain event observed | Match the event to the request and apply the chain's confirmation policy before idempotent finalisation. Configure that policy per chain before accepting payments. Do not use allocation as a replacement for matching or confirmation. |
| An event duplicated or a temporary outage occurs | Count each distinct matched event once, not each watcher delivery. Ensure reconciliation does not double-count or lose a payment. Define persistence, replay and recovery mechanics; Bawa does not document these. |
| Persistence and replay | Persist request-to-allocation bindings, matched-event payloads with stable keys (chain ID, transaction ID and event/output index), payment totals/status and per-chain checkpoints identifying the last fully scanned block by height and hash. Atomically record each event and its payment update under a unique event key; duplicates must not reapply the update. Advance a checkpoint only after every match through that block is durably processed. After a restart, replay through this same deduplicating path. These are application responsibilities, not documented Bawa guarantees. |
| The confirmed amount differs from the request | Treat the difference as a discrepancy. Accumulate top-ups only if your application's own policy allows it. |
| A payment is ready for finalisation | Compare the request terms, distinct accepted events (identified by the event-identity key: `(chain_id, tx_hash, transaction_event_index)` for EVM token events, `(chain, txid, output)` for UTXO payments) and stored outcome under the chain's confirmation policy. Do not silently overwrite a stored outcome that disagrees with the evidence. |

Next: §10 gives the observe–confirm–reconcile pipeline.
## 10. Observation, confirmation, reconciliation

In this section you will learn the three-stage pipeline, observe, confirm, reconcile, with its decision gate, what reconciliation compares, a worked example, and the gaps to close before implementing.

Do not treat holdings as payments. Require evidence that satisfies a particular request, not merely a balance change.

Follow this conceptual flow:

Observation → match request and allocation → confirmation policy → confirmed evidence → reconciliation → idempotent finalisation.

Reconcile against your application/database. Bawa does not define a payment API; define your application's policy before accepting payments.

### Decision gate

Use these proposed application checks as payment-tracking policy, not as Bawa features, software output or claims about any example's implementation.

| Condition | Application check |
| --- | --- |
| Only holdings are known | Draw no payment conclusion from the balance alone. |
| The event does not match, or allocation is ambiguous | Do not attach the event automatically to a request. |
| A match is established, but the confirmation policy is not satisfied | Retain the evidence, but do not finalise. |
| The same event arrives again | Count at most one contribution from that event. |
| The confirmed amount differs, or timing is unresolved | Treat this as a discrepancy, not automatic acceptance. |
| An event arrives after expiry | Treat it as a late payment for manual review, not automatic finalisation. |
| Top-ups arrive | Accumulate them only if your application's own policy allows them. |
| Match, confirmation and amount agree | Compare with the stored outcome before any new finalisation effect. |
| Chain data is unavailable | Treat this as uncertainty, not proof of non-payment. Account for the missing interval during recovery. |
| Recovery of a missing interval | On restart or reconnection, backfill from the last durable checkpoint, including its block, through a recorded current chain head using a historical chain-data source. Process backfilled events through the same deduplicating path and overlap backfill with live watching so the handoff skips no blocks. If the checkpoint's block hash is no longer canonical, rewind to a common ancestor and reverse orphaned events' payment effects before replaying. Mark recovery complete only after the entire interval and affected payment totals/status are durably reconciled. If any part of the interval remains unavailable, retain uncertainty and retry rather than infer non-payment. |

### What reconciliation compares

Compare three sides:

1. The request terms.
2. The distinct, matched events accepted by the confirmation policy.
3. The stored finalisation outcome.

Calculate the confirmed amount from distinct accepted events, in atomic units—not by counting watcher deliveries.

Make repeated reconciliation add no further credit. If the stored outcome disagrees with the evidence, keep that disagreement as a discrepancy; do not silently overwrite the outcome.

### Worked example

Keep this example conceptual: placeholders only, no signing or funds. Assume `<EVENT>` is the only distinct matching event and meets an explicitly defined application timing rule.

- `<REQUEST>` (network, asset, recipient, amount `<AMOUNT_ATOMIC>`, memo/tag `<MEMO_OR_TAG>`, expiry `<EXPIRY>`) → `<ALLOCATION>` → `<RECIPIENT>`.
- `<EVENT>` → matching transfer of `<AMOUNT_ATOMIC>`.

Work through these review steps:

1. **Observe `<EVENT>` for `<REQUEST>`.** Retain it as matching evidence, not yet a finalised payment.
2. **Receive `<EVENT>` again before confirmation.** Keep one evidence item; add no amount for the duplicate.
3. **Lose the chain feed, then resume observation.** Account for the unavailable interval during recovery, including missed observations. Do not discard the payment because of the outage alone.
4. **Recheck `<EVENT>` against `<CONFIRMATION_POLICY>`.** Proceed to reconciliation only if the policy is satisfied.
5. **Reconcile the confirmed evidence.** Use one accepted contribution of `<AMOUNT_ATOMIC>`, agreeing with the request, and check it against the stored outcome.
6. **Finalise, lose the response, then retry.** Resolve the stored outcome first. Do not create a second credit or repeat a finalisation effect.

Keep these two uncertainties separate: missing chain evidence during an outage, and not knowing whether an application update completed after a lost response. Treat neither as a fresh payment.

### Gaps before implementation

Define these application payment-tracking design rules before implementation and before accepting payments:

- Require every request to carry network, asset, recipient, amount in atomic units, memo/tag where the chain supports one, and expiry. Represent all six fields before allocation. ([WEB-GUIDE](../web-wallet/WEB-GUIDE.md); [docs/14](../14-wallet-app-implementation/README.md); [docs/12, line 523](../12-chain-registry-and-assets/README.md))
- Reject requests with missing or ambiguous fields rather than using defaults. ([WEB-GUIDE](../web-wallet/WEB-GUIDE.md); [docs/14](../14-wallet-app-implementation/README.md))
- Use one address per request where possible. When requests share a recipient, distinguish them with a memo/tag where supported or assign a unique address. ([WEB-GUIDE](../web-wallet/WEB-GUIDE.md); [docs/14](../14-wallet-app-implementation/README.md))
- Never rely on holdings alone. ([MAINNET-GUIDE, section 12 and its state table](../mainnet/MAINNET-GUIDE.md))
- Make allocation idempotent with a request/allocation identifier and an atomic reservation, so a retry reuses the same allocation.
- Configure a confirmation policy for each chain before finalising. ([MAINNET-GUIDE, section 12 and its state table](../mainnet/MAINNET-GUIDE.md); [docs/12, line 523](../12-chain-registry-and-assets/README.md))

Bawa documents stable event identity, confirmation thresholds, reversal handling, durable storage and atomic finalisation elsewhere ([docs/06, line 697](../06-tracking/README.md); [MAINNET-GUIDE, line 1487](../mainnet/MAINNET-GUIDE.md)). This recovery outline does not specify application-level atomic finalisation or replay interfaces. Define and document these choices in your application, including how to recover missed observations, before turning these checks into an executable recovery runbook.

No commands or implementation guarantees are implied here.

Next: §11 defines payment requests and their lifecycle.
## 11. Payment requests describe intent

In this section you will learn the six explicit fields of a payment request, how receive-QR payloads carry them, why instructions are not receipts, and the payment lifecycle state machine with its checks and exception handling.

A request records what your application expects to receive. Creating, displaying or scanning it moves no funds, proves no receipt and fulfils no order.

### Make all six fields explicit

Bawa does not prescribe a payment API. Before accepting payments, define field types, identifier formats, amount validation, memo/tag optionality and exact expiry boundaries in your application. Treat this list as an information checklist, not a serialisation schema.

### Receive QR payloads

Use the approved payload forms below for receive QRs. The examples in this section are scoped to testnet.

| Chain | Approved payload | Constraints |
|---|---|---|
| BTC testnet4 | `bitcoin:?tb=<ADDRESS>`, optionally followed by `&amount=<BTC>` (decimal BTC) | [BIP-321](https://github.com/bitcoin/bips/blob/master/bip-0321.mediawiki) supersedes BIP-21. Leave the URI body empty; put the testnet address in `tb`. A BTC URI alone does not establish testnet4: retain the selected network and compare it with the associated request. |
| ETH Sepolia | `ethereum:pay-<ADDRESS>@11155111`, optionally followed by `?value=<WEI>` (scientific-notation wei) | URI syntax based on [ERC-681](https://eips.ethereum.org/EIPS/eip-681). The mandatory `pay-` prefix and explicit chain ID `@11155111`, scientific-notation wei requirement for `value`, rejection of duplicate `value` parameters, and exclusions of gas parameters, ENS, ERC-20 and function paths are Bawa profile restrictions, not ERC-681 or BIP-321 requirements. The amount is a suggestion. |
| TON testnet | `ton://transfer/<TESTNET_ADDRESS>`, with optional `?amount=<NANOCOINS>` (nanocoins) and `?text=<TEXT>` (URL-encoded UTF-8) | [TON Deep links](https://docs.ton.org/onboarding/wallet-apps/deep-links). The TON documentation describes `ton://transfer` as "part of the broader standard". Use `&` between query parameters when both are present. Require the full testnet address presentation; never use `bin`, `jetton` or `exp`. |
| TRX Nile | Bare 34-character Base58 address beginning with `T` ([TRON address encoding](https://developers.tron.network/docs/account)) | No `tron:` payment URI was found in the checked TRON documentation and searches. The amount stays outside the QR. Nile identity comes from wallet configuration, never from the address. |

For TON, use a full testnet address presentation, such as `kQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD5qo` or `0QC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD8dt`, never the `UQC7…` mainnet presentation.

Keep the six-field application request separate from the QR payload. Serialise only the fields allowed by the Receive QR payloads table. Retain fields not carried by that payload in the associated request, display them with the request, and communicate them separately when the payer needs them. Do not encode the checklist as an application-specific six-field QR object.

A supported amount-less payload, including TRX's address-only form, is not by itself a complete six-field request. If a scan has no associated request metadata, leave missing fields unavailable rather than assigning defaults or claiming they were verified.

Field mapping: network — BTC `tb` carries a testnet address but does not establish testnet4 (retain the selected network and compare); ETH explicit `@11155111`; TON required testnet address presentation; TRX not carried (wallet configuration). Asset — fixed by each profile (BTC/ETH/TON native only; TRX supplied from context). Recipient — carried by all four. Amount — BTC decimal BTC, ETH scientific-notation wei, TON nanocoins, TRX not carried. Memo/tag — TON `text` only; otherwise not carried. Expiry — not carried by any approved form; it lives in the request record and the request details outside the QR. "Not carried" means not carried by these approved Bawa output forms, not that an underlying protocol lacks the capability.

**Verification contract (specification, not implemented behaviour).** The contract below names `P.renderAndVerifyQr`, `P.scanPaymentRequest`, `E.parsePaymentRequest` and `E.verifyPaymentRequest` — none of those functions exists in the repo (zero hits in `apps/`, `tools/` and `test/` outside this doc), and no `tb=` or `bitcoin:?` payload code exists in `apps/web/src/`. A generated or scanned payload has no in-repo verification step; do not cite these names as code. (Correction 2026-12-01, Phase 4 Lane 4E.) The specified contract: a renderer constructs the approved payload, encodes it with the explicit error-correction setting below, decodes the actual QR output used by the UI, requires the decoded text to equal the intended payload, then parses and verifies it; a scanner supplies the decoded scanned text to the same parse-then-verify step. Do not require an external scan to equal a locally generated string. `E.verifyPaymentRequest` checks parsed fields against the approved profile, selected wallet context and any associated request record. Its result must distinguish encoded information from information supplied by configuration or the request record.

Shared checklist: (1) bind the context, selected network, asset, expected recipient, and the associated six-field request when available; (2) check actual output, for rendering, decode the actual QR, not the encoder input string, and require an exact text match; (3) parse, then verify, do not let normalisation discard information needed to reject prohibited duplicate parameters; (4) compare represented fields, recipient, network and asset against the expected context to the extent the payload represents them, applying the external-context rules where it does not (judge fields the payload does not represent using the selected wallet context and the associated request when available); (5) preserve amounts and memo text, compare carried amounts with the intended request using exact atomic-unit values, without rounding, and compare carried memo text where present; do not interpret an omitted amount as zero; for ETH verify the encoded suggestion against the intended suggestion and display its full value including order of magnitude; (6) handle off-QR information explicitly, check the associated request's expiry and reject expired requests; if no expiry or other metadata was supplied, report it as unavailable, not as verified from the QR; (7) reject failures without fallback, do not silently substitute a bare address after an encoding, decoding, parsing or verification failure, and do not turn successful verification into a "paid", "received" or "order fulfilled" state.

Per-chain verification:

| Chain | Required verification |
|---|---|
| BTC testnet4 | Require the empty-body `bitcoin:?tb=...` form. Reject `bitcoin:tb1q...` and bare `tb1q...`. Reject the whole URI for an unknown `req-` key. Reject duplicate `amount`, `label`, `message` or `pop` before normalisation can overwrite them ([BIP-321](https://github.com/bitcoin/bips/blob/master/bip-0321.mediawiki)). Interpret `amount` as decimal BTC. Compare the full decoded recipient against the selected testnet4 address; do not infer testnet4 from the URI alone. |
| ETH Sepolia | Require `ethereum:pay-<ADDRESS>@11155111`, with the mandatory chain ID. Reject a missing or different chain ID, function paths, ENS, gas parameters and ERC-20 forms. Interpret `value` as scientific-notation wei. Display the complete suggested value, retaining its order of magnitude. |
| TON testnet | Require `ton://transfer/` and the testnet address form (full `kQC7...` / `0QC7...` forms); never accept the `UQC7...` mainnet presentation for this profile. Apply the supplied nanocoin amount or text variant ([TON Deep links](https://docs.ton.org/onboarding/wallet-apps/deep-links)). Reject `bin`, `jetton` and `exp`. Compare the recipient with the selected testnet recipient. |
| TRX Nile | Require the entire payload to be a bare 34-character Base58 address beginning with `T` ([TRON address encoding](https://developers.tron.network/docs/account)); no scheme or amount query. Compare the recipient with the expected address. Establish Nile from wallet configuration, never from the address. Keep the amount outside the QR. |

Add round-trip tests for every emitted variant and rejection tests for every listed invalid form.

**Nile testnet — native TRX only.** This QR contains only an address, not a network selection. Before sending, confirm that the sending wallet is configured for Nile. Do not assume that scanning will switch a mainnet wallet to Nile.

Set QR error correction explicitly to M (ISO/IEC 18004). Do not rely on an encoder default. Decode and verify the actual output before presenting it as verified.


| Field | Meaning | When missing |
| --- | --- | --- |
| Network | Chain on which payment is expected. | Accept omission only when authoritative invoice or merchant configuration explicitly fixes the expected network (Nile in the example above); otherwise reject. Do not infer it from an address or incidental wallet defaults. Confirming that the sending wallet is configured for Nile verifies that it matches the required network; it does not establish that requirement. |
| Asset | Native currency or specific token expected. | Reject — do not assume the chain's native currency. |
| Recipient | Destination that must receive the funds. | Reject — do not substitute a default wallet address. |
| Amount in atomic units | Quantity in the asset's smallest units. | Reject — do not derive it from a balance or accept an arbitrary amount. |
| Memo/tag where supported | Chain-specific routing/reference information. | Omission from the QR does not establish that the chain lacks memo/tag support. Represent “not applicable” explicitly in your model only when the chain is known not to support it. Where supported, require an explicit value in the payment model: accept an empty string (`""`) only when authoritative recipient/invoice configuration confirms that no memo/tag is required for this payment; otherwise require a non-empty value. Reject omission from the model. |
| Expiry | Time limit for satisfying the request. | Reject — do not interpret absence as unlimited validity. |
| expected decimal precision | For token payments, record the expected decimal precision, verified under the shared identity policy. | Reject — do not accept a token payment without the expected decimal precision, verified under the shared identity policy. |

Reject ambiguous values too. Do not turn incomplete instructions into apparently valid requests by guessing.

### Treat instructions as instructions, not receipts

BIP-321 describes Bitcoin payment instructions using `bitcoin:<RECIPIENT>`, with parameters including `amount`, `label` and `message`. The wallet presents the amount as a suggestion to the payer; the URI cannot enforce settlement.

ERC-681 describes Ethereum transaction requests, including the ERC-20 `/transfer` specialisation `ethereum:<TARGET>[@<CHAIN_ID>]/transfer`. Native-currency requests express `value` in wei. For this specialisation, `<TARGET>` is the token contract, `address` is the recipient and `uint256` is the atomic amount. Request parameters are suggestions and should be presented to the user as such; the user may change them before authorising a transaction. The format has no invoice-reference field, so an ERC-20 `Transfer` log cannot by itself identify the invoice being paid.

Use these formats to communicate what to send. Neither establishes that the requested transfer happened.

### Keep three objects separate

- **The request:** store the intended terms. Your application may identify it with `<REQUEST_ID>`, but that identifier is not automatically carried on-chain.
- **The on-chain event:** assess the evidence and associate it with a particular request. Before comparing atomic amounts, derive the expected atomic amount by normalising the requested amount using the expected asset's decimal precision. Check its network, asset, recipient, atomic amount and applicable memo/tag, then apply your expiry rules. A wallet's holdings cannot show that a particular event meets those terms.
- **The fulfilled order:** record the business outcome after your application has accepted payment evidence and completed fulfilment. A matching transfer does not itself deliver goods, provide a service or update the order.

Keep explicit links between these objects. The application must define the relationship between requests, payment events and orders, including the linking fields, where the links are stored and the permitted cardinalities. Do not treat the existence of one as proof that the others exist. Creating a valid `<REQUEST_ID>` leaves it awaiting payment; creation alone records neither receipt of funds nor order fulfilment.

### Allocate addresses in your application

Bawa exposes public roots for watch-only address derivation; it does not assign addresses to payment requests. Define application policy for choosing an address, recording its reservation and making retries safe.

#### Prefer a separate address

Allocate a separate derived address to each request where practical. Attach the allocation to `<REQUEST_ID>` and keep the network, token, expected amount, expiry time and payer instructions in the request record. Payer instructions are additional request metadata, not part of the six-field schema. A bare recipient address makes reconciliation fragile without that invoice state.

#### Handle shared recipients explicitly

If requests share `<RECIPIENT>`, allocate a distinct `<MEMO_OR_TAG>` to each request and require it in the payment instructions. Use this approach only when the payment mechanism carries that field and your tracking can read it; otherwise, use a dedicated address.

For standard ERC-20 transfers, the recipient and amount arrive without an invoice identifier. A note on your invoice does not become a memo in the transfer event, so a shared recipient alone cannot identify the request.

#### Make allocation idempotent

Use `<REQUEST_ID>` as the stable allocation key within the canonical allocation namespace and an explicit chain/network scope. Resolve namespace and chain aliases to canonical identifiers before lookup or insertion: callers sharing an allocation pool on the same chain must use the same scope, while distinct chains/networks must have distinct scopes. Return the stored allocation for that scoped request key if one already exists. Otherwise, reserve an available target and save the request mapping in one atomic transaction.

Enforce two independent uniqueness constraints, not a single constraint combining the request and target:

- The request key: `(canonical namespace, chain/network scope, <REQUEST_ID>)`.
- The allocation target: `(canonical namespace, chain/network scope, address)` for dedicated allocations, or `(canonical namespace, chain/network scope, recipient, tag)` for shared allocations. Use chain-defined canonical representations for addresses, recipients, and tags; this constraint must not include `<REQUEST_ID>`.

If concurrent calls for the same scoped request race, return the committed allocation for that request rather than creating another one. If different requests race for the same target, the loser must retry target selection (or fail if no target is available); it must not return the winner's allocation.

```text
First attempt: <REQUEST_ID>
Atomic reservation: <REQUEST_ID> -> <RECIPIENT>
Return: <RECIPIENT>

Retry: <REQUEST_ID>
Stored allocation: <REQUEST_ID> -> <RECIPIENT>
Return: <RECIPIENT>
```

On retry, retrieve the saved address along with any memo/tag. Do not reserve a second address just because the caller did not receive the first response.

An allocation is not evidence of payment. Funds already held at `<RECIPIENT>` do not prove that a particular event fulfils `<REQUEST_ID>`. Keep event matching and payment confirmation as separate requirements.

Make every allocation retry for `<REQUEST_ID>` return the same `<RECIPIENT>` and leave exactly one stored reservation.

### Payment lifecycle state machine

Own this lifecycle in your application; Bawa does not enforce these transitions. Append each change with its time, reason and evidence reference. Do not treat a transaction report alone as permission to fulfil.

Start at `requested`. Enter `allocated` once the request has its receiving address or memo. Capture a report at `observed`, record basic validation (the report parses, required fields are present, and transaction references and payment fields have valid formats; this does not establish on-chain inclusion or finality) at `seen`, then bind validated network, asset, destination and memo evidence to `<REQUEST_ID>` at `matched`.

Mapping note: These are application-level states to be mapped onto the settlement states in [`MAINNET-GUIDE` section 12 ("Wallet tracking and payment monitoring")](../mainnet/MAINNET-GUIDE.md), the mainnet settlement reference. In particular, docs/07 `seen` is not MAINNET `seen`.

Apply one progression rule to the normal success path: **do not skip any applicable state to reach finalisation**, where finalisation means entering `reconciled` — process every applicable stage in order, even when evidence for several stages arrives together. The explicitly listed `manual_review -> reconciled` route is an exception to this ordering rule: after manual review confirms that the requirements for reconciliation are met, it may bypass `paid`, `claimed`, and `fulfilled` and enter `reconciled` directly.

Allow these transitions:

```text
requested -> allocated -> observed -> seen -> matched -> sufficient -> included -> confirmed -> finalized -> paid -> claimed -> fulfilled -> reconciled
matched -> underpaid
underpaid -> observed
allocated -> expired
underpaid -> expired
requested -> expired
included -> reorged
confirmed -> reorged
finalized -> reorged
paid -> reorged
claimed -> reorged
fulfilled -> reorged
reorged -> observed
expired -> late
late -> manual_review
manual_review -> observed
manual_review -> reconciled
fulfilled -> disputed
disputed -> manual_review
```

Each transition to `reorged` must append the reorg evidence to the request's history, preserving the original transition records and any earlier `paid` decision. Use `reorged -> observed` to start a linked reassessment for the same `<REQUEST_ID>` with fresh network evidence, process each applicable stage in order, and append the reassessment outcome rather than deleting or overwriting the earlier decision.

Also allow these conditional routes:

- When the acceptance deadline passes, allow `observed`, `seen`, `matched`, `sufficient`, `included`, `confirmed` and `reorged` to enter `expired`.
- For ambiguous or contradictory evidence, allow `observed`, `seen`, `matched`, `underpaid`, `sufficient`, `included`, `confirmed`, `reorged`, `finalized`, `paid` or `claimed` to enter `manual_review`.

Treat these routes as a whitelist of permitted transitions, not a completeness claim about all possible state/report combinations; no unlisted transition is permitted. Read-only replay of a matching stored finalisation outcome after a lost response is outside this section 11 machine, not an additional transition: it must not change state, issue another credit, or repeat a finalisation effect (see [Resolve stored outcomes after a lost response](#resolve-stored-outcomes-after-a-lost-response)). A duplicate report is an identical replay of an already-recorded report; keep the request in its current state when such a replay arrives. A second distinct report of the same event is not a duplicate and must be evaluated under these routes. The monitoring cutoff remains unspecified: application policy must define it relative to the acceptance deadline, including whether and for how long monitoring continues after that deadline.

### Checks and exception handling

#### Follow normal progression

- At `matched`, compare the validated total with the requested amount and choose `underpaid` or `sufficient`. Route top-ups back through `observed` for validation and matching.
- Require canonical block inclusion (verified membership of the payment transaction in a block on the network's currently accepted canonical chain) before entering `included`.
- Require the configured per-chain confirmation criterion (a required canonical-confirmation count or equivalent chain-native confirmation evidence) to be satisfied before entering `confirmed`.
- Require the chosen chain-finality test (verify that the payment block is covered by a finalized checkpoint or equivalent consensus-finality evidence, or satisfies an explicitly configured reorganization-risk policy for a probabilistic-finality chain) to pass before entering `finalized`.
- At `paid`, record application acceptance.
- At `claimed`, record an exclusive, durable fulfilment reservation: an atomic, persistent claim keyed by `<REQUEST_ID>`, enforced by a uniqueness constraint or compare-and-set, with a single authorised delivery owner and the same claim reused on retries.
- At `fulfilled`, record completed delivery: the promised goods, service or credit has been delivered in full, with the completion result durably recorded against `<REQUEST_ID>` and its reservation.

#### Handle `confirmed -> reorged`

When the supporting block leaves the canonical chain, enter `reorged` and invalidate its confirmation credit without deleting its history. If the transaction reappears, return through `observed`, repeat matching and amount checks, then rebuild inclusion, confirmation and finality evidence.

#### Handle `allocated -> expired`

When the acceptance deadline passes, record expiry and retain the address/memo mapping. Stop automatic acceptance, but keep monitoring. Do not treat a later receipt as making the request retrospectively timely.

#### Handle `expired -> late`

Record newly discovered payment evidence as `late`, then enter `manual_review`. Do not finalise automatically.

From `manual_review`, restart only an unfulfilled request at `observed`, following a recorded approval that explicitly covers any deadline exception. Take the restarted request through every normal check. Do not jump directly from review to `finalized`, `paid` or `fulfilled`.

#### Handle `fulfilled -> disputed`

Append the dispute while preserving the delivery record and original stored result. Keep contrary evidence alongside them and flag the disagreement as a discrepancy. Continue into `manual_review`.

Do not silently replace the result or repeat delivery. The no-repeat-delivery rule is application policy. Do not restart the payment route during post-fulfilment review.

#### Close at `reconciled`

Compare the evidence with the recorded outcome and retain the audit decision. Before closing from `manual_review`, require either:

- A documented decision not to fulfil.
- Resolution of an already-fulfilled order's dispute.

Keep unresolved discrepancies under review. Retain resolved discrepancies and their original evidence.

Treat `reconciled` as terminal audit closure, not another word for successful payment. Allow no outgoing transitions. For later findings, create a linked review case rather than rewriting the closed record.

**Expected:** an ordered history for `<REQUEST_ID>`, with every required check recorded, late payments routed to review, and no fulfilment authorised by observation alone.

Next: §12 covers chain-specific matching in depth.
## 12. Observation and chain-specific matching

In this section you will learn chain-specific matching for Bitcoin, EVM tokens, TRON and TON, the confirmation thresholds, reorg handling, amounts, top-ups, expiry and the price-quote policy.

Treat the matching rules in this section as application policy built on Bawa's tracking definitions (docs/06): the application decides how to apply the chain-specific event keys and confirmation policies.

Deduplicate observations using a chain-specific event key (see [docs/06, line 697](../06-tracking/README.md)), then require an unambiguous link to a payment request. Look up stored requests in the relevant chain/network using an explicit request ID, a persisted event-to-request mapping, or the destination together with any request-specific memo, tag or reference. Apply the available identifiers together and require exactly one consistent candidate. If no request matches, leave the observation unmatched; if multiple requests match or identifiers conflict, keep it unresolved until additional request-specific evidence resolves the ambiguity. Do not break ties by amount or timing alone. Compare the destination, asset and atomic amount with the request, validate the fields below, and apply your confirmation/finality policy before accepting a match (see [docs/12, line 523](../12-chain-registry-and-assets/README.md)).

### Bitcoin

Read transaction outputs from a node or a node-backed address indexer.

- Use `(<CHAIN>, <TXID>, <OUTPUT_INDEX>)` as the event key. When comparing with a watch-scoped Bitcoin key, map `watch` to its configured chain/network (`<CHAIN>`) and retain the transaction ID and output index. A watch identifier is not a chain identifier; this is a scope mapping, not an exact schema match.
- Allocate a separate address to each request.
- Verify the network, transaction ID, output index, destination script/address and atomic amount, then check block inclusion and the per-chain confirmation criterion ([Bitcoin confirmation guidance](https://bitcoin.org/en/you-need-to-know#instant-transactions-are-less-secure)).
- Use the assigned address to identify the request and the output key to identify the payment observation.

Treat a mempool output as an attempted payment, not confirmation. Block inclusion can still be reversed by a reorganisation ([Bitcoin confirmation guidance](https://bitcoin.org/en/you-need-to-know#instant-transactions-are-less-secure)). Identify the particular paying output; do not substitute an address balance for that identification.

### EVM tokens

Use [`eth_getLogs`](https://ethereum.org/developers/docs/apis/json-rpc/#eth_getlogs) on the intended network, filtering by the expected token contract and ERC-20 `Transfer` signature.

- Use `(<CHAIN_ID>, <TX_HASH>, <TRANSACTION_EVENT_INDEX>)` as the event key.
- Verify the node's chain ID, emitting contract, event signature, sender, recipient, atomic token amount, transaction hash, transaction event index and block number/hash.
- Enforce any sender restriction: if the request specifies an allowed sender address, require the ERC-20 `Transfer` event's `from` address to match it.
- Reject non-canonical logs and logs whose [`removed` flag](https://ethereum.org/developers/docs/apis/json-rpc/#eth_getfilterchanges) is `true`.
- If an accepted log is subsequently removed, invalidate that observation and reassess the request.

Distinguish the block views and removal signal:

- `latest` follows the current head without guaranteeing finality.
- Where supported, `safe` denotes a view selected by the [fast-confirmation rule](https://github.com/ethereum/consensus-specs/blob/master/specs/bellatrix/fast-confirmation.md) that remains reorganisable in principle.
- `finalized` reflects acceptance by validators representing [at least two-thirds of total staked ETH](https://github.com/ethereum/consensus-specs/blob/master/specs/phase0/beacon-chain.md#justification-and-finalization), weighted by stake rather than validator count.
- A `removed` flag set to `true` reports removal during a reorganisation.

Give each request its own deposit address. A standard token-transfer event contains no invoice reference: a shared recipient and matching amount do not establish unique invoice attribution.

### Tron

Read indexed transaction records and contract events, including execution results and block/finality state ([TRON transaction-information response](https://developers.tron.network/reference/gettransactioninfobyid)).

- For token events, use `(<NETWORK>, <TXID>, <EVENT_INDEX>)` as the event key. Use a stable transaction-local event position for `<EVENT_INDEX>`, never a pagination offset.
- For top-level native transfers on TRON, use `(<NETWORK>, <TXID>, <CONTRACT_INDEX>)` in a separate namespace. The contract index identifies the top-level transfer operation within the transaction. Internal transfers require their own identifier.
- Check the network, transfer contract/type, recipient, atomic amount, successful execution, block number/hash and confirmed or solidified state.
- For tokens, also verify the expected token contract and decoded transfer event. TRON hex addresses carry the `0x41` prefix; normalise hex and Base58 presentations to one canonical form before comparing the expected token contract with the log emitter address. This `0x41` normalisation applies to the token-contract comparison, not the recipient check.

If several requests fit, do not guess. Treat an indexed transaction as evidence of visibility, not successful execution or finality ([TRON broadcast documentation](https://developers.tron.network/reference/broadcasttransaction), [transaction-information response](https://developers.tron.network/reference/gettransactioninfobyid)). Do not treat a latest-block result as solidified merely because the indexer returned it ([TRON consensus](https://developers.tron.network/docs/concensus)).

### TON

Read the receiving account's transactions and inbound messages through a node/API or indexer.

- Use `(<NETWORK>, <ACCOUNT_ADDRESS>, <LT>, <TX_HASH>)` as the native-receipt key. `<LT>` is the receiving transaction's logical time.
- Check the network, exact recipient, inbound atomic value, transaction identity, execution/bounce outcome and block/finality state ([TON transaction finality](https://docs.ton.org/foundations/messages/overview)).
- Verify a credited, non-bounced inbound payment. Do not treat a sender-side transaction alone as proof of receipt.
- Use a dedicated address to identify the request. For a shared address, require the exact assigned comment/memo as part of the request-matching key. Do not use the memo in place of transaction identity.
- Retain the wallet contract type and wallet ID used to derive the address. Recreating the wallet with different settings can produce a different destination ([TON wallet contracts](https://docs.ton.org/contracts/standard/wallets/comparison)).

If you cannot reach a chain feed, leave the outcome unknown. Missing observations do not establish that nothing was paid.

**Expected:** repeated polls produce one record per qualifying event, tied to one request, with validated fields and a recorded confirmation/finality state.

### Confirmation thresholds

**ILLUSTRATIVE application policy — not Bawa behaviour.** Choose your own value bands, risk limits and waiting times; never transplant these thresholds blindly. Treat “confirmed” as meaning that your policy passed, not that reversal is impossible. Settlement states are defined in the [MAINNET-GUIDE §12 state table](../mainnet/MAINNET-GUIDE.md); event identity is defined in [docs/06, line 697](../06-tracking/README.md).

For BTC, count blocks, including the inclusion block. Elsewhere, **1** means one successful event inclusion satisfying the stated chain condition.

| Chain | Low | Ordinary | High |
| --- | --- | --- | --- |
| BTC | **1** — avoids mempool-only acceptance; reversal risk remains. | **3** — lower end of the deposit range, balancing delay and risk. | **6** — more accumulated work protects larger exposure, but remains probabilistic. |
| EVM (Ethereum) | **1 `latest` inclusion** — accepts head-reorg risk for small amounts. | **1 `safe` inclusion** — stronger consensus assurance than the latest head. | **1 `finalized` inclusion** — requires protocol finality for larger exposure. |
| TRX | **1 successful inclusion** — faster, but explicitly provisional. | **1 solidified inclusion** — waits for the protocol's quorum. | **1 solidified inclusion plus independent verification** — same finality, better protection against faulty node data. |
| TON | **1 verified masterchain anchor** — uses protocol finality rather than arbitrary depth. | **1 verified anchor** — ordinary value does not change the finality rule. | **1 verified anchor plus independent verification** — checks observation errors rather than inventing extra finality. |

For BTC, retail guidance gives **0–1**, deposits at exchanges **3–6**, and major settlements **6+** ([Bitcoin confirmation guidance](https://en.bitcoin.it/wiki/Confirmation)). More depth reduces reversal probability; a displaced transaction can later return in another block.

Treat Ethereum's views as gates, not fixed depths: verify that the payment block belongs to the chosen view ([Ethereum consensus specification](https://ethereum.github.io/consensus-specs/specs/phase0/fork-choice/)). Use separate settlement rules for other EVM networks, including upstream finality where relevant.

For TON, require a verified finalised masterchain reference covering the payment's shard block; this is the anchor ([TON finality and proof-verification documentation](https://docs.ton.org/foundations/proofs/overview)).

Apply TRON's confirmation rules: solidification requires block production by at least **19 different Super Representatives**, each at the target height or higher ([TRON consensus documentation](https://developers.tron.network/docs/concensus)). This usually takes roughly a minute on mainnet. Broadcast `true` acknowledges completion of the call, not inclusion, execution success or solidification. Check execution success separately using the solidified transaction-info response: the top-level `result` must not be `FAILED`, and `receipt.result` must be `SUCCESS`. Neither field alone proves solidification.

### Reorg handling

Keep observation status (`seen`, `included`, `confirmed`, `finalized`, `reorged`) separate from business status (`expired`, `late`, `manual_review`, `paid`). Persist event identity, block hash and height, claim linkage and policy version. See [MAINNET-GUIDE §12 state table (lines 1460–1469)](../mainnet/MAINNET-GUIDE.md#L1460-L1469).

Compare stored block hashes with the canonical chain. Do not rely solely on removal notifications.

When an event is removed:

- For `seen` or `included`, retain the removed block observation as `reorged` and withhold acceptance. Return to `seen` only after you actually observe the transaction pending again.
- For `confirmed`, mark it `reorged`, revoke eligibility and freeze outstanding fulfilment. Reverse provisional credits through compensating entries, preserving the confirmation history.
- If the event is claimed or `paid`, suspend the claim’s chain backing while retaining its allocation and audit trail. Block duplicate settlement. If goods have already been delivered or a payout is irreversible, trigger `manual_review`. Changing a database flag cannot undo an external action. See [MAINNET-GUIDE, line 1487](../mainnet/MAINNET-GUIDE.md#L1487), on preserving the earlier decision, including an earlier `paid` decision, when evidence becomes `reorged`.

If an event is reported as removed from a `finalized` or solidified view, also pause automated settlement and trigger `manual_review` with independent verification (see [MAINNET-GUIDE, line 1487](../mainnet/MAINNET-GUIDE.md#L1487)). This is a defensive fallback for an anomalous reported view or a broken finality assumption, not normal reorg handling.

For ordinary reorg recovery (see [MAINNET-GUIDE §12 state table, lines 1460–1469](../mainnet/MAINNET-GUIDE.md#L1460-L1469)):

Before replay, invalidate orphaned inclusion and confirmation state and suspend acceptance for affected records. After replay and before restoring eligibility, recheck affected records and rebuild derived totals rather than retaining an invalid settled label.

1. Find the common ancestor, rewind the scan cursor and replay canonical blocks.
2. Reconcile pending and replacement transactions, then re-match idempotently.
3. If `<TXID>` returns, verify its new block hash and execution. Rebuild depth from its new inclusion and reapply the threshold.
4. Reassess `expired`/`late` status against the original deadline before restoring eligibility; any reorg-induced transition into or out of `late` is application policy.

**Expected:** Removing a `confirmed` test event suspends acceptance; its canonical return restores eligibility only after policy checks, without duplicate credit or fulfilment.

### Amounts, top-ups and expiry

Use `<CONFIRMED_ATOMIC>` as the watcher’s combined value of transfers matching a deposit. Each accepted event contributes its atomic-unit amount once, however often its notification arrives.

Define the amount policy in your application. Calculate with integers in the requested asset’s atomic unit; convert only for display. Choose and document `<TOLERANCE_ATOMIC>` as a non-negative value smaller than `<EXPECTED_ATOMIC>`. Choose zero if no shortfall is acceptable.

Set:

```text
<THRESHOLD_ATOMIC> = <EXPECTED_ATOMIC> - <TOLERANCE_ATOMIC>
```

The amount check passes when `<CONFIRMED_ATOMIC> >= <THRESHOLD_ATOMIC>`. Apply timing rules and top-up permission as well. This threshold belongs to your application, not a wallet specification.

Calculate `<SHORTFALL>` as `<EXPECTED_ATOMIC> - <CONFIRMED_ATOMIC>` and `<EXCESS>` as `<CONFIRMED_ATOMIC> - <EXPECTED_ATOMIC>`, clamping each at zero. Keep any tolerated shortfall visible; acceptance does not rewrite the received amount.

For these worked amounts, assume the events match `<REQUEST_ID>` and are accepted before expiry. The examples use Bawa totals with application-policy outcomes; the two-part example assumes top-ups are enabled.

- **Exact:** One accepted transfer of `<EXPECTED_ATOMIC>` gives `<CONFIRMED_ATOMIC> = <EXPECTED_ATOMIC>`. Shortfall and excess are zero; the amount qualifies.
- **Underpaid:** One transfer of `<EXPECTED_ATOMIC> - <SHORTFALL>`, where `<SHORTFALL> > <TOLERANCE_ATOMIC>`, leaves the total below `<THRESHOLD_ATOMIC>`. Keep the request underpaid while its window remains open.
- **Overpaid:** One transfer of `<EXPECTED_ATOMIC> + <EXCESS>`, with positive `<EXCESS>`, clears the threshold. Record the excess separately.
- **Two-part top-up:** `<PART_A_ATOMIC> = <EXPECTED_ATOMIC> - <SHORTFALL>` remains insufficient when `<SHORTFALL> > <TOLERANCE_ATOMIC>`. A separate accepted event of `<PART_B_ATOMIC> = <SHORTFALL>` completes the amount: `<CONFIRMED_ATOMIC> = <PART_A_ATOMIC> + <PART_B_ATOMIC> = <EXPECTED_ATOMIC>`.

Allow multiple transfers to settle a request only when top-ups are enabled. For these examples, treat a timely, confirmed overpayment as fulfilling the request without an automatic excess refund.

### Expiry and late payments

Define expiry and late-payment handling as application policy. Record a deadline for `<REQUEST_ID>` and retain the record after expiry. Your deadline does not stop blockchain transfers.

Distinguish these conditions using the section 11 machine states and amount fields (`<EXPECTED_ATOMIC>`, `<CONFIRMED_ATOMIC>`, `<THRESHOLD_ATOMIC>`, `<SHORTFALL>`, `<EXCESS>`):

- No funds yet while the window is open: `requested` or `allocated`, with `<CONFIRMED_ATOMIC> = 0`.
- A deposit awaiting confirmation: `observed`, `seen`, `matched`, `sufficient` or `included`, not yet `confirmed`.
- Full payment accepted before expiry: `confirmed`, with `<CONFIRMED_ATOMIC> = <EXPECTED_ATOMIC>`.
- Excess payment accepted before expiry: also `confirmed`, with `<CONFIRMED_ATOMIC> > <EXPECTED_ATOMIC>`. Record `<EXCESS> = <CONFIRMED_ATOMIC> - <EXPECTED_ATOMIC>`; there is no separate excess-payment node.
- Partial payment while the window is open: `underpaid` once the partial amount is confirmed, with `0 < <CONFIRMED_ATOMIC> < <THRESHOLD_ATOMIC>`.
- Underpayment after closure: `expired`, with `<CONFIRMED_ATOMIC> < <THRESHOLD_ATOMIC>`; do not continue in `underpaid` after the deadline.

Represent partial and late payments with machine states and excess payments with amount fields rather than one paid/unpaid flag.

Use this expiry flow. Here, `pending` is shorthand for the section 11 states `requested` or `allocated`, not a separate machine state:

`requested` / `allocated` → (deadline passes before acceptance) → `expired` → (new matching payment found; classify it as late) → `manual_review`

Route newly discovered payments on `expired` requests to `manual_review`, even when their value brings the total above the threshold. Do not finalise automatically.

Before deciding, check:

- The request, deposit and asset match.
- Event uniqueness, acceptance and confirmations.
- The total, tolerance and top-up permission.
- Payment and discovery times against the deadline.
- Check whether late acceptance is authorised. The merchant or its designated approver must authorise it through a documented late-acceptance policy or an explicit, recorded approval for this payment before release.
- Earlier fulfilment or refunds, and whether fulfilment remains possible.

Release only when the amount meets policy and late acceptance is authorised. If fulfilment cannot proceed, refuse it and record the reason and your decision about the received funds.

Refund only an authorised amount to an independently verified destination. A refund requires a new transfer. Record the outcome.

Before approving the refund, confirm the complete destination with the authorised refund recipient through an authenticated channel reached using independently verified contact details. Do not rely solely on the refund request, transaction history or original sending address. A reviewer other than the transfer preparer must compare the full address and any required memo/tag against that confirmation and check that the receiving wallet or service supports the asset on the selected network.

Accept the destination only when the recipient is authenticated, all routing details match the independent confirmation, and asset/network compatibility is confirmed. Record the verification source, method, evidence, reviewer and time. Hold the refund if any check is missing, inconsistent or inconclusive; repeat verification whenever the destination or routing details change.

Move `<REQUEST_ID>` to manual review (`manual_review`) when a late top-up is found, even if the total meets `<THRESHOLD_ATOMIC>`. Leave `<CONFIRMED_ATOMIC>` unchanged if that event is delivered again.

### Price quote policy and state handling

This section is canonical for price quote policy rules. For the overview, see section 3, [Price quote policy overview](#price-quote-policy-overview).

Define quote policy in your application; it is not a Bawa feature. Bawa does not define a price API.

Freeze a quote snapshot into the payment request before presenting the amount. Keep live price collection separate from payment calculation and blockchain watching. Use the frozen amount in the watcher; do not let a market move change what the payer was asked to send.

Preserve these seven fields together as the pricing and acceptance subset of the canonical request-field list below. The quoted atomic amount is the request’s amount in atomic units, not a separate amount:

1. **Quote timestamp:** Record the time the quoted rate refers to. Use it to establish the quote’s age and pricing moment. Do not give a cached rate a fresh timestamp when you read it.
2. **Price source:** Record the provider and feed or currency pair used, so you can identify where the rate came from when providers disagree.
3. **Quoted price:** Store the exact conversion rate, including currencies and direction, so both sides can reproduce the calculation.
4. **Quoted atomic amount:** Store the exact integer amount requested, so what the payer was asked for remains clear regardless of decimal formatting.
5. **Expiry:** Record the limit of the quote’s validity to show how long the rate was offered. Expiry belongs to the request record and must also be persisted for token payments. Do not leave an open-ended price promise.
6. **Rounding rule:** Record the precision, direction and stage of rounding to explain any smallest-unit difference between the conversion result and the payable amount.
7. **Acceptance/tolerance rule:** Record the permitted deviation, if any, and its units. Do not choose acceptance standards after seeing the payment.

Document rounding and tolerance as application policy, then preserve the applied rules with each quote. Apply rounding when calculating the atomic amount, not when displaying it.

Store amounts as integers in the relevant atomic unit: BTC satoshis, EVM token base units, TRON token/base units or TON nanotons. Use human-readable decimals for presentation only; do not let formatting determine what is owed or tolerated.

Re-pricing during a payment check breaks the link between the amount requested and the amount assessed; the stored request can no longer explain the decision. Re-quote only where explicit business rules, disclosed to the payer, allow it. A request term is a recorded condition of a payment request, such as the quoted rate or required atomic amount. Record the replacement quote in a new, immutable version of the same request; retain the previous version and its frozen snapshot unchanged and make the changed terms visible to the payer. Never silently overwrite the original quote.

Set a freshness limit for prices used at request time. If the feed is unavailable or stale and no fresh snapshot is available, either withhold the request or use an existing snapshot. If you use a stale snapshot, clearly mark the quote as stale to the payer, show its age and retain its original timestamp. Never invent a replacement price.

During watching, switch to a fallback feed only for new market data. Do not alter the frozen quote, including its recorded source, rate or atomic amount. Feed failover is not a re-quote.

Next: §13 handles duplicates, disputes and refunds.
## 13. Duplicate payments, disputes and refunds

In this section you will learn to make finalisation replay-safe, resolve stored outcomes after a lost response, distinguish extra money from a replay, keep dispute evidence, and refund through a separate payment.

Treat everything in this section as application policy, not Bawa behaviour.

### Make finalisation replay-safe

Expect repeat observations from polling, retries, restarts, duplicated webhooks, rescans, multiple workers and indexer replays.

1. Observe the transfer and establish its identity using the network, `<TXID>` and the relevant output or transaction event index. Identify the actual transfer; do not rely on a callback identifier alone. See [event identity](../06-tracking/README.md#L697).
2. Persist the event and claim fulfilment atomically in a database transaction. Enforce a unique event constraint on the transfer identity and use a conditional claim on `<REQUEST_ID>`. See [fact keying](../06-tracking/README.md#L697).
3. Let only the successful claimant, or a recovery worker that atomically takes ownership of the same pending claim, fulfil and then record the final state. Use an expiring ownership lease or equivalent recovery mechanism so a crash cannot strand a committed claim. Make other workers consult the existing state instead of starting another fulfilment. See [the payment lifecycle state machine](#payment-lifecycle-state-machine).

Commit local credit atomically with its outcome. Include the event, claim and final state in that transaction: a crash before commit rolls everything back; after commit, workers read the recorded outcome instead of issuing another credit.

For external fulfilment, use a durable outbox and an idempotent receiver. An outbox is a database table of pending fulfilment commands, durably committed in the same transaction as the event and claim. Give each request's fulfilment command a stable idempotency key based on `<REQUEST_ID>`; recovery and retries must reuse that key and payload. Send commands only after the transaction commits. The receiver must atomically commit the side effect with its durable idempotency record and result, or provide equivalent replay-safe recovery; duplicate commands must return the recorded result without repeating the effect.

After a crash following a committed claim but before dispatch, recover ownership and send the existing outbox command. After a crash following fulfilment but before finalisation, query the receiver or retry the same command with the same key to recover its result without repeating fulfilment. On confirmed success, atomically mark the outbox command complete and record the request's final state. Keep unconfirmed work pending for recovery; sending a command or receiving a timeout is not proof of fulfilment.

Apply `paid` only as a conditional forward transition permitted by the lifecycle state machine. Replayed `paid` for a request already `paid` or in a later/final state leaves that state unchanged and must not create another claim or outbox command. It may wake recovery of existing pending work, but must not reopen completed fulfilment. Do not dispatch goods again when a `paid` notification is replayed.

### Resolve stored outcomes after a lost response

If finalisation completes but its response is lost, resolve the stored outcome first on retry. The authoritative replay source is the durable finalisation record committed for the original request together with any credit or other finalisation effects. That record must bind the request identifier and finalisation idempotency key to the outcome-affecting inputs, payment-evidence references, and returned result. Associate the retry with the original attempt using the same request identifier and key; similar payment details or the current lifecycle state are not sufficient.

A result matches only if the record identifies the same request and finalisation operation, the retry's outcome-affecting inputs and evidence references match those recorded, and the saved result agrees with the authoritative payment evidence and committed effects. Return that stored result without another credit, state change, or repeated finalisation effect. This read-only replay is outside the section 11 [payment lifecycle state machine](#payment-lifecycle-state-machine), not an additional permitted transition.

If no authoritative record can be resolved, the association is ambiguous, or the inputs do not match, do not guess a result or infer that finalisation failed. Resolve the original attempt before any further finalisation; any subsequent state-changing processing must follow the permitted lifecycle routes and is not authorised by this replay procedure.

If any saved outcome contradicts the evidence, preserve both and flag a discrepancy for review. Do not quietly replace the result.

### Distinguish extra money from replay

Retain every distinct transfer (see the docs/06 event-identity passages at [line 697](../06-tracking/README.md#L697) and [line 697](../06-tracking/README.md#L697)). A timely, confirmed overpayment fulfills `<REQUEST_ID>` in the `confirmed` state; record the excess separately and flag it for review without routing the request away from settlement. Route a second distinct payment against `<REQUEST_ID>` to review rather than ordinary settlement (see the [payment lifecycle state machine](#payment-lifecycle-state-machine)).

Use idempotent invoice creation (a create-or-return-existing operation keyed by a stable, persisted idempotency key for each logical invoice request; retries and concurrent calls with the same key must return the same provider invoice ID rather than create another invoice) to prevent accidental reissue, and reconciliation to detect multiple payments.

### Keep evidence for disputes and refunds

Keep the request’s agreed asset, network, amount and destination alongside transaction evidence ([persist raw observations first](../06-tracking/README.md#10-persist-first-reconcile-later)), confirmation status ([confirmation/finality policy](../12-chain-registry-and-assets/README.md#L523)) and the claim, credit and fulfilment history. Append review decisions and their reasons without erasing earlier evidence.

- **Wrong asset:** Hold the payment for review (see the [payment lifecycle state machine](#payment-lifecycle-state-machine)). Compare the requested and received asset identifiers, including token contract identifiers where relevant, against transfer logs or outputs ([comparison policy](../12-chain-registry-and-assets/README.md#L523)). Record the amount and asset precision. Do not rely on matching names or tickers.
- **Wrong network:** Do not automatically settle the intended-network request (see the [payment lifecycle state machine](#payment-lifecycle-state-machine)). Give the reviewer the expected and observed chain identifiers, transaction evidence, destination and confirmation status ([confirmation/finality policy](../12-chain-registry-and-assets/README.md#L523)), plus evidence that the operator controls the funds on the observed chain. To establish control, have the reviewer map the observed-chain destination to the operator’s wallet or custody account and verify current spending or recovery authority for the received asset on that chain. For a self-managed wallet, issue a fresh, expiring, single-use nonce challenge containing `<REQUEST_ID>`, `<TXID>`, the observed chain identifier and destination; verify a chain-supported, non-transaction signature against the destination’s spending authority or the contract’s on-chain recovery authority, including any multisig requirements. For custodial funds, retrieve records through the operator’s authenticated provider account or obtain independently authenticated provider confirmation identifying the account, destination, chain and asset and confirming the operator’s withdrawal or recovery authority. Attach the proof, verification method and result to the review; an address match or explorer balance alone is insufficient. If no supported method establishes control, record it as unverified.
- **Wrong amount:** Compare the expected amount with the total of distinct eligible transfers, counting each once and using consistent asset units ([comparison policy](../12-chain-registry-and-assets/README.md#L523)). Retain the calculation, precision and agreed fee or tolerance rules. Hold shortfalls for review and explicitly flag excess funds as overpaid or under review (see the [payment lifecycle state machine](#payment-lifecycle-state-machine)).
- **Sender unknown:** Do not automatically return funds to a transaction’s source address; it may be a service wallet. Require authenticated claimant evidence linked to `<REQUEST_ID>` and `<TXID>`, corroborating payment records and verified return instructions. Do not treat transaction visibility alone as proof of entitlement. To authenticate the claimant, require fresh re-authentication to the pre-existing request or payer account, or an expiring, single-use challenge sent to a payer contact independently verified from existing request/payment records, never solely from claim-supplied details. Corroborate payment ownership by verifying a chain-supported, non-transaction signed challenge from the self-custody sending wallet, with `<REQUEST_ID>`, `<TXID>`, the observed chain identifier and a fresh, expiring nonce in the signed payload. For service-wallet payments, obtain confirmation through an independently verified provider channel that the withdrawal belongs to the claimant’s authenticated service account; do not require control of the shared source wallet. Match the corroborating records to the transaction’s chain, amount and destination, confirm return instructions through the authenticated claimant channel, and retain the evidence and authentication/verification results against both identifiers. If authentication or payment linkage cannot be verified, record the claim as unverified.

### Refund through a separate payment

Treat each refund as a fresh outgoing payment requiring independent authorisation. Leave the original payment record unchanged. Create a linked refund record with its own approval, status and eventual `<REFUND_TXID>` (see the [MAINNET-GUIDE section 12 state table](../mainnet/MAINNET-GUIDE.md#L1460-L1469)).

Require the approval to cover the asset, network, destination, amount and fees. Verify custody and recovery feasibility before promising repayment, particularly for wrong-asset or wrong-network cases.

Record the original transaction reference, actual asset and token contract where applicable, network, receiving address, settlement status and available balance. Identify the key holder or custodian and verify their authority and practical ability to access and transfer the funds. For custodial holdings, obtain the custodian’s confirmation of custody and recovery support; an explorer balance alone is not evidence of recoverability. Document the supported recovery route, recoverable amount, required fees, prerequisites and restrictions.

Accept recovery as feasible only when custody and access are evidenced, a documented and approved recovery route can deliver the authorised asset and amount on the approved network to the independently verified destination, and sufficient funds are available for the refund and approved fees. If access, recovery support, funding or a required third-party action remains unconfirmed, record the case as pending and escalate for review. Do not promise repayment or initiate a recovery or refund transfer until these criteria are met.

Apply atomic claiming and idempotent execution to refunds too, so a retry cannot send another payment (see the [payment lifecycle state machine](#payment-lifecycle-state-machine)).

**Expected:** Replays and a lost-response retry leave one credit and one fulfilment, enforced by section 13's replay-safe protocol (unique event constraint, conditional claim, stable idempotency key and durable outbox); distinct extra funds remain flagged, and any refund has separate approval and a linked outgoing-payment record.

Next: §14 assembles the watcher and the reconciler.
## 14. Watcher and reconciler

In this section you will learn the watcher and reconciler as a three-sided check, a worked recovery, the audit trail, and the generic watcher loop.

Treat everything in this section as application policy, not Bawa behaviour.

Use the watcher to report current observations ([polling guidance](../06-tracking/README.md#4-make-polling-recoverable)). Use the reconciler to replay a bounded chain range, check persisted state, and restore omitted entries or correct obsolete ones. Keep the watcher catching new activity beyond the replay's endpoint; use the reconciler to catch missed payments and reorganisation-related changes within its range (see the [payment lifecycle state machine](#payment-lifecycle-state-machine)). Do not treat fresh observations as proof that earlier database history is correct. Watch frequently and reconcile periodically.

Retain chain-specific checkpoints separately from endpoint-specific pagination state, with explicit resume boundaries:

- **Bitcoin:** retain both the block height (scan position) and block hash (block identity and checkpoint for hash-based RPCs such as `listsinceblock`). For partial-block progress, also retain the transaction index and transaction ID. After fully processing height `h`, scan heights `h + 1` through target height `H`, inclusive: the checkpoint is excluded and the target is included. Within a block, resume after the saved transaction; if an endpoint includes the saved block or transaction, replay that boundary with deduplication.
- **EVM:** retain the last fully processed block number and block hash, plus transaction/log indices for partial-block progress. Before resuming, compare the saved hash with the canonical block hash at that number; on a mismatch, rewind to a verified canonical checkpoint and replay. Block height alone is not reorg-aware.
- **Solana:** retain the slot and signature as a checkpoint, but follow the queried method's pagination contract. A `(slot, signature)` pair is not a universal paginator: `getSignaturesForAddress`, for example, uses signature-based `before`/`until` bounds rather than a slot cursor.
- **XRPL:** retain the validated ledger index; for within-ledger progress, identify the transaction by its hash and its position by metadata `TransactionIndex`. For `account_tx`, use the returned opaque `marker` with the same account, ledger bounds and query direction; a transaction hash is not that endpoint's continuation token.
- **Cosmos:** retain the height checkpoint and the selected endpoint's pagination state. SDK key-pagination endpoints return `pagination.next_key` for use as the next request's `pagination.key`; CometBFT `tx_search` uses `page`/`per_page`. Keep the endpoint, filters, ordering and any fixed height/range with that state; pagination state is not interchangeable across endpoints.

Store the height reached by the latest successful reconciliation, or its chain equivalent, separately from watcher progress. Advance it only when the whole range succeeds and writes are durable. After downtime, restart from a conservative earlier boundary. Do not substitute timestamps for chain cursors.

### Three-sided check

Choose confirmation requirements, amount tolerances and late-payment treatment. Check the request's recorded terms against unique matching events that satisfy the confirmation policy, then compare the resulting entitlement (the amount or credit the request is entitled to after matching and applying the confirmation policy) with the stored outcome ([reconciliation](../12-chain-registry-and-assets/README.md#L523)).

Recheck individual matches as well as the accepted total. Count each event once: re-observing it must not add its value again.

Commit the stored outcome atomically with the credit or an outbox entry (see the [payment lifecycle state machine](#payment-lifecycle-state-machine)). Enforce a stable credit idempotency key for that entitlement, including in downstream consumers. Derive the key from the request identifier and finalisation operation, as for the outbox key in section 13. Never generate a fresh credit key per reconciliation run.

### Worked recovery

`<REQUEST_ID>` expects `<AMOUNT>` of `<ASSET>` on `<NETWORK>` at `<DESTINATION>`. The watcher was offline when `<TXID>` paid `<AMOUNT>` at `<HEIGHT>`. The database still records no payment.

1. Replay the inclusive range `<SAFE_HEIGHT>` through `<END_HEIGHT>`, containing `<HEIGHT>`. `<SAFE_HEIGHT>` is the first height given by the restart/rewind rule below; for this targeted repair, move it earlier if needed to include `<HEIGHT>`, but not before the configured first tracked height. `<END_HEIGHT>` is the canonical chain-tip height captured at replay start; keep both bounds fixed for the second replay.
2. Find the missing event during replay and restore its record.
3. Check the restored event. It matches the request and meets `<CONFIRMATION_POLICY>`, so the stored outcome needs correction (see the [MAINNET-GUIDE section 12 state table](../mainnet/MAINNET-GUIDE.md#L1460-L1469)).
4. Record the corrected finalisation and `<CREDIT_ID>` under `<IDEMPOTENCY_KEY>`.
5. Replay the same range a second time. Retain that credit rather than issuing another.

### Audit trail

Maintain an append-only journal with UTC timestamps, source, actor/job identity and schema/software versions. Record `schema_version` as SemVer (`MAJOR.MINOR.PATCH`) and `software_version` as SemVer with immutable build metadata (`MAJOR.MINOR.PATCH+git.<full-commit-SHA>`). Schema MINOR changes may only add optional fields; PATCH changes must leave field structure and meaning unchanged; removals, required-field additions and type/meaning changes require a new MAJOR. Each software release must declare supported read/write schema majors. Readers must tolerate unknown optional fields within supported majors, but reject unsupported majors or invalid required fields without advancing checkpoints. Decode historical entries according to their recorded schema version; never relabel them with a newer version. Preserve original decisions when correcting them ([persist first; reconcile later](../06-tracking/README.md#10-persist-first-reconcile-later)).

Before scanning, log the run ID, trigger, input checkpoint, configured reorg-safety rewind depth `R` as an explicit block count, and inclusive range bounds. Assign each scan invocation an immutable UUIDv4 `run_id` and include it in every journal entry for that invocation; retries and resumed invocations receive new IDs and link to the preceding invocation through `parent_run_id`. Use trigger values `scheduled`, `manual`, `event` or `recovery` (including retries/resumes), recording the schedule/job identifier, requesting actor, originating event ID or parent run ID, respectively. Encode checkpoints as JSON objects containing `schema_version`, `source`, `scope` (the account/ledger/stream identifier), `partition` (a string identifier, or `null` if unpartitioned), `cursor_format` (`name@MAJOR.MINOR.PATCH`) and `cursor`. The cursor is a lossless opaque string encoding the next unprocessed position, including any pagination or ordering tie-breaker state; `null` means no saved checkpoint. Cursor-format versions follow the schema compatibility rules, and unsupported formats must stop processing without checkpoint advancement. Never reuse a checkpoint across sources, scopes or partitions. Record each range's `unit`, `start` and `end` in the checkpoint's source/scope/partition, with explicit half-open bounds `[start,end)` (start inclusive, end exclusive). Use `utc_time` for RFC 3339 UTC timestamp strings ending in `Z`, preserving source precision, or `block_height`/`record_offset` for nonnegative decimal integer strings; never mix units within a range. After durable processing, append the run's comparisons, repairs, errors, completion status and safe checkpoint: the end height of the last batch in the contiguous, fully processed prefix of the scan, with all event records and resulting outcome and credit updates durable. Never advance a checkpoint across an incomplete batch. After downtime, let `C` be the last persisted safe checkpoint height and `S` the configured first tracked height; restart at `max(S, C - R)` (inclusive), rewinding `R` block heights before `C` and reprocessing unfinished work. If no checkpoint exists, start at `S` ([checkpointing](../06-tracking/README.md#L744)).

Retain the linked payment records in causal order ([persist raw observations first](../06-tracking/README.md#10-persist-first-reconcile-later)):

1. **Request:** `<REQUEST_ID>`, creation/revision history, chain/network, asset identifier, base-unit amount, recipient, required memo/tag, validity limits and policy snapshot.
2. **Observation:** `<TXID>`, chain/network and native event/output/transaction-event identity ([docs/06, line 697](../06-tracking/README.md#L697)), cursor, block/slot/ledger identity, canonicality status, payer/recipient, asset, amount and memo/tag. Keep transaction/receipt and inclusion/checkpoint evidence supporting chain inclusion and confirmations.
3. **Match decision:** request–event link, deduplication key ([docs/06, line 697](../06-tracking/README.md#L697)), evaluated confirmations, accepted/rejected/pending status and reason, tied to the policy version.
4. **Reconciliation/finalisation:** accepted event set, total, database before/after values, discrepancy and repair, resulting status and decision reason.
5. **Credit and settlement:** credit ID, idempotency key, journal amount/asset, reversals or adjustments, and the quote ID linking the credit to the retained quote snapshot. Each retained allocation record must contain its allocation ID, source credit ID, allocated amount/asset and target `<SETTLEMENT_LINE_ID>`. A settlement-line record, identified by `<SETTLEMENT_LINE_ID>`, is a retained record for one item in a settlement, containing the parent settlement ID, gross amount/asset, fees and net value. Link each line to the retained parent settlement record, including its status and any execution reference, so a credit can be traced through its allocations and settlement lines into settlement ([docs/12, line 523](../12-chain-registry-and-assets/README.md#L523)).
6. **Refunds:** any refund record described in section 13, including refund ID, amount/asset, status and any execution reference, linked to the original credit, any affected allocations and settlement lines, and the corresponding reversal or adjustment journal entries.

Keep enough detail for a reviewer to verify inclusion and policy acceptance at the recorded checkpoint, reconstruct the distinct accepted total, check finalisation and follow the credit through allocations into settlement and any refunds. Retain the linked quote snapshots, settlement-line and parent settlement records, and refund records as part of the audit trail; IDs alone are not sufficient. Use run history to establish scanned coverage, and credit keys and journal entries to show that replay did not pay twice.

Replay the worked range twice and check that it leaves one accepted event, one credit and a traceable request-to-settlement record chain. The single accepted event and single credit are enforced by section 13's replay-safe protocol (unique event constraint, conditional claim, stable idempotency key and durable outbox).

### Watcher loop (generic)

Run the background watcher on a 60-second cycle (see the [bounded back-off polling policy in docs/06](../06-tracking/README.md#4-make-polling-recoverable)). Give each deposit check its own error boundary. Do not let one bad deposit, failed chain lookup or broken price feed stop the loop or block other deposits. Do not rely on catching errors only around the whole cycle: that can leave the watcher running while it skips the remaining checks after a failure.

Visit these four branches in this order on every cycle:

1. **Pending or underpaid direct deposits:** fetch transaction data using the chain-specific lookup, match the expected payment and total the matching payments. Apply that chain's confirmation policy. Claim a ready deposit atomically before fulfilling its order; otherwise, leave it pending or underpaid.
2. **Expired deposits:** run a short scan for late payments, record any newly discovered payment evidence as `late`, then move the deposit into the manual-review state (`manual_review`). Leave the order for review rather than treating expiry handling as successful payment completion.
3. **External invoice recovery:** query the issuing external invoice provider’s authoritative invoice store, via that provider’s invoice API, for paid invoices and recover orders whose finalisation is still outstanding (see the [MAINNET-GUIDE section 12 state table](../mainnet/MAINNET-GUIDE.md#L1460-L1469)). Send these orders through idempotent finalisation, not a separate invoice-only route to fulfilment.
4. **Slow-path pending payments:** run the slow-path lookup for payments still pending. Leave unresolved payments pending and send recovered evidence to the same finalisation path.

In your own watcher, keep the states separate, isolate failures within individual checks, and use the same finalisation gate whenever any branch is ready to fulfil (see the [payment lifecycle state machine](#payment-lifecycle-state-machine)). Distinguish finding evidence, waiting for readiness, holding for review and completing an order.


Next: §15 states who owns derivation and token identity.
## 15. Derivation ownership and token identity

In this section you will learn who owns derivation decisions, how token identity is established, and where this chapter's rules end and the registry's begin.

Bawa owns the derivation explanation and reference implementation; the application owns orders, payment records, quoting, address allocation, matching, confirmations, reconciliation and fulfilment.

Keep Bawa as the canonical home for the [derivation explanation and reference implementation](../06-tracking/README.md#7-gap-limits-and-discovering-an-hd-wallet). For applications that need a local copy, the recommended design is to copy and package that reference during the build and treat the result as generated deployment output. Never hand-edit the copied tooling in place.

Keep orders, payment records, quoting, address allocation, matching, confirmations, reconciliation and fulfilment in the application. Use Bawa for the reusable derivation reference, not the payment workflow. End the wallet/key layer at the account-level public root. Start the application layer with that root; no step in it needs a spending key.

Treat a token’s ticker as a label, not an asset identifier. Unrelated contracts can share a symbol, including on the same network, and a familiar symbol can appear on several chains. A ticker cannot identify the asset being paid.

For each payment request, including token payments, persist at least the following canonical fields (see [section 11’s canonical request fields](#make-all-six-fields-explicit)). Quote timestamp, price source and quoted price apply when a conversion quote is used:

1. network/chain ID;
2. asset type;
3. token contract or chain-specific asset address, where applicable;
4. expected decimal precision;
5. recipient address;
6. amount expressed in atomic units;
7. any required memo or tag;
8. expiry (the request-level validity deadline);
9. quote timestamp;
10. price source;
11. quoted price;
12. rounding rule;
13. acceptance/tolerance rule.

Use [Trust Wallet Assets](https://github.com/trustwallet/assets) for presentation metadata, token lists and logos, not as evidence that a payment has settled. Base settlement on a verified chain event checked against the requested network and token contract or equivalent asset address. Never accept a matching symbol or metadata entry as settlement evidence.

For related testing and troubleshooting guidance, see Android guide §I.8 (“Testnet integration pass”) and Web guide §K.4 (“Why does the wallet look empty after restore?”).

No local chain stage is implemented for any chain in the Web validation draft. There is no regtest, signet or local-node mode for Bitcoin, Ethereum, TRON or TON. See Web guide §H and open item OI-049.


### Invoice and payment page from one purchase record

Generate the invoice and the payment page from the same purchase record, so the two can never disagree. The record carries: a human invoice number, the merchant name, the line item (label), a reference or order id, the exact amount due (and a fiat equivalent when priced), the network, the receiving address, the status, and — once paid — the amount paid, any amount remaining, the transaction hash and an explorer link. This is the field shape hosted invoice products expose (number, amount due/paid/remaining, line items, status); a client-side wallet can state all of it from the payment link itself, with a printable view and a copyable text invoice instead of a server PDF or an emailed receipt.

Auto-detect the purchase instead of retyping it. A merchant system links to the create flow with the purchase in the URL — amount, label and reference directly, or item + price + quantity, or a list of line items summed with exact decimal arithmetic — and the form fills itself; an explicit auto flag generates the invoice and payment page immediately once the wallet is unlocked. Merchant options that a link can honestly carry: reference, merchant name (bounded branding: name and initial avatar, no free-form styling), an https return URL used after a confirmed payment (payment facts appended for reconciliation, labelled unverified because anyone can craft them), a support contact shown in the partial, expired and overpaid states, and an underpayment tolerance so exchange-fee shaving does not strand a payment as partial. Confirmation counts stay pinned by policy; a merchant setting must never lower them below the settlement rule.

Name the states a payer can actually reach: waiting, detected/confirming, paid, underpaid with the remainder (the QR then asks for the remainder only), overpaid, expired on legacy links, and paid after expiry. New payment pages need not expire at all — when they do not, no countdown is shown; a countdown belongs only to links that carry an expiry. What a client-side page cannot do must not be implied: no webhooks, no server verification, no single-use links, no automatic refunds, no emailed receipts. The merchant verifies amount and address on-chain before fulfilling.

Next: §16 lists the sources.
## 16. Sources

In this section you will find the sources for this chapter.

Use primary sources for technical claims. Check each source live at the time of writing:

- [BIP-174](https://github.com/bitcoin/bips/blob/master/bip-0174.mediawiki)
- [BIP-371](https://github.com/bitcoin/bips/blob/master/bip-0371.mediawiki)
- [BIP-321](https://github.com/bitcoin/bips/blob/master/bip-0321.mediawiki)
- [Bitcoin Core output descriptors](https://github.com/bitcoin/bitcoin/blob/master/doc/descriptors.md)
- [ERC-681](https://eips.ethereum.org/EIPS/eip-681)
- [Trust Wallet Assets](https://github.com/trustwallet/assets)

