// NFT lookup orchestrator (Batch 6, DECISIONS §104). Runs the wired
// sources in parallel — Ankr for 15 EVM chains (existing build-time
// key), TonAPI keyless for TON — and reports coverage honestly:
// which chains were actually checked, which have no NFT source, and
// which sources failed or are not configured. "None held" may only
// ever be claimed for checkedChains. Sui is deliberately not wired:
// its public GraphQL object list cannot distinguish collectibles
// from coins/other objects cleanly, so Sui stays named as unchecked
// rather than guessed at. Solana likewise (no keyless DAS).
import type { FetchTransport } from '../adapters/types';
import { httpFetchTransport } from '../adapters/types';
import { ankrApiKey } from '../adapters/ankr';
import { ANKR_NFT_CHAIN_LABELS, fetchAnkrNfts } from './ankr-nfts';
import { fetchTonNfts } from './ton-nfts';
import type { NftItem, NftLookupResult } from './types';

export type { NftItem, NftLookupResult, NftProvenance } from './types';
export { PREVIEW_NFT_ITEMS } from './preview-items';

/** Every Bawa chain with no NFT source wired, named for the
    coverage line (95 supported − 15 Ankr EVM − TON = 79). */
export const NFT_UNCHECKED_CHAINS: readonly string[] = [
  'Bitcoin', 'TRON', 'Solana', 'Litecoin', 'Dogecoin', 'Celo',
  'Mantle', 'opBNB', 'Metis', 'Aurora', 'ZKsync Era', 'Cronos',
  'Kava', 'Filecoin', 'Zora', 'Mode', 'Fraxtal', 'Berachain', 'Sei',
  'Arbitrum Nova', 'World Chain', 'Manta Pacific', 'Unichain', 'Ink',
  'Abstract', 'Soneium', 'ApeChain', 'Sonic', 'HyperEVM', 'Monad',
  'Ronin', 'Immutable zkEVM', 'Fuse', 'Velas', 'Syscoin', 'Theta',
  'IoTeX', 'Boba Network', 'Astar', 'Conflux eSpace', 'Core',
  'Songbird', 'Rootstock', 'PulseChain', 'XDC Network', 'Chiliz',
  'Ethereum Classic', 'ZetaChain', 'Hemi', 'BOB', 'Flow EVM',
  'Cosmos Hub', 'Osmosis', 'XRP Ledger', 'Stellar', 'Polkadot',
  'NEAR Protocol', 'Aptos', 'Tezos', 'Algorand', 'Hedera',
  'Injective', 'Celestia', 'dYdX', 'Sei (Cosmos)', 'Axelar', 'Noble',
  'Juno', 'Cardano', 'Kaspa', 'Starknet', 'Robinhood Chain', 'Arc',
  'Plasma', 'Stable', 'Pharos', 'Sui', 'Provenance', 'Hyperliquid',
];

export interface NftLookupAddresses {
  /** The wallet's EVM address (same across EVM chains), or null. */
  evmAddress: string | null;
  tonAddress: string | null;
}

export async function lookupNfts(
  addresses: NftLookupAddresses,
  options: {
    transport?: FetchTransport;
    signal?: AbortSignal;
    /** Injectable for tests; defaults to the build-time env key. */
    apiKey?: string | null;
    now?: () => number;
  } = {},
): Promise<NftLookupResult> {
  const transport = options.transport ?? httpFetchTransport;
  const now = options.now ?? Date.now;
  const apiKey = options.apiKey !== undefined ? options.apiKey : ankrApiKey();

  const checkedChains: string[] = [];
  const failedSources: string[] = [];
  const unavailableSources: string[] = [];
  const items: NftItem[] = [];
  let truncated = false;

  const jobs: Promise<void>[] = [];

  if (addresses.evmAddress !== null && addresses.evmAddress !== '') {
    if (apiKey === null || apiKey === '') {
      unavailableSources.push(
        'EVM NFT lookup is not set up in this build (no Ankr key).',
      );
    } else {
      const evmAddress = addresses.evmAddress;
      jobs.push(
        fetchAnkrNfts({
          apiKey,
          address: evmAddress,
          transport,
          signal: options.signal,
          now,
        }).then((result) => {
          if (result.status === 'ok') {
            checkedChains.push(...ANKR_NFT_CHAIN_LABELS);
            items.push(...result.items);
            truncated = truncated || result.truncated;
          } else if (result.reason !== 'aborted') {
            failedSources.push(result.reason);
          }
        }),
      );
    }
  }

  if (addresses.tonAddress !== null && addresses.tonAddress !== '') {
    const tonAddress = addresses.tonAddress;
    jobs.push(
      fetchTonNfts({
        address: tonAddress,
        transport,
        signal: options.signal,
        now,
      }).then((result) => {
        if (result.status === 'ok') {
          checkedChains.push('TON');
          items.push(...result.items);
          truncated = truncated || result.truncated;
        } else if (result.reason !== 'aborted') {
          failedSources.push(result.reason);
        }
      }),
    );
  }

  await Promise.all(jobs);

  // Dedupe by id (a source could repeat a row across pages).
  const seen = new Set<string>();
  const deduped = items.filter((item) => {
    if (seen.has(item.id)) return false;
    seen.add(item.id);
    return true;
  });

  return {
    items: deduped,
    checkedChains,
    uncheckedChains: [...NFT_UNCHECKED_CHAINS],
    failedSources,
    unavailableSources,
    truncated,
    fetchedAt: now(),
  };
}
