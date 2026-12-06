---
title: Further reading
description: Primary specifications, Wallet Core sources, vendor documentation and community research to consult alongside this guide set; Link availability was checked on 9 November 2026 and re-checked on 28 November 2026 (all 24 links HTTP 200, verified first-hand on loud-stone). Known exceptions and verified alternatives are noted alongside the affected links. Availability is not evidence of what Bawa implements.
last-updated: 2026-11-28
---

# Further reading

> **Scope:** reference. Primary specifications, Wallet Core sources, vendor documentation and community research to consult alongside this guide set. Use the specifications as the authority on requirements, not as evidence of what Bawa implements: a specification being listed here means Bawa's design was checked against it, not that Bawa implements all of it.
>
> **Link availability** was checked on 9 November 2026 and re-checked on 28 November 2026 (all 24 links HTTP 200, verified first-hand on loud-stone). Known exceptions and verified alternatives are noted alongside the affected links. Availability is not evidence of what Bawa implements — a link resolving says the page exists, nothing about the code.
>
> **What you will be able to do after reading this page:** find the primary source for any standard a guide cites, find the upstream Wallet Core release the repo pins, and find vendor and community material on hardware signing, multisig, and custody models.
>
> **Safety rule for the whole page:** before relying on anything here, re-check current implementation behaviour. Never put a real mnemonic, seed or private key into any example or test.

## Contents

