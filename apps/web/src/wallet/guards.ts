// Shared JSON-shape guards (Lane 4 consolidation; `isPlainObject`
// added by marketing-fix Lane 2).
//
// `isRecord` was copied byte-identically into 14 modules and `ownValue`
// into 3; every copy had the same semantics, so they live here now —
// one definition, imported where needed. `isPlainObject` joins them:
// the two copies (prices.ts local, token-prices.ts module-level) were
// semantically identical — the only difference was where the Array
// check sat, and Array.isArray never throws, so the placement is
// immaterial. It stays distinct from `isRecord`: a class instance or
// Date is a record but not a plain object, and only plain objects are
// trusted as parsed provider payloads.

/** True for a non-null, non-array object (JSON objects, parsed payloads). */
export function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

/**
 * Own property only: inherited fields and unreadable getters/properties
 * count as absent (returns undefined instead of throwing).
 */
export function ownValue(object: Record<string, unknown>, key: string): unknown {
  try {
    return Object.prototype.hasOwnProperty.call(object, key) ? object[key] : undefined;
  } catch {
    return undefined;
  }
}

/**
 * True only for plain JSON objects: non-null, non-array, prototype is
 * Object.prototype or null. Stricter than `isRecord` — a class instance
 * or Date is a record but not a plain object. Guard inspection can
 * throw (unusual objects/proxies), so the check is wrapped.
 */
/**
 * Iter50: read a response body with a hard size cap, cancelling
 * the stream past the cap, so a hostile or broken endpoint
 * cannot park an unbounded body in memory before any field
 * bound applies. Oversized throws; the body is never truncated
 * into a parse (a truncated security list could omit a banned
 * mint, a truncated quote could misprice). Real browsers always
 * expose a readable body stream; the text()/json() fallbacks
 * cover test doubles and non-streaming transports, where the
 * cap is checked on what was read or retained.
 */
export async function readBoundedBodyText(
  response: Response,
  maxBytes: number,
): Promise<string> {
  const reader = response.body?.getReader();
  if (reader === undefined) {
    const text = await response.text();
    if (text.length > maxBytes) throw new Error('Reply too large');
    return text;
  }
  const chunks: Uint8Array[] = [];
  let total = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    total += value.byteLength;
    if (total > maxBytes) {
      await reader.cancel().catch(() => undefined);
      throw new Error('Reply too large');
    }
    chunks.push(value);
  }
  const bytes = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) {
    bytes.set(chunk, offset);
    offset += chunk.byteLength;
  }
  return new TextDecoder().decode(bytes);
}

/** Bounded-body JSON: see readBoundedBodyText. */
export async function readBoundedBodyJson(
  response: Response,
  maxBytes: number,
): Promise<unknown> {
  if (response.body?.getReader !== undefined) {
    return JSON.parse(await readBoundedBodyText(response, maxBytes)) as unknown;
  }
  if (typeof response.json === 'function') {
    const value: unknown = await response.json();
    const serialised = JSON.stringify(value) ?? '';
    if (serialised.length > maxBytes) throw new Error('Reply too large');
    return value;
  }
  return JSON.parse(await readBoundedBodyText(response, maxBytes)) as unknown;
}

export {
  cleanDisplayText,
  firstDisplayCharacters,
  hasUnsafeDisplayText,
} from '../ui/components/display-text';
export { hasUnsafeUrlChars, isSafeHttpsUrl } from '../ui/components/safe-url';

export function isPlainObject(value: unknown): value is Record<string, unknown> {
  if (typeof value !== 'object' || value === null || Array.isArray(value)) return false;
  try {
    const prototype: unknown = Object.getPrototypeOf(value);
    return prototype === Object.prototype || prototype === null;
  } catch {
    return false;
  }
}
