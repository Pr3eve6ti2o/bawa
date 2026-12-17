// W-18 (audit fix): the worker served index.html stale-while-revalidate,
// so a user ran the previous shell once after a security fix. The worker
// now compares the network shell with the cached one and serves the fresh
// shell at once when they differ. These tests run the REAL template
// (scripts/sw-template.mjs, placeholders replaced the way the `bawa-sw`
// vite plugin replaces them) in a vm with fake worker globals — the
// template itself is never executed by Node and has no other test harness.
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { runInNewContext } from 'node:vm';
import { describe, expect, it } from 'vitest';

type FakeResponse = {
  ok: boolean;
  status: number;
  body: string;
  clone: () => FakeResponse;
  text: () => Promise<string>;
};

function fakeResponse(body: string, ok = true, status = ok ? 200 : 404): FakeResponse {
  return {
    ok,
    status,
    body,
    clone: () => fakeResponse(body, ok, status),
    text: async () => body,
  };
}

type CacheKey = string | { url: string };

type FakeCache = {
  match: (key: CacheKey) => Promise<FakeResponse | undefined>;
  put: (key: CacheKey, response: FakeResponse) => Promise<void>;
};

type NavigationEvent = {
  request: { method: string; mode: string; url: string };
  responsePromise: Promise<FakeResponse> | null;
  respondWith: (promise: Promise<FakeResponse>) => void;
};

function navigationEvent(): NavigationEvent {
  const event: NavigationEvent = {
    request: {
      method: 'GET',
      mode: 'navigate',
      url: 'https://example.com/bawa/',
    },
    responsePromise: null,
    respondWith: (promise) => {
      event.responsePromise = promise;
    },
  };
  return event;
}

const SHELL_CACHE = 'bawa-shell-bawa-sw-test';
const INDEX_URL = '/bawa/index.html';
const OFFLINE_URL = '/bawa/offline.html';
const OLD_SHELL = '<html>old shell</html>';
const NEW_SHELL = '<html>new shell after the security fix</html>';

