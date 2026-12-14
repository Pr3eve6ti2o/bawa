# Bawa — Shared Design System (Redesign Programme, Lane 0)

**Status:** Lane 0 foundation document, rewritten for style B by Lane
P3-B (2026-11-28). **Date:** 2026-11-28 (original 2026-11-25).
**Source tree studied first-hand:** `bawa-token-gaps-worktree` at `token-gaps 7fea3e4`
(`apps/web/src/app/app.tsx`, `apps/web/src/app/sidebar-nav.tsx`,
`apps/web/src/ui/styles/globals.css`, `apps/web/src/screens/*`,
`apps/web/src/ui/components/*`, `docs/DECISIONS.md` §24).
**Verified 2026-11-29 (repo-survey follow-through, Lane 3):** re-read
against `panel-rebuild/token-gaps 6d60fb53` — every token, component
and placement below was checked against the code at that tip. The
drift found is corrected in place and dated (§2.3, §2.4, §2.5, §3,
§4.2, §4.3, §6, §9); nothing was rewritten from scratch. The
corrections are code truth, not a re-design: where the doc and the
code disagreed, the code as built at `6d60fb53` wins and the doc now
says so.
**Authority:** owner order — full redesign, both mobile and desktop; the
2026-11-22 mobile UI/UX lock is LIFTED for this programme only.
**Style authority (owner, 2026-11-27 ~18:26 IST):** style B — polished
financial style everywhere, illustration only for brand moments. This
supersedes the drawing-illustration direction the original Lane 0
document codified (4 colours, 2 px ink strokes, wobbly radii, squiggle
underlines). The money screens (Dashboard, Assets, Send, Receive, Swap)
and the app shell are flat under style B as of P3-B; the Welcome
illustration keeps the paper/comic treatment, and at most one small
brand touch per screen. The QR card was flattened to style B by Lane B
(`fec71be`, 2026-11-28) — clean 24/20/16 px radii, 1 px hairlines, soft
shadows; its wobble radii, 2 px ink frames and hard offset shadow are
gone (see §2.4 and §6).
**Rule for every lane:** this file is the shared foundation. If a section
needs something that contradicts it, do not improvise — record it as an
owner decision and keep building to this file until the owner rules.

**Hands-on, 0 Sol calls.** No Bawa code was changed in Lane 0, nothing
committed, nothing pushed. P3-B (2026-11-28) was also hands-on, 0 Sol
calls; its code changes merged into `panel-rebuild/token-gaps` at `9585647` (P3-B merge) and live at `2205f15`.

---

## Who this document is for

This document is for a reader who redesigns or builds a Bawa screen and needs the shared foundation: the principles, the colour and type and spacing tokens as actually built, the component inventory, the layout shells, the wallet-provider patterns, and the per-section placement guidance. After reading it you will be able to apply the one test, is it where a user reaches for it, the way real wallet providers put it, to every element, restyle from the existing inventory instead of rebuilding, and verify a screen against the checklist before calling it done.

**Authority and status.** Lane 0 foundation document, rewritten for style B by Lane P3-B (2026-11-28). Style authority (owner, 2026-11-27): style B — polished financial style everywhere, illustration only for brand moments. The 2026-11-22 mobile UI/UX lock is LIFTED for this programme only. Rule for every lane: this file is the shared foundation. If a section needs something that contradicts it, do not improvise — record it as an owner decision and keep building to this file until the owner rules.

**Prerequisites.** Familiarity with the web wallet's screens (`apps/web/src/screens/*`) and the design tokens in `apps/web/src/ui/styles/globals.css`. The tokens, components and placements below were verified against the code at `panel-rebuild/token-gaps 6d60fb53` (2026-11-29, Lane 3); where the doc and the code disagreed, the code as built wins and the doc says so.

## Terminology

- **Style B:** polished financial style everywhere, illustration only for brand moments. It supersedes the drawing-illustration direction (4 colours, 2 px ink strokes, wobbly radii, squiggle underlines).
- **Design tokens:** the named values for colour, type, spacing, radii, stroke, shadow and motion that every screen is built from. Tokens are the system; a one-off value is a deviation.
- **4-colour base + semantic colour:** the colour system as built — four base colours plus semantic colours for success, error, warning and information.
- **QR-card exception:** the one confined exception to the flat style — the QR card's treatment, which is not a precedent for other cards.
- **Shell:** the app frame at a breakpoint — mobile shell below 980 px, desktop shell at 980 px and up. Breakpoints are as built and must not be renumbered.
- **Placement guidance:** the per-section rules in §6 for where each screen's elements go.


Next: the principles.
## 1. Principles — convenience first

In this section you will learn the redesign's one test, is it where a user reaches for it, the way real wallet providers put it, and the principles that follow from it.

The redesign's one test, applied to every element: **is it where a user
reaches for it, the way real wallet providers put it?** Everything else
follows from that.

1. **Balance first, actions second, detail third.** Every wallet home
 (Bitget, OKX, Coinbase Wallet, MetaMask, Rabby) opens with the total,
 then the four money actions, then the list. Bawa already does this
 (dashboard: Portfolio balance → Send / Receive / Scan / Activity →
 Assets). Keep that order on every screen that shows money; never put
 settings, marketing, or secondary lists above the balance or the
 primary action.
2. **One primary action per screen, in coral, at thumb height.** The
 primary action is the only coral-filled element on its screen. On
 mobile it sits where the thumb rests: bottom of the content or sticky
 above the bottom nav — never at the top, never hidden behind a menu.
3. **No dead controls.** A control that cannot act in the current state
 must not look tappable. No wallet + no amount = show `0` / an honest
 empty state, never a Retry button (standing owner correction; see §9).
4. **Real assets, never placeholders.** Real chain/token logos, real
 balances from a real source, real prices. A missing logo gets the
 redesigned paper-disc fallback — never a yellow square with a ticker,
 never an emoji, never a grey box.
5. **Polished financial style, flat, hairline, tabular (style B,
 owner-picked 2026-11-27).** Money screens are flat: uniform
 8/10/12 px radii, 1 px hairline ink borders, no hard shadow, no
 wobbly radius, no squiggle underline, no dashed connector, no
 highlighter on money. Status uses real semantic colour (green
 success / up, red error / down, grey secondary — §2.1) with the
 label and sign always present, so colour is never the only signal.
 Figures are tabular Inter; Baloo 2 is headings/brand only, never
 money. Nothing glossy, no gradients, no glass, no purple/blue
 AI-default palettes. Illustration survives only as brand moments:
 the Welcome illustration, at most one small touch per screen. (The
 QR card templates were paper/comic until Lane B flattened them to
 style B on 2026-11-28, `fec71be`.)
6. **Every screen works at 390 px first.** Mobile is the primary surface
 (the owner judges on their phone). Desktop is the same content laid
 out wider — never a different app.
7. **State is visible, not implied.** Loading = skeleton, never blank.
 Error = inline at the field + a focusable summary, never toast-only.
 Success = confirmed in place with the hash/amount shown. Pending =
 labelled pending, with the hash linkable.

---


Next: what the current system actually is.
## 2. What the current system actually is (recorded, not assumed)

In this section you will learn what the current system actually is, recorded from the code rather than assumed: colour, the QR-card exception, type, spacing, radii, stroke, shadow, motion, and the touch-target rule.

Read first-hand from `globals.css`, `app.tsx`, `sidebar-nav.tsx`,
`button.tsx`, `card.tsx`, and the screens. Lanes build FROM this, they do
not re-invent it.

### 2.1 Colour — the 4-colour base + semantic colour (style B)

| Token | Value | Job — and only that job |
|---|---|---|
| `--bawa-paper` | `#FFFDF7` | Page and every surface/card. |
| `--bawa-ink` | `#2B2B2B` | Primary text colour, and every border/line. |
| `--bawa-coral` | `#FF6B4A` | Primary action ONLY (CTA fill, focus ring). Never body text. |
| `--bawa-sun` | `#FFD93B` | Selected / highlight / hover. The current choice, the action-tile disc. |

The four-colour cap as written above is the BASE palette. Style B
(owner, 2026-11-27) adds real semantic colour on top of it, recorded
in `docs/DECISIONS.md` §42 (P3-B, 2026-11-28) — the cap is lifted for
semantic colour only:

