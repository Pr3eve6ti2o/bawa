// Tools inventory gate (audit A082, wave 2). Every tracked file
// under tools/ must have a row in tools/README.md naming its input,
// output and secret handling; a new tool without a row fails here.
import { describe, test } from 'node:test';
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');

describe('tools inventory', () => {
  test('every tracked tools file is inventoried', () => {
    const tracked = execFileSync('git', ['ls-files', 'tools'], {
      cwd: root,
      encoding: 'utf8',
    })
      .split('\n')
      .filter(Boolean);
    assert.ok(tracked.length >= 20, `only ${tracked.length} tools files`);
    const readme = readFileSync(join(root, 'tools/README.md'), 'utf8');
    const missing = tracked.filter((file) => !readme.includes(file));
    assert.deepEqual(
      missing,
      [],
      `tools files missing from tools/README.md inventory: ${missing.join(', ')}`,
    );
  });
});
