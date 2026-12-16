# Chain guides

## Contents

- [Who this chapter is for](#who-this-chapter-is-for)
- [Terminology](#terminology)
- [1. Chain families: what changes and what does not](#1-chain-families-what-changes-and-what-does-not)
- [2. Bawa scope: support is more than a coin type](#2-bawa-scope-support-is-more-than-a-coin-type)
- [3. Bitcoin](#3-bitcoin)
- [4. EVM chains](#4-evm-chains)
- [5. TRON](#5-tron)
- [6. TON](#6-ton)
- [7. Solana (wired — adapter, balance, offline signing)](#7-solana-wired--adapter-balance-offline-signing)
- [8. Cosmos/IBC](#8-cosmosibc)
- [9. Cardano (derive-only)](#9-cardano-derive-only)
- [10. Polkadot/Substrate](#10-polkadotsubstrate)
- [11. XRP Ledger](#11-xrp-ledger)
- [12. Litecoin, Dogecoin and Bitcoin-like networks](#12-litecoin-dogecoin-and-bitcoin-like-networks)
- [13. Chain-selection decision table](#13-chain-selection-decision-table)
- [14. Keep the scheme and address decisions separate](#14-keep-the-scheme-and-address-decisions-separate)
- [15. Mismatch diagnostics](#15-mismatch-diagnostics)
- [16. Canonical sources](#16-canonical-sources)

## Who this chapter is for

This chapter is for a reader who implements, audits or restores Bawa support for a chain and needs the per-chain derivation, address and account rules stated exactly, with the failure mode beside each rule. After reading it you will be able to derive the correct address for Bitcoin, EVM chains, TRON, TON, Solana and Cardano from one mnemonic, tell a registered chain from a supported one, diagnose the seven common cross-chain mismatches in §15, and explain why a derivation policy must never be changed casually.

**Prerequisites.** Read docs/01 — HD wallet fundamentals first: this chapter uses entropy, mnemonic, seed, derivation path, hardened derivation and extended public key in exactly the senses defined there, and does not redefine them. You should also know which chains Bawa actually supports today (§2), because most of the mistakes this chapter prevents come from treating a listed chain as an implemented one.

**Scope.** This chapter covers derivation and addressing for the chains in the 95-chain set, at the depth each chain's Bawa scope requires: full worked detail for BTC, EVM, TRON and TON, and the correct reference rules for Solana, Cosmos, Cardano, Polkadot, XRP and the Bitcoin-like networks. Worked examples are in mainnet format unless labelled testnet. Live-service questions, which RPC endpoint, which history indexer, which price source, and what is free versus paid, do not live here: RPCs and rate limits are in docs/13, history indexers in docs/06, price sources in [ADR-0007](../adr/0007-price-feed-provider.md), and the free-or-paid decision table in [FREE-PAID-GUIDE.md](../FREE-PAID-GUIDE.md). The local-to-public testing sequence belongs in the Web and Android guides and in docs/10, not here.

## Terminology

- **Coin type:** the SLIP-0044 number that identifies a chain in a derivation path (Bitcoin `0`, Ethereum `60`, TRON `195`, TON `607`, Solana `501`, Cardano `1815`). A coin type is not a chain ID and not an address format.
- **Chain ID:** the EVM network identifier used in transactions and replay protection (Ethereum `1`, Base `8453`, Sepolia `11155111`). Never substitute a chain ID for a coin type.
- **Derivation policy:** the fixed per-chain path Bawa uses (`bawa-derivation-policy-v1`). Changing it changes every derived address, so it is preserved for recovery.
- **Payable chain:** one of the 33 chains on which Bawa can construct a payment. "Supported" in the tables below means the stated scope, not full send support — read the Bawa scope column, not the chain name.
- **Derive-only chain:** a chain where Bawa derives addresses (so receive works) but has no balance, history or send adapter. Cardano is the only derive-only chain; Starknet was derive-only for history until 2026-12-04, joined the payable set for history then, and gained a balance adapter on 2026-12-16, while send still has no adapter. Kaspa gained a balance adapter on 2026-12-16 and is balance-only. (Updated 2026-12-16, launch loop iteration 37.)
- **Watch-only:** a setup that derives and displays addresses without holding private keys.
- **Gap limit:** 20 consecutive unused addresses (BIP-44), after which discovery stops scanning. "Unused" here means no transaction history, not zero balance.
- **UTXO:** an unspent transaction output. A Bitcoin balance is the sum of unspent outputs you own, not a number stored on an address.

## 1. Chain families: what changes and what does not

In this section you will learn what every chain shares (one secret, deterministic keys) and what diverges after that, curve, account model, address format, so you know when to reuse a building block and when to use the chain's own reference implementation.

The common pattern is: secure a secret, then derive deterministic key material from it. After that, chains diverge: different curves; their own mnemonic and derivation schemes; smart-contract-defined accounts; account addresses versus UTXOs; multiple address and key formats per key. Rule: reuse the common cryptographic building blocks where the standard actually says they are reusable; use the chain's own reference implementation where the chain's semantics diverge.


Next: §2 states what Bawa actually implements per chain, so the family rules above are read against real scope rather than assumed support.
## 2. Bawa scope: support is more than a coin type

In this section you will learn exactly what Bawa implements per chain today, because the single most common error in this chapter is reading a listed chain as a supported one. The table is the authority; a chain name alone proves nothing.

Bawa is a self-custodial wallet, not a watch-only tracker: it sends, live EVM send since 2026-11-29 (first mainnet send on OP Mainnet, block 160,185,250), and derives watch-only addresses for BTC, ETH, and TRX, plus single-address generation and a public-key-only watch-only route via derive-ton.js for TON (32-byte Ed25519 public key; one V4 R2 address; no index; not xpub-based derivation). (Framing corrected 2026-12-02, fix-audit-3 C-M17: this section previously framed Bawa as watch-only.) Solana (SOL) is a wired chain in the 95-chain set (22 curated + 73 expansion, including the 3 OKX-reference chains; see docs/CREATE-THIS-SPEC.md §2) — the earlier "reference-only" label for SOL is stale and corrected here. Cardano (ADA) is in the app as a derive-only chain since 2026-11-26: CIP-1852 derivation via Wallet Core 4.11.1, receive works, balance/history/send have no adapter. Kaspa is balance-only since 2026-12-16: its balance adapter is wired, history and send have no adapter (see docs/CREATE-THIS-SPEC.md §2.5). Starknet was derive-only until 2026-12-04, when its history went live via the Starkscan keyless JSON-RPC (`starknet_getEvents`) — it is now in the 33-chain payable set, gained a balance adapter on 2026-12-16, and send still has no adapter (see [Free or Paid](../FREE-PAID-GUIDE.md)). Listing a chain in the comparison table does not mean Bawa implements it.

Reference comparison table:

| Chain | Bawa scope | Coin type (SLIP-0044) | Path |
| --- | --- | --- | --- |
| Bitcoin (BTC) | Native SegWit P2WPKH (BIP-84); `zpub` (SLIP-0132); send constructed + signed offline, broadcast disabled (non-EVM) | 0 | Account: `m/84'/0'/0'`; receiving: `m/84'/0'/0'/0/i` |
| EVM (Ethereum) | Supported — send live (signed + broadcast since 2026-11-29) | 60 | `m/44'/60'/0'/0/x` |
| TRON | Supported — send constructed + signed offline, broadcast disabled (non-EVM) | 195 | `m/44'/195'/0'/0/x` |
| TON | Single-address generation plus a public-key-only watch-only route via derive-ton.js (32-byte Ed25519 public key; one V4 R2 address; no index). This is not xpub-based derivation. | 607 | `ton_path` from `CoinTypeExt.derivationPath(CoinType.ton)` |
| Solana | Supported — wired in the 95-chain set | 501 | Wallet Core 4.11.1: legacy `m/44'/501'/0'`; indexed `m/44'/501'/<account>'/0'` and `m/44'/501'/<account>'/0'/<index>'` (`apps/web/src/wallet/chains.ts`). SOL signs offline via `@solana/web3.js`; broadcast stays disabled. |
| Cardano | Derive-only (since 2026-11-26): address derivation via Wallet Core 4.11.1 (`getPublicKeyEd25519Cardano`); receive works; no balance/history/send adapter | 1815 | CIP-1852 payment `m/1852'/1815'/0'/0/0`; staking `m/1852'/1815'/0'/2/0` |

Curves and models: BTC secp256k1, UTXO; ETH/EVM secp256k1, account; TRX secp256k1, account; SOL Ed25519, account; ADA Ed25519, extended-UTXO (CIP-1852); TON Ed25519, smart-contract wallet accounts — one mnemonic can map to more than one account by contract plus wallet ID. A path string alone does not establish the curve, encoder, address format, wallet compatibility, or cross-chain compatibility.

Why this, and what breaks if you change it: the derivation policy per chain is fixed because each chain's address format, curve, and account model differ. Substituting another chain's path or coin type produces addresses on the wrong ledger or in the wrong format, and a restore that scans only the substituted path shows an empty wallet. Do not add alternative paths.

Reuse and configuration boundaries: reuse the mnemonic, seed, and secp256k1 key where the chain's standard says they are reusable. Configuration that belongs to the chain, network, chain ID, RPC endpoint, contract version, wallet ID, address format, is per-chain and never inherited from another chain.

Next: §3 works through Bitcoin in full — the chain with the most address formats and the most ways to restore onto the wrong subtree.
## 3. Bitcoin

In this section you will learn Bawa's intended Bitcoin format (BIP-84 native SegWit), the three reference formats it is not, how descriptors and the UTXO model work, and how mainnet and testnet encodings differ.

Bawa's intended format is [BIP-84](https://github.com/bitcoin/bips/blob/master/bip-0084.mediawiki) native SegWit P2WPKH. Use account `m/84'/0'/0'`, receiving path `m/84'/0'/0'/0/i` and `zpub` (SLIP-0132). Only native SegWit is intended for Bawa; the other formats below are BIP reference patterns. Coin type `0` does not choose the format.

| Format | Purpose | Path | Address prefix |
| --- | --- | --- | --- |
| Legacy P2PKH | [44](https://github.com/bitcoin/bips/blob/master/bip-0044.mediawiki) | `m/44'/0'/0'/0/i` | `1...` |
| Nested SegWit P2SH-P2WPKH | [49](https://github.com/bitcoin/bips/blob/master/bip-0049.mediawiki) | `m/49'/0'/0'/0/i` | `3...` |
| Native SegWit P2WPKH | [84](https://github.com/bitcoin/bips/blob/master/bip-0084.mediawiki) | `m/84'/0'/0'/0/i` | `bc1q...` |
| Taproot P2TR | [86](https://github.com/bitcoin/bips/blob/master/bip-0086.mediawiki) | `m/86'/0'/0'/0/i` | `bc1p...` |

The purpose level selects the script type. If you restore with the wrong purpose, you scan a different subtree and see an empty wallet, although the outputs have not moved. Keep the purpose with the format it names.

### Legacy P2PKH

To construct a legacy address, take the 33-byte compressed public key and compute `h = RIPEMD160(SHA256(pubkey))`. Form the payload `0x00 || h`, then take the first 4 bytes of `SHA256(SHA256(payload))` as the checksum. Base58-encode `payload || checksum` to get a `1...` address.

Version `0x00` gives the leading `1`; it is separate from coin type `0'`. The `pkh()` descriptor from [BIP-381](https://github.com/bitcoin/bips/blob/master/bip-0381.mediawiki) expands to this P2PKH locking script:

```text
OP_DUP OP_HASH160 <h> OP_EQUALVERIFY OP_CHECKSIG
```

Use the [BIP-44](https://github.com/bitcoin/bips/blob/master/bip-0044.mediawiki) gap limit of 20 consecutive unused receiving addresses. In this guide, “Unused” means no transaction history, not zero balance: an emptied address is still used.

Use this legacy descriptor template:

```text
pkh([<fingerprint>/44h/0h/0h]<account-xpub>/0/*)
```

Obtain Bitcoin Core's descriptor checksum before you import it.

The legacy account `xpub` at `m/44'/0'/0'` has a 78-byte payload containing, in order:

- Version `0x0488B21E`.
- Depth.
- Parent fingerprint: the beginning of the parent public key's HASH160.
- Child number.
- 32 chain-code bytes.
- A 33-byte compressed public key.

The payload plus 4 checksum bytes is Base58-encoded.

Treat your `xpub` as privacy-sensitive. It stores no transactions or balances. You cannot use it to reveal your seed or private keys, sign transactions, cross a hardened step or derive sibling accounts. It records no complete origin path or binding script policy.

SLIP-0132 lists `xpub` for P2PKH or P2SH. Re-encoding a BIP-84 key as `xpub` does not move it to BIP-44.

Base58Check excludes `0`, `O`, `I` and `l`. Each leading zero byte is preserved as a `1`. The checksum detects accidental corruption; it does not prove ownership.

### Nested SegWit (BIP-49)

For the [BIP-49](https://github.com/bitcoin/bips/blob/master/bip-0049.mediawiki) reference pattern, use purpose `49'`, account `m/49'/0'/0'` and receiving path `m/49'/0'/0'/0/i`.

Build the `redeemScript` as `00 14 <20-byte key hash>`. It is 22 bytes: `00` is witness version 0, and `14` pushes 20 bytes. Take its HASH160 to get a 20-byte script hash, then Base58Check-encode it with version `0x05` to get a `3...` address. The address encodes the redeem-script hash, not the public-key hash.

The locking script is:

```text
OP_HASH160 <script-hash> OP_EQUAL
```

At account `m/49'/0'/0'`, use `ypub` with version `0x049d7cb2`.

Nested SegWit was a compatibility bridge: older senders could pay a familiar `3...` destination without understanding native SegWit. Your receiving wallet still needed SegWit-aware derivation and spending.

If you restore while scanning only another purpose, your wallet finds no outputs and shows zero. Hardened `49'` and `84'` select different subtrees; the outputs have not moved.

In the BIP-49 testnet vector, `m/49'/1'/0'/0/0` gives `2Mww8dCYPUpKHofjgcXcBCEGmniw9CoaiD2`, with account prefix `upub`.
This vector uses the BIP-49 specification's mnemonic: "abandon" repeated 11 times, followed by "about".

Use this receiving descriptor:

```text
sh(wpkh([<MASTER_FINGERPRINT>/49h/0h/0h]<ACCOUNT_XPUB>/0/*))
```

Keep a separate `/1/*` change descriptor and add checksums to both descriptors.
### Native SegWit (BIP-84)

For [BIP-84](https://github.com/bitcoin/bips/blob/master/bip-0084.mediawiki), you use P2WPKH: pay to witness public key hash. The output script is `OP_0 <20-byte key hash>` (`0014<hash>`): witness version `0` plus `HASH160` of the compressed public key. When you spend it, put the signature and public key in the witness and leave `scriptSig` empty.

A mainnet P2WPKH address uses [Bech32 (BIP-173)](https://github.com/bitcoin/bips/blob/master/bip-0173.mediawiki), starts with `bc1q` and has 42 characters, including a 6-character checksum. Use lower case only; mixed case is invalid. Validate both the checksum and the 20-byte witness program: `bc1q` alone does not identify P2WPKH. Witness version `0` uses Bech32, not [Bech32m (BIP-350)](https://github.com/bitcoin/bips/blob/master/bip-0350.mediawiki).

[SLIP-0132](https://github.com/satoshilabs/slips/blob/master/slip-0132.md) assigns `zpub` version `0x04b24746`. The testnet forms are `tb1q…` for addresses under BIP-173 and `vpub…` for extended public keys under SLIP-0132.

`derive.js` uses `m/84'/0'/0'/0/i` for `btc`. To re-encode a `bc1q…` P2WPKH address as `tb1q…`, keep witness version `0` and the identical 20-byte witness program. Change the Bech32 HRP from `bc` to `tb` and recompute the checksum.

Core records Bitcoin HRP `"bc"` in [`registry.json`](https://github.com/trustwallet/wallet-core/blob/master/registry.json), while Bitcoin’s [`validateAddress` in `src/Bitcoin/Entry.cpp`](https://github.com/trustwallet/wallet-core/blob/master/src/Bitcoin/Entry.cpp) can accept encodings beyond that generation default. Check the HRP explicitly rather than treating successful validation as proof of mainnet.

### Taproot (BIP-86)

[BIP-86](https://github.com/bitcoin/bips/blob/master/bip-0086.mediawiki) uses single-key P2TR with no script tree. Derive addresses at `m/86'/0'/0'/0/i`.

The internal point `P` is the even-y lift of the x-coordinate, as specified in [BIP-340](https://github.com/bitcoin/bips/blob/master/bip-0340.mediawiki). Compute:

```text
t = int(tagged_hash("TapTweak", x(P)))
Q = P + tG
```

The `scriptPubKey` is `OP_1 PUSH32 <x(Q)>`: hex `5120` followed by 32 bytes. The address holds `x(Q)`, not `x(P)`. On mainnet, the HRP is `bc`; witness version `1` encodes as `p`, giving `bc1p…`. Use a [Bech32m checksum (BIP-350)](https://github.com/bitcoin/bips/blob/master/bip-0350.mediawiki).

[SLIP-0132](https://github.com/satoshilabs/slips/blob/master/slip-0132.md) assigns **no Taproot-specific prefix**. Do not reuse a `zpub` for Taproot: it denotes P2WPKH. BIP-86 vectors use an ordinary [BIP-32](https://github.com/bitcoin/bips/blob/master/bip-0032.mediawiki) `xpub`; retain the origin path and P2TR policy alongside it.

Use `tr()` descriptors as specified in [BIP-386](https://github.com/bitcoin/bips/blob/master/bip-0386.mediawiki). The testnet template is:

```text
tr([<FPR>/86h/1h/0h]<ACCOUNT_TPUB>/0/*)#<CHECKSUM>
```

Obtain `<CHECKSUM>` with Bitcoin Core’s `getdescriptorinfo`.

For script-path multisig, use the more general `tr(INTERNAL,TREE)` form. This conceptual testnet-only example contains a two-of-three tapscript leaf:

```text
tr(<INTERNAL_KEY>,multi_a(2,<A>,<B>,<C>))
```

The leaf uses `OP_CHECKSIGADD` ([BIP-342](https://github.com/bitcoin/bips/blob/master/bip-0342.mediawiki)). A key-path spend bypasses the leaf. Use joint key control for that path, or a [BIP-341](https://github.com/bitcoin/bips/blob/master/bip-0341.mediawiki) NUMS point if you intend no key-path spend. MuSig2 is a separate n-of-n protocol ([BIP-327](https://github.com/bitcoin/bips/blob/master/bip-0327.mediawiki)).

PSBT fields convey Taproot derivations, leaf scripts and control blocks ([BIP-371](https://github.com/bitcoin/bips/blob/master/bip-0371.mediawiki)).

### Descriptors and the UTXO model

Prefer descriptors to bare `xpub`s for watch-only, multisig and external-signer work. They retain the derivation origin, path and script policy. See [BIP-380](https://github.com/bitcoin/bips/blob/master/bip-0380.mediawiki), [BIP-381](https://github.com/bitcoin/bips/blob/master/bip-0381.mediawiki), [BIP-382](https://github.com/bitcoin/bips/blob/master/bip-0382.mediawiki), [BIP-383](https://github.com/bitcoin/bips/blob/master/bip-0383.mediawiki) and [Bitcoin Core’s `descriptors.md`](https://github.com/bitcoin/bitcoin/blob/master/doc/descriptors.md).

Your Bitcoin balance is the value of currently unspent outputs, not an integer stored on an address. A spending input consumes the **whole output**. Track outputs you own, exclude spent ones and sum each remaining outpoint once, in satoshis. Do not count lifetime receipts as a balance.

In a conceptual testnet example:

- You have two UTXOs: 40,000 + 25,000 sats = 65,000 sats.
- You spend the whole 40,000-sat output: 30,000 sats go to the payment, 9,000 sats return as change and 1,000 sats pay the fee.
- Afterwards, you have 34,000 sats: 25,000 untouched + 9,000 change.

UTXO totals are before fees.

Use the [Esplora API reference](https://github.com/Blockstream/esplora/blob/master/API.md) for these endpoints:

- `/address/:address/txs` — address transaction history.
- `/address/:address/txs/chain/:last_seen_txid` — pagination through confirmed history.
- `/address/:address/utxo` — unspent outputs.
- `/tx/:txid` — transaction details.
- `/tx/:txid/outspends` — output spending status.

With ElectrumX, use `blockchain.scripthash.get_history` and `blockchain.scripthash.listunspent` for history and UTXOs. Calculate the lookup key by taking SHA-256 of the locking-script bytes, reversing the digest bytes and hex-encoding the result. It is **not** a hash of the address text. Use `blockchain.transaction.get` for transaction data and `blockchain.scripthash.subscribe` for notifications.

Record the index tip. Re-query after notifications or when polling, and keep confirmed and pending amounts separate. Apply confirmation and maturity requirements before you call funds spendable.

### Mainnet versus testnet

[SLIP-0044](https://github.com/satoshilabs/slips/blob/master/slip-0044.md) assigns Bitcoin coin type `0` and testnet coin type `1`. Use account paths `m/purpose'/0'/0'` for mainnet and `m/purpose'/1'/0'` for testnet, signet and regtest.

| Format | Mainnet | Testnet |
| --- | --- | --- |
| Legacy | `1…` | `m…` or `n…` |
| Nested SegWit | `3…` | `2…` |
| Native SegWit | `bc1q…` | `tb1q…` |
| Taproot | `bc1p…` | `tb1p…` |

Signet ([BIP-325](https://github.com/bitcoin/bips/blob/master/bip-0325.mediawiki)) is treated in this guide as sharing the testnet encoding. Regtest uses coin-type-`1'` paths with HRP `bcrt` ([SLIP-0173](https://github.com/satoshilabs/slips/blob/master/slip-0173.md)): `bcrt1q…` for [BIP-84](https://github.com/bitcoin/bips/blob/master/bip-0084.mediawiki) and `bcrt1p…` for [BIP-86](https://github.com/bitcoin/bips/blob/master/bip-0086.mediawiki).

[SLIP-0132](https://github.com/satoshilabs/slips/blob/master/slip-0132.md) lists these testnet extended-public-key versions:

| Convention | Account path | Prefix | Version |
| --- | --- | --- | --- |
| [BIP-44](https://github.com/bitcoin/bips/blob/master/bip-0044.mediawiki) | `m/44'/1'/0'` | `tpub` | `0x043587cf` |
| [BIP-49](https://github.com/bitcoin/bips/blob/master/bip-0049.mediawiki) | `m/49'/1'/0'` | `upub` | `0x044a5262` |
| [BIP-84](https://github.com/bitcoin/bips/blob/master/bip-0084.mediawiki) | `m/84'/1'/0'` | `vpub` | `0x045f1cf6` |

Re-encoding `zpub` as `vpub` does not derive the coin-type-`1'` account. SLIP-0132 associates Bitcoin `tpub` with purpose 44 and lists both P2PKH and P2SH, so the prefix alone cannot prove the script type. Check the path and script together.

### Validation checklist

1. **Match the prefix to the intended purpose.** The pairs below are mainnet/testnet:
 - `44` — `1…` / `m…` or `n…`; `xpub` / `tpub`.
 - `49` — `3…` / `2…`; `ypub` / `upub`.
 - `84` — `bc1q…` / `tb1q…`; `zpub` / `vpub`.
 - `86` — `bc1p…` / `tb1p…`; `xpub` / `tpub`. [BIP-86](https://github.com/bitcoin/bips/blob/master/bip-0086.mediawiki) vectors use `xpub`; `tpub` is the [BIP-32](https://github.com/bitcoin/bips/blob/master/bip-0032.mediawiki) testnet counterpart. There is no Taproot-specific version.

2. **Validate the checksum and address form.** Use Base58Check for legacy and nested addresses and for extended keys, Bech32 for witness version `0`, and Bech32m for witness version `1`. Validate the witness version and program length. A valid checksum can still belong to the wrong network.

3. **Check account serialisation against purpose.** Keep the origin path and script policy alongside the extended key.

4. **Match the path’s coin type to the network.** Compare mainnet `m/84'/0'/0'/0/i` with testnet `m/84'/1'/0'/0/i`. The testnet stack here is a standards reference, not Bawa testnet support. Bawa’s derive tools hard-code mainnet `0'` paths; do not expect testnet addresses from them.

### Tool choices

- **Bitcoin Core** is the reference full node and wallet.
- **bitcoinjs-lib** separates transaction and address handling from HD-key functionality.
- **Blockstream Esplora** gives you address history, UTXOs, transaction details, mempool and blocks. You can self-host it.
- **ElectrumX** is an address-history index over a full node.

Next: §4 covers the EVM family, where one account serves many networks and the mistakes are about network selection, not derivation.
## 4. EVM chains

In this section you will learn why one account serves the whole EVM family, how the 20-byte address is derived, what EIP-55 and EIP-155/1559 protect, and the per-network runtime checklist that stops a wrong-network transfer.

EVM is a family, not a single network: Ethereum, Base, Arbitrum, Optimism, Polygon, BNB Smart Chain, and Avalanche C-Chain. You reuse the mnemonic, seed, secp256k1 key, public key, and 20-byte address across the family. The chain ID, RPC endpoint, native gas asset, base/priority fee behaviour, block explorer, contract addresses, token contracts, network finality, supported RPC methods, and transaction rules are chain-specific.

Use `m/44'/60'/0'/0/i`; `60` is the Ethereum SLIP-0044 coin type. Do not derive a separate HD root per EVM chain. Derive the account once, then point the network runtime at the desired RPC and network.

To derive the address, take the 65-byte uncompressed public key and drop the `0x04` prefix to get `X||Y` (64 bytes). Hash those bytes with Keccak-256, **not SHA3-256**, and take the last 20 bytes.

For the EIP-55 mixed-case checksum, hash the 40 lowercase hex ASCII characters,not raw bytes,with Keccak-256. Uppercase each `a`–`f` where the corresponding hash hex digit is `8`–`f`, then add `0x` afterwards. Test vector: `0x5aAeb6053F3E94C9b9A09f33669435E7Ef1BeAed`.

EIP-155 includes the chain ID in replay protection: append `(chainId, 0, 0)`; `v` encodes it. EIP-1559 includes `chain_id` in the signed typed-transaction payload, with base-fee and priority-fee handling.

Chain IDs from the Wallet Core registry (mainnet):

| Network | Chain ID |
| --- | ---: |
| Ethereum | 1 |
| Optimism | 10 |
| BNB Smart Chain | 56 |
| Polygon | 137 |
| Arbitrum One | 42161 |
| Avalanche C-Chain | 43114 |
| Base | 8453 |

Coin type `60` is **not** a chain ID. Never replace `60'` with a chain ID or populate a transaction chain ID from the derivation path.

ENS is outside derivation. ENSIP-11 defines `0x80000000 | chainId` for ENS address-record coin types; Ethereum mainnet retains `60`. That mapping is for ENS resolution, not Bawa derivation.

**Per-network runtime checklist:** check each network independently.

- **Chain ID:** pin the expected value, compare it with the RPC `eth_chainId`, and use the matching value in transactions.
- **RPC endpoint:** verify chain identity and method support. Do not trust the name.
- **Block explorer:** use network-specific URL templates.
- **Native asset:** configure its name, symbol, and decimals. Do not inherit another network’s metadata.
- **Fee rules:** use legacy `gasPrice` or EIP-1559 caps and priority fees where supported. Run `eth_estimateGas` against the selected RPC and include network-specific extra charges.

Contract and token addresses are network-scoped. A wrong-network transfer can leave funds inaccessible or a deposit permanently uncredited. Replay protection cannot rescue a transaction correctly signed for the wrong intended network.

**Testnet check:** decode the RPC `eth_chainId` hex and compare it with the selected testnet’s configured signing ID—not the mainnet table and not `60`. Sepolia’s chain ID is `11155111` (live `eth_chainId`: `0xaa36a7`).

Tools: viem’s `mnemonicToAccount` (BIP-39 plus an HD path, `@scure/bip32`); [ethers](https://docs.ethers.org/v6/). For RPC methods, see [Ethereum JSON-RPC](https://ethereum.org/developers/docs/apis/json-rpc/).

**Why this, and what breaks if you change it:** one account serves every EVM network because the address is chain-independent. If you derive per-chain roots or substitute a chain ID for coin type `60`, you create accounts that no other EVM wallet reproduces, and a restore on the standard path shows an empty wallet.


Next: §5 covers TRON, which shares Ethereum's key and nothing else about the address.
## 5. Tron

In this section you will learn how TRON shares Ethereum's key but not its address, the 65-byte uncompressed-key rule that keeps the WASM runtime alive, and the validation checklist that catches a cross-network paste.

Use `m/44'/195'/0'/0/i`; `195` is the TRON coin type. The account public root is `m/44'/195'/0'`, with external branch `/0` and index `/i`, both non-hardened.

For the same key, TRON and Ethereum use the same secp256k1 point. Expand the compressed public key to 65 bytes (`0x04 || X || Y`). Hash `X||Y` only with Keccak-256—not NIST SHA3-256, not the compressed point, not the `0x04` marker, and not hex text—to get a 32-byte digest. The last 20 bytes are `H`, also the Ethereum address payload for the same key.

**WASM trap (Trust Wallet Core, current pin 4.11.1; first proven on 4.9.3):** passing a 33-byte compressed secp256k1 key to `deriveAddressFromPublicKey` for TRON aborts the WASM runtime (uncatchable `RuntimeError: Aborted(...)`) — always expand to the 65-byte uncompressed form first. Proven by `apps/web/src/wallet/core.test.ts` ("proves the TRX 33-byte abort and the 65-byte rule on raw WASM"). Keys obtained from an extended key via `getPublicKeyFromExtended` are already 65 bytes for TRON, so `derive.js`, `derive-daemon.js`, `compare.js` and `generate.js` are safe.

For TRON encoding, prepend `0x41` to get `P = 0x41 || H` (21 bytes). Append the first 4 bytes of `SHA-256(SHA-256(P))` to get 25 bytes. Base58-encode those bytes to get a 34-character address beginning with `T`.

The hex form is `41` plus 40 hex digits: 42 characters, with no `0x`. Removing the initial `41` recovers `H`. Ethereum displays `H` as `0x` plus 40 hex digits: `0x` is notation, while `41` is a real byte. Never obtain `H` by trimming characters from the Base58 address.

**Watch-only boundary:** `derive.js` and `derive-daemon.js` implement `trx` with `m/44'/195'/0'/0/i`, accept integer indices `0..2147483647`, and reject private extended keys.

**Validation checklist:**

- The Base58Check address starts with `T`.
- It is exactly 34 characters long.
- Its Base58Check checksum is valid.
- The decoded payload hex starts with `41`.

Do not stop at prefix plus length.

**Cross-network paste:** an Ethereum `0x` address in a TRON field fails TRON Base58Check validation: it has no `41` prefix and no Base58Check packaging. A TRON `T` address in an EVM field fails because it is Base58Check text, not 20-byte hex. Replacing `0x` with `T` is not a conversion.

For a dedicated TRON app, prefer a maintained TRON SDK or Wallet Core’s TRON functionality. Keep transaction construction and RPC TRON-specific.

**Why this, and what breaks if you change it:** TRON and Ethereum share the key but not the address encoding. If you paste one chain’s address text into the other’s field, validation fails and no transfer can be constructed. If you “convert” by editing the prefix, you produce an address that belongs to nobody.

Next: §6 covers TON, where the address depends on contract version and wallet ID as well as the key.
## 6. TON

In this section you will learn why TON is not an xpub tree at all, one key, one contract version, one wallet ID, one address, and how to verify the intended account before publishing it.

Single-address generation plus a public-key-only watch-only route via derive-ton.js (32-byte Ed25519 public key; one V4 R2 address; no index). This is not xpub-based derivation. The single-address output is Bawa’s behaviour, not a TON protocol rule. `derive-daemon.js` supports twenty chains (`btc`, `eth`, `trx`, `ltc`, `doge` and the fifteen EVM chains); one-shot `derive.js` accepts 21 chain arguments, adding `btc-change` for the BTC change branch (`m/84'/0'/0'/1/<i>`); TON and SOL have no xpub and stay out.

[TEP-3](https://github.com/ton-blockchain/TEPs/blob/master/text/0003-wallets.md) is the authority for wallet mnemonic schemes, Ed25519 keys, wallet smart contracts and subwallet/wallet-ID behaviour. Use the full compatibility model:

```text
mnemonic (the wallet's scheme)
  → Ed25519 key
  → wallet implementation
  → wallet contract version
  → wallet_id/subwallet config
  → workchain/network presentation
  → TON address
```

BIP-32’s secp256k1 extended-key machinery is not a drop-in interface for TON’s Ed25519 keys. Do not relabel a TON public key as a “TON xpub”.

`generate.js` records:

```javascript
ton_address = w.getAddressForCoin(CoinType.ton);
ton_path = CoinTypeExt.derivationPath(CoinType.ton);
ton_note = "single address per wallet; no xpub exported; TON address not independently cross-checked";
```

The literal path is `m/44'/607'/0'`: the account node, with no `/0/0`. The curve is `ed25519`.

The checks are:

```javascript
ok("coin_ton_607", CoinType.ton.value === 607);
ok("ton_valid", CoinTypeExt.validate(CoinType.ton, tonAddress));
```

`ton_valid` confirms that Core accepts the address for `CoinType.ton`. It does **not** compare it with the account selected by a separate receiving wallet.

`make_wallet.py` maps `ton_address` to `TON_DEPOSIT_ADDRESS` in `.env`. The `.env.example` template contains `TON_DEPOSIT_ADDRESS=`, with no placeholder text.

Populate it with the generated `ton_address`, verified in your intended receiving wallet before publication. A passing `ton_valid` check is not that verification.

Use the [official TON SDK documentation](https://docs.ton.org/applications/sdks) for tooling: TypeScript `@ton/core` for low-level work and `@ton/ton` for higher-level HTTP, Python `tonutils`, or Go `tonutils-go`.

Verify and monitor the intended account as follows:

1. Identify your intended wallet configuration: the exact contract version, `wallet_id`/subwallet configuration, workchain and network. If you are reconstructing the address, you also need the public key and version-specific initialisation parameters.
2. Use that configuration with your selected TON SDK. An address-only monitor queries an already verified address. Reconstruction needs the correct contract implementation and exact parameters, not a generic template.
3. Verify the address in that wallet before publishing it. Compare both the SDK result and Bawa’s `ton_address` with your intended wallet’s receiving account. If they disagree, stop and resolve the key-scheme or contract-configuration difference.
4. Monitor the verified account read-only, using account-state and transaction queries on the intended network. Keep the mnemonic and private key out of the watcher.

TON fixture, derived and independently verified on 2026-11-08 two ways — Trust Wallet Core 4.8.4 (`getAddressForCoin(ton)`) and an independent SLIP-0010 derivation (pure-stdlib Python + PyNaCl) cross-checked with @ton/ton (Core 4.8.4 — the Core 4.9.2 re-run was completed by D31 and recorded in the programme notes):

- Mnemonic: `ripple scissors kick mammal hire column oak again sun offer wealth tomorrow wagon turn fatal` (published Core test vector); passphrase empty.
- ed25519 public key (`m/44'/607'/0'`): `c8aeb00a8adb5879a58d031af01d6031fb743e1971a679c6ecea1354f022d0c9` (consistency-verified in this check: reproduces every fixture address exactly).
- `ton_path`: `m/44'/607'/0'`; coin 607; curve ed25519.
- Contract: Wallet V4 R2; wallet ID / subwallet `698983191` (0x29A9A317); workchain 0; seqno at derivation 0.

The TON fixture passed verification at Trust Wallet Core 4.9.3 on 2026-11-12 (see registry/engines.json, R08).
- Raw address: `0:bb819bc655d0b16613c06b3663e376da80171261f36fc1066899e8de98ce700f`.
- Non-bounceable (mainnet presentation): `UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn`.
- Bounceable (mainnet presentation): `EQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wDyEi`.
- Bounceable testnet: `kQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD5qo`; non-bounceable testnet: `0QC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD8dt`.
- The wallet ID was the missing configuration: V4R2 with wallet ID 0 gives a different address. Only V4R2 with wallet ID 698983191 matches.

TON cross-wallet compatibility with any specific wallet is not established.

A TON address depends on the contract version and wallet ID as well as the key. If you change either while keeping the same key, you get a different account. Funds sent to the unconfigured address are not visible in your intended wallet.


Next: §7 covers Solana, the wired Ed25519 chain with an adapter, balance, history and offline signing.
## 7. Solana (wired — adapter, balance, offline signing)

In this section you will learn Solana's wired scope in Bawa (derivation, balance, history, offline signing; broadcast disabled), the two Wallet Core path forms and why they are not interchangeable, and which RPC commitment level to use for each operation.

Solana is a wired chain in the 95-chain set: the web wallet derives
SOL addresses via Wallet Core 4.11.1, reads balances and history via
its adapter, and signs native SOL and SPL tokens offline
(`signSolOffline` / `signSplOffline`, `apps/web/src/wallet/send.ts`;
see `docs/CREATE-THIS-SPEC.md` §5). Broadcast stays disabled.

Solana uses coin type `501` (SLIP-0044), Ed25519 keys and an account model: addressed accounts hold lamport balances plus account data. See the [version-controlled account documentation](https://github.com/solana-foundation/solana-com/blob/main/apps/docs/content/docs/en/core/accounts/index.mdx).

The Wallet Core registry lists two wallet path forms:

Wallet Core registry paths (current pin 4.11.1): m/44'/501'/0' and m/44'/501'/0'/0'. Bawa uses `m/44'/501'/0'` (account 0).

Do not treat these paths as interchangeable. SLIP-0010 Ed25519 uses hardened-only child derivation; the extra `/0'` is another derivation step. Use your target wallet’s exact policy, including account numbering and import behaviour. Verify your results with published test material and known expected addresses for that wallet and path.

For new JavaScript work, use Solana Kit (`anza-xyz/kit`). `@solana/web3.js` 1.x is maintenance-only; the Foundation SDK repository, `solana-foundation/solana-web3.js`, is the authority for legacy v1.

Choose the RPC commitment per operation and set it explicitly. The [version-controlled RPC documentation](https://github.com/solana-foundation/solana-com/blob/main/apps/docs/content/docs/en/rpc/index.mdx) defines the levels:

- `processed`: the node processed it; the block may be on a discarded fork.
- `confirmed`: a supermajority voted; it is still not final.
- `finalized`: final after maximum vote lockout.

Keep provisional and finalised states distinct. Shared public endpoints are not for production and may return HTTP `429`. Plan production RPC capacity separately, with bounded retries and back-off.

Next: §8 covers Cosmos and IBC, where the registry, not this chapter, is the authority.
## 8. Cosmos/IBC

In this section you will learn why Cosmos is an ecosystem rather than a chain, where the authoritative registry lives, and why a hand-maintained spreadsheet of chain IDs is not a production strategy.

Cosmos is not one chain with one endpoint — it is an ecosystem of sovereign chains with different chain IDs, address prefixes, fee tokens, gas pricing, modules, IBC paths, denoms, governance, and staking.

Representative Cosmos Hub path: `m/44'/118'/0'/0/i` — but the chain's own configuration is authoritative. The [Cosmos Chain Registry](https://github.com/cosmos/chain-registry) tracks chain metadata, asset lists, endpoints, Bech32 prefixes, SLIP-0044 values, and IBC data.

JavaScript/TypeScript: CosmJS plus the Cosmos SDK ecosystem. Do not maintain a hand-written spreadsheet of chain IDs and prefixes for a production multi-chain app — use a maintained registry and still validate the particular chain's configuration.

**What breaks if you guess.** A Cosmos address is Bech32 with a chain-specific human-readable prefix (for example `cosmos1…` for Cosmos Hub); the same public key renders a different address on every chain because the prefix differs. Sending to an address built with the wrong prefix fails validation, but sending to a correctly formatted address on the wrong chain, same prefix family, different chain ID, can strand funds on a ledger the recipient never watches. IBC adds a second failure mode: a token that crossed IBC carries a denom that encodes its path (`ibc/<hash>`), so a balance check that looks for the native denom finds nothing even though the funds arrived. Always validate the chain's own configuration (chain ID, prefix, fee token, IBC paths) from the Chain Registry before deriving or displaying anything, and treat a fee paid in the wrong denomination as a failed transaction, not a rounding error.


Next: §9 covers Cardano, derive-only in the app, with its own CIP-1852 hierarchy.
## 9. Cardano (derive-only)

In this section you will learn CIP-1852's role layout, why an Ethereum BIP-32 implementation cannot be relabelled into a Cardano one, and what derive-only means for a user waiting on balance and send.

Cardano is a derive-only chain since 2026-11-26: CIP-1852 derivation via Wallet Core 4.11.1
(`getPublicKeyEd25519Cardano`), receive works, balance/history/send
have no adapter (see `docs/CREATE-THIS-SPEC.md` §2.5).

CIP-1852 Shelley-era hierarchy: `m/1852'/1815'/account'/role/index`. Roles are `0` external payment (receiving), `1` internal payment (change), `2` staking — sibling branches, not consecutive steps. Coin type `1815` (SLIP-0044).

BIP32-Ed25519 derivation (CIP-0003 wallet key generation); extended-UTXO (eUTXO) ledger — the `account'` component organises keys; it is not an Ethereum-style ledger account.

CIP-1854 covers multisig HD wallets with a separate layout; do not treat CIP-1852 as covering every Cardano wallet design. Changing an Ethereum BIP-32 implementation's coin type to `1815` cannot supply Cardano's rules. Use Cardano-native tooling.

Sources: [CIP-1852](https://cips.cardano.org/cip/CIP-1852), CIP-0003, CIP-1854 (cips.cardano.org), [Cardano eUTXO explainer](https://docs.cardano.org/learn/eutxo-explainer/).


Next: §10 covers Polkadot and Substrate, which use their own key and derivation conventions entirely.
## 10. Polkadot/Substrate

In this section you will learn Substrate's own key and derivation conventions (sr25519, ed25519, ecdsa; SS58 addresses; the keyring URI model) and why BIP-32 language does not transfer to them.

Polkadot and Substrate chains use their own key and derivation conventions. Crypto types: `sr25519`, `ed25519`, `ecdsa`. SS58 address formatting.

polkadot.js keyring Substrate URI model: `<mnemonic or mini-secret>//hard/soft///password`. Soft derivation is available for `sr25519`; it is conceptually different from BIP-32 hardened/non-hardened derivation. Use chain-native tooling where the crypto model or address encoding differs.

**What breaks if you guess.** The `//hard` and `/soft` steps in a Substrate URI are not BIP-32 hardened and non-hardened steps under another name: soft derivation is only meaningful for `sr25519`, and a soft-derived child cannot be reproduced by a BIP-32 implementation at any index. SS58 addresses also carry a chain-specific prefix, so the same public key displays differently on Polkadot, Kusama and a generic Substrate chain — an address copied from one network's explorer does not identify the account on another. And the `///password` component is part of the secret: omitting it derives a different account, silently, with no error. Record the full URI, including the password decision, exactly as you would record a BIP-39 passphrase (see docs/01 §10).


Next: §11 covers the XRP Ledger and its own seed conventions.
## 11. XRP Ledger

In this section you will learn that the XRP Ledger has its own seed and account conventions with more than one key type, and that 'XRP uses BIP-44' is not enough to reconstruct an account.

The XRP Ledger uses its own seed and account conventions, with more than one key type. JavaScript: the xrpl.js ecosystem plus the [official XRPL documentation](https://xrpl.org/docs/).

Use the existing wallet's exact seed/key type and derivation policy — "XRP uses BIP-44" is not enough to reconstruct an account.

**What breaks if you guess.** The XRP Ledger has more than one seed encoding and key type (secp256k1 and ed25519), and the seed format determines which key a wallet derives — importing a seed under the wrong type produces a different account with no error. An XRP Ledger account also needs a minimum reserve to exist on-ledger, so a freshly derived address with no funding transaction is not yet an account, and a payment to it before activation behaves differently from a payment to an active account. Destination tags are a third trap: many custodial recipients require a tag to credit a deposit, and a payment without the required tag can sit uncredited even though the ledger shows it as delivered. Record the seed type, the account's activation state and any destination-tag requirement alongside the address, and verify a restore by reproducing the known address before funding it.


Next: §12 covers the Bitcoin-like networks that share building blocks but not details.
## 12. Litecoin, Dogecoin and Bitcoin-like networks

In this section you will learn which building blocks Bitcoin-like networks share with Bitcoin, which details still differ, and why a Bitcoin implementation must be checked against the network's own documentation and test vectors before it is assumed compatible.

These share building blocks (secp256k1, BIP-32-style derivation, BIP-44/49/84-like paths, UTXO accounting, Base58/Bech32-style encodings) — but the details still matter. Coin types from SLIP-0044: Litecoin `2`, Dogecoin `3`.

Use the actual network's documentation and test vectors before assuming a Bitcoin implementation is compatible. A mature multi-chain library (Trust Wallet Core) carries explicit per-chain registry data instead of dozens of copy-and-paste path and address rules.

**What breaks if you guess.** The shared building blocks hide the differences that matter. Litecoin's legacy addresses start with `L`, its native SegWit addresses with `ltc1`, and its testnet addresses with `m`, `n` or `tltc1`; Dogecoin's mainnet addresses start with `D`. A Bitcoin-only validator that checks only "starts with 1 or bc1q" rejects a valid Litecoin or Dogecoin address outright, while a validator that accepts any Base58Check string can pass a Litecoin address into a Bitcoin flow, where it is correctly formatted and belongs to nobody on Bitcoin. The coin type is part of the same trap: Litecoin `2'` and Dogecoin `3'` select different subtrees from the same seed, so a restore that reuses the Bitcoin `0'` path shows an empty wallet. Network parameters (version bytes, HRP, fee policy, confirmation expectations) are per-network data, not Bitcoin constants with a different label — check them against the network's own documentation and the library's registry entry before deriving.

Next: §13 summarises every chain in one decision table and states the derivation-policy rules.
## 13. Chain-selection decision table

In this section you will find the one-table summary of every chain in this chapter, scope, coin type, curve, model, derivation reference, address format and actual tool behaviour, and the derivation-policy rules that bind them together.

| Chain | Bawa scope | Coin type (SLIP-0044) | Curve | Model | Derivation reference and authority | Address format and prefix | Actual tool behaviour |
| --- | --- | --- | --- | --- | --- | --- | --- |
| BTC | Supported — send constructed + signed offline, broadcast disabled (non-EVM) | 0 | secp256k1 | UTXO | `m/84'/0'/0'/0/i`, BIP-84 | Native SegWit P2WPKH, Bech32 `bc1q…` mainnet | Watch-only derivation on exactly the shown route |
| ETH/EVM | Supported — send live (signed + broadcast since 2026-11-29) | 60 | secp256k1 | Account | `m/44'/60'/0'/0/i`, BIP-44 | 20-byte hex with `0x` | Watch-only ETH derivation on exactly the shown route |
| TRX | Supported — send constructed + signed offline, broadcast disabled (non-EVM) | 195 | secp256k1 | Account | `m/44'/195'/0'/0/i`, BIP-44 | Base58Check `T…` (hex begins `41`) | Watch-only derivation on exactly the shown route |
| TON | Supported — full adapter (balance, history, send) | 607 | Ed25519 | Smart-contract wallet account | `ton_path` via `CoinTypeExt.derivationPath(CoinType.ton)` | Raw `<workchain>:<account-id-hex>`, or friendly Base64/Base64url (workchain 0 without the test-only flag: `EQ…` bounceable, `UQ…` non-bounceable) | Generates one deposit address per wallet; no xpub; no watch-only child derivation |
| SOL | Wired (adapter + balance + offline signing) | 501 | Ed25519 | Account | Wallet Core registry path (current pin 4.11.1): m/44'/501'/0'. | Base58-encoded public key (no fixed textual prefix) | Derivation, balance, history and offline signing (native SOL + SPL); broadcast disabled |
| ADA | Derive-only | 1815 | Ed25519 with Cardano's extended-key scheme | Extended-UTXO | Payment `m/1852'/1815'/0'/0/0`; staking `m/1852'/1815'/0'/2/0` (CIP-1852) | Shelley Bech32 `addr1…` mainnet / `addr_test1…` testnet; reward `stake1…` / `stake_test1…` (CIP-19) | CIP-1852 derivation via Wallet Core 4.11.1; receive works; no balance/history/send adapter |

The BTC/ETH/TRX entries are the derive tools' COMPLETE chain and path set. An ETH-shaped address does not establish support for another EVM network. `i` is a non-hardened address index; in SOL references, `x'` is a hardened account index.

### Derivation and network policy

Bawa's derivation policy is fixed per chain (`bawa-derivation-policy-v1`). The registry (docs/12) records what upstream ships; this section states what Bawa uses. Do not treat a registry derivation as a Bawa policy.

**Registered identifiers versus effective derivation.** In Wallet Core `registry.json`, `coinId`, `slip44` (only where the registry carries that key), EVM `chainId`, and the derivation path are four different identifiers. Bawa keeps registered and metadata values (`coinId`, `slip44`, `chainId`) separate from the effective derivation coin type selected by its policy; these values must not implicitly override the path. **61 of the 65 EVM chains derive on `60'`**, using `m/44'/60'/0'/0/i`, regardless of its `coinId`, `slip44`, or `chainId`. Four do not: Theta (`500'`), IoTeX (`304'`), Rootstock (`137'`) and Ethereum Classic (`61'`) derive on their own coin types (`apps/web/src/wallet/chains.ts`, `pathFor`). Filecoin (`461'`) is not an EVM-transaction chain and is not counted here. 63 chains in total use the `60'` template — the two non-EVM ones are Injective and Hyperliquid L1. (Corrected 2026-12-02, fix-audit-3 Lane D.) This shared derivation rule does not imply Bawa implements additional networks. Switching the derivation policy changes derived accounts; preserve the original policy and path for recovery. Selecting another EVM network changes runtime configuration, not the derivation policy or account.

**Bitcoin testnet4 deviation.** Bawa pins Core's default mainnet SegWit derivation, selected explicitly in `generate.js`, and applies it to testnet4: account `m/84'/0'/0'`, receiving path `m/84'/0'/0'/0/i`, `zpub` serialisation. This is not the BIP-44/SLIP-44 testnet convention. The standards-conformant testnet pair under BIP-84 and SLIP-0132 is `m/84'/1'/0'/0/i` with `vpub` (`0x045f1cf6`). A standard BIP-84 testnet wallet following the coin-type-`1'` path derives different keys and addresses from the same mnemonic, so it will not discover Bawa-path addresses or any associated funds. Bawa's ordinary wallets use the coin-`0'` path, not Core's testnet entry. Core's registry labels its embedded testnet derivation `zpub`; report that label faithfully and state the standard value separately — do not assert that Core's `zpub` label is an alias for `vpub` bytes. Verify Core's actual testnet export behaviour before relying on it.

Complete testnet rows (SLIP-0132, labelled testnet):

| Prefix | Version bytes | Standard | Account path |
|---|---|---|---|
| `vpub` | `0x045f1cf6` | BIP-84 testnet | `m/84'/1'` |
| `tpub` | `0x043587cf` | BIP-44 testnet | `m/44'/1'` |
| `upub` | `0x044a5262` | BIP-49 testnet | `m/49'/1'` |

For the full SLIP-0132 table (mainnet and testnet rows), see docs/01.

**Re-encoding a testnet address.** To re-encode a `bc1q…` P2WPKH address as `tb1q…`, keep witness version `0` and the identical 20-byte witness program. Change the Bech32 HRP from `bc` to `tb` and recompute the checksum. Worked example: Bawa's `m/84'/0'` index-0 address `bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd` has witness program `0c03e507f38033aca9ac5c32b32dce56051d097b`; re-encoded it is `tb1qpsp72plnsqe6e2dvtsetxtww2cz36ztmrqny67`. The standards `m/84'/1'` program encodes to `tb1qq8p994ak933c39d2jaj8n4sg598tnkhnyk5sg5` (encoding arithmetic verified exact; fixture-seed derivation not independently re-derived here). Changing an extended-key prefix re-encodes the same node; it does not move it onto another derivation path. With the same BIP-39 passphrase, a testnet wallet restricted to discovery under `m/84'/1'/…` derives a different account subtree and will not find Bawa's existing addresses or their spending keys there; those remain recoverable from the same seed using Bawa's `m/84'/0'/0'/…` path and testnet address encoding.

**TON naming.** Core 4.9.2 `registry.json` records symbol `GRAM`; SLIP-0044 records coin 607 as TON; Bawa uses TON. The registry entry is `ton`, coin ID 607.

**Chain IDs.** Sepolia's chain ID is `11155111`; the registry's Ethereum `chainId` value `1` is a mainnet reference value and must not be substituted for it. TRON has no chain/network-id field in the registry — that absence is not an ID of zero.

**Registry interpretation.** The registry's explorer URLs are mainnet defaults; use the guides' verified testnet endpoints (Web guide, Section E) for testnet work. The field reference warns that the chain ID "might not be always latest in registry. In transaction building current value has to be supplied each time." For registry-field interpretation and the addition procedure, see docs/12.

### Cost: free or paid, per chain

Which services are free and which are paid, and what to do when the free tier runs out, is not a derivation question, so it does not live in this chapter. It lives in [Free or Paid](../FREE-PAID-GUIDE.md): a decision table per chain and per service for the 33 payable chains, with the exact RPC endpoints, the history indexer and its limit, the paid route, and copy-pasteable setup. Two facts to carry from there: 31 of the 33 payable chains run on verified keyless history indexers, and the other two, BSC via NodeReal MegaNode and Base via the Ankr Advanced API, need a free key each. Five chains (opBNB, Metis, Fantom, Mode, Hemi) have no working history indexer at all, free or paid, and their history stays blocked.


Next: §14 states the decision order that keeps scheme and address choices from being confused.
## 14. Keep the scheme and address decisions separate

In this section you will learn the decision order that prevents cross-chain mistakes: chain and network first, then curve and HD scheme, then path and key material, then encoder and wallet parameters, then the address.

Decide in this order: chain and network → curve and HD scheme → path and permitted key material → address encoder and wallet parameters → address. Public-derivation boundary: a BIP-32 account xpub covers non-hardened descendants (`/0/i`) but cannot cross a hardened step. SLIP-0010 Ed25519 has no public-child derivation — do not apply it indiscriminately; Cardano uses a different extended-key construction. Shared curves do not mean shared addresses. TON needs wallet parameters as well as key material. ADA roles are not interchangeable: a Shelley base address incorporates payment plus stake credentials; `/2/0` is staking, not another payment branch.


Next: §15 turns the chapter's rules into diagnostics for the seven mismatches that actually occur.
## 15. Mismatch diagnostics

In this section you will learn to diagnose the seven mismatches that actually occur, prefix, zero balance, wrong network, TRON text in an EVM field, TON treated as an xpub tree, wrong Solana wallet variant, Cardano forced into a BIP-44 template, and the fix for each.

1. Prefix mismatch — the exporter and importer disagree on script type, network, or serialisation. Check the export metadata (purpose `84'`, coin `0'`, account `0'`, branch `0`, index `i`, mainnet); an xpub does not prove purpose `44'`. Fix by re-exporting the intended account (or a compatible wallet); never by editing prefix text.
2. Zero balance after restore — discovery is on another path, account, branch, index range, or network, not necessarily an empty wallet. Reproduce the previously used address first. BIP-44 discovery stops after 20 consecutive unused external addresses. Bawa's derive paths cover only account `0'`, external branch `0` — not change branch `1` or other accounts. Fix with a wallet supporting the original scheme, and scan the relevant branches and range.
3. EVM address on the wrong network — a familiar address on another ledger. Verify the path (`44'/60'/0'/0/i`) and the network/chain ID; the address alone does not select the ledger. Select the intended network for inspection.
4. TRON text in an EVM field — shared secp256k1 mistaken for a shared address format. TRON is Base58Check over `0x41` plus 20 bytes, not EVM hex. Derive for the intended supported chain.
5. TON treated as an xpub receive tree — Bitcoin's public-child model applied to TON contract addresses. The Wallet Core reference path `m/44'/607'/0'` is not a Bawa xpub profile. Check the contract version, subwallet ID, workchain, and network; distinguish raw `workchain:hash` from friendly Base64/Base64url; use Bawa's TON flow (the generation-only label is stale — TON has a full adapter: balance, history and send).
6. Solana restored with the wrong wallet variant — verify purpose `44'`, coin `501'`, account `a'`, and the complete path (`m/44'/501'/a'` versus `m/44'/501'/a'/0'`). Preserve every hardened marker. The Base58 32-byte Ed25519 public key does not encode its network.
7. Cardano forced into a BIP-44 template (derive-only in the app since 2026-11-26, CIP-1852 via Wallet Core 4.11.1; receive works, balance/history/send have no adapter), check `m/1852'/1815'/a'/0/i` (purpose `1852'`, coin `1815'`, account `a'`, receive role `0`, index `i`). Confirm the address type, staking credential, network ID, and Bech32 `addr`/`addr_test` serialisation. Byron restoration needs different rules.


Next: §16 lists the canonical source for every chain family in this chapter.
## 16. Canonical sources

In this section you will find one primary source per chain family, so any claim in this chapter can be checked against the document that defines it.

One primary source per chain family: Bitcoin, BIP-32/39/43/44/49/84/86 and SLIP-0010/0044/0132 (canonical <https://github.com/bitcoin/bips/blob/master/bip-XXXX.mediawiki> and <https://github.com/satoshilabs/slips/blob/master/slip-XXXX.md> forms); EVM, Ethereum JSON-RPC <https://ethereum.org/developers/docs/apis/json-rpc/> and ethers <https://docs.ethers.org/v6/>; TRON, the TRON developer documentation; TON, TEP-3 <https://github.com/ton-blockchain/TEPs/blob/master/text/0003-wallets.md>; Solana, the version-controlled docs sources in <https://github.com/solana-foundation/solana-com>; Cosmos, the Chain Registry <https://github.com/cosmos/chain-registry>; Cardano, CIP-1852 <https://cips.cardano.org/cip/CIP-1852>; Trust Wallet Core, the registry <https://github.com/trustwallet/wallet-core/blob/master/registry.json> and the developer documentation home <https://developer.trustwallet.com/> (do NOT link the Wallet Core Usage Guide deep links, they land on the marketing homepage); Bitcoin Core descriptors, <https://github.com/bitcoin/bitcoin/blob/master/doc/descriptors.md>; Esplora API reference, <https://github.com/Blockstream/esplora/blob/master/API.md>.

Regtest and signet appear in §3 as network encodings. The local-to-public testing sequence (local stage first, where a chain supports it) belongs in the Web and Android guides and in the repo testing taxonomy (docs/10) — not here.

Live services per chain: the RPC endpoints, history indexers and price sources the wallet actually calls are not listed in this chapter — they live where a reader of each topic looks: RPCs and the rate limits the app enforces on itself in docs/13, history indexers in docs/06, price sources in [ADR-0007](../adr/0007-price-feed-provider.md). One fact to carry from there: five chains have no working keyless history indexer and their history stays blocked, opBNB, Metis, Fantom, Mode and Hemi, so a chain guide that promises history on those chains is wrong until the owner approves a keyed indexer. BNB Smart Chain and Base are covered since 2026-12-04 via keyed indexers the owner provided (BSC via NodeReal MegaNode, Base via the Ankr Advanced API multichain), so history on those two chains is verified, not blocked.

Cross-reference note: docs/09 describes the BIP-84 testnet prefix `vpub` (not `tpub`) and the `m/84'/1'/0'` origin of EXTERNAL hardware signers following the standard testnet convention — not a Bawa-generated wallet (`m/84'/0'/0'`). Never mix the two origins.
