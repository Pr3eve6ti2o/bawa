# Preview screenshots

> **Scope:** this page is the inventory of the screen captures of the web wallet stored in `docs/preview/`. It lists every file, what it shows, and how the counts are verified. It is not a design document: the screenshots exist to support the guides and the marketing programme, and this page exists so nobody has to guess whether a capture exists or recount the folder by hand.
>
> **What you will be able to do after reading this page:** find the capture for any wallet screen at desktop or mobile size, tell a full-size capture from its thumbnail, and verify the totals below with one command.

## Contents

- [Totals](#totals) — 99 PNGs, and how to verify the count
- [Top level — 88 PNGs (44 full-size captures + 44 thumbnails)](#top-level--88-pngs-44-full-size-captures--44-thumbnails)
- [Thumbnails — 44 PNGs](#thumbnails--44-pngs)
- [`lane4-bnb-header/` — 11 PNGs](#lane4-bnb-header--11-pngs)
- [Naming convention](#naming-convention)
- [Count history (audit notes)](#count-history-audit-notes)

## Totals

**99 PNGs in total**: 88 at the top level (44 full-size captures + 44 `*-thumb.png` thumbnails, one per capture) plus 11 more in `lane4-bnb-header/`.

Verify the count yourself from the repository root:

```console
$ find docs/preview -name '*.png' | wc -l
99
```

Listing 1: Counting every preview PNG. `find` walks `docs/preview/` and its subdirectories; `wc -l` counts the lines, one per file. If the number you get is not 99, a capture has been added or removed since this page was written — update the tables below rather than trusting the old total.

The failure mode to watch for: a guide that cites a count instead of a file. Counts go stale every time a capture is added; a filename either exists or it does not. Prefer linking the file (`docs/preview/receive-desktop.png`) over quoting the total.

## Top level — 88 PNGs (44 full-size captures + 44 thumbnails)

Captures retaken 2026-12-12 from the live site with a fresh unfunded test wallet at 1280 (desktop, 1280x900), 390 (mobile, 390x844) and 412 (412x844), replacing the 2026-12-11 set under the same filenames where the screen already existed and adding Welcome, Create, NFTs, Networks, Buy and the More sheet under new filenames. Add Token was retaken on 2026-12-12 (batch 15) from the live site with an unlocked disposable wallet and the dialog open, after the batch 13 Add Token quieting (14 px floor, pressed-state mode buttons, shorter copy), at 1280x900, 390x844 and 412x844. No recovery-phrase screen is captured. The table lists the full-size capture for each screen and size; the matching thumbnail is the same name with `-thumb` before `.png` (see [Thumbnails](#thumbnails--44-pngs)).

| Screen | Desktop | Mobile | 412 |
| --- | --- | --- | --- |
| Welcome | `welcome-desktop.png` | `welcome-mobile.png` | `welcome-412.png` |
| Create | `create-desktop.png` | `create-mobile.png` | `create-412.png` |
| Home | `home-desktop.png` | `home-mobile.png` | `home-412.png` |
| Assets | `assets-desktop.png` | `assets-mobile.png` | `assets-412.png` |
| NFTs | `nfts-desktop.png` | `nfts-mobile.png` | `nfts-412.png` |
| Receive | `receive-desktop.png` | `receive-mobile.png` | `receive-412.png` |
| Send | `send-desktop.png` | `send-mobile.png` | `send-412.png` |
| Swap | `swap-desktop.png` | `swap-mobile.png` | `swap-412.png` |
| Buy | `buy-desktop.png` | `buy-mobile.png` | `buy-412.png` |
| Add token | `add-token-desktop.png` | `add-token-mobile.png` | `add-token-412.png` |
| Wallets | `wallets-desktop.png` | `wallets-mobile.png` | `wallets-412.png` |
| Security | `security-desktop.png` | `security-mobile.png` | `security-412.png` |
| Networks | `networks-desktop.png` | `networks-mobile.png` | `networks-412.png` |
| Activity | `activity-desktop.png` | `activity-mobile.png` | `activity-412.png` |
| More sheet | — | `more-mobile.png` | `more-412.png` |

## Thumbnails — 44 PNGs

One `*-thumb.png` thumbnail per full-size capture above, same screen and size, top-cropped to the established thumbnail dimensions (desktop 1280x520, mobile 390x548, 412 412x548; Receive keeps its taller 1280x732 / 390x735 / 412x735 crop). Thumbnails exist so pages that list many screens (such as the README Showcase) can show all of them without loading every full-size image:

`activity-412-thumb.png`, `activity-desktop-thumb.png`, `activity-mobile-thumb.png`, `add-token-412-thumb.png`, `add-token-desktop-thumb.png`, `add-token-mobile-thumb.png`, `assets-412-thumb.png`, `assets-desktop-thumb.png`, `assets-mobile-thumb.png`, `buy-412-thumb.png`, `buy-desktop-thumb.png`, `buy-mobile-thumb.png`, `create-412-thumb.png`, `create-desktop-thumb.png`, `create-mobile-thumb.png`, `home-412-thumb.png`, `home-desktop-thumb.png`, `home-mobile-thumb.png`, `more-412-thumb.png`, `more-mobile-thumb.png`, `networks-412-thumb.png`, `networks-desktop-thumb.png`, `networks-mobile-thumb.png`, `nfts-412-thumb.png`, `nfts-desktop-thumb.png`, `nfts-mobile-thumb.png`, `receive-412-thumb.png`, `receive-desktop-thumb.png`, `receive-mobile-thumb.png`, `security-412-thumb.png`, `security-desktop-thumb.png`, `security-mobile-thumb.png`, `send-412-thumb.png`, `send-desktop-thumb.png`, `send-mobile-thumb.png`, `swap-412-thumb.png`, `swap-desktop-thumb.png`, `swap-mobile-thumb.png`, `wallets-412-thumb.png`, `wallets-desktop-thumb.png`, `wallets-mobile-thumb.png`, `welcome-412-thumb.png`, `welcome-desktop-thumb.png`, `welcome-mobile-thumb.png`.

If you add a new full-size capture, add its thumbnail in the same step — a capture without a thumbnail breaks the one-to-one pairing the Showcase relies on, and a thumbnail without a capture is a dead file.

## `lane4-bnb-header/` — 11 PNGs

Receive-screen captures from the Lane 4 BNB-header work. These are additional Receive captures at specific widths and for specific assets, kept in their own subdirectory so they do not disturb the nine-screen pairing above:

`receive-avax-390.png`, `receive-bnb-1280.png`, `receive-bnb-390.png`, `receive-bnb-header-1280.png`, `receive-bnb-header-390.png`, `receive-btc-390.png`, `receive-doge-390.png`, `receive-eth-390.png`, `receive-matic-390.png`, `receive-sol-390.png`, `receive-trx-390.png`.

The numbers in the filenames are viewport widths in pixels: `390` is the mobile width, `1280` the desktop width. A file named `receive-bnb-390.png` is therefore the Receive screen for BNB at 390 px wide, and `receive-bnb-header-1280.png` is the Receive screen with the BNB header at 1280 px wide.

## Naming convention

- Full-size captures: `<screen>-<desktop|mobile|412>.png` (`desktop` is 1280 px wide, `mobile` is 390 px, `412` is the 412 px phone width).
- Thumbnails: the same name with `-thumb` inserted before `.png`.
- Lane 4 captures: `receive-<asset>-<width>.png`, or `receive-<asset>-header-<width>.png` when the shot is specifically of the header treatment.

## Count history (audit notes)

The total has been miscounted twice, which is why this page now records the history instead of just the current number:

- **Audit-redo L14 (2026-12-02, fix-audit-3 Lane C).** `docs/web-wallet/WEB-GUIDE.md` used to say "18 preview PNGs exist in `docs/preview/`" — that counted only the top level. The folder held 29 in total at that point (18 + 11). The guide was corrected to 29.
- **Correction (2026-12-05, docs-restructure Lane B).** The folder now holds 47 PNGs in total (36 + 11) — the 18 `*-thumb.png` thumbnails are listed above. The web wallet guide's current-state line (§Screenshots) now says 47; two of its dated currency notes (2026-11-28 and 2026-12-01) still carry the older 29 figure as history, which is correct for the date each note was written — do not "fix" the dated notes, because they record what was true then.

- **Retake (2026-12-12, UI-upgrade Batch 12).** The folder held 97 PNGs in total (86 + 11): 43 full-size captures + 43 thumbnails at the top level after the 2026-12-12 retake added Welcome, Create, NFTs, Networks, Buy, More and the 412 px set.
- **Add Token retake (2026-12-12, UI-upgrade Batch 15).** Add Token desktop and mobile were replaced and the 412 capture added, with thumbnails: 99 PNGs in total (88 + 11), 44 full-size captures + 44 thumbnails.

## Retake set (landed 2026-12-12)

The retake landed 2026-12-12 (UI-upgrade programme, Batch 12): 41 captures at 1280/390/412 for Welcome, Create, Home, NFTs, Assets, Receive, Send, Swap, Activity, Wallets, Security, Networks and Buy, plus the More sheet at 390/412, integrated above with thumbnails. Add Token was retaken in batch 15 (2026-12-12) at all three widths, so no screen is still due a retake. No recovery-phrase screenshot exists in this folder.

## Next step

For how the captures are used in the web wallet guide, see [the web wallet guide](../web-wallet/WEB-GUIDE.md) (§Screenshots). For the README Showcase that consumes the thumbnails, see the repository README.
