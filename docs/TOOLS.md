# Tools — persistent installs on the development VM

> **Scope:** this page records where the command-line tools the docs and scripts depend on live on the development VM, so a lane never has to guess — or reinstall into a path that disappears. It covers one tool: `mmdc`, the Mermaid CLI used to render diagrams. If a new tool gains a persistent install, add it here in the same shape: binary path, version, install command, and a verify step with expected output.
>
> **What you will be able to do after reading this page:** find the `mmdc` binary, reinstall it if it is gone, and verify a diagram renders end to end — without installing anything under `/tmp`.
>
> **Prerequisites:** a Node 22 toolchain on PATH. The wallet build and tests use Node 22; do not use a system Node 24 for them. Paths below that name a maintainer-local install are examples from one development machine, not repository paths.

## Contents

- [The rule: never install under `/tmp`](#the-rule-never-install-under-tmp)
- [mmdc — Mermaid CLI (diagram rendering)](#mmdc--mermaid-cli-diagram-rendering)
- [Why this path](#why-this-path)
- [Install (or reinstall)](#install-or-reinstall)
- [Verify — render a real diagram end to end](#verify--render-a-real-diagram-end-to-end)

## The rule: never install under `/tmp`

**Never install a tool under `/tmp`.** `/tmp` is tmpfs on the development VM and is wiped on reboot. A tool installed there is gone after the next restart, and the next lane wastes a run rediscovering it. This rule has already bitten once: a previous `mmdc` install lived in `/tmp/mmd` and was wiped by a reboot (2026-11-28 finding). Every persistent install below lives outside `/tmp` for exactly that reason — and the same rule applies to any tool you add.

## mmdc — Mermaid CLI (diagram rendering)

`mmdc` renders Mermaid diagram blocks into images (SVG) so a diagram can be checked visually. It renders diagrams only; it does not touch the wallet build or tests.

| Field | Value |
| --- | --- |
| Binary | `/home/boxd/.local/bin/mmdc` |
| Package | `@mermaid-js/mermaid-cli` **12.2.0** (pinned) |
| Installed as | A global npm install — currently the nvm Node v24 prefix (`/home/boxd/.nvm/versions/node/v24.22.3/lib/node_modules/@mermaid-js/mermaid-cli`, reached via the `/home/boxd/.local/bin/mmdc` symlink). It renders diagrams only, so the v24 Node does not touch the wallet build or tests. It was a Node 22 prefix install until the toolchain replacement. |
| Needs on PATH | Node 22 — `PATH=/home/boxd/node22/bin:$PATH` (the same PATH the wallet build and tests use; system Node is v24 and must not be used here either). |
| Headless Chromium | Puppeteer's bundled Chromium, from the persistent cache at `/home/boxd/.cache/puppeteer/chrome/` — also outside `/tmp`, so it survives reboots. |
| What it renders | The Mermaid blocks in `docs/HOW-IT-WORKS.md` (three `flowchart TB` diagrams) and any `.mmd` source under `docs/archive/lane-d-diagrams-2026-11-20/`. Rendered output is verification only and is **not** committed — the Markdown keeps the Mermaid as editable text, not images. |

The 2026-11-28 install under `/home/boxd/node22/bin/mmdc` is gone: the Node 22 toolchain was replaced afterwards, taking the global install with it. If this binary ever fails, reinstall with the command in [Install (or reinstall)](#install-or-reinstall) — it lands in whichever global prefix the current `npm` uses, so check `which mmdc` afterwards and update the Binary line above if it moved.

## Why this path

A previous install lived in `/tmp/mmd` and was wiped by a reboot (2026-11-28 finding). The Node 22 global prefix was chosen because it is already persistent — the `mmdc` 12.2.0 install dated 2026-11-25 was still present and working after the very reboot that wiped `/tmp` — it is on the PATH every lane already uses for Node 22, and it keeps the tool outside every repo `node_modules` directory, so the `node_modules` disappearances seen on this VM do not touch it. A separate dedicated install would duplicate Puppeteer + Chromium (~500 MB) for no benefit.

Coupling to note: the install lives inside the Node 22 toolchain directory, so reinstalling or replacing Node 22 removes it. If `mmdc --version` ever fails, re-run the install command below — it takes seconds and needs no other setup. That coupling is accepted deliberately: a reinstall is seconds of work, while a second ~500 MB Chromium copy is permanent disk cost.

## Install (or reinstall)

Listing 1: Installing (or reinstalling) `mmdc` at the pinned version.

```sh
export PATH=/home/boxd/node22/bin:$PATH
npm install -g @mermaid-js/mermaid-cli@12.2.0
mmdc --version   # must print 12.2.0
```

The `mmdc --version` line is the check, not a comment: if it prints anything other than `12.2.0`, the install did not land at the pinned version — check which `npm` ran (it must be the Node 22 one on the PATH above) and which prefix it used, then update the Binary line in this page if the install moved.

## Verify — render a real diagram end to end

Listing 2: Rendering the first Mermaid block from `docs/HOW-IT-WORKS.md` to SVG.

```sh
export PATH=/home/boxd/node22/bin:$PATH
# Extract the first Mermaid block from docs/HOW-IT-WORKS.md to a .mmd
# file (any extractor works; keep the scratch files outside the repo,
# e.g. under /home/boxd/mmdc-verify/), then:
mmdc -i how-it-works-1.mmd -o how-it-works-1.svg -b transparent
```

Expected result: the command exits 0 and produces a valid SVG — a file that starts with `<svg`, about 200 KB for these diagrams — containing every node label from the source block, for example `Guide`, `Builder`, `Registry`, `Trust Wallet Core`. An error page or an empty file is a failed render, not a pass: if the SVG is empty, the Chromium launch failed, and the first thing to check is the Puppeteer cache at `/home/boxd/.cache/puppeteer/chrome/`.

Last verified 2026-11-28: all three `HOW-IT-WORKS.md` diagrams rendered to valid SVGs (203,240 / 205,772 / 207,858 bytes) with every sampled node label present, on the freshly reinstalled 12.2.0.

## Next step

For the diagrams this tool renders, see [the how-it-works guide](HOW-IT-WORKS.md). For the diagram sources kept in the archive, see `docs/archive/lane-d-diagrams-2026-11-20/`.