function loadWorker(fetchImpl: () => Promise<FakeResponse>): {
  dispatchNavigation: () => Promise<FakeResponse | null>;
  seed: (url: string, response: FakeResponse) => Promise<void>;
  seedCache: (name: string, url: string, response: FakeResponse) => Promise<void>;
  cacheNames: () => string[];
  setPutFails: (value: boolean) => void;
  dispatchActivate: () => Promise<void>;
  dispatchAsset: (url: string) => Promise<FakeResponse | null>;
} {
  const template = readFileSync(
    join(process.cwd(), 'scripts', 'sw-template.mjs'),
    'utf8',
  );
  const source = template
    .replace(
      "// __BAWA_SW_VERSION__: replaced at build time\nconst SW_VERSION = 'dev';",
      `const SW_VERSION = 'bawa-sw-test';`,
    )
    .replace(
      "// __BAWA_WASM_VERSION__: replaced at build time\nconst WASM_VERSION = 'dev';",
      `const WASM_VERSION = 'wasmhash1';`,
    )
    .replace(
      '// __BAWA_PRECACHE_URLS__: replaced at build time\nconst PRECACHE_URLS = [];',
      `const PRECACHE_URLS = ${JSON.stringify([INDEX_URL, OFFLINE_URL, '/bawa/favicon.svg'])};`,
    );
  if (
    source.includes('__BAWA_SW_VERSION__') ||
    source.includes('__BAWA_WASM_VERSION__') ||
    source.includes('__BAWA_PRECACHE_URLS__')
  ) {
    throw new Error('sw-template placeholders were not replaced');
  }
  const handlers: Record<string, (event: NavigationEvent) => void> = {};
  const stores = new Map<string, Map<string, FakeResponse>>();
  let putFails = false;
  const keyOf = (key: CacheKey): string =>
    typeof key === 'string' ? key : key.url;
  const sandbox = {
    addEventListener: (
      type: string,
      fn: (event: NavigationEvent) => void,
    ): void => {
      handlers[type] = fn;
    },
    caches: {
      open: async (name: string): Promise<FakeCache> => {
        const existing = stores.get(name);
        const store = existing ?? new Map<string, FakeResponse>();
        if (existing === undefined) stores.set(name, store);
        return {
          match: async (key: CacheKey) => store.get(keyOf(key)),
          put: async (key: CacheKey, response: FakeResponse) => {
            if (putFails) throw new Error('quota');
            store.set(keyOf(key), response);
          },
        };
      },
    },
    fetch: (_url: string): Promise<FakeResponse> => fetchImpl(),
    location: {
      origin: 'https://example.com',
      href: 'https://example.com/bawa/',
    },
    setTimeout,
    clearTimeout,
    URL,
  };
  Object.assign(sandbox.caches, {
    keys: async () => [...stores.keys()],
    delete: async (name: string) => stores.delete(name),
    match: async (key: CacheKey) => {
      for (const store of stores.values()) {
        const hit = store.get(keyOf(key));
        if (hit !== undefined) return hit;
      }
      return undefined;
    },
  });
  Object.assign(sandbox, {
    skipWaiting: async () => undefined,
    clients: { claim: async () => undefined },
  });
  runInNewContext(source, sandbox);
  const fetchHandler = handlers['fetch'];
  if (fetchHandler === undefined) {
    throw new Error('sw-template registered no fetch handler');
  }
  return {
    dispatchNavigation: async () => {
      const event = navigationEvent();
      fetchHandler(event);
      return event.responsePromise === null
        ? null
        : await event.responsePromise;
    },
    seed: async (url, response) => {
      const cache = await sandbox.caches.open(SHELL_CACHE);
      await cache.put(url, response);
    },
    seedCache: async (name: string, url: string, response: FakeResponse) => {
      const cache = await sandbox.caches.open(name);
      await cache.put(url, response);
    },
    cacheNames: () => [...stores.keys()],
    setPutFails: (value: boolean) => {
      putFails = value;
    },
    dispatchActivate: async () => {
      let waited: Promise<unknown> | undefined;
      const handler = handlers['activate'] as unknown as
        | ((event: { waitUntil: (p: Promise<unknown>) => void }) => void)
        | undefined;
      handler?.({
        waitUntil: (p) => {
          waited = p;
        },
      });
      await waited;
    },
    dispatchAsset: async (url: string) => {
      const event = {
        request: { method: 'GET', mode: 'cors', url },
        responsePromise: null as Promise<FakeResponse> | null,
        respondWith: (promise: Promise<FakeResponse>) => {
          event.responsePromise = promise;
        },
      };
      const handler = handlers['fetch'] as unknown as
        | ((e: typeof event) => void)
        | undefined;
      handler?.(event);
      return event.responsePromise === null
        ? null
        : await event.responsePromise;
    },
  };
}

