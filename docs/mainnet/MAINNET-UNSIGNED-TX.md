# Bawa — Offline unsigned native-asset transactions (T33)

## What this document is, and what you will be able to do after reading it

This document describes the offline unsigned-transaction builder,
`tools/mainnet-tx/unsigned-tx.mjs`. After reading it you will be able to
explain what the builder does and what it deliberately cannot do, list
the exact inputs each chain's builder requires and the validation rules
those inputs must pass, use the published test fixtures safely, run the
test suite, and explain why an unsigned artifact produced here is never
evidence that a payment would execute on-chain.

The builder exists so that transaction preparation — the work of turning
a payment intent into a correctly formed transaction template — can be
developed, reviewed and regression-tested without ever moving funds.
Everything it produces is unsigned, and it contains no path that could
broadcast, send, or otherwise change mainnet state.

## Purpose and safety boundary

`tools/mainnet-tx/unsigned-tx.mjs` builds **unsigned** native-asset
transactions for Bitcoin, Ethereum, TRON and TON from validated public
inputs, entirely offline. A *native asset* is the chain's own currency
(BTC, ETH, TRX, TON) — not a token contract balance. An *unsigned
transaction* is the complete transaction data with the signature fields
left empty: it says exactly what would be spent, to whom, and under
what conditions, but it authorises nothing until a separate signing step
(see `docs/mainnet/MAINNET-SIGNING.md`, the T35 local-signing module)
produces a signature over it.

The safety boundary is absolute, and every point below is enforced in
code, not just in prose:

- **Public inputs only.** The module never accepts a private key, a
  mnemonic, a seed phrase, a signature, or a signed envelope. Its
  input schemas are *closed* — they reject unknown fields, including
  any credential field. Passing a field named `privateKey` (or any
  other credential-shaped field) is a validation error, not a silent
  ignore.
- **No network access, no filesystem access, no clock or randomness
  reads, and no persistence.** The module uses Node's standard library
  only and adds no new dependencies. It cannot learn the current block
  height, the current fee market, or whether an input is still unspent;
  everything it needs must be supplied by the caller (see
  "Caller-supplied context" below).
- **No execution path.** The module contains **no send, broadcast,
  token-transfer, contract-call, allowance-approval, or signing
  execution path**. Those six operations exist only as stubs that
  always throw — see "Disabled operations" below.
- **Every artifact is unsigned and must never be broadcast by this
  module.** There is no broadcast function to call, so there is no
  broadcast function to call by mistake.
- **Nothing in this document authorises a send, a broadcast, or any
  mainnet state change.** M-35 execution remains a separate gate, and
  it is not authorised here. Do not claim transaction execution or
  end-to-end payment is verified on the basis of anything in this
  document.

If you are looking for the signing step, it lives in
`docs/mainnet/MAINNET-SIGNING.md` (T35). If you are looking for the
safety guards that gate all mainnet test work, they live in
`docs/mainnet/MAINNET-GUARDS.md` (T25). This document covers
construction only.

## Supported mainnets and formats

Each builder is a named export of `tools/mainnet-tx/unsigned-tx.mjs`.
All builders are synchronous and deterministic — the same valid input
always produces the same output — and each takes exactly one
closed-schema plain object as its argument. Invalid input throws an
`Error` before any output is produced; there are no partial results,
so a caller never receives a half-built artifact to mistake for a
valid one.

| Chain | Builder | Unsigned artifact it returns |
|---|---|---|
| Bitcoin mainnet, P2WPKH | `buildBtcP2wpkhUnsignedTx` | Raw unsigned transaction template (version 2, empty scriptSigs, no witness section), plus signing metadata |
| Ethereum mainnet, chain ID 1 | `buildEthLegacyUnsignedTx` (EIP-155, type 0), `buildEth1559UnsignedTx` (type 2) | RLP signing preimage (`0x`-prefixed hex); the type 2 preimage carries the `0x02` prefix |
| TRON mainnet, native TRX | `buildTronMainnetUnsignedTransfer` | Serialised `Transaction.raw` protobuf, the outer `Transaction` with only `raw_data`, and `txID` (SHA-256 of the raw data) |
| TON mainnet, Wallet V4 R2 | `buildTonV4R2UnsignedTransfer` | External-message BoC template (512-bit zero signature placeholder), a standalone signing-cell BoC, and the signing-cell hash |

A note on the vocabulary used in that table, for readers meeting it
for the first time: *P2WPKH* is Bitcoin's pay-to-witness-public-key-hash
address type — the segwit address format that starts `bc1q`. *RLP* is
Ethereum's Recursive Length Prefix encoding, the serialisation used for
transactions. *EIP-155* is the replay-protection scheme for legacy
(type 0) Ethereum transactions; *EIP-1559* (type 2) is the current
fee-market transaction type with a max fee and a priority fee. A *BoC*
is a TON Bag of Cells, the serialised cell structure TON uses for
messages. *Protobuf* is the binary serialisation TRON uses for its
transaction structures.

