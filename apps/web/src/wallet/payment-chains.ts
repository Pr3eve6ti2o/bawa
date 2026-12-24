// S6 (UI/UX REDO 2): which chains a payment page can actually take.
//
// A payment page is only honest on a chain the payer page can CHECK:
// the watcher reads recent history (native + EVM tokens) or the
// token balance (SPL / Jetton / TRC-20 — detection only, never
// marked complete; the merchant verifies on-chain). A chain with no
// working watch would leave the payer staring at "Couldn't check the
// payment right now" forever — the defect class S6-04 fixes — so the
// merchant picker is gated on this set, not on receive support (all
// 95 chains can receive; only these can be checked).
//
// Mainnet gate: `availableFor('history')` — the capability registry's
// history-verified set (34 chains incl. arc, probed live; the other adapter
// chains without a probed indexer are NOT in it). The payment-chain
// allowlist decision was made by the owner (2026-12-04, "Add all of
// them"): Starknet joined via the Starkscan keyless JSON-RPC
// `starknet_getEvents` (the STRK contract's Transfer events are the
// native history and each token contract's events are its token
// history); Aptos joined via the Aptos Labs indexer (Lane B2); BSC
// joined via NodeReal MegaNode `nr_getAssetTransfers` (2026-12-04);
// Base joined via the Ankr Advanced API (2026-12-04). Non-payable
// chains stay excluded with an honest note, never silently listed
// as payable.
//
// Devnet gate: DEVNET_CHAINS (btc / eth-Sepolia / trx-Nile / ton
// testnet) — the same four chains the devnet adapters serve. Token
// watch on devnet is Sepolia ERC-20 only: the SPL/Jetton/TRC-20
// balance watch reads mainnet RPCs, so TRX/TON token options are
// native-only in devnet.
//
// This module imports only chains.ts — never the adapter registry
// or devnet-endpoints.ts — so the merchant screen does not pull the
// adapter chunk into the main bundle. Tests assert the sets against
// the live registries (adapter presence + devnet chains).
import { availableFor, type ChainId } from './chains';
import { isEvmTxChain, SIGNING_CHAINS } from '../engine/watch-only-families';

/**
 * Devnet payment chains, as a literal (not imported from
 * devnet-endpoints.ts: that module pulls in the TON adapter, which
 * the merchant screen must not drag into its chunk). The list
 * mirrors DEVNET_CHAINS exactly — payment-chains.test.ts asserts
 * equality against it, so drift fails the suite, not the user.
 */
export const DEVNET_PAYMENT_CHAINS: readonly ChainId[] = ['btc', 'eth', 'trx', 'ton'];

/** Chains a payment page can take, in this mode. */
export function payablePaymentChains(devnet: boolean): ChainId[] {
  if (devnet) return [...DEVNET_PAYMENT_CHAINS];
  // Arc (5042) has verified history since 2026-12-13 but is a
  // testnet: its USDC has no value, so a payment page must
  // never take it as settlement. History-verified is not
  // payable for this one chain, stated here, not hidden.
  return availableFor('history').filter((chain) => chain !== 'arc');
}

/** True when a payment page can take this chain in this mode. */
export function isPayablePaymentChain(chain: ChainId, devnet: boolean): boolean {
  return payablePaymentChains(devnet).includes(chain);
}

/**
 * Payable is not always spendable from Bawa. Of the 33 payable
 * mainnet chains: 23 sign+broadcast (EVM tx chains), 4 sign-only
 * (btc/trx/ton/sol — offline signing, mainnet broadcast disabled),
 * 6 no-signing (ltc/doge/aptos/starknet/sui/provenance — moving
 * funds needs another wallet with the phrase; Starknet also
 * needs counterfactual account deployment). Pinned in tests.
 */
export type PayableSpendability = 'sign-broadcast' | 'sign-only' | 'no-signing';

export function payableSpendability(chain: ChainId): PayableSpendability {
  if (isEvmTxChain(chain)) return 'sign-broadcast';
  if (SIGNING_CHAINS.includes(chain)) return 'sign-only';
  return 'no-signing';
}

/**
 * How a TOKEN payment on this chain is watched. 'history' = token
 * history (EVM, and Starknet via starknet_getEvents); 'balance' =
 * token balance detection (SPL / Jetton / TRC-20, mainnet only —
 * detected, never confirmed or marked complete on the page);
 * 'native-only' = no token watch exists, so only the native coin can
 * be taken on this chain (BTC / LTC / DOGE, Aptos — no Aptos tokens
 * are registered — and TRX / TON in devnet,
 * where the balance watch reads mainnet).
 */
export type PaymentTokenWatch = 'history' | 'balance' | 'native-only';

export function paymentTokenWatch(chain: ChainId, devnet: boolean): PaymentTokenWatch {
  if (!isPayablePaymentChain(chain, devnet)) return 'native-only';
  if (devnet) {
    // Sepolia is the only devnet chain with token history; the
    // TRX/TON balance watch has no devnet path.
    return chain === 'eth' ? 'history' : 'native-only';
  }
  if (chain === 'sol' || chain === 'ton' || chain === 'trx') return 'balance';
  if (chain === 'btc' || chain === 'ltc' || chain === 'doge' || chain === 'aptos' || chain === 'sui' || chain === 'provenance') return 'native-only';
  if (chain === 'starknet') return 'history';
  // Every other payable mainnet chain is EVM: token history.
  return 'history';
}
