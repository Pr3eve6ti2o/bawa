# FuckCaptcha field guides

A field guide to 37 CAPTCHA types: one Markdown guide per CAPTCHA type (37 files in captchas/), plus solvers.md (free and open-source solver tools, and paid API services) and resources.md (articles, papers and vendor documentation).

Source: FuckCaptcha (referred to as @fcukcaptcha) by @vsmutok — https://github.com/vsmutok/FuckCaptcha — cloned at commit 410c4cabfc5f8c624cfec0dcf8df51d11ca008f4.

Licence: CC0 1.0 Universal — see LICENSE in this directory. The work is dedicated to the public domain, so it may be copied, modified and redistributed freely, including for commercial purposes. The credit above is given anyway.

What was imported, and what was not: only the 39 guide files from the upstream docs/ folder (37 type guides + solvers.md + resources.md), copied verbatim, plus the upstream LICENSE. No stylesheets or site files were imported — but one guide does embed code: `captchas/arcaptcha.md` carries a complete, runnable ~90-line Python solver (Patchright + PuzzleCaptchaSolver, lines 62–126) as part of the verbatim import (DA-163). Each per-CAPTCHA guide carries a header image that points at the upstream assets folder. The 38 header SVGs are now vendored in this copy at `guides/assets/images/captchas/` (fetched 2026-12-02 from the upstream repository, `vsmutok/FuckCaptcha` main branch — fix-audit-3 Lane F, audit-redo finding 1H-F11; all 38 referenced files present, all valid SVG), so the logos render from this copy. They are also visible on the upstream live field guide at https://vsmutok.github.io/FuckCaptcha/ or in the upstream repository. The internal cross-links between the guides (for example the links to solvers.md) still resolve, because the upstream docs/ layout was preserved under this directory.

Intended use: education and authorised research, as the upstream project states — not evading protections on services without permission.

Note on the credit wording: the upstream clone contains no literal @fcukcaptcha handle anywhere in its text; that referral wording was prescribed by the owner for this import. The upstream repository is FuckCaptcha by @vsmutok.

Link maintenance (2026-11-28): eight links in the imported guides had died upstream (the 2Captcha Enterprise page, the engageub and ptigas repositories, three ScrapingCourse pages, the CapMonster Turnstile demo, the Rebrowser docs page). Dead links were removed or replaced with working equivalents in `captchas/recaptcha.md` and `captchas/cloudflare.md`; the guides are otherwise verbatim imports from FuckCaptcha at commit `410c4cab`. Spelling and filler-word fixes (2026-12-09, Lane D redo-2) changed 20 words across 11 guides to en-GB spellings and cut filler words so the repo Vale gate passes; no other wording changed.
