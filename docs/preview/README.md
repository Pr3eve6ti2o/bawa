# Preview screenshots

> **Scope:** this page is the inventory of the screen captures of the web wallet stored in `docs/preview/`. It lists every file, what it shows, and how the counts are verified. It is not a design document: the screenshots exist to support the guides and the marketing programme, and this page exists so nobody has to guess whether a capture exists or recount the folder by hand.
>
> **What you will be able to do after reading this page:** find the capture for any wallet screen at desktop or mobile size, tell a full-size capture from its thumbnail, and verify the totals below with one command.

## Contents

- [Totals](#totals) — 47 PNGs, and how to verify the count
- [Top level — 36 PNGs (18 full-size captures + 18 thumbnails)](#top-level--36-pngs-18-full-size-captures--18-thumbnails)
- [Thumbnails — 18 PNGs](#thumbnails--18-pngs)
- [`lane4-bnb-header/` — 11 PNGs](#lane4-bnb-header--11-pngs)
- [Naming convention](#naming-convention)
- [Count history (audit notes)](#count-history-audit-notes)

## Totals

**47 PNGs in total**: 36 at the top level (18 full-size captures + 18 `*-thumb.png` thumbnails, one per capture) plus 11 more in `lane4-bnb-header/`.

Verify the count yourself from the repository root:

```console
$ find docs/preview -name '*.png' | wc -l
47
```

Listing 1: Counting every preview PNG. `find` walks `docs/preview/` and its subdirectories; `wc -l` counts the lines, one per file. If the number you get is not 47, a capture has been added or removed since this page was written — update the tables below rather than trusting the old total.

The failure mode to watch for: a guide that cites a count instead of a file. Counts go stale every time a capture is added; a filename either exists or it does not. Prefer linking the file (`docs/preview/receive-desktop.png`) over quoting the total.

## Top level — 36 PNGs (18 full-size captures + 18 thumbnails)

One desktop capture and one mobile capture for each of the nine wallet screens. "Desktop" means the wide layout; "mobile" means the narrow phone layout. The table lists the full-size capture for each screen and size; the matching thumbnail is the same name with `-thumb` before `.png` (see [Thumbnails](#thumbnails--18-pngs)).

| Screen | Desktop | Mobile |
| --- | --- | --- |
| Activity | `activity-desktop.png` | `activity-mobile.png` |
| Add token | `add-token-desktop.png` | `add-token-mobile.png` |
| Assets | `assets-desktop.png` | `assets-mobile.png` |
| Home | `home-desktop.png` | `home-mobile.png` |
| Receive | `receive-desktop.png` | `receive-mobile.png` |
| Security | `security-desktop.png` | `security-mobile.png` |
| Send | `send-desktop.png` | `send-mobile.png` |
| Swap | `swap-desktop.png` | `swap-mobile.png` |
| Wallets | `wallets-desktop.png` | `wallets-mobile.png` |

## Thumbnails — 18 PNGs

One `*-thumb.png` thumbnail per full-size capture above, same screen and size. Thumbnails exist so pages that list many screens (such as the README Showcase) can show all of them without loading eighteen full-size images:

`activity-desktop-thumb.png`, `activity-mobile-thumb.png`, `add-token-desktop-thumb.png`, `add-token-mobile-thumb.png`, `assets-desktop-thumb.png`, `assets-mobile-thumb.png`, `home-desktop-thumb.png`, `home-mobile-thumb.png`, `receive-desktop-thumb.png`, `receive-mobile-thumb.png`, `security-desktop-thumb.png`, `security-mobile-thumb.png`, `send-desktop-thumb.png`, `send-mobile-thumb.png`, `swap-desktop-thumb.png`, `swap-mobile-thumb.png`, `wallets-desktop-thumb.png`, `wallets-mobile-thumb.png`.

If you add a new full-size capture, add its thumbnail in the same step — a capture without a thumbnail breaks the one-to-one pairing the Showcase relies on, and a thumbnail without a capture is a dead file.

## `lane4-bnb-header/` — 11 PNGs

Receive-screen captures from the Lane 4 BNB-header work. These are additional Receive captures at specific widths and for specific assets, kept in their own subdirectory so they do not disturb the nine-screen pairing above:

`receive-avax-390.png`, `receive-bnb-1280.png`, `receive-bnb-390.png`, `receive-bnb-header-1280.png`, `receive-bnb-header-390.png`, `receive-btc-390.png`, `receive-doge-390.png`, `receive-eth-390.png`, `receive-matic-390.png`, `receive-sol-390.png`, `receive-trx-390.png`.

The numbers in the filenames are viewport widths in pixels: `390` is the mobile width, `1280` the desktop width. A file named `receive-bnb-390.png` is therefore the Receive screen for BNB at 390 px wide, and `receive-bnb-header-1280.png` is the Receive screen with the BNB header at 1280 px wide.

## Naming convention

- Full-size captures: `<screen>-<desktop|mobile>.png`.
- Thumbnails: the same name with `-thumb` inserted before `.png`.
- Lane 4 captures: `receive-<asset>-<width>.png`, or `receive-<asset>-header-<width>.png` when the shot is specifically of the header treatment.

## Count history (audit notes)

The total has been miscounted twice, which is why this page now records the history instead of just the current number:

- **Audit-redo L14 (2026-12-02, fix-audit-3 Lane C).** `docs/web-wallet/WEB-GUIDE.md` used to say "18 preview PNGs exist in `docs/preview/`" — that counted only the top level. The folder held 29 in total at that point (18 + 11). The guide was corrected to 29.
- **Correction (2026-12-05, docs-restructure Lane B).** The folder now holds 47 PNGs in total (36 + 11) — the 18 `*-thumb.png` thumbnails are listed above. The web wallet guide's current-state line (§Screenshots) now says 47; two of its dated currency notes (2026-11-28 and 2026-12-01) still carry the older 29 figure as history, which is correct for the date each note was written — do not "fix" the dated notes, because they record what was true then.

## Retake set (due, recorded 2026-12-12)

The 18 top-level captures date from 2026-12-11, before the
UI-upgrade programme remade the screens. They are kept until the
retake lands; do not present them as the current interface. The
replacement set, captured from the live site with a fresh unfunded
test wallet at 1280 and 390 (412 spot-checks for Home, Receive and
Security), one full-size PNG plus thumbnail per screen and size,
same filenames:

Home (one chip, four actions), Assets (search, hide-small),
Receive (plain QR card), Send (review), Swap (quote card), Add
Token, Wallets (one empty state), Security (grouped sections, API
key card), Activity (direction filter). Nine screens × two sizes =
18 captures + 18 thumbnails, replacing the current 36 top-level
files in place so README links do not move. New surfaces worth
adding only with new filenames and a table update here: Buy
unconfigured panel, NFT Preview grid, More sheet open, Networks
default view, Welcome/Create stepper.

## Next step

For how the captures are used in the web wallet guide, see [the web wallet guide](../web-wallet/WEB-GUIDE.md) (§Screenshots). For the README Showcase that consumes the thumbnails, see the repository README.
