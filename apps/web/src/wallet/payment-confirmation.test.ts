// C-M07: the confirmation-policy evaluators wired into the payment
// pages — chain views fetched for real (fake RPC / fake mempool /
// fake Trongrid / fake TonAPI responses here), assessed with the
// pinned policy. Fixture hashes and heights only; no live network,
// no funds moved.
import { Buffer } from 'node:buffer';
import { describe, expect, it } from 'vitest';
import {
  assessPaymentTx,
  CONFIRMATIONS_ONLY_CHAINS,
  fetchPaymentChainView,
  isFinalizedUnsupportedError,
  supportsPaymentChainView,
  type PaymentPolicyVerdict,
} from './payment-confirmation';
import type { EvmRpcClient } from './adapters/token-balances';
import type { PaymentIncomingTx } from './payment-pages';

const EVM_HASH = `0x${'ab'.repeat(32)}`;
const BTC_HASH = 'aa'.repeat(32);
const TRX_HASH = 'bb'.repeat(32);
const TON_HASH = 'cc'.repeat(32);
const TON_HASH_B64 = Buffer.from(TON_HASH, 'hex').toString('base64');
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
  /** Error thrown by the finalised-block call only. */
  finalizedError?: Error;
  /** Raw result of the finalised-block call (shape tests). */
  finalizedResult?: unknown;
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
        if (tag === 'finalized') {
          if (opts.finalizedError !== undefined) throw opts.finalizedError;
          if (opts.finalizedResult !== undefined) return opts.finalizedResult;
          return { number: hex(finalized), hash: `0x${'22'.repeat(32)}` };
        }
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
  it('supports BTC, TRX, TON and every EVM chain', () => {
    expect(supportsPaymentChainView('btc')).toBe(true);
    expect(supportsPaymentChainView('eth')).toBe(true);
    expect(supportsPaymentChainView('op')).toBe(true);
    expect(supportsPaymentChainView('trx')).toBe(true);
    expect(supportsPaymentChainView('ton')).toBe(true);
    expect(supportsPaymentChainView('sol')).toBe(false);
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
    expect(verdict.state).toBe('reverted');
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

/** Fake Trongrid JSON fetch, keyed by endpoint. */
function trxFetch(opts: {
  found?: boolean;
  executed?: boolean;
  contractRet?: 'SUCCESS' | 'FAILED';
  blockNumber?: number;
  solidified?: number;
  throwOn?: string;
}): (url: string) => Promise<unknown> {
  const found = opts.found ?? true;
  const executed = opts.executed ?? true;
  const contractRet = opts.contractRet ?? 'SUCCESS';
  const blockNumber = opts.blockNumber ?? 100;
  const solidified = opts.solidified ?? 105;
  return async (url: string) => {
    if (opts.throwOn !== undefined && url.includes(opts.throwOn)) {
      throw new Error('boom');
    }
    if (url.includes('/wallet/gettransactionbyid')) {
      if (!found) return {};
      if (!executed) return { txID: TRX_HASH };
      return { txID: TRX_HASH, ret: [{ contractRet }] };
    }
    if (url.includes('/wallet/gettransactioninfobyid')) {
      if (!found) return {};
      return { id: TRX_HASH, blockNumber };
    }
    if (url.includes('/walletsolidity/getnowblock')) {
      return { block_header: { raw_data: { number: solidified } } };
    }
    throw new Error(`unexpected url ${url}`);
  };
}

/** Fake TonAPI JSON fetch, keyed by endpoint. */
function tonFetch(opts: {
  found?: boolean;
  success?: boolean;
  aborted?: boolean;
  bounced?: boolean;
  headSeqno?: number;
  throwOn?: string;
}): (url: string) => Promise<unknown> {
  const found = opts.found ?? true;
  const success = opts.success ?? true;
  const aborted = opts.aborted ?? false;
  const bounced = opts.bounced ?? false;
  const headSeqno = opts.headSeqno ?? 200;
  return async (url: string) => {
    if (opts.throwOn !== undefined && url.includes(opts.throwOn)) {
      throw new Error('boom');
    }
    if (url.includes('/v2/blockchain/transactions/')) {
      if (!found) throw new Error('HTTP 404');
      return {
        hash: TON_HASH,
        lt: 42954571000001,
        block: '(0,8000000000000000,40391966)',
        success,
        aborted,
        out_msgs: [
          {
            msg_type: 'int_msg',
            bounced,
            bounce: false,
            destination: { address: '0:08a386701030a10ae224e490666a6b80ad0a9712f4d7898065e760ae0503ad4e' },
            value: 985488590,
          },
        ],
      };
    }
    if (url.includes('/v2/blockchain/masterchain-head')) {
      return { seqno: headSeqno };
    }
    throw new Error(`unexpected url ${url}`);
  };
}

describe('TRX chain view (solidified)', () => {
  it('confirms when the inclusion block is solidified', async () => {
    const view = await fetchPaymentChainView('trx', TRX_HASH, {
      fetchJsonImpl: trxFetch({}),
    });
    expect(view.status).toBe('ok');
    const verdict = assessPaymentTx('trx', tx({ hash: TRX_HASH }), view);
    expect(verdict.state).toBe('confirmed');
    expect(verdict.settlementEligible).toBe(true);
    expect(verdict.confirmations).toBe(null);
  });

  it('is included when the inclusion block is not solidified yet', async () => {
    const view = await fetchPaymentChainView('trx', TRX_HASH, {
      fetchJsonImpl: trxFetch({ solidified: 99 }),
    });
    const verdict = assessPaymentTx('trx', tx({ hash: TRX_HASH }), view);
    expect(verdict.state).toBe('included');
    expect(verdict.settlementEligible).toBe(false);
  });

  it('never confirms a FAILED execution, even when the adapter said confirmed', async () => {
    const view = await fetchPaymentChainView('trx', TRX_HASH, {
      fetchJsonImpl: trxFetch({ contractRet: 'FAILED' }),
    });
    expect(view.status).toBe('reverted');
    const verdict = assessPaymentTx('trx', tx({ hash: TRX_HASH }), view);
    expect(verdict.state).toBe('reverted');
    expect(verdict.settlementEligible).toBe(false);
  });

  it('is unknown when the indexer does not know the transaction', async () => {
    const view = await fetchPaymentChainView('trx', TRX_HASH, {
      fetchJsonImpl: trxFetch({ found: false }),
    });
    expect(view.status).toBe('ok');
    const verdict = assessPaymentTx('trx', tx({ hash: TRX_HASH }), view);
    expect(verdict.state).toBe('unknown');
    expect(verdict.settlementEligible).toBe(false);
  });

  it('is unknown when the transaction is known but has no execution result yet', async () => {
    const view = await fetchPaymentChainView('trx', TRX_HASH, {
      fetchJsonImpl: trxFetch({ executed: false }),
    });
    const verdict = assessPaymentTx('trx', tx({ hash: TRX_HASH }), view);
    expect(verdict.state).toBe('unknown');
    expect(verdict.settlementEligible).toBe(false);
  });

  it('is unavailable when the solidified block cannot be fetched', async () => {
    const view = await fetchPaymentChainView('trx', TRX_HASH, {
      fetchJsonImpl: trxFetch({ throwOn: 'getnowblock' }),
    });
    expect(view.status).toBe('error');
    const verdict = assessPaymentTx('trx', tx({ hash: TRX_HASH }), view);
    expect(verdict.state).toBe('unavailable');
  });
});

describe('TON chain view (masterchain anchor)', () => {
  it('is included, never confirmed: the single-transaction view cannot observe delivery', async () => {
    // The TON policy needs an outgoing-message outcome of
    // 'delivered' to confirm, and that is only visible in the
    // destination's next transaction — so a fully included TON
    // payment caps at `included` by design, not by failure.
    const view = await fetchPaymentChainView('ton', TON_HASH, {
      fetchJsonImpl: tonFetch({}),
    });
    expect(view.status).toBe('ok');
    const verdict = assessPaymentTx('ton', tx({ hash: TON_HASH }), view);
    expect(verdict.state).toBe('included');
    expect(verdict.settlementEligible).toBe(false);
  });

  it('is included when the outgoing message bounced', async () => {
    const view = await fetchPaymentChainView('ton', TON_HASH, {
      fetchJsonImpl: tonFetch({ bounced: true }),
    });
    const verdict = assessPaymentTx('ton', tx({ hash: TON_HASH }), view);
    expect(verdict.state).toBe('included');
    expect(verdict.settlementEligible).toBe(false);
  });

  it('is included when the transaction failed', async () => {
    const view = await fetchPaymentChainView('ton', TON_HASH, {
      fetchJsonImpl: tonFetch({ success: false }),
    });
    const verdict = assessPaymentTx('ton', tx({ hash: TON_HASH }), view);
    expect(verdict.state).toBe('included');
    expect(verdict.settlementEligible).toBe(false);
  });

  it('is unknown when the indexer does not know the transaction', async () => {
    const view = await fetchPaymentChainView('ton', TON_HASH, {
      fetchJsonImpl: tonFetch({ found: false }),
    });
    expect(view.status).toBe('ok');
    const verdict = assessPaymentTx('ton', tx({ hash: TON_HASH }), view);
    expect(verdict.state).toBe('unknown');
    expect(verdict.settlementEligible).toBe(false);
  });

  it('matches a base64 transaction hash against the hex observation', async () => {
    const view = await fetchPaymentChainView('ton', TON_HASH, {
      fetchJsonImpl: tonFetch({}),
    });
    const verdict = assessPaymentTx('ton', tx({ hash: TON_HASH_B64 }), view);
    expect(verdict.state).toBe('included');
  });

  it('is unavailable when the masterchain head cannot be fetched', async () => {
    const view = await fetchPaymentChainView('ton', TON_HASH, {
      fetchJsonImpl: tonFetch({ throwOn: 'masterchain-head' }),
    });
    expect(view.status).toBe('error');
    const verdict = assessPaymentTx('ton', tx({ hash: TON_HASH }), view);
    expect(verdict.state).toBe('unavailable');
  });
});

describe('assessPaymentTx guards', () => {
  it('is unavailable for a chain with no view fetcher (SOL)', async () => {
    const view = await fetchPaymentChainView('sol', BTC_HASH);
    expect(view.status).toBe('unsupported');
    const verdict = assessPaymentTx('sol', tx({ hash: BTC_HASH }), view);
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

describe('R20 confirmations-only fallback (Fuse/ETC)', () => {
  const rpcError = (code: number, message: string): Error => {
    const error = new Error(message) as Error & { code?: number };
    error.code = code;
    return error;
  };
  const fuseError = () => rpcError(-39001, 'Unknown block error');
  const etcError = () => rpcError(-32000, 'finalized block not found');

  it('pins the allowlist to Fuse 12 and ETC 100 with the live-probed shapes', () => {
    expect(CONFIRMATIONS_ONLY_CHAINS.fuse.confirmationsRequired).toBe(12);
    expect(CONFIRMATIONS_ONLY_CHAINS.etc.confirmationsRequired).toBe(100);
    expect(isFinalizedUnsupportedError('fuse', fuseError())).toBe(true);
    expect(isFinalizedUnsupportedError('etc', etcError())).toBe(true);
    // Cross-chain shapes, wrong code and message-only do not count.
    expect(isFinalizedUnsupportedError('fuse', etcError())).toBe(false);
    expect(isFinalizedUnsupportedError('etc', fuseError())).toBe(false);
    expect(isFinalizedUnsupportedError('fuse', rpcError(-32000, 'Unknown block error'))).toBe(false);
    expect(isFinalizedUnsupportedError('fuse', new Error('Unknown block error'))).toBe(false);
    expect(isFinalizedUnsupportedError('eth', fuseError())).toBe(false);
    expect(isFinalizedUnsupportedError('op', etcError())).toBe(false);
  });

  it('detects the pinned shape carried in endpointErrors (ETC fallback timeout)', () => {
    const surfaced = new Error('Network error: timed out') as Error & {
      endpointErrors?: unknown[];
    };
    surfaced.endpointErrors = [etcError(), new Error('Network error: timed out')];
    expect(isFinalizedUnsupportedError('etc', surfaced)).toBe(true);
    const transientOnly = new Error('Network error: timed out') as Error & {
      endpointErrors?: unknown[];
    };
    transientOnly.endpointErrors = [new Error('HTTP 503'), new Error('Network error: timed out')];
    expect(isFinalizedUnsupportedError('etc', transientOnly)).toBe(false);
  });

  it('Fuse: settling at 1 and 11 confirmations, confirmed at 12, never silent', async () => {
    for (const [tip, state, eligible] of [
      [100, 'included', false],
      [110, 'included', false],
      [111, 'confirmed', true],
    ] as const) {
      const view = await fetchPaymentChainView('fuse', EVM_HASH, {
        evmClient: evmClient({ tip, finalizedError: fuseError() }),
      });
      expect(view.status).toBe('ok');
      const verdict = assessPaymentTx('fuse', tx(), view);
      expect(verdict.state).toBe(state);
      expect(verdict.settlementEligible).toBe(eligible);
      expect(verdict.finalitySource).toBe('confirmations-only');
      expect(verdict.reason).toContain('Fuse:');
      expect(verdict.reason).toContain('no finalised source');
    }
  });

  it('ETC: settling at 99 confirmations, confirmed at 100', async () => {
    const below = await fetchPaymentChainView('etc', EVM_HASH, {
      evmClient: evmClient({ tip: 198, finalizedError: etcError() }),
    });
    const belowVerdict = assessPaymentTx('etc', tx(), below);
    expect(belowVerdict.state).toBe('included');
    expect(belowVerdict.settlementEligible).toBe(false);
    expect(belowVerdict.reason).toContain('Ethereum Classic: 99 of 100 confirmations');
    const at = await fetchPaymentChainView('etc', EVM_HASH, {
      evmClient: evmClient({ tip: 199, finalizedError: etcError() }),
    });
    const atVerdict = assessPaymentTx('etc', tx(), at);
    expect(atVerdict.state).toBe('confirmed');
    expect(atVerdict.settlementEligible).toBe(true);
    expect(atVerdict.finalitySource).toBe('confirmations-only');
  });

  it('Fuse/ETC: canonical hash mismatch reorgs even past the required count', async () => {
    const view = await fetchPaymentChainView('fuse', EVM_HASH, {
      evmClient: evmClient({
        tip: 500,
        finalizedError: fuseError(),
        canonicalHash: `0x${'33'.repeat(32)}`,
      }),
    });
    const verdict = assessPaymentTx('fuse', tx(), view);
    expect(verdict.state).toBe('reorged');
    expect(verdict.settlementEligible).toBe(false);
  });

  it('transient finalised failure on Fuse stays unavailable (no silent arm)', async () => {
    const view = await fetchPaymentChainView('fuse', EVM_HASH, {
      evmClient: evmClient({ finalizedError: new Error('HTTP 503') }),
    });
    expect(view.status).toBe('error');
    expect(assessPaymentTx('fuse', tx(), view).state).toBe('unavailable');
  });

  it('null finalised result on Fuse is an error shape, not unsupported', async () => {
    const view = await fetchPaymentChainView('fuse', EVM_HASH, {
      evmClient: evmClient({ finalizedResult: null }),
    });
    expect(view.status).toBe('error');
    expect(assessPaymentTx('fuse', tx(), view).state).toBe('unavailable');
  });

  it('the pinned shape on a non-allowlisted chain stays unavailable', async () => {
    const view = await fetchPaymentChainView('op', EVM_HASH, {
      evmClient: evmClient({ finalizedError: fuseError() }),
    });
    expect(view.status).toBe('error');
    expect(assessPaymentTx('op', tx(), view).state).toBe('unavailable');
  });

  it('a real finalised block on Fuse uses the ordinary finalised rule', async () => {
    const view = await fetchPaymentChainView('fuse', EVM_HASH, {
      evmClient: evmClient({ tip: 111, finalized: 110 }),
    });
    const verdict = assessPaymentTx('fuse', tx(), view);
    expect(verdict.state).toBe('confirmed');
    expect(verdict.finalitySource).toBe('finalized');
    expect(verdict.reason).toContain('finalised inclusion');
  });

  it('mempool-only Fuse payment is seen and names the requirement', async () => {
    const view = await fetchPaymentChainView('fuse', EVM_HASH, {
      evmClient: evmClient({ receipt: null }),
    });
    const verdict = assessPaymentTx('fuse', tx({ status: 'pending' }), view);
    expect(verdict.state).toBe('seen');
    expect(verdict.settlementEligible).toBe(false);
    expect(verdict.finalitySource).toBe('confirmations-only');
    expect(verdict.reason).toContain('confirmations-only policy needs 12');
  });
});
