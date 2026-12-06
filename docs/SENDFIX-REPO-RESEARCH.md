# Send-flow fix programme — repo research: a better reference repo for Send, fees and camera scan

**Date:** 2026-11-29. **Agent:** hands-on Muse, **0 Sol calls**, 0 external-model calls.
**Base:** `panel-rebuild/token-gaps` at `c631f65`. **Owner order:** 2026-11-29 ~01:54 IST —
"find more perfect repo which could help you" (Send flow, fee estimation, camera-scan UI).
**Clones read first-hand on loud-stone:** `/home/boxd/workspace/sendfix-research/`
(`bluewallet`, `electrum`, `metamask-extension` — see §3 for the MetaMask restriction).
**Status:** research only. Nothing copied verbatim, no dependency added, no Bawa code
changed by this lane. Any adoption is a follow-up owner decision.

## Who this research is for

This research is for a reader who needs a better reference repo for Send, fees and camera scan — the answer to the owner's order "find more perfect repo which could help you" (2026-11-29 ~01:54 IST). After reading it you will be able to state the verdict (BlueWallet recommended, Electrum as supporting reference for fee methodology), the patterns taken file by file, why BlueWallet is a better fit than the ones already surveyed, what was checked and rejected, what was not done, and what the fix lanes (A–D) should take from it.

**Method.** Date 2026-11-29. Agent: hands-on Muse, 0 Sol calls, 0 external-model calls. Base: `panel-rebuild/token-gaps` at `c631f65`. Clones read first-hand on loud-stone: `/home/boxd/workspace/sendfix-research/` (`bluewallet`, `electrum`, `metamask-extension` — see §3 for the MetaMask restriction). Status: research only. Nothing copied verbatim, no dependency added, no Bawa code changed by this lane. Any adoption is a follow-up owner decision.

**Scope.** The three fix areas: the stepped Send flow, Slow / Medium / Fast fee tiers from live network data, and the camera-scan screen — plus the 498-repo wallet-org survey context that explains why BlueWallet is the first source surveyed that actually is a self-custodial wallet app with all three.

## Terminology

- **Reference repo:** a public repository whose patterns the fix lanes can adopt — nothing copied verbatim, no dependency added.
- **Fee tiers:** Slow / Medium / Fast, from live network data (mempool histogram for Bitcoin, `estimateFeesPerGas` for EVM).
- **Supporting reference:** a repo used for methodology only — Electrum, for the fee methodology BlueWallet implements over the Electrum protocol.
- **Wallet-org survey:** the 498-repo survey (`~/workspace/wallet-repos/SURVEY.md`, 2026-11-25) that found no wallet app at all — Bitget and OKX are closed source, everything usable was an SDK or API needing keys, accounts or a backend.


Next: the verdict.
## Verdict

In this section you will find the verdict: BlueWallet recommended, Electrum as supporting reference for fee methodology — and the honest limit up front.

**Recommended: BlueWallet (`BlueWallet/BlueWallet`, MIT).** It is the first source
surveyed anywhere in this programme that actually *is* a self-custodial wallet app
with all three fix areas — a stepped Send flow, Slow / Medium / Fast fee tiers from
live network data, and a camera-scan screen — in one readable TypeScript codebase,
under a licence that permits copying with attribution. The 498-repo wallet-org survey
(`~/workspace/wallet-repos/SURVEY.md`, 2026-11-25: Bitget, OKX, WalletConnect, Coinbase,
Privy) found **no wallet app at all** — the Bitget and OKX apps are closed source, and
everything usable was an SDK or API needing keys, accounts or a backend. BlueWallet
needs none of those. Supporting reference for fee methodology only: **Electrum
(`spesmilo/electrum`, MIT)** — the upstream of the mempool-histogram fee estimation
BlueWallet implements over the Electrum protocol.

One honest limit, stated up front: BlueWallet is **Bitcoin-only**. It has no EVM code,
so it contributes nothing to EIP-1559 fee estimation — Bawa's EVM tiers still rest on
viem's `estimateFeesPerGas` (already the source; see `docs/SEND-FLOW.md` §4), and no
licensable repo found here improves on that. The recommendation covers the Send step
design, the Bitcoin fee tiers, and the camera-scan UI — the three areas where the
surveyed repos offered nothing.


Next: BlueWallet.
## 1. BlueWallet — recommended

