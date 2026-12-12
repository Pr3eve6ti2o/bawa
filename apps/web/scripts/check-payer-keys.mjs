#!/usr/bin/env node
// Build-time guard: the payer history keys (Ankr for Base, NodeReal
// for BSC) must be present at build time or the shipped bundle
// cannot check those payments — the payer page then fails every
// check with a generic error and zero history requests. That is
// exactly what happened on 2026-12-10: republishes shipped without
// the keys because the build shell had no VITE_* vars and no .env
// file, and nothing in the build said so.
//
// Default mode prints a loud warning and exits 0 — a keyless build
// is still legitimate for development and CI. A production
// republish sets BAWA_REQUIRE_PAYER_KEYS=1, which makes missing
// payer keys fail the build (exit 1) before anything ships.
// Buy-provider, Relay-proxy and price-feed configuration presence
// is also reported, by NAME only and warn-only: unconfigured is a
// legitimate honest state for those, but a republish should record
// it rather than drop a configured key silently (the same key-loss
// class). Never prints a value: only variable names are checked,
// in process.env and in the apps/web env files Vite actually loads
// for a production build (.env, .env.local, .env.production,
// .env.production.local, later files overriding earlier ones, an
// empty override blanking the value, process.env overriding all).
// Checking only .env would pass a build whose .env.local blanks the
// keys, and fail one whose keys live only in .env.local.
import { existsSync, readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const appRoot = join(dirname(fileURLToPath(import.meta.url)), '..');
const payerNames = ['VITE_ANKR_API_KEY', 'VITE_NODEREAL_API_KEY'];
const buyNames = [
  'VITE_RAMP_HOST_API_KEY',
  'VITE_MOONPAY_API_KEY',
  'VITE_ONRAMPER_API_KEY',
  'VITE_BANXA_PARTNER_REF',
  'VITE_MERCURYO_WIDGET_ID',
  'VITE_COINBASE_ONRAMP_APP_ID',
  'VITE_RELAY_PROXY_URL',
];
const priceNames = [
  'VITE_PRICE_FEED_STREAM',
  'VITE_PRICE_FEED_PUBLIC_RPC',
  'VITE_SOLANA_RPC_WS_URL',
  'VITE_EVM_RPC_WS_URL',
];
const values = new Map();
for (const file of ['.env', '.env.local', '.env.production', '.env.production.local']) {
  const envPath = join(appRoot, file);
  if (!existsSync(envPath)) continue;
  for (const line of readFileSync(envPath, 'utf8').split('\n')) {
    const m = line.match(/^\s*(?:export\s+)?(VITE_[A-Z0-9_]+)\s*=\s*(.*)$/);
    if (m === null) continue;
    values.set(m[1], m[2].trim().replace(/^["']|["']$/g, '').trim());
  }
}
for (const name of [...payerNames, ...buyNames, ...priceNames]) {
  if (typeof process.env[name] === 'string') {
    values.set(name, process.env[name].trim());
  }
}
const present = new Set(
  [...values.entries()].filter(([, value]) => value !== '').map(([name]) => name),
);
const missing = payerNames.filter((name) => !present.has(name));
const strict = ['1', 'true'].includes(
  (process.env.BAWA_REQUIRE_PAYER_KEYS ?? '').trim().toLowerCase(),
);
if (missing.length > 0) {
  console.warn(
    `[payer-keys] WARNING: ${missing.join(', ')} not set — the built bundle will NOT be able to check ` +
      `Base (Ankr) or BSC (NodeReal) payments; the payer page shows a generic error and issues no ` +
      `history requests. Set the key(s) in apps/web/.env or the build environment before a production republish.`,
  );
} else {
  console.log('[payer-keys] Ankr + NodeReal history keys present at build time.');
}
const report = (label, names) => {
  const set = names.filter((name) => present.has(name));
  const unset = names.filter((name) => !present.has(name));
  console.log(
    `[payer-keys] ${label} set: ${set.length > 0 ? set.join(', ') : '(none)'}; ` +
      `not set: ${unset.length > 0 ? unset.join(', ') : '(none)'}.`,
  );
};
report('Buy/Relay config', buyNames);
report('Price-feed config (stream defaults to cex when unset)', priceNames);
if (strict && missing.length > 0) {
  console.error(
    '[payer-keys] BAWA_REQUIRE_PAYER_KEYS is set and payer keys are missing — failing the build.',
  );
  process.exit(1);
}
