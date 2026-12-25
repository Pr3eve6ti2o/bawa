# Recovery rehearsal record

Sanitised record only: no mnemonic, passphrase, private key or data
key appears here or was printed during the rehearsal.

## 2026-12-25 — clean-install disposable rehearsal (executed)

- Tool: `tools/hdwallet-gen/recovery-rehearsal.js` (`create` then
  `restore`), Trust Wallet Core WASM, Node v22.23.4, empty BIP-39
  passphrase (Bawa policy), 24-word disposable wallet generated
  in-process. Mnemonic written only to a `0600` file in a temp
  fixture directory, never printed, shredded after restore.
- Clean install, twice: two separate fresh directories, each
  `npm ci --ignore-scripts` from `tools/hdwallet-gen` lockfile
  (14 packages). `create` ran in install A; `restore` ran in
  install B (fresh process, fresh `node_modules`), reading only
  the fixture mnemonic + public fixture.
- Result: **matched 8/8** — BTC `bc1quqyz2sr4rmymla40cnx2z9yumvgw2yxmg0uph3`,
  ETH `0xf69668FE7390aE237aAB6e55a0C0f369B6243407`,
  TRX `TUfDEBgVEjg8RZYc8nEonUDHMccuhiAQ13`,
  TON `UQD_w3wu0CrpwRZTI2-UHQGOQssJ2Wi7kviBYKtgk_2mcaJa`,
  SOL `8XDXU6ypTEb4bxCdVt49nBTD9uULmZjkCiCMGzfqAuvb`,
  plus BTC zpub / ETH xpub / TRX xpub reproduced exactly.
  Address validation 5/5.
- Signing: **NOT-RUN** (verification does not sign, per AGENTS.md);
  broadcast: none. The testnet signing check in docs/08 remains
  an unexecuted gate — this record does not claim it.
- Scope limit: this proves clean-install restore reproduces the
  recorded public addresses for a disposable wallet. It does not
  prove recovery of any real/funded wallet, hardware-signer
  recovery, or spending.