In this section you will learn BlueWallet, the recommended reference — the patterns taken, file by file, and why it fits better than the ones already surveyed.

- **Repo:** https://github.com/BlueWallet/BlueWallet — "Bitcoin wallet for iOS &
  Android. Built with React Native". Language: TypeScript (per GitHub API).
- **Tip read:** `f6c5721eaa7ffd763c321aca4b25ade66577107f` (2026-11-28), shallow clone
  (`--depth 1`, master) on 2026-11-29, 32 MB on disk.
- **Licence: MIT — verified first-hand from the clone's `LICENSE` file** ("MIT License",
  "Copyright (c) 2026 BlueWallet developers", "Permission is hereby granted, free of
  charge, to any person obtaining a copy of this software … to use, copy, modify, merge,
  publish, distribute, sublicense, and/or sell copies"). Permits copying with the
  copyright notice included. No key, account, backend or projectId needed for any of
  the patterns below.

### Patterns taken, file by file

| Fix area | Pattern in BlueWallet | Where (tip `f6c5721`) | What Bawa takes from it |
|---|---|---|---|
| Send step design | Stepped flow: `SendDetails` (address + amount + fee) → `Confirm` → `Broadcast` → success, as separate screens in one stack (`navigation/SendDetailsStack.tsx`), with the fee selector on the details step and the review screen showing only what was already quoted | `screen/send/SendDetails.tsx` (1,785 lines), `screen/send/Confirm.tsx` (496), `screen/send/Broadcast.tsx` (211) | Confirms Bawa's chain → token → details → review → result steps (`screens/send.tsx:160`, six labels incl. Sign) are the right shape; the fix lanes keep the steps and fix inside them, rather than restructuring. The Confirm screen is the model for what Bawa's review screen must show before signing (network, sender, recipient, amount, fee — all from live figures, none invented). |
| Fee tiers | Three live tiers — Slow / Medium / Fastest — from network data, with a custom-fee override and a replace-by-fee suggestion component. Tiers are derived, never invented: `NetworkTransactionFees.recommendedFees()` reads the mempool fee histogram plus Bitcoin Core `estimatefee` at 1 / 18 / 144 blocks, with a 15-second timeout race and a sanity check (a histogram whose top rate exceeds 1,000 sat/vB is distrusted and Core estimates are used instead). On any failure it falls back to the static default `(2, 1.5, 1)` sat/vB — and when two tiers come back equal it bumps the faster one (+1, or +0.5 on the middle) so the three choices stay distinct. | `models/networkTransactionFees.ts` (whole file, ~60 lines); `blue_modules/BlueElectrum.ts:1371` (`estimateFees`, `estimateFee`, `calcEstimateFeeFromFeeHistorgam`); `screen/send/SendDetails.tsx:130,134,145-182,289-353` (preset selection, precalc, fallback to `fastestFee`); `components/ReplaceFeeSuggestions.tsx` (224 lines) | The tier-derivation discipline Bawa already follows for EVM (`wallet/fee-tiers.ts`: Slow ×1 / Standard ×1.5 / Fast ×2 on the live max fee) is the same shape as BlueWallet's BTC tiers — and BlueWallet adds two behaviours Bawa's BTC path lacks and the fix lanes should adopt: (a) three live BTC rates instead of Bawa's single fastest rate (`adapters/btc.ts:192-206` reads only `fastestFee` from mempool.space `/v1/fees/recommended`, falling back to `/fee-estimates` target 1), and (b) distinct-tier bumping plus an honest static fallback instead of failing the preview when the fee source is down. |
| Camera-scan UI | Full-screen camera screen, not an inline preview: `CameraScreen` wraps `react-native-camera-kit` with `scanBarcode`, `scanThrottleDelay={100}` (the library defaults to 2,000 ms, which drops unique frames of animated QR codes at ~500 ms/frame), torch on/off, pinch zoom to 10×, `resetFocusWhenMotionDetected`, and file-import + image-picker buttons inside the camera UI. The permission-denied state is a full screen — "open settings" + import-a-file + pick-an-image + cancel — never a dead end. Duplicate scans are suppressed by a SHA-256 cache of the payload. Animated QR codes (UR / BBQR, e.g. PSBTs) are assembled across frames with a visible progress indicator ("please continue scanning", `have / total`). A hidden manual-input backdoor (tap 10×) exists so QR scanning is testable end-to-end without a camera. | `screen/send/ScanQRCode.tsx` (343 lines, incl. `scannedCache`, `_onReadUniformResourceV2`, `showFilePicker`, `onShowImagePickerButtonPress`, the denied-permission render); `components/CameraScreen.tsx` (266 lines, `scanThrottleDelay={100}`, torch, zoom); `helpers/scan-qr.ts` (`isCameraAuthorizationStatusGranted`) | Directly maps onto Bawa's scanner (`wallet/qr-scanner.tsx`): Bawa already decodes at ~10 fps (100 ms — the same interval BlueWallet had to set explicitly), already retries the rear camera once and already offers image upload. What Bawa lacks and the scanner lane should take: (a) a scan overlay / viewfinder guide — Bawa shows a bare 16:9 cropped video with no frame, torch or zoom; (b) the denied-permission screen that offers settings + file + image + cancel in one place, instead of a single message line; (c) a duplicate-scan guard (Bawa's `scannedRef` already prevents a second callback, but BlueWallet's content-hash cache is the reasoned form of it); (d) a manual-input path for testing (Bawa has none). |

