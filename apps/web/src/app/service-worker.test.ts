// Lane 3D (Rank 4): the service worker registration helper. The worker
// itself (scripts/sw-template.mjs, emitted as dist/sw.js) is verified by
// the build output + the browser probe; these tests pin the registration
// contract: production-only, deferred to load, never fatal.
import { describe, expect, it, vi } from 'vitest';

import { registerServiceWorker } from './service-worker';

function env(overrides: Record<string, unknown> = {}) {
  const loadFns: Array<() => void> = [];
  return {
    loadFns,
    env: {
      serviceWorker: { register: vi.fn(() => Promise.resolve(undefined)) },
      baseUrl: '/bawa/',
      isProd: true,
      onLoad: (fn: () => void) => {
        loadFns.push(fn);
      },
      ...overrides,
    },
  };
}

describe('registerServiceWorker', () => {
  it('registers <base>sw.js on the load event in production', () => {
    const { loadFns, env: e } = env();
    registerServiceWorker(e);
    expect(e.serviceWorker.register).not.toHaveBeenCalled();
    expect(loadFns).toHaveLength(1);
    const load = loadFns[0];
    if (load === undefined) throw new Error('load hook not registered');
    load();
    expect(e.serviceWorker.register).toHaveBeenCalledWith('/bawa/sw.js');
    expect(e.serviceWorker.register).toHaveBeenCalledTimes(1);
  });

  it('does nothing outside production (vite dev has no built sw.js)', () => {
    const { loadFns, env: e } = env({ isProd: false });
    registerServiceWorker(e);
    expect(loadFns).toHaveLength(0);
  });

  it('does nothing where the browser has no service worker', () => {
    const { loadFns, env: e } = env({ serviceWorker: undefined });
    registerServiceWorker(e);
    expect(loadFns).toHaveLength(0);
  });

  it('a failed registration never throws and reports once', async () => {
    const onError = vi.fn();
    const { loadFns, env: e } = env({
      serviceWorker: { register: vi.fn(() => Promise.reject(new Error('no sw'))) },
      onError,
    });
    registerServiceWorker(e);
    const load = loadFns[0];
    if (load === undefined) throw new Error('load hook not registered');
    load();
    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(onError).toHaveBeenCalledTimes(1);
  });
});
