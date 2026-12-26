# Architecture Decision Records

This directory holds the architecture decision records (ADRs) for the Bawa
repository. An ADR is a short, dated record of one architectural decision:
the context that forced the choice, the options that were considered, the
decision that was taken, and the consequences that follow from it. Each ADR
is a historical record. Once a decision is recorded, the record is not
rewritten to match later events. If a decision is later reversed,
superseded, or spent, the change is recorded as a dated amendment or a new
ADR, and the original file is marked so a reader can see its current
standing at a glance.

## How to read an ADR

Every record in this directory follows the same shape:

1. **Status** — `accepted`, `superseded`, `spent`, or `proposed`. A
 superseded record names the ADR that replaced it. A spent record is one
 whose decision no longer has live effect because the work it governed is
 finished or the constraint it answered no longer exists.
2. **Context** — the situation that made a decision necessary, with the
 facts, dates, and constraints a later reader needs to understand why
 the question was asked at all.
3. **Decision** — what was decided, stated plainly and completely.
4. **Options considered** — the alternatives that were weighed, including
 the ones that were rejected, with the reason each one lost.
5. **Consequences** — what follows from the decision, both the intended
 effects and the costs or obligations it creates.

## Index

| ADR | Decision | Status |
| --- | -------- | ------ |
| [0001](0001-wallet-core-pin.md) | Pin `@trustwallet/wallet-core` exactly (current web pin 4.11.1) | Accepted |
| [0002](0002-ai-wallet-builder.md) | The repository is the source of truth for an AI wallet builder; token-ui is the web foundation, Tether WDK Starter is the Android UI reference | Accepted |
| [0003](0003-mainnet-first.md) | Mainnet is the primary network; testnets are for testing only | Accepted |
| [0004](0004-monorepo-by-deployable.md) | One repository organised by deployable (`apps/web`, `apps/android`); `packages/` only when a second consumer exists | Accepted |
| [0005](0005-adopted-libraries.md) | Five scoped, pinned libraries for mnemonic, decimal, and wording support; Wallet Core stays the sole signing engine | Accepted |
| [0006](0006-use-case-split.md) | The guide is split into ten numbered sections (`docs/01`–`docs/10`) | Superseded by [0010](0010-guide-scope-extension.md) |
| [0007](0007-price-feed-provider.md) | CoinGecko is the default price feed, with CoinLore, DexScreener, TonAPI, and Coinbase as fallbacks | Accepted |
| [0008](0008-ecdsa-residual-risk.md) | Accept the residual risk of the unpatched `ecdsa` 0.19.2 advisory, with a guard test and a review date | Accepted |
| [0009](0009-fetchjson-no-retry.md) | `fetchJson` makes one attempt with a 10-second timeout and never retries | Accepted |
| [0010](0010-guide-scope-extension.md) | The guide scope extends to `docs/01`–`docs/16`, plus the web, Android, and mainnet guides and the implementation plan | Accepted |
| [0011](0011-e2e-root-base-build.md) | The end-to-end harness runs against the root-base build (`build:e2e` / `preview:e2e`) | Accepted |

## Adding a new ADR

Copy the shape above. Number the record with the next free four-digit
number, in the order decisions are recorded, and add its one-line summary
to the index table in this file. Never renumber an existing record: the
number is part of the record's identity, and other documents, commits, and
programme notes cite it. If a new decision replaces an old one, mark the
old record superseded and name the new record in its status line; do not
delete or silently rewrite the old record.

## What this directory does not hold

These records cover architecture decisions only. Product and process
decisions that are not architectural live in the guide itself, in
`docs/DECISIONS.md`, or in the dated programme reports under
`docs/archive/`. Decisions that were made and then reversed are kept here
with their superseded marking, so the reasoning behind the reversal stays
findable.