| Token | Value | Job — and only that job |
|---|---|---|
| `--bawa-success` | `#177245` | Success text, up-moves (24h change), confirmed status. 5.85:1 on paper. |
| `--bawa-error` | `#B42318` | Error text, down-moves, failed status. 6.46:1 on paper. |
| `--bawa-muted` | `#5B5850` | Secondary / muted text (replaces sun-grey secondary text). 6.98:1 on paper. |
| `--bawa-success-surface` | `#E7F3EA` | Light-green success surface (success badge / toast). Green on it 5.22:1. |
| `--bawa-coral-deep` | `#C23A1D` | Link text and destructive text only (`DECISIONS.md` §41). 5.27:1 on paper. |

Semantic tokens in `globals.css` alias onto these (`--success`,
`--error-text`, `--tx-confirmed`, `--tx-failed`, `--positive`,
`--muted-foreground`, chart colours, sidebar colours). Status is
conveyed by **label + sign + colour, never by colour alone**: a 24h
change keeps its `+`/`-` sign, an error keeps its `role="alert"` text,
a failed transaction is red-marked AND labelled "Failed". Warning
stays sun + ink (no amber literal — warning is a tinted surface with
ink text, never a coloured text). Green text never sits on sun
(4.32:1, below AA) — success surfaces use the tint.

**Contrast — verified first-hand with the design-auditor
`color_contrast_checker.py` (WCAG AA):**

| Pair | Ratio | Verdict |
|---|---|---|
| Ink `#2B2B2B` on paper `#FFFDF7` | 13.92:1 | Passes AAA normal |
| Ink on sun `#FFD93B` | 10.28:1 | Passes AAA normal |
| Ink on coral `#FF6B4A` | 5.03:1 | Passes AA normal — the ONLY text-on-colour pair allowed |
| Paper on coral | 2.77:1 | **FAILS** — never put paper/white text on coral |
| Success green `#177245` on paper | 5.85:1 | Passes AA normal (P3-B §42) |
| Error red `#B42318` on paper | 6.46:1 | Passes AA normal (P3-B §42) |
| Muted grey `#5B5850` on paper | 6.98:1 | Passes AA normal (P3-B §42) |
| Success green on tint `#E7F3EA` | 5.22:1 | Passes AA normal (P3-B §42) |
| Deep coral `#C23A1D` on paper | 5.27:1 | Passes AA normal (§41, link/destructive text) |
| Success green on sun `#FFD93B` | 4.32:1 | **FAILS AA normal** — green text never sits on sun |
| White `#FFFFFF` on QR teal `#023139` | 13.99:1 | Passes (QR Template A only) |
| QR muted `#A7C4C1` on QR teal-deep `#011F29` | 9.20:1 | Passes AA normal (QR Template A only; 2026-11-29, DECISIONS §57 — was `#7A9491` on `#023139` at 4.31:1, FAILS AA normal; the old pairing is retired, never copy either pairing outside the QR card) |

### 2.2 The QR-card exception — confined, not a precedent

`docs/DECISIONS.md` §24 records the ONE confined breach of the cap: ten
named `--qr-*` tokens (`--qr-teal #023139`, `--qr-teal-deep #011F29`,
`--qr-teal-band #0E2127`, `--qr-teal-copy #1B2023`, `--qr-bar #121818`,
`--qr-muted #7A9491`, `--qr-grey #6B7280`, `--qr-faint #9CA3AF`,
`--qr-nearblack #111111`, `--qr-white-dim #FFE9E4`). (Dated addition,
2026-11-29, DECISIONS §57 — the QR-colour fix: the set became EIGHT
tokens. `--qr-teal-band`, `--qr-teal-copy` and `--qr-bar` are retired;
`--qr-hairline-teal #2A4A52` is added; `--qr-muted` is now `#A7C4C1`.
Dated addition, 2026-12-11, DECISIONS §85: `--qr-white-dim` is retired
(2.42:1 on coral, no code use left), so the set is now SEVEN tokens;
link text uses coral-deep at 5.27:1 and sun/coral are fill-only with
ink foreground. The §24 list above stays as the dated record.) They are used ONLY
by the Receive QR card (`screens/qr-card.tsx`, seven templates A–G,
default B) and its PNG exporter (`wallet/payment-links.ts`,
`DEFAULT_QR_CARD_TEMPLATE = 'b'`). The palette audit allowlists exactly
those eight literals (+ the minified `#111` form of `#111111`). **No other screen may use them, and no further
literal may be added without a recorded decision in DECISIONS.md.**
If your section needs a new colour, record it as an owner decision —
do NOT silently add it.

(Dated addition, 2026-11-29, DECISIONS §61 — the QR-colour deep re-fix: Template A now has exactly ONE coral accent (the copy disc, dark `#011F29` glyph at 6.06:1); the centre disc and brand mark are WHITE with dark `#011F29` marks, in-app and in the PNG; the address band is single-row in-app and PNG (21-char line 168 px in the 220 px column @390); the card is restructured with header/title/subtitle + footer/link on the page (card 324×428 @390, 53 px brand row + 1 px `#2A4A52` divider). The locked-vault Receive state ("Unlock your wallet…") is a screen state, not a design-system item.)

### 2.3 Type

- **Display / headings:** Inter (`--font-heading`), weights 600/700.
 `h1` = 24 px / 32 px lh (700), `h2` = 20 px / 28 px (600),
 `h3` = 16 px / 24 px (600) — the S4 rescale (2026-11-28): the
 desktop type scale is 12 / 14 / 16 / 20 / 24, so h1 was 28 px and
 h2 24 px, both above the scale. (Corrected 2026-11-29, Lane 3: the
 35/30/25 px figures this section used to state were never in
 `globals.css` — the base `h1/h2/h3` rules read
 `--text-title-lg/md/sm`.) Headings render in Inter, not Baloo 2;
 Baloo 2 stays ONLY as `--font-display` for the one brand touch
 per screen.
- **Body / UI:** Inter (`--font-sans`), weights 400/500/600/700.
 Fallback stack: `"Inter", "Noto Sans SC" (latin subsets only),
 ui-sans-serif, system-ui, -apple-system, sans-serif`.
- **Mono (addresses, hashes, amounts-as-code):** JetBrains Mono
 (`--font-mono`), fallback `ui-monospace, SFMono-Regular, Menlo`.
- **Type scale in use** (`--text-*`): display-lg 36/40, title-lg 28/36,
 title-md 24/32, title-sm 20/28, body-lg 16/24, body-md 14/20,
 caption 12/16. (Corrected 2026-11-29, Lane 3: display-lg is
 36/40, not 40/48; there is no `--text-body-sm` and no `--text-2xs`
 token in `globals.css` — the 13 px and 11 px steps this section
 used to list do not exist as tokens.) **Floors (huashu-design
 readability rule, adopted): body ≥ 14 px, labels ≥ 12 px, nothing
 below 11 px anywhere.** The mobile bottom-nav labels are 14 px
  (`text-sm` in `app.tsx`) since the UI-upgrade programme; 12 px
  survives only for badges, timestamps and column labels.
- **Input size (already in `globals.css`, keep it):** `input /
 textarea / select` are 16 px everywhere, not only on coarse
 pointers — the coarse-pointer-only form was retired (Lane T) and
 the 16 px size is now the size at every width. Never disable zoom.
- **Tracking:** tight −0.4 px (h1), snug −0.2 px (h2), normal 0 (h3).
- **Line length:** body copy caps with the content column (§4); never
 run body text edge-to-edge on desktop.

### 2.4 Spacing, radii, stroke, shadow, motion

- **Spacing scale:** 4 px base (`--spacing: 0.25rem`). Section rhythm
 16 / 24 / 32 / 48. (Corrected 2026-11-29, Lane 3: the density
 presets this section used to list — compact 8×12, comfortable
 16×24, spacious 24×32, airy 32×48 — do not exist in
 `globals.css`; there is no density-preset rule anywhere in the
 app. Spacing is the 4 px base + the section rhythm, nothing else.)
 Use the 8 px rhythm for gaps between touch targets (minimum 8 px
 gap, ui-ux-pro-max `touch-spacing`).
