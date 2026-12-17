// Blockscout + extra-chain NFT parsers (2026-12-14 coverage
// expansion). Fixtures are the recorded shapes from the live
// probes of 2026-12-14; no network in tests.
import { describe, expect, it } from 'vitest';
import {
  BLOCKSCOUT_NFT_CHAINS,
  blockscoutNftsUrl,
  fetchBlockscoutNfts,
  parseBlockscoutNftPage,
} from './blockscout-nfts';
import type { FetchTransport } from '../adapters/types';
import {
  parseAptosNfts,
  parseHederaNfts,
  parseNearContracts,
  parseNearTokens,
  parseTezosNfts,
  parseXrpNfts,
} from './extra-nfts';

const CONTRACT = '0xBC4CA0EdA7647A8aB7C2061c2E118A18a936f13D';

describe('Blockscout NFT source', () => {
  it('covers 19 keyless EVM chains', () => {
    expect(Object.keys(BLOCKSCOUT_NFT_CHAINS)).toHaveLength(19);
  });

  it('builds the address NFT URL with both standards', () => {
    expect(blockscoutNftsUrl('https://celo.blockscout.com', '0xabc')).toBe(
      'https://celo.blockscout.com/api/v2/addresses/0xabc/nft?type=ERC-721%2CERC-1155',
    );
  });

  it('parses an instance row and next page params', () => {
    const parsed = parseBlockscoutNftPage(
      'celo',
      { label: 'Celo', origin: 'https://celo.blockscout.com' },
      {
        items: [
          {
            id: '42',
            token_type: 'ERC-721',
            image_url: 'https://ipfs.io/ipfs/bafyexample',
            metadata: { name: 'Fixture', description: 'A fixture.' },
            token: { address_hash: CONTRACT, name: 'Fixtures' },
          },
          { id: '7', token: { address_hash: 'not-an-address' } },
        ],
        next_page_params: { token_id: '42' },
      },
      0,
    );
    expect(parsed?.items).toHaveLength(1);
    expect(parsed?.items[0]?.name).toBe('Fixture');
    expect(parsed?.items[0]?.chainLabel).toBe('Celo');
    expect(parsed?.nextPageParams).toEqual({ token_id: '42' });
  });

  it('rejects a malformed envelope', () => {
    expect(
      parseBlockscoutNftPage(
        'celo',
        { label: 'Celo', origin: 'https://celo.blockscout.com' },
        { result: {} },
        0,
      ),
    ).toBeNull();
  });
});

describe('Blockscout NFT fetch paging', () => {
  it('stops each chain on repeated page params and dedupes (iteration 38)', async () => {
    let calls = 0;
    const transport: FetchTransport = {
      request: async () => {
        calls += 1;
        return {
          items: [
            {
              id: '42',
              token_type: 'ERC-721',
              metadata: { name: 'Fixture' },
              token: { address_hash: CONTRACT, name: 'Fixtures' },
            },
          ],
          next_page_params: { token_id: '42' },
        };
      },
    };
    const result = await fetchBlockscoutNfts({
      address: '0xabc',
      transport,
    });
    const chains = Object.keys(BLOCKSCOUT_NFT_CHAINS).length;
    // Two pages per chain: the second repeats the params.
    expect(calls).toBe(chains * 2);
    expect(result.truncated).toBe(true);
    expect(result.items).toHaveLength(chains);
    expect(result.failedChains).toEqual([]);
  });
});

