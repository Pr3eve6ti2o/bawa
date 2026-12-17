// Extra NFT sources (2026-12-14, owner NFT coverage order):
// keyless public indexers for five non-EVM chains, each probed
// live from hard-stone on 2026-12-14 (HTTP 200 with CORS for the
// shipped origin, shape checked, counts only):
// - Tezos: TzKT token balances, FA2 standard only.
// - Hedera: mirror node account NFTs.
// - XRP Ledger: account_nfts on a public rippled cluster. The
//   URI field is hex-encoded and is never fetched; items show
//   with the placeholder tile.
// - Aptos: indexer GraphQL current_token_ownerships_v2. The
//   anonymous tier is rate-limited per IP and origin; a refusal
//   is reported as a failed source, never as none held.
// - NEAR: FastNear lists the NFT contracts an account holds,
//   then each contract (capped) is asked nft_tokens_for_owner
//   over the public NEAR RPC. A contract that does not answer
//   that method makes the NEAR result a named failure, so a
//   partial answer is never dressed up as complete.
// No key, no account, no metadata URI is ever fetched.
import { isRecord } from '../guards';
import type { FetchTransport } from '../adapters/types';
import { safeNftImageUrl } from './image-url';
import {
  NFT_TEXT_CAPS,
  isSuspectedSpamNft,
  sanitizeNftText,
  sanitizeNftTraits,
  type NftItem,
} from './types';

export const EXTRA_NFT_TIMEOUT_MS = 12_000;
export const EXTRA_NFT_MAX_ITEMS = 200;
export const NEAR_NFT_MAX_CONTRACTS = 10;

// Iter47: provider arrays and id fields were unbounded
// although requests ask for at most 200/100 rows. A page far
// beyond the request size is a malformed source (null, a
// named failure), never a silently truncated holding list.
const MAX_EXTRA_NFT_ROWS = 1_000;
const MAX_NFT_ID_LENGTH = 128;
const MAX_NFT_AMOUNT_DIGITS = 78;

function boundedId(value: unknown): string | null {
  return typeof value === 'string' && value !== '' && value.length <= MAX_NFT_ID_LENGTH
    ? value
    : null;
}

function boundedAmount(value: unknown): string {
  return typeof value === 'string' &&
    value.length <= MAX_NFT_AMOUNT_DIGITS &&
    /^[0-9]+$/.test(value)
    ? value
    : '1';
}

export type ExtraNftFetchResult =
  | { status: 'ok'; items: NftItem[]; truncated: boolean }
  | { status: 'unavailable'; reason: string }
  | { status: 'error'; reason: string };

function baseItem(
  partial: Partial<NftItem> & Pick<NftItem, 'id' | 'chain' | 'name'>,
  fetchedAt: number,
): NftItem {
  const collectionName = partial.collectionName ?? '';
  const description = partial.description ?? '';
  const imageUrl = partial.imageUrl ?? null;
  return {
    provenance: 'onchain',
    chainLabel: partial.chainLabel ?? partial.chain,
    networkId: partial.networkId ?? partial.chain,
    standard: partial.standard ?? 'erc721',
    contractAddress: partial.contractAddress ?? null,
    tokenId: partial.tokenId ?? null,
    amount: partial.amount ?? '1',
    collectionName,
    description,
    imageUrl,
    traits: partial.traits ?? [],
    explorerUrl: partial.explorerUrl ?? null,
    suspectedSpam: isSuspectedSpamNft({
      name: partial.name,
      collectionName,
      description,
      imageUrl,
    }),
    source: partial.source ?? 'extra',
    fetchedAt,
    ...partial,
  } as NftItem;
}

async function requestJson(
  transport: FetchTransport,
  url: string,
  init: { method: string; headers?: Record<string, string>; body?: string },
): Promise<unknown> {
  try {
    return await transport.request(url, init, EXTRA_NFT_TIMEOUT_MS);
  } catch {
    // One bounded retry (all extra-source calls are reads):
    // Hedera/XRP first attempts dropped under parallel load
    // in the live check 2026-12-14 while direct browser
    // fetches answered 200. A second failure is reported.
    return transport.request(url, init, EXTRA_NFT_TIMEOUT_MS);
  }
}

