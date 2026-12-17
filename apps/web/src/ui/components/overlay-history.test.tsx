// @vitest-environment jsdom
// Iter74: Back closes a modal overlay instead of popping the route
// underneath it; a UI close consumes the overlay history entry.
import { describe, expect, it } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { useState, type ReactElement } from 'react';

import { useOverlayBackToClose } from './overlay-history';

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

async function mount(node: ReactElement) {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previous = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(node);
  });
  return {
    div,
    async unmount() {
      await act(async () => {
        root.unmount();
      });
      div.remove();
      testGlobal.IS_REACT_ACT_ENVIRONMENT = previous;
    },
  };
}

function Harness({ label }: { label: string }) {
  const [open, setOpen] = useState(false);
  useOverlayBackToClose(open, () => setOpen(false));
  return (
    <div>
      <button type="button" onClick={() => setOpen(true)}>
        open-{label}
      </button>
      <button type="button" onClick={() => setOpen(false)}>
        close-{label}
      </button>
      <span>{open ? `open:${label}` : `closed:${label}`}</span>
    </div>
  );
}

function click(div: HTMLElement, text: string) {
  const button = Array.from(div.querySelectorAll('button')).find(
    (candidate) => candidate.textContent === text,
  );
  if (!button) throw new Error(`button ${text} not found`);
  return act(async () => {
    button.click();
  });
}

async function pressBack() {
  await act(async () => {
    window.history.back();
    // jsdom fires popstate asynchronously after traversal.
    await new Promise((resolve) => setTimeout(resolve, 20));
  });
}

describe('useOverlayBackToClose', () => {
  it('Back closes the overlay and stays on the page', async () => {
    window.history.replaceState(null, '', '/receive');
    const { div, unmount } = await mount(<Harness label="sheet" />);
    await click(div, 'open-sheet');
    expect(div.textContent).toContain('open:sheet');
    const lengthWithOverlay = window.history.length;
    await pressBack();
    expect(div.textContent).toContain('closed:sheet');
    expect(window.location.pathname).toBe('/receive');
    expect(window.history.length).toBe(lengthWithOverlay);
    await unmount();
  });

  it('a UI close consumes the entry so Back has no dead stop', async () => {
    window.history.replaceState(null, '', '/swap');
    const { div, unmount } = await mount(<Harness label="picker" />);
    await click(div, 'open-picker');
    const openState = window.history.state as {
      bawaOverlay?: unknown;
    } | null;
    expect(typeof openState?.bawaOverlay).toBe('number');
    await click(div, 'close-picker');
    await act(async () => {
      await new Promise((resolve) => setTimeout(resolve, 20));
    });
    expect(div.textContent).toContain('closed:picker');
    expect(window.location.pathname).toBe('/swap');
    // The overlay entry was consumed by the close: the current
    // entry no longer carries an overlay id.
    const state = window.history.state as { bawaOverlay?: unknown } | null;
    expect(state?.bawaOverlay).toBeUndefined();
    await unmount();
  });

  it('stacked overlays close one per Back press', async () => {
    window.history.replaceState(null, '', '/assets');
    const { div, unmount } = await mount(
      <div>
        <Harness label="first" />
        <Harness label="second" />
      </div>,
    );
    await click(div, 'open-first');
    await click(div, 'open-second');
    expect(div.textContent).toContain('open:first');
    expect(div.textContent).toContain('open:second');
    await pressBack();
    expect(div.textContent).toContain('open:first');
    expect(div.textContent).toContain('closed:second');
    await pressBack();
    expect(div.textContent).toContain('closed:first');
    expect(window.location.pathname).toBe('/assets');
    await unmount();
  });
});
