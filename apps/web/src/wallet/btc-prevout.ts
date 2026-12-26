// B15 (2026-12-26): Bitcoin prevout verification before signing.
//
// BIP-143 sighash commits to the amount of the input being
// signed, but the amount the wallet believes each UTXO holds
// comes from an indexer response. A lying or stale indexer
// that inflates a UTXO value makes the planned fee/change
// wrong in the direction that burns the difference as fee.
// Before signing, every UTXO is checked against its previous
// transaction on an Esplora-shaped source: the previous
// transaction's id must be the claimed txid, the claimed
// vout must exist, its value must equal the claimed value,
// and its address must be the sending address. Any mismatch
// refuses; a source that cannot answer is unavailable, never
// a silent pass. A mismatch on one source is final — the
// check does not shop for a source that agrees.
import { isRecord, ownValue, readBoundedBodyJson } from './guards';

export interface BtcPrevoutUtxo {
  txid: string;
  vout: number;
  valueBaseUnits: string;
}

export type BtcPrevoutResult =
  | { status: 'ok' }
  | { status: 'mismatch'; reason: string }
  | { status: 'unavailable'; reason: string };

const ESPLORA_BASES = [
  'https://mempool.space/api',
  'https://blockstream.info/api',
] as const;

interface BtcPrevoutDeps {
  fetchFn?: typeof fetch;
  bases?: readonly string[];
}

const MISMATCH_REASON =
  'A Bitcoin input could not be verified against its previous transaction, so the send was not signed. Fetch fresh inputs and review again.';
const UNAVAILABLE_REASON =
  'Bitcoin inputs could not be verified before signing. Check your connection and try again.';

export async function verifyBtcPrevouts(
  utxos: readonly BtcPrevoutUtxo[],
  fromAddress: string,
  deps: BtcPrevoutDeps = {},
): Promise<BtcPrevoutResult> {
  if (utxos.length === 0) {
    return { status: 'mismatch', reason: MISMATCH_REASON };
  }
  const fetchFn =
    deps.fetchFn ??
    (typeof fetch === 'function'
      ? fetch
      : () => {
          throw new Error('fetch is not available in this runtime.');
        });
  const bases = deps.bases ?? ESPLORA_BASES;
  for (const utxo of utxos) {
    if (
      !/^[0-9a-fA-F]{64}$/.test(utxo.txid) ||
      !Number.isSafeInteger(utxo.vout) ||
      utxo.vout < 0 ||
      !/^\d+$/.test(utxo.valueBaseUnits)
    ) {
      return { status: 'mismatch', reason: MISMATCH_REASON };
    }
    let answered = false;
    for (const base of bases) {
      let raw: unknown;
      try {
        const response = await fetchFn(
          `${base}/tx/${utxo.txid.toLowerCase()}`,
          { signal: AbortSignal.timeout(15_000) },
        );
        if (!response.ok) continue;
        raw = await readBoundedBodyJson(response, 4_000_000);
      } catch {
        continue;
      }
      if (!isRecord(raw)) continue;
      answered = true;
      const txid = ownValue(raw, 'txid');
      const vouts = ownValue(raw, 'vout');
      if (
        typeof txid !== 'string' ||
        txid.toLowerCase() !== utxo.txid.toLowerCase() ||
        !Array.isArray(vouts) ||
        utxo.vout >= vouts.length
      ) {
        return { status: 'mismatch', reason: MISMATCH_REASON };
      }
      const prevout = vouts[utxo.vout];
      if (!isRecord(prevout)) {
        return { status: 'mismatch', reason: MISMATCH_REASON };
      }
      const value = ownValue(prevout, 'value');
      const address = ownValue(prevout, 'scriptpubkey_address');
      const valueMatches =
        (typeof value === 'number' &&
          Number.isSafeInteger(value) &&
          BigInt(value) === BigInt(utxo.valueBaseUnits)) ||
        (typeof value === 'string' &&
          /^\d+$/.test(value) &&
          BigInt(value) === BigInt(utxo.valueBaseUnits));
      if (!valueMatches || address !== fromAddress) {
        return { status: 'mismatch', reason: MISMATCH_REASON };
      }
      break;
    }
    if (!answered) {
      return { status: 'unavailable', reason: UNAVAILABLE_REASON };
    }
  }
  return { status: 'ok' };
}
