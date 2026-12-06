---
title: Signing, Descriptors, PSBT and Hardware
description: Keep signing in a separate trust domain from tracking; use output descriptors and PSBT to hand unsigned transactions to a hardware signer, and verify the signed result before broadcast.
last-updated: 2026-12-01
---

# Signing, Descriptors, PSBT & Hardware

Verified against main `41091d58` (2026-12-01, Lane C docs refresh; was `754721cd`) — not re-checked line-by-line at main `0a1963f2` (2026-12-02, fix-audit-2 Lane A) or at the fix-audit-3-b tip (2026-12-02, fix-audit-3 Lane B).

How-to guide.

## Contents

- [Signing: keep it separate from tracking](#signing-keep-it-separate-from-tracking)
- [The fixed derivation policy](#the-fixed-derivation-policy)
- [Hardware wallets](#hardware-wallets)
- [Bitcoin Descriptors & PSBT](#bitcoin-descriptors--psbt)
- [Watch-only hand-off: descriptors and PSBT](#watch-only-hand-off-descriptors-and-psbt)
- [A test-only hardware-signing rehearsal](#a-test-only-hardware-signing-rehearsal)
- [PSBT hand-off: Creator, Updater and Signer](#psbt-hand-off-creator-updater-and-signer)
- [Watch-only hand-off: combine, finalise, extract, broadcast](#watch-only-hand-off-combine-finalise-extract-broadcast)
- [Output descriptors: make the watch target explicit](#output-descriptors-make-the-watch-target-explicit)
- [Checksums, multipath and a verified import](#checksums-multipath-and-a-verified-import)
- [Hardware signing: transfer routes and screen review](#hardware-signing-transfer-routes-and-screen-review)
- [Practise test funding, fees and change](#practise-test-funding-fees-and-change)
- [Finish the test-only signing rehearsal](#finish-the-test-only-signing-rehearsal)

Use this when you need to authorise transactions. The signing environment should be a separate trust domain from the online tracker.

## Who this chapter is for

This chapter is for a reader who needs to authorise transactions safely — moving signing into a separate trust domain from tracking, handing unsigned transactions to a hardware signer with descriptors and PSBT, and verifying the signed result before broadcast. After reading it you will be able to state the fixed derivation policy and what breaks if it changes, choose a transfer route for an air-gapped signer, run the test-only hardware-signing rehearsal, and finish the round trip from creator to broadcast without ever letting the tracker hold a key.

**Prerequisites.** Read [docs/01](../01-fundamentals/README.md) (BIP-32/39, hardened derivation) and [docs/02](../02-chains/README.md) (per-chain paths) first, and [docs/05](../05-watch-only/README.md) for the watch-only side of the hand-off. The fixed derivation policy below (`bawa-derivation-policy-v1`) is the authority this chapter checks every setting against — do not add alternative paths.

**Scope.** This chapter covers signing, descriptors, PSBT and hardware only. It is a how-to guide, verified against main `41091d58` (2026-12-01) and not re-checked line-by-line at later tips — the verification note above the Contents states the exact position. It does not cover tracking ([docs/06](../06-tracking/README.md)), payment matching ([docs/07](../07-payment-tracking/README.md)) or the live send flow in the app ([docs/13](../13-wallet-app-architecture/README.md), [SEND-FLOW.md](../SEND-FLOW.md)). Everything rehearsed here is test-only until the chapter says otherwise: no real funds move in a rehearsal.

## Terminology

- **Trust domain:** a boundary across which secret material must not cross. The tracker and the signer are separate trust domains; the network is a third.
- **Descriptor:** an output descriptor — a string that states exactly which keys and script policy produce the addresses to watch (BIP-380–383). It fixes the watch target so two wallets cannot silently disagree about it.
- **PSBT:** a partially signed Bitcoin transaction (BIP-174) — a standard container that carries an unsigned transaction plus the context a signer needs (inputs, scripts, derivations), through Creator, Updater, Signer, Combiner, Finalizer and Extractor roles.
- **Air-gap:** a signing setup where the signer never touches a network; data crosses on removable media or QR codes only.
- **Transfer route:** the physical path an unsigned transaction and its signature travel between the online tracker and the offline signer (USB, SD card, QR).
- **Fixed derivation policy (`bawa-derivation-policy-v1`):** the versioned table of paths, word count and passphrase policy below. Changing any value produces different addresses.


Next: the separation of signing from tracking.
## Signing: keep it separate from tracking

In this section you will learn the architecture that governs the whole chapter: tracker, signer and network as three separate trust domains, with the private key never crossing into the tracker.

A very useful architecture is:

```text
TRACKER / WEB SERVER

xpub / address only
      │
      └── derives and watches addresses

SIGNER

private key / hardware wallet
      │
      └── signs transaction

NETWORK

broadcast signed transaction
```

The tracking service should not need the private key.

The web server should not become the place where the seed is loaded just because signing is inconvenient.

For high-value systems, move signing into an offline or hardware-backed trust domain.

---

The dedicated EIP-1559 construction/signing demonstration was verified on Core 4.9.2 (D21, 2026-11-08), with `txMode: 1` producing a `0x02` envelope and Python independently recovering the published fixture sender. Verification was limited to Node v24; browser send/sign was not exercised and nothing was broadcast. (Correction 2026-12-01, Lane C docs refresh: those limits are superseded — browser send/sign has since been exercised and the first live mainnet send ran 2026-11-29, OP Mainnet tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`; the supported Node version is 22.)


Next: the fixed derivation policy.
## The fixed derivation policy

In this section you will learn the versioned derivation policy, why each choice was made, what breaks if you change it, and how the policy relates to the standards and to the descriptor convention.

Identify this policy as `bawa-derivation-policy-v1` so a future change is detectable. Read the paths below in [BIP-32](https://github.com/bitcoin/bips/blob/master/bip-0032.mediawiki) notation.

| Asset or setting | Fixed policy |
|---|---|
| BTC | [BIP-84](https://github.com/bitcoin/bips/blob/master/bip-0084.mediawiki), `m/84'/0'/0'/0/i`, account `0`, receiving branch `0` |
| ETH | [BIP-44](https://github.com/bitcoin/bips/blob/master/bip-0044.mediawiki), `m/44'/60'/0'/0/i` |
| TRX | BIP-44, `m/44'/195'/0'/0/i` |
| TON | Generation-only from `m/44'/607'/0'`, single deposit address, no xpub |
| BIP-39 mnemonic | [BIP-39](https://github.com/bitcoin/bips/blob/master/bip-0039.mediawiki), 256-bit entropy, 24 words |
| BIP-39 passphrase | Empty, zero characters (guide-model / CLI-tools policy — the example web wallet accepts a non-empty passphrase at import, `import-wallet.tsx:358-371`) |

Changing these values can produce different addresses. Do not add alternative paths, and never change this policy in a wallet built from this guide. Check every derivation setting against this versioned table.

### Why each choice, and what breaks if you change it

Different paths, a changed mnemonic or a non-empty BIP-39 passphrase produce different addresses. The wallet can look empty: the funds are not lost, but are unreachable from this policy. Keep the policy fixed and check the original derivation inputs when investigating a mismatch.

**BTC.** A different BTC path changes the receiving addresses. Use `m/84'/0'/0'/0/i` to keep native SegWit receiving addresses on the fixed BIP-84 account and branch. Check account `0`, receiving branch `0` and the complete path.

**ETH.** A different ETH path changes the addresses. Use `m/44'/60'/0'/0/i` so generation and recovery select the same BIP-44 ETH account. Check the complete path, including coin type `60`.

**TRX.** A different TRX path changes the addresses. Use `m/44'/195'/0'/0/i` so generation and recovery select the same BIP-44 TRX account. Check the complete path, including coin type `195`.

**TON.** A different TON path changes the deposit address. Use `m/44'/607'/0'` to preserve the generation-only model with a single deposit address and no xpub. Check the generation path and the single deposit address requirement.

**BIP-39 mnemonic.** Changing the word count changes the seed and addresses. Use a 24-word mnemonic to encode the required 256 random bits plus 8 checksum bits. The checksum adds no independent randomness. Check the 256-bit entropy requirement and the 24-word count.

**BIP-39 passphrase.** A non-empty BIP-39 passphrase changes the seed and addresses. Use the fixed empty BIP-39 passphrase, which contributes no additional secret, to keep the seed determined by the mnemonic alone. Check that the value contains zero characters (CLI-tools policy only; the web wallet keeps a session passphrase, `vault.ts:675`).

NFKD-normalise the BIP-39 mnemonic and BIP-39 passphrase. Derive the 64-byte seed from the normalised mnemonic using PBKDF2-HMAC-SHA512 with 2,048 iterations and a salt of `"mnemonic"` plus the normalised BIP-39 passphrase. Assess seed-guessing resistance separately from randomness quality, implementation security and device compromise.

### Derivation policy versus the standards

Distinguish Bawa's fixed policy from the testnet standards. Bawa gives Bitcoin testnet4 the mainnet derivation `m/84'/0'/0'/0/i`. [SLIP-0044](https://github.com/satoshilabs/slips/blob/master/slip-0044.md) reserves coin type `1` for testnet, and [SLIP-0132](https://github.com/satoshilabs/slips/blob/master/slip-0132.md) gives testnet native SegWit the `vpub` prefix `0x045f1cf6` with path `m/84'/1'`.

Importing a Bawa mnemonic into a standard testnet wallet derives a different account. Keep the Bawa policy unchanged and treat this as a documented deviation, not an alternative path to adopt. Check that Bawa derivation still uses `m/84'/0'/0'/0/i`.

Bawa's own tools emit `zpub` for the BTC testnet4 account because the code pins `HDVersion.zpub`. This was verified by running the repaired `derive.js` with the published ripple-fixture zpub, which derived `bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd`.

The resulting export differs from a standard testnet BIP-84 export, which would be `vpub`. Do not relabel an extended key by hand. Check the prefix against this documented behaviour:

> **Expected result:** A prefix-checking tool sees `zpub` for Bawa's BTC testnet4 account.

Using the published 15-word ripple fixture mnemonic for wallet creation violates the 24-word policy. Use it only as a published test vector, not a creation example, and never mix a 15-word test mnemonic into a 24-word wallet flow. Check that real wallets created by this guide use 24 words.

### The descriptor convention is different

Read the descriptor examples in this file as descriptions of an external hardware signer's export. They use `m/84'/1'/0'` because coin type `1` is the testnet convention. This is **not a Bawa-generated wallet**.

Using the external signer's testnet origin to derive a Bawa wallet selects a different account. Never mix origins: a Bawa-generated wallet uses `m/84'/0'`, while an external signer export uses the signer's own origin. Record the fingerprint and origin from the signer's own export, and check that the descriptor preserves both.


Next: the hardware wallets.
## Hardware wallets

In this section you will learn the Trezor and Ledger options, and why the signing device is a separate trust domain rather than another library in a web server.

Hardware wallets make the security boundary physical rather than merely architectural.

### Trezor

Trezor's firmware repository documents per-coin derivation paths and shows an important concept: paths differ by curve and blockchain family, and public nodes are only possible where the derivation semantics support them.

See:

https://github.com/trezor/trezor-firmware/blob/main/docs/misc/coins-bip44-paths.md

### Ledger

Ledger's developer documentation separates device apps, signing flows and wallet integration. Its current documentation also emphasises user review and clear transaction presentation on the signing device.

See:

https://developers.ledger.com/

For EVM hardware signing, the device is not “an RPC provider”. It is a secure signing surface.

That distinction should remain intact.

---


Next: descriptors and PSBT.
## Bitcoin Descriptors & PSBT

In this section you will learn the descriptor and PSBT foundations: what each carries, and why they are the hand-off format between a watch-only tracker and a signer.

An xpub can be ambiguous for serious Bitcoin watch-only systems. Output descriptors can retain script policy, derivation origin and address ranges.

[Bitcoin Core descriptors](https://github.com/bitcoin/bitcoin/blob/master/doc/descriptors.md) should be read alongside [BIP-174](https://github.com/bitcoin/bips/blob/master/bip-0174.mediawiki) for offline and hardware-backed transaction workflows.

```
online watch-only system
    ↓
unsigned transaction / PSBT
    ↓
offline or hardware signer
    ↓
signed transaction
    ↓
broadcast node / RPC
```


Next: the primary references.
## Primary references

In this section you will find the primary references for descriptors, PSBT and hardware signing.

- [BIP-174 / PSBT](https://github.com/bitcoin/bips/blob/master/bip-0174.mediawiki)
- [BIP-371](https://github.com/bitcoin/bips/blob/master/bip-0371.mediawiki)
- [Bitcoin Core descriptors](https://github.com/bitcoin/bitcoin/blob/master/doc/descriptors.md)
- [Bitcoin Core PSBT](https://github.com/bitcoin/bitcoin/blob/master/doc/psbt.md)
- [Trezor](https://github.com/trezor/trezor-firmware)

Next: the watch-only hand-off.
## Watch-only hand-off: descriptors and PSBT

In this section you will learn the watch-only hand-off in full: what each part carries, the trust-boundary map, the hand-off checks, and why the Trezor reference is not an onboarding recipe.

**Conceptual only, testnet/signet/regtest; never real funds.**

Tracking and authorisation belong in separate trust domains. Private keys and seeds never leave the signing domain. Signing inconvenience is not a reason to load a seed onto the web server.

Bawa does not ship a device integration. This flow follows the descriptor and PSBT standards; use your chosen watch-only wallet and signer’s documentation to set it up.

### What each part carries

| Item | Role in this flow |
|---|---|
| xpub / address | Tracker input for deriving and watching addresses. |
| Descriptor | Keeps script policy, derivation origin and address ranges together. |
| PSBT (BIP-174/371) | Built unsigned by the watch-only side, signed offline or on hardware, then returned for finalisation and broadcast. |
| Private key / hardware wallet | Belongs to the signer, not the tracker. |

Descriptor handling must preserve the tracker’s xpub/address-only boundary.

BIP-380/381/382 define the descriptor rules. For native SegWit on testnet, the receiving and change patterns are:

- Receiving: `wpkh([<fingerprint>/84'/1'/0']<xpub>/0/*)`
- Change: `wpkh([<fingerprint>/84'/1'/0']<xpub>/1/*)`

In these BIP-44-style paths, coin type `1` identifies testnet. Use the fingerprint and full derivation origin recorded in the signer’s own export; do not guess them from the example.

### Trust-boundary map

The arrows show conceptual hand-offs, not commands or a device-specific integration.

```text
ONLINE — TRACKER / WEB SERVER
  xpub / address only
  address derivation
  watching
  unsigned PSBT preparation
               │
               │ unsigned PSBT: QR / file / SD card
════════════ TRUST BOUNDARY ════════════
               ▼
```

```text
OFFLINE / HARDWARE — SIGNER
  private key / hardware wallet
  device review
    address
    amount
  PSBT signing
               │
               │ signed PSBT returned
════════════ TRUST BOUNDARY ════════════
               ▼
```

```text
ONLINE — WATCH-ONLY TRACKER
  signed PSBT
       │
       ▼
  finalisation
       │
       ▼
  broadcast
       │
       │ signed transaction
───────┼──── NETWORK BOUNDARY ─────
       ▼
    NETWORK
```

### Hand-off checks

The PSBT flow follows BIP-174/371. These checks describe the stages, **not literal tool output**.

1. **Prepare on watch-only.** Build the unsigned PSBT. 
  **Expected result:** an unsigned PSBT on the tracking side; signing stays in the separate signer domain.

2. **Review on the signer.** Transfer the PSBT using QR, a file or an SD card, as supported by your device. Verify the address and amount on the signing device’s own screen. Bawa does not document device-specific transfer and review steps; follow your device’s instructions. 
  **Expected result:** the intended test address and amount on that screen. **Stop if the device screen does not show the intended address and amount.**

3. **Authorise separately.** Sign in the offline or hardware environment and return the signed PSBT to the watch-only side. 
  **Expected result:** a signed PSBT returning across the boundary, not private-key or seed material.

4. **Finalise and broadcast online.** The watch-only side finalises the signed PSBT and broadcasts the transaction. 
  **Expected result:** the signed transaction handed to the testnet. Bawa does not document exact broadcast-success or confirmation output. Use the transaction ID to verify the broadcast on an explorer for that testnet.

### Trezor reference ≠ onboarding recipe

[Trezor’s per-coin derivation-path notes](https://github.com/trezor/trezor-firmware/blob/main/docs/misc/coins-bip44-paths.md) explain that paths differ by cryptographic curve and blockchain family. Public nodes are possible only where the derivation rules support them.

Those path notes do not replace device-specific descriptor/PSBT setup instructions. Bawa does not document such a setup procedure; follow the documentation for your own device and watch-only wallet.

| Implementation detail | What to use and check |
|---|---|
| Descriptor onboarding | Use the BIP-380/381/382 descriptor rules and the fingerprint and origin from your signer’s own export. Bawa does not document device-specific export/import syntax or address-range settings; follow your signer and watch-only wallet documentation for these. |
| PSBT tooling | Bawa does not document construction, signing or finalisation commands. Use the documentation for your watch-only wallet and signer to carry out the BIP-174/371 flow. |
| Hardware integration | Bawa does not prescribe device onboarding, test-network selection, model/firmware compatibility or supported transfer routes. Follow your own device’s guidance and confirm whether it supports QR, file or SD-card transfer. |
| Operational verification | Bawa does not document device-specific transfer validation or literal broadcast-success output. Follow your device’s validation procedure, check the address and amount on its screen, and verify the broadcast by transaction ID on a test-network explorer. |

- [Ledger developers](https://developers.ledger.com/)

---

Next: the test-only hardware-signing rehearsal.
## A test-only hardware-signing rehearsal

In this section you will learn the test-only hardware-signing rehearsal — the walkthrough, what it is a reference for, and what the runbook still needs — before you run it.

**Conceptual only: testnet, signet or regtest; never real funds.** These are workflow checks, not guarantees of particular device messages or tool output.

```text
ONLINE — WATCH-ONLY
xpub / addresses
│
▼
tracking
│
▼
build unsigned PSBT
│
▼
```

```text
SEPARATE TRUST DOMAIN — OFFLINE / HARDWARE
private key and seed remain on the signing side

unsigned PSBT
│
▼
device-screen review
│
▼
sign
│
▼
signed PSBT
│
▼
```

```text
ONLINE — WATCH-ONLY
signed PSBT
│
▼
finalise
│
▼
broadcast
│
▼
TESTNET ONLY
```

### Walkthrough

The steps follow the **BIP-174/371 PSBT flow**.

1. **Establish the boundary.** Keep tracking public-only and signing separate. Private keys and seeds must never leave the signing domain. Bawa does not document a device-specific setup; follow your device’s onboarding, test-network selection and firmware compatibility guidance. Without a verified test-only setup, keep this as a paper exercise. 
  **Expected result:** xpub/addresses on the tracking side, with the private key confined to the signing domain, not loaded into the web server.

2. **Build on the watch-only side.** Prepare an unsigned PSBT for the intended test payment. Bawa does not document construction commands or wallet-specific controls; use your watch-only wallet’s documentation. 
  **Expected result:** an **unsigned PSBT**, ready for the separate signer.

3. **Transfer and review.** Pass the PSBT to the signer using a supported QR, file or SD-card route. Bawa does not document device-specific transfer support; check your wallet and signer documentation before choosing a route. Compare the address and amount on the **signing device’s screen** with the intended test payment. Stop if either differs or cannot be reviewed. 
  **Expected result:** the intended address and amount on the signing device itself. The online display alone is not this check.

4. **Authorise and return.** Only after that review, authorise test-only signing and return the signed PSBT to the watch-only side. Bawa does not document exact device messages or signing controls; follow your device’s signing instructions. 
  **Expected result:** a **signed PSBT** crossing back to the online side; signing remains in its separate trust domain.

5. **Finalise, then broadcast.** The watch-only side finalises and broadcasts solely to the verified testnet. This is a separate stage from authorisation. Bawa does not document wallet-specific broadcast success messages or confirmation procedures; consult your wallet’s documentation. 
  **Expected result:** the **signed transaction** passed to the network from the online side. Verify the broadcast by looking up its transaction id on an explorer for the chosen testnet.

### Reference, not an integration promise

The [Trezor firmware path reference](https://github.com/trezor/trezor-firmware/blob/main/docs/misc/coins-bip44-paths.md) documents per-coin derivation paths. Paths differ by curve and blockchain family; public nodes are possible only where the derivation rules support them.

Bawa does not ship a device integration. The Trezor reference is not a Bawa-Trezor setup guide, and Bawa does not prescribe a device-specific testnet derivation path.

### What the runbook still needs

Under **BIP-380/381/382**, a native-SegWit descriptor carries **script policy, derivation origin and address ranges**. Testnet examples are:

- **Receiving:** `wpkh([<fingerprint>/84'/1'/0']<xpub>/0/*)`
- **Change:** `wpkh([<fingerprint>/84'/1'/0']<xpub>/1/*)`

These paths use testnet coin type `1` in the BIP-44 style. Record the fingerprint and derivation origin from the signer’s own export; do not assume the example path matches your device.

The PSBT workflow comes from **BIP-174/371**, not a Bawa device integration. Bawa does not document a device-specific recipe. Use your wallet and signer documentation to confirm these details before attempting the rehearsal:

| Area | What to confirm |
|---|---|
| Onboarding | Device setup, firmware compatibility, test-network selection and verification, and test-fund setup. Use test funds only. |
| Descriptors | Wallet-specific import/export syntax, policy selection and exact address-range settings. Confirm the fingerprint and exact origin/path against the signer’s own export. |
| PSBT | Construction, validation and finalisation procedures; format compatibility and supported transfer routes. |
| Integration | Bawa does not ship a device integration, so there is no Bawa connector setup to follow. Use your wallet and signer documentation for device-specific signing controls and broadcast/status procedures. |


Next: the Creator, Updater and Signer roles.
## PSBT hand-off: Creator, Updater and Signer

In this section you will learn the first three PSBT roles — Creator builds the unsigned transaction, Updater supplies the spending context, Signer verifies on device and signs.

**Conceptual workflow, testnet, signet or regtest only; never real funds.**

Bawa does not include a device integration. Use your chosen watch-only wallet as coordinator and follow its and the signer’s documentation. Keep seeds and private keys in the signing domain, never on the tracker or web server.

Descriptors give the coordinator script policy, public derivation information such as `<xpub>`, and key origins such as `<fingerprint>`. The coordinator normally acts as **Creator** and **Updater**. Only the separate signer performs the **Signer** role.

A PSBT carries data, not permission to sign: anyone can assemble one. Metadata does not prove ownership or consent. Participants must preserve fields they do not understand when passing it on. If required safety checks cannot be completed, stop rather than strip fields.

```text
WATCH-ONLY COORDINATOR
  Creator: assemble transaction
  Updater: attach spending data
  unsigned PSBT
        │
════ TRUST BOUNDARY ════
        ▼
```

```text
OFFLINE / HARDWARE SIGNER
  on-device verification
  approval
  Signer: add signatures
```

### 1. Creator, build the unsigned transaction

Select inputs by `<TXID>` and output index. Set recipient amounts and output scripts using `<TESTNET_ADDRESS>`, include change where needed, and choose input sequences and locktime deliberately. The fee is the difference between total input and output values, not another output.

No keys are needed to construct this proposal from known outpoints and output scripts. In BIP-174’s PSBT v0 format, the global unsigned transaction has empty `scriptSig` fields and no witness data. Signatures belong in separate PSBT fields; the input and output metadata can still be sparse.

**Expected result:** an unsigned PSBT containing the expected inputs and outputs, with no signatures and no private keys on the coordinator.

### 2. Updater, supply the spending context

The coordinator adds information that the signer needs to validate the proposal:

- **UTXOs, unspent transaction outputs:** legacy inputs need `non_witness_utxo`, the complete previous transaction. SegWit inputs can use `witness_utxo`, containing the previous output’s amount and locking script; signers may also require complete previous transactions, particularly for SegWit v0 fee checks. Previous transactions must match the input outpoints. If both UTXO forms are present, they must agree.
- **Key origins:** attach public keys, `<fingerprint>` and derivation paths from the descriptor. Include output derivations to help identify change, without treating those claims as proof.
- **Scripts:** include required redeem scripts and witness scripts. For Taproot, use BIP-371’s internal-key and derivation fields, plus leaf scripts and control blocks where needed for script-path spending.
- **Sighash:** record the intended signature-hash mode, or agree the signer’s default. Ordinary `SIGHASH_ALL` and Taproot’s `SIGHASH_DEFAULT` commit to all outputs. Other modes can leave transaction parts changeable. An explicitly requested mode must be honoured or signing refused.

Adding these fields does not approve the transaction. They give the signer evidence to check, not instructions it must trust.

**Expected result:** an unsigned, populated PSBT with enough UTXO, script and key-origin information for your signer to verify the spend and calculate the fee.

### 3. Signer, verify on device, then sign

Transfer the PSBT using QR, a file or an SD card, as supported by your signer.

The signer must validate the consistency of UTXO data and scripts, derive its own matching public keys, and verify change against its expected wallet policy. A coordinator’s fingerprint or “change” label is not proof. The signer must also enforce an acceptable sighash policy.

Before approving, check on the device’s own trusted screen:

- the intended test-network setting;
- every recipient `<TESTNET_ADDRESS>` and amount, compared with an independent record of your intended payment;
- the total fee and any additional outputs, with change independently verified by the signer.

**Stop if the device cannot show the intended address and amount, an output is unexplained, or the fee cannot be verified.**

Only after these checks and on-device approval may the signer add partial signatures or BIP-371 Taproot signatures. Return the PSBT with unknown fields preserved. It may still need other signatures; finalisation and broadcast are later stages.

**Expected result:** the intended test address and amount on the signer’s screen, followed by a signature-bearing PSBT; private keys remain in the signing domain.

### Sources

- BIP-174: https://github.com/bitcoin/bips/blob/master/bip-0174.mediawiki
- BIP-371: https://github.com/bitcoin/bips/blob/master/bip-0371.mediawiki
- Bitcoin Core PSBT documentation: https://github.com/bitcoin/bitcoin/blob/master/doc/psbt.md
- Community worked example, not a specification: https://Coldcard.com/learn/hardware-wallets/what-is-a-psbt


Next: combine, finalise, extract and broadcast.
## Watch-only hand-off: combine, finalise, extract, broadcast

In this section you will learn the last four PSBT roles — Combiner merges signed copies, Finalizer builds the final input scripts, Extractor produces the network-format transaction, and broadcast relays rather than authorises.

**Conceptual workflow, testnet, signet or regtest only; never real funds.**

The watch-only coordinator normally performs the Combiner, Finalizer and Extractor roles, then requests broadcast from a node. Only the signer creates spending signatures, after reviewing the destination, amount, change and fee. Private keys and seeds stay in the signing domain. These are roles, not fixed device types: a signer may also finalise.

A PSBT is a data container, not authorisation by itself. Receiving or combining it grants no spending authority; valid signatures authorise what they commit to. However, a sufficiently signed PSBT may let its holder finish and broadcast without another device approval. Handle signed PSBTs accordingly.

Every participant must preserve fields it does not understand when passing on a PSBT, including proprietary fields. Do not strip unfamiliar records to make a hand-off work.

```text
SIGNING DOMAIN — OFFLINE / HARDWARE
  review and sign
          │
          │ signed PSBT copies
══════════╪════ TRUST BOUNDARY ══════
          ▼
```

```text
WATCH-ONLY COORDINATOR
  Combiner
      │
      ▼
  Finalizer
      │
      ▼
  Extractor
      │
      │ network-format transaction
      ▼
```

```text
SEPARATE BROADCAST STEP
  chosen test-network node
  validation and possible relay
```

### Combiner, merge signed copies

Merge only PSBTs for exactly the same unsigned transaction. In multisig, different signers may return separate copies containing their partial signatures. The Combiner brings those signatures and supporting fields together without changing the transaction.

Count distinct valid signatures against each input’s spending policy, not the number of returned files. Merging the same signature twice does not help meet a threshold.

Reject mismatched transactions. If fields conflict, stop and investigate rather than silently choosing a value. Combining creates no signatures and is not a cryptographic signature-aggregation protocol.

**Expected result:** one PSBT with the transaction unchanged, supporting metadata retained and returned signatures associated with the correct inputs. More signatures may still be needed.

### Finalizer, build the final input scripts

Finalisation works input by input. Using sufficient signatures and the required script data, the finaliser constructs the final `scriptSig`, witness, or both, as appropriate. Script-based multisig needs signatures arranged as its spending script requires.

For Taproot, use the BIP-371 data for the chosen spending path. A script-path witness needs the selected tapscript, control block and satisfying stack; collecting signatures alone is not enough.

Finalisation also performs the PSBT rules’ clean-up of recognised intermediate signing fields. Retain UTXO data and unknown fields, and leave global and output maps unchanged. This specified clean-up is not permission to discard unfamiliar metadata.

Finalising needs no private keys, but it cannot repair missing signatures or an unsupported spending path.

**Expected result:** the required final `scriptSig` and/or witness for each completed input. Continue to extraction only when every input is finalised.

### Extractor, produce the network-format transaction

The Extractor takes the completed PSBT and assembles a serialised Bitcoin transaction, including the final input scripts and witnesses. Its output is transaction bytes, commonly displayed as hexadecimal, rather than another PSBT.

PSBT key origins and proprietary metadata are not transaction fields: they remain in the PSBT record, not the network bytes. Extraction creates no signatures and sends nothing.

Bitcoin Core’s `finalizepsbt` can perform finalisation and extraction together. That convenience does not make extraction a broadcast operation.

**Expected result:** a decodable raw transaction matching the reviewed spend. Check outputs and, using the retained UTXO amounts, the fee. A calculable `<TXID>` is not evidence of network acceptance.

### Broadcast, relay, not authorise

Submit the extracted transaction, not the PSBT, to a node configured for the intended testnet. The coordinator needs no private keys for this. Anyone holding the completed transaction can attempt broadcast; the signatures already carry the relevant authorisation.

Nodes still apply consensus checks and mempool policy. Extraction does not guarantee acceptance, and acceptance or relay does not mean confirmation.

Verify `<TXID>` through your node or an explorer for that same test chain. For regtest, use your local node rather than a public explorer.

**Expected result:** `<TXID>` recognised in the chosen node’s mempool or a block. Check confirmations separately; do not infer them from a successful submission.

### Sources

- BIP-174: https://github.com/bitcoin/bips/blob/master/bip-0174.mediawiki
- BIP-371: https://github.com/bitcoin/bips/blob/master/bip-0371.mediawiki
- Bitcoin Core PSBT documentation: https://github.com/bitcoin/bitcoin/blob/master/doc/psbt.md
- Coldcard community worked example, not a specification: https://Coldcard.com/learn/hardware-wallets/what-is-a-psbt


Next: output descriptors.
## Output descriptors: make the watch target explicit

In this section you will learn how output descriptors fix the watch target, their anatomy, how to choose the script wrapper, and the testnet receiving and change rules.

Keep descriptor handling within Bawa’s xpub/address-only boundary: public keys, script policy and derivation metadata, never signing secrets. Use testnet, signet or regtest only, with no real funds or real-funds wallet exports.

### What a descriptor fixes

A bare xpub lets you derive non-hardened child public keys. It does not, by itself, settle:

- **Script policy:** how those keys become spendable outputs.
- **Full derivation origin:** which master key and path produced the exported key.
- **Address family:** which branch and child sequence the tracker should follow.

A descriptor makes the output construction and derivation rule explicit. Its optional origin annotation records provenance. A wildcard defines a ranged address family, but **does not store numerical scan bounds**. Keep the import/scan range and next unused index separately; the descriptor does not say which addresses have already been used.

### Key-expression anatomy

Read a ranged public-key descriptor as an optional bracketed origin, the exported account extended public key, a derivation suffix and a final wildcard:

`[<fingerprint>/84'/1'/0']<xpub>/0/*`

| Part | Meaning |
| --- | --- |
| `<fingerprint>` | The master key's four-byte fingerprint, written as eight hexadecimal characters. |
| `/84'/1'/0'` inside brackets | Full origin path from the master to this account key. |
| `<xpub>` | The signer-exported account extended public key. |
| `/0` after the key | Non-hardened receiving branch. |
| `/*` | Non-hardened child index, varied across the address range. |

Read `84'` as [BIP-84](https://github.com/bitcoin/bips/blob/master/bip-0084.mediawiki)'s native SegWit purpose and the final `0'` as account zero. Treat the apostrophe as a hardened-derivation marker.

Mixing origins misrepresents the wallet's derivation policy: these external hardware-signer templates use `m/84'/1'/0'`, with testnet coin type `1` under [SLIP-0044](https://github.com/satoshilabs/slips/blob/master/slip-0044.md), whereas Bawa's fixed `bawa-derivation-policy-v1` uses `m/84'/0'` for Bitcoin on testnet4, a documented deviation from the standards. **Never mix origins:** use `m/84'/0'` for a Bawa-generated wallet and the signer's own origin for an external export. Always take the fingerprint and origin from the signer's own export; if unsure, re-export. Changing an extended-key prefix re-encodes the same node; it does not move it onto another derivation path. For the extended-key prefix list, see docs/05.

Public-only derivation after the extended public key cannot cross a hardened step. Treat the bracketed path as work already done by the signer; do not apply it again to the extended public key. Check the origin against the signer's export.

Incorrect origin metadata can misdirect a signer. **Never guess the fingerprint or origin.** Do not assume account zero or substitute the extended public key's parent fingerprint for the master fingerprint. If unsure, re-export.

Use this metadata to populate BIP-174 PSBT derivation records, helping an offline or hardware signer locate its keys without giving Bawa signing capability.

### Choose the script wrapper

Use BIP-380's shared syntax. Refer to BIP-381 for legacy constructions such as `pkh` and `sh`, and to BIP-382 for SegWit constructions such as `wpkh`. Consult [Bitcoin Core's descriptor documentation](https://github.com/bitcoin/bitcoin/blob/master/doc/descriptors.md) for Taproot's separate `tr` extension.

| Form | Output policy |
| --- | --- |
| `wpkh` | Native SegWit, P2WPKH, using one compressed public key. |
| `pkh` | Legacy P2PKH. |
| `sh(wpkh)` | P2SH-wrapped SegWit; not native SegWit. |
| `tr` | Taproot, P2TR, built from an internal key and an optional script tree. |

Changing the wrapper changes the output script and address, even with the same key. Follow the signer's exported policy rather than choosing a wrapper by preference, then check the wrapper against that export.

### Testnet receiving and change

For an external hardware signer exporting the BIP-84 testnet account-zero origin shown above, use these templates:

- **Receiving:** `wpkh([<fingerprint>/84'/1'/0']<xpub>/0/*)`
- **Change:** `wpkh([<fingerprint>/84'/1'/0']<xpub>/1/*)`

Read these as the BIP-44-style account hierarchy: `/0/*` conventionally tracks external receiving addresses, and `/1/*` tracks internal change addresses.

Change can disappear from the tracker's view after a spend if you omit the change branch. **Watch both branches, receiving `/0/*` and change `/1/*`.** Check that the tracker includes both.

Treat `<xpub>` as a generic placeholder, not a required prefix. A generic test-network export may carry `tpub`, but a BIP-84 testnet account export uses `vpub` (`0x045f1cf6`), assigned by [SLIP-0132](https://github.com/satoshilabs/slips/blob/master/slip-0132.md) to testnet native SegWit under `m/84'/1'`.

Expect Bawa's own tools to emit `zpub` for the Bitcoin testnet4 account because the code pins `HDVersion.zpub`. Note the verified result from running the repaired `derive.js` with the published ripple-fixture `zpub`:

> **Expected result:**
>
> Derived address: `bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd`.

Hand-edited prefixes no longer match the signer's export. **Do not relabel an extended public key by hand.** Check the extended public key against the signer's own export; if unsure, re-export.

Origin coin type `1` does not switch networks. Select testnet, signet or regtest explicitly in the wallet and node, then confirm that both use the intended network.

These templates omit checksums. A checksum catches many copying errors, but even a valid checksum does not authenticate the export or prove that the origin or selected network is correct. **Never invent a checksum.** After replacing placeholders with public test-wallet export values, use Core's `getdescriptorinfo` to obtain the checksummed descriptor. Check the extended public key, fingerprint and origin against the signer's own export and confirm the selected network.

### Sources

- Bitcoin Core descriptor reference, including BIP-380/381/382: https://github.com/bitcoin/bitcoin/blob/master/doc/descriptors.md
- BIP-174, PSBT key-origin and derivation fields: https://github.com/bitcoin/bips/blob/master/bip-0174.mediawiki


Next: checksums, multipath and a verified import.
## Checksums, multipath and a verified import

In this section you will learn the 8-character descriptor checksum, multipath descriptors that cover receiving and change together, why private keys stay on the signer side, and how to verify an import before using it.

Use a separate test wallet on testnet, signet or regtest. Never use real funds or production keys.

### The 8-character checksum

A checksummed descriptor ends with `#` followed by eight characters. This checks the exact descriptor body, including its key text and derivation notation.

With the original checksum retained, changing one character in the body must fail validation. Changing one checksum character must fail too. Successful parsing is not enough: a tool that accepts checksum-free text has not performed this check.

Obtain the complete checksummed descriptor from the signer’s public-only export or trusted local descriptor tooling. **Never invent a checksum value.** Do not “repair” an unexplained mismatch by calculating a fresh checksum; return to the signer’s export.

A checksum detects transcription errors, not dishonesty. Someone who changes a descriptor can calculate a matching checksum. A valid checksum therefore does not authenticate the export or prove that its keys and origin are correct.

### Multipath: receiving and change together

These templates show the structure only; they are not import-ready strings and have no checksum:

| Purpose | Descriptor body template |
|---|---|
| Receiving | `wpkh([<fingerprint>/84'/1'/0']<xpub>/0/*)` |
| Change | `wpkh([<fingerprint>/84'/1'/0']<xpub>/1/*)` |
| Both branches | `wpkh([<fingerprint>/84'/1'/0']<xpub>/<0;1>/*)` |

Here, `<0;1>` is literal multipath syntax, not a placeholder. It selects branches `0` and `1`; the trailing `*` varies the address index within each branch. In this convention, those remain separate receiving and change sequences, written compactly.

**Never guess the fingerprint or origin.** Take both from the signer’s own export, including every hardened derivation marker. The illustrated `84'/1'/0'` path is not a replacement for that export. Coin type `1` is the testnet convention; it does not by itself select or confirm the network.

Multipath support varies between wallets. If the importer lacks it, use separate public receiving and change descriptors. Each body needs its own tool-generated checksum; the multipath checksum cannot be reused.

### Keep private keys on the signer side

Bawa’s tracker must remain on the xpub/address-only side of the boundary. A descriptor can contain an individual private key or an extended private key. A familiar script wrapper and a valid checksum do not make that safe.

Create a public-only, watch-only export on the signer side. **A descriptor containing any private key must never reach the tracker**, even temporarily for conversion into a public descriptor. Do not paste it into online checksum tools, logs or support messages either.

In a BIP-174 PSBT workflow, signing remains with the signer. Exchanging transaction information and signatures does not require handing private keys to the tracker. Follow your wallet and signer documentation for the hand-off; do not assume a Bawa device-specific integration.

### Verify the import before using it

1. **Check the export independently.** Confirm the network, script policy, account, fingerprint and complete origin against the signer’s export and settings. Validate the checksum before import. Do not infer the network from an address prefix alone.

2. **Inspect the import settings.** Confirm watch-only status, receiving/external and change/internal assignment, watched index ranges and next-address index. The wildcard does not specify how many addresses an importer will watch.

3. **Display the first receiving address on the signer.** Ask the signer to derive and show branch `0`, index `0` on its own trusted screen: `/0/0` in this example. Request the same index from the tracker. A used wallet’s “next unused” address may be further ahead.

4. **Compare the complete address.** The signer’s displayed `<TESTNET_ADDRESS>` must match the tracker’s address character for character, not merely at the beginning and end. A companion application window is not a substitute for the signer screen. If the signer cannot display that address, treat this verification as unfinished.

5. **Check change separately.** Where supported, compare the first change address at `/1/0` as well, and confirm that its branch is marked internal.

A receiving-address match checks that particular derivation and script. It does not prove the origin metadata or the entire watched range.

If anything differs, stop. Check network, policy, account, branch and index against the signer’s records, then re-export and repeat. Do not guess metadata or keep editing paths until something happens to match.

### Sources

- https://github.com/bitcoin/bitcoin/blob/master/doc/descriptors.md
- https://github.com/bitcoin/bips/blob/master/bip-0174.mediawiki


Next: hardware signing — routes and screen review.
## Hardware signing: transfer routes and screen review

In this section you will learn hardware signing as a whole: the transfer routes, the device screen as the approval gate, and change verification.

**Use testnet, signet or regtest only. Never use real funds.**

Bawa ships no device integration. Keep it watch-only, using `<xpub>` or public addresses. A separate, compatible wallet must prepare transactions, exchange signing data with the device and handle test-network broadcast. Never import signing secrets into Bawa to make that hand-off easier.

```text
Bawa: public data only
    │
    ▼
Address derivation and monitoring
```

```text
External wallet: unsigned transaction
    │
    ▼
Hardware signer: review, then sign
    │
    ▼
External wallet/node: test-network broadcast
```


Next: what an air-gap must protect.
## What an air-gap must protect

In this section you will learn what an air-gap must protect — and what it cannot protect — before you choose a route.

Air-gapping is a boundary across the key’s lifetime, not switching networking off before signing. Keys must be generated, held and recovered within the isolated signing domain, never loaded into a networked machine. Disconnecting a computer after it has handled the seed online does not restore that boundary.

USB hardware can keep keys inside the device without being air-gapped. QR and card routes avoid a live host connection, but still bring untrusted data across the boundary. Physical separation does not make a transaction safe to approve.


Next: choosing a transfer route.
## Choose a transfer route

In this section you will learn to choose a transfer route between the online tracker and the offline signer, and what each route exposes.

Confirm that the particular device, firmware and external wallet support your chosen testnet and transfer format. Bitcoin file and QR workflows commonly carry a partially signed Bitcoin transaction (PSBT); USB may use a device-specific signing protocol.

| Route | Convenience and trust trade-off |
|---|---|
| **USB** | Interactive exchange with little manual handling. Keys should remain inside the signer, but the host has a live communications path into its USB and signing-protocol parsers. Treat the host as potentially hostile. This is not an air-gapped route. |
| **Animated QR** | Scanned frames move signing data between screens and cameras without a cable or mounted storage. Decoders and transaction parsers still process potentially malicious input. An animation being scanned successfully says nothing about whether the payment is correct. |
| **SD/microSD file** | Asynchronous file exchange without a continuous host connection; convenient for larger requests. Trust shifts towards removable media, filesystem handling and transaction parsing. Stale or substituted files remain possible. Transfer transaction data only, never seeds or secret-key backups. |

The return transfer carries signatures or a signed transaction, not signing secrets. None of these routes replaces device-screen review.


Next: the device screen as the approval gate.
## Make the device screen the approval gate

In this section you will learn why the device screen — not the host computer — is the approval gate, and what to check on it before confirming.

The transaction check that matters is on the signer’s own screen, not Bawa, the desktop preview, a QR viewer or a filename. Compare it with independently confirmed test-payment instructions, rather than merely checking that two potentially compromised host views agree.

Before approving:

- [ ] **Address:** read every recipient’s complete `<TESTNET_ADDRESS>`, paging through it if necessary. Matching only the beginning and end is insufficient.
- [ ] **Amount:** verify each recipient’s amount and the displayed unit.
- [ ] **Fee:** confirm the total transaction fee as well as a rate. Check the rate too when available.
- [ ] **Change:** inspect every change output, separately labelled as change, with its full address and amount. If there is no change, confirm that explicitly.

**Stop without signing if anything differs, an output is unexpected, or any required detail cannot be reviewed on-device.** Do not accept blind signing. A device that hides change without an on-device review option does not meet this guide’s rule.


Next: verifying change on the device.
## Verify that change belongs to the wallet

In this section you will learn to verify on the device that change returns to your own wallet — the check that catches a tampered destination.

A coordinator calling an output “change” proves nothing. An attacker can apply that label to their own destination.

During watch-only setup, verify the signer’s public account export. Record `<xpub>` and `<fingerprint>` with the correct testnet, account, script type and derivation scheme. A fingerprint is an identifier, not proof of ownership.

Do not assume derivation paths are interchangeable between coins or curves. An exported public node cannot cross a hardened derivation step; public-child derivation also depends on the curve and scheme.

Require the signer to derive and recognise the proposed change address using its own keys, the internal/change branch of that verified account, and the expected wallet policy. Match the full device-derived address to the separately labelled change output on its screen. For multisignature, the complete co-signer and script policy must match, not merely one key.

If that ownership check cannot be completed, stop. Do not substitute the desktop wallet’s reassurance.

## Sources

In this section you will find the sources for this section.

Authoritative documentation:

- Trezor: derivation paths and curve constraints: https://github.com/trezor/trezor-firmware/blob/main/docs/misc/coins-bip44-paths.md
- Ledger: device applications and signing integration: https://developers.ledger.com/

Community experience and product context, not protocol specifications:

- Keycard Shell: https://keycard.tech/products/keycard-shell (checked 8 November 2026; the site returns HTTP 429 to automated checks)
- Coldcard Q: https://thebitcoinhole.com/hardware-wallets/coldcard-q

### Firmware discipline, PINs and passphrases

Keep this workflow on **testnet, signet or regtest only**, using separate test-only recovery material. Never use real funds or a real-funds wallet’s secrets.

#### References do not replace setup instructions

**Bawa ships no device integration and does not document a device-specific setup procedure.** Trezor’s derivation-path reference explains curve- and chain-dependent conventions, including limits on public-only derivation. It is not an onboarding recipe.

Use your signer’s and watch-only wallet’s current documentation for descriptor exports and imports, address ranges, PSBT tools and transfer validation. Confirm that the exact model, firmware and wallet software support your chosen testnet, script type and transfer route. Do not assume QR, file or SD-card support.

#### Check firmware before test funds move

- Check current supported releases and security notices for the exact model. Obtain firmware, or a stateless signer’s boot image, through the maker or project’s official release channel.
- Confirm the running version and complete the documented signature or boot-verification checks available for that model. A version label alone is not proof, nor is a checksum fetched beside an untrusted download. Stop on unexplained mismatches or authenticity warnings.
- Before updating, understand any reset, recovery and compatibility implications. Keep test recovery material securely available offline. Record the verified release; afterwards, repeat wallet-identity and receive-address checks.

Do this before trusting exports, loading test recovery material or funding a test address. Firmware controls derivation, transaction interpretation and the screen used for verification: compromised code can falsify those checks. Test coins do not make an untrusted signer safe, and a valid release signature does not guarantee bug-free firmware.

#### Separate device access from wallet identity

- **PIN:** where supported, this restricts device access; it does not protect a copied recovery backup. Retry limits, delays and erasure behaviour vary. Read the model’s policy rather than guessing.
- **Optional wallet passphrase:** this changes the wallet derived from recovery material. A typing error can produce a different, empty wallet without an error message. Keep an exact offline record separate from the recovery backup; case and spacing matter. The recovery backup alone cannot recreate that wallet without the passphrase.
- Prefer entry on the signer where supported. If you type a passphrase into a computer, assume it can be captured there. Shield secret entry from observers. Never put recovery words or passphrases in Bawa, watch-only imports, logs or PSBT metadata.

#### Differences to check, not a buying recommendation

| Family | General considerations |
|---|---|
| Trezor | Input methods, security hardware and feature support differ by model. Check the exact model and release rather than treating the brand as one design. |
| Ledger | Device firmware, the Bitcoin application and host tooling are separate compatibility layers. Developer documentation does not imply Bawa integration. |
| Coldcard-style air-gap devices | Supported QR or removable-media transfers avoid a live host connection, but still carry untrusted data. An air gap does not validate a PSBT. |
| SeedSigner-style stateless signers | Designed not to retain the seed across power cycles. Boot-image integrity, repeated wallet-identity checks and protection of external recovery material still matter. |

#### Finish with independent checks

Use the signer’s own public export, `<xpub>`, `<fingerprint>` and key-origin information, with applicable BIP-380/381/382 descriptor rules. A fingerprint alone is not proof of wallet identity. Compare `<TESTNET_ADDRESS>` with the signer’s display before funding.

Follow your tools’ BIP-174 PSBT flow, with BIP-371 support when using Taproot. Bawa does not document construction, signing or finalisation commands. Confirm the chosen network in your tools; an address alone cannot distinguish testnet from signet. On the signer, check destinations, change, amounts and fee before signing.

After broadcast, verify `<TXID>` and its status through a node or explorer on that testnet; use your local node for regtest. Submission is not confirmation.

#### Sources

**Official references and standards**

- Trezor derivation-path reference: https://github.com/trezor/trezor-firmware/blob/main/docs/misc/coins-bip44-paths.md
- Ledger developer documentation: https://developers.ledger.com/
- Descriptor and PSBT standards: https://github.com/bitcoin/bips

**Community experience, not specifications**

- Coldcard Q: https://thebitcoinhole.com/hardware-wallets/coldcard-q
- SeedSigner: https://thebitcoinhole.com/hardware-wallets/seedsigner


Next: practising test funding, fees and change.
## Practise test funding, fees and change

In this section you will learn to practise with test funding: funding the test wallet, estimating and reconciling the fee, and verifying change on the device.

**This rehearsal stays on testnet, signet or regtest. Never use real funds.**

This is a device-review outline, not a runnable end-to-end rehearsal. Funding a separate Bawa test wallet and preparing an unsigned PSBT are external prerequisites; use your chosen watch-only wallet's documentation for those steps and your signer's documentation for device review. This guide provides no funding or PSBT-construction procedure. Stop before signing.

```text
ONLINE — WATCH-ONLY
receive tiny test amounts
│
▼
build and inspect an unsigned PSBT
```

```text
SEPARATE SIGNING DOMAIN — OFFLINE / HARDWARE
import the unsigned PSBT
│
▼
verify recipient, fee and change on the device
│
▼
pause before authorising
```

### 1. Fund the test wallet

Check that the wallet and node use the intended test chain and that the signer supports the chosen setup. Address prefixes alone do not distinguish every testnet.

Set up watch-only tracking using public descriptors containing `<xpub>` and key-origin information such as `<fingerprint>`, with the correct derivation paths. Signing secrets stay on the signing side. Use paired descriptors: external `/0/*` for receiving and internal `/1/*` for change.

Generate `<TESTNET_ADDRESS>` from the receiving branch and verify it through the device’s supported address check. A faucet distributes small quantities of test coins; choose one serving your selected network and request only a tiny amount. It needs a receiving address, not signing secrets.

On regtest, locally generated coins are another option, but generated coinbase outputs must mature before spending. Record `<TXID>`, confirm that the expected output arrived, and wait until it is spendable.

### 2. Estimate and reconcile the fee

Build a small payment to another test address you control, leaving room for both fee and change. Inspect the selected inputs and proposed outputs as well as the wallet’s balance.

`fee = total input value − total output value`

Input values come from the previous outputs being spent. Include **every output** in the second total, including change.

There is no separate fee output. When the transaction is mined, the positive remainder becomes the miner’s fee. Removing a change output without changing anything else therefore gives its entire value to the miner. Nothing automatically sends that remainder back to your wallet.

Choose a suitable test-network fee rate in sat/vB. Estimate the eventual signed transaction’s virtual size using its input and output types, including change:

`estimated fee ≈ fee rate × estimated signed virtual size`

The PSBT file’s size is not the transaction’s virtual size. Sparse test-network history can also make automatic fee estimates unreliable; do not interpret an unavailable estimate as a recommendation to pay nothing.

Before signing, recalculate the fee from validated previous-output values and all proposed outputs. Check both the absolute fee and estimated sat/vB rate against your plan and tiny test budget. If the builder omits uneconomic change and adds that remainder to the fee, check the resulting total explicitly. Unverified input-value data is a reason to stop.

### 3. Verify change on the device

Return change to a fresh index on the **same wallet’s internal `/1/*` descriptor**, using the intended account and script policy. An arbitrary pasted address does not become safe merely because the desktop labels it ‘change’.

Keep the relevant output key-origin and derivation metadata in the PSBT. BIP-174 defines the PSBT framework; BIP-371 adds Taproot-specific fields where applicable. A `<fingerprint>` is an identifier, not proof of ownership.

The signer must validate change against its own wallet policy and derived internal script. Use its supported on-device review to verify that change belongs to the intended wallet, and check the change amount alongside the recipient and total fee. Do not assume a particular ‘change’ screen exists.

If your setup cannot support those checks, or any amount remains unexplained, stop and correct the transaction or configuration. Do not authorise a signature yet.

### Sources

- BIP-174: https://github.com/bitcoin/bips/blob/master/bip-0174.mediawiki
- BIP-371: https://github.com/bitcoin/bips/blob/master/bip-0371.mediawiki
- Bitcoin Core descriptors: https://github.com/bitcoin/bitcoin/blob/master/doc/descriptors.md
- Bitcoin Core PSBT workflow: https://github.com/bitcoin/bitcoin/blob/master/doc/psbt.md


Next: finishing the rehearsal.
## Finish the test-only signing rehearsal

In this section you will learn to complete the round trip, diagnose before retrying, and keep the boundary intact.

**Stay on testnet, signet or regtest; never use real funds.** Generate disposable test keys on a dedicated signer, separate from any real-fund wallet. This checks the workflow, not a promised sequence of device messages or tool results.

### Complete the round trip

1. Match the chain across all three roles. Record `<TESTNET_ADDRESS>`, the payment amount and fee budget from an independently checked request.
2. On the signer, review recipient, amount, change ownership and fee. Require `SIGHASH_ALL`, or Taproot `SIGHASH_DEFAULT`, without `ANYONECANPAY`: signatures must commit to all inputs and outputs. Stop if essential details cannot be reviewed.
3. Return the signed PSBT to the tracker/coordinator. Compare it with the reviewed transaction, finalise each input, then extract the transaction. Finalisation does not establish network acceptance.
4. Pass only that transaction to the broadcaster. Check `<TXID>` using your chosen test node; submission and mempool acceptance are not confirmation.

```text
TRACKER — prepare PSBT
│
▼
SIGNER — review and sign
│
▼
TRACKER — finalise and extract
│
▼
BROADCASTER — submit unchanged
│
▼
CHOSEN TESTNET
```

### Diagnose before retrying

For each failure, identify which role must correct it before continuing. Never approve known mismatches, guess missing data or export secrets to get past a warning.

| Symptom | Likely cause | Diagnosis |
|---|---|---|
| Device shows a different address | Wrong recipient, change mistaken for payment, or incorrect derivation/script type. | Compare with independently checked `<TESTNET_ADDRESS>`. Verify signer-derived change and descriptor paths; `<fingerprint>` alone does not prove ownership. |
| Device shows a different amount | Unit mismatch, payment/total confusion, or unexpected fee/change. | Compare every output in the same units. Recalculate the fee from verified input amounts minus all output amounts. |
| PSBT will not finalise | Missing signatures, unmet threshold, absent scripts or incompatible Taproot handling. | Check threshold, key derivations and required scripts. For Taproot, check BIP-371 support and required key-path or script-path fields, including leaf/control-block data where applicable. |
| Missing UTXO data | Spent-output information absent or inconsistent. | Verify funding `<TXID>` and output index against the test node. Legacy inputs need the full previous transaction; witness inputs need spent-output amount/script, plus any previous transaction required by signer policy. |
| Wrong network | Wallet or node uses another chain. | Check all chain settings and funding UTXOs. A PSBT is not a chain selector; testnets can share address/key prefixes. |
| Checksum failure | Descriptor/address mistyped, truncated or edited. | Re-export from the verified source and compare the whole value. Do not replace a checksum to conceal an unexplained mismatch; checksums do not authenticate ownership. |
| Broadcast rejected | Unknown/spent inputs, fee policy, invalid transaction or wrong chain. | Read the node’s rejection reason; distinguish policy refusal from invalidity. Check chain, UTXOs/mempool and whether `<TXID>` is already known. Any transaction change returns to review and signing. |

### Keep the boundary intact

Keep the roles separate even if two run on one machine. The broadcaster can withhold a transaction: signatures protect the authorised spend, not delivery.

| Role | Holds and does | Must never receive in this rehearsal |
|---|---|---|
| **Tracker** | Public wallet material only: `<xpub>`/descriptor and origin metadata. Tracks UTXOs; prepares and finalises PSBTs. | Mnemonics, private keys or data keys. |
| **Signer** | Disposable test keys. Reviews recipient, amount, change and fee before signing locally. | Any seed/private key used for real funds, or unrelated data keys. |
| **Broadcaster** | Final transaction only; no keys. Cannot alter its committed contents without invalidating signatures under the policy above. | Seeds, private/data keys, wallet-wide xpubs/descriptors or PSBT metadata. |

Sources:
- https://github.com/bitcoin/bips/blob/master/bip-0174.mediawiki
- https://github.com/bitcoin/bips/blob/master/bip-0371.mediawiki
- https://github.com/bitcoin/bitcoin/blob/master/doc/descriptors.md
- https://github.com/bitcoin/bitcoin/blob/master/doc/psbt.md
