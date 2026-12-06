# Devnet-mode Send crash fix (2026-11-24)

> **Scope:** this page is the fix record for the devnet-mode Send crash found on 2026-11-24. It is retained as written, with a currency note at the top for what has changed since. Read the currency note first — two statements in the original record no longer hold — then read the record for the bug, the fix, and the verification.
>
> **What you will be able to do after reading this page:** explain how the crash happened through both of its paths, name the three parts of the fix and why each was needed, and tell what was verified in CDP and what was deliberately not re-verified.

## Contents

- [Currency note](#currency-note-2026-12-02-fix-audit-3-lane-f-audit-redo-finding-1f-f40)
- [Order and agent](#order-and-agent)
- [The bug](#the-bug)
- [The fix](#the-fix-appswebsrcscreenssendtsx-only-2-files-1169)
- [Tests](#tests-3-new-in-appswebsrcscreenssendtesttsx)
- [Gates (Node 22)](#gates-node-22)
- [CDP verification](#cdp-verification-fixed-build-served-statically-on-4295-hash-verified-served-js-index-czvsoqifjs-sha256-a9e11c55-matches-dist)
- [Skills read](#skills-read)

## Currency note (2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F40)

This fix record is from 2026-11-24, retained as written below. Since then: "Broadcast untouched (mainnet stays disabled)" no longer holds — EVM broadcast is live since 2026-11-29 via the single Send tap (first live mainnet send, OP Mainnet, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250); non-EVM chains still cannot broadcast. "Mainnet still offers all 22 chains" is now 87 chains (22 curated + 65 expansion). The header "(send.tsx only, 2 files, +116/−9)" names one file but counts two — the two files are `send.tsx` and `send.test.tsx` (3 new tests). The fix itself holds: `DEVNET_CHAINS = ['btc','eth','trx','ton']` is intact at `devnet-setting.tsx:18`.

## Order and agent

Owner order 2026-11-24 ~13:17 IST ("Fix the devnet crash too"). The crash was found by the BSC-send agent while fixing native BSC sending.

Agent: hands-on Muse, **0 Sol calls**. Branch `panel-rebuild/devnet-send-crash`, commit `89a5804` (on token-gaps `047232e`). Merged into `panel-rebuild/token-gaps` (fast-forward) and pushed — token-gaps `89a5804`, verified by fresh ls-remote. Orion reviewed the diff and the CDP screenshots first-hand, ran tsc 0 + send.test.tsx (27 passed) on the branch tree.

## The bug

In devnet mode, the Send chain picker offered all 22 chains. Picking a non-devnet chain (e.g. BSC) advanced to the token step, and picking a token advanced to the details step — where the banner renders `devnetChainConfig(chain).devnetName`. `devnetChainConfig` throws `No devnet configuration for chain: bsc.` for the 18 chains without a test network, React unmounted the screen, and the user saw the app's error boundary ("Unable to show your wallet"). Reproduced first-hand in CDP on the unfixed tree (047232e): 22 chips offered, BSC picked, `<main>` gone, console error `No devnet configuration for chain: bsc.`

The mechanism matters: the crash was not in the picker, it was in the banner. The picker offered a choice the rest of the flow could not honour, and the failure surfaced three steps later when the details step tried to name the test network for a chain that has none. A throwing function called during render unmounts the screen in React — that is why the user saw the error boundary instead of a form error.

A second path to the same crash: a shared Bawa send link (`/send?chain=bsc&to=...`) opened in devnet mode. `applyPrefill` sets the chain and jumps straight to the details step, so the banner threw on render even without the picker. The picker fix alone would not have closed this path, which is why the fix has a guard as well as a picker change (see below).

## The fix (apps/web/src/screens/send.tsx only, 2 files, +116/−9)

1. **Picker (primary):** the chain step offers only the chains that can send in the current mode — `DEVNET_CHAINS` (`btc`, `eth`, `trx`, `ton`) in devnet mode, `SUPPORTED_CHAINS` on mainnet. The impossible choice cannot be picked.
2. **Starting chain:** `chainsWithWallet` follows the same offered list, so the starting chain is always a devnet chain in devnet mode (previously `selectedChain` could start the flow on BSC and the chain-step banner threw at mount).
3. **Guard (defence in depth, and required for the deep-link path):** one `devnetName` computed with the non-throwing `devnetChainConfigOrUndefined` (the pattern receive.tsx and asset-detail.tsx already use). It replaces all three throwing `devnetChainConfig(chain)` render calls (banner, review prop, result text). A non-devnet chain forced by a link now shows the honest banner "Devnet test mode. BNB Smart Chain has no test network — pick a chain with one." instead of unmounting.

No mainnet behaviour changed (mainnet still offers all 22 chains). Broadcast untouched (mainnet stays disabled). The BSC native-send fix untouched. The fix is deliberately narrow: it changes what the picker offers and what the banner does when forced, and nothing else — so the mainnet flow, the broadcast state, and the BSC fix it was found beside are all provably unaffected.

## Tests (3 new, in apps/web/src/screens/send.test.tsx)

- Devnet picker offers only the four devnet chains.
- A non-devnet starting chain falls back to a devnet chain.
- A devnet-mode send link for a non-devnet chain shows the honest message, not a crash.

Proven to catch the bug: with the send.tsx fix stashed, all 3 fail (picker: 22 chips vs 4; deep link: `No devnet configuration for chain: bsc.`). With the fix, all 3 pass. The stash test is the proof the tests are not vacuous: a test that passes with the fix removed proves nothing, and these three were shown to fail without it.

## Gates (Node 22)

tsc 0 · build 0 · vitest **1,947 passed / 5 skipped / 0 failed (94 files)** — baseline 1,944 + 3 new · eslint 0 · npm audit 0.

## CDP verification (fixed build, served statically on :4295, hash-verified: served JS index-CZvSOqIF.js sha256 a9e11c55… matches dist)

- Devnet chain picker: exactly 4 chips (Bitcoin, Ethereum, TRON, TON) at 390 and 1440; BSC not offered — the crash path is closed.
- Devnet ETH details: renders normally with the Sepolia banner (390 + 1440).
- Devnet BSC deep link: lands on the details step with the honest "has no test network" banner, recipient prefilled, balance "unavailable", fee estimate unavailable — no unmount (390 + 1440).
- Mainnet unchanged: 22 chips, BSC offered, BSC details renders (From = vault BSC address, Balance 0 BNB, no "isn't available yet").
- Console: no "No devnet configuration" error anywhere; only the known CSP meta warning and one TonCenter 429.

Not re-verified: a devnet send carried all the way to review/sign for a devnet chain — the ETH details step renders and the preview runs the live Sepolia adapter (Balance 0 ETH, honest "Max is unavailable"), but the review/sign steps need a funded devnet wallet, which the earlier devnet programme already proved for TON and which this fix does not touch. The existing devnet broadcast test still passes in the suite. The limit is stated because the fix touches the flow that leads to review/sign: the steps before review are verified live, the steps after it are verified by the suite, and the boundary between the two is named rather than blurred.

## Skills read

- `cdp-visual-verification` (full) and `order-traceability-checklist` (head; the single-fix scope meant the CDP skill carried the verification).

## Next step

For the BSC-send fix this crash was found beside, see [BSC-SEND-FIX.md](BSC-SEND-FIX.md). For the Send flow as it stands now, see [SEND-FLOW.md](SEND-FLOW.md).
