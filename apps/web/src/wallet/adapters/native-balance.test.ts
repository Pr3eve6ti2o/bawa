/**
 * Native balance adapter tests (iteration 29, 2026-12-16).
 * Fixtures mirror the live provider shapes probed the same day
 * for XRP, Stellar, NEAR, Tezos, Algorand and Kaspa. No
 * network: a stub transport answers by URL. Pins: each genuine
 * zero shape, unreadable bodies are errors never zero, Stellar
 * stroop conversion is exact, fallback sources answer when the
 * primary fails, and history/fee/tx-inputs stay unavailable.
 */
import { describe, expect, it } from 'vitest';
import {
  NATIVE_BALANCE_CHAINS,
  createNativeBalanceAdapter,
  isNativeBalanceAddress,
  parseAlgorandBalance,
  parseFilecoinBalance,
  parseFilfoxBalance,
  hederaPublicKey,
  parseHederaAccountBalance,
  parseHederaAccountsBalance,
  parseHyperliquidBalance,
  parseKaspaBalance,
  parsePolkadotBalance,
  polkadotAccountId,
  polkadotAccountStorageKey,
  parseNearBalance,
  parseStellarBalance,
  parseTezosBalance,
  parseXrpBalance,
  type NativeBalanceSpec,
} from './native-balance';
import type { FetchTransport } from './types';

const ADDRESSES: Record<string, string> = {
  xrp: 'r9cZA1mLK5R5Am25ArfXFmqgNwjZgnfk59',
  stellar: 'GAAZI4TCR3TY5OJHCTJC2A4QSY6CJWJH5IAJTGKIN2ER7LBNVKOCCWN7',
  near: 'a'.repeat(64),
  tezos: 'tz1burnburnburnburnburnburnburjAYjjX',
  algorand: 'B3BRYCF3FQDPOQZUF3OUKE6X54UM3ZF3OSIX7XHZQ5DKI5TXBUHGFVIW6E',
  kaspa: 'kaspa:qp6d97y4q2xgccmurv3rgf02lghkn4nle5fh92n6z03y2lqv6nnggllk05qnp',
  filecoin: 'f1fyjtz2oo52mpgplyeqtl2p7egqz2eog75ro5jty',
  polkadot: '16P6nQ6oigiaVm3GwvSLsNgDhmVpy23YRU5TiRPeQGShjRsi',
  hedera: '0.0.302a300506032b657003210002914efcf5a8f49423ae9b86d14d4f696ce99f5d076185996caca98f132faf9a',
  hyperliquid: '0x000000000000000000000000000000000000dEaD',
};

function specFor(chain: string): NativeBalanceSpec {
  const spec = NATIVE_BALANCE_CHAINS.find((s) => s.chain === chain);
  if (spec === undefined) throw new Error('missing spec ' + chain);
  return spec;
}

describe('native balance spec table', () => {
  it('covers the ten chains with pinned decimals and network ids', () => {
    expect(NATIVE_BALANCE_CHAINS.map((s) => s.chain)).toEqual([
      'xrp', 'stellar', 'near', 'tezos', 'algorand', 'kaspa',
      'filecoin', 'polkadot', 'hedera', 'hyperliquid',
    ]);
    expect(specFor('xrp')).toMatchObject({ decimals: 6, networkId: 'xrpl:0' });
    expect(specFor('stellar')).toMatchObject({ decimals: 7 });
    expect(specFor('near')).toMatchObject({ decimals: 24, networkId: 'near:mainnet' });
    expect(specFor('tezos')).toMatchObject({ decimals: 6 });
    expect(specFor('algorand')).toMatchObject({ decimals: 6 });
    expect(specFor('kaspa')).toMatchObject({ decimals: 8, networkId: 'kaspa:mainnet' });
    expect(specFor('filecoin')).toMatchObject({ decimals: 18, networkId: 'eip155:314' });
    expect(specFor('polkadot')).toMatchObject({ decimals: 10 });
    expect(specFor('hedera')).toMatchObject({ decimals: 8, networkId: 'hedera:mainnet' });
    expect(specFor('hyperliquid')).toMatchObject({ decimals: 8, networkId: 'hyperliquid:mainnet' });
  });

  it('address shape validation is per chain', () => {
    for (const spec of NATIVE_BALANCE_CHAINS) {
      expect(isNativeBalanceAddress(spec.chain, ADDRESSES[spec.chain] as string)).toBe(true);
      if (spec.chain !== 'hyperliquid') {
        expect(isNativeBalanceAddress(spec.chain, '0x000000000000000000000000000000000000dEaD')).toBe(false);
      }
    }
    expect(isNativeBalanceAddress('near', 'someone.near')).toBe(true);
    expect(isNativeBalanceAddress('kaspa', 'kaspa:qp6d97y4q2xgccmurv3rgf02lghkn4nle5fh92n6z03y2lqv6nnggllk05qnx')).toBe(false);
    expect(isNativeBalanceAddress('filecoin', 'f01000')).toBe(true);
    expect(isNativeBalanceAddress('polkadot', '16P6nQ6oigiaVm3GwvSLsNgDhmVpy23YRU5TiRPeQGShjRsj')).toBe(false);
    expect(isNativeBalanceAddress('hedera', '0.0.98')).toBe(true);
    expect(isNativeBalanceAddress('hedera', '0.0.4LQLCW4R3MNL7IZ3E77IYT4N4ULBECUU')).toBe(true);
    expect(isNativeBalanceAddress('hedera', '0.0.302a3005')).toBe(false);
    expect(isNativeBalanceAddress('hyperliquid', '0x1234')).toBe(false);
  });
});