/** Tezos FA2 balances from TzKT. */
export function parseTezosNfts(body: unknown, fetchedAt: number): NftItem[] | null {
  if (!Array.isArray(body) || body.length > MAX_EXTRA_NFT_ROWS) return null;
  const items: NftItem[] = [];
  for (const row of body) {
    if (!isRecord(row) || !isRecord(row.token)) continue;
    const contract = boundedId(
      isRecord(row.token.contract) ? row.token.contract.address : null,
    );
    const tokenId = boundedId(row.token.tokenId);
    if (contract === null || tokenId === null) continue;
    const metadata = isRecord(row.token.metadata) ? row.token.metadata : {};
    const collectionName = sanitizeNftText(
      isRecord(row.token.contract) ? row.token.contract.alias : '',
      NFT_TEXT_CAPS.collection,
    );
    const rawName = sanitizeNftText(metadata.name, NFT_TEXT_CAPS.name);
    const name = rawName !== '' ? rawName : `NFT #${tokenId}`;
    items.push(
      baseItem(
        {
          id: `tezos:${contract}:${tokenId}`,
          chain: 'tezos',
          chainLabel: 'Tezos',
          standard: 'fa2',
          contractAddress: contract,
          tokenId,
          amount: boundedAmount(row.balance),
          name,
          collectionName,
          description: sanitizeNftText(
            metadata.description,
            NFT_TEXT_CAPS.description,
          ),
          imageUrl: safeNftImageUrl(
            metadata.displayUri ?? metadata.thumbnailUri,
          ),
          explorerUrl: `https://tzkt.io/${encodeURIComponent(contract)}/tokens/${encodeURIComponent(tokenId)}`,
          source: 'tzkt',
        },
        fetchedAt,
      ),
    );
  }
  return items;
}

export async function fetchTezosNfts(options: {
  address: string;
  transport: FetchTransport;
  now?: () => number;
}): Promise<ExtraNftFetchResult> {
  const now = options.now ?? Date.now;
  try {
    const url = `https://api.tzkt.io/v1/tokens/balances?account=${encodeURIComponent(options.address)}&token.standard=fa2&balance.gt=0&limit=${EXTRA_NFT_MAX_ITEMS}`;
    const body = await requestJson(options.transport, url, { method: 'GET' });
    const items = parseTezosNfts(body, now());
    if (items === null) return { status: 'error', reason: 'Tezos NFT lookup failed.' };
    return { status: 'ok', items, truncated: items.length >= EXTRA_NFT_MAX_ITEMS };
  } catch {
    return { status: 'error', reason: 'Tezos NFT lookup failed.' };
  }
}

/** Hedera mirror node account NFTs. */
export function parseHederaNfts(body: unknown, fetchedAt: number): NftItem[] | null {
  if (!isRecord(body) || !Array.isArray(body.nfts) || body.nfts.length > MAX_EXTRA_NFT_ROWS) return null;
  const items: NftItem[] = [];
  for (const row of body.nfts) {
    if (!isRecord(row)) continue;
    const tokenId = boundedId(row.token_id);
    const serial =
      typeof row.serial_number === 'number' &&
      Number.isSafeInteger(row.serial_number) &&
      row.serial_number >= 0
        ? String(row.serial_number)
        : boundedId(row.serial_number);
    if (tokenId === null || serial === null) continue;
    items.push(
      baseItem(
        {
          id: `hedera:${tokenId}:${serial}`,
          chain: 'hedera',
          chainLabel: 'Hedera',
          standard: 'hts',
          contractAddress: tokenId,
          tokenId: serial,
          name: `NFT ${tokenId} #${serial}`,
          explorerUrl: `https://hashscan.io/mainnet/token/${encodeURIComponent(tokenId)}/${encodeURIComponent(serial)}`,
          source: 'hedera-mirror',
        },
        fetchedAt,
      ),
    );
  }
  return items;
}

export async function fetchHederaNfts(options: {
  address: string;
  transport: FetchTransport;
  now?: () => number;
}): Promise<ExtraNftFetchResult> {
  const now = options.now ?? Date.now;
  // A fresh Bawa Hedera address is 0.0.<hex public-key alias>:
  // no on-ledger account exists until it is created/funded, and
  // the mirror node rejects the alias form with HTTP 400
  // (root-caused live 2026-12-14). That is not a failed source
  // and not none-held either: report it unavailable, quietly.
  if (!/^0\.0\.\d+$/.test(options.address)) {
    return {
      status: 'unavailable',
      reason: 'Hedera NFTs are not checked until the account exists on-ledger.',
    };
  }
  try {
    const url = `https://mainnet-public.mirrornode.hedera.com/api/v1/accounts/${encodeURIComponent(options.address)}/nfts?limit=100`;
    const body = await requestJson(options.transport, url, { method: 'GET' });
    const items = parseHederaNfts(body, now());
    if (items === null) return { status: 'error', reason: 'Hedera NFT lookup failed.' };
    const truncated =
      isRecord(body) && isRecord(body.links) && typeof body.links.next === 'string';
    return { status: 'ok', items, truncated };
  } catch {
    return { status: 'error', reason: 'Hedera NFT lookup failed.' };
  }
}

