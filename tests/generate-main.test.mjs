// Regression test for tools/hdwallet-gen/generate.js main() error
// reporting (F-23). The catch used to hide every failure behind one
// generic line; it now prints the operational error (redacted).
// main() refuses to run without a controlling terminal, so the test
// drives the CLI under script(1), which allocates a PTY. The failure
// is a conflicting BAWA_SECRETS_DIR / NOVA_SECRETS_DIR pair, which
// throws after the TTY check and before any wallet is created.
import { describe, test } from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const generateJs = fileURLToPath(
  new URL('../tools/hdwallet-gen/generate.js', import.meta.url),
);
const hasScript = spawnSync('which', ['script']).status === 0;

describe('generate.js main() error reporting (F-23)', () => {
  test('a failure prints the operational error, not the generic line', { skip: !hasScript }, () => {
    const result = spawnSync(
      'script',
      ['-qec', `BAWA_SECRETS_DIR=/tmp/a NOVA_SECRETS_DIR=/tmp/b node ${generateJs}`, '/dev/null'],
      { encoding: 'utf8' },
    );
    const output = `${result.stdout ?? ''}${result.stderr ?? ''}`;
    assert.equal(result.status, 1, output);
    assert.ok(output.includes('conflicting secrets directories'), output);
    assert.equal(output.includes('details redacted'), false, output);
  });
});