describe('native balance parsing', () => {
  it('xrp drops, actNotFound zero, malformed is null', () => {
    expect(parseXrpBalance({ result: { account_data: { Balance: '13557327043' } } })).toBe('13557327043');
    expect(parseXrpBalance({ result: { error: 'actNotFound' } })).toBe('0');
    expect(parseXrpBalance({ result: { error: 'actMalformed' } })).toBeNull();
    expect(parseXrpBalance({})).toBeNull();
  });

  it('stellar decimal string converts to stroops exactly', () => {
    expect(parseStellarBalance({ balances: [{ asset_type: 'native', balance: '113.9610013' }] })).toBe('1139610013');
    expect(parseStellarBalance({ balances: [{ asset_type: 'credit_alphanum4', balance: '5.0' }, { asset_type: 'native', balance: '0.0000001' }] })).toBe('1');
    expect(parseStellarBalance({ balances: [{ asset_type: 'native', balance: '0.0000000' }] })).toBe('0');
    expect(parseStellarBalance({ balances: [] })).toBeNull();
    expect(parseStellarBalance({ balances: [{ asset_type: 'native', balance: '1.12345678' }] })).toBeNull();
  });

  it('near yocto, unknown account zero, other errors null', () => {
    expect(parseNearBalance({ result: { amount: '69275457582523329944268221650' } })).toBe('69275457582523329944268221650');
    expect(parseNearBalance({ error: { cause: { name: 'UNKNOWN_ACCOUNT' } } })).toBe('0');
    expect(parseNearBalance({ error: { cause: { name: 'OTHER' } } })).toBeNull();
    expect(parseNearBalance({ result: {} })).toBeNull();
  });

  it('tezos mutez string and zero', () => {
    expect(parseTezosBalance('459351991')).toBe('459351991');
    expect(parseTezosBalance('0')).toBe('0');
    expect(parseTezosBalance('1.5')).toBeNull();
    expect(parseTezosBalance(null)).toBeNull();
  });

  it('algorand and kaspa integer amounts, unsafe is null', () => {
    expect(parseAlgorandBalance({ amount: 39465066174 })).toBe('39465066174');
    expect(parseAlgorandBalance({ amount: 0 })).toBe('0');
    expect(parseAlgorandBalance({ amount: 1.5 })).toBeNull();
    expect(parseKaspaBalance({ balance: 1123198328703218 })).toBe('1123198328703218');
    expect(parseKaspaBalance({ balance: 0 })).toBe('0');
    expect(parseKaspaBalance({})).toBeNull();
  });

  it('filecoin attoFIL string, genuine zero, rpc error is null', () => {
    expect(parseFilecoinBalance({ result: '20000000000000000' })).toBe('20000000000000000');
    expect(parseFilecoinBalance({ result: '0' })).toBe('0');
    expect(parseFilecoinBalance({ error: { code: -32700, message: 'bad address' } })).toBeNull();
    expect(parseFilecoinBalance({ result: 5 })).toBeNull();
    expect(parseFilfoxBalance({ balance: '1030000000001' })).toBe('1030000000001');
    expect(parseFilfoxBalance({ address: 'f1fyjtz2oo52mpgplyeqtl2p7egqz2eog75ro5jty' })).toBeNull();
  });

  it('polkadot SS58 checksum, storage key and AccountInfo total', () => {
    const address = '16P6nQ6oigiaVm3GwvSLsNgDhmVpy23YRU5TiRPeQGShjRsi';
    expect(polkadotAccountId(address)).not.toBeNull();
    expect(polkadotAccountStorageKey(address)).toBe(
      '0x26aa394eea5630e07c48ae0c9558cef7b99d880ec681799c0cf30e8886371da9000c143d12a73a70464df3694fdcc75aee080855f606cce66bdfffb8a73c54a440fa4a4ea1f9a487b7e2dadedaac205b',
    );
    // Live AccountInfo fixture: free 25602365886 + reserved
    // 200410000000 planck; frozen is a subset of free.
    expect(parsePolkadotBalance({
      result: '0x01000000010000000100000000000000be1905f605000000000000000000000080ea5da92e000000000000000000000000000000000000000000000000000000000000000000000000000000000000',
    })).toBe('226012365886');
    expect(parsePolkadotBalance({ result: null })).toBe('0');
    expect(parsePolkadotBalance({ error: { message: 'no' } })).toBeNull();
    expect(parsePolkadotBalance({ result: '0x1234' })).toBeNull();
  });
});