### Why it is a better fit than the ones already surveyed

1. **It is a wallet app, not an SDK.** The survey's 19 usable repos are all
   libraries, CLIs, MCP servers or API skills (Bitget Agent API, OKX js-wallet-sdk,
   WalletConnect sign-client, Coinbase cbpay-js, Privy Shamir). None contains a Send
   screen, a fee-tier picker or a scanner. BlueWallet contains all three, wired
   together the way Bawa wires them.
2. **Licence permits use; nothing else to buy.** MIT, verified in the clone. No API
   key, no HMAC secret, no backend proxy, no projectId, no commercial-licence
   threshold — the exact blockers that conditioned or rejected the surveyed repos
   (Bitget tob-api-sdk-ts needs a key + HMAC; WalletConnect 2.22.0+ needs the Reown
   gateway + licence; Coinbase cbpay-js needs onboarding + keys).
3. **Readable at Bawa's scale.** The three files that matter are ~60 + ~70 + 343
   lines. The surveyed SDKs are tens of thousands of lines with bundle costs Bawa
   cannot afford (WalletConnect sign-client 455,831 B minified; OKX crypto-lib
   ~150–250 KB). BlueWallet's patterns are re-implementations in Bawa's own code —
   **zero new bundle cost**: Bawa already bundles jsQR (lazy-loaded) and already
   uses `getUserMedia`; no new dependency is needed for any pattern above.
4. **Same self-custody shape.** HD wallet, local keys, offline signing, no custodial
   backend — the opposite of the Privy/Coinbase models the survey rejected as
   redesigns, not integrations.


Next: Electrum.
## 2. Electrum — supporting reference (fee methodology only)

In this section you will learn Electrum, the supporting reference for fee methodology only.

- **Repo:** https://github.com/spesmilo/electrum — the Electrum Bitcoin wallet.
- **Tip read:** `5cda0bf3b3331ff7122d5fd01e394ece9422ada2` (2026-11-28), shallow clone
  (`--depth 1`, master) on 2026-11-29, 26 MB on disk.
- **Licence: MIT — verified first-hand from the clone's `LICENCE` file** ("The MIT
  License (MIT)", "Copyright (c) 2011-2024 The Electrum developers", "Copyright (c)
  2011-2024 Thomas Voegtlin").
- **What it adds:** the upstream fee methodology BlueWallet implements over the
  Electrum protocol — `electrum/fee_policy.py`: `FEE_ETA_TARGETS = [1008, 144, 25,
  10, 5, 2, 1]` confirmation targets, `FeeMethod` (static / dynamic / mempool),
  `FeePolicy` with a slider between them, `FEERATE_FALLBACK_STATIC_FEE = 150000`
  sat/kB when no dynamic estimate exists, and `FEE_RATIO_HIGH_WARNING = 0.05`
  (warn when the fee exceeds 5% of the amount). Python, so this is methodology
  reference only — no UI code is portable to Bawa's TypeScript app. It is the reason
  BlueWallet's 1 / 18 / 144-block targets are the right shape for a BTC tier set,
  and the source of the "warn on a fee that is large against the amount" behaviour
  Bawa does not have yet.


Next: what was checked and rejected.
## 3. Checked and rejected

In this section you will find what was checked and rejected — and why.

