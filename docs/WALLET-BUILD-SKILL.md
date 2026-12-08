# Bawa wallet build skill

A new agent building the Bawa wallet will get the visible behaviour wrong in ways that pass every automated check. The wallet only counts as right when the owner can see it working on their phone at 390, 412 and 1280 pixels. This skill records the owner's exact rules for display, sorting, prices, loading, navigation, colours, copy, behaviour, testing, merging and publishing, with the reason for each rule, so a new agent builds what the owner already approved instead of re-deciding it.

This skill builds, fixes and audits the Bawa self-custodial multi-chain HD wallet and its guide. Use when building or changing any wallet screen, fixing a wallet bug, auditing wallet UI, or updating the wallet guide.

Violating the letter of these rules is violating the spirit of these rules. A rule that looks inconvenient in the moment is still the rule. If a rule and a shortcut disagree, follow the rule and say so.

## When to use

- **Building a new wallet screen or flow.** Any screen, any flow, any state.
- **Changing any amount, price, balance or chain display.** Even a one-character change to a value cell.
- **Fixing a wallet bug or a layout defect.** Including defects the owner reports from their phone.
- **Auditing the wallet against the owner's standard.** Any audit, deep or shallow, at any viewport.
- **Updating the wallet guide or DECISIONS.md.** Any doc that states how the wallet is built.
- **When the owner gives a new order about the wallet.** Record the order as a rule with its reason before building.

Do not use this skill for other projects. Do not use it to re-decide anything the owner has already decided. Do not use it to build a different wallet.

## Inputs the skill expects

- The exact owner order or programme brief, in the owner's words.
- The screen and the viewport under test (390, 412, 1280).
- The wallet state under test (watch-only, with wallet, locked, unlocked, loading, empty, error).
- The base commit on main the work starts from.
- A fresh detached worktree on mild-elm for the work.

If the owner order is missing, ask for it before building. If the viewport is missing, test all three. If the wallet state is missing, test every state.

## Workflow 1: Build or change a wallet screen

1. Read this skill, the relevant DECISIONS.md sections, and the relevant guide sections before touching code.
2. Work in a fresh detached worktree off origin main on mild-elm, on one short-lived branch for the programme.
3. Put the fix in the actual files, never only in a note or a report.
4. Run the gates on the changed files (tsc, build, Vitest, ESLint). Never weaken a gate.
5. Verify in live preview before claiming anything works (see Workflow 2).

## Workflow 2: Verify in live preview

1. Serve the dev build and open it in a real browser at 390, 412 and 1280.
2. Drive the flow end to end with real clicks. A page mounting is not a test.
3. Check every state: loading, empty, loaded, error, locked, unlocked, watch-only, with wallet.
4. Screenshot before and after at each width. Check each screenshot by eye for clipping, overlap and truncation.
5. Confirm real values against real chain data where the flow touches a balance, a price or a transaction.
6. Only report a fix as done when the live preview confirms it. Code existing is not proof. A coordinator claiming it is not proof.

## Workflow 3: Merge and republish

1. Rebase on latest main before merging. Re-run the gates on the rebased tip.
2. Merge fast-forward, one commit, push, and verify with ls-remote.
3. Delete the branch after the merge.
4. Republish the live site after every merged fix (Node 22 first, npm ci at root and apps/web, build in apps/web, load keys from .bawa-payment-keys, rsync dist, copy index.html to 404.html, push HEAD to gh-pages, verify the live root serves the new bundle and the old bundle count is zero).
5. Docs-only merges need no republish.

## Display