- [Primary specifications](#primary-specifications)
- [Bawa and upstream Wallet Core](#bawa-and-upstream-wallet-core)
- [Vendor documentation](#vendor-documentation)
- [Community research](#community-research)

## Primary specifications

Use these specifications as the authority on requirements, not as evidence of what Bawa implements. Consult the chain-family primary sources alongside docs/02.

| Source | How to use it |
| --- | --- |
| [BIP-32](https://github.com/bitcoin/bips/blob/master/bip-0032.mediawiki) | Check the requirements for deriving a deterministic tree of wallet keys from a seed. |
| [BIP-39](https://github.com/bitcoin/bips/blob/master/bip-0039.mediawiki) | Check how entropy becomes a mnemonic phrase and how the words, with an optional passphrase, produce a seed. |
| [BIP-44](https://github.com/bitcoin/bips/blob/master/bip-0044.mediawiki) | Review the five path levels for multi-account wallets: purpose, coin type, account, change and address index. |
| [BIP-49](https://github.com/bitcoin/bips/blob/master/bip-0049.mediawiki) | Check the requirements for SegWit wrapped in P2SH (nested SegWit, `3…` addresses) — the derivation purpose `49'`. |
| [BIP-86](https://github.com/bitcoin/bips/blob/master/bip-0086.mediawiki) | Check the requirements for Taproot key-path derivation (purpose `86'`, `bc1p…` addresses). |
| [BIP-174](https://github.com/bitcoin/bips/blob/master/bip-0174.mediawiki) | Review PSBT's structure for carrying unsigned transactions, signing data and partial signatures between wallet tools. |
| [SLIP-39](https://github.com/satoshilabs/slips/blob/master/slip-0039.md) | Check the requirements for Shamir-based mnemonic shares, with 20 words for 128-bit secrets and 33 words for 256-bit secrets. Note (9 November 2026): the GitHub blob link returned HTTP 429 (rate-limiting, not dead); the same file via https://raw.githubusercontent.com/satoshilabs/slips/master/slip-0039.md returned HTTP 200. |
| [Bitcoin Core descriptors](https://raw.githubusercontent.com/bitcoin/bitcoin/master/doc/descriptors.md) | Check output-script notation, including script types, ways to express keys and checksum rules. |
| [Solana](https://docs.solana.com/clusters) | Consult this primary source alongside the Solana coverage in docs/02. Note (9 November 2026): the former destination returned HTTP 404; this replacement was verified HTTP 200. |
| [Cosmos documentation](https://docs.cosmos.network/) | Consult this primary source alongside the Cosmos coverage in docs/02. |
| [Cardano CIP-0003](https://cips.cardano.org/cip/CIP-0003) | Read CIP-0003 as the primary Cardano reference alongside docs/02. |
| [Polkadot keyring documentation](https://polkadot.js.org/docs/keyring/start) | Consult this primary source alongside the Polkadot coverage in docs/02. |
| [XRP documentation](https://xrpl.org/docs/) | Consult this primary source alongside the XRP coverage in docs/02. |

## Bawa and upstream Wallet Core

Use these for integration guidance on multi-coin wallet creation and import, address derivation and signing, not as a guarantee of Bawa's behaviour. Do not expect Wallet Core itself to handle network communication — it derives keys and signs; the network is the application's job.

| Source | How to use it |
| --- | --- |
| [Wallet Core repository README](https://github.com/trustwallet/wallet-core) | Read the README for the upstream, cross-platform wallet library on which Bawa's tools depend. |
| [Wallet Core releases](https://github.com/trustwallet/wallet-core/releases) | Check release notes and tags for the upstream library, including the pinned 4.9.3 release. |
| [Wallet Core 4.9.3 release](https://github.com/trustwallet/wallet-core/releases/tag/4.9.3) | The pinned upstream reference (tag 4.9.3, commit 7a21615fad32edd8dc0b040d845de3973cde2c5a, published 2026-11-11); re-pin and re-verify whenever the Core pin moves. |
| [Wallet Core registry (4.9.3)](https://raw.githubusercontent.com/trustwallet/wallet-core/4.9.3/registry.json) | The upstream registry data interpreted by docs/12; pinned at tag 4.9.3. |
| [Wallet Core BC footguns (4.9.3)](https://github.com/trustwallet/wallet-core/blob/4.9.3/docs/bc-footguns.md) | Known backward-compatibility constraints for Wallet Core, recorded from real incidents; added upstream with 4.8.7. |

## Vendor documentation

Treat these as the vendors' descriptions of their own products and claims, not as independent verification. A vendor page says what the vendor's product does; it does not prove Bawa does it, and it does not prove the vendor's claim is the best way to do it.

| Source | How to use it |
| --- | --- |
| [Coldcard MicroSD signing](https://coldcard.com/guides/using-coldcard/coldcard-microsd-signing) | Read Coldcard's guidance on moving a Sparrow PSBT by MicroSD for air-gapped signing, then returning the signed file to Sparrow. |
| [Trezor multi-share backup](https://trezor.io/guides/backups-recovery/advanced-wallets/create-a-wallet-with-multi-share-backup) | Review Trezor's guidance on creating a wallet whose backup is divided into shares on Safe devices and Model T. |
| [Trezor multisig guide](https://trezor.io/learn/supported-assets/bitcoin/multisig-wallets-how-multi-key-security-protects-your-bitcoin) | Read Trezor's explanation of 2-of-3 and 3-of-5 multisig signing, key rotation and the distinction between multisig and Shamir backup. Note (9 November 2026): the former destination returned HTTP 404; this replacement was verified HTTP 200. |
| [Casa vaults](https://casa.io/vault) | Review Casa's description of assisted multisig vaults, key replacement and recovery without its service through open-source tools. |
| [BitBox02 multisig (BitBox support hub)](https://support.bitbox.swiss/) | Start at the support hub to re-check BitBox02 guidance on multisig risks, backing up co-signer details and registering the setup, rather than relying on the former blog URL. |

## Community research

Use this for experience and explanation, not as a specification. Community writing explains and compares; it does not define requirements, and a claim in it needs a primary source before it is relied on.

| Source | How to use it |
| --- | --- |
| [MPC wallets explainer](https://www.bitcoin.com/wallet/what-is-an-mpc-wallet/) | Compare MPC threshold signing with Shamir secret sharing and multisig, and examine why custody depends on who owns and controls the shares. |

## Next step

For the specifications Bawa relies on as canonical references — the same BIPs plus the SLIPs, EIPs, and the Trust Wallet registry pins — see [References](REFERENCES.md). For how the BIPs above are applied to derivation paths, see [guide 04, Wallet Generation](04-wallet-generation/README.md).
