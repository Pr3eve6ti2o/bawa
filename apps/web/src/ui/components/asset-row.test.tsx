// @vitest-environment jsdom
// DA-133: the verified mark's state is announced by its visible text
// (no dead aria-label on a role-less element), and symbol/subline
// truncate instead of running unbounded.
import { describe, expect, it } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';

import { AssetRow } from './asset-row';

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

async function mount(props: {
  symbol: string;
  verified?: boolean;
  subline?: string;
}) {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previous = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(
      <AssetRow
        avatar={<span>AV</span>}
        symbol={props.symbol}
        amount="100"
        verified={props.verified}
        subline={props.subline}
      />,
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

describe('AssetRow (DA-133)', () => {
  it('carries no aria-label on a role-less element; the visible text announces verification', async () => {
    const mounted = await mount({ symbol: 'USDC', verified: true });
    try {
      const labelled = [...mounted.div.querySelectorAll('[aria-label]')];
      expect(labelled).toHaveLength(0);
      expect(mounted.div.textContent).toContain('Verified');
    } finally {
      await mounted.cleanup();
    }
    const unverified = await mount({ symbol: 'SCAM', verified: false });
    try {
      expect(
        [...unverified.div.querySelectorAll('[aria-label]')],
      ).toHaveLength(0);
      expect(unverified.div.textContent).toContain('Unverified');
    } finally {
      await unverified.cleanup();
    }
  });

  it('truncates a long symbol and subline instead of letting them run unbounded', async () => {
    const mounted = await mount({
      symbol: 'VERYLONGSYMBOLTHATSHOULDNOTBREAKTHELAYOUT',
      subline: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
    });
    try {
      const row = mounted.div.querySelector('[data-slot="asset-row"]');
      expect(row).not.toBeNull();
      const truncating = [...mounted.div.querySelectorAll('.truncate')];
      expect(truncating.length).toBeGreaterThanOrEqual(2);
      expect(mounted.div.textContent).toContain(
        'VERYLONGSYMBOLTHATSHOULDNOTBREAKTHELAYOUT',
      );
    } finally {
      await mounted.cleanup();
    }
  });
});
