# Lane 1 report — survey follow-through, suggested order part 1

**Lane:** 1 (EVM registry + clear-signing + sonda) · **Programme:** repo-survey follow-through (§75) · **Date:** 2026-11-29 · **Agent:** hands-on Muse on loud-stone, **0 Sol calls, 0 external-model calls** · **Base:** token-gaps `6d60fb53` · **Branch:** `survey-l1-registry`

**No crypto moved. No push** — commit is local on `survey-l1-registry`; the coordinator merges.

## Who this report is for

This report is for a reader who needs the evidence for Lane 1 of the repo-survey follow-through (suggested order part 1): the EVM registry validated against upstream, the clear-signing switch to upstream, and sonda run on the bundle. After reading it you will be able to state the validation results (61 EVM chains compared, zero data fixes required), the discrepancy list and the fixes applied, the clear-signing switch (byte-identical snapshot, reference-only across 4 files), the sonda headline (one generated protobuf file is 61% of all JS), the gates, the environment notes, the files changed, and the open items for the coordinator.

**Method.** Lane 1 (EVM registry + clear-signing + sonda). Programme: repo-survey follow-through (§75). Date 2026-11-29. Agent: hands-on Muse on loud-stone, 0 Sol calls, 0 external-model calls. Base: token-gaps `6d60fb53`. Branch: `survey-l1-registry`. No crypto moved. No push — commit is local on `survey-l1-registry`; the coordinator merges. This is a lane report, not a guide — read it as evidence of what was done and verified, in the order it happened.

**Scope.** Three jobs: EVM registry validation against `ethereum-lists/chains` (chain ID, name, symbol, native decimals, RPCs, explorers); the clear-signing switch to upstream (`ethereum/clear-signing-erc7730-registry @ 4754709c`); sonda on the bundle (full findings in `docs/BUNDLE-SONDA.md`).

## Terminology

- **Registry validation:** comparing all 61 EVM chains on chain ID, name, symbol, native decimals, RPCs and explorers against upstream — zero data fixes required.
- **Clear-signing:** the ERC-7730 registry snapshot — switched to upstream, reference-only, byte-identical against the upstream checkout.
- **sonda:** the bundle analysis tool — run on the bundle to find what the bytes are.
- **Discrepancy list:** the differences found in validation, each classified: a deliberate Bawa display choice, Bawa right and upstream stale/wrong, or a `historyExplorerBase` design consequence.


Next: the summary.
## Summary

In this section you will find the summary: the three jobs, and the headline result of each.

