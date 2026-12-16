/**
 * Cosmos-family balance adapter (iteration 28, 2026-12-16).
 *
 * Native balance for the nine Cosmos SDK chains that were
 * derive-only (Cosmos Hub, Osmosis, Injective, Celestia, dYdX,
 * Sei, Axelar, Noble, Juno) via public Polkachu LCD endpoints,
 * the same keyless route the Provenance adapter already uses.
 * Each endpoint was probed live 2026-12-16: node_info reports
 * the registry network id (cosmoshub-4, osmosis-1, injective-1,
 * celestia, dydx-mainnet-1, pacific-1, axelar-dojo-1, noble-1,
 * juno-1), bank balances answer per address with CORS *, an
 * empty list for an unfunded address (a genuine zero), and the
 * native denom supply pins the decimals recorded in chains.ts
 * (uatom/uosmo/utia/usei/uaxl/uusdc/ujuno at 6, inj/adydx at 18).
 *
 * Balance only. History, fee-quote and tx inputs report
 * unavailable, never faked; broadcast stays disabled. A failed
 * or unreadable LCD answer is an error result, never a zero.
 * Iteration 29 (2026-12-16): each chain also has a fallback LCD
 * (PublicNode REST for eight chains, the official Noble API
 * for Noble), probed live the same day: node_info network ids
 * matched, bank balances agreed with the primary, CORS *.
 * The fallback answers only when the primary fails or is
 * unreadable; if both fail the balance reports an error.
 */
import {
  createDisabledBroadcast,
  httpFetchTransport,
  toAdapterError,
  unavailableResult,
  type AdapterBalance,
  type AdapterResult,
  type AdapterTx,
  type ChainAdapter,
  type FeeEstimate,
  type FetchTransport,
  type TxInput,
} from './types';
import { isRecord } from '../guards';
import type { ChainId } from '../../engine/boundary';

export interface CosmosChainSpec {
  chain: ChainId;
  displayName: string;
  networkId: string;
  lcdBase: string;
  fallbackBase: string;
  denom: string;
  decimals: number;
  addressPrefix: string;
}

export const COSMOS_BALANCE_CHAINS: readonly CosmosChainSpec[] = [
  { chain: 'cosmos', displayName: 'Cosmos Hub', networkId: 'cosmos:cosmoshub-4', lcdBase: 'https://cosmos-api.polkachu.com', fallbackBase: 'https://cosmos-rest.publicnode.com', denom: 'uatom', decimals: 6, addressPrefix: 'cosmos' },
  { chain: 'osmosis', displayName: 'Osmosis', networkId: 'cosmos:osmosis-1', lcdBase: 'https://osmosis-api.polkachu.com', fallbackBase: 'https://osmosis-rest.publicnode.com', denom: 'uosmo', decimals: 6, addressPrefix: 'osmo' },
  { chain: 'injective', displayName: 'Injective', networkId: 'cosmos:injective-1', lcdBase: 'https://injective-api.polkachu.com', fallbackBase: 'https://injective-rest.publicnode.com', denom: 'inj', decimals: 18, addressPrefix: 'inj' },
  { chain: 'celestia', displayName: 'Celestia', networkId: 'cosmos:celestia', lcdBase: 'https://celestia-api.polkachu.com', fallbackBase: 'https://celestia-rest.publicnode.com', denom: 'utia', decimals: 6, addressPrefix: 'celestia' },
  { chain: 'dydx', displayName: 'dYdX', networkId: 'cosmos:dydx-mainnet-1', lcdBase: 'https://dydx-api.polkachu.com', fallbackBase: 'https://dydx-rest.publicnode.com', denom: 'adydx', decimals: 18, addressPrefix: 'dydx' },
  { chain: 'seicosmos', displayName: 'Sei', networkId: 'cosmos:pacific-1', lcdBase: 'https://sei-api.polkachu.com', fallbackBase: 'https://sei-rest.publicnode.com', denom: 'usei', decimals: 6, addressPrefix: 'sei' },
  { chain: 'axelar', displayName: 'Axelar', networkId: 'cosmos:axelar-dojo-1', lcdBase: 'https://axelar-api.polkachu.com', fallbackBase: 'https://axelar-rest.publicnode.com', denom: 'uaxl', decimals: 6, addressPrefix: 'axelar' },
  { chain: 'noble', displayName: 'Noble', networkId: 'cosmos:noble-1', lcdBase: 'https://noble-api.polkachu.com', fallbackBase: 'https://api.noble.xyz', denom: 'uusdc', decimals: 6, addressPrefix: 'noble' },
  { chain: 'juno', displayName: 'Juno', networkId: 'cosmos:juno-1', lcdBase: 'https://juno-api.polkachu.com', fallbackBase: 'https://juno-rest.publicnode.com', denom: 'ujuno', decimals: 6, addressPrefix: 'juno' },
];

