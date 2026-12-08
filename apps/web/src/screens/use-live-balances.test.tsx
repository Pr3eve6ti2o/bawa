// @vitest-environment jsdom
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import type { ComponentType } from 'react';
import { useLiveBalances } from './use-live-balances';

// fix-import-err-name-not-resolved (2026-11-29): the mount fetch is
// what keeps token gaps item 6 (a wallet added after boot shows its
// balances with no reload or manual refresh) now that the import
// flow itself issues no network requests. These tests pin that a
// portfolio screen fetches balances and token balances once when it
// appears — and never when the hook is disabled. Lane 3C: history is
// no longer refreshed on mount — it refreshes on its own schedule
// (after balances at boot; on Activity open). Lane B (history lag,
// 2026-12-08): the 45 s poll ticks DO refresh history (non-forced,
// after the balance pass settles) — a receipt mined after boot
// otherwise never reached Home Recent Activity, however long the user
// waited, while the balance updated within one tick.
const { refreshBalances, refreshTokenBalances, refreshHistory } =
  vi.hoisted(() => ({
    refreshBalances: vi.fn(async () => {}),
    refreshTokenBalances: vi.fn(async () => {}),
    refreshHistory: vi.fn(async () => {}),
  }));

vi.mock('../state/wallet-context', () => ({
  useWallet: () => ({
    refreshBalances,
    refreshTokenBalances,
    refreshHistory,
  }),
}));

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

function Probe() {
  useLiveBalances();
  return null;
}

function DisabledProbe() {
  useLiveBalances(false);
  return null;
}

async function mountProbe(Component: ComponentType) {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(<Component />);
  });
  return {
    cleanup: async () => {
      try {
        await act(async () => {
          root.unmount();
        });
      } finally {
        div.remove();
        if (previousActEnvironment === undefined) {
          delete testGlobal.IS_REACT_ACT_ENVIRONMENT;
        } else {
          testGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
        }
      }
    },
  };
}

describe('useLiveBalances', () => {
  beforeEach(() => {
    refreshBalances.mockClear();
    refreshTokenBalances.mockClear();
    refreshHistory.mockClear();
  });

  it('refreshes balances and token balances once on mount, never history', async () => {
    const mounted = await mountProbe(Probe);
    try {
      expect(refreshBalances).toHaveBeenCalledTimes(1);
      expect(refreshTokenBalances).toHaveBeenCalledTimes(1);
      // Lane 3C: history refreshes on its own schedule (after balances
      // at boot; on Activity open), never from the balances poll.
      // Lane B: the mount tick is the one tick that still never
      // refreshes history — the boot effect owns it.
      expect(refreshHistory).not.toHaveBeenCalled();
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane B (history lag): a poll tick refreshes history non-forced,
  // after the balance pass settles — never on the mount tick, never
  // before balances settle.
  it('refreshes history once per poll tick, after balances settle', async () => {
    vi.useFakeTimers();
    try {
      const mounted = await mountProbe(Probe);
      try {
        expect(refreshBalances).toHaveBeenCalledTimes(1);
        expect(refreshHistory).not.toHaveBeenCalled();
        await act(async () => {
          vi.advanceTimersByTime(45_000);
        });
        expect(refreshBalances).toHaveBeenCalledTimes(2);
        expect(refreshTokenBalances).toHaveBeenCalledTimes(2);
        expect(refreshHistory).toHaveBeenCalledTimes(1);
        expect(refreshHistory).toHaveBeenCalledWith();
        await act(async () => {
          vi.advanceTimersByTime(45_000);
        });
        expect(refreshBalances).toHaveBeenCalledTimes(3);
        expect(refreshHistory).toHaveBeenCalledTimes(2);
      } finally {
        await mounted.cleanup();
      }
    } finally {
      vi.useRealTimers();
    }
  });

  it('issues no refresh when disabled', async () => {
    const mounted = await mountProbe(DisabledProbe);
    try {
      expect(refreshBalances).not.toHaveBeenCalled();
      expect(refreshTokenBalances).not.toHaveBeenCalled();
      expect(refreshHistory).not.toHaveBeenCalled();
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane V (still-open programme, 2026-11-30): a poll tick that lands
  // while a refresh is still running must not start a second pass —
  // overlapping passes orphan each other's results (per-chain request
  // counters) and reset rows to loading, so on a slow network the
  // dashboard never settles. The next tick after the pass settles
  // runs the fresh pass.
  it('skips a poll tick while a refresh is in flight, resumes after it settles', async () => {
    vi.useFakeTimers();
    try {
      let resolveRefresh!: () => void;
      refreshBalances.mockImplementation(
        () =>
          new Promise<void>((resolve) => {
            resolveRefresh = resolve;
          }),
      );
      const mounted = await mountProbe(Probe);
      try {
        expect(refreshBalances).toHaveBeenCalledTimes(1);
        expect(refreshTokenBalances).toHaveBeenCalledTimes(1);
        // First 45 s tick: the mount refresh is still in flight.
        await act(async () => {
          vi.advanceTimersByTime(45_000);
        });
        expect(refreshBalances).toHaveBeenCalledTimes(1);
        expect(refreshTokenBalances).toHaveBeenCalledTimes(1);
        // The pass settles; the next tick runs a fresh pass.
        await act(async () => {
          resolveRefresh();
        });
        await act(async () => {
          vi.advanceTimersByTime(45_000);
        });
        expect(refreshBalances).toHaveBeenCalledTimes(2);
        expect(refreshTokenBalances).toHaveBeenCalledTimes(2);
      } finally {
        await mounted.cleanup();
      }
    } finally {
      vi.useRealTimers();
    }
  });
});
