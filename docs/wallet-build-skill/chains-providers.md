# Chains and providers

Load this file when adding a chain, provider or key, when touching derivation, devnet, watch-only, history or payments, or when a provider stops answering.

## Registry counts

- **87 chains in the registry.** 22 curated chains plus 65 expanded chains. 30 chains are payable and history-verified. Balance support covers 66 chains. The registry holds 87 chains, 174 RPCs, 23 tokens and 149 entries. The validator confirms it: node scripts/validate-registry.mjs reports OK, 10 files, 149 entries validated. (MEMORY.md and code-verification.md, verified first-hand at c9b5bd2f, and reports-pointers.md pointer 1223)
- **Chain rows show a real address format, a real balance and a real price.** Nothing is mocked. (chat 2026-11-19, owner)
- **Chain logos come from Trust Wallet assets.** Never invent a logo and never use a grey placeholder box where a real asset belongs. Directory names differ from chain names: BSC is smartchain, Gnosis is xdai, Avalanche C-Chain is avalanchec, Dogecoin is doge. Logos are served as WebP: the same Trust Wallet images resized to 96 px and re-encoded at quality 85 (177,228 bytes total versus 2,187,191 for the PNGs, −92%, measured 2026-12-01); the PNG originals were removed in e146f460, and the 96 px WebP q85 files in src/assets/chains and src/assets/tokens are now canonical; three non-square PNGs were padded to square (DA-185) before removal. Adding a logo: fetch logo.png from the pinned commit, verify the upstream info.json name matches the token, store the PNG plus the 96 px WebP q85 under src/assets/chains/ or src/assets/tokens/, and register it in token-logo.tsx CHAIN_LOGOS or TOKEN_LOGOS. Re-pin the commit only when the repo moves and every logo is re-verified against the new pin. (DESIGN-SYSTEM §7, docs/12-chain-registry-and-assets)

## Derivation

