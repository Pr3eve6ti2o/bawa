# Wallet reference map — Bawa panel rebuild

## What this document is, and what you will be able to do after reading it

This document is the reference map for the Bawa panel rebuild (lane
`fix-vault`, worktree `panel-rebuild/fix-vault`, off
`feature/ai-wallet-builder` at `0759a81`). It transcribes the verified
facts from the research report (`panel-rebuild/research`, commit
`57a6d37`, `RESEARCH-REPORT.md`), whose URLs and file paths were
verified first-hand 2026-11-18, and it adds only repo-verified facts
from this worktree (marked "repo-verified"). After reading it you will
be able to list the pinned upstream commits and their licences, state
the wallet-core API sequence, read the per-chain derivation table,
explain the mainnet network identity and provider choices, state the
vault parameters, apply the lane's acceptance rules, and find the
reference files for each upstream project.

Agent rule (report §1.6): an unresolved API or missing network
integration means "unsupported", not permission to invent an
implementation. If the reference does not say how to do something, the
answer is that it is unsupported — not a plausible-looking
implementation written from guesswork. Never copy test mnemonics,
private keys or recipient addresses from upstream tests. Never copy
OneKey code without clearing the O-SSL licence gate (below).

## Pinned upstream commits

A *pin* is a specific commit (or branch) that the research verified
first-hand. Upstream repositories move; a pin is what makes a
reference reproducible. Where a commit is named, use that commit; where
a branch is named, the branch is the pin and the reference may have
moved since.

| Repo | Commit / branch | Licence (verified) | Role |
|---|---|---|---|
| Trust Wallet Core — https://github.com/trustwallet/wallet-core | master `7a21615` (verified 2026-11-18); **code pinned to npm 4.9.3**, not master | Apache-2.0 | Sole seed / HD / address / signing engine (WASM) for all four chains |
| BlueWallet — https://github.com/BlueWallet/BlueWallet | master `172c6768` | MIT | Production send/receive/QR workflow reference (Bitcoin only) |
| OneKey — https://github.com/OneKeyHQ/app-monorepo | branch **`x`**, commit `cd6c613` | **O-SSL (OneKey Standard Source License), NOT MIT/Apache** — GitHub reports NOASSERTION | Architecture reference ONLY (vault/keyring/service layering, secret-envelope design, ServiceSend ambiguous-broadcast rule). Read `LICENSE.md` and confirm permitted reuse before copying any OneKey code. Default: study/reference, do not copy. |
| MetaMask/core — https://github.com/MetaMask/core | main `1f153d4` | MIT | Vault/keyring architecture companion (`packages/keyring-controller/KeyringController.ts`, `packages/key-tree/`, `packages/cryptography/`); unlock/lock lifecycle; signing routed through a keyring boundary, never through UI components |
| bitcoinjs-lib / bip32 | tagged releases (README: master is dev) | MIT | Fallback only (BTC): `bip32` + `bitcoinjs-lib` `payments`/`Psbt` |
| ethers.js | tagged releases | MIT | Fallback only (ETH): `HDNodeWallet.fromPhrase()` |
| viem — https://github.com/wevm/viem | — | MIT per README (GitHub shows NOASSERTION: `LICENSE` is a symlink — read the file content) | ETH network ops: `createPublicClient({ chain: mainnet, transport: http() })` — balances, nonce, gas, broadcast |
| @ton/ton — https://github.com/ton-org/ton | — | MIT | TON network ops: `TonClient` vs TonCenter mainnet `https://toncenter.com/api/v2/jsonRPC`; `WalletContractV4` |
| @ton/crypto (npm v3.3.0) | — | MIT (npm) | TON fallback: `mnemonicToPrivateKey`, `mnemonicToHDSeed`, `deriveEd25519Path` (SLIP-10). **GitHub URL `ton-org/crypto` returns 404 — do not cite it.** Resolve the source repo from npm metadata before vendoring. |
| tronweb — https://github.com/tronprotocol/tronweb | 6.x TS rewrite | **MIT** (GitHub metadata + README; an earlier claim of LGPL-3.0 is wrong) | TRX network ops + fallback signing: `TronWeb.fromMnemonic()`, `TronWeb.address.fromPrivateKey()`, `trx.sign()`; RPC `https://api.trongrid.io` |