describe('extra NFT parsers', () => {
  it('parses Tezos FA2 balances', () => {
    const items = parseTezosNfts(
      [
        {
          balance: '1',
          token: {
            contract: { address: 'KT1abc', alias: 'Fixtures' },
            tokenId: '3',
            metadata: { name: 'Tezos Fixture' },
          },
        },
      ],
      0,
    );
    expect(items).toHaveLength(1);
    expect(items?.[0]?.standard).toBe('fa2');
    expect(items?.[0]?.name).toBe('Tezos Fixture');
  });

  it('parses Hedera mirror NFTs', () => {
    const items = parseHederaNfts(
      { nfts: [{ token_id: '0.0.123', serial_number: 5 }], links: {} },
      0,
    );
    expect(items?.[0]?.id).toBe('hedera:0.0.123:5');
    expect(items?.[0]?.standard).toBe('hts');
  });

  it('parses XRP account_nfts and rejects failures', () => {
    const items = parseXrpNfts(
      {
        result: {
          status: 'success',
          account_nfts: [{ NFTokenID: 'ABC123', NFTokenTaxon: 7 }],
        },
      },
      0,
    );
    expect(items?.[0]?.standard).toBe('xls20');
    expect(parseXrpNfts({ result: { status: 'error' } }, 0)).toBeNull();
    // Fresh unfunded account: actNotFound is none held, not a
    // failed source (diagnosed live 2026-12-14).
    expect(
      parseXrpNfts(
        {
          result: {
            error: 'actNotFound',
            error_code: 19,
            error_message: 'Account not found.',
            status: 'error',
          },
        },
        0,
      ),
    ).toEqual([]);
  });

  it('parses Aptos ownerships', () => {
    const items = parseAptosNfts(
      {
        data: {
          current_token_ownerships_v2: [
            {
              token_data_id: '0xabc',
              amount: '1',
              current_token_data: {
                token_name: 'Aptos Fixture',
                current_collection: { collection_name: 'Fixtures' },
              },
            },
          ],
        },
      },
      0,
    );
    expect(items?.[0]?.name).toBe('Aptos Fixture');
    expect(items?.[0]?.standard).toBe('aptos');
  });

  it('parses NEAR contract list and token bytes', () => {
    expect(
      parseNearContracts({ nfts: [{ contract_id: 'x.near' }] }),
    ).toEqual(['x.near']);
    const bytes = Array.from(
      new TextEncoder().encode(
        JSON.stringify([
          { token_id: '1', metadata: { title: 'NEAR Fixture' } },
        ]),
      ),
    );
    const items = parseNearTokens('x.near', { result: { result: bytes } }, 0);
    expect(items?.[0]?.name).toBe('NEAR Fixture');
    expect(
      parseNearTokens('x.near', { result: { error: 'no method' } }, 0),
    ).toBeNull();
  });
});

describe('extra NFT parser bounds (iter47)', () => {
  it('refuses oversized provider arrays and unbounded fields', () => {
    const row = {
      token: { contract: { address: 'KT1abc' }, tokenId: '1', metadata: {} },
      balance: '1',
    };
    expect(parseTezosNfts(Array.from({ length: 1001 }, () => row), 0)).toBeNull();
    expect(
      parseTezosNfts(
        [{ ...row, token: { ...row.token, tokenId: 'x'.repeat(200) } }],
        0,
      ),
    ).toEqual([]);
    expect(
      parseHederaNfts(
        { nfts: [{ token_id: '0.0.1', serial_number: -1.5 }] },
        0,
      ),
    ).toEqual([]);
    expect(
      parseNearContracts({
        nfts: [{ contract_id: 'x.near' }, { contract_id: 'x.near' }],
      }),
    ).toEqual(['x.near']);
    expect(
      parseNearTokens('x.near', { result: { result: [256, 65] } }, 0),
    ).toBeNull();
    const info = { label: 'Ethereum', origin: 'https://eth.blockscout.com' };
    expect(
      parseBlockscoutNftPage(
        'eth',
        info,
        { items: Array.from({ length: 1001 }, () => ({})) },
        0,
      ),
    ).toBeNull();
    const page = parseBlockscoutNftPage(
      'eth',
      info,
      {
        items: [],
        next_page_params: { a: 'x'.repeat(600), b: 'ok', c: 1.5 },
      },
      0,
    );
    expect(page?.nextPageParams).toEqual({ b: 'ok' });
  });
});
