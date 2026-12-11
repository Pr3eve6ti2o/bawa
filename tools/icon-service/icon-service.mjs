/**
 * Icon service: build-time ingest only (Batch 4, 2026-12-11).
 *
 * Icons are never generated and never hotlinked at render. This
 * tool runs at build time (hard-stone/CI, never in the browser),
 * resolves a token icon by chain + contract/mint identity — never
 * by ticker, except the curated exchange-feed spothq list — and
 * stores a converted 128x128 PNG under
 * apps/web/public/icons/<chain>/<address>.png with an index.json
 * recording source, fetched_at, source host and sha256. Misses are
 * recorded too, for the weekly re-check (see isMissDueForRecheck).
 *
 * Resolver order: local cache -> DexScreener info.imageUrl ->
 * Jupiter v2 search icon -> Trust Wallet assets (checksummed EVM
 * address) -> spothq (exchange-feed tokens only, never DEX) ->
 * Metaplex metadata URI (Solana) -> generic placeholder (the
 * wallet's existing link-mark fallback; nothing is stored).
 *
 * Untrusted URL rules: https only, per-source host allowlist
 * (Metaplex URIs are fully untrusted and recorded as such), 5 s
 * timeout, ~512 KB cap enforced while streaming, image
 * content-type AND matching magic bytes, redirect chain at most
 * 3 with the final host re-checked, dimensions at most 4096x4096,
 * SVG rasterised on ingest and never stored raw. Conversion uses
 * ImageMagick `convert` (verified present on hard-stone) to
 * 128x128 PNG; when no converter is available the icon is a miss,
 * never a raw copy.
 *
 * JUPITER_API_KEY is optional and build-time only (never a VITE_
 * variable, never in the bundle); keyless Jupiter allows 0.5
 * requests/second, which batch ingest respects.
 */
import { createHash } from 'node:crypto';
import { execFile } from 'node:child_process';
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { promisify } from 'node:util';

const execFileAsync = promisify(execFile);

export const ICON_MAX_BYTES = 512 * 1024;
export const ICON_TIMEOUT_MS = 5_000;
export const ICON_MAX_DIMENSION = 4096;
export const ICON_SIZE = 128;
export const MISS_RECHECK_MS = 7 * 24 * 60 * 60 * 1000;

export const ALLOWED_ICON_HOSTS = {
  dexscreener: ['cdn.dexscreener.com'],
  jupiter: ['static.datapi.jup.ag'],
  trustwallet: ['raw.githubusercontent.com'],
  spothq: ['raw.githubusercontent.com'],
  // Metaplex metadata URIs are creator-controlled: any https host,
  // recorded in the index, with every other rule still enforced.
  metaplex: null,
};

const MAGIC = [
  { kind: 'png', test: (b) => b[0] === 0x89 && b[1] === 0x50 && b[2] === 0x4e && b[3] === 0x47 },
  { kind: 'jpeg', test: (b) => b[0] === 0xff && b[1] === 0xd8 && b[2] === 0xff },
  {
    kind: 'webp',
    test: (b) =>
      b.toString('ascii', 0, 4) === 'RIFF' && b.toString('ascii', 8, 12) === 'WEBP',
  },
  { kind: 'gif', test: (b) => b.toString('ascii', 0, 4) === 'GIF8' },
];

export function detectImageKind(bytes) {
  if (!bytes || bytes.length < 12) return null;
  for (const entry of MAGIC) {
    if (entry.test(bytes)) return entry.kind;
  }
  const head = bytes.toString('utf8', 0, Math.min(bytes.length, 512));
  if (head.includes('<svg')) return 'svg';
  return null;
}

/**
 * Validate one fetched icon payload. Returns { ok, kind } or
 * { ok: false, reason }. SVG is accepted only from spothq and
 * Trust Wallet (curated repos) and only to be rasterised.
 */
export function validateIconPayload({ bytes, contentType, source }) {
  if (!bytes || bytes.length === 0) return { ok: false, reason: 'empty' };
  if (bytes.length > ICON_MAX_BYTES) return { ok: false, reason: 'too-large' };
  if (!contentType || !contentType.toLowerCase().startsWith('image/')) {
    return { ok: false, reason: 'content-type' };
  }
  const kind = detectImageKind(bytes);
  if (!kind) return { ok: false, reason: 'magic-bytes' };
  if (kind === 'svg' && source !== 'spothq' && source !== 'trustwallet') {
    return { ok: false, reason: 'raw-svg-refused' };
  }
  const dimensions = imageDimensions(bytes, kind);
  if (
    dimensions &&
    (dimensions.width > ICON_MAX_DIMENSION ||
      dimensions.height > ICON_MAX_DIMENSION)
  ) {
    return { ok: false, reason: 'dimensions' };
  }
  return { ok: true, kind };
}

/** PNG/JPEG/GIF dimensions from headers; null when not parsed. */
export function imageDimensions(bytes, kind) {
  try {
    if (kind === 'png' && bytes.length >= 24) {
      return { width: bytes.readUInt32BE(16), height: bytes.readUInt32BE(20) };
    }
    if (kind === 'gif' && bytes.length >= 10) {
      return { width: bytes.readUInt16LE(6), height: bytes.readUInt16LE(8) };
    }
    if (kind === 'jpeg') {
      let offset = 2;
      while (offset + 9 < bytes.length) {
        if (bytes[offset] !== 0xff) return null;
        const marker = bytes[offset + 1];
        const length = bytes.readUInt16BE(offset + 2);
        if (marker >= 0xc0 && marker <= 0xc3) {
          return {
            height: bytes.readUInt16BE(offset + 5),
            width: bytes.readUInt16BE(offset + 7),
          };
        }
        offset += 2 + length;
      }
    }
  } catch {
    return null;
  }
  return null;
}

