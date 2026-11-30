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
  body: string;
  clone: () => FakeResponse;
  text: () => Promise<string>;
};

function fakeResponse(body: string, ok = true): FakeResponse {
  return {
    ok,
    body,
    clone: () => fakeResponse(body, ok),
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
      '// __BAWA_PRECACHE_URLS__: replaced at build time\nconst PRECACHE_URLS = [];',
      `const PRECACHE_URLS = ${JSON.stringify([INDEX_URL, OFFLINE_URL, '/bawa/favicon.svg'])};`,
    );
  if (
    source.includes('__BAWA_SW_VERSION__') ||
    source.includes('__BAWA_PRECACHE_URLS__')
  ) {
    throw new Error('sw-template placeholders were not replaced');
  }
  const handlers: Record<string, (event: NavigationEvent) => void> = {};
  const stores = new Map<string, Map<string, FakeResponse>>();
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
