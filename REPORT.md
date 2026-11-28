# Lane 3 — Hero Wallet Switcher: FIX (report)

**Verdict: fixed and verified live in the browser at 390 / 412 / 1280 px, in every
wallet state. Every Lane 1 defect is closed except the second-EVM-watch
data-model limit (D6), which is diagnosed, contained, and recorded as a
follow-up below.**

- Base: token-gaps `3abdaba`. Branch: `fix-hero-switcher-v2`, worktree
  `/home/boxd/workspace/bawa-hero-switcher-v2-fix` (loud-stone).
  Tip after this lane: `3937585` + one final commit (see §7).
  No pushes (per task). No merge — the verify lane merges.
- Hands-on, **0 Sol calls, 0 external-model calls**. No crypto moved.
  Watch-only public addresses (EF `0xde0B295669a9FD93d5F28D9Ec85E40f4cb697BAe`,
  BTC `1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa`) + fresh disposable vaults in
  throwaway browser contexts (no password, never funded). The owner's OP ETH
  wallet was never touched.
- Verification ran against the vite dev server on loud-stone
  (`http://localhost:5173/bawa/`, the exact branch-tip source; the production
  build of the same tip also passes — see §6). Driver:
  `verify.mjs` (modes a/c/d/f/d6/g). Screenshots: `shots/` (66 files — full
  viewport + `-hero` clip per width/state; every screenshot listed in §5 was
  viewed by eye).

## 1. The D1 choice — REAL per-wallet totals (not the restricted-switcher fallback)

**Chosen: implement real per-wallet totals.** The task allowed restricting the
switcher to truthful options only if per-wallet attribution was not feasible
cleanly. It **is** feasible, cleanly, and the restriction would have deleted
a feature the owner uses:

- **Why it is possible:** each chain holds exactly one watched address (one
  xpub slot per chain), so the chains partition cleanly by wallet address —
  an EVM address fans out to its whole family (59 chains), a Bitcoin address
  occupies Bitcoin alone. A watched wallet's total is `portfolioTotal` over
  exactly its chains plus its tokens on those chains (`tokenContributionFor`,
  the shared loop behind both whole-side memos, now taking an optional chain
  filter). Same honesty rules as the aggregate: a failed chain marks it
  partial, a funded balance with no fresh price makes it Unavailable.
- **Proof live (mode c, 390 px):** All wallets **$11,622,183.62** =
  EF **$8,199,465.49** + Second (BTC) **$3,422,718.13** — the parts sum
  exactly to the aggregate. Selecting either wallet changes the figure; the
  old code showed $11,629,094.88 for all three selections.
- **What also follows the viewed wallet now** (same commit, same honesty
  argument): the loading state that holds the hero (switching to "My wallet"
  while a watched chain loads no longer freezes the hero on the old
  All-wallets total), the all-failed/Retry state, and the "Missing:" note
  (a partial watched view names only that wallet's gaps, never the vault's).
- **Fallback:** a wallet the state cannot place falls back to the watched
  aggregate, never to a fabricated number. No fallback was needed in any
  live run.

## 2. Before / after, defect by defect (all numbers measured first-hand)

| Defect | Before (Lane 1, live) | After (this lane, live) |
|---|---|---|
| **D1** switcher doesn't change the figure for watched wallets | $11,629,094.88 identical for All / EF / BTC, all widths | All $11,622,183.62; EF $8,199,465.49; BTC $3,422,718.13 — parts sum exactly to the aggregate |
| **D2** same address 3× in ~200 px (unlabelled watch) | select + address row + banner | 2×: switcher button + address row; banner carries no identifier ("View-only wallet — can't send.") |
| **D3** native bordered `<select>` reads as an empty text input | 260 px box (80% of card @390), 208 px watch-only-only | Borderless button, width-to-content: "All wallets" 105 px, "My wallet — Account 1" 200 px, "0xde0B…7BAe" 141 px, "EF" 45 px, "Second" 85 px — all 44 px tall, never 80% |
| **D4** "(Partial)" wraps the 36 px figure to two lines @390 | reproduced 3× | Figure is the plain number, one line (h 40) in every state/width; "Partial" is a badge on its own line under the figure. Forced-partial (ETH RPCs blocked): $2,847.21 one line @390/412/1280 |
| **D5** "All wallets" shows one wallet's address + "Watching…" banner | BTC address + banner while figure is both wallets | No address row, no banner on All with >1 watched wallet and no vault (address occurrences in hero card: 0). Vault+watch All keeps the vault address, no banner (already honest) |
| **D6** second EVM watch-only address can never be added | "already watched on all 59 chains… Nothing changed." + stale green "Watch-only wallet added." toast in the same view | Toast no longer fires when nothing was added (unit test pins it; live probe confirms: notice present, toast absent). The underlying one-address-per-chain model is unchanged — see §4 |
| **D7** desktop: small lost box (208–262 px in 603 px) | select adrift in 603 px | Button 105 px + dropdown menu (26 rem) under it; menu lists every wallet with its own total. The 320 px draft truncated an address to "Oxd…" — caught in live preview and widened before handoff |
| **D8** first paint says `Unavailable` in 36 px bold | at 0.5 s and 1.5 s, all widths | Skeleton bar + visible "Loading balances…" line, no figure, no "Unavailable", at 0.5 s / 1.5 s, all widths. The wordless-bar draft was caught in preview and labelled |
| **D9** vault-only view looks stuck | $0.00 + quiet note, `Refreshing…`, no stamp within 150 s | $0.00 settles in ~18–24 s with "Prices updated … / Balances updated …" stamps beside the quiet note. Root cause: the stamps were gated on `showAttribution`, which is false for zero — now gated on settled (`showTimestamps`) |
| **D11** rhythm | 12 px gaps (already right) | Kept: caption→button 8 px, button→figure 4 px, measured in every state |
| **D12** figure non-determinism | $7.86M Partial one load, $8.21M clean the next | No data race found in code — it is honest partial loading (CoinGecko prices fail intermittently from the sandbox; e.g. "Missing: Dogecoin balance"). The UI now says so clearly: Partial badge + named missing list. Not hidden, not "fixed" by faking stability |