Base units are integers written as canonical decimal strings — `0` or
`[1-9][0-9]*`, with no signs, fractions, exponents or whitespace — and
parsed with `BigInt`. The base unit per chain is: satoshis (BTC), wei
(ETH), SUN (TRON), nanoTON (TON). A canonical decimal string is the
only accepted form: `100000000` is one BTC, `1000000000000000` is
0.001 ETH, and `"1e8"` or `" 100 "` are rejected rather than coerced.

## Caller-supplied context

Offline construction cannot verify live state. That is the central
limitation of this module, and it shapes every builder: **every builder
input is a caller assertion** — a claim the caller makes that the
builder can only check for format and internal consistency, never for
truth against the chain. If a caller assertion is wrong, the builder
will still produce a well-formed artifact, and the failure will only
surface later, at signing or at broadcast (which this module cannot
do). Read the per-chain list below before supplying inputs:

- **BTC:** UTXOs are caller assertions. A *UTXO* (unspent transaction
  output) is a previous payment output that has not yet been spent;
  it is the thing a Bitcoin transaction actually spends. Their
  existence, unspent status, ownership and values cannot be verified
  offline. All supplied UTXOs are consumed in caller order; there is
  no coin selection — the module does not choose which UTXOs to spend,
  it spends exactly the ones it is given, in the order given. The fee
  is an absolute value, not a feerate; it is never estimated from the
  unsigned byte length, so the caller must decide the fee itself.
- **ETH:** the nonce, the balance, base-fee adequacy and block capacity
  are not checked. The *nonce* is the sender account's transaction
  counter; the *base fee* is the per-gas price the network currently
  requires. The recipient is validated for format and EIP-55 checksum
  only; that cannot establish that it has no code (a contract address
  would still pass format validation).
- **TRON:** `refBlockId`, timestamps and expiry are format-validated
  synthetic inputs — in offline use they are fixtures, not live chain
  data. The recipient is validated for format and distinctness only;
  offline construction cannot prove recipient account state.
  `feeLimitSun` must be `"0"` (native transfers do not use it as a
  bandwidth-fee ceiling; zero does not imply fee-free execution).
  `ref_block_num` is intentionally absent from the raw data; it is
  derivable from `ref_block_bytes` at preparation time, so storing it
  would be redundant.
- **TON:** the sender must be a deployed Wallet V4 R2 address, the
  seqno current, and the expiry fresh. None of these can be proven
  offline; they remain caller assertions. TON has no broadcast-ready
  unsigned Wallet V4 R2 external message: the BoC is explicitly a
  template with a 512-bit zero signature placeholder, excluded from
  the signing hash. The *seqno* is the wallet contract's sequence
  number, TON's equivalent of a nonce.

## Validation

Validation runs before any output is produced, and it rejects rather
than repairs: a malformed input throws, it is never silently corrected.
Accessor (getter/setter) properties are rejected everywhere, because a
getter could return a different value on a second read than the one
validation saw.

### Bitcoin validation

- Mainnet BIP-173 Bech32 P2WPKH addresses only: 42 characters, `bc`
  prefix, witness version 0, 20-byte program. Mixed case is rejected
  (Bech32 addresses are case-sensitive in the checksum, so mixed case
  is always an error, never a style choice). `changeAddress` is
  validated whenever supplied.
- Each UTXO `txid` is 64 hex characters, `vout` is 0–4,294,967,295,
  duplicate outpoints and the null coinbase outpoint are rejected, and
  each `scriptPubKey` must be exactly `OP_0` plus a 20-byte push.
- Amounts are at most 2,100,000,000,000,000 satoshis (21 million BTC,
  the total supply cap).
- The dust floor is a fixed local 294 satoshis: the payment must be at
  least the floor, `0 ≤ fee ≤ maxFee`, and a remainder of 1–293
  satoshis is rejected rather than silently donated to miners; a
  remainder of at least 294 requires a `changeAddress`. *Dust* is an
  output so small it costs more to spend than it is worth; the floor
  exists so the builder never creates one by accident.

### Ethereum validation

- `chainId` must be exactly numeric `1` (Ethereum mainnet). Any other
  chain ID is rejected — there is no testnet mode in this module.
- `data` must be exactly `"0x"` (native transfer only), with an empty
  access list for type 2. No contract call can be smuggled in as data.
- `to` must carry the exact EIP-55 checksum (all-lowercase and
  all-uppercase forms are rejected — a checksummed address is the only
  accepted form, because the checksum is what catches a mistyped
  character).
- Bounds: value 0–2²⁵⁶−1, nonce 0–2⁶⁴−2, gas limit 21,000–16,777,216,
  `0 ≤ maxPriorityFee ≤ maxFee`, and `value + gasLimit × feeCap ≤
  2²⁵⁶−1` (the total cost must fit in a 256-bit unsigned integer, so
  the arithmetic can never overflow the field).

