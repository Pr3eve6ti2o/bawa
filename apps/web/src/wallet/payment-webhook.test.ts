import { describe, expect, it } from 'vitest';
import type { PaymentStatusResult } from './payment-pages';
import {
  canonicalEventBody,
  claimEventId,
  deriveWebhookEvents,
  eventIdFor,
  outboxAttempt,
  outboxDelaySeconds,
  outboxEnqueue,
  signWebhook,
  validateWatchRecord,
  verifyWebhook,
  type WatchRecord,
} from './payment-webhook';

const watch: WatchRecord = {
  paymentId: 'pay_123',
  merchantRef: 'order-42',
  chain: 'btc',
  address: '1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa',
  tokenContract: null,
  expectedBaseUnits: '1000000',
  createdAtMs: 1_700_000_000_000,
  webhookUrl: 'https://merchant.example/hooks/bawa',
};

function result(
  status: PaymentStatusResult['status'],
  received: string,
): PaymentStatusResult {
  return {
    status,
    receivedBaseUnits: received,
    expectedBaseUnits: '1000000',
    remainingBaseUnits: String(
      Math.max(0, 1_000_000 - Number(received)),
    ),
    completingTx:
      status === 'completed'
        ? {
            hash: 'abc123',
            amountBaseUnits: received,
            status: 'confirmed',
            confirmations: 6,
            blockHeight: 800_000,
            feeBaseUnits: null,
            explorerUrl: null,
            timestamp: 1_700_000_100_000,
          }
        : null,
    countedTxs:
      received === '0'
        ? []
        : [
            {
              hash: 'abc123',
              amountBaseUnits: received,
              status: 'confirmed',
              confirmations: 6,
              blockHeight: 800_000,
              feeBaseUnits: null,
              explorerUrl: null,
              timestamp: 1_700_000_100_000,
            },
          ],
    paidLate: false,
  } as PaymentStatusResult;
}

describe('validateWatchRecord', () => {
  it('accepts an address-list watch', () => {
    expect(validateWatchRecord(watch)).toEqual([]);
  });

  it('refuses bwk_ keys, xpubs and phrases in any field', () => {
    expect(
      validateWatchRecord({ ...watch, merchantRef: 'bwk_abc123' }).length,
    ).toBeGreaterThan(0);
    expect(
      validateWatchRecord({
        ...watch,
        address: `xpub${'A'.repeat(60)}`,
      }).length,
    ).toBeGreaterThan(0);
    expect(
      validateWatchRecord({
        ...watch,
        merchantRef:
          'legal winner thank year wave sausage worth useful legal winner thank yellow',
      }).length,
    ).toBeGreaterThan(0);
  });

  it('refuses xprv, embedded bwk_ and PEM material', () => {
    expect(
      validateWatchRecord({ ...watch, address: `xprv${'A'.repeat(60)}` })
        .length,
    ).toBeGreaterThan(0);
    expect(
      validateWatchRecord({ ...watch, merchantRef: 'ref-bwk_abc123' })
        .length,
    ).toBeGreaterThan(0);
    // Header assembled in parts: the literal PEM header in source
    // trips scripts/secret-scan.mjs, which flags any committed PEM
    // block. The runtime value under test is unchanged.
    expect(
      validateWatchRecord({
        ...watch,
        merchantRef: '-----BEGIN ' + 'PRIVATE KEY-----',
      }).length,
    ).toBeGreaterThan(0);
  });

  it('refuses credential, fragment and private-host webhook URLs (SSRF)', () => {
    for (const webhookUrl of [
      'https://user:pass@merchant.example/hooks',
      'https://merchant.example/hooks#frag',
      'https://localhost/hooks',
      'https://127.0.0.1/hooks',
      'https://10.0.0.5/hooks',
      'https://172.16.0.5/hooks',
      'https://192.168.1.5/hooks',
      'https://169.254.169.254/latest/meta-data',
      'https://[::1]/hooks',
      'https://hooks.local/bawa',
    ]) {
      expect(
        validateWatchRecord({ ...watch, webhookUrl }).length,
        webhookUrl,
      ).toBeGreaterThan(0);
    }
    expect(validateWatchRecord(watch)).toEqual([]);
  });

  it('refuses a zero expected amount', () => {
    expect(
      validateWatchRecord({ ...watch, expectedBaseUnits: '0' }).length,
    ).toBeGreaterThan(0);
  });

  it('refuses non-https webhooks and float amounts', () => {
    expect(
      validateWatchRecord({ ...watch, webhookUrl: 'http://x.example/h' })
        .length,
    ).toBeGreaterThan(0);
    expect(
      validateWatchRecord({ ...watch, expectedBaseUnits: '0.01' }).length,
    ).toBeGreaterThan(0);
  });
});