- **Stroke:** 1 px hairline ink border on every card, input, button
 and nav item (style B). The old 2 px ink border and the dashed
 variant for disabled/empty states are gone from money screens —
 disabled is 40% opacity + `not-allowed` cursor, never a dashed
 border. Borderless controls are still a defect in this style.
 (Two tokens still define the old stroke — `--bawa-border: 2px
 solid` and `--bawa-border-dashed: 2px dashed` in `globals.css` —
 but they have zero call sites anywhere in `src/`; they are dead
 tokens, recorded here so a later lane removes them rather than
 reusing them. The Button variants still emit `border-2`, but the
 `.btn-flat` utility every Button gets by default overrides it to
 the 1 px hairline — the rendered stroke is 1 px.)
- **Radii (flat, geometric — style B):** `--radius-flat-sm 8px`,
 `--radius-flat 10px`, `--radius-flat-lg 12px` (P3-A tokens, now the
 app-wide default). `rounded-flat*` everywhere on money screens.
 The old hand-drawn wobble radii (`--bawa-radius`,
 `--bawa-radius-sm`) survive ONLY in the Welcome illustration,
 which owns them (it applies `rounded-bawa` directly) — the QR card
 no longer uses them (Lane B, `fec71be`, 2026-11-28: clean 24/20/16
 px radii). The Card's `radius="bawa"` opt-in has 0 call sites
 (verified 2026-11-29, Lane 3) — it is a dead branch kept for the
 illustration's sake, not a live option. (The `radius="xl"` branch
 was removed as dead code at `734cfef`, 2026-11-28 — it had 0 call
 sites.) `Button size="pill"` (22 px) is gone with the old size
 set — see §2.5.
- **Shadow:** none on money screens — flat + hairline only.
 `--bawa-shadow: 4px 4px 0 ink` is still defined in `globals.css`
 but is gone from the QR card (Lane B, `fec71be`, 2026-11-28 — the
 card root and the tiles over coloured fields use the soft
 `shadow-lg`); do not re-apply the hard offset shadow to money
 screens or the QR card. The one soft exception is the
 chain-picker dropdown's `shadow-lg` (one blurred tier, pre-existing,
 audit-passing) — do not spread it.
- **Motion:** `--duration-fast 150ms`, `--duration-normal 240ms`,
 `--duration-soft 360ms`, `--duration-hero 500ms`;
 `--ease-emphasis: cubic-bezier(0.16, 1, 0.3, 1)`. Press feedback
 80–150 ms (opacity/scale, never layout shift). `active:scale-[0.98]`
 on primary buttons (existing). Respect
 `prefers-reduced-motion: reduce` — the draw/dot animations already
 switch off; any new animation must too.
- **Focus (visible, always):** `:focus-visible` = solid 2 px ink
 outline, 2 px offset — everywhere (P3-B decision, `DECISIONS.md`
 §42). The old wavy coral underline on focus is GONE (the
 `.bawa-squiggle-underline` utility is deleted); amount-input groups
 on Send/Swap signal focus with a coral ring on `focus-within`
 instead, and an invalid amount turns the group border red. Never
 remove focus rings. Focus order = visual order.
- **Selection:** sun background, ink text (`::selection`).

### 2.5 Touch targets — the rule, and the gap that closed

- **Rule (adopted from ui-ux-pro-max / Apple HIG): primary actions and
 nav items ≥ 44 × 44 px; icon-only controls ≥ 44 px hit area even if
 the visible icon is smaller; ≥ 8 px gap between adjacent targets;
 mobile inputs ≥ 44 px tall.**
- **The gap is CLOSED (verified 2026-11-29, Lane 3):** the `Button`
 sizes this section used to list as below the rule — `sm h-8`
 (32 px), `xs h-7` (28 px), `icon-sm size-8` (32 px), `default
 h-10`, `icon size-10`, `hero`, `pill` (22 px) — no longer exist.
 The current sizes are all ≥ 44 px: `sm h-11` (44 px, the default,
 for inline/row/filter buttons), `md h-12` (48 px, a screen's main
 action), `lg h-14` (56 px, hero actions), `wrap` / `wrap-start`
 (min-h 44 px, the multi-line form of `sm`). The variants are
 `primary` / `secondary` / `ghost` only. There is no sub-44 px
 Button size left to misuse — a lane that needs a smaller-looking
 control must shrink the visible content, never the hit area.
- **No hover-only interaction.** Everything hover does, tap/keyboard
 must also do. `touch-action: manipulation` is already global; keep it.

---


Next: the component inventory.
## 3. Components (existing inventory — restyle, don't rebuild)

In this section you will learn the existing component inventory — restyle it, do not rebuild it.

| Component | File | Current contract — keep it |
|---|---|---|
| Button | `ui/components/button.tsx` | `cva` variants: `primary` (coral), `secondary` (paper, hover sun), `ghost` (borderless, plain underline). (Corrected 2026-11-29, Lane 3: the `default` / `outline` / `destructive` / `foreground` / `link` / `sun` variants this row used to list were deleted — `secondary`≡`outline` merged, `default`≡`destructive` became Primary + an alert icon at the call site, `foreground` and `sun` are gone. Danger is Primary + the icon, not a variant.) **Flat by default (P3-B):** `flat` defaults true — 1 px hairline border, `rounded-flat`. Ghost is borderless by contract so it never gets `.btn-flat` (which would add a border) — it gets `.btn-flat-ghost` (radius only) instead, so the size variant's `rounded-bawa` does not show on the `:focus-visible` outline. Press = `active:scale-[0.98]`, no wavy underline. Disabled = 40% opacity + `not-allowed` cursor. Sizes per §2.5. |
| Card | `ui/components/card.tsx` | Props `radius` (`flat` \| `bawa`), `tone` (`paper` \| `card`), `borderWidth` (`hairline` \| `thick`), `borderTone` (`ink` \| `border` \| `destructive`). (Corrected 2026-11-29, Lane 3: the `padding` prop this row used to list (`md` py-6 px-6 \| `sm` p-3) was deleted — one padding now, `p-4 desktop:p-6`, for every Card. `borderTone` is new since this row was written: `border` is the muted border, `destructive` renders in the link token `#C23A1D`. `CardHeader` takes `padding` (`md` \| `none`) + `gap` (`sm` \| `md`); `CardTitle` renders as an `h2`.) **Defaults are flat + hairline (P3-B)** — `radius="bawa"` / `borderWidth="thick"` are explicit opt-ins for the QR card and Welcome only (`radius="xl"` removed as dead code at `734cfef`, 2026-11-28; `radius="bawa"` itself has 0 call sites — the Welcome illustration applies `rounded-bawa` directly). One class per property. |
| Input / Label / Switch / Checkbox / Tabs / Dialog / Alert / Badge / Skeleton / Loading / Toast / CopyButton / StepCard / AddressIdenticon / AssetRow / NumberTicker / RecoveryPhraseGrid | `ui/components/*` | All paper/ink + semantic colour (§2.1). Inputs: paper bg, 1 px hairline border, `rounded-flat`, 16 px everywhere; invalid = red border + red error text, never a squiggle. Alert: flat by default. Badge: `success`/`positive` = light-green surface, ink text. Skeleton: flat 12 px radius + 1 px ink border (the dashed wobbly outline is gone). CopyButton is the address-copy pattern — reuse it, don't build a second one. Toast is the app's own ~1 KB store (`ui/components/toast.tsx`, same `toast()` / `success` / `error` / `info` / `warning` API), not the sonner library — the 32 KB dependency was replaced; the `Toaster` in `sonner.tsx` only renders the store. (Corrected 2026-11-29, Lane 3: `SquiggleDivider` this row used to list does not exist — no file, no export; the squiggle utility itself was deleted under P3-B. `AddressIdenticon`, `AssetRow`, `NumberTicker` and `RecoveryPhraseGrid` were in the directory but missing from this inventory — added.) |
| Icons | `ui/components/icons.tsx` (`BawaIcon`) | SVG only, one stroke width per layer (1.5–2 px), one style per hierarchy level. **No emoji as icons, ever** (ui-ux-pro-max pro-rules). Token/chain logos are real image assets via `screens/token-logo.tsx`, never emoji. Icons were redrawn geometric under the wobbly-cards lane (`67c7610`, 2026-11-28 — 26 of 27 `BawaIcon` glyphs redrawn, link kept); Lane F REFINE is closed by that work. (28 glyphs as of 2026-11-29, Lane 3: `bell` added for the Price alerts nav entry, same geometric strokes.) |
| Marker | `.bawa-marker` | Sun marker highlight — Welcome title ONLY (a brand moment). Gone from the balance figure and every money/security surface. The wavy coral underline (`.bawa-squiggle-underline`) is DELETED (P3-B): errors are red text, links underline plainly, nav selection is a tinted fill, focus is the solid 2 px outline. |

