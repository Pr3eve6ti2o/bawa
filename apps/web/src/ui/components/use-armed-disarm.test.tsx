// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { useArmedDisarm } from './use-armed-disarm';

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

function Probe({
  armedKey,
  disarm,
}: {
  armedKey: string | boolean | null;
  disarm: () => void;
}) {
  useArmedDisarm(armedKey, disarm);
  return null;
}

async function mount(armedKey: string | boolean | null, disarm: () => void) {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(<Probe armedKey={armedKey} disarm={disarm} />);
  });
  return {
    cleanup: async () => {
      await act(async () => {
        root.unmount();
      });
      div.remove();
    },
  };
}

describe('useArmedDisarm (iter78)', () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });
  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  it('disarms after 8 s while visible', async () => {
    const disarm = vi.fn();
    const mounted = await mount(true, disarm);
    await act(async () => {
      vi.advanceTimersByTime(7999);
    });
    expect(disarm).not.toHaveBeenCalled();
    await act(async () => {
      vi.advanceTimersByTime(1);
    });
    expect(disarm).toHaveBeenCalledTimes(1);
    await mounted.cleanup();
  });

  it('disarms on return when the wall clock passed the deadline', async () => {
    // Hidden-tab throttling and sleep delay the bare timer;
    // the deadline check on return must still disarm, so the
    // first tap back cannot complete the armed action.
    const disarm = vi.fn();
    const mounted = await mount('entry-1', disarm);
    vi.setSystemTime(Date.now() + 120_000);
    await act(async () => {
      document.dispatchEvent(new Event('visibilitychange'));
    });
    expect(disarm).toHaveBeenCalledTimes(1);
    await mounted.cleanup();
  });

  it('does not disarm on return before the deadline', async () => {
    const disarm = vi.fn();
    const mounted = await mount(true, disarm);
    await act(async () => {
      window.dispatchEvent(new Event('focus'));
      window.dispatchEvent(new Event('pageshow'));
    });
    expect(disarm).not.toHaveBeenCalled();
    await mounted.cleanup();
  });

  it('Escape disarms, and nothing arms when the key is null', async () => {
    const disarm = vi.fn();
    const mounted = await mount(true, disarm);
    await act(async () => {
      document.dispatchEvent(
        new KeyboardEvent('keydown', { key: 'Escape' }),
      );
    });
    expect(disarm).toHaveBeenCalledTimes(1);
    await mounted.cleanup();
    const idle = vi.fn();
    const idleMounted = await mount(null, idle);
    await act(async () => {
      vi.advanceTimersByTime(60_000);
    });
    expect(idle).not.toHaveBeenCalled();
    await idleMounted.cleanup();
  });
});
