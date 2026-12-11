import assert from 'node:assert/strict';
import { test } from 'node:test';
import {
  detectImageKind,
  iconIndexKey,
  iconRelativePath,
  iconUrlAllowed,
  isMissDueForRecheck,
  validateIconPayload,
  ICON_MAX_BYTES,
} from './icon-service.mjs';

function pngBytes(width = 128, height = 128) {
  const bytes = Buffer.alloc(64);
  bytes.set([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
  bytes.writeUInt32BE(width, 16);
  bytes.writeUInt32BE(height, 20);
  return bytes;
}

test('magic bytes decide the kind, not the content-type alone', () => {
  assert.equal(detectImageKind(pngBytes()), 'png');
  assert.equal(detectImageKind(Buffer.from('<html>nope</html> padding')), null);
  const verdict = validateIconPayload({
    bytes: Buffer.from('<script>alert(1)</script> padding'),
    contentType: 'image/png',
    source: 'dexscreener',
  });
  assert.equal(verdict.ok, false);
});

test('content-type, size and dimension caps enforced', () => {
  assert.equal(
    validateIconPayload({ bytes: pngBytes(), contentType: 'text/html', source: 'jupiter' }).ok,
    false,
  );
  const big = Buffer.concat([pngBytes(), Buffer.alloc(ICON_MAX_BYTES)]);
  assert.equal(
    validateIconPayload({ bytes: big, contentType: 'image/png', source: 'jupiter' }).reason,
    'too-large',
  );
  assert.equal(
    validateIconPayload({ bytes: pngBytes(8192, 128), contentType: 'image/png', source: 'jupiter' })
      .reason,
    'dimensions',
  );
  assert.equal(
    validateIconPayload({ bytes: pngBytes(), contentType: 'image/png', source: 'jupiter' }).ok,
    true,
  );
});

test('raw SVG refused except curated repos, and only to rasterise', () => {
  const svg = Buffer.from('<svg xmlns="http://www.w3.org/2000/svg"></svg>');
  assert.equal(
    validateIconPayload({ bytes: svg, contentType: 'image/svg+xml', source: 'metaplex' }).reason,
    'raw-svg-refused',
  );
  assert.equal(
    validateIconPayload({ bytes: svg, contentType: 'image/svg+xml', source: 'spothq' }).ok,
    true,
  );
});

test('https and per-source host allowlist', () => {
  assert.equal(iconUrlAllowed('https://cdn.dexscreener.com/x.png', 'dexscreener'), true);
  assert.equal(iconUrlAllowed('http://cdn.dexscreener.com/x.png', 'dexscreener'), false);
  assert.equal(iconUrlAllowed('https://evil.example/x.png', 'dexscreener'), false);
  assert.equal(iconUrlAllowed('https://arweave.net/abc', 'metaplex'), true);
  assert.equal(iconUrlAllowed('not a url', 'metaplex'), false);
});

test('identity paths and weekly miss re-check', () => {
  assert.equal(iconIndexKey('sol', 'DezX'), 'sol:DezX');
  assert.equal(iconRelativePath('sol', 'DezX'), 'icons/sol/DezX.png');
  const now = Date.parse('2026-12-11T00:00:00Z');
  assert.equal(
    isMissDueForRecheck({ source: 'miss', fetched_at: '2026-12-01T00:00:00Z' }, now),
    true,
  );
  assert.equal(
    isMissDueForRecheck({ source: 'miss', fetched_at: '2026-12-10T00:00:00Z' }, now),
    false,
  );
  assert.equal(
    isMissDueForRecheck({ source: 'jupiter', fetched_at: '2026-01-01T00:00:00Z' }, now),
    false,
  );
});
