// derive-daemon.js — persistent public-only Trust Wallet Core derivation daemon.
// JSONL request: {"chain":"btc|eth|trx|ltc|doge|bsc|matic|arb|op|base|avax|gnosis|celo|linea|mantle|scroll|opbnb|metis|aurora|fantom","xpub":"...","index":5}
// Optional "branch": 0 (receiving, default) or 1 (change). Any other value
// is a bad request. The branch selects the BIP-44 change component only;
// purpose, coin type and account stay fixed per chain (M-41).
// TON and SOL have no xpub and are not supported here (see derive.js).
// JSONL response: {"ok":true,"address":"..."} or {"ok":false,"error":"..."}
// Startup: {"ready":true}
// Extended keys are validated via the shared module before any per-request WASM call.
const { initWasm } = require("@trustwallet/wallet-core");
const readline = require("readline");
const { Transform } = require("stream");
const { validateAccountKey, redact } = require("./extended-key");

const CHAINS = Object.create(null);
CHAINS.btc = (coin) => coin.bitcoin;
CHAINS.eth = (coin) => coin.ethereum;
CHAINS.trx = (coin) => coin.tron;
CHAINS.ltc = (coin) => coin.litecoin;
CHAINS.doge = (coin) => coin.dogecoin;
CHAINS.bsc = (coin) => coin.smartChain;
CHAINS.matic = (coin) => coin.polygon;
CHAINS.arb = (coin) => coin.arbitrum;
CHAINS.op = (coin) => coin.optimism;
CHAINS.base = (coin) => coin.base;
CHAINS.avax = (coin) => coin.avalancheCChain;
CHAINS.gnosis = (coin) => coin.xdai;
CHAINS.celo = (coin) => coin.celo;
CHAINS.linea = (coin) => coin.linea;
CHAINS.mantle = (coin) => coin.mantle;
CHAINS.scroll = (coin) => coin.scroll;
CHAINS.opbnb = (coin) => coin.opBNB;
CHAINS.metis = (coin) => coin.metis;
CHAINS.aurora = (coin) => coin.aurora;
CHAINS.fantom = (coin) => coin.fantom;

const EVM_PATH = (branch, i) => `m/44'/60'/0'/${branch}/${i}`;
const PATHS = Object.create(null);
PATHS.btc = (branch, i) => `m/84'/0'/0'/${branch}/${i}`;
PATHS.eth = EVM_PATH;
PATHS.trx = (branch, i) => `m/44'/195'/0'/${branch}/${i}`;
PATHS.ltc = (branch, i) => `m/84'/2'/0'/${branch}/${i}`;
PATHS.doge = (branch, i) => `m/44'/3'/0'/${branch}/${i}`;
PATHS.bsc = EVM_PATH;
PATHS.matic = EVM_PATH;
PATHS.arb = EVM_PATH;
PATHS.op = EVM_PATH;
PATHS.base = EVM_PATH;
PATHS.avax = EVM_PATH;
PATHS.gnosis = EVM_PATH;
PATHS.celo = EVM_PATH;
PATHS.linea = EVM_PATH;
PATHS.mantle = EVM_PATH;
PATHS.scroll = EVM_PATH;
PATHS.opbnb = EVM_PATH;
PATHS.metis = EVM_PATH;
PATHS.aurora = EVM_PATH;
PATHS.fantom = EVM_PATH;

const ALLOWED_CHAINS = new Set([
  "btc", "eth", "trx", "ltc", "doge",
  "bsc", "matic", "arb", "op", "base", "avax", "gnosis", "celo", "linea",
  "mantle", "scroll", "opbnb", "metis", "aurora", "fantom",
]);
const MAX_XPUB_LENGTH = 200;
const MAX_LINE_LENGTH = 4096;
const MAX_INDEX = 2147483647;

let replyRl = null;
let waitingForDrain = false;

function onStdoutDrain() {
  waitingForDrain = false;
  if (replyRl) replyRl.resume();
}

function reply(obj) {
  let flushed;
  try {
    flushed = process.stdout.write(JSON.stringify(obj) + "\n");
  } catch {
    // A synchronously failed write (e.g. a destroyed stdout stream)
    // must not become an uncaught exception; see the stdio error
    // handlers below.
    process.exit(1);
  }
  if (flushed) return;

  if (replyRl) replyRl.pause();
  if (waitingForDrain) return;

  waitingForDrain = true;
  process.stdout.once("drain", onStdoutDrain);
}

function fail(msg) {
  reply({ ok: false, error: redact(msg) });
}

// A broken stdio pipe must end the daemon cleanly, not crash it with an
// uncaught EPIPE exception (T45 F-T45-2). Exit 1, not 0: the daemon can
// no longer serve, so a supervisor with Restart=on-failure relaunches
// it — the same exit code the uncaught crash produced, minus the stack
// trace. No logging here: stderr may itself be broken, and logging to a
// broken stream can throw again. (Astra's re-audit suggested exit 0 for
// a peer disconnect; exit 1 was kept so the documented
// Restart=on-failure recovery model and the pre-existing exit code are
// unchanged — only the uncaught-exception crash is removed.)
process.stdout.on("error", () => process.exit(1));
process.stdin.on("error", () => process.exit(1));

