# Bawa wallet build skill

> **Android — 2026-12-24 merge (canonical, supersedes starter text):**
> `apps/android` is now the full Bawa Android wallet — native
> Kotlin/Compose, package `com.bawa.wallet`, app name **Bawa wallet**,
> 0.11.0 / versionCode 66, self-custodial (create/import, vault, send,
> swap, history, prices, NFTs, approvals, watch-only), no backend, no
> embedded keys. It replaced the watch-only starter; starter-era
> claims below (watch-only, no on-device creation, SDK 35, bundled
> 95-chain registry copy, 381 tests) are history. Android counts are
> its own: 29 EVM built-ins + custom networks, the non-EVM set in
> `apps/android/README.md`, 377 main Kotlin, 3,863 unit `@Test`,
> 1,358 androidTest `@Test`, 49 files in `ui/screens/`. Limits: ZEC receive-only,
> BTC broadcast unproven, no funded mainnet proof claimed for the
> merge. Build: JDK 17 + SDK 36, `cd apps/android && ./gradlew
> :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` or
> `bash scripts/verify.sh`. Canonical skill:
> `.agents/skills/perfect-android-wallet/SKILL.md`. Map:
> `apps/android/CODEBASE-GUIDE.md`; state: `apps/android/README.md`.

A new agent building the Bawa wallet will get the visible behaviour wrong in ways that pass every automated check. The wallet only counts as right when the owner can see it working on their phone at 390, 412 and 1280 pixels. This skill records the owner's exact rules for display, sorting, prices, loading, navigation, colours, copy, behaviour, testing, merging and publishing, with the reason for each rule, so a new agent builds what the owner already approved instead of re-deciding it.

This skill builds, fixes and audits the Bawa self-custodial multi-chain HD wallet and its guide. Use when building or changing any wallet screen, fixing a wallet bug, auditing wallet UI, or updating the wallet guide.

Violating the letter of these rules is violating the spirit of these rules. A rule that looks inconvenient in the moment is still the rule. If a rule and a shortcut disagree, follow the rule and say so.

Entry route: to build, start at `docs/BUILD-WITH-PROMPTS.md` (the ordered prompt sequence); for the rules, `AGENTS.md` then `docs/CREATE-THIS-SPEC.md` (§0–§33) then this skill; to route a request, `WALLET_BUILDER.md`; for the map, `docs/index.md`. Every entry document agrees on this route — one that does not is stale.

## Standing rules

- **No fake money, no fabricated prices.** Never invent a balance, price, fee or total. A missing fact is OPEN, not a number. A funded holding with no price feed shows "No price", never a fabricated $0.00. While a price is still loading it reads "Loading…", never a false 0. A chain no source prices keeps its expired or error entry. A token whose only pairs fail the liquidity gate is unavailable and excluded from the portfolio total. (owner 2026-12-08, CREATE-THIS-SPEC §7)
- **Verify against the live build before claiming anything.** A desktop pass is never proof for mobile. Code presence, tests and lane reports are never evidence on their own. Nothing counts as done until it has been seen working in a live preview. (owner 2026-12-08)
- **The 23-point wallet standard, plus price alerts as the 24th point, is the bar every wallet screen is judged against.** (CREATE-THIS-SPEC §15, DECISIONS §71)
- **The engineering bar is company grade.** Drive technical work with algorithms from mathematics, finance and marketing to reach company grade — a standing quality bar beyond feature completion. (MEMORY.md, M2-002)
- **Locked state (DECISIONS §61 D6): when the vault is locked, hide derived addresses, clear balances and history, and disable the action row. Watch-only xpubs and addresses stay visible. The vault xpub stays in state and storage (locking is not a security boundary for public xpubs — it hides them from the screen for privacy), but exporting it returns null while locked and the Wallets screen says "Unlock your vault first".** (DECISIONS §61 D6, docs/wallet-lifecycle.md:38, apps/web/src/state/wallet-context.tsx:4483–4493, apps/web/src/state/wallet-context.tsx:4514)
- **No real crypto moves in development except on the owner's separate authorisation.** Read-only mainnet tests only. Fresh test seed phrases and private keys are for testing only and are never funded with real mainnet funds or production keys. (MEMORY.md)
- **If a rule here conflicts with a newer owner order, pause and flag the conflict before acting.** The newest explicit owner order wins. Record it in DECISIONS.md. (ALIGNMENT_SYNTHESIS)
- **This skill file contains no secrets at all.** Never record or repeat any credential, password, seed phrase, private key or API key value. (task brief)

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
- A fresh detached worktree for the work. If the owner order is missing, ask for it before building. If the viewport is missing, test all three. If the wallet state is missing, test every state. (Corrected 2026-12-11: the build VM is stopped, out of credits on the Minute June account; the build VM is the Bawa VM by owner order 2026-12-09, reached by `VM exec --region fra`, Node 22 at `~/node22`.)