- A nil token amount shows `0` like a normal value. When any chain receives a token the value updates. Clicking the amount sorts the chain with the highest amount to the top. (MEMORY.md Bawa token display, owner 2026-12-08, token-sort REPORT)
- A failed or expired feed contributes nothing to the hero total and marks the total Partial, never zero. When nothing is priced the hero reads Unavailable, never `$0.00`. Partial is a small badge on its own line under the figure, never inside the figure. (CREATE-THIS-SPEC §7, §15.6, DECISIONS §68)
- A chain with no balance source shows no balance, never zero-as-balance, never a placeholder. (CREATE-THIS-SPEC §0.4)
- Failed balance rows stay visible, never vanish. Show Balance unavailable or Could not load balance plus a Retry control for that row only. A failure never blanks the rest of the list. The one exception is a no-address or devnet-no-tokens row, which renders as zero, because a Retry for it could only fail again. (CREATE-THIS-SPEC §9)
- No wallet plus no amount means show `0` or an honest empty state, never a Retry button. On /assets with no wallet the list is hidden entirely. The empty state says why and offers Create or Import. (CREATE-THIS-SPEC §15, DECISIONS §14, DESIGN-SYSTEM §1)
- Hide-balance masks everything that names the money: the figure, the split line, watch-only header totals, every row amount and fiat value, and switcher menu totals. The per-unit price stays visible, because it is public market data, not the user's money. (DECISIONS §68)
- List amounts cap at 6 decimals, truncate, never round up. Dust that would truncate to zero keeps its first 2 significant digits. The detail screen keeps full precision. (DECISIONS §68)
- Zero-amount transactions show `0 ETH` and `$0.00`. (MEMORY.md detail-proportion)
- A fresh `$0.00` wallet shows the quiet note Nothing here yet, receive on any chain to get started, only when all balances loaded zero and nothing failed. A partial `$0.00` shows the failure note instead. (DECISIONS §22)
- The hero wallet-switcher is a borderless button, not a native select, width-to-content, 44 px tall, under the Portfolio balance caption and above the figure. It always renders, even with one wallet. Tap opens a bottom sheet on mobile or a 26 rem dropdown on desktop listing every wallet with its own real total, then Add wallet and Manage wallets rows. (CREATE-THIS-SPEC §9, DECISIONS §62, §68)
- The combined hero total is vault plus all watched wallets together. The hero follows the wallet switcher. All wallets shows the combined total, one wallet shows that wallet's own total. A watch-only total is never mixed into the vault total. (CREATE-THIS-SPEC §9, §15.6, DECISIONS §51)
- On the dashboard, the hero copies a watched address when no vault address exists, labelled Watch-only. /assets shows a Watch-only balances. They can't send. banner with a Manage watched wallets link. A watched address is never a send source. With no vault but watched addresses, the root renders the Dashboard, not Welcome. (CREATE-THIS-SPEC §9, DECISIONS §46)
- Recent Activity sits at the top of the dashboard with its own See all link. The Breakdown section was removed, because it duplicated information the user could not act on. (CREATE-THIS-SPEC §15.6, DECISIONS §10)
- Recent Activity preview shows at every width, mobile included. History merges per chain as it lands, with counted progress Checked N of M chains, never a stuck spinner. (DECISIONS §68)
- The NFTs view says No NFTs yet, one plain line, an honest empty state. Do not describe it as a gallery, a collection, or a loading state. There is no NFT indexer in the app. (CREATE-THIS-SPEC §15.7, DECISIONS §44)
- Unknown chains and tokens get their own Unknown chain or Unknown token states, never a crash. (CREATE-THIS-SPEC §15.7)
- Popular chains was removed from the homepage by owner order and must not be re-added. (CREATE-THIS-SPEC §15, DESIGN-SYSTEM §7)
- Keep the Assets screen search filter bar in a restyle. Restructure around it. It is the wallet's filter rail. (CREATE-THIS-SPEC §15, §15.7)
- Balance-first order on every screen that shows money: total, then the money actions, then the list. Never settings, marketing or secondary lists above the balance or the primary action. (DESIGN-SYSTEM §1)
- One primary action per screen, in coral, at thumb height, bottom of the content or sticky above the bottom nav, never at the top, never hidden behind a menu. The primary action is the only coral-filled element on its screen. (DESIGN-SYSTEM §1)
- Real assets, never placeholders: real chain and token logos, real balances from a real source, real prices. A missing logo gets the paper-disc fallback, never a yellow square with a ticker, never an emoji, never a grey box. (DESIGN-SYSTEM §1)
- Price card: the scan tile is removed from the homepage quick actions, now 5 tiles (Send, Receive, Swap, Buy, Copy, one row desktop, 3+2 below). The price card top right has three small 32 px borderless icons: eye (hide and unhide balance, wired to hideBalance state, persisted), scan (to /send?scan=1), reload (refreshes prices and balances, spins and disables while refreshing). The reload icon is the one refresh control. The two Refresh buttons are removed. (MEMORY.md UI polish next phase, 2026-12-08)
- Hero hollow: a desktop-only At a glance panel (Chains with funds, Tokens held, Largest chain with amount and percent). Masked when hide-balance is on. Grid 616+352 px became 552+416 px. Activity cap 10 became 16 rows. Activity truncation 10 of 10 rows became 0. (MEMORY.md detail-proportion, 2026-12-08)
- A first preview must use the real site's assets with only the prescribed changes applied, never wireframe-grade placeholders. Verify design passes visually before reporting. (CREATE-THIS-SPEC §15, MEMORY.md)
- The rail void remains (2,225 px became 1,429 px at 1280). Closing it fully would need a second rail module or moving the rail. Both were declined with reasons. Do not re-attempt without a new owner order. (detail-proportion REPORT)
- Receive (about 500 px) and Settings (about 450 px) voids below the footer remain. They are short pages. Nothing honest fills them without inventing content. (detail-proportion REPORT)
- Assets at 390: the first row is still cut 35 px. It reads as normal peeking, not a defect. (detail-proportion REPORT)
- Dust tail: funded rows worth less than $0.01 collapse behind N holdings worth less than $0.01, Show, collapsed by default. Zero-balance rows are not dust. (detail-proportion REPORT)
- Token grouping: one token name, no cross-chain duplicates, grouped by canonicalTokenSymbol. The detail view holds the per-chain breakdown. (ui-docs-20h REPORT §5.5 to §5.8)
- Tokens and NFTs are switchable (Tokens + NFTs tabs, same row and level). (ui-docs-20h REPORT §5.5 to §5.8)
- Sidebar Development activity is kept as text, fixed with whitespace-nowrap, no wrap. (detail-proportion REPORT)
- Disabled Send and Swap discs are muted surface, not opacity-40. (detail-proportion REPORT)
- Hide zero balances pressed state is sun rgb(255,217,59), not coral. (detail-proportion REPORT)
- The owner ordered single-column stacked layouts throughout on 2026-12-04: every section full-width, one below another. Two-column layouts with a right-hand column are not wanted. The desktop dashboard two-column grid is the standing exception: it was rebalanced on 2026-12-08 (552+416 px), not removed. (ui-ux-redo-2 PROGRESS, detail-proportion REPORT)
- Receive Share and Manage sit at 1.00 viewports with scroll 0 at 390, 412 and 1280. (receive-fit REPORT)
- Mobile chrome tax is 370 px (0.44 viewports) on every mobile page: footer 93 + main pb 96 + sticky nav 69 = 258 px, plus 112 px residual. Measure against it when fitting a mobile screen. (deep-audit-5 REPORT)
- Swap genuinely cannot fit one viewport. Collapsing From and To would hide primary controls. (deep-audit-5 REPORT)
- Mobile bottom nav stays at 5 slots, standing owner decision. (audit-12h-2 REPORT)
- Hide-zero defaults ON. (deep-audit-2)
- Allocation bar has a 4 px floor. (deep-audit-2)
- The all-zero summary judges balances, not fiat. (deep-audit-2)

## Sorting and grouping