export function iconUrlAllowed(url, source) {
  let parsed;
  try {
    parsed = new URL(url);
  } catch {
    return false;
  }
  if (parsed.protocol !== 'https:') return false;
  const hosts = ALLOWED_ICON_HOSTS[source];
  if (hosts === null) return true;
  if (!hosts) return false;
  return hosts.includes(parsed.hostname);
}

export function iconIndexKey(chain, address) {
  return chain + ':' + address;
}

export function iconRelativePath(chain, address) {
  return 'icons/' + chain + '/' + address + '.png';
}

/** Weekly miss re-check: a recorded miss is due after 7 days. */
export function isMissDueForRecheck(entry, nowMs) {
  if (!entry || entry.source !== 'miss') return false;
  const fetched = Date.parse(entry.fetched_at ?? '');
  if (!Number.isFinite(fetched)) return true;
  return nowMs - fetched >= MISS_RECHECK_MS;
}

/**
 * Fetch with the untrusted-URL rules: https + host allowlist,
 * at most 3 redirects with each hop re-checked, 5 s timeout,
 * byte cap enforced while streaming (abort, never buffer past).
 */
export async function fetchIconBytes(url, source, fetchImpl = fetch) {
  let current = url;
  for (let hop = 0; hop <= 3; hop += 1) {
    if (!iconUrlAllowed(current, source)) {
      return { ok: false, reason: 'host-not-allowed' };
    }
    const response = await fetchImpl(current, {
      redirect: 'manual',
      signal: AbortSignal.timeout(ICON_TIMEOUT_MS),
    });
    if (response.status >= 300 && response.status < 400) {
      const location = response.headers.get('location');
      if (!location) return { ok: false, reason: 'redirect-without-location' };
      current = new URL(location, current).toString();
      continue;
    }
    if (!response.ok) return { ok: false, reason: 'http-' + response.status };
    const contentType = response.headers.get('content-type') ?? '';
    const chunks = [];
    let total = 0;
    for await (const chunk of response.body) {
      total += chunk.length;
      if (total > ICON_MAX_BYTES) return { ok: false, reason: 'too-large' };
      chunks.push(Buffer.from(chunk));
    }
    const bytes = Buffer.concat(chunks);
    const verdict = validateIconPayload({ bytes, contentType, source });
    if (!verdict.ok) return verdict;
    return { ok: true, bytes, kind: verdict.kind, finalHost: new URL(current).hostname };
  }
  return { ok: false, reason: 'too-many-redirects' };
}

/**
 * Convert validated bytes to a 128x128 PNG via ImageMagick.
 * Returns null when no converter is available — the icon becomes
 * a recorded miss, never a raw stored copy.
 */
export async function convertToIconPng(bytes, kind, execImpl = execFileAsync) {
  const { mkdtemp, rm } = await import('node:fs/promises');
  const { tmpdir } = await import('node:os');
  const dir = await mkdtemp(path.join(tmpdir(), 'bawa-icon-'));
  try {
    const input = path.join(dir, 'in.' + kind);
    const output = path.join(dir, 'out.png');
    await writeFile(input, bytes);
    await execImpl('convert', [
      input,
      '-resize',
      ICON_SIZE + 'x' + ICON_SIZE,
      '-background',
      'none',
      '-gravity',
      'center',
      '-extent',
      ICON_SIZE + 'x' + ICON_SIZE,
      'PNG32:' + output,
    ]);
    const png = await readFile(output);
    if (detectImageKind(png) !== 'png') return null;
    return png;
  } catch {
    return null;
  } finally {
    await rm(dir, { recursive: true, force: true }).catch(() => {});
  }
}

/**
 * Ingest one token icon from an ordered candidate list
 * [{ source, url }]. First candidate that fetches, validates and
 * converts wins; otherwise a miss is recorded. Returns the index
 * entry. Identity is chain + address; the caller built the
 * candidate URLs from that identity (spothq ticker lookup only
 * for the curated exchange-feed list).
 */
export async function ingestIcon(input) {
  const { chain, address, candidates, publicDir, nowMs } = input;
  const fetchedAt = new Date(nowMs ?? Date.now()).toISOString();
  for (const candidate of candidates) {
    const fetched = await fetchIconBytes(candidate.url, candidate.source, input.fetchImpl);
    if (!fetched.ok) continue;
    const png = await convertToIconPng(fetched.bytes, fetched.kind, input.execImpl);
    if (!png) continue;
    const relative = iconRelativePath(chain, address);
    const absolute = path.join(publicDir, relative);
    await mkdir(path.dirname(absolute), { recursive: true });
    await writeFile(absolute, png);
    return {
      source: candidate.source,
      fetched_at: fetchedAt,
      source_url_host: fetched.finalHost,
      sha256: createHash('sha256').update(png).digest('hex'),
      path: relative,
    };
  }
  return { source: 'miss', fetched_at: fetchedAt };
}

export async function loadIconIndex(publicDir) {
  try {
    const raw = await readFile(path.join(publicDir, 'icons', 'index.json'), 'utf8');
    const parsed = JSON.parse(raw);
    return parsed && typeof parsed === 'object' ? parsed : {};
  } catch {
    return {};
  }
}

export async function saveIconIndex(publicDir, index) {
  const dir = path.join(publicDir, 'icons');
  await mkdir(dir, { recursive: true });
  await writeFile(
    path.join(dir, 'index.json'),
    JSON.stringify(index, null, 2) + '\n',
  );
}