## Workflow 1: Build or change a wallet screen

1. Read this skill, the relevant DECISIONS.md sections, and the relevant guide sections before touching code.
2. Work in a fresh detached worktree off origin main on the build VM, on one short-lived branch for the programme.
3. Put the fix in the actual files, never only in a note or a report, run the gates, then verify in live preview (Workflow 2). Never weaken a gate.

```bash
cd apps/web && npm run typecheck && npm run build && npm test && npm run lint
```

Read the output like this: typecheck prints nothing on a pass and fails on a single type error; build must end with "Palette audit passed" and a total JS under 6,000,000 bytes; Vitest prints a passed count (5,334 passed, 5 skipped, 217 files on 2026-12-16, iteration 32 full run; mocked E2E green in CI, manifest E2E-20) and exits 0; lint prints nothing on a pass. Any non-zero exit is a FAIL, not a warning to waive.

## Workflow 2: Verify in live preview

1. Serve the built dist statically and open it in a real browser at 390, 412 and 1280.
2. Drive the flow end to end with real clicks. A page mounting is not a test. Check every state: loading, empty, loaded, error, locked, unlocked, watch-only, with wallet.
3. Only report a fix as done when the live preview confirms it. Screenshot before and after at each width, and check each screenshot by eye for clipping, overlap and truncation.

```bash
cd "$(git rev-parse --show-toplevel)/apps/web/dist"
setsid nohup python3 -m http.server 4173 > /tmp/bawa-serve.log 2>&1 < /dev/null &
sleep 2
curl -s -o /dev/null -w "root %{http_code}\n" http://127.0.0.1:4173/
curl -s http://127.0.0.1:4173/$(ls assets/index-*.js | head -1) | md5sum
md5sum $(ls assets/index-*.js | head -1)
pkill -f "[h]ttp.server 4173"
```