describe('hedera and hyperliquid parsing (iteration 31)', () => {
  it('hedera public-key list sums live accounts, empty is zero', () => {
    expect(hederaPublicKey(ADDRESSES['hedera'] as string)).toBe(
      '302a300506032b657003210002914efcf5a8f49423ae9b86d14d4f696ce99f5d076185996caca98f132faf9a',
    );
    expect(hederaPublicKey('0.0.98')).toBeNull();
    // Live shape: one key controlling two accounts is summed;
    // a deleted account contributes nothing.
    expect(parseHederaAccountsBalance({
      accounts: [
        { account: '0.0.3', deleted: false, balance: { balance: 20249200987888 } },
        { account: '0.0.10445433', deleted: false, balance: { balance: 99886862 } },
        { account: '0.0.9', deleted: true, balance: { balance: 5 } },
      ],
      links: { next: null },
    })).toBe('20249300874750');
    expect(parseHederaAccountsBalance({ accounts: [], links: { next: null } })).toBe('0');
    expect(parseHederaAccountsBalance({
      accounts: [{ balance: { balance: 1 } }],
      links: { next: '/api/v1/accounts?limit=100' },
    })).toBeNull();
    expect(parseHederaAccountsBalance({ accounts: [{ balance: {} }] })).toBeNull();
    expect(parseHederaAccountBalance({ balance: { balance: 353691173741569 } }))
      .toBe('353691173741569');
    expect(parseHederaAccountBalance({})).toBeNull();
  });

  it('hyperliquid spot HYPE total converts exactly, absent is zero', () => {
    expect(parseHyperliquidBalance({
      balances: [
        { coin: 'USDC', token: 0, total: '1020.07983297' },
        { coin: 'HYPE', token: 150, total: '1673.78676325' },
      ],
    })).toBe('167378676325');
    expect(parseHyperliquidBalance({ balances: [] })).toBe('0');
    expect(parseHyperliquidBalance({
      balances: [{ coin: 'USDC', token: 0, total: '5.0' }],
    })).toBe('0');
    // A different token reusing the HYPE name is not native HYPE.
    expect(parseHyperliquidBalance({
      balances: [{ coin: 'HYPE', token: 999, total: '5.0' }],
    })).toBe('0');
    expect(parseHyperliquidBalance({
      balances: [{ coin: 'HYPE', token: 150, total: '1.123456789' }],
    })).toBeNull();
    expect(parseHyperliquidBalance({})).toBeNull();
  });
});

describe('native balance adapter (stub transport)', () => {
  it('xrp balance ok, history and fee honestly unavailable', async () => {
    const transport = {
      request: async (url: string) => {
        expect(url).toBe('https://xrplcluster.com');
        return { result: { account_data: { Balance: '20000000' } } };
      },
    } as FetchTransport;
    const adapter = createNativeBalanceAdapter(specFor('xrp'), { transport });
    const balance = await adapter.getBalance(ADDRESSES['xrp'] as string);
    expect(balance.status).toBe('ok');
    if (balance.status === 'ok') {
      expect(balance.data.valueBaseUnits).toBe('20000000');
      expect(balance.data.decimals).toBe(6);
      expect(balance.data.source).toBe('xrplcluster');
    }
    expect((await adapter.getHistory(ADDRESSES['xrp'] as string)).status).toBe('unavailable');
    expect((await adapter.estimateFee()).status).toBe('unavailable');
    expect((await adapter.getTxInputs(ADDRESSES['xrp'] as string)).status).toBe('unavailable');
  });

  it('stellar 404 is a genuine zero, other failures use the fallback', async () => {
    const notFound = {
      request: async () => { throw new Error('HTTP 404'); },
    } as FetchTransport;
    const zero = await createNativeBalanceAdapter(specFor('stellar'), { transport: notFound })
      .getBalance(ADDRESSES['stellar'] as string);
    expect(zero.status).toBe('ok');
    if (zero.status === 'ok') expect(zero.data.valueBaseUnits).toBe('0');

    const flaky = {
      request: async (url: string) => {
        if (url.includes('horizon.stellar.org')) throw new Error('HTTP 503');
        return { balances: [{ asset_type: 'native', balance: '2.5000000' }] };
      },
    } as FetchTransport;
    const balance = await createNativeBalanceAdapter(specFor('stellar'), { transport: flaky })
      .getBalance(ADDRESSES['stellar'] as string);
    expect(balance.status).toBe('ok');
    if (balance.status === 'ok') {
      expect(balance.data.valueBaseUnits).toBe('25000000');
      expect(balance.data.source).toBe('horizon-lobstr');
    }
  });

  it('invalid address and unreadable body are errors, never zero', async () => {
    const transport = {
      request: async () => ({ nope: true }),
    } as FetchTransport;
    const adapter = createNativeBalanceAdapter(specFor('kaspa'), { transport });
    expect((await adapter.getBalance('nope')).status).toBe('error');
    expect((await adapter.getBalance(ADDRESSES['kaspa'] as string)).status).toBe('error');
  });
});
