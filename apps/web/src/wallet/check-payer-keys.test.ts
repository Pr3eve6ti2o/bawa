import { spawnSync } from 'node:child_process';
import { copyFileSync, mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { afterEach, describe, expect, it } from 'vitest';

// The guard is spawned as a real process against a copied script in
// a temp apps/web layout, so the test never reads the developer's
// real apps/web/.env and only dummy values are ever used.
const scriptSource = fileURLToPath(
  new URL('../../scripts/check-payer-keys.mjs', import.meta.url),
);
let tempRoot: string | null = null;

function runGuard(env: Record<string, string>, files: Record<string, string> = {}) {
  tempRoot = mkdtempSync(join(tmpdir(), 'bawa-payer-guard-'));
  const scriptsDir = join(tempRoot, 'scripts');
  mkdirSync(scriptsDir);
  const script = join(scriptsDir, 'check-payer-keys.mjs');
  copyFileSync(scriptSource, script);
  for (const [name, body] of Object.entries(files)) {
    writeFileSync(join(tempRoot, name), body);
  }
  const result = spawnSync(process.execPath, [script], {
    encoding: 'utf8',
    env: { PATH: process.env.PATH ?? '', ...env },
  });
  return { status: result.status, output: result.stdout + result.stderr };
}

afterEach(() => {
  if (tempRoot !== null) rmSync(tempRoot, { recursive: true, force: true });
  tempRoot = null;
});

describe('check-payer-keys guard', () => {
  it('warns and exits 0 keyless, naming the missing keys', () => {
    const { status, output } = runGuard({});
    expect(status).toBe(0);
    expect(output).toContain('WARNING');
    expect(output).toContain('VITE_ANKR_API_KEY');
    expect(output).toContain('VITE_NODEREAL_API_KEY');
    expect(output).toContain('Buy/Relay config');
    expect(output).toContain('Price-feed config');
  });

  it('fails keyless in strict mode', () => {
    const { status, output } = runGuard({ BAWA_REQUIRE_PAYER_KEYS: '1' });
    expect(status).toBe(1);
    expect(output).toContain('failing the build');
  });

  it('passes strict mode with dummy keys and never prints values', () => {
    const { status, output } = runGuard({
      BAWA_REQUIRE_PAYER_KEYS: '1',
      VITE_ANKR_API_KEY: 'dummy-ankr-value',
      VITE_NODEREAL_API_KEY: 'dummy-nodereal-value',
      VITE_RAMP_HOST_API_KEY: 'dummy-ramp-value',
    });
    expect(status).toBe(0);
    expect(output).toContain('present at build time');
    expect(output).toContain('VITE_RAMP_HOST_API_KEY');
    expect(output).not.toContain('dummy-ankr-value');
    expect(output).not.toContain('dummy-nodereal-value');
    expect(output).not.toContain('dummy-ramp-value');
  });

  it('passes strict mode when the keys live only in .env.local', () => {
    const { status, output } = runGuard(
      { BAWA_REQUIRE_PAYER_KEYS: '1' },
      { '.env.local': 'VITE_ANKR_API_KEY=dummy-a\nVITE_NODEREAL_API_KEY=dummy-n\n' },
    );
    expect(status).toBe(0);
    expect(output).not.toContain('dummy-a');
  });

  it('fails strict mode when .env.local blanks keys set in .env', () => {
    const { status } = runGuard(
      { BAWA_REQUIRE_PAYER_KEYS: '1' },
      {
        '.env': 'VITE_ANKR_API_KEY=dummy-a\nVITE_NODEREAL_API_KEY=dummy-n\n',
        '.env.local': 'VITE_ANKR_API_KEY=\n',
      },
    );
    expect(status).toBe(1);
  });
});
