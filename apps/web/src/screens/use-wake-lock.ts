import { useEffect } from 'react';

// Iter69: while the recovery phrase is revealed for copying, or a
// send is signing/broadcasting, the screen sleeping mid-task
// throttles timers and forces an unlock of the phone at the worst
// moment. Hold a screen wake lock only for those states. The
// browser releases it when the tab hides, so it is re-requested
// on return; a refusal (unsupported, battery saver) never breaks
// the flow.

type WakeLockSentinelLike = { release: () => Promise<void> };

export async function requestScreenWakeLock(): Promise<WakeLockSentinelLike | null> {
  try {
    const wakeLock = (
      navigator as Navigator & {
        wakeLock?: {
          request: (type: 'screen') => Promise<WakeLockSentinelLike>;
        };
      }
    ).wakeLock;
    if (wakeLock === undefined) return null;
    return await wakeLock.request('screen');
  } catch {
    return null;
  }
}

export function useWakeLock(active: boolean): void {
  useEffect(() => {
    if (!active) return;
    let sentinel: WakeLockSentinelLike | null = null;
    let cancelled = false;
    const acquire = () => {
      void requestScreenWakeLock().then((held) => {
        if (cancelled) {
          void held?.release().catch(() => undefined);
          return;
        }
        sentinel = held;
      });
    };
    acquire();
    const onVisibility = () => {
      if (document.visibilityState === 'visible') acquire();
    };
    document.addEventListener('visibilitychange', onVisibility);
    return () => {
      cancelled = true;
      document.removeEventListener('visibilitychange', onVisibility);
      void sentinel?.release().catch(() => undefined);
      sentinel = null;
    };
  }, [active]);
}
