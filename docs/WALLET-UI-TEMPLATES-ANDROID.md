# Bawa ANDROID wallet — design templates

> **Superseded (2026-12-26):** the templates below are starter-era
> design records (2026-12-07 baseline), not the current app.
> `apps/android` is now the full self-custodial Bawa Android wallet
> (create/import/restore, vault, Send, swap, history, prices, NFTs,
> approvals, watch-only mode), with Light/Dark/Night themes,
> 29 EVM built-ins plus custom networks and its non-EVM set, and
> 49 files in `ui/screens/`. Starter-era gaps and has-vs-missing
> rows below are history unless a row is marked HAS for the current
> full wallet; recheck any other row against `apps/android` before
> use. Canonical state: `apps/android/README.md`; canonical skill:
> `.agents/skills/perfect-android-wallet/SKILL.md`.

- **Scope:** Android only — Jetpack Compose, Material 3, Light/Dark/Night themes in the current full wallet (starter-era templates below were dark-only), phone form factor. Design document only. It changes no code.
- **Date:** 2026-12-07.
- **Android templates were explicitly out of scope for the web templates** (owner order: web first, Android later, ask before starting). The owner gave the word on 2026-12-07 ~18:33 IST ("Both").
- **Sources:** `docs/android-wallet/ANDROID-GUIDE.md` §H (UI contract — the 14-screen contract, data boundary, forbidden set); `apps/android/` code read first-hand on the build VM at main `6be33eb9` (28 Kotlin files in `app/src/main`; 39 main sources across `apps/android`, 71 including tests); `~/workspace/bawa-wallet-ui-research/deep/REPORT.md` (deep research: 26 ranked patterns, per-screen patterns, design tokens, UX writing lessons); `~/workspace/bawa-wallet-ui-research/REPORT.md` (first research: 16 ranked patterns); `~/workspace/bawa-wallet-ui-research/deep/medium-text-recovery.md` (40 recovered Medium case studies); `docs/WALLET-UI-TEMPLATES.md` (T1–T27); `~/workspace/bawa-wallet-ui-templates/web-templates.md` (the model for this document's skeleton, 1,238 lines, 8 screens). Screenshots in `~/workspace/bawa-wallet-ui-research/deep/data/` (1,034 PNGs) are the evidence, not the report text alone.
- **Bawa Android baseline verified first-hand** on the build VM (`~/workspace/bawa/apps/android`, main `6be33eb9`): single activity (`MainActivity.kt`), Jetpack Compose, Material 3 Light/Dark/Night themes in the current full wallet (starter-era baseline: dark theme, `BawaTheme.kt`), 13 screens in the `Screen` enum (`WalletViewModel.kt:54-68`), stack navigation with **no bottom tab bar**, a fixed bottom action row on Portfolio, a sticky Send/Receive row on Asset Detail. **Starter-era watch-only only** (the current full wallet is self-custodial, with watch-only as a mode): wallets were imported by extended public key (xpub); xprv/zprv were rejected; no mnemonic, seed or private key entered the starter app. **Send is implemented in the current full wallet** (starter-era baseline: no send flow called the engine and there was no broadcast). The starter-era baseline had no Swap, NFTs, Buy/Sell, staking, price alerts, address book, dApp connect or biometrics; the current full wallet has swap, NFTs, approvals and biometric vault unlock (Buy/Sell, staking, price alerts, address book and dApp connect are not claimed here). Starter-era chains: BTC, ETH, TRX for wallets; TON generation-only / not supported; 87 mainnet + 4 testnets in the Networks directory. Current full wallet: 29 EVM built-ins plus custom networks and its non-EVM set (see banner).
- **Pattern numbers:** #1–#16 = first research REPORT §6; #17–#26 = deep REPORT §5. Medium items: M#n = medium-text-recovery.md section n. T-numbers = `docs/WALLET-UI-TEMPLATES.md` templates (T1–T27). A-numbers = Android-only patterns introduced in this document (§8).
- **How to read this document:** gap-driven, like the web doc. Each screen gives the job, layout, components, states, copy rules, a has-vs-missing table verified against the Android source at `6be33eb9` (HAS = found by reading the file with a file:line cite; MISSING = grep count 0 or absent in the named form; RESEARCH-ONLY = no Android counterpart in the code, grounded in the research and labelled as such), and evidence (wallet + pattern + screenshot path). Subsection numbers are per-screen (each screen restarts at §1), except §§0 and 8–10 where the numbering is global. What Bawa already has is recorded, not redesigned. Measurements are buildable specs in dp/sp (Android units), not px — 16dp gutters, 8dp grid, 48dp minimum touch targets.
- **Unverified claims** are marked "unverified — needs a source check" in the has-vs-missing tables. They are not presented as established.
- **Android vs web — the re-cut, not a shrink.** The web wallet has a 224px sidebar at ≥980px and a 5-action bottom nav on mobile web. Android has neither: it is a phone app with stack navigation, one screen at a time, a fixed bottom action row (Send / Receive / Activity) on Portfolio, and a sticky Send/Receive row on Asset Detail. The web's 480px centred-column cap becomes a full-width column with 16dp gutters. The web's hover states do not exist; pressed states and ripples do. The system back button reverses the stack; the in-app back chevron does the same. Edge-to-edge is on (`enableEdgeToEdge`), so every scrolling column needs bottom padding for the gesture bar and the fixed action row (96dp on Portfolio and Asset Detail).

---

## 0. Ranked missing-idea list — starter-era gaps (2026-12-07 baseline), in priority order

Starter-era gaps, ranked at the 2026-12-07 baseline; this is not the current gap list. Send and Light/Dark/Night themes are implemented in the current full wallet (items 2 and 8); every other item must be rechecked against `apps/android` before use. The top 8 were the build order for the next template-driven work; items 9–16 were the second wave. Each item names the screen section that specifies it and the evidence behind it. Items marked RESEARCH-ONLY have no Android counterpart in the code today — they are grounded in the research and labelled as such.

1. **Human-readable Activity sentences + the four transaction states kept distinct.** Every history row is one sentence answering what happened, who was involved, how much, and whether it succeeded; failed rows state plainly whether a fee was charged. Android already keeps the four statuses distinct (pending / included / confirmed / failed) — the gap is the sentence, not the state. — §6.3. Evidence: M#38; deep #19, #26.
2. **Send — implemented in the current full wallet (starter-era gap).** The Send screen already draws the review rows (chain, full recipient, amount, fee) — the template keeps that shape and adds the missing pieces in order: fee estimation, simulation outcome, hold-to-confirm, then broadcast. That starter-era stub warning is history: current Send is implemented, and a successful-looking stub remains forbidden. — §5.3, §5.4. Evidence: deep #17, #25; ANDROID-GUIDE §G (draft, unbuilt).
3. **Biometrics for unlock (RESEARCH-ONLY).** Android has no biometric unlock (0 mentions in the UI code) and the lock is a UI state only, explicitly not a security boundary. The pattern is Android BiometricPrompt (fingerprint / face) gating the unlock action, with a PIN/password fallback, and the lock state surviving process death. — §8.4. Evidence: deep §2 (mobile wins on biometrics); M#24.
4. **Swap (RESEARCH-ONLY).** No Swap screen exists on Android (0 mentions). The pattern is the research swap anatomy: two stacked amount cards with a flip arrow, a searchable bottom-sheet token selector with per-token balances, quotes before confirm, slippage and price-impact warnings. — §9.1. Evidence: deep §1.4, #21; T11 (Buy/Sell) and the web Swap template §5.
5. **Price alerts (RESEARCH-ONLY).** The web has a price-alerts screen (the owner's named 24th UX point); Android has none. The pattern is a bell entry on Asset Detail, an alert list with price/percent triggers, and a foreground notification on trigger. — §9.2. Evidence: T14; web §2.3.
6. **Address book, name-first (RESEARCH-ONLY).** Android has no address book (0 mentions). The pattern is saved names first in the recipient field, recents below, "Save this address" offered after a send — the store is the same shape as the web's `wallet/address-book.ts`. — §9.3. Evidence: M#34; T13.
7. **Pinned tabs on Asset Detail (Holdings / History / About).** Android Asset Detail is one long scroll (header → balance → actions → derivation → history note). The Trust pattern pins `Holdings \| History \| About` below the balance so no section needs endless scrolling. — §3.3. Evidence: deep #6; Trust coin detail.
8. **Themes — implemented: Light/Dark/Night (starter-era gap).** The starter was dark-only (a single `darkColorScheme`, no theme setting, no light theme); the current full wallet has Light/Dark/Night themes. The starter-era pattern was a theme setting (System / Dark / Light) with the light scheme derived from the same Bawa tokens, both themes passing 4.5:1. — §8.2. Evidence: T24; deep §3.
9. **NFTs (RESEARCH-ONLY).** No NFT screen exists on Android (0 mentions). The pattern is Phantom's NFT management: multi-chain collections, hide/show visibility controls for spam, integrated marketplaces. — §9.4. Evidence: deep §1.9; T10.
10. **Staking / Earn (RESEARCH-ONLY).** No staking exists on Android. The pattern is the earning estimator as the hero element, risks beside rewards, Earn as a first-class destination. — §9.5. Evidence: deep #20, §1.8; T9.
11. **Buy / Sell on-ramp (RESEARCH-ONLY).** No Buy/Sell exists on Android. The pattern is the provider picker with fee transparency, the on-ramp in under a minute, and the buy action surfaced on the empty-wallet and zero-holding states. — §9.6. Evidence: T11; M#26.
12. **Guided first action for the empty wallet + intent question.** The Portfolio empty state already has an Import CTA; the gap is the guided first action (default Receive) and the intent question ("What do you want to do first?") on Welcome. — §1.3, §2.4. Evidence: deep #23; M#12, M#36.
13. **Gas history view + CSV export on Activity.** Android keeps the four statuses but has no gas-history view and no export. — §6.3. Evidence: deep #19; M#38.
14. **Hide assets under $1 + scam-token hidden section.** Android has hide-balances (eye) but no dust toggle and no hidden-tokens section. — §2.3. Evidence: deep #12; T12.
15. **One row per token across networks (Uniswap grouping).** Android lists one row per chain (BTC / ETH / TRX), not one row per token. The pattern groups the same token across chains into one row with per-network balances one tap away. — §2.3, §3.3. Evidence: deep #5; web §1.3.
16. **Connect wallet and dApp signing (RESEARCH-ONLY).** Android has no dApp connect (no WalletConnect, no signing requests). The pattern is connect as a task (why + what the signature does), network before signature, signing without hex terror. — §9.7. Evidence: deep #25; T16; M#25.

---

## 1. Welcome / Onboarding

### 1.1 The job it does

Tell the user, in one screen, what this app is and what it is not — a watch-only wallet that shows extended public keys and never holds secrets — then get them to the one next action: create a wallet with the repo tools, or import an xpub. Two jobs only: **understand the watch-only boundary** and **start**. Everything on this screen serves one of those two jobs. The chain strip is visible before any vault exists (the supported chains are named up front, and TON is named as not supported — never hidden).

### 1.2 Layout

- **Frame:** single column, 20dp side padding, vertical scroll, 16dp gaps between blocks. No tab bar, no bottom action row on this screen. System back exits the app from Welcome (root screen, empty stack).
- **Order, top to bottom:**
  1. **Header row:** "Bawa Wallet" (headlineMedium, weight 1) + MainnetBadge at the right end. The badge is the network truth on every screen that names a network: green "Mainnet" pill, 11sp bold, 6dp radius, 15% alpha background (`Components.kt`, `MainnetBadge`).
  2. **Chain strip:** 3 chain avatars (BTC, ETH, TRX, 32dp circles, chain-brand tints) + one line of 13sp muted text: "Bitcoin, Ethereum, TRON. TON is not supported by this starter." The strip's first appearance is here, before any wallet exists — chains are visible before a vault exists (Lane C §8).
  3. **Boundary line:** one plain sentence, 16sp: "A watch-only wallet — it shows extended public keys and never holds secrets." This is the single most important sentence on the screen; it is not a subtitle and it is not in muted text.
  4. **"How it works" (titleMedium) + 4 numbered lines, one sentence each:** "1. Create a wallet with the repo tools." / "2. Write down the 24 words, offline, on paper." / "3. Import only its extended public key here." / "4. See your watch-only wallets — no secrets on this device." The numbering carries information (the sequence is real), not decoration.
  5. **Primary action:** "Create a wallet" (PrimaryButton — filled, PrimarySolid #6258D9, white 15sp bold text, 50dp high, 12dp radius, full-width).
  6. **Secondary action:** "Import a watch-only wallet" (OutlineActionButton — outlined, 50dp high, primary-coloured 15sp bold text, full-width).
  7. **Imported wallets (only when non-empty):** "Imported wallets" (titleMedium) + one line per wallet ("Bitcoin — My savings" or "Unlabelled wallet") + "Open portfolio" (OutlineActionButton).
  8. **"More" (titleMedium) + 3 chevron rows:** Networks / Manage wallets / Security. Each row is a full-width tap target (12dp vertical padding), label 16sp semibold left, "›" muted right. One job per row, like a settings list — not three full-width buttons.
  9. **Footnote:** "Mainnet networks come from the registry; balances load in the portfolio." (plain `Text()` with default style — no muted colour, no 13sp.)

### 1.3 Components

| Component | Spec |
|---|---|
| Header + MainnetBadge | "Bawa Wallet" headlineMedium + green Mainnet pill (11sp bold). The badge is the network truth; it appears on Welcome and Portfolio, and the orange TestnetBadge (same shape, #FF9800) appears only on testnet rows in Networks. |
| Chain strip | 3 avatars 32dp (ChainAvatar: tinted circle, chain initial, white 14sp bold) + 13sp muted line naming all three chains and TON's non-support. Never show a chain's mark for a chain the app does not support. |
| Boundary line | One plain sentence, 16sp, normal weight: "A watch-only wallet — it shows extended public keys and never holds secrets." No jargon, no "watch-only" without its meaning. |
| How-it-works steps | 4 numbered lines, one sentence each. The sequence is real (create → write down → import xpub → see wallets), so the numbers stay. |
| PrimaryButton | Filled, PrimarySolid #6258D9, white 15sp bold, 50dp high, 12dp radius, full-width. Disabled state: grey container (`Color.Gray`). One primary action per screen, never two competing filled buttons. |
| OutlineActionButton | Outlined, 50dp high, 12dp radius, primary-coloured 15sp bold text, full-width. The secondary action. |
| Chevron rows ("More") | Full-width tap target, 12dp vertical padding, label 16sp semibold, "›" muted right. `role = Button` for TalkBack. |
| Create — risk check (Step 0) | "Step 1 of 2 — Before you create a wallet" (titleSmall) + a Card: "Your recovery phrase is shown once" (titleMedium) + 4 bullets: the 24 words are shown once and never stored online; anyone with the words controls the wallet; this app never shows, stores or asks for the words; no address exists to receive on until the wallet is created and backed up. PrimaryButton: "I understand — continue". The risk is stated BEFORE any phrase or instruction appears (Rabby risk-check pattern, deep §1.7). |
| Create — instructions (Step 1) | "Step 2 of 2 — Create with the repo tools" (titleSmall) + plain text: "This starter cannot create a wallet on-device — there is no vault design yet, so no mnemonic is ever generated or shown here." + the command `python3 tools/make_wallet.py` + "The wrapper verifies the encrypted backup independently; do not run the generator directly." + "Follow the on-screen steps and keep the printed 24 words offline." + PrimaryButton "I have created a wallet — import its public key". The screen is a handoff to the repo tools, not a wallet-creation flow — it must never look like one. |
| Import — chain chips | 3 chips (BTC / ETH / TRX), equal weight, 8dp gaps. Selected chain is a filled Button; unselected are OutlinedButtons. Selecting a chain clears any validation/success message. One active chain, shared with Send, Transactions and Import. |
| Import — xpub field | OutlinedTextField, single line, label "Extended public key (xpub)", `isError` when a validation message exists. Above it, the boundary warning in plain text: "Only extended PUBLIC keys are accepted. Private extended keys (xprv/zprv) are rejected. Never paste a mnemonic, seed or private key here." |
| Import — label field | OutlinedTextField, single line, label "Label (optional, max 40 characters)". |
| Import — replace warning | When a wallet already exists for the selected chain, a red line: "A wallet is already imported for Bitcoin — adding another replaces it and clears its live data." (error colour). |
| Import — Add button | Full-width Button "Add". On success: fields clear, success message in primary colour ("Watch-only wallet added for Bitcoin."), live data refreshes for the replaced chain. On failure: validation message in error colour, fields kept. |
| Import — imported list | "Imported wallets" (titleMedium) + one Card per wallet: chain + label (titleSmall) + truncated xpub (`first 12 … last 8`). The full xpub is never displayed — it derives every address in the wallet. Short inputs show first 4 + "…" only. |
| Mnemonic backup | ScreenHeader "Mnemonic backup" + plain text: "This starter holds no mnemonic, so there is nothing to back up here." + "The 24 words printed by the repo tools are the only backup. Write them on paper, store them offline, and never photograph them or paste them into any app or website." + "For recovery, use tools/decrypt_seed.py with the seed bundle." + a Card "Guidance — not verified by this app": words written on paper / stored offline in two places / never shared / bundle file kept. The screen is guidance, not a backup flow — it must never show words. |

### 1.4 States

- **Loading:** none on Welcome (no data loads). Import validates synchronously on Add; the Add button does not show a spinner without words.
- **Empty (no wallets):** the imported-wallets section is absent entirely (not an empty card). "Open portfolio" does not appear until at least one wallet is imported.
- **Error — invalid xpub:** validation message in error colour under the Add button; the xpub field shows its error state (`isError`); the typed text is kept, never cleared. The message names the problem in plain words (the validator's message), not a code.
- **Error — private key pasted:** the xprv/zprv rejection is a validation failure with the same treatment: plain message, field kept, Add stays usable after correction. Never accept and silently ignore a private key.
- **Locked:** Welcome does not show lock state (no wallets are displayed in a way that needs hiding here — the imported list shows labels and truncated xpubs only, and the lock lives on Portfolio/Management). If a future Welcome shows balances, it must hide them while locked (DA-152 rule).
- **Success:** the success message is one line in primary colour, directly under the Add button. It is not a toast that vanishes; it stays until the next edit.

### 1.5 Copy rules (Welcome / Onboarding)

- en-GB throughout; one term consistently: the action is **Import** for xpubs (not "Add wallet" on the screen title — the title is "Import a watch-only wallet"), **Create** only for the repo-tools handoff (never "Create on this device").
- Name the job before the term: "Only extended PUBLIC keys are accepted" before "xpub". "A watch-only wallet — it shows extended public keys and never holds secrets" before any feature name.
- State the consequence plainly: "Anyone with the words controls the wallet." "Adding another replaces it and clears its live data." Never soften a destructive action.
- Never jargon without its consequence: "extended public key" is always followed by what it can and cannot do ("shows your wallets, cannot spend").
- Short: labels ≤ 3 words where possible. "Create a wallet", "Import wallet", "Open portfolio". "How it works", not "Getting started with Bawa Wallet".
- No seed-phrase words anywhere in the app: no word grid, no word input, no word display. The forbidden set (ANDROID-GUIDE §H) stays out of the UI entirely.

### 1.6 Has-vs-missing — Welcome / Onboarding

Verified by reading the Android source on the build VM, main `6be33eb9`. Line numbers are from that read.

| Pattern | Status | Evidence in Android source |
|---|---|---|
| Welcome screen with chain strip + boundary line + 4 steps | HAS | `WelcomeScreens.kt` `WelcomeScreen` — "Bawa Wallet" + MainnetBadge, chain avatars, boundary line, 4 steps |
| Create with risk-check first step, then repo-tools handoff | HAS | `WelcomeScreens.kt` `CreateWalletScreen` — step 0 risk check, step 1 `python3 tools/make_wallet.py` |
| Import xpub with chain chips, label, validation, replace warning | HAS | `WelcomeScreens.kt` `ImportWalletScreen` — chips, xpub + label fields, replace warning, Add |
| xpub truncation (first 12 … last 8) everywhere shown | HAS | `ManagementScreens.kt` `truncateXpubForDisplay` (other screens use inline `take(12)…takeLast(8)`) — full xpub never displayed |
| Mnemonic backup as guidance-only screen | HAS | `WelcomeScreens.kt` `MnemonicBackupScreen` — "no mnemonic to back up here" + guidance card |
| MainnetBadge on Welcome + Portfolio | HAS | `Components.kt` `MainnetBadge` — green #43A047, 11sp bold |
| PrimaryButton / OutlineActionButton (50dp, 12dp radius) | HAS | `Components.kt` — PrimaryButton filled PrimarySolid, OutlineActionButton outlined |
| Chevron rows for secondary destinations ("More") | HAS | `WelcomeScreens.kt` `SecondaryRow` — Networks / Manage wallets / Security |
| Guided first action for the empty wallet (default Receive) | **MISSING** | No intent question, no guided first action; Portfolio empty state has only an Import CTA |
| Intent question ("What do you want to do first?") | **MISSING** | No intent question on Welcome |
| Tap-to-verify word grid / seed-phrase backup flow | MISSING (by design — forbidden) | The app holds no mnemonic; no word grid exists and none must be added (ANDROID-GUIDE §H forbidden set) |
| Biometric / passkey onboarding | **MISSING** (research-only) | 0 mentions of biometric in the UI code; see §8.4 |
| Email / passkey-first onboarding (Phantom, Coinbase) | **MISSING** (research-only) | Bawa is a seed-phrase wallet; the pattern to take is deferral + guided first action, not removing the seed (deep §1.7) |

### 1.7 Evidence — Welcome / Onboarding

| Wallet / pattern | Claim it supports | Screenshot |
|---|---|---|
| Dribbble seed-phrase onboarding flow — verify-by-tapping-words as a word-tap grid | The word-tap grid pattern (web §8.3) — cited here to record it was checked and is NOT the Android pattern (the app holds no mnemonic) | `~/workspace/bawa-wallet-ui-research/deep/data/screens/onboarding/dribbble-seed-phrase-onboarding-flow-app-design-c-onb-design.png` |
| OKX create-wallet flow (pageflows) — short, visual, few steps | §1.2 ordering: few steps, visual, one action per screen | deep REPORT §1.7 (text evidence; pageflows not in the screenshot set) |
| MetaMask onboarding copy — vault/decryptor docs show users arrive at recovery confused; name the recovery path consistently | §1.5 copy rule: name the recovery path ("Secret Recovery Phrase") consistently everywhere | deep REPORT §1.7; M#24 |
| Phantom / Coinbase Wallet — onboarding is email/passkey-first with seed as fallback | §1.6 gap: the deferral + guided-first-action pattern, not seed removal | deep REPORT §1.7; deep §4 (passkey 843 mentions) |
| Medium #36 (seed phrase anxiety) — seed phrase is the highest-anxiety, highest-dropout point; 40-second benchmark | §1.3 risk-check placement: state the risk before any phrase appears | `~/workspace/bawa-wallet-ui-research/deep/medium-text-recovery.md` §36 |
| Medium #12 (time-to-first-action drives retention) | §0 item 12: guided first action closes the activation gap | `~/workspace/bawa-wallet-ui-research/deep/medium-text-recovery.md` §12 |

---

---

## 2. Portfolio / Home

### 2.1 The job it does

Answer "how much do I have" in under a second, then get the user to the one next action. Two dominant jobs only (Medium #1, Coinbase redesign): **check how assets performed** and **see the wallets**. Everything on this screen serves one of those two jobs; anything else is a link away, not a widget on the page. Rule from the research: "one number, one action" (deep REPORT §1.7, pattern #23). A fresh wallet must never sit at an unpriced total with nothing to do — and an unavailable total must never read as $0.00.

### 2.2 Layout

- **Frame:** single scrolling column, 16dp side padding, 16dp gaps, **96dp bottom padding** so the last row is never hidden under the fixed bottom action row. No tab bar. System back exits the app from Portfolio (root screen, empty stack).
- **Order, top to bottom:**
  1. **Header row:** "Portfolio" (headlineMedium) left; MainnetBadge + Lock icon button (IconButton, "Lock app", onSurfaceVariant tint) right. The lock is the app-lock entry point.
  2. **Hero Card (full-width, 16dp padding, 8dp gaps):** "Portfolio balance" (titleSmall) left + hide-balance eye (IconButton, Visibility / VisibilityOff, contentDescription "Hide balance" / "Show balance") right. Total: headlineMedium bold — the fiat total, tabular numerals. Under it, a freshness row: "Last refresh: HH:mm" (bodySmall, muted, weight 1) + Refresh OutlinedButton ("Refresh" / "Refreshing…" while refreshing, disabled while refreshing). When unpriced holdings exist, the freshness line appends "· N holding(s) without a price." The total is the sum of priced holdings only.
  3. **Popular chains strip:** "Popular chains" (titleMedium) left + "All networks ›" (bodySmall, primary colour, tappable → Networks) right. Then a horizontally scrolling row of chain cards (8dp gaps; only the TON card is 160dp wide — the BTC/ETH/TRX cards size to content): chain logo 32dp + chain name (titleSmall bold) + state line ("Imported" / "Locked" / "Not imported") + value line (fiat value, unit price, or "Balance unavailable"). Chains in Bawa's canonical order: BTC, ETH, TRX. Then a TON card (same shape): "TON" / "Not supported" / "Balance unavailable". TON is shown, not hidden, so the strip never pretends the set is larger than it is.
  4. **"Assets" (titleMedium) + asset rows:** one row per chain (BTC / ETH / TRX), each a full-width tap target opening Asset Detail. Row: 42dp logo-or-disc left, name 14sp semibold + network 12sp muted stacked, amount 14sp semibold + fiat 12sp muted right-aligned, divider from 74dp. "TON is not supported by this starter (generation-only in the repo)." as a line under the list.
  5. **Live-data footnote:** either a Card ("Balances are unavailable — no provider is selected. This starter validates extended public keys only; it does not derive addresses, fetch balances, prices or history on-device.") when live data is unavailable, or one muted line ("Live balances, prices and history load from public sources (read-only). No keys leave this device.") when it is.
  6. **Fixed bottom action row (pinned, never scrolling away):** Send (filled tonal, PrimarySolid, white text, ArrowUpward icon) / Receive (filled tonal, PrimarySolid, ArrowDownward icon) / Activity (outlined, ReceiptLong icon). Each 48dp high, 12dp radius, equal weight, 8dp gaps, 16dp horizontal + 12dp vertical padding, navigationBarsPadding for the gesture bar. Disabled while locked (lock takes precedence over cached values).
- **What is NOT on Portfolio:** no watchlist widget, no market-news feed, no promo cards, no Swap button (Swap does not exist on Android), no Buy/Sell buttons. No second column, no sidebar.

### 2.3 Components

| Component | Spec |
|---|---|
| Hero total | headlineMedium bold, tabular numerals. Never a wrong "$0.00" while loading — cached last-good figure is not used here; the total is "Unavailable" while nothing is priced, "Loading…" while refreshing, "••••••" when hidden, "—" when no wallet is imported. The total is the sum of priced holdings only; unpriced holdings are counted in the freshness note, never folded into the total. |
| Freshness line | "Last refresh: HH:mm" (bodySmall, muted) + "· N holding(s) without a price." when unpriced holdings exist. Refresh is an OutlinedButton ("Refresh" / "Refreshing…"), disabled while refreshing. Tapping it re-runs live-data loading only. |
| Hide balances | Eye toggle beside the total (HAS — `PortfolioScreen`, `toggleHideBalances`). When on: only the hero total becomes "••••••" — asset-row fiat, Popular-chains-strip values and Asset Detail balances are not masked (`hideBalances` is read only in `PortfolioHero`). Token amounts stay visible, toggle contentDescription reads "Show balance". Persists per app (ViewModel state). |
| Popular chains strip | Horizontally scrolling row, 12dp padding, 4dp gaps (only the TON card is 160dp wide; the BTC/ETH/TRX cards size to content): logo 32dp + name (titleSmall bold) + state line + value line (both bodySmall). Canonical order BTC, ETH, TRX; TON card last, always "Not supported" / "Balance unavailable". "All networks ›" opens the Networks directory. Each card is a shortcut to its asset detail — never a mode switch, never value-sorted. |
| Asset row | 42dp logo-or-disc (bundled WebP logo, letter disc on chain tint when missing — never a wrong chain's mark), name 14sp semibold + network 12sp muted left, amount 14sp semibold + fiat 12sp muted right, divider from 74dp. One row per chain (not per token). Full-width tap target, `role = Button`. |
| Fixed bottom action row | Send / Receive (filled tonal, PrimarySolid, white 14sp semibold, 18dp icons) / Activity (outlined, 14sp semibold). 48dp high, 12dp radius, equal weight. Pinned above the navigation bar (`navigationBarsPadding`). Content gets 96dp bottom padding so the last row is never hidden under it. Disabled while locked. This is the Rabby Mobile bottomContainer pattern (#4) — the Android answer to the web's 5-action bottom nav, re-cut as 3 actions because Swap and Buy do not exist on Android. |
| Lock icon | IconButton in the header ("Lock app", Lock icon, onSurfaceVariant tint). Locks the app; the locked state hides wallets and disables the action row. |
| MainnetBadge | Green "Mainnet" pill (11sp bold, #43A047, 6dp radius, 15% alpha background). The network truth on Portfolio and Welcome. |
| Hide assets under $1 (NEW) | "Hide assets under $1" toggle, same row as Hide zero (when built). The Funding-screen pattern from the deep research; the direct clutter control for 87 chains. Default off. When on, hidden rows collapse into one line: "12 assets under $1 hidden — Show". **MISSING on Android today.** |
| One row per token across networks (NEW — highest-value gap) | Uniswap grouping: the same token held on several chains is ONE row with a combined fiat value; per-network balances one tap away (Asset Detail ungroups it on demand). This replaces Android's current per-chain rows. The row shows a small chain-count badge ("3 networks") when grouped. **MISSING on Android today.** |
| P&L (NEW) | Per-token realised / unrealised / total return + average cost; wallet-level total P&L next to the 24h change in the hero. Cost basis from swap history; transferred-in tokens use price at receipt (Uniswap rule, pattern #7). If cost basis is unknown, show "Cost basis unavailable" — never invent a cost. **MISSING on Android today.** |
| Top 5 / watchlist (NEW, small) | Portfolio shows the top 5 owned assets by fiat value; anything beyond that lives under "Assets". A watched (non-owned) token can be pinned and shows price + 24h change with a "Watching" label and no amount. No separate watchlist screen. **MISSING on Android today.** |

### 2.4 States

- **Loading:** balances and prices load when the screen appears and whenever imported wallets change. While refreshing, the total reads "Loading…" and each row reads "Loading…" — skeleton-free text states, not spinners without words. The hero never shows a wrong $0.00.
- **Empty (no wallets):** hero shows "—" (showTotal false), the chains strip still renders, then one line: "No wallets yet — import an extended public key to see your watch-only wallets." + a Button "Import wallet" → Import screen. The guided first action (default Receive) is the gap — see §0 item 12.
- **Locked:** "Locked — wallets are hidden until you unlock." + Button "Unlock". The action row is disabled. Lock takes precedence over cached values — on Portfolio, a locked screen never shows stale balances.
- **Error / failure — honest states (no $0.00):** balance unavailable → "Balance unavailable" (+ reason where the provider gives one); price unavailable → "Price unavailable" (or "1 ETH = $…" when only the price is known); not imported → "Not imported"; chain with neither balance nor price → "Balance unavailable". A failed chain never blocks the whole screen: the hero total renders from the chains that loaded, and the freshness line counts the unpriced holdings.
- **Partial failure:** if one chain's balances fail, the hero total still renders from the chains that loaded, with the unpriced count in the freshness line. Never block the whole screen on one chain.
- **Live unavailable:** when no provider is selected, the Card states plainly that the starter validates extended public keys only and does not fetch balances, prices or history on-device.

### 2.5 Copy rules (Portfolio)

- en-GB throughout: fiat first (`$12.40`), token second.
- One term consistently: the screen is **Portfolio** (not Home / Dashboard / Overview on this screen); the list is **Assets**; the action is **Send** (not Transfer), **Receive**, **Activity** (not History on this row).
- Short: labels ≤ 3 words. "Portfolio balance", not "Total portfolio balance across all wallets". "Popular chains", not "Most popular blockchain networks".
- Name the job before the term: "Import a wallet to see your portfolio", not "Empty state". "Last refresh: 14:32", not "Stale".
- Never colour-alone for gain/loss: sign + arrow + words every time (24h change is rendered by `formatChange24h` with sign).
- Numbers: tabular numerals everywhere a value can tick; fiat with 2 decimals under $1m; token amounts max 4 significant decimals, then abbreviated.
- Honest-state copy is complete sentences, not codes: "Balance unavailable", "Price unavailable", "Not imported", "No wallets yet — import an extended public key to see your watch-only wallets."

### 2.6 Has-vs-missing — Portfolio / Home

Verified by reading the Android source on the build VM, main `6be33eb9`.

| Pattern | Status | Evidence in Android source |
|---|---|---|
| Hero total first, headlineMedium bold, hide-balance eye beside it | HAS | `PortfolioScreens.kt` `PortfolioHero` — total + eye + freshness + Refresh |
| Freshness line + Refresh button | HAS | `PortfolioScreens.kt` — "Last refresh: HH:mm" + unpriced count + Refresh OutlinedButton |
| Popular chains strip (BTC/ETH/TRX + TON not-supported card) | HAS | `PortfolioScreens.kt` `PopularChainsStrip` — TON card 160dp only (BTC/ETH/TRX cards size to content), "All networks ›", TON card |
| Asset list, one row per chain, tap → Asset Detail | HAS | `PortfolioScreens.kt` — `portfolioChains` rows, `AssetRow`, `openAssetDetail` |
| Fixed bottom action row (Send / Receive / Activity), 96dp content padding | HAS | `Components.kt` `FixedBottomActionBar` — 48dp, PrimarySolid, navigationBarsPadding |
| Hide balances (eye) | HAS | `PortfolioScreens.kt` + `WalletViewModel.kt:690` `toggleHideBalances` |
| Lock icon in header + locked state hiding wallets | HAS | `PortfolioScreens.kt` — Lock IconButton, locked branch, "Unlock" button |
| Honest states (Balance unavailable / Price unavailable / Loading… / Not imported) | HAS | `PortfolioScreens.kt` `assetRowValues` — never $0.00 |
| Live-data footnote (read-only, no keys leave the device) | HAS | `PortfolioScreens.kt` — "Live balances, prices and history load from public sources (read-only)" |
| MainnetBadge in header | HAS | `PortfolioScreens.kt` + `Components.kt` `MainnetBadge` |
| Empty state with Import CTA | HAS | `PortfolioScreens.kt` — "No wallets yet — import an extended public key…" + "Import wallet" |
| One row per token across networks (Uniswap grouping) | **MISSING** | One row per chain; no grouping in `PortfolioScreen` |
| P&L per token + wallet total, average cost | **MISSING** | No P&L / profit / average-cost in `PortfolioScreens.kt` |
| Hide assets under $1 | **MISSING** | No dust / small-balance toggle in the Android UI |
| Top 5 owned assets + watchlist on Portfolio | **MISSING** | No watchlist / top-5 in `PortfolioScreen` |
| Swap / Buy / Sell in the action row | **MISSING** (research-only) | 0 mentions of swap / buy / sell in the Android UI code; see §9 |
| 24h change as quiet 13sp text | HAS (partial) | `formatChange24h` exists (`LiveDataFormatting.kt`); the hero does not render a 24h change line — the price line on Asset Detail does |

### 2.7 Evidence — Portfolio / Home

| Wallet / pattern | Claim it supports | Screenshot |
|---|---|---|
| MetaMask Portfolio — `All accounts $12,027.00` + `+$2.24 (3.2%)`, Top Gains / Top Losses tabs, account switcher with ENS names | Hero total + delta, account identity signals | `~/workspace/bawa-wallet-ui-research/deep/data/screens/portfolio/metamask-metamask-portfolio-pf-metamask.png` |
| Coinbase iOS home — `Your balance SGD 129.22` + sparkline, 5 circular quick actions, Watchlist rows with sparkline + `↘ 5.96%` | Mobile hero + quick-action row + watchlist rows with quiet delta | `~/workspace/bawa-wallet-ui-research/deep/data/screens/portfolio/coinbase-coinbase-ios-home-pf-mobbin.png` |
| Phantom home (Mobbin) — dark theme, account switcher over a very large fiat total, "Cash" row, "Tokens" section, top tabs Home / Trade / Predict / Explore, search + purple "+" FAB | Dark-first mobile home; FAB as the primary-action pattern (Android uses a fixed row instead — same job, different chrome) | deep REPORT §1.1 (Mobbin screen, verified visually; `data/galleries/`) |
| Trust Wallet mobile — 4.5★ / 2.59M reviews / 50M+ downloads; the largest mobile screenshot set in the programme | Mobile home as the reference implementation for the fixed action row | `~/workspace/bawa-wallet-ui-research/deep/data/mobile/trust-wallet/app-store.png` (store listing; 27 PNGs in `data/mobile/trust-wallet/`, 81 entries total) |
| DeBank — portfolio as control room: total + sparkline, chain grid with % share, `Unfold 11 chains`, `Data updated 2 secs ago` | Chain-share strip, freshness line (the desktop pattern the Android strip re-cuts as horizontal cards) | `~/workspace/bawa-wallet-ui-research/deep/data/web/debank/profile-0x000204ac367975e5309b8402bcafae12b0180000.png` |
| Medium #1 (Coinbase redesign) — five pages for two jobs; Dashboard shows only the top 5 owned assets or watchlist | §2.1 two-jobs rule, top-5 rule | `~/workspace/bawa-wallet-ui-research/deep/medium-text-recovery.md` §1 |
| Medium #35 (wallet concept) — compact view won: main balance first, rest as scrollable list | §2.2 layout: hero first, list below, no second column | `~/workspace/bawa-wallet-ui-research/deep/medium-text-recovery.md` §35 |

---

## 3. Asset Detail

### 3.1 The job it does

Answer three questions in order: **what is this chain worth, what do I hold, and what can I do with it** — without scrolling through everything to reach the actions. Balance first, actions fixed, derivation and history after (MetaMask asset-page order). The detail screen is also where the user verifies the deposit address before accepting funds — the address must be checked against the wallet that owns the key, and the screen says so in plain words.

### 3.2 Layout

- **Frame:** single scrolling column, 16dp side padding, 16dp gaps, **96dp bottom padding** (the sticky action row). No tab bar.
- **Order, top to bottom:**
  1. **ScreenHeader:** back chevron (34dp circular button, 1dp outline border, 18dp chevron) + chain name (16sp bold) + divider below. System back does the same as the chevron.
  2. **Deposit address block:** "Deposit address" (titleSmall) + the full address (body, wrapped — the address is never truncated here) + "Path: m/44'/60'/0'/0/0" (bodySmall, muted). When derivation failed: "Address unavailable" (titleSmall) + the reason (bodySmall, muted). When still deriving: "Deriving address…" (titleSmall). The path shown is version-aware for BTC (xpub → m/44', ypub → m/49', zpub → m/84') and the policy template otherwise; TON shows "TON has no derivation path — single deposit address only."
  3. **Balance block:** amount + symbol (headlineSmall, e.g. "0.42 ETH") + "≈ $1,284.20" (bodySmall, muted). When unavailable: "Balance unavailable" (headlineSmall) + the reason (bodySmall, muted). When loading: "Loading…" (headlineSmall).
  4. **Price line:** "Price: $3,058.12 (+2.4%)" (bodySmall) + "Source: CoinGecko" (bodySmall, muted). When unavailable: "Price unavailable — {reason}" (bodySmall, muted). When loading: "Loading price…" (bodySmall, muted).
  5. **Extended public key:** "Extended public key: {first 12}…{last 8}" — truncated, never full.
  6. **Tokens (only when the chain has curated tokens):** "Tokens" (titleSmall) + one Card per token: TokenLogo 36dp + symbol + name (titleSmall bold) + balance line (bodySmall) + price line (bodySmall, muted, with source). Token rows carry the same honest states as the chain row (Balance unavailable / Price unavailable / Loading…).
  7. **Derivation path template:** "Derivation path template (index 0 example)" (titleSmall) + the path. For TON, the no-path text instead.
  8. **Address-verification note:** when the address was derived on-device: "The deposit address above was derived on-device from your extended public key (index 0). Verify it matches the address your wallet shows before accepting funds." (bodySmall, muted). When derivation failed, a Card: "Addresses are not derived on-device — {reason}. Derive the address with the repo tools (echo \"<xpub>\" | node tools/hdwallet-gen/derive.js <chain> <index>) and compare it with the address your wallet shows."
  9. **Recent transactions:** "Recent transactions" (titleSmall) + up to 10 cards: hash truncated (first 12 … last 8, titleSmall) + "Status: {pending|included|confirmed|failed}" (bodySmall). Tap opens Transaction Detail. When more than 10: "Showing 10 of N." (bodySmall, muted). When empty: "No transactions for this address." When unavailable: the reason. When loading: "Loading…".
  10. **Sticky action row (DetailActionBar, pinned bottom):** Send / Receive (filled tonal, PrimarySolid, 48dp, 12dp radius, equal weight), disabled while locked. The two actions stay reachable without scrolling back to the top (MetaMask asset-sticky-actions pattern, #4).
- **What is NOT on Asset Detail:** no chart (Android has no price chart — the web's 280–360px chart does not exist here), no pinned tabs, no Buy/Sell buttons, no price-alert bell. The price is one line, not a chart.

### 3.3 Components

| Component | Spec |
|---|---|
| ScreenHeader | 34dp circular back button (1dp outline, 18dp chevron, contentDescription "Back") + 16sp bold title + HorizontalDivider. Same header on every sub-screen. |
| Deposit address | Full address, wrapped, never truncated on this screen (the user must verify it). Path line under it (bodySmall, muted). Derivation failure shows the reason + the repo-tools fallback command. |
| Balance + price | Amount headlineSmall + "≈ $…" bodySmall muted; price line "Price: $… (+x%)" + "Source: …" bodySmall muted. Source is always named — a price without a source is not shown. |
| Truncated xpub | First 12 … last 8, always. The full xpub is never displayed. |
| Token rows | Card per token: TokenLogo 36dp (bundled logo, letter disc fallback) + symbol — name (titleSmall bold) + balance + price-with-source (bodySmall). Same honest states as the chain row. |
| Derivation path template | "Derivation path template (index 0 example)" + the path. BTC is version-aware (xpub/ypub/zpub → m/44'/m/49'/m/84'). TON shows the no-path text. The policy is fixed — no alternative paths, no fallback derivations (ANDROID-GUIDE §H). |
| Address-verification note | One plain sentence telling the user to verify the address against the wallet that owns the key, before accepting funds. When derivation failed, the Card names the repo-tools command that derives it. |
| Recent transactions (top 10) | Cards: truncated hash (titleSmall) + "Status: {name}" (bodySmall). Statuses stay distinct — pending, included, confirmed, failed are never merged. "Showing 10 of N." when truncated. Tap → Transaction Detail. |
| DetailActionBar | Send / Receive, filled tonal PrimarySolid, white 14sp semibold, 18dp icons, 48dp high, 12dp radius, equal weight, navigationBarsPadding. Pinned bottom; content gets 96dp padding. Disabled while locked. |
| Pinned tabs (NEW) | `Holdings \| History \| About`, pinned below the balance, 48dp tall, active tab underlined in the accent colour. **Holdings:** per-network balances + the balance card. **History:** this chain's transactions only, human-readable sentences. **About:** contract, links, market stats. This is the Trust pattern (#6) and the web's §2.3 gap — Android Asset Detail is one long scroll today; the tabs are the structural fix. **MISSING on Android today.** |
| Chart (NEW, research-only shape) | A price chart (line + range switcher `1H 24H 7D 1M 1Y All`) above the balance, 280dp tall, full-width. Android has no chart library wired and no chart data path — this is a research pattern (Trust / Phantom chart cards), not a component that exists. **MISSING on Android today.** |
| Price-alert bell (NEW, research-only) | Bell icon in the header opening the price-alerts screen; filled state when an alert exists for this token. See §9.2. **MISSING on Android today.** |

### 3.4 States

- **Loading:** balance "Loading…", price "Loading price…", address "Deriving address…", history "Loading…". Each section loads independently; one section's loading never blanks the others.
- **Empty:** no wallet for this chain → "No wallet imported for this chain" + Button "Import wallet" (selects the chain, opens Import). No tokens on this chain → the Tokens section is absent (not an empty card). No transactions → "No transactions for this address."
- **Error / failure:** balance unavailable → "Balance unavailable" + reason; price unavailable → "Price unavailable — {reason}"; address unavailable → "Address unavailable" + reason + repo-tools fallback Card; history unavailable → the reason as plain text. Unknown chain → "Unknown chain" (headlineSmall) + "Back" button.
- **Locked:** the action row is disabled; balances, addresses, price, truncated xpub, token balances and history remain visible while locked — the lock does not hide them. `lock()` only sets `_locked` and the per-chain `UiState` to Locked; it does not clear `_addresses`, `_balances`, `_history`, `_prices` or `_wallets`. Unlike Portfolio, which replaces its content with a locked message, Asset Detail keeps showing the cached data (a gap against guide H.7).
- **Stale:** when the price is older than the threshold, the price line reads the age in plain words ("Price from 4 min ago") — never a bare asterisk, never stale data presented as live. (Pattern; the Android price line does not yet render staleness — see §3.6.)

### 3.5 Copy rules (Asset Detail)

- en-GB; fiat first, token second; fees in fiat first where they appear.
- One term consistently: **Deposit address** (not "receiving address" in one place and "wallet address" in another); **Derivation path template** for the path line; **Recent transactions** for the history section.
- Name the job before the term: "Verify it matches the address your wallet shows before accepting funds" — the verification instruction comes before the address is used, not after.
- State the consequence plainly: "The deposit address above was derived on-device from your extended public key (index 0)." The derivation source is stated, so the user knows what to trust.
- Never invent a price, a balance, or a chart. "Balance unavailable", "Price unavailable", "Address unavailable" are complete, honest sentences — use them.
- Short: section labels one or two words. "Deposit address", "Tokens", "Recent transactions".

### 3.6 Has-vs-missing — Asset Detail

Verified by reading the Android source on the build VM, main `6be33eb9`.

| Pattern | Status | Evidence in Android source |
|---|---|---|
| Header → balance → sticky actions → derivation → history order | HAS | `PortfolioScreens.kt` `AssetDetailScreen` — balance first, DetailActionBar pinned, derivation + history after |
| Full deposit address + derivation path, version-aware for BTC | HAS | `PortfolioScreens.kt` — `displayPathFor`, `DerivedAddressResult`, TON_NO_PATH_TEXT |
| Balance headlineSmall + "≈ $…" + price line with source | HAS | `PortfolioScreens.kt` — balance, price + `formatChange24h` + "Source: {source}" |
| Truncated xpub (first 12 … last 8) | HAS | `PortfolioScreens.kt` — `truncatedXpub` |
| Token rows with logo, balance, price + source | HAS | `PortfolioScreens.kt` — `chainTokens` cards, `TokenLogo` 36dp |
| Address-verification note + repo-tools fallback Card | HAS | `PortfolioScreens.kt` — derived-on-device note, fallback Card with derive command |
| Recent transactions top 10, statuses distinct, "Showing 10 of N" | HAS | `PortfolioScreens.kt` — `take(10)`, "Status: {name}", count line |
| DetailActionBar (Send / Receive) pinned bottom, 96dp padding | HAS | `Components.kt` `DetailActionBar` — 48dp, PrimarySolid, navigationBarsPadding |
| Pinned tabs Holdings / History / About | **MISSING** | No tabs in `AssetDetailScreen`; one long scroll |
| Price chart + range switcher | **MISSING** (research-only) | No chart in the Android app; no chart library wired |
| Price-alert bell in header | **MISSING** (research-only) | No bell, no alerts screen on Android |
| Buy / Sell in the action bar | **MISSING** (research-only) | 0 mentions of buy/sell in the Android UI code |
| P&L + average cost | **MISSING** | No P&L / average-cost in `AssetDetailScreen` |
| Stale-price line ("Price from 4 min ago") | **MISSING** | Price line has no staleness rendering |
| About section (contract, links, market stats) | **MISSING** | No About section; only the explorer link exists on Transaction Detail |

### 3.7 Evidence — Asset Detail

| Wallet / pattern | Claim it supports | Screenshot |
|---|---|---|
| Trust Wallet coin detail (UXSnaps) — transparent fee banner, gas as fuel-pump icon, price + change, chart with `1H 1D 1W 1M 1Y All`, tabs `Holdings / History / About` pinned below the chart, fixed bottom bar Send / Receive / Swap / Buy / Sell with Buy highlighted | Pinned tabs, fixed action bar, range set — the whole §3.2/§3.3 structure | `~/workspace/bawa-wallet-ui-research/deep/data/screens/token-detail/uxsnaps-trust-coin-details.png` |
| CoinGecko TWT price page — price + 24h change, 24h range bar, Market Cap / FDV / volume / supply block, contract with copy, Website / Whitepaper / Explorers links | About-section market stats, contract display | `~/workspace/bawa-wallet-ui-research/deep/data/screens/token-detail/trust-trust-wallet-price-twt-usd-live-price-ch-td-trust.png` |
| MetaMask Know Your Transaction — transaction score + summaries, "Stay protected from phishing, scams and malicious on-chain activities" | Plain-language transaction explanation on the detail surface | `~/workspace/bawa-wallet-ui-research/deep/data/screens/token-detail/metamask-know-your-transaction-on-the-metamask-sn-td-metamask.png` |
| Phantom asset price (Token Terminal) — dark chart card, `All time / Weekly` selectors, `Source: CoinGecko` | Chart-card treatment, sourcing line | `~/workspace/bawa-wallet-ui-research/deep/data/screens/token-detail/phantom-phantom-asset-price-chart-td-phantom.png` |
| Medium #38 (human-readable activity) — intent classification, address resolution, activity sentence, failed-tx gas note, approval translation | History-section sentences (§3.3 tabs, §6.3) | `~/workspace/bawa-wallet-ui-research/deep/medium-text-recovery.md` §38 |

---

---

## 4. Receive / QR

### 4.1 The job it does

Let someone pay this wallet: show them exactly where to send, on exactly which network, with no competing action. The QR screen is address + copy + share and nothing else competing (deep §1.3). Wrong-network receives are the top user error in this flow, so the network is the loudest thing on the screen after the QR itself. Android's Receive is a per-network address list (Phantom + OKX pattern): one row per network, each with its own key and path — instead of reaching each chain only via its asset page. The selected chain's detail sits below the list.

### 4.2 Layout

- **Frame:** single scrolling column, 16dp side padding, 16dp gaps. No tab bar. The scanner overlay covers the screen while open.
- **Order, top to bottom:**
  1. **ScreenHeader:** "Receive" + back chevron.
  2. **"Receive on a network" (titleMedium) + shared-chain note** (bodySmall, muted): "One active chain, shared with Send, Transactions and Import — tapping a row switches it everywhere." Tapping a row switches the active chain everywhere — the chain is a shared selection, not a per-screen choice.
  3. **Per-network cards (BTC / ETH / TRX):** each a full-width Card, tap target: ChainLogo 36dp + name (titleSmall bold) + xpub line ("Extended public key: {first 12}…{last 8}" or "Not imported") + derivation path line (both bodySmall) + "Selected" (bodySmall, Accent colour) on the active chain. Tapping a row selects that chain.
  4. **TON card:** same shape: "TON" (titleSmall bold) + "Not supported by this starter (generation-only in the repo)." (bodySmall). Shown, not hidden.
  5. **Selected chain name (titleMedium) + xpub line** ("Extended public key: {truncated}") for the selected chain.
  6. **Deposit address + QR:** the full address (body, wrapped) + "Path: {path}" (bodySmall, muted) + `QrCodeImage` 200dp (16dp radius, 1dp outline border, error-correction level M, encoded off the UI thread) + the verification line: "Only share this address after verifying it matches the address your wallet shows." (bodySmall, muted). When derivation failed: "No deposit address is shown here — {reason}" + "Only share an address derived by the repo tools to receive funds." When still deriving: "Deriving address…" / "No deposit address is shown here — no live data was fetched yet."
  7. **Derivation path template:** "Derivation path template (index 0 example)" (titleSmall) + the path. For TON, the no-path text.
  8. **"Scan QR code" (OutlinedButton):** opens the scanner overlay (ScanTarget.ReceiveCheck). The scanned text is shown verbatim in a Card ("Scanned address" titleSmall + the text + "This text was read from a QR code. Verify it before using it — the scanner only reads the code, it does not check the address." + "Clear" OutlinedButton). A scan error shows as plain text (bodySmall, muted).
  9. **Scanner overlay (while open):** full-screen camera viewfinder + "Close" Button top-end (16dp padding). Close exits without scanning anything.
- **What is NOT on Receive:** no Share button (Android has no share sheet wired here — the web's Share action does not exist on this screen), no Save-image button, no template picker, no "request an amount" field, no third deposit path (exchange transfer). The QR is the screen; copy is by tapping the address text (the address is selectable text, not a copy button — see §4.6 gap).

### 4.3 Components

| Component | Spec |
|---|---|
| Per-network cards | Full-width Card per chain: ChainLogo 36dp + name (titleSmall bold) + xpub line + path line (bodySmall) + "Selected" (bodySmall, Accent) on the active chain. Tap selects the chain everywhere (Send, Transactions, Import share it). |
| TON card | Same shape, "Not supported by this starter (generation-only in the repo)." Shown, not hidden. |
| QR code | `QrCodeImage` 200dp, 16dp radius, 1dp outline border. **The QR tile is invariant: white (#FFFFFF) tile, dark modules, in every theme.** Error-correction level M (not the encoder default L). Encoded off the UI thread; the fallback while encoding is a surfaceVariant box with "QR" (24sp, muted). A QR that is hard to scan is a broken receive screen; decoration belongs on the card chrome, never on the code. (Owner-flagged colour rule from the web template §4.3, applied here: no gradient, no teal wash, no brand colour ever touches the tile or its quiet zone.) |
| Verification line | "Only share this address after verifying it matches the address your wallet shows." (bodySmall, muted) directly under the QR. The verification instruction is on the screen, not in help. |
| Derivation path template | "Derivation path template (index 0 example)" (titleSmall) + the path. TON shows the no-path text. |
| Scan QR code button | OutlinedButton "Scan QR code" → scanner overlay (ReceiveCheck). The scanner handles a denied camera permission with an honest message and a settings button (see §8.3). |
| Scanned-address card | "Scanned address" (titleSmall) + the scanned text verbatim + "This text was read from a QR code. Verify it before using it — the scanner only reads the code, it does not check the address." (bodySmall, muted) + "Clear" OutlinedButton. The scanned text is shown verbatim so it can be checked before it is used anywhere. |
| Scanner overlay | Full-screen CameraX viewfinder + "Close" Button top-end (16dp padding). Close exits without scanning. onScanned fires exactly once with the decoded text. |

### 4.4 States

- **Loading:** "Deriving address…" while the address derives; "No deposit address is shown here — no live data was fetched yet." when nothing has loaded.
- **Empty (no wallet for this chain):** "No wallet imported for this chain" + Button "Import wallet". The QR area is absent (not an empty QR box).
- **Error — derivation failed:** "No deposit address is shown here — {reason}" + "Only share an address derived by the repo tools to receive funds." Never show a made-up address, never show a QR for an address that was not derived.
- **Error — camera denied:** the scanner shows an honest message + a button opening app settings + a button to ask again. A denial is not re-asked unprompted. See §8.3.
- **Error — scan failed:** the scan error shows as plain text (bodySmall, muted) under the Scan button; the Receive screen stays usable.
- **Locked:** Receive is not hidden while locked (the screen shows public addresses, not secrets) — but the lock hides wallets on Portfolio/Management, and FLAG_SECURE blocks screenshots and screen recording of the QR (see §8.5).

### 4.5 Copy rules (Receive / QR)

- en-GB; one term consistently: **Receive** (not "Deposit" on this screen — the address block is labelled "Deposit address" because that is the address's job, and the screen is "Receive").
- Name the network before the address: the per-network cards name the chain first; the selected chain name sits directly above the QR. Wrong-network receives are the top user error — the network is the loudest thing after the QR.
- State the consequence plainly: "Only share this address after verifying it matches the address your wallet shows." "The scanner only reads the code, it does not check the address."
- Never promise what the screen cannot do: no "Share" label where no share sheet exists; no "Save image" where no save exists.
- Short: "Receive on a network", "Selected", "Scan QR code", "Scanned address", "Clear".

### 4.6 Has-vs-missing — Receive / QR

Verified by reading the Android source on the build VM, main `6be33eb9`.

| Pattern | Status | Evidence in Android source |
|---|---|---|
| Per-network address list (one row per network, tap selects everywhere) | HAS | `PortfolioScreens.kt` `ReceiveScreen` — per-network Cards, shared `selectChain` |
| QR code 200dp, error-correction M, off-UI-thread encode | HAS | `Components.kt` `QrCodeImage` — 200dp, 16dp radius, level M, Dispatchers.Default |
| Verification line under the QR | HAS | `PortfolioScreens.kt` — "Only share this address after verifying…" |
| Derivation path template + TON no-path text | HAS | `PortfolioScreens.kt` — path template, TON_NO_PATH_TEXT |
| Scan QR code button + scanned-address card (verbatim + verify warning) | HAS | `PortfolioScreens.kt` — `openScanner(ReceiveCheck)`, scanned Card, "Clear" |
| Scanner overlay full-screen + Close | HAS | `PortfolioScreens.kt` — overlay Box, "Close" top-end |
| FLAG_SECURE blocking screenshots/recording of the QR | HAS | `MainActivity.kt` — `FLAG_SECURE`, T47 |
| Copy-address button | **MISSING** | No copy button on Receive; the address is plain text (tap-to-copy is not wired) |
| Share / Save-image actions | **MISSING** | No share sheet, no save-image on Android Receive |
| Request-an-amount field | **MISSING** | No amount request on Android Receive |
| Third deposit path (withdraw from a linked exchange) | **MISSING** | No exchange path on Android Receive |
| "Don't post this QR publicly" warning | **MISSING** | The verification line exists; the public-posting warning does not |

### 4.7 Evidence — Receive / QR

| Wallet / pattern | Claim it supports | Screenshot |
|---|---|---|
| Floow kit — send form with up-arrow, QR receive with large centred code, address bar + copy icon below, action row | §4.2 layout: large centred QR, address + copy below, action row | `~/workspace/bawa-wallet-ui-research/deep/data/screens/send/floow-crypto-wallet-app-design-balances-send-a-send-design.png` |
| Dribbble QR-scan flows — QR as the single focus, address in monospace below with copy | §4.3 QR tile invariant, address placement | `~/workspace/bawa-wallet-ui-research/deep/data/screens/receive-qr/dribbble-crypto-wallet-app-design-fintech-mobile--recv-design.png` |
| OKX three deposit paths (on-chain address, exchange transfer, buy) | §4.6 gap: third deposit path | deep REPORT §1.3 (first report §1.4); OKX pattern |
| Ledger / Trust community guidance — never share the QR screenshot publicly, verify the network before sending | §4.6 gap: public-posting warning | deep REPORT §1.3 (community pages; text evidence) |
| Phantom + OKX multi-path receive | §4.1 job: per-network address list | `PortfolioScreens.kt` header comment (Phantom + OKX) |

---

## 5. Send

### 5.1 The job it does

Move a chosen amount of a chosen token to a chosen address on a chosen network, with the user able to prove to themselves — before anything is signed — that the address, network, amount and fee are all right. Send is a trust problem, not a form (deep §1.2). **On Android today, Send is a form that cannot send.** The screen's job is therefore twofold: draw the review shape honestly (chain, full recipient, amount, fee) so the future send flow has a place to land, and state plainly — on the screen itself, not in help — that sending is not implemented. A successful-looking stub is forbidden (ANDROID-GUIDE §H): the UI must never report success for work that never happened.

### 5.2 Layout

- **Frame:** single scrolling column, 16dp side padding, 16dp gaps. No tab bar. The scanner overlay covers the screen while open.
- **Order, top to bottom:**
  1. **ScreenHeader:** "Send" + back chevron. While locked, the screen shows only: header + "Locked — send details are hidden until you unlock." + "Unlock" Button. The prefilled recipient and payment summary must not show on a locked screen (DA-152).
  2. **Not-implemented notice (plain text, first thing under the header):** "Sending is not implemented in this starter. The engine can sign a frozen payload, but no send flow calls it and there is no broadcast." This line is the screen's honesty anchor — it stays until sending is built.
  3. **"Active chain" (titleSmall) + chain chips (BTC / ETH / TRX):** equal weight, 8dp gaps; selected is a filled Button, unselected are OutlinedButtons. One active chain, shared with Receive, Transactions and Import — chosen explicitly, no silent switching.
  4. **"Future procedure — not implemented" Card:** titleMedium + the sequence in plain words: "frozen intent → human-readable details → validate payload against intent → broadcast the exact signed payload". Layout only — no risk scoring invented, no signing added.
  5. **Recipient row:** OutlinedTextField "Recipient" (single line, weight 1) + "Scan" OutlinedButton (opens the scanner, ScanTarget.SendRecipient). The recipient is editable and can be filled by scanning a QR code or by a deep link (payment URI prefill). A scan error shows as plain text (bodySmall, muted) under the row.
  6. **Amount field (DISABLED, empty):** OutlinedTextField "Amount", `enabled = false`, no value. The amount stays disabled because there is no send to complete — no amount can be acted on. A disabled amount with no explanation would read as a bug; the not-implemented notice above is its explanation.
  7. **Review risk rows Card ("Review — check before you send", titleMedium):** "Chain: {name} ({network})" / "Recipient: {full address, or 'not entered — the full address will be shown here.'}" / Amount line (scanned payment summary when a payment URI was scanned, else "Amount: not entered.") / "Fee: not available — fee estimation is not implemented." Rabby Approval / SecurityListItem shape, layout only — the exact values the user would approve, shown before any Review button could exist. Nothing here is a risk score.
  8. **"Review" PrimaryButton (DISABLED) + "Receive" OutlineActionButton** (navigates to Receive). The Review button is disabled because there is no review to perform — it is not a dead button, it is a labelled future action.
  9. **Scanner overlay (while open):** full-screen viewfinder + "Close" Button top-end.

### 5.3 Components

| Component | Spec |
|---|---|
| Not-implemented notice | One plain paragraph, first under the header: "Sending is not implemented in this starter. The engine can sign a frozen payload, but no send flow calls it and there is no broadcast." Never a toast, never help-only. |
| Active-chain chips | BTC / ETH / TRX, equal weight, 8dp gaps; selected filled, unselected outlined. Shared with Receive, Transactions, Import. No silent switching. |
| Future-procedure Card | "Future procedure — not implemented" (titleMedium) + the frozen-payload sequence in plain words. Layout only. |
| Recipient field + Scan | OutlinedTextField "Recipient" (single line) + "Scan" OutlinedButton → scanner (SendRecipient). Deep-link payment URIs prefill the recipient the same way a QR scan does. |
| Amount field (disabled) | OutlinedTextField "Amount", `enabled = false`, empty. Disabled because no send can be acted on; the notice above explains why. |
| Review risk rows Card | "Review — check before you send" (titleMedium) + Chain / Recipient (full) / Amount / Fee rows. The recipient is shown in full — never truncated on review (deep §1.2). Fee reads "not available — fee estimation is not implemented." |
| Scanned-payment prefill | When a payment URI was scanned or deep-linked, the review card shows the scanned-payment summary ("Requested: …") — a prefill only, never an action. The amount stays a prefill; nothing here can be acted on. |
| Review button (disabled) | PrimaryButton "Review", `enabled = false`. A labelled future action, not a dead button. |
| Hold-to-confirm ~600ms (NEW, research-only shape) | When sending is built, the review CTA becomes a hold control: press and hold ≈600ms, a progress ring fills around the button label, releasing early cancels with no side effect. Applies to large sends (≥ £500 fiat equivalent or any first-time recipient); below the threshold a single tap sends. **MISSING on Android today — no send exists to hold.** Evidence: Walcy #2; deep §1.2. |
| Fee line before confirm (NEW) | When sending is built, the fee leads in fiat first ("Fee ≈ £0.42 (0.00021 ETH) — about 0.04% of this send."), shown above the primary CTA, never only on review. Fee re-quote between details and review shows a fee-changed banner and blocks confirm until acknowledged. **MISSING on Android today — fee estimation is not implemented.** Evidence: M#7 tip 1; deep §1.2. |
| Simulation outcome block (NEW, research-only shape) | When sending is built, a "What will happen" block sits between the summary card and the confirm button (Rabby preview, #17 — the strongest send differentiator). If simulation fails, review is blocked, not silently passed through. **MISSING on Android today.** Evidence: deep #17. |

### 5.4 States

- **Locked:** header + "Locked — send details are hidden until you unlock." + "Unlock" Button. Nothing else renders. (DA-152: a deep link used to open Send while locked; goBack could also land here from the stack.)
- **Not implemented (the default state):** the notice + the form as drawn in §5.2. The Review button is disabled. The amount field is disabled. This is a complete, honest state — not an error, not a loading state.
- **Recipient filled (by typing, scan, or deep link):** the recipient field shows the value; the review card shows the full recipient. The amount and fee rows stay "not entered" / "not available". Nothing becomes enabled.
- **Scanned payment:** the review card shows the scanned-payment summary. The amount is a prefill only. Nothing becomes enabled.
- **Scan error:** plain text under the recipient row (bodySmall, muted); the form is kept, nothing typed is cleared.
- **Wrong address / wrong network / wrong amount / fee surprise:** the four failure modes (deep §1.2, #3, #26) have no dedicated states on Android today, because there is no send to fail. When sending is built, each failure mode gets its own dedicated state (blocking card for wrong network, inline error for wrong address/amount, fee-changed banner for fee surprise) — never a toast that vanishes in 3 seconds. The review risk rows are the shape those states will attach to.
- **Broadcast failed / sent:** no such states exist on Android (no broadcast). Do not invent them.

### 5.5 Copy rules (Send)

- en-GB; fees in local currency first, then native, then as a share of the amount (when fees exist — they do not yet).
- One term consistently: the action is **Send** (not Transfer); the screen is **Send**; the review is **Review — check before you send**.
- State the consequence plainly: "Sending is not implemented in this starter." "The engine can sign a frozen payload, but no send flow calls it and there is no broadcast." "Fee: not available — fee estimation is not implemented."
- Distinguish the two insufficiencies when amounts exist (MetaMask #4772 lesson): "Not enough ETH for the fee" is not "Not enough USDC to send" — never one generic "Insufficient funds".
- Never jargon without its consequence: "frozen intent" is followed by what it means ("human-readable details → validate payload against intent → broadcast the exact signed payload").
- No "coming soon" and no "stay tuned" — the notice states the fact and the reason, not a promise.

### 5.6 Has-vs-missing — Send

Verified by reading the Android source on the build VM, main `6be33eb9`.

| Pattern | Status | Evidence in Android source |
|---|---|---|
| Send screen with not-implemented notice + active-chain chips | HAS | `ManagementScreens.kt` `SendScreen` — notice, chips, "Future procedure" Card |
| Recipient field (editable) + Scan button → scanner | HAS | `ManagementScreens.kt` — Recipient OutlinedTextField + `openScanner(SendRecipient)` |
| Amount field present but disabled (empty) | HAS | `ManagementScreens.kt` — Amount OutlinedTextField `enabled = false` |
| Review risk rows Card (Chain / Recipient full / Amount / Fee) | HAS | `ManagementScreens.kt` — "Review — check before you send" Card |
| Scanned-payment prefill summary in review | HAS | `ManagementScreens.kt` — `scannedPaymentSummary()` |
| Review button disabled + Receive secondary action | HAS | `ManagementScreens.kt` — PrimaryButton "Review" `enabled = false`, OutlineActionButton "Receive" |
| Locked state hiding send details | HAS | `ManagementScreens.kt` — DA-152 locked branch |
| Deep-link payment URI prefill (bitcoin:/ethereum:/solana:/ton://transfer/) | HAS | `MainActivity.kt` `handleDeepLink` + `WalletViewModel.kt:848` `onDeepLink` |
| Fee estimation | **MISSING** | "Fee: not available — fee estimation is not implemented." |
| Hold-to-confirm ~600ms with progress ring | **MISSING** | No send exists; no hold control |
| Simulation outcome block ("What will happen") | **MISSING** | No simulation on Android |
| Four failure modes as dedicated states | **MISSING** | No send to fail; no dedicated states |
| Spend cap shown upfront (default = this action's amount) | **MISSING** | No approvals on Android (no token sends) |
| Broadcast / sent / broadcast-failed states | **MISSING** (by design) | No broadcast on Android |
| Address-poisoning flag | **MISSING** | No poisoning check on Android Send |
| Address book surfacing on Send | **MISSING** (research-only) | No address book on Android; see §9.3 |

### 5.7 Evidence — Send

| Wallet / pattern | Claim it supports | Screenshot |
|---|---|---|
| Walcy / MetaMask #4772 — confirm screen slows the user down: full address, hold-to-confirm ~600ms, progress ring; "insufficient funds" wording lesson | §5.3 hold-to-confirm, §5.5 insufficiency wording | `~/workspace/bawa-wallet-ui-research/deep/data/screens/send/metamask-new-ui-send-token-screen-improvements-is-send-metamask.png` |
| Rabby transaction preview / simulation — "preview the exact outcomes without sending transactions on-chain", Assets In & Out / Tokens Transferred | §5.3 simulation block (#17, strongest send differentiator) | `~/workspace/bawa-wallet-ui-research/deep/data/screens/send/rabby-rabby-wallet-transaction-preview-simulat-send-rabby.png` |
| Floow kit — send form with up-arrow, amount card, copy icon | §5.2 layout: amount card + recipient field + scan | `~/workspace/bawa-wallet-ui-research/deep/data/screens/send/floow-crypto-wallet-app-design-balances-send-a-send-design.png` |
| Rainbow — truncated address + "Copy Address" button + Buy/Swap/Send/Copy action row | §5.2 recipient display (truncated outside review, full on review) | `~/workspace/bawa-wallet-ui-research/deep/data/galleries/uiland/flows-sending-a-crypto-token/rainbow-flows-sending-a-crypto-token-123.png` |
| ANDROID-GUIDE §G — seven-step frozen-payload sequence (draft, unbuilt) | §5.2 future-procedure Card: frozen intent → review → validate → broadcast | `docs/android-wallet/ANDROID-GUIDE.md` §G (labelled DRAFT — UNBUILT FEATURE, 2026-11-30) |
| Medium #29 (MetaMask allowances) — spend cap visible, default-limited, never unlimited | §5.3 spend-cap row | `~/workspace/bawa-wallet-ui-research/deep/medium-text-recovery.md` §29 |

---

## 6. Activity / Transactions

### 6.1 The job it does

Answer "what happened to my money" — with the lookup first and the history second. On Android, Track lives here: the lookup form comes first and the guide second, so the screen count stays at 13 — guide §H lists 14 screens, but H.6 Asset list is folded into Portfolio's "Assets" section, so no fourteenth screen exists in the code. Two jobs: **look up one transaction by hash** and **see this chain's history**. Every row must answer what happened, who was involved, how much, and whether it succeeded — in one sentence, not a hash.

### 6.2 Layout

- **Frame:** single scrolling column, 16dp side padding, 16dp gaps. No tab bar.
- **Order, top to bottom:**
  1. **ScreenHeader:** "Transactions" + back chevron.
  2. **"Track a transaction" (titleMedium) + "Active chain" (titleSmall) + chain chips (BTC / ETH / TRX)** — equal weight, 8dp gaps; selected filled, unselected outlined. One active chain, shared with Receive, Send, Import.
  3. **Hash field + Look up:** OutlinedTextField "Transaction hash" (single line) + full-width Button "Look up". Blank hash → "Enter a transaction hash to look it up." (muted). The lookup checks that chain's indexer.
  4. **Lookup answer:** the record with its distinct status (a Card: truncated hash titleSmall + "Status: {name}" bodySmall, tap → Transaction Detail), an honest not-found ("Transaction not found on {chain}."), or the provider's reason (muted). No lookup yet → nothing renders here (not an empty card).
  5. **"History" (titleMedium) + transaction list:** up to 20 cards (truncated hash titleSmall + "Status: {name}" bodySmall, tap → Transaction Detail). When more than 20: "Showing 20 of N." (bodySmall, muted). When empty: "No transactions for this address." When unavailable: the reason (muted). When loading: "Loading…". When no live data was fetched yet: "No transaction history — no live data was fetched yet."
  6. **Guide line:** "How tracking works: paste a hash from the chain you received it on, and the lookup checks that chain's indexer. Statuses stay distinct — pending, included, confirmed and failed are never merged." (bodySmall, muted.)
- **Transaction Detail (separate screen):** ScreenHeader "Transaction details" + "Transaction: {full hash}" + "Chain: {name}" + a Card (full hash titleSmall + "Status: {name}" + "Explorer: {url}" underlined, primary colour, tap opens the browser via LocalUriHandler) + "Back" OutlinedButton. While looking up: "Looking up…". Not found: "Transaction not found on {chain}." No transaction selected: "No transaction selected."
- **What is NOT on Activity:** no chart, no gas-history view, no CSV export, no filters, no search field. The hash lookup is the only search.

### 6.3 Components

| Component | Spec |
|---|---|
| Track lookup | "Track a transaction" (titleMedium) + chain chips + hash field + "Look up" Button. The lookup checks the selected chain's indexer. Blank hash is a muted hint, not an error. |
| Lookup answer | Card (truncated hash + status) on hit; "Transaction not found on {chain}." on miss; the provider's reason on failure. Statuses stay distinct. |
| History list | Up to 20 cards: truncated hash (first 12 … last 8, titleSmall) + "Status: {name}" (bodySmall). Tap → Transaction Detail. "Showing 20 of N." when truncated. |
| Transaction Detail | Full hash (titleSmall, wrapped) + Chain + Status + Explorer link (underlined, primary, opens browser). "Back" OutlinedButton. |
| Human-readable sentences (NEW — highest-value gap) | Every row is one sentence answering what happened, who was involved, how much, and whether it succeeded: "Sent 0.5 ETH to Sara · $1,284.20 · Confirmed". Raw hashes never appear in the row; they live in the detail view. Failed rows get a full plain-language explanation stating whether a gas fee was charged: "Send failed — not enough gas. Your USDT was not sent. A gas fee of $0.80 was charged for the attempt. Tap to see details." Approvals are translated, never shown as raw calls, with the limit and a revoke link. **MISSING on Android today — rows show a truncated hash + a status name, not a sentence.** Evidence: M#38; deep #19, #26. |
| Gas history view (NEW) | A view of gas spent over time (MetaMask's real user gap — users are sent to Etherscan Analytics → TxnFees). **MISSING on Android today.** Evidence: deep #19. |
| CSV export (NEW) | An export action on the Activity screen producing a real CSV (the two methods MetaMask documents for tracking history are block-explorer checkers + CSV export). **MISSING on Android today.** Evidence: deep #19; M#38. |
| Type / status filters (NEW) | Filter chips (All / Sent / Received / Failed / Pending) above the list. **MISSING on Android today.** Evidence: deep #19. |

### 6.4 States

- **Loading:** "Loading…" while history loads; "Looking up…" while a detail lookup runs. Each section loads independently.
- **Empty:** no transactions → "No transactions for this address." No lookup yet → nothing renders in the answer area. No transaction selected (Detail) → "No transaction selected."
- **Error / failure:** lookup miss → "Transaction not found on {chain}." Lookup failure → the provider's reason (muted). History unavailable → the reason (muted). Never a blank screen for one section's failure.
- **Four statuses, always distinct:** pending, included, confirmed, failed are never merged — in the list, in the lookup answer, and in the detail view. A timeout is not failure evidence; an included failure may still have consumed fees (state this where it applies).
- **Locked:** the history screen does not hide while locked in the current code (the lock hides wallets on Portfolio/Management; history shows public transaction data). If a future history shows balances, it must hide them while locked (DA-152 rule).

### 6.5 Copy rules (Activity / Transactions)

- en-GB; one term consistently: the screen is **Transactions** (not Activity / History on this screen — the bottom-row action that opens it is "Activity"); the lookup is **Track a transaction**; the detail is **Transaction details**.
- Rows are sentences, not hashes: "Sent 0.5 ETH to Sara · $1,284.20 · Confirmed". The hash lives in the detail view, never in the row.
- State the consequence plainly: "A gas fee of $0.80 was charged for the attempt." "Pending, included, confirmed and failed are never merged."
- Never invent a status: "Looking up…" while loading, "Transaction not found on Bitcoin." on a miss, the provider's reason on failure. A timeout is "status unknown", not "failed".
- Short: "Track a transaction", "Look up", "Showing 20 of 47.", "How tracking works: …".

### 6.6 Has-vs-missing — Activity / Transactions

Verified by reading the Android source on the build VM, main `6be33eb9`.

| Pattern | Status | Evidence in Android source |
|---|---|---|
| Track lookup first (hash field + Look up + chain chips) | HAS | `ManagementScreens.kt` `TransactionHistoryScreen` — "Track a transaction", chips, hash field, "Look up" |
| Lookup answer (record / not-found / provider reason) | HAS | `ManagementScreens.kt` — `lookupResult` branches |
| History list top 20, "Showing 20 of N", tap → Detail | HAS | `ManagementScreens.kt` — `take(20)`, count line, `openTransactionDetail` |
| Transaction Detail (full hash + Chain + Status + Explorer link) | HAS | `ManagementScreens.kt` `TransactionDetailScreen` — full hash, status, Explorer `LocalUriHandler` |
| Four statuses distinct (pending / included / confirmed / failed) | HAS | `ManagementScreens.kt` — "Status: {tx.status.name}", statuses never merged |
| Guide line explaining how tracking works | HAS | `ManagementScreens.kt` — "How tracking works: paste a hash…" |
| Human-readable activity sentences | **MISSING** | Rows show truncated hash + status name, not a sentence |
| Gas history view | **MISSING** | No gas-history view on Android |
| CSV export | **MISSING** | No export on Android Activity |
| Type / status filters | **MISSING** | No filters on Android Activity |
| Internal transactions shown | **MISSING** | No internal-transaction surfacing (MetaMask's real user confusion) |
| Pending state in list | HAS | Status enum includes pending; rows render it |
| Replaced state | **MISSING** | Statuses are pending / included / confirmed / failed; no "replaced" |

### 6.7 Evidence — Activity / Transactions

| Wallet / pattern | Claim it supports | Screenshot |
|---|---|---|
| MetaMask gas history gap — users sent to Etherscan Analytics → TxnFees | §6.3 gas-history view | `~/workspace/bawa-wallet-ui-research/deep/data/screens/activity/metamask-where-do-i-find-my-gas-history-act-metamask.png` |
| MetaMask — internal transactions NOT shown in activity; received transactions sometimes missing (support-page topics) | §6.6 gap: internal transactions must appear | deep REPORT §1.10 (text evidence — support pages) |
| Medium #38 (human-readable activity) — intent classification over 17 tx types, address resolution (8.3s → <0.5s), activity sentence, failed-tx gas note, approval translation (under 1 in 10 → ~4 in 5) | §6.3 sentences, §6.5 copy rules | `~/workspace/bawa-wallet-ui-research/deep/medium-text-recovery.md` §38 |
| Trust Wallet activity — 4 states + export | §6.2 layout, §6.3 export | deep REPORT §1.10 |

---

---

## 7. Networks / Wallets / Security

### 7.1 The job it does

Three jobs, three screens, one section: **find a network in the directory** (Networks), **see and remove the imported wallets** (Wallets), and **understand what the app does and does not protect** (Security & backup). None of these screens moves money. Networks is a directory, not a selector — there is nothing to switch, because the wallet is watch-only per chain. Wallets is a list with one destructive action (Remove) behind a confirmation. Security is a statement of limits, not a settings page.

### 7.2 Layout

**Networks (NetworkSelectionScreen).**

- Frame: LazyColumn (the 87 mainnet rows compose lazily), 16dp padding, 16dp gaps. No tab bar.
- Order: ScreenHeader "Networks" → "Mainnet — {N} networks from the registry." → the directory note ("A directory of the networks in this build — the wallet is watch-only per chain, so there is nothing to switch.") → "Mainnet" (titleMedium) → one Card per mainnet chain (ChainLogo 36dp + name titleMedium + "{symbol} · {N} RPC endpoints" bodySmall) → "Testnets" (titleMedium) → one Card per testnet (ChainLogo 36dp + devnet name titleMedium + TestnetBadge).
- Rows are NOT clickable and there is no selected network to persist. The screen is a directory.
- Registry-not-loaded state: header + "Network list unavailable — the registry did not load." + the directory note. The app stays usable.

**Wallets (WalletManagementScreen).**

- Frame: single scrolling column, 16dp side padding, 16dp gaps.
- Order: ScreenHeader "Wallets" → locked state ("Locked — wallets are hidden.") OR imported-wallet cards OR empty state ("No watch-only wallets have been imported." + Button "Import wallet") → footnote: "Imported watch-only wallets are saved on this device. Only extended public keys are stored — never secrets, anywhere in this starter."
- Each wallet Card: "Chain: {name}" (titleMedium) + "Label: {label}" + "Extended public key: {first 12}…{last 8}" + "Remove" OutlinedButton.
- Remove confirmation (AlertDialog): title "Remove wallet?" + text "Remove the {chain} watch-only wallet? Its live data will be cleared." + confirm TextButton "Remove" + dismiss TextButton "Cancel". Removing clears the wallet's live data.

**Security & backup (SecuritySettingsScreen).**

- Frame: single scrolling column, 16dp side padding, 16dp gaps.
- Order: ScreenHeader "Security & backup" → "What this starter does not do" Card (titleMedium + 5 bullets: No mnemonic generation or storage / No private keys / No signing flow (the engine can sign a frozen payload, but no send flow calls it) / No vault / No PIN) → Lock/Unlock Button (locked: "Locked — wallets are hidden." + "Unlock" Button; unlocked: "Lock app" Button) → "Locking is a UI state only — it hides wallets in memory and is NOT a security boundary." → "Real backup procedure" Card (titleMedium + "Read the procedure for backing up a real wallet. This starter has no mnemonic to back up." + OutlineActionButton "View backup procedure" → MnemonicBackup).

### 7.3 Components

| Component | Spec |
|---|---|
| Networks directory rows | Card per chain: ChainLogo 36dp (bundled logo, letter-disc fallback) + name (titleMedium) + "{symbol} · {N} RPC endpoints" (bodySmall). LazyColumn — 87 rows compose lazily, never all at once. Rows are not clickable. |
| TestnetBadge | Orange "Testnet" pill (11sp bold, #FF9800, 6dp radius, 15% alpha background). Only on testnet rows in Networks. |
| Mainnet count line | "Mainnet — {N} networks from the registry." The count is the registry's count, not a hardcoded number. |
| Wallet cards | Card per wallet: "Chain: {name}" (titleMedium) + "Label: {label}" + "Extended public key: {truncated}" + "Remove" OutlinedButton. One wallet per chain (a second import for the same chain replaces the first). |
| Remove confirmation | AlertDialog: title "Remove wallet?", text names the chain and the consequence ("Its live data will be cleared."), confirm "Remove" (TextButton), dismiss "Cancel" (TextButton). Destructive actions always confirm; the dialog names the consequence. |
| "What this starter does not do" Card | TitleMedium + 5 bullets naming the absences. The card leads the Security screen — the limits are stated first, before any control. |
| Lock / Unlock button | Full-width Button. Locked: "Unlock". Unlocked: "Lock app". Under it, the plain sentence: "Locking is a UI state only — it hides wallets in memory and is NOT a security boundary." Never call the lock a security boundary. |
| Real backup procedure Card | TitleMedium + one line + OutlineActionButton "View backup procedure" → MnemonicBackup screen. The procedure is guidance, not a backup flow. |
| Security checklist (NEW — T22 pattern) | Settings leads with a checklist card ("3 of 5 done" pill), then token approvals (per-row Revoke + "Revoke all unused"), then privacy, wallet & data, danger zone last. **MISSING on Android today** — SecuritySettings leads with a "does not do" card, not a checklist, and there are no approvals to revoke (no token sends). Evidence: T22 (deep #22); MetaMask checklist. |

### 7.4 States

- **Networks — registry not loaded:** header + "Network list unavailable — the registry did not load." + directory note. The app stays usable; the screen does not crash.
- **Networks — loaded:** 87 mainnet + 4 testnet rows (Android bundle scope). The count line states the registry count.
- **Wallets — locked:** "Locked — wallets are hidden." No cards, no xpubs, no labels.
- **Wallets — empty:** "No watch-only wallets have been imported." + Button "Import wallet".
- **Wallets — remove pending:** AlertDialog open; the wallet stays listed until confirmed. Cancel leaves everything unchanged.
- **Security — locked:** "Locked — wallets are hidden." + "Unlock" Button. The "does not do" card still shows (it names absences, not secrets).
- **Security — unlocked:** "Lock app" Button. The boundary sentence still shows.

### 7.5 Copy rules (Networks / Wallets / Security)

- en-GB; one term consistently: the directory is **Networks** (not "Chains" on this screen — the rows are networks); the list is **Wallets**; the screen is **Security & backup**.
- Name the limit before the control: "A directory of the networks in this build — the wallet is watch-only per chain, so there is nothing to switch." "Locking is a UI state only — it hides wallets in memory and is NOT a security boundary."
- State the consequence plainly: "Remove the Bitcoin watch-only wallet? Its live data will be cleared." "Only extended public keys are stored — never secrets, anywhere in this starter."
- Never call the lock a security feature: it is a UI state that hides wallets in memory. The word "Lock" is the button label; the sentence under it is the truth.
- Short: "Remove wallet?", "View backup procedure", "What this starter does not do".

### 7.6 Has-vs-missing — Networks / Wallets / Security

Verified by reading the Android source on the build VM, main `6be33eb9`.

| Pattern | Status | Evidence in Android source |
|---|---|---|
| Networks directory (87 mainnet + 4 testnets, Android bundle scope, LazyColumn, rows not clickable) | HAS | `ManagementScreens.kt` `NetworkSelectionScreen` — LazyColumn, registry chains + testnets, "nothing to switch" |
| Registry-not-loaded state | HAS | `ManagementScreens.kt` — "Network list unavailable — the registry did not load." |
| TestnetBadge on testnet rows | HAS | `Components.kt` `TestnetBadge` — orange #FF9800, 11sp bold |
| Wallet cards (Chain / Label / truncated xpub / Remove) | HAS | `ManagementScreens.kt` `WalletManagementScreen` — cards, `truncateXpubForDisplay` |
| Remove confirmation dialog naming the consequence | HAS | `ManagementScreens.kt` — AlertDialog "Remove wallet?" + "Its live data will be cleared." |
| "What this starter does not do" Card leading Security | HAS | `ManagementScreens.kt` `SecuritySettingsScreen` — 5-bullet Card |
| Lock / Unlock button + "UI state only, NOT a security boundary" sentence | HAS | `ManagementScreens.kt` — lock/unlock + boundary sentence |
| Real backup procedure Card → MnemonicBackup | HAS | `ManagementScreens.kt` — "View backup procedure" → `Screen.MnemonicBackup` |
| One wallet per chain (second import replaces the first) | HAS | `WelcomeScreens.kt` `ImportWalletScreen` — replace warning |
| Security checklist leading Settings ("3 of 5 done") | **MISSING** | Security leads with a "does not do" card, not a checklist |
| Token approvals list with revoke | HAS | Current full wallet includes approvals (see banner); the starter-era table recorded no approvals (no token sends) |
| Privacy toggles with plain explanations | **MISSING** | No privacy settings on Android |
| Appearance / theme setting | HAS | Current full wallet has Light/Dark/Night themes (see §8.2); the starter was dark-only with no theme setting |
| Vault / PIN / password + biometric unlock | HAS | Current full wallet vault (Argon2id, Keystore AES-GCM, biometric unlock, auto-lock); the starter had no vault and no PIN, as stated in its "does not do" card |

### 7.7 Evidence — Networks / Wallets / Security

| Wallet / pattern | Claim it supports | Screenshot |
|---|---|---|
| MetaMask settings — security checklist ("Back up your SRP / Set up auto-lock / Only connect to websites you trust") | §7.3 security-checklist gap | deep REPORT §1.6 (text evidence) |
| Coinbase Wallet iOS security — "Protect your wallet" screen | §7.2 Security layout: limits first, controls second | `~/workspace/bawa-wallet-ui-research/deep/data/screens/settings/coinbase-coinbase-wallet-ios-security-protect-you-set-design.png` |
| Rabby Batch Revoke — approvals list with per-row Revoke + "Revoke all unused" | §7.3 approvals gap | first REPORT §5 (text evidence) |
| OKX — everything behind one Main menu | §1.2 "More" rows: one job per row, not three shouting buttons | `WelcomeScreens.kt` header comment (OKX) |

---

## 8. Android platform patterns

### 8.1 Material 3 + Bawa tokens (A1)

- **Theme:** Light/Dark/Night themes in the current full wallet. Starter-era baseline: a single `darkColorScheme` (`BawaColors` in `BawaTheme.kt`), no light theme, no dynamic colour. The theme wrapper was `BawaTheme { }` around the app content.
- **Tokens (Bawa Balanced direction-04, adapted for the dark shell):** Background #0B1326, Surface #11172B, SurfaceRaised #243454, Border #263454, BorderStrong #334767, Text #EFF2FC, TextMuted #AAB5D1, TextSoft #C8D0E8, Accent #8B7CFF (primary on dark), AccentEnd #4F7CFF (secondary), PrimarySolid #6258D9 (filled controls, white text), SuccessText #94E1C3 on SuccessBackground #224F45, Error #EF5350. Chain tints (icon/avatar tints only, text glyphs, no copied assets): BTC #F7931A, ETH #627EEA, TRX #FF0013, TON #0098EA.
- **Contrast rule:** #8B7CFF is the primary on dark because #6258D9 text on #0B1326 fails WCAG AA for normal text while #8B7CFF passes. Filled buttons keep #6258D9 with white text (the web's `--primary-solid` rule). Body text minimum 4.5:1 in both themes (deep §3).
- **Typography:** Material 3 type scale — headlineMedium for screen totals and the app title, headlineSmall for chain balances, titleMedium for section headers, titleSmall for card titles and row names, bodyLarge for chevron-row labels, bodySmall (13sp) for muted lines, 11sp bold for badges. No custom font; the scale is the system.
- **Shapes:** buttons 12dp radius; cards use the Material 3 card shape; badges 6dp radius; QR 16dp radius; chain avatars and logos are circles (CircleShape). Back button is a 34dp circle with a 1dp outline border.
- **What to avoid:** do not introduce a second accent colour; do not use the old vendored WDK palette (light-blue #4FC3F7 on #121212) — it was replaced because Bawa's identity is the violet accent. Do not use chain brand colours for text — tints are for icons and avatars only.

### 8.2 Themes: Light/Dark/Night — implemented (T24, A2)

- **Current state:** Light/Dark/Night themes in the current full wallet. Starter-era baseline: dark-only, one `darkColorScheme`, no setting, no light theme.
- **Target pattern (T24):** a theme setting (System / Dark / Light) with the light scheme derived from the same Bawa tokens — Background paper, Surface white, Text ink, Accent #6258D9 (which passes on light), PrimarySolid unchanged. Both themes must pass 4.5:1 for body text. The setting lives in Security & backup (or a future Settings screen), not on Portfolio.
- **Dark mode by default is a selling point** (Coinbase Wallet, deep §3) — keep dark as the default; the setting adds choice, it does not change the default.
- **QR tile stays invariant:** white tile, dark modules, in both themes. The theme never touches the QR tile or its quiet zone.

### 8.3 Navigation + stack (A3)

- **Model:** single activity, stack navigation, **no bottom tab bar** (Lane C verdict: Rabby Mobile + WDK). One screen at a time; the system back button reverses the stack; on the root screens (Welcome, Portfolio) with an empty stack, back exits the app. The in-app back chevron (ScreenHeader) does the same as system back.
- **Fixed bottom action row (Portfolio) and sticky action row (Asset Detail)** replace the tab bar. They are pinned, never scrolling away; scrolling content gets 96dp bottom padding so the last row is never hidden under them.
- **Deep links:** OS-level ACTION_VIEW intents for payment URIs (bitcoin: / litecoin: / dogecoin: / ethereum: / solana: / ton://transfer/) prefill the Send screen via `onDeepLink`, exactly as a QR scan of the same text would. `singleTop`: a link tapped while the app is running arrives in `onNewIntent` instead of starting a second instance. A deep link never sends anything. Anything that is not a payment URI is ignored and the app opens normally.
- **One active chain, shared everywhere:** the selected chain (BTC / ETH / TRX) is shared by Send, Receive, Transactions and Import — tapping a row on Receive switches it everywhere. No silent switching, no per-screen chain.
- **What to avoid:** do not add a bottom tab bar (the Lane C verdict is explicit); do not add a second navigation container; do not let a deep link bypass the lock (DA-152: a deep link used to open Send while locked — Send hides its details while locked).

### 8.4 Permissions + biometrics (A4)

- **Camera permission (HAS — the only runtime permission in the app):** requested at runtime with the activity-compose launcher, asked once on first entry so the user lands straight on the viewfinder when permission is already granted. A denial is not re-asked unprompted — the denied state shows an honest message plus a button opening app settings and a button to ask again. The permission is re-checked on every resume (a grant in settings must take effect on return). The scanner handles a missing camera and binding failures with a human-readable reason on screen; nothing crashes. Torch toggle appears only when the bound camera reports a flash unit.
- **Biometrics (RESEARCH-ONLY — not in the app):** 0 mentions of biometric in the Android UI code. The pattern is Android BiometricPrompt (fingerprint / face) gating the unlock action, with a PIN/password fallback, and the lock state surviving process death. Biometrics unlock the UI state; they do not decrypt a vault (there is no vault). The lock is a UI state only — biometrics must never be presented as a security boundary. Evidence: deep §2 (mobile wins on biometrics); M#24.
- **Duress resistance (OPTIONAL — Android-guide note only, not in the app).** Mobile / hardware only: a separate duress PIN or passphrase that opens a decoy wallet, wipes the wallet, or triggers an onchain lockdown, so the user is not forced to hand over the real wallet under coercion. Biometrics alone are insufficient here — there is no plausible deniability in a fingerprint. Cost Medium–High, low priority; see `docs/CREATE-THIS-SPEC.md` §33.3. (Recorded 2026-12-11.)
- **What to avoid:** do not request the camera permission at app start (ask on first entry to the scanner, not before); do not re-ask a denial unprompted; do not present the lock or biometrics as a security boundary; do not store biometric data, raw authentication tokens, or secret-bearing CryptoObjects (ANDROID-GUIDE §H forbidden set).

### 8.5 FLAG_SECURE + edge-to-edge + safe areas (A5)

- **FLAG_SECURE (HAS):** set on the activity window (T47). It blocks screenshots, screen recording, and recent-apps thumbnails of receive QR codes and xpubs. UI hardening only — the starter holds no secrets. The flag is set in `onCreate`, before content is set.
- **Edge-to-edge (HAS):** `enableEdgeToEdge()` is on. Content draws under the status and navigation bars; scrolling columns use `statusBarsPadding()` at the root and `navigationBarsPadding()` on the fixed action rows. Every scrolling column needs bottom padding for the gesture bar (96dp on Portfolio and Asset Detail, where the fixed row also sits).
- **Safe areas:** the fixed bottom action rows use `navigationBarsPadding()` so they sit above the gesture bar, never under it. The scanner overlay's Close button uses 16dp padding from the top-end, clear of the status bar.
- **What to avoid:** do not disable FLAG_SECURE for convenience (screenshots of QR codes are the exact leak it prevents); do not let content slide under the fixed action row (96dp bottom padding is a rule, not a suggestion); do not put tappable controls in the gesture-bar area.

### 8.6 QR scanner (A6)

- **Implementation (HAS):** standalone CameraX composable (`QrCodeScanner.kt`). Opens the camera, scans a QR code (address or payment URI), returns the decoded text to the caller. Scanning only — it never derives, signs or sends. `onScanned` fires exactly once with the decoded text. `onError` fires with a human-readable reason when the camera cannot be used. Decode is covered by JVM unit tests (`decodeLuminance` / `decodeBarcode`); camera plumbing by a successful build; on-device camera verification ran on emulator p1c (API 35).
- **UX contract:** the scanned text is shown verbatim so it can be checked before it is used anywhere. The scanner only reads the code — it does not check the address. The verify warning travels with the scanned text on every screen that shows it ("This text was read from a QR code. Verify it before using it — the scanner only reads the code, it does not check the address."). Close exits without scanning anything.
- **Two scan targets:** `SendRecipient` (fills the Send recipient field) and `ReceiveCheck` (shows the scanned address card on Receive). The target is explicit state, not inferred from the screen.
- **What to avoid:** do not auto-act on a scan (no auto-fill-and-continue, no auto-send); do not hide the scanned text behind a "verified" label; do not scan without the permission flow (§8.4).

### 8.7 Accessibility + TalkBack (A7)

- **Content descriptions:** every icon button has one ("Back", "Lock app", "Hide balance" / "Show balance", "QR Code"). Decorative images (logos) have `contentDescription = null`.
- **Roles:** every tappable row and card carries `role = Role.Button` (asset rows, chain cards, chevron rows, history cards, lookup cards). TalkBack announces them as buttons.
- **Touch targets:** 48dp minimum for action buttons (FixedBottomActionBar, DetailActionBar); 40dp for the QR scanner's close target (the Material 3 `Button` default; no 44dp sizing exists in the code); the back chevron is 34dp in a circle — the smallest control on any screen, and it is a navigation control, not a primary action.
- **Contrast:** body text minimum 4.5:1 (deep §3); gain/loss never colour-alone (sign + arrow + words — `formatChange24h`); ~8% of men have red-green deficiency.
- **What to avoid:** do not rely on colour alone for any state; do not put essential information in an icon without a label; do not let the fixed action row cover content for TalkBack focus order (96dp bottom padding keeps the last row reachable).

---

## 9. Templates with no Android counterpart (research-only)

These templates exist in `docs/WALLET-UI-TEMPLATES.md` (T-numbers) and in the web templates; at the starter-era baseline the Android app had no screen for them. Each is grounded in the research and labelled as such. The current full wallet is self-custodial with watch-only as a mode, and swap, NFTs and approvals now exist — recheck each item below against `apps/android` before treating it as a gap.

### 9.1 Swap (T21 pattern, deep #21)

- **Status:** RESEARCH-ONLY. 0 mentions of swap in the Android UI code. No Swap screen, no swap flow, no quotes, no approvals.
- **Pattern (deep §1.4, #21):** two stacked amount cards with a flip arrow between, token selector as a button with logo + symbol + chevron, rate line + slippage/fee line under the cards, big confirm CTA. Token selector is a searchable bottom sheet with balances shown per token. Quotes before confirm, not after. Cross-chain swaps add one "route" line showing bridge hops (Phantom). Swap is the hero action on mobile (Uniswap zero-fee swaps, MetaMask Quick Buy, Trust one-tap cross-chain) — send/receive are secondary tabs, not the home.
- **Android shape when built:** a Swap screen reached from the Portfolio action row (the row gains a fourth action) or from Asset Detail; the bottom sheet is a ModalBottomSheet, not a new screen; the flip arrow is a 48dp touch target; slippage presets `0.3% / 0.5% / 1% / Custom`; price-impact warnings amber ≥ 1%, red + confirm ≥ 5%; gas-reserve warning when swapping the native token to zero.
- **Evidence:** deep REPORT §1.4; Rainbow swap flow (`data/screens/swap/uiland-rainbow-swap-flow.json`, 60 images); web templates §5.

### 9.2 Price alerts (T14)

- **Status:** RESEARCH-ONLY. No price-alerts screen on Android; no bell icon; no alert list; no notifications.
- **Pattern (T14):** a bell entry on Asset Detail (filled state when an alert exists for this token); an alert list with price/percent triggers ("Alert me when ETH is above $4,000" / "below $3,000"); a foreground notification on trigger; the alert survives app restarts (WorkManager or AlarmManager, not an in-memory flag).
- **Android shape when built:** the bell is an IconButton in the Asset Detail header (next to the back chevron's row); the alerts screen is a stack-navigation destination with one row per alert (token, trigger, current price, enabled toggle, delete); creating an alert is a bottom sheet from the detail screen.
- **Evidence:** T14; web §2.3 (price-alert entry, 675-line web screen, the owner's named 24th UX point).

### 9.3 Address book (T13)

- **Status:** RESEARCH-ONLY. 0 mentions of address book in the Android UI code. No store, no picker, no save-after-send.
- **Pattern (T13, M#34):** saved names first in the recipient field (name 16sp + truncated address 13sp mono), recents below saved ones, each row one tap to fill. Add-after-send: after a successful send to an unsaved address, offer "Save this address" with a name field on the result screen. Delete from the row (swipe on mobile). "Like your phone contacts."
- **Android shape when built:** a Room table (address, chain, label, last-used); the recipient field shows a dropdown of matching saved names as the user types; the Wallets screen gains an "Addresses" section; the store is the same shape as the web's `wallet/address-book.ts` (100 entries).
- **Evidence:** M#34; T13; web §3.3 item 3.

### 9.4 NFTs (T10)

- **Status:** RESEARCH-ONLY. 0 mentions of NFT in the Android UI code. No NFT tab, no collections, no import.
- **Pattern (T10, deep §1.9):** Phantom NFT management — multi-chain collections, viewing/trading in-wallet, hide/show visibility controls (spam/hide airdrops is a first-class feature), organising across chains, integrated marketplaces, custody/security notes. MetaMask NFT tab: manual import (contract address + token ID), display of ERC-721/1155, spam filtering.
- **Android shape when built:** an NFTs destination (a tab on Portfolio or a card in the asset list); collections as a LazyVerticalGrid (2 columns, 8dp gaps); each NFT a card (image, name, collection, floor price where known); a "Hidden" section for spam, collapsed by default.
- **Evidence:** deep REPORT §1.9; T10; web §1.3 item 19 (discreet mode + scam-token hidden section).

### 9.5 Staking / Earn (T9)

- **Status:** RESEARCH-ONLY. No staking on Android.
- **Pattern (T9, deep #20, §1.8):** the earning estimator is the hero element (amount → estimated rewards) before any "how to stake" steps; "25+ in-wallet staking options" as the breadth claim; structure: what is staking → supported tokens → step-by-step → risks & rewards → monitoring rewards. Risks are shown on the same page as rewards, not hidden. Earn is a first-class tab on mobile (Trust Stablecoin Earn, Solflare/Phantom staking), not a settings item.
- **Android shape when built:** an Earn destination with the estimator card first (amount field + estimated APY + estimated rewards), then the token list, then the risks card on the same screen.
- **Evidence:** deep REPORT §1.8, #20; T9.

### 9.6 Buy / Sell (T11)

- **Status:** RESEARCH-ONLY. 0 mentions of buy/sell in the Android UI code. No on-ramp, no off-ramp, no provider picker.
- **Pattern (T11):** the provider picker with fee transparency (each provider shows its fee and arrival time before selection); the on-ramp in under a minute (M#26 — the highest-impact flow); the buy action surfaced on the empty-wallet state and the zero-holding state (not buried in a menu).
- **Android shape when built:** a Buy bottom sheet from Portfolio and from Asset Detail's zero-holding state; provider rows (name, fee, arrival time, "Best rate" badge); the flow hands off to the provider's WebView or external app — the wallet never holds card details.
- **Evidence:** T11; M#26; web §1.4, §2.3.

### 9.7 Connect wallet and dApp signing (T16)

- **Status:** RESEARCH-ONLY. No WalletConnect, no dApp connect, no signing requests on Android.
- **Pattern (T16, deep #25):** connect is a task, not a brand moment (show why + what the signature does); network before signature — wrong network is the highest-frequency failure after a closed modal, so name chains in words and disable the CTA until it matches; signing without hex terror (one-line summary, spend cap defaulted to *this* action's amount, never unlimited); every signature an explicit pop-up showing request details; the wallet never signs silently.
- **Android shape when built:** a connect sheet (dApp name, icon, requested chains, requested permissions, Approve / Reject); a signing sheet (one-line summary + spend cap + full details expandable); both are ModalBottomSheets, never full screens.
- **Evidence:** deep #25; T16; M#25 (WalletConnect v1.0).

### 9.8 Multisig / shared wallet (T18)

- **Status:** RESEARCH-ONLY. No multisig on Android.
- **Pattern (T18):** shared-wallet creation (threshold picker: "2 of 3"), member list with approval states, pending-transaction queue with per-member Approve / Reject, execution only at threshold.
- **Android shape when built:** a Wallets-screen entry ("Shared wallets") leading to a list; each shared wallet a card (name, threshold, members, pending count); the pending queue is a list of transaction cards with Approve / Reject buttons.
- **Evidence:** T18.

---

## 10. Shared tokens and rules (Android)

- **Design tokens (BawaTheme.kt):** Background #0B1326, Surface #11172B, SurfaceRaised #243454, Border #263454, BorderStrong #334767, Text #EFF2FC, TextMuted #AAB5D1, TextSoft #C8D0E8, Accent #8B7CFF, AccentEnd #4F7CFF, PrimarySolid #6258D9, SuccessText #94E1C3 on SuccessBackground #224F45, Error #EF5350. Chain tints: BTC #F7931A, ETH #627EEA, TRX #FF0013, TON #0098EA (icons/avatars only).
- **Type scale (Material 3):** headlineMedium (screen totals, app title), headlineSmall (chain balances), titleMedium (section headers), titleSmall (card titles, row names), bodyLarge (chevron-row labels), bodySmall 13sp (muted lines), 11sp bold (badges). Tabular numerals for every value that can tick.
- **Spacing:** 16dp side gutters, 16dp gaps between blocks, 8dp gaps inside rows, 12dp gaps in the action row, 96dp bottom padding on scrolling columns with a pinned action row. 8dp grid throughout.
- **Touch targets:** 48dp minimum for action buttons; 40dp minimum for overlay controls (scanner Close — the Material 3 `Button` default); the back chevron is 34dp (navigation, not a primary action).
- **Copy (applies to every screen):** en-GB; fiat first, token second; one term consistently (Send / Receive / Activity / Portfolio / Transactions / Networks / Wallets / Security & backup); name the job before the term; state the consequence plainly; never colour-alone for gain/loss; never invent a balance, a price, a cost basis, or a chart. Honest-state sentences are complete: "Balance unavailable", "Price unavailable", "Not imported", "No deposit address is shown here — {reason}".
- **Data boundary (ANDROID-GUIDE §H):** the ordinary UI receives only non-secret references, complete public addresses and transaction identifiers, balances, fee information, review summaries, and security/backup metadata without backup contents. The forbidden set — mnemonics, seeds, passphrases, private keys, key objects, secret-bearing buffers, encrypted secret containers, device credentials, biometric data, raw auth tokens, connectivity credentials — stays out of UI state, saved state, navigation arguments, intents, clipboard, logs, analytics, crash reports, notifications and diagnostic exports. The full xpub is never displayed (first 12 … last 8); public keys are not passed to presentation surfaces — use engine-issued addresses and references.
- **What Bawa Android is:** the current full self-custodial wallet in `apps/android` — create/import/restore, vault with biometric unlock, Send, swap, NFTs, approvals, and watch-only as a mode — with Light/Dark/Night themes. No dApp connect/signing and no Buy/Sell on-ramp are claimed here. The templates above describe the starter-era watch-only wallet and label every research-only pattern as such; see the superseded banner at the top.
