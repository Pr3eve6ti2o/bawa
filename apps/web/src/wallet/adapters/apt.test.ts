import { describe, expect, it, vi } from 'vitest';
import { createAptosAdapter, normaliseAptosAddress, parseFullnodeBalance } from './apt';
import { BROADCAST_DISABLED_MESSAGE, type FetchTransport } from './types';

const OWNER = '0x704370ac6f54975f14c54e36a68dbb2899fa7061b3436fe508267334c84611c0';
const APT = '0x1::aptos_coin::AptosCoin';

// Probe values (2026-12-04, live mainnet): the indexer returned this
// Deposit row for OWNER, and the fullnode transaction by version
// 8348668460 confirms it is real (tx
// 0x71a8d6954d90900c7dc23e5403722cb118a9e7bec4fa98787fbb0b089ce724f2,
// stablecoin Deposit 1051915 to OWNER).
const DEPOSIT_ROW = {
  owner_address: OWNER,
  asset_type: APT,
  amount: 1051915,
  type: '0x1::fungible_asset::Deposit',
  transaction_version: 8348668460,
  transaction_timestamp: '2026-12-04T06:39:54',
};
const WITHDRAW_ROW = {
  owner_address: OWNER,
  asset_type: APT,
  amount: 2500,
  type: '0x1::fungible_asset::Withdraw',
  transaction_version: 8348668400,
  transaction_timestamp: '2026-12-04T06:38:10',
};
const GAS_FEE_ROW = {
  owner_address: OWNER,
  asset_type: APT,
  amount: 35500,
  type: '0x1::aptos_coin::GasFeeEvent',
  transaction_version: 8348668300,
  transaction_timestamp: '2026-12-04T06:35:01',
};

function aptTransport(handlers: {
  activities?: unknown;
  balances?: unknown;
  fullnode?: unknown;
}): FetchTransport {
  return {
    request: vi.fn(async (url: string, init?: RequestInit) => {
      if (url.includes('/balance/')) {
        if (handlers.fullnode instanceof Error) throw handlers.fullnode;
        // Default: fullnode down, so balance tests exercise the
        // indexer fallback unless they opt in.
        if (handlers.fullnode === undefined) throw new Error('HTTP 503');
        return handlers.fullnode;
      }
      const body =
        typeof init?.body === 'string' ? JSON.parse(init.body) : {};
      const query = typeof body.query === 'string' ? body.query : '';
      if (query.includes('fungible_asset_activities')) {
        if (handlers.activities instanceof Error) throw handlers.activities;
        return handlers.activities;
      }
      if (query.includes('current_fungible_asset_balances')) {
        if (handlers.balances instanceof Error) throw handlers.balances;
        return handlers.balances;
      }
      throw new Error(`unexpected query ${query.slice(0, 80)}`);
    }),
  };
}

const okActivities = {
  data: {
    fungible_asset_activities: [DEPOSIT_ROW, WITHDRAW_ROW, GAS_FEE_ROW],
  },
};

describe('normaliseAptosAddress', () => {
  it('expands the short form to full 0x + 64 hex', () => {
    expect(normaliseAptosAddress('0x1')).toBe(
      '0x0000000000000000000000000000000000000000000000000000000000000001',
    );
  });

  it('lowercases and keeps a full-form address', () => {
    expect(normaliseAptosAddress(OWNER.toUpperCase())).toBe(OWNER);
  });

  it('rejects non-hex, over-long and empty input', () => {
    expect(normaliseAptosAddress('not-an-address')).toBeNull();
    expect(normaliseAptosAddress('0x' + 'a'.repeat(65))).toBeNull();
    expect(normaliseAptosAddress('')).toBeNull();
    expect(normaliseAptosAddress('704370ac6f54')).toBeNull();
  });
});

