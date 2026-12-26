# Bawa audit toolchain (pinned)

## What this document is, and what you will be able to do after reading it

This document records the pinned audit toolchain for Bawa's AI-led,
separate-context security review — W4 research lane T38, snapshot
`981d0ba`, 2026-11-12. After reading it you will be able to run the
dependency scans, static-analysis tools, property-based tests and
fuzzers in the right order, explain why each tool is pinned to the
version it is pinned to, re-pin a tool before the next audit pass, and
state the applicability limits that stop any of these tools being
presented as a complete audit.

This is the prerequisite toolchain for the audit lanes (T40–T49). It
is NOT an independent human audit or external certification. Nothing
here replaces a human reviewer reading the code, and nothing here
verifies cryptographic correctness — only known test vectors and
differential testing do that (see §5).

## How pins were verified

Every version below was verified first-hand on 2026-11-12 against a
registry (npm / PyPI / Maven Central) or an upstream changelog, from
the VM. Where verification was partial, the pin says so. Re-verify
every pin before the second audit pass — Semgrep, Ruff and Hypothesis
release weekly or near-weekly, so a pin from 2026-11-12 is stale by the
time you run the next pass. Never install a tool with `@latest` or an
unpinned version in an audit run: an unpinned install can silently
pull a compromised or behaviour-changed release, and it makes the run
unreproducible.

Repo facts the toolchain is sized for (snapshot `981d0ba`):

- JS: Node `>=22 <23` (VM: Node v22.23.4), plain JS in
 `tools/hdwallet-gen` (one dependency, `@trustwallet/wallet-core`
 4.9.3, WASM), React 19 + Vite 8 + TypeScript 5.9 + Vitest 4.1.3 in
 `apps/web`. Lockfiles in both projects. Lint configs exist now (flat
 `eslint.config.mjs` at the root and in `apps/web`; eslint 0 errors
 at token-gaps `734cfef`, 2026-11-28); no SAST config in the repo.
 *SAST* (static application security testing) is the class of tools
 that read source code and flag suspect patterns without running it.
- Python: `>=3.11` (VM: 3.12.3), `requirements.txt` pins
 `cryptography==50.0.2`, `bip-utils==2.12.3`. No pyproject.
 `requirements.lock` (R02, 2026-11-12) freezes the full transitive
 graph with hashes (pip-compile --generate-hashes, 23 packages);
 install it with `pip install --require-hashes -r requirements.lock`.
 Code: `tools/make_wallet.py`, `tools/decrypt_seed.py`, `test/*.py`.
- Android: AGP 8.2.2, Kotlin 1.9.22, Compose BOM 2024.02.00,
 compileSdk 35, minSdk 33, JDK 17, ZXing core 3.5.3. Watch-only
 testnet app: no signing, no broadcast, no Trust Wallet Core AAR.
 Update 2026-11-28 (Lane A docs audit): the AAR line above is the
 2026-11-12 snapshot — the Trust Wallet Core 4.8.4 AAR is now built
 from source and in-tree (Step 4, `f9f312b`, 2026-11-28),
 `ENGINE_BINDING_AVAILABLE` is `true`, on-device derivation is
 bound, not stubbed; on-device execution is still unverified.
 (Correction 2026-12-01, docs-refresh Lane D: on-device execution is
 now verified — Phase 1C fixture gate PASSED on-device, emulator
 AVD p1c.)