Two licence notes need emphasis, because getting them wrong has
consequences. OneKey is **not** MIT or Apache: it is O-SSL, and GitHub
reports NOASSERTION for its licence, which means GitHub could not
determine a standard licence from the repository. The default for
OneKey is study and reference only — do not copy its code without
reading `LICENSE.md` and confirming permitted reuse first. The tronweb
licence was previously recorded as LGPL-3.0; that claim is wrong, and
the corrected licence is MIT (GitHub metadata + README). The viem
licence is MIT per its README, but GitHub shows NOASSERTION because
its `LICENSE` file is a symlink — read the file content rather than
trusting the GitHub badge. The `@ton/crypto` GitHub URL
`ton-org/crypto` returns 404: do not cite it as a source. Resolve the
source repository from the npm package metadata before vendoring
anything from it.

## Wallet Core 4.9.3 (pinned)

- npm `@trustwallet/wallet-core` **4.9.3** (`apps/web/package.json`),
  WASM copied to `dist` by `scripts/copy-wasm.mjs` (pinned binary,
  `scripts/wasm-integrity.mjs`). The pin is on the npm package, not
  on master: master moves, and the research verified master
  `7a21615` only as a reference point. The WASM binary is copied
  into the build by an explicit script, and its integrity is checked
  by a separate script — the binary that ships is the pinned one, not
  whatever happened to be in `node_modules` at build time.
- Existing WASM init: `apps/web/src/engine/boundary.ts` `initWasm()`
  (singleton, rejection does not poison the cache). The rebuild
  extends the same WASM object for creation/signing; it does not add
  a second engine. There is one engine in the app, and every chain
  goes through it.
- Audit status: one published review only — TrustWallet's 2023 code
  review by Kudelski Security (`2023-09-15_TrustWallet_SecureCodeReviewReport_Public_v2.00.pdf`,
  v2.0, 15 September 2023; upstream wallet-core `audit/` directory).
  The PDF is **not vendored in this repo** — no `audit/` directory
  exists in the tree and no `*SecureCodeReview*` file is present; the
  `audit/…` path this line previously cited does not resolve.
  (2023 code review, **not** an audit of the 4.9.3 WASM artifact).
  Check 4.9.3 security advisories before production. (Citation
  corrected 2026-12-02, fix-audit-3 Lane F, audit-redo finding 1F-F58;
  the PDF was not restored into the repo — vendoring a third-party
  PDF is a separate decision. Audit evidence belongs in the
  `docs/audits/README.md` index.) The distinction matters: a 2023
  review of the source code is not an audit of the 4.9.3 WASM binary
  that actually ships, and no published audit of that binary exists.
  Do not cite the Kudelski review as if it covered the shipped
  artifact.

## API sequence (Wallet Core WASM)

The creation and derivation sequence, in order:

`HDWallet.create(entropyStrength, bip39Passphrase)` →
`wallet.mnemonic()` → `HDWallet.createWithMnemonic(mnemonic,
passphrase)` → `wallet.getAddressForCoin(CoinType.…)` /
`getKeyForCoin` / `getKey(coinType, derivationPath)`.

In words: create a wallet from entropy (which generates a mnemonic),
read the mnemonic back, recreate the wallet from the mnemonic when
needed, then derive addresses and keys per coin. Mnemonic validation:
`TWMnemonic.h` (`Mnemonic.isValid` — fix lane to confirm against
4.9.3). Authoritative API: `include/TrustWalletCore/TWHDWallet.h`
(`TWHDWalletCreate`, `CreateWithMnemonic`, `GetAddressForCoin`,
`GetKey`, `GetDerivedKey`, `GetExtendedPublicKey`). Coin types:
`TWCoinType.h` (fix lane to confirm against 4.9.3). Compare APIs and
protobuf schemas with the vendored 4.9.3 package before adopting
anything from master — master may have changed an API since 4.9.3,
and the vendored package is the authority for what the shipped code
can actually call.

