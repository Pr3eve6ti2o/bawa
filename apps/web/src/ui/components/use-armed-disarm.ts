import { useEffect, useRef } from 'react';

// Iter78: an armed two-tap confirm promises to disarm after
// 8 s (iter14), but a bare timer is delayed by hidden-tab
// throttling and by device sleep (the iter69 auto-lock
// lesson, never applied here). Arm Remove, switch away or
// sleep past the 8 s, come back, and the button was still
// armed: the first tap on return completed the destructive
// action instead of re-arming it (verified live with the
// wall clock jumped two minutes). Keep a deadline and
// disarm at once when the tab comes back after it. Escape
// still disarms (iter13/14). The key identifies what is
// armed, so arming a different target restarts the 8 s.
export const ARMED_DISARM_MS = 8000;

export function useArmedDisarm(
  armedKey: string | boolean | null,
  disarm: () => void,
): void {
  const disarmRef = useRef(disarm);
  disarmRef.current = disarm;
  useEffect(() => {
    if (armedKey === null || armedKey === false) return undefined;
    const deadlineMs = Date.now() + ARMED_DISARM_MS;
    const run = () => disarmRef.current();
    const timer = window.setTimeout(run, ARMED_DISARM_MS);
    const checkDeadline = () => {
      if (Date.now() >= deadlineMs) run();
    };
    const onVisibility = () => {
      if (document.visibilityState === 'visible') checkDeadline();
    };
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') run();
    };
    document.addEventListener('keydown', onKey);
    document.addEventListener('visibilitychange', onVisibility);
    window.addEventListener('focus', checkDeadline);
    window.addEventListener('pageshow', checkDeadline);
    return () => {
      window.clearTimeout(timer);
      document.removeEventListener('keydown', onKey);
      document.removeEventListener('visibilitychange', onVisibility);
      window.removeEventListener('focus', checkDeadline);
      window.removeEventListener('pageshow', checkDeadline);
    };
  }, [armedKey]);
}