Read the output like this: root must be 200, and the two md5sums must be identical (the served JS is the built JS, 308a86ce… on 2026-12-08). Never use vite preview for verification: it 404s /bawa/assets/*.js with base /bawa/. A /bawa/ subpath request against this root-base serve 404s by design.

## Workflow 3: Merge and republish

1. Rebase on latest main before merging. Re-run the Workflow 1 gates on the rebased tip.
2. Merge fast-forward, push, and verify with ls-remote. Delete the branch only after the live site is verified (immediately for docs-only merges).
3. Republish the live site after every merged fix. Docs-only merges need no republish.

```bash
git fetch origin && git rebase origin/main
git checkout main && git merge --ff-only <branch>
git push origin main
git ls-remote origin main
# Run only after the live site is verified (docs-only merges: now).
git push origin --delete <branch>
git ls-remote origin <branch>
```

Read the output like this: the first ls-remote must show main at the new merge hash; the second must print nothing (the branch ref is gone). (The dead branch name this block previously hardcoded is removed — substitute the branch you actually merged.)

The republish sequence, complete and in the form the landed 2026-12-11 republish used (the full procedure with rollback is in `docs/BUILD-WITH-PROMPTS.md`):

```bash
export PATH=<node22-bin>:$PATH   # a Node 22 toolchain first on PATH
npm ci && cd apps/web && npm ci
# Load keys from the payer-keys file outside the repo; never print a value.
set -a; . "$HOME/.bawa-payment-keys"; set +a
for k in VITE_ANKR_API_KEY VITE_NODEREAL_API_KEY VITE_COINGECKO_DEMO_KEY; do
  eval "test -n \"\$$k\"" && echo "$k set" || echo "$k MISSING"
done
BAWA_REQUIRE_PAYER_KEYS=1 npm run build   # strict payer-key guard: fails keyless
# Verify keys are baked by count only (files containing each key), never by value.
rsync -a --delete --exclude=.git --exclude=.nojekyll dist/ <gh-pages-worktree>/
cp <gh-pages-worktree>/index.html <gh-pages-worktree>/404.html
git -C <gh-pages-worktree> push origin HEAD:refs/heads/gh-pages
# Expect about a minute of CDN lag, then verify: live root 200 on the new
# bundle, superseded bundle 404, 0 page errors at 390 / 412 / 1280.
```

If the keys file or a key is missing, stop — a keyless build silently drops the keyed history and price paths. (Recorded in full 2026-12-11, closing the earlier "rsync target not recorded" state.)

## UI-upgrade current rules (2026-12-12, batches 0-16, DECISIONS §98-§115)

These supersede any older rule below that contradicts them; the dated
rules stay as the record of what was decided then.

- **Primitives first.** PageHeader (one h1), SettingsSection/Row,
  StatusChip, EmptyState, ErrorState (Retry), SegmentedControl,
  AddressField, PasswordField, StatusLine, Stepper and Disclosure in
  `ui/components/patterns.tsx`. Do not hand-roll headings, chips or
  empty states.
- **One status signal per surface**, vocabulary Loading… / Partial /
  Partial total / Unavailable / Retry (+ No price). A zero total with
  a failed balance is $0.00 with a Partial total chip (no '+' suffix); genuine zero is clean $0.00 with no chip.
- **Price streaming default-on** (unset = cex, off disables, pools
  opt-in, no memecoin leg, $50k pool floor). REST stays settled truth.
- **Buy is /buy**, hidden while unconfigured, readiness chips when
  configured, selected-chain destination, pk_-only MoonPay, honest
  pop-ups. Payer-key guard strict on republish.
- **Security/API grouped**, type-DELETE, one API-key card, Advanced
  for Verify/xpub. **Receive plain QR**, network-first. **Creation**
  calm stepper, equal Welcome actions, private-key import refused.
- **Home/nav:** four actions, day change from fresh quotes, search,
  hide-small, More sheet modal. **NFTs:** 38 checked live / 55 not (40 wired; Hedera unavailable for a fresh address)
  checked, labelled display items from a watch address when none
  owned, pinned image origins, no floor prices.
- **Send/Swap/Activity/Track/Alerts, Networks/Wallets:** disclosures
  mount long lists only when opened, green on-switches, route
  aliases /activity, /whats-new, /settings.
- **A11y/perf/E2E:** 44 px targets, 14 px meaning text, focus traps,
  route titles, latin fonts (20 files), hidden-tab polling guards,
  mocked E2E green with manifest entries per surface.
- **Payment/backup/lock (batch 13):** segmented token mode and
  expiry, plain payer QR, quiet polling (no Checking/Last checked
  line while auto-check runs), success only on on-chain
  confirmation, the API key states it gates nothing server-side
  today and anyone with a page link can open it; backup warnings
  once, replacing shown shares asks first; lock, asset detail,
  add token and transaction detail at the 14 px floor with one
  text-2xl h1 per screen.
- **Final recheck (batches 14-17):** skeleton headings match the
  real screen (one text-2xl h1), interactive text meets the 14 px
  floor, inline explorer links carry a visible focus outline,
  transaction detail says Transaction hash, and current-state
  lines carry no commit or bundle pin (pins stale on publish and
  fail CI; dated pins live in DECISIONS). A CI step that pipes
  test output to tee must set pipefail, or a failing suite
  reads green; showcase count changes must update every
  anchor that names the old count. Trusted-executable
  tests must use controlled fixtures, never the ambient
  interpreter or PATH node: CI toolcache directories are
  group-writable and rightly refused by the trust check.
- **Engine split:** web 4.11.1, tools 4.11.1, Android 4.8.4. Tests and
  fixtures must anchor to the right tree; a fixture without the web
  pin fails the registry validator by design.

## Decision frameworks

- **Bundle budget 6,000,000 bytes total JS.** An over-budget commit records owner decision needed. Never silently re-baseline the budget. (perf-research REPORT)
- **Live balances poll every 45 s while a portfolio screen is open; pause while the tab is hidden.** (CREATE-THIS-SPEC §9)
- **/track address-activity auto-retries transient failures up to 3 attempts with 1 s then 2 s backoff.** A non-transient failure is one attempt only, then the honest error. (CREATE-THIS-SPEC §9)
- **Visible status vocabulary is Loading… / Partial / Partial total / Unavailable / Retry, plus No price for a funded unpriced holding.** Price expired, Price unavailable, Updating, Refreshing and Retrying are not visible copy (UI-upgrade batches 5, 7, 8); the underlying freshness facts stay in detail text for assistive technology. (CREATE-THIS-SPEC §7)
- **Allocation bar has a 4 px floor.** (deep-audit-2)
- **Touch targets: 48 dp minimum for action buttons on Android, 44 px minimum on web.** Never shrink the hit area to fit; shrink the visible content instead. (WALLET-UI-TEMPLATES-ANDROID §10, DESIGN-SYSTEM §2.5)
- **Fix directly** when the fix is in the actual files, needs no new colour, no new dependency, no new branch and no real funds. Fix it and verify it in the live preview. (chat 2026-11-20)
- **Stop and ask** about anything involving money, keys, mainnet broadcast, new colours, new dependencies, new branches or repos, or a push the programme did not already authorise. (MEMORY.md)
- **The verification bar is a live preview at 390, 412 and 1280, green gates and a first-hand check.** Anything less is not done. (owner 2026-12-08)

