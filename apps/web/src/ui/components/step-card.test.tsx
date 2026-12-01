// @vitest-environment jsdom
// DA-132: step state is conveyed to assistive tech, not only visually.
import { describe, expect, it } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';

import { StepCard } from './step-card';

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

async function mount(state: 'pending' | 'active' | 'completed') {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previous = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(
      <StepCard icon={<span>i</span>} label="Back up the phrase" state={state} />,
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

describe('StepCard (DA-132)', () => {
  it('marks the active step with aria-current=step and says so', async () => {
    const mounted = await mount('active');
    try {
      const card = mounted.div.querySelector('[data-slot="step-card"]');
      expect(card?.getAttribute('aria-current')).toBe('step');
      expect(card?.textContent).toContain('(current step)');
    } finally {
      await mounted.cleanup();
    }
  });

  it('announces completed and pending states as text', async () => {
    const done = await mount('completed');
    try {
      expect(done.div.textContent).toContain('(completed)');
      expect(
        done.div.querySelector('[data-slot="step-card"]')?.getAttribute('aria-current'),
      ).toBeNull();
    } finally {
      await done.cleanup();
    }
    const pending = await mount('pending');
    try {
      expect(pending.div.textContent).toContain('(not started)');
    } finally {
      await pending.cleanup();
    }
  });
});