Also per Lane 2: **"Portfolio balance" is now a small muted caption** (14 px),
not a second heading — the wallet-name button above the figure is the title
of the balance. The switcher stays under the header (Lane 1 re-measured 137 px
free beside it; the task forbids moving it there). **It always renders, even
with one wallet** — a single-wallet user now sees "My wallet — Account 1" (or
the watched wallet's name) in the hero. Fresh profile with no wallet still
shows the Welcome screen with no hero at all (verified, mode a).

## 3. The new control (what it is, exactly)

- **Button** (`#hero-wallet`, kept id for tests/scripts): borderless,
  `min-h-11`, name + chevron-down (rotates when open), width-to-content with
  truncation guard. `aria-haspopup="menu"`, `aria-expanded`, `aria-controls`.
- **Menu**: bottom sheet on mobile (`fixed inset-x-0 bottom-0`), dropdown on
  desktop (`sm:absolute` under the button, 26 rem). Header "Wallets" + close
  button; backdrop click closes; Escape closes and refocuses the button;
  ArrowDown/Up/Home/End move between items; selected item has a check +
  `aria-checked`. Rows: name (+ Watch-only badge) left, that wallet's real
  total right. Divider, then **Add wallet** (`/import-wallet`) and
  **Manage wallets** (`/wallets`) rows. Selecting an entry sets `heroWallet`
  exactly as the old select's onChange did.
- **Menu order** follows the existing `watchedWallets` order (Second before
  EF in the live runs) — unchanged behaviour, not re-sorted.

## 4. Behaviour changes (complete list)

1. Selecting a watched wallet now shows **that wallet's total** (was the
   watched aggregate). Selecting All / My wallet is unchanged.
2. The switcher **always renders** (was hidden with one wallet). With one
   wallet the button names that wallet; the menu lists it plus Add/Manage.
