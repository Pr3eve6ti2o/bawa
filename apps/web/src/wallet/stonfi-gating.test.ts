// Lane P2 split tests: STON.fi library-level gating.
// - Signing requires the reviewed bound + intent + expected
//   mainnet signer; omitting any refuses before key use.
// - TON devnet identity: devnet mode, or a testnet-flagged signer
//   address (same account hash, wrong network flag), refuses.
// - Broadcast: a test-provenance account and devnet mode refuse
//   in the library, mirroring broadcastSigned — not only in UI.
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('./vault', () => ({ isTestVault: vi.fn(() => false) }));
vi.mock('./devnet', async (importOriginal) => {
  const actual = await importOriginal<typeof import('./devnet')>();
  return { ...actual, readDevnetEnabled: vi.fn(() => false) };
});

import { isTestVault } from './vault';
import { readDevnetEnabled, toTonTestnetUqAddress } from './devnet';
import { createTransactionIntent } from './signing-intent';
import {
  broadcastStonfiOrderTon,
  signStonfiOrderTonOffline,
} from './stonfi-signing';
import { buildStonfiTonOrderTx } from './stonfi-quotes';

const TEST_MNEMONIC =
  'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about';
const TEST_TON_ADDRESS = 'UQAzWZa6nM5mJev91wGc7VCSfBoIsYRqKJpV78N8Add9-RKY';
const ORDER = {
  messages: [
    {
      targetAddress: 'EQCy8Y18iib6qg8GSzouKHOxNop6fe1QLSeeN-q-nKMOzwGp',
      sendAmount: '400000000',
      payload: '',
    },
  ],
};
const boundOptions = () => ({
  maxTotalSendNano: '400000000',
  intent: createTransactionIntent(
    'ton',
    ORDER.messages[0]!.targetAddress,
    '400000000',
    '7',
  ),
  expectedFromAddress: TEST_TON_ADDRESS,
  expectedTargets: [ORDER.messages[0]!.targetAddress],
  maxJettonAmountBaseUnits: '0',
});

beforeEach(() => {
  // P2.4: STON.fi is an unverified path, off by default; this
  // file tests its other gates, so opt in per test.
  vi.stubEnv('VITE_ENABLE_UNVERIFIED_PATHS', '1');
  vi.mocked(isTestVault).mockReturnValue(false);
  vi.mocked(readDevnetEnabled).mockReturnValue(false);
});
afterEach(() => {
  vi.unstubAllEnvs();
});

describe('signStonfiOrderTonOffline gating (Lane P2)', () => {
  it('refuses an unbound order (no bound/intent/signer)', async () => {
    const result = await signStonfiOrderTonOffline(
      TEST_MNEMONIC,
      '',
      ORDER,
      7,
      {} as never,
    );
    expect(result.ok).toBe(false);
    if (!result.ok) expect(result.code).toBe('invalid-input');
  });

  it('refuses in devnet mode even with full binding', async () => {
    vi.mocked(readDevnetEnabled).mockReturnValue(true);
    const result = await signStonfiOrderTonOffline(
      TEST_MNEMONIC,
      '',
      ORDER,
      7,
      boundOptions(),
    );
    expect(result.ok).toBe(false);
    if (!result.ok) expect(result.reason).toContain('devnet');
  });

  it('refuses a testnet-flagged signer address (devnet identity)', async () => {
    const result = await signStonfiOrderTonOffline(
      TEST_MNEMONIC,
      '',
      ORDER,
      7,
      {
        ...boundOptions(),
        expectedFromAddress: toTonTestnetUqAddress(TEST_TON_ADDRESS),
      },
    );
    expect(result.ok).toBe(false);
    if (!result.ok) expect(result.reason).toContain('mainnet TON');
  });

  it('refuses a different mainnet account than the reviewed signer', async () => {
    const result = await signStonfiOrderTonOffline(
      TEST_MNEMONIC,
      '',
      ORDER,
      7,
      {
        ...boundOptions(),
        expectedFromAddress: ORDER.messages[0]!.targetAddress,
      },
    );
    expect(result.ok).toBe(false);
    if (!result.ok) expect(result.code).toBe('intent-mismatch');
  });

  it('signs with full binding and the reviewed mainnet signer', async () => {
    const result = await signStonfiOrderTonOffline(
      TEST_MNEMONIC,
      '',
      ORDER,
      7,
      boundOptions(),
    );
    expect(result.ok).toBe(true);
    if (result.ok) expect(result.from).toBe(TEST_TON_ADDRESS);
  });
});

describe('broadcastStonfiOrderTon gating (Lane P2)', () => {
  const BOC = 'dGVzdGJvYw==';

  it('refuses a test-provenance account without network', async () => {
    vi.mocked(isTestVault).mockReturnValue(true);
    const fetchFn = vi.fn();
    const result = await broadcastStonfiOrderTon(BOC, {
      fetchFn: fetchFn as never,
    });
    expect(result).toEqual({
      status: 'error',
      reason: 'Broadcast blocked: account has test provenance.',
    });
    expect(fetchFn).not.toHaveBeenCalled();
  });

  it('refuses in devnet mode without network', async () => {
    vi.mocked(readDevnetEnabled).mockReturnValue(true);
    const fetchFn = vi.fn();
    const result = await broadcastStonfiOrderTon(BOC, {
      fetchFn: fetchFn as never,
    });
    expect(result.status).toBe('error');
    if (result.status === 'error') expect(result.reason).toContain('devnet');
    expect(fetchFn).not.toHaveBeenCalled();
  });
});

describe('buildStonfiTonOrderTx gating (Lane B)', () => {
  it('refuses to build provider-chosen message targets while unverified paths are off', async () => {
    vi.stubEnv('VITE_ENABLE_UNVERIFIED_PATHS', '');
    let created = false;
    const result = await buildStonfiTonOrderTx(
      {
        fromChain: 'ton',
        toChain: 'base',
        quoteId: 'quote-1',
        settlement: 'swap',
        htlcHashingFunction: null,
        fromAddress: TEST_TON_ADDRESS,
        toAddress: '0x742d35Cc6634C0532925a3b844Bc454e4438f44e',
      },
      {
        createClient: () => {
          created = true;
          throw new Error('must not be created');
        },
      },
    );
    expect(result.ok).toBe(false);
    expect(created).toBe(false);
  });
});
