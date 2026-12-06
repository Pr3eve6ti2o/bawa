---
title: Frequently asked questions
description: Short answers to the questions readers ask most often about Bawa, derivation, tracking, signing, security and recovery; testnet only.
last-updated: 2026-11-27
---

# Frequently asked questions

## What this page is, and how to use it

Reference. Each answer is short; the linked section carries the detail.
If an answer raises a question the short form cannot settle, follow its
link — the linked guide is where the full procedure, the exact commands,
and the failure modes live. The answers are ordered by how often readers
ask them, not by the guide order.

> **Scope note (2026-11-27):** the guide set this FAQ belongs to is
> testnet-scoped, and most answers below describe that guide model. The
> example wallet in this repository is different: it is a mainnet,
> self-custodial HD wallet in the browser (87 chains, 22 enabled by
> default) with real balances and history. Where an answer below states
> a capability, it is marked as the guide model or the example wallet.
> The distinction matters because the two models give different answers
> to the same question — "can it sign?" is "no" for the guide model and
> "yes, offline, EVM broadcast" for the example wallet — and a reader
> who does not know which model an answer describes will apply the
> wrong one.

## Contents

- [Where should I start?](#where-should-i-start)
- [Can an xpub recover my wallet?](#can-an-xpub-recover-my-wallet)
- [What does Bawa not do?](#what-does-bawa-not-do)
- [How do I fund a test wallet safely?](#how-do-i-fund-a-test-wallet-safely)
- [What do I do if a seed is compromised?](#what-do-i-do-if-a-seed-is-compromised)
- [Why does a derived address not match the expected address?](#why-does-a-derived-address-not-match-the-expected-address)
- [Why is my EVM balance zero when the address is right?](#why-is-my-evm-balance-zero-when-the-address-is-right)
- [How does payment tracking differ from wallet tracking?](#how-does-payment-tracking-differ-from-wallet-tracking)
- [Why must signing stay separate from tracking?](#why-must-signing-stay-separate-from-tracking)
- [Can I build a wallet app from Bawa?](#can-i-build-a-wallet-app-from-bawa)
- [Which tools does Bawa use?](#which-tools-does-bawa-use)
- [Free or paid security, what am I actually buying?](#free-or-paid-security-what-am-i-actually-buying)
- [My seed may be stolen, what now?](#my-seed-may-be-stolen-what-now)
- [Testnet or mainnet, what changes?](#testnet-or-mainnet-what-changes)
- [Why do two wallets show different addresses for the same seed?](#why-do-two-wallets-show-different-addresses-for-the-same-seed)

### Where should I start?

Start with [Fundamentals](01-fundamentals/README.md), then read [Chain Guides](02-chains/README.md) and the [Tool & Repository Map](03-tools-and-repositories/README.md) before moving on to [Wallet Generation](04-wallet-generation/README.md). Choose only the READMEs you need, each is organised around a job. You do not need to read the guides in order after the fundamentals: each guide is organised around one job (generate, derive, watch, sign, recover), so pick the job you are doing and read that guide.

**Work with testnet wallets only. Mainnet is absent from this guide set.** *(Guide model — the example wallet in this repo is mainnet; see the scope note above.)*

Use Bawa as an HD-wallet reference to generate wallet material on a trusted machine, derive public addresses without the seed (the 64-byte BIP-39 derived value), verify with an independent implementation and recover encrypted seed material from a seed bundle (the encrypted seed.enc.json file). *HD* means hierarchical deterministic: one seed phrase generates a whole tree of keys and addresses, deterministically, so the same seed always recovers the same addresses. The "verify with an independent implementation" step is not optional decoration: deriving the same address with two independent tools (the Node tools and the Python tools) is how you know the derivation is correct rather than merely consistent with itself.

### Can an xpub recover my wallet?

**No. An xpub is sensitive public material and cannot spend, sign or recover your wallet.** Use it only to derive and watch addresses below its account. Treat zpubs as sensitive public material too. An *xpub* (extended public key) is the public half of an account's key tree: from it you can derive every public address in the account, but you cannot derive any private key from it, and you cannot spend from it. That is why it is safe to give to a watch-only tracker — and why it is also privacy-sensitive: whoever holds your xpub can see every address you will ever use in that account, and therefore every payment you receive.

Restore your wallet only with the mnemonic and its BIP-39 passphrase. Keep the BIP-39 passphrase empty, as required by this guide's policy. *(Guide model — the example wallet additionally offers an optional non-empty BIP-39 passphrase; see `CREATE-THIS-SPEC.md` §4.)* Do not confuse it with the vault unlock passphrase, which unlocks the vault (the encrypted store). There are two different passphrases in Bawa and they do different jobs: the BIP-39 passphrase is part of the seed derivation (it changes which wallet the words recover), while the vault unlock passphrase only unlocks the encrypted store in the browser (it does not change the wallet). Confusing them is the most common recovery mistake: entering the vault password where the BIP-39 passphrase belongs recovers a different wallet, and the user concludes their funds are gone when they are simply looking at the wrong wallet.

See [Watch-only derivation](05-watch-only/README.md) and [Security & Recovery](08-security-recovery/README.md).

### What does Bawa not do?

Do not rely on Bawa for custody or treat it as an exchange, a hosted service or a security audit. Bawa is a guide and a reference wallet, not a service that holds funds for you, not a place to trade, and not an audited product. If you need custody, an exchange, or an audit, those are separate things to obtain from providers who offer them.

Do not expect Bawa to **run a node**. The example wallet does fetch real balances and history from public RPCs and indexers; the guide model leaves node operation to the application or infrastructure, outside Wallet Core's scope. Broadcast is implemented for EVM only in the example wallet (first live mainnet send 2026-11-29, OP Mainnet, tx 0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05, block 160,185,250); other chains stay disabled. Running a node means running the blockchain software yourself, storing the chain, and serving your own data — Bawa does not do that, and it does not need to, because it reads from public RPCs and indexers instead. The trade-off is trust: a public RPC can lie, throttle, or go down, which is why the wallet shows loading and error states rather than fabricated values when a provider fails.

Keep signing in a separate signer or hardware wallet. Bawa's tracker side does not sign. *(Guide model — the example wallet does sign offline and broadcasts for EVM; see the broadcast note above.)*

See [Signing & Hardware](09-signing-and-hardware/README.md).

### How do I fund a test wallet safely?

**Use testnet only, or keep the exercise conceptual. Never use real funds.** *(Guide model.)* Testnet coins carry no market value, so an error costs nothing. The moment real funds are involved, an error is irreversible — and the testnet exercise is meant to teach the procedure, not to move value.

Before relying on your backups:

1. Write them offline.
2. Keep **2 to 3 separated copies**. Never digitise them or share them with support.
3. Test a restore with a tiny testnet amount.

"Separated copies" means copies in different places, so that one event (a fire, a theft, a lost bag) cannot take all of them. "Never digitise them" means do not photograph them, do not type them into a file, do not store them in a password manager: a digital copy can be stolen at a distance, while a paper copy cannot. "Never share them with support" is absolute: no legitimate support team ever asks for your seed phrase, and anyone who does is stealing it. The restore test (step 3) is what proves the backup works — a backup that has never been tested is a hope, not a backup — and it is done with a tiny testnet amount so that a failed restore costs nothing.

See [Chain Guides](02-chains/README.md) and [Operations & Testing](10-operations-and-testing/README.md).

### What do I do if a seed is compromised?

Follow the procedure in [My seed may be stolen, what now?](#my-seed-may-be-stolen-what-now); it applies to both confirmed and suspected compromise. There is no separate procedure for "maybe" — the cost of treating a suspected compromise as confirmed is a wallet migration, while the cost of treating a confirmed compromise as "maybe" is losing the funds. So the procedure is the same either way, and it starts with assuming the worst.

See [Security & Recovery](08-security-recovery/README.md).

### Why does a derived address not match the expected address?

Check that you are using the same settings as the wallet you are trying to match, **in this order**:

1. Mnemonic.
2. BIP-39 passphrase (empty by policy in this guide).
3. Curve.
4. Coin type.
5. Purpose.
6. Account.
7. Branch.
8. Index.
9. Network and address encoding.
10. Wallet implementation and configuration.

The order matters: check the mnemonic first, because if the words are wrong, nothing else can be right, and checking the derivation path first would waste the whole investigation. Each item in the list is one setting that changes the derived address — the *curve* is the elliptic curve (secp256k1 for most chains, ed25519 for Solana and TON); the *coin type* is the SLIP-44 number (60 for ETH, 0 for BTC, 195 for TRX); the *purpose* is the BIP number (44, 49, 84); the *account*, *branch* and *index* are the last three levels of the path; the *network and address encoding* is whether the address is mainnet or testnet, legacy or segwit, bech32 or base58. Any one of them being different produces a different address, and the address gives no clue which one is wrong — which is why the list is checked in order, one setting at a time.

Also check the chain-specific details:

- **TON:** Match the wallet contract and version, plus the wallet-ID/subwallet configuration.
- **Cardano:** Match the exact CIP and role model.
- **Solana:** Match the exact derivation convention used by the source wallet.

TON is the sharpest case: the address depends on the wallet contract's state init (version + parameters), not just on the public key, so the same key with a different contract version is a different address. Cardano has its own derivation standard (CIP-1852) with roles that do not map onto the BIP-44 account/branch/index model directly. Solana has two derivation conventions in common use (the Wallet Core default and the Phantom/OKX `bip44Change` profile) that derive different addresses from the same seed even at index 0 — see `docs/wallet-reference-map.md` for both profiles.

See [Watch-only derivation](05-watch-only/README.md).

### Why is my EVM balance zero when the address is right?

Check the network before concluding that derivation is wrong. Do not treat a correct address as proof that you are checking the right network, since the same address can legitimately exist on multiple EVM networks. An Ethereum address is derived from the public key, not from the network — so the same address exists on Ethereum, Optimism, Arbitrum, Base, and every other EVM chain simultaneously, with a different balance on each. A zero balance on the network you are checking does not mean the address is wrong; it usually means you are checking the wrong network, or the funds are on a different one.

Confirm:

- Chain ID.
- RPC endpoint.
- Network name.
- Native currency.
- Explorer.

Each item is one way the network can be wrong: the chain ID is the number that identifies the network (1 for Ethereum mainnet); the RPC endpoint is the server you are asking; the network name and native currency are the human-readable labels that should match the chain you intend; and the explorer is the website where you can look the address up independently. If any of them is wrong, the balance you see belongs to a different network than the one you meant.

See [Tracking](06-tracking/README.md).

### How does payment tracking differ from wallet tracking?

Distinguish **wallet tracking, which asks what an address owns**, from **payment tracking, which asks whether an observed chain event satisfies a particular payment request**. Wallet tracking is a state question ("what does this address hold right now?"); payment tracking is a matching question ("did the payment I asked for actually arrive, in the right amount, to the right address, before it expired?"). The two need different data and different logic, and confusing them is how a payment gets marked as received when it was only observed — or marked as missing when it arrived under a different amount or after expiry.

For payment tracking, use the request's:

- Network.
- Asset.
- Recipient.
- Amount **in atomic units**.
- Memo or tag.
- Expiry.

Atomic units are the smallest unit of the asset (satoshis, wei, SUN, nanoTON) — the amount must be compared in atomic units, not in display units, because a display rounding ("0.001 ETH") can hide a mismatch that the atomic comparison ("1000000000000000 wei" vs "999999999999999 wei") would catch. The memo or tag matters on chains that use one (XRP, Stellar, some TON flows), where two payments to the same address are distinguished only by the memo.

Follow **allocation → observation → confirmation → reconciliation**, and handle duplicates, retries and temporary outages throughout. *Allocation* is assigning an incoming payment to the request it satisfies; *observation* is seeing the chain event; *confirmation* is waiting for enough confirmations that the event is final; *reconciliation* is matching the confirmed events against the requests and reporting what is settled, what is pending, and what is missing. Duplicates (the same event seen twice), retries (a payment re-sent after a failure) and outages (the indexer going down mid-check) are normal, and the pipeline must handle them rather than assume they will not happen.

See [Payment tracking](07-payment-tracking/README.md) and [Operations & testing](10-operations-and-testing/README.md).

### Why must signing stay separate from tracking?

Keep the tracker watch-only, holding only an xpub or addresses. Treat these as sensitive public material, not signing authority. Keep the mnemonic, seed, seed bundle, vault, BIP-39 passphrase and vault unlock passphrase out of the tracker. Leave the private key or hardware wallet with a separate signer. The separation is the security model: the tracker is online, it talks to RPCs and indexers, and it is assumed to be monitorable or compromisable — so it must hold nothing that can spend. The signer is the component that holds the key, and it must hold nothing that talks to the network. If the two roles live in the same component, a compromise of the network-facing side is a compromise of the keys.

Keep those roles separate in the conceptual PSBT flow:

1. Build a PSBT watch-only.
2. Verify the recipient and amount on the signing device, then sign separately.
3. Finalise and broadcast.

A *PSBT* (Partially Signed Bitcoin Transaction) is the standard format for passing a transaction between the builder and the signer: the tracker builds the unsigned transaction, the signing device verifies the recipient and amount on its own screen (not on the tracker's screen, which could be lying), signs it, and the signed transaction is then finalised and broadcast. The verification on the signing device's own screen is the step that matters: if the tracker is compromised, it could display one recipient and build a PSBT for another, and only the signer's independent display catches it.

See [Signing & hardware](09-signing-and-hardware/README.md).

### Can I build a wallet app from Bawa?

Use Bawa as a development reference — and as a working example wallet:
this repository ships a self-custodial web wallet (87 chains, 22
enabled by default) and an Android starter. Use its examples to
generate a wallet on a trusted computer, derive public addresses
without the seed and check results against an independent implementation.

Rely on Wallet Core for derivation and signing, not for connections to blockchain networks. Provide access to your own node or an external provider, code for balances and past transactions, transaction construction, an interface, backup procedures and a security review. Wallet Core is a key and signing engine; it does not talk to networks. The network side — balances, history, fee quotes, broadcast — is your code's job, against your own node or a provider you choose. That division is deliberate: it keeps the security-critical engine separate from the network code, and it means you choose your own providers rather than inheriting Bawa's.

Keep the tracker watch-only and use a dedicated signer or hardware wallet for signatures. Do not rely on Bawa to hold funds or provide a hosted wallet service. Test the complete workflow on testnet, with no real funds. The last sentence is the standing rule for any wallet built from Bawa: the complete workflow — create, backup, restore, receive, send — must be tested on testnet before it touches mainnet, because a workflow that has only been tested in parts has not been tested at all.

### Which tools does Bawa use?

Use Bawa's Node tools in `tools/hdwallet-gen` (Trust Wallet Core 4.9.3) and its Python tools `tools/make_wallet.py` and `tools/decrypt_seed.py`. Trust Wallet Core 4.9.3 is now the version pinned by the tools (E02, 2026-11-13; 4.9.1 was the former pin, T20, 2026-11-12); 4.9.2 is the guides' reference engine, not the pin. Do not attribute authorship of the guide's procedures to any other model or tool. The pin history matters because 4.9.2 appears in the guides as a reference engine, and a reader who mistakes the reference for the pin would build against an unqualified version. The tools use 4.9.3; the guides reference 4.9.2; the pin is 4.9.3.

### Free or paid security, what am I actually buying?

Consider free, open-source coordination software that supports air-gapped signing through PSBT files or QR codes. For self-managed choices, also consider metal mnemonic backups and running your own multisig. Take responsibility for all the work and checking yourself. *Air-gapped signing* means the signing device never touches a network: the unsigned transaction reaches it by file or QR code, and the signed transaction leaves the same way. A *metal mnemonic backup* is the seed phrase stamped into metal rather than written on paper, so it survives fire and water. A *multisig* is a wallet that needs more than one key to spend (for example 2-of-3), so no single compromised key can move the funds. The free route costs money in hardware and time rather than in fees, and the responsibility is entirely yours — there is no provider to call when something goes wrong.

Compare paid routes, including hardware wallets, assisted multisig memberships, and institutional custody or hardware security module (HSM) services. An assisted multisig arrangement might use 2-of-3, with the provider holding one key for recovery. *Assisted multisig* is the middle ground: you hold two keys, a provider holds one, and the provider's key exists so that you can recover if you lose one of yours. An *HSM* (hardware security module) is a dedicated device that holds keys and signs inside tamper-resistant hardware, used by institutions that need to prove their keys cannot be extracted.

Recheck published fees before committing, because prices change. Look for guidance, support and recovery assistance, but do not treat payment as a guarantee that your funds cannot be stolen. Paying for a service buys the service — guidance, support, a recovery path — not an insurance policy against theft. If a provider implies otherwise, that is a claim to check, not a fact to rely on.

### My seed may be stolen, what now?

Assume someone else can spend the funds, even if nothing appears to be missing. On a fresh, trusted device, generate a wallet with a new seed and promptly transfer all assets, including every token, into it. "Fresh, trusted device" is doing real work in that sentence: if the device you generate the new wallet on is the same compromised device that lost the old seed, the new seed is compromised too. Use a device you trust, generate a new seed, and move everything — every token, not just the native asset, because a thief who has the seed can spend the tokens as well as the coins.

Do not wait for a theft to confirm your suspicion. Do not try to rescue the old wallet by altering its seed or adding a BIP-39 passphrase; it cannot be repaired. Avoid any trial payment from that wallet, as it could alert the thief. Adding a passphrase to a compromised seed does not un-compromise it: the thief has the words, and a passphrase is an additional secret the thief may or may not need — but the seed itself is already exposed, and the wallet must be abandoned, not patched. A trial payment (sending a small amount to see if it still works) is worse than useless: it tells the thief the wallet is still active and still funded, and it spends funds from a wallet you are about to abandon.

Once everything has been moved, retire the old wallet for good and stop using its addresses for incoming payments. An address that is still published (on an invoice, a website, a payment page) will still receive payments, and every payment to a retired wallet is a payment to an address whose seed is compromised. Retiring the wallet means removing its addresses from everywhere they are published, not just moving the funds out.

### Testnet or mainnet, what changes?

Use testnet for experiments: its coins carry no market value, so errors do not put real funds at risk. Remember that mainnet uses real assets and errors there cannot be undone. That asymmetry is the whole reason testnet exists: the procedure is the same, the stakes are not, and the procedure should be learned where a mistake costs nothing.

For Bitcoin on testnet4, recognise Bawa's use of `m/84'/0'/0'/0/i`, the mainnet derivation, as a documented deviation. Note that SLIP-0044 reserves coin type `1` for testnet, and SLIP-0132 gives testnet native SegWit the `vpub` prefix. The deviation is documented rather than hidden: Bawa derives testnet addresses on the mainnet path (`m/84'/0'/...`), which means its testnet addresses are not the ones a strict SLIP-44 implementation would produce. That is a deliberate choice, recorded as a deviation, and a reader who compares Bawa's testnet addresses with another wallet's must know about it — otherwise the mismatch looks like a bug.

Treat mainnet as out of scope: it is absent from this guide set, and passing the gates does not authorise mainnet use. *(Guide model — the example wallet is mainnet-first by the 2026-11-20 owner order.)*

Never send mainnet funds to an address intended for a testnet exercise. Before funding anything, confirm the network of the destination address, RPC endpoint and explorer. For EVM networks, also verify the chain ID, network name and native currency, since the same address can appear on several networks. The check is the same one as in the zero-balance answer above, applied before funding rather than after: confirm the network first, then send. A mainnet payment to a testnet address is a payment to an address on the wrong network, and it is not recoverable by the recipient.

When checking a backup restore, use a tiny testnet amount, not real funds.

### Why do two wallets show different addresses for the same seed?

The Node tools (`tools/hdwallet-gen`) derive watch-only addresses for
20 chains (BTC, ETH, TRX, LTC, DOGE and 15 EVM chains). In the example
web wallet, watch-only is multi-chain: one pasted address fans out to
every chain that address belongs to, with balances from all of them.
TON is not generation-only in the web wallet — it has a full adapter
(balance and history). Solana is a wired chain in Bawa (adapter,
balance, offline signing for native SOL and SPL tokens); Cardano is
derive-only (CIP-1852 derivation via Wallet Core 4.9.3, receive works,
no balance/history/send adapter). Their notes below describe Bawa
capabilities as well as comparisons with other wallets.

Start by comparing settings rather than assuming a faulty wallet. Check the mnemonic words, then check the BIP-39 passphrase, including whether one was used. The words first, because a single wrong word changes everything downstream, and the passphrase second, because a passphrase that one wallet uses and the other does not produces a completely different wallet from the same words — and the difference is invisible unless you check for it.

Next, compare the curve, coin-type value, derivation purpose, account number, branch and address index. Then check the network and address encoding, distinguishing legacy from native SegWit formats. Legacy (P2PKH, `1...` addresses), nested segwit (P2SH, `3...`), and native segwit (bech32, `bc1q...`) are three different encodings of Bitcoin addresses derived from the same key tree at different purposes (44, 49, 84) — and a wallet showing a `1...` address where another shows a `bc1q...` address is not disagreeing about the seed, it is using a different purpose.

Finally, compare the wallet implementations and their settings. For TON, include the wallet contract, its version and the wallet-ID configuration. Put the complete derivation paths and address formats side by side before deciding either wallet is wrong. The side-by-side comparison is the method: write down the full path and the full address format from each wallet, and the difference will be visible in the comparison. Deciding a wallet is wrong without that comparison is a guess, and the most common outcome of that guess is abandoning a correct wallet.
