// B15: prevout verification — txid, vout value and address
// must match the previous transaction before signing.
import { describe, expect, it } from 'vitest';
import { verifyBtcPrevouts } from './btc-prevout';

const TXID = 'a'.repeat(64);
const FROM = 'bc1qxy2kgdygjrsqtzq2n0yrf2493p83kkfjhx0wlh';
const UTXO = { txid: TXID, vout: 1, valueBaseUnits: '50000' };

function fetchJson(body: unknown, status = 200): typeof fetch {
  return (async () =>
    new Response(JSON.stringify(body), {
      status,
      headers: { 'content-type': 'application/json' },
    })) as unknown as typeof fetch;
}

const PREV_TX = {
  txid: TXID,
  vout: [
    { value: 1000, scriptpubkey_address: 'bc1qother' },
    { value: 50000, scriptpubkey_address: FROM },
  ],
};

describe('verifyBtcPrevouts', () => {
  it('accepts a prevout whose value and address match', async () => {
    const result = await verifyBtcPrevouts([UTXO], FROM, {
      fetchFn: fetchJson(PREV_TX),
    });
    expect(result.status).toBe('ok');
  });

  it('refuses an inflated UTXO value', async () => {
    const result = await verifyBtcPrevouts(
      [{ ...UTXO, valueBaseUnits: '90000' }],
      FROM,
      { fetchFn: fetchJson(PREV_TX) },
    );
    expect(result.status).toBe('mismatch');
  });

  it('refuses a prevout paying a different address', async () => {
    const result = await verifyBtcPrevouts(
      [{ ...UTXO, vout: 0, valueBaseUnits: '1000' }],
      FROM,
      { fetchFn: fetchJson(PREV_TX) },
    );
    expect(result.status).toBe('mismatch');
  });

  it('is unavailable, never ok, when no source answers', async () => {
    const down = (async () => {
      throw new Error('fetch failed');
    }) as unknown as typeof fetch;
    const result = await verifyBtcPrevouts([UTXO], FROM, {
      fetchFn: down,
    });
    expect(result.status).toBe('unavailable');
  });
});