## Common mistakes

### The stale preview

- **Mistake:** You verify the build on disk while the tunnel still serves the old build.
- **Why it happens:** The code looks right and the preview is wrong.
- **Instead:** Check what the tunnel actually serves, and reload once if the first open shows the old build. (chat 2026-11-19)

### The desktop-only pass

- **Mistake:** You check 1280, call the layout done, and the owner opens it on a phone.
- **Why it happens:** Desktop feels like the whole app.
- **Instead:** Verify 390 and 412 as well, plus the owner's actual phone width. Desktop is never proof for mobile. (owner 2026-12-08)

### The wireframe mock

- **Mistake:** You build a preview with grey placeholder boxes instead of the real assets.
- **Why it happens:** Placeholders are faster than real assets.
- **Instead:** Use the real product photos, category art and chain logos with only the prescribed changes applied. The owner rejected wireframe-grade placeholders. (MEMORY.md)

### The report-only fix

- **Mistake:** You find problems, write them up, and change nothing.
- **Why it happens:** Writing feels like progress.
- **Instead:** Fix problems directly in the repository. The owner ordered fixes, not reports about them. (chat 2026-11-20, owner)

### The invented zero

- **Mistake:** A holding with no price feed gets a fabricated $0.00 because a number looks tidier than words.
- **Why it happens:** A blank or a word feels unfinished.
- **Instead:** A funded holding with no feed shows "No price". A price still loading reads "Loading…". (owner 2026-12-08)

### The branch attic

- **Mistake:** You keep branches alive because a file happens to live on one.
- **Why it happens:** The branch feels like storage.
- **Instead:** A branch is only a name pointing at a commit. Move the file into a surviving branch and delete the branch. (chat 2026-11-19, owner)

### The colour tweak

- **Mistake:** You change a colour because it looks better to you.
- **Why it happens:** Taste feels like a reason.
- **Instead:** Colour changes need the owner's explicit word, recorded in DECISIONS.md. Receive is one plain QR card since batch 3; the template colours survive only in the PNG exporter and are never re-done there. (MEMORY.md)

### The coordinator's word