/** XRP Ledger account_nfts. URIs are never fetched. */
export function parseXrpNfts(body: unknown, fetchedAt: number): NftItem[] | null {
  if (!isRecord(body) || !isRecord(body.result)) return null;
  // A fresh, unfunded account is not on the ledger yet: XRPL
  // answers actNotFound (diagnosed live 2026-12-14 — this was the
  // one unnamed failing NFT source on a fresh wallet, Checked 38
  // of 40 wired). An account that does not exist holds no NFTs,
  // so that is none held, not a failed source — the same shape as
  // the Hemi Blockscout 404 rule.
  if (body.result.error === 'actNotFound') return [];
  if (body.result.status !== 'success') return null;
  if (!Array.isArray(body.result.account_nfts) || body.result.account_nfts.length > MAX_EXTRA_NFT_ROWS) return null;
  const items: NftItem[] = [];
  for (const row of body.result.account_nfts) {
    if (!isRecord(row)) continue;
    const nftId = boundedId(row.NFTokenID);
    if (nftId === null) continue;
    const taxon =
      typeof row.NFTokenTaxon === 'number' &&
      Number.isSafeInteger(row.NFTokenTaxon) &&
      row.NFTokenTaxon >= 0
        ? String(row.NFTokenTaxon)
        : '';
    items.push(
      baseItem(
        {
          id: `xrp:${nftId}`,
          chain: 'xrp',
          chainLabel: 'XRP Ledger',
          standard: 'xls20',
          contractAddress: boundedId(row.Issuer),
          tokenId: nftId,
          name: taxon !== '' ? `NFT taxon ${taxon}` : 'XRP NFT',
          explorerUrl: `https://xrpscan.com/nft/${encodeURIComponent(nftId)}`,
          source: 'xrpl',
        },
        fetchedAt,
      ),
    );
  }
  return items;
}

export async function fetchXrpNfts(options: {
  address: string;
  transport: FetchTransport;
  now?: () => number;
}): Promise<ExtraNftFetchResult> {
  const now = options.now ?? Date.now;
  try {
    const body = await requestJson(options.transport, 'https://xrplcluster.com', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        method: 'account_nfts',
        params: [{ account: options.address, limit: 100 }],
      }),
    });
    const items = parseXrpNfts(body, now());
    if (items === null) return { status: 'error', reason: 'XRP NFT lookup failed.' };
    return { status: 'ok', items, truncated: items.length >= 100 };
  } catch {
    return { status: 'error', reason: 'XRP NFT lookup failed.' };
  }
}

/** Aptos indexer GraphQL ownerships. */
export function parseAptosNfts(body: unknown, fetchedAt: number): NftItem[] | null {
  if (!isRecord(body) || !isRecord(body.data)) return null;
  const rows = body.data.current_token_ownerships_v2;
  if (!Array.isArray(rows) || rows.length > MAX_EXTRA_NFT_ROWS) return null;
  const items: NftItem[] = [];
  for (const row of rows) {
    if (!isRecord(row)) continue;
    const tokenDataId = boundedId(row.token_data_id);
    if (tokenDataId === null) continue;
    const data = isRecord(row.current_token_data) ? row.current_token_data : {};
    const collection = isRecord(data.current_collection)
      ? data.current_collection
      : {};
    const collectionName = sanitizeNftText(
      collection.collection_name,
      NFT_TEXT_CAPS.collection,
    );
    const rawName = sanitizeNftText(data.token_name, NFT_TEXT_CAPS.name);
    items.push(
      baseItem(
        {
          id: `aptos:${tokenDataId}`,
          chain: 'aptos',
          chainLabel: 'Aptos',
          standard: 'aptos',
          contractAddress: tokenDataId,
          tokenId: tokenDataId,
          amount: boundedAmount(row.amount),
          name: rawName !== '' ? rawName : 'Aptos NFT',
          collectionName,
          imageUrl: safeNftImageUrl(data.token_uri),
          explorerUrl: `https://explorer.aptoslabs.com/object/${encodeURIComponent(tokenDataId)}?network=mainnet`,
          source: 'aptos-indexer',
        },
        fetchedAt,
      ),
    );
  }
  return items;
}

export async function fetchAptosNfts(options: {
  address: string;
  transport: FetchTransport;
  now?: () => number;
}): Promise<ExtraNftFetchResult> {
  const now = options.now ?? Date.now;
  const query =
    'query($owner:String!){current_token_ownerships_v2(where:{owner_address:{_eq:$owner},amount:{_gt:"0"}},limit:200){token_data_id amount current_token_data{token_name token_uri current_collection{collection_name}}}}';
  try {
    const body = await requestJson(
      options.transport,
      'https://api.mainnet.aptoslabs.com/v1/graphql',
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          query,
          variables: { owner: options.address },
        }),
      },
    );
    const items = parseAptosNfts(body, now());
    if (items === null) return { status: 'error', reason: 'Aptos NFT lookup failed.' };
    return { status: 'ok', items, truncated: items.length >= EXTRA_NFT_MAX_ITEMS };
  } catch {
    return { status: 'error', reason: 'Aptos NFT lookup failed.' };
  }
}

