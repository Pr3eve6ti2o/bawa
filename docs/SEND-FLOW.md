# Send flow — reference (pre-fix state)

**State at:** `panel-rebuild/token-gaps` at `c631f65`, read first-hand from the code on
2026-11-29 (Lane E of the Send-flow fix programme, hands-on, 0 Sol calls).
**Purpose:** the OLD behaviour, at AI-usable depth, so the fix lanes' NEW behaviour can
be diffed against it. The lanes' fixes are recorded in `docs/DECISIONS.md` §59–§60 as
they land (see §11 below); nothing in §§1–10 describes a fix. File:line citations are at `c631f65`
unless noted. **Broadcast stays disabled on mainnet in the pre-fix state recorded here** (§8) — the fix programme (§11.4) later added the EVM-only Send now path (`sendRawTransaction` on tap, nothing auto-sent); nothing in §§1–10 enables it.

**Currency note (2026-12-02, fix-audit-2 Lane B):** line counts have moved since `c631f65` — `screens/send.tsx` is now 3,832 lines (doc: 2,850) and `wallet/qr-scanner.tsx` is now 440 lines (doc: 271), measured at main `a3a9a246` (2026-12-04, docs-refresh-2; was 3,722 / 364 at main `4f9b33d9`). Citations in §§1–10 stay pinned to `c631f65`; for the live flow see §11–§12. (Re-checked 2026-12-05, docs-refresh-3, main `1f8bcb64`: `screens/send.tsx` is now 3,931 lines (G-02 send-review simulation UI) and `wallet/qr-scanner.tsx` is still 440 lines.)

## Who this reference is for

This reference is for a reader who needs the send flow at AI-usable depth — the OLD behaviour, so the fix lanes' NEW behaviour can be diffed against it. After reading it you will be able to state each step of the stepped flow, where sends come from, how recipient and camera scan work, how fee estimation works per chain family, what preview/simulation/review show, how signing works per chain, why broadcast was disabled on mainnet, what the user sees end to end, and what the fix programme changed (§§11–12).

**State at:** `panel-rebuild/token-gaps` at `c631f65`, read first-hand from the code on 2026-11-29 (Lane E of the Send-flow fix programme, hands-on, 0 Sol calls). Sections 1–10 describe the pre-fix state only — nothing in them describes a fix. The lanes' fixes are recorded in `docs/DECISIONS.md` §59–§60 as they land (see §11 below). File:line citations are at `c631f65` unless noted. Broadcast stays disabled on mainnet in the pre-fix state recorded here (§8) — the fix programme (§11.4) later added the EVM-only Send now path (`sendRawTransaction` on tap, nothing auto-sent); nothing in §§1–10 enables it. Line counts have moved since `c631f65` (see the currency note above); citations stay pinned to `c631f65`. For the live flow see §11–§12.

**Scope.** The full send flow: the stepped flow, the vault-only sender, recipient and camera scan, fee estimation per chain family, preview/simulation/review, signing per chain, broadcast, the Receive/QR pointer, the end-to-end user view, the baseline observations, and the fix programme's changes.

## Terminology

- **Stepped flow:** the six steps in order — Chain, Token, Address & amount, Review, Sign, Result.
- **Pre-fix state:** the OLD behaviour at `c631f65` — §§1–10. The NEW behaviour is in §§11–12 only.
- **Sign offline:** the pre-fix review action — the transaction was signed, not sent.
- **Send now:** the fix-programme path — EVM-only broadcast via `sendRawTransaction` on tap, nothing auto-sent.
- **Fee tier:** the Slow / Medium / Fast selector (EVM only) that sets the fee estimate shown in the details step.


Next: the stepped flow.
## 1. The stepped flow

In this section you will learn the stepped flow: the six steps in order, what renders at each, and the entry points.

`apps/web/src/screens/send.tsx` (2,850 lines). Steps, in order:

| # | Label | Step state | What renders |
|---|---|---|---|
| 1 | Chain | `chain` | Chain picker + a "Scan a QR code" tile (`send.tsx:2091-2123`). Dashboard Scan tile deep-links here (`/send?scan=1`, `send.tsx:327-330`). |
| 2 | Token | `token` | Token picker for the chosen chain (native first, then tokens). |
| 3 | Address & amount | `details` | Recipient (with Scan / Paste in one row, P2-A M7, `send.tsx:2390-2408`) + amount + fee-tier selector (EVM only) + fee estimate. |
| 4 | Review | `review` | `screens/send-review.tsx` — network, sending account (From row), recipient, amount, network fee + total, fee breakdown in a `<details>`, clear-signing section for ERC-20 sends. Only action (then): "Sign offline". No broadcast button (then). |
| 5 | Sign | `signing` (transient) | Offline signing per §7, behind a signing-intent check (`send.tsx:1060-1120`, `send-approval.ts`). |
| 6 | Result | `result` | The signed payload (hex / JSON / base64 / BOC per chain) + the broadcast-disabled reason. The transaction was signed, **not sent** (pre-fix state). |

Entry points: `/send` (chain step), `/send?scan=1` (chain step, scanner open),
asset-detail Send / Receive / Swap deep links (prefill chain + token), and the
dashboard Scan tile. A scanned payment prefill can land directly on `details`
(§3). Back navigation: details → token → chain; review → details.


Next: where sends come from.
## 2. Where sends come from — the vault only, no switcher on Send

In this section you will learn where sends come from: the vault only, with no switcher on Send.

