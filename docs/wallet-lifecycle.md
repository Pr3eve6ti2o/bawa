# Wallet lifecycle — unlock, sign, broadcast, refresh

> **Scope:** this is the integration guide for the web wallet's lifecycle. It states the order of operations and what each step does and does not do. It is a map, not a second implementation: the code in `apps/web/src/` is authoritative where the two disagree, and a disagreement is a bug in this document.
>
> **What you will be able to do after reading this page:** list the eight lifecycle steps in order, say what each step does and which file does it, and name the three things the lifecycle deliberately does not provide.
>
> **Terms used here.** The *vault* is the encrypted envelope holding the recovery phrase. *Derivation* is computing addresses from the phrase along a standard path. *Broadcast* is submitting a signed transaction to the network. *Refresh* is re-reading balances and history from providers. *EVM* means Ethereum-compatible chains.

## Contents

- [The lifecycle, in order](#the-lifecycle-in-order)
- [Storage and secrecy, in one place](#storage-and-secrecy-in-one-place)
- [What does not exist yet](#what-does-not-exist-yet)
- [Related documents](#related-documents)

## The lifecycle, in order

```
create / restore vault → unlock → derive addresses → refresh balances/history
→ review → sign (local, offline) → broadcast (EVM only) → explicit refresh
```

Read the chain left to right: each step depends on the one before it, and no step is skipped. A send that has not been reviewed has not been signed; a signature that has not been reviewed has not been broadcast; a broadcast whose outcome is unknown is never assumed to have succeeded.

1. **Create or restore.** A vault is created from a fresh 24-word phrase (`screens/create-wallet.tsx`) or restored from a 12- or 24-word phrase (`screens/import-wallet.tsx`). The phrase lives in the screen's local state only until it is validated and derived, then the input is cleared immediately and on unmount. It is never stored in plain text, logged, or passed to the watch-only path. The vault stores it only in encrypted form. The clearing matters: the phrase is the most sensitive value in the whole lifecycle, and its lifetime in memory is measured in seconds, not in the session.
2. **Unlock.** `unlock(password, passphrase = '')` (`vault.ts:675`) decrypts the vault envelope (PBKDF2 600,000 / AES-GCM-256, `apps/web/src/wallet/vault.ts`) and derives the vault addresses for the selected account and index. Unlocking never re-derives with a stale selection: the caller passes the selection explicitly. A wrong password fails closed; decryption cannot distinguish a bad password from corruption, and the wallet says so instead of guessing. PBKDF2 with 600,000 iterations is the work factor that makes brute-forcing the password expensive; AES-GCM-256 is the authenticated encryption that detects tampering.
3. **Derive addresses.** Vault addresses are public derived addresses for the selected vault account (default account 0, index 0). TON has one address per wallet (fully hardened path `m/44'/607'/0'`). Watch-only xpubs are a separate, explicitly labelled account type and can never be upgraded into signing keys. That last rule is a safety boundary: a watch-only import is an address to look at, and no code path may turn it into a key that can spend.
4. **Refresh balances and history.** `refreshBalances()` and `refreshHistory()` read public addresses through the chain adapters (`apps/web/src/wallet/adapters/`). They run in the background after unlock, so the wallet shows immediately. A failed background refresh leaves the per-chain error/unavailable state (or the previous state); the gated Retry buttons re-run it (dashboard: one list-level Retry when at least one balance failed, never per-row; history: only when a failed chain has an address to refetch). Refresh is explicit: there is no automatic recovery, no silent retry in the transport (ADR-0009), and a failed fetch is never reported as zero. See [`docs/runbooks/refresh-failure.md`](runbooks/refresh-failure.md) for the failure states.
5. **Review.** A send is reviewed before anything is signed (`screens/send.tsx`, `screens/send-review.tsx`). Review, unlock/sign and broadcast are distinct stages. The review screen is where the user sees exactly what they are about to sign, amount, recipient, fee, and the signing step cannot start until the review is confirmed.
6. **Sign (local, offline).** Signing happens locally through the engine boundary (`apps/web/src/engine/boundary.ts`) and the wallet core (`apps/web/src/wallet/core.ts`, `send.ts`). Callers receive signatures, never key bytes. Signing never touches the network. That is the point of the boundary: the key never leaves the engine, and no caller, including a compromised screen, can ask for the key itself, only for a signature over a specific transaction.
7. **Broadcast — ENABLED for EVM only.** EVM broadcast is enabled via the single Send tap (owner order 2026-11-29; first live mainnet send tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250). No send has run on any non-EVM network. (Devnet TON test sends ran on the separate `panel-rebuild/devnet-temp` branch. The cited file is the programme record (removed 2026-12-14) at the repo root, not under `docs/` (correction 2026-12-01, Phase 6 Lane 6C — the Phase 4 note saying it did not exist was wrong: the file exists at the root, only the `docs/` path was dead).) A pending broadcast is never auto-resubmitted: if a broadcast outcome is unknown, it stays unknown (`markBroadcastUnknown`). Auto-resubmission would risk sending twice — the wallet would rather report "unknown" than move funds twice.
8. **Explicit history refresh.** After any send attempt, history is re-read explicitly. There is no background poller that would turn an unknown broadcast into a presumed success. The refresh after a send is how the wallet learns whether the transaction actually landed; until that refresh answers, the outcome stays unknown.

## Storage and secrecy, in one place

- `localStorage` holds the encrypted vault envelope and public watch-only data (xpubs and labels) only — never secrets. The mnemonic never enters wallet state.
- The mnemonic is transient in a module closure during vault operations and is cleared afterwards. Deletion from JavaScript memory is not guaranteed erasure; the wallet documents that limit where it matters instead of claiming otherwise.
- Auto-lock (OFF by default; a toggle plus a duration — Immediately / 1 minute / 5 minutes / 15 minutes / 1 hour / 1 day) clears in-memory vault access and vault-derived addresses when enabled. Locking is not a security boundary for public xpubs, which remain in state and storage. Public keys are public: locking hides them from the screen for privacy, but it does not, and need not, erase them, because they cannot spend.

## What does not exist yet

- No automatic recovery: there is no backup store for the vault envelope beyond what the vault module provides, and no whole-profile recovery. The web recovery rehearsal has been executed 8/8. The 24 words on paper are still the recovery path; there is no other one.
- Prices are live (CoinGecko first, with CoinLore, Coinbase, DexScreener and TonAPI fallbacks; a chain no source prices shows unavailable, never a guessed price). Balances are native amounts; no fiat value is ever invented. A price the wallet cannot obtain is shown as unavailable — a guessed price would misstate the user's wealth.
- No background transaction monitor. History is read when the user (or the unlock flow) asks for it. There is no poller watching for incoming payments in the background.

## Related documents

- `CONSTRAINTS.md` — the quality bar this lifecycle is held to.
- `docs/adr/0009-fetchjson-no-retry.md` — why the transport never retries.
- `docs/runbooks/refresh-failure.md` — what each refresh failure state means.
- `docs/adr/0001-wallet-core-pin.md` — the engine pin the lifecycle runs on.

## Next step

For the custody guarantees behind the vault steps, see [custody](custody.md). For what each refresh failure state means, see [the refresh-failure runbook](runbooks/refresh-failure.md). For the send flow itself, see [send flow](SEND-FLOW.md).
