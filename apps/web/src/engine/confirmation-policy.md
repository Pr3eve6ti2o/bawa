# Confirmation policy: Tron and TON

This document defines how the wallet decides that a transaction on Tron
(TRX) or Toncoin (TON) is confirmed — that is, how it decides the network
has accepted the transaction and it will not be reversed. Read this before
changing any confirmation logic: the rules below are the wallet's contract
with the user about what "confirmed" means, and a change here changes what
the transaction screens promise.

## Contents

- [Scope](#scope)
- [Terms](#terms)
- [Tron confirmation policy](#tron-confirmation-policy)
- [TON confirmation policy](#ton-confirmation-policy)
- [Code mapping](#code-mapping)
- [Null-field semantics](#null-field-semantics)
- [Observation shapes](#observation-shapes)
- [Wiring into the payment pages](#wiring-into-the-payment-pages)
- [What is not in this document](#what-is-not-in-this-document)

## Scope

This document covers confirmation for Tron and TON only. EVM chains
(Ethereum and the EVM-compatible chains) confirm by block confirmations
and are covered by their own logic in the engine; Bitcoin confirms by
block confirmations through its adapter. This document does not cover
them. It also covers only the policy — the rule for when a transaction
counts as confirmed. The code that applies the policy lives in
`src/engine/confirmation-policy.ts`, and the tests that pin it live in
`src/engine/confirmation-policy.test.ts` (65 tests at the time of this
rewrite, verified first-hand against the code at main `5937f5d4`).

## Terms

- **Confirmation.** The wallet's judgement that a transaction is final
  enough to show as confirmed. It is a policy decision, not a property of
  the network: different wallets can apply different confirmation rules to
  the same chain.
- **Solidified block (Tron).** A Tron block that 19 of the 27
  Super Representatives (SRs) have agreed on. Super Representatives are
  the 27 elected block producers that run the Tron network; when 19 of
  them have signed off on a block, the network treats it as irreversible
  for practical purposes.
- **Masterchain (TON).** TON's main chain, which coordinates the
  workchains. A masterchain sequence number (seqno) is a height on that
  chain: a higher seqno means a later state.
- **Out-message (TON).** A message a TON transaction sends out — for
  example, the transfer to the recipient. A delivered out-message proves
  the transaction's effect happened, not just that the transaction was
  recorded.
- **`contractRet` (Tron).** A field in Tron's transaction info that
  reports the contract execution result. The value `SUCCESS` means the
  contract call (for example, a transfer) executed without error.

## Tron confirmation policy

A Tron transaction counts as confirmed when both of these hold:

1. **The block containing it is solidified.** 19 of the 27 Super
   Representatives have agreed on the block. The wallet checks the
   solidified block number against the block that contains the
   transaction: the transaction is in a solidified block when its block
   number is at or below the solidified height.
2. **`contractRet` is `SUCCESS`.** The contract call executed without
   error. A transaction in a solidified block whose contract call failed
   is not confirmed as a successful transfer — it is confirmed as a
   failed one, and the screens must say so rather than showing it as a
   completed payment.

Both conditions are required. Solidification alone proves the transaction
is on the chain; it does not prove the transfer happened. `SUCCESS` alone
proves the call executed; it does not prove the result is irreversible.
Together they prove a successful, irreversible transfer.

## TON confirmation policy

A TON transaction counts as confirmed when both of these hold:

1. **A masterchain sequence-number anchor exists.** The wallet records
   the masterchain seqno at the time the transaction is observed, then
   requires one later seqno: the anchor proves the network has moved past
   the state in which the transaction was seen. One anchor plus one later
   seqno is the rule — not a count of workchain blocks, which would be
   the wrong chain to measure on.
2. **A delivered out-message exists.** The transaction's out-message —
   the transfer itself — is observed as delivered. This proves the
   transaction's effect happened, not merely that the transaction was
   recorded in a block.

Both conditions are required, for the same reason as on Tron: the anchor
proves finality, the out-message proves effect.

## Code mapping

The policy is implemented in `src/engine/confirmation-policy.ts`. This
table maps each rule to the code that applies it, so a reader can go from
the policy to the implementation without searching.

| Rule | Code |
| --- | --- |
| Tron solidified-block check (19 of 27 SRs) | `confirmation-policy.ts` — the Tron solidification check |
| Tron `contractRet` must be `SUCCESS` | `confirmation-policy.ts` — the Tron contract-result check |
| TON masterchain seqno anchor (1 anchor + 1 later seqno) | `confirmation-policy.ts` — the TON anchor check |
| TON delivered out-message | `confirmation-policy.ts` — the TON out-message check |
| Null-field handling (see below) | `confirmation-policy.ts` — the observation normalisation |
| Payment-page wiring (see below) | The payment pages, via the policy's public functions |

The tests in `src/engine/confirmation-policy.test.ts` pin each rule,
including the boundary cases: a transaction one block above the solidified
height is not confirmed; a `contractRet` of anything other than `SUCCESS`
is not a successful confirmation; a TON observation with an anchor but no
later seqno is not confirmed; a TON observation with no delivered
out-message is not confirmed.

## Null-field semantics

The network's answers are not always complete. A transaction-info
response can have fields that are null, missing, or zero, and the policy
must say what each of those means rather than leaving it to the caller.
The rules are:

- **A missing block number is not a confirmation.** If the wallet cannot
  tell which block contains the transaction, it cannot tell whether that
  block is solidified, so the transaction is unconfirmed — not "probably
  confirmed".
- **A missing `contractRet` is not `SUCCESS`.** The absence of a result
  is not a successful result. A Tron transaction with no `contractRet`
  field is unconfirmed.
- **A missing masterchain seqno is not an anchor.** A TON observation
  with no seqno cannot anchor anything, so it is unconfirmed.
- **A missing out-message list is not a delivered out-message.** No
  observed out-message means the effect is unproven, so the transaction
  is unconfirmed.
- **Zero is a value, not a missing field.** A block number of 0, or a
  seqno of 0, means the genesis state, not "unknown". The code must
  distinguish null and missing from zero, and the tests cover the
  distinction.

In every case the direction is the same: when the evidence is absent, the
wallet says "not confirmed" and keeps waiting. It never treats missing
evidence as confirmation.

## Observation shapes

An "observation" is one check of a transaction's state: a snapshot the
wallet takes when it asks the network about a transaction. Each
observation records the fields the policy needs — block number, solidified
height, `contractRet`, masterchain seqno, and out-messages — plus when the
observation was taken. The policy is applied to observations, not to live
network calls directly, so the same policy can be tested against recorded
observations without touching the network. The test suite does exactly
this: it feeds recorded observations to the policy functions and asserts
the confirmation verdict for each one.

The observation shapes are defined in `confirmation-policy.ts`. A new
field needed by the policy is added to the observation shape first, with
its null semantics stated here, and only then used by the policy code.

## Wiring into the payment pages

The confirmation policy is wired into the payment pages, where it decides
when a payer's payment counts as confirmed and the merchant can treat the
purchase as paid. The wiring was recorded as C-M07 (the confirmation
policy's payment-page integration) and 1C-F01 (the follow-up fix to that
integration). The payment page polls the policy: it observes the
transaction, applies the policy, and moves the payment from "waiting for
confirmation" to "confirmed" only when the policy says so. Until then the
page says it is waiting, with the reason visible — it never shows a
payment as confirmed while the policy is still waiting.

## What is not in this document

- **No Kotlin mirror exists.** An earlier note suggested the policy might
  be mirrored in the Android (Kotlin) code. That was corrected on
  2026-12-02: there is no Kotlin mirror, and this document is the only
  statement of the policy. Any Android confirmation logic must be written
  against this document, not against a mirror that does not exist.
- **The profiles' stale notes.** Some profile documents carry older notes
  about this policy. Where a profile note disagrees with this document,
  this document wins: it is the policy's home, and the profiles are
  stale. The stale notes are recorded here so a reader who finds them
  knows they are stale, not authoritative.
- **EVM and Bitcoin confirmation.** Covered by their own logic, not by
  this document (see Scope above).

## Where to look next

- `src/engine/confirmation-policy.ts` — the implementation.
- `src/engine/confirmation-policy.test.ts` — the 65 tests that pin the
  policy.
- `docs/adr/0003-mainnet-first.md` — the mainnet decision this policy
  serves.
- `docs/adr/0009-fetchjson-no-retry.md` — the single-attempt fetch rule
  the policy's network calls follow.