| Repo | Licence (first-hand) | Why rejected |
|---|---|---|
| **MetaMask extension** (`MetaMask/metamask-extension`) | **Proprietary — REJECTED for any copying.** GitHub API reports licence `NOASSERTION`; the `LICENSE` file in the clone (head read first-hand) is a ConsenSys proprietary licence: "Copyright ConsenSys Software Inc. 2022. All rights reserved." — non-commercial use only, no distribution, publication, copying, modification or derivative works except contributing to the repo. | It would otherwise be the EVM reference (EIP-1559 gas estimation, Send flow). Licence alone rejects it: no pattern may be copied verbatim, and no code may be taken. Study-only, and Bawa does not need it — viem's `estimateFeesPerGas` already is the EVM fee source. The clone at `/home/boxd/workspace/sendfix-research/metamask-extension/` was made for licence inspection only; it is quarantined — do not copy from it, do not add it as a dependency, delete or leave at the coordinator's discretion. (Note: one read-only `git rev-parse` was run against this clone after an execution-risk notice on its content; no further command will be run against it.) |
| **Rainbow** (`rainbow-me/rainbow`) | GPL-3.0 (GitHub API licence field) | Copyleft: any copied code would impose GPL-3.0 on Bawa. Patterns-only at most. Also a large React Native monorepo (293 MB repo size) — the same patterns exist in BlueWallet under MIT. |
| **Cake Wallet** (`cake-tech/cake_wallet`) | MIT (GitHub API licence field) | Dart / Flutter. A complete multi-coin wallet with send + fees + scan, but no code is portable to Bawa's TypeScript/React web app; methodology only, and BlueWallet already covers it in TypeScript. |
| **Taho** (`taho/extension`, formerly `tallycash/extension`) | Not established — both names return no repo via the GitHub API | Could not be located; not pursued. Even if found, the project is GPL-3.0, so it would land in the same rejected-for-copying bucket as Rainbow. |
| Surveyed orgs (Bitget, OKX, WalletConnect, Coinbase, Privy — 498 repos, 19 usable) | Per `~/workspace/wallet-repos/SURVEY.md` | Already surveyed; none contains a Send flow, fee-tier UI or camera-scan UI. Their usable items (token verification, signing reference, Shamir backup, onramp, WalletConnect) do not touch these three fix areas. Re-checked, not re-surveyed. |


Next: what was not done.
## 4. What was NOT done

In this section you will find what was not done.

- Nothing from any repo above was copied into Bawa, verbatim or otherwise, and no
  `package.json` was touched. The licence checks above exist precisely so that any
  future copy starts from a repo whose licence permits it (BlueWallet, Electrum — MIT).
- The skills library (4,079 `SKILL.md` files) was searched for wallet / send / gas /
  QR-scan skills: none exists — the matches are mail-sending automation
  (`sendbird`, `sendfox`, `sendlane`, `sendloop`, `sendspark`) and repo scanners, none
  of which is a wallet Send flow. No skill was used or installed.
- No Sol calls, no external-model calls: all cloning, reading and licence checks were
  done hands-on by this lane.


Next: for the fix lanes.
## 5. For the fix lanes (A–D)

In this section you will find what the fix lanes (A–D) should take from this research.

- **Scanner lane:** BlueWallet §1, camera-scan row — viewfinder/torch/zoom, the
  denied-permission screen with all four exits, the 100 ms scan interval (Bawa
  already matches it — keep it), manual-input path for tests.
- **Send-flow / gas lanes:** BlueWallet §1, fee-tier row + Electrum §2 — three live
  BTC rates (Bawa has one), distinct-tier bumping, honest static fallback, fee-vs-amount
  warning. EVM tiers stay on viem; no repo improves that source.
- **Broadcast / Receive / Wallet-switcher lanes:** neither recommended repo covers
  these (BlueWallet broadcasts over Electrum, which Bawa must not copy while mainnet
  broadcast stays disabled; it has no Receive QR-card templates and no multi-wallet
  switcher of Bawa's kind). Their docs record the current behaviour in
  `docs/SEND-FLOW.md` §§7–9 and DECISIONS.md §58. (Note 2026-11-29, bughunt fix-phase Lane D: the "while mainnet broadcast stays disabled" premise is now stale — the Send fix (DECISIONS.md §59–§60) added the EVM-only Send now path; the rejection of copying BlueWallet's Electrum broadcast still stands, since Bawa's approved mainnet path is EVM `sendRawTransaction`, not Electrum.)