**New-component rule:** if a section needs a component that does not
exist, build it from these primitives (Card + Button + 1 px hairline
border + flat radius) rather than importing a new library. The bundle budget
(6,000,000 bytes total JS) forbids new dependencies without an owner
decision.

---


Next: the layout.
## 4. Layout — breakpoints and shells

In this section you will learn the layout: the breakpoints as built, the mobile shell, the desktop shell, and what the Bitget reference means here.

### 4.1 Breakpoints (as built — do not renumber)

| Breakpoint | Value | What it does |
|---|---|---|
| Mobile | 390 px (design width), 820 px (large phone / small tablet check) | Phone frame: centred 430 px max-width column (`max-w-[430px]`), bottom tab nav, single column. All E2E viewports include 390 and 820. |
| Shell | **980 px** (`--breakpoint-desktop: 61.25rem`, Tailwind `desktop:` variant) | **Shell only.** Below 980: mobile layout. At/above 980: sidebar + desktop header, bottom nav hidden. This exists because Chrome/Brave force a 980 px viewport in "Desktop site" mode on phones — keying the shell off `lg:` (1024 px) rendered mobile layout on a phone in desktop mode. In-page `lg:` grids stay at 1024 px. |
| Desktop content | 1024 → 1152 (`xl`) → 1440 (`2xl`) | Content column steps `max-w-[1024px]` → `xl:max-w-[1152px]` → `2xl:max-w-[1440px]`. At 1919 px the column caps at 1440 px; the shell itself is full-bleed. |
| Narrow task screens | 480 px cap | `/send`, `/receive`, `/import-wallet`, `/mnemonic-backup`, `/assets/:chain`, `/pay`, `/pay/create` — one focused column, centred, at every width. `/pay` is the public payer page (outside the AppLayout shell; `screens/payment-page.tsx` renders `max-w-[480px]`); `/pay/create` is the merchant create form (S6 payment pages, merged 2026-12-02; `app.tsx` lists it in the 480 px group). `/create-wallet`, `/security`, `/lock` are 480 px below desktop and full content width at desktop (two-column layout). |

### 4.2 Mobile shell (below 980 px)

- **Frame:** centred 430 px column on paper; `sm:` (640 px) it becomes a
 bordered phone card (`rounded-flat-lg`, 1 px hairline border, min-height 720).
- **Header (mobile):** "Bawa" (16 px bold, `text-base`, no brand icon)
 + account name link (plain underline on hover) on the left;
 Mainnet/Devnet pill on the right.
 Height ~72 px total. (Corrected 2026-11-29, Lane 3: the title is
 16 px, not 15 px as this section used to state.)
- **Bottom nav (mobile):** sticky bottom, `border-t ink` (1 px), paper bg,
 `pb-[env(safe-area-inset-bottom)]`. Exactly **5 items**: Home, Assets,
 Receive, Send, More (UI-upgrade batch 5, 2026-12-12; the 2026-11-29
 Activity fifth slot is superseded). Labels are 14 px. The More sheet
 is a modal dialog (focus trap, Escape, focus return) carrying Swap,
 Buy (only while a provider is usable), Activity, Track, Price
 alerts, Wallets, Networks, Security and What's new. Content gets
 `pb-24` so the last ~30 px never slides under the nav.
- **Network pill:** explicit mode control showing the value only
 ("Mainnet" / "Devnet test", no "Network" label, no switch icon),
 with aria-label/title naming current mode and target and
 aria-pressed. It is a BUTTON that toggles mode — never a static
 label. Disabled with no vault. (Text/icon diet batch 1)
- **Focused flows hide the nav:** `/send`, `/create-wallet` and `/lock` hide
 both the sidebar and the bottom nav (and take `pb-0`); the desktop
 header stays for account context. Any new focused flow (e.g. a
 multi-step send review) follows the same rule — full attention, one
 job, back is explicit.

### 4.3 Desktop shell (980 px and up)

- **Sidebar:** 224 px expanded / 72 px collapsed (shell-owned width,
 `transition-[width] 200ms`), sticky full-height, `border-r ink`
 (1 px, P3-B), paper. Logo tile (40 px, flat + hairline) top; nav list
 `space-y-1 px-3`; active item = sun fill + semibold (the flat coral
 square marker this section used to list was removed — polish lane
 F1, S13: the sun highlight alone marks the active item); hover =
 sun; collapse button in the footer. 14 nav links in four groups (Money: Home, Assets, Receive, Send, Swap, Activity, Track, Price alerts; Wallets: Wallets, Address book; Settings: Security, Networks, Mnemonic backup; Project: What's new), plus the account link in the header — 15 destinations in the sidebar area. (Corrected 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F47: was 13 links in three groups — the Project group with "Development activity" was added by the second deep-audit programme's Lane H.) Collapsed = icons only, labels `sr-only`, `title` tooltips. (Corrected 2026-11-29, Lane 3: this section used to say 11 links with no Track in Money — Track joined Money under the watch-only display programme, and Price alerts joined under the repo-survey follow-through, Lane 3.)
- **Desktop header:** 72 px, `border-b ink` (1 px, P3-B), `px-6` (`xl:px-8`):
 account name link left ("No wallet" or account ›), NetworkModePill
 right.
- **Content:** `px-5` mobile → `desktop:px-6 desktop:py-6` →
 `xl:px-8`. Two-column grids at `lg:` for dashboard-class screens
 (`lg:grid-cols-[7fr_5fr]`, `xl:[2fr_1fr]`); single 480 px column for
 narrow task screens (§4.1).
- **No horizontal scroll, ever.** `overflow-x-hidden` on the sidebar
 wrapper; content columns are `min-w-0` flex children.

### 4.4 The Bitget reference — what "real wallet providers" means here

Owner-supplied Bitget Wallet Receive screenshot
(`~/workspace/user/media_library/image/1795475406544.jpg`, viewed
first-hand). Its placement, in order, top to bottom:

1. Centred token icon (large, circular, chain glyph + small badge).
2. Title "Receive ETH" (large bold) + one-line network warning
 ("Only supports receiving Ethereum network assets" — network name
 bolded inside the sentence).
3. QR in a rounded card, generous padding, centre mark.
4. Address block BELOW the QR: label "Receiving address", mono
 address (wrapped to 2 lines), copy button at the right edge.
5. "Deposit from Bitget Exchange ›" as a single chevron row.
6. Brand footer ("Bitget Wallet") pinned at the bottom.

**Take from this:** centre the token, title the screen by asset
("Receive ETH", not "Receive"), warn about the network in plain words
directly under the title, QR first and address second with copy beside
it, one exchange/deposit shortcut row, brand quiet at the bottom.
**Do NOT take:** Bitget's dark-teal palette — Bawa's QR Template A is
the only place dark teal exists, and only inside the QR card. The
in-app Receive screen stays paper/ink/coral/sun.

---


Next: the wallet-provider patterns.
## 5. Wallet-provider patterns (from the survey repos — patterns, not code)

In this section you will learn the wallet-provider patterns from the survey repos — patterns to follow, not code to copy.

Source: `~/workspace/wallet-repos/SURVEY.md` + per-org reports. No
wallet-app repo exists anywhere (Bitget/OKX apps are closed source,
re-confirmed) — these are patterns from docs, SDKs and screenshots.
Licence gate: patterns only where a licence forbids reuse; no verbatim
copying without a licence check.