- The sender is always the vault wallet's first address for the chain:
  `const from = (vaultAddresses[chain] ?? [])[0] ?? ''` (`send.tsx:361`). There is
  **no wallet switcher on the Send screen**. The wallet switchers live elsewhere —
  the dashboard hero switcher (All wallets / vault / one watched address,
  `screens/dashboard.tsx:490-491,938-939`, Phantom's account-switcher pattern) and
  the Activity switcher (`screens/transaction-history.tsx:438-441`).
- A watch-only address is never a send source: "A watched address is never a send
  source — the Send screen never offers one" (guide §9); a chain with no vault
  address cannot start a send (`send.tsx:696-718` — the picker refuses it, and a
  scanned QR for such a chain shows a note on the screen instead of silently staying
  put, §3).
- Vault accounts (multiple accounts under one phrase) are selected where the vault
  is managed, not on Send: `send.tsx` reads `vaultAccount` / `selectVaultAccount`
  from `useWallet()` for prefill routing (`send.tsx:211,823`), but the From address
  is still the selected account's first address for the chain.


Next: recipient and camera scan.
## 3. Recipient + camera scan

In this section you will learn recipient entry and camera scan — how a scanned address is handled and how the scanner works.

### Scan handling — `handleScan` (`send.tsx:1003-1065`)

1. **Payment URI first:** BIP-21, EIP-681, Solana Pay or TON payment URIs are parsed
   by `parsePaymentUri(value, allTokens)` and prefill the whole payment — chain,
   recipient, amount, token contract. A Bawa web link (`http…`, `parseBawaSendLink`)
   prefills the same way. If the QR's chain has no wallet here, a note names the
   chain ("This QR is for …, which has no wallet here yet.") instead of silently
   staying put.
2. **Bare address:** set as recipient, validated by `validateRecipient`
   (`wallet/send.ts:214`) — ENS names resolve to their address (P2-A M1) — then the
   flow advances to the `details` step. The advance is required because the
   recipient/amount inputs only render there; a bare-address scan from the chain
   step used to close the scanner with nothing visibly changed (fixed 2026-11-24,
   `docs/SCAN-QR-FIX.md`).
3. **Invalid recipient:** the validation reason is shown as the recipient error; the
   flow still advances to `details` so the error is visible.
4. **Burn addresses are refused:** `validateRecipient` refuses the zero / dead
   address (EVM), the TRON zero address, the TON zero address (any spelling) and
   the Solana incinerator (`isZeroOrBurnAddress`, `wallet/address-detection.ts`) —
   Wallet Core would validate them as well-formed, so the refusal lives here,
   before Review, and the details step warns about it while typing. A first-time
   recipient (not in the address book or history) is warned about on the details
   step and again on Review; a recipient equal to the selected token's own contract
   is warned about the same way. Lookalike (address-poisoning) detection is
   Kenning-based (`wallet/lookalike.ts`, §75) and gates Review until acknowledged.
   (External-audit W-12, 2026-11-30.)

### Scanner — `wallet/qr-scanner.tsx` (271 lines)

- **Decoder:** jsQR, lazy-loaded on first decode (`loadJsQR`, cached promise — Lane C
  bundle gate: 130 KB not at boot). The camera loop and the image upload share
  `decodeQrImageData(data, width, height)`; `decodeQrImageFile(file)` handles
  PNG/JPEG via `createImageBitmap` with an `<img>` + object-URL fallback.
- **Camera loop:** `getUserMedia({ video: { facingMode: 'environment' } })`, rear
  camera first; on `OverconstrainedError` / `NotFoundError` it retries **once** with
  `{ video: true }` (any camera). A permission denial is **not** retried. Frames are
  decoded at ~10 fps (`now - lastRun < 100` gate on `requestAnimationFrame`).
  `scannedRef` fires `onScan` exactly once; unmount stops all tracks.
- **Failure messages (never a silent wait):** `NotAllowedError` → "Camera access was
  denied. Allow the camera, or upload a QR image instead."; `NotFoundError` → "No
  camera was found on this device. Upload a QR image instead."; anything else → the
  generic denial/unavailable wording. A `play()` rejection surfaces as "The camera
  preview could not start. Upload a QR image instead." No camera in the browser →
  "Camera is not available in this browser. Upload a QR image instead." The panel
  stays open with the note + the **Upload a QR image** fallback (desktops without a
  camera can still scan from a file).
- **Preview:** 16:9 cropped video (`aspect-video … object-cover`) — unconstrained it
  ran to ~500 px tall on a phone and pushed the status line and buttons below the
  fold (Redesign Lane 3). **No viewfinder overlay, no torch control, no zoom** —
  see §10.
- **Wiring:** scanner buttons on the chain step (`send.tsx:2690-2718`) and the
  details step (`send.tsx:3016-3029`), both rendering the same `<QrScanner>`
  component. Contract follows BlueWallet's `ScanQRCode`: a decoded value + a cancel
  action (see `docs/SENDFIX-REPO-RESEARCH.md` §1).


Next: fee estimation.
## 4. Fee estimation — gas-price source and per-chain behaviour

In this section you will learn fee estimation: the gas-price source and the per-chain behaviour for EVM, Bitcoin family, TRON, Solana, TON and token sends.

No environment variables in the fee path. Every figure below is read live from the
chain's own public endpoint at preview time; a figure that cannot be read is an
error (or, for TON, an honest unknown) — never an invented number.

### EVM chains — the gas-price source

`apps/web/src/wallet/adapters/evm.ts`, `estimateFee` (`:734-758`) and
`estimateFeeTiers` (`:764-800`).

- **Transport:** `runOnHealthyClient` (`evm.ts:500-530`) tries each configured RPC
  client in order; per client it first calls `getChainId()` and refuses the client
  on a chain-id mismatch (`Network identity mismatch: expected chain …`), then runs
  the operation. The first success wins and its source is reported. No retries
  inside the adapter beyond the client list.
- **Flat fee (native transfer):** viem `client.getGasPrice()` — the chain's own RPC
  `eth_gasPrice` — × **21,000** gas. Note: "Native-transfer estimate at current gas
  price, 21000 gas; not a final fee". Unit `wei`.
- **Fee tiers (EIP-1559):** viem `client.estimateFeesPerGas()` — `eth_feeHistory` +
  priority-fee estimation on the same healthy client — returning `maxFeePerGas` and
  `maxPriorityFeePerGas`. A chain without EIP-1559 fees throws there, so the adapter
  falls back to `getGasPrice()` as the max fee with priority fee `'0'`. Both reads
  failing means tiers are unavailable, never guessed. The adapter exposes this as
  `estimateFeeTiers` (`adapters/types.ts:219`); only the EVM adapter implements it.
- **Tier derivation** — `wallet/fee-tiers.ts:91-119` (`deriveFeeTiers`, pure BigInt):

  | Tier | Max fee | Priority fee | Estimate |
  |---|---|---|---|
  | Slow | maxFee × 1 | priority ÷ 10 | ~5 min |
  | Standard | maxFee × 1.5 (`×3 ÷ 2`) | priority ÷ 5 | ~30 sec |
  | Fast | maxFee × 2 | priority ÷ 2 | ~15 sec |

  Tier fee = tier max fee × gas limit (21,000 native, **100,000 ERC-20**,
  `ERC20_GAS_LIMIT`, `send.ts:2137`). Time estimates are pattern estimates, not
  measured. A legacy chain's priority fee of `0` omits the priority row downstream
  rather than showing a fake 0. `formatGwei` (`fee-tiers.ts:121-133`) formats wei as
  Gwei, half-up, trailing zeros trimmed; priority fees need 9 decimals to survive.
- **When tiers load** (`send.tsx:1595-1640`): on the `details` step, for EVM chains
  only. A non-EVM chain clears them. The last fetched tiers are **kept** when the
  flow moves to review (the review fee was quoted from that tier, so the breakdown
  must read the same tier). Picking a chain or returning to details re-fetches.
  A failed read leaves the selector off and the flat fee stands.
- **Preview wiring** (`send.ts:545-653`, `previewSendAmount`): the flat adapter quote
  is still read as the liveness check and the fallback when no tier is picked. With
  a tier picked, the preview fee is the tier's max fee × 21,000 and the note names
  the tier ("… tier at … Gwei max fee, 21000 gas; not a final fee"). The signer
  recovers the gas price by the same exact division, so the reviewed fee is the fee
  that signs. `send-review.tsx` shows the breakdown via `buildFeeBreakdown`
  (`wallet/fee-display.ts:40-171`): gas limit, Max fee (Gwei), Priority fee (Gwei,
  9 decimals, only when > 0); without a tier the max fee is recovered from the
  preview fee by exact division, and a fee that does not divide exactly omits the
  row rather than showing a rounded gas price as fact.

### Bitcoin family (BTC, LTC, DOGE) — sat/vB

- `adapters/btc.ts:192-229` (`readFeeFor` + `estimateFee`): mempool.space
  `/v1/fees/recommended`, taking `fastestFee` (truncated to an integer); on HTTP 404
  it falls back to `/fee-estimates` target `1`, floored at 1 sat/vB. Endpoints are
  tried in order with retry (`withRetry`, operation `btc.estimateFee`); the base is
  `https://mempool.space/api` with a fallback URL (`btc.ts:34,105-106`). Unit
  `sat/vB`; note: "Rate per virtual byte; multiply by tx vsize in Phase 4".
- **Only the fastest rate is read — there is no Slow / Medium choice on BTC** (§10).
- **Planning:** `planBtcFee` (`send.ts:420-485`) plans the fee from the live UTXO set
  (`adapter.getTxInputs`) at that rate via Trust Wallet Core (`Bitcoin.Proto.SigningInput`,
  `byteFee`, change back to the sender; dust threshold 546 sats, `BTC_DUST_SATS` —
  change at or below dust folds into the fee). Devnet re-encodes `tb1q` addresses
  to the `bc` HRP before planning (Wallet Core must never see a testnet address).
  The preview note reads "Planned fee at … sat/vB from the live UTXO set."

### TRON — energy, not a flat fee

- `adapters/trx.ts:590-625`: TronGrid `wallet/getchainparameters`, taking the
  `getEnergyFee` chain parameter (SUN per unit of energy). Missing parameter → error
  "getEnergyFee not found in chain parameters". Note: "TRON fees are energy/bandwidth,
  not a flat tx fee". Token sends price the energy live per transfer via a read-only
  TronGrid `triggerconstantcontract` simulation (`send.ts: estimateTrc20TransferEnergy`,
  audit W-10, 2026-11-30: existing holder 64,285 energy, first-time recipient 130,285 —
  the old 65,000 "upper bound" understated the latter by ~2×); when the simulation is
  unavailable the preview falls back to the verified 150,000-energy upper bound
  (`TRC20_ENERGY_UPPER_BOUND`). The network charges only the energy actually used
  (the review screen shows the priced figure in `fee-display.ts`).

### Solana — protocol constant

- `adapters/sol.ts:438-470`: the fee is the protocol constant, not an RPC quote —
  **5,000 lamports per signature** (`SOL_LAMPORTS_PER_SIGNATURE`), one signature per
  send, no priority fee added. Source reported as `solana-protocol`. An SPL send that
  creates the recipient's token account adds the account rent, shown as its own
  breakdown row (`fee-display.ts:121-143`); rent `0` when the account exists.

### TON — unknown at preview, by design

- `adapters/ton.ts:557-564`: `estimateFee` returns `status: 'unavailable'` —
  "TON fees depend on the unsigned message; estimated in the Phase 4 send flow".
  `previewSendAmount` (`send.ts:580-597`) proceeds with the fee marked unknown
  (`feeBaseUnits '0'` as a placeholder that is never displayed); the review screen
  shows unknown-fee copy and no breakdown at all (`fee-display.ts:54,77`). The note
  tells the user the network charges the fee on top of the amount at broadcast.

### Token sends

- `estimateTokenSendFee` (`send.ts:3415-3575`) / `previewTokenSendAmount`
  (`:3603-3716`): the fee is always in the native token (gas / energy / SOL
  signatures / unknown for TON) — never taken out of the sent tokens. EVM token fee
  = tier max fee × 100,000, or gas price × 100,000 without a tier (`send.ts:3550-3582`).
  SOL token sends pass the recipient so the rent is exact (the recipient token
  account is checked live, `send.tsx:1660-1666`).


Next: preview, simulation and review.
## 5. Preview, simulation, review

In this section you will learn preview, simulation and review — what the user sees before signing.

- `previewSendAmount` (`send.ts:545-653`): validates the amount (> 0, in base units),
  checks the balance via the adapter, then the fee path per §4 (TON special-cased,
  BTC planned from UTXOs, EVM tier-or-flat). A balance shortfall (amount + fee >
  balance) returns the shortfall instead of a preview — the review step is never
  reached without funds for amount + fee.
- `simulateSend` / `simulateTokenSend` (`send.ts:751-978`, `:3716-3831`):
  the review step simulates the send before signing (nonce freshness is checked for
  EVM incl. BSC; the simulation result feeds the review screen). Simulation failure
  is a review-step error, not a silent proceed.
- The review screen (`send-review.tsx`) states the network and the sending account
  explicitly before the recipient (Rabby-style risk rows, Phase 2 Lane D), then
  recipient, amount, fee (+ breakdown `<details>`), total, fiat equivalent when the
  price feed has one (omitted in devnet and without a fresh quote — coin amounts are
  the source of truth), token contract / mint when it is a token send, and the
  copycat warning when an unverified token shares a name/symbol with a verified one.
  ERC-20 sends show the human-readable clear-signing section (ERC-7730). Recipient
  warnings from the details step are repeated on Review: the lookalike warning
  (Kenning, §75), the first-time-recipient warning, and the token-contract warning
  (external-audit W-12, 2026-11-30). A burn address never reaches Review:
  `validateRecipient` refuses it (see §3).


Next: signing.
## 6. Signing — offline, intent-bound, per chain

In this section you will learn signing: offline, intent-bound, per chain.

- `SIGNING_CHAINS` (`send.tsx:152-158`): all `EVM_TX_CHAINS` (16 EVM chains incl.
  ETH and BSC) + `btc`, `trx`, `ton`, `sol`. Any other chain shows the honest
  unavailable state (`send.tsx:1177`).
- Signing is **offline** and bound to a signing intent built from the reviewed
  details — chain, recipient, amount in base units from the preview (the amount the
  review screen shows), token when present (`send.tsx:1060-1120`, `signing-intent.ts`).
  The vault key never leaves the browser; signing runs inside `withMnemonicAsync`.
- Per-chain signers (`wallet/send.ts`): EVM native `signEvmOffline` (`:1170-1333`,
  legacy EIP-155, chainId from the registry — 56 for BSC, 1 for ETH; `signEthOffline`
  is a thin ETH wrapper); ERC-20 `signEvmTokenOffline` (`:2310-2489`); BTC
  `signBtcOffline` (`:1493-1717`, Wallet Core, verified outputs incl. the dust rule);
  TRX `signTrxOffline` (`:1717-1881`); TRC-20 `signTrc20Offline` (`:2489-2631`);
  TON `signTonOffline` (`:1936-2137`, signed BOC + message hash); SOL
  `signSolOffline` (`:2975-3142`, `@solana/web3.js`); SPL `signSplOffline`
  (`:3197-3415`, creates the recipient token account when missing). Nonce for EVM
  is read `pending` (a second send while the first is pending reuses the nonce and
  replaces it — `evm.ts:806-813`, A-4).


Next: broadcast.
## 7. Broadcast — disabled on mainnet, devnet-only path

In this section you will learn broadcast: disabled on mainnet in the pre-fix state, with a devnet-only path.

**Note (2026-12-01, Phase 11 Lane B, hands-on, 0 Sol calls).** This section records
the pre-fix state at `c631f65`, when mainnet broadcast was disabled — its prose
("always returns `{status:'disabled'}`", "No mainnet send has ever run") describes
that state, superseded by §11.4 and §12: broadcast is live, and the first mainnet
send succeeded 2026-11-29 (DECISIONS.md §73). The citations below were re-traced
to the current tree so the functions can still be found: `broadcastSigned` is now
`send.ts:2099-2144` (it submits through the chain's adapter; only non-EVM adapters
still throw `BROADCAST_DISABLED_MESSAGE`, reported as `unsupported` at
`send.ts:2004-2008`); `isBroadcastAllowedFor` no longer exists. The pre-§73
numbers this section cited (`send.ts:1363-1462`, shifted to `:1376-1475` by
Phase 6) are recorded in the guide §29.

- **Mainnet (pre-fix state): `broadcastSigned` (`send.ts:2099-2144`) always returned
  `{ status: 'disabled', reason: BROADCAST_DISABLED_MESSAGE }` and never touched the
  network.** `BROADCAST_DISABLED_MESSAGE` (`adapters/types.ts:205-206`): "Sending
  funds is switched off until it is separately approved." The EVM adapter's
  `broadcast` was `createDisabledBroadcast()` (threw the same message); the same
  single definition replaced seven per-adapter copies. The review screen had no
  broadcast button; the result step showed the signed payload and the disabled reason.
  No mainnet send had ever run at that point — superseded by §11.4/§12: broadcast
  is live for EVM, first mainnet send 2026-11-29 (OP Mainnet, tx `0x51fb1b…a682a05`).
- **Test accounts are barred separately:** `assertNotTestAccount` (`send.ts:1936-1949`)
  throws "Broadcast blocked: account has test provenance." when the vault is
  test-marked. (`isBroadcastAllowedFor` no longer exists — the test-provenance guard
  is the `assertNotTestAccount()` call at the top of `broadcastSigned`,
  `send.ts:1984`.)
- **Devnet only:** `broadcastSignedDevnet` (`send.ts:2026-2060`, owner order
  2026-11-22, temporary exception E1, **expires 2027-02-20**). Three gates in order:
  devnet mode on, vault not test-provenance, adapter network id a devnet id — then
  the signed transaction is submitted through the devnet adapter only. It never
  touches a mainnet adapter or id, and the broadcast itself is never retried here.
  Returns `{ status: 'submitted', txHash, explorerUrl }` (devnet explorer fallback
  when the adapter returns no URL). Devnet test sends have run (TON testnet, app
  sends 1–3; the hashes are recorded in `DEVNET-ISSUES.md:50-66` at the repo root (correction 2026-12-01, Phase 6 Lane 6C — the Phase 4 note saying the file did not exist was wrong: the file exists at the root, only the `docs/` path was dead)); that is the only send
  history.
- **Ambiguous outcome:** `markBroadcastUnknown` (`send.ts:2181-2192`, OneKey
  ServiceSend pattern) — an unknown outcome stays unresolved: never resend, never
  blindly compose a replacement; only independent reconciliation may resolve it.


Next: the Receive / QR card pointer.
## 8. Receive / QR card (pointer — owned by its own lane)

In this section you will find the Receive / QR card pointer — owned by its own lane.

- The Receive screen and the seven share templates A–G are specified in guide §8
  (`docs/CREATE-THIS-SPEC.md` §8) and implemented in `screens/receive.tsx` /
  `screens/qr-card.tsx` (PNG export draws the full card). The Send flow touches them
  only as the scan source: a Receive QR is what the §3 scanner reads. Nothing about
  the Receive card changed in this reference; its lane records its own old/new.


Next: what the user sees end to end.
## 9. What the user sees, end to end (mainnet)

In this section you will learn what the user sees, end to end, on mainnet.

Chain → token → address + amount (fee line shows the picked tier or the flat
estimate; the breakdown opens on expand) → review (network, From, recipient,
amount, fee, total; "Sign offline") → signing → result (signed payload +
"Sending funds is switched off until it is separately approved."). A wallet with
no funds for amount + fee never reaches review. A chain that cannot sign shows the
unavailable state instead of a sign button. A scanned QR that names a chain with no
wallet here says so on the screen.


Next: the baseline observations.
## 10. Baseline observations at `c631f65` (not the fix list)

In this section you will find the baseline observations at `c631f65` — observations, not the fix list.

Observed first-hand from the code above. These are the baseline the fix lanes work
from — **not** the programme's fix list and **not** claims about what Lanes A–D
changed. The lanes' reports are the authority for the new behaviour.

1. **No wallet switcher on Send** (§2): the sender is always the vault's first
   address for the chain. A user with several vault accounts cannot pick the sending
   account from the Send screen.
2. **Scanner has no viewfinder, torch or zoom** (§3): the preview is a bare cropped
   video. BlueWallet's `CameraScreen` (see `docs/SENDFIX-REPO-RESEARCH.md` §1) is
   the reference for what to add.
3. **The tier fee shown is the maximum, not the expected fee** (§4): the preview,
   review and breakdown all quote max fee × gas limit. The user sees the ceiling;
   the actual charged fee is lower when the network settles below the max.
4. **Tiers are fetched once per details-step entry** (§4): sitting on the details
   step while the market moves does not refresh them until the step is re-entered.
5. **BTC has one rate, not three** (§4): only `fastestFee` is read, so there is no
   Slow / Medium choice and no fallback rate if the fastest quote fails — unlike
   BlueWallet's three-tier BTC model.
6. **TON fee is unknown until broadcast** (§4): honest, but the user reviews and
   signs without knowing the fee.


Next: what changed in the fix programme.
## 11. What changed in the fix programme (2026-11-29, dated addition)

In this section you will learn what changed in the fix programme (2026-11-29, dated addition).

The pre-fix state above (§1–§10) is the record at `c631f65`. The fix programme (owner order 2026-11-29 ~01:54 IST, 5 lanes, hands-on, 0 Sol; DECISIONS.md §59) changed the Send flow as follows. Base `c631f65`, merge tip `9d0344b` + merge-time fixes.

### 11.1 Camera scan (§3)

- **Before:** bare 16:9 preview (358x201 at 390px, 640x360 at 1280px), no overlay, no torch, no zoom; camera-unavailable showed a black video box with the failure note below it.
- **After:** capped square scan window (max-w 280px, aspect-square, centred, `object-cover`); real scan frame — dimmed surround + 4 white L-bracket corners + "Point the camera at a QR code…" below the frame; camera-unavailable shows NO video element — a paper "Camera unavailable" panel with Upload a QR image as the primary (coral) action. Decoding still reads the full camera frame, so display size costs nothing. Pattern from BlueWallet `ScanQRCode.tsx` + `CameraScreen.tsx` (MIT) and our own Android `QrCodeScanner.kt`.

### 11.2 Amount + fee display (§5, §9)

- **Before:** the Review hero (36px) clipped a 17-digit amount at the right edge at phone width (378px in a 332px box at 412px); the fee `<dd>` used `break-words` and split the fee mid-number on wrap, so "0.000000021572712 ETH" read as "0.0000000215727 12 ETH".
- **After:** `reviewHeroSizeClass(amount)` sizes the hero by number length (owner's 17-char amount → `text-2xl`), with break-words as a backstop so it wraps, never clips. The fee/amount/total `<dd>`s wrap only at spaces, so a number can never split mid-number. The fee string itself was always correct (exactly one number + one unit) — the garble was presentational only.
- **Merge fix:** `formatFeePreview` (`wallet/money.ts`) is now adaptive — a non-zero fee never displays as "0" (OP fees ~2.5e10 wei = 0.0000000255 ETH rounded to "0" at 6 dp; precision now widens to 12 dp until the first significant digit shows). This closes the amount screen's "Estimated fee: 0 ETH (≈ $0.00)" false zero.

### 11.3 Fee estimation — gas price (§4)

- **Before:** all tiers read "0 Gwei" on OP Mainnet and the fee read "0 ETH", for three separate reasons. (1) Display precision: the RPCs returned REAL non-zero values (OP `eth_gasPrice` 1,023,732 wei = 0.001023 Gwei) but `formatGwei(…, 2)` rounded every tier to "0". (2) Missing L1 data fee: OP is an OP-stack L2 and the L2 execution fee is only part of the cost. (3) Tiers never appeared at all on a fresh boot: the Send fee effects read the lazily-registered adapter registry synchronously without `ensureAdapters()`, so "Fee estimate unavailable" persisted while balances loaded fine.
- **After:** adaptive `formatGwei` (≥4 decimals below 0.01 Gwei; a non-zero value never rounds to "0"); `deriveFeeTiers` throws on zero max fee. L1 fee via viem's `estimateL1Fee` on the GasPriceOracle predeploy (`0x4200…000F`) for 11 live-probed OP-stack chain IDs, added to `feeBaseUnits`; oracle-down degrades to L2-only with `l1FeeUnavailable: true`, and the fee breakdown now says "L1 data fee: Not included — could not be estimated" in that case. Both fee effects (+ token branch) await `ensureAdapters()` first. Gas source: the chain's own RPC via viem `estimateFeesPerGas` (EIP-1559 `eth_feeHistory` + priority fee) with adapter RPC failover; fallback is the viem gas-price fallback, then zero is REJECTED (tiers unavailable) — never a fake 0. Live after: OP Slow 0.001 / Standard 0.0015 / Fast 0.0021 Gwei; ETH Slow 0.05 / Standard 0.08 / Fast 0.1 Gwei. OP native-transfer L1 fee ≈ 5.6e8 wei; total Slow fee ≈ 2.22e10 wei. No env vars in the fee path.

### 11.4 Broadcast — the post-sign dead end is gone (§7)

- **Before:** `broadcastSigned` always returned `{status:'disabled'}` on mainnet; the Result screen stranded the user with a hex and nowhere to put it ("Send signed, not sent … Sending funds is switched off until it is separately approved.").
- **After:** the Result screen reads "Signed — ready to send", restates To / Amount / Network fee, explains the hex, and offers a real "Send now" button — a distinct confirmation step after signing; nothing auto-sent; signing stays offline. On tap, `broadcastSigned` sends via the EVM adapter (viem `sendRawTransaction`, per-endpoint chain-identity check + RPC failover) and reports the tx hash + explorer link. Failure: "Send failed — not sent" (hex kept, "Try sending again", cannot double-send); unknown: "Send unclear — check the network" (NO retry, recorded as pending); unsupported chains get the guided hex path. EVM only; BTC/TRX/SOL/TON unsupported. Live verification: a transport probe (fresh disposable account, offline-signed 0.00005 ETH) reached the live OP node, which received it and rejected it as "insufficient funds for gas * price + value" — proving the `eth_sendRawTransaction` path with nothing sent. A live successful mainnet submission was NOT verified (needs a funded account — only the owner's; the first live success awaits the owner's explicit tap with the tiny test amount). Live devnet broadcast NOT verified (no funded devnet wallet). `security-settings.tsx` copy updated: "Sending is on: transactions are signed offline and sent only when you tap Send now."

### 11.5 §10 baseline observations — status after the fix

- §10 item 4 (tiers fetched once per details-step entry) — unchanged.
- §10 item 2 (scanner: bare 16:9 preview, no overlay/torch/zoom) — FIXED by §11.1 (overlay + frame; torch/zoom still absent).
- §10 item 3 (tier fee shown is the maximum, not the expected fee) — UPDATED by §11.3 (OP L1 fee, adaptive precision, zero rejected, ensure-adapters fix).
- §10 item 5 (BTC one rate, not three) — unchanged.
- §10 item 6 (TON fee unknown until broadcast) — unchanged.
(Correction 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F43: this list was renumbered to §10's list — "tiers fetched once" is §10 item 4, not item 1; "fee source per chain" does not describe §10 item 3, which is "tier fee shown is the maximum"; the former "item 4 (preview/simulation gating)" had no §10 counterpart and was removed.)

### 11.6 Merge-time fix: the L1 fee broke signing on OP-stack chains (§59 follow-up, 2026-11-29)

- **Before:** after the 5 lanes merged, Review showed real Gwei and a clean fee, but tapping "Sign offline" on OP Mainnet threw "Fee quote does not match a 21000-gas transfer" and the flow never reached the Result screen — the user could review but never sign. The sign paths recovered the gas price by dividing the preview fee by the gas limit, and Lane C's L1 fee (added to the tier total) made the total not an exact multiple. The same applied to token sends (100000-gas). When the L1 fee happened to be a multiple of the gas limit, the division "succeeded" but recovered an inflated gas price.
- **After:** when a fee tier is picked, the gas price to sign with is the tier's `maxFeePerGasWei` directly (the gas price the fee was computed from; the L1 fee is not part of the signed transaction's `gasPrice`). Without a tier (flat adapter quote, L2-only) the division stays as the liveness guard. Native + token paths in `screens/send.tsx` only; no change to the fee, preview, or broadcast paths. Regression test in `src/wallet/fee-tiers.test.ts` pins the invariant (`feeBaseUnits - l1FeeWei == maxFeePerGasWei * gasLimit`; the native total does not divide by 21000; the token division recovers an inflated price).
- **Verified:** fresh disposable wallet, OP Mainnet, the owner's exact amount, at 390/412/1280px — Review fits at all three widths, fee reads clean, and the Result screen now shows "Signed — ready to send" with a real "Send now" button. Send now was NOT tapped in verification; the first live mainnet submission still awaits the owner's explicit tap.

### 11.7 Live-send attempts on OP Mainnet (2026-11-29, bughunt fix-phase Lane D (docs))

- **First attempt (owner order 2026-11-29 ~13:46 IST).** The owner ordered the first live mainnet send: the full 0.00005 ETH balance on OP Mainnet to `0x4e2CA414541B24df8761959A5Cd02c27B71bb092` (the wallet's Max minus the estimated fee). It ran in the live preview, signed offline, and tapped Send now; the OP node refused the broadcast: "insufficient funds for gas * price + value: have 50000000000000 want 50000019747279" (shortfall 19,747,279 wei — the OP L1 data fee moved ~1.7% between estimation and execution, and Max is balance minus estimated fee with zero headroom). Result screen: "Send failed — not sent." No funds moved (From balance still exactly 0.00005 ETH, nonce 0), no transaction hash exists (the UI shows the hash of the rejected signed transaction; `eth_getTransactionByHash` returns null). A retry needs a new signing with a reduced amount — the refused signed transaction cannot be re-broadcast. This is the same attempt §11.4 records as the transport probe; the "first live success awaits the owner's explicit tap" lines in §11.4 and §11.6 are superseded by this attempt — the tap happened, and the node refused. (Fixed 2026-11-30, external-audit W-05: the result screen no longer shows the signed hash for a clearly refused broadcast — it reads "Not sent — no transaction exists on the network." instead. A hash is shown only once the network has accepted the broadcast, when the outcome is unknown, or for a manual-broadcast (unsupported) chain, labelled as signed-not-broadcast.)
- **Second refusal (owner-pasted error, ~14:07 IST).** A second node refusal was observed (value 49,977,563,665,555 wei, shortfall 67,059,310 wei — larger than the first, because the gas price had dropped and the recomputed Max had risen). Its origin is not established as an agent attempt: the retry agent's runs both stopped at pre-broadcast gates and broadcast nothing. It is consistent with the owner tapping on their own device.
- **Third attempt — SUCCEEDED (owner order 2026-11-29 ~21:44 IST, option (a): Max minus the 0.000001 ETH buffer).** The republish was live (§73 on the site, build `index-C3lOhZM3.js`), so the attempt ran against the fixed build. Amount sent **48,964,274,351,392 wei = 0.000048964274351392 ETH** (live Max 0.000049964274351392 ETH, which now includes the §73 L1-fee reserve, minus the additional 1,000,000,000,000 wei buffer, exact BigInt). Transaction hash `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block **160,185,250**, receipt status **1 (success)**, gas used **21,000**, from `0xF99847a1E05913Ca2De44530A48b5681cC689F88` to `0x4e2CA414541B24df8761959A5Cd02c27B71bb092` (OP Mainnet, chainId 10). The node accepted it on the first try — no refusal, no retry. Exactly one Send button; result "Step 6 of 6: Result | Sent". Verified on-chain twice (agent curl + parent OP RPC first-hand): sender balance now 1,001,581,644,055 wei, nonce 1; recipient balance increased by the sent amount. This is the first live mainnet send. Full record: `docs/DECISIONS.md` §73 "Live validation".
- **Standing consequence.** The wallet's Max calculation should leave a buffer for OP L1 fee volatility — that is a code fix, not part of the send, and it is now done (§12.2 — Max = balance − fee − 1× L1 fee) and proven live by the third attempt above. `broadcastSigned` itself is verified working to the node: the refusals prove the `eth_sendRawTransaction` path reaches the OP node and the node answers, and the third attempt proves a send completes.
- **Update (2026-11-29, §12).** The Max buffer this section calls for is now done (§12.2 — Max = balance − fee − 1× L1 fee). `broadcastSigned` (the submission primitive, `send.ts:2099`) is still called by the merged `handleSend` immediately after signing; only the separate 'Send now' step is gone (§12.3). The single Send tap submits via the same EVM `sendRawTransaction` path the refusals proved.


Next: the send-flow fix.
## 12. The send-flow fix (2026-11-29, owner order ~14:14 IST, DECISIONS.md §73)

In this section you will learn the send-flow fix of 2026-11-29 — why, the safety reserve, one-tap send, and the status after the fix.

The two-step flow §11 describes ("Sign offline" → "Signed — ready to send" → "Send now") is gone, and Max now leaves a safety reserve. This section records the new behaviour; §11 stands as the history of the flow that shipped and was live at `index-Ba_-F3Kb.js`. Base token-gaps `75429bb9`, merge tip `947bd1db` (branch `send-flow-fix`, no push). Hands-on, 0 Sol calls. No crypto moved, no live send made.

### 12.1 Why — the live send was refused twice

The owner ordered a live send of the OP ETH wallet's full 0.00005 ETH. The OP node refused it twice: `insufficient funds for gas * price + value` — shortfalls of 19,747,279 wei and 67,059,310 wei. The cause, verified in code: Max was `balance − estimated fee` with **zero headroom**, and the OP L1 data fee is volatile — the actual fee came in above the estimate. A falling gas price also raises the recomputed Max, making the shortfall worse.

### 12.2 Max leaves a safety reserve (Lane A, `send-flow-max` `95c9cb63`)

- **Rule:** Max = balance − (tier fee) − reserve, where **reserve = 1× the tier's L1 fee** (`maxSendReserveWei(tier)` in `wallet/fee-tiers.ts`). The L2 part is bounded by `maxFeePerGas × gasLimit`, so only the L1 fee is unbounded; the reserve is sized off the L1 fee, not the gas price, so a falling gas price cannot shrink it. Token-Max and non-L1 chains are unchanged (reserve 0).
- **Evidence (live OP Mainnet probe, 4 samples over ~60s):** maxFeePerGas 1,019,844 wei; L1 fee 686,387,396 / 626,523,294 / 628,263,209 / 599,840,970 wei — spread 86,546,426 wei = 14.42% of min. A 1× L1-fee reserve (~6e8 wei) covers the L1 fee doubling: ~7× the 60s spread, ~3.6× the worst observed overshoot (167,059,310 wei).
- **Guardrails:** Max is **disabled** when the L1 fee is unavailable, and on the flat-quote path when the chain is OP-stack (flat fee is L2-only, L1 unknown). The Max button title says "…and a safety reserve for the L1 data fee" when a reserve applies.
- **Tests:** 7 new — `fee-tiers.test.ts` (+3) pins Max = balance − fee − L1 fee (49,966,675,232,060 wei from 0.00005 ETH) and that the total stays ≤ balance for overshoots +19,747,279 / +67,059,310 / +167,059,310, the probe min→max move, and a full L1 doubling; `screens/send-max.test.tsx` (4) renders the real screen.
- **Browser proof (merged tip, 412px, mocked RPC):** Max filled `0.09999996631210612` ETH against a 0.1 ETH stubbed balance; the fee read `0.00000003306881994` ETH; the gap below the balance is **619,073,948 wei — inside the live L1-fee probe range** — where the old formula would leave a gap of 0.

### 12.3 One tap sends — 'Sign offline' is gone (Lane B, `send-flow-send` `fb8f71c3`)

- **Flow:** Review → **Send** (one button) → simulating → signing → broadcasting → sent / broadcast-failed. There is no intermediate 'Signed — ready to send' state — `broadcastSigned` (`send.ts:2099`) is still the submission primitive, now called by the merged `handleSend` immediately after signing, so there is no staged signed transaction waiting for a second tap. The copy is "One tap sends it: tapping Send signs the transaction and broadcasts it."
- **Retry:** "Try sending again" re-runs the FULL Send (fresh sign, never a replay of a refused payload). Unknown outcome still offers no retry (the hex is kept; the transaction may have gone through). The toast starts at the Send tap ("Transaction submitted / Waiting for confirmation…").
- **Tests:** 13 flow tests rewritten to pin the single-tap flow (exact broadcast-call count, no 'signed'/'ready-to-send' stage ever emitted). No flow-specific test was deleted.
- **Browser proof (merged tip, 412px, mocked RPC):** entry banner "One tap sends it…"; Review shows exactly one **Send** button (no "Sign offline", no "Send now"); one Send tap → **Sent** with the mocked hash + explorer link; the mocked broadcast was called **exactly once**. No horizontal overflow. Nothing was broadcast for real.
- **Docs updated (correction 2026-12-02, fix-audit-3 Lane C):** the claim as first written here was wrong on both halves — `docs/SECURITY.md` carries no sentence about submitting signed transactions (verified first-hand: no 'submit' / 'broadcast' / 'signed transaction' sentence in the file), and `security-settings.tsx` does not carry the quoted copy. What the settings screen actually says (passworded vaults): "Sending is on: tapping Send signs the transaction offline and broadcasts it in one tap." (`security-settings.tsx:486-488`). The single-tap flow itself is documented in the Send screen copy ("One tap sends it…") and in this section.

### 12.4 §11 status after this fix

- §11.1 (camera scan) — unchanged.
- §11.2 (amount + fee display) — unchanged; the fee line still shows the tier total (which includes the L1 fee).
- §11.3 (fee estimation) — unchanged; the L1 fee source is the same GasPriceOracle read. Note: the fee breakdown shows an "L1 data fee" row only when the L1 fee could NOT be estimated (as a warning); when it is available it is folded into the total and the reserve is visible only via the Max amount and the Max button title.
- §11.4 (broadcast) — **superseded**: the Result screen no longer reads "Signed — ready to send" and there is no "Send now" button; the Send tap on Review is the single confirmation, and the Result screen reads "Sent" (or the broadcast-failed state).
- §11.5 (§10 baseline observations) — item 4 (tiers fetched once per details-step entry) unchanged; items 2, 3, 5, 6 unchanged (the former "item 4 (preview/simulation gating)" had no §10 counterpart and was removed — see the 1F-F43 correction in §11.5).
- §11.6 (merge-time L1/signing fix) — unchanged; signing still uses the tier's `maxFeePerGasWei` directly.
- §11.7 (live-send attempts) — the Max buffer it calls for is now done (see §12.2); the `broadcastSigned` reference stands (the primitive still exists at `send.ts:2099`, now called by the merged `handleSend`); only the separate 'Send now' step is gone.