- CI today (`.github/workflows/ci.yml`, 2026-11-30, token-gaps
 `177d4b0b`) runs eight jobs — `node-tests`, `root-tests` (root lint
 + `node --test tests/*.test.mjs`), `python-tests`, `secret-scan`
 (the repo's own `scripts/secret-scan.mjs`, on every push/PR),
 `docs-checks`, `web` (typecheck, lint, vitest, build, bundle-size
 gate, `npm audit`), `e2e` and `floor-guard` — and the manual
 `.github/workflows/security-audit.yml` runs `npm audit`, `pip-audit`,
 Bandit, Ruff, Semgrep and OSV-Scanner. No fuzzer in CI.

## 1. Dependency-vulnerability scanning (run first — minutes, no new deps)

Run this section first. It takes minutes, needs no new repository
dependencies, and establishes the baseline before any fix is attempted
— if you fix first and scan later, you cannot tell what the scan
would have found, and you cannot prove the fix changed anything.

| Tool | Pin (verified 2026-11-12) | Licence | Install / run (repo root unless noted) |
|---|---|---|---|
| `npm audit` | Bundled with Node 22 toolchain | — | `cd tools/hdwallet-gen && npm audit --omit=dev`; `cd apps/web && npm audit` |
| OSV-Scanner | **v2.7.1** (upstream CHANGELOG, top entry; GitHub API was rate-limited for the shared egress IP so the tag was not API-verified) | Apache-2.0 | `go install github.com/google/osv-scanner/v2/cmd/osv-scanner@v2.7.1` (needs Go >= 1.27; VM Go is 1.22.2 — use the release binary or a newer Go) or the release binary; `osv-scanner --lockfile tools/hdwallet-gen/package-lock.json --lockfile apps/web/package-lock.json --lockfile requirements.txt` (requirements.txt is a supported lockfile input) |
| `pip-audit` | **2.10.1** (PyPI) | Apache-2.0 | `pip install pip-audit==2.10.1`; `pip-audit -r requirements.txt` |
| OWASP Dependency-Check (Gradle) | **13.0.0** (Repology newest 2026-08-11 + independent Sept 2026 skill; confirm on the Gradle Plugin Portal at first use) | Apache-2.0 | Plugin `org.owasp.dependencycheck` version `13.0.0`; `./gradlew dependencyCheckAnalyze --no-configuration-cache` (config-cache-incompatible). Needs an NVD API key for sane DB sync times. |

Optional (account required, not the baseline):

| Tool | Pin | Licence | Notes |
|---|---|---|---|
| Socket CLI (`@socketsecurity/cli`) | **1.14.1** (npm) | — | Free tier: 1 seat, 1,000 scans/month. Catches malicious packages (install scripts, network, obfuscation) that CVE scanners miss. Needs account + API token. |
| Snyk CLI (`snyk`) | **1.1308.4** (npm) | — | Free tier: 200 Open Source tests / 100 Code tests. Needs account. |

Why these tools, and what each one adds: `npm audit` and `pip-audit`
report known vulnerabilities in the dependencies you actually have
installed. OSV-Scanner does the same against the OSV database and
covers all three lockfiles in one run, which is why it is the
cross-check. Dependency-Check covers the Gradle side, which the npm
and Python tools cannot see. Socket and Snyk are optional because they
need accounts; Socket's value is that it catches *malicious* packages
(install scripts, network exfiltration, obfuscation) that CVE scanners
miss entirely, because a malicious package has no CVE until someone
discovers it.

Cross-checks (do not make either the baseline): Trivy **0.76.1**,
Grype **0.121.0** (both from a 5 Nov 2026 head-to-head: OSV-Scanner
found 109/109 vulns, Trivy 105, Grype 104). Trivy WARNING: v0.69.4
was malicious in the Feb–Mar 2026 supply-chain incident
(`setup-trivy` / `trivy-action` compromised concurrently). Pin
Trivy >= 0.70.0 only and verify release SHAs. The incident is why
the pin floor exists: a scanner you install is itself a supply-chain
dependency, and a compromised scanner is worse than no scanner.

Safety **3.8.1** (PyPI) was evaluated and NOT adopted: `pip-audit`
covers the same ground without an account; Safety 3.x auth
requirements were not confirmed for this repo. Not adopting a tool is
a decision, not an oversight — the reason is recorded here so the next
auditor does not re-evaluate it from scratch.

## 2. Static analysis (SAST)

SAST tools read source code and flag suspect patterns without running
it. They find patterns, not logic bugs — a SAST tool can flag a use of
`eval`, but it cannot tell you whether a derivation path is correct.
That limit is stated again in §5; it is worth stating here too,
because the most common mistake with SAST is presenting its output as
a security verdict.

| Tool | Pin (verified 2026-11-12) | Licence | Run |
|---|---|---|---|
| Semgrep | **1.185.0** (PyPI) | Engine LGPL-2.1; rules under Semgrep Rules Licence | `pip install semgrep==1.185.0`; `semgrep scan --config p/javascript --config p/typescript --config p/python --config p/kotlin --config p/security-audit --config p/secrets`. Weekly releases — re-pin at each run. Default is local-only; code is not uploaded. |
| ESLint | **10.14.0** (npm) | MIT | Flat `eslint.config.mjs` files exist at the root and in `apps/web`. Node 22 supported. |
| `eslint-plugin-security` | **4.2.1** (npm) | MIT | Cheap tripwire only. Benchmarked recall 11/40 (27.5%) at 4.0.1, 0/6 SQL injection, ~1:1 true:false positives at 2.1.1. Never present it as the audit. |
| CodeQL | `github/codeql-action` **v4.39.1** (bundles CLI **2.27.3**; versions checked 31 Oct 2026) | GitHub | GitHub Actions code scanning. Strongest for taint tracking. Verify GitHub Advanced Security availability for this repo first; private repos need GHAS. CLI fallback: download the CLI release and run `codeql database create` + `codeql database analyze` locally. |
| Bandit (Python) | **1.9.4** (PyPI) | Apache-2.0 | `pip install bandit==1.9.4`; `bandit -r tools test` |
| Ruff (Python) | **0.17.4** (PyPI) | MIT | `pip install ruff==0.17.4`; `ruff check --select S tools test`. Default `ruff check` does NOT enable the security rules — `--select S` (flake8-bandit) is mandatory for audit use. Ruff-S is a subset of Bandit; Bandit is the authority, Ruff-S the fast CI gate. |
| Android Lint | Ships with AGP **8.2.2** (no separate pin) | Apache-2.0 | `./gradlew :app:lint` |
| MobSF (Android) | **4.6.4** (PyPI, 31 Oct 2026) | GPL-3.0 | `pip install mobsf==4.6.4` or Docker `opensecurity/mobile-security-framework-mobsf:4.6.4`. Scans the built APK (static). Dynamic analysis needs a rooted emulator (docs: up to API 30) or a physical device (v4.6.2+); our target is API 33–35, so treat dynamic analysis as LIMITED and static as the usable part. MobSF itself had CVEs at <= 4.4.6 — pin >= 4.6.4. |
| detekt (Kotlin) | **1.23.8** (stable line) | Apache-2.0 | Code smells / complexity ONLY — not a security scanner, do not present it as one. Optional. Do NOT use 2.0.0-alpha.6: it needs Kotlin 2.4 / Gradle 9 / AGP 9 / JDK 25 and is incompatible with this repo (Kotlin 1.9.22 / AGP 8.2.2 / JDK 17). |

Two entries need a warning label, because their output is often
over-read. `eslint-plugin-security` is a cheap tripwire only: its
benchmarked recall is 11/40 (27.5%) at 4.0.1, 0/6 on SQL injection,
and roughly one true positive per false positive at 2.1.1. It is
useful as a fast signal in the editor, and it is not an audit.
`detekt` is a code-smell and complexity tool, not a security scanner;
its presence in this section is for completeness, and its findings
must never be presented as security findings. The detekt version
warning is concrete: 2.0.0-alpha.6 requires Kotlin 2.4, Gradle 9,
AGP 9 and JDK 25, none of which this repo uses, so installing it
would break the build rather than audit it.

CodeQL deserves a note of its own: it is the strongest tool here for
*taint tracking* — following untrusted data from its source (user
input, a file, a network response) to a dangerous sink (a shell
command, a SQL query, a private-key operation). If you can only run
one SAST tool thoroughly, run CodeQL. But first verify GitHub Advanced
Security availability for this repo: private repos need GHAS, and if
it is not available, the CLI fallback (download the CLI release and
run `codeql database create` + `codeql database analyze` locally) is
the route.

## 3. Property-based, fuzzing and differential testing

Where SAST reads code, this section runs it — with generated inputs,
with random inputs, and against an independent implementation. These
are the tools that catch logic bugs, which is exactly what SAST cannot
do.

| Tool | Pin (verified 2026-11-12) | Licence | Use |
|---|---|---|---|
| fast-check | **PROPOSED 4.10.2** (npm; absent from `apps/web/package.json` at 2026-12-26 — property tests currently run as seeded deterministic loops, see `apps/web/src/wallet/audit-lane6-guards.test.ts`) | MIT | Property tests in Vitest (`apps/web`) and `node:test` (`tools/hdwallet-gen`). Properties: derivation determinism, invalid-input rejection (malformed mnemonics, bad extended keys, bad paths), round-trips. The JS workhorse. |
| Hypothesis (Python) | **6.170.15** (PyPI) | MPL-2.0 | Property tests for `tools/*.py`; differential oracle against the JS side. |
| Jazzer.js (`@jazzer.js/core`) | **4.0.0** (npm, 15 Apr 2026) | Apache-2.0 | Coverage-guided JS fuzzing (libFuzzer). `npm install --save-dev @jazzer.js/core`; `npx jazzer FuzzTarget`. ESM needs Node >= 20.6 (repo Node 22 OK); Linux x86_64 supported. Fuzz the JS wrapper inputs (mnemonic strings, xkey strings, derivation paths) — NOT the wallet-core WASM internals (no source, no harness). Caveat: the Node 22 native-addon build has not been verified on this VM — the implementation lane must run one smoke fuzz target first. |
| Differential testing | No new tool | — | Extend `test/differential_test.py` (today: 2 vectors, BTC + ETH) with all 24 official BIP-39 vectors, BIP-32 vectors and an invalid-input matrix; wallet-core (JS) vs `bip-utils` (Python). Pass criteria: byte-identical addresses for every valid vector; both sides reject the same invalid inputs, or the divergence is documented. |

A *property test* asserts a property that must hold for every input
("derivation is deterministic", "a malformed mnemonic is always
rejected") rather than a single fixed example; the framework then
generates hundreds of inputs to try to break the property. *Fuzzing*
is the same idea taken further: feed random or mutated inputs to a
target and watch for crashes, hangs, or assertion failures. A
*differential test* runs two independent implementations of the same
thing on the same inputs and requires them to agree — here, the JS
wallet-core side against the Python `bip-utils` side. The pass
criteria are deliberately strict: byte-identical addresses for every
valid vector, and both sides rejecting the same invalid inputs (or the
divergence documented, with a reason, rather than silently tolerated).

Rejected: **jsfuzz** — DO NOT USE. Last release 1.0.15, Jan 2021;
last commit Apr 2021; unmaintained. (Evaluated and rejected on
maintenance grounds, not popularity.) An unmaintained fuzzer is worse
than no fuzzer: it gives the appearance of fuzz coverage while its
engine, its corpora handling, and its crash reporting have not kept up
with the runtime it runs on.

## 4. Run order for the audit lanes (T40+)

The order is deliberate: cheap and broad first, slow and deep last,
so that a failure in an early step does not waste days of work in a
later one.

1. Dependency scans (Section 1): minutes, no new repo dependencies.
 Record the baseline before any fix.
2. Semgrep + Bandit + Ruff `--select S` + Android Lint: minutes,
 source-only, no build needed (except Android Lint, which needs a
 Gradle build).
3. ESLint + security plugin (new config first) + MobSF (needs a
 built APK) + Dependency-Check (needs NVD key; first DB sync is
 slow) + CodeQL (needs GHAS or a local CLI run).
4. Property tests (fast-check / Hypothesis), differential expansion,
 Jazzer.js targets: days of implementation work, not a scan. Do not
 schedule this step as if it were a scan; it is engineering work,
 and it needs its own lane and its own time.

## 5. Applicability limits (read before claiming coverage)

Read this section before writing any sentence that begins "the audit
found" or "the audit proves". Each limit below is a boundary on what
the toolchain can claim:

- No tool here verifies cryptographic CORRECTNESS. Only known test
 vectors + differential testing do that. SAST finds patterns, not
 logic bugs in derivation. A clean SAST run says nothing about
 whether a derived address is the right address.
- No tool sees inside `@trustwallet/wallet-core` 4.9.3 WASM. It is an
 npm artifact; auditing wallet-core itself is out of scope for T38.
 Audit lanes may cite the upstream Trust Wallet Core audit, but must
 not claim this repo's review covers it.
- Scanners need network (OSV.dev, PyPI, NVD, GitHub Advisory DB).
 Offline CI must use `--offline` plus pre-downloaded databases —
 otherwise the scan fails, or worse, silently reports a stale
 database as current.
- Semgrep releases weekly: rule behaviour moves between pins. Re-pin
 and re-baseline at each audit pass, or you will compare two runs
 that used different rules and call the difference a finding.
- `npm audit` / `pip-audit` / OSV-Scanner report KNOWN
 vulnerabilities only. A clean result is not proof of safety; a
 finding needs a reachability judgement (is the vulnerable code path
 reachable in Bawa?) before it becomes a severity. A vulnerable
 dependency that Bawa never calls is not a Bawa vulnerability.
- Dependency-Check CPE matching is noisy for Android/Compose
 artifacts — expect false positives; OSV-Scanner is the
 cross-check. The repo has no Gradle lockfile, so OSV-Scanner
 cannot resolve Gradle versions from a lockfile; Dependency-Check
 (or Gradle dependency locking, a T40+ decision) covers Android.
- MobSF dynamic analysis is effectively unavailable for our API 33–35
 target on an emulator; do not claim dynamic coverage. Static APK
 analysis is the usable part.
- Jazzer.js cannot fuzz the WASM boundary. Fuzzing wallet-core
 internals would need a native harness against Trust Wallet Core
 source — out of scope.
- Adding these tools as repo devDependencies would change lockfiles
 and widen the supply-chain surface (cf. the July 2025
 `eslint-config-prettier` compromise). Run them from pinned CI
 installs, not from the repo's dependency tree. The exceptions are
 fast-check (proposed, see the table) and Hypothesis, which become test dependencies when adopted and must be
 added by the implementation lanes with exact pins.

## 6. Baseline scan results (evidence, 2026-11-12, snapshot 981d0ba)

Full outputs: `T38/evidence/` in the fan-out lane dir
(`npm-audit-*.txt`, `pip-audit.txt` + `.json`, `bandit.txt`,
`ruff-check.txt`, `ruff-select-S.txt`, `tool-versions.txt`). The
numbers below are the 2026-11-12 baseline. They are evidence of what
the toolchain found on that date, not a statement about the repo
today — the dated updates interleaved below record what changed
afterwards, and the baseline figures stay as the dated record.

- `npm audit` on `tools/hdwallet-gen`: **0 vulnerabilities**.
- `npm audit` on `apps/web`: **4 vulnerabilities (2 moderate,
 2 high)** — `@vitest/mocker` (GHSA-82fw-gwwq-j7x9,
 GHSA-qxg6-89mg-rqv8); `react-router` 7.14.0 (9 advisories incl.
 GHSA-49rj-9fvp-4h2h, GHSA-8x6r-g9mw-2r78); `vite` 8.0.7
 (7 advisories incl. GHSA-9jrq-w75r-8gcw). Fixes need bumps
 (vitest 4.1.12, react-router 7.18.5, vite 8.3.8) — for the
 implementation lanes, not T38. Scope note: the vite /
 react-router advisories are dev-server / SSR scoped; the shipped
 web starter is a static Vite build. Reachability must be
 adjudicated by T40+, not assumed. A dev-server vulnerability in a
 static build is not automatically a shipped vulnerability — but it
 is not automatically harmless either, which is why adjudication,
 not assumption, is the required step.
 Update 2026-11-28 (Lane A docs audit): the bumps landed and
 `npm audit` for the web app is 0 vulnerabilities at token-gaps
 `734cfef`, re-verified first-hand on loud-stone 2026-11-28; the
 4-vulnerability figure above is the 2026-11-12 baseline. (Update
 2026-12-01, docs-refresh Lane D: still 0 vulnerabilities at main
 `41091d58`, Phase 11.) (Update 2026-12-02, fix-audit-3 Lane F,
 audit-redo finding 1F-F35: the 0 figure does not reproduce against
 the live advisory DB — at main `0a1963f2` the web audit is 4 high,
 one `ws` advisory (GHSA-37g9-w4hg-h9qr) via 4 paths; the
 `41091d58` lockfile audits 4 high against the live advisory DB
 today, so the 0 figure does not reproduce now — see
 `docs/CAPABILITY-MAP.md`. Remediation is a separate owner decision;
 see the exception recorded in `docs/release-procedure.md` §2,
 audit-redo finding 1F-F30.) The lesson of that chain of updates is
 worth stating plainly: an `npm audit` result is a statement about a
 lockfile *against the advisory database on the day it ran*. The
 advisory database moves, so a 0 from last week is not a 0 today,
 and the correct response is to re-run and adjudicate, not to cite
 the old number.
- `pip-audit -r requirements.txt`: **1 distinct advisory, 2
 entries** — `ecdsa` 0.19.2, PYSEC-2026-1325 (CVE-2024-23342,
 GHSA-wj6h-64fc-37mp), Minerva timing attack on P-256
 (`sign_digest()` leaks the nonce; private-key discovery).
 `fix_versions` is EMPTY: upstream considers side channels out
 of scope and there is no planned fix. `ecdsa` is a transitive
 dependency via `bip-utils` 2.12.2. Reachability in Bawa is TBD:
 `bip-utils` uses `ecdsa` for secp256k1, the advisory is
 P-256-specific. T40+ must adjudicate; do not present this as a
 confirmed exploitable finding in Bawa.
 Adjudicated 2026-11-19/20 (diagnostics lane, re-verified first-hand
 by Lane D): `bip_utils` selects the coincurve backend at runtime
 (`EccConf.USE_COINCURVE` true), the ecdsa-backend wrapper exposes no
 signing method, and our tools never sign — verdict: accepted residual
 risk, no fix version exists. See ADR-0008 (`docs/adr/0008-ecdsa-residual-risk.md`).
 (Also: the pinned `bip-utils` version is 2.12.3, not 2.12.2 as
 written above.)
- Bandit (`bandit -r tools test`, 1,123 lines): **18 issues — 6
 Low, 12 Medium, 0 High**. All Medium are B108 hardcoded `/tmp`
 strings in test fixtures; Low are B101 asserts in tests and
 B404/B603 subprocess use in tests and in
 `tools/make_wallet.py:19,361`. No High. The Mediums are test-fixture
 paths, not production secrets — but they are still recorded, because
 a future reader should not have to re-derive that judgement.
- Ruff default: **18 errors** (style: EXE001, I001, SIM117,
 TRY004, SIM115, BLE001 incl. `make_wallet.py:282` blind
 `except Exception` around decrypt verification). Ruff
 `--select S`: **16 errors**, same classes as Bandit.
- OSV-Scanner v2.7.1 (built via `go install`, toolchain
 auto-switched to go1.27.4; system Go is 1.22.2): **7 packages,
 22 vulnerabilities (1 Critical, 6 High, 13 Medium, 2 Low), 21
 fixable** across the three lockfiles. npm matches `npm audit`
 exactly (19 advisories: react-router 9, vite 7,
 @vitest/mocker 2, vitest 1). Python adds 3: `certifi`
 2026.7.22 PYSEC-2026-4320 (CVSS 9.1, fixed 2026.10.18),
 `ecdsa` 0.19.2 PYSEC-2026-1325 (CVSS 7.4, no fix — the
 unfixable one), `idna` 3.9.0 PYSEC-2026-215 (CVSS 6.9, fixed
 3.15). RESOLVER WARNING: `pip-audit` against the actually
 installed tree found ONLY `ecdsa` — a fresh
 `pip install -r requirements.txt` today installs certifi
 2026.10.23 and idna 3.20 (both clean), while OSV-Scanner's
 manifest resolution picked older transitive versions
 (2026.7.22 / 3.9.0). The certifi 9.1 and idna 6.9 are therefore
 resolution-dependent, not installed-tree facts. T40+ must pin
 the actual installed tree (`pip freeze`) before adjudicating,
 and the repo should gain a Python lockfile (PEP 751
 `pylock.toml` or `pip-compile`) so scans are deterministic.
 This is the single most important toolchain gap after the
 missing configs: `requirements.txt` without a lockfile makes
 Python results resolver-dependent. Two scanners disagreeing is
 not, on its own, evidence that either is wrong — here the
 disagreement is explained by resolution: one scanned the
 installed tree, the other resolved the manifest fresh, and the
 manifest resolution picked older transitive versions than the
 installed tree actually has.
 Update 2026-11-20 (Lane D): `requirements.lock` now exists
 (pip-compile style, hashed pins, `ecdsa==0.19.2` via `bip-utils`),
 so scans against the lockfile are deterministic.

## 7. Reproducible commands (copy-paste, repo root)

Every command below is copy-pasteable from the repo root. They are
the commands that reproduce the baseline in §6; run them in order,
and record the output alongside the pin versions you used.

```sh
# Node 22 on the VM:
export PATH=~/workspace/android-tooling/node22/bin:$PATH
# JS deps
npm --prefix tools/hdwallet-gen audit --omit=dev
npm --prefix apps/web audit
# Python deps + SAST (in a venv)
python3 -m venv /tmp/audit-venv && /tmp/audit-venv/bin/pip install \
  pip-audit==2.10.1 bandit==1.9.4 ruff==0.17.4 semgrep==1.185.0
/tmp/audit-venv/bin/pip-audit -r requirements.txt
/tmp/audit-venv/bin/bandit -r tools test
/tmp/audit-venv/bin/ruff check --select S tools test
/tmp/audit-venv/bin/semgrep scan --config p/javascript \
  --config p/typescript --config p/python --config p/kotlin \
  --config p/security-audit --config p/secrets
# Android (needs JDK 17 + Android SDK at
# ~/workspace/android-tooling/)
./gradlew :app:lint
# MobSF (needs a built APK): pip install mobsf==4.6.4
```

Notes on running these: the Python tools go into a throwaway venv
(`/tmp/audit-venv`), not into the repo — see §5 on why audit tools
stay out of the dependency tree. The Node 22 path export at the top
is the VM's Node location; if your machine has Node 22 on its PATH
already, skip it. The Semgrep command lists all five configs
explicitly because the default config set does not include them all;
omitting `--config p/secrets` would silently skip the secret-detection
rules, which is the one rule set this repo most needs.

## Where to go next

- For the accepted residual risk and its adjudication, read ADR-0008
 (`docs/adr/0008-ecdsa-residual-risk.md`).
- For the release gates that decide whether a finding blocks a
 release, read `docs/SECURITY-RELEASE-GATES.md`.
- For the overall security posture and the standing security rules,
 read `docs/SECURITY.md`.