describe('service worker navigation (W-18: fresh shell wins when it changed)', () => {
  it('serves the cached shell when the network shell is unchanged', async () => {
    const cachedShell = fakeResponse(OLD_SHELL);
    const worker = loadWorker(async () => fakeResponse(OLD_SHELL));
    await worker.seed(INDEX_URL, cachedShell);
    const served = await worker.dispatchNavigation();
    expect(served).toBe(cachedShell);
  });

  it('serves the fresh shell at once when the network shell changed', async () => {
    const cachedShell = fakeResponse(OLD_SHELL);
    const freshShell = fakeResponse(NEW_SHELL);
    const worker = loadWorker(async () => freshShell);
    await worker.seed(INDEX_URL, cachedShell);
    const served = await worker.dispatchNavigation();
    expect(served).toBe(freshShell);
    expect(served).not.toBe(cachedShell);
  });

  it('serves the cached shell when the network fails', async () => {
    const cachedShell = fakeResponse(OLD_SHELL);
    const worker = loadWorker(async () => {
      throw new Error('offline');
    });
    await worker.seed(INDEX_URL, cachedShell);
    const served = await worker.dispatchNavigation();
    expect(served).toBe(cachedShell);
  });

  it('serves the fresh shell when nothing is cached', async () => {
    const freshShell = fakeResponse(NEW_SHELL);
    const worker = loadWorker(async () => freshShell);
    const served = await worker.dispatchNavigation();
    expect(served).toBe(freshShell);
  });

  it('serves the precached offline page when nothing is cached and the network fails', async () => {
    const offlinePage = fakeResponse('<html>offline</html>');
    const worker = loadWorker(async () => {
      throw new Error('offline');
    });
    await worker.seed(OFFLINE_URL, offlinePage);
    const served = await worker.dispatchNavigation();
    expect(served).toBe(offlinePage);
  });

  it('serves the cached shell when the network is slow (bounded wait)', async () => {
    const cachedShell = fakeResponse(OLD_SHELL);
    const worker = loadWorker(
      () => new Promise<FakeResponse>(() => {}),
    );
    await worker.seed(INDEX_URL, cachedShell);
    const served = await worker.dispatchNavigation();
    expect(served).toBe(cachedShell);
  }, 10_000);
});

describe('service worker update lifecycle (iter66)', () => {
  it('activate keeps the previous shell and the wasm cache, deletes older', async () => {
    const worker = loadWorker(async () => fakeResponse(OLD_SHELL));
    await worker.seedCache('bawa-shell-oldest', INDEX_URL, fakeResponse('a'));
    await worker.seedCache('bawa-shell-previous', INDEX_URL, fakeResponse('b'));
    await worker.seedCache(SHELL_CACHE, INDEX_URL, fakeResponse('c'));
    await worker.seedCache('bawa-wasm-wasmhash1', '/bawa/wallet-core.wasm', fakeResponse('w'));
    await worker.seedCache('bawa-wasm-stale', '/bawa/wallet-core.wasm', fakeResponse('x'));
    await worker.dispatchActivate();
    expect(worker.cacheNames().sort()).toEqual(
      [SHELL_CACHE, 'bawa-shell-previous', 'bawa-wasm-wasmhash1'].sort(),
    );
  });

  it('a cache.put rejection does not fail a fetched asset', async () => {
    const fresh = fakeResponse('chunk');
    const worker = loadWorker(async () => fresh);
    worker.setPutFails(true);
    const served = await worker.dispatchAsset(
      'https://example.com/bawa/assets/route-abc.js',
    );
    expect(served).toBe(fresh);
  });

  it('a 206 range response is served and not cached', async () => {
    const partial = fakeResponse('part', true, 206);
    const worker = loadWorker(async () => partial);
    worker.setPutFails(true);
    const served = await worker.dispatchAsset(
      'https://example.com/bawa/assets/route-abc.js',
    );
    expect(served).toBe(partial);
  });

  it('an asset 404 falls back to the kept previous shell cache', async () => {
    const kept = fakeResponse('old chunk');
    const worker = loadWorker(async () => fakeResponse('gone', false));
    await worker.seedCache(
      'bawa-shell-previous',
      'https://example.com/bawa/assets/route-old.js',
      kept,
    );
    const served = await worker.dispatchAsset(
      'https://example.com/bawa/assets/route-old.js',
    );
    expect(served).toBe(kept);
  });

  it('a navigation put rejection still serves the fresh shell', async () => {
    const freshShell = fakeResponse(NEW_SHELL);
    const worker = loadWorker(async () => freshShell);
    await worker.seed(INDEX_URL, fakeResponse(OLD_SHELL));
    worker.setPutFails(true);
    const served = await worker.dispatchNavigation();
    expect(served).toBe(freshShell);
  });
});