Matching upstream tests (all under `wasm/tests/`, master — note the
`Blockchain/` segment; `wasm/tests/Bitcoin.test.ts` is a wrong path):

- `wasm/tests/HDWallet.test.ts` — creation, mnemonic, multi-coin derivation.
  Published vector: `HDWallet.create(256, "password")` …
  `getAddressForCoin(CoinType.ethereum)` →
  `0x27Ef5cDBe01777D62438AfFeb695e33fC2335979`. A *published vector*
  is a fixed input/output pair from upstream's own tests; it is the
  fastest way to confirm your engine is behaving the same way theirs
  does.
- `wasm/tests/Blockchain/Bitcoin.test.ts`, `Ethereum.test.ts`,
  `TheOpenNetwork.test.ts` — signing examples per chain.
- `wasm/tests/StoredKey.test.ts`, `KeyStore.test.ts`, `Mnemonic.test.ts` —
  keystore / stored-key tests.
- Derivation paths + chain metadata: Wallet Core `registry.json` (repo root)
  per-coin derivation entries — consult instead of hardcoding one BIP-44 path
  per chain. The registry is the source of truth for which path each
  coin uses; hardcoding a path from memory is how a chain ends up
  deriving the wrong addresses.

## Per-chain table

| Chain | Coin type | Derivation path (account 0, index 0) | Address derivation / signing engine | Network ops (mainnet) | Notes |
|---|---|---|---|---|---|
| BTC | `CoinType.bitcoin` | `m/84'/0'/0'/0/0` (BIP-84 segwit-bech32; change branch `m/84'/0'/0'/1/i`) | Wallet Core; fallback `bip32` + `bitcoinjs-lib` | Electrum over secure WebSocket or secured proxy (BlueWallet `blue_modules/BlueElectrum.ts` design; native TCP/TLS unusable in browser) or HTTP REST indexer | Only advertise send after fee/UTXO/sign/broadcast/confirm all work |
| ETH | `CoinType.ethereum` | `m/44'/60'/0'/0/0` (BIP-44) | Wallet Core; fallback `ethers` `HDNodeWallet.fromPhrase()` or viem local HD accounts | viem `createPublicClient({ chain: mainnet, transport: http() })` | Chain ID **1** enforced; no silent testnet fallback |
| TRX | `CoinType.tron` | `m/44'/195'/0'/0/0` (BIP-44) | Wallet Core; fallback `TronWeb.fromMnemonic()` | tronweb vs TronGrid `https://api.trongrid.io` (mainnet). **TronScan is a separate provider with separate keys — do not conflate** (2026-11-18 TRON correction) | Known defect: TRX 33-byte compressed pubkey aborts the 4.9.3 WASM runtime; 65-byte works; repo `tools/hdwallet-gen/derive.js` JS-first decompression applies. Re-test in the new code path. |
| TON | `CoinType.ton` | `m/44'/607'/0'` — fully hardened, one address per wallet (repo-verified: `tools/hdwallet-gen/derive-ton.js`) | Wallet Core (`wasm/tests/Blockchain/TheOpenNetwork.test.ts`); fallback `@ton/crypto` `mnemonicToPrivateKey` + `@ton/ton` `WalletContractV4` | @ton/ton `TonClient` vs TonCenter mainnet `https://toncenter.com/api/v2/jsonRPC` | Address depends on wallet-contract state init (version + params), not just pubkey hash. **Pinned: Wallet V4 R2, workchain 0, wallet ID 698983191** (repo-verified). Do not apply a BTC/ETH derivation recipe to TON. |

