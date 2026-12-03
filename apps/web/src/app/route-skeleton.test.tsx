// @vitest-environment jsdom

// Lane 3D (Rank 7): the route skeleton is the instant fallback while a
// lazy route chunk loads. These tests pin the route-key mapping (stable
// per route pattern, not per pathname) and that each re-lazied route
// renders its own target skeleton — never a generic spinner, never the
// previous screen.
import { describe, expect, it, vi, afterEach } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import type { ReactElement } from 'react';

import { RouteSkeleton, routeKeyForPathname } from './route-skeleton';

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

async function mount(node: ReactElement): Promise<HTMLDivElement> {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previous = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  try {
    await act(async () => {
      root.render(node);
    });
  } finally {
    testGlobal.IS_REACT_ACT_ENVIRONMENT = previous;
  }
  return div;
}

describe('routeKeyForPathname', () => {
  afterEach(() => {
    vi.unstubAllEnvs();
  });

  it('maps the home and welcome routes', () => {
    expect(routeKeyForPathname('/')).toBe('home');
    expect(routeKeyForPathname('/welcome')).toBe('welcome');
  });

  it('maps every asset detail path to one key, whatever the chain', () => {
    expect(routeKeyForPathname('/assets/ethereum')).toBe('asset-detail');
    expect(routeKeyForPathname('/assets/bitcoin')).toBe('asset-detail');
    expect(routeKeyForPathname('/assets/ethereum/usdc')).toBe('asset-detail');
    // A chain change keeps the same boundary: the screen updates in
    // place instead of flashing the fallback.
    expect(routeKeyForPathname('/assets/ethereum')).toBe(
      routeKeyForPathname('/assets/solana'),
    );
  });

  it('keeps the asset list on its own key', () => {
    expect(routeKeyForPathname('/assets')).toBe('assets');
  });

  it('maps the other routes by first segment', () => {
    expect(routeKeyForPathname('/create-wallet')).toBe('create-wallet');
    expect(routeKeyForPathname('/security')).toBe('security');
    expect(routeKeyForPathname('/send')).toBe('send');
    expect(routeKeyForPathname('/transactions/abc')).toBe('transaction-detail');
  });

  it('strips the deployment subpath when present (L-33)', () => {
    // The subpath comes from the build's BASE_URL (appBasePath), not
    // from a hardcoded 'bawa': under the Pages build it strips /bawa,
    // at the domain root it strips nothing.
    vi.stubEnv('BASE_URL', '/bawa/');
    expect(routeKeyForPathname('/bawa/assets/ethereum')).toBe('asset-detail');
    expect(routeKeyForPathname('/bawa/security')).toBe('security');
    vi.stubEnv('BASE_URL', '/');
    expect(routeKeyForPathname('/bawa/assets/ethereum')).toBe('bawa');
    expect(routeKeyForPathname('/assets/ethereum')).toBe('asset-detail');
  });
});

describe('RouteSkeleton', () => {
  it('renders the asset-detail skeleton with the target route', async () => {
    const div = await mount(<RouteSkeleton routeKey="asset-detail" />);
    const skeleton = div.querySelector('[data-testid="route-skeleton"]');
    expect(skeleton?.getAttribute('data-route')).toBe('asset-detail');
    expect(skeleton?.getAttribute('aria-label')).toContain('asset details');
    expect(div.querySelectorAll('[data-slot="skeleton"]').length).toBeGreaterThan(0);
  });

  it('renders the create-wallet skeleton with the target title', async () => {
    const div = await mount(<RouteSkeleton routeKey="create-wallet" />);
    const skeleton = div.querySelector('[data-testid="route-skeleton"]');
    expect(skeleton?.getAttribute('data-route')).toBe('create-wallet');
    expect(div.textContent).toContain('Create a wallet');
  });

  it('renders the security skeleton with the target title', async () => {
    const div = await mount(<RouteSkeleton routeKey="security" />);
    const skeleton = div.querySelector('[data-testid="route-skeleton"]');
    expect(skeleton?.getAttribute('data-route')).toBe('security');
    expect(div.textContent).toContain('Security & backup');
  });

  it('falls back to the generic loader for other routes', async () => {
    const div = await mount(<RouteSkeleton routeKey="send" />);
    expect(div.querySelector('[data-testid="route-skeleton"]')).toBeNull();
    expect(div.textContent).toContain('Loading…');
  });
});
