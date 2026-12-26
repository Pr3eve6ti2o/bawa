// ENS name resolution for the Send recipient field (P2-A, M1).
//
// An EVM recipient may be a raw 0x address or an ENS name
// (vitalik.eth). Names resolve against the Ethereum mainnet ENS
// registry through the same pinned public RPC the ETH adapter uses
// (https://ethereum-rpc.publicnode.com) — no new dependency: viem
// 2.58.0 is already in the bundle, and its public client carries
// getEnsAddress. Probe-proven 2026-11-28 from loud-stone:
// vitalik.eth -> 0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045 in 112 ms;
// an unregistered name returns null (not an error), which is the
// "Invalid address" case.
//
// Only `.eth` names are accepted: ENSIP-15 normalisation and the
// registry live on mainnet, and every other TLD would need a
// per-TLD resolver decision the owner has not made. A name is
// resolved to an address, and the SEND always uses the resolved
// address — the name itself is never a transaction destination.
//
// Successful resolutions are cached per session: a name does not
// change hands mid-session, and the debounced field plus the submit-path
// validation would otherwise resolve the same name twice. Failures are
// never cached (Lane B L13): a transient RPC failure or a name
// registered mid-session must resolve on the next attempt, not stay
// failed until reload.
import { createPublicClient, http, type PublicClient } from 'viem';
import { mainnet } from 'viem/chains';

/** Pinned Ethereum mainnet RPC for ENS reads (same host as the ETH adapter). */
export const ENS_RPC_URL = 'https://ethereum-rpc.publicnode.com';
/** Second independent RPC: resolution requires both to agree (A040). */
export const ENS_RPC_URL_SECONDARY = 'https://eth.drpc.org';

export type EnsResolution =
  | { ok: true; address: `0x${string}` }
  | { ok: false };

/** The only client capability resolution needs — injectable for tests. */
export type EnsClient = Pick<PublicClient, 'getEnsAddress'>;

export type EnsDeps = {
  client?: EnsClient;
  clients?: EnsClient[];
};

/**
 * Whether the value looks like an ENS name (`.eth`, no spaces, not a
 * 0x address). ASCII labels only: a unicode name is not resolved and
 * fails validation as an invalid address instead of being guessed at.
 */
export function isEnsName(value: string): boolean {
  // Iter49: bound before trim or regex — a DNS name is at
  // most 253 chars, each label at most 63.
  if (value.length > 253) return false;
  const trimmed = value.trim();
  if (trimmed.length === 0 || trimmed.startsWith('0x')) return false;
  if (/\s/.test(trimmed)) return false;
  return /^[a-z0-9-]{1,63}(\.[a-z0-9-]{1,63})*\.eth$/i.test(trimmed);
}

const cache = new Map<string, Promise<EnsResolution>>();
// Iter49: successful resolutions are cached per session,
// but the cache itself is capped; the oldest entry drops.
const ENS_CACHE_MAX = 1_000;

function createEnsClient(url: string = ENS_RPC_URL): EnsClient {
  return createPublicClient({
    chain: mainnet,
    // 10 s timeout, pinned explicitly (viem's default is also 10 s, so a
    // viem upgrade cannot silently leave a hung resolution — Lane B L13).
    transport: http(url, { retryCount: 0, timeout: 10_000 }),
  });
}

/**
 * Resolve an ENS name to its address. Returns ok:false for an
 * unregistered name AND for any read failure (dead RPC, bad name):
 * the caller cannot tell those apart from the registry, and both
 * mean "do not send to this name". The name is lowercased first —
 * ENS names are case-insensitive.
 */
export async function resolveEnsName(
  name: string,
  deps: EnsDeps = {},
): Promise<EnsResolution> {
  if (!isEnsName(name)) return { ok: false };
  const normalized = name.trim().toLowerCase();
  const cached = cache.get(normalized);
  if (cached !== undefined) return cached;
  const promise = (async (): Promise<EnsResolution> => {
    try {
      const clients =
        deps.clients ??
        (deps.client !== undefined
          ? [deps.client]
          : [createEnsClient(), createEnsClient(ENS_RPC_URL_SECONDARY)]);
      const settled = await Promise.allSettled(
        clients.map((client) => client.getEnsAddress({ name: normalized })),
      );
      const answers = settled
        .filter(
          (r): r is PromiseFulfilledResult<`0x${string}` | null> =>
            r.status === 'fulfilled',
        )
        .map((r) => r.value);
      // A040 quorum: with two RPCs both must answer and agree on one
      // non-null address; a single injected client (tests) stands alone.
      const needed = clients.length > 1 ? 2 : 1;
      const distinct = [...new Set(answers)];
      const address = distinct.length === 1 ? distinct[0] : null;
      return answers.length >= needed &&
        address !== null &&
        address !== undefined &&
        /^0x[0-9a-fA-F]{40}$/.test(address)
        ? { ok: true, address: address as `0x${string}` }
        : { ok: false };
    } catch {
      return { ok: false };
    }
  })();
  if (cache.size >= ENS_CACHE_MAX) {
    const oldest = cache.keys().next().value;
    if (oldest !== undefined) cache.delete(oldest);
  }
  cache.set(normalized, promise);
  const result = await promise;
  // A failed resolution stays out of the cache (see the header): only a
  // success is kept, so the next attempt re-reads the registry.
  if (!result.ok) cache.delete(normalized);
  return result;
}