- **Derivation paths are fixed per chain family.** BTC m/84'/0'/0'/0/i native SegWit P2WPKH zpub. ETH and all EVM m/44'/60'/0'/0/i. TRX m/44'/195'/0'/0/i. TON m/44'/607'/0' single address, wallet V4 R2, wallet ID 698983191 — generation-only in the CLI tools; the web app is NOT generation-only for TON (balance and history adapters plus offline signing; mainnet broadcast disabled, receive-only). SOL m/44'/501'/0' legacy single path. LTC m/84'/2'/0'/0/i. DOGE m/44'/3'/0'/0/i. Expanded chains use the per-chain derivationTemplate in chains-expanded.ts. Do not invent alternate paths or index ranges. (CREATE-THIS-SPEC.md:475-484, docs/09-signing-and-hardware, docs/12-chain-registry-and-assets)
- **Bitcoin testnet4 deviation: Bawa pins the mainnet SegWit derivation (m/84'/0'/0', zpub) on testnet4 — not the standard.** The standards-conformant testnet pair is m/84'/1'/0'/0/i with vpub. Never assert Core's zpub label is an alias for vpub bytes. A standards m/84'/1' testnet wallet will not find Bawa's existing addresses — those remain recoverable from the same seed using Bawa's m/84'/0'/0'/… path with testnet address encoding. (docs/02-chains, docs/09-signing-and-hardware)
- **The 64-byte seed is root material, never a signing key.** Never use it directly as a private key. (docs/01-fundamentals)
- **An xpub is not a wallet backup; it is a watch-only capability.** It cannot recover the wallet. (docs/01-fundamentals)
- **A derived address is not a balance.** Without a chain-data source the balance is unknown, not zero. (docs/05-watch-only)
- **Do not change a derivation path without an owner decision.** Derivation is BIP-39 with a 24-word phrase and BIP-32/44 paths on the Trust Wallet Core WASM engine. (DECISIONS §1-§9)
- **The phrase is 24 words from 32 bytes of entropy.** Production creation uses WebCrypto crypto.getRandomValues into Trust Wallet Core WASM createWithEntropy. (apps/web/src/wallet/core.ts:226-244, code-verified first-hand)

## Engine pins

- **Web pins Trust Wallet Core 4.9.3.** The web WASM engine is @trustwallet/wallet-core 4.9.3. (apps/web/package.json:37, verified first-hand)
- **Android pins Trust Wallet Core 4.8.4.** The Android AAR is wallet-core-4.8.4.aar. The pins differ by platform, so do not assume one pin covers both. At 4.8.4 Android has no TON signing (no TON.proto), while the web side signs TON. No test gates the Android AAR pin. (apps/android/core/libs/, audit-12h-3 REPORT C-M39)

## Payable, history and balance sets

- **30 chains are payable and history-verified.** Payment pages offer the 30 payable chains on mainnet and the 4 devnet chains in devnet (btc, eth, trx, ton). A chain that cannot be checked is excluded with an honest note, never silently listed as payable. (MEMORY.md and CREATE-THIS-SPEC P281, docs/DEVNET-SEND-CRASH-FIX.md:50-54)
- **Balance support covers 66 chains.** (code-verification.md, Vitest run at c9b5bd2f)
- **Watch-only is mainnet-only by owner decision 2026-11-23.** Devnet is not threaded through watch-only. (MEMORY.md)
- **Five chains are history-blocked.** opBNB, Metis, Fantom, Mode and Hemi, as of 2026-12-04. BSC and Base joined history on 2026-12-04 through keyed sources (BSC through NodeReal MegaNode, Base through the Ankr Advanced API multichain). The pick for the remaining five (an Etherscan API key or another indexer) is open and needs the owner's word. (docs/VALUE-PROPOSITION.md:255)

## Devnet

- **Devnet serves 56 test networks.** 4 originals plus 52 added under the owner order of 2026-12-08 that all chains be added. Every endpoint was verified reachable. (MEMORY.md, main ac1b6769)
- **Add every chain with a real public testnet and a verified reachable RPC; record non-addable chains with reasons.** Never invent endpoints or chain IDs. (D2-033)
- **Devnet bug hunt (main 138e0a22): a World Chain Sepolia RPC refused eth_getBalance, fixed by switching RPC, hard-gating probeEvm on a balance read, and pinning CSP; a funded Celo Sepolia balance of 1 CELO was observed in-browser.** A deterministic "1 balance failed" is root-caused, not treated as transient. (D2-040)
- **Testnet identity checks fail closed: BTC testnet4, ETH Sepolia chain ID 11155111, TRON Nile, TON testnet.** Verify the chain and network identifier plus known block anchors against the watch configuration; reject mismatches before ingestion. (docs/02-chains)
- **Devnet is for testing only.** No real funds and no mainnet keys ever touch it. (standing rule)
- **The devnet E1 exception is left alone and expires 2027-02-20.** Do not re-raise it. (MEMORY.md)

## Providers

- **Hands-on Muse only, 0 Sol calls, for Bawa.** Astra is delisted. Opus is permanently disregarded. Do not substitute another model without the owner's explicit pick. (MEMORY.md, ALIGNMENT_SYNTHESIS)
- **20 free providers are verified.** Provider keys are approved but their values have not been provided. Never invent a provider key or endpoint. (MEMORY.md)
- **Free before paid.** The DefiLlama harvest and the free-infrastructure guide are the authority for free sources. Paid options are documented with their cost, never assumed. (docs/DEFILLAMA.md, docs/FREE-INFRASTRUCTURE.md)
- **Bawa uses the DefiLlama free tier, and only the free tier.** No paid plan has been bought. Pro-gated endpoints (bridges, oracles, raises, derivatives) stay out of the wallet until a paid tier is bought. (MEMORY.md)
- **The DefiLlama Pro sign-in is left alone on owner order 2026-12-08 ~12:52 IST.** Do not pursue it. Do not bypass the Pro paywall. Plan and Pro API key status remain UNKNOWN. (MEMORY.md)
- **The DefiLlama harvest is complete.** 11.66 GB, 15,101 files, 9,197 of 9,197 protocols, 441 chains, 476 stablecoins, 4,978 yield-pool charts. Do not push raw harvest data into Bawa git. Long-term storage is an open decision. (MEMORY.md, docs/DEFILLAMA.md §7-§8)
- **CoinGecko keyless 429s happen on the shared-IP limit.** They were observed in live runs. The fallbacks and the No price and Unavailable states handle them. A 429 is a feed limit, not proof that a token has no price. (code-verification.md)
- **Blockscout rate limits apply on Sepolia.** They are a side finding, not a wallet defect. Do not treat a rate-limited explorer read as a missing chain. The 429 storm was reduced from 6 to 3 requests by the fix-everything-not-fixed programme, not eliminated. (ALIGNMENT_SYNTHESIS, D2-042)
- **Blockscout licence: calling the public hosts as an API consumer is not a derivative work.** Do not self-host Blockscout or copy its code without reading the Blockscout Software Licence v1.1 first; versions before 22 April 2026 fall outside that licence. (docs/GAP-ANALYSIS.md)
- **Seven chains are CoinGecko-only.** Fraxtal, Velas, Telos, Songbird, Rootstock, PulseChain and XDC. They say so in the UI when they have no fresh quote. The gap is not hidden behind another chain's price. (CREATE-THIS-SPEC P101)
- **Velas gateway RECOVERED.** 200 on 6/6 calls across 2 rounds at main 4dda473e, superseding the earlier outage state (48 upstream connection-refused errors across 10 of 10 cycles, no working keyless RPC). If it fails again, the wallet fails honestly as a named Velas balance failed — never masked as a zero or a generic load error. (fix-everything-not-fixed COMPLETE, main 4dda473e, D2-042)

## Payment pages and the API key

- **Payment pages.** 30 payable chains. Expiry options 15 minutes, 30 minutes, 1 hour and 24 hours. An expired page cannot be paid. The payer page must show the amount, the chain and the expiry before any signing, and must never ask the payer for a seed phrase or a password. Starknet polls every 10 seconds, every other chain every 3 seconds. The watcher polls the fresh address every 3 seconds for 60 seconds. A payment seen but unconfirmed is detected. Completed comes only after on-chain confirmation. A payment that lands after the 60 second window closes is missed by this page's watcher, so the page must say the watch ended rather than implying no payment arrived. (DECISIONS §32.1/§32.2/§32.3, §82)
- **Per-phrase API key format is bwk_.** The key is derived one-way from the BIP-39 seed with HKDF-SHA256, domain-separated per generation. 32 bytes render as 43 base64url characters with the bwk_ prefix, 47 characters in total. The key is deterministic per phrase. The HKDF output reveals nothing about the seed, and the key is never the phrase, the xpub, or a substring of either. (apps/web/src/wallet/api-key.ts:48-49, code-verified first-hand, and docs-pointers-rest1.md:571)
- **Regenerate means revoke.** Regenerate bumps the stored generation, so the app derives a fresh key and the old key stops working immediately. There is no separate Revoke button. Regenerating is permanent and unrestorable. (apps/web/src/wallet/api-key.ts:222, :277-283 and reports-pointers.md pointer 970)
- **The key is masked on /security.** Shown as bwk_ plus dots plus the last 4 characters, with an eye reveal and copy. The clipboard auto-clears after 60 seconds. The key is shown only after the vault is unlocked. It is never logged, put in a URL, or printed by a test. The only stored record is a per-phrase generation and createdAt pair in localStorage. Scope is payment-page creation only. (apps/web/src/wallet/api-key.ts:119-122, docs/SECURITY.md:126-128 and docs-pointers-rest1.md:573)

## CSP

- **CSP connect-src holds 283 origins.** 282 https plus 1 wss (the STON.fi Omniston socket), plus self. Any doc stating 282 undercounts by exactly one: it counts the https origins only and misses wss://omni-ws.ston.fi. (apps/web/src/app/security-headers.ts:213, code-verified first-hand, and code-verification.md)

## The missing-chains gap

- **9 of the top 30 chains by TVL are missing from the registry.** Robinhood Chain ($1.51B), Arc ($795M), Plasma ($455M), Anubis ($426M), Stable ($415M), Sui ($409M), Bittensor ($289M), Provenance ($203M) and Pharos ($167M). Each needs a decision: add it or record why it stays out. This is an open gap, not a closed one. (docs/DEFILLAMA.md:285-310)
- **Hyperliquid L1 is partial.** The registry has hyperevm, the EVM layer, not the L1 ($3.01B). Record the decision for the L1 with the other nine. (docs/DEFILLAMA.md:285-310)

## Engine, WASM and adopted libraries

- **WASM verified: 10,422,325 bytes, SHA-256 13a18a380202879c6877bccd38621e1af58f65b923dbe4d438dbffdd32c77217.** Copied by scripts/copy-wasm.mjs; the pin is on the npm package, not master. The prebuild copy step is explicit: apps/web/.npmrc sets ignore-scripts=true, which kills prebuild hooks too, so build and dev run node scripts/copy-wasm.mjs explicitly. (docs/adr/0001-wallet-core-pin.md L20, docs/engine-reproducibility.md L9, docs/wallet-reference-map.md L64)
- **Upgrading Wallet Core is a deliberate act.** A new review, a new WASM size and hash verification, a new ADR or amendment. No upgrade by accident through a lockfile refresh. (docs/engine-reproducibility.md)
- **CVE-2023-31290 does not affect the pinned 4.9.3: the vulnerable code path is absent.** Any future CVE is checked against the pinned version before it is dismissed. (docs/adr/0001-wallet-core-pin.md L62, docs/engine-reproducibility.md L9)
- **Wallet Core 4.9.3 is the sole signing engine.** (docs/adr/0001-wallet-core-pin.md)
- **Adopted libraries, exactly five pinned: @scure/bip39 2.4.0, bip39 3.1.2, mnemonic 0.21, decimal.js 10.6.0, mnemonic-words 2.0.0.** decimal.js and mnemonic-words are development dependencies, not runtime dependencies. The adopted set is closed. (docs/adr/0005-adopted-libraries.md L35, L74)
- **Money arithmetic is exact BigInt decimal.ts (apps/web/src/wallet/decimal.ts), which replaced decimal.js (32,351 bytes) and dinero.js (~4 KB) in the bundle (Lane C, token-verify programme).** decimal.js remains only as the test oracle in decimal.test.ts. This supersedes the older "Money display is decimal.js only" line (DEVELOPMENT-TIMELINE, pre-Lane C). Never use floating-point arithmetic for money. (apps/web/src/wallet/decimal.ts, apps/web/src/wallet/money.ts, docs/adr/0005-adopted-libraries.md L72)
- **dinero.js was removed 2026-11-24; do not reintroduce it without a new decision.** (DEVELOPMENT-TIMELINE.md, docs/adr/0005-adopted-libraries.md)
- **web3.js: DO NOT USE.** Sunset, archived 2025-03-04/05. Migration pointer is ethers.js or viem. (docs/EXTERNAL-TOOLS-RESEARCH-NOTES.md:60-62)
- **@hdwallet/core is research-only, not production-ready, and not used by the runtime.** (docs/IMPLEMENTATION.md:102-106)
- **OneKey O-SSL licence gate: study and reference only by default.** Read LICENSE.md and confirm permitted reuse before copying any OneKey code. (docs/wallet-reference-map.md L192)
- **Kudelski audit caveat: one published review only (2023-09-15, v2.0), PDF NOT vendored.** It is not an audit of the 4.9.3 WASM binary. Do not cite it as covering the shipped artifact, and check 4.9.3 security advisories before production. (docs/wallet-reference-map.md L77)
- **One engine: initWasm() singleton; a rejection does not poison the cache; every chain goes through it.** (docs/wallet-reference-map.md)
- **Wallet Core API sequence: HDWallet.create, wallet.mnemonic(), HDWallet.createWithMnemonic, getAddressForCoin / getKeyForCoin / getKey.** (docs/wallet-reference-map.md)
- **Compare APIs and protobuf schemas with the vendored 4.9.3 before adopting anything from master.** (docs/wallet-reference-map.md)
- **Base units are integers written as canonical decimal strings: 0 or `[1-9][0-9]*`, with no signs, fractions, exponents or whitespace, parsed with BigInt.** Base units: satoshis (BTC), wei (ETH), SUN (TRON), nanoTON (TON). "1e8" or " 100 " are rejected rather than coerced. (docs/mainnet/MAINNET-UNSIGNED-TX.md L93)

## Derivation policy, profiles and capabilities

- **Derivation policy identifier bawa-derivation-policy-v1: account 0, receiving branch 0 only.** BTC m/84'/0'/0'/0/i, ETH m/44'/60'/0'/0/i, TRX m/44'/195'/0'/0/i, TON m/44'/607'/0', BIP-39 passphrase empty by policy. (docs/README-FULL.md:326-330)
- **57 chains share m/44'/60'/0'/0/0: 56 EVM chains with the same 0x address, plus Injective bech32.** Ronin shares the key with a ronin: prefix. (docs/HOW-IT-WORKS.md:164-170)
- **Bawa uses the empty BIP-39 passphrase in the CLI tools and the guide model.** Reject any non-empty value there, including a single space. Do not trim, do not silently replace. The web wallet accepts a non-empty BIP-39 passphrase at import (25-word form) — that is the wallet's behaviour, not a violation of the guide-model rule. Only 12, 15, 18, 21 or 24-word mnemonics are valid under BIP-39; Bawa generates 24-word. The passphrase is not the app PIN and not the vault unlock passphrase. (docs/android-wallet/ANDROID-GUIDE.md:1751-1774, docs/01-fundamentals)
- **Fixed derivation policy: account 0, receiving branch 0 only, never branch 1; indices 0 to 2147483647.** The hardened boundary is exactly 2^31: index 2^31 IS hardened; an off-by-one derives a different subtree. (docs/android-wallet/ANDROID-GUIDE.md:1698-1751, docs/01-fundamentals)
- **A restored wallet that looks empty is a path check first, not lost funds.** Check the path against the table and the BIP-39 passphrase first. (docs/android-wallet/ANDROID-GUIDE.md:1698-1751)
- **ETH and TRX share xpub version bytes.** Every public-account record must carry the coin and the full account-origin path, and every address must pass the matching CoinType.validate before it is returned or persisted. (docs/android-wallet/ANDROID-GUIDE.md:1774-1810)
- **Reject private extended keys at every public-only boundary.** Decode and validate the Base58Check structure; do not rely on the prefix. (docs/android-wallet/ANDROID-GUIDE.md:1774-1810)
- **Keep derivation and discovery local.** Never upload an xpub, register an HD wallet with a provider, or ask a provider to derive addresses. (docs/android-wallet/ANDROID-GUIDE.md:2667-2757)
- **Export after the last hardened step.** A root or master public-node export exposes every account reachable through non-hardened derivation. (docs/05-watch-only)
- **Per-chain public-key form: BTC 33-byte compressed, ETH and TRX 65-byte uncompressed, TON Ed25519.** Never call deriveAddressFromPublicKey for TRON with a private-key-derived compressed public key. (docs/archive/web-verification-2026-11-20/implementation-report.md:449-457, docs/archive/web-verification-2026-11-20/rebuild-evidence.md:221-224)
- **TON xpub derivation is rejected.** Fully hardened Ed25519 cannot derive children from an xpub. (docs/archive/web-verification-2026-11-20/rebuild-evidence.md:124-126)
- **A TRX 33-byte compressed public key aborts the 4.9.3 WASM; 65-byte uncompressed works.** The repo decompresses in JS first (tools/hdwallet-gen/derive.js). Re-test the workaround in any new code path. (docs/wallet-reference-map.md L142)
- **A TON address depends on the wallet contract state init (version plus parameters), not just the public-key hash.** (docs/FAQ.md:118-124)
- **Derivation paths come from registry.json, never hardcoded from memory.** (docs/wallet-reference-map.md L130)
- **Derivation is checked against published vectors, not the wallet's own claims.** (docs/archive/web-verification-2026-11-20/verify-b-derive.md:8-12)
- **Three independent checks per address: format plus checksum, Wallet Core validate, external confirmation, plus negative controls.** (docs/archive/web-verification-2026-11-20/verify-c-addrs.md:14-34)
- **TON bounceable semantics: UQ is non-bounceable (0x51), EQ is bounceable.** Reject testnet kQ/0Q forms for mainnet. (docs/archive/web-verification-2026-11-20/implementation-report.md:160-162, docs/archive/web-verification-2026-11-20/verify-c-addrs.md:38-46)
- **TON wallet ID 698983191 is part of identity: wallet ID 0 derives a different address.** (docs/mainnet/MAINNET-GUIDE.md:1844-2109)
- **TON verified fixture: V4 R2, wallet ID 698983191, path m/44'/607'/0', non-bounceable mainnet UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn.** (docs/TESTING.md:94-108)
- **One seed gives a different TON address per contract version (V3R2, V4R2, W5) and per wallet ID.** (docs/04-wallet-generation)
- **Chain-ID preflight: verify eth_chainId before every signing input, require 1 on mainnet, never default an empty or failed response to 1.** Reject a signed chain-ID mismatch. (docs/archive/mainnet-gap-assessment.md:176-183, docs/mainnet/MAINNET-GUIDE.md:1035-1317)
- **eth_getTransactionCount reads the nonce, not total activity.** Incoming transfers do not increment it, so a zero nonce is not evidence of an unused account. (docs/06-tracking)
- **Core's signing path can accept a tb1q address while Bitcoin's default address-validation path rejects it.** Do not treat signing acceptance as evidence the daemon's validation accepts it. (docs/05-watch-only)
- **Confirmation policy: BTC 6; ETH finalised plus a 12-block extra minimum (the "12" is an unsourced extra, not a finality guarantee); TRON 19 distinct SRs via the solidified view, never elapsed time or height subtraction; TON 1 masterchain seqno after inclusion plus an outgoing-message outcome check.** (docs/archive/mainnet-gap-assessment.md:323-325, docs/archive/mainnet-gap-assessment.md:143-147, docs/mainnet/MAINNET-GUIDE.md:1035-1317)
- **OI-096 is RESOLVED at this tip.** compare.js, derive.js and derive-daemon.js all reject private extended keys through the shared validateAccountKey guard (extended-key.js) before any derivation, and compare.js's rejection is test-covered (test/smoke.test.js §8: ZPRV case, non-zero exit, empty stdout, input never echoed). The 2026-11-09 MAINNET-GUIDE "OI-096 remains live" lines are the stale baseline, superseded by the M-01 fix (2026-11-12, d2f0960, hardened 94f60e0, fixture-oracle 21/21). Never feed a private key to compare.js anyway: the guard is defence in depth, and the public-only boundary is a rule plus pre-flight checks, not a property of the tool. Every derived address still needs an independent bip_utils cross-check before funding. (tools/hdwallet-gen/compare.js, test/smoke.test.js §8, docs/mainnet/MAINNET-GUIDE.md:3710-4796)
- **derive.js version allow-lists: BTC zpub (04b24746) only, ypub and legacy xpub rejected; ETH and TRX xpub (0488b21e) only; every version-distinguishable chain mismatch rejected with exit 2.** BTC, ETH and TRX xpubs share 0488b21e, so a cross-chain swap is undetectable from serialisation and derive.js can return a valid-looking wrong-chain address with exit 0. Successful address validation does not establish a key's chain or account provenance. Core derives from the supplied key using only the trailing change/index levels; the path's purpose, coin and account levels are the caller's responsibility. (docs/mainnet/MAINNET-GUIDE.md:1317-1844, docs/wallet-reference-map.md)
- **R-01: a checksum-correct key with an invalid secp256k1 point must be rejected BEFORE derivation, including imported extended public keys.** Valid encoding, length, prefix and checksum is not point validation. Retain the negative regression test. (docs/index.md:231-232)
- **Pinned recovery profiles: bawa-btc-bip84-v1, bawa-evm-bip44-v1, bawa-trx-bip44-v1, bawa-ton-v4r2-v1.** walletcore-solana-default-v1 and solana-phantom-bip44change-v1 are both UNSUPPORTED, named only; they differ even at index 0. (docs/vault-design.md L87, docs/wallet-reference-map.md L329)
- **A recovery profile is a named derivation-path scheme: a path change is a breaking change stranding funds at old addresses.** Profiles are persisted with the encrypted vault (vaultProfiles()); the vault never silently changes its profile. (docs/vault-design.md L87)
- **Capability registry keyed by (target=web, networkId, profileId, capability).** Capabilities: derive, restore, receive, balance, history, fee-quote, unsigned-plan, local-sign, post-sign-verify. Statuses: verified, blocked, unsupported, candidate. A capability with no evidence is never verified. (docs/wallet-reference-map.md L292)
- **2026-11-18 capability table (dated) plus the 2026-11-28 update: balances and history adapters verified in Node, Solana wired chain, Cardano/Kaspa/Starknet derive-only, Android Step 3/4 done, devnet E1.** (docs/wallet-reference-map.md)
- **CAIP-2 network IDs: BTC bip122:000000000019d6689c085ae165831e93; ETH eip155:1; TRX tron:0x2b6653dc (decimal alias tron:728126428); TON ton:-239; Solana solana:5eykt4UsFv8P8NJdTREpY1vzqKqZKvdp, named only as unsupported, so a request for it can be recognised and refused rather than misrouted.** (docs/wallet-reference-map.md L307)
- **Ronin ronin: addresses are accepted.** (docs/DEVELOPMENT-TIMELINE.md:348-352)
- **Wallet Core supplies seed, HD, address and signing ONLY: no balances, RPC, broadcast or history.** Adapters cover network operations. (docs/archive/web-verification-2026-11-20/implementation-report.md:77)
- **Network operations are verified for btc, eth, trx and ton only.** (docs/index.md:235-237)
- **Registry governance: an entry is a claim with evidence, no invented support.** (docs/registry-maintenance.md:12-20)
- **A chain is enabled when it is verified, not when it is technically possible.** "Would work" is not "proven to work": a chain stays behind the gate with an honest unavailable message until it is verified the way BSC was. (docs/BSC-SEND-FIX.md:56)
- **Adding a chain, checklist first.** Answer the curve, mnemonic spec, derivation algorithm, standard path, hardened versus public-derivable, account-node meaning, address encoding, network identifier, transaction model, balance and history sources, finality and reorg rules, test vectors, interop wallet and canonical repo first; then a chain-specific fixture; only then the registry. Inspect the Wallet Core registry; Trust Wallet Assets is presentation metadata, not an engine or settlement source. (docs/12-chain-registry-and-assets)
- **10 wallet-build operations (create, derive, restore, receive, balance, history, fee-quote, plan-transfer, local-sign, verify-signature), deliberately no broadcast operation.** (docs/registry-maintenance.md:100-112)
- **Minimum rule: a profile operations status is the MINIMUM across its chains.** (docs/registry-maintenance.md:116-121)
- **Best-status rule for chainSupport.** (docs/registry-maintenance.md:122-127)
- **chainSupport.profiles must list exactly the profiles whose chains include that chain; the validator enforces version 2 plus exactly 10 operations.** (docs/registry-maintenance.md:128-131)
- **No PROPOSED, OPEN, UNVERIFIED or EXTERNALLY_DEPENDENT inside an operations map.** (docs/registry-maintenance.md:189-192)
- **Send/sign wording ban in implemented[].** (docs/registry-maintenance.md:196-201)
- **Research-only entries are never selectable.** (docs/registry-maintenance.md:62-65)
- **A pin that does not resolve is UNVERIFIED, never silently substituted.** (docs/registry-maintenance.md:266-268)
- **An engine pin change needs a separate recorded decision plus a re-run of install, suite, differential checks and fixtures.** (docs/registry-maintenance.md:274-277)
- **Registry update procedure, 6 steps: edit JSON, validate-registry, 44 registry tests, detect-capabilities, reviewed_at only for changed entries, commit with evidence.** (docs/registry-maintenance.md:281-310)
- **Licences: reciprocal licences including AGPL stay research-only without an explicit recorded licensing decision.** A repository without a licence grants no permission to reuse its code: "no licence file" means "do not reuse", not "free to use". An AGPL tool may run in CI, but its code must never be bundled into the shipped wallet. (docs/registry-maintenance.md:258-264, docs/CREDITS.md)
- **The Android app is watch-only: no on-device creation, no vault, no send, no biometrics.** Android send, sign and broadcast are not implemented. (docs/android-wallet/ANDROID-GUIDE.md:32-40, docs/sample-requests.md:55)
- **Wallet templates T1–T4 are build-time configurations: chains, allowedChains, features off.** allowedChains restricts the receive and send pickers, Add Token and watch-only chain lists, Networks toggles and enabled-chains state, and clamps a vault imported from a wider build; a stored enabled-chains list still wins over the template default. A template never changes derivation, signing or broadcast policy. Template verification: npm ci, npm run build exit 0, then flows in a real browser with a disposable vault — create and import, balance load, receive QR renders, send reaches review without broadcast, the merchant template /send renders the template notice, swap reaches a quote for power user only. (docs/04-wallet-generation)

## Providers, broadcast and tokens

- **BTC completeness rule: only advertise send after fee, UTXO, sign, broadcast and confirm all work.** (docs/wallet-reference-map.md L160)
- **Mainnet providers: BTC Electrum over secure WebSocket or a secured proxy, or an HTTP REST indexer; ETH viem createPublicClient on mainnet, chain ID 1; TRX TronGrid `https://api.trongrid.io`; TON TonCenter mainnet `https://toncenter.com/api/v2/jsonRPC`.** TronScan is a separate provider with separate keys; do not conflate it with TronGrid. (docs/wallet-reference-map.md L175)
- **Mainnet-first: mainnet is primary, testnets never default or fallback.** A failed mainnet call reports "unavailable", never silently falls back to testnet. No user-facing network switch by default. A mainnet address is never shown alongside a testnet address as interchangeable. (docs/adr/0003-mainnet-first.md L35, L38)
- **EVM broadcast is live since the first send 2026-11-29 (OP Mainnet). Non-EVM broadcast stays disabled; TON is receive-only.** Non-EVM sends construct and sign offline and stop; the screens say "Send signed — not broadcast". (DECISIONS §73)
- **The broadcast path is single-tap.** The earlier two-step "Sign offline" then "Send now" flow is gone. (DECISIONS §73)
- **Balances use up to 3 RPC endpoints per chain with fallbacks; a custom endpoint per chain is at most 3 total.** (docs/HOW-IT-WORKS.md:178-184)
- **Non-EVM adapters throw BROADCAST_DISABLED_MESSAGE.** (docs/HOW-IT-WORKS.md:130-140)
- **Track looks up a transaction by hash on BTC, ETH, TRX and TON, plus others via adapters.** (docs/HOW-IT-WORKS.md:212-216)
- **Provider failover must not move requests to an unintended network.** Reject a fallback to mainnet or another network. (docs/android-wallet/ANDROID-GUIDE.md:2242-2264)
- **TRON fee is bandwidth plus energy, not gas: energy 100 SUN per unit (0.0001 TRX), bandwidth 1,000 SUN per byte.** fee_limit is a caller-supplied cap, not a computed fee. Never call estimateenergy (unsupported on TronGrid); use a triggerconstantcontract dry-run. (docs/archive/mainnet-gap-assessment.md:236-238, docs/mainnet/MAINNET-GUIDE.md:2181-2752)
- **SIGNING_CHAINS: all EVM_TX_CHAINS (16 EVM chains including ETH and BSC) plus btc, trx, ton and sol.** Any other chain shows an honest unavailable state. (docs/SEND-FLOW.md:240-244)
- **SOL sending: the old Wallet Core 4.9.3 Solana signer returned an encoded transaction that was not a valid Solana wire transaction, and was replaced with @solana/web3.js.** send.ts signs with SolTransaction, parses back with SolTransaction.from plus verifySignatures. The old defect is recorded in send.ts:4766 as history. SPL sends support the standard Token program only; Token-2022 mints are not supported (send.ts:5136). For token enumeration, querying the original Token Program does not enumerate both programmes — include Token-2022 where relevant; an empty result under one filter is not proof of no other holdings. (docs/TOKEN-EVERYWHERE-PROGRAMME.md:282-290, docs/06-tracking)
- **ERC-20 token sending covers 60 EVM-transaction chains. Filecoin (evmChainId 314) has no native send and no token standard.** (docs/TOKEN-EVERYWHERE-PROGRAMME.md:272-276, docs/EXPANSION-PROGRAMME.md:75-77)
- **Offline signing covers 64 chains (60 EVM-transaction plus BTC, TRX, TON and SOL).** (docs/EXPANSION-PROGRAMME.md:75-77)
- **fetchJettonWalletAddress (TonAPI): wallet_address is an object, raw 0: form; 404 returns null.** (docs/TOKEN-EVERYWHERE-PROGRAMME.md:126-128)
- **deriveAssociatedTokenAddress is pure PDA math, verified against a @solana/spl-token oracle on 3 vectors.** (docs/TOKEN-EVERYWHERE-PROGRAMME.md:126-128)
- **1RPC and Blockstream Esplora were removed from the live-services list 2026-12-01.** Esplora is a study reference only; the BTC adapter uses mempool.space. (docs/REFERENCES.md:79-81)
- **The wallet calls RPC providers directly from the browser, so each must be keyless and CORS-open or the call fails in the browser.** (docs/REFERENCES.md:85-87)
- **The reference implementation creates wallet material and derives public addresses only.** It does not track, reconcile, send or broadcast. (docs/REFERENCES.md:97-99)
- **Do not treat a version range as a tested dependency graph: only the pin is evidence.** (docs/wallet-reference-map.md)
- **DEFAULT_TOKENS has 23 entries; the 23rd is Starknet ETH, payment-picker only, not a dashboard row.** (docs/HOW-IT-WORKS.md:316-320)
- **Trust Wallet Assets are presentation metadata, not settlement evidence.** (docs/wallet-reference-map.md)
- **The web starter derives in-browser from extended public keys only: not a signing capability, and must not be presented as signing coverage.** (docs/wallet-reference-map.md)
- **A chain was added only on the bar of two independent keyless endpoints, both answering live.** (docs/UI-UX-FIXES-PROGRAMME.md:64-66)
- **RPC backup and failover: automatic failover plus manual custom RPC (https only, never keyed).** A backup can be promoted to primary for one chain or for all chains. (docs/HOW-IT-WORKS.md)
- **Upstream additions: OKX JS Wallet SDK is a Solana adapter reference only (PR4), do not install the whole SDK; TON SDK / WalletKit: do not silently migrate the pinned V4R2 profile to V5R1; Phantom Connect SDK is recovery-path compatibility ONLY, never an on-device vault, never a dependency of the local build.** Trust Wallet Core 4.9.3 is the reference catalogue plus first engine (registry snapshot 168 rows, file SHA-256 recorded). A registry row is not app coverage. The 168-chain figure traces to upstream Trust Wallet Core (no 168-entry registry exists in this repo): reuse it, never present it as counted here. (docs/wallet-reference-map.md L388, docs/README-MARKETING-PROGRAMME.md:220-224)
