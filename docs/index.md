# Documentation index

This index is the single entry point for Bawa documentation. It links every Markdown document in `docs/`; the root [README.md](../README.md) is the front door, and [README.md](README.md) in this folder maps the sixteen numbered guide sections.

Current web chain counts are explained in the [root README](../README.md#chain-support) and counted from `registry/`; Android counts are its own (29 EVM built-ins plus custom networks, `apps/android/README.md`); per-operation status is [registry/capabilities.json](../registry/capabilities.json). Dated history and programme records are in [DECISIONS.md](DECISIONS.md) and git history, not repeated here.

Evidence labels used in the guides: `DOCUMENTED_NOT_TESTED` means written down, not run; `IMPLEMENTED_AND_VERIFIED` means built and checked within the scope the entry names. Per-item labels live where they are maintained, not copied into this index: per-operation chain status in [registry/capabilities.json](../registry/capabilities.json) and the [capability map](CAPABILITY-MAP.md), test-slice status in the [required test matrix](TESTING.md#required-test-matrix-audit-b81-2026-12-26). A gate or suite result is `PASS` only when it ran and passed on the named tree, `FAIL` when it ran and failed; a result that was not run is neither — it is recorded as not run, with the date it last ran. Dated commit hashes for past verification runs live in [DECISIONS.md](DECISIONS.md) and git history; this index links the current home of each claim instead of repeating hashes that go stale.

## Start here

Agents and readers in a hurry: read [AGENTS.md](../AGENTS.md) (repository rules), [llms.txt](../apps/web/public/llms.txt) (agent-readable map), then the six documents below. Detail just-in-time, never the whole corpus up front. Builder routing is [WALLET_BUILDER.md](../WALLET_BUILDER.md); the code map is [ARCHITECTURE.md](../ARCHITECTURE.md); build rules are [CONSTRAINTS.md](../CONSTRAINTS.md).

| Document | What it covers |
| --- | --- |
| [Build with prompts](BUILD-WITH-PROMPTS.md) | The ordered prompt sequence that builds the web or Android wallet. |
| [Create-this specification](CREATE-THIS-SPEC.md) | The full specification, section by section, traced to repo evidence. |
| [Wallet inventory](WALLET-INVENTORY.md) | The counted state of the live web wallet, traced to files. |
| [Free or Paid guide](FREE-PAID-GUIDE.md) | Free and Paid paths side by side, with the per-chain decision table. |
| [Capability map](CAPABILITY-MAP.md) | Per-operation status: implemented, tested, documented, or not implemented. |
| [Guide map (Docs 01–16)](README.md) | The sixteen numbered sections, one line each, with reading order. |

## Guide — Docs 01–16

Read in number order when new; each guide links its prerequisites, so starting in the middle also works. The reading-order rationale is in the [guide map](README.md).

| Document | What it covers |
| --- | --- |
| [01 · Fundamentals](01-fundamentals/README.md) | Keys, addresses, derivation, and the vocabulary every later guide uses. |
| [02 · Chain guides](02-chains/README.md) | How each chain differs: address format, fees, confirmation rules. |
| [03 · Tool and repository map](03-tools-and-repositories/README.md) | The right tool and the right place in the repository for the job. |
| [04 · Wallet generation](04-wallet-generation/README.md) | Generate a wallet correctly: mnemonic, seed, derivation paths. |
| [05 · Watch-only derivation](05-watch-only/README.md) | Derive watch-only addresses from an extended public key. |
| [05 · Watch-only GUI workflow](05-watch-only/gui-watch-only-workflow.md) | TON GUI watch-only import procedure; no verified withdrawal. |
| [05 · TON watch-only testing](05-watch-only/ton-watch-only-testing.md) | TON watch-only options, compatibility evidence, safe import. |
| [06 · Wallet tracking](06-tracking/README.md) | Watch addresses and balances over time through providers and adapters. |
| [07 · Payment tracking](07-payment-tracking/README.md) | Detect and confirm payments to a payment address; when a payment is final. |
| [08 · Security and recovery](08-security-recovery/README.md) | Protect keys; recover after loss, theft, or a forgotten password. |
| [09 · Signing and hardware](09-signing-and-hardware/README.md) | Sign transactions, including hardware wallets and partially signed transactions. |
| [10 · Operations and testing](10-operations-and-testing/README.md) | Run and test the system; what a pass means. |
| [11 · Independent verification](11-trust-wallet-and-independent-verification/README.md) | Verify derivations independently instead of trusting one library. |
| [12 · Chain registry and assets](12-chain-registry-and-assets/README.md) | Which chains exist, what each supports, what each token is. |
| [13 · Wallet app architecture](13-wallet-app-architecture/README.md) | How the wallet app is put together, before changing it. |
| [14 · Wallet app implementation](14-wallet-app-implementation/README.md) | Implement a feature following the architecture from 13. |
| [15 · Threat model](15-threat-model-and-theft-prevention/README.md) | What can go wrong, who the attacker is, which defences help. |
| [16 · Security decision guide](16-security-decision-guide/README.md) | Decide between security options when they conflict. |

## Build and builder

| Document | What it covers |
| --- | --- |
| [Create the example wallet](CREATE-EXAMPLE-WALLET.md) | Create the pre-built example web wallet from a clean checkout. |
| [Sample requests](sample-requests.md) | Builder sample requests and their verified outcomes. |
| [Wallet-build skill](WALLET-BUILD-SKILL.md) | The enforceable rules for building the wallet; read before changing the app. |
| [Wallet-build · Chains and providers](wallet-build-skill/chains-providers.md) | Chain and provider rules for builders. |
| [Wallet-build · Display](wallet-build-skill/display.md) | Display rules for builders. |
| [Wallet-build · Navigation and layout](wallet-build-skill/navigation-layout.md) | Navigation and layout rules for builders. |
| [Wallet-build · Prices and loading](wallet-build-skill/prices-loading.md) | Price and loading-state rules for builders. |
| [Wallet-build · Process](wallet-build-skill/process.md) | Build process rules. |
| [Wallet-build · Status](wallet-build-skill/status.md) | Status and evidence rules for builders. |
| [Wallet-build · Style and copy](wallet-build-skill/style-copy.md) | Style and copy rules for builders. |
| [Reference implementation](IMPLEMENTATION.md) | The small reference implementation for creation and watch-only derivation. |
| [Registry maintenance](registry-maintenance.md) | How to update the chain registry. |

## Wallet reference

| Document | What it covers |
| --- | --- |
| [How Bawa works](HOW-IT-WORKS.md) | The repository in plain terms, with diagrams. |
| [Wallet lifecycle](wallet-lifecycle.md) | Create, lock, unlock, watch-only import, delete. |
| [Custody](custody.md) | Custody guarantees and non-guarantees; unlock behaviour. |
| [Vault design](vault-design.md) | Vault envelope, backup/migration, error table, KDF evaluation. |
| [Send flow](SEND-FLOW.md) | The send flow, step by step. |
| [Balance providers](BALANCE-PROVIDERS.md) | Where each balance comes from, per chain. |
| [Price feed](PRICE-FEED.md) | Price sources, streaming legs, terms and rate limits. |
| [DefiLlama](DEFILLAMA.md) | DefiLlama data routes used by the wallet and their limits. |
| [Caching pattern](CACHING-PATTERN.md) | History, token-balance and hero-total caches; service worker. |
| [Design system](DESIGN-SYSTEM.md) | The wallet's visual system and component rules. |
| [UI/UX catalogue](UI-UX-CATALOGUE.md) | Design reference and the route into the UI/UX assets. |
| [Wallet UI templates](WALLET-UI-TEMPLATES.md) | Screen templates from verified repositories, with licences. |
| [Android UI templates](WALLET-UI-TEMPLATES-ANDROID.md) | Android screen templates, with licences and reuse warnings. |
| [Android UI resources](ANDROID-UI-RESOURCES.md) | Design kits, templates and icons, with licences. |
| [Accessibility review](accessibility-review.md) | Accessibility review material; GUI verification outstanding. |
| [Preview screenshots](preview/README.md) | Index of the preview captures used by the guides and README. |
| [Wallet reference map](wallet-reference-map.md) | Reference-wallet research, transcribed with repo-verified facts. |

## Free or Paid and providers

| Document | What it covers |
| --- | --- |
| [Free infrastructure](FREE-INFRASTRUCTURE.md) | Verified free providers and their free limits, checked 2026-12-07. |
| [External tools](EXTERNAL-TOOLS.md) | Evaluated external repositories and packages. |
| [Tools](TOOLS.md) | Tool installs and verify commands for the development environment. |
| [Credits](CREDITS.md) | Open-source work Bawa uses or learns from, with licences. |

## Security, testing and operations

| Document | What it covers |
| --- | --- |
| [Security guidance](SECURITY.md) | Vulnerability disclosure procedure and security documentation. |
| [Security release gates](SECURITY-RELEASE-GATES.md) | Independent review and release gates. |
| [Security audit toolchain](SECURITY-AUDIT-TOOLCHAIN.md) | Audit tooling and how it is run. |
| [Testing](TESTING.md) | Test commands, scope, and what a pass means. |
| [RPC trust](RPC-TRUST.md) | What RPC providers see, chain-id checks, balance quorum, minimal defaults. |
| [Incident log](INCIDENTS.md) | Disclosure practice, current record, design-against classes. |
| [Recovery](RECOVERY.md) | The recovery procedure in full. |
| [Recovery rehearsal record](RECOVERY-REHEARSAL-RECORD.md) | Clean-install disposable recovery rehearsal, executed 2026-12-25 (8/8 addresses reproduced). |
| [Engine reproducibility](engine-reproducibility.md) | Engine smoke suite and reproducibility checks. |
| [Android evidence](android-evidence.md) | Historical Android starter install/launch evidence and its limits. |
| [Release procedure](release-procedure.md) | Tagged baseline and rollback. |
| [Runbook · Price feed](runbooks/price-feed.md) | Price-feed failure triage. |
| [Runbook · Refresh failure](runbooks/refresh-failure.md) | Refresh failure states and triage. |
| [Runbook · TON refresh](runbooks/ton-refresh.md) | TON refresh flakiness. |
| [Review rules](review-rules.md) | Per-path review rules and severity taxonomy. |
| [Style guide](STYLE-GUIDE.md) | Writing style for Bawa documentation (en-GB). |
| [Documentation](DOCUMENTATION.md) | How these docs are organised, written and checked. |
| [Docs inventory](inventory.md) | Who owns each doc and how fresh it is. |

## Platform guides

| Document | What it covers |
| --- | --- |
| [Web wallet guide](web-wallet/WEB-GUIDE.md) | The web wallet: screens, build, and retained build spec. |
| [Android wallet guide](android-wallet/ANDROID-GUIDE.md) | Historical starter guide. Current Android: canonical skill `.agents/skills/perfect-android-wallet/SKILL.md` and `apps/android/README.md`. |
| [Mainnet guide](mainnet/MAINNET-GUIDE.md) | Everything mainnet-specific: guards first, procedures second. |
| [Mainnet guards](mainnet/MAINNET-GUARDS.md) | Guards so temporary unfunded credentials can never leak. |
| [Mainnet signing](mainnet/MAINNET-SIGNING.md) | Local-only signing of unsigned transactions; no broadcast capability. |
| [Mainnet unsigned transactions](mainnet/MAINNET-UNSIGNED-TX.md) | Offline unsigned native-asset transactions. |
| [Mainnet vectors](mainnet/MAINNET-VECTORS.md) | Pinned mainnet derivation vectors; test fixtures, never fund. |
| [M-35 rehearsal procedure](mainnet/M35-REHEARSAL-PROCEDURE.md) | Draft procedure — do not execute; funding declined, addresses retired. |

## Reference and background

| Document | What it covers |
| --- | --- |
| [Full manual](README-FULL.md) | The previous long-form README, preserved. |
| [FAQ](FAQ.md) | Short answers to common questions. |
| [Glossary](GLOSSARY.md) | Every term defined once. |
| [References](REFERENCES.md) | Sources cited across the docs. |
| [Further reading](FURTHER-READING.md) | Books, papers and external documentation. |
| [Value proposition](VALUE-PROPOSITION.md) | What Bawa is for, checked against the build. |
| [Decisions](DECISIONS.md) | The dated decision record; programme history lives here and in git history. |
| [Architecture decisions](adr/README.md) | The numbered decision records (ADRs). |
| [ADR-0001 · Wallet Core pin](adr/0001-wallet-core-pin.md) | Engine pin decision. |
| [ADR-0002 · AI Wallet Builder](adr/0002-ai-wallet-builder.md) | Bawa as AI Wallet Builder. |
| [ADR-0003 · Mainnet-first](adr/0003-mainnet-first.md) | Mainnet-first direction. |
| [ADR-0004 · Monorepo by deployable](adr/0004-monorepo-by-deployable.md) | One repository, organised by deployable. |
| [ADR-0005 · Adopted libraries](adr/0005-adopted-libraries.md) | Adopted libraries for guide and tools. |
| [ADR-0006 · Use-case split](adr/0006-use-case-split.md) | Numbered use-case guide sections. |
| [ADR-0007 · Price-feed provider](adr/0007-price-feed-provider.md) | Price-feed provider decision. |
| [ADR-0008 · ECDSA residual risk](adr/0008-ecdsa-residual-risk.md) | Residual-risk acceptance; review date 2027-05-20. |
| [ADR-0009 · No-retry fetch](adr/0009-fetchjson-no-retry.md) | Single-attempt transport. |
| [ADR-0010 · Guide scope extension](adr/0010-guide-scope-extension.md) | Guide scope beyond ten sections. |
| [ADR-0011 · E2E root-base build](adr/0011-e2e-root-base-build.md) | End-to-end test build base. |
| [Template · Tutorial](templates/tutorial.md) | Tutorial document template. |
| [Template · How-to](templates/how-to.md) | How-to document template. |
| [Template · Reference](templates/reference.md) | Reference document template. |
| [Template · Explanation](templates/explanation.md) | Explanation document template. |
| [Documentation index](index.md) | This index. |

## Data files

| File | What it is |
| --- | --- |
| [UI-TEMPLATE-REGISTRY.yaml](UI-TEMPLATE-REGISTRY.yaml) | UI template metadata. |
| [diagrams/architecture.svg](diagrams/architecture.svg) | Architecture diagram used in the root README. |
| [diagrams/explainer.svg](diagrams/explainer.svg) | One-phrase explainer diagram used in the root README. |
| [06-tracking/providers.json](06-tracking/providers.json) | Provider data for guide 06. |
| [mainnet/payment-record.schema.json](mainnet/payment-record.schema.json) | Payment-record schema. |
| [mainnet/payment-record.example.json](mainnet/payment-record.example.json) | Payment-record example. |
| [registry/capabilities.json](../registry/capabilities.json) | Per-chain, per-operation capability record. |
| [registry/chains.json](../registry/chains.json) | Chain registry export. |

Preview screenshots are indexed by [preview/README.md](preview/README.md); UI/UX asset files are reached through the [UI/UX catalogue](UI-UX-CATALOGUE.md).

## Open items

- EVM broadcast is live behind the Send tap; other real-funds work remains gated, see the [mainnet guide](mainnet/MAINNET-GUIDE.md). The M-35 rehearsal is closed and its addresses are retired — never fund them.
- Android (merged 2026-12-24): androidTest device/emulator run and funded mainnet proof are NOT-RUN for the merge; ZEC receive-only, BTC broadcast unproven; see `apps/android/README.md`.
- GUI verification remains outstanding; see the [accessibility review](accessibility-review.md).
- History, NFT and Buy coverage limits are stated in the [root README](../README.md#security-and-limits) and costs, where recorded, are in the [Free or Paid guide](FREE-PAID-GUIDE.md).

## Project structure

```text
bawa/
  README.md            Front door: what Bawa is, try it, build it
  WALLET_BUILDER.md    Builder routing and starters
  ARCHITECTURE.md      Code map, invariants, boundaries
  CONSTRAINTS.md       Build rules and quality floor
  apps/web/            Example web wallet (React + Vite)
  apps/android/        Full Android wallet (Kotlin/Compose, self-custodial)
  docs/                This guide; index.md is the entry point
  registry/            Machine-readable chain registry and schemas
  scripts/             Builder and gate scripts
  tools/               Python CLIs and Node tools
  ai/                  Builder profiles, prompts, request routing
  templates/           Web and Android starter templates
  tests/ , test/       Node suites; older Python + JS smoke suite
  captcha/             Captcha/provider research corpus
  packages/            Shared packages (contracts, bigint-buffer)
  patches/             Recorded dependency patches
  styles/              Vale writing-style rules
  tasks/               Plan and todo records
```

Source files in `apps/web/src` are kebab-case; the Android tree keeps Java/Kotlin PascalCase by convention.
