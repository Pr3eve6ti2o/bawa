# Bawa wallet — Design System

> **2026-12-24 merge (canonical):** design system for the Bawa
> Android wallet (`apps/android`, `com.bawa.wallet`, Bawa wallet).
> Tokens live in `ui/Theme.kt`; package rules in `AGENTS.md` here;
> canonical skill `.agents/skills/perfect-android-wallet/SKILL.md`.

(impeccable `document`/`extract` artefact, from Theme.kt and
the shipped screens, 2 Dec 2026; extended with the
ui-ux-pro-max Fintech/Crypto profile during the professional
programme; **rewritten 4 Dec 2026 at the close of the DEEP
UI rebuild (DU-0…DU-8) so every section describes the
shipped app.** Where an older section's rule is still in
force it is carried verbatim; superseded text is removed,
not annotated. The closing critique is in CRITIQUE.md; the
rebuild's closing report is
`research-ui-deep/DEEP-UI-CLOSING.md`.)

## Identity

- **Brand colour:** indigo → violet. Hero gradient
  `BrandColors` #4F46E5 → #7C3AED. Primary #4F46E5 (light) /
  #818CF8 (dark). The gradient is reserved for the portfolio
  hero, the mascot's world, and primary moments — never as a
  general background.
- **Mascot:** the owl (Phase 2) — one character, indigo
  family, readable at 48 px; appears on the launcher icon
  (three user-switchable variants, G31c), onboarding, empty
  states and success screens. Never inside send/swap review
  flows (sober surfaces).
- **Voice:** plain words, numbers first, no hype. "You send
  0.25 ETH", never "You're about to make a transaction!".

## Colour roles (Material 3 scheme + semantic tokens)

| Role | Light | Dark | Notes |
|---|---|---|---|
| background | #F7F7FC | #0B0B17 | MK-3: one-hue indigo ladder (see below); near-OLED dark |
| surface | #FFFFFF | #12121F | |
| surfaceVariant | #EBEBF4 | #1B1B2B | pills, tracks, chips (surface2); the widget row step |
| surface3 (surfaceContainer) | #DFDFF0 | #242438 | sheets, dialogs, menus (G6, GPT-06 §3) |
| divider (outlineVariant) | #D5D7E8 | #30304C | hairlines — a real divider token, never surfaceVariant (G6) |
| scrim | 40% black | 70% black | sheet/dialog dimming (G6) |
| Success (MK-3 muted) | #3E6B57 | #679C85 | success STATES only (confirmed, connected, current) via `successColor()` — never price movement; Scallop's #5C8678 is the character reference, per-theme siblings clear the 4.5:1 floor it misses |
| Gain (price up) | #157454 | #20C080 | price movement only (G6 split, GPT-06 §3; light darkened for 4.5:1 pill contrast — G6 addendum) |
| Loss (price down) | #C02539 | #F05060 | price movement only — not the error red (light darkened likewise) |
| Warning | #E8A33D | same | caution states |
| error (scheme) | #B3261E | #F2B8B5 | failed, danger states — never price movement |
| Muted text | onSurfaceVariant role | same | never raw grey hex in components |

