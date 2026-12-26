# Builder tools: offline generation and separate backups (A081)

The tools in this folder generate and verify wallet material
locally. The builder flow treats generation as an offline
step:

1. **Go offline first.** Disconnect or enable airplane mode
   before running `hdwallet-gen/generate.js`, in a private,
   unrecorded terminal. The generator prints this reminder
   before any secret exists and clears the terminal and
   scrollback around the reveal.
2. **Seed and key are shown together once.** Write the
   recovery phrase and the data key down separately, confirm
   them, and let the terminal clear. Strings in a JS process
   cannot be reliably zeroed, so the protection is a short,
   private, offline session, not memory wiping.
3. **Backups live apart.** The default secrets directory is
   `~/.bawa/secrets`, outside the repository checkout, so a
   copied or committed tree does not carry the seed bundle.
   Set `BAWA_SECRETS_DIR` to put it on separate media, and
   keep the written phrase backup in a different place from
   both the device and the encrypted bundle.
4. **Keys travel by pipe, not environment.** A supplied data
   key goes over `BAWA_DATA_KEY_FD`; the environment form
   (`BAWA_DATA_KEY_HEX`) warns because same-user processes
   can read it. `decrypt_seed.py` prints only to the
   terminal, with a warning, never to a pipe or file.
5. **Public-key comparison stays public.** `compare.js`
   reads extended public keys from `BAWA_ENV_FILE`; the
   repository-root `.env` default warns, so public material
   can move outside the checkout too.

The WASM Wallet Core module is a pinned dependency: its
randomness and derivation are trusted as the qualified
library (see `docs/SUPPLY-CHAIN.md`), and the generator
verifies deterministic regression vectors before creating a
fresh wallet.

## Tool inventory (audit A082, 2026-12-26)

Every file under `tools/`, its input, output and secret handling.
`tests/tools-inventory.test.mjs` fails when a file lands here
without a row, so the inventory stays current with the tree.

| File | Input | Output | Secret handling |
| --- | --- | --- | --- |
| `tools/.npmrc` | — | npm config | No secrets; install hardening |
| `tools/README.md` | — | This page | No secrets |
| `tools/bawa_cli.py` | CLI route selection | Development launcher routes (create/watch-only/build) | Operator-supplied material only |
| `tools/check-doc-paths.py` | Docs tree | Broken-path report | Reads docs only |
| `tools/check-links.py` | Docs tree | Broken-link report | Reads docs only |
| `tools/decrypt_seed.py` | Encrypted seed bundle + data key | Recovered phrase, terminal only with warning | Phrase never written to pipe/file by default |
| `tools/hdwallet-gen/.npmrc` | — | npm config | No secrets; install hardening |
| `tools/hdwallet-gen/compare.js` | Extended public keys (`BAWA_ENV_FILE`) | Address comparison | Public material only |
| `tools/hdwallet-gen/derive-daemon.js` | Derivation requests | Derived addresses | Test/operator material; local process only |
| `tools/hdwallet-gen/derive-ton.js` | Test phrase | TON address | Dummy or operator test material in CI |
| `tools/hdwallet-gen/derive.js` | Test phrase | Derived addresses | Dummy or operator test material in CI |
| `tools/hdwallet-gen/env-file.js` | Env file path | Parsed public config | Public material only |
| `tools/hdwallet-gen/extended-key.js` | Extended keys | Parsed key parts | Public material in CI |
| `tools/hdwallet-gen/generate.js` | Offline terminal session | Phrase + data key shown once, encrypted bundle in `~/.bawa/secrets` | Offline flow above; key by pipe (`BAWA_DATA_KEY_FD`) |
| `tools/hdwallet-gen/package-lock.json` | — | Locked dependency tree | No secrets |
| `tools/hdwallet-gen/package.json` | — | Package manifest | No secrets |
| `tools/hdwallet-gen/recovery-rehearsal.js` | Disposable test phrase | Address reproduction record | Disposable material only |
| `tools/icon-service/icon-service.mjs` | Icon requests | Served chain/token icons | No secrets |
| `tools/icon-service/icon-service.test.mjs` | Fixtures | Test results | No secrets |
| `tools/mainnet-fees/fees.mjs` | Public RPC fee data | Fee estimates | Read-only network |
| `tools/mainnet-guards/mainnet-guards.mjs` | Transaction parameters | Guard verdicts | No keys |
| `tools/mainnet-signing/local-signing.mjs` | Unsigned transaction + temporary unfunded credentials | Locally signed transaction + pre-broadcast checklist | No broadcast path, no network call; credentials stay local |
| `tools/mainnet-tx/unsigned-tx.mjs` | Transaction parameters | Unsigned transaction | No keys |
| `tools/make_wallet.py` | Generator subprocess output | Verified encrypted recovery artefact + public xpub/address config | Standalone wrapper; public JSON validated before writing config |
| `tools/package.json` | — | Package manifest | No secrets |
| `tools/price-feed-demo.mjs` | Public price APIs | Price demo output | Read-only network |
