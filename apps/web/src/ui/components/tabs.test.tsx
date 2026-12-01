// @vitest-environment jsdom
// DA-130: TabsContent restores the trigger↔panel linkage the
// vendored set was missing.
import { describe, expect, it } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';

import { Tabs, TabsContent, TabsList, TabsTrigger } from './tabs';

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

async function mount() {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previous = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(
      <Tabs defaultValue="a">
        <TabsList aria-label="Modes">
          <TabsTrigger value="a">Mode A</TabsTrigger>
          <TabsTrigger value="b">Mode B</TabsTrigger>
        </TabsList>
        <TabsContent value="a">Panel A</TabsContent>
        <TabsContent value="b">Panel B</TabsContent>
      </Tabs>,
    );
  });
  return {
    div,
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

describe('TabsContent (DA-130)', () => {
  it('links trigger and panel both ways, and hides the inactive panel', async () => {
    const mounted = await mount();
    try {
      const triggerA = mounted.div.querySelector(
        '[role="tab"][data-state="active"]',
      ) as HTMLElement;
      // Radix keeps the inactive panel in the DOM as a hidden empty
      // shell — select by data-state, not by first match.
      const panelA = mounted.div.querySelector(
        '[role="tabpanel"][data-state="active"]',
      ) as HTMLElement;
      expect(triggerA).not.toBeNull();
      expect(panelA).not.toBeNull();
      expect(panelA.textContent).toBe('Panel A');
      expect(triggerA.getAttribute('aria-controls')).toBe(panelA.id);
      expect(panelA.getAttribute('aria-labelledby')).toBe(triggerA.id);
      const hiddenPanel = mounted.div.querySelector(
        '[role="tabpanel"][data-state="inactive"]',
      ) as HTMLElement;
      expect(hiddenPanel.hasAttribute('hidden')).toBe(true);
      expect(hiddenPanel.textContent).toBe('');

      const triggerB = [...mounted.div.querySelectorAll('[role="tab"]')].find(
        (el) => el.textContent === 'Mode B',
      ) as HTMLElement;
      // Radix activates a tab on mousedown (and on focus), not click.
      await act(async () => {
        triggerB.dispatchEvent(
          new MouseEvent('mousedown', { bubbles: true, button: 0 }),
        );
      });
      const panelB = mounted.div.querySelector(
        '[role="tabpanel"][data-state="active"]',
      ) as HTMLElement;
      expect(panelB.textContent).toBe('Panel B');
      expect(triggerB.getAttribute('aria-controls')).toBe(panelB.id);
      expect(panelB.getAttribute('aria-labelledby')).toBe(triggerB.id);
      const hiddenPanelA = mounted.div.querySelector(
        '[role="tabpanel"][data-state="inactive"]',
      ) as HTMLElement;
      expect(hiddenPanelA.hasAttribute('hidden')).toBe(true);
      expect(hiddenPanelA.textContent).toBe('');
    } finally {
      await mounted.cleanup();
    }
  });
});
