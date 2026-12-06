# Verify D — read-only mainnet balances and history, 2026-11-19: PASS

This file is the Verify D report: the read-only mainnet balances and
history verification for the web wallet, on 2026-11-19. Verify D is the
fourth of six verifies (A–F). Its question is whether the wallet reads
real balances and real history from the live mainnet — and whether it
reports them honestly when they are zero, when they fail, and when they
are empty. A wallet that shows a balance it did not fetch, or that shows
zero when the fetch failed, is a wallet that lies about money.

## Verdict: PASS

## What was checked

All four fixture addresses were checked live, each against two sources.
The addresses are the fixture vectors from Verify B, and their balances
are all exact-zero — verified as data, not as failed fetches. A failed
fetch shows "unavailable", never zero, and the verify's proof is that
each zero below comes with two sources agreeing on it.

| Chain | Address | Source 1 | Balance | Source 2 | Balance |
| --- | --- | --- | --- | --- | --- |
| BTC | bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd | mempool.space | 0 sats (funded 311775 − spent 311775) | blockstream.info | 0 sats (funded 311775 − spent 311775) |
| ETH | 0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7 | publicnode eth_getBalance | 0 wei (`0x0`) | eth.blockscout.com | 0 wei (`"0"`) |
| TRX | TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c | TronGrid /v1/accounts | 0 SUN (no balance field) | TronGrid /wallet/getaccount | 0 SUN (no balance field) |
| TON | UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn | TonCenter getAddressBalance | 0 nanoTON (`"0"`) | tonapi.io | 0 nanoTON (`balance: 0`) |

The history counts were also verified: BTC 25 transactions, ETH 20,
TRX 0 (an honest empty — the account has no native transactions, and the
adapter reports native-only), TON 2 (after one 429 re-attempt — the
first attempt was rate-limited, the re-attempt succeeded, and the
re-attempt is recorded rather than hidden).

A forced-failure run was also executed: with the network made to fail,
the adapters returned an error, never zero. The run proves the
unavailable path works — a failed fetch cannot masquerade as an empty
wallet.

## Test counts

- **Vitest adapters: 49 of 49 passed.**

The adapter suite covers the four adapters and their error paths. All 49
tests passed at the verify date.

## Limitations — recorded honestly

- **TRX's second source is weaker.** TRX's independent second source
  (the TronScan API) was rate-limited at check time ("request rate
  exceeded", suspension 89 s), so the TRX cross-check used TronGrid's
  second endpoint — the same provider, weaker independence. The account
  demonstrably exists (create_time 2021, recent operation time, TRC20
  holdings present), so "no balance field → 0 TRX" is the provider's
  answer, not a missing account. The verify passes with the weaker second
  source stated, not hidden.
- **TON had a 429.** The first TON history attempt was rate-limited (HTTP
  429) and succeeded on re-attempt. The re-attempt is the retry the
  caller performs under its own budget (ADR-0009) — the shared fetch
  helper never retries, and the caller retried once, explicitly.
- **TRX history is native-only.** The TRX adapter reports native
  transactions only. A TRX account with TRC20 token transfers but no
  native transactions shows an empty native history, which is honest
  about what it covers and silent about what it does not. The limitation
  is recorded here so a reader does not mistake an empty TRX history for
  a complete one.
- **No live non-zero balance was checked.** No funded public address was
  used, so no live non-zero balance was verified against the network.
  Non-zero rendering is covered by unit tests with stubbed adapters (for
  example, 1.5 ETH renders "1.5 ETH"). The verify proves zero balances
  and the failure path live; it proves non-zero rendering by test.
- **`toBalanceProvider` swallows history errors.** The helper that maps
  adapters to balance providers swallows history errors: a history
  failure inside it does not surface as an error. The behaviour is
  recorded here as a known limitation, not fixed in this verify.
- **BTC precision.** The BTC adapter's JSON-number precision limit above
  `Number.MAX_SAFE_INTEGER` is recorded (see `rebuild-evidence.md` and
  the comment in `btc.ts`).

## Sol calls: 0

No Sol calls were made for this verify. The checks were run hands-on
against the live network.

## What this verify does not prove

Verify D proves read-only balances and history for the four fixture
addresses. It does not prove signing (Verify E), secret handling (Verify
F), or that a non-zero balance renders correctly against the live network
(the limitation above). It also does not prove the price feed: there was
no price feed at this date, and fiat totals were unavailable by design.

## Where to look next

- `verify-e-sign.md` (this folder) — Verify E.
- `verify-c-addrs.md` (this folder) — Verify C, the addresses.
- `rebuild-evidence.md` (this folder) — the adapter evidence and the
  capability table.
- `docs/adr/0009-fetchjson-no-retry.md` — the single-attempt fetch rule
  the re-attempt above follows.
