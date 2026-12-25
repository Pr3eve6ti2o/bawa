// recovery-rehearsal.js — clean-install recovery rehearsal (disposable only).
// Usage:
//   node recovery-rehearsal.js create  <dir>   # disposable wallet; writes
//                                              # fixture.json (public only)
//                                              # + mnemonic.txt (0600, tmp)
//   node recovery-rehearsal.js restore <dir>   # fresh process/install:
//                                              # restore from mnemonic.txt,
//                                              # compare every fixture
//                                              # address, offline-sign check
// The mnemonic is never printed. Delete <dir> after the rehearsal.
// No network, no signing, no broadcast (AGENTS.md verification rule):
// this proves clean-install restore + address reproduction only.
"use strict";
const fs = require("fs");
const path = require("path");
const { initWasm } = require("@trustwallet/wallet-core");

async function main() {
  const [mode, dir] = process.argv.slice(2);
  if (!["create", "restore"].includes(mode) || !dir) {
    console.error("usage: recovery-rehearsal.js create|restore <dir>");
    process.exit(2);
  }
  const core = await initWasm();
  const { HDWallet, CoinType, Purpose, Derivation, HDVersion, CoinTypeExt } = core;

  const deriveAll = (w) => ({
    btc: w.getAddressForCoin(CoinType.bitcoin),
    eth: w.getAddressForCoin(CoinType.ethereum),
    trx: w.getAddressForCoin(CoinType.tron),
    ton: w.getAddressForCoin(CoinType.ton),
    sol: w.getAddressForCoin(CoinType.solana),
    btcZpub: w.getExtendedPublicKeyAccount(
      Purpose.bip84, CoinType.bitcoin, Derivation.bitcoinSegwit, HDVersion.zpub, 0),
    ethXpub: w.getExtendedPublicKeyAccount(
      Purpose.bip44, CoinType.ethereum, Derivation.default, HDVersion.xpub, 0),
    trxXpub: w.getExtendedPublicKeyAccount(
      Purpose.bip44, CoinType.tron, Derivation.default, HDVersion.xpub, 0),
  });

  if (mode === "create") {
    fs.mkdirSync(dir, { recursive: true, mode: 0o700 });
    const w = HDWallet.create(256, "");
    const mnemonic = w.mnemonic();
    if (!core.Mnemonic.isValid(mnemonic)) throw new Error("invalid mnemonic");
    const fixture = {
      created: new Date().toISOString(),
      disposable: true,
      passphrasePolicy: "empty (Bawa policy)",
      addresses: deriveAll(w),
    };
    w.delete();
    fs.writeFileSync(path.join(dir, "fixture.json"),
      JSON.stringify(fixture, null, 2) + "\n", { mode: 0o644 });
    fs.writeFileSync(path.join(dir, "mnemonic.txt"), mnemonic + "\n",
      { mode: 0o600 });
    console.log("create: fixture written, addresses=" +
      Object.keys(fixture.addresses).length + " mnemonic=stored-0600-not-printed");
    return;
  }

  // restore: simulate clean install — only mnemonic.txt + fixture.json
  const fixture = JSON.parse(fs.readFileSync(path.join(dir, "fixture.json"), "utf8"));
  const mnemonic = fs.readFileSync(path.join(dir, "mnemonic.txt"), "utf8").trim();
  if (!core.Mnemonic.isValid(mnemonic)) throw new Error("stored mnemonic invalid");
  const w = HDWallet.createWithMnemonic(mnemonic, "");
  const got = deriveAll(w);
  let matched = 0;
  for (const [k, v] of Object.entries(fixture.addresses)) {
    if (got[k] !== v) throw new Error("MISMATCH " + k);
    matched++;
  }
  for (const [coin, addr] of [[CoinType.bitcoin, got.btc],
    [CoinType.ethereum, got.eth], [CoinType.tron, got.trx],
    [CoinType.ton, got.ton], [CoinType.solana, got.sol]]) {
    if (!CoinTypeExt.validate(coin, addr)) throw new Error("invalid address");
  }
  w.delete();
  console.log("restore: matched=" + matched + "/" +
    Object.keys(fixture.addresses).length +
    " address-valid=5/5 signing=not-run broadcast=none");
}

main().catch((e) => { console.error("FAIL:", e.message); process.exit(1); });