- **Mistake:** You report work done because a coordinator said so.
- **Why it happens:** A report reads like evidence.
- **Instead:** A coordinator's claim is not evidence. Verify first-hand in the live preview before reporting anything as done. (ALIGNMENT_SYNTHESIS)

## Files

- docs/WALLET-BUILD-SKILL.md is this file, the router. It states what the skill is, the standing rules, the workflows, and where each rule lives.
- docs/wallet-build-skill/display.md — screens, value cells, lists, sorting, Send/Receive flows, QR codes, accounts, rotation and import.
- docs/wallet-build-skill/prices-loading.md — price sources and fallback order, failure triage and reason tokens, token verification, freshness and operating rules.
- docs/wallet-build-skill/navigation-layout.md — screens and routes, viewports, fit, nav, sidebar and touch targets.
- docs/wallet-build-skill/style-copy.md — colours, tokens, copy, docs writing rules, voice, templates, type and accessibility.
- docs/wallet-build-skill/process.md — gates, live-preview verification, deep testing bar, fix review and decisions, branches, merges and publish, vault/secrets/signing, recovery, verification method, docs rules, audit toolchain, release gates, signing ceremony, fees and swap.
- docs/wallet-build-skill/chains-providers.md — chains, registry, derivation, engine, WASM, providers, broadcast and tokens.
- docs/wallet-build-skill/status.md — what is done and settled versus what is still open and needs the owner's word.
- Start-here doc set: AGENTS.md, then llms.txt (generated, never hand-edited), then docs/index.md, then CREATE-THIS-SPEC.md. Docs are organised by Diátaxis; docs/index.md is the map, files are NOT moved into quadrant directories. (docs/index.md:21-23)
- The canonical spec is docs/CREATE-THIS-SPEC.md (§0–§33). Decisions live in docs/DECISIONS.md as dated sections; a new note never claims a section number (the coordinator assigns numbers at merge). Evidence labels are exact: DOCUMENTED_NOT_TESTED and IMPLEMENTED_AND_VERIFIED (plus the other labels in process.md); never soften one into another. The phase-to-skill routing table lives in AGENTS.md §7: read it before starting any phase. docs/README-FULL.md is a verbatim historical snapshot: do not edit it. Diagram rules: at most 9 nodes, both SVG and Mermaid formats by owner order 2026-11-23, every box traced to a real file. (docs/index.md:9-11, docs/review-rules.md:121-123, docs/DOCUMENTATION.md, chat 2026-11-21/22, owner)
- docs/DESIGN-SYSTEM.md and docs/STYLE-GUIDE.md carry tokens, radii, semantic colour and contrast values. docs/TESTING.md and docs/SECURITY.md carry the test gates and the security posture.
- docs/DEFILLAMA.md, docs/FREE-INFRASTRUCTURE.md and docs/FREE-PAID-GUIDE.md carry free and paid provider guidance. docs/WALLET-UI-TEMPLATES.md and docs/WALLET-UI-TEMPLATES-ANDROID.md carry the template rules for web and Android.
- docs/inventory.md is the doc register. Every doc in the repo is listed here with its count. README.md is the root README. Keep it professional.
- apps/web is the wallet app. apps/android is the Android template.

## Available connectors

These connectors and paths belong to the original agent environment. They are not part of this repository. Use your own equivalents.

- GitHub — `/opt/hatch/connectors/github/CONNECTOR.md` — for repo work, branches, pushes and verification against the remote.
- Firecrawl — `~/workspace/custom-connectors/custom.firecrawl/CONNECTOR.md` — for wallet UI research and web research through its API.
- Browserless — `~/workspace/custom-connectors/custom.browserless/CONNECTOR.md` — for live page fetches through its built-in residential proxy.
- Use `muse.connector_search` to find other connectors and `muse.skill_search` to find related skills.
- If nothing here fits, look on the web for a maintained API or MCP server and set it up with Custom Connectors and MCPs (`/opt/muse/skills/custom-connector-setup/SKILL.md`), or build a custom connector.

## Websites