- Clicking a token amount sorts the chain with the highest amount to the top, with a ↓ marker. A second click restores the default order. (MEMORY.md Bawa token display, owner 2026-12-08, token-sort REPORT)
- Sort on the exact numeric amount (BigInt, decimals-normalised via compareSummedAmounts), never the formatted string. (token-sort REPORT)
- Sort on true values even when hide-balance masks the display. Zero rows sit last among ready rows. Loading and failed rows sit last. (token-sort REPORT)
- Click the amount cell itself. No new button or column. (token-sort REPORT)
- The asset list groups rows, one row per token per chain. USDC on Base and USDC on Ethereum are separate rows with their own names, never merged into one ambiguous line. (CREATE-THIS-SPEC §15.7)
- One token name, no cross-chain duplicates. (MEMORY.md 20h)
- Filter bar order: search (name, symbol, chain, or contract address), Refresh balances, Add token, Hide zero balances. Hiding zero balances removes the `$0.00` rows rather than presenting them as money the user holds. (CREATE-THIS-SPEC §15.7)
- The watch-only section no longer filters by enabled chains. (DECISIONS §68)
- Grouping identical transaction rows is skipped with reason: collapsing distinct transactions hides individual hashes and dates and removes their detail-screen path. (detail-proportion REPORT)
- Amounts cap at 6 decimals for display. The full value is kept in the title tooltip. (deep-audit-4 lane-c)
- Converted amounts cap at 6 decimals with ≈ when trimmed. Exact amounts never gain one. QR and wallet carry the exact value. Never round up. (ui-ux-redo-2 PROGRESS)
- Funds paid to a rotated address (index 1 or higher) are invisible in dashboard, rows, hero and history. Only the main address is fetched. A quiet note sits by the New address rotation control: New addresses come from the same phrase. Funds sent to an earlier address still belong to this wallet, but the dashboard only shows your main address on each chain. (DECISIONS §22)

## Prices and loading