const LCD_TIMEOUT_MS = 12_000;

/** True for a bech32 account address with the chain prefix. */
export function isCosmosAddress(spec: CosmosChainSpec, address: string): boolean {
  const trimmed = address.trim();
  const pattern = new RegExp(
    '^' + spec.addressPrefix + '1[023456789acdefghjklmnpqrstuvwxyz]{38}$',
  );
  return pattern.test(trimmed);
}

/**
 * Parse a bank balances body into the native denom amount. An
 * address with no balances answers an empty list — a genuine
 * zero, distinct from an unreadable body (null).
 */
export function parseCosmosBalance(raw: unknown, denom: string): string | null {
  if (!isRecord(raw) || !Array.isArray(raw['balances'])) return null;
  for (const entry of raw['balances'] as unknown[]) {
    if (!isRecord(entry)) return null;
    if (entry['denom'] === denom) {
      const amount = entry['amount'];
      return typeof amount === 'string' && /^\d+$/.test(amount)
        ? amount
        : null;
    }
  }
  return '0';
}

export interface CosmosAdapterOverrides {
  lcdBase?: string;
  transport?: FetchTransport;
}

/** Builds the balance-only ChainAdapter for one Cosmos chain. */
export function createCosmosAdapter(
  spec: CosmosChainSpec,
  overrides: CosmosAdapterOverrides = {},
): ChainAdapter {
  const bases = overrides.lcdBase !== undefined
    ? [overrides.lcdBase.replace(/\/$/, '')]
    : [spec.lcdBase, spec.fallbackBase];
  const transport = overrides.transport ?? httpFetchTransport;
  const source = spec.chain + '-lcd';

  const getBalance = async (
    address: string,
  ): Promise<AdapterResult<AdapterBalance>> => {
    const owner = address.trim();
    if (!isCosmosAddress(spec, owner)) {
      return { status: 'error', reason: 'Invalid ' + spec.displayName + ' address' };
    }
    let value: string | null = null;
    let answeredSource = source;
    let lastError: unknown = new Error(
      'Invalid response: expected a ' + spec.displayName + ' balance',
    );
    for (const [index, base] of bases.entries()) {
      try {
        const raw = await transport.request(
          base + '/cosmos/bank/v1beta1/balances/' + encodeURIComponent(owner),
          undefined,
          LCD_TIMEOUT_MS,
        );
        value = parseCosmosBalance(raw, spec.denom);
        if (value !== null) {
          answeredSource = index === 0 ? source : source + '-fallback';
          break;
        }
        lastError = new Error(
          'Invalid response: expected a ' + spec.displayName + ' balance',
        );
      } catch (error: unknown) {
        lastError = error;
      }
    }
    if (value === null) {
      return { status: 'error', reason: toAdapterError(lastError).reason };
    }
    const now = Date.now();
    return {
      status: 'ok',
      data: {
        chain: spec.chain,
        address,
        networkId: spec.networkId,
        valueBaseUnits: value,
        decimals: spec.decimals,
        source: answeredSource,
        fetchedAt: now,
      },
      source: answeredSource,
      fetchedAt: now,
    };
  };

  const getHistory = async (): Promise<AdapterResult<AdapterTx[]>> =>
    unavailableResult('History is not connected for ' + spec.displayName + ' yet.');

  const estimateFee = async (): Promise<AdapterResult<FeeEstimate>> =>
    unavailableResult('Fee-quote is not connected for ' + spec.displayName + ' yet.');

  const getTxInputs = async (
    _address: string,
  ): Promise<AdapterResult<TxInput>> =>
    unavailableResult('Transaction inputs are not connected for ' + spec.displayName + ' yet.');

  return {
    chain: spec.chain,
    networkId: spec.networkId,
    getBalance,
    getHistory,
    estimateFee,
    getTxInputs,
    broadcast: createDisabledBroadcast(),
  };
}