- The live site is <https://pr3eve6ti2o.github.io/bawa/> — carry the live root URL into the browser task; verify the live root serves the new bundle and the old bundle count is zero after a republish.
- The repo is <https://github.com/Pr3eve6ti2o/bawa> — carry the repo URL; verify the remote main hash with ls-remote after a push.
- Trust Wallet Core on GitHub holds the WASM engine and the chain asset logos — carry the engine version (4.11.1 web/tools, Android AAR 4.8.4) and the WASM hash; verify the pin, not the master branch.
- CoinGecko is the price feed — carry the /simple/price batched call and the 10-minute freshness rule; verify a quote is fresh before citing it as a price.
- DefiLlama holds yields, protocols, chains and stablecoins — carry the harvest figures (9,197 of 9,197 protocols); verify against the harvest record, not a fresh scrape.
- Phantom, OKX, Bitget and Rabby wallets are layout references — carry the named layout pattern, not the brand; verify the pattern against the live wallet, never copy branding, text or code. Android takes inspiration from Phantom, OKX and Bitget but stays simple and professional like theirs.

## Alternatives

- If a prescribed template does not exist for a UI surface, do not invent one. The guide explains the surface and the next builder creates their own. (chat 2026-11-06, owner)
- If a gate cannot run because a tool is missing, record it as SKIP with the reason. A SKIP is not a PASS and not a failure. (chat 2026-11-12)
- If a pointer's source is unclear, say so in the file rather than stating it as fact. Do not invent pointers. (task brief)

## Swap and signing safety build rules

Build these into every swap, approval and signing path, web and Android:

- Bind each provider response to the request: source and destination chains, source and destination tokens, source amount and recipient all match before a quote is shown as executable. An approval spender is named and pinned for token sources.
- Decode before signing. EVM swap calldata carries both the source amount and the minimum-received words, and never an approve, transfer, approval-for-all, NFT-transfer or Permit2 selector at any nesting level. Solana provider transactions decode instruction by instruction: the fee payer is the account, authority-changing instructions refuse, native and token outflows stay within the reviewed quote, and the prioritisation fee is capped. TON order payloads decode to their jetton amount and destination, the jetton bound is on the sum across messages, every message target is bound, and expiry is capped at one hour; the STON.fi path is opt-in gated while decode coverage grows.
- Simulate the exact transaction before signing — swap, approval and provider-built Solana transactions alike — and refuse on revert or when simulation cannot run.
- Cap fees at the source: gas price and UTXO rate ceilings, a reviewed-maximum compare at execution, and a fresh review when the fee rises materially. Bitcoin plans at the picked tier, verifies every prevout against its previous transaction, and keeps a hard fee ceiling.
- Keep approvals exact-amount, show the current allowance amount at review, and treat a pre-existing larger allowance as a review fact.
- Refuse EIP-7702 type-4 transactions and authorisation lists; surface a delegated account (0xef0100 code) before signing.
- Typed-data signing requires the domain chain id to match the connected network, names the verifying contract (canonical Permit2 for Permit2 grants), flags unlimited and long-lived permits, and marks truncated fields as truncated.
- Message signing is domain-separated per chain; a raw-digest signer is reachable only from reviewed transaction intents inside the wallet.

## Verification checklist

- Live preview checked at 390, 412 and 1280.
- Typecheck, build, Vitest and ESLint all pass.
- No secret anywhere in the diff.
- Nil amounts show 0. Genuine zero reads 0 with $0.00. No-price holdings show "No price". Loading shows "Loading…".
- Clicking the amount sorts highest first with a down arrow marker. A second click restores the default order.
- No content under the bottom nav. No overflow at any width.
- Copy is en-GB. No "transaction tracking" wording in docs or UI copy (the phrase survives in one place in production code, apps/web/src/wallet/tracker.ts:2, a pre-existing exception — do not copy it into docs).
- Branch deleted after merge. Live site republished after a code fix.

## Reading order

