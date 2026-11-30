// App-shell service worker registration (Lane 3D, Rank 4). The worker
// itself is scripts/sw-template.mjs, emitted as dist/sw.js by the
// `bawa-sw` plugin in vite.config.ts — a separate static file, never
// part of dist/assets/*.js (so it is outside the bundle-size gate; its
// size is recorded in the lane report instead).
// Registration is production-only (vite dev does not serve the built
// sw.js) and deferred to the window load event so it never competes
// with first paint. A failed registration is warned, never fatal: the
// app works without the worker, repeat visits just lose the cache win.
export type ServiceWorkerEnv = {
  // The browser's ServiceWorkerContainer, or undefined where the
  // browser has none (jsdom, old browsers).
  serviceWorker?: {
    register: (url: string) => Promise<unknown>;
  };
  // Vite base (import.meta.env.BASE_URL): '/bawa/' on Pages, '/' for
  // the e2e build. The worker registers at <base>sw.js, scope <base>.
  baseUrl: string;
  isProd: boolean;
  // Hook for the window load event (window.addEventListener in prod).
  onLoad: (fn: () => void) => void;
  onError?: (message: string) => void;
};

export function registerServiceWorker(env: ServiceWorkerEnv): void {
  if (!env.isProd || env.serviceWorker === undefined) return;
  const { serviceWorker, baseUrl } = env;
  env.onLoad(() => {
    serviceWorker
      .register(`${baseUrl}sw.js`)
      .catch(() => {
        (env.onError ?? console.warn)(
          'Service worker registration failed; continuing without it.',
        );
      });
  });
}
