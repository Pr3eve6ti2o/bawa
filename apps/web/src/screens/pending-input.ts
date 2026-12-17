// Iter69: input that arrives from outside Bawa — a dropped QR
// image or address, or text shared into the installed app — is
// handed to Send through session storage, the same way a send
// link survives the trip to unlock. The payload is consumed once
// by Send and treated exactly like a scan: chain, recipient and
// amount prefilled, with the outside-input warning shown. It is
// never persisted beyond the tab.

const PENDING_INPUT_KEY = 'bawa-pending-input:v1';
export const PENDING_INPUT_EVENT = 'bawa-pending-input';
const MAX_PAYLOAD_LENGTH = 8_192;

export function savePendingInput(payload: string): boolean {
  const value = payload.trim();
  if (value === '' || value.length > MAX_PAYLOAD_LENGTH) return false;
  try {
    sessionStorage.setItem(PENDING_INPUT_KEY, value);
  } catch {
    return false;
  }
  window.dispatchEvent(new Event(PENDING_INPUT_EVENT));
  return true;
}

export function readPendingInput(): string | null {
  try {
    const value = sessionStorage.getItem(PENDING_INPUT_KEY);
    return value !== null && value.length <= MAX_PAYLOAD_LENGTH
      ? value
      : null;
  } catch {
    return null;
  }
}

export function clearPendingInput(): void {
  try {
    sessionStorage.removeItem(PENDING_INPUT_KEY);
  } catch {
    // Private mode: nothing was stored.
  }
}

const URL_TOKEN = /https?:\/\/[^\s<>"']+/i;
const URI_TOKEN =
  /\b(?:ethereum|bitcoin|solana|ton|tron|litecoin|dogecoin|ripple|cardano|polkadot|cosmos|near|aptos|sui|stellar|monero|zcash|bitcoincash):[^\s<>"']+/i;
const EVM_ADDRESS_TOKEN = /\b0x[0-9a-fA-F]{40}\b/;

/**
 * The payment payload inside shared or dropped text: a link or
 * payment URI when one is present, a bare EVM address inside a
 * sentence, otherwise the whole trimmed text (a bare address on
 * another chain, which Send validates). Null when there is
 * nothing usable.
 */
export function extractSharedPayload(parts: {
  title?: string | null;
  text?: string | null;
  url?: string | null;
}): string | null {
  const candidates = [parts.url, parts.text, parts.title]
    .map((part) => (part ?? '').trim())
    .filter((part) => part !== '');
  for (const candidate of candidates) {
    const url = candidate.match(URL_TOKEN)?.[0];
    if (url !== undefined) return url.replace(/[).,]+$/, '');
    const uri = candidate.match(URI_TOKEN)?.[0];
    if (uri !== undefined) return uri;
  }
  for (const candidate of candidates) {
    if (!/\s/.test(candidate)) return candidate;
    const address = candidate.match(EVM_ADDRESS_TOKEN)?.[0];
    if (address !== undefined) return address;
  }
  return candidates[0] ?? null;
}
