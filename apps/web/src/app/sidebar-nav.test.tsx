// @vitest-environment jsdom
import { describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { MemoryRouter } from 'react-router';
import { SIDEBAR_GROUPS, SIDEBAR_LINKS, SidebarNav } from './sidebar-nav';
import {
  filterTemplateGroups,
  filterTemplateItems,
} from '../wallet/template';

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

async function mountNav(
  props: {
    collapsed?: boolean;
    onToggleCollapse?: () => void;
    hasVault?: boolean;
  },
  path = '/',
) {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(
      <MemoryRouter initialEntries={[path]}>
        <SidebarNav {...props} />
      </MemoryRouter>,
    );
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

async function click(button: Element): Promise<void> {
  await act(async () => {
    button.dispatchEvent(new MouseEvent('click', { bubbles: true }));
  });
}

describe('sidebar nav — collapse toggle (Lane A)', () => {
  it('lists every destination expanded, with a collapse button', async () => {
    // Phase 11, Lane F: the rendered nav lists the destinations this
    // build's template enables — the exported full list stays pinned
    // by the grouping test below; only the render is filtered.
    // Buy renders only while a provider is configured (none here).
    const expected = filterTemplateItems(SIDEBAR_LINKS).filter(
      (item) => item.to !== '/buy',
    );
    const mounted = await mountNav({});
    try {
      const text = mounted.div.textContent ?? '';
      for (const { label } of expected) {
        expect(text).toContain(label);
      }
      expect(mounted.div.querySelectorAll('nav a')).toHaveLength(
        expected.length,
      );
      const toggle = mounted.div.querySelector(
        'button[aria-label="Collapse sidebar"]',
      );
      expect(toggle).not.toBeNull();
      expect(toggle?.textContent).toContain('Collapse');
    } finally {
      await mounted.cleanup();
    }
  });

  it('collapses to an icon rail: labels sr-only, toggle offers expansion', async () => {
    const mounted = await mountNav({ collapsed: true });
    try {
      // Labels stay in the DOM for screen readers, visually hidden.
      const homeLabel = mounted.div.querySelector(
        'a[href="/"] span.sr-only',
      );
      expect(homeLabel).not.toBeNull();
      expect(homeLabel?.textContent).toBe('Home');
      const toggle = mounted.div.querySelector(
        'button[aria-label="Expand sidebar"]',
      );
      expect(toggle).not.toBeNull();
      expect(toggle?.getAttribute('aria-expanded')).toBe('false');
    } finally {
      await mounted.cleanup();
    }
  });

  it('fills its shell width instead of setting its own (no sidebar overflow)', async () => {
    // The shell in app.tsx owns the sidebar width (224px expanded,
    // 72px collapsed). A fixed w-64 (256px) / w-20 (80px) here
    // overflowed the shell's sticky wrapper and produced a horizontal
    // scrollbar on every desktop page.
    const mounted = await mountNav({});
    try {
      const aside = mounted.div.querySelector('aside');
      expect(aside?.className).toContain('w-full');
      expect(aside?.className).not.toContain('w-64');
      expect(aside?.className).not.toContain('w-20');
    } finally {
      await mounted.cleanup();
    }
  });

  it('calls onToggleCollapse when the toggle is clicked', async () => {
    const onToggleCollapse = vi.fn();
    const mounted = await mountNav({ onToggleCollapse });
    try {
      const toggle = mounted.div.querySelector(
        'button[aria-label="Collapse sidebar"]',
      );
      expect(toggle).not.toBeNull();
      await click(toggle as Element);
      expect(onToggleCollapse).toHaveBeenCalledTimes(1);
    } finally {
      await mounted.cleanup();
    }
  });

  it('groups the destinations — Money, Wallets, Settings, Project — with no Welcome, no Create', () => {
    // P1 (Lane S1): the 15-link flat sidebar is grouped; the More
    // menu is gone, so Swap and Activity (Transactions, renamed)
    // move into Money, and Create/Import live on the Wallets screen
    // as one Add wallet. Watch-only display programme (audit F12):
    // Track is linked from Money now (it used to live inside
    // Transactions only). Repo-survey follow-through Lane 3: Price
    // alerts join Money (13 links). Lane H (second deep-audit
    // programme): Development activity joins as its own Project
    // group (14 links) — the dev log, never a second Activity.
    expect(SIDEBAR_GROUPS.map(({ heading }) => heading)).toEqual([
      'Money',
      'Wallets',
      'Settings',
      'Project',
    ]);
    expect(SIDEBAR_LINKS.map(({ to }) => to)).toEqual([
      '/',
      '/assets',
      '/receive',
      '/buy',
      '/send',
      '/swap',
      '/transactions',
      '/track',
      '/alerts',
      '/wallets',
      '/address-book',
      '/security',
      '/networks',
      '/mnemonic-backup',
      '/activity-timeline',
    ]);
    const labels = SIDEBAR_LINKS.map(({ label }) => label);
    expect(labels).toContain('Activity');
    expect(labels).toContain("What's new");
    expect(labels).toContain('Track');
    expect(labels).toContain('In-app price alerts');
    expect(labels).not.toContain('Welcome');
    expect(labels).not.toContain('Track a transaction');
    expect(labels).not.toContain('Create wallet');
    expect(labels).not.toContain('Import wallet');
  });

  it('hides Recovery phrase when there is no vault', async () => {
    // Watch-only display programme (audit F16): with no vault there
    // is no recovery phrase, so the backup item has nothing to back
    // up. The exported link list stays the full list (pinned above);
    // only the rendered nav drops the item.
    const mounted = await mountNav({ hasVault: false });
    try {
      const link = mounted.div.querySelector('a[href="/mnemonic-backup"]');
      expect(link).toBeNull();
      expect(mounted.div.querySelector('a[href="/track"]')).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('keeps group headings as aria groups only, not visible text (diet)', async () => {
    // Phase 11, Lane F: only the groups this build's template leaves
    // non-empty render — under a narrowed template the Wallets group
    // (every item gated off) drops entirely, heading and all.
    const expected = filterTemplateGroups(SIDEBAR_GROUPS).map(
      ({ heading }) => heading,
    );
    const mounted = await mountNav({});
    try {
      const text = mounted.div.textContent ?? '';
      for (const { heading } of SIDEBAR_GROUPS) {
        // Diet: headings are not visible words; the group survives
        // as role=group with the heading as its aria-label.
        // 'Wallets' is also a nav item label, so it stays as text.
        if (heading !== 'Wallets') expect(text).not.toContain(heading);
        const group = mounted.div.querySelector(
          `[role="group"][aria-label="${heading}"]`,
        );
        if (expected.includes(heading)) {
          expect(group).not.toBeNull();
        } else {
          expect(group).toBeNull();
        }
      }
    } finally {
      await mounted.cleanup();
    }
  });

  it('lets long active labels wrap instead of truncating them', async () => {
    // P3 (updated polish lane F1, S13): the active item used to add a
    // coral square (~18px) beside the label, so at 224px "Mnemonic
    // backup" clipped to "Mnemonic back…". The square is gone now —
    // the yellow highlight alone marks the active item — and the label
    // still wraps to two lines instead of truncating.
    const mounted = await mountNav({}, '/mnemonic-backup');
    try {
      const link = mounted.div.querySelector('a[href="/mnemonic-backup"]');
      expect(link).not.toBeNull();
      expect(link?.textContent).toContain('Recovery phrase');
      expect(link?.querySelector('.truncate')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('marks the active item with an ink left bar as well as the sun fill (S4)', async () => {
    // The sun fill alone was the only active mark, and a hovered
    // item's sun fill read the same — the B2B pattern wants a left
    // accent bar too (3px ink, 10.28:1 on sun).
    const mounted = await mountNav({}, '/assets');
    try {
      const active = mounted.div.querySelector('a[href="/assets"]');
      expect(active).not.toBeNull();
      expect(active?.className).toContain('bg-sun');
      const bar = active?.querySelector('span.bg-ink');
      expect(bar).not.toBeNull();
      expect(bar?.className).toContain('w-[3px]');
      const inactive = mounted.div.querySelector('a[href="/"]');
      expect(inactive?.querySelector('span.bg-ink')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the Buy entry only when a provider is configured', async () => {
    const unconfigured = await mountNav({});
    try {
      expect(unconfigured.div.querySelector('a[href="/buy"]')).toBeNull();
    } finally {
      await unconfigured.cleanup();
    }
    vi.stubEnv('VITE_RAMP_HOST_API_KEY', 'dummy-ramp-key');
    const configured = await mountNav({});
    try {
      expect(configured.div.querySelector('a[href="/buy"]')).not.toBeNull();
    } finally {
      vi.unstubAllEnvs();
      await configured.cleanup();
    }
  });
});
