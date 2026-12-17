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
    expect(e.serviceWorker.register).toHaveBeenCalledWith('/bawa/sw.js', {
      updateViaCache: 'none',
    });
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

  it('checks for an update when visible again and hourly (iter66)', async () => {
    const update = vi.fn(() => Promise.resolve(undefined));
    const visibleFns: Array<() => void> = [];
    const scheduled: Array<{ fn: () => void; ms: number }> = [];
    const { loadFns, env: e } = env({
      serviceWorker: {
        register: vi.fn(() => Promise.resolve({ update })),
      },
      onVisible: (fn: () => void) => visibleFns.push(fn),
      schedule: (fn: () => void, ms: number) => scheduled.push({ fn, ms }),
    });
    registerServiceWorker(e);
    loadFns[0]?.();
    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(visibleFns).toHaveLength(1);
    expect(scheduled).toHaveLength(1);
    expect(scheduled[0]?.ms).toBe(60 * 60 * 1000);
    visibleFns[0]?.();
    scheduled[0]?.fn();
    expect(update).toHaveBeenCalledTimes(2);
  });

  it('a failed update check is swallowed (iter66)', async () => {
    const update = vi.fn(() => Promise.reject(new Error('offline')));
    const visibleFns: Array<() => void> = [];
    const { loadFns, env: e } = env({
      serviceWorker: {
        register: vi.fn(() => Promise.resolve({ update })),
      },
      onVisible: (fn: () => void) => visibleFns.push(fn),
    });
    registerServiceWorker(e);
    loadFns[0]?.();
    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(() => visibleFns[0]?.()).not.toThrow();
    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(update).toHaveBeenCalledTimes(1);
  });

  it('announces a takeover only when a controller already existed (iter66)', () => {
    const onUpdateAvailable = vi.fn();
    const listeners: Record<string, () => void> = {};
    const { env: e } = env({
      serviceWorker: {
        register: vi.fn(() => Promise.resolve(undefined)),
        controller: {},
        addEventListener: (type: string, fn: () => void) => {
          listeners[type] = fn;
        },
      },
      onUpdateAvailable,
    });
    registerServiceWorker(e);
    listeners['controllerchange']?.();
    expect(onUpdateAvailable).toHaveBeenCalledTimes(1);
  });

  it('first install announces nothing (iter66)', () => {
    const onUpdateAvailable = vi.fn();
    const listeners: Record<string, () => void> = {};
    const { env: e } = env({
      serviceWorker: {
        register: vi.fn(() => Promise.resolve(undefined)),
        controller: null,
        addEventListener: (type: string, fn: () => void) => {
          listeners[type] = fn;
        },
      },
      onUpdateAvailable,
    });
    registerServiceWorker(e);
    expect(listeners['controllerchange']).toBeUndefined();
    expect(onUpdateAvailable).not.toHaveBeenCalled();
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