describe('deriveWebhookEvents', () => {
  it('emits completed once; identical re-observation emits nothing', () => {
    const done = result('completed', '1000000');
    const events = deriveWebhookEvents('m1', watch, result('pending', '0'), done);
    expect(events.map((e) => e.type)).toEqual(['payment.completed']);
    expect(events[0]?.verifyOnChain).toBe(true);
    expect(events[0]?.ageKnown).toBe(true);
    expect(deriveWebhookEvents('m1', watch, done, done)).toEqual([]);
  });

  it('deterministic IDs: restart re-observation regenerates the same ID', () => {
    const done = result('completed', '1000000');
    expect(eventIdFor('m1', watch, 'payment.completed', done)).toBe(
      eventIdFor('m1', watch, 'payment.completed', done),
    );
    expect(eventIdFor('m1', watch, 'payment.completed', done)).not.toBe(
      eventIdFor('m2', watch, 'payment.completed', done),
    );
  });

  it('partial top-up emits a new partial event with a new ID', () => {
    const first = deriveWebhookEvents(
      'm1',
      watch,
      result('pending', '0'),
      result('partial', '400000'),
    );
    const second = deriveWebhookEvents(
      'm1',
      watch,
      result('partial', '400000'),
      result('partial', '700000'),
    );
    expect(first[0]?.type).toBe('payment.partial');
    expect(second[0]?.type).toBe('payment.partial');
    expect(first[0]?.id).not.toBe(second[0]?.id);
  });

  it('received total dropping after completion emits reorged', () => {
    const events = deriveWebhookEvents(
      'm1',
      watch,
      result('completed', '1000000'),
      result('partial', '400000'),
    );
    expect(events.map((e) => e.type)).toContain('payment.reorged');
  });

  it('legacy unknown-age watch is flagged, never auto-fulfilled', () => {
    const events = deriveWebhookEvents(
      'm1',
      { ...watch, createdAtMs: null },
      result('pending', '0'),
      result('completed', '1000000'),
    );
    expect(events[0]?.ageKnown).toBe(false);
  });
});

describe('signing', () => {
  it('round-trips and rejects tamper, wrong secret and stale time', () => {
    const body = canonicalEventBody(
      deriveWebhookEvents(
        'm1',
        watch,
        result('pending', '0'),
        result('completed', '1000000'),
      )[0] as never,
    );
    const header = signWebhook('server-secret', 1_700_000_000, body);
    expect(verifyWebhook('server-secret', header, body, 1_700_000_100)).toBe(
      true,
    );
    expect(
      verifyWebhook('server-secret', header, `${body} `, 1_700_000_100),
    ).toBe(false);
    expect(verifyWebhook('other-secret', header, body, 1_700_000_100)).toBe(
      false,
    );
    expect(verifyWebhook('server-secret', header, body, 1_700_001_000)).toBe(
      false,
    );
  });

  it('canonical body is key-order stable', () => {
    const event = deriveWebhookEvents(
      'm1',
      watch,
      result('pending', '0'),
      result('completed', '1000000'),
    )[0];
    expect(event).toBeDefined();
    const reversed = Object.fromEntries(
      Object.entries(event as object).reverse(),
    ) as never;
    expect(canonicalEventBody(reversed)).toBe(
      canonicalEventBody(event as never),
    );
  });
});

describe('signing guards + event-id framing', () => {
  it('empty secret and bad timestamps never sign or verify', () => {
    expect(() => signWebhook('', 1_700_000_000, '{}')).toThrow();
    expect(() => signWebhook('s', 1.5, '{}')).toThrow();
    expect(() => signWebhook('s', -1, '{}')).toThrow();
    const header = signWebhook('s', 1_700_000_000, '{}');
    expect(verifyWebhook('', header, '{}', 1_700_000_000)).toBe(false);
    expect(verifyWebhook('s', header, '{}', 1_700_000_000, -1)).toBe(false);
    expect(verifyWebhook('s', header, '{}', 1_700_000_000, Number.NaN)).toBe(
      false,
    );
  });

  it('a pipe inside an ID cannot collide two event tuples', () => {
    const done = result('completed', '1000000');
    const a = eventIdFor('m|pay_123', { ...watch, paymentId: 'x' }, 'payment.completed', done);
    const b = eventIdFor('m', { ...watch, paymentId: 'pay_123|x' }, 'payment.completed', done);
    expect(a).not.toBe(b);
  });

  it('malformed received totals never throw in transition derivation', () => {
    const bad = { ...result('partial', '400000'), receivedBaseUnits: 'NaN' };
    expect(() =>
      deriveWebhookEvents('m1', watch, result('completed', '1000000'), bad),
    ).not.toThrow();
  });
});

describe('outbox + dedupe', () => {
  it('enqueue dedupes, ack settles, failures back off then dead-letter', () => {
    let entries = outboxEnqueue([], 'evt_1');
    entries = outboxEnqueue(entries, 'evt_1');
    expect(entries).toHaveLength(1);
    entries = outboxAttempt(entries, 'evt_1', false);
    expect(entries[0]?.nextDelaySeconds).toBe(outboxDelaySeconds(1));
    for (let i = 0; i < 10; i += 1) {
      entries = outboxAttempt(entries, 'evt_1', false);
    }
    expect(entries[0]?.state).toBe('dead');
    const acked = outboxAttempt(outboxEnqueue([], 'evt_2'), 'evt_2', true);
    expect(acked[0]?.state).toBe('acked');
  });

  it('receiver claim is first-only', () => {
    const seen = new Set<string>();
    const store = {
      claim: (id: string) => {
        if (seen.has(id)) return false;
        seen.add(id);
        return true;
      },
    };
    expect(claimEventId(store, 'evt_1')).toBe(true);
    expect(claimEventId(store, 'evt_1')).toBe(false);
  });
});