| Pattern | Source | Bawa placement rule |
|---|---|---|
| Header: logo \| nav \| network \| wallet status | Bitget developer skill `dapp-common-skill/references/layout.md` (modelled on Uniswap/Aave/OpenSea) | Bawa already matches: logo + account left, network pill right, nav below/side. Keep. Multi-chain: chain selector sits directly under the header, never inside settings. |
| Feature card first, secondary content second | Same layout reference | Send/Receive forms are the feature card; history/activity is the secondary card below, never above. |
| Skeleton, never blank | Bitget `ux-patterns.md` (BalanceSkeleton) | Every balance/price/list has a skeleton state. Blank = bug. |
| Toast follows the transaction lifecycle | Bitget `ux-patterns.md` (`sendWithToast`: waiting → submitted → confirmed / failed, hash linked) | Bawa's toasts already do this (the app's own ~1 KB store, not the sonner library — see §3); each toast carries the tx hash + explorer link and survives navigation. Pending toasts never auto-close. |
| Empty state = icon + title + description + ONE action | Bitget `ux-patterns.md` | No wallet → "Create wallet" action. No history → no action, just the honest line. No balance → "Receive" action. Never an empty card. |
| Human-readable names in address fields | Bitget `ux-patterns.md` (ENS resolution) | Send's recipient field accepts a pasted address first; name resolution is a future lane, not this programme. |
| Onramp = one button, preset amount, destination address fixed | Coinbase `cbpay-js` README (`PayWithCoinbaseButton`, `presetFiatAmount`) | If a Buy flow ever lands: one "Buy" button beside Send/Receive, amount preset, address pre-filled from the wallet — never a form that re-asks for the address. Owner decision required (needs Coinbase onboarding + keys); not in this programme. |
| WalletConnect = approve / reject, session first | WalletConnect monorepo (sign-client API) | If dApp-connect ever lands: connect is a session request the user approves/rejects explicitly, with the dApp name + requested chains shown before approval. Licence is Reown Community Licence (2.22.0+) — owner decision required. Not in this programme. |
| Backup shares: encrypt first, split the key, never split raw words | Privy `shamir-secret-sharing` (Apache-2.0) | If Shamir backup ever lands: split the vault's AES-GCM key (2-of-3), encode shares as base64/QR, trial-decrypt on combine. Never split mnemonic words. Owner decision required; not in this programme. |
| Clear signing: show the human-readable call before signing | OKX `clear-signing-erc7730-registry` (CC0 1.0) | Send review already shows recipient + amount + network before signing. Any future contract-call screen shows the decoded call in plain words first, hash second. |

---


Next: the per-section placement guidance.
## 6. Per-section placement guidance (for the section lanes)

In this section you will learn the per-section placement guidance for every screen — Dashboard, Assets, Send, Receive, Track, Create/Import, Watch-only, Add Token, Networks, Price alerts, Settings/Security and History.

Each lane implements its section from this table + §§2–5. "Keep" means
the current placement is already right — restyle it, don't move it.

### Dashboard (`screens/dashboard.tsx`, `/`)
- Keep: Portfolio balance card first (label 13 px medium, hero number
 40 px bold in tabular Inter — the sun marker is OFF the number
 under style B, P3-B — 20 px subtitle, price-attribution
 + partial-total + error lines in 12 px below). Eye toggle (36 px
 flat tile) at the card's top-right. The card is flat + hairline,
 no shadow.
- Keep: 4 action tiles in one row (Send / Receive / Scan / Activity),
 56 px sun disc icon tile (flat + hairline) + 12 px label, `py-1`,
 hover sun/50. Scan goes to `/send?scan=1`.
- Keep: Assets section below with "Assets" h2 left + controls right;
 asset rows are the list, not cards-per-token. The breakdown
 disclosure is a flat + hairline card.
- Desktop: `lg:grid-cols-[7fr_5fr]` — balance + assets left, secondary
 (recent activity / info) right. Mobile: single column, same order.
- Fix in this programme: "Popular chains" is REMOVED from the homepage
 (owner order, finish-product Lanes G–J). Do not re-add any chain
 marketing strip to the dashboard.

### Assets (`screens/asset-list.tsx`, `asset-detail.tsx`, `asset-rows.tsx`, `/assets`, `/assets/:chain[/:token]`)
- List: one row per asset — logo left (real logo, paper-disc fallback),
 name + ticker, balance + fiat value right. Row height ≥ 56 px, full
 row tappable, chevron or press feedback. Zero balance shows `0`,
 never Retry. Rows live in flat cards with hairline dividers (P3-B)
 — the wobbly card chrome is gone, the real logos and the 24h
 change stay.
- 24h change (P0/P3-B): rendered on the same detail line as the
 balance, after a ` · ` separator, in semantic colour — green + `+`
 for up, red + `-` for down, grey for flat/stale — never colour
 alone, never as part of the plain detail string.
- Detail (`/assets/:chain` is a narrow 480 px screen): token header
 (logo + name + balance), Send / Receive actions immediately under
 the header, then holdings / transactions. The sticky Refresh on
 `/assets/btc` stays (existing test design) — flag it if the owner
 calls it dead, don't remove silently.
- Search/filter: the visible Filters panel is a feature (owner) — keep
 it on the list, restyle around it, never remove it.

### Send (`screens/send.tsx`, `send-review.tsx`, `/send`)
- Focused flow: nav hidden (§4.2). Steps, in order, one per viewport:
 **chain → token → recipient + amount (one step) → review → sign →
 result.** Each step fits the viewport without scrolling to reach the
 next control; chain step is chips only. The step indicator is flat
 squares joined by a solid 1 px line (P3-B) — no wobbly step
 squares, no dashed connectors.
- Details step: recipient input (16 px on touch, `inputmode`
 appropriate, paste + scan buttons beside it) ABOVE the amount input;
 amount input large (balance + "Max" beside it) in a flat + hairline
 group with a coral ring on `focus-within` and a red border when
 invalid; fiat equivalent under the amount; fee line before the
 primary button. Fee-tier buttons (Slow/Standard/Fast, P2-A) and
 the ENS field stay functional — restyled flat, never removed.
 Warning banners are flat + hairline; errors are red text
 (`text-error`, `role="alert"`), never a squiggle underline.
- Review step: recipient, amount (tabular Inter, never Baloo 2),
 network, fee — each on its own labelled row, then ONE coral "Send"
 button (one tap signs offline and broadcasts; there is no separate
 sign step and no "Sign & send" button — the review's only action is "Send", `send-review.tsx:6` (corrected 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F47). Broadcast is implemented for EVM only (first live mainnet send 2026-11-29); other chains stay disabled
 (safety rule — absolute for non-EVM).
- Result step: success/failure in place, hash shown + copy + explorer
 link, "Done" returns home. Errors preserve the entered values
 (never `form.reset()`), mark only the failing fields, focus the
 error summary.

### Receive / QR (`screens/receive.tsx`, `qr-card.tsx`, `/receive`)

- Network-first single screen (batch 3, 2026-12-12): searchable chain
 picker at top, one plain QR card (white quiet zone, palette-approved
 Minimal colours, no gradient or hand-drawn frame), chain · symbol
 heading, identicon + middle-truncated address (full address in
 title/aria/sr-only, Copy copies the full address), Copy + Share row,
 one-line warning naming the selected chain.
- Token list behind a "{symbol}" disclosure; amount, QR type,
 Download card, Copy link, payment page, share link, rotation and
 older-address scan under one Advanced disclosure. No wizard steps,
 no QR-code/Manage tabs.
- The 7 card templates survive only in `qr-card.tsx` and the PNG
 exporter (Paper default); there is no card-style picker on screen.
 QR payloads are unchanged: payment URI when one exists, else plain
 address. Buy lives on `/buy`; the Receive header links there only
 while a provider is usable.

### Track (`screens/track-transaction.tsx`, `/track`)
- Single purpose: paste hash → status. Input + "Track" coral button
 at the top; result card below with status (label + marker, never
 colour alone), confirmations, explorer link. `pb-24` clearance for
 the "Show recent activity" button above the bottom nav (known
 past bug — keep the clearance).
- Recent activity list below the result, not above it.

### Create / Import (`screens/create-wallet.tsx`, `import-wallet.tsx`, `welcome.tsx`, `/create-wallet`, `/import-wallet`, `/welcome`)
- Exactly ONE "Create wallet" button in the whole app (owner order).
 It opens the create flow and carries a small message saying what it
 is and that creating it gives access to 95 chains (finish-product
 Lane I; app was at 87 chains as of the 2026-11-26 guide-update pass and is at 95 chains as of 2026-12-11). No duplicate create entry anywhere (sidebar,
 welcome — one each, same target).
- Create flow: one choice visible at a time; the multichain/HD choice
 is explicit (one 24-word phrase, one account, each chain's address
 derived from it; EVM chains share one address — the honest copy,
 already agreed). Mnemonic display: words in a numbered grid, copy +
 "I wrote it down" confirmation before proceeding; Backup is a
 settings screen, not a focused flow — it keeps the sidebar and the
 bottom nav (polish F3, S4 I-06). The Lock screen is the focused
 gate: it hides both, and its header account name is plain text.
- Import: segmented Phrase / Private key / Watch-only. Phrase accepts
 12/15/18/21/24-word mnemonics (BIP-39; the 15-word gate bug is
 fixed — keep all five counts), paste normalises whitespace only,
 error inline at the field. Private key is an honest refusal, never
 a field: a key alone cannot restore this wallet.
- Welcome (no-vault home, batch 4): one headline, one line, Create
 and Import as equal full-width actions in one flat card, watch-only
 a quiet tertiary link. No hand-drawn hero, marker highlight or
 display-font headline.

### Watch-only (`screens/wallet-management.tsx`, `/wallets`)
- One watch-only address detects balances from ALL its chains in real
 time (mainnet only — devnet is never threaded through watch-only,
 owner decision 2026-11-23). Add-watch flow: address input → chain
 auto-detection shown explicitly ("Detected: Ethereum") → confirm.
 (Detection UI lives in `import-wallet.tsx:975`, "Detected: {chainConfig(detectedChain).displayName}", and `wallet/address-detection.ts`, not in `wallet-management.tsx`; corrected 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F47.)
 Watch-only rows are visually distinct (labelled "Watch-only", no
 Send action on them — sending from a watch-only address is
 impossible and must not be offered).

### Add Token (`screens/add-token.tsx`)
- Two paths, both visible: add a whole chain, or add a single token by
 contract address. Contract path: chain picker → contract input →
 fetched real name/symbol/icon/price preview → confirm. A token is
 verified by contract address (CoinGecko → Jupiter Strict → 1inch →
 Uniswap Default → PancakeSwap Extended), never by name/symbol: a
 copycat shows "Unverified" and never gets the real logo.
- The Add Token button lives on Assets and on Receive's token step —
 same button, same target, both places.

### Networks (`screens/network-selection.tsx`, `/networks`)
- List of 95 chains, searchable, grouped alphabetically. Each row: logo, name, chain ID, current RPC status. (Corrected 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F47: was "grouped (Popular first, then alphabetical)" — there is no Popular grouping in the code; "Popular" has zero hits in `apps/web/src/` outside tests about the removed strip.)
 Devnet toggle lives here AND on the header pill — same flag, both
 places, same failure copy. Selecting a network never navigates away
 silently; it confirms in place.

### Price alerts (`screens/price-alerts.tsx`, `/alerts` — repo-survey follow-through, Lane 3, 2026-11-29)
- Narrow task screen (480 px cap, §4.1). Order: the foreground-only
 notice first (an alert fires only while Bawa is open — no server,
 no background push), then the Notifications card (browser
 permission state + enable button), then the Watch-a-price form
 (chain picker → asset buttons → above/below → price), then the
 alert list. One alert per asset + direction; the list shows the
 condition, the live price beside it, on/paused, and last fired.
 Entry points: the sidebar (Money), the Assets filter bar, and the
 asset detail screen's "Set alert" button (prefills the asset via
 `?asset=`). A fired alert notifies in-app with a toast that stays
 until dismissed, plus a system notification where allowed. No new
 colour, no new dependency, no new network call — the checker
 evaluates the prices the money screens already fetch.

