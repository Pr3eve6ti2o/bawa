// C-M07: the confirmation-policy evaluators wired into the payment
// pages — chain views fetched for real (fake RPC / fake mempool
// responses here), assessed with the pinned policy. Fixture hashes
// and heights only; no live network, no funds moved.
import { describe, expect, it } from 'vitest';
import {
  assessPaymentTx,
  fetchPaymentChainView,
  supportsPaymentChainView,
  type PaymentPolicyVerdict,
} from './payment-confirmation';
import type { EvmRpcClient } from './adapters/token-balances';
import type { PaymentIncomingTx } from './payment-pages';

const EVM_HASH = `0x${'ab'.repeat(32)}`;
const BTC_HASH = 'aa'.repeat(32);
const NOW = 1_797_000_000_000;

function tx(overrides: Partial<PaymentIncomingTx> = {}): PaymentIncomingTx {
  return {
    hash: EVM_HASH,
    amountBaseUnits: '5000000000',
    status: 'confirmed',
    confirmations: null,
    blockHeight: null,
    feeBaseUnits: null,
    explorerUrl: null,
    timestamp: NOW - 60_000,
    ...overrides,
  };
}

const hex = (n: number): string => `0x${n.toString(16)}`;

/** Fake EVM JSON-RPC client: receipt, tip, finalised and canonical block. */
function evmClient(opts: {
  receipt?: {
    blockNumber: number;
    blockHash: string;
    status: '0x1' | '0x0';
  } | null;
  tip?: number;
  finalized?: number;
  canonicalHash?: string;
  throwOn?: string;
}): EvmRpcClient {
  // `??` would swallow an explicit `receipt: null` (mempool-only),
  // so the default applies only when the key is absent.
  const receipt =
    opts.receipt === undefined
      ? {
          blockNumber: 100,
          blockHash: `0x${'11'.repeat(32)}`,
          status: '0x1' as const,
        }
      : opts.receipt;
  const tip = opts.tip ?? 115;
  const finalized = opts.finalized ?? 110;
  const canonicalHash = opts.canonicalHash ?? `0x${'11'.repeat(32)}`;
  return {
    request: async (args: { method: string; params?: unknown[] }) => {
      if (opts.throwOn === args.method) throw new Error('boom');
      if (args.method === 'eth_getTransactionReceipt') {
        if (receipt === null) return null;
        return {
          blockHash: receipt.blockHash,
          blockNumber: hex(receipt.blockNumber),
          status: receipt.status,
        };
      }
      if (args.method === 'eth_blockNumber') return hex(tip);
      if (args.method === 'eth_getBlockByNumber') {
        const [tag] = args.params ?? [];
        if (tag === 'finalized') return { number: hex(finalized), hash: `0x${'22'.repeat(32)}` };
        return { number: tag, hash: canonicalHash };
      }
      throw new Error(`unexpected method ${args.method}`);
    },
  };
}

/** Fake mempool.space JSON fetch, keyed by URL suffix. */
function btcFetch(opts: {
  confirmed?: boolean;
  blockHeight?: number;
  blockHash?: string;
  tip?: number;
  canonicalHash?: string;
  throwOn?: string;
}): (url: string) => Promise<unknown> {
  const confirmed = opts.confirmed ?? true;
  const blockHeight = opts.blockHeight ?? 800_000;
  const blockHash = opts.blockHash ?? '11'.repeat(32);
  const tip = opts.tip ?? 800_005;
  const canonicalHash = opts.canonicalHash ?? '11'.repeat(32);
  return async (url: string) => {
    if (opts.throwOn !== undefined && url.includes(opts.throwOn)) {
      throw new Error('boom');
    }
    if (url.endsWith(`/tx/${BTC_HASH}`)) {
      return confirmed
        ? { status: { confirmed: true, block_height: blockHeight, block_hash: blockHash } }
        : { status: { confirmed: false } };
    }
    if (url.endsWith('/blocks/tip/height')) return tip;
    if (url.includes('/block-height/')) return canonicalHash;
    throw new Error(`unexpected url ${url}`);
  };
}

describe('supportsPaymentChainView', () => {
  it('supports BTC and every EVM chain, not TRX or TON', () => {
    expect(supportsPaymentChainView('btc')).toBe(true);
    expect(supportsPaymentChainView('eth')).toBe(true);
    expect(supportsPaymentChainView('op')).toBe(true);
    expect(supportsPaymentChainView('trx')).toBe(false);
    expect(supportsPaymentChainView('ton')).toBe(false);
  });
});