3. **Banner text**: "View-only wallet — can't send." (was "Watching
   {label-or-address} — view-only, can't send."). No identifier is repeated.
4. **All wallets with >1 watched wallet and no vault**: no address row, no
   banner, and the Copy tile disables (nothing unambiguous to copy).
5. **Partial** is a badge under the figure (was a " (Partial)" suffix inside
   the figure). The figure is now a plain dollar amount, so it counts via
   the ticker like any other total.
6. **First paint**: loading skeleton + "Loading balances…" (was "Unavailable").
7. **Stamps**: "Prices/Balances updated" show for every settled hero,
   including $0.00 (were hidden for zero).
8. **Loading/Retry/Missing** follow the viewed wallet, not the whole
   portfolio (see §1).
9. **Import**: no success toast when a watch-only add changes nothing
   (was: toast + "Nothing changed." together).
10. **Not changed**: options/state semantics otherwise; split line; address
    row + Copy; eye toggle; refresh buttons; AssetRows filtering (already
    followed the selection); Receive/QR, Send, Activity switcher untouched.

## 5. Live verification (viewed by eye — every screenshot below was read as an image)

Modes run on the dev server (branch-tip code): `g` loading (390/412/1280,
t05/t15/settled), `d` vault + unlabelled EF watch (390/412/1280 ×
All / My wallet / watch), `c` EF + BTC watch, no vault (390/412/1280 ×
All / EF / Second), `f` partial forcing (ETH RPCs blocked, 390/412/1280),
`d6` second-EVM add, `a` fresh profile.

Screenshots viewed by eye (in `shots/`, 66 files total):

- `g-load-390-t15-hero.png`, `g2-load-390-t15-hero.png` — first paint:
  borderless button, skeleton bar + "Loading balances…", no "Unavailable".
- `g-load-390-settled-hero.png`, `g-load-1280-settled-hero.png` — settled:
  one-line figure, Partial badge, split line, stamps.
- `d-vault-watch-390-0xde0b-hero.png` — watch selected, unlabelled: address
  2× (button + row), banner without address.
- `d-vault-watch-390-my-wallet-hero.png` — $0.00 with both stamps + quiet note.
- `d-vault-watch-390-menu.png` — mobile bottom sheet with per-wallet totals.
- `d-vault-watch-1280-menu.png`, `c-watch-1280-menu.png` — desktop dropdown;
  the 320 px draft truncated an address to "Oxd…" (caught here, widened).
- `c-watch-390-default-hero.png` — All, two watched, no vault: no address,
  no banner, figure $11,622,183.62.
- `c-watch-390-ef-hero.png` — EF $8,199,465.49, address once.
- `f-partial-390-hero.png` — forced partial $2,847.21, one line, badge,
  missing named.
- `d6-second-evm-390.png` — "already watched on all 59 chains… Nothing
  changed.", no success toast.

Two preview catches fixed in-loop (not shipped broken): the 320 px desktop
dropdown truncating an address, and the wordless skeleton bar.

Notes: at 412 px t05 the app shell itself was still booting ("Loading…",
dev server under load) — the hero skeleton appears by t15; not a hero
defect. Totals drift between loads ($8.19M–$8.21M) from live CoinGecko
prices — see D12 above.

## 6. Gates (branch tip, first-hand on loud-stone, Node v22.23.4)

- `tsc --noEmit`: **0 errors** (also inside `npm run build`).
- `eslint` (full `npm run lint`): **clean**.
- `npm run build`: **0** (vite built, palette audit passed: 46 approved
  colour literals).
- `vitest run` (full suite): **3,484 passed + 5 skipped, 130 files,
  0 failed** (base was 3,479 + 5 — the +5 are the new tests in §7).
- Bundle: total JS in `dist/assets` **4,542,346 / 6,000,000** (headroom
  1,457,654); largest chunk (boundary) **2,906,616 / 3,050,000**.
- Targeted suites: `dashboard.test.tsx` + `import-wallet.test.tsx`:
  79 passed, 0 failed. (During development the two new switching tests
  first failed by reading the figure mid-ticker-count — the figure now
  genuinely changes, so the ticker counts; the tests wait for the settled
  value.)

## 7. Commits (branch `fix-hero-switcher-v2`, never pushed)

- `a4c9ca7` — Hero wallet switcher: real per-wallet totals, borderless menu
  button, honest loading/partial states (dashboard.tsx, dashboard.test.tsx,
  import-wallet.tsx).
- `3937585` — Hero switcher: widen desktop dropdown, label the loading
  skeleton (live-preview fixes).
- Final commit — report, D6 toast-spy test, verify driver (see `git log`;
  the worktree tip is the source of truth).

Files changed (code): `apps/web/src/screens/dashboard.tsx`,
`apps/web/src/screens/import-wallet.tsx` (toast only),
`apps/web/src/screens/dashboard.test.tsx` (+5 tests: per-wallet totals,
skeleton first paint, All-view address/banner absence, $0.00 stamp,
always-render name), `apps/web/src/screens/import-wallet.test.tsx`
(toast spy on the duplicate-add test).

## 8. Follow-ups (recorded, not fixed — outside this lane's scope)

- **D6 model limit (open):** a second EVM watch-only address still cannot
  be added — `addWatchOnlyAddress` skips every family chain whose xpub slot
  is occupied (`wallet-context.tsx:1505`), so the add reports "already
  watched on all 59 chains" and nothing changes. Allowing it needs
  multi-address-per-chain state (xpubs, balances, addresses derivation) —
  a larger, riskier redesign, not a hero fix. What this lane did: the UI no
  longer contradicts itself (no success toast on a no-op). The switcher's
  second branch stays near-dead for watch-only-only users with two EVM
  addresses — they need a vault or a cross-family second watch to see it.
- **D12 (noted, not a code defect):** the total is non-deterministic across
  loads (price drift + intermittent CoinGecko failures). Honest partial
  loading; the UI now discloses it instead of hiding it.
- **Upstream moved during this lane:** token-gaps advanced to `05dcdb1`
  (Send-flow fix, 2026-11-29 ~03:25 IST) while this lane worked from the
  assigned base `3abdaba`. The verify lane merges onto the current tip and
  should re-run the gates there.
- **Sol calls: 0.** No external-model calls. No crypto moved.