### Settings / Security (`screens/security-settings.tsx`, `auto-lock-setting.tsx`, `devnet-setting.tsx`, `/security`)
- Desktop two-column, mobile single column (480 px cap below desktop,
 §4.1). Sections in order: vault lock (auto-lock toggle + duration),
 mnemonic backup, connected wallets, devnet mode, about/version.
- Auto-lock is OFF by default with a toggle + duration picker; there
 is no stored derived key — the password-only vault (`a606beb`,
 2026-11-28) removed it entirely; the vault unlocks by password
 only (a lock is real when enabled — owner-corrected 2026-11-25).
- Destructive actions (delete wallet, reset) sit last, in their own
 section, with a confirm step — never beside primary actions.

### History (`screens/transaction-history.tsx`, `transaction-detail.tsx`, `recent-activity.tsx`, `tx-row.tsx`, `/transactions`, `/transactions/:id`)
- List: newest first, one row per transaction — direction icon, counterparty
 (shortened address), amount + fiat, status label, time. Row ≥ 56 px,
 tappable to detail. Detail: full hash + copy, status timeline
 (submitted → confirmed), explorer link, amount breakdown.
- Empty state: "No transactions yet" + "Your history will appear here
 after your first transaction" + Receive action. No Retry column.

---


Next: what the redesign must not do.
## 7. What the redesign must NOT do

In this section you will learn what the redesign must not do — the boundaries that protect the foundation.

- No new colours (except via an owner decision recorded in
 DECISIONS.md — the semantic colours in §2.1 were added that way,
 §42). No gradients, no glass, no dark mode (Bawa is a
 light-paper app; the QR Template A dark teal is inside the card
 only — it is not a dark-mode precedent).
- No wobbly radii, no 2 px ink borders, no hard shadows, no squiggle
 underlines, no dashed connectors, no highlighter on money — on any
 money screen or shared chrome (style B, P3-B). The Welcome
 illustration is the only place the drawing style survives. (The QR
 card was flattened to style B by Lane B, `fec71be`, 2026-11-28.)
- No emoji as icons; no grey placeholder boxes where a real asset
 belongs; no Lorem ipsum; no invented balances, prices or fees.
- No hover-only controls; no focus-ring removal; no zoom disabling.
- No second "Create wallet" button; no "Popular chains" on the
 homepage; no Retry where there is nothing to retry.
- No new npm dependency without an owner decision (bundle budget).
- No maker-claims copy anywhere (Bawa is a wallet, not a maker —
 the reseller rule is Wulu's, but the same honesty applies: describe
 what the app does, not a studio story).
- **ui-ux-pro-max's `--design-system` output for "crypto wallet"
 is NOT adopted:** it proposed a dark slate background with gold
 primary + purple accent and Orbitron/Exo 2 type. That contradicts
 the 4-colour cap, the paper/ink drawing style, and the Baloo 2 +
 Inter pairing — all owner-set. The skill's domain rules (touch
 targets, contrast, forms, navigation) ARE adopted; its palette
 and type suggestions are not.
- **huashu-design's three-direction gate does NOT apply here:** the
 direction is already chosen by the owner — style B since 2026-11-27
 (it was drawing-illustration, 4 colours, Baloo 2 + Inter, before
 that). What IS adopted from huashu-design:
 real assets before layout, the readability floors (§2.3), no
 template decoration (no all-caps micro-label above every title,
 no `01/02/03` numbering, no `→` on buttons, no one-word
 colour-swap titles), and the polish loop — screenshot your screen
 at 390/820/1440/1919 and fix the worst three things before
 calling it done.

---


Next: the verification checklist.
## 8. Verification checklist (every lane, before calling a screen done)

In this section you will find the verification checklist every lane must pass before calling a screen done.

- [ ] Viewed at 390, 820, 1440 and 1919 px in the live preview; worst
 three issues fixed (huashu-design polish loop).
- [ ] All touch targets ≥ 44 px hit area (or hit area expanded to
 44 px); ≥ 8 px gaps; no content under the bottom nav (`pb-24`)
 or under safe areas.
- [ ] Contrast: ink-on-paper, ink-on-sun, ink-on-coral text, plus
 the semantic pairs in §2.1 (green/red/grey/deep-coral on paper,
 green on the success tint); no paper-on-coral; no green text on
 sun; no `--qr-*` outside the QR card.
- [ ] Style B on money screens: flat radii, 1 px hairline borders,
 no hard shadow, no wobbly radius, no squiggle, no dashed
 connector, no highlighter on money; Baloo 2 off money figures.
- [ ] No new hex literals (palette audit passes); no new dependency.
- [ ] Focus visible on every control; focus order = visual order;
 errors inline + focusable summary; entered values preserved
 after a failed submit.
- [ ] Loading = skeleton; empty = honest empty state + at most one
 action; error = labelled, never a dead Retry.
- [ ] `prefers-reduced-motion` respected; no horizontal scroll;
 inputs 16 px on touch; zoom not disabled.
- [ ] Real logos, real numbers, real copy. Nothing invented.
- [ ] Screen works with no vault, with a locked vault, and with a
 watch-only-only wallet — not just the happy path.

---


Next: the decisions for the owner.
## 9. Decisions this document records (for the owner)

In this section you will find the decisions this document records for the owner.