/** NEAR: FastNear contract list, then per-contract token query. */
export function parseNearContracts(body: unknown): string[] | null {
  if (!isRecord(body) || !Array.isArray(body.nfts) || body.nfts.length > MAX_EXTRA_NFT_ROWS) return null;
  const contracts: string[] = [];
  for (const row of body.nfts) {
    const contract = isRecord(row) ? boundedId(row.contract_id) : null;
    if (contract !== null && !contracts.includes(contract)) {
      contracts.push(contract);
    }
  }
  return contracts;
}

export function parseNearTokens(
  contract: string,
  body: unknown,
  fetchedAt: number,
): NftItem[] | null {
  if (!isRecord(body) || !isRecord(body.result)) return null;
  if (typeof body.result.error === 'string') return null;
  const bytes = body.result.result;
  // Iter47: the byte array was converted and JSON-parsed
  // whole, and Uint8Array silently wrapped out-of-range
  // values. Bound the size and validate every byte.
  if (!Array.isArray(bytes) || bytes.length > 2_000_000) return null;
  for (const byte of bytes) {
    if (!Number.isInteger(byte) || (byte as number) < 0 || (byte as number) > 255) {
      return null;
    }
  }
  let decoded: unknown;
  try {
    decoded = JSON.parse(
      new TextDecoder().decode(new Uint8Array(bytes as number[])),
    );
  } catch {
    return null;
  }
  if (!Array.isArray(decoded) || decoded.length > MAX_EXTRA_NFT_ROWS) return null;
  const items: NftItem[] = [];
  for (const row of decoded) {
    if (!isRecord(row)) continue;
    const tokenId = boundedId(row.token_id);
    if (tokenId === null) continue;
    const metadata = isRecord(row.metadata) ? row.metadata : {};
    const rawName = sanitizeNftText(metadata.title, NFT_TEXT_CAPS.name);
    items.push(
      baseItem(
        {
          id: `near:${contract}:${tokenId}`,
          chain: 'near',
          chainLabel: 'NEAR Protocol',
          standard: 'nep171',
          contractAddress: contract,
          tokenId,
          name: rawName !== '' ? rawName : `NFT #${tokenId}`,
          collectionName: sanitizeNftText(contract, NFT_TEXT_CAPS.collection),
          description: sanitizeNftText(
            metadata.description,
            NFT_TEXT_CAPS.description,
          ),
          imageUrl: safeNftImageUrl(metadata.media),
          traits: sanitizeNftTraits(metadata.attributes),
          explorerUrl: `https://nearblocks.io/nft-token/${encodeURIComponent(contract)}/${encodeURIComponent(tokenId)}`,
          source: 'near-rpc',
        },
        fetchedAt,
      ),
    );
  }
  return items;
}

export async function fetchNearNfts(options: {
  address: string;
  transport: FetchTransport;
  now?: () => number;
}): Promise<ExtraNftFetchResult> {
  const now = options.now ?? Date.now;
  try {
    const listBody = await requestJson(
      options.transport,
      `https://api.fastnear.com/v1/account/${encodeURIComponent(options.address)}/full`,
      { method: 'GET' },
    );
    const contracts = parseNearContracts(listBody);
    if (contracts === null) {
      return { status: 'error', reason: 'NEAR NFT lookup failed.' };
    }
    const capped = contracts.slice(0, NEAR_NFT_MAX_CONTRACTS);
    const args = btoa(
      JSON.stringify({ account_id: options.address, from_index: '0', limit: 100 }),
    );
    const perContract = await Promise.all(
      capped.map(async (contract) => {
        try {
          const body = await requestJson(
            options.transport,
            'https://rpc.mainnet.near.org',
            {
              method: 'POST',
              headers: { 'Content-Type': 'application/json' },
              body: JSON.stringify({
                jsonrpc: '2.0',
                id: 1,
                method: 'query',
                params: {
                  request_type: 'call_function',
                  finality: 'final',
                  account_id: contract,
                  method_name: 'nft_tokens_for_owner',
                  args_base64: args,
                },
              }),
            },
          );
          return parseNearTokens(contract, body, now());
        } catch {
          return null;
        }
      }),
    );
    if (perContract.some((entry) => entry === null)) {
      return {
        status: 'error',
        reason: 'NEAR NFT lookup failed for one or more collections.',
      };
    }
    return {
      status: 'ok',
      items: perContract.flatMap((entry) => entry as NftItem[]),
      truncated: contracts.length > capped.length,
    };
  } catch {
    return { status: 'error', reason: 'NEAR NFT lookup failed.' };
  }
}
