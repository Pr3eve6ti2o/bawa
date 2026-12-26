# Decode before sign, per family (B25)

The builder rule: a wallet signs only what its review screen
can decode and show. Each family below names the fields that
must be decoded and checked before signing, and the shapes
the signer refuses outright. The Android signer
(`apps/android/.../nonevm/NonEvmSigner.kt`) enforces the
refusals at its entry points; a new family joins this table
before its signing path ships.

| Family | Decode and show before signing | Refuse |
| --- | --- | --- |
| Tron | owner, recipient, amount, reference block, expiration | contract calls through the transfer entry point (a `fee_limit` shape needs its own review), non-positive amounts, missing reference block |
| XRP | account, destination, amount, fee, sequence, destination tag, LastLedgerSequence | tag outside uint32, unbounded fee, missing LastLedgerSequence (the payment must expire) |
| Cosmos | chain id, denom, sender, recipient, amount, fee, gas, account number, sequence, memo | anything beyond one bank MsgSend through this signer: authz grants, feegrant allowances and ADR-036 sign-docs are separate reviewed shapes; empty chain/denom/fee fields |
| Cardano | inputs, outputs, change, fee, validity interval | outputs the review cannot attribute, missing change back to the wallet |
| Sui | coin objects, recipient, amount, gas budget and price | gas budget above the reviewed cap, coin objects not owned by the sender |
| Aptos | sender, recipient, amount, gas unit price and max gas, sequence, expiration | entry functions beyond the reviewed transfer shape |
| NEAR | signer, receiver, deposit, nonce, block hash | AddKey/full-access-key actions through the transfer signer, malformed block hash |
| LTC / DOGE (UTXO) | every input (txid, index, value), recipient, amount, change, fee and fee rate | non-positive inputs or amounts, amount plus fee above the spendable inputs, unconfirmed incoming outputs |

General checks for every family: the decoded recipient and
amount match the review screen exactly, the fee is bounded
and shown in the chain's own unit, the transaction carries
an expiry where the family supports one, and unknown or
undecodable operations stop the flow instead of reaching a
signing sheet.
