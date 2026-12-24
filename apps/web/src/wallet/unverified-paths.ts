// Unverified execution paths — Lane P2.4 (2026-12-24).
//
// Claim-verify laneG P2.4 / D6: some routes hand the wallet a
// counterparty the build cannot pin or verify — gas.zip names
// the deposit address per quote and STON.fi orders name the TON
// message target (9B-1b still open) — and TON devnet signing
// historically reused the mainnet key, so a devnet signature
// was mainnet-valid (S4). A compromised or mistaken provider
// response on those routes points a signed transaction at an
// address nothing in this build vouches for.
//
// Those paths are therefore OFF by default at the library level —
// not merely hidden in the UI — and a build opts in explicitly
// with VITE_ENABLE_UNVERIFIED_PATHS=1 (or =true). Any other value,
// including unset, blank, '0' and 'false', keeps them off. The
// pinned Velora and LI.FI routes are not gated: Velora's router
// and approval spender are pinned in code (wallet/velora-quotes.ts)
// and enforced on quote, buildTx and approval; LI.FI's router and
// approval spender are pinned to the published LiFiDiamond for the
// source chain (P2.5, wallet/lifi-diamond.ts, enforced in the quote
// parser). Calldata is still not decoded on either route. Relay is
// quote-only and already needs its proxy env.
//
// Enforcement lives in the library entry points themselves
// (fetchGasZipChains/fetchGasZipQuote/buildGasZipDepositTx,
// fetchStonfiQuote, signStonfiOrderTonOffline/
// broadcastStonfiOrderTon, and TON devnet signing in send.ts),
// so no screen, test helper or future
// caller can reach an unverified counterparty by forgetting a UI
// check. The Swap screen mirrors the same flag in its coverage
// wording so the user sees the honest reason, not a dead button.

/** Build-time env name that opts a build into unverified paths. */
export const UNVERIFIED_PATHS_ENV = 'VITE_ENABLE_UNVERIFIED_PATHS';

/**
 * True only when the build explicitly opted in with
 * VITE_ENABLE_UNVERIFIED_PATHS=1 or =true (case-insensitive,
 * trimmed). Default OFF: unset, blank, '0', 'false' and every
 * other value keep unverified paths disabled. Reads through the
 * cast env object like wallet/prices.ts, so Vitest stubEnv tracks
 * it per test — the suite config must NOT force-enable it.
 */
export function unverifiedPathsEnabled(): boolean {
  const raw: unknown = (import.meta.env as Record<string, unknown>)[
    UNVERIFIED_PATHS_ENV
  ];
  if (typeof raw !== 'string') return false;
  const value = raw.trim().toLowerCase();
  return value === '1' || value === 'true';
}

/**
 * The honest reason an unverified path is unavailable, naming the
 * path and the opt-in. Shown to the user as-is; it never claims
 * the provider is down or that no route exists.
 */
export function unverifiedPathDisabledReason(pathName: string): string {
  return (
    `${pathName} is switched off in this build: its counterparty ` +
    `address comes from the provider and cannot be verified here. ` +
    `Set ${UNVERIFIED_PATHS_ENV}=1 to enable it.`
  );
}