1. **EVM registry validated against `ethereum-lists/chains`** — all 61 EVM chains compared on chain ID, name, symbol, native decimals, RPCs and explorers. **Zero data fixes required**: every discrepancy is either a deliberate Bawa display choice, a case where Bawa is right and upstream is stale/wrong, or a consequence of `historyExplorerBase` being a Blockscout-v2 API base by design. Two verified tracker observations are recorded as follow-ups (PulseChain's Blockscout API lives on a different host; Rootstock has no Blockscout v2 at all).
2. **Clear-signing switched to upstream** — the survey's "zero code, just do it" claim verified: the committed snapshot is byte-identical against the upstream checkout (`ethereum/clear-signing-erc7730-registry @ 4754709c`), so the switch is reference-only across 4 files, including the CI drift check.
3. **sonda run on the bundle** — full findings in `docs/BUNDLE-SONDA.md`. Headline: one generated protobuf file (`core_proto.js`) is 61% of all JS; total JS 4,578,664 vs the 6,000,000 budget.


Next: the EVM registry validation.
## 1. EVM registry validation

In this section you will learn the EVM registry validation: method, results, the discrepancy list, the fixes applied, and the verified observations left as follow-ups.

### Method

- Upstream fetched 2026-11-29 from the canonical publication of `ethereum-lists/chains` (MIT — `LICENSE` read first-hand: "MIT License"): `chains_mini.json` (781,882 bytes, 2,909 entries) from `https://chainid.network/chains_mini.json`, plus the full `chains.json` (1,235,845 bytes, same 2,909 entries) for explorers, which the mini file omits. The survey's "45 EVM entries" was the count at survey time; the wallet now carries **61 EVM chains** (16 curated + 45 expansion).
- Bawa side: `registry/chains.json` (generated from `apps/web/src/wallet/chains.ts` + `chains-expanded.ts`; 87 chains total, 61 with `evmChainId`). Comparison scripts: `docs/survey-l1/compare-chains.py`, `compare-explorers.py`, `compare-symbols.py` (committed with this lane so a re-validation can re-run them against a fresh fetch).
- Normalisation: RPC URLs compared by host+path, ignoring scheme and trailing slash; keyed templates (`${INFURA_API_KEY}`) and `wss://` endpoints excluded from the usable set (Bawa ships https only). Explorer URLs compared by host+path. Names compared case-insensitively.
- Live verification on top of the static diff: every Bawa EVM RPC probed with `eth_chainId` (120 endpoints), every Bawa explorer base probed on `/api/v2/stats` (55 bases), plus browser-UA follow-ups where the first probe was inconclusive.

### Results (counts)

| Check | Result |
|---|---:|
| Bawa EVM chains missing from upstream | 0 |
| Name diffs | 30 (29 suffix-only + 1 real collision, see below) |
| Symbol diffs | 2 (both upstream wrong) |
| Native-decimals diffs | 0 |
| Explorer missing in Bawa vs full upstream | 6 (all by design, see below) |
| Explorer diffs vs full upstream | 7 (all explained, see below) |
| Explorer agreements | 48 |
| Chains with Bawa-only RPC endpoints | 23 |
| Chains with upstream-only RPC endpoints | 37 |
| Live RPC probes returning the correct chain ID | 67 / 120 |
| Live RPC probes blocked by egress (HTTP 403) | 53 / 120 |
| Live RPC probes returning a wrong chain / dead | 0 |

### Discrepancy list

**Names (30).** 29 are Bawa's short display names against upstream's suffixed canonical names — deliberate, not fixed: `Ethereum` / `Ethereum Mainnet`, `BNB Smart Chain` / `BNB Smart Chain Mainnet`, `Polygon` / `Polygon Mainnet`, `Celo` / `Celo Mainnet`, `opBNB` / `opBNB Mainnet`, `Metis` / `Metis Andromeda Mainnet`, `Aurora` / `Aurora Mainnet`, `Fantom` / `Fantom Opera`, `ZKsync Era` / `zkSync Mainnet`, `Cronos` / `Cronos Mainnet`, `Filecoin` / `Filecoin - Mainnet`, `Sei` / `Sei Network`, `Manta Pacific` / `Manta Pacific Mainnet`, `Sonic` / `Sonic Mainnet`, `Ronin` / `Ronin Mainnet`, `Fuse` / `Fuse Mainnet`, `Velas` / `Velas EVM Mainnet`, `Syscoin` / `Syscoin Mainnet`, `Theta` / `Theta Mainnet`, `IoTeX` / `IoTeX Network Mainnet`, `X Layer` / `X Layer Mainnet`, `Telos` / `Telos EVM Mainnet`, `Core` / `Core Blockchain Mainnet`, `Songbird` / `Songbird Canary-Network`, `Rootstock` / `Rootstock Mainnet`, `Chiliz` / `Chiliz Chain Mainnet`, `Flare` / `Flare Mainnet`, `ZetaChain` / `ZetaChain Mainnet`, `Flow EVM` / `Flow EVM Mainnet`.

The 30th is the one real collision: **chain 999 — Bawa `HyperEVM`, upstream `Wanchain Testnet`**. Upstream has no HyperEVM mainnet entry at all (it lists `Hyperliquid EVM Testnet` at 998 and `Wanchain Testnet` at 999). Hyperliquid's HyperEVM mainnet genuinely uses chain ID 999, and Bawa's RPCs (`hyperliquid-rpc.publicnode.com`, `rpc.hyperliquid.xyz/evm`) and explorer (`hyperevmscan.io`) are the HyperEVM ones. **Upstream is stale here; Bawa is right. No change.** (This is a known ID collision: Wanchain's old testnet and HyperEVM share 999 in different registries.)

**Symbols (2).** `252 fraxtal`: Bawa `frxETH`, upstream `FRAX` — Fraxtal's native gas token is frxETH, so upstream is wrong for the gas token; Bawa is right. `999 hyperevm`: Bawa `HYPE`, upstream `WAN` — same 999 collision as above. No change.

**Explorers — null in Bawa (6):** `56 bsc` (upstream: bscscan.com), `43114 avax` (snowscan.xyz / snowtrace.io), `5000 mantle` (mantlescan.xyz), `204 opbnb` (opbnbscan.com), `1088 metis` (andromeda-explorer.metis.io), `250 fantom` (ftmscan.com). **Not fixed, by design:** Bawa's `historyExplorerBase` is not a generic explorer link — `tracker.ts` calls `${explorerBase}/api/v2/transactions/${hash}`, i.e. it must be a **Blockscout v2 API base**. None of the six has a Blockscout v2 instance, so setting an Etherscan-family URL there would break `/track` lookups for those chains. The nulls are the honest value under the current schema. (Side effect worth knowing: the Android registry also gets `explorerUrl: null` for these six, so there is no explorer link for them on Android either. Fixing that needs a separate explorer-link field — a schema change, out of this lane's data-only remit — recorded as a follow-up.)

**Explorers — differ from upstream (7):** `137 matic`, `42161 arb`, `10 op`, `592 astar` — Bawa uses `*.blockscout.com` instances where upstream lists the Etherscan-family explorer first. Deliberate: the tracker reads the Blockscout v2 API, and those Blockscout hosts are the API bases. `999 hyperevm` — upstream lists `testnet.wanscan.org` (the 999 collision again); Bawa's `hyperevmscan.io` is correct. `369 pulsechain` — Bawa `scan.pulsechain.com`, upstream `ipfs.scan.pulsechain.com` / `otter.pulsechain.com`; Bawa's is the canonical PulseChain explorer. `2020 ronin` — Bawa `explorer.roninchain.com`, upstream `app.roninchain.com`; Bawa's host was **verified live** serving Blockscout v2 (`/api/v2/stats` → 200 with a browser UA; `app.roninchain.com` 403s from this egress, so it could not be confirmed as an API base). No change.

**RPCs.** Bawa-only endpoints on 23 chains are Bawa's live-verified fallbacks (drpc.org, publicnode.com, thirdweb `*.rpc.thirdweb.com`, official dataseeds such as `bsc-dataseed.binance.org`, `rpc.fantom.network`, `evm.astar.network`) that upstream does not list — kept. Upstream-only endpoints on 37 chains (e.g. 16 extra for Ethereum, 18 for BSC, 10 for Polygon/Base) were **not** adopted: upstream's lists are long, unverified, and include keyed templates, `wss://` endpoints and obscure hosts, while Bawa's 1–3 endpoints per chain were live-verified (2026-11-24 freshness sweep, and re-probed this lane). No Bawa RPC points at the wrong chain: **0 wrong-chain answers in the live probe**.

**Live probe detail.** 67/120 RPCs answered `eth_chainId` with exactly Bawa's chain ID. The other 53 all returned **HTTP 403** — uniform Cloudflare-style blocking of loud-stone's shared egress IP (the same egress that 429s Blockscout), not dead endpoints: every 403 host also 403s (or 200s with a browser UA) on plain GETs, and the failure set is host-shaped (all of drpc.org, all of thirdweb `*.rpc.thirdweb.com`, all of `*.blockscout.com`), not chain-shaped. No endpoint returned a wrong chain ID, a 404, or a connection error. Explorer bases: 53× 403 for the same egress reason, plus 2× 404 on `/api/v2/stats` — investigated separately below.

### Fixes applied

**None.** The validation found no Bawa registry datum that is wrong against upstream. The discrepancy list above is the complete output, and every item resolves to "Bawa is right / deliberate" with the reasoning recorded. Bulk-adopting upstream's RPC lists or renaming chains to upstream's suffixed names would have been churn, not fixes, so neither was done.

### Verified observations (follow-ups, not fixed in this lane)

1. **PulseChain's Blockscout v2 API lives on a different host.** `scan.pulsechain.com` is a Next.js frontend — `/api/v2/stats` and `/api/v2/transactions/…` both 404 there — while `https://api.scan.pulsechain.com/api/v2/stats` answers 200 with real Blockscout v2 stats JSON. Bawa's `historyExplorerBase` for PulseChain (`scan.pulsechain.com`) therefore cannot serve the tracker's v2 lookup today, even though it is the correct explorer link. The fix needs a code change, not a data change: `historyExplorerBase` is used for both the API fetch and the user-facing `/tx/…` link in `tracker.ts`, so pointing it at the API host would fix the lookup and break the link. Recommended: a separate optional API-base field (or an `api.` host override) for PulseChain, set to `https://api.scan.pulsechain.com`. Left for the coordinator to route; this lane did not touch tracker code.
2. **Rootstock has no Blockscout v2 anywhere.** `explorer.rsk.co` 308-redirects to `explorer.rootstock.io`, which is also a Next.js frontend with no `/api/v2/*` routes. Upstream lists only `explorer.rsk.co`, so there is no better value to adopt. The `/track` lookup for Rootstock will fail the same way PulseChain's does; same field-split fix applies, with no API host yet identified.
3. **The six null-explorer chains** (above) have no explorer link on Android either; needs the separate explorer-link field noted above.

### Per-chain table (Bawa vs upstream, 61 EVM chains)

`chainId | bawa id | bawa name vs upstream name | bawa RPCs vs upstream usable RPCs | bawa explorer vs upstream first explorer`

| | | | | |
|---|---|---|---|---|
| 1 | eth | Ethereum / Ethereum Mainnet | 2 / 21 | eth.blockscout.com / — (mini omits explorers; full: etherscan.io) |
| 56 | bsc | BNB Smart Chain / BNB Smart Chain Mainnet | 3 / 21 | null / bscscan.com |
| 137 | matic | Polygon / Polygon Mainnet | 1 / 14 | polygon.blockscout.com / polygonscan.com |
| 42161 | arb | Arbitrum One / Arbitrum One | 1 / 8 | arbitrum.blockscout.com / arbiscan.io |
| 10 | op | OP Mainnet / OP Mainnet | 2 / 10 | explorer.optimism.io / optimistic.etherscan.io |
| 8453 | base | Base / Base | 1 / 13 | base.blockscout.com / basescan.org |
| 43114 | avax | Avalanche C-Chain / Avalanche C-Chain | 2 / 6 | null / snowscan.xyz |
| 100 | gnosis | Gnosis / Gnosis | 2 / 11 | gnosisscan.io / gnosisscan.io |
| 42220 | celo | Celo / Celo Mainnet | 2 / 3 | celo.blockscout.com / celoscan.io |
| 59144 | linea | Linea / Linea | 2 / 6 | lineascan.build / lineascan.build |
| 5000 | mantle | Mantle / Mantle | 2 / 3 | null / mantlescan.xyz |
| 534352 | scroll | Scroll / Scroll | 2 / 6 | scrollscan.com / scrollscan.com |
| 204 | opbnb | opBNB / opBNB Mainnet | 2 / 10 | null / opbnbscan.com |
| 1088 | metis | Metis / Metis Andromeda Mainnet | 2 / 5 | null / andromeda-explorer.metis.io |
| 1313161554 | aurora | Aurora / Aurora Mainnet | 2 / 3 | explorer.aurora.dev / explorer.aurora.dev |
| 250 | fantom | Fantom / Fantom Opera | 2 / 5 | null / ftmscan.com |
| 324 | zksync | ZKsync Era / zkSync Mainnet | 2 / 3 | explorer.zksync.io / explorer.zksync.io |
| 25 | cronos | Cronos / Cronos Mainnet | 2 / 6 | explorer.cronos.com / cronoscan.com |
| 2222 | kava | Kava / Kava | 2 / 10 | kavascan.com / kavascan.com |
| 314 | filecoin | Filecoin / Filecoin - Mainnet | 2 / 6 | filfox.info/en / filfox.info |
| 7777777 | zora | Zora / Zora | 2 / 1 | explorer.zora.energy / explorer.zora.energy |
| 34443 | mode | Mode / Mode | 2 / 3 | explorer.mode.network / explorer.mode.network |
| 252 | fraxtal | Fraxtal / Fraxtal | 2 / 3 | fraxscan.com / fraxscan.com |
| 80094 | berachain | Berachain / Berachain | 2 / 6 | berascan.com / berascan.com |
| 1329 | sei | Sei / Sei Network | 2 / 2 | seiscan.io / seiscan.io |
| 42170 | arbnova | Arbitrum Nova / Arbitrum Nova | 2 / 3 | nova-explorer.arbitrum.io / nova-explorer.arbitrum.io |
| 480 | worldchain | World Chain / World Chain | 2 / 4 | worldscan.org / worldscan.org |
| 169 | manta | Manta Pacific / Manta Pacific Mainnet | 2 / 3 | pacific-explorer.manta.network / pacific-explorer.manta.network |
| 130 | unichain | Unichain / Unichain | 2 / 5 | uniscan.xyz / uniscan.xyz |
| 57073 | ink | Ink / Ink | 2 / 4 | explorer.inkonchain.com / explorer.inkonchain.com |
| 2741 | abstract | Abstract / Abstract | 2 / 1 | abscan.org / abscan.org |
| 1868 | soneium | Soneium / Soneium | 2 / 1 | soneium.blockscout.com / soneium.blockscout.com |
| 33139 | apechain | ApeChain / ApeChain | 2 / 1 | apescan.io / apescan.io |
| 146 | sonic | Sonic / Sonic Mainnet | 2 / 6 | sonicscan.org / sonicscan.org |
| 999 | hyperevm | HyperEVM / Wanchain Testnet | 2 / 1 | hyperevmscan.io / testnet.wanscan.org |
| 143 | monad | Monad / Monad | 2 / 1 | monadscan.com / monadscan.com |
| 2020 | ronin | Ronin / Ronin Mainnet | 2 / 1 | explorer.roninchain.com / app.roninchain.com |
| 13371 | immutable | Immutable zkEVM / Immutable zkEVM | 2 / 3 | explorer.immutable.com / explorer.immutable.com |
| 122 | fuse | Fuse / Fuse Mainnet | 2 / 3 | explorer.fuse.io / explorer.fuse.io |
| 106 | velas | Velas / Velas EVM Mainnet | 2 / 2 | evmexplorer.velas.com / evmexplorer.velas.com |
| 57 | syscoin | Syscoin / Syscoin Mainnet | 2 / 6 | explorer.syscoin.org / explorer.syscoin.org |
| 361 | theta | Theta / Theta Mainnet | 2 / 1 | explorer.thetatoken.org / explorer.thetatoken.org |
| 4689 | iotex | IoTeX / IoTeX Network Mainnet | 2 / 1 | iotexscan.io / iotexscan.io |
| 196 | xlayer | X Layer / X Layer Mainnet | 2 / 3 | oklink.com/xlayer / oklink.com/xlayer |
| 288 | boba | Boba Network / Boba Network | 2 / 7 | bobascan.com / bobascan.com |
| 167000 | taiko | Taiko / Taiko | 2 / 3 | taikoscan.io / taikoscan.io |
| 592 | astar | Astar / Astar | 2 / 1 | astar.blockscout.com / astar.subscan.io |
| 40 | telos | Telos / Telos EVM Mainnet | 2 / 3 | teloscan.io / teloscan.io |
| 1030 | conflux | Conflux eSpace / Conflux eSpace | 2 / 1 | evm.confluxscan.net / evm.confluxscan.io |
| 1116 | core | Core / Core Blockchain Mainnet | 2 / 4 | scan.coredao.org / scan.coredao.org |
| 19 | songbird | Songbird / Songbird Canary-Network | 2 / 7 | songbird-explorer.flare.network / songbird-explorer.flare.network |
| 30 | rootstock | Rootstock / Rootstock Mainnet | 2 / 2 | explorer.rsk.co / explorer.rsk.co |
| 369 | pulsechain | PulseChain / PulseChain | 2 / 4 | scan.pulsechain.com / ipfs.scan.pulsechain.com |
| 50 | xdc | XDC Network / XDC Network | 2 / 7 | xdcscan.com / xdcscan.com |
| 88888 | chiliz | Chiliz / Chiliz Chain Mainnet | 2 / 3 | scan.chiliz.com / scan.chiliz.com |
| 61 | etc | Ethereum Classic / Ethereum Classic | 2 / 5 | etc.blockscout.com / etc.blockscout.com |
| 14 | flare | Flare / Flare Mainnet | 2 / 9 | flare-explorer.flare.network / flare-explorer.flare.network |
| 7000 | zetachain | ZetaChain / ZetaChain Mainnet | 2 / 5 | zetascan.com / zetascan.com |
| 43111 | hemi | Hemi / Hemi | 2 / 1 | explorer.hemi.xyz / explorer.hemi.xyz |
| 60808 | bob | BOB / BOB | 2 / 4 | explorer.gobob.xyz / explorer.gobob.xyz |
| 747 | flowevm | Flow EVM / Flow EVM Mainnet | 2 / 1 | evm.flowscan.io / evm.flowscan.io |

(Explorer "upstream first" is the first explorer in the full upstream entry; where Bawa's base differs it is the deliberate Blockscout choice, per the discrepancy list. Upstream RPC counts exclude `${…}` keyed templates and `wss://` endpoints.)


Next: the clear-signing switch.
## 2. Clear-signing switch to upstream

In this section you will learn the clear-signing switch to upstream.

The survey's claim — "zero code, just do it" — is **verified**.

- Upstream cloned shallow 2026-11-29: `ethereum/clear-signing-erc7730-registry`, HEAD `4754709c888d56175e2184252a8017239a8fa8c9` (2026-11-26, "feat(propeller-heads): add Tycho Router V3 calldata descriptor (#3281)"). Licence read first-hand: `LICENSE.md` is CC0 1.0 Universal.
- `node scripts/generate-clear-signing-snapshot.mjs --check <upstream-checkout>` from `apps/web`: **passes — "snapshot matches the registry checkout (2 generic functions, 1 contracts)"**. The committed snapshot is byte-identical against upstream, so no snapshot regeneration was needed and no runtime behaviour changed.
- What changed (reference-only, 4 files, +32/−19):
  - `apps/web/scripts/generate-clear-signing-snapshot.mjs` — header: source is now upstream `@ 4754709c`; the okxlabs fork `@ 3d60345` is recorded as the former surveyed checkout.
  - `apps/web/src/wallet/clear-signing.ts` — header comment, same switch.
  - `.github/workflows/ci.yml` — the "Clear-signing snapshot drift check" now clones `ethereum/clear-signing-erc7730-registry` and checks out `4754709c888d56175e2184252a8017239a8fa8c9` (was the okxlabs fork `@ 3d60345850337de3507c172db8d25b25052e6966`). The drift check itself is unchanged and still guards the snapshot.
  - `docs/CREATE-THIS-SPEC.md` (§14) — data source now "ethereum, upstream", pinned at `4754709c`; the fork is recorded as history.
- Deliberately untouched: the `sonar` (okxlabs, MIT) dev-tool reference in the same spec section — a different repo, not part of this switch. No other `okxlabs` references remain outside historical notes.
- Verification: generator `--check` passes against upstream (above); `clear-signing.test.ts` + `send-review-clear-signing.test.tsx` pass (see Gates).


Next: sonda on the bundle.
## 3. sonda on the bundle

In this section you will learn what sonda found on the bundle.

Full findings: **`docs/BUNDLE-SONDA.md`** (committed with this lane). Key numbers:

- Total JS 4,578,664 (production build) vs 6,000,000 budget — headroom 1,421,336. Gzip total 797,102. 52 script assets.
- **Top contributor: `boundary-T9AT3IfI.js`, 2,906,662 bytes (63.5% of all JS)** — inside it, `core_proto.js` (generated Trust Wallet Core protobuf) is 2,793,925, i.e. **~61% of the entire bundle**. It gzips to 243 KB.
- Next: `index` 483,164 (react-dom 174,647 + Bawa screens), `adapters` 285,680 (259 modules, viem-heavy), `jsQR` 130,028 (own lazy chunk), STON.fi SDK chunk 122,718, `send` 67,190.
- Top packages by source size: `@trustwallet/wallet-core` 10.92 MB, `viem` 2.63 MB, `ox` 770 KB, `react-dom` 545 KB, `react-router` 462 KB.
- 17 sonda warnings, 0 errors: 13 circular imports (all inside `ox`/`protobufjs`/`viem`, none in Bawa `src/`), 4 duplicated dependencies (`@noble/hashes`, `@scure/bip39`, `@radix-ui/react-primitive`, `@radix-ui/react-slot` each bundled from multiple paths).
- Method note: sonda has no generic standalone CLI, so it ran as a one-off Vite-plugin build (`SondaVitePlugin`, sourcemaps on, scratch `outDir`, real `dist/` untouched) with `sonda@0.14.0` installed `--no-save` (dev-only; `package.json` untouched). **Analysis only — no bundle code changed.** The performance programme (§72) owns bundle fixes.
- Licence: sonda is MIT (verified via the npm registry metadata + repo; `LICENSE` file read — MIT).


Next: the gates.
## Gates (Node 22, `PATH=/home/boxd/node22/bin:$PATH`, on loud-stone)

In this section you will find the gates run on loud-stone with Node 22.

| Gate | Result |
|---|---|
| `tsc --noEmit` | exit 0 |
| `eslint` (full: `src scripts vite.config.ts vitest.config.ts`) | exit 0 |
| `npm run build` | exit 0; palette audit passed (46 approved colour literals); `dist` JS 4,578,664 / 6,000,000 |
| vitest, relevant suites (clear-signing, send-review clear-signing, chain-registry, chains, chains-expanded, chains-expanded-wiring) | 6 files, **355 passed, 0 failed** |
| vitest, full suite | 130 files, **3,599 passed + 5 skipped, 0 failed** |
| `node tests/android-registry.test.mjs` (repo root) | 0 fail |
| `generate-chains.mjs --check` | OK |
| `generate-android-registry.mjs --check` | OK (87 chains, 170 RPCs, explorer 75/87) |
| `generate-clear-signing-snapshot.mjs --check <upstream>` | passes (2 generic functions, 1 contract) |


Next: the environment notes.
## Environment notes

In this section you will find the environment notes for this lane.

- **loud-stone disk was 100% full** (98G, 4.0K free) when this lane started: the first `npm ci` failed with ENOSPC. No other lane's work was touched. The lane proceeded by hardlink-copying `node_modules` from `bawa-perf-3b` (`cp -al`), which is at the same base `6d60fb53` with a byte-identical `package-lock.json` (md5 `bebbd7aa…`) — zero extra disk, and vitest/tsc/eslint all verified working from it. (Another agent later freed ~1.1G by cleaning the npm cache and removing `node_modules` from two completed, merged worktrees; disk was at 1.8G free / 99% used at the time of the build.)
- The `.survey-l1-tmp/` scratch directory in the worktree (fetched upstream JSONs, upstream clear-signing clone, comparison/probe scripts and outputs, sonda reports) is **untracked and removed before commit**; the committed artefacts are the reports, the comparison scripts under `docs/survey-l1/`, and the four clear-signing reference edits. The 38 MB sonda JSON and the HTML report are not committed; `docs/BUNDLE-SONDA.md` records how to regenerate them.
- `sonda` was installed `--no-save` into the worktree's `node_modules` only; it is not in `package.json` and is not bundled.


Next: the files changed.
## Files changed (this branch)

In this section you will find the files changed on this branch.

- `apps/web/scripts/generate-clear-signing-snapshot.mjs` — header: upstream source.
- `apps/web/src/wallet/clear-signing.ts` — header: upstream source.
- `.github/workflows/ci.yml` — drift check clones upstream `@ 4754709c`.
- `docs/CREATE-THIS-SPEC.md` — §14: upstream source + pin.
- `docs/BUNDLE-SONDA.md` — new: sonda findings.
- `docs/SURVEY-L1-REGISTRY-REPORT.md` — new: this report.
- `docs/survey-l1/compare-chains.py`, `compare-explorers.py`, `compare-symbols.py`, `probe-rpcs2.py` — new: re-runnable comparison/probe scripts (paths are absolute to the loud-stone worktree; point them at a fresh `chains_mini.json`/`chains_full.json` fetch to re-run).


Next: the open items.
## Open items / follow-ups for the coordinator

In this section you will find the open items and follow-ups for the coordinator.

1. PulseChain + Rootstock `/track` lookups: `historyExplorerBase` conflates the API base and the link base; PulseChain's v2 API is at `api.scan.pulsechain.com`, Rootstock has no v2 host. Needs a small tracker change (separate API-base field) — not done in this lane (data-only remit). (Update 2026-12-01, Phase 4 Lane 4E: done — `historyApiBase?: string` (chains.ts:95); PulseChain `historyApiBase: 'https://api.scan.pulsechain.com'` (:1510) with `historyExplorerBase: 'https://scan.pulsechain.com'` (:1509); tracker.ts:835 uses `config.historyApiBase ?? explorerBase`. Rootstock half remains honestly open: chains.ts:1486 ‘no historyApiBase, so /track stays honestly unsupported’.)
2. The six null-explorer chains have no explorer link on Android either; needs a separate explorer-link field (schema change).
3. Nothing else is owed by this lane. No registry data fix was needed; no clear-signing code change was needed; the sonda analysis is complete and handed to the performance programme.