Per-chain dots: `ChainColors` (ETH #627EEA, Base #0052FF, ARB
#28A0F0, OP #FF0420, Polygon #8247E5, BNB #F0B90B). Colour is
never the only signal — every coloured state also has a word or
an icon (ui-ux-pro-max charts/data rule).

## Type scale (Theme.kt AppTypography)

**Typeface: Inter, bundled** (V11, 3 Dec 2026) — official
rsms/inter v4.1 static TTFs at weights 400/500/600/700 in
`res/font/`, byte-for-byte unmodified, SIL OFL 1.1 (licence at
`assets/licences/Inter-OFL-1.1.txt`; provenance + SHA-256 pins
in `branches/V11-inter-font.md`). Bundled because Android's
"system Roboto" is OEM-substituted on several skins, changing
digit widths and `tnum` support — a wallet's numbers must
render identically on every phone. Applied through the
Typography styles only; glyphs Inter lacks (emoji, CJK) fall
back to the platform chain (Roboto/system) unchanged.

headlineLarge 36/44 SemiBold (totals, prices — G1/GPT-06
heroTotal token) · headlineMedium
28/36 SemiBold (review amounts) · headlineSmall 24/32 SemiBold ·
titleLarge 22/28 SemiBold · titleMedium 16/24 Medium (row
titles, stat values) · bodyLarge 16/24 · bodyMedium 14/20 ·
bodySmall 12/16 (never smaller for content) · labels 14/12/11
Medium. Amounts always SemiBold or stronger; secondary text is
muted by colour role, never by shrinking below bodySmall.
Name-bearing headings render through `asHeading()` (ADJ /
QA-022, below): the scale's `tnum` swaps the hyphen for its
tabular glyph and compounds read spaced — figures keep
`tnum`, names drop it.

**Type rationing (DU-0):** a screen's styles are drawn only
from {headline (one use), title, body, label}; section
headers are the SectionLabel component (below).

## Shape & spacing

Shapes: 6 / 10 / 16 / 20 / 28 dp (extraSmall→extraLarge); hero
and pills use extraLarge; cards, where they survive, use large.
Spacing scale (closed): 4 / 8 / 12 / 16 / 24 / 32 dp — layout
containers own spacing, leaf components don't add their own.
Screen padding 16 dp; section gaps 24 dp (G6 — one deliberate
rhythm at the top level of a screen; inner groupings stay
tighter); row vertical padding 12 dp. Flow rhythm (DU-8):
24 dp between regions, 12 dp inside a region; primary actions
in a flow are 52 dp.

## Depth ladder (DU-0 — the shipped depth system)

Depth is a closed scale of four rungs, named by role — never
a per-screen mood. Tokens: `Depth` / `DepthColors` /
`depthColor()` in Theme.kt, pinned by DesignTokenTest; the
rungs are the Material roles themselves, restated as a
contract.

| Rung | Role | Light | Dark | Used by |
|---|---|---|---|---|
| 0 Flat | page + data rows | background #F7F7FC | #0B0B17 | all list screens |
| 1 Raised | the one widget per screen | surface #FFFFFF + hairline | surface #12121F + hairline | hero (gradient exception), QR card, position card; the home widgets' surface |
| 2 Sheet | sheets, dialogs, menus | surfaceContainer #DFDFF0 | #242438 | all sheets |
| 3 Scrim | behind rung 2 | 40% black | 70% black | — |

Rules: hairlines (outlineVariant) separate rows — never a
filled grey box around list content. Elevation shadows are
not used on rung 0/1 in dark (tone carries depth); in light,
rung 1 may take the M3 default 1 dp tonal elevation and
nothing more. The gradient stays reserved for the hero and
brand moments. A surface's rung is decided by its role and
is identical in light and dark.

**MK-3 (5 Dec 2026):** the ladder is now ONE HUE — every
ground a lightness step in the brand indigo (~243°), dark
steps splash #06060E → page #0B0B17 → raised #12121F → row
#1B1B2B → sheet #242438 → hairline #30304C, light mirrored
from white down. The deepest step is the splash background
(`DepthColors.Splash`, wired in values-v31/themes.xml). The
step structure follows the Scallop deep teardown's R1/R8
(widget-proven surface/row pair); the hexes are ours, every
text pairing re-verified ≥ the G6 floor (DesignTokenTest).

**Row grammar** (one shape everywhere): leading visual
(icon disc 40–44 dp or none) · title (titleMedium) ·
optional one-line subtitle (bodyMedium, muted) · trailing
value or chip · hairline. Asset rows, activity rows,
defense rows, settings rows and position rows are all this
row. The token page's history rows were the one recorded
exception (tinted cards) — flattened in Phase 5 (F3); the
contact page's activity rows, the same species, were
flattened by MK-4. No second grammar is sanctioned.

## Components (the shipped vocabulary)

Two closed lists; screens compose these and do not
improvise. v1 lives in Widgets.kt; v2 (DU-0) lives in
`ui/screens/UiKit2.kt` and is fully adopted — every DU
batch landed, so v2 is the current vocabulary, not a
migration in progress.

**v1 (Widgets.kt and friends):**

- **Hero** (Portfolio): gradient, account chip (translucent
  white), caption ("Total · USD"), total, P&L line, freshness
  as quiet text opening Data details, 4 circular quick
  actions. The hero carries no address copy pill (DU-1 —
  the address's home is Receive and the Accounts sheet).
- **QuickAction**: 52 dp circle, white 18% on hero, icon
  24 dp, label beneath; a surface variant (UiKit2) serves
  the token page's action row. Minimum touch target 48 dp
  everywhere (ui-ux-pro-max critical rule).
- **Asset row**: flat, 12 dp vertical padding, TokenIcon
  44 dp, symbol + chain (dot + name) left, balance + fiat
  right, hairline divider (outlineVariant token).
- **Segmented control**: surfaceVariant track, primary pill
  for the active segment (chart ranges, Assets/Collectibles).
  DS-1 (X1): one shared component
  (`ui/SegmentedControl.kt`) and the pill *slides* to the
  active segment — 200 ms ease-in-out (COSS's spec,
  `Motion.SEGMENT_MS`), snapped under reduced motion —
  instead of recolouring in place.
- **Change pill**: gain/loss tint at 12% alpha, ▲/▼ + signed %
  (colour never the only signal).
- **SectionLabel**: the section header on every surface —
  labelMedium in onSurfaceVariant, rendering the label
  exactly as the call site wrote it (P5 retired the
  component's forced `text.uppercase()` — closing-critique
  Finding F1, resolved); call sites own their casing and
  write sentence case (the last pre-uppercased call sites,
  in the NonEvm track, were normalised by MK-4).
- **InfoRow**: label muted left, value right — still used
  inside review/detail layouts; inside *sheets*, SheetFact
  (v2) is the standard.
- **StatusChip** (VU7): the one vocabulary for a state that
  used to be a sentence — tinted pill, word always paired
  with its colour (OK / Partial / Couldn't check / neutral
  fact word).
- **WarningBanner**: tinted surface + coloured text by
  ScreenLevel (SAFE/WARNING/DANGER); the only way warnings
  are rendered anywhere in the app.
- **AddressBlock**: the grouped-address block; tap opens
  the full-address sheet. The one way addresses are shown
  in flows.
- **SwipeConfirm** (VU6, on Bawa's override): armed
  only when every gate/ack of its surface is satisfied;
  the verb-labelled tap CTA always remains beside it.
- **Buttons**: primary actions 48–52 dp tall, full width at
  the bottom of a flow; one primary per screen.
- **Bottom nav**: 5 tabs max, real icons + labels, selected
  tab pill indicator.

**v2 (UiKit2.kt, DU-0):**

- **StripRow** — a hairline-divided strip of 1–3 text cells
  (label · value); the Home status strip's form.
- **HubRow** — icon disc (40 dp) + title + one-line summary
  + chevron; the Settings hub and all sub-screen entries.
- **FilterButton** — one button + active-count badge
  (badge only while facets are active; the count is facet
  groups, never an invented figure), opening the filter
  sheet. Activity's form.
- **SheetFact** — label/value rows inside sheets (the
  DataDetailsContent pattern, generalised): every sheet
  renders its facts as SheetFact rows under at most two
  SectionLabels.
- **DetailsExpander** — a "Details" row that expands in
  place: technical facts (nonce, gas estimate, block
  number, contract address), present but folded. Used on
  the send review and the swap quote.

## Screens as shipped (post-DU shape)

- **Home:** hero (above) → one StripRow (cells conditional
  per HomeStripPolicy, at most three — the strip's form:
  Transactions / Activity / Staked / Network fee /
  Approvals claim slots in that policy's order, Approvals
  permanent; the approvals cell's wording is the scoped
  "None in checked pairs", never "All clear"; the PR-5
  own-life cells — latest activity, staked — summarise only
  the wallet's own read data, and the staked figure the
  strip has no slot for rides the Positions footer row's
  summary instead) → global search → Assets/Collectibles
  segment → flat asset rows. 11 visible elements before
  the first asset row.
- **Token page:** header (icon · name · "SYMBOL · Network"
  · verified word; the header tap opens the identity
  sheet) → price + change pill → chart (icon steppers at
  the plot's right edge; extremes in the readout slot) →
  range control → rung-1 position card (G30 cost-basis
  block inside, wording per its design) → four QuickActions
  (Send/Swap/Receive/Alert) → approvals footer row →
  Market stats as SheetFact rows. 8 elements before the
  chart.
- **Send:** contact chips above the recipient field →
  fields → keypad → one fee line ("Network fee · Standard")
  opening the fee sheet. Review: verdict-first simulation
  presentation (Available folds its paragraph + nonce into
  DetailsExpander; Unavailable/PredictedFailure keep the
  full card on the surface — a warning is never folded).
- **Swap:** panels + working flip → slippage chip inside
  the receive panel → for a held quote: banners on the
  surface, one summary line (rate + fee under the card's
  own condition), DetailsExpander with every detail row,
  minimum received last above the CTA.
- **Receive:** one white rung-1 QR card as hero (network
  chip · 256 dp QR · grouped AddressBlock inside) → the
  network warning strip under the card (the same-address
  fact stated exactly once, in the strip) → Copy outlined,
  Share the filled primary → "Set amount" fold for payment
  requests. BTC/SOL/SPL use the same frame (180 dp QR).
  Entry is the unified asset list (flat rows).
- **Activity:** one slim header line (back · title ·
  export icon) → search field → one FilterButton + one
  filter sheet → flat hairline rows; the notices summary
  chip + Coverage sheet close the list.
- **Positions:** figures first → protocol sections with
  unified headers → ONE chip, "What's included" (state
  suffixes are the policy's own words), opening the
  coverage sheet with every disclosure verbatim → footer
  "Read at HH:mm" (the block number lives in the sheet).
- **Defense:** seven rows in the row grammar under two
  groups ("Before you sign" / "Records"), plain titles,
  StatusChip per row; each row's sheet carries the plain
  title, the technical name where it differs, and the
  detail text byte-identical to the pre-rename text.
- **Settings:** a hub of eleven HubRows with live-value
  summaries (Appearance, Currency) + "Lock wallet now";
  six sub-screens (Security & privacy, Contacts,
  Appearance, Currency, Networks, Advanced) hold every
  control in exactly one home; destructive/rare actions
  sit at the bottom of their sub-screen, never on the hub.
  Global-search focus keys route directly to the owning
  sub-screen.
- **Onboarding/Unlock:** one idea per step (headline +
  ≤1 supporting line + content + ≤1 primary at 52 dp);
  the brand header (mascot + name) appears on Welcome
  only. Unlock: mascot medallion + "Welcome back" + the
  password field's own masking — no separate dots row
  (DU-8 removed it as a duplicate of the field's bullets).
- **Collectibles:** Assets-grammar toolbar count line →
  search + chain chips → name-only tiles → "Hidden items
  (N)" footer row; the designed empty state (mascot +
  "No collectibles yet" + Receive) renders only when every
  readable chain has loaded and none failed.

## Element budgets (DU acceptance, spec §7)

| Surface | Budget | Shipped |
|---|---|---|
| Home, before first asset row | ≤ 12 | 11 ✓ |
| Token page, before the chart | ≤ 10 | 8 ✓ |
| Activity header | 3 slim lines | 3 ✓ |
| Settings hub | fits one screen | tall phones only — F2 |
| ALL-CAPS labels on user surfaces | zero | met — SectionLabel renders as written (F1, P5); proven on the VM 4 Dec 2026 by P5PolishRealAppTest + P5PolishHarnessTest with light/dark captures (tourP5/). The recorded call-site exceptions were closed by MK-4 (5 Dec 2026): NonEvm's and SolanaExtras' pre-uppercased literals ("YOUR … ADDRESS", "SEND SOLANA", the staking/Jupiter form heads) are normalised to as-written labels — none were pinned by tests (sweep recorded in branches/MK-4-sections.md) |
| Duplicated facts | zero (grep-audited per batch) | met where audited (Receive one-instance asserted in-app) |

## Plain-language glossary (DU-0, extended by DU-7)

Surface labels use the words a non-crypto user already has;
the precise term lives one tap away in the details sheet or
expander, explained in one line. The left column is the
*only* surface vocabulary — screens may not invent new
surface terms. Frozen B17/B18 safety-gate strings are not in
this table and are never renamed.

| Surface says | Details sheet says (one-line explanation) |
|---|---|
| Network fee | "The fee paid to the network to process this. (Gas)" |
| What's included (Positions chip) | Coverage — the full VU7 coverage text, verbatim |
| Address & token checks (Defense row) | "Token & recipient screening" + existing detail text |
| Swap instruction check (Defense row) | "Calldata verification" + existing detail text |
| Sent before (Defense row) | "Recipient history" + existing detail text |
| Price limit (Defense row) | "Price-impact ceiling" + existing detail text |
| First-time warnings (Defense row) | "First-use safety gates" + existing detail text |
| Permissions for tokens (Defense row) | "Token approvals" + existing detail text |
| Checked live (Defense chip) | the policy's state word is "Live read" |
| Total (Home caption) | "Tracked token value" + the Data-details sheet text |
| Details (review expander) | Nonce · Gas estimate · raw figures, unlabelled-renamed |
| Read at 07:57 (Positions footer) | "+ Ethereum block 21000000" in the coverage sheet |

Renaming a Defense *row title* or a chip label is a copy
change to a non-signing surface — permitted, but each
rename is listed in its batch file with the test adaptations
it forces (DefensePolicy pins titles; the detail texts stay
byte-identical). Known gap: Settings' Defense *toggle*
titles were not renamed with the report rows (DU-7 recorded
it as out of scope) — the same checks currently appear
under both vocabularies on sibling surfaces; Phase 5 input.

## Motion (V1 — shipped 3 Dec 2026)

One token object, `Motion` in `ui/Motion.kt`, is the only
source of animation timing; no screen invents its own.

- Durations: 150 ms feedback/state, 250 ms content (tab and
  gate changes), 350 ms overlays; every exit is 200 ms —
  always faster than the entrance it pairs with. (The Phase 3
  draft's 400 ms tier is gone: the wave-4 audit's sources cap
  screen motion at ~350 ms, and the 400 ms figure belonged to
  hero/number tweens — those are V2's item, not a
  screen-transition tier. V2 shipped 3 Dec 2026:
  Motion.NUMBER_MS = 400 ms via rememberAnimatedValue in
  ui/AnimatedNumber.kt, display figures only — review and
  signing figures never animate. DS-1 (X2) replaced the
  fixed tween with a critically damped spring
  (`Motion.numberSpring`, dampingRatio exactly 1.0 — spring
  physics with no overshoot, so no frame ever passes the
  real figure; NUMBER_MS stands as the nominal settle tier
  the stiffness is calibrated to, and the animator scale
  scales the stiffness as 1/scale²). DS-1 also adds: the
  segmented pill's 200 ms ease-in-out travel (X1, above) and
  the list entrance (X3, `ui/ListEntrance.kt` — blur+fade
  at the content tier, stagger ≤40 ms/item capped at the
  tenth item, first composition per list only, never on
  refresh re-order, off under reduced motion), and the swap
  flip's motion (icon half-turn per flip + selector-face
  crossfade on the content tier, `Motion.crossfade`).
- Sheets & pickers (G8, GPT-06 §6): a 300 ms tier
  (`Motion.OVERLAY_SHEET_MS`) — sheet detours are quicker than
  full-screen pushes. The token times shared-axis transforms
  the app drives itself; Material's own ModalBottomSheet
  show/hide animation is library-timed in this Compose
  version and does not read the token (recorded boundary in
  branches/G8-motion-platform-finish.md).
- Sheet container (DS-2, COSS Drawer via MAPPING X5): every
  sheet renders through the one house container
  (`ui/SheetContainer.kt` — `HouseSheet`): rung-2 ground
  (surfaceContainer), the rung-3 scrim token, the drag
  handle, and a stated detent policy per sheet kind
  (`SheetContainerPolicy`) — the token picker (PICKER) may
  rest partially expanded; form-bearing sheets (FORM) and
  everything else (FULL) always open full, so nothing that
  gates sits below a fold. Form-bearing kinds lift with the
  software keyboard (an IME-padding wrap; the picker earns
  it for its search field). Scrollable sheet regions take
  the container's edge fade (24 dp, only where content
  actually scrolls away). Dialogs enter with a scale+fade
  at the overlay tier (`Motion.dialogEnterSpec` +
  `DialogEntrancePolicy`: from 96% scale, entrance curve;
  entrance only — dismissal timing is the platform's, and
  no dialog's behaviour changes for motion). The container
  never touches a sheet's or dialog's content. One recorded
  exception: the Defense detail sheet keeps its raw
  ModalBottomSheet — its host file is hash-pinned frozen,
  and it already carries the house ground explicitly
  (branches/DS-2-sheet-container.md).
- Skeleton pulse (G8): 1,200 ms full cycle, alpha
  0.35 → 0.70 → 0.35, one synced pulse per group; at animator
  scale 0 the blocks rest static (V7 kit).
- Easings: one entrance curve, cubic-bezier(0.16, 1, 0.3, 1)
  (strong natural deceleration); one exit curve,
  cubic-bezier(0.4, 0, 1, 1). No bounce or elastic curves.
- Patterns (Material): bottom-nav tab switches and the
  onboarding → unlock → app gate use fade-through; overlays
  above the tabs (token page, Activity, Approvals,
  WalletConnect, Accounts, Add token, Scan) use shared-axis
  vertical with 1/12-height travel, direction from navigation
  depth. Motion conveys state, never decoration for its own
  sake; review/signing figures never animate (V2's rule,
  held since V1).
- Reduced motion: AppRoot reads the system animator-duration
  scale (Settings.Global) once and provides it to every
  transition. Scale 0 — the user turned animations off
  system-wide — collapses all transitions to instant cuts;
  intermediate scales (0.5×, 2×) scale durations
  proportionally. In-place feedback animation (the skeleton
  pulse) wires to the same helper when V7 rebuilds skeletons.
- Loading: skeleton rows (surfaceVariant blocks in the real
  layout's shape) instead of centred spinners on data screens.

## Haptics (G7 — the map, GPT-06 §7)

One helper, `Haptics` in `ui/Haptics.kt`, is the only place
touch feedback is produced; screens name an action, never a
waveform. Tick: segment switch, chart-scrub tick. Click: copy,
settings toggle, pull-to-refresh trigger, send/swap confirm
press (at the press — it marks the press, not success), QR
scan success, recovery-phrase reveal (UI2-12 amendment,
Bawa-approved 7 Dec 2026: REVEAL → CLICK, fired once when
the phrase becomes visible at either reveal site, never on
hide — the amended map is the pinned state). Double-tick: broadcast (submitted, not settled).
Heavy: a blocked action only. **Never:** tab switches,
biometrics (the system prompt owns its feedback), seed-word
selection, safety warnings, passive updates, no-op taps.
Compose's HapticFeedbackType in this version cannot express
double-tick/heavy, so the helper performs VibrationEffect
waveforms through the system Vibrator.

## Accessibility floor

- Touch targets ≥ 48 dp; icon-only buttons always carry a
  content description.
- Text contrast ≥ 4.5:1 against its surface in both themes;
  the hero's white-on-gradient text is ≥ 4.5:1 at both stops for
  large text, and body text on the hero is white at ≥ 75% alpha
  only for labels ≥ labelLarge.
- FLAG_SECURE surfaces (backup, reveal) keep their protections;
  screenshot detection warnings stay.

## Anti-patterns (banned)

- Emoji as icons. Raw hex outside Theme.kt. A second primary
  button style. Colour-only status. Skeleton-free blank loading.
  Invented data (no fake % changes, no placeholder charts).
  Mascot or illustration inside money-movement review flows.

## Declutter (VU7 — shipped 4 Dec 2026)

The honesty text is a feature; its placement was the bug.
Disclosures accumulated as paragraphs of body text on the
main surfaces until the figures drowned. The rules now:

- **Figures first.** A surface leads with its numbers (the
  largest type on the screen is a figure or a title, never a
  paragraph). At most one line of prose stands between a
  title and its figures.
- **One chip per fact cluster.** A state or disclosure that
  used to be a sentence is a `StatusChip` (Widgets.kt) — the
  shared vocabulary: OK / Partial / Couldn't check / a neutral
  fact word. Colour is always paired with the word itself,
  never colour alone. A surface carries at most one
  disclosure chip per cluster (Positions: What's included;
  Activity: the notices summary).
- **The full text is one tap away, verbatim.** Every chip
  that summarises opens a sheet (surfaceContainer, the G6
  sheet treatment) carrying the complete original wording —
  exclusions, scope lines, count-once notices, per-row
  explanations. Facts move into the sheet; they are never
  deleted, shortened into meaninglessness, or pushed deeper
  than one tap from the surface they describe. Sheet content
  is an extracted composable so the exact texts stay
  fixture-testable (the DataDetailsContent precedent).
- **Summaries stay honest.** A chip/summary may drop detail
  (flags, reasons) only when the sheet behind it carries that
  detail verbatim; it may never upgrade a state (a partial
  read never summarises as complete; a failed read is named
  in the chip itself when it changes the headline figure).
- **Never compressed:** anything that gates or warns at the
  moment of action — signing-review copy (B17/B18, frozen),
  poisoning/lookalike warnings, and withheld-figure reasons
  (a total withheld for missing debt says why, in one line,
  on the surface).

## SIMP (7 Dec 2026 — the simplification pass)

Two presentation facts settled by the pass
(branches/SIMP-simplify.md):

- **Sentence case is now total on user surfaces.** The last
  raw ALL-CAPS call sites (the Swap panels' "You pay" /
  "You receive", Send's amount label) are normalised like
  everything else — labels are written as they should read,
  and the element budget's zero-caps row now holds at the
  call-site level too, not just through SectionLabel.
- **The token detail carries the fullest keyless read.**
  Below the pinned price → chart → position order, the
  Market section shows everything the two keyless sources
  already return: the pool's h24 buys/sells split, the 1h
  and 6h changes beside the 24h one, and the chart series'
  own range extremes (labelled by the selected range;
  candle highs/lows preferred over closes). The Security
  section adds the facts its reads already hold — total
  supply and, when held, the owner address. List rows gain
  nothing: detail lives on the detail page. ATH/ATL are
  deliberately absent — neither source returns them, and a
  windowed series must not be dressed as all-time.

## ADJ (8 Dec 2026 — the adjudicated QA items)

Bawa's ruling on QA-015/QA-017/QA-022
(branches/ADJ-adjudications.md) settles three things, the
first of them a standing rule:

- **Rows and menus show the main title only.** A subtitle
  or explanatory paragraph is bloat by default and
  survives only where it carries state the user needs at
  a glance. The keep-criterion: the line must state
  something that can change (a verdict, a value, a live
  finding) or the terms of an armed control (what an ON
  switch will do, at what threshold) — something the user
  acts on without opening anything. Static explanation
  (what a feature is, how a check works, why a posture
  exists) lives behind a Details expander or a sheet:
  one tap away, verbatim, never deleted and never
  shortened. Warning STATES are not subtitles and never
  fold: a live verdict and its findings stay on the
  surface in full. Applied first to Security & privacy
  and Networks (QA-015): the screenshot-protection
  statement, the device-trust how-line, the step-up
  intro, the Widget intro and the Networks paragraphs
  now sit behind Details expanders, character-for-
  character as written; the device-trust headline,
  findings and info lines stay visible because they ARE
  the state.
- **About lives at the foot of Advanced** (QA-017) — a
  fact block (app, version, package, build, wallet
  engine), not a hub destination: the hub inventory is
  pinned, and About answers "what am I running", it does
  not navigate anywhere. Its version facts are read from
  the installed package at runtime (AboutPolicy), never
  hardcoded — an unreadable value renders "Unknown".
- **Compound headings take the heading role** (QA-022).
  Inter's `tnum` feature — carried by the headline/title
  scale for its figures — substitutes U+002D with the
  tabular hyphen glyph (0.648 em advance vs the plain
  hyphen's 0.462 em in Inter Medium, measured), so a
  compound heading reads as if spaced ("Price - impact
  ceiling"). The copy was never wrong; the glyph was.
  `TextStyle.asHeading()` (Theme.kt, beside asMono /
  asDisplay) drops the feature for a name-bearing style
  and changes nothing else; the scale keeps `tnum`
  because titleMedium also renders stat values, whose
  digits are figures first.
