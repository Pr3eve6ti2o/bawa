# Builder checks from the 2026-12-26 audit sweep

This page turns one audit sweep into build steps. Each row gives the
check a builder runs while building a wallet from this guide, and
where the example wallets stand today. Wording stays in builder
terms: what to build, what to verify, and which evidence closes the
row. Rows marked "example wallet" describe the shipped examples;
rows marked "your build" are decisions and checks for a new build.

## Endpoints and chain data

- **Ronin, ZetaChain, Starknet endpoints (A054, A055).** Builder
  check: registry endpoints answer a balance call and a browser CORS
  preflight on the day you ship. The registry now lists
  `2020.rpc.thirdweb.com` + `api.roninchain.com/rpc` (Ronin),
  `7000.rpc.thirdweb.com` + `zeta-chain.drpc.org` (ZetaChain), and
  Starknet PublicNode + the Starkscan JSON-RPC route the adapter
  uses, so registry and adapter agree. The Ronin official endpoint stays second; Cloudflare refuses some egress addresses, which the probe reports. Re-probed 2026-12-26 with
  `eth_chainId`, `eth_getBalance` and OPTIONS preflight.
- **Endpoint and CORS probing (A053, A060).** Builder check: run
  `node scripts/probe-endpoints.mjs` on a schedule; it probes every
  registry endpoint for liveness and `access-control-allow-origin`
  and exits non-zero on drift. Fuse answers CORS today; ETC,
  Provenance and XRP routes still want a browser-side check in your
  build, and hardcoded adapter URLs join the same probe list.
- **Derivation verification (B13, B05).** Builder check: each chain
  family carries a reference vector or a reference-wallet restore
  record before you claim compatibility. Starknet (Argent proxy,
  receive-only) and Kaspa pin SDK test vectors; Sui, Aptos, NEAR,
  LTC and DOGE signing wants the same treatment in your build.
  UTXO receive discovery scans the BIP-44 gap-20 window; account
  discovery beyond account 0 is a stated scope choice for your
  build, shown to the user at restore time.
- **Logo attribution (A101).** Builder check: every chain logo
  carries its source and licence in the asset manifest. Sources in
  the examples span Trust Wallet assets, DefiLlama, CoinGecko and
  Tatum; a single blanket licence line covers only the Trust Wallet
  subset, and trademarks stay with their owners.

## Builder and generated projects

- **Scaffolder scope (A074, A075).** The builder scaffolds: it
  classifies the request, validates the profile, and copies a
  starter. Generated output keeps `file:../../packages` workspace
  links and parent-repo tools, and chain/feature choices select a
  profile rather than rewriting code. Builder check: present the
  scaffold step and the guide sequence as one flow, and verify a
  generated project builds inside the repository layout.
- **Classifier fail-closed routing (A078).** Named chains outside a
  profile (Hyperliquid, Solana, Sui) and named features no profile
  provides (multisig, email-delivered seed, social recovery,
  custodial, account abstraction) return unclassifiable with a
  reason. Builder check: add a probe per chain and feature you
  advertise, in `tests/classifier.test.mjs` style.
- **Tools audit (A082).** Builder check: inventory every tool under
  `tools/` with its input, output and secret handling before
  shipping it. `tools/decrypt_seed.py` writes the recovered phrase
  to a 0600 file, to the terminal, or to stdout only under the
  explicit `--stdout` flag; derive and generate tools read dummy
  or operator-supplied test material in CI.

## Signing, payments and swaps

- **Signing-path inventory (A029, A027).** Builder check: regenerate
  the signing-path table from code each release: path, user tap,
  simulation, broadcast route. Send broadcast runs on EVM chains;
  swap execution, including the STON.fi TON route, sits behind the
  opt-in unverified-paths build flag and stays off in the default
  build. Docs, README and SECURITY state the same split.
- **TON payment completion (A012, A134).** Builder check: a TON
  native payment completes against a masterchain anchor
  (`inclusionAnchorSeqno`); until the anchor fetch lands, the payer
  page shows the settling state with its reason. Aptos hash-less
  rows dedupe on amount plus timestamp with duplicate-row handling,
  and Starknet completion reads the block timestamp from the
  Starkscan route.
- **TON devnet validity window (A034).** Builder check: cap
  `valid_until` on every TON signing path, including the seqno-0
  deploy case, and keep the separate devnet derivation. The STON.fi
  screen default is 600 seconds; the library call takes the same cap.
- **Swap allowance after a stopped swap (A042, A032).** Builder
  check: when a swap stops after approval, the web flow offers a
  revoke step for the remaining allowance (the Android Approvals
  screen already revokes with a confirmed transaction), and
  exact-amount or expiring approvals keep the window short.
  gas.zip stays behind the unverified-paths flag until its deposit
  address is pinned the way Velora's router is pinned in tests.
- **History parsers and HTLC store (N1).** Builder check: audit the
  STON.fi HTLC secret store (encrypted under the vault key, deleted
  with the vault) and each history-adapter parser with fixture
  rows, including duplicate, reordered and hash-less rows.

