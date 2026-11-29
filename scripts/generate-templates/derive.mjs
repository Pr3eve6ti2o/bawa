// derive.mjs — generated-project derivation wrapper template.
//
// Copied verbatim into each generated CLI wallet project by
// scripts/generate-project.mjs. Derives one address with the repo engine.
// Usage: node derive.mjs <chain> <xpub> [index]
// Public test vectors only in this template; the caller supplies the key.
import { spawnSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const dir = dirname(fileURLToPath(import.meta.url));
const repoTools = join(dir, '..', '..', 'tools', 'hdwallet-gen');
const profile = JSON.parse(readFileSync(join(dir, 'profile.json'), 'utf8'));

// L-24: the chains derive.js supports (tools/hdwallet-gen/derive.js
// ALLOWED_CHAINS, minus btc-change, which is not a profile chain).
// The old guard forwarded any profile chain to derive.js, which
// rejects the ones it does not support with a usage error — TON and
// SOL have no xpub and live elsewhere (derive-ton.js / the app's
// deriveAddresses). The finding's "only btc/eth/trx" is stale:
// derive.js covers the 15 EVM chains plus LTC and DOGE too.
const DERIVABLE_CHAINS = [
  'btc', 'eth', 'trx', 'ltc', 'doge',
  'bsc', 'matic', 'arb', 'op', 'base', 'avax', 'gnosis', 'celo', 'linea',
  'mantle', 'scroll', 'opbnb', 'metis', 'aurora', 'fantom',
];

const [chain, key, indexRaw = '0'] = process.argv.slice(2);
const derivable = profile.chains.filter((c) => DERIVABLE_CHAINS.includes(c));
const usable =
  typeof chain === 'string' &&
  typeof key === 'string' &&
  /^[0-9]+$/.test(indexRaw) &&
  DERIVABLE_CHAINS.includes(chain) &&
  profile.chains.includes(chain);

if (!usable) {
  console.error('Usage: node derive.mjs <chain> <xpub> [index]');
  console.error('Chain must be one of this profile\'s derivable chains: ' +
    derivable.join(', ') +
    '. TON and SOL have no xpub and no derivation route here.');
  process.exitCode = 2;
} else {
  const result = spawnSync(
    process.execPath,
    [join(repoTools, 'derive.js'), chain, indexRaw],
    { cwd: repoTools, input: key + '\n', encoding: 'utf8', timeout: 10000 },
  );
  if (result.error) {
    console.error('derive: could not run the repo engine: ' + result.error.message);
    process.exitCode = 1;
  } else {
    process.stdout.write(result.stdout ?? '');
    process.stderr.write(result.stderr ?? '');
    process.exitCode = result.status ?? 1;
  }
}
