import { NavLink } from "react-router";

import { filterTemplateGroups } from "../wallet/template";
import { anyBuyProviderUsable } from "../wallet/buy-providers";
import { BawaIcon, type BawaIconName } from "../ui/components/icons";

type NavItem = {
  to: string;
  label: string;
  icon: BawaIconName;
  end?: boolean;
};

type SidebarNavProps = {
  collapsed?: boolean;
  onToggleCollapse?: () => void;
  onPreloadRoute?: (to: string) => void;
  /**
   * Watch-only display programme: whether a vault exists. When false
   * the "Mnemonic backup" item is hidden — there is no phrase to back
   * up. Undefined (older callers, tests) renders the full list.
   */
  hasVault?: boolean;
};

type SidebarNavGroup = {
  heading: string;
  items: NavItem[];
};

// P1 (Lane S1): the former 15-link flat sidebar is grouped (14 links now) — Money / Wallets /
// Settings, no Welcome. The More menu is gone; its remaining items live
// under the header "Account 1 ›" → Wallets screen, and the grouped
// sidebar mirrors that split: Money holds the daily actions (Swap and
// Activity promoted out of More), Wallets holds account management,
// Settings holds Security, Networks and Mnemonic backup. Add wallet
// (Create + Import merged) lives on the Wallets screen itself, which
// already offers both. No route is deleted — only nav entries.
// Watch-only display programme (audit F12/F16): Track is linked from
// Money now (it used to live inside Transactions only), and Mnemonic
// backup is hidden when there is no vault (see the hasVault prop).
export const SIDEBAR_GROUPS: SidebarNavGroup[] = [
  {
    heading: "Money",
    items: [
      { to: "/", label: "Home", icon: "home", end: true },
      { to: "/assets", label: "Assets", icon: "coins" },
      { to: "/receive", label: "Receive", icon: "receive" },
      // Buy has its own route (Batch 3); the entry renders only
      // while a provider is configured, like the Home Buy tile.
      { to: "/buy", label: "Buy", icon: "arrow-down-left" },
      { to: "/send", label: "Send", icon: "send" },
      { to: "/swap", label: "Swap", icon: "swap" },
      { to: "/transactions", label: "Activity", icon: "activity" },
      { to: "/track", label: "Track", icon: "search" },
      // Repo-survey follow-through Lane 3: price alerts (owner-named
      // 24th UX point) live under Money — they are a daily money
      // action, not a setting. The mobile bottom nav stays 5 slots,
      // so phones reach alerts from the asset detail screen and the
      // Assets filter bar instead.
      { to: "/alerts", label: "Price alerts", icon: "bell" },
    ],
  },
  {
    heading: "Wallets",
    items: [
      { to: "/wallets", label: "Wallets", icon: "wallet" },
      { to: "/address-book", label: "Address book", icon: "book" },
    ],
  },
  {
    heading: "Settings",
    items: [
      { to: "/security", label: "Security", icon: "shield" },
      { to: "/networks", label: "Networks", icon: "network" },
      { to: "/mnemonic-backup", label: "Mnemonic backup", icon: "key" },
    ],
  },
  {
    // Lane H (second deep-audit programme): the Development Activity
    // Timeline is the project's own build log, not wallet activity —
    // it gets its own group so it can never be read as a second
    // "Activity" (transactions). It needs no vault and no feature
    // flag, so every template keeps it.
    heading: "Project",
    items: [
      { to: "/activity-timeline", label: "What's new", icon: "timeline" },
    ],
  },
];

/** Every sidebar destination, flat, in display order. */
export const SIDEBAR_LINKS: NavItem[] = SIDEBAR_GROUPS.flatMap(
  (group) => group.items,
);