Reading notes for the table. A *derivation path* is the BIP-32/44
route from the seed to a specific key; the hardened markers (`'`)
mean the child key cannot be derived from the parent public key alone,
which is what makes the path safe to publish. BTC uses BIP-84 (segwit
bech32, `bc1q` addresses) with a separate change branch
(`.../1/i`) from the receive branch (`.../0/i`); ETH and TRX use
BIP-44 with their own coin-type numbers (60 and 195); TON uses a fully
hardened path with a single address per wallet, because a TON address
depends on the wallet contract's state init (version + parameters),
not just on the public-key hash — so the BTC/ETH recipe of "derive a
new address per index" does not apply to TON. The TRX defect is a real
one: a 33-byte compressed public key aborts the 4.9.3 WASM runtime,
while the 65-byte uncompressed form works, so the repo decompresses
in JavaScript first (`tools/hdwallet-gen/derive.js`) — and that
workaround must be re-tested in any new code path, not assumed to
carry over. The BTC note ("only advertise send after
fee/UTXO/sign/broadcast/confirm all work") is a completeness rule: a
send button that appears before the whole pipeline works is a button
that promises something the wallet cannot do.

Repo-verified test vectors (public fixtures, not secrets):

- ETH (wallet-core `HDWallet.test.ts`): `0x27Ef5cDBe01777D62438AfFeb695e33fC2335979`.
- TRX (repo-verified, main `74ae078`, 2026-11-18; also `apps/web/src/engine/boundary.test.ts`):
  index 0 → `TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c`, index 1 → `TWuKAx5ibV2fa65UL4Rg4W4hke3LdE2G8B`.
- BTC/ETH watch-only fixtures in `apps/web/src/engine/boundary.test.ts`
  (zpub/ypub/xpub + derived addresses) — public test data, already in the repo.

## Mainnet network identity + providers

- BTC: mainnet only; Electrum-WS/proxy or HTTP indexer (adapter work, Phase 2).
- ETH: chain ID 1, viem public client over mainnet RPC.
- TRX: TronGrid `https://api.trongrid.io`; TronScan separate provider/keys.
- TON: TonCenter mainnet `https://toncenter.com/api/v2/jsonRPC`.
- No testnet entries anywhere in the new code. No silent testnet fallback.

*Network identity* means: the code knows which network it is talking
to, and it refuses to silently fall back to a different one. If the
mainnet endpoint is unreachable, the wallet reports an error — it does
not quietly switch to a testnet and show testnet balances as if they
were real. That rule is what makes "mainnet only" a property of the
code rather than a hope about the configuration. (See the 2026-11-28
update below for the one exception: the devnet mode, which is
test-only and never merged into mainnet behaviour.)

## Vault parameters (Phase 1.1)

- WebCrypto **AES-GCM + PBKDF2** (follow OneKey's secret-envelope layering and
  MetaMask keyring-controller's unlock/lock lifecycle; do not invent crypto).
- Parameters (iterations, salt length, IV length) are recorded in
  `apps/web/src/wallet/vault.ts` next to the implementation and in
  `docs/archive/web-verification-2026-11-20/rebuild-evidence.md`; the vault stores only the encrypted envelope
  in localStorage. Keys/mnemonic are NEVER in localStorage plaintext, NEVER in
  React state, NEVER in logs.

The full vault design — envelope format, threat boundary, error codes,
and the KDF evaluation that chose PBKDF2-600,000 — is in
`docs/vault-design.md`. This section records only the parameters'
provenance: they follow the two upstream patterns named above, and the
numbers live next to the code, not only in this document.

## AGENTS.md acceptance rules (report §1.6 — local rules, enforced by this lane)

1. No plaintext secret persistence or logging (no mnemonics/seeds/keys/passwords
   in logs, telemetry, URLs, crash reports, React state or localStorage).
2. Transient secret memory only, inside an isolated keyring boundary; persist
   only the encrypted vault.
3. Mainnet allowlist, validate chain identity, no silent testnet fallback.
4. Real balances only — loading/unavailable/error states, never fabricated
   amounts or unverified zero.
5. Complete send flow (review → local sign → broadcast → report actual network
   status), never simulate success. **Broadcast stays DISABLED until separately authorised; this lane builds no broadcast path.** (Superseded 2026-12-01, Phase 4 Lane 4E: EVM broadcast was separately authorised 2026-11-29 — first live mainnet send tx `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`, block 160,185,250. This rule is the 2026-11-18 lane record.)
6. Public fixtures stay in tests, never production defaults.

Rule 5 deserves a careful read, because it changed. In the 2026-11-18
lane, broadcast was disabled and the lane built no broadcast path.
That was the correct state then. On 2026-11-29 EVM broadcast was
separately authorised, and the first live mainnet send followed
(transaction `0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05`,
block 160,185,250). The rule above is preserved as the dated lane
record; the current state is that EVM broadcast is authorised and
implemented, and broadcast on every other chain remains disabled.
Rule 4 is the one that most often needs enforcing in practice: when a
balance cannot be loaded, the wallet must show a loading or error
state — never a fabricated amount, and never an unverified zero that a
user could mistake for "you have nothing".

## Reference-file index (verified 2026-11-18, corrected paths)

- OneKey: `packages/kit-bg/src/services/ServiceAccount/ServiceAccount.ts`
  (`createHDWallet`/`createHDHiddenWallet`, PR #10412); `packages/kit-bg/src/dbs/local/localSecretEnvelope/service.ts`,
  `wrapping.ts`, `aesGcmLayerAdapter.ts`; `packages/kit-bg/src/dbs/local/LocalDbBase.ts`,
  `types.ts` (`IDBCredential`); `packages/kit-bg/src/vaults/impls/ton/KeyringHd.ts`,
  `Vault.ts`, `sdkTon/`; `packages/kit-bg/src/vaults/base/KeyringHdBase.ts`;
  `packages/kit-bg/src/vaults/base/VaultBase.ts`, `KeyringSoftwareBase.ts`;
  `packages/kit-bg/src/services/ServiceSend.ts` (1,042 lines; ambiguous-tx rule);
  `packages/core/src/chains/` + `packages/kit-bg/src/vaults/impls/` per chain.
  Fix lane to list the exact `btc`/`evm`/`tron` impl files when opening that work.
- BlueWallet (corrected, case-sensitive): `screen/send/SendDetails.tsx`,
  `screen/send/Confirm.tsx`, `screen/send/Broadcast.tsx`,
  `screen/send/ScanQRCode.tsx`, `screen/receive/ReceiveDetails.tsx`,
  `components/QRCode.tsx` (also `components/DynamicQRCode.tsx`),
  `class/wallets/hd-segwit-bech32-wallet.ts`,
  `class/wallets/abstract-hd-electrum-wallet.ts`,
  `blue_modules/BlueElectrum.ts` (1,446 lines), `components/SeedWords.tsx`,
  `components/AddressInputScanButton.tsx`, `components/CameraScreen.tsx`.
- MetaMask/core: `packages/keyring-controller/` (`KeyringController.ts` —
  content not read by the research lane; fix lane to read it before adopting
  the pattern), `packages/network-controller/`,
  `packages/transaction-controller/`, `packages/key-tree/`,
  `packages/cryptography/`; agent skills via `@metamask/skills` CLI.

The paths above are case-sensitive and were corrected against the
actual repositories — a wrong case in a path is a broken reference,
and the BlueWallet list in particular was corrected for case. The
`ServiceSend.ts` ambiguous-transaction rule (1,042 lines) is the
OneKey pattern for what to do when a broadcast's outcome is unknown:
it is cited here as architecture reference, not copied.

## Open / unverified (carried from the research report §8)

- MetaMask `KeyringController.ts` content not read — read it before adopting.
- OneKey `ServiceAccount.ts` / `KeyringHd.ts` (TON) content not read line-by-line.
- Wallet Core `TWMnemonic.h` / `TWCoinType.h` named by Sol, not re-opened —
  confirm against 4.9.3.
- No published audit of the 4.9.3 WASM artifact exists.
- `@ton/crypto` source repo unresolved.
- Upstream links are to moving branches unless a commit is named above.

Each item is a named gap with a named next step, not a vague
"more research needed". The last one is the standing caveat for the
whole document: a link to a moving branch is a link to whatever that
branch contains today, and only the pinned commits above are stable.

## Second governing roadmap — adopted 2026-11-18 (guide PR2/PR3)

Source: `BAWA-REPO-GUIDE.md` + `README.draft.md` + `AGENTS.draft.md` +
`wallet-build.example.json` + `wallet-build.schema.json`, owner-uploaded
2026-11-18, read in full by this lane. Orion verified the guide's core gap
first-hand (classifyRequest routes "Build a web wallet for Solana" to a
profile whose starter has no Solana support). The other AI's self-custody app
(`apps/self-custody`, commit 93088f0) does NOT exist on GitHub and does NOT
exist on this VM — it lives only on the other AI's local machine; it cannot
be used, copied or cited. This lane builds here, from `feature/ai-wallet-builder`
at `0759a81`, per the Mandatory Correction. PR1 (root README/AGENTS drafts,
stopping raw prompt retention) belongs to a separate lane, not this one.

The guide gap Orion verified is worth stating plainly, because it is
the reason the capability registry exists: the classifier routed a
Solana wallet request to a profile whose starter had no Solana
support. The routing decision and the actual capability were not
connected. The registry (see `docs/registry-maintenance.md`) is the
mechanism that connects them — a profile is only routed a request it
can actually fulfil.

### CAIP-2 network IDs (verified against multiple public sources 2026-11-18)

*CAIP-2* is the standard for naming blockchains (`namespace:reference`);
*CAIP-19* names a specific asset on a chain. These IDs are how the
registry and the guide refer to networks unambiguously — "ETH mainnet"
is a phrase, `eip155:1` is an identifier.

| Chain | CAIP-2 networkId | CAIP-19 native assetId |
|---|---|---|
| BTC mainnet | `bip122:000000000019d6689c085ae165831e93` (genesis hash) | `bip122:000000000019d6689c085ae165831e93/slip44:0` |
| ETH mainnet | `eip155:1` | `eip155:1/slip44:60` |
| TRX mainnet | `tron:0x2b6653dc` (decimal alias `tron:728126428`) | `tron:0x2b6653dc/slip44:195` |
| TON mainnet | `ton:-239` (global network ID) | `ton:-239/slip44:607` |
| Solana mainnet (unsupported, named only) | `solana:5eykt4UsFv8P8NJdTREpY1vzqKqZKvdp` | — (no asset; unsupported) |

The `slip44` suffix in each asset ID is the coin-type number from
SLIP-44 (0 for BTC, 60 for ETH, 195 for TRX, 607 for TON) — the same
numbers that appear in the derivation paths above. Solana is named
only: it appears in the table so that a request for it can be
recognised and refused as unsupported, rather than misrouted.

### Pinned recovery profiles (a path change changes recovered addresses)

A *recovery profile* is a named derivation-path scheme: given the same
24 words, the profile determines which addresses the wallet recovers.
Changing a profile's path changes the recovered addresses, which is
why profiles are pinned and versioned — a path change is a breaking
change that strands funds at the old addresses.

| Profile ID | Chain | Derivation path | Notes |
|---|---|---|---|
| `bawa-btc-bip84-v1` | BTC | `m/84'/0'/0'/0/i` (+ change `m/84'/0'/0'/1/i`) | BIP-84 segwit-bech32 |
| `bawa-evm-bip44-v1` | ETH | `m/44'/60'/0'/0/i` | Same ID as the guide's example build request |
| `bawa-trx-bip44-v1` | TRX | `m/44'/195'/0'/0/i` | BIP-44 |
| `bawa-ton-v4r2-v1` | TON | `m/44'/607'/0'` fully hardened | Wallet V4 R2, workchain 0, wallet ID 698983191 |
| `walletcore-solana-default-v1` | Solana | `m/44'/501'/0'` | UNSUPPORTED in this lane; named only, no code path |
| `solana-phantom-bip44change-v1` | Solana | `m/44'/501'/{i}'/0'` | UNSUPPORTED in this lane; OKX/Phantom bip44Change profile — distinct from the Wallet Core default even at index 0 |

Profiles are persisted with the encrypted vault (`vaultProfiles()`), and backup
instructions state the profile. A vault never silently changes its profile.
The two Solana profiles are both named, and both unsupported, because
they differ from each other even at index 0 — the Wallet Core default
and the Phantom/OKX `bip44Change` profile derive different addresses
from the same seed. Naming both, and marking both unsupported, stops a
future implementer from picking one by accident and recovering the
wrong addresses.

### Capability registry (guide §5 support matrix)

Keyed by (target=web, networkId, profileId, capability). Capabilities:
derive, restore, receive, balance, history, fee-quote, unsigned-plan,
local-sign, post-sign-verify. Statuses: `verified` (evidence exists),
`blocked` (missing adapter/infrastructure), `unsupported` (out of scope),
`candidate` (unreviewed). A capability with no evidence is never `verified`.

Current evidence in this lane (see `docs/archive/web-verification-2026-11-20/rebuild-evidence.md`):

| Chain | derive | restore | receive | balance | history | fee-quote | unsigned-plan | local-sign | post-sign-verify |
|---|---|---|---|---|---|---|---|---|---|
| BTC | verified | verified | verified | blocked | blocked | blocked | blocked | blocked | blocked |
| ETH | verified | verified | verified | blocked | blocked | blocked | blocked | blocked | blocked |
| TRX | verified | verified | verified | blocked | blocked | blocked | blocked | blocked | blocked |
| TON | verified | verified | verified | blocked | blocked | blocked | blocked | blocked | blocked |
| Solana | unsupported | unsupported | unsupported | unsupported | unsupported | unsupported | unsupported | unsupported | unsupported |

Blocked reasons: balance/history/fee-quote need Phase 2 adapters (not built);
unsigned-plan/local-sign/post-sign-verify need transaction construction +
signing verification (Phase 4; broadcast stays disabled for non-EVM chains). ETH is the PR3
priority slice: its create → backup → restore → receive path is proven first;
the other chains follow the same core, each listed as available only when its
adapter exists and its vectors pass. The table is the 2026-11-18 lane
record — the "blocked" entries are not permanent judgements, they are
statements about what had been built by that date, and the update
below records what changed afterwards.

**Update 2026-11-28 (docs-currency Lane B, corrected 2026-11-28 by Lane A docs audit):** the table above is the 2026-11-18 lane record. Since then: balances/history adapters exist and are verified in Node (read-only `getBalance`/`getHistory`); Solana is a wired chain (adapter, balance, offline signing for native SOL and SPL tokens); Cardano/Kaspa/Starknet are derive-only; the Android data layer is done (Step 3, `e20cee6` — chain registry, RPCs, tokens, prices, icons in the app; 77 unit tests) and Step 4 is DONE (`f9f312b`, 2026-11-28 — the Trust Wallet Core 4.8.4 AAR is built from source and in-tree, `ENGINE_BINDING_AVAILABLE` is `true`, on-device derivation bound, execution verified (Phase 1C fixture gate PASSED on-device)); devnet mode exists as a temporary, expiring exception (E1, expires 2027-02-20), so 'No testnet entries anywhere in the new code' below no longer holds — devnet entries are test-only and never merged into mainnet behaviour. The upstream pins and derivation paths above are unchanged.

### Upstream additions from the guide (§3)

- OKX JS Wallet SDK (`okx/js-wallet-sdk`, MIT, `8d5e808`) — Solana adapter
  reference (`@okxweb3/coin-solana`, explicit derivation/address/signing).
  PR4 only, not this lane. Do not install the whole SDK.
- TON SDK / WalletKit (`ton-org/ton`, MIT, `311dc33`; `ton-connect/kit-android`,
  MIT, `334abc3`) — TON per-family references; WalletKit documents V4R2/V5R1.
  Do not silently migrate the pinned V4R2 profile to V5R1.
- Phantom (Connect SDK, MIT, `512f721`) — recovery-path compatibility ONLY
  (published `bip44Change` paths). Never an on-device vault; never a
  dependency of the local build.
- Trust Wallet Core 4.9.3 stays the reference catalogue and first engine
  (registry snapshot: 168 rows, file SHA-256
  `9b6d3202e009dc5634531b84b4590d3d3fe6d08f1205f93f8eaae98444017240`).
  A registry row is not app coverage. The snapshot hash is recorded so
  the catalogue can be checked for drift: if the registry file's hash
  changes, something in the catalogue changed, and the change needs a
  reason. And the last sentence is the standing caution for the whole
  registry: a row in the catalogue says the chain exists in the
  reference data; it does not say the app supports it.

## Where to go next

- For the vault design in full, read `docs/vault-design.md`.
- For the registry the capability matrix feeds, read
  `docs/registry-maintenance.md`.
- For the audit evidence index, read `docs/audits/README.md`.
