# Verify E — offline construction, signing, and verification, 2026-11-19: PASS

This file is the Verify E report: the offline transaction construction,
signing, and verification check for the web wallet, on 2026-11-19.
Verify E is the fifth of six verifies (A–F). Its question is whether the
wallet can construct a transaction, sign it offline, and prove the
signature is valid — for all four launch chains, without broadcasting
anything. Signing is the wallet's core claim: a wallet that cannot sign
correctly cannot move funds, and a wallet that signs incorrectly loses
them.

## Verdict: PASS, all four chains

## What was checked

The preflight ran 11 of 11 checks, then the per-chain signing ran. The
runner is `tools/verify-sign/run-verify-sign.mjs`. A note dated
2026-12-02 records that this runner does NOT exist at main `4f9b33d9` —
it was an ephemeral verification script, not a permanent tool — so it is
not re-runnable from the repository. The outputs below are the recorded
evidence, not a script a reader can re-run. The suite stays
offline-deterministic, and the signing tests in `send.test.ts` are the
permanent proof.

### Bitcoin (BTC)

- Plan: error 0, amount 50,000 sat, fee 1,410 sat, change 48,590 sat
  (100,000 − 50,000 − 1,410).
- Sign: no error, encoded 223 bytes.
- Outputs verified: 50,000 to the destination script, 48,590 to the
  change script.
- Outpoint byte-order probe: the prevout bytes in the signed transaction
  equal the passed hash verbatim — proto `outPoint.hash` is serialised
  (internal) order, so a display-order txid from the adapter MUST be
  reversed first. (A txid is not the double-sha256 of the full encoded
  transaction for segwit — the earlier probe's
  TXID_MATCHES_DOUBLE_SHA256=false was a bad check, not a signing
  failure.)

### Ethereum (ETH)

- Sign: `AnySigner.sign` error 0, encoded 109 bytes.
- Fields verified: to, value, nonce, chainId, and gas all match the input.
- Sender recovered via `serializeTransaction` + `keccak256` +
  `recoverAddress` (yParity = v − 35 − 2·chainId) equals
  `getAddressForCoin` exactly. (Correction L4: the yParity formula is
  v − 35 − 2 × chainId.)
- Note: `key.data()` is a WASM-memory view — signing must happen before
  the wallet/key is deleted. The first probe failed with error 15 for
  exactly this reason: the key was deleted before the signing call read
  it.

### Tron (TRX)

- Sign: no error, 65-byte signature, 32-byte id.
- TransferContract verified: correct owner, to, and amount (1,000,000 SUN).
- sha256 of raw_data_hex equals the output id.
- Signature recovers to the owner address.
- Block header is fetched read-only from TronGrid at signing time
  (`getLatestBlockHeader` in `trx.ts`; witness hex → base58check, fails
  closed on malformed fields). TRON signatures carry the recovery id as
  0/1, not 27/28.

### Toncoin (TON)

- Sign: no error, 32-byte hash, BOC magic `b5ee9c72`, 965-byte BOC.
- Mode 3 (PAY_FEES_SEPARATELY | IGNORE_ACTION_PHASE_ERRORS),
  walletVersion V4R2, expireAt now+600s.
- Verification is no-error plus the 32-byte hash and the BOC magic: the
  BOC is not re-parsed (no parser vendored), so TON post-sign
  verification is partial by design, not by oversight.

## What it does not prove

- **It does not prove broadcast.** Nothing was broadcast. The signing
  was offline throughout, with disposable fresh mnemonics, and no
  transaction left the verification machine. Broadcast is a separate
  capability, disabled for non-EVM chains and live for EVM chains only
  after the first live send (2026-11-29).
- **It does not prove fee estimation for TON.** TON's fee quote is
  blocked (it needs the unsigned message), and the signing ran with a
  seqno rather than a fee preview.
- **It does not prove the runner is re-runnable.** The runner script does
  not exist at main `4f9b33d9` (note above). The permanent proof is the
  test suite, not this report's runner.

## Sol calls: 0

No Sol calls were made for this verify. The probes were run hands-on with
disposable fresh mnemonics.

## Where to look next

- `verify-f-secrets.md` (this folder) — Verify F.
- `verify-d-balances.md` (this folder) — Verify D.
- `rebuild-evidence.md` (this folder) — the probe scripts and the
  per-chain results in full.
- `apps/web/src/wallet/send.ts` — the signing code this verify proves.
