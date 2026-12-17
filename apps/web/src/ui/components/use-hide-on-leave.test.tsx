// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { useHideOnLeave } from './use-hide-on-leave';

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

function Probe({ active, hide }: { active: boolean; hide: () => void }) {
  useHideOnLeave(active, hide);
  return null;
}

async function mount(active: boolean, hide: () => void) {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(<Probe active={active} hide={hide} />);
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

function setVisibility(state: string) {
  Object.defineProperty(document, 'visibilityState', {
    configurable: true,
    get: () => state,
  });
}

describe('useHideOnLeave (iter79)', () => {
  afterEach(() => {
    setVisibility('visible');
    vi.restoreAllMocks();
  });

  it('hides when the tab hides, not when it returns', async () => {
    const hide = vi.fn();
    const mounted = await mount(true, hide);
    await act(async () => {
      document.dispatchEvent(new Event('visibilitychange'));
    });
    expect(hide).not.toHaveBeenCalled();
    setVisibility('hidden');
    await act(async () => {
      document.dispatchEvent(new Event('visibilitychange'));
    });
    expect(hide).toHaveBeenCalledTimes(1);
    await mounted.cleanup();
  });

  it('hides on window blur and pagehide', async () => {
    const hide = vi.fn();
    const mounted = await mount(true, hide);
    await act(async () => {
      window.dispatchEvent(new Event('blur'));
    });
    expect(hide).toHaveBeenCalledTimes(1);
    await act(async () => {
      window.dispatchEvent(new Event('pagehide'));
    });
    expect(hide).toHaveBeenCalledTimes(2);
    await mounted.cleanup();
  });

  it('does nothing while inactive or after unmount', async () => {
    const hide = vi.fn();
    const inactive = await mount(false, hide);
    await act(async () => {
      window.dispatchEvent(new Event('blur'));
    });
    expect(hide).not.toHaveBeenCalled();
    await inactive.cleanup();
    const active = await mount(true, hide);
    await active.cleanup();
    await act(async () => {
      window.dispatchEvent(new Event('blur'));
    });
    expect(hide).not.toHaveBeenCalled();
  });
});
