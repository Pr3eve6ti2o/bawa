// @vitest-environment jsdom
// DA-125: the focus trap's selector + visibility predicate, the
// background inertness, and the restored Trigger/Close exports.
import { describe, expect, it } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import type { ReactElement } from 'react';

import {
  Dialog,
  DialogClose,
  DialogContent,
  DialogTrigger,
  FOCUSABLE_SELECTOR,
  isTrapFocusable,
} from './dialog';

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

async function mount(node: ReactElement, host?: HTMLElement) {
  const div = host ?? document.createElement('div');
  if (!host) document.body.appendChild(div);
  const root = createRoot(div);
  const previous = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(node);
  });
  return {
    div,
    rerender: async (next: ReactElement) => {
      await act(async () => {
        root.render(next);
      });
    },
    cleanup: async () => {
      await act(async () => {
        root.unmount();
      });
      div.remove();
      if (previous === undefined) {
        delete testGlobal.IS_REACT_ACT_ENVIRONMENT;
      } else {
        testGlobal.IS_REACT_ACT_ENVIRONMENT = previous;
      }
    },
  };
}

function elementWithOffsetParent(parent: HTMLElement | null): HTMLElement {
  const el = document.createElement('button');
  Object.defineProperty(el, 'offsetParent', {
    value: parent,
    configurable: true,
  });
  return el;
}

describe('FOCUSABLE_SELECTOR (DA-125)', () => {
  it('covers contenteditable, media controls and [tabindex]', () => {
    expect(FOCUSABLE_SELECTOR).toContain('[tabindex]');
    expect(FOCUSABLE_SELECTOR).toContain('[contenteditable]');
    expect(FOCUSABLE_SELECTOR).toContain('audio[controls]');
    expect(FOCUSABLE_SELECTOR).toContain('video[controls]');
  });
});

describe('isTrapFocusable (DA-125)', () => {
  it('keeps an element with a positioned ancestor', () => {
    const parent = document.createElement('div');
    expect(isTrapFocusable(elementWithOffsetParent(parent))).toBe(true);
  });

  it('keeps a position:fixed element even though its offsetParent is null', () => {
    const el = elementWithOffsetParent(null);
    el.style.position = 'fixed';
    document.body.appendChild(el);
    try {
      expect(isTrapFocusable(el)).toBe(true);
    } finally {
      el.remove();
    }
  });

  it('excludes a static element with no offsetParent (hidden subtree)', () => {
    expect(isTrapFocusable(elementWithOffsetParent(null))).toBe(false);
  });

  it('keeps the active element whatever its offsetParent is', () => {
    const el = elementWithOffsetParent(null);
    document.body.appendChild(el);
    try {
      el.focus();
      expect(document.activeElement).toBe(el);
      expect(isTrapFocusable(el)).toBe(true);
    } finally {
      el.remove();
    }
  });
});

describe('dialog background inertness (DA-125)', () => {
  it('inerts #root while open and restores it on close', async () => {
    const rootDiv = document.createElement('div');
    rootDiv.id = 'root';
    document.body.appendChild(rootDiv);
    const mounted = await mount(
      <Dialog open>
        <DialogContent>
          <button type="button">Inside</button>
        </DialogContent>
      </Dialog>,
      rootDiv,
    );
    try {
      expect(rootDiv.hasAttribute('inert')).toBe(true);
      await mounted.rerender(
        <Dialog open={false}>
          <DialogContent>
            <button type="button">Inside</button>
          </DialogContent>
        </Dialog>,
      );
      expect(rootDiv.hasAttribute('inert')).toBe(false);
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('DialogTrigger / DialogClose (DA-125)', () => {
  it('opens the dialog from the trigger and closes it from the close button', async () => {
    const mounted = await mount(
      <Dialog>
        <DialogTrigger>Open it</DialogTrigger>
        <DialogContent>
          <button type="button">Inside</button>
          <DialogClose>Close it</DialogClose>
        </DialogContent>
      </Dialog>,
    );
    try {
      expect(mounted.div.textContent).toContain('Open it');
      expect(mounted.div.textContent).not.toContain('Inside');
      const trigger = mounted.div.querySelector(
        '[data-slot="dialog-trigger"]',
      ) as HTMLElement;
      await act(async () => {
        trigger.dispatchEvent(new MouseEvent('click', { bubbles: true }));
      });
      expect(document.body.textContent).toContain('Inside');
      const close = document.querySelector(
        '[data-slot="dialog-close"]',
      ) as HTMLElement;
      // The content's own close button is also a [data-slot="dialog-close"];
      // the DialogClose component renders after it in the portal.
      const closers = [...document.querySelectorAll('[data-slot="dialog-close"]')];
      await act(async () => {
        closers[closers.length - 1]?.dispatchEvent(
          new MouseEvent('click', { bubbles: true }),
        );
      });
      expect(document.body.textContent).not.toContain('Inside');
      expect(close).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });
});