- A genuine zero shows `$0.00`. A funded holding with no price shows No price, never a fabricated `$0.00`. (token-sort REPORT)
- While a price feed is in flight the value cell reads Loading…, never a false 0 or a premature No price. The correct signal is price.kind === 'missing'. (token-sort REPORT)
- A literal `$0.00` on funded-unpriced rows needs the owner's explicit override. It is left for the owner's word. (token-sort REPORT)
- Zero-amount transaction rows show `0 ETH` and `$0.00`. Non-zero rows keep no fiat. There is no historical-price source. Valuing past transactions at today's price would invent value. (detail-proportion REPORT)
- Do not depend completely on CoinGecko. Price stack in order: CoinGecko first, then CoinLore, then DexScreener, then TonAPI (TON) and Coinbase (LTC). Only chains whose quote is not fresh reach the fallbacks. (CREATE-THIS-SPEC §7)
- Never a guessed price. A chain no source prices keeps its expired or error CoinGecko entry. A token whose only pairs fail the DexScreener liquidity gate (at least $50,000 USD liquidity and, when present, pair at least 1 hour old) is unavailable (thin-liquidity), shown as Price unavailable and excluded from the portfolio total. (CREATE-THIS-SPEC §7, §0.4)
- Stale-price wording: a quote past its 10-minute freshness (MAX_QUOTE_AGE_MS) reads Price expired. A failed or missing quote reads Price unavailable. The row label shows the quote's real source, never a hardcoded provider. (CREATE-THIS-SPEC §7)
- Never price from a thin pair. A low-liquidity pair must not dominate the total. (CREATE-THIS-SPEC §7)
- DexScreener trap: use the implied price priceUsd / priceNative, NOT priceUsd itself (that is the base token's price). (CREATE-THIS-SPEC §7)
- Rejected live, do not re-add without fresh evidence: Binance (geo-blocked 451, .us quotes a frozen pre-delisting FTM about 16x too high), CoinPaprika (frozen FTM quote, free tier personal-use only), CoinCodex (returns not_trading_anymore), Kraken (no CORS header). (CREATE-THIS-SPEC §7)
- Keyless CoinGecko is rate-limited to about 5 calls/min per shared IP. The optional VITE_COINGECKO_DEMO_KEY is compiled into the public JS bundle. It is not a secret, so never put a paid key in a VITE_ variable. The production answer (a small price proxy under the owner's control) needs the owner's word and is NOT built here. (CREATE-THIS-SPEC §7)
- Asset price chart: CoinGecko once. A 429 goes straight to the Coinbase candles fallback (no re-hit of a rate-limited endpoint). Network, timeout or provider failure retries CoinGecko once after a 1 s backoff, then falls back. Fewer than two points from either source is unavailable. Never invented points or a flat line through one price. The chart footer names the source that served. (CREATE-THIS-SPEC §7.2)
- Loading performance (owner order 2026-11-29): first paint about 120 to 200 ms. Repeat-visit shell plus cached data under 1 s is the honest target. First-visit FCP under about 2.5 s Slow 4G. (DECISIONS §72)
- Live balances poll every 45 s (BALANCE_POLL_INTERVAL_MS = 45_000) while a portfolio screen is open. Pause while the tab is hidden. The poll is also the bounded auto-retry. A failed balance never silently counts as zero. (CREATE-THIS-SPEC §9)
- /track address-activity auto-retries transient failures up to 3 attempts (ACTIVITY_MAX_ATTEMPTS = 3) with 1 s then 2 s backoff, showing Retrying, attempt N of 3. A non-transient failure (Indexer unavailable) is one attempt only, then the honest error. (CREATE-THIS-SPEC §9)
- History loading is counted progress (Checked N of M chains) and rows stream in as chains settle. Never a stuck spinner. (CREATE-THIS-SPEC §9, DECISIONS §68)
- Loading is a skeleton, never blank. Error is inline at the field plus a focusable summary, never toast-only. Success is confirmed in place with the hash and amount shown. Pending is labelled pending, with the hash linkable. (DESIGN-SYSTEM §1, §8)
- Every list row needs its failure states drawn: token rows six states (default, loading, stale price, hidden balance, zero balance, unsupported network), activity rows four (pending, confirmed, failed, replaced). Loading is a skeleton matching the final text width (no layout shift) plus a stale-price marker when prices are late. Errors teach: a distinct message per error type, plus a retry that does not reset the form. (WALLET-UI-TEMPLATES §5, §6)
- Self-throttling: 4 concurrent network calls on refresh, 3 read retries then stop, 1,100 ms between TonCenter requests, prices fresh for 10 minutes with no polling timer, DexScreener batched at 30 addresses per call. (FREE-PAID-GUIDE §7)
- Free-tier exhaustion playbook, in order: read the error (429 is rate limit, wait then retry, the wallet already retries 3 times with back-off, 401/403 is key problem, 402/451 is paywall or geo-block, not a limit), check the free key first, check the second endpoint, check the fallback source, only then pay, for the exact chain. Do not jump to paying. (FREE-PAID-GUIDE §6.5)
- A price or limit in the guide is a snapshot with a check date. If the provider's page disagrees with the guide, the page wins and the guide must be corrected. Never supply a revised price without a source check. (FREE-PAID-GUIDE §8)
- The hero ticker never counts from `$0.00` on first load. The hero must not jump when the live figure replaces the cached one. (perf-research REPORT, ui-next-phase-redo REPORT)
- Hero and watch divergence: the hero is systematically one sample behind (stateful NumberTicker plus hold). Unification fix: plumb Dashboard's already-computed watched-side total into AssetRows as a prop, render both figures through the same NumberTicker from the same target, switch the ticker from useEffect to useLayoutEffect. (deep-audit-4 REPORT)
- Failed history is NOT empty history: failed history shows history unavailable plus Retry, never silent omission. (bughunt-v2 token-gaps-remote REPORT)
- Send token picker: before first token pass there is no entry. It shows Loading balance… while unsettled, 0 <SYMBOL> once settled, Balance unavailable only for a row that genuinely failed. (deep-audit-3 REPORT, deep-audit-4 lane-b)
- Devnet prices show mainnet per-unit values BY DESIGN. Only fiat valuation is suppressed. (redo2-residuals REPORT)
- Market-stats absent on WETH detail is a dead feed or egress window, not a viewport effect. Do not file it as a defect. The page correctly shows the named error states with Retry buttons. Spot price falls back to DexScreener and stays internally consistent. (deep-audit-4 lane-a REPORT)
- Failure is named once: a failed history is named once in the list banner (quiet dash in price cell, failure named once). (token-sort REPORT §1)
- Bundle budget: total JS at most 6,000,000 bytes. No silent re-baseline. An over-budget commit records owner decision needed. (perf-research REPORT, bughunt-v2 usable-lane-e-shamir REPORT)

## Navigation and layout fit

- Viewports to verify: 390, 412 and 1280 px (live-preview loop). The design-system checklist adds 820, 1440 and 1919 px. Mobile (390 px) first. The owner judges on their phone. Desktop is the same content laid out wider, never a different app. (DESIGN-SYSTEM §1, §8, MEMORY.md)
- Shell breakpoint is 980 px (--breakpoint-desktop: 61.25rem, Tailwind desktop: variant), shell only. Below 980: mobile layout. At or above 980: sidebar plus desktop header, bottom nav hidden. Do not renumber. (DESIGN-SYSTEM §4.1, DECISIONS §22, §36)
- Desktop content column steps max-w-[1024px] to xl:max-w-[1152px] to 2xl:max-w-[1440px]. At 1919 px the column caps at 1440 px. (DESIGN-SYSTEM §4.1)
- Narrow task screens cap at 480 px: /send, /receive, /import-wallet, /mnemonic-backup, /assets/:chain, /pay, /pay/create. One focused column, centred, at every width. (DESIGN-SYSTEM §4.1)
- Receive-fit: excess scrolling means REBUILD the layout so the content genuinely FITS the viewport, not condensing or tightening spacing to cram everything onto one page. Share (and Manage) must sit at 1.00 viewports with scroll 0 at 390, 412 and 1280. (MEMORY.md owner correction 2026-12-06, CREATE-THIS-SPEC §15.4)
- Receive-fit rules, all keyed off isReceiveRoute (pathname === '/receive'): global footer hidden on Receive below desktop, main bottom padding 96 to 24 px on Receive, bottom nav fixed below 430 px on Receive, compact QR 160 to 120 px plus footer tagline sr-only in compact mode. Result: Share bottom 771 px at 390/412, 4 px clear of the nav top (775 px), tappable via elementFromPoint at scroll 0. The 4 px spare is thin: any future Receive content above Share must be measured against it. A regression here is a scroll regression, not a cosmetic one. A new screen needing the same fit must opt into the same predicate explicitly. Do not widen it to a prefix match. (CREATE-THIS-SPEC §15.4, MEMORY.md receive-fit)
- The sticky bottom nav (69 px) covers content at scroll 0. The effective visible viewport on Receive was 775 px, not 844 px. Always check what the nav covers, not just geometry. (CREATE-THIS-SPEC §15.4)
- Content gets pb-24 so the last about 30 px never sits under the bottom nav. No content under the bottom nav or under safe areas. (DESIGN-SYSTEM §4.2, §8)
- Mobile overflow pattern (every dialog and row): a grid item that must not widen gets minmax(0,1fr). A truncating flex child gets min-w-0 and its badge gets shrink-0. A scrollable overlay gets a max-h in dvh plus overflow-y-auto. Measure the dialog's own content, never the document. (CREATE-THIS-SPEC §15.2)
- A fixed dialog needs its own overflow check. The owner's actual phone width, not just 390 px, is a test width. (MEMORY.md)
- Send, Receive, Swap and other multi-step flows use one focused column. Swap was staged into two steps with Get quote reachable. Swap To-chain search must hit the INPUT. (MEMORY.md deep-audit-5)
- Pay-create step 3 went 2176 to 1518 px with collapsed disclosures. Step 1 went 1034 to 844 = 1.00 viewports. Step 2 is accepted long-form at 1.90 viewports. (MEMORY.md deep-audit-5)
- Chrome treatment, padding split: Receive plus short pages pb-6, long pages pb-24. /swap returns to pb-24. (MEMORY.md deep-audit-5)
- Sidebar: 14 links (Money 8, Wallets 2, Settings 3, Project 1). 224 px wide at 980/1280/1440, hidden at 390/820. Do not quote the old 15 or 11 figures. (DECISIONS §52)
- Android touch targets: 48 dp minimum for action buttons. 40 dp minimum for overlay controls. Back chevron 34 dp. Spacing: 16 dp side gutters, 16 dp gaps between blocks, 8 dp inside rows, 12 dp in the action row, 96 dp bottom padding on scrolling columns with a pinned action row. 8 dp grid. (WALLET-UI-TEMPLATES-ANDROID §10)
- Web touch targets: primary actions and nav items at least 44 x 44 px. Icon-only controls at least 44 px hit area even if the visible glyph is smaller. Mobile inputs at least 44 px tall. Never shrink the hit area to fit. Shrink the visible content instead. (DESIGN-SYSTEM §2.5, §8)
- Send watch-only gate: Back to Home link added to all three gate branches. Focused-flow shell untouched (no sidebar or nav restoration). (detail-proportion REPORT)
- Add Token: no chain selector. Detect the token directly from name, ticker or contract. (ui-docs-20h REPORT §5.3)
- The Verified badge lives ONLY in the Add Token flow, removed from list rows and asset detail. (ui-docs-20h REPORT §5.3)
- Unlock page: single password option only. PassphraseField component removed. (ui-docs-20h REPORT §5.9)
- Forgot-password message corrected: forgetting password recovers nothing. Recovery is seed phrase only. (ui-docs-20h REPORT §5.9)
- Live site deep routes cannot return 200 on GitHub Pages (/bawa/receive returns 404, body byte-identical to root, 404.html is a copy of index.html). No code change can fix it. Host change needed (owner decision) or accept 404 on deep links. (fix-audit-2 REPORT M-25, audit-redo REPORT P4-138)

## Colours

- Style B (owner pick, 2026-11-27): polished financial style everywhere. Flat, hairline, tabular, real semantic colour. Illustration only for brand moments, plus a tiny bounded fraction of the paper/comic theme (Welcome illustration, at most one small brand touch per screen). Money screens (dashboard, asset rows, Send, Receive, Swap, recovery phrase) go fully polished. This supersedes the 2026-11-20 drawing-illustration rebuild order and its four-colour cap. The cap no longer governs new work. (CREATE-THIS-SPEC §0.3, DECISIONS §34, MEMORY.md)
- Style B mechanics: uniform 8/10/12 px radii, 1 px hairline ink borders, no hard shadow, no wobbly radius, no squiggle underline, no dashed connector, no highlighter on money. Baloo 2 is off money figures (dashboard hero and Send review amount are tabular Inter). Done by changing the SHARED-component defaults to flat (Card radius="flat" + borderWidth="hairline", Button/Alert flat defaults true). Never per-screen prop threading, which leaves stragglers. (DECISIONS §42)
- No new colours except via an owner decision recorded in DECISIONS.md. No gradients, no glass, no dark mode (Bawa is a light-paper app, QR Template A dark teal is inside the card only, not a dark-mode precedent). No wobbly radii, no 2 px ink borders, no hard shadows, no squiggle underlines, no dashed connectors, no highlighter on money. No emoji as icons. No grey placeholder boxes where a real asset belongs. No Lorem ipsum. No invented balances, prices or fees. No hover-only controls. No focus-ring removal. No zoom disabling. No second Create wallet button. No Popular chains. No Retry where there is nothing to retry. No new npm dependency without an owner decision (bundle budget). (DESIGN-SYSTEM §7)
- Semantic colour: green --bawa-success #177245 (5.85:1), red --bawa-error #B42318 (6.46:1), grey --bawa-muted #5B5850 (6.98:1), light-green tint --bawa-success-surface #E7F3EA (green on it 5.22:1). Green on sun is only 4.32:1, so green text never sits on sun. Success surfaces use the tint. Warning stays sun plus ink (no amber literal). Colour is never the only signal: 24h change keeps its + or - sign, errors keep role="alert" text. (DESIGN-SYSTEM §7)
- A hand-drawn wobbly border survives only in deliberately scoped brand moments (QR card templates, Welcome illustration, at most one small brand touch per screen). (audit-redo REPORT P4-009)
- QR colours: Receive and QR gradients do not look good at all. Fix them properly (owner order 2026-11-29). The colour fix itself worked. Do not re-do the colours. Template A field exactly #011F29, hairline #2A4A52, coral copy disc #FF6B4A, muted #A7C4C1. 12 of 12 QR decodes. What is still wrong is structure and proportion, not colour: in-app Template A card is a 921 px tall slab (h/w 2.84) vs Bitget compact square-ish card (h/w 1.05). (qrcolour-deep-a REPORT)
- Dark mode is not an inversion job. It needs the owner's sign-off on a dark palette (brand is light cream, chosen deliberately by owner). No dark theme exists. (audit-12h-2 REPORT G-16, audit-redo REPORT G-16)
- The Android theme is still on direction-04 tokens. Open item, owner decision pending (Style B not yet applied to the Android theme). (audit-redo REPORT F-27)
- System link colour: text-link deep coral #C23A1D is deliberate. The Activity Look up a hash or an address red link is left unchanged. Changing one link would break the convention. (detail-proportion REPORT §9)
- Coral is primary-action colour only. Sun means selected or current. (unslop-deep REPORT V-5/V-6)
- Error messages should use text-destructive (#B42318, 6.46:1) so failure is visible as well as announced. This is a finding, NOT yet an owner order. (bughunt-6h lane-a REPORT)

## Copy and wording

- User-visible text is en-GB. Write optimise and customise with an s, never with a z. (MEMORY.md)
- Write as a human would. Short, plain and direct. No marketing fluff and no invented claims. (chat 2026-10-29, owner)
- Never write anything specific to "transaction tracking" anywhere in the repo, the docs or the UI. (MEMORY.md)
- Copy that states a fact must match the code. When the code changes, the copy changes with it. Check the claim against the actual source before writing it. (chat 2026-11-12 source audit)
- Error copy states what happened and what to do next. Never blame the user. A failed load says so honestly, for example "Could not load balance". A silent blank is not an error state. (chat 2026-11-19/20)
- When sweeping versions, update current-version statements only. Keep history exactly as it is. Record ambiguous items instead of guessing. (chat 2026-11-12 version sweep)
- The root README must read professional. Use the skills and the shared repos for charts, diagrams, structure and architecture. (chat 2026-11-21, owner)
- Diagrams must fit properly on both mobile and desktop. README diagrams are static SVGs with the .mmd sources kept in the repo. A diagram that renders on desktop only is not done. (chat 2026-11-21/22, owner)
- AI credit, if any, goes in a small section near the bottom, never at the top. (chat 2026-10-29, owner)
- The repo is a detailed guide, not just a README. Search the whole web for each section, GitHub, Reddit, Medium and other articles, so a reader can go from zero to a working wallet from this repo alone. (chat 2026-10-31, owner)

## Behaviour

- The bar from the very beginning is a mainnet multichain HD wallet generator. The first thing it does is generate a real HD wallet on mainnet across chains. It is not a watch-only panel and not a testnet mock. (chat 2026-11-19, owner)
- Auto-lock is optional and defaults to OFF. The vault stays unlocked by default unless the owner turns it on. The setting lives on /security as a toggle plus a duration picker with Immediately, 1 minute, 5 minutes, 15 minutes, 1 hour and 1 day. (chat 2026-11-21, owner)
- Never lock the user out of viewing. Balances, addresses, price, xpub, token balances and history stay visible when locked. The lock disables only the action row. (Deep Audit 4 A-F1 REPORT)
- Fix problems directly in the repository. Do not stop at reporting them. (chat 2026-11-20, owner)
- Prices are a display job as well as a fetch job. A feed can return 200 with fresh quotes while nothing renders a per-unit price. Render a per-unit price on every row including zero-balance rows and locked rows. Never hide the feed state. (chat 2026-11-20/21)
- Never invent a balance, price or fee. A missing fact is OPEN, not a number. (MEMORY.md)
- A funded holding with no price feed shows "No price", never a fabricated $0.00. While a price is still loading it reads "Loading…", never a false 0. (owner 2026-12-08)
- Send validates before it signs. No broadcast path runs in development without the owner's separate authorisation. (MEMORY.md)
- Name all files and folders properly so their purpose is clear from the name. Use the skills for README and docs, diagrams and architecture, diagnostics and design. (chat 2026-11-19, owner)

## Testing and verification

- Verify in the live preview at 390, 412 and 1280 before claiming anything. A desktop pass is never proof for mobile. (owner 2026-12-08, MEMORY.md)
- Re-verify the design in the live preview yourself so you understand what the layout lacks. Then fix the problems shown in the shared screenshots. (chat 2026-11-20, owner)
- Verify what the tunnel actually serves, not just the build on disk. A preview can serve the wrong build while the code on disk is right. (chat 2026-11-19)
- If the first open shows "Page not found", reload once. The tunnel caches the first response. (chat 2026-11-19)
- A page mounting is not a test. Deep testing means every route and screen, flows end to end, real values against real chain data, error paths and edge cases. (owner 2026-12-08)
- Check the live browser preview to understand a request better. Never repeat a browser text report's specifics without checking its attached screenshot or saved page, which is the ground truth. (ALIGNMENT_SYNTHESIS)
- Run the gates before pushing. Typecheck, build, Vitest and ESLint must all pass. A lane that skips gates is not done. (standing rule)
- Verify a claimed fix first-hand. A coordinator's word is not evidence. Code presence, tests and lane reports are never evidence on their own. Nothing counts as done until it has been seen working in a live preview. (ALIGNMENT_SYNTHESIS)
- When a check keeps failing, diagnose the flagged object itself and fix the block rather than re-asking. (MEMORY.md)
- Keep progress visible with a progress bar during long sessions. Silent stretches draw check-ins. (MEMORY.md)

## Merge and publish

- One short-lived branch per programme, deleted after merge. Keep branches few. Create a branch only when it is important and cannot live in an existing branch. (owner 2026-11-20, MEMORY.md)
- A branch is not storage. It is only a name pointing at a commit. If a file matters, transfer it into a surviving branch instead of keeping a branch alive for it. (chat 2026-11-19, owner)
- Push what is done and what is remaining, shown as pointers. (chat 2026-11-20, owner)
- Rebase on latest main before merging and re-run the gates on the rebased tip. One commit, fast-forward, push, verify with ls-remote, then delete the branch. (task brief)
- Republish the live site after every merged fix. Never ask about it again. Docs-only merges need no republish. (owner 2026-11-29)
- Present a proposed fix and its rationale before applying it, unless the owner already ordered the fix. A "check again" means check and report first. (MEMORY.md fix-review rule)
- Never create new GitHub repos or branches without asking first, except where an authorised programme pattern requires its short-lived branch. (MEMORY.md)
- Nothing gets pushed without first-hand verification. Push only on the owner's word where the programme requires it. (chat 2026-10-29)
- This chat is Bawa only. Do not bring up Wulu, SpaceHunter, Nova Shop or job hunt unless the owner asks by name. (chat 2026-11-20, owner)

## Security

- No real crypto moves in development except on the owner's separate authorisation. Read-only mainnet tests only. Fresh test seed phrases and private keys are for testing only and are never funded with real mainnet funds or production keys. (MEMORY.md)
- Never record or repeat any credential, password, seed phrase, private key or API key value. This skill file contains no secrets at all. (task brief)
- The mnemonic chain uses Node crypto.randomBytes, a secure CSPRNG. CVE-2023-31290 is absent. There is no vulnerability to patch. Verify absence first-hand before claiming it. (chat 2026-11-12)
- M-35 funding was declined by the owner. The isolated credentials were destroyed with a 3-pass overwrite plus delete, and verifyNoCopies passed. Never fund the retired addresses or funds strand. (chat 2026-11-12)
- The captcha/ folder stays. DA-162 and DA-174 are not removed. M-12 is open. (MEMORY.md)
- A missing fact is OPEN, not a number. Never invent keys, endpoints, prices or values to fill a gap. (MEMORY.md)

## Chains and registry

- 30 chains are payable and history-verified. The registry holds 87 chains and 149 entries. (MEMORY.md)
- The validate-registry CI test hardcodes 148 entries against a registry of 149. The one-line fix is offered and awaits the owner's word. Do not apply it without that word. (ALIGNMENT_SYNTHESIS)
- 9 of the top 30 chains by TVL are missing from the registry. Adding them or recording the decision is open. (MEMORY.md)
- Chain rows show a real address format, a real balance and a real price. Nothing is mocked. (chat 2026-11-19)
- Derivation is BIP-39 with a 24-word phrase and BIP-32/44 paths on the Trust Wallet Core WASM engine. Do not change the derivation path without an owner decision. (DECISIONS §1-§9)
- Chain logos come from Trust Wallet assets. Never invent a logo and never use a grey placeholder box where a real asset belongs. (DESIGN-SYSTEM §7)

## Devnet

- Watch-only is mainnet-only by owner decision 2026-11-23. Devnet is not threaded through watch-only. (MEMORY.md)
- Devnet serves 56 test networks. The owner ordered 2026-12-08 that all chains be added, and the devnet-chains programme carried it out. (MEMORY.md, main ac1b6769)
- The devnet E1 exception is left alone and expires 2027-02-20. Do not re-raise it. (MEMORY.md)
- Devnet is for testing only. No real funds and no mainnet keys ever touch it. (standing rule)

## Keys, providers and free/paid

- Hands-on Muse only, 0 Sol calls, for Bawa. Astra is delisted. Opus is permanently disregarded. Do not substitute another model without the owner's explicit pick. (MEMORY.md, ALIGNMENT_SYNTHESIS)
- 20 free providers are verified. Provider keys are approved but their values have not been provided. Never invent a provider key or endpoint. (MEMORY.md)
- Free before paid. The DefiLlama harvest and the free-infrastructure guide are the authority for free sources. Paid options are documented with their cost, never assumed. (docs/DEFILLAMA.md, docs/FREE-INFRASTRUCTURE.md)
- The DefiLlama Pro sign-in is left alone on owner order 2026-12-08. Do not pursue it. (MEMORY.md)
- The DefiLlama harvest is complete with 5,000 of 5,000 yield charts, 9,197 of 9,197 protocols, 441 chains and 476 stablecoins. Do not push raw harvest data into Bawa git. Long-term storage is an open decision. (MEMORY.md)

## Superseded rules (do not follow)

- Drawing-illustration rebuild with a max cap on colours (owner 2026-11-20). Superseded by Style B, the owner pick of 2026-11-27. The cap no longer governs new work. (DECISIONS §34)
- Sol 6.1 at max reasoning for all substantive work (owner 2026-11-21). Superseded 2026-12-01: "Ignore both models, muse is best for now." Hands-on Muse only. (MEMORY.md)
- Astra as the working model. Superseded. Astra is delisted and out of credit on both APIs. (MEMORY.md)
- The API balance stop rule said stop if the API goes below $1 and never switch to API 1 (owner 2026-11-21). Superseded by hands-on Muse only. No external-model work runs at all. (MEMORY.md)
- Stored-key auto-unlock. Superseded. Auto-lock is optional and defaults to OFF. (chat mining)
- The two-step sign-offline flow. Superseded by the single-step flow. (chat mining)
- BSC and Base exclusion from the payable set. Superseded. Both chains are payable now. (chat mining)
- Forced vault lock. Superseded. The lock is an option, not a requirement. (chat 2026-11-21, owner)
- The stopped fix-everything programme (owner order 2026-12-01). It stays stopped in any form. Do not restart it under another name. (MEMORY.md)

## Settled (do not re-raise)

- Watch-only is mainnet-only. The devnet E1 exception is left alone and expires 2027-02-20. (MEMORY.md)
- DefiLlama Pro sign-in is left alone. (MEMORY.md)
- QR Template A colours are fixed. Do not re-do the colours. What is still wrong is structure and proportion, not colour. (qrcolour-deep-a REPORT)
- Style B is the style. Polished financial everywhere, illustration only for brand moments. (DECISIONS §34)
- The stopped fix-everything programme stays stopped. (MEMORY.md)
- M-35 funding is declined and the addresses are retired. (chat 2026-11-12)

## Declined or open (needs the owner's word)

- Validate-registry test fix, 148 to 149. One line, offered, not applied. (ALIGNMENT_SYNTHESIS)
- 54 broken links left by the audit deletion. (ALIGNMENT_SYNTHESIS)
- P-01 pending-transaction outbox. E2E-19 registration. (MEMORY.md)
- Payer-page live-browser verification for BSC and Base. (ALIGNMENT_SYNTHESIS)
- Token-gaps code carry-over. (ALIGNMENT_SYNTHESIS)
- 9 missing top-30 registry chains plus Hyperliquid L1 partial. (MEMORY.md)
- Provider keys are approved but values not provided. Relay proxy. The 4 history-blocked chains pick. (ALIGNMENT_SYNTHESIS)
- Android theme still on direction-04 tokens. Style B not yet applied to the Android theme. (audit-redo REPORT F-27)
- Detail and proportion residuals are a rail void about 1,429 px, Receive and Settings below-footer voids, vault re-measure not done, and Assets at 390 first row still cut 35 px. (detail-proportion REPORT)
- ScanIcon disc unification. D-03 decision. D6 model limit of one address per chain. Q3 no beforeunload guard on vault creation. M4 live broadcast verification blocked. (MEMORY.md)
- Unresolved tension, recorded not resolved: the 2026-12-05 README security line says vulnerability reporters must use private reporting, not public GitHub Issues, while the 2026-11-18 F-064 owner decision says keep the current GitHub issues only. Both are recorded as stated. (chat mining)
- Live deep routes cannot return 200 on GitHub Pages. A host change is needed or 404 on deep links is accepted. That is an owner decision. (fix-audit-2 REPORT M-25)

## Decision frameworks

- Fix directly when the fix is in the actual files, needs no new colour, no new dependency, no new branch and no real funds. Fix it and verify it in the live preview. (chat 2026-11-20)
- Stop and ask about anything involving money, keys, mainnet broadcast, new colours, new dependencies, new branches or repos, or a push the programme did not already authorise. (MEMORY.md)
- If a rule in this file conflicts with a newer owner order, pause and flag the conflict before acting. The newest explicit owner order wins. Record it in DECISIONS.md. (ALIGNMENT_SYNTHESIS)
- If the owner is unreachable on a gated decision, record it as OPEN and continue with ungated work. Never guess the decision. (standing rule)
- If a price has no feed, show "No price". Never substitute another chain's price or a stale price. (owner 2026-12-08)
- If the live preview is down, verify the build on disk and say plainly that the preview check is still owed. Never claim preview verification you did not do. (chat 2026-11-19)
- The verification bar is a live preview at 390, 412 and 1280, green gates and a first-hand check. Anything less is not done. (owner 2026-12-08)

## Common mistakes

- **The stale preview.** You verify the build on disk while the tunnel still serves the old build. The code looks right and the preview is wrong. Check what the tunnel actually serves, and reload once if the first open shows the old build. (chat 2026-11-19)
- **The desktop-only pass.** You check 1280, call the layout done, and the owner opens it on a phone. Desktop is never proof for mobile. Verify 390 and 412 as well, plus the owner's actual phone width. (owner 2026-12-08)
- **The wireframe mock.** You build a preview with grey placeholder boxes instead of the real assets. The owner rejected that as way below the live site. Use the real product photos, category art and chain logos with only the prescribed changes applied. (MEMORY.md)
- **The report-only fix.** You find problems, write them up, and change nothing. The owner ordered fixes directly in the repository, not reports about them. (chat 2026-11-20, owner)
- **The invented zero.** A holding with no price feed gets a fabricated $0.00 because a number looks tidier than words. That is false. A funded holding with no feed shows "No price". A price still loading reads "Loading…". (owner 2026-12-08)
- **The branch attic.** You keep branches alive because a file happens to live on one. A branch is only a name pointing at a commit. Move the file into a surviving branch and delete the branch. (chat 2026-11-19, owner)
- **The colour tweak.** You change a colour because it looks better to you. Colour changes need the owner's explicit word, recorded in DECISIONS.md. The QR Template A colours are fixed and are never re-done. (MEMORY.md)
- **The coordinator's word.** You report work done because a coordinator said so. A coordinator's claim is not evidence. Verify first-hand in the live preview before reporting anything as done. (ALIGNMENT_SYNTHESIS)

## Files

- docs/WALLET-BUILD-SKILL.md is this file. The enforceable rules for building the wallet.
- docs/DECISIONS.md is the decision record, sections 1 to 83. Every owner decision that gates work lives here.
- docs/CREATE-THIS-SPEC.md is the build spec, sections 0 to 32. The authoritative layout, fit and proportion rules.
- docs/DESIGN-SYSTEM.md and docs/STYLE-GUIDE.md carry tokens, radii, semantic colour and contrast values.
- docs/TESTING.md and docs/SECURITY.md carry the test gates and the security posture.
- docs/DEFILLAMA.md, docs/FREE-INFRASTRUCTURE.md and docs/FREE-PAID-GUIDE.md carry free and paid provider guidance.
- docs/WALLET-UI-TEMPLATES.md and docs/WALLET-UI-TEMPLATES-ANDROID.md carry the template rules for web and Android.
- docs/inventory.md is the doc register. Every doc in the repo is listed here with its count.
- README.md is the root README. Professional, diagrams as static SVGs with .mmd sources kept.
- apps/web is the wallet app. apps/android is the Android template.

## Available connectors

- GitHub. Repo work, branches, pushes and verification against the remote.
- Firecrawl. Wallet UI research and web research through its API.
- Browserless. Live page fetches through its built-in residential proxy.
- The local skill library on the VM holds 1,408 skill files plus a manifest. Read SKILL.md files directly on the machine and report the skills actually used.

## Websites

- The live site is <https://pr3eve6ti2o.github.io/bawa/>
- The repo is <https://github.com/Pr3eve6ti2o/bawa>
- Trust Wallet Core on GitHub holds the WASM engine and the chain asset logos.
- CoinGecko is the price feed.
- DefiLlama holds yields, protocols, chains and stablecoins.
- Phantom, OKX, Bitget and Rabby wallets: layout references. Android takes inspiration from Phantom, OKX and Bitget but stays simple and professional like theirs.

## Alternatives

- If a rule in this file conflicts with a newer owner order, follow the owner order and record the conflict in DECISIONS.md.
- If a prescribed template does not exist for a UI surface, do not invent one. The guide explains the surface and the next builder creates their own. (chat 2026-11-06, owner)
- If a gate cannot run because a tool is missing, record it as SKIP with the reason. A SKIP is not a PASS and not a failure. (chat 2026-11-12)
- If a pointer's source is unclear, say so in the file rather than stating it as fact. Do not invent pointers. (task brief)

## Verification checklist

- Live preview checked at 390, 412 and 1280.
- Typecheck, build, Vitest and ESLint all pass.
- No secret anywhere in the diff.
- Nil amounts show 0. Genuine zero reads 0 with $0.00. No-price holdings show "No price". Loading shows "Loading…".
- Clicking the amount sorts highest first with a down arrow marker. A second click restores the default order.
- No content under the bottom nav. No overflow at any width.
- Copy is en-GB. No "transaction tracking" wording anywhere.
- Branch deleted after merge. Live site republished after a code fix.

## Sources

- Bawa side chat, 1,102 turns, 2026-10-29 to 2026-12-08. Mined as chat-pointers.md with 771 pointer bullets. Three owner-content gaps are recorded there, not filled in.
- MEMORY.md, read in full at 826 lines. Mined as docs-pointers.md with 230 pointers.
- DECISIONS.md sections 1 to 83, and the guide docs CREATE-THIS-SPEC sections 0 to 32, DEFILLAMA, FREE-INFRASTRUCTURE, FREE-PAID-GUIDE, WALLET-UI-TEMPLATES, WALLET-UI-TEMPLATES-ANDROID, DESIGN-SYSTEM, STYLE-GUIDE, TESTING and SECURITY.
- Programme reports: 274 report-family files, 74,199 lines. Mined as reports-pointers.md with 278 pointers. Two pointers are flagged there with source unclear.
- Format models: the Muse-local skill template, the shopping, flight-booking and restaurant-reservations SKILL.md files, writing-skills, write-a-skill, and the simplify-software.org study of 1,792 skills. Mined as format.md.
- Mining files are the full traceability record: ~/workspace/bawa-wallet-skill/mining/ holds format.md, docs-pointers.md, reports-pointers.md and chat-pointers.md.
