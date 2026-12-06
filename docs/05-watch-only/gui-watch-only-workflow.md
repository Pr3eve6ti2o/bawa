# GUI watch-only workflow — Bawa TON

> **Scope:** this document provides a workflow and evidence-capture procedure for testing watch-only TON import in GUI wallets — not a verified withdrawal. It builds on [ton-watch-only-testing.md](ton-watch-only-testing.md), lane T24, base tip `981d0ba`.
>
> **Status: M-39 OPEN.** The GUI watch-only test was **NOT performed**: no desktop machine is available on the test VM. The live-browser Web run is also untested. The in-app TON import itself (Part A) is covered by Web starter unit tests (R01: address validation + import screen); only its live-browser run is still not done.
>
> **What you will be able to do after reading this page:** run the watch-only import procedure in the Web starter and in four external GUI wallets, capture the evidence each step requires, and tell the difference between a watch-only view (proven here) and a withdrawal (not proven by anything in this document).
>
> **Terms used here.** *Watch-only* means address-only import: the wallet can monitor balances and activity for an address, but it holds no key and can never send, sign, or withdraw. A *fixture* is a published, unfunded test address used so no real funds are ever involved.
>
> **NEVER paste a seed phrase or private key into any GUI wallet or into Bawa's watch-only import.** Watch-only means address-only import: it can monitor balances/activity but never send, sign or withdraw. Bawa generates one TON deposit address per wallet and cannot send TON.

## Contents

