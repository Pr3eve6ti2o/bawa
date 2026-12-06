# Repository and tool map

## Contents

- [Who this document is for](#who-this-document-is-for)
- [Terminology](#terminology)
- [1. What this document decides](#1-what-this-document-decides)
- [2. Choose by job](#2-choose-by-job)
- [3. Repository and tool map](#3-repository-and-tool-map)
- [4. One-sentence decision rule](#4-one-sentence-decision-rule)
- [5. Selection method](#5-selection-method)
- [6. Current infrastructure examples](#6-current-infrastructure-examples)
- [7. Independent verification: bip_utils](#7-independent-verification-bip_utils)
- [8. Trust Wallet Assets is a metadata repository, not a wallet](#8-trust-wallet-assets-is-a-metadata-repository-not-a-wallet)
- [9. Tool map: ownership and limits](#9-tool-map-ownership-and-limits)
- [10. Canonical pricing note](#10-canonical-pricing-note)
- [11. Sources](#11-sources)
- [12. Repositories and services the wallet and guide actually draw from](#12-repositories-and-services-the-wallet-and-guide-actually-draw-from)

## Who this document is for

This document is for a reader who needs to pick the right repository or tool for a wallet job — and to know where that tool's responsibility ends. After reading it you will be able to choose by job instead of by familiarity, state the one-owner-per-job boundary for every tool Bawa uses, run the version-record runbook when you pin a dependency, and explain why price figures appear in exactly one place in the guide set.

**Prerequisites.** You should know the standards from [docs/01](../01-fundamentals/README.md) (BIP-32/39/43/44/49/84, SLIP-0010/0044/0132) at least by name, because §2 and §3 choose tools against those standards. You should also know the chain scope in [docs/02](../02-chains/README.md) — a tool chosen for "Bitcoin" and a tool chosen for "EVM" are different jobs.

**Scope.** This document selects repositories and tools, with their responsibilities and limits. It is a decision table, not a runnable recipe: check each tool's own documentation and the relevant Bawa call site before using it. The registry lives in `docs/12`, Wallet Core and independent verification in `docs/11`, chain guidance in `docs/02`, and the free-or-paid decision tables in [FREE-PAID-GUIDE.md](../FREE-PAID-GUIDE.md). Prices are governed by §10: they appear in exactly one place in the guide set, as a dated snapshot, and nowhere else.

## Terminology

- **Owner (one owner per job):** the single tool or repository responsible for a job. When two tools could do a job, this document names one owner; the other is not used for that job, even if it can do it.
- **Recommended:** a sensible place to start for this specific job — not the only valid choice, and not an endorsement beyond the job named.
- **Pin:** the exact version (and lockfile entry) a build uses. A pin is verifiable; a version range is not.
- **Reference/test layer:** code that checks behaviour against published vectors. It never becomes a second production engine.
- **Indexer:** a service that makes blockchain history searchable. An RPC node reads current state; an indexer answers "what happened to this address".
- **Self-host:** running the service on your own infrastructure instead of a vendor's, trading operational cost for privacy and control.

## 1. What this document decides

In this section you will learn the one rule that governs the whole document — one owner per job — and what 'recommended' does and does not mean.

Choose one owner per job. “Recommended” means a sensible place to start for this specific job, not the only valid choice.

Use this document to select repositories and tools, with their responsibilities and limits. Use `docs/12` for the registry, `docs/11` for Wallet Core and `docs/02` for chain guidance.


Next: §2 chooses tools by job, starting from the standards.
## 2. Choose by job

In this section you will learn to choose a tool by the job it does, starting from the standard that defines the job — not from the tool you already know.

Learn the standards first: [BIP-32](https://github.com/bitcoin/bips/blob/master/bip-0032.mediawiki), [BIP-39](https://github.com/bitcoin/bips/blob/master/bip-0039.mediawiki), [BIP-43](https://github.com/bitcoin/bips/blob/master/bip-0043.mediawiki), [BIP-44](https://github.com/bitcoin/bips/blob/master/bip-0044.mediawiki), [BIP-49](https://github.com/bitcoin/bips/blob/master/bip-0049.mediawiki), [BIP-84](https://github.com/bitcoin/bips/blob/master/bip-0084.mediawiki) and SLIP-0010/0044/0132 are the source of truth for the scheme, not a random GitHub implementation.

- **Small JavaScript BIP implementation:** use `@scure/bip39` and `@scure/bip32` (`paulmillr/scure-bip39`, `paulmillr/scure-bip32`) for a small, auditable library surface.
- **Broad multi-chain key functionality:** use Trust Wallet Core, an open-source, cross-platform, low-level wallet library documenting support for more than 130 blockchains. It handles keys, derivation, addresses and signing primitives — not blockchain indexing.
- **Bitcoin-specific application code:** use bitcoinjs-lib for transaction and address tooling in a JavaScript app, plus Bitcoin Core for the actual node and wallet environment.
- **EVM application library:** use viem (`wevm/viem`) for RPC, ABI, accounts and clients, plus ethers (`ethers-io/ethers.js`) for Ethereum/EVM integration. Use the [ethers documentation](https://docs.ethers.org/v6/).
- **Solana application access:** use Solana Kit (`anza-xyz/kit`), the modern JavaScript SDK, plus the [official Solana documentation source](https://github.com/solana-foundation/solana-com/blob/main/apps/docs/content/docs/en/index.mdx). Do not follow old web3.js v1 tutorials blindly for new work.
- **TON:** use the [TON-native SDK family](https://docs.ton.org/applications/sdks).
- **Cosmos/IBC metadata:** use the Cosmos Chain Registry (`cosmos/chain-registry`) for chain, asset and IBC metadata, plus CosmJS (`cosmos/cosmjs`) for accounts, signing and chain interaction.
- **Cardano:** use the Cardano CIPs plus Cardano-native tooling, especially CIP-1852 and CIP-0003.
- **Polkadot/Substrate:** use the Substrate/polkadot.js ecosystem. Respect its cryptographic and SS58 conventions.
- **Hardware signer:** use the Trezor firmware/software ecosystem (`trezor/trezor-firmware`) plus the [Ledger developer ecosystem](https://developers.ledger.com). Treat the signing device as a separate trust domain, rather than as another library in a web server.
- **Local EVM development:** use Foundry/Anvil for local EVM chains and testing, not mainnet infrastructure.
- **Public blockchain data:** use the official explorer or RPC for quick manual verification. Account for privacy and rate limits.


Next: §3 is the full decision table.
## 3. Repository and tool map

In this section you will find the full decision table: job, recommended project, what it is good at, when not to use it, and its cost.

| Job | Recommended project | What it is good at | When not to use it | Cost and notes |
| --- | --- | --- | --- | --- |
| Read the wallet standards | BIPs/SLIPs | Normative derivation rules | Never replace the standards with a blog post | Free |
| BIP-39 implementation | paulmillr/scure-bip39 | Small, focused BIP-39 | Do not assume BIP-39 defines chain-specific paths | Open source |
| BIP-32 implementation | paulmillr/scure-bip32 | Focused HD derivation | Not a blockchain SDK | Open source |
| Broad multi-chain wallet crypto | trustwallet/wallet-core | Keys, derivation, addresses, signing primitives across many chains | Not an RPC/indexing layer | Open source; Bawa pins 4.9.3 in its reference runtime |
| Bitcoin app library | bitcoinjs/bitcoinjs-lib | Bitcoin transaction/address tooling | Not a universal wallet SDK | Open source |
| Bitcoin full node | bitcoin/bitcoin | Full chain validation, node/wallet | Heavy for a simple personal tracker | Open source; storage/bandwidth required |
| Bitcoin indexed API | Blockstream/esplora | Address/UTXO/transaction history | Bitcoin/Liquid-centric | Open source; can self-host |
| Bitcoin indexed server | spesmilo/electrumx | Efficient history queries on top of a full node | Operationally heavier than a hosted API | Open source |
| EVM application layer | wevm/viem | RPC, ABI, accounts, clients | Not a general indexer for every chain | Open source |
| EVM application layer | ethers-io/ethers.js | Ethereum/EVM integration | Not your indexer or node | Open source |
| Solana application layer | anza-xyz/kit | Modern Solana JavaScript SDK | Do not follow old web3.js v1 tutorials blindly for new work | Open source |
| TON low-level SDK | @ton/core | TON primitives and contracts | Do not invent Bitcoin-like abstractions for TON | Open source |
| Cosmos metadata | cosmos/chain-registry | Chain, asset, IBC metadata | Not a wallet signer | Open source |
| Cosmos JavaScript | cosmos/cosmjs | Accounts, signing, chain interaction | Not a generic multi-chain key engine | Open source |
| Cardano standard | Cardano CIPs | Key derivation/address policy | Do not substitute BIP-44 assumptions | Free specs |
| Substrate accounts | polkadot-js | sr25519/ed25519/ecdsa plus SS58 | Not a Bitcoin-style xpub system | Open source |
| XRP app access | XRPLF/xrpl.js | XRPL client/wallet functionality | Not a universal blockchain SDK | Open source |
| Hardware signer | Trezor | Hardware-rooted signing workflow | Do not use as merely a software crypto library | Hardware plus open-source components |
| Hardware signer | Ledger | Secure signing plus device UX | Device-app development has its own SDK/review model | Hardware plus developer stack |
| Local EVM development | Foundry/Anvil | Local EVM chains and testing | Not mainnet infrastructure | Open source |
| Public blockchain data | Official explorer/RPC | Quick manual verification | Privacy- and rate-limit-sensitive | Usually free for modest manual use |


Next: §4 compresses the method into one sentence.
## 4. One-sentence decision rule

In this section you will learn the single sentence that summarises the whole selection method — standards decide, libraries implement, chain SDKs handle semantics, nodes read state, indexers answer history.

“Use a standards document to decide the rule, a mature crypto library to implement the rule, a chain-native SDK to handle chain semantics, an RPC/node to read current state, and an indexer/database when you need searchable history.”


Next: §5 gives the five-step selection method and the version-record runbook.
## 5. Selection method

In this section you will learn the five-step method for selecting a tool, and the version-record runbook that turns step 3 into auditable evidence when you pin a dependency.

1. Start with the standard or official chain rule.
2. Find the canonical or mature implementation.
3. Check releases, tests, dependencies and maintenance.
4. Verify the package solves the layer you actually need.
5. For money-moving software, verify critical behaviour with an independent implementation or reference vector.

**Version-record runbook**

For each audit pin, expand step 3 into these checks and keep a record. Work from the pinned release, not a different release or the default branch.

1. **Check releases.** Match the exact version you intend to pin to the release it came from. Record both the version and the release identifier.
2. **Check tests.** Find the tests and reference vectors covering the behaviour you need at that release. Run the relevant tests and record their names, commands and results. Note coverage gaps. If you cannot run a test, record that rather than treating it as passed.
3. **Check dependencies.** Inspect the release’s dependency declarations and any lockfiles. Record its dependencies and resolved versions; distinguish those from allowed version ranges.
4. **Check maintenance.** Read the release history, repository activity and handling of relevant issues. Record the maintenance state you observe and what you based it on.

Use a record with these fields:

```text
Project/package:
Version:
Release:
Tests covering this pin:
Test commands and results:
Coverage gaps:
Dependencies and resolved versions:
Maintenance state and basis:
```

Repeat the checks when you change the pin. Mark anything you cannot establish as unknown rather than inventing a value.

Next: §6 snapshots the current infrastructure providers.
## 6. Current infrastructure examples

In this section you will find a dated snapshot (5 October 2026) of the infrastructure providers in use, and where the free-or-paid decision tables live.

Snapshot: 5 October 2026. See §10 for the pricing rule. For the Free/Paid decision tables per chain and per service — which option is free, which is paid, what the limit is, and what to do when the free tier runs out — see [Free or Paid](../FREE-PAID-GUIDE.md).

| Provider | Entry point | Typical reason |
| --- | --- | --- |
| Public explorer/RPC | Public access | Learning, manual verification, small personal tools |
| Alchemy | Free tier | EVM RPC and small applications |
| Infura | Core tier | EVM RPC |
| Chainstack | Developer tier | Multi-chain hosted RPC |
| Helius | Free tier | Solana RPC/data |
| Ankr | Freemium (free key, 200,000,000 credits/month) for the Advanced API; PAYG above that | Variable usage and indexed APIs; Base history source |
| GetBlock | Published paid tiers | Multi-chain hosted RPC |
| QuickNode | Paid plans | RPC/Streams and larger workloads |
| Moralis | - | Higher-level wallet/token/NFT data |
| Self-hosted | Infrastructure cost | Privacy, control, custom indexing |


Next: §7 covers independent verification with bip_utils.
## 7. Independent verification: bip_utils

In this section you will learn how bip_utils serves as the independent reference for derivation schemes, and the boundary that keeps it in the test layer and out of production.

Use bip_utils as your independent reference for overlapping derivation schemes and public test vectors. It supports BIP-32, BIP-39, BIP-44, BIP-49, BIP-84, BIP-86, SLIP-0010, and CIP-1852, among many chain-specific systems.

Keep it in the test/reference layer only — not as a second production wallet engine beside Wallet Core. See `docs/11-trust-wallet-and-independent-verification`.


Next: §8 separates the Assets metadata repository from the wallet.
## 8. Trust Wallet Assets is a metadata repository, not a wallet

In this section you will learn why Trust Wallet Assets must never be confused with a wallet, and how the four responsibilities — keys, metadata, state, application records — stay separate.

Trust Wallet Assets (`trustwallet/assets`) holds token metadata, logos, and token lists. Do not use it for wallet derivation, key management, signing, or transaction handling.

Keep these responsibilities separate:

- **Wallet Core:** keys, derivation, and signing.
- **Assets:** token metadata, logos, and token lists.
- **RPC/indexer:** blockchain state and history.
- **Your application:** allocation, orders, and payment reconciliation.

Next: §9 states the ownership boundaries and the evidence limits.
## 9. Tool map: ownership and limits

In this section you will learn the ownership boundaries for each tool, what Bawa actually adopted in the web wallet, what evidence is still missing, and the three review checks that enforce the boundaries.

One owner per job; do not treat any tool as a complete wallet backend. These boundaries are maintainer policy, not verified isolation. Enforce them by reviewing the call sites.

| Job | Tool | Boundary | Exclusion |
| --- | --- | --- | --- |
| Keys, derivation, addresses, signing primitives | Wallet Core | Handles secret material; review the code before claiming isolation | No node communication, balance retrieval, or transaction broadcasting |
| Independent scheme verification | bip_utils | Separate differential/reference test harness; published vectors or clearly marked placeholders only | Not a second production engine |
| Token/asset metadata, logos, token lists | Trust Wallet Assets | Metadata input, not signing authority; calls must receive no secret material | Not a wallet or signing library; not an authority on balances here |
| Balances/history; submission through an RPC | RPC/indexer | Application service/data boundary; calls must receive no secret material | No key custody or signing role here; check the provider's supported operations; do not assume an indexer supports broadcasting |
| Application records | Application DB | Application storage boundary; calls must receive no secret material | Not a signing engine or an authority on chain state in this design |

**Adopted in the web wallet (2026-11-19):** `@scure/bip39` 2.4.0 (MIT) is installed in `apps/web` for validation, test vectors and docs examples only — see `apps/web/src/wallet/bip39-validation.ts`; Trust Wallet Core 4.9.3 WASM remains the production mnemonic engine and is not replaced. `bip39` 3.1.2 (ISC, bitcoinjs) is a devDependency test oracle only (`apps/web/src/wallet/bip39-oracle.test.ts`), never imported by runtime code. `mnemonic-words` 2.0.0 (MIT) supplies the BIP39 English wordlist as JSON data only (`apps/web/src/wallet/bip39-wordlist.test.ts`). Derivation cross-checks against the published go-ethereum-hdwallet and hd-wallet-derive vectors live in `tests/mainnet-derivation-vectors.test.mjs`; only the vectors were adopted, not the tools' code (PHP/Go, GPL-3.0 for hd-wallet-derive).

**Evidence limit:** Bawa documents no Assets metadata schema or API, no RPC/indexer provider with supported operations and guarantees, and no application database model. Check the Assets documentation, choose a network provider and confirm its capabilities and guarantees, and define your application's record model. RPC/indexer services and the application database are application infrastructure, not Bawa code. The table assigns responsibilities; it does not verify service capabilities.

Lane C note, 2026-11-24: the RPC/indexer half of this gap is now closed for the web wallet — the providers the app actually calls, with their supported operations and free/paid tiers, are documented in [docs/13](../13-wallet-app-architecture/README.md#live-services-the-app-is-built-from) (RPCs and the rate limits the app enforces on itself) and [docs/06](../06-tracking/README.md#3-rpc-is-not-an-indexer) (history indexers), and the price sources in [ADR-0007](../adr/0007-price-feed-provider.md). What stays open: the Assets metadata schema/API and the application database model — still undocumented, still to be defined before anyone relies on them.

Authority stays with the scheme: BIPs 32, 39, 43, 44, 49, 84 and SLIPs 0010, 0044, 0132 are the sources of truth. Agreement between libraries is a check, not a replacement for the standard. Bawa does not document verification coverage beyond the bip_utils list; review the relevant standards and tests before relying on additional coverage.

**Invocation and code audit:** `tools/hdwallet-gen/package.json` lists `@trustwallet/wallet-core` 4.9.3; `requirements.txt` lists `bip_utils` 2.12.3. This section is a decision table, not a runnable recipe. Check each tool's own documentation and the relevant Bawa call site before using it. Three review checks:

1. Trace each proposed invocation to a table row, including the data crossing its boundary — an identified owner, call site, and data category, or a clear record of what still needs tracing; do not mark isolation as verified without code evidence.
2. Review boundary enforcement at the call sites — evidence that metadata, network, and application-record calls receive no secret material under this policy, or a recorded violation or unresolved review item; do not assume the boundary is enforced.
3. Review verification and signing examples — cited published vectors or clearly marked placeholders; bip_utils confined to independent checking; signing examples limited to testnet or conceptual use, never real funds; only claim a successful comparison when both the vector and the observed result are recorded.

**Version pins:** Core 4.9.3 (source: `tools/hdwallet-gen/package.json`) and bip-utils 2.12.3 (source: `requirements.txt`). (Correction 2026-12-01, Phase 4 Lane 4E: the rewritten root README has no §5 and no version-pins table — the earlier cross-reference to it is removed.)

**Lockfile — RESOLVED 2026-11-26 (docs-currency re-check 2026-11-28, token-gaps `734cfef`):** the root lockfile now exists (`package-lock.json`), so `npm ci` runs against the repository root (0 vulnerabilities, verified 2026-11-28); the former "missing root lockfile" release blocker (README §18) is closed. `tools/hdwallet-gen/package-lock.json` is committed at `e3b65fb832db287fdc8d54794980dd0b3456cc12` (Core 4.8.4 exact, verified 2026-11-08); the current 4.9.3 pin is in the live tree, not on a branch — the root lockfile pins @trustwallet/wallet-core to 4.9.3 (`package-lock.json:39`; the same pin is in `apps/web/package.json:17` and `tools/hdwallet-gen/package.json:17`); `npm ci` runs inside `tools/hdwallet-gen` (verified exit 0, D22). Exact commands: run `npm install` from a clean tree, commit `package.json` and `package-lock.json` together, then use `npm ci` for every later install. `npm ci` requires an existing lockfile, exits with an error on mismatch, deletes `node_modules` first, and never writes to `package.json` or the lockfile.


Next: §10 states the pricing rule that governs every cost figure in the guide set.
## 10. Canonical pricing note

In this section you will learn the pricing rule for the whole guide set: price figures live in exactly one place, as a dated snapshot, and every figure older than its check date triggers a re-check.

Prices appear in exactly ONE place in this guide set: the costs reference in `docs/08-security-recovery`, labelled as an indicative snapshot dated 30 October 2026, recheck-required, not current quotations, with the recheck warning kept verbatim. No price figure is copied anywhere else in the guide set. No pricing page is cited anywhere. Before relying on any figure, re-check it against the vendor's current published pricing and re-date the snapshot; never supply a revised price without a source check. Review trigger: any figure older than its stated snapshot date, or any vendor pricing change, triggers a re-check. `docs/06` and `docs/16` point here, not at figures.

Lane C note, 2026-11-24 (owner order, FIX-ALL programme): this rule is scoped, not broken, by the service entries added the same day. The owner ordered every provider the wallet is built from documented with its free tier and what its paid tier gives, verified from the provider's own pages. Those tier figures — with their source pages and the 2026-11-24 check date — live only in the service entries in docs/13, docs/06 and ADR-0007, and nowhere else. This section still governs every other cost figure in the guide set: no other price figure is added anywhere, and a tier figure older than its stated check date (or changed on the vendor's page) triggers the same re-check.

Amendment 2026-12-05 (UI + Docs 20h programme, Lane D, owner order §4): the rule is scoped a second time. The per-chain and per-service Free/Paid decision tables — the tables the owner ordered in §4 of the programme prompt — now live in the [Free or Paid guide](../FREE-PAID-GUIDE.md), which is the canonical home for Free/Paid tier figures alongside the service entries in docs/13, docs/06 and ADR-0007. The guide summarises those entries and links to them; it does not copy their numbers a second time. The same re-check rule applies to every figure in the guide: a figure older than its stated check date, or changed on the vendor's page, triggers a re-check. No price or limit figure is added anywhere else in the guide set.


Next: §11 lists the canonical sources for everything named in this document.
## 11. Sources

In this section you will find the canonical sources for every standard, library and service named in this document.

- [BIP-32](https://github.com/bitcoin/bips/blob/master/bip-0032.mediawiki)
- [BIP-39](https://github.com/bitcoin/bips/blob/master/bip-0039.mediawiki)
- [BIP-43](https://github.com/bitcoin/bips/blob/master/bip-0043.mediawiki)
- [BIP-44](https://github.com/bitcoin/bips/blob/master/bip-0044.mediawiki)
- [BIP-49](https://github.com/bitcoin/bips/blob/master/bip-0049.mediawiki)
- [BIP-84](https://github.com/bitcoin/bips/blob/master/bip-0084.mediawiki)
- [SLIP-0010](https://github.com/satoshilabs/slips/blob/master/slip-0010.md)
- [SLIP-0044](https://github.com/satoshilabs/slips/blob/master/slip-0044.md)
- [SLIP-0132](https://github.com/satoshilabs/slips/blob/master/slip-0132.md)
- [Trust Wallet Core repository](https://github.com/trustwallet/wallet-core)
- [Trust Wallet Assets repository](https://github.com/trustwallet/assets)
- [bip_utils repository](https://github.com/ebellocchia/bip_utils)
- [Cosmos Chain Registry](https://github.com/cosmos/chain-registry)
- [Solana docs source](https://github.com/solana-foundation/solana-com/blob/main/apps/docs/content/docs/en/index.mdx)
- [ethers docs](https://docs.ethers.org/v6/)
- [Ledger developer ecosystem](https://developers.ledger.com)
- [TON SDKs](https://docs.ton.org/applications/sdks)


Next: §12 lists only the repositories and services the wallet and guide verifiably draw from, with licences.
## 12. Repositories and services the wallet and guide actually draw from

In this section you will find only the repositories and services the wallet code or the guide verifiably draws from — with the licence and what was taken. Anything merely considered and rejected lives in the ADRs and module headers, not here.

> Lane C, FIX-ALL programme, 2026-11-24. This section lists only repos and services the wallet code or the guide verifiably draws from — with the licence and what was taken. Anything merely considered and rejected lives in the ADRs and the module headers, not here. The live-service entries (RPCs, indexers, price feeds, logos, derivation) live in their own homes — docs/13, docs/06, ADR-0007, docs/12, docs/11 — and are summarised here by link, not copied.

### Wallet-provider repositories

**Trust Wallet Core** — `trustwallet/wallet-core`, MIT. Keys, derivation, addresses and signing for all 87 chains; pinned 4.9.3. See [docs/11](../11-trust-wallet-and-independent-verification/README.md#derivation-and-oracle-sources-the-wallet-is-built-from).

**Trust Wallet Assets** — `trustwallet/assets`, MIT. Token metadata and logos; pinned commit `e8f61783ac6451fa8b7b1b4f72bf4a9607f6872e`. See [docs/12](../12-chain-registry-and-assets/README.md#logos-actually-vendored-in-the-app).

**Blockstream Esplora** — `Blockstream/esplora`, MIT. The Esplora-compatible REST API the BTC adapter speaks; self-hostable. See [docs/13](../13-wallet-app-architecture/README.md#live-services-the-app-is-built-from).

**mempool/mempool** — the mempool.space stack, AGPL-3.0. The primary BTC balance/history source; self-hosting removes its unpublished rate limit. See [docs/13](../13-wallet-app-architecture/README.md#live-services-the-app-is-built-from).

**Blockscout** — `blockscout/blockscout`. The EVM explorer behind sixteen of the wallet's history hosts (six per-instance v1 hosts plus nine Blockscout v2 hosts wired in Phase 1A, 2026-12-01, plus the ETH fallback host). Licence changed 22 April 2026 from GPL-3.0 to the source-available Blockscout Software Licence v1.0 — paid hosting and bundling into a product need a commercial licence. See [docs/06](../06-tracking/README.md#3-rpc-is-not-an-indexer).

**Cosmos Chain Registry** — `cosmos/chain-registry`, open source. Chain, asset and IBC metadata; a metadata source only, not a signer and not a Bawa chain. See [docs/12](../12-chain-registry-and-assets/README.md#cosmos-chain-registry).

**Solana docs source** — `solana-foundation/solana-com`. The version-controlled docs source for the Solana chain guide in docs/02.

**Uniswap token lists** — the verified-tick pattern, not a dependency: membership in a curated list is the verification, and identity is chain id + contract address (`apps/web/src/wallet/tokens.ts`, `isVerifiedToken`). No token-list package is imported.

### UI sources mined in earlier programmes

Full research (13 sources, all fetched and read, 2026-11-23) was recorded in a VM-local note outside this tree (`~/workspace/bawa-fix-all/RESEARCH.md`, not committed — that path is not in the repository). What the wallet took, and the licence that governs each take, is in the table below, which is the in-tree record. What the wallet took, and the licence that governs each take:

**ui-ux-pro-max-skill** — `nextlevelbuilder/ui-ux-pro-max-skill`, MIT. The Fintech/Crypto reasoning rule and the pre-delivery checklist (SVG icons only, 4.5:1 contrast, 375 px responsive check) adopted as the gate for the UI lanes. Rules reference, not components.

**instalanding.ai — Linework, Oishi, Fortix design systems** — MIT. Linework's token structure (paper / ink / accent / mono annotation) is the template for Bawa's own design tokens; Oishi's cream paper + ink borders + hard offset shadows is the card treatment; Fortix's stat-card ring is the dashboard-hero model. Tokens and patterns taken; no page copied whole.

**Ivy Wallet** — `Ivy-Apps/ivy-wallet`, GPL-3.0, archived. Patterns only, no code: the dashboard hero (one total, then rows), the row anatomy (icon + name + balance + one status line, no Retry button), search-over-list for the 22-chain picker. GPL-3.0 code must not be copied into this MIT-licensed app.

**OJO-Design-Skills** — `touchine-ojo/OJO-Design-Skills`, MIT. The anti-slop guardrails (no grey-box placeholders, real imagery only) and the 8-state interaction model for components. Rules, not pixels.

**Aceternity UI** — `ui.aceternity.com`. Free for personal and commercial projects; may not be resold or redistributed as a competing library. Taken as structure, re-skinned to Bawa's tokens: Stateful Button (Send loading → success), Empty States, card spotlight / 3D card for the QR card, Bento Grid for the dashboard.

**Magic UI** — `magicuidesign/magicui`, MIT (templates paid). Taken sparingly, for numbers, lists and the primary CTA only: Number Ticker, Animated List, Bento Grid, Magic Card, Shimmer Button. Neon/gradient styling dropped.

**COSS UI / Origin UI** — MIT via Origin UI (31 families). Primitive checklist (Combobox, Segmented Control, Drawer/Sheet, Skeleton, Empty, Toast). Licence to be verified on the specific component page before any code is copied.

**UI Vault registry** — `sanketpatel32/ui-vault`. A vetted index of free, vendorable component sources (Number Flow, Animata, Animate UI, ReactBits, Origin UI); a shopping list for the next round, not code in the tree.

**consenlabs/token-ui — VENDORED.** `apps/web/src/ui/`, commit `6380d5d4dfeebf89704c0527e3c552be6ee2d231` (2026-05-14), MIT — see `apps/web/src/ui/NOTICE.md`. 65 components plus `hooks/use-mobile.ts`, `lib/utils.ts` and `styles/globals.css` copied, import paths rewritten to relative paths, no behaviour changed. 12 vendored files nothing imported were removed 2026-11-23 (Lane 4); they are still upstream and can be re-copied. (Update 2026-12-01, Phase 4 Lane 4E: a further 36 dead UI components were deleted in `82970d20`. Re-checked 2026-12-02, main `4f9b33d9`: the tree now has 39 files under `apps/web/src/ui/` — 33 `.tsx`, all under `ui/components/`, plus 6 support files (`lib/utils.ts`, `styles/globals.css`, `NOTICE.md`, `LICENSE-token-ui` and two test files). The 65−12−36=17 figure counts only the original vendored set; 16 components post-date the vendoring, so the deletion arithmetic alone does not reproduce the current count.) (Re-checked 2026-12-04, docs-refresh-2, main `a3a9a246`: the tree now has 41 files under `apps/web/src/ui/` — 35 `.tsx`, all under `ui/components/`, plus 6 support files.) (Re-checked 2026-12-05, docs-refresh-3, main `1f8bcb64`: the tree still has 41 files under `apps/web/src/ui/` — 35 `.tsx` under `ui/components/`, plus 6 support files; no UI-tree changes since `a3a9a246`.)

**Not usable, recorded so nobody re-mines them:** `abdoutech19/shop-app` (five years stale, e-commerce, no wallet patterns); liquid-glass / aurora / neon styling (clashes with the polished flat style — take structure, never the skin); `pixel-paper-editorial` (a different illustration style).
