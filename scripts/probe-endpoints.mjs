// probe-endpoints.mjs — scheduled endpoint + browser-CORS probe for
// the chain registry (audit rows A053/A060, 2026-12-26).
//
// Reads registry/chains.json and, for every rpcEndpoint (or the
// --chains subset), records:
//   - CORS preflight: OPTIONS with an Origin header; the
//     access-control-allow-origin value (browser wallets need it).
//   - Liveness: POST eth_chainId for EVM chains (evmChainId set),
//     GET otherwise; HTTP status plus a short body class.
// No keys, no credentials, dummy origin only. Exit code is non-zero
// when any probed endpoint fails liveness or lacks CORS, so a
// scheduled run surfaces drift instead of a dated one-off probe.
//
// Usage:
//   node scripts/probe-endpoints.mjs [--chains ronin,zetachain]
//     [--limit N] [--timeout-ms 8000] [--json]

import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

export function classifyProbe({ status, allowOrigin, bodyClass }) {
  const live = status >= 200 && status < 500 && bodyClass !== 'unreachable';
  const cors = typeof allowOrigin === 'string' && allowOrigin.length > 0;
  return { live, cors, ok: live && cors };
}

export function probeTargets(chains, onlyIds) {
  const targets = [];
  for (const chain of chains) {
    if (onlyIds && !onlyIds.includes(chain.id)) continue;
    for (const url of chain.rpcEndpoints ?? []) {
      targets.push({ chainId: chain.id, evm: chain.evmChainId != null, url });
    }
  }
  return targets;
}

/**
 * Bounded-concurrency map preserving input order. The registry has
 * ~191 endpoints; probing sequentially at an 8s timeout can outrun
 * the scheduled workflow window, so the schedule runs 12 at a time
 * (wave 2, A053). Order is preserved so reports diff cleanly.
 */
export async function mapWithConcurrency(items, limit, worker) {
  const results = new Array(items.length);
  let nextIndex = 0;
  const runners = Array.from(
    { length: Math.max(1, Math.min(limit, items.length)) },
    async () => {
      while (nextIndex < items.length) {
        const index = nextIndex;
        nextIndex += 1;
        results[index] = await worker(items[index], index);
      }
    },
  );
  await Promise.all(runners);
  return results;
}

async function probeOne(target, timeoutMs) {
  const signal = AbortSignal.timeout(timeoutMs);
  let allowOrigin = null;
  let status = 0;
  let bodyClass = 'unreachable';
  try {
    const preflight = await fetch(target.url, {
      method: 'OPTIONS',
      headers: {
        Origin: 'https://probe.invalid',
        'Access-Control-Request-Method': 'POST',
      },
      signal,
    });
    allowOrigin = preflight.headers.get('access-control-allow-origin');
  } catch {
    // Preflight failure is recorded through allowOrigin staying null.
  }
  try {
    const response = target.evm
      ? await fetch(target.url, {
          method: 'POST',
          headers: { 'content-type': 'application/json' },
          body: JSON.stringify({
            jsonrpc: '2.0',
            id: 1,
            method: 'eth_chainId',
            params: [],
          }),
          signal: AbortSignal.timeout(timeoutMs),
        })
      : await fetch(target.url, {
          method: 'GET',
          signal: AbortSignal.timeout(timeoutMs),
        });
    status = response.status;
    const text = await response.text();
    bodyClass = text.includes('"result"')
      ? 'json-rpc-result'
      : text.includes('"error"')
        ? 'json-rpc-error'
        : 'other';
  } catch {
    bodyClass = 'unreachable';
  }
  return { ...target, status, allowOrigin, bodyClass, ...classifyProbe({ status, allowOrigin, bodyClass }) };
}

async function main(argv) {
  const args = argv.slice(2);
  const value = (name) => {
    const index = args.indexOf(name);
    return index >= 0 ? args[index + 1] : undefined;
  };
  const onlyIds = value('--chains')?.split(',').filter(Boolean);
  const limit = Number(value('--limit') ?? Infinity);
  const timeoutMs = Number(value('--timeout-ms') ?? 8000);
  const registryPath = join(
    dirname(fileURLToPath(import.meta.url)),
    '..',
    'registry',
    'chains.json',
  );
  const parsed = JSON.parse(readFileSync(registryPath, 'utf8'));
  const chains = Array.isArray(parsed) ? parsed : parsed.chains;
  const targets = probeTargets(chains, onlyIds).slice(0, limit);
  const concurrency = Number(value('--concurrency') ?? 12);
  const results = await mapWithConcurrency(
    targets,
    Number.isSafeInteger(concurrency) && concurrency > 0 ? concurrency : 12,
    (target) => probeOne(target, timeoutMs),
  );
  const failed = results.filter((result) => !result.ok);
  if (args.includes('--json')) {
    console.log(JSON.stringify({ probed: results.length, failed: failed.length, results }, null, 2));
  } else {
    for (const result of results) {
      console.log(
        `${result.ok ? 'OK  ' : 'FAIL'} ${result.chainId} ${result.url} status=${result.status} cors=${result.allowOrigin ?? 'none'} body=${result.bodyClass}`,
      );
    }
    console.log(`probed ${results.length}, failed ${failed.length}`);
  }
  process.exitCode = failed.length > 0 ? 1 : 0;
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  await main(process.argv);
}
