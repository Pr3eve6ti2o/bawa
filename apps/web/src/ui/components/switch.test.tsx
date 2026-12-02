// @vitest-environment jsdom
import { describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { Switch } from './switch';

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

async function mount(element: React.ReactElement): Promise<{
  div: HTMLDivElement;
  cleanup: () => Promise<void>;
}> {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(element);
  });
  return {
    div,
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

describe('Switch — Lane 4A 44px hit area (Section 4)', () => {
  it('renders a 44px hit area while the visual track stays 48x28', async () => {
    // Section 0 inventoried 88 /networks toggles + Devnet + Auto-lock
    // at 48x28 — under the 44px touch rule. The root is now the hit
    // area (h-11) and the inner span is the visual track (still
    // 48x28, same 26px thumb travel); -my-2 keeps the layout height
    // at 28px so the 87-row Networks list does not grow a row.
    const mounted = await mount(<Switch aria-label="Devnet" />);
    try {
      const root = mounted.div.querySelector('button[role="switch"]');
      expect(root).not.toBeNull();
      expect(root?.className).toContain('h-11');
      expect(root?.className).toContain('-my-2');
      expect(root?.className).toContain('group');
      const track = mounted.div.querySelector('[data-slot="switch-track"]');
      expect(track).not.toBeNull();
      expect(track?.className).toContain('h-7 w-12');
      expect(track?.className).toContain('group-data-[state=checked]:bg-coral-deep');
      const thumb = mounted.div.querySelector('[data-slot="switch-thumb"]');
      expect(thumb?.className).toContain('size-[26px]');
      expect(thumb?.className).toContain('data-[state=checked]:translate-x-5');
      // No bright-coral fill or ring anywhere on the control: the
      // checked track is deep coral (5.27:1), not bright (2.77:1).
      expect(mounted.div.innerHTML).not.toContain('ring-coral');
      expect(mounted.div.innerHTML).not.toContain('bg-coral ');
    } finally {
      await mounted.cleanup();
    }
  });

  it('toggles on click through the hit area', async () => {
    const onCheckedChange = vi.fn();
    const mounted = await mount(
      <Switch aria-label="Devnet" onCheckedChange={onCheckedChange} />,
    );
    try {
      const root = mounted.div.querySelector('button[role="switch"]');
      expect(root).not.toBeNull();
      await act(async () => {
        root?.dispatchEvent(new MouseEvent('click', { bubbles: true }));
      });
      expect(onCheckedChange).toHaveBeenCalledWith(true);
    } finally {
      await mounted.cleanup();
    }
  });
});
