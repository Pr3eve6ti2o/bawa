// run-send-simulation.ts — G-02 pre-send transaction simulation, UI
// dispatch (Lane C).
//
// One entry point for both simulation runs in the send flow — the
// review-time run (display) and the tap-time re-run (the R-13
// enforcement gate) — so both always simulate the same call. Returns
// null for chains with no simulation leg (BTC/LTC/DOGE/TRX/TON):
// the review shows an honest "not available for this chain" note,
// never a faked result, and the tap-time gate simply has nothing to
// enforce.
//
// EVM: the exact call the send will sign — native `{ to: recipient,
// data: '0x', value: amount }`, ERC-20 `{ to: tokenContract, data:
// buildErc20TransferData(recipient, amount), value: '0' }` — via
// `simulateEvmSendCall` (plain eth_call; no traced balance changes).
// Solana: the exact unsigned transaction via `simulateSolanaSend`
// (native simulateTransaction; gives a real observed recipient
// amount from post-simulation state).
//
// DEVNET: the send flow's devnet mode only covers btc/eth/trx/ton,
// so the only devnet simulation leg is Ethereum Sepolia — the EVM
// engine gets the devnet RPC through its `evmClient` override
// (`DEVNET_CHAIN_CONFIGS.eth.rpcUrl`). Solana has no devnet in this
// wallet, so a devnet Solana send is honestly 'unavailable', never
// simulated against mainnet. A devnet EVM chain other than eth cannot
// occur (devnet mode only offers the four devnet chains); if it ever
// did, the result is 'unavailable' rather than a mainnet simulation
// of a testnet send.

import { isEvmTxChain } from '../engine/watch-only-families';
import type { ChainId } from '../engine/boundary';
import { evmClientForChain } from './adapters/token-balances';
import { DEVNET_CHAIN_CONFIGS } from './devnet-endpoints';
import { buildErc20TransferData } from './send';
import { simulateEvmSendCall, type TxSimulationResult } from './tx-simulation';
import { simulateSolanaSend } from './sol-simulation';
import type { TokenRecord } from './tokens';

export type RunSendSimulationInput = {
  chain: ChainId;
  from: string;
  to: string;
  /** Amount in base units (wei/lamports/token base units). */
  amountBaseUnits: string;
  /** The selected token, or null for a native send. */
  token: TokenRecord | null;
  /** Gas limit in base units, when the preview has one (EVM only). */
  gasLimitBaseUnits?: string;
  /** True when the send flow is in devnet mode. */
  devnet: boolean;
};

/**
 * Run the chain simulation for one reviewed send, or null when the
 * chain has no simulation leg. Never throws for a simulation failure:
 * the engines return 'unavailable' with a plain-language reason.
 */
export async function runSendSimulation(
  input: RunSendSimulationInput,
): Promise<TxSimulationResult | null> {
  const { chain } = input;

  if (isEvmTxChain(chain)) {
    // Devnet: only Ethereum Sepolia has an EVM devnet RPC. Anything
    // else in devnet mode is honestly unavailable — never simulate a
    // testnet send against a mainnet RPC.
    if (input.devnet) {
      if (chain !== 'eth') {
        return {
          status: 'unavailable',
          chain,
          reason: 'This test network has no simulation check.',
        };
      }
      const rpcUrl = DEVNET_CHAIN_CONFIGS.eth.rpcUrl;
      if (rpcUrl === undefined || rpcUrl === '') {
        return {
          status: 'unavailable',
          chain,
          reason: 'The test network address for the simulation check is missing.',
        };
      }
      return simulateEvmSendCall({
        chain,
        from: input.from,
        to: input.token !== null ? input.token.contract : input.to,
        data:
          input.token !== null
            ? buildErc20TransferData(input.to, input.amountBaseUnits)
            : '0x',
        value: input.token !== null ? '0' : input.amountBaseUnits,
        gasLimitBaseUnits: input.gasLimitBaseUnits,
        evmClient: evmClientForChain(chain, rpcUrl),
      });
    }
    return simulateEvmSendCall({
      chain,
      from: input.from,
      to: input.token !== null ? input.token.contract : input.to,
      data:
        input.token !== null
          ? buildErc20TransferData(input.to, input.amountBaseUnits)
          : '0x',
      value: input.token !== null ? '0' : input.amountBaseUnits,
      gasLimitBaseUnits: input.gasLimitBaseUnits,
    });
  }

  if (chain === 'sol') {
    // Solana has no devnet in this wallet: never simulate a testnet
    // send against the mainnet RPC.
    if (input.devnet) {
      return {
        status: 'unavailable',
        chain,
        reason: 'Solana has no test network in this wallet.',
      };
    }
    return simulateSolanaSend({
      from: input.from,
      to: input.to,
      amountBaseUnits: input.amountBaseUnits,
      kind: input.token !== null ? 'token' : 'native',
      mint: input.token?.contract,
      decimals: input.token?.decimals,
    });
  }

  // BTC/LTC/DOGE/TRX/TON: no simulation leg in V1 — honest absence,
  // never a faked result.
  return null;
}
