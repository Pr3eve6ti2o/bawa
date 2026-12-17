import { useEffect, useRef } from 'react';

// Iter79: a revealed secret used to stay revealed until the
// user tapped Hide, left the screen, or locked - switch tab
// or app, alt-tab away, come back minutes later, and the
// recovery phrase, API key or shown password was still on
// screen (verified live), with the iter69 wake lock keeping
// an unattended revealed phrase lit. Auto-lock is optional
// and default off, so it is no backstop; its Immediately
// setting already treats hidden as leaving. Hide on the
// leaving signals - tab hidden, window blur, page hide -
// and let re-revealing ask exactly what it asked before.
// One-time secrets that can never be shown again (backup
// shares) must not use this: hiding them mid-copy would
// destroy the only copy, so they warn before unload
// instead.
export function useHideOnLeave(active: boolean, hide: () => void): void {
  const hideRef = useRef(hide);
  hideRef.current = hide;
  useEffect(() => {
    if (!active) return undefined;
    const run = () => hideRef.current();
    const onVisibility = () => {
      if (document.visibilityState === 'hidden') run();
    };
    document.addEventListener('visibilitychange', onVisibility);
    window.addEventListener('blur', run);
    window.addEventListener('pagehide', run);
    return () => {
      document.removeEventListener('visibilitychange', onVisibility);
      window.removeEventListener('blur', run);
      window.removeEventListener('pagehide', run);
    };
  }, [active]);
}
