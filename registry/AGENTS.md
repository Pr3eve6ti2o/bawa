# registry — agent notes

Package-local rules for the registries. Repo-wide rules live in the root
`AGENTS.md`; the docs system lives in `docs/DOCUMENTATION.md`.

## Rules

- Never hand-edit the generated JSON (`registry/chains.json`,
  `registry/tokens.json`). Regenerate from the web wallet data
  (`node apps/web/scripts/generate-android-registry.mjs`) and commit
  the regeneration with its `sourceCommit`.
- `registry/capabilities.json` and `registry/profiles.json` are
  hand-maintained, not generated — the generator only writes
  `chains.json` + `tokens.json`. Edit them directly; the validator
  (`node scripts/validate-registry.mjs`) enforces their shape.
- `sourceCommit` is the commit the JSON was generated from;
  `sourceDirty` must be false at commit time.
- `chainSupport` I&V semantics (`capabilities.json`, `iv-semantics`):
  `IMPLEMENTED_AND_VERIFIED` means verified in at least one explicitly
  identified profile in that chain's profiles list — not repo-wide.
- `profiles.json` is the routing source for the builder
  (`scripts/build-wallet.mjs`). A profile that names a capability the
  code does not have is a bug, not an open item.
- Registry changes update `docs/CAPABILITY-MAP.md` and the guide
  section they belong to in the same change (`docs:affected`).

## Known coverage gaps (fix-audit-2 L-17 / L-19 / L-22 — recorded, no app impact found)

Counts below are from `registry/chains.json` / `registry/tokens.json`
at main `e0a03008` (95 chains, 191 RPCs, 23 tokens); the generated
`coverage` objects in those files record the same numbers. The
validator (`node scripts/validate-registry.mjs`) enforces shape, not
completeness, for these fields — a null here is a known gap, not an
error. Filling them is a data change (source edits + regen), not a
validator change.

- `explorerUrl` absent on 11 chains (`btc`, `trx`, `ton`, `sol`,
  `avax`, `ltc`, `doge`, `mantle`, `opbnb`, `metis`,
  `fantom`); `explorerTxUrlPattern` absent on 22 chains, including
  the core chains `btc`, `eth`, `trx`, `ton`, `sol`, `bsc` — so
  `ChainRegistry.explorerTxUrl` returns null and there is no "view on
  explorer" link for transactions on those chains. Explorer links in
  the app come from the adapters and history bases, not these fields.
- `curve` absent on 38 chains; `addressFormat` absent on 9 (`near`,
  `aptos`, `algorand`, `cardano`, `kaspa`, `starknet`, `sui`,
  `provenance`, `hyperliquid`).
- `derivationTemplate` absent on `sol` and `ton` only — intentional,
  both are non-BIP44 by design.
- `hyperliquid`, `ton` and `ltc` have exactly one `rpcEndpoints` entry each (88
  chains have 2, 4 have 3): no failover exists for those three chains.
  Adding a second endpoint each is an owner-gated data decision
  (a new public endpoint must be chosen and probed live first).
- Tokens cover only 11 of the 95 chains (`eth` 7, `base` 2, `sol` 2,
  `matic` 2, `arb` 2, `op` 2, `avax` 2, `bsc` 1, `starknet` 1, `ton` 1, `trx` 1) —
  the 23 tokens are ~8 distinct symbols. Do not mistake the list for
  full coverage.
- DOGE balances/history depend on two keyless, rate-limited free
  tiers: SoChain first, BlockCypher fallback (Android
  `LiveBalanceRepository.dogeBalance` / `LiveHistoryRepository`, web
  `adapters/doge.ts`). SoChain allows 2,500 lookups/day per IP without
  a key — a quota shared by every user behind the same egress/NAT IP,
  so it can be exhausted before a user ever looks; BlockCypher
  answers HTTP 429 under burst load. The failure mode is honest
  (`Unavailable`, never a wrong balance) and DOGE is watch-only only.
  No API-key slot exists for either source anywhere in the registry
  or the code; adding one is an owner decision (keys must never be
  invented).
- EVM history coverage on Android is 21 of 61 EVM chains
  (`EVM_HISTORY_SOURCES` in `LiveHistoryRepository.kt`: 12
  Etherscan-family + 9 Blockscout v2); the other 40 answer
  `Unavailable` for history ("History is not connected for … yet").
  Balances cover all 61 EVM chains. The multi-chain repositories
  are otherwise unreachable from the Android UI (the `Chain` enum
  holds BTC/ETH/TRX/TON and `watchOnlyChains` is BTC/ETH/TRX), so
  the SOL/LTC/DOGE/EVM paths are exercised only by unit tests —
  exposing them in the UI is an owner decision, not a fix.