describe('aptos adapter — history', () => {
  it('maps Deposit to in and Withdraw/GasFee to out, all confirmed, APT only', async () => {
    const adapter = createAptosAdapter({
      transport: aptTransport({ activities: okActivities }),
    });
    const result = await adapter.getHistory(OWNER, 10);
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.source).toBe('aptos-indexer');
    expect(result.data).toHaveLength(3);
    const [deposit, withdraw, gas] = result.data;
    expect(deposit?.direction).toBe('in');
    expect(deposit?.amountBaseUnits).toBe('1051915');
    expect(deposit?.status).toBe('confirmed');
    expect(deposit?.chain).toBe('aptos');
    expect(deposit?.timestamp).toBe(Date.parse('2026-12-04T06:39:54'));
    // No hash is carried (see apt.ts): the payer page handles hash ''
    // like the SPL/Jetton/TRC-20 synthetic entries.
    expect(deposit?.hash).toBe('');
    expect(deposit?.explorerUrl).toBeNull();
    expect(withdraw?.direction).toBe('out');
    expect(withdraw?.amountBaseUnits).toBe('2500');
    expect(gas?.direction).toBe('out');
    expect(gas?.amountBaseUnits).toBe('35500');
  });

  it('drops non-APT rows and unknown event types instead of guessing a direction', async () => {
    const adapter = createAptosAdapter({
      transport: aptTransport({
        activities: {
          data: {
            fungible_asset_activities: [
              DEPOSIT_ROW,
              {
                ...DEPOSIT_ROW,
                asset_type:
                  '0xbae207659db88bea0cbead6da0ed00aac12edcdda169e591cd41c94180b46f3b',
                amount: 8860,
              },
              { ...DEPOSIT_ROW, type: '0x1::fungible_asset::Freeze' },
              { ...DEPOSIT_ROW, amount: 'not-a-number' },
            ],
          },
        },
      }),
    });
    const result = await adapter.getHistory(OWNER, 10);
    expect(result.status).toBe('ok');
    if (result.status !== 'ok') return;
    expect(result.data).toHaveLength(1);
    expect(result.data[0]?.amountBaseUnits).toBe('1051915');
  });

  it('clamps the history limit to 10 (the anonymous indexer budget)', async () => {
    const transport = aptTransport({ activities: okActivities });
    const adapter = createAptosAdapter({ transport });
    await adapter.getHistory(OWNER, 25);
    const request = (transport.request as ReturnType<typeof vi.fn>).mock
      .calls[0];
    const body = JSON.parse(String(request?.[1]?.body ?? '{}'));
    expect(String(body.query)).toContain('limit: 10');
  });

  it('returns an error for an invalid address', async () => {
    const adapter = createAptosAdapter({
      transport: aptTransport({ activities: okActivities }),
    });
    const result = await adapter.getHistory('not-an-address', 10);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toBe('Invalid Aptos address');
    }
  });

  it('returns the rate-limit reason on HTTP 429 (retryable, never an empty history)', async () => {
    const adapter = createAptosAdapter({
      transport: aptTransport({
        activities: new Error('HTTP 429'),
      }),
    });
    const result = await adapter.getHistory(OWNER, 10);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toMatch(/rate limit/i);
    }
  });

  it('returns the timeout reason on an indexer 408 errors payload', async () => {
    const adapter = createAptosAdapter({
      transport: aptTransport({
        activities: {
          errors: [
            {
              message:
                'Request Timed Out: Upstream took longer than 10000ms to respond',
              extensions: { code: '408' },
            },
          ],
        },
      }),
    });
    const result = await adapter.getHistory(OWNER, 10);
    expect(result.status).toBe('error');
    if (result.status === 'error') {
      expect(result.reason).toMatch(/timed out/i);
    }
  });

  it('returns an error on a malformed response', async () => {
    const adapter = createAptosAdapter({
      transport: aptTransport({ activities: { data: {} } }),
    });
    const result = await adapter.getHistory(OWNER, 10);
    expect(result.status).toBe('error');
  });
});

describe('aptos adapter — balance', () => {
  it('fullnode REST is primary: bare octas, genuine zero, unsafe is null', async () => {
    expect(parseFullnodeBalance(11120868786)).toBe('11120868786');
    expect(parseFullnodeBalance(0)).toBe('0');
    expect(parseFullnodeBalance(1.5)).toBeNull();
    expect(parseFullnodeBalance('123')).toBe('123');
    const adapter = createAptosAdapter({
      transport: aptTransport({ fullnode: 697600000 }),
    });
    const result = await adapter.getBalance(OWNER);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('697600000');
      expect(result.data.source).toBe('aptos-fullnode');
    }
  });

  it('returns the APT balance in octas with decimals 8', async () => {
    const adapter = createAptosAdapter({
      transport: aptTransport({
        balances: {
          data: {
            current_fungible_asset_balances: [{ amount: 123456789 }],
          },
        },
      }),
    });
    const result = await adapter.getBalance(OWNER);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('123456789');
      expect(result.data.decimals).toBe(8);
      expect(result.data.source).toBe('aptos-indexer');
    }
  });

  it('returns zero when the address has no balance row (fresh address)', async () => {
    const adapter = createAptosAdapter({
      transport: aptTransport({
        balances: { data: { current_fungible_asset_balances: [] } },
      }),
    });
    const result = await adapter.getBalance(OWNER);
    expect(result.status).toBe('ok');
    if (result.status === 'ok') {
      expect(result.data.valueBaseUnits).toBe('0');
    }
  });

  it('returns an error for an invalid address', async () => {
    const adapter = createAptosAdapter({
      transport: aptTransport({ balances: {} }),
    });
    const result = await adapter.getBalance('zzz');
    expect(result.status).toBe('error');
  });
});

describe('aptos adapter — unconnected capabilities', () => {
  it('reports fee-quote and tx inputs as unavailable, never faked', async () => {
    const adapter = createAptosAdapter({
      transport: aptTransport({}),
    });
    expect(adapter.chain).toBe('aptos');
    expect(adapter.networkId).toBe('aptos:1');
    const fee = await adapter.estimateFee();
    expect(fee.status).toBe('unavailable');
    const inputs = await adapter.getTxInputs(OWNER);
    expect(inputs.status).toBe('unavailable');
  });

  it('broadcast stays disabled', async () => {
    const adapter = createAptosAdapter({
      transport: aptTransport({}),
    });
    await expect(adapter.broadcast({})).rejects.toThrow(
      BROADCAST_DISABLED_MESSAGE,
    );
  });
});

describe('Iter43 amount bounds', () => {
  it('refuses an oversized digit-string balance', () => {
    expect(parseFullnodeBalance('9'.repeat(1001))).toBeNull();
    expect(parseFullnodeBalance('1000')).toBe('1000');
  });
});
