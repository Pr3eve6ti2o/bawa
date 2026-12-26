# Audit should-do notes for builders (2026-12-26)

This page records, for anyone building a wallet from this guide, the
precise scope of several library and provider facts and the release
checklist the builder runs before shipping. Each entry is dated;
recheck the dated entries when you publish your own build.

## Library facts, precisely scoped

- **CVE-2023-31290 (B45).** The advisory covers the Wallet Core WASM
  build in versions 2.9.0–3.1.0 and is fixed in 3.1.1. This guide
  pins a much later Wallet Core (see `docs/adr/0001-wallet-core-pin.md`);
  when you change the pin, re-run the regression check named in that
  ADR and record the result with the new pin.
- **Audit wording (B46, B57).** Describe audit status by named scope:
  which library, which version, which firm, which surface. The Shamir
  backup-share library cites Cure53/Zellic audits in its source header;
  read the cited reports for the exact version you pin before repeating
  the citation in your own guide. Keep `slip39-js` out of the build;
  the Python Shamir implementation serves as a test oracle only.
- **Dev-only oracles (B53).** `bip39` and `bitcoinjs-lib` appear only
  as development/test oracles. Compute PSBT fees from verified
  prevouts in your own code, and keep oracle packages out of the
  runtime dependency list. The `bigint-buffer` vendored copy is
  renamed (1.1.6), so advisory matching by name and version needs a
  manual watch entry (A099); `patches/README.md` records the patch
  state for each vendored package.
- **Solana libraries (B54).** `@solana/web3.js` 1.99.0 is exact-pinned
  as a development dependency. New Solana work targets `@solana/kit`,
  exact-pinned, so an install resolves the version you reviewed.
- **Licence record (B56).** viem's licence is MIT as recorded in its
  `src/LICENSE`; some registries display NOASSERTION because the
  top-level LICENSE is a pointer file. Record MIT in your SBOM.
- **Cardano plus passphrase (N2).** Wallet Core 4.11.2 refuses Cardano
  derivation when a BIP-39 passphrase is set. The regression pin in
  `core.test.ts` ("Cardano ignores the BIP-39 passphrase") trips on
  that change; run it in the upgrade qualification gate and decide the
  refusal message before adopting 4.11.2.

## Provider and registry facts (dated 2026-12-26)

- **NFT coverage (A048).** Lookup is wired on 40 chains; 38 were
  checked live on 2026-12-14, 55 are not checked, and Solana DAS is
  key-gated. Date-stamp the counts whenever you re-check.
- **Sui endpoint (A056).** Sui reads use the GraphQL endpoint
  (`graphql.mainnet.sui.io`); the deprecated fullnode JSON-RPC
  endpoint is removed from the registry and the CSP allowlist.
- **thirdweb endpoints (A057).** The six chains that returned 429 in
  an earlier probe answered 200 with correct chain IDs on re-probe
  (2026-12-26 audit fold); rate limits are dated observations, so
  re-probe under your own load before relying on a free endpoint.
- **Keyed-provider terms (A062).** The free/paid terms table was
  accessed 2026-12-23. Terms change; recheck each provider's current
  terms and date-stamp the table before you publish.
- **Keyless providers (A061).** Regenerate the keyless chain, price,
  swap, token and media provider inventory from the code at release
  time; a hand-kept list drifts as providers are gated or added.
- **Comparable projects (A118).** Star counts and licence tags for
  Wallet Core, WDK, AgentKit, BDK, iancoleman/bip39 and
  python-hdwallet were rechecked via the GitHub API during the
  2026-12-26 audit. Recheck and date-stamp if you cite them.
- **Source directory (B83).** Keep the trust labels on every source:
  snippet-only or unverified sources support a lead, and a
  recommendation rests on a source you opened and verified.

## Storage inventory (A020)

Web storage holds, by name: the vault envelope, its verbatim backup
envelope, the passphrase-used flag and the backup-done flag, plus
wallet-scoped caches (balances, history, token balances, discovered
receive addresses, hero total). Session drafts clear on lock.
Re-audit this inventory whenever a new storage key lands, and check
primary/backup envelope agreement on boot.

## Fixtures (A091)

Test phrases, xprv values and addresses in the tree are known public
vectors or labelled fixtures. When you add one, label it at the site
with its source so a secret scan can tell it from a real credential.

## Repository hygiene (A103, A109, A116, A087)

- Generated `test-results/` output stays out of git (`.gitignore`).
- `AGENTS.md` and `docs/DECISIONS.md` are the records of record; keep
  their tip references current when you merge.
- External links: run the link checker (`tools/check-links.py`) over
  the guide before publishing; internal links are checked in CI.
- CI: pin actions by hash, keep the concurrency group, and add
  Gradle dependency verification metadata when the Android build
  changes its dependency set.

## Release-gate checklist (B82)

A named reviewer works this list before a release. It adopts the
28 AI failure patterns and the 23-feature never-without-review list
from the audit bundle as a checklist:

1. Every verification gate asserts it inspected more than zero inputs,
   and a planted canary makes each gate fail (B80).
2. Address inputs validate their encoding (bech32 v0, bech32m v1+,
   Base58Check, EIP-55) with no error correction (B10).
3. Signing paths re-read live state (for TON: seqno, short
   `valid_until`, bounce flag, wallet/network binding, CRC16/tag,
   testnet-flag rejection on mainnet) (B23).
4. No analytics, telemetry or console output ships in wallet source;
   the canary-secret network-capture test passes (B39).
5. Secret display uses the screen-share interstitial, offers no
   copy-mnemonic action, and warns about clipboard managers (B38).
6. Vector suites (BIP-39, SLIP-0010, bech32/bech32m, Base58Check,
   EIP-55, TON CRC16) run in CI as loops over the published vectors,
   counting unique tests once (B77).
7. Registry checks cover all 95 SLIP-0044 coin types and every EVM
   chain ID (B08, A058).