(async () => {
  const core = await initWasm();
  // Bound input accumulation per line: readline only sees a line after it has
  // buffered it, so cap the bytes of the current UNTERMINATED line on the byte
  // stream itself. A line that does terminate (its newline arrives in the same
  // chunk) is left to the line-length check below, which replies and keeps the
  // daemon up; only a line that keeps growing without a newline is cut off,
  // with one reply, by destroying stdin.
  let cappedLineBytes = 0;
  let cappedOverLimit = false;
  const cappedInput = new Transform({
    transform(chunk, encoding, callback) {
      if (cappedOverLimit) return callback();
      let start = 0;
      for (;;) {
        const newline = chunk.indexOf(10, start);
        cappedLineBytes += (newline === -1 ? chunk.length : newline) - start;
        if (newline === -1) break;
        cappedLineBytes = 0;
        start = newline + 1;
      }
      if (cappedLineBytes > MAX_LINE_LENGTH) {
        cappedOverLimit = true;
        const rejectFragment = () => {
          fail("request too large");
          process.stdin.destroy();
          callback();
        };
        if (start === 0) return rejectFragment();

        // Readline may be paused for stdout backpressure, so wait for the
        // complete prefix to be consumed before rejecting the fragment.
        let prefixBytes = this.readableLength + start;
        const onPrefixData = (data) => {
          prefixBytes -= data.length;
          if (prefixBytes > 0) return;
          this.removeListener("data", onPrefixData);
          rejectFragment();
        };
        this.on("data", onPrefixData);
        this.push(chunk.subarray(0, start));
        return;
      }
      callback(null, chunk);
    },
  });
  process.stdin.pipe(cappedInput);
  const rl = readline.createInterface({ input: cappedInput, terminal: false });
  replyRl = rl;
  reply({ ready: true });

  if (waitingForDrain) rl.pause();

  rl.on("line", (line) => {
    try {
      if (Buffer.byteLength(line, "utf8") > MAX_LINE_LENGTH) return fail("request too large");
      if (!line.trim()) return fail("bad json");

      let req;
      try { req = JSON.parse(line); } catch { return fail("bad json"); }

      const { chain, xpub, index, branch: branchRaw } = req || {};
      // Branch defaults to receiving (0). Only the integers 0 and 1 are
      // accepted: a non-integer, out-of-range or wrong-type branch is a bad
      // request, never a silent receiving-branch default (M-41).
      const branch = branchRaw === undefined ? 0 : branchRaw;
      if (
        !ALLOWED_CHAINS.has(chain) ||
        typeof xpub !== "string" || !xpub.trim() || xpub.length > MAX_XPUB_LENGTH ||
        !Number.isInteger(index) || index < 0 || index > MAX_INDEX ||
        !Number.isInteger(branch) || (branch !== 0 && branch !== 1)
      ) return fail("bad request");

      const validation = validateAccountKey(xpub.trim(), chain);
      if (!validation.ok) return fail(validation.message);

      const coin = CHAINS[chain](core.CoinType);
      let pubkey;
      try {
        pubkey = core.HDWallet.getPublicKeyFromExtended(xpub.trim(), coin, PATHS[chain](branch, index));
      } catch (e) {
        return fail("getPublicKeyFromExtended failed: " + (e && e.message));
      }

      // F-006 (see derive.js): TRON's deriveAddressFromPublicKey aborts
      // the WASM runtime on a 33-byte compressed secp256k1 key (keyType
      // 0), so derive.js decompresses and validates the point in plain
      // JS first (trx65) and derives from a fresh 65-byte uncompressed
      // key. This daemon does NOT normalise, and does not need to: the
      // key here comes from getPublicKeyFromExtended, which already
      // returns a 65-byte 0x04 key for TRON — verified first-hand on
      // wallet-core 4.9.3, Node v22.23.4, indices 0 and 1 — i.e. the
      // form trx65 would produce, so the 33-byte boundary cannot arise
      // on this path. (BTC returns a 33-byte key from the same call,
      // and BTC's derive accepts it.) Do not rely on the try/catch
      // below for the F-006 abort: a WASM assertion failure is not a
      // JS exception. The guard is the smoke test, which pins the
      // daemon's TRX derivation (test/smoke.test.js, "daemon derives
      // TRX index 0 after bad requests", index 0 =
      // TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c) — if a future wallet-core
      // changed the returned key form, that test fails loudly.
      let addr;
      try {
        // No trx65 normalisation here: pubkey comes from
        // getPublicKeyFromExtended, already 65 bytes for TRON (docs/02;
        // see the F-006 comment in derive.js).
        addr = core.CoinTypeExt.deriveAddressFromPublicKey(coin, pubkey);
      } catch (e) {
        return fail("deriveAddressFromPublicKey failed: " + (e && e.message));
      } finally {
        try { pubkey.delete(); } catch { /* Best-effort cleanup; ignore delete failures. */ }
      }

      if (!addr || !core.CoinTypeExt.validate(coin, addr)) return fail("derived address failed validation");
      reply({ ok: true, address: addr });
    } catch (e) {
      fail("internal error: " + (e && e.message));
    }
  });

  rl.on("close", () => { process.exitCode = 0; });
  // Destroy stdin too: the capped-input pipe keeps stdin flowing, so closing
  // readline alone no longer drains the event loop.
  // SIGTERM must exit promptly even when stdout is blocked (F-11).
  // process.stdout.destroy() does NOT cancel a pending stdout write:
  // verified first-hand, stdout.destroyed stays false and the pending
  // WriteWrap keeps the event loop alive indefinitely when no client
  // drains the pipe — including writes below the highWaterMark, which
  // never set waitingForDrain. Exit directly; the pending write is to
  // a pipe nobody drains, so it can never complete.
  process.on("SIGTERM", () => {
    process.stdout.removeListener("drain", onStdoutDrain);
    process.stdin.destroy();
    rl.close();
    process.exit(0);
  });
})().catch((e) => { console.error("FATAL: " + redact(e && e.message)); process.exit(1); });
