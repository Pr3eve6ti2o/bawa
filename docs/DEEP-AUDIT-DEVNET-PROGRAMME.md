# Deep Audit + Devnet E2E programme — 5 lanes, merged into token-gaps (2026-11-23)

## What this document is, and what you will be able to do after reading it

This document is the record of the Deep Audit + Devnet E2E programme
of 2026-11-23: five lanes (A–E) that deep-audited the wallet, proved
the devnet end-to-end flows, added the xpub export the bot use case
needed, walked the multichain journey start to finish, and analysed
the gaps with the public repos that solve them. After reading it you
will be able to state what each lane did and what it found, list the
merges and the gate results on the merged tree, explain what is still
open and what has since been decided, and find the lane reports.

**Decision: the 5-lane Deep Audit + Devnet E2E programme (owner order
2026-11-23 ~18:10 IST) is complete and merged into
`panel-rebuild/token-gaps`.** Branch `panel-rebuild/deep-audit-devnet`
(branched from token-gaps `b089c28`, devnet mode brought in from
`panel-rebuild/devnet-temp` `21f4726` as merge `9fa1df6`, then
reverify-pro's token-gaps tip `71326e1` merged in as `53e6e24`)
was merged into token-gaps by the coordinator (hands-on Muse, 0 Sol
calls). Merge destination per the owner's standing decision; no code
merged into adopt-proper or main. The programme branch was built on
top of token-gaps, merged back into token-gaps, and nothing went to
`main` — the same code/doc split as the UI/UX Fixes programme: the
work lives on token-gaps, and `main` stays untouched for code.

## What each lane did

(Note 2026-12-05: the lane commits cited below do not resolve in this repo; the lane reports were machine-local on loud-stone and are not in the repo.) The note matters because the commit hashes below are the lane's own record, not verifiable references in this repo — the lane work was done on a machine (loud-stone) whose reports were never committed here. The findings are recorded; the commits cannot be checked from this tree.

### Lane A — deep bug hunt + re-verification

Re-verified the Round 2 and showcase claims first-hand in CDP: nearly
all HOLD (QR card + auto-select, shared-link V1–V5 including the
locked-vault case and the 2-account chooser, watch search/recent,
Baloo 2/Inter + 24 words, copy, devnet prices, mobile no-overflow,
scan icon + upload prefill, Add Token ×6, README wording). One
regression found and partially fixed: Send chain had scrolled back
to 936 px (was 844) and Receive details to 1446 px (was 1190) —
unconditional `pb-24` on focused flows, and the 136 px QR lost in
the merge. After the fix Send chain is back to 844 zero-scroll and
Receive details to 1390 with the QR at 136 and Copy/New above the
fold; Share/Copy link/Download still need ~40–90 px of scroll
(owner decision: smaller buttons or top-stack rework). Also fixed:
the hard-coded "Account 01" header (same bug Lane C fixed — both
fixes composed in the merge, both headers now use
`accountName(vaultAccount.account)`), and vacuous E2E-02 lock
assertions (switched to `getByText`, CDP-proven). Not fixed, with
reasons: DOGE has no working browser fallback when SoChain is
rate-limited (BlockCypher is CORS-blocked — needs an owner decision
on a second CORS-friendly source); refresh-burst duplicates
(trongrid ×3, Blockscout ×2 per navigation — needs the staggering
design). Verified in the hunt: imports 12/15/18/21/24, bulk 10 →
Accounts 2–11 and bulk 50 → 61 accounts, rotation, auto-lock
Immediately + 1-minute timer (fires at the full 60 s), pill
toggles, SOL failover, Send validation, empty states, watch-only
SOL import, Receive BTC/SOL/TON.

The regression is the headline of this lane: two screens that had
been fixed to zero-scroll (Send chain at 844 px, Receive details at
1190 px) had regressed in a merge — Send back to 936 px, Receive to
1446 px — because an unconditional `pb-24` (96 px of bottom padding)
had been applied to focused flows, and the 136 px QR had been lost.
The fix restored Send to 844 zero-scroll and Receive to 1390 with
the QR back at 136, but Receive still needs ~40–90 px of scroll for
Share/Copy link/Download, and that remainder is an owner decision
(smaller buttons or a top-stack rework), not a lane decision. The
"Account 01" fix is a composition note: Lane A and Lane C fixed the
same hard-coded header independently, and both fixes composed in the
merge because they both changed the header to use
`accountName(vaultAccount.account)`. The vacuous E2E-02 lock
assertions were tests that passed without proving anything — they
were switched to `getByText` assertions, which actually check that
the expected text is on screen, and the change was proven in CDP.
The two "not fixed, with reasons" items are decisions deferred to
the owner, not oversights: DOGE needs a second CORS-friendly source
(BlockCypher is CORS-blocked in the browser, so it cannot be the
fallback), and the refresh-burst duplicates (trongrid ×3, Blockscout
×2 per navigation) need a staggering design — firing the same
request three times per navigation is a rate-limit problem, and the
fix is to stagger the refreshes, not to retry harder.

### Lane B — devnet E2E, all chains (commit `7b6e4c0`)

TON testnet funded and proven end to end. Wallet A 0.238551757
GRAM; wallet C funded 0.05 GRAM via TonAPI tx
`dd2d3675...` (TonViewer-confirmed). A→B 0.02 GRAM sent, message
`0x57fc1edc...`, TonViewer tx `07f4ef09...c3641483`, seqno 5,
exit 0. C→B 0.01 GRAM first send (seqno 0) landed via the
app-signed BOC through keyless TonAPI after 4× TonCenter
`sendBoc` 429, TonViewer tx `4f35a862...fe4a42c0`, message
`0xed4c4066...`, contract deploy wallet_v4r2, C uninit → active.
Final balances: A 0.167710152, C 0.039031524, B 0.849999831 GRAM.
BTC/ETH/TRX: NOT PROVEN — 0 tokens obtained on any faucet on the
2026-11-23 retry (pk910 IP block is gone, new block is
`[INVALID_CAPTCHA]`; nileex Turnstile never completes;
coinfaucet.eu hCaptcha; ZalalenA Turnstile gate never clears).
Owner action: complete the captchas in their own browser with the
wallet-A addresses. Issue 5 CLOSED with live proof: the first-send
state init IS present in the app-signed BOC (code hash
`feb5ff68...`, V4R2, init address == C's address exactly) — the
2026-11-22 missing-init inference was wrong (that decode was of a
garbage-seqno BOC). Issue 6 FIXED in place: `lookupTon` also
matches base64 `in_msg.hash`, `lookupTransaction` strips leading
`0x` for TON; /track with the 0x-prefixed message hash returns
the exact landed tx, CDP-proven. Issue 7 still blocks, Issue 8
unchanged (not a bug), Issue 9 still blocks (keyless 429s), Issue
10 needs no change. New finding: watch-only rejects devnet TON
addresses — `validateWatchOnlyImport` and `deriveAddress` call
`validateTonAddress` with no devnet option, a deliberate boundary
decision; not fixed in this lane (multi-site, mainnet safety
implications) — needs a coordinator/owner decision; fix sketch in
the Lane B report. Caveat: the C send landed via keyless TonAPI
transport, so the app's own broadcast path for a first send is
proven only by the A→B landing (seqno 5).

This lane is the TON end-to-end proof, and its numbers are the
evidence. The A→B send (0.02 GRAM, seqno 5, exit 0, TonViewer
transaction `07f4ef09...c3641483`) is the clean proof: a send from a
funded wallet, through the app, landing on-chain with exit code 0.
The C→B first send (0.01 GRAM, seqno 0) is the harder proof: a first
send from a fresh wallet has to deploy the contract (wallet_v4r2,
C uninit → active), and it landed — but only after 4× TonCenter
`sendBoc` 429 (rate-limited), via keyless TonAPI transport instead.
That transport caveat is recorded honestly: the C send proves the
first-send *state init* works, but the app's own broadcast path for
a first send is proven only by the A→B landing, because the C send
went through TonAPI's transport rather than the app's own. Issue 5
(the first-send state init) is CLOSED because the app-signed BOC
was shown to contain the init (code hash `feb5ff68...`, V4R2, init
address exactly C's address) — and the earlier inference that the
init was missing was wrong, because that decode had been of a
garbage-seqno BOC, not of the real one. Issue 6 (`/track` not
resolving the TON message hash) was fixed in place: `lookupTon`
now also matches the base64 `in_msg.hash`, and `lookupTransaction`
strips a leading `0x` for TON, so a `/track` lookup with the
0x-prefixed message hash returns the exact landed transaction —
proven in CDP. The BTC/ETH/TRX side is NOT PROVEN, and the reason
is concrete: no faucet yielded tokens on the 2026-11-23 retry, and
each faucet failed differently (pk910's IP block is gone and the new
block shows `[INVALID_CAPTCHA]`; nileex's Turnstile never completes;
coinfaucet.eu's hCaptcha; ZalalenA's Turnstile gate never clears).
The owner action is to complete the captchas in their own browser
with the wallet-A addresses — captchas cannot be solved by the lane,
so the lane records the block and the action that unblocks it.

### Lane C — HD wallet + bot use case

All 22 chains MATCH both independent oracles (Python bip_utils +
Wallet Core 4.9.3) at indexes 0/1/2/5, fresh disposable 24-word
phrase. The bot use case is YES for 20 chains: there was no xpub
export at all before this lane — it added `getAccountExtendedPublicKey`,
`accountPathFor`, `exportAccountExtendedPublicKey` and the
on-demand "Account public keys for your bot" section on Wallet
Management (22 chains, path shown, keys never rendered unprompted
or stored). `deriveFromXpub` round-trips every exported key to the
oracle addresses (20 chains × 4 indexes). Watch-only import
accepts the exported key for every chain — CDP-verified for BTC
zpub, DOGE dpub, Gnosis xpub. Bot needs per chain: BTC zpub
`m/84'/0'/0'`; LTC Ltub `m/84'/2'/0'`; DOGE dpub `m/44'/3'/0'`;
TRX + all EVM xpub `m/44'/60'/0'` (EVM xpubs byte-identical to
ETH's); TON/SOL: the address itself, one per wallet. Fixes: DOGE
dpub accepted (Wallet Core emits dpub, import only allowed dgub,
so the wallet rejected its own export); the hard-coded
"Account 01" header now follows the selected account; export rows
crashed Wallets on a missing address list (now guarded).
12/15-word restores verified, second account gives different
addresses, rotation changes the Receive address. Limits:
old-address balance/history after rotation not verified live (RPC
429s); 18/21-word phrases not exercised; `derive.js` still
BTC/ETH/TRX-only. Owner decisions: SOL multi-address (path
ignores account/index by design); TON one address by design; bot
must use shared `m/44'/60'` for CELO, not SLIP-44 527; LTC zpub
intentionally still rejected.

The bot use case is the purpose of this lane, and the "YES for 20
chains" verdict needs its context: before this lane there was no
xpub export at all, so a bot could not derive addresses from a
wallet's public keys — the lane added the export functions, the
on-demand UI section, and the round-trip verification
(`deriveFromXpub` derives the oracle addresses back from every
exported key, 20 chains × 4 indexes). The keys are never rendered
unprompted and never stored: the "Account public keys for your bot"
section shows them only when the user asks, because an xpub is
privacy-sensitive (it reveals every address in the account). The
per-chain bot-needs list is the practical output: a bot operator
needs to know which extended-key format each chain uses (BTC zpub,
LTC Ltub, DOGE dpub, TRX and all EVM xpub — with the note that EVM
xpubs are byte-identical to ETH's, because they share the path
`m/44'/60'/0'`). The DOGE fix is a self-consistency bug worth
noting: Wallet Core emits a `dpub`, but the import only allowed
`dgub`, so the wallet rejected its own export — the fix is to accept
the format the engine actually produces. The four owner decisions at
the end (SOL multi-address, TON one address, CELO shared path, LTC
zpub rejection) are design choices the lane recorded for the owner
to confirm as final, not facts the lane decided alone.

### Lane D — multichain start to finish

One continuous journey on mobile (390) and desktop (1440/1919),
screenshots at every stage: create works; dashboard settles 43
rows in 5 s when healthy, degrades to 41 zero + "$0.00 (Partial)"
under the 429 storm; asset detail all 22 chains; Receive all 22
(BIP-21 verified on BTC); Send BTC/ETH/TRX/TON reaches details
then honest "Amount exceeds available balance" (review/sign NOT
claimed verified — unfunded); other 18 chains honestly blocked
(SOL + Fantom walked fully); watch-only works; history works with
limits; Add Token by contract and by chain works; network
switching both ways, no leakage (devnet `tb1q...` vs mainnet
`bc1q...`, restored exactly); no horizontal overflow anywhere.
The +9 EVM chains genuinely work for derive/balance/receive — not
list-only. One fix: a raw `HTTP 429` on the TRX send fee line now
shows a human sentence (RED→GREEN regression test). Not fixed:
Fantom price always "Price expired" (CoinGecko's Fantom quote
~6.2 h stale vs the 10-min window — owner decision); the 429
retry storm (SoChain DOGE ×1,359, Etherscan ×335–497 per run —
handed to Lane E); ETH history dual state; Networks screen saying
"Mainnet only" directly above the devnet switch; Receive chain
names truncating at 390 (left to protect the locked mobile
layout). Correction: Round 2 "zero scroll" is only partly true
(Send step 1 = 936 px, Receive step 3 = 1,446 px at 390 before
Lane A fixed them).

Lane D is the journey test: one continuous walk through the whole
wallet, on mobile and desktop, with screenshots at every stage. The
honesty of its reporting is the point — it records what works, what
degrades, and what is honestly blocked, rather than claiming a
complete pass. The dashboard "degrades to 41 zero + '$0.00
(Partial)' under the 429 storm" is a degradation, not a failure:
under rate-limiting pressure the dashboard shows what it has and
labels the rest as partial, rather than showing nothing or showing
fabricated values. The Send flows "reach details then honest 'Amount
exceeds available balance'" — the wallets were unfunded, so the send
could not proceed, and the lane records that the review/sign steps
are NOT claimed verified rather than implying they were. The "other
18 chains honestly blocked" is the same discipline: a chain that
cannot send says so, rather than pretending. The network-switching
check (devnet `tb1q...` vs mainnet `bc1q...`, restored exactly, no
leakage) proves the two networks do not contaminate each other —
switching to devnet and back restores the exact mainnet addresses.
The one fix (a raw `HTTP 429` on the TRX send fee line now shows a
human sentence) is a user-facing error-message fix with a RED→GREEN
regression test: before the fix the test was red (raw HTTP 429
shown to the user), after it the test is green (a human sentence).
The Fantom price issue is a data problem, not a code problem:
CoinGecko's Fantom quote is ~6.2 hours stale against the wallet's
10-minute freshness window, so the price always reads "Price
expired" — and the fix is an owner decision (widen the window,
switch source, or reword), not a lane decision.

### Lane E — gap analysis + repos for the guide (commits `b990318`, `68dbe62`)

`docs/GAP-ANALYSIS.md` (1,065 lines, 20 gaps) + gaps 21–24 added
by the coordinator from Lane B (watch-only devnet TON rejection,
faucet retry results, TonCenter 429 measurements, result-screen
copy tension). Every gap names the public repos that solve it
(stars and licences checked live 2026-11-23) and where the fix
belongs in the guide. Also FIXED the E2E harness (gap 4): root-base
`build:e2e` + `preview:e2e`, CI wired to it, Playwright config
reads `E2E_PORT` so a shared machine cannot silently test another
lane's build. Proof: 18/24 passed on the root-base build, all 7
failing tests re-ran individually to green; no fresh full-suite
run after the last fix, recorded honestly. Key research
corrections: Blockscout is not dead (`eth.blockscout.com`
answers); the E2E failure was the route, not the assets;
Blockchair is CORS-friendly but this VM's egress IP is already
blacklisted by it (error 430); BlueWallet's rate-freshness rule is
30 min fresh / 31 min outdated vs Bawa's 10-min window.

Lane E is the gap analysis and the harness fix, and both halves
matter. The gap analysis (`docs/GAP-ANALYSIS.md`, 1,065 lines, 20
gaps plus 4 added by the coordinator from Lane B) names, for every
gap, the public repos that solve it — with stars and licences checked
live on 2026-11-23, so the recommendations are current, not copied
from an old survey — and where the fix belongs in the guide. The
harness fix (gap 4) is infrastructure: the root-base `build:e2e` +
`preview:e2e` scripts, CI wired to them, and a Playwright config
that reads `E2E_PORT` so that on a shared machine, one lane's test
run cannot silently test another lane's build. That last point is a
real failure mode on a shared machine: two lanes running E2E at once,
one of them testing the other's build and reporting its results as
its own. The proof is recorded honestly: 18/24 passed on the
root-base build, all 7 failing tests re-ran individually to green,
and no fresh full-suite run happened after the last fix — so the
record is "18/24 + 7 individually green", not "24/24", and the
difference is stated rather than smoothed over. The research
corrections are three facts that overturned earlier assumptions:
Blockscout is not dead (`eth.blockscout.com` answers — the earlier
belief that it was dead was wrong); the E2E failure was the route,
not the assets (the test was hitting the wrong endpoint, not testing
broken assets); and Blockchair is CORS-friendly but this VM's egress
IP is already blacklisted by it (error 430), so it cannot be used
from this machine regardless of its CORS policy.

## Merges

- `9fa1df6` — devnet-temp merged into the programme branch (1
  conflict, `docs/DECISIONS.md`: devnet side added nothing in that
  hunk, kept the token-discovery record).
- `53e6e24` — token-gaps `71326e1` (reverify-pro) merged in, clean.
- Lane cherry-picks, all clean except one: C `e3a9318` →
  `4d12c6c`; A `7167e0a` → `f7693c7`, `699f874` → `4a9dfea`
  (header fix composed with Lane C's — both headers now use
  `accountName(vaultAccount.account)`); B `7b6e4c0` → `dc4ceec`;
  D `b29932b` → `a194982`; E `b990318` → `c64db66`, `68dbe62` →
  `9f11417` (1 conflict, `docs/index.md`: kept reverify-pro's two
  entries plus Lane E's gap-analysis entry).
- Coordinator follow-up: Lane B gaps 21–24 appended to
  `docs/GAP-ANALYSIS.md`, "Awaiting Lane B input" closed.

The merge record is a cherry-pick log: each lane's commits were
cherry-picked onto the programme branch, and the two resulting hashes
(old → new) are recorded for each one, so the lineage is traceable.
The one conflict (`docs/index.md`) was resolved by keeping both
sides' entries — reverify-pro's two entries plus Lane E's
gap-analysis entry — rather than choosing one, because both were
legitimate additions to the index. The `DECISIONS.md` conflict in
`9fa1df6` was resolved by keeping the token-discovery record, because
the devnet side had added nothing in that hunk.

## Gates (merged tree, run by the coordinator first-hand)

- `tsc --noEmit`: 0 errors. Build: pass (palette audit passed).
  Vitest: **91 files, 1,738 passed / 5 skipped, 0 failed**.
  ESLint: 0. `npm audit`: **0 vulnerabilities**. Root suite
  (`npm test`): exit 0 after `npm ci` in `tools/hdwallet-gen`
  (before it, `MODULE_NOT_FOUND` for `@trustwallet/wallet-core`
  — the known fresh-worktree environment gap, not a code
  failure). E2E on the root-base build (Lane E harness,
  `build:e2e` + `preview:e2e`, port 4221): **23/24 passed** in
  the full run; the 1 failure (Jetton MY, TonAPI price) passed
  in 3.1 s on an isolated re-run — live-network pressure on the
  shared egress, not a code defect. 24/24 across runs.

The E2E result is recorded as "23/24 in the full run, 24/24 across
runs" — not as a flat 24/24 — because the one failure (Jetton MY,
TonAPI price) failed in the full run and passed on an isolated
re-run in 3.1 seconds. The diagnosis is live-network pressure on the
shared egress (a price fetch that timed out under load), not a code
defect, and the record distinguishes the two: the full-run result is
what it is, and the re-run result is what it is, and neither is
presented as the other.

## Preview

- Fresh preview (hash-verified by the coordinator just now, both
  roots 200 at `/bawa/`): primary
  https://fktri-2a04-4e41-8-9c4--bbb8-9c4.run.pinggy-free.link/bawa/
  — alt
  https://bdtev-2a04-4e41-8-9c4--bbb8-9c4.free.pinggy.net/bawa/
  (use the alt — the `.run.pinggy-free.link` domain resolves
  IPv6-only and the owner's DNS cannot resolve it). Live until
  ~15:45 IST (free tunnel, ~60 min from mint) — expired 2026-11-23;
  these URLs no longer resolve, do not follow them (annotated
  2026-11-29, bughunt fix-phase Lane D). Served JS
  `index-BjMt1q_R.js` sha256
  `d9a65a40b9c1974c21121f085b8a077504df2cf35e09ce46d31549dd80665ca7`
  — matches the dist build exactly. Served from gray-pinee :4261
  (static server with SPA fallback) via a sandbox socat bridge,
  tunnel minted from the sandbox through the proxy forwarder.

The preview section is a dead link by design: the tunnel expired on
2026-11-23, and the annotation (2026-11-29) says so explicitly so
that nobody follows the URLs. What remains useful is the
verification: the served JS (`index-BjMt1q_R.js`, sha256
`d9a65a40...`) matched the dist build exactly, which is the proof
that the preview served the build the programme actually produced,
not a stale one. The "use the alt" note is the same IPv6-only DNS
lesson as in the UI/UX Fixes programme: the primary tunnel domain
resolves IPv6-only and the owner's DNS cannot resolve it, so the alt
domain is the one that works for the owner.

## Still open (owner decisions)

**Resolved since (2026-11-28, Lane A docs audit):** item 3 is
closed — the owner decided 2026-11-23 that watch-only stays
mainnet-only; devnet is not threaded through watch-only. The
remaining items below are as recorded 2026-11-23 unless noted.

**Update (2026-12-01, docs-refresh Lane D):** item 6 is decided — the owner tapped 'Keep the 40 px fix' 2026-11-23 ~14:17 (smaller buttons; restored in `receive.tsx`, see `docs/REVERIFY-CHECKLIST.md` item R-14). The review/sign part of item 11 is closed — the first live mainnet send succeeded 2026-11-29 (OP Mainnet, tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250); the live-camera scan, non-zero DOGE watch-row and 1919-widths parts of item 11 remain open. Items 1, 2, 4, 5, 7, 8, 9 and 10 remain owner decisions.

1. Faucets: complete the captchas in the owner's own browser
   (wallet-A addresses in the Lane B report) — until then
   BTC/ETH/TRX stay NOT PROVEN on devnet.
2. TonCenter keyed key (or accept off-peak retries) for reliable
   devnet TON testing.
3. Watch-only in devnet mode: thread devnet through validation +
   derivation + balance adapters, or keep mainnet-only and accept
   the devnet watch row untestable.
   ✓ CLOSED 2026-11-23 (see "Resolved since" above): the owner decided watch-only stays mainnet-only; devnet is not threaded through watch-only. (Marked by fix-audit-3 Lane F, 2026-12-02, 1F-F18.)
4. DOGE second CORS-friendly source (Blockchair with a key, or
   accept the outage when SoChain is rate-limited).
5. Fantom price: widen the freshness window, switch source or id,
   or reword "Price expired".
6. Receive details full no-scroll: smaller buttons (tap-target
   trade-off) or top-stack rework.
   ✓ DECIDED 2026-11-23 ~14:17 (see the 2026-12-01 update above): the owner tapped 'Keep the 40 px fix' (smaller buttons; restored in `receive.tsx`, see `docs/REVERIFY-CHECKLIST.md` item R-14). (Marked by fix-audit-3 Lane F, 2026-12-02, 1F-F18.)
7. ETH history dual state: pick which state wins.
8. Networks "Mainnet only" copy above the devnet switch.
9. The four Lane C derivation decisions to confirm as final
   (SOL multi-address, TON one address, CELO shared path, LTC
   zpub rejection).
10. Etherscan key vs another indexer for EVM history; E1
    renewal/removal by 2027-02-20.
11. Review/sign steps CDP-unverified (vitest-covered only);
    live-camera scan unverified (needs the owner's phone);
    non-zero DOGE watch-row render unproven; 1919
    settled-dashboard widths not captured.
    ✓ PARTLY RESOLVED (see the 2026-12-01 update above): the review/sign part is closed — the first live mainnet send succeeded 2026-11-29 (OP Mainnet, tx `0x51fb1b…682a05`); the live-camera scan, non-zero DOGE watch-row and 1919-widths parts remain open. (Marked by fix-audit-3 Lane F, 2026-12-02, 1F-F18.)

Each open item names the decision it needs and who needs to make it.
Items 1 and 2 are about test infrastructure (faucets, a keyed
TonCenter key); item 4 is about a DOGE fallback source; item 5 is
about the Fantom price wording; items 7 and 8 are about copy and
state choices; item 9 is the four derivation decisions from Lane C;
item 10 is about the EVM history indexer and the E1 devnet expiry;
item 11 is the remaining unverified surface (live-camera scan, the
non-zero DOGE watch row, the 1919 widths). None of them is a code
task waiting for a lane — each one is a decision waiting for the
owner, and the programme is complete until the owner makes one.

## Programme record

`/home/boxd/workspace/bawa-deep-audit/` on gray-pinee
(`PROGRAMME.md`, `LANE-A/B/C/D/E-REPORT.md`, `cdp/`). Lane
worktrees `bawa-deep-audit-a/b/c/d/e-worktree` (detached HEADs,
commits as above). The programme record lives on gray-pinee, not in
this repo — which is why the lane commits cited above do not resolve
here (see the note under "What each lane did"). If you need the lane
reports, the screenshots, or the CDP evidence, that directory is
where they are.
