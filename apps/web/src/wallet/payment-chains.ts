// S6 (UI/UX REDO 2): which chains a payment page can actually take.
//
// A payment page is only honest on a chain the payer page can CHECK:
// the watcher reads recent history (native + EVM tokens) or the
// confirmed token balance (SPL / Jetton / TRC-20). A chain with no
// working watch would leave the payer staring at "Couldn't check the
// payment right now" forever — the defect class S6-04 fixes — so the
// merchant picker is gated on this set, not on receive support (all
// 87 chains can receive; only these can be checked).
//
// Mainnet gate: `availableFor('history')` — the capability registry's
// history-verified set (27 chains, probed live; Starknet, BSC, Base
// and the other adapter chains without a probed indexer are NOT in
// it). The payment-chain allowlist decision was made by the owner
// (2026-12-04, "Add all of them"): Aptos joined via the Aptos Labs
// indexer (Lane B2); Starknet, BSC and Base are separate lanes —
// until each lands, its chains stay excluded with an honest note,
// never silently listed as payable.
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
  return availableFor('history');
}

/** True when a payment page can take this chain in this mode. */
export function isPayablePaymentChain(chain: ChainId, devnet: boolean): boolean {
  return payablePaymentChains(devnet).includes(chain);
}

/**
 * How a TOKEN payment on this chain is watched. 'history' = token
 * history (EVM); 'balance' = confirmed token balance (SPL / Jetton /
 * TRC-20, mainnet only); 'native-only' = no token watch exists, so
 * only the native coin can be taken on this chain (BTC / LTC / DOGE,
 * Aptos — no Aptos tokens are registered — and TRX / TON in devnet,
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
  if (chain === 'btc' || chain === 'ltc' || chain === 'doge' || chain === 'aptos') return 'native-only';
  // Every other payable mainnet chain is EVM: token history.
  return 'history';
}
