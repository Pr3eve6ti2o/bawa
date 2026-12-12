
// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { App } from './app';
import { templateAllowsFeature } from '../wallet/template-test';

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

async function mountApp(path: string) {
  window.history.pushState({}, '', path);
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(<App />);
  });
  // The asset screens are lazy: wait until some settled screen is visible.
  for (let i = 0; i < 50; i += 1) {
    const text = div.textContent ?? '';
    if (
      text.includes('Recent transactions') ||
      text.includes('Portfolio balance') ||
      text.includes('Create a wallet') ||
      text.includes('No wallet yet') ||
      // P1 (Lane S1): the old sidebar carried a literal 'Create wallet'
      // link that used to trip this wait on every screen; with the link
      // gone, the not-found screen needs its own marker too.
      text.includes('Page not found')
    ) {
      break;
    }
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

describe('app routing — asset detail (Lane B)', () => {
  // NOTE (Lane 3D): this first-navigation test MUST stay first in this
  // file. It asserts on a cold detail chunk: a lazy detail suspends on
  // its first render and the keyed Suspense boundary shows the target
  // screen's skeleton in the first flush — never the previous screen.
  // Once any earlier test has loaded the chunk, the import is cached
  // and the test can no longer tell lazy from eager. Do not reorder it
  // below the direct-load test.
  it('renders the asset detail on the FIRST navigation to /assets/btc, not the previous screen', async () => {
    // Lane 3D (Rank 7): the detail is a lazy route again. The live
    // browser used to show the first click on a BTC row rendering the
    // previous screen again, with the detail only appearing on a second
    // click — the detail chunk was lazy and the Suspense fallback kept
    // the old screen up. That was fixed by keying the Suspense boundary
    // by route pattern, not by making the detail eager: one synchronous
    // flush must already show the TARGET screen's skeleton (never the
    // previous screen), and the detail itself appears once the chunk
    // loads.
    const mounted = await mountApp('/');
    try {
      expect(mounted.div.textContent).toContain('Welcome to Bawa');
      act(() => {
        window.history.pushState({}, '', '/assets/btc');
        window.dispatchEvent(new PopStateEvent('popstate'));
      });
      expect(window.location.pathname).toBe('/assets/btc');
      // One flush: the target skeleton is up, the previous screen is
      // gone — the chunk has not loaded yet, so the detail itself is
      // not there.
      const skeleton = mounted.div.querySelector(
        '[data-testid="route-skeleton"]',
      );
      expect(skeleton?.getAttribute('data-route')).toBe('asset-detail');
      expect(mounted.div.textContent).not.toContain('Welcome to Bawa');
      expect(mounted.div.textContent).not.toContain('Bitcoin');
      // Then the chunk loads and the detail renders.
      for (let i = 0; i < 50; i += 1) {
        if ((mounted.div.textContent ?? '').includes('Bitcoin')) break;
        await act(async () => {
          await new Promise((resolve) => {
            setTimeout(resolve, 100);
          });
        });
      }
      expect(mounted.div.textContent).toContain('Bitcoin');
      expect(mounted.div.textContent).toContain('Recent transactions');
      // Lane G: with no vault and no address the detail shows zero,
      // never "Balance unavailable" + a dead Retry. (C-7: the
      // redundant "Zero balance" line is gone — "0 BTC" + "$0.00"
      // already say it.)
      expect(mounted.div.textContent).toContain('$0.00');
      expect(mounted.div.textContent).toContain('0 BTC');
      expect(mounted.div.textContent).not.toContain('Balance unavailable');
      expect(mounted.div.textContent).not.toContain('Loading…');
      expect(mounted.div.textContent).not.toContain(
        'Welcome to Bawa',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('renders the asset detail screen at /assets/btc, not the dashboard', async () => {
    const mounted = await mountApp('/assets/btc');
    try {
      expect(mounted.div.textContent).toContain('Bitcoin');
      expect(mounted.div.textContent).toContain('Recent transactions');
      // Lane G: with no vault and no address the detail shows zero,
      // never "Balance unavailable" + a dead Retry. (C-7: the
      // redundant "Zero balance" line is gone — "0 BTC" + "$0.00"
      // already say it.)
      expect(mounted.div.textContent).toContain('$0.00');
      expect(mounted.div.textContent).toContain('0 BTC');
      expect(mounted.div.textContent).not.toContain('Balance unavailable');
      expect(mounted.div.textContent).not.toContain('Portfolio balance');
    } finally {
      await mounted.cleanup();
    }
  });

  it('renders the welcome screen at /, not the asset detail', async () => {
    const mounted = await mountApp('/');
    try {
      expect(mounted.div.textContent).toContain('Create a wallet');
      expect(mounted.div.textContent).not.toContain('Recent transactions');
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('app routing — subpath basename (UI/UX round 2, deep-link fix)', () => {
  afterEach(() => {
    vi.unstubAllEnvs();
    sessionStorage.clear();
  });

  it.skipIf(!templateAllowsFeature('send'))('renders the Send screen for a /bawa/send deep link when built with base /bawa/', async () => {
    // The Pages build serves the app under /bawa/. Without a matching
    // BrowserRouter basename the router sees /bawa/send, matches
    // nothing, and renders the app's own "Page not found".
    vi.stubEnv('BASE_URL', '/bawa/');
    const mounted = await mountApp(
      '/bawa/send?chain=eth&to=0x742d35Cc6634C0532925a3b844Bc454e4438f44e&amount=0.5',
    );
    try {
      expect(mounted.div.textContent).toContain('Send');
      expect(mounted.div.textContent).toContain('No wallet yet');
      expect(mounted.div.textContent).toContain(
        'This link asks to send 0.5 ETH',
      );
      expect(mounted.div.textContent).not.toContain('Page not found');
    } finally {
      await mounted.cleanup();
    }
  });

  it('renders Page not found for a /bawa/send link when built for the domain root', async () => {
    // Control: with the root build the basename is '/', so /bawa/send
    // is not a route at all.
    const mounted = await mountApp(
      '/bawa/send?chain=eth&to=0x742d35Cc6634C0532925a3b844Bc454e4438f44e&amount=0.5',
    );
    try {
      expect(mounted.div.textContent).toContain('Page not found');
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('app shell — single main landmark on /lock (D-02)', () => {
  it('renders exactly one main landmark on /lock', async () => {
    window.history.pushState({}, '', '/lock');
    const div = document.createElement('div');
    document.body.appendChild(div);
    const root = createRoot(div);
    const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
    testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
    try {
      await act(async () => {
        root.render(<App />);
      });
      // The lock screen is lazy: wait until it has rendered.
      for (let i = 0; i < 50; i += 1) {
        const text = div.textContent ?? '';
        if (
          text.includes('Set up your wallet') ||
          text.includes('Unlock your wallet')
        ) {
          break;
        }
        await act(async () => {
          await new Promise((resolve) => {
            setTimeout(resolve, 100);
          });
        });
      }
      expect(div.textContent).toContain('Set up your wallet');
      expect(div.querySelectorAll('main')).toHaveLength(1);
    } finally {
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
    }
  });
});
describe('app routing — development activity timeline (Lane H)', () => {
  it('renders the timeline screen at /activity-timeline with no wallet', async () => {
    // The timeline is bundled build-time data, not wallet state: a
    // fresh profile with no vault still lands on the dev log, not
    // Welcome and not the transaction Activity screen.
    const mounted = await mountApp('/activity-timeline');
    try {
      // mountApp's settle loop has no marker for this screen (its
      // markers are other screens' content), so it spends its full
      // ~5 s before returning — the lazy chunk loads during that
      // wait. Poll for the screen's own marker, not the heading:
      // the sidebar link carries the same "What's new"
      // text on every screen, so only "Progress log" proves the
      // screen itself rendered.
      for (let i = 0; i < 50; i += 1) {
        if ((mounted.div.textContent ?? '').includes('Progress log')) break;
        await act(async () => {
          await new Promise((resolve) => {
            setTimeout(resolve, 100);
          });
        });
      }
      expect(mounted.div.querySelector('h1')?.textContent).toBe(
        "What's new",
      );
      expect(mounted.div.textContent).toContain('Progress log');
      expect(mounted.div.textContent).not.toContain('Recent transactions');
      // No vault, yet not the Welcome screen: its "Create a wallet"
      // card must not render on this route.
      expect(mounted.div.textContent).not.toContain('Create a wallet');
    } finally {
      await mounted.cleanup();
    }
  }, 15000);
});

describe('app routing — deep-link aliases (Batch 9)', () => {
  it.each([
    ['/activity', 'Activity'],
    ['/whats-new', "What's new"],
    ['/settings', 'Security & backup'],
  ])('%s redirects instead of Page not found', async (path, heading) => {
    const mounted = await mountApp(path);
    try {
      for (let i = 0; i < 50; i += 1) {
        if (mounted.div.querySelector('h1')?.textContent === heading) break;
        await act(async () => {
          await new Promise((resolve) => setTimeout(resolve, 100));
        });
      }
      expect(mounted.div.querySelector('h1')?.textContent).toBe(heading);
      expect(mounted.div.textContent).not.toContain('Page not found');
    } finally {
      await mounted.cleanup();
    }
  }, 15000);
});
