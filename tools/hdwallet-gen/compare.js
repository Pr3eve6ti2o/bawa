// compare.js — address comparison helper intended for extended public keys.
// Reads XPUB_BTC/ETH/TRX from the file selected by BAWA_ENV_FILE, or the repository-root .env by default.
// NOVA_ENV is a deprecated alias for BAWA_ENV_FILE (warned fallback; both set to different values refuses).
// Prints public addresses only. Private, bad-checksum, bad-version and
// version-detectable wrong-chain inputs are rejected before WASM.
// BTC/ETH/TRX xpubs share version 0488b21e, so an xpub carries no chain tag.
const { initWasm } = require("@trustwallet/wallet-core");
const fs = require("fs");
const path = require("path");
const { validateAccountKey, redact } = require("./extended-key");
const { parseEnvText } = require("./env-file");

const MAX_ENV_BYTES = 65536;
const MAX_VALUE_CHARS = 200;

// Canonical name BAWA_ENV_FILE; NOVA_ENV is accepted during the
// compatibility window with a deprecation warning. Both names set to
// different values refuses to run. Diagnostics name variables only,
// never values. (F-15; same guarded-migration shape as
// BAWA_SECRETS_DIR in tools/make_wallet.py.)
function resolveEnvPath() {
  const fresh = process.env.BAWA_ENV_FILE;
  const legacy = process.env.NOVA_ENV;
  const has = (value) => typeof value === "string" && value.length > 0;
  if (has(fresh) && has(legacy)) {
    if (fresh !== legacy) {
      throw new Error("conflicting env files: BAWA_ENV_FILE and NOVA_ENV are both set to different values; set only one");
    }
    console.error("warning: NOVA_ENV is deprecated; use BAWA_ENV_FILE");
    return fresh;
  }
  if (has(fresh)) return fresh;
  if (has(legacy)) {
    console.error("warning: NOVA_ENV is deprecated; use BAWA_ENV_FILE");
    return legacy;
  }
  // A081: the repository-root .env is a convenience default
  // for public xpubs only. Name it, so the operator can move
  // to an explicit BAWA_ENV_FILE outside the checkout.
  console.error(
    "warning: reading public extended keys from the " +
      "repository-root .env; set BAWA_ENV_FILE to a file " +
      "outside the checkout to keep key material separate"
  );
  return path.join(__dirname, "..", "..", ".env");
}

// Read at most maxBytes bytes; refuse when the file is longer. A stat
// size check alone does not bound the read (F-08): special files such
// as /dev/zero report size 0 while yielding bytes indefinitely.
// T44-F20: open non-blocking and refuse FIFOs/sockets before reading.
// Opening a FIFO for reading blocks until a writer appears, so a
// FIFO .env stalled automated runs indefinitely. Character devices
// such as /dev/zero still go through the capped read, so the F-08
// byte-cap refusal keeps its exact message (that behaviour is pinned
// by tests/negative-inputs.test.mjs).
// T43 r2a Fix 4 (partial): the open is also O_NOFOLLOW, so a symlinked
// .env fails fast instead of opening an unrelated process-readable
// file (c3b §1). A regular-file requirement is deliberately NOT added:
// it would change the pinned /dev/zero refusal into a type error.
function readFileCapped(filePath, maxBytes) {
  let fd;
  try {
    fd = fs.openSync(
      filePath,
      fs.constants.O_RDONLY | fs.constants.O_NONBLOCK | fs.constants.O_NOFOLLOW
    );
  } catch (err) {
    if (err.code === "ELOOP") {
      throw new Error(`env file is a symlink: ${filePath}`, { cause: err });
    }
    throw err;
  }
  try {
    const stat = fs.fstatSync(fd);
    if (stat.isFIFO() || stat.isSocket()) {
      throw new Error(`env file is not a readable file: ${filePath}`);
    }
    const chunks = [];
    let total = 0;
    const buffer = Buffer.alloc(8192);
    for (;;) {
      const n = fs.readSync(fd, buffer, 0, buffer.length, null);
      if (n === 0) break;
      total += n;
      if (total > maxBytes) {
        throw new Error(`env file exceeds ${maxBytes} bytes: ${filePath}`);
      }
      chunks.push(Buffer.from(buffer.subarray(0, n)));
    }
    return Buffer.concat(chunks).toString("utf8");
  } finally {
    fs.closeSync(fd);
  }
}

function addrFromXpub(core, xpub, coin, fullPath) {
  const pubkey = core.HDWallet.getPublicKeyFromExtended(xpub, coin, fullPath);
  try {
    // No trx65 normalisation here: pubkey comes from
    // getPublicKeyFromExtended, already 65 bytes for TRON (docs/02;
    // see the F-006 comment in derive.js).
    return core.CoinTypeExt.deriveAddressFromPublicKey(coin, pubkey);
  } finally {
    pubkey.delete();
  }
}

(async () => {
  const envPath = resolveEnvPath();
  const env = {};
  // The shared .env parser (env-file.js, M-01): one rule for `export`,
  // quoting, indentation and whitespace-before-'=' across the tools, so
  // a file make_wallet.py writes reads back identically here. The
  // per-key checks below (value length, duplicate XPUB) stay here:
  // they are compare.js policy, not parser policy.
  for (const entry of parseEnvText(readFileCapped(envPath, MAX_ENV_BYTES))) {
    const { key, value, line: lineNo } = entry;
    if (value.length > MAX_VALUE_CHARS) {
      throw new Error(`env file line ${lineNo} value for ${key} exceeds ${MAX_VALUE_CHARS} characters`);
    }
    if (
      (key === "XPUB_BTC" || key === "XPUB_ETH" || key === "XPUB_TRX") &&
      Object.prototype.hasOwnProperty.call(env, key)
    ) {
      throw new Error(`env file line ${lineNo} duplicates assignment for ${key}`);
    }
    env[key] = value;
  }
  // Validate every input before initialising WASM or deriving any addresses.
  for (const [chain, xpub] of [
    ["btc", env.XPUB_BTC],
    ["eth", env.XPUB_ETH],
    ["trx", env.XPUB_TRX],
  ]) {
    if (!xpub) throw new Error(`missing ${chain} xpub in ${envPath}`);
    const validation = validateAccountKey(xpub, chain);
    if (!validation.ok) throw new Error(`${chain}: ${validation.message}`);
  }

  const core = await initWasm();
  const { CoinType } = core;
  const jobs = [
    ["btc", env.XPUB_BTC, CoinType.bitcoin, i => `m/84'/0'/0'/0/${i}`],
    ["eth", env.XPUB_ETH, CoinType.ethereum, i => `m/44'/60'/0'/0/${i}`],
    ["trx", env.XPUB_TRX, CoinType.tron, i => `m/44'/195'/0'/0/${i}`],
  ];
  const results = [];
  for (const [chain, xpub, coin, pathFn] of jobs) {
    const addrs = [0, 1, 2].map(i => addrFromXpub(core, xpub, coin, pathFn(i)));
    results.push([chain, addrs]);
  }
  for (const [chain, addrs] of results) {
    console.log(chain, ...addrs);
  }
})().catch(e => {
  console.error("FATAL: " + redact(e.message));
  process.exit(1);
});
