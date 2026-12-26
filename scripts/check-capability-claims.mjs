// check-capability-claims.mjs — re-derive capability counts and
// guard the barred runtime-cells claim (audit A045 + A047,
// 2026-12-26).
//
// A047: the registry capability counts are re-derived from
// registry/capabilities.json on every run and compared with the
// counts the guide quotes (95 chains; balance 94, history 34,
// fee-quote 3, plan-transfer 69, local-sign 69,
// verify-signature 3 IMPLEMENTED_AND_VERIFIED; the four runtime
// chains btc/eth/trx/ton give fee/plan/sign/verify 3/4/4/3).
// If the registry moves, this check fails until the guide counts
// are updated in the same change — counts are never quoted from
// memory.
//
// A045: the "220/220 runtime cells" figure was 22 chains x 10
// operations arithmetic with no defining test, and is barred from
// the guide. This check fails if that claim (in either spacing)
// reappears in README/docs/registry text. The barred string is
// assembled at runtime so this file does not itself contain it.
//
// Run: node scripts/check-capability-claims.mjs
import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
let failures = 0;
const fail = (message) => {
  failures += 1;
  console.error(`check-capability-claims: ${message}`);
};

// --- A047: re-derive registry counts ---
const capabilities = JSON.parse(
  readFileSync(join(root, 'registry/capabilities.json'), 'utf8'),
);
const chainSupport = capabilities.chainSupport ?? {};
const chains = Object.keys(chainSupport);
const operations = [
  'create',
  'derive',
  'restore',
  'receive',
  'balance',
  'history',
  'fee-quote',
  'plan-transfer',
  'local-sign',
  'verify-signature',
];
const verifiedCount = (op, subset = chains) =>
  subset.filter(
    (chain) =>
      chainSupport[chain]?.operations?.[op] ===
      'IMPLEMENTED_AND_VERIFIED',
  ).length;

const expected = {
  chains: 95,
  create: 95,
  derive: 95,
  restore: 95,
  receive: 95,
  balance: 94,
  history: 34,
  'fee-quote': 3,
  'plan-transfer': 69,
  'local-sign': 69,
  'verify-signature': 3,
};
if (chains.length !== expected.chains) {
  fail(`chainSupport has ${chains.length} chains, guide quotes ${expected.chains}`);
}
for (const op of operations) {
  const actual = verifiedCount(op);
  if (actual !== expected[op]) {
    fail(
      `${op}: registry re-derives ${actual} IMPLEMENTED_AND_VERIFIED, guide quotes ${expected[op]}`,
    );
  }
  const missing = chains.filter(
    (chain) => chainSupport[chain]?.operations?.[op] === undefined,
  );
  if (missing.length > 0) {
    fail(`${op}: missing operation entry for ${missing.join(', ')}`);
  }
}

// Runtime-adapter subset: fee/plan/sign/verify on btc/eth/trx/ton.
const runtimeChains = ['btc', 'eth', 'trx', 'ton'];
const runtimeExpected = {
  'fee-quote': 3,
  'plan-transfer': 4,
  'local-sign': 4,
  'verify-signature': 3,
};
for (const [op, count] of Object.entries(runtimeExpected)) {
  const actual = verifiedCount(op, runtimeChains);
  if (actual !== count) {
    fail(
      `runtime subset ${op}: re-derives ${actual}/4, expected ${count}/4`,
    );
  }
}

// --- A045: barred claim guard ---
const barred = ['220', '220'].join('/');
const barredSpaced = ['220', '220'].join(' / ');
const scanRoots = ['README.md', 'docs', 'registry', 'WALLET_BUILDER.md'];
const textExtensions = new Set(['.md', '.json', '.txt', '.yaml', '.yml']);
function scan(path) {
  const stat = statSync(path);
  if (stat.isDirectory()) {
    for (const entry of readdirSync(path)) scan(join(path, entry));
    return;
  }
  const dot = path.lastIndexOf('.');
  if (!textExtensions.has(path.slice(dot))) return;
  const text = readFileSync(path, 'utf8');
  if (text.includes(barred) || text.includes(barredSpaced)) {
    fail(
      `${path.slice(root.length + 1)} contains the barred runtime-cells claim; ` +
        'quote per-operation counts from registry/capabilities.json instead',
    );
  }
}
for (const entry of scanRoots) scan(join(root, entry));

if (failures > 0) {
  console.error(`check-capability-claims: ${failures} failure(s)`);
  process.exit(1);
}
console.log(
  'check-capability-claims: registry counts re-derived ' +
    `(95 chains; balance ${verifiedCount('balance')}, history ${verifiedCount('history')}, ` +
    `fee-quote ${verifiedCount('fee-quote')}, plan-transfer ${verifiedCount('plan-transfer')}, ` +
    `local-sign ${verifiedCount('local-sign')}, verify-signature ${verifiedCount('verify-signature')}); ` +
    'barred claim absent',
);
