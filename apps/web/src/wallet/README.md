# `src/wallet` — wallet core logic

This directory holds the wallet's core logic: the chain registry, the
vault, key derivation, signing, balances, history, prices, payment pages,
and swaps. It is the part of the web wallet that knows about blockchains.
The screens in `src/screens/` render what this directory computes; the
adapters in `src/wallet/adapters/` fetch what this directory asks for.

## Contents

- [Scope and size](#scope-and-size)
- [Key files](#key-files)
- [The chain registry](#the-chain-registry)
- [Derivation and the vault](#derivation-and-the-vault)
- [Sending and simulation](#sending-and-simulation)
- [Payment pages](#payment-pages)
- [Prices](#prices)
- [Boundaries](#boundaries)
- [Where to look next](#where-to-look-next)

## Scope and size

Verified first-hand against the code at main `4717f986`
(2026-12-16, iteration 33): this directory holds **218 files** in total
(recursive, including tests). The count grows as adapters, payment-page
code and tests land; recount before quoting it. The
directory is the largest in the web wallet, and its size is the reason
this file exists: a reader needs a map before they can work in it.

## Key files

| File | What it does |
| --- | --- |
| `chains.ts` | The chain registry: 95 chains, their metadata, derivation paths, RPC endpoints, history indexers, and capability tables. The source of truth for what the wallet supports. |
| `chains-expanded.ts` | The 73 chains beyond the core set, in the same registry shape as `chains.ts`. Together with the core set they make 95. |
| `tokens.ts` | The 23 default tokens, with their metadata, logos, and verification sources. |
| `vault.ts` | The encrypted vault: PBKDF2 with 600,000 iterations, AES-256-GCM. Holds the seed phrase while unlocked, drops it on lock. |
| `core.ts` | Key derivation: `deriveAddresses`, `deriveAddressesAt`, and `deriveFromXpub`. The per-chain pubkey rules live here (Bitcoin 33-byte compressed, Ethereum and Tron 65-byte uncompressed, TON Ed25519). |
| `send.ts` | Offline signing for the 69 signing chains (`SIGNING_CHAINS`), plus `broadcastSigned` (EVM only — non-EVM broadcast throws) and `markBroadcastUnknown`. |
| `chains.test.ts` | Pins the capability lists: 94 chains for balance, 34 for history, 3 for fee-quote, 4 for unsigned-plan and local-sign. |
| `prices.ts` | The price feed: CoinGecko by default, with the fallbacks from ADR-0007, and the 10-minute freshness rule. |
| `passphrase.ts` | The BIP-39 passphrase session handling: the passphrase-used flag and the session passphrase. |
| `format.ts` | Money and amount formatting: exact decimal handling, never floating-point. |
| `qr-scanner.tsx` | The standalone QR scanner component (decode path verified; wired into Send via `/send?scan=1`). |
| `payment-pages.ts` (and related files) | The merchant payment pages: 33 payable chains, detection, confirmation, and the payer flow. |
| `tracker.ts` | The payment detection and confirmation tracking for payment pages. |

## The chain registry

`chains.ts` is the wallet's source of truth for per-chain facts. Each of
the 95 chains has one entry with its display name, CAIP-2/CAIP-19
identifiers, derivation path builder, RPC endpoints, history indexer, and
capability table with its evidence. A path or profile change alters
recovered addresses, so the derivation paths and recovery profiles are
pinned: changing one is a deliberate, reviewed act, not a casual edit.

The capability counts, pinned by `chains.test.ts`, are:

- **Balance: 94 chains.** Every chain except Cardano, which
 stays balance-blocked for the reason in
 `docs/BALANCE-PROVIDERS.md`.
- **History: 34 chains.** Bitcoin, Ethereum, Tron, Toncoin, Solana, BSC,
 Polygon, Arbitrum, Optimism, Base, Avalanche, Litecoin, Dogecoin,
 Gnosis, Celo, Linea, Mantle, Scroll, Aurora, Manta, Ronin, Fuse,
 Velas, Syscoin, Songbird, PulseChain, Ethereum Classic, Flare,
 ZetaChain, Aptos, Starknet, Arc, Sui and Provenance. Five EVM chains
 stay blocked with an attempted-but-unwired indexer (opBNB, Metis,
 Fantom, Mode, Hemi); 61 chains in total are history-blocked.
- **Fee-quote: 3 chains** — Bitcoin, Ethereum, Tron. TON's fee-quote
 stays blocked: it needs the unsigned message, and no fee is invented.
- **Unsigned-plan and local-sign: 4 chains** — Bitcoin, Ethereum, Tron,
 Toncoin.
- **Post-sign-verify: 3 chains** — Bitcoin, Ethereum, Tron. TON's stays
 blocked: the BOC is not re-parsed.

To add a chain, add its entry to the registry and its id to
`SUPPORTED_CHAINS`, following the instructions in the header comment of
`chains.ts`. Generated facts live in `GENERATED_CHAIN_FACTS`; EVM chains
share `evmChainFacts`.

## Derivation and the vault

The seed phrase is the wallet. Everything else derives from it. `core.ts`
derives addresses from a mnemonic (or from an xpub, for watch-only
wallets) using Wallet Core 4.11.1, pinned exactly by ADR-0001. The
per-chain pubkey rule is the detail that has caused real bugs and is
worth stating plainly: Bitcoin keys are used 33-byte compressed,
Ethereum and Tron keys 65-byte uncompressed, TON keys as Ed25519. Forcing
the wrong form aborts the WASM module — the raw-WASM tests in
`core.test.ts` prove both directions of the failure.

The vault (`vault.ts`) encrypts the seed phrase with PBKDF2 (600,000
iterations) and AES-256-GCM, and stores only the encrypted envelope in
localStorage under `bawa-vault`. While unlocked, the phrase lives in the
vault module's closure; it is cleared on unmount, on error paths, on lock,
and immediately after vault creation. An optional BIP-39 passphrase is
supported: it is held in a module variable for the session, cleared on
lock, and a flag (`bawa-vault-passphrase-used`) records only whether a
passphrase is in use.

## Sending and simulation

`send.ts` builds and signs transactions offline for the 69 signing
chains (65 EVM-transaction chains plus Bitcoin, Tron, Toncoin and
Solana), and verifies the signed result before anything is broadcast. EVM broadcast happens through `broadcastSigned`, behind the
user's explicit Send tap, on mainnet only. Non-EVM broadcast throws: the
wallet signs offline and stops, and the screens say so.

Pre-send simulation (G-02) runs before signing and shows the expected
outcome. It is verified for 17 of 22 curated chains (16 EVM + Solana;
BTC, Tron, Toncoin, Litecoin and Dogecoin have no simulation leg in V1 — see
DECISIONS §83). A simulation that
cannot run reports itself as unavailable; it never shows a simulated
success it did not compute.

## Payment pages

The payment pages let a merchant accept payment in crypto: the merchant
creates a payment link, the payer opens it, pays the stated amount to the
stated address, and the page detects the payment and confirms it. 33
chains are payable. Detection, confirmation, and the payer flow are
verified for the payable set, including the Aptos and Starknet additions
(2026-12-04) and the BSC and Base additions via their keyed indexers
(NodeReal for BSC, Ankr for Base). The confirmation rules the pages apply
are the engine's confirmation policy for Tron and TON (see
`src/engine/confirmation-policy.md`).

## Prices

Live fiat prices come from the feed decided in ADR-0007: CoinGecko by
default, with CoinLore, DexScreener, TonAPI, DefiLlama (preferred over
Coinbase), and Coinbase as fallbacks,
keyless, with a 10-minute freshness rule and "Powered by CoinGecko"
attribution. When no provider can price a token, the wallet shows no fiat
value for it and says the total is unavailable. It never invents a price.

## Boundaries

Two boundaries govern this directory, and both are load-bearing:

- **Adapters never receive secrets.** The adapters in `adapters/` take
 public addresses only. They never see a seed, mnemonic, private key, or
 xpub. The rule is stated in the adapter types and enforced by the
 code: the only fetch call site in the adapters takes an address, and
 the secret grep (see)
 is part of the verification record.
- **The vault never leaves this directory's contract.** Screens ask the
 wallet context for balances, history, and signing; they never touch the
 vault module directly, and they never hold a mnemonic or private key in
 component state beyond the create and import flows' write-down and
 confirmation steps, where the phrase is cleared on unmount and on
 error.

## Where to look next

- `adapters/README.md` — the chain adapters: 19 adapter modules plus
 `index.ts` and `types.ts`, what each one fetches, and the five EVM
 chains still blocked for history (61 chains in total are
 history-blocked).
- `../engine/confirmation-policy.md` — how Tron and TON transactions
 are confirmed.
- `../README.md` (apps/web) — the web starter guide.
- `docs/adr/0001-wallet-core-pin.md` — the Wallet Core pin (web/tools 4.11.1, Android AAR 4.8.4).
- `docs/adr/0007-price-feed-provider.md` — the price feed.
- `docs/adr/0009-fetchjson-no-retry.md` — the single-attempt fetch rule.
