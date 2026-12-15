// @vitest-environment jsdom

// Lane 3D (Rank 7): AssetDetail, CreateWallet and SecuritySettings are
// lazy routes again — the entry chunk must not statically import them.
// These tests pin that (source guard + preload map) and that each route
// still resolves to its screen once its chunk loads.
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';

import { App } from './app';
import {
  ROUTE_PRELOADERS,
  isAssetDetailPath,
  preloadRoute,
} from '../screens/route-preload';

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

async function mountApp(path: string, marker: string) {
  window.history.pushState({}, '', path);
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(<App />);
  });
  // Poll up to 20 s: the first load of a route chunk pays the vitest
  // transform cost on this VM, which alone can exceed 5 s.
  for (let i = 0; i < 200; i += 1) {
    if ((div.textContent ?? '').includes(marker)) break;
    await act(async () => {
      await new Promise((resolve) => {
        setTimeout(resolve, 100);
      });
    });
  }
  return {
    div,
    cleanup: async () => {
      try {
        await act(async () => {
          root.unmount();
        });
      } finally {
        div.remove();
        if (previousActEnvironment === undefined) {
          delete testGlobal.IS_REACT_ACT_ENVIRONMENT;
        } else {
          testGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
        }
      }
    },
  };
}

beforeEach(() => {
  vi.clearAllMocks();
  localStorage.clear();
});

afterEach(() => {
  vi.unstubAllEnvs();
});

describe('re-lazied routes stay lazy', () => {
  it('app.tsx does not statically import the three screens', () => {
    // Vitest runs with cwd = apps/web; import.meta.url is not a file://
    // URL under the test transform, so resolve from the working directory.
    const source = readFileSync(
      join(process.cwd(), 'src', 'app', 'app.tsx'),
      'utf-8',
    );
    expect(source).not.toContain("from '../screens/asset-detail'");
    expect(source).not.toContain("from '../screens/create-wallet'");
    expect(source).not.toContain("from '../screens/security-settings'");
    // The screens arrive through the lazy loaders instead.
    expect(source).toContain('lazy(loadAssetDetail)');
    expect(source).toContain('lazy(loadCreateWallet)');
    expect(source).toContain('lazy(loadSecuritySettings)');
  });

  it('the preload map covers the three routes', () => {
    expect(Object.keys(ROUTE_PRELOADERS)).toContain('/create-wallet');
    expect(Object.keys(ROUTE_PRELOADERS)).toContain('/security');
    // Lane G (Phase 11): '/assets' is registered by app.tsx (imported
    // above), not by the registry module itself - the loader cannot
    // live there without closing the asset-rows cycle.
    expect(Object.keys(ROUTE_PRELOADERS)).toContain('/assets');
    // Detail paths preload the detail chunk, not the /assets list chunk.
    expect(isAssetDetailPath('/assets/ethereum')).toBe(true);
    expect(isAssetDetailPath('/assets/ethereum/usdc')).toBe(true);
    expect(isAssetDetailPath('/assets')).toBe(false);
    expect(isAssetDetailPath('/')).toBe(false);
    // Preload is inert: unknown routes and repeats never throw.
    expect(() => preloadRoute('/create-wallet')).not.toThrow();
    expect(() => preloadRoute('/assets/eth')).not.toThrow();
    expect(() => preloadRoute('/no-such-route')).not.toThrow();
  });
});

describe('re-lazied routes resolve to their screens', () => {
  // The wait marker must be unique to the REAL screen: the skeleton
  // carries the target title too ('Create a wallet', 'Security &
  // backup'), so waiting on the title breaks out on the skeleton
  // before the chunk loads.
  it('renders CreateWallet at /create-wallet', async () => {
    const mounted = await mountApp('/create-wallet', 'Recovery phrase');
    try {
      expect(mounted.div.textContent).toContain('Create a wallet');
      expect(mounted.div.querySelector('[role="progressbar"]')?.getAttribute('aria-valuenow')).toBe('1');
    } finally {
      await mounted.cleanup();
    }
  }, 30000);

  it('renders SecuritySettings at /security', async () => {
    // Deep Audit 2 (C-F9): the no-vault Security screen no longer
    // links Recovery phrase / Backup shares — the wait marker is
    // the no-vault line instead, and the test pins the links absent.
    const mounted = await mountApp('/security', 'Web wallet version 0.1.0');
    try {
      expect(mounted.div.textContent).toContain('Security & backup');
      expect(mounted.div.textContent).not.toContain('No vault yet.');
      expect(mounted.div.textContent).toContain('Create wallet');
      expect(mounted.div.textContent).not.toContain('Recovery phrase');
    } finally {
      await mounted.cleanup();
    }
  }, 30000);

  it('renders AssetDetail at /assets/eth', async () => {
    const mounted = await mountApp('/assets/eth', 'Ethereum');
    try {
      expect(mounted.div.textContent).toContain('Ethereum');
    } finally {
      await mounted.cleanup();
    }
  }, 30000);
});
