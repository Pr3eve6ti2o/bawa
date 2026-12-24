# CORE-174 — certificate pinning: capture + rotation plan

State: wiring live (`CertPins` + `HouseHttp`), pin set empty.
No pin is ever written from memory or copied from a blog post:
a wrong pin is a hard TLS failure for every install until an
app update ships.

## Capturing a host's pins (on the VM, per host)

```sh
echo | openssl s_client -connect HOST:443 -servername HOST 2>/dev/null \
  | openssl x509 -pubkey -noout \
  | openssl pkey -pubin -outform der \
  | openssl dgst -sha256 -binary | base64
# -> the live pin is "sha256/<that base64>"
```

Repeat against the chain (`-showcerts`) to also pin the
issuing intermediate as the backup pin — the backup must be a
*different key* than the leaf, or leaf rotation bricks the app.
Verify each capture twice, on different days/networks, before
adding it to `CertPins.PINS` with `reviewByMillis` = capture
date + 90 days.

## Candidate hosts (stable, first-party-critical)

Capture first, in this order, only if the leaf/intermediate
identity is stable across both captures:

1. The default EVM RPC hosts in `chains/Chain.kt` that are not
   user-overridden (a user override host is never pinned).
2. Blockscout instance hosts used by `HistoryService`.

## Excluded (recorded in `CertPins.EXCLUDED`)

CDN-fronted or rotation-prone hosts (LI.FI, DexScreener,
GeckoTerminal, GitHub raw, Binance, GoPlus, FX), broadcast
paths where a pin failure would strand a signed transaction
(mempool.space), and every user-configured endpoint.

## Rotation

- `reviewByMillis` expiry drops the entry automatically
  (fail-open to normal TLS validation — never a brick).
- Before expiry: re-capture; if the leaf changed but the
  pinned intermediate still verifies, update the leaf pin and
  extend review. Ship the new pin set in a normal release
  *before* the old review date.
- If a host rotates to an unpinned intermediate, pinning for
  it lapses at review; re-capture from scratch (two captures)
  before re-adding. Never hot-fix a pin from a single capture.

## Capture evidence

### Capture 1 — 11 Dec 2026 (single network, via CONNECT proxy)

Method: `openssl s_client -proxy <egress> -connect HOST:443
-servername HOST -showcerts`; SPKI pin per certificate =
`sha256/base64(sha256(DER SubjectPublicKeyInfo))`. The
chains presented real public issuers (Google Trust
Services, Let's Encrypt), i.e. the proxy tunnelled TLS
rather than re-signing it.

`mainnet.base.org` (Base default RPC):
- leaf `CN=base.org`, issuer GTS WE1,
  19 Nov 2026 – 17 Feb 2027:
  `sha256/eFCs5Q7Jfln2toplYY0hRtvtCCZuSMHMYUQxUrjAOp0=`
- intermediate GTS WE1, issuer GTS Root R4,
  13 Dec 2023 – 20 Feb 2029:
  `sha256/kIdp6NNEd8wsugYyyIYFsi1ylMCED3hZbSR8ZFsa/A4=`

`arb1.arbitrum.io` (Arbitrum default RPC):
- leaf `CN=arbitrum.io`, issuer Let's Encrypt YE1,
  29 Oct 2026 – 27 Jan 2027:
  `sha256/drE8NTpYza4X8HpGmaWrl6Hr520fpHorI1demI557cQ=`
- intermediate Let's Encrypt YE1, issuer ISRG Root YE,
  3 Sep 2025 – 2 Sep 2028:
  `sha256/brzvtCELCIZUo4sD/qPX0ccRtPsd3DY6RfmxpOU9oB4=`

Blockscout hosts (`eth.blockscout.com`,
`base.blockscout.com`): capture timed out — no evidence,
no pins.

Status: NOT populated into `CertPins.PINS`. The procedure
above requires a second capture on a different
day/network before adding; one capture is evidence, not
a pin. On a matching second capture, add both hosts with
leaf + intermediate pins and `reviewByMillis` =
second-capture date + 90 days. Client wiring is complete:
every house client (RpcClient, NonEvmHttp, LifiClient,
KyberClient, GoPlusScreen, NftService, AlertPriceFetcher,
HistoryService, PriceService, MarketService,
TokenSecurityService, FxRateService) builds through
`HouseHttp`, so populating `PINS` is then a data change.
Pinned-RPC failure safety: RpcClient failover moves to
the chain's next (unpinned) endpoint; a pin mismatch can
never strand a broadcast on its own.