### TRON validation

- `T` Base58Check addresses decoding to 25 bytes with version byte 65
  and canonical re-encoding (an address that decodes but does not
  re-encode to itself is rejected — it is not a canonical address).
  Owner and recipient must differ.
- Amount is 1–2⁶³−1 SUN.
- `refBlockId` is 64 lowercase hex characters.
- Expiry must be after the timestamp and at most 24 hours later.

### TON validation

- Sender tag 81 (non-bounceable `UQ` address form), destination tag 17
  (`EQ`, bounceable) or 81, workchain 0, CRC16-XMODEM verified. The
  *tag* is the address-form marker in TON's user-friendly address
  encoding; the CRC is the checksum that catches transcription errors.
- Amount is a positive decimal string up to 2¹²⁰−1 nanoTON.
- `seqno` is 0–4,294,967,295; `validUntil` is 1–4,294,967,295 (Unix
  seconds, with no clock-derived default — the caller must supply an
  expiry explicitly, because the module never reads the clock).

## Disabled operations

These exports exist so any attempt to execute fails loudly at the call
site instead of silently doing nothing:

- `broadcastTransaction`, `sendTransaction`, `transferToken`,
  `callContract`, `approveAllowance`, `signTransaction`

Each synchronously throws an `Error` with the exact message
`Disabled operation: offline unsigned native transactions only.`
before inspecting its arguments. There are no aliases, no bypass
options and no returned promises. If your code calls one of these by
mistake, you get an immediate, unmistakable error — not a silent
no-op that you might mistake for success. That is the point: a stub
that throws is safer than a missing export, because a missing export
fails at import time in a way that is easy to work around, while a
throwing stub fails at the exact moment the forbidden operation is
attempted.

## Public fixtures

Only the published 15-word "ripple scissors…" test vector is used
(MAINNET-GUIDE §7). **Never fund these addresses: the mnemonic is
public and funding them is immediate loss.** Anyone who knows the
public test mnemonic can spend anything sent to these addresses, so
any funds sent there are gone the moment they arrive.

| Chain | Fixture sender | Fixture recipient |
|---|---|---|
| BTC | `bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd` | `bc1qm7td3gmpsddct487a54wqylml0t8q6np64k8za` |
| ETH | `0xA3Dcd899C0f3832DFDFed9479a9d828c6A4EB2A7` | `0xD6c3112a8Db4991a7359018F15e501dfEE316d59` |
| TRX | `TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c` | `TWuKAx5ibV2fa65UL4Rg4W4hke3LdE2G8B` |
| TON | `UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn` (V4 R2, wallet ID 698983191) | bounceable form of the same account |

Golden vectors for these fixtures are frozen in
`tests/mainnet-unsigned-tx.test.mjs` and were verified first-hand with
independent decoders (bech32, RLP, protobuf, BoC/CRC32C); evidence was
in the T33 lane (`evidence/verify-01.txt`) — lane evidence that was
never committed to the repo; the in-repo evidence is
`tests/mainnet-unsigned-tx.test.mjs`, where the golden vectors are
frozen. (Note 2026-12-02, fix-audit-3 Lane F, audit-redo finding
1G-F20.) A *golden vector* is a fixed input/output pair recorded in
the test: if the builder's output ever changes for that input, the
test fails, which is how regressions in the construction logic are
caught.

## Tests, gates and secret scan

Run the suite with Node 22:

```
node --test tests/mainnet-unsigned-tx.test.mjs
```

It is wired into `scripts/quality-gates.mjs` (`phase9-tests`), so the
full gates run it. It covers golden vectors, per-chain validation
negatives (malformed inputs that must be rejected), disabled-operation
assertions (the stubs must throw), independent fixture-address checks,
static no-execution scans of the module source, and an offline check
that runs the builders in a fresh process with network APIs trapped
(proving the builders really do no network access, rather than merely
claiming not to). No test uses a real private key, mnemonic or seed:
only invalid secret sentinels and the public fixtures above.

`scripts/secret-scan.mjs` covers the new files. No secret material may
appear anywhere in this module, its tests or this document. If you add
a test, use the public fixtures or an invalid sentinel — never a real
credential, and never a credential-shaped value that could be mistaken
for one.

## Where to go next

- To sign an unsigned artifact produced here, read
  `docs/mainnet/MAINNET-SIGNING.md` (T35 local signing, with its
  11-check preflight).
- To understand the guards that gate every mainnet test operation,
  read `docs/mainnet/MAINNET-GUARDS.md` (T25).
- For the full mainnet procedure, including the rehearsal steps and
  the safety rules in their operational context, read
  `docs/mainnet/MAINNET-GUIDE.md`.
