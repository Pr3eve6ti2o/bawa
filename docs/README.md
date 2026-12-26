# Bawa Documentation — Docs 01–16 map

> **Scope:** this page maps only the sixteen numbered guide sections (Docs 01–16) plus the supporting and platform guides listed below. It is not a second index. The single entry point for all Bawa documentation is [index.md](index.md) — start there if you do not yet know which guide you need. To build the wallet, follow [BUILD-WITH-PROMPTS.md](BUILD-WITH-PROMPTS.md). This page assumes you already know roughly what you are looking for and want the shortest path to the right guide.
>
> **What you will be able to do after reading this page:** pick the one guide that answers your current question, know the order to read several guides in when your task spans more than one, and know where the reference material (glossary, FAQ, registries) lives so you do not have to guess.

## Contents

- [Guide map](#guide-map) — the sixteen numbered sections, one line each
- [Additional documentation](#additional-documentation) — free/paid, mainnet, decisions, implementation plan
- [Recommended reading order](#recommended-reading-order) — why the order is what it is
- [Supporting documentation](#supporting-documentation) — glossary, FAQ, recovery, registries
- [Platform guides](#platform-guides) — web and Android wallet guides

## Guide map

Each numbered README is organised around a job, not around a topic. Read only what you need for the job in front of you, then follow the links inside that guide when you need to go deeper. A guide never teaches a prerequisite that belongs to an earlier guide, it links to it instead, so starting in the middle works, but starting at 01 and reading in order is faster when you are new, because each guide builds on terms the previous one defined.

| # | Guide | The job it does |
| --- | --- | --- |
| 01 | [Fundamentals](01-fundamentals/README.md) | Learn the rules first: keys, addresses, derivation, and the vocabulary every later guide uses. |
| 02 | [Chain Guides](02-chains/README.md) | Pick a chain and learn how it differs — address format, fees, confirmation rules. |
| 03 | [Tool & Repository Map](03-tools-and-repositories/README.md) | Find the right tool and the right place in the repository for the job. |
| 04 | [Wallet Generation](04-wallet-generation/README.md) | Generate a wallet correctly: mnemonic, seed, derivation paths. |
| 05 | [Watch-Only Derivation](05-watch-only/README.md) | Derive watch-only addresses from an extended public key without ever touching a private key. |
| 06 | [Wallet Tracking](06-tracking/README.md) | Watch addresses and balances over time through providers and adapters. |
| 07 | [Payment Tracking](07-payment-tracking/README.md) | Detect and confirm payments to a payment address, and know when a payment is final. |
| 08 | [Security & Recovery](08-security-recovery/README.md) | Protect keys and recover a wallet after loss, theft, or a forgotten password. |
| 09 | [Signing, Descriptors, PSBT & Hardware](09-signing-and-hardware/README.md) | Sign transactions, including with hardware wallets and partially signed transactions. |
| 10 | [Operations & Testing](10-operations-and-testing/README.md) | Run and test the system: procedures, test suites, and what "passing" means. |
| 11 | [Trust Wallet Core & Independent Verification](11-trust-wallet-and-independent-verification/README.md) | Verify derivations independently instead of trusting one library's output. |
| 12 | [Chain Registry & Asset Metadata](12-chain-registry-and-assets/README.md) | Read and maintain the registry: which chains exist, what each one supports, and what each token is. |
| 13 | [Wallet App Architecture](13-wallet-app-architecture/README.md) | Understand how the wallet app is put together before changing it. |
| 14 | [Wallet App Implementation](14-wallet-app-implementation/README.md) | Implement a feature in the wallet app, following the architecture from 13. |
| 15 | [Threat Model & Theft Prevention](15-threat-model-and-theft-prevention/README.md) | Know what can go wrong, who the attacker is, and which defences actually help. |
| 16 | [Security Decision Guide](16-security-decision-guide/README.md) | Decide between security options when they conflict — what to trade off, and what never to trade off. |

## Additional documentation

- [Free or Paid](FREE-PAID-GUIDE.md) — Free and Paid paths side by side for every chain and service; the per-chain decision table for the 33 payable chains. Read this before choosing a provider, because the free path and the paid path differ in limits, keys, and failure modes.
- [Mainnet guide](mainnet/MAINNET-GUIDE.md) — Everything mainnet-specific: guards, signing, unsigned transactions, and rehearsal. Mainnet is where real funds move, so this guide states the guards first and the procedures second.
- [Architecture decisions (ADRs)](adr/README.md) — The decision record: what was decided, why, and what was rejected. Read an ADR when a guide tells you to do something that looks odd — the reason is usually recorded there, not in the guide.
- [Reference implementation](IMPLEMENTATION.md) — The small reference implementation for creation and watch-only derivation.
- [Supply chain and dependency qualification](SUPPLY-CHAIN.md) — Release-age cooldown, signature checks, SBOM, and the qualification gate for Wallet Core, noble/scure and viem pins.
- [Decode before sign, per family](DECODE-BEFORE-SIGN.md) — The fields each chain family must decode and show before signing, and the shapes each signer refuses.
- [Wallet-build skill](WALLET-BUILD-SKILL.md) — The enforceable rules for building the wallet, mined from the owner's pointers across every chat, doc and programme report. This file is the router: read it first, then the 7 reference files in `docs/wallet-build-skill/`, each linked from [index.md](index.md). Read this before changing the wallet app, because it states what must not change and why.

## Recommended reading order

Fundamentals → Chains → Tool Map → Generation → Watch-Only → Tracking → Payment Tracking → Security/Recovery → Signing → Operations/Testing → Trust Wallet Verification → Chain Registry → Wallet App Architecture → Wallet App Implementation → Threat Model → Security Decision Guide.

The order is deliberate: first understand the rule, then choose software, then run it, then watch the network, then build application logic around what the network reports. Concretely, that means you learn what a key is (01) before you generate one (04), you generate one before you derive watch-only addresses from it (05), and you watch the network (06, 07) before you build an app on top of it (13, 14). Skipping ahead is possible, every guide links its prerequisites, but skipping 01 and 08 is the most common way to make a mistake that costs funds: 01 defines the terms the rest of the docs use without redefining them, and 08 is the guide that tells you what to do when something goes wrong.

If your task is a single job, ignore the order and go straight to that guide's row in the table above. If your task spans several guides, read them in the order listed here.

## Supporting documentation

- [Glossary](GLOSSARY.md) — Every term defined once, at the place it is first needed. If a guide uses a word you have not seen defined, look here first.
- [FAQ](FAQ.md) — Short answers to the questions that come up repeatedly. If your question is one sentence long, check here before reading a whole guide.
- [Further reading](FURTHER-READING.md) — Books, papers, and external documentation worth reading after the guides.
- [Recovery](RECOVERY.md) — The recovery procedure in full. Keep this bookmarked; you will want it in a hurry if you ever need it, and reading it for the first time during an incident is the worst time to learn it.
- [References](REFERENCES.md) — Sources cited across the docs, so any claim can be traced to where it came from.
- [Security](SECURITY.md) — Security policy: how to report a vulnerability, and what the disclosure process is.
- [Testing](TESTING.md) — How testing works in this repository: what to run, and what a pass means.
- Registries (JSON, in `../registry/`): [Profiles](../registry/profiles.json) (12 profiles), [Capabilities](../registry/capabilities.json), [Engines](../registry/engines.json), [UI](../registry/ui.json). These are the machine-readable source of truth that guide 12 documents in prose; if a guide and a registry file disagree, the registry file is what the code reads, so report the mismatch rather than guessing which is right.

## Platform guides

- [Web wallet guide](web-wallet/WEB-GUIDE.md) — The web wallet (`apps/web`): screens, build, and the dated 2026-11-08 testnet build spec it retains, with currency notes for what has changed since.
- [Android wallet guide](android-wallet/ANDROID-GUIDE.md) — The Android wallet: build, screens, and evidence.
- [Android crypto wallet UI resources](ANDROID-UI-RESOURCES.md) — Design kits, code templates, design systems, real wallets to study, directories, galleries and icons, with licences and a template inventory.

## Next step

If you have not chosen a guide yet, go to [index.md](index.md), the full documentation map, grouped by reader task, and pick from there. If you know your job, open its row in the [Guide map](#guide-map) above.