- display.md — load when building or changing any wallet screen, value cell, list or sort, or when judging whether what the owner sees on their phone is right.
- prices-loading.md — load when touching a price, balance, feed, poll, retry, chart, history load or loading state.
- navigation-layout.md — load when fitting a screen, dialog, nav, sidebar or viewport, or when judging whether a screen fits at 390, 412 and 1280.
- style-copy.md — load when choosing a colour, token, radius, type size, icon or button, or when writing any user-visible text in the wallet or the guide.
- process.md — load when verifying, merging, publishing, or handling keys, funds or mainnet. Also load it before starting any programme of work on the wallet.
- chains-providers.md — load when adding a chain, provider or key, when touching derivation, devnet, watch-only, history or payments, or when a provider stops answering.
- status.md — load when a rule's standing is in doubt, before re-raising anything the owner has already decided, or when asked what still needs the owner's word.

## Sources

- Bawa side chat, 716 turns firmly verified for the second deep redo (620 side-chat from saved JSONs + 33 Astra chat 1 + 42 Astra chat 2 + 21 VM chat), 2026-10-29 to 2026-12-08, plus 2 hand-attested side-chat turns and 1 unverifiable Main-chat turn (719 claimed in total). The first redo's 736 was corrected −17 (AC2 50→42, VC 30→21); the Lane B2 recount report has no surviving file, so the 42 and 21 rest on first-hand live re-paging, and the 2 hand-attested side-chat turns share identical attestation (same unsaved live page, index line only — no saved page, DB lookup times out), so there is no surviving basis to call one of them firmly verified and the other weak; the first redo's 621 firm / 1 weak split is not re-derivable. The Main-chat +1 has no eseq, content or date and the DB path times out, so it stays unverified. Mined as chat-pointers.md with 466 pointer bullets.
- MEMORY.md, read in full at the 834-line file (106 pointers M2-001–M2-106), plus December daily files (45 pointers D2-001–D2-045). Mined as memory-pointers.md with 345 pointers (399 bullets including error bullets, open-item bullets and honesty notes) in the first redo; the second redo re-mined the 834-line file.
- DECISIONS.md sections 1 to 109 (sections 98-109 are the UI-upgrade programme, 2026-12-12), and the guide docs CREATE-THIS-SPEC sections 0 to 33, DEFILLAMA, FREE-INFRASTRUCTURE, FREE-PAID-GUIDE, WALLET-UI-TEMPLATES, WALLET-UI-TEMPLATES-ANDROID, DESIGN-SYSTEM, STYLE-GUIDE, TESTING and SECURITY.
- Programme reports: 538 inventoried, 538 processed line by line by the rule-based extractor — not a claim that a human eyeballed all 136,615 lines (the 3 Section D the build VM files the second redo called unreadable are readable on the build VM and were read in the deep-verification round 2), mined as reports-pointers.md with 1,232 pointers in the first redo; the second redo re-mined 23,322 pointers plus 3 contradictions. Docs: 146 inventoried, 146 read (153 at the current HEAD including the 7 skill references), mined as docs-pointers-core.md (431), docs-pointers-rest1.md (658), docs-pointers-rest2.md (529), docs-pointers-rest2x.md (307), docs-pointers-rest3.md (308): 2,233 pointers in the first redo; the second redo swept a further 1,334 pointers across 27 docs. Daily files November/September: 63 files, 7,821 pointers across three series — narrative D3-001–D3-7254 (7,254), machine D3-M001–M566 (566) and hand D3-H001 (1) — not a contiguous D3-001–D3-7821 range. Format models: the Muse-local skill template, the shopping, flight-booking and restaurant-reservations SKILL.md files, writing-skills, write-a-skill, and the simplify-software.org study of 1,792 skills. Mined as format-evaluation.md.
- The mining trace lives outside the repo at ~/workspace/bawa-wallet-build-skill-redo2/mining/ (reports-ledger.md, memory-ledger.md, daily-ledger-nov-oct-sep.md). The first redo's trace lives at ~/workspace/bawa-wallet-build-skill-deep-redo/mining/ (chat-pointers.md, memory-pointers.md, reports-pointers.md, docs-pointers-core.md, docs-pointers-rest1.md, docs-pointers-rest2.md, docs-pointers-rest2x.md, docs-pointers-rest3.md, truncated-turns.md, code-verification.md, format-evaluation.md, reports-inventory.md, docs-inventory.md). Neither is in the repo; the counts above are the record.