export function SidebarNav({
  collapsed = false,
  onToggleCollapse = () => {},
  onPreloadRoute,
  hasVault,
}: SidebarNavProps) {
  const collapseLabel = collapsed ? "Expand sidebar" : "Collapse sidebar";
  // Watch-only display programme: with no vault there is no recovery
  // phrase, so "Mnemonic backup" has nothing to back up. The exported
  // SIDEBAR_GROUPS / SIDEBAR_LINKS stay the full list (tests pin them);
  // only the rendered groups drop the item.
  // Phase 8: the template drops its switched-off features the same way
  // (e.g. no Send/Swap in the receive-only merchant template). The
  // template filter runs first; the vault filter then applies on top.
  const templateGroups = filterTemplateGroups(SIDEBAR_GROUPS);
  const buyGroups = anyBuyProviderUsable()
    ? templateGroups
    : templateGroups.map((group) => ({
        ...group,
        items: group.items.filter((item) => item.to !== "/buy"),
      }));
  const visibleGroups =
    hasVault === false
      ? buyGroups.map((group) => ({
          ...group,
          items: group.items.filter((item) => item.to !== "/mnemonic-backup"),
        }))
      : buyGroups;

  return (
    // Width is owned by the shell in app.tsx (desktop:w-[224px] / desktop:w-[72px]);
    // this aside fills it exactly. A fixed width here drifted from the
    // shell — w-64 is 256px against the shell's 224px (w-20 is 80px
    // against 72px) — and overflowed the shell's sticky wrapper, whose
    // overflow-y-auto computes overflow-x to auto: a permanent
    // horizontal scrollbar on every desktop page.
    <aside className="flex h-full w-full shrink-0 flex-col border-r border-ink bg-paper text-ink">
      <div
        className={[
          // Deep-testing fixes (A-03): p-3, not p-4 — 8 px toward the
          // 69 px the last nav item needs to clear the pinned
          // Collapse button at 1280.
          "flex shrink-0 items-center p-3",
          collapsed ? "justify-center" : "",
        ].join(" ")}
      >
        <div
          aria-hidden="true"
          className="flex size-10 shrink-0 items-center justify-center rounded-flat-sm border border-ink bg-paper text-ink"
        >
          <BawaIcon name="wallet" className="size-6" />
        </div>
        {/* Brand wordmark (Lane 1): the desktop shell showed the name
            "Bawa" nowhere above the fold — the sidebar had a bare icon
            tile and the header only the account link. The wordmark
            renders only when expanded; collapsed stays icon-only, and
            it is a plain label, not a nav item (no route or order
            change — the 14 links below are untouched). */}
        {!collapsed && (
          <span className="ml-3 truncate font-display text-xl font-bold tracking-tight text-ink">
            Bawa
          </span>
        )}
      </div>

      <nav
        aria-label="Main navigation"
        className="min-h-0 flex-1 space-y-1 overflow-y-auto px-3 pb-4"
      >
        {visibleGroups.map((group, groupIndex) => (
          <div key={group.heading} role="group" aria-label={group.heading}>
            {!collapsed && (
              <p
                aria-hidden="true"
                // Deep-testing fixes (A-03): the group headings were
                // pt-4 — with 4 groups the heading space alone pushed
                // "Development activity" under the pinned Collapse
                // button at 1280. pt-1 (pt-0 on the first group)
                // recovers 52 px; the space-y-1 gap between groups
                // stays, so the groups still read apart.
                className={
                  groupIndex === 0
                    ? "px-3 pb-1 pt-0 text-sm font-bold text-ink/70"
                    : "px-3 pb-1 pt-1 text-sm font-bold text-ink/70"
                }
              >
                {group.heading}
              </p>
            )}
            {group.items.map((item) => (
              <NavLink
                key={item.to}
                to={item.to}
                end={item.end}
                title={collapsed ? item.label : undefined}
                onMouseEnter={() => onPreloadRoute?.(item.to)}
                onFocus={() => onPreloadRoute?.(item.to)}
                className={({ isActive }) =>
                  [
                    // UX-major Lane 2: py-3 (44 px row) — the old py-2
                    // rows were 36 px, below the DESIGN-SYSTEM §2.5
                    // touch rule for nav items.
                    // S4: relative — the active bar below positions
                    // against the item. The active item keeps its sun
                    // fill and gains the B2B left accent bar (3px
                    // ink, 10.28:1 on sun): the fill alone was the
                    // only mark, and a hovered item's sun fill read
                    // the same as the selected one (same defect as
                    // the chain-picker tabs, fixed there the same
                    // way — selected carries a mark hover does not).
                    "relative flex w-full items-center gap-3 rounded-flat px-3 py-3 text-sm font-semibold transition-colors",
                    collapsed ? "justify-center" : "",
                    isActive
                      ? "bg-sun font-semibold text-ink"
                      : "bg-paper text-ink hover:bg-sun",
                  ].join(" ")
                }
              >
                {({ isActive: itemActive }) => (
                  <>
                    {itemActive && (
                      <span
                        aria-hidden="true"
                        className="absolute inset-y-2 left-0 w-[3px] rounded-full bg-ink"
                      />
                    )}
                    <span aria-hidden="true" className="shrink-0 text-ink">
                      <BawaIcon name={item.icon} className="size-5" />
                    </span>

                    <span
                      className={
                        collapsed
                          ? "sr-only"
                          : "flex min-w-0 items-center gap-2"
                      }
                    >
                      {/* S13 (polish lane F1): the active item used to
                          carry a coral square before its label as well
                          as the yellow highlight — the square read as a
                          notification badge (it means unread/alert
                          everywhere else) and stole ~18px, clipping
                          "Mnemonic backup" at 224px. The yellow
                          highlight alone marks the active item now.
                          Detail+proportion programme: the label never
                          wraps — "Development activity" needs ~143px
                          against ~144px available and wrapped on
                          sub-pixel rounding. nowrap holds it on one
                          line; every other label is shorter, so no
                          item overflows. */}
                      <span className="min-w-0 whitespace-nowrap leading-snug">{item.label}</span>
                    </span>
                  </>
                )}
              </NavLink>
            ))}
          </div>
        ))}
      </nav>

      {/* Deep-testing fixes (A-03): p-2, not p-3 — 8 px toward the
          69 px the last nav item needs to clear the pinned Collapse
          button at 1280. */}
      <footer className="mt-auto shrink-0 border-t border-ink p-2">
        <button
          type="button"
          onClick={onToggleCollapse}
          aria-label={collapseLabel}
          aria-expanded={!collapsed}
          title={collapseLabel}
          className={[
            // Deep-testing fixes (A-03): py-2, not py-3 — 8 px toward
            // the 69 px the last nav item needs to clear this pinned
            // button at 1280. Desktop-only control (the sidebar is
            // hidden below desktop), so the 44 px touch rule for
            // phone targets does not bind here.
            "flex w-full items-center gap-3 rounded-flat bg-paper px-3 py-2 text-sm font-semibold text-ink transition-colors hover:bg-sun",
            collapsed ? "justify-center" : "",
          ].join(" ")}
        >
          <span aria-hidden="true" className="shrink-0 text-ink">
            <BawaIcon
              name={collapsed ? "expand" : "collapse"}
              className="size-5"
            />
          </span>
          <span className={collapsed ? "sr-only" : "truncate"}>
            {collapseLabel}
          </span>
        </button>
      </footer>
    </aside>
  );
}