- [Fixture address](#fixture-address)
- [Bawa's TON profile](#bawas-ton-profile)
- [Part A — in-app watch-only import (Web starter TON tab)](#part-a--in-app-watch-only-import-web-starter-ton-tab)
- [Part B — external GUI watch-only import](#part-b--external-gui-watch-only-import)
- [Part C — withdrawal](#part-c--withdrawal)
- [Evidence checklist](#evidence-checklist)
- [Blockers](#blockers)

## Fixture address

Use this published Trust Wallet Core test-vector address, unfunded and with no real funds:

```text
UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn
```

This is the only address any step in this document uses. It is a test vector: published, unfunded, and with no real funds attached. Never substitute a real address, and never fund the fixture — funding a public test vector puts real funds at an address whose derivation is public knowledge.

## Bawa's TON profile

Bawa's TON profile is BIP-39 seed, `m/44'/607'/0'`, Ed25519, Wallet V4 R2, wallet ID/subwallet `698983191` (`0x29A9A317`), workchain 0. This profile describes derivation, not permission to import secrets.

Why the profile matters for this workflow: a TON address depends on the wallet contract version and the wallet ID, so reproducing Bawa's address in another wallet requires that wallet to use the same contract (Wallet V4 R2) and the same wallet ID (`698983191`). A GUI wallet that uses a different contract version or wallet ID will derive a different address from the same key — which is why Part C treats address reproduction as a check in its own right, not as something to assume.

## Part A — in-app watch-only import (Web starter TON tab)

1. Open the Web starter in a real browser and select the **TON** tab. This live-browser procedure remains untested.
2. Paste the fixture public address into the TON address-only import field and submit. The import accepts a public address only.
3. Validation checks the friendly-address tag, workchain and CRC16 checksum; this fixture has workchain 0. These are encoding checks, not proof of ownership or spendability. If validation fails, stop and record the error.
4. On acceptance, expect a **Receive QR** and a **copy-address control**. Compare the copied address with the fixture and check that the QR refers to it. Capture the resulting screen.

This receiving/watch-only view cannot send, sign or withdraw. The QR and the copy control are display features: they show the address so funds can be sent *to* it, and they prove nothing about the ability to send *from* it.

## Part B — external GUI watch-only import

Use only the public fixture for these tests. Record observations, not inferred support. "Record observations" is the rule for the whole part: write down what you saw, including when you saw nothing — an absent feature recorded as absent is evidence; an absent feature recorded as "probably supported" is an invention.

### MyTonWallet

**v26.11.1 (released 2026-11-11)** is the best-evidenced watch-only option. **View Any Address** has existed since v3.6. Platforms: desktop apps, browser extensions, iOS and Android.

1. Open an official app or extension and note its installed version.
2. Locate **View Any Address** and record the actual navigation path.
3. Paste the fixture, confirm address-only viewing and inspect the address and any balance/activity shown. Compare the displayed address with the fixture; stop if secrets are requested.

record: installed version; exact menu path; what was visible; screenshot/file name.

### Keeper (ex-Tonkeeper)

**Android 26.11.0**: watch-only has existed since **4.0.0 (March 2024)**. The exact current menu path is **UNCONFIRMED**. Locate the watch-only/address-only feature without assuming a path. If found, enter the fixture and inspect the view; otherwise stop and record "not found". Do not use seed import.

record: installed version; exact menu path found, or "not found"; what was visible; screenshot/file name.

### Trust Wallet

View-only import is documented, but **TON in that flow is UNCONFIRMED**. Locate view-only import and check whether TON is offered. Proceed with the public fixture only if TON address-only import is available; otherwise record the limitation, not a successful TON test.

record: installed version; exact menu path; what was visible, including TON availability; screenshot/file name.

### Tonhub

Watch-only is **UNCONFIRMED**. Look for address-only viewing without assuming it exists. Use the fixture only if that feature is present; stop if a seed or private key is requested. Record absence as absence, not proof of support.

record: installed version; exact menu path found, or "not found"; what was visible; screenshot/file name.

## Part C — withdrawal

**No GUI wallet is confirmed able to withdraw TON from a Bawa deposit address.** The two routes are:

1. **GUI seed-import — UNVERIFIED for every candidate.** Reproducing Bawa's address depends on the contract version and wallet ID. This is outside the watch-only workflow, not an instruction to paste secrets. Separate owner approval is required before any attempt, especially with real material.
2. **@ton/ton expert-assisted route.** This documented route is not a GUI. It reproduced the fixture exactly from the published public key: **9/9 local checks, 2026-11-12**. Address reproduction is not withdrawal evidence.

The distinction between the two routes is the point of this part: reproducing an address proves the derivation is right; withdrawing proves the wallet can sign and broadcast from it. The @ton/ton route proves the first and says nothing about the second, and no GUI route has proven either yet for a Bawa-profile address.

To resolve M-39's GUI gap, capture an exact Bawa-profile/address match, GUI version/settings/steps and an authorised successful GUI withdrawal, including transaction hash, destination and before/after balances. Obtain owner sign-off for closure. Use a separate authorised test wallet; never fund the public fixture. Watch-only screenshots and public-key reproduction alone cannot establish GUI withdrawal.

## Evidence checklist

Prospective evidence only; every row remains `Not run`.

| Step | Expected evidence | Status |
| --- | --- | --- |
| Web TON import | Validation outcome, Receive QR, copied fixture match | Not run |
| MyTonWallet | Version, exact path, visible address/activity, screenshot/file | Not run |
| Keeper | Version, actual path or absence, visible result, screenshot/file | Not run |
| Trust Wallet | TON availability, version/path, view or limitation, screenshot/file | Not run |
| Tonhub | Feature found/not found, version/path, visible result, screenshot/file | Not run |
| Withdrawal assessment | Profile/address match, GUI send evidence, transaction hash | Not run |
| Owner review | Approval reference and M-35/M-39 closure decision | Not run |

A row stays `Not run` until the evidence in its middle column exists and has been filed. A row marked anything else without that evidence is a false record.

## Blockers

- Desktop machine for the GUI watch-only test; unavailable on the test VM.
- Real browser for the untested live-browser Web run.
- Separate owner approval for any seed-import attempt and for **M-35/M-39 closure**.

## Next step

For the TON testing this workflow builds on, see [ton-watch-only-testing.md](ton-watch-only-testing.md). For the watch-only guide itself, see [the watch-only guide](../05-watch-only/README.md).
