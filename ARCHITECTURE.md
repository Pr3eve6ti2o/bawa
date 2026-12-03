# Architecture

This is the code map for Bawa on `main` (base commit `4f9b33d9`, 2026-12-02 — the fix-audit-2 merge; the token-gaps line is preserved as the `panel-rebuild/token-gaps` branch at `f386105f`, and the live site serves the latest published build of `main` from `gh-pages`). Read it alongside `README.md` and `CONTRIBUTING.md`.

## Repository map

The repository architecture (source: `docs/archive/lane-d-diagrams-2026-11-20/repository-architecture-diagram-1.mmd`, corrected 2026-12-02 for EVM broadcast and the 87-chain registry):

```mermaid
flowchart TB
    accTitle: Bawa wallet-builder repository architecture
    accDescr: ai/ classifies requests into seven profiles. scripts/build-wallet.mjs selects only registry-defined stacks, then generates, verifies and reports. scripts/generate-project.mjs scaffolds generated/<profile-id>. apps/web alone consumes packages/contracts. Secrets never cross from offline generation or the web vault into watch-only or public network layers. Web broadcast is EVM-only (first live mainnet send 2026-11-29); Android has neither signing nor broadcast.

    ai["ai/<br/>Request routing and prompts<br/>Classifies requests into 1 of 7 profiles"]
    registry["registry/<br/>Machine-readable JSON: profiles.json (7 profiles),<br/>capabilities.json, engines.json, ui.json<br/>Builder selects from these; never invents a stack"]
    build["scripts/build-wallet.mjs<br/>One prompt: classify → generate → verify → report"]
    generate["scripts/generate-project.mjs<br/>Project scaffolding"]
    output["generated/&lt;profile-id&gt;<br/>Scaffolded project"]
    contracts["packages/contracts<br/>TypeScript contracts<br/>Consumed by apps/web only"]
    android["apps/android<br/>Kotlin + Compose; watch-only<br/>No signing; no broadcast"]
    docs["docs/<br/>Guides 01–16 + mainnet docs"]

    subgraph secretBoundary["tools/ + apps/web vault — TRUST BOUNDARY<br/>Mnemonic, seed and private keys never enter apps/android or public network layers"]
        web["apps/web<br/>React 19 + Vite; 87 chains (22 curated + 65 expansion)<br/>In-browser generation: Trust Wallet Core 4.9.3<br/>Vault: PBKDF2 + AES-GCM-256 in localStorage<br/>Offline signing; broadcast EVM-only (live 2026-11-29)<br/>broadcastSigned returns status disabled on other chains"]

        subgraph offlineTools["tools/ — offline, TTY-gated"]
            hd["tools/hdwallet-gen<br/>Node; wallet-core 4.9.3<br/>derive.js, generate.js, compare.js,<br/>extended-key.js, derive-ton.js"]
            make["tools/make_wallet.py<br/>Python; bip-utils"]
            decrypt["tools/decrypt_seed.py<br/>Python; bip-utils"]
        end
    end

    ai --> build
    registry --> build
    build --> generate
    generate --> output
    contracts --> web
```

> **Remaining gap (updated 2026-12-02, fix-audit-3 C-M11):** this map was drawn against `bcf180e` (token-gaps line, 2026-11-29) and has NOT been re-verified section by section against the changes since — the §56–§69 polish (`0b787f8`), the UI/UX next-phase merge (`0a1963f2`) and the fix-audit-2 merge (`4f9b33d9`), which added modules this map does not cover (payment pages, per-phrase API keys, the vault-crypto leaf). A line-by-line re-check against `4f9b33d9` is still owed — do not treat this map as re-verified at the new base.
