import { describe, expect, it, vi } from 'vitest';
import { createPublicClient, http } from 'viem';
import { sepolia } from 'viem/chains';

import { CHAINS } from './chains';
import {
  DEVNET_BROADCAST_CHAINS,
  DEVNET_CHAIN_CONFIGS,
  DEVNET_CHAINS,
  DEVNET_NETWORK_IDS,
  chainConfigForDevnetNetwork,
  createDevnetBtcBroadcast,
  createDevnetEthBroadcast,
  createDevnetTonBroadcast,
  createDevnetTrxBroadcast,
  devnetExplorerTxUrl,
  isDevnetBroadcastChain,
  isDevnetNetworkId,
} from './devnet-endpoints';
import type { FetchTransport } from './adapters/types';

const TXID = 'a'.repeat(64);

describe('devnet chain configs', () => {
  it('covers the four original chains plus the 2026-12-08 extension (56 total)', () => {
    expect(Object.keys(DEVNET_CHAIN_CONFIGS).sort()).toEqual([
      'abstract',
      'apechain',
      'arb',
      'astar',
      'aurora',
      'avax',
      'base',
      'berachain',
      'bsc',
      'btc',
      'celo',
      'chiliz',
      'conflux',
      'core',
      'cronos',
      'etc',
      'eth',
      'flare',
      'flowevm',
      'fraxtal',
      'fuse',
      'gnosis',
      'hemi',
      'hyperevm',
      'immutable',
      'ink',
      'iotex',
      'kava',
      'linea',
      'manta',
      'mantle',
      'matic',
      'metis',
      'mode',
      'monad',
      'op',
      'opbnb',
      'pulsechain',
      'ronin',
      'rootstock',
      'sei',
      'sol',
      'soneium',
      'songbird',
      'sonic',
      'syscoin',
      'telos',
      'theta',
      'ton',
      'trx',
      'unichain',
      'worldchain',
      'xdc',
      'xlayer',
      'zksync',
      'zora',
    ]);
    // DEVNET_CHAINS is derived from the config keys: same set, the
    // four original chains first, 56 total.
    expect(DEVNET_CHAINS.length).toBe(56);
    expect(DEVNET_CHAINS.slice(0, 4)).toEqual(['btc', 'eth', 'trx', 'ton']);
    expect([...DEVNET_CHAINS].sort()).toEqual(
      Object.keys(DEVNET_CHAIN_CONFIGS).sort(),
    );
  });

  it('every extension EVM chain carries a testnet chain id and RPC, and no history base except Sepolia', () => {
    for (const chain of DEVNET_CHAINS) {
      const config = DEVNET_CHAIN_CONFIGS[chain];
      if (config.evmChainId !== undefined) {
        expect(config.networkId).toBe(`eip155:${config.evmChainId}`);
        expect(config.rpcUrl).toMatch(/^https:\/\//);
        if (chain !== 'eth') {
          expect(config.historyBaseUrl).toBeUndefined();
        }
      }
    }
    expect(DEVNET_CHAIN_CONFIGS.eth.historyBaseUrl).toBe(
      'https://eth-sepolia.blockscout.com/api',
    );
    expect(DEVNET_CHAIN_CONFIGS.sol.genesisHash).toBe(
      'EtWTRABZaYq6iMfeYKouRu166VU2xqa1wcaWoxPkrZBG',
    );
  });

  it('broadcast cover is the four original chains only (exception E1)', () => {
    expect([...DEVNET_BROADCAST_CHAINS]).toEqual(['btc', 'eth', 'trx', 'ton']);
    for (const chain of ['btc', 'eth', 'trx', 'ton'] as const) {
      expect(isDevnetBroadcastChain(chain)).toBe(true);
    }
    for (const chain of ['bsc', 'sol', 'base', 'arb'] as const) {
      expect(isDevnetBroadcastChain(chain)).toBe(false);
    }
  });

  it('uses network ids that never collide with mainnet', () => {
    const mainnetIds = new Set(
      Object.values(CHAINS).map((config) => config.networkId),
    );
    for (const id of DEVNET_NETWORK_IDS) {
      expect(mainnetIds.has(id)).toBe(false);
      expect(isDevnetNetworkId(id)).toBe(true);
    }
    expect(isDevnetNetworkId('eip155:1')).toBe(false);
    expect(isDevnetNetworkId('bip122:000000000019d6689c085ae165831e93')).toBe(
      false,
    );
  });

  it('names the verified devnet endpoints (live-checked 2026-11-22)', () => {
    expect(DEVNET_CHAIN_CONFIGS.btc.apiBaseUrl).toBe(
      'https://mempool.space/testnet4/api',
    );
    expect(DEVNET_CHAIN_CONFIGS.btc.genesisHash).toBe(
      '00000000da84f2bafbbc53dee25a72ae507ff4914b867c565be350b0da8bf043',
    );
    expect(DEVNET_CHAIN_CONFIGS.eth.rpcUrl).toBe(
      'https://ethereum-sepolia-rpc.publicnode.com',
    );
    expect(DEVNET_CHAIN_CONFIGS.eth.evmChainId).toBe(11155111);
    expect(DEVNET_CHAIN_CONFIGS.trx.apiBaseUrl).toBe(
      'https://nile.trongrid.io',
    );
    expect(DEVNET_CHAIN_CONFIGS.ton.apiBaseUrl).toBe(
      'https://testnet.toncenter.com/api/v2/jsonRPC',
    );
  });

  it('resolves chains by devnet network id and throws for anything else', () => {
    expect(chainConfigForDevnetNetwork('eip155:11155111').id).toBe('eth');
    expect(
      chainConfigForDevnetNetwork(
        'bip122:00000000da84f2bafbbc53dee25a72ae507ff4914b867c565be350b0da8bf043',
      ).id,
    ).toBe('btc');
    expect(chainConfigForDevnetNetwork('tron:nile').id).toBe('trx');
    expect(chainConfigForDevnetNetwork('ton:-3').id).toBe('ton');
    expect(() => chainConfigForDevnetNetwork('eip155:1')).toThrow(
      /Unsupported network/,
    );
    expect(() => chainConfigForDevnetNetwork('bogus')).toThrow(
      /Unsupported network/,
    );
  });

  it('builds testnet explorer urls, never mainnet ones', () => {
    expect(devnetExplorerTxUrl('btc', TXID)).toBe(
      `https://mempool.space/testnet4/tx/${TXID}`,
    );
    expect(devnetExplorerTxUrl('eth', `0x${TXID}`)).toBe(
      `https://sepolia.etherscan.io/tx/0x${TXID}`,
    );
    expect(devnetExplorerTxUrl('trx', TXID)).toBe(
      `https://nile.tronscan.org/#/transaction/${TXID}`,
    );
    expect(devnetExplorerTxUrl('ton', TXID)).toBe(
      `https://testnet.tonviewer.com/transaction/${TXID}`,
    );
  });
});

describe('devnet broadcast closures', () => {
  it('BTC posts raw hex to mempool testnet4 and returns the txid', async () => {
    const fetchMock = vi.fn(async () => ({
      ok: true,
      status: 200,
      text: async () => TXID,
    }));
    vi.stubGlobal('fetch', fetchMock);
    try {
      const broadcast = createDevnetBtcBroadcast();
      const result = await broadcast(`0x${'ab'.repeat(100)}`);
      expect(result.txHash).toBe(TXID);
      expect(result.explorerUrl).toBe(
        `https://mempool.space/testnet4/tx/${TXID}`,
      );
      expect(fetchMock).toHaveBeenCalledTimes(1);
      const [url, init] = fetchMock.mock.calls[0] as unknown as [string, RequestInit];
      expect(url).toBe('https://mempool.space/testnet4/api/tx');
      expect(init.method).toBe('POST');
      expect(init.body).toBe('ab'.repeat(100));
    } finally {
      vi.unstubAllGlobals();
    }
  });

  it('BTC broadcast throws on an HTTP error', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => ({ ok: false, status: 400, text: async () => 'bad' })),
    );
    try {
      await expect(createDevnetBtcBroadcast()('abcd')).rejects.toThrow(
        /HTTP 400/,
      );
    } finally {
      vi.unstubAllGlobals();
    }
  });

  it('ETH sends the raw transaction through the Sepolia client', async () => {
    const hash = `0x${TXID}`;
    const client = {
      sendRawTransaction: vi.fn(async () => hash),
    } as unknown as ReturnType<typeof createPublicClient>;
    const broadcast = createDevnetEthBroadcast(client);
    const result = await broadcast(hash);
    expect(result.txHash).toBe(hash);
    expect(result.explorerUrl).toBe(
      `https://sepolia.etherscan.io/tx/${hash}`,
    );
    expect(client.sendRawTransaction).toHaveBeenCalledWith({
      serializedTransaction: hash,
    });
  });

  it('ETH broadcast rejects a non-hex payload', async () => {
    const client = createPublicClient({
      chain: sepolia,
      transport: http('https://ethereum-sepolia-rpc.publicnode.com'),
    });
    await expect(
      createDevnetEthBroadcast(client)('not-hex'),
    ).rejects.toThrow();
  });

  it('TRX posts the signed JSON to Nile and returns the txid', async () => {
    const transport: FetchTransport = {
      request: vi.fn(async () => ({ result: true, txid: TXID })),
    };
    const broadcast = createDevnetTrxBroadcast(
      transport,
      'https://nile.trongrid.io',
    );
    const signedJson = JSON.stringify({ txID: 'unsigned', raw_data: {} });
    const result = await broadcast(signedJson);
    expect(result.txHash).toBe(TXID);
    expect(result.explorerUrl).toBe(
      `https://nile.tronscan.org/#/transaction/${TXID}`,
    );
    expect(transport.request).toHaveBeenCalledWith(
      'https://nile.trongrid.io/wallet/broadcasttransaction',
      expect.objectContaining({ method: 'POST' }),
    );
  });

  it('TRX broadcast throws when Nile rejects the transaction', async () => {
    const transport: FetchTransport = {
      request: vi.fn(async () => ({
        result: false,
        code: 'SIGERROR',
        message: 'Signature format is error',
      })),
    };
    const broadcast = createDevnetTrxBroadcast(
      transport,
      'https://nile.trongrid.io',
    );
    await expect(broadcast('{}')).rejects.toThrow(/SIGERROR/);
  });

  it('TON sends the BOC to testnet TonCenter and returns the hex hash', async () => {
    const hashBytes = Buffer.from(
      Array.from({ length: 32 }, (_, i) => i),
    );
    const transport: FetchTransport = {
      request: vi.fn(async () => ({
        ok: true,
        result: hashBytes.toString('base64'),
      })),
    };
    const broadcast = createDevnetTonBroadcast(
      transport,
      'https://testnet.toncenter.com/api/v2/jsonRPC',
    );
    const result = await broadcast('BOCBASE64');
    expect(result.txHash).toBe(hashBytes.toString('hex'));
    expect(result.explorerUrl).toBe(
      `https://testnet.tonviewer.com/transaction/${hashBytes.toString('hex')}`,
    );
  });

  it('TON accepts an ok-object sendBoc result and uses the supplied message hash', async () => {
    // Live devnet finding (Lane D, 2026-11-22): the jsonRPC sendBoc
    // returns {"ok":true,"result":{"@type":"ok"}} — no hash at all.
    // The old code threw "expected a message hash" on every successful
    // broadcast, so the app reported "not broadcast" for transactions
    // that had in fact landed. The signer's message hash (supplied by
    // the caller) is the transaction identifier in that case.
    const hashHex = 'db42efc3dc58eddc70dd0083ade69292967b04e8323eb0e0f43ef412672c4c5b';
    const transport: FetchTransport = {
      request: vi.fn(async () => ({
        ok: true,
        result: { '@type': 'ok' },
      })),
    };
    const broadcast = createDevnetTonBroadcast(
      transport,
      'https://testnet.toncenter.com/api/v2/jsonRPC',
    );
    const result = await broadcast({
      boc: 'BOCBASE64',
      messageHash: `0x${hashHex}`,
    });
    expect(result.txHash).toBe(hashHex);
    expect(result.explorerUrl).toBe(
      `https://testnet.tonviewer.com/transaction/${hashHex}`,
    );
  });

  it('TON throws a clear error when the ok result carries no hash and none was supplied', async () => {
    const transport: FetchTransport = {
      request: vi.fn(async () => ({
        ok: true,
        result: { '@type': 'ok' },
      })),
    };
    const broadcast = createDevnetTonBroadcast(
      transport,
      'https://testnet.toncenter.com/api/v2/jsonRPC',
    );
    await expect(broadcast('BOCBASE64')).rejects.toThrow(
      /no message hash was supplied/,
    );
  });
});
