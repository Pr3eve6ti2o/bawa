// NFT image URL safety (Batch 6, DECISIONS §104). NFT artwork is the
// first runtime untrusted-image surface in the wallet, and the CSP
// img-src is fully pinned (no wildcard). So an image URL is rendered
// only when it lands on a pinned origin:
//
// - provider thumbnails: cache.tonapi.io (TonAPI previews, probed
//   live 2026-12-12: 24/24 preview hosts for a known holder);
// - gateways: ipfs.io (Ankr returns https://ipfs.io/ipfs/… image
//   URLs, probed live 2026-12-12) and arweave.net, which ipfs://
//   and ar:// URLs are rewritten onto;
// - the five token-icon origins already pinned for token logos.
//
// Everything else — arbitrary https hosts, http:, javascript:,
// blob:, credentials-in-URL, non-default ports — becomes a
// placeholder tile, never a fetch. SVG is rendered through <img>
// only (script-inert in that context), never inline or as a
// document. No tokenURI/metadata URL is ever fetched by the app.

/** Origins allowed to serve NFT artwork; every one is pinned in the
    CSP img-src (app/security-headers.ts) and its test. */
export const ALLOWED_NFT_IMAGE_HOSTS: readonly string[] = [
  'cache.tonapi.io',
  'ipfs.io',
  'arweave.net',
  'raw.githubusercontent.com',
  'assets.coingecko.com',
  'coin-images.coingecko.com',
  'tokens.1inch.io',
  'tokens.pancakeswap.finance',
];

const IPFS_GATEWAY = 'https://ipfs.io/ipfs/';
const ARWEAVE_GATEWAY = 'https://arweave.net/';
const MAX_IMAGE_URL_LENGTH = 2048;

/**
 * Process an untrusted image URL into a renderable one, or null for
 * the placeholder tile. Pure and total: never throws.
 */
export function safeNftImageUrl(raw: unknown): string | null {
  if (typeof raw !== 'string') return null;
  const value = raw.trim();
  if (value === '') return null;

  // data: URLs are refused outright (2026-12-13): the bundled
  // preview art that needed them is gone, and metadata-supplied
  // data:image/svg+xml is a known stored-XSS vector class.
  if (/^data:/i.test(value)) return null;

  if (value.length > MAX_IMAGE_URL_LENGTH) return null;

  // ipfs://CID/path and ipfs://ipfs/CID/path → pinned gateway.
  if (/^ipfs:\/\//i.test(value)) {
    const rest = value.slice('ipfs://'.length).replace(/^ipfs\//i, '');
    if (rest === '' || /[\s"'<>\\]/.test(rest)) return null;
    return IPFS_GATEWAY + rest;
  }
  // ar://txid → pinned gateway.
  if (/^ar:\/\//i.test(value)) {
    const rest = value.slice('ar://'.length);
    if (rest === '' || /[\s"'<>\\]/.test(rest)) return null;
    return ARWEAVE_GATEWAY + rest;
  }

  let url: URL;
  try {
    url = new URL(value);
  } catch {
    return null;
  }
  if (url.protocol !== 'https:') return null;
  if (url.username !== '' || url.password !== '') return null;
  if (url.port !== '' && url.port !== '443') return null;
  if (!ALLOWED_NFT_IMAGE_HOSTS.includes(url.hostname.toLowerCase())) {
    return null;
  }
  return url.toString();
}
