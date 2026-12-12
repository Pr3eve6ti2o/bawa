// Route skeletons (Lane 3D, Rank 7): the instant fallback shown while a
// lazy route chunk loads. The Suspense boundary in AppLayout is keyed by
// routeKeyForPathname, so a navigation to a new route unmounts the old
// boundary and this fallback renders at once — the previous screen never
// lingers through the chunk load (the defect that made AssetDetail,
// CreateWallet and SecuritySettings eager imports). The skeleton mirrors
// the TARGET screen's first view (title + shape), never the previous
// screen. Other lazy routes keep the generic BawaLoading fallback, which
// already names the target route (P0-6).
import { BawaLoading } from '../ui/components/loading';
import { Skeleton } from '../ui/components/skeleton';
import { appBasePath } from '../wallet/payment-links';

// Stable per route PATTERN, not per pathname: /assets/eth → /assets/sol
// keeps the same boundary (no remount, no fallback flash — the screen
// itself updates), while a change of route remounts the boundary so the
// fallback shows at once. The deployment subpath is stripped via
// appBasePath (L-33 — the old code hardcoded 'bawa', so a build under
// any other base, or at the domain root, keyed the boundary wrong)
// so the key is the same from the router pathname and from
// window.location.pathname.
export function routeKeyForPathname(pathname: string): string {
  const segments = pathname.split('/').filter(Boolean);
  const baseSegments = appBasePath().split('/').filter(Boolean);
  if (
    baseSegments.length > 0 &&
    baseSegments.every((part, i) => segments[i] === part)
  ) {
    segments.splice(0, baseSegments.length);
  }
  const [first, second] = segments;
  if (first === undefined) return 'home';
  if (first === 'assets' && second !== undefined) return 'asset-detail';
  if (first === 'transactions' && second !== undefined) return 'transaction-detail';
  return first;
}

function SkeletonBar({ className }: { className: string }) {
  return <Skeleton className={className} />;
}

function AssetDetailSkeleton() {
  return (
    <div
      data-testid="route-skeleton"
      data-route="asset-detail"
      role="status"
      aria-label="Loading asset details…"
      className="space-y-6"
    >
      <span className="sr-only">Loading asset details…</span>
      <SkeletonBar className="size-11 rounded-full" />
      <div className="space-y-4 rounded-flat-lg border border-ink bg-paper p-4">
        <div className="flex items-center gap-3">
          <SkeletonBar className="size-12 shrink-0 rounded-flat-sm" />
          <div className="min-w-0 flex-1 space-y-2">
            <SkeletonBar className="h-5 w-32" />
            <SkeletonBar className="h-4 w-44" />
          </div>
        </div>
        <SkeletonBar className="h-8 w-40" />
        <SkeletonBar className="h-5 w-full" />
        <SkeletonBar className="h-5 w-3/4" />
        <SkeletonBar className="h-5 w-2/3" />
      </div>
      <div className="space-y-4 rounded-flat-lg border border-ink bg-paper p-4">
        <SkeletonBar className="h-5 w-28" />
        <SkeletonBar className="h-5 w-full" />
        <SkeletonBar className="h-5 w-full" />
      </div>
    </div>
  );
}

function CreateWalletSkeleton() {
  return (
    <div
      data-testid="route-skeleton"
      data-route="create-wallet"
      role="status"
      aria-label="Loading Create a wallet…"
      className="space-y-6"
    >
      <span className="sr-only">Loading Create a wallet…</span>
      <div className="space-y-4 rounded-flat-lg border border-ink bg-paper p-4">
        {/* S4: Inter — the skeleton mirrors the real screen, whose h1
            is Inter since the S4 type rescale; the Baloo face here
            would preview a heading the real screen no longer has. */}
        <h2 className="text-xl font-bold text-ink">Create a wallet</h2>
        <SkeletonBar className="h-4 w-64" />
        <div aria-hidden="true" className="flex items-center">
          {[1, 2, 3, 4].map((step) => (
            <span key={step} className="flex flex-1 items-center last:flex-none">
              <span className="flex size-10 shrink-0 items-center justify-center rounded-full border border-border bg-paper text-base text-ink">
                {step}
              </span>
              {step < 4 && <span className="mx-2 flex-1 border-t border-border" />}
            </span>
          ))}
        </div>
        <SkeletonBar className="h-5 w-56" />
        <SkeletonBar className="h-11 w-full" />
        <SkeletonBar className="h-11 w-full" />
      </div>
    </div>
  );
}

function SecuritySkeleton() {
  return (
    <div
      data-testid="route-skeleton"
      data-route="security"
      role="status"
      aria-label="Loading Security & backup…"
      className="mx-auto w-full max-w-2xl"
    >
      <span className="sr-only">Loading Security &amp; backup…</span>
      <h1 className="text-2xl font-bold leading-8 text-ink">Security &amp; backup</h1>
      <div className="mt-4 space-y-0 divide-y divide-border overflow-hidden rounded-flat-lg border border-ink bg-paper">
        <div className="px-4 py-3">
          <SkeletonBar className="h-5 w-24" />
          <SkeletonBar className="mt-2 h-4 w-48" />
        </div>
        <div className="px-4 py-3">
          <SkeletonBar className="h-5 w-36" />
        </div>
        <div className="px-4 py-3">
          <SkeletonBar className="h-5 w-32" />
        </div>
        <div className="px-4 py-3">
          <SkeletonBar className="h-5 w-24" />
        </div>
        <div className="px-4 py-3">
          <SkeletonBar className="h-4 w-44" />
        </div>
      </div>
    </div>
  );
}

export function RouteSkeleton({ routeKey }: { routeKey: string }) {
  if (routeKey === 'asset-detail') return <AssetDetailSkeleton />;
  if (routeKey === 'create-wallet') return <CreateWalletSkeleton />;
  if (routeKey === 'security') return <SecuritySkeleton />;
  return <BawaLoading />;
}
