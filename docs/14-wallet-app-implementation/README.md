---
title: Wallet App Implementation
description: Implement the wallet app module by module, key, derivation, storage, network, signing and UI, with a fixture gate, typed errors and a build-from-scratch checklist; mainnet-only web starter, with published vectors.
last-updated: 2026-12-01
---

# Wallet app implementation

How-to guide.

## Contents

- [Project structure and key module](#project-structure-and-key-module)
- [Derivation module](#derivation-module)
- [Storage module](#storage-module)
- [Network and signing modules](#network-and-signing-modules)
- [UI module and app-wide error handling](#ui-module-and-app-wide-error-handling)
- [Testing, release security and build checklist](#testing-release-security-and-build-checklist)

## Who this chapter is for

This chapter is for a reader who implements the Bawa wallet app module by module and needs the code-level rules: project structure, the fixture gate, derivation, storage, network, signing and UI, with typed errors and a build-from-scratch checklist. After reading it you will be able to state what each module owns and must never do, enforce the fixture gate before any wallet operation, keep secrets out of application-wide state, and build the app from scratch against the checklist.

**Prerequisites.** Read [docs/13](../13-wallet-app-architecture/README.md) first — this chapter is the implementation of that architecture, module by module. You should also know the derivation policy ([docs/09](../09-signing-and-hardware/README.md)), the watch-only tools ([docs/05](../05-watch-only/README.md)) and the test evidence ([docs/10](../10-operations-and-testing/README.md)). Node `>=22 <23`, Wallet Core pinned to 4.9.3 (the Android Step 4 AAR build pins 4.8.4 per its build doc).

**Scope.** This chapter covers the wallet app implementation only, as a how-to guide with a mainnet-only web starter and published vectors. It does not cover the architecture's reasoning (docs/13), the chain guides (docs/02) or operations and release gates (docs/10). Where a record is dated or superseded — the 4.9.2 pin, the old Web draft's `>=20` declaration, the pre-`f9f312b` "no Core AAR yet" clause — the text says so inline.

## Terminology

- **Fixture gate:** the published-fixture self-checks that must pass against the loaded Core build before any fresh-wallet creation or user-wallet operation. A loaded WASM module is not proof the bundled Core matches Bawa's mappings.
- **Key module (`src/key/`):** owns creation, import and short-lived native wallet objects. It seals secret material before storage and never exposes native handles or recovery material.
- **Derivation module (`src/derivation/`):** owns coin, account and path policy. It derives non-hardened children from account public descriptors; hardened derivation stays inside a key operation.
- **Storage module (`src/storage/`):** persists authenticated ciphertext and public metadata. It never persists plaintext secrets, and treats authentication or decryption failure as an error — not permission to create another wallet.
- **Envelope:** the authenticated-encryption wrapper around stored secrets, with its commit rules in §3.2.
- **Typed errors:** the app-wide error taxonomy (§5.4) that keeps diagnostics safe — sanitised failures in the UI, never secret material in analytics, crash reports or previews.


Next: the project structure and key module.
## Project structure and key module

In this section you will learn the project structure and the key module: what each source directory owns, the fixture gate, creation and import, native-object ownership and disposal, and the open signing proof.

Keep `@bawa/hdwallet-gen` private, pin `@trustwallet/wallet-core` to `4.9.3`, matching the repository tools and the web app (the Android Step 4 AAR build pins `4.8.4` per its build doc; see the 2026-11-28 status block in the Android guide), and require Node.js `>=22 <23` for the repository tools and Web app. Upgrading the pin to 4.9.2 is superseded: the pin moved to 4.9.3 (E02, 2026-11-13), which is newer than 4.9.2 (tag commit `17e3cd4df5d53f061ade3bbdc07d196f5ed5a8e3`, published 2026-11-06); do not present 4.9.2 as the installed pin. The old Web draft's `>=20` declaration is gone with that draft (base commit `754721cd`); the current web app declares `>=22 <23`.

Treat the paths below as a conceptual layout. Use mainnet configuration and endpoints for connected exercises; keep published vectors and mainnet-format export checks offline.

### Project structure

**App shell (`src/app/`).** Initialise Wallet Core, enforce the platform's fixture gate and coordinate creation, import and wallet sessions. Keep secrets out of application-wide state.

**Key (`src/key/`).** Own creation, import and short-lived native wallet objects. Seal secret material before storage. Expose public results or opaque wallet IDs through general application interfaces, never native handles or recovery material. Confine mnemonic visibility to the one-time offline backup screen.

**Derivation (`src/derivation/`).** Own coin, account and path policy. Derive non-hardened children from account public descriptors under [BIP-32](https://github.com/bitcoin/bips/blob/master/bip-0032.mediawiki). Keep hardened derivation inside a key operation.

**Storage (`src/storage/`).** Persist authenticated ciphertext and public metadata, with encryption material protected by platform facilities. Never persist plaintext secrets. Treat authentication or decryption failure as an error, not permission to create another wallet.

**Network (`src/network/`).** Fetch testnet chain data and broadcast signed transactions. Accept only necessary public addresses and transaction payloads, never vault contents or key handles. Treat remote responses as untrusted.

**Signing (`src/signing/`).** Build and check transaction intent locally, check chain selection and approval, then request scoped signing from the key boundary. Return signed payloads, not signing keys.

**UI (`src/ui/`).** Render public addresses, balances, confirmations and sanitised failures. Keep recovery material out of the general UI, subject only to the one-time offline mnemonic backup screen. Keep import text out of analytics, crash reports and previews, and apply the masked-entry and retention restrictions below.

### Fixture gate

Keep gate status specific to the platform:

**Web:** Fixture gate enforced in-engine and covered by offline engine tests; no live-network gate run exists.

**Android:** Fixture gate defined (section I.4). For the fixture gate’s Android side, see `docs/index.md` for the overall Android test inventory and execution status: 77 `@Test` annotations across 10 test files, executed in the Android Step 3 data-layer lane (e20cee6, 2026-11-28); debug APK built (`app-debug.apk`, 53,712,159 bytes). (Corrected 2026-12-02, fix-audit-3 C-H04: this line previously said the on-device gate had never run — it has since run and passed, Phase 1C, as the rest of this paragraph already states.) Step 4 is done — the Trust Wallet Core 4.8.4 AAR is built from source and in-tree (`f9f312b`, 2026-11-28; `ENGINE_BINDING_AVAILABLE` is `true`); the on-device fixture gate has since run on-device and PASSED (Phase 1C, emulator AVD p1c). This annotation count is not a passing device-run result. (The "no Core AAR yet — Step 4 is running" clause is the pre-`f9f312b` record, superseded.)

The on-device gate has run and passed: Phase 1C ran the on-device fixture gate on-device (emulator AVD p1c): PASSED — ETH index-0 from the repo test xpub = published fixture 0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7. The gate's requirements are acceptance criteria, and they are now met.

Do not substitute the pure-module fixture checks for the Android on-device gate.

Before any fresh-wallet creation, require the published fixture self-checks to pass against the loaded Core build. For Web, run the public fixture suite after Wallet Core WASM initialisation at startup and again before the first user-wallet operation. Do not treat a loaded WASM module as proof that the bundled Core matches Bawa's coin mappings, address encodings and derivation rules.

Tie each result to that Core instance and build. Rerun the checks after reinitialisation or an upgrade. Keep wallet actions disabled until the required checks pass and the ownership contract below is satisfied.

Require the numeric coin values and fixture derivations to match these offline expectations:

> **Expected result:**
>
> - TRON numeric coin value: 195.
> - TON numeric coin value: 607.
> - BTC fixture address: `bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd`
> - ETH fixture address: `0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7`
> - TON fixture address (non-bounceable, mainnet presentation of the Core return): `UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn`, contract Wallet V4 R2, wallet ID 698983191, path `m/44'/607'/0'`, workchain 0. Testnet forms: `kQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD5qo` (bounceable) and `0QC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD8dt` (non-bounceable). Full record and verification: docs/11.

Treat the addresses as offline fixture expectations, not payment destinations or expected fresh-wallet outputs. Stop on any mismatch; never fall back to fresh generation. Refer to the companion fixture section for the implementation.

### Creation and import

Create and import wallets through Wallet Core. For creation, follow `generate.js` and use Wallet Core's HDWallet.create operation with 256 bits of entropy and an empty BIP-39 passphrase. For this [BIP-39](https://github.com/bitcoin/bips/blob/master/bip-0039.mediawiki) entropy size, require a 24-word mnemonic.

Read the mnemonic internally, check the 24-word count and validate it with Wallet Core's Mnemonic.isValid operation. Seal the recovery material before reporting success.

Enforce the guide-model / CLI-tools empty BIP-39 passphrase policy (the CLI tools take no passphrase input). Treat a changed passphrase as selecting a different wallet, not merely changing an encryption password. The example web wallet accepts a non-empty passphrase at import (`import-wallet.tsx:358-371`) — the empty-only rule is not a property of the web wallet.

Accept both mnemonic and passphrase for import. Validate the mnemonic with Mnemonic.isValid and enforce the passphrase policy before using Wallet Core's HDWallet.createWithMnemonic operation. For the CLI tools, reject non-empty passphrase input rather than silently replacing it with an empty value; the web wallet already supports a non-empty passphrase at import, so no policy change is needed there. Do not treat mnemonic validation as proof of the passphrase or the intended wallet.

Show a mnemonic only on the one-time offline backup screen. Keep import entry masked throughout, and never retain import text in persisted forms or navigation state.

### Native-object ownership and disposal

Apply this ownership contract to every native object: assign one explicit owner, identify an explicit release point and establish destruction on every exit path through the ownership-contract review.

Require each native owner to be reviewed against the ownership contract in this section, with the review recorded. Require source-level ownership and destruction findings to be source-verified against the Trust Wallet Core 4.9.3 tag (the installed pin recorded in E02, 2026-11-13). Do not treat source evidence as device evidence.

Until the recorded ownership-contract review establishes explicit ownership and destruction on every exit path, do not claim "native objects deleted on every exit path", and do not allow the fixture gate to report READY.

### Open signing proof

Treat the Trust Wallet Core 4.8.4 demonstration as evidence for that release only. D21 (8 November 2026) completed the EIP-1559 construction/signing demonstration with txMode: 1 against Trust Wallet Core 4.9.2 in a work copy of the Web draft upgraded to @trustwallet/wallet-core@4.9.2. The full suite recorded 31 pass / 0 fail; the dedicated demonstration produced a 0x02 envelope with exactly 12 RLP fields, and independent Python sender recovery matched the published fixture address exactly. The demonstration was re-run on 4.9.3 (D31). In-browser offline signing is implemented (`apps/web/src/wallet/send.ts` signers for BTC/ETH/TRX/TON/SOL + generalised EVM signer for 61 EVM chains; devnet TON sends ran on `panel-rebuild/devnet-temp`); mainnet broadcast is implemented for EVM chains via the single Send tap (DECISIONS.md §73) — the first live mainnet send succeeded 2026-11-29 — and non-EVM chains still cannot broadcast.


Next: the derivation module.
## Derivation module

In this section you will learn the derivation module: account, receiving branch and index, the public-only flow, validation and failures, and the regression checks.

Keep derivation watch-only. Turn an account extended public key and receiving index into a validated address, without importing secrets or signing transactions. Reject private material at the boundary so that the public-only flow never receives it.

Expose the asynchronous `deriveAddress` interface with chain, account xpub and receiving index inputs. Return a promise of a result containing an address string on success, or a stable `DerivationError` kind and a safe message on failure. Keep key objects and the input xpub out of both results.

### Account, receiving branch and index

Apply `bawa-derivation-policy-v1`. This policy covers Bawa-generated wallets; the watch-both-branches rule in `docs/09` is for external hardware signers only, whose exports use their own origin.

For BTC, ETH and TRX, fix account `0'` and use only receiving branch `0`. Vary only the final non-hardened index `i`. Follow the [BIP44 account/change/index layout](https://github.com/bitcoin/bips/blob/master/bip-0044.mediawiki), with [BIP84](https://github.com/bitcoin/bips/blob/master/bip-0084.mediawiki) for BTC.

For BTC (`btc`), use account xpub origin `m/84'/0'/0'` and pass the full path `m/84'/0'/0'/0/i` to `core.HDWallet.getPublicKeyFromExtended`. This API derives from the supplied xpub using only the trailing change/index components (`0/i`); it ignores the purpose, coin type and account components of the supplied path. Passing the full path therefore does not verify the xpub's account origin. Independently establish that the supplied xpub has the required account origin before deriving, and reject mismatched or unverified origins. Otherwise, a path/xpub disagreement can silently return a valid-looking address from the wrong account branch. Do not treat address validation as proof that the key belongs to the intended account.

Bawa retains coin type `0'` on testnet4. This differs from SLIP-0044's testnet coin type `1` and SLIP-0132's association of `vpub` with `m/84'/1'`. The testnet derivation taught in docs/09 is therefore not the Bawa derivation used here. A standard testnet wallet using `m/84'/1'` will derive a different account from the same mnemonic and must not be assumed to reproduce Bawa's account or addresses.
- For ETH (`eth`), use account xpub origin `m/44'/60'/0'` and pass the full path `m/44'/60'/0'/0/i` to Wallet Core.
- For TRX (`trx`), use account xpub origin `m/44'/195'/0'` and pass the full path `m/44'/195'/0'/0/i` to Wallet Core.

For TON, use generation-only derivation from `m/44'/607'/0'`. Keep TON outside this public-only API: use one configured deposit address, with no xpub flow.

Treat the hardened prefix as the account xpub’s recorded export origin. Derive only `/0/i` from that xpub, because [BIP32 public derivation](https://github.com/bitcoin/bips/blob/master/bip-0032.mediawiki) cannot cross hardened steps. Reject hardened children below an account public key.

Keep chain and account-origin metadata alongside the xpub. Do not treat address validation as proof that the key belongs to the intended account.

### Public-only flow

Mirror the Wallet Core API sequence in `derive.js`. Apply input bounds and private-version checks before initialising WASM. Keep WASM initialisation behind the module boundary, then select the Bitcoin, Ethereum or Tron `CoinType` and matching full path for the allow-listed chain.

Obtain the temporary public-key object through `HDWallet.getPublicKeyFromExtended`. Convert it to an address through `CoinTypeExt.deriveAddressFromPublicKey`, then validate the address through `CoinTypeExt.validate`. Return a typed error at every failed step instead of an address.

Call the temporary public-key object’s `delete` method from a `finally` block, including when address conversion fails.

Do not print or exit from the library. In the CLI adapter, print only the successful, validated address.

### Validation and failures

Reject invalid paths, wrong networks, out-of-range indices and private material at a public-only boundary with typed errors. Never use a fallback derivation. Do not silently derive a different account after rejecting an import.

- **Inputs:** Accept exactly the 20 supported chains (`btc`, `eth`, `trx`, `ltc`, `doge` + 15 EVM chains). Enforce the 200-character xpub limit before trimming, including while reading standard input, and reject empty trimmed input. Require a numeric integer index from `0` to `2147483647` inclusive. Treat both endpoints as non-hardened. Use distinct error kinds such as `UnsupportedChain`, `InvalidIndex`, `EmptyXpub` and `XpubTooLong`.
- **Private extended keys:** Base58Check-decode the input, check its double-SHA-256 checksum, then compare the four-byte version against the eight-entry private-version set in `derive.js`, including recognised [SLIP-132 versions](https://github.com/satoshilabs/slips/blob/master/slip-0132.md) and testnet forms. Do not decide from a textual prefix alone. Return `PrivateExtendedKey` for recognised private extended keys, and never convert private input into public form. Keep address allocation from becoming a route for handling signing material.
- **Malformed keys:** Do not treat passing the private-version guard as confirmation of a valid xpub. Require Wallet Core to parse it, and reject invalid encoding, checksum or key structure with a typed failure rather than an address.
- **Runtime failures:** Distinguish `CoreInitialisationFailed`, `PublicDerivationFailed`, `AddressDerivationFailed` and `AddressValidationFailed`. Treat an empty address or a false validation result as a failure.

Apply the extended-key-prefix and long-Base58 redaction from `derive.js` to retained native error text. Do not attach raw input to errors or telemetry, because an xpub still exposes an account’s address family.

Keep standard-input read failures in the CLI adapter. Match `derive.js`: exit with `2` for read errors, usage errors and private-key rejection, and with `1` for runtime failures.

### Regression checks

Use each published vector’s matching public fixture and documented index from the [Trust Wallet Core repository](https://github.com/trustwallet/wallet-core) and the [HDWallet API](https://trustwallet.github.io/docc/documentation/walletcore/hdwallet/) (links checked live on 8 November 2026), rather than an arbitrary xpub. Treat these as conceptual regression assertions, not payment destinations. Treat the BTC path and `bc1` vector as mainnet-formatted references, and use separate configuration for testnet integration.

Record source-check results as “source-verified against the Trust Wallet Core 4.9.3 tag (the installed pin recorded in E02, 2026-11-13)” only when the checks were made against that tag. Reserve “device-proven” for results backed by a device run.

> **Expected result:**
>
> - Confirm that BTC returns `bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd` and passes Bitcoin validation.
> - Confirm that ETH returns `0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7`, preserves its checksum casing and passes Ethereum validation.
> - Repeat the same chain, xpub and index, and confirm that the address remains identical.
> - Confirm that `0` and `2147483647` pass the index gate, while negative, fractional and larger indices fail with typed errors.
> - Confirm that invalid paths, wrong networks and hardened children below an account public key fail with typed errors, without a fallback derivation or a silently substituted account.
> - Confirm that synthetic private-version fixtures are rejected before public-key derivation.
> - Confirm that empty, overlong or malformed input and `ton` return typed errors, without key material or a successful address on standard output.


Next: the storage module.
## Storage module

In this section you will learn the storage module: the storage boundary, the envelope and commit rules, platform protection and memory, backup, restore and failures, the shared clipboard rule, and the vault passphrase policy.

Keep storage behind one module. Give payment code public records or signing results, never recovery material. Develop and exercise this flow on testnet.

### 3.1 Storage boundary

- **Encrypted seed bundle:** Store ciphertext, nonce, authentication tag and non-secret format metadata.
- **Data key:** Store the separate 32-byte data key in platform-protected credential storage, never in a neighbouring file. Keep its offline recovery copy apart from bundle backups.
- **Public wallet data:** Treat xpubs, addresses, derivation paths and network identifiers as records that cannot authorise spending but can expose wallet history. Keep them out of analytics.
- **App records:** Store transaction references, settings and labels separately from secrets. Encrypt privacy-sensitive records and exclude secrets from the app database.

Never persist a plaintext mnemonic or private key. Never place the data key in the seed bundle, app database, `.env` or ciphertext backup archive.

Keep `make_wallet.py` as an orchestrator without payment-module imports. Have it run `generate.js`, read public JSON only, reject seed-like stdout containing 12 or more lowercase words and require every self-check to pass. Limit its `.env` output to `XPUB_BTC`, `XPUB_ETH`, `XPUB_TRX` and `TON_DEPOSIT_ADDRESS`, using `0600` permissions and temporary-file, fsync and rename writes.

An existing `seed.enc.json` causes refusal unless `generate.js --force` is passed. When that flag is set and the file exists, the generator copies it to `seed.enc.json.bak.<timestamp>` and proceeds to replace it. `make_wallet.py` accepts `--force` or `--regenerate` and passes `--force` to `generate.js`.

### 3.2 Envelope and commit

Retain Bawa’s repository envelope: AES-256-GCM, a random 32-byte data key, a fresh 12-byte nonce and fixed AAD `nova-shop-seed-v1`. Use no password KDF for this envelope. Never reuse a key/nonce pair.

Store the nonce in `nonce_b64`. Store the ciphertext followed by the 16-byte authentication tag in `ciphertext_b64`. Preserve algorithm, KDF, AAD and provenance metadata. Release plaintext only after successful authentication, and fail closed on tampering or GCM authentication failure.

Create the mnemonic and random data key in memory only, then assemble the encrypted bundle in memory. Replace the controlling-terminal display with a protected, short-lived recovery view. Show the mnemonic and recovery data key once. Require full re-entry of the mnemonic and re-entry of the data key (`generate.js:727`, `generate.js:745`), confirming that the data key was saved separately, before writing the bundle. Leave no new bundle on cancellation.

Keep the bundle inside the configured secrets directory. Use `0700` directories and `0600` files on POSIX, with equivalent app-private sandbox controls on mobile. Refuse symlinks throughout the path. Verify location and permissions when opening existing bundles.

Create an exclusive temporary file in the destination directory, write, fsync, close and rename it, then fsync the directory. Persist the separate secure-store credential before publishing the bundle. Clean up newly created orphan credentials if creation fails.

Use versioned migrations for storage changes, preserving authenticated encryption and atomic writes. Back up and restore through the encrypted seed bundle with its separate 32-byte data key, never through a plaintext export.

### 3.3 Platform protection and memory

Target policy: the vault unlocks by password ONLY, and the password itself is OPTIONAL (owner order 2026-11-28, `a606beb`, reversing the stored-key design this section used to specify). With a password, the envelope is AES-GCM-256 under PBKDF2(password, salt, 600k); the vault boots locked and `unlock()` with the password is the only way in; the derived key lives in memory only while the vault is open. Without a password, the envelope keeps the same format but the key derives from the EMPTY password — effectively unprotected, no lock, no password prompt, and the UI says so plainly. Make auto-lock an OPTIONAL setting, OFF by default, on `/security`, with a toggle and a duration selector: Immediately / 1 minute / 5 minutes / 15 minutes / 1 hour / 1 day. When enabled on a password vault, the vault locks after the chosen period, and unlocking requires the password; on a passwordless vault auto-lock is inert — there is nothing to lock. The derived key is never stored: no `bawa-vault-key`, no `autoUnlock()`; `removeLegacyStoredKey()` deletes any legacy entry on boot, never reads it.

Current implementation at token-gaps HEAD `8a1d681` (2026-11-27): auto-lock IS implemented (`apps/web/src/wallet/auto-lock.ts`, owner order 2026-11-20) as the optional setting described above, OFF by default. While auto-lock is off, `createVault()` stores the raw derived key as base64 under `bawa-vault-key` in `localStorage` so the vault auto-unlocks; while it is on, the raw derived key is NOT stored and the vault locks after the chosen period. Correction 2026-11-29 (`bcf180e`, docs-currency Lane B): this paragraph is the pre-removal record — the stored-key mechanism was removed by owner order 2026-11-28 (`a606beb`, DECISIONS §54); see the target policy above for the current design.

Include an acceptance test that leaves an unlocked session inactive and verifies locking at the chosen timeout. Exercise immediate locking separately.

> **Expected result:** A password vault boots locked and unlocks with the password; a passwordless vault opens at boot with no lock. When auto-lock is enabled on /security for a password vault, the vault locks after the chosen period and unlocking needs the password.

Implement lock-time clearing within this bound: buffers are cleared on lock where the platform allows it, and clearing is best-effort, not guaranteed. Do not promise erasure of garbage-collected strings or native copies.

### 3.4 Backup, restore and failures

Ask users to record the mnemonic offline on paper or metal, never in photographs or cloud notes. Keep the recovery data key separately from ciphertext.

Bawa copies the bundle, `decrypt_seed.py` and `RECOVERY.md` into a `0700` backup directory, with each file at `0600`. The app’s offline export should preserve that separation: encrypted bundle and recovery instructions, no data key.

Hardware wrapping keys do not migrate. Restore either from the mnemonic or from the bundle plus its separately recovered data key, then establish protection on the new device. Test restoration on a clean testnet installation and compare public xpubs, addresses and derivation settings **before funding**. First-word and `SAVED` acknowledgements are not restore tests.

- **Corrupt bundle or failed authentication:** reject malformed fields, unexpected algorithms or AAD, and invalid tags. Return no partial plaintext; preserve the original and offer backup recovery.
- **Missing data key:** offer the separate key backup or mnemonic recovery. A newly generated key cannot decrypt the existing bundle.
- **Wrong permissions, unexpected location or symlink:** refuse access or writing. Explain how to choose a private location; never weaken controls to continue.

### 3.5 Shared clipboard rule

Apply one clipboard policy throughout the application. Prohibit copying the mnemonic, and provide no clipboard controls for either the mnemonic or the recovery data key in the recovery view. Do not access the clipboard at import. Do not automatically paste from the clipboard into any input.

Provide one-tap copy for the receive address, with automatic clipboard clearing after a successful paste or after 60 seconds, whichever occurs first. On the web, make clear that the browser cannot guarantee erasure. This is a requirement, not a statement of completed implementation: at 754721cd, both drafts contain receive-address copy code, but neither implements automatic clipboard clearing.

### 3.6 Vault passphrase policy and Web draft evidence

Set the shared minimum vault unlock passphrase length to 8 characters. This adopts the minimum enforced by the web app (`MIN_PASSWORD_LENGTH = 8` in `apps/web/src/screens/create-wallet.tsx:54` and `security-settings.tsx:24`, verified 2026-11-28 at `ceade79`); the "Web validation draft in `main.js`" attribution in the original text is the 2026-11-08 record — that draft's `main.js` no longer exists. Enforcement outside the web app is not established by the supplied evidence. Reject weak passphrases under the recorded policy.

Keep the Web validation draft’s vault distinct from the repository envelope. Treat its PBKDF2-600k with AES-256-GCM and its own AAD `bawa-web-vault-v1` as draft implementation choices. Preserve the distinction that this AAD is deliberately not the repository’s AAD. Do not claim `seed.enc.json` compatibility. (Note 2026-12-01, Phase 4 Lane 4E: this sentence is correctly scoped to the Web validation draft — it is not a flaw. For the record, the in-repo web vault uses no AAD at all — its encrypt call (`vault.ts:391`) passes no `additionalData` — so this draft AAD has no in-repo counterpart; only the repository envelope uses AAD `nova-shop-seed-v1`.)

Treat 600,000 PBKDF2-HMAC-SHA-256 iterations as a defensible floor for the FIPS-140 branch, matching the OWASP Password Storage Cheat Sheet’s FIPS-140 option (verified live 2026-11-08). Do not present this figure as OWASP’s top recommendation; recognise Argon2id as OWASP’s primary recommendation.


Next: the network and signing modules.
## Network and signing modules

In this section you will learn the network and signing modules: the network module, the signing module, and error handling.

This flow is conceptual; run broadcast tests only on explicitly configured testnets. Wallet Core does not communicate with nodes, retrieve balances or broadcast transactions ([Vultisig Wallet Core repository](https://github.com/vultisig/wallet-core)). The app owns those responsibilities.

### 4.1 Network module

Keep this module an RPC/indexer adapter. It reads balances, history, UTXOs, nonce and fee estimates, tracks transaction status, and submits signed bytes. Pass only public addresses and transaction fields; keep xpubs local. Seeds, mnemonics, private keys and data keys never cross this interface. Do not use node-managed signing APIs.

Validate chain/network and addresses locally. Check response schemas, numeric bounds, network identifiers, transaction references and freshness. Match broadcast responses against the locally calculated transaction ID.

An indexer provides observations, never signing authority. Recipients, amounts, change destinations and approval remain under app control. Before constructing signing inputs, the app must verify spend ownership, cross-check input values against funding transactions from a trusted node, and recompute fees.

Use deadlines, bounded read retries with backoff and jitter, and per-endpoint rate limits; honour `Retry-After`. A failed request must not silently become a zero balance or empty history.

**Local derivation stays separate.** `derive-daemon.js` is a persistent public-only service, not a signer or RPC client:

- Transport is JSONL over stdin/stdout. Wait for `{"ready":true}` before sending requests.
- A conceptual request is `{"chain":"btc","xpub":"<XPUB>","index":5}`. Allowed chains are the 20 supported chains (`btc`, `eth`, `trx`, `ltc`, `doge` + 15 EVM chains).
- Replies are `{"ok":true,"address":"<ADDRESS>"}` or `{"ok":false,"error":"<ERROR>"}`.
- Limits are 4,096 characters per line, 200 per xpub, and integer indices `0..2147483647`.
- It rejects recognised checksummed private extended keys and redacts extended-key-like strings from request errors. Success includes Wallet Core address validation, not spend authorisation.
- EOF/SIGTERM exits with status 0. Treat unresolved requests as interrupted; await readiness after restarting.

The daemon has fixed derivation paths and no network selector. Its chain labels do not establish testnet compatibility.

### 4.2 Signing module

Build the public transaction fields of a chain-specific protobuf `SigningInput` from validated app data. `AnySigner` provides one signing entry point, returning the chain’s `SigningOutput`. Bitcoin input carries UTXOs, outputs, fee and change; Ethereum input carries chain ID, nonce, gas and data ([Trust Wallet Core AnySigner interface](https://github.com/trustwallet/wallet-core/blob/master/include/TrustWalletCore/TWAnySigner.h)).

The signing coordinator holds no private keys. Only the key module adds signing secrets and invokes `AnySigner`; secret-bearing messages never leave that boundary. The key module must bind approval to the exact input. Check `SigningOutput` errors before accepting bytes.

For offline/hardware signing, `TransactionCompiler` provides pre-image hashes for the device to sign and compiles the returned signatures into a transaction. Keys remain on the device; bind signatures to the reviewed input ([Vultisig Wallet Core repository](https://github.com/vultisig/wallet-core)).

Obtain approval for recipients, amounts, change, fees and contract calls before signing. Decode the actual signed bytes with a chain-specific decoder, compare them against that approved intent, including chain/network, nonce, gas and data where applicable, and display the decoded transaction before an explicit broadcast action. A mismatch or decoding failure blocks submission.

Signing and network code exchange public transaction data and signed bytes, never key material. Broadcast only signed transaction bytes, never `SigningInput` or an unsigned transaction.

```text
Approved, validated unsigned transaction
  ↓
Key module or hardware signer
  ↓
Signed transaction bytes
  ↓
Decode, compare and display
  ↓
Network module
  ↓
Testnet RPC broadcast
```

### 4.3 Error handling

Return stable error codes and sanitised messages. Never dump secret-bearing protobufs, raw requests or exception payloads into logs. Redaction is defence in depth, not permission to log key material.

- **Bad chain/address:** reject locally; do not sign or submit.
- **Insufficient funds:** include fees in balance and UTXO checks. Refresh state and ask the user to adjust the transaction; never silently reduce the payment.
- **Nonce/gas errors:** refresh network state, rebuild, and obtain fresh approval for changed fields. Never silently re-sign.
- **Broadcast rejection:** retain the locally calculated transaction ID and show a sanitised reason. A timeout means submission status is unknown: query by transaction ID before retrying identical signed bytes. Do not automatically create a replacement transaction.


Next: the UI module and app-wide error handling.
## UI module and app-wide error handling

In this section you will learn the UI module and app-wide error handling: screens and permitted data, the confirmation and send flow, accessibility, clipboard and capture, and typed errors with safe diagnostics.

Keep the UI a presentation and intent layer. Follow Bawa’s docs/03 boundary: leave keys, derivation and signing to Wallet Core, network state to RPC/indexer, and records to the application. Send no secret material to metadata calls. Use testnets for UI and send exercises, and public vectors for offline derivation checks.

### 5.1 Screens and permitted data

Use the following as the single canonical screen list. Allow ordinary screens to show addresses, public keys, balances and transaction records. Never display private keys. Show a mnemonic only on the one-time offline Mnemonic backup screen; keep import entry masked.

- **Welcome:** Show the create-or-import choices, explain recovery responsibility and introduce network choice.
- **Create wallet:** Show recovery guidance and the selected network. Create the wallet through Wallet Core without displaying the mnemonic here.
- **Import wallet:** Show network choice and masked import entry. Import through Wallet Core, and never retain import text in persisted forms or navigation state.
- **Mnemonic backup:** Display the mnemonic once, offline. Require the user to re-enter all 24 mnemonic words from their saved copy, in their original order, using protected entry. Accept backup confirmation only when the complete ordered entry matches the mnemonic, then clear temporary buffers. Do not accept selected words, a partial match or a tick-box acknowledgement. Prohibit copying, sharing, QR export and analytics. The Backup screen also carries a Backup shares tab (Shamir shares, CREATE-THIS-SPEC §13) alongside the Recovery phrase tab above — the phrase flow here is the Recovery phrase tab; see `backup.tsx`.
- **Portfolio dashboard:** Show account and chain context, balances and transaction records. Include balance freshness information.
- **Asset list:** Show assets and their balances for the selected account and chain, with freshness information.
- **Asset detail:** Show the selected asset, account, chain, full account address, optional public key, balance and related transaction records. Include balance freshness information.
- **Receive:** Receive must show the selected address, an explicit network label and an actual QR using the Receive QR payloads table in docs/07. Generate and verify the QR (the docs/07 verification contract names `P.renderAndVerifyQr`, but that function does not exist in the repo — the contract is a specification, not implemented behaviour; correction 2026-12-01, Phase 4 Lane 4E). The Receive card renders at error correction level H (`apps/web/src/screens/qr-card.tsx:842`, `level="H"`) — the centre-logo templates excavate modules under the mark, which needs the 30% tolerance; decode-verified in CDP, never trusted from the render alone. Backup-share QRs render at M (`backup.tsx:714`). Display request information not carried by the QR separately.
- **Send:** Collect the recipient, asset and amount. Show sender, chain/network and fee information, and prepare a reviewable action, not a signature.
- **Transaction history:** Show application transaction records joined to RPC/indexer status. Distinguish pending, included, confirmed, failed and replaced transactions.
- **Transaction details:** Show the selected transaction record, transaction hash and RPC/indexer status, including inclusion and confirmations.
- **Network selection:** Show the selected chain/network and available network choices, identifying testnets explicitly.
- **Wallet management:** Show accounts, chains, full addresses and optional public keys. Require explicit confirmation for local-wallet deletion, and never offer private-key export.
- **Security and backup settings:** Show privacy, authentication and backup controls; the target auto-lock setting on `/security` is optional and OFF by default, with a toggle and duration selector (Immediately / 1 minute / 5 minutes / 15 minutes / 1 hour / 1 day), password-required unlocking when enabled on a password vault (passwordless vaults: auto-lock is inert, nothing to lock), and the key-storage invariant specified in §3.3; `/security` also offers set/change/remove-password (the password is optional since 2026-11-28); do not display the mnemonic here.

Implement **Review** as a required state of the **Send** flow, not as a separate screen. Implement **Lock** as a required app state, with its own screen (`/lock`, `apps/web/src/screens/lock.tsx`).

> **Screens beyond the 14 (updated 2026-12-02, fix-audit-3 C-M16; re-verified against `apps/web/src/app/app.tsx`):** the app now also ships Swap (`/swap` — live LI.FI + Velora quotes, swap execution implemented (DECISIONS.md §74): approval, offline signing, broadcast and confirmation), Track (`/track` — resolve any real transaction hash), Address book (`/address-book`), Pay (`/pay` — the public payer page, outside the AppLayout shell) and Pay create (`/pay/create`), Price alerts (`/alerts`) and Activity timeline (`/activity-timeline`) as screens beyond the canonical 14, plus Lock as a screen (`/lock`) as well as a state, plus a catch-all NotFound (`*`) route and a `backup-shares` redirect to the Mnemonic backup screen. The 14 above remain the canonical contract; these are recorded here so the list is not mistaken for the app's full screen inventory. In total the app has 25 routes (23 leaf screen routes + the layout parent + the catch-all; Asset detail serves two routes). Send Review stays a state of the Send flow, not a route; Add Token is a dialog on the Asset list, and the price chart / recent activity are embedded components, not screens.

Receive-QR and scanning both stay in scope (user decision, 8 November 2026). The Android draft Receive screen currently encodes the bare derived address as a QR using ZXing core 3.5.3 with error correction M (`QrCodeCodec.kt:27` sets `ErrorCorrectionLevel.M`), not the default L. It has no decode-verification step or payment-request fields. The Web draft implements QR receive: `receive.tsx` renders the derived address as a QR card in one of seven templates A–G, with a Starknet receive-only warning on every template and in the exported PNG (77e4473), as documented in `docs/web-wallet/WEB-GUIDE.md`, section J. `registry/profiles.json` lists 'receive-QR display' among the implemented items (a plain string in the profiles' `implemented` arrays — it carries no per-feature status value; the `operations` map's `receive` entry is `DOCUMENTED_NOT_TESTED`). QR payment-request scanning is implemented at the decode level through `apps/web/src/wallet/qr-scanner.tsx` (jsQR, camera + image upload), which is wired into send; URI parsing is not implemented. `qr-scanner.test.tsx` exists alongside it. Add the Android verification half before treating it as implemented.

### 5.2 Confirmation and send flow

Take Send through Compose, Review, the platform-appropriate authentication or vault-session unlock gate, Sign, Broadcast and Confirm, in that order. In the Web draft, the send flow is implemented in `apps/web/src/wallet/send.ts`. Neither `approveAndSign()` nor `S.session.requireMnemonic()` occurs in `apps/web/src`. On Android, use the biometric/device-credential gate. This is the required flow; it is not a claim that the complete sequence has been verified in both drafts.

Before any signature, show the sender, **full recipient address**, amount and asset, chain/network, fee estimate and maximum authorised fee.

Copy public data only, using the complete address. Warn that other apps may read or replace clipboard contents. Never read the clipboard automatically. Validate explicit paste/scan against the chosen chain, review QR destination and amount, and reject unsupported payloads. Require comparison of the **full address** with a trusted recipient source. Scanning never authorises payment or silently changes networks. QR generation and actual-output decode-verification are required Receive behaviour. The decoded output has no in-repo verification step: the docs/07 verification contract names `E.parsePaymentRequest` and `E.verifyPaymentRequest`, but neither function exists in the repo (correction 2026-12-01, Phase 4 Lane 4E).

Explain the decoded contract call in plain language from the actual payload, never from untrusted descriptive text. Identify the contract and function, explain the changes and transfers, and state the approval spender and allowance, including unlimited approvals. Block unknown or undecodable actions; never blind-sign. Require understandable intent for message signatures as well.

Bind authorisation to the reviewed payload. Restart Review and the platform-appropriate authentication or vault-session unlock gate after any edit, chain change or fee change. Have Wallet Core sign only that payload, and have RPC broadcast the signed transaction.

Do not treat broadcast acknowledgement as confirmation. Track inclusion, confirmations and reorgs.

### 5.3 Accessibility, clipboard and capture

Follow [WCAG 2.2](https://www.w3.org/TR/WCAG22/) for accessibility across screens and required states (verified live 8 November 2026; w3.org blocks automated checks).

Apply the shared clipboard rule from section 3:

- Prohibit copying the mnemonic.
- Prohibit all clipboard access during import.
- Provide one-tap copying of the Receive address with automatic clearing.
- Never automatically paste from the clipboard into any input.
- Clear the clipboard after a successful paste or after 60 seconds.
- On the web, make clear that the browser cannot guarantee clipboard erasure.

Block screenshots and screen recording on sensitive screens where supported. Hide app-switcher previews, and clear sensitive UI state whenever the app is backgrounded or locked.

### 5.4 Typed errors and safe diagnostics

Use typed errors for app-wide handling, and map them to safe, actionable UI messages rather than exposing raw exceptions. Keep mnemonics, import text, private keys and other secret material out of error messages, logs, analytics and diagnostics. Follow the [OWASP Logging Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Logging_Cheat_Sheet.html).

Before displaying or recording derive.js output, replace each entire extended-key-like string whose prefix is xprv, xpub, yprv, ypub, zprv, zpub, Yprv, Ypub, Zprv, Zpub, tprv, tpub, uprv, upub, vprv or vpub, followed by Base58 characters, with [REDACTED]. Replace the whole string, not merely its prefix or suffix. Also replace every run of 100 or more Base58 characters with [REDACTED].

Treat a timeout after broadcast as **status unknown**, not **failed**. Reconcile by transaction hash before rebroadcasting identical signed bytes. Never automatically re-sign.


Next: testing, release security and the build checklist.
## Testing, release security and build checklist

In this section you will learn the testing strategy, release and update security, and the build-from-scratch checklist.

### 6.1 Testing strategy

Keep offline tests separate from disposable local-node and testnet runs. Never use customer wallet material.

- **Unit tests by module.** Use published vectors only for cryptographic assertions, with mocks for failure paths. Test key generation and validation, randomness failure and handle cleanup; derivation paths, networks and index bounds; storage authentication, tampering, wrong credentials and atomic migrations; signing serialisation, signature verification, chain IDs, fees and amounts. Require public-import interfaces to reject private material.

  This layer has no runnable procedure in this guide yet.

- **Differential tests.** Pin Trust Wallet Core to `4.9.3`, matching the repository tools and both platform drafts, and compare public derivation against independently pinned `bip_utils`. Supply `XPUB_BTC`, `XPUB_ETH` and `XPUB_TRX` through the root `.env` read by `compare.js`, or through the path selected by `BAWA_ENV_FILE` (`NOVA_ENV` is a deprecated alias for the same selection).

  Use `test/differential_test.py` to independently check these published index-zero fixtures:

  - BTC `m/84'/0'/0'/0/0`: `bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd`
  - ETH `m/44'/60'/0'/0/0`: `0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7`

  > **Expected result:**
  >
  > `compare.js` prints only public addresses at indices `0`, `1` and `2`.
  >
  > `test/differential_test.py` independently checks the BTC and ETH fixtures above and prints `PASS`.

  Exception at 754721cd (corrected 2026-12-01, Phase 4 Lane 4E): `compare.js` DOES reject private extended keys — it validates every env xpub via `validateAccountKey` (`compare.js:129`), which rejects private keys (`extended-key.js:257-262`), throws, and exits 1. Do not feed `compare.js` anything but a verified account public root.

  Assert exact equality in CI. Track the extension of independent coverage to TRX and indices `1` and `2` as an open item. Treat these checks as public-derivation coverage, not custody or signing coverage. Treat the addresses as fixtures, not payment destinations, and label the BTC vector as mainnet-formatted.

  This layer has no runnable procedure in this guide yet.

- **Integration tests.** Exercise balance, UTXO/nonce handling, fees, signing, broadcasting and receipts against a local node or explicitly selected testnet. Include reorgs and duplicate requests. Verify chain identity before signing, and prevent a timeout from creating a second payment.

  This layer has no runnable procedure in this guide yet.

- **UI tests.** Match the confirmation’s network, asset, destination, amount and fees to the transaction actually signed. Ensure that cancellation prevents signing. Exercise backup verification and restore with test-only inputs, and exclude sensitive screens from snapshots.

  This layer has no runnable procedure in this guide yet.

- **Negative tests.** Reject private keys at xpub imports, corrupt bundles, invalid indices, hardened children below an account xpub, malformed addresses and unsupported networks. Simulate timeouts, stale responses and dropped broadcasts. Fail closed without losing the vault, switching networks or silently re-signing.

  This layer has no runnable procedure in this guide yet.

Keep the reported test results separate and retain their stated limits:

- 31 offline unit tests pass (mocked transport; no live-network coverage), run by the author against the validation draft, not shipped in any repo.
- See `docs/index.md` for the Android test count: 77 `@Test` annotations across 10 test files, executed in the Android Step 3 data-layer lane (e20cee6, 2026-11-28); debug APK `app-debug.apk`, 53,712,159 bytes. This is a unit-test count, not a device-run result. The on-device fixture gate has since run on-device and PASSED (Phase 1C, emulator AVD p1c).
- The repository at 754721cd contains 28 smoke tests in test/smoke.test.js, and CI runs npm test. The recorded phase-1 repair result was 28 ok, 0 fail, exit 0. At token-gaps HEAD 734cfef (2026-11-28), test/smoke.test.js contains 115 check() assertions, counted directly (same count as at 8a1d681, 2026-11-27). This assertion count is not a current test-run result.

Do not combine these counts or use them as evidence of a build, device run or live-network validation.

### 6.2 Release and update security

Apply OWASP MASVS L1 as the floor, with L2/R coverage for apps storing sensitive data. Maintain a threat model and commission an external penetration test. Automate dependency and secret scanning. Require signed, reproducible builds and use a staged rollout.

Block release for any of the following:

- Failing tests or MASVS controls.
- Missing threat-model or penetration-test sign-off.
- Unresolved critical/high findings.
- Unresolved secret-scan alerts.
- Secrets in the repository or binary.
- Unsigned or non-reproducible builds.
- Unsafe updates or migration failures.

Treat the shipped web starter result as a mainnet-only app. Never use it to hold real funds on mainnet without an independent security review. Enforce that review as a gate, not an optional extra.

### 6.3 Build-from-scratch checklist

Treat the install steps as an unexecuted procedure, not a verified path: the debug APK has been built, installed and launched on an emulator (Step 3, `e20cee6`, 53,712,159 bytes; welcome and import screens verified visually; the on-device Add-button acceptance path remains NOT VERIFIED), and the on-device fixture gate has since run on-device and PASSED (Phase 1C, emulator AVD p1c).

The on-device fixture gate has run and passed: Phase 1C ran the on-device fixture gate on-device (emulator AVD p1c): PASSED — ETH index-0 from the repo test xpub = published fixture 0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7.

Live validation so far: wallet creation and recovery were verified end to end in a live run on 8 November 2026 (V1; pushed head at the time: 082f7915): generation under a real pty, decrypt round trip byte-identical, differential test PASS. V1's watch-only checks — derive 9/9, compare 9/9 and smoke 28/28 — ran on the repaired working copy, byte-identical to the phase-1 repair later pushed as e3b65fb832db287fdc8d54794980dd0b3456cc12. The subsequent professional rewrite was pushed as 754721cd. The first live mainnet send ran from this wallet on 2026-11-29 (OP Mainnet, 0.000048964274351392 ETH, tx 0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05, block 160,185,250, receipt status 1); before that date no mainnet send had ever run. Devnet TON test sends have run (panel-rebuild/devnet-temp).

Use this nine-step checklist as work to complete, not as evidence of completion. Do not pass any release gate without its own evidence.

1. **Establish the security scope.** Keep the starter scoped to mainnet. Apply the MASVS requirements, maintain the threat model and commission the external penetration test.

2. **Pin dependencies and commit lockfiles.** Pin Trust Wallet Core to `4.9.3`, matching the repository tools and both platform drafts, and independently pin `bip_utils` for comparison. Commit lockfiles before making any release claim.

3. **Prepare public test inputs.** Supply the xpub inputs for `compare.js` through the root `.env` or the path selected by `BAWA_ENV_FILE`. Use published fixtures, never customer wallet material.

4. **Check offline logic and public derivation.** Work through the unit, negative and differential requirements in Section 6.1. Assert exact differential equality in CI, and retain the open items for independent TRX and index `1` and `2` coverage.

5. **Build the Core AAR.** Done — Trust Wallet Core 4.8.4 AAR built from source and in-tree (Step 4, `f9f312b`, 2026-11-28; `ENGINE_BINDING_AVAILABLE` is `true`, on-device derivation bound and execution verified — Phase 1C fixture gate PASSED on-device). Do not substitute the pure Kotlin harness results for AAR, JNI binding or signing evidence.

6. **Build and install the debug APK.** Done for the build/install/launch half — debug APK built, installed and launched on an emulator (Step 3, `e20cee6`); the on-device fixture gate has run and passed on-device (Phase 1C, emulator AVD p1c); the build and device run are recorded separately. The on-device Add-button acceptance path remains NOT VERIFIED (taps swallowed under TCG emulation).

7. **Exercise integration, UI and live wallet flows.** Use a disposable local node or explicitly selected testnet for integration checks. Exercise creation, backup verification and recovery with test-only inputs, and obtain evidence of end-to-end live creation and recovery and a live testnet spend. Complete the confirmation, cancellation and negative-path checks from Section 6.1.

8. **Collect CI and security evidence.** Automate dependency and secret scans, obtain threat-model and penetration-test sign-off, and retain evidence for each gate. Do not infer a CI pass from local test reports or transfer evidence from one gate to another.

9. **Gate the testnet rollout.** Require signed, reproducible builds and safe updates and migrations. Apply every release blocker in Section 6.2 before a staged rollout. Keep independent security review mandatory before any use with real funds on mainnet.