describe('EVM chain view (ETH rule: finalised + 12)', () => {
  it('confirms at 16 confirmations with finalised inclusion', async () => {
    const view = await fetchPaymentChainView('eth', EVM_HASH, {
      evmClient: evmClient({}),
    });
    expect(view.status).toBe('ok');
    const verdict = assessPaymentTx('eth', tx(), view);
    expect(verdict.state).toBe('confirmed');
    expect(verdict.settlementEligible).toBe(true);
    expect(verdict.confirmations).toBe(16);
  });

  it('is included at 3 confirmations even when finalised', async () => {
    const view = await fetchPaymentChainView('eth', EVM_HASH, {
      evmClient: evmClient({ tip: 102 }),
    });
    const verdict = assessPaymentTx('eth', tx(), view);
    expect(verdict.state).toBe('included');
    expect(verdict.settlementEligible).toBe(false);
    expect(verdict.confirmations).toBe(3);
  });

  it('is included at 16 confirmations when inclusion is not finalised', async () => {
    const view = await fetchPaymentChainView('eth', EVM_HASH, {
      evmClient: evmClient({ finalized: 90 }),
    });
    const verdict = assessPaymentTx('eth', tx(), view);
    expect(verdict.state).toBe('included');
    expect(verdict.settlementEligible).toBe(false);
  });

  it('is reorged when the canonical hash differs at the inclusion height', async () => {
    const view = await fetchPaymentChainView('eth', EVM_HASH, {
      evmClient: evmClient({ canonicalHash: `0x${'33'.repeat(32)}` }),
    });
    const verdict = assessPaymentTx('eth', tx(), view);
    expect(verdict.state).toBe('reorged');
    expect(verdict.settlementEligible).toBe(false);
  });

  it('is seen while the transaction has no receipt (mempool-only)', async () => {
    const view = await fetchPaymentChainView('eth', EVM_HASH, {
      evmClient: evmClient({ receipt: null }),
    });
    const verdict = assessPaymentTx('eth', tx({ status: 'pending' }), view);
    expect(verdict.state).toBe('seen');
    expect(verdict.settlementEligible).toBe(false);
  });

  it('never confirms a reverted receipt, even when the adapter said confirmed', async () => {
    const view = await fetchPaymentChainView('eth', EVM_HASH, {
      evmClient: evmClient({
        receipt: { blockNumber: 100, blockHash: `0x${'11'.repeat(32)}`, status: '0x0' },
      }),
    });
    expect(view.status).toBe('reverted');
    const verdict = assessPaymentTx('eth', tx(), view);
    expect(verdict.state).toBe('included');
    expect(verdict.settlementEligible).toBe(false);
  });

  it('is unavailable when the RPC fails', async () => {
    const view = await fetchPaymentChainView('eth', EVM_HASH, {
      evmClient: evmClient({ throwOn: 'eth_getTransactionReceipt' }),
    });
    expect(view.status).toBe('error');
    const verdict = assessPaymentTx('eth', tx(), view);
    expect(verdict.state).toBe('unavailable');
  });
});

describe('BTC chain view (6 confirmations)', () => {
  it('confirms at 6 confirmations', async () => {
    const view = await fetchPaymentChainView('btc', BTC_HASH, {
      fetchJsonImpl: btcFetch({ tip: 800_005 }),
    });
    expect(view.status).toBe('ok');
    const verdict = assessPaymentTx('btc', tx({ hash: BTC_HASH }), view);
    expect(verdict.state).toBe('confirmed');
    expect(verdict.settlementEligible).toBe(true);
    expect(verdict.confirmations).toBe(6);
  });

  it('is included at 5 confirmations, even though the adapter calls it confirmed', async () => {
    // This is the C-M07 defect itself: the adapter marks any included
    // BTC transaction `confirmed`, so a 1-confirmation payment used to
    // show as completed. The policy verdict says `included`.
    const view = await fetchPaymentChainView('btc', BTC_HASH, {
      fetchJsonImpl: btcFetch({ tip: 800_004 }),
    });
    const verdict = assessPaymentTx('btc', tx({ hash: BTC_HASH }), view);
    expect(verdict.state).toBe('included');
    expect(verdict.settlementEligible).toBe(false);
    expect(verdict.confirmations).toBe(5);
  });

  it('is reorged when the canonical hash differs at the inclusion height', async () => {
    const view = await fetchPaymentChainView('btc', BTC_HASH, {
      fetchJsonImpl: btcFetch({ canonicalHash: '33'.repeat(32) }),
    });
    const verdict = assessPaymentTx('btc', tx({ hash: BTC_HASH }), view);
    expect(verdict.state).toBe('reorged');
    expect(verdict.settlementEligible).toBe(false);
  });

  it('is seen while the transaction is mempool-only', async () => {
    const view = await fetchPaymentChainView('btc', BTC_HASH, {
      fetchJsonImpl: btcFetch({ confirmed: false }),
    });
    const verdict = assessPaymentTx(
      'btc',
      tx({ hash: BTC_HASH, status: 'pending' }),
      view,
    );
    expect(verdict.state).toBe('seen');
    expect(verdict.settlementEligible).toBe(false);
  });

  it('is unavailable when mempool.space fails', async () => {
    const view = await fetchPaymentChainView('btc', BTC_HASH, {
      fetchJsonImpl: btcFetch({ throwOn: '/tx/' }),
    });
    expect(view.status).toBe('error');
    const verdict = assessPaymentTx('btc', tx({ hash: BTC_HASH }), view);
    expect(verdict.state).toBe('unavailable');
  });
});

describe('assessPaymentTx guards', () => {
  it('is unavailable for a chain with no view fetcher (TRX / TON)', async () => {
    const view = await fetchPaymentChainView('trx', BTC_HASH);
    expect(view.status).toBe('unsupported');
    const verdict = assessPaymentTx('trx', tx({ hash: BTC_HASH }), view);
    expect(verdict.state).toBe('unavailable');
  });

  it('never applies a view for a different transaction', async () => {
    const view = await fetchPaymentChainView('eth', EVM_HASH, {
      evmClient: evmClient({}),
    });
    expect(view.status).toBe('ok');
    const verdict = assessPaymentTx(
      'eth',
      tx({ hash: `0x${'cd'.repeat(32)}` }),
      view,
    );
    expect(verdict.state).toBe('unavailable');
  });

  it('exposes the verdict shape derivePaymentStatus consumes', () => {
    const verdict: PaymentPolicyVerdict = {
      state: 'confirmed',
      settlementEligible: true,
      confirmations: 6,
      reason: 'BTC: 6 confirmations, at least the customary 6.',
    };
    expect(verdict.settlementEligible).toBe(true);
  });
});
