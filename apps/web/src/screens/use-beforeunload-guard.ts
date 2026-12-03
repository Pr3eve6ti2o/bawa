// Q3 (DECISIONS §61 follow-up): a vault is created by an async KDF
// (PBKDF2, 600,000 iterations — about half a second) followed by
// synchronous storage writes. If the page unloads mid-KDF — reload,
// tab close, address-bar navigation — the JavaScript context is
// destroyed, the in-flight creation dies, and no vault exists
// afterwards, with no error shown. This hook arms a beforeunload guard
// for exactly that window: while `active` is true the browser asks
// before leaving, and the guard is removed as soon as creation has
// persisted or failed definitively. It is deliberately narrow: it
// never fires on any other screen, and it does not cover in-app route
// changes — those do not destroy the context, so an in-flight creation
// still lands (the unmount only drops the screen's local state, which
// the running creation no longer reads).
// Lane G3 (SE07): Send arms the same hook while a send holds unsent
// work (details with a recipient or amount typed, review, or the
// signing/broadcast in flight) — leaving then would lose the draft or
// the in-flight result. Same narrow semantics: reload/tab close only,
// never in-app navigation.
import { useEffect } from 'react';

export function useBeforeUnloadGuard(active: boolean): void {
  useEffect(() => {
    if (!active) return undefined;
    const handler = (event: BeforeUnloadEvent) => {
      // Both lines are needed: Chrome only shows its leave/stay
      // prompt when the event is cancelled AND returnValue is set.
      // The string itself is never shown — browsers show their own
      // wording — so it is empty on purpose.
      event.preventDefault();
      event.returnValue = '';
    };
    window.addEventListener('beforeunload', handler);
    return () => {
      window.removeEventListener('beforeunload', handler);
    };
  }, [active]);
}