1. **Style B + semantic colour (owner, 2026-11-27; P3-B, 2026-11-28,
 `DECISIONS.md` §42).** Polished financial style everywhere;
 illustration only for brand moments. The semantic colours in §2.1
 (green `#177245`, red `#B42318`, grey `#5B5850`, tint `#E7F3EA`)
 are the one lift of the 4-colour cap, each contrast-computed
 first-hand; the palette audit and the palette test allowlist
 exactly those four. Nothing further is requested.
2. **Rejected:** ui-ux-pro-max's dark/gold/purple palette + Orbitron
 type (§7). No owner action needed — recorded so a later lane
 doesn't "fix" it back.
3. **Known gap — CLOSED 2026-11-29 (Lane 3):** the `Button`
 `sm`/`xs`/`icon-sm` sizes below the 44 px touch rule (§2.5) no
 longer exist — the smallest Button size is now `sm h-11`
 (44 px). No lane action remains; this item stays as the record
 that the gap was real and is now closed by the size-set change,
 not by per-screen hit-area expansion.
4. **Known QR contrast note — RETIRED 2026-11-29 (Lane 3):**
 `--qr-muted` on `--qr-teal` was 4.31:1 (below AA normal) when this
 note was written. The QR-colour fix (DECISIONS §57) lightened
 `--qr-muted` to `#A7C4C1`, which is 9.20:1 on `--qr-teal-deep`
 (AA normal, §2.1 table) — the failing pairing no longer exists.
 The rule stands for the new pairing all the same: never reuse any
 `--qr-*` pairing outside the QR card.
5. **Focus = solid 2 px ink outline, no wavy underline (P3-B,
 `DECISIONS.md` §42).** The `:focus-visible` wavy coral underline
 is replaced by the solid outline everywhere; amount-input groups
 use a coral `focus-within` ring. The `.bawa-squiggle-underline`
 utility is deleted.
6. **Remaining wobble — CLOSED (wobbly-cards lane, `67c7610`, + web follow-ups `734cfef`, 2026-11-28):** the 19 explicit `radius="xl"` Cards and the Lock screen's `radius="bawa"` are flipped flat; transaction-history and track-transaction are flat too; the dead `radius="xl"` branch was removed from `card.tsx` (0 call sites). Wobble radii now survive only where they belong: the Welcome illustration, which owns them. (The QR card templates were flattened to style B by Lane B, `fec71be`, 2026-11-28 — clean 24/20/16 px radii, 1 px hairlines, soft `shadow-lg`.)

---


Next: Appendix A1, the Lane 3 verification.
## Appendix A1 — Lane 3 verification (2026-11-29, hands-on, 0 Sol calls)

In this appendix you will find the Lane 3 verification from 2026-11-29 — the re-read against the code that corrected the drift in place.

Re-read against `panel-rebuild/token-gaps 6d60fb53` (plus this lane's
own changes: the `bell` icon and the Price alerts screen/route).
What was checked, and what changed:

| Claim in this doc | Verdict at `6d60fb53` |
|---|---|
| 4-colour base + semantic colour (§2.1) | Confirmed — all nine literals in `globals.css` at the stated values. |
| QR palette seven tokens (§2.2) | Confirmed — `--qr-teal`, `--qr-teal-deep`, `--qr-hairline-teal`, `--qr-muted #A7C4C1`, `--qr-grey`, `--qr-faint`, `--qr-nearblack` (`--qr-white-dim` retired 2026-12-11, DECISIONS §85); default template B. |
| h1/h2/h3 35/30/25 px (§2.3) | **Wrong — corrected to 28/24/20 px** (the title tokens). |
| display-lg 40/48; body-sm 13/20; 2xs 11/16 (§2.3) | **Wrong — display-lg is 36/40; body-sm and 2xs tokens do not exist.** |
| Bottom-nav labels 11 px (§2.3) | **Wrong — 12 px (`text-xs`).** |
| Inputs 16 px on coarse pointers only (§2.3) | **Outdated — 16 px everywhere now.** |
| Density presets in `globals.css` (§2.4) | **Do not exist — removed from the doc.** |
| `--bawa-border` / `--bawa-border-dashed` (§2.4) | Defined, zero call sites — recorded as dead tokens. |
| `radius="bawa"` opt-in (§2.4, §3) | 0 call sites — the Welcome illustration uses `rounded-bawa` directly. |
| Button sizes `sm h-8` / `xs` / `icon-sm` / `hero` / `pill` (§2.5, §3) | **Gone — smallest size is now `sm h-11` (44 px); the gap is closed.** |
| Button variants `default`/`outline`/`destructive`/`foreground`/`link`/`sun` (§3) | **Deleted — only `primary` / `secondary` / `ghost` remain.** |
| Card `padding` prop (§3) | **Deleted — one padding `p-4 desktop:p-6`. `borderTone` added.** |
| `SquiggleDivider` in the component list (§3) | **Does not exist — removed.** Toast is the custom store, not the sonner library. |
| Icons 27 glyphs, link kept (§3) | Confirmed; now 28 with `bell` (this lane). |
| Bottom nav Home/Assets/Receive/Send/More + More sheet (§4.2) | Was stale at this re-read (fifth slot was Activity); **restored 2026-12-12, batch 5** — More sheet is current again, as a modal dialog. |
| Mobile header title 15 px (§4.2) | **Wrong — 16 px (`text-base`).** |
| Sidebar 11 links, no Track (§4.3) | **Stale — 13 links: Track + Price alerts joined Money.** |
| Sidebar active item has a coral square marker (§4.3) | **Stale — the square was removed (polish F1, S13).** |
| 87 chains; QR default B; frame-buster; CSP | Confirmed at the time; chain count superseded — 95 chains as of 2026-12-11. |


Next: Appendix A, the skills actually used.
## Appendix A — Skills actually used (and what each contributed)

In this appendix you will find the skills actually used, and what each contributed.

| Skill | Used for | Contribution |
|---|---|---|
| `ui-ux-pro-max` | Design-system search (`--design-system` "crypto wallet self-custody finance") + `--domain ux` searches: bottom navigation, touch target size, form validation, typography scale, colour contrast; `references/pro-rules.md` + `quick-reference.md` read | Touch rules (44 pt iOS / 48 dp Android / 24 px web minimum, 8 px gaps), form rules (preserve input after failed submit, focusable error summary), contrast 4.5:1, type scale discipline, no-emoji-icons, safe areas, pre-delivery checklist. Palette/type output REJECTED (§7). |
| `huashu-design` | `SKILL.md` + `references/typography.md`, `references/app-paradigms.md`, `references/app-prototype.md` (skimmed) | Readability floors (body ≥ 14 px, labels ≥ 12 px), real-assets-first, no template decoration, polish loop (screenshot → worst three → fix), app paradigms ("interface as world", "reachability decides form"). Three-direction gate NOT applied (direction pre-chosen by owner). |
| `design-system` (claudekit) | `SKILL.md` + `references/token-architecture.md` (skimmed) | Three-layer token structure (primitive → semantic → component) — matches how `globals.css` already aliases everything onto the four primitives; used to structure §2. |
| `design-auditor` | `SKILL.md` skimmed; contrast ratios verified first-hand (no checker script in the repo) | All contrast ratios in §2.1 verified first-hand (13.92 / 10.28 / 5.03 / 2.77 / 4.31 / 13.99). |
| `apple-design` | `SKILL.md` skimmed | Fluid-motion framing (interruptible, velocity-aware, springs; response kills latency) — informs §2.4 motion tokens. |
| `borghei-design-system` | `SKILL.md` skimmed | Document/deck theming only (no buttons/form states) — not applicable to product UI; noted, not used. |
| `banner-design` | `SKILL.md` skimmed | Banner/social creative only — not applicable; noted, not used. |
| `canvas-design` | `SKILL.md` skimmed | Static art/poster philosophy — not applicable to product UI; noted, not used. |

Other design/UI skills installed 2026-11-25 were NOT read in full:
they are catalogue entries (1400-skill library) and the eight above
cover the foundation. Lanes needing deeper coverage (e.g. motion,
charts, forms) should run the ui-ux-pro-max domain searches for their
own concern and record it, rather than re-reading the catalogue.

**P3-B (2026-11-28, hands-on, 0 Sol calls)** read these six in full
on the VM and used them for the style-B restyle of the money screens
+ shared chrome + this rewrite:

| Skill | Used for |
|---|---|
| `design-system` | Token layering (primitive → semantic → component) for the four new semantic literals and the flat-token defaults. |
| `design-system-patterns` | Flat/hairline component patterns; the shared-default flip instead of per-screen prop threading. |
| `cdp-visual-verification` | Live-preview loop (serve dist statically under `/bawa/`, hash-verify served JS vs dist, screenshot 390/820/1280/1440, view by eye). |
| `web-typography` | Tabular Inter for money figures; Baloo 2 off the balance hero and the Send review amount. |
| `a11y-audit` | Colour-never-the-only-signal (24h sign kept, errors keep `role="alert"` text); focus-visible decision; contrast ratios for the four new literals. |
| `accessibility` | WCAG 2.4.11 focus-visible, 1.4.1 use-of-colour, 1.4.3 contrast — the §2.1 table and the focus decision. |


Next: Appendix B, the wallet sources actually used.
## Appendix B — Wallet sources actually used

In this appendix you will find the wallet sources actually used.

- `~/workspace/wallet-repos/SURVEY.md` + per-org reports (read).
- Bitget developer skill `dapp-common-skill/references/layout.md` +
 `ux-patterns.md` (read — header/layout, skeletons, toast lifecycle,
 empty states, ENS).
- Owner's Bitget Receive screenshot
 (`~/workspace/user/media_library/image/1795475406544.jpg`, viewed —
 §4.4).
- Coinbase `cbpay-js` README (read — onramp button/preset-amount
 pattern).
- WalletConnect / OKX / Privy survey reports (read for the licence and
 placement notes in §5; no app UI exists in those repos to study).
- No wallet-app repo exists anywhere — stated in the survey and
 re-confirmed; there is no app source to copy, only patterns.


Next: Appendix C, the installs on loud-stone.
## Appendix C — Installs on loud-stone

In this appendix you will find the installs on loud-stone.

**Nothing installed.** The toolchain (Node 22.23.4 at
`/home/boxd/node22/bin`), fonts (Baloo 2, Inter — `fc-list` confirms
Inter Variable present), Playwright Chromium and the skills library
were already present from the 2026-11-25 setup; this lane needed no
new tool, font or package. The contrast checker ran on the sandbox
against the skill already installed there. No repo re-clone, no
toolchain re-install (per task order).


## UI patterns shipped in the UI-upgrade programme (2026-12-12, batches 0-16)

- Shared primitives (`ui/components/patterns.tsx`): PageHeader (the
  one h1 per screen), SettingsSection/Row, StatusChip, EmptyState,
  ErrorState (default action label Retry), SegmentedControl,
  AddressField, PasswordField, StatusLine. New screens compose
  these instead of hand-rolling headings, empty states or chips.
- One status signal per surface. The home hero resolves Partial,
  stale, updating and price failure to a single chip — Loading…,
  Partial, Partial total or Unavailable — with the detail kept for
  assistive technology. A zero total with a failed balance reads
  $0.00 with a Partial total chip (a lower bound; no '+' suffix), never a settled-looking $0.00.
- Vocabulary is Loading… / Partial / Unavailable / Retry (plus
  No price for a funded unpriced holding). Updating, Refreshing
  and Retrying are not visible copy.
- Disabled actions name their reason in aria-label, never only in
  a title tooltip. Status and subtitle text that carries meaning
  is 14px or larger; 12px is for badges, timestamps and column
  labels only.
- Hide zero collapses failed balances out of the list; they are
  named only in the Partial disclosure (count, chains, one Retry),
  never in a banner or count line. A failed balance is unknown,
  not zero, so it never vanishes silently from the record.
- NFT Preview: banner first (one short reason line), example grid
  second, checked/unchecked chain lists inside a coverage
  disclosure — the banner never lists chains. Preview items carry
  a per-card Preview badge and no value, contract or Send.
- Buy is its own route and panel; while no provider is configured
  the tile and nav entry stay hidden and the panel says so plainly.
  Receive is network-first with one plain QR card.
- Deprecated panel CSS shims with no remaining use are deleted;
  the panel tokens still in use stay until their screens migrate.
- Send/Swap/Activity/Track/Alerts (batch 8): PageHeader and shared
  patterns on every screen, Activity direction filter, Swap quote
  card 6 rows plus Quote details, safety copy once behind
  disclosure, destructive confirms with Keep.
- Networks/Wallets (batch 9): green on-switch (`#177245`), long
  lists mount only when opened (Networks ~37 DOM buttons default,
  Wallets one empty state), route aliases `/activity`, `/whats-new`,
  `/settings`, StatusChip 14 px app-wide.
- Accessibility/performance (batch 10): modal More sheet and wallet
  menu keyboard paths, Dialog trap from container focus,
  SegmentedControl Home/End, per-route titles, always-mounted toast
  live region, 44 px targets and 14 px meaning text throughout,
  latin-subset fonts (78 to 20 files), hidden-tab polling guards,
  mocked E2E 37 passed (E2E-20).
- Text/icon diet batch 1 (2026-12-12): Home/Assets failure and
  loading banners deleted (Partial chip disclosure on Home hero and
  beside the Assets heading; background retry; per-row Unavailable
  and No price honesty kept); shell diet (value-only network pill,
  Bawa title, one-line footer with no duplicate links, More sheet
  heading/item icons removed with the More button itself unchanged,
  sidebar group headings aria-only, collapse label sr-only); Home
  caption/timestamps/scan/watch duplication and Assets filter/search
  shortenings per audit A sections 0-3 and audit D section 7.
- Text/icon diet batches 2-8 (2026-12-12): every section dieted in
  turn (entry flows, Receive/Send/Swap/Buy, Activity/Track/Alerts/NFT,
  Networks/Wallets/Address book/What's new, Security/Settings/Backup,
  payment pages and detail screens), then a whole-surface flaw loop.
  Standing results: no failure or loading banner anywhere (quiet
  Partial chip or disclosure, detail on demand); the network pill is
  value-only with no label beside Mainnet/Testnet; labels beside
  values, duplicated title/subtitle/helper stacks and decorative
  icons removed; the footer is one short line ("Bawa ·
  Self-custodial"); Send progress is a slim bar plus its text line,
  not numbered boxes; the price chart button reads "Refresh chart"
  to stay distinct from the page Refresh. Accessibility, price
  honesty, seed/security/payment meaning, the labelled mock NFT
  preview, ready Buy shells and the default-on price feed are
  unchanged. The mobile More button is unchanged.
- Docs/CI sync (batch 11): this section, the guide and skill files
  state batches 0-10 as current; CI non-Android failures fixed in
  files (engine split fixtures, secret-scan shape name, registry
  stamp, copy pins).
- Final rechecks (batches 12-14): showcase retake at 1280/390/412,
  payment pages and backup quieted (segmented create, plain payer
  QR, quiet polling, warnings once, share-replace confirm),
  skeleton headings match real screens, Transaction hash label,
  14 px interactive floor and visible focus on inline links.
  Add Token showcase retaken 2026-12-12 (batch 15).
- Final verification (batch 16): every workstream claim
  rechecked at main db24aa91, preview anchor fixed, Python CI
  steps fail loudly (pipefail) instead of masking test failures
  behind tee, docs current state at batches 0-15.
- Python CI (batch 17): the pipefail-unmasked make-wallet
  failures were ambient-fixture tests, not code defects;
  trusted-executable tests now use controlled fixtures and
  never the ambient interpreter or PATH node.

Next: Appendix D, what could not be verified.

## Appendix D — What could NOT be verified

In this appendix you will find, honestly, what could not be verified.

- **Live rendering of the current app in a browser.** This lane read
 code and measured tokens; it did not run the dev server or
 screenshot the app. Section lanes must do the live-preview loop
 (§8) — a code reading is not proof a screen looks right.
- **OKX / Bitget app UI beyond the one Bitget screenshot.** Both apps
 are closed source; the survey found no app repo, no screenshots
 beyond the owner's, and no QR/share-card code in either org. The
 placement guidance in §5 is therefore patterns-from-docs, not
 measured from the apps themselves.
- **Whether the owner's phone renders the 980 px shell breakpoint as
 intended.** The breakpoint exists in code with a recorded rationale
 (Chrome/Brave desktop-site mode); first-hand phone confirmation is
 still the owner's, per the standing rule.
- **Font rendering of Baloo 2 on loud-stone** — VERIFIED during this
 lane: `fc-list` on loud-stone shows `Baloo2-Variable.ttf` (Baloo 2)
 and `Inter-Variable.ttf` both installed.