## Vault, keys and accounts

- **Unlocked-state lifetime (A015).** Builder check: keep phrase,
  passphrase and vault-key material in memory for the shortest
  unlocked window your UX allows, zero buffers after use, and treat
  page-script integrity (CSP, dependency pinning) as part of the
  vault design, since script running in the unlocked page reaches
  the same material.
- **API key generations (A014).** Builder check: state the
  generation rule at creation: wiping and re-importing the same
  phrase re-issues generation 0, and the stored fingerprint is a
  hash of the seed. A server that verifies keys is a your-build
  addition; the example key gates nothing server-side.
- **Passphrase wallet check (A010).** Builder check: store a
  non-secret first-address check inside the vault envelope so a
  mistyped passphrase is caught at unlock, and bind the
  passphrase-used flag into the envelope rather than plain
  localStorage.
- **Android watch-account storage (A068).** Builder check: watch
  xpubs reveal the full address tree, so encrypt the watch list at
  rest or state the xpub-privacy scope in the app. The Android
  vault itself is Argon2id/PBKDF2 wrapped by the Keystore, with
  backup and cleartext off.
- **Key generation and SLIP-0010 guards (B01, B07).** Entropy comes
  from `crypto.getRandomValues` into `createWithEntropy`, zeroed
  after use, with a guard test on the seeding path. SLIP-0010
  ed25519 derivation is hardened-only with published vectors in
  `apps/web/src/wallet/audit-lane6-guards.test.ts`.

## Supply chain, CI and docs accuracy

- **Scan gate (A086, B78).** The manual security-audit workflow
  runs every scan and fails at the end when any scan fails; it now
  also runs `npm audit signatures` and emits a CycloneDX SBOM.
  Scheduling it, and adding CodeQL, MobSF, Wycheproof and
  coverage-guided fuzzing, are your-build choices with CI-time
  costs stated in `docs/SECURITY-AUDIT-TOOLCHAIN.md`.
- **Secret scanning (A065).** CI scans the working tree on every
  push and pull request; a one-time full-history gitleaks scan was
  triaged on 2026-11-30. Builder check: schedule the full-history scan
  and test any candidate key against its provider before treating
  a finding as closed.
- **Dependabot queue (A088).** Seven ecosystems update weekly;
  minor and patch updates now group into one pull request per
  ecosystem. Builder check: triage majors one by one with the
  qualification run the wallet-core pin requires.
- **Docs-vs-manifest accuracy (B50, B79).** ADR-0001 states the
  current web wallet-core pin (4.11.1; Android AAR 4.8.4), ADR-0005
  records noble signing alongside Wallet Core and corrects the
  `mnemonic` row, and fast-check is marked PROPOSED until it joins
  the manifest. `node scripts/check-doc-manifest.mjs` fails when
  these claims drift from `apps/web/package.json`. Property-style
  loops run seeded and deterministic with expected-count assertions
  (H06) until fast-check lands.
- **Supply verification (A104, A119).** Builder check: verify the
  Android AAR against `apps/android/app/libs/PROVENANCE.md`
  checksums in CI, keep the debug keystore for debug builds, and
  qualify the wallet-core 4.11.2 upgrade with the derivation and
  signing suites before pinning it.
- **CSP and hosting (A023).** The offline page carries its own CSP
  meta. Builder check: serve the header policy from a host that
  sets headers (frame-ancestors included), keep connect-src pinned
  per origin with a review note for each addition, and capture
  `securitypolicyviolation` reports in your build.
- **Captcha runner guardrails (A093).** The runner targets only
  allowlisted https origins and now also requires the operator
  attestation sentence for the exact origin
  (`CAPTCHA_OWNERSHIP_ATTESTATION`). Builder check: keep both
  gates, default-deny, per run.

## Wave 2 closures (2026-12-26)

- **Endpoint probing scheduled (A053, A060, A054).** The
  `endpoint-probe` workflow runs `scripts/probe-endpoints.mjs`
  weekly and on dispatch, with bounded concurrency and a 30-day
  report artefact; drift fails the scheduled run.
- **Signing-path inventory gated (A029, A027).**
  `docs/SIGNING-PATHS.md` lists every exported signer with its
  broadcast route; `tests/signing-paths-inventory.test.mjs` fails
  when code and table drift apart.
- **Tools inventory gated (A082).** `tools/README.md` inventories
  every tracked tool file with input, output and secret handling;
  `tests/tools-inventory.test.mjs` keeps it current.
- **API key generation rule shown (A014).** The API-key screen
  states that wiping and re-importing the same phrase re-issues
  the first key, and regenerating after re-import retires a
  shared key.
- **AAR checksums in CI (A104).** The Android CI job verifies the
  Wallet Core AAR/JAR against the PROVENANCE.md SHA-256 pins on
  every run.
- **Wycheproof-style + property slice (B81, B78, H06).**
  `signing-wycheproof.test.ts` pins invalid-signature rejection
  and seeded property loops with expected-count assertions; see
  the required test matrix in `docs/TESTING.md`.
