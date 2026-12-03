/**
 * Phase 4 (3B F15): pre-swap risk check. A swap can send the user a
 * token that is banned (Solana Jupiter banned list) or unverified
 * (on no trusted token list) — the quote screen used to show the
 * quote with no warning at all.
 *
 * - Banned (either side; the list is Solana mints only): refuse the
 *   quote. Fail-closed like the Add Token dialog: when the banned
 *   list cannot be fetched, the token is refused rather than swapped
 *   unchecked — but the reason then says the list could not be
 *   checked, not that the token is banned (1A-F17).
 * - Unverified (the token being received, on a chain a trusted list
 *   covers — Solana via Jupiter Strict, or an EVM chain via 1inch /
 *   Uniswap / PancakeSwap / Bitget): the quote still shows, with a
 *   non-blocking warning. Chains no trusted list covers are skipped,
 *   so the warning never fires where no list could verify.
 */
import type { ChainId } from '../engine/boundary';
import type { SwapTokenChoice } from './swap-quotes';
import {
  checkBannedToken,
  isCoveredByTrustedList,
  resolveTokenListVerification,
} from './token-verification';

export type SwapTokenRisk =
  | { status: 'ok' }
  | { status: 'blocked'; reason: string }
  | { status: 'unverified'; reason: string };

function tokenLabel(token: SwapTokenChoice): string {
  return token.kind === 'token'
    ? `${token.symbol} (${token.contract})`
    : token.symbol;
}

export async function checkSwapTokenRisk(input: {
  fromChain: ChainId;
  toChain: ChainId;
  fromToken: SwapTokenChoice;
  toToken: SwapTokenChoice;
}): Promise<SwapTokenRisk> {
  for (const [chain, token] of [
    [input.fromChain, input.fromToken],
    [input.toChain, input.toToken],
  ] as const) {
    if (token.kind !== 'token') continue;
    const banned = await checkBannedToken({ chain, contract: token.contract });
    if (banned === 'banned') {
      return {
        status: 'blocked',
        reason: `${tokenLabel(token)} is on the banned-token list, so this swap is refused.`,
      };
    }
    if (banned === 'unknown') {
      // 1A-F17: still refused (fail closed), but the list was
      // unreachable — the token is not known-banned, so say so.
      return {
        status: 'blocked',
        reason:
          'The banned-token list could not be checked, so this swap is refused. Check your connection and try again.',
      };
    }
  }
  const to = input.toToken;
  if (to.kind !== 'token') return { status: 'ok' };
  // Only chains a trusted list covers can be judged unverified
  // (L-30): the old gate was "any EVM chain", so a token received
  // on one of the 43 EVM chains no list covers warned as
  // unverified even though no list could ever have verified it.
  const covered = isCoveredByTrustedList(input.toChain);
  if (!covered) return { status: 'ok' };
  const verification = await resolveTokenListVerification({
    chain: input.toChain,
    contract: to.contract,
  });
  if (!verification.verified) {
    return {
      status: 'unverified',
      reason: `${tokenLabel(to)} is not on any verified token list. Check the contract address carefully — a copycat token can look identical.`,
    };
  }
  return { status: 'ok' };
}
