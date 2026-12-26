// App-shell service worker registration (Lane 3D, Rank 4). The worker
// itself is scripts/sw-template.mjs, emitted as dist/sw.js by the
// `bawa-sw` plugin in vite.config.ts — a separate static file, never
// part of dist/assets/*.js (so it is outside the bundle-size gate; its
// size is recorded in the lane report instead).
// Registration is production-only (vite dev does not serve the built
// sw.js) and deferred to the window load event so it never competes
// with first paint. A failed registration is warned, never fatal: the
// app works without the worker, repeat visits just lose the cache win.
//
// Iter66 (update lifecycle): registration bypasses the HTTP cache
// for the worker script (updateViaCache 'none' — the Pages max-age
// could delay update detection), a long-lived tab checks for an
// update when it becomes visible again and hourly (an SPA tab with
// no navigation otherwise runs old code for days), and a new worker
// taking over a page that already had a controller is announced
// through onUpdateAvailable so the app can offer a reload instead
// of silently running old JS under a new worker. First install
// (no prior controller) announces nothing.
export type ServiceWorkerRegistrationLike = {
  update?: () => Promise<unknown>;
};

export type ServiceWorkerEnv = {
  // The browser's ServiceWorkerContainer, or undefined where the
  // browser has none (jsdom, old browsers).
  serviceWorker?: {
    register: (
      url: string,
      options?: { updateViaCache?: 'none' | 'all' | 'imports' },
    ) => Promise<ServiceWorkerRegistrationLike | undefined>;
    controller?: unknown;
    addEventListener?: (type: string, fn: () => void) => void;
  };
  // Vite base (import.meta.env.BASE_URL): '/bawa/' on Pages, '/' for
  // the e2e build. The worker registers at <base>sw.js, scope <base>.
  baseUrl: string;
  isProd: boolean;
  // Hook for the window load event (window.addEventListener in prod).
  onLoad: (fn: () => void) => void;
  onError?: (message: string) => void;
  // A new worker took over this page; offer a reload.
  onUpdateAvailable?: () => void;
  // Hook for the tab becoming visible (visibilitychange in prod).
  onVisible?: (fn: () => void) => void;
  // Interval scheduler (window.setInterval in prod).
  schedule?: (fn: () => void, ms: number) => unknown;
};

export const SW_UPDATE_CHECK_MS = 60 * 60 * 1000;

export function registerServiceWorker(env: ServiceWorkerEnv): void {
  if (!env.isProd || env.serviceWorker === undefined) return;
  const { serviceWorker, baseUrl } = env;
  const hadController = serviceWorker.controller != null;
  if (hadController && serviceWorker.addEventListener !== undefined) {
    serviceWorker.addEventListener('controllerchange', () => {
      env.onUpdateAvailable?.();
    });
  }
  env.onLoad(() => {
    serviceWorker
      .register(`${baseUrl}sw.js`, { updateViaCache: 'none' })
      .then((registration) => {
        const checkForUpdate = () => {
          // A failed check (offline) is not an error worth
          // surfacing; the next visible/hourly check retries.
          registration?.update?.().catch(() => undefined);
        };
        env.onVisible?.(checkForUpdate);
        env.schedule?.(checkForUpdate, SW_UPDATE_CHECK_MS);
      })
      .catch(() => {
        (env.onError ?? (() => undefined))(
          'Service worker registration failed; continuing without it.',
        );
      });
  });
}
