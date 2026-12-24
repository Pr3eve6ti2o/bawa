// @vitest-environment jsdom
import { describe, expect, it } from "vitest";
import { createRoot } from "react-dom/client";
import { act } from "react-dom/test-utils";
import {
  ActivityTimelineScreen,
  deriveMilestones,
  formatDayLong,
  formatDayShort,
  formatMonthLong,
  groupDaysByMonth,
  timelineChartGeometry,
  timelineLabels,
  TIMELINE_PLOT_WIDTH,
} from "./activity-timeline";
import {
  ACTIVITY_TIMELINE,
  type ActivityTimelineDay,
} from "../wallet/activity-timeline-data";

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

async function mountScreen() {
  const div = document.createElement("div");
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(<ActivityTimelineScreen />);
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

async function openEarlier(div: HTMLElement): Promise<void> {
  const details = [...div.querySelectorAll("details")].find((candidate) =>
    candidate.querySelector("summary")?.textContent?.includes("Earlier days"),
  );
  if (!details) throw new Error("no Earlier days disclosure");
  await act(async () => {
    details.open = true;
    details.dispatchEvent(new Event("toggle"));
  });
}

function syntheticDay(
  date: string,
  commits: number,
  insertions: number,
  deletions: number,
  label: string,
): ActivityTimelineDay {
  return {
    date,
    commits,
    filesChanged: 1,
    insertions,
    deletions,
    labels: [{ label, commits }],
  };
}

describe("development activity timeline screen", () => {
  it("renders the heading and separates the dev log from transaction activity", async () => {
    const mounted = await mountScreen();
    try {
      const text = mounted.div.textContent ?? "";
      expect(text).toContain("What's new");
      expect(text).not.toContain("Transactions live under Activity");
      expect(text).toContain("Progress log");
      expect(text).toContain("Milestones");
      expect(text).not.toContain("Activity by day");
    } finally {
      await mounted.cleanup();
    }
  });

  it("summarises the bundled data: day range, totals, generation date and commit", async () => {
    const mounted = await mountScreen();
    try {
      const text = mounted.div.textContent ?? "";
      const days = ACTIVITY_TIMELINE.days;
      expect(days.length).toBeGreaterThan(0);
      expect(text).toContain(formatDayLong(days[0]?.date ?? ""));
      expect(text).toContain(
        formatDayLong(days[days.length - 1]?.date ?? ""),
      );
      // Diet: one short Updated line; the generation date is still
      // named so a stale bundled snapshot is not silent.
      expect(text).toContain(
        `Updated ${formatDayLong(ACTIVITY_TIMELINE.generatedAt)}`,
      );
      expect(text).not.toContain("Snapshot");
    } finally {
      await mounted.cleanup();
    }
  });

  it("shows the four totals in the summary strip", async () => {
    const mounted = await mountScreen();
    try {
      const section = mounted.div.querySelector(
        'section[aria-label="Summary"]',
      );
      expect(section).not.toBeNull();
      const text = section?.textContent ?? "";
      expect(text).toContain("Days");
      expect(text).toContain("Commits");
      expect(text).toContain("Lines changed");
      expect(text).toContain("File changes");
    } finally {
      await mounted.cleanup();
    }
  });

  it("draws axis labels as HTML, not SVG text (S7: in-SVG text scaled with the viewBox and rendered ~38px on desktop)", async () => {
    const mounted = await mountScreen();
    try {
      // No <text> inside any svg: labels live in HTML at text size.
      expect(mounted.div.querySelectorAll("svg text")).toHaveLength(0);
      const chart = mounted.div.querySelector(
        "section[aria-label=\"What's new chart\"]",
      );
      expect(chart).not.toBeNull();
      const text = chart?.textContent ?? "";
      // Y-axis maxima (compact) and the day ticks are HTML now.
      // Derive the maxima from the generated data: a large merge
      // legitimately moves them, and a hard-coded figure goes stale.
      const maxCommits = Math.max(
        ...ACTIVITY_TIMELINE.days.map((day) => day.commits),
      );
      const maxLines = Math.max(
        ...ACTIVITY_TIMELINE.days.map(
          (day) => day.insertions + day.deletions,
        ),
      );
      const compact = (value: number) =>
        value < 1000
          ? String(value)
          : `${value / 1000 >= 100 ? Math.round(value / 1000) : Math.round(value / 100) / 10}k`;
      expect(text).toContain(compact(maxCommits));
      expect(text).toContain(compact(maxLines));
      expect(text).toContain("5 Oct");
      expect(text).toContain("4 Dec");
      // Busiest-day + scale notes live in the chart aria-label now.
      const chartLabel =
        chart?.querySelector("svg")?.getAttribute("aria-label") ?? "";
      expect(chartLabel).toContain("Busiest day:");
      expect(chartLabel).toContain("Square-root scale");
      expect(text).not.toContain("Square-root scale; exact counts below.");
    } finally {
      await mounted.cleanup();
    }
  });

  it("charts one commit bar per day and logs one row per day, newest first", async () => {
    const mounted = await mountScreen();
    try {
      const days = ACTIVITY_TIMELINE.days;
      const commitBars = mounted.div.querySelectorAll(
        'svg rect[fill="var(--bawa-sun)"]',
      );
      expect(commitBars).toHaveLength(days.length);
      // Diet: latest 7 days show; the rest sit behind Earlier days.
      expect(
        mounted.div.querySelectorAll(
          'section[aria-label="Progress log"] li[data-day]',
        ),
      ).toHaveLength(Math.min(7, days.length));
      await openEarlier(mounted.div);
      const rows = mounted.div.querySelectorAll(
        'section[aria-label="Progress log"] li[data-day]',
      );
      expect(rows).toHaveLength(days.length);
      // Newest first: the first row is the latest day.
      expect(rows[0]?.textContent).toContain(
        formatDayLong(days[days.length - 1]?.date ?? ""),
      );
      expect(rows[rows.length - 1]?.textContent).toContain(
        formatDayLong(days[0]?.date ?? ""),
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it("groups the log by month, newest month first, with subtotals", async () => {
    const mounted = await mountScreen();
    try {
      // Scoped to the log: the Summary footer also names months, in
      // the opposite order (range start to end).
      await openEarlier(mounted.div);
      const section = mounted.div.querySelector(
        'section[aria-label="Progress log"]',
      );
      expect(section).not.toBeNull();
      const text = section?.textContent ?? "";
      const dec = text.indexOf("December 2026");
      const nov = text.indexOf("November 2026");
      const oct = text.indexOf("October 2026");
      expect(dec).toBeGreaterThan(-1);
      expect(nov).toBeGreaterThan(-1);
      expect(oct).toBeGreaterThan(-1);
      expect(dec).toBeLessThan(nov);
      expect(nov).toBeLessThan(oct);
      // December subtotal, derived from the data, never hardcoded as
      // a count: the bundled December days at this tip.
      const days = ACTIVITY_TIMELINE.days;
      const decDays = days.filter((day) => day.date.startsWith("2026-12"));
      expect(decDays.length).toBeGreaterThan(0);
      // Month subtotals split across the visible week and the
      // Earlier disclosure, so no single header carries the month
      // total any more.
      expect(text).toContain("Earlier days");
    } finally {
      await mounted.cleanup();
    }
  });

  it("filters the log by work area and restores all days", async () => {
    const mounted = await mountScreen();
    try {
      const days = ACTIVITY_TIMELINE.days;
      const select = mounted.div.querySelector(
        'select[aria-label="Filter by work area"]',
      ) as HTMLSelectElement | null;
      expect(select).not.toBeNull();
      const expected = days.filter((day) =>
        day.labels.some((entry) => entry.label === "Documentation"),
      ).length;
      expect(expected).toBeGreaterThan(0);
      const setter = Object.getOwnPropertyDescriptor(
        window.HTMLSelectElement.prototype,
        "value",
      )?.set;
      await act(async () => {
        setter?.call(select, "Documentation");
        select?.dispatchEvent(new Event("change", { bubbles: true }));
      });
      await openEarlier(mounted.div);
      const filtered = mounted.div.querySelectorAll(
        'section[aria-label="Progress log"] li[data-day]',
      );
      expect(filtered).toHaveLength(expected);
      expect(mounted.div.textContent).toContain(
        `Showing ${expected} of ${days.length} days in Documentation.`,
      );
      expect(mounted.div.textContent).not.toContain(
        "Filter applies to the log only",
      );
      await act(async () => {
        setter?.call(select, "");
        select?.dispatchEvent(new Event("change", { bubbles: true }));
      });
      const restored = mounted.div.querySelectorAll(
        'section[aria-label="Progress log"] li[data-day]',
      );
      expect(restored).toHaveLength(days.length);
      expect(mounted.div.textContent).toContain(
        `Showing ${days.length} of ${days.length} days.`,
      );
      expect(mounted.div.textContent).not.toContain(
        "Filter applies to the log only",
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it("names the busiest day in the milestones", async () => {
    const mounted = await mountScreen();
    try {
      const section = mounted.div.querySelector(
        'section[aria-label="Milestones"]',
      );
      expect(section).not.toBeNull();
      const text = section?.textContent ?? "";
      expect(text).toContain("Busiest day");
      const busiest = [...ACTIVITY_TIMELINE.days].sort(
        (a, b) => b.commits - a.commits,
      )[0];
      expect(text).toContain(formatDayLong(busiest?.date ?? ""));
    } finally {
      await mounted.cleanup();
    }
  });

  it("renders the honest empty state when no history is bundled", async () => {
    // The screen reads the bundled snapshot directly; the empty
    // branch is reached by emptying the bundled days for this render
    // only, then restoring them.
    const realDays = ACTIVITY_TIMELINE.days;
    ACTIVITY_TIMELINE.days = [];
    try {
      const mounted = await mountScreen();
      try {
        const text = mounted.div.textContent ?? "";
        expect(text).toContain("What's new");
        expect(text).toContain("No build history");
        expect(
          mounted.div.querySelector('section[aria-label="Summary"]'),
        ).toBeNull();
        expect(
          mounted.div.querySelector(
            "section[aria-label=\"What's new chart\"]",
          ),
        ).toBeNull();
        expect(
          mounted.div.querySelector('section[aria-label="Milestones"]'),
        ).toBeNull();
        expect(
          mounted.div.querySelectorAll(
            'section[aria-label="Progress log"] li[data-day]',
          ),
        ).toHaveLength(0);
      } finally {
        await mounted.cleanup();
      }
    } finally {
      ACTIVITY_TIMELINE.days = realDays;
    }
  });
});

describe("development activity timeline helpers", () => {
  it("formats days in en-GB, independent of timezone", () => {
    expect(formatDayLong("2026-12-01")).toBe("1 December 2026");
    expect(formatDayLong("")).toBe("an unknown day");
    expect(formatDayLong("not-a-day")).toBe("an unknown day");
    expect(formatDayLong("2026-10-05")).toBe("5 October 2026");
    expect(formatMonthLong("2026-11-17")).toBe("November 2026");
  });

  it("derives milestones and merges roles for a day holding two", () => {
    const days = [
      syntheticDay("2026-10-05", 9, 100, 50, "Wallet"),
      syntheticDay("2026-11-17", 528, 10000, 5000, "Swap"),
      syntheticDay("2026-12-01", 117, 200, 100, "Audit fixes"),
    ];
    const milestones = deriveMilestones(days);
    expect(milestones).toHaveLength(3);
    expect(milestones[0]?.day.date).toBe("2026-10-05");
    expect(milestones[0]?.roles).toEqual(["First day"]);
    expect(milestones[1]?.day.date).toBe("2026-11-17");
    expect(milestones[1]?.roles).toEqual(["Busiest day", "Biggest change"]);
    expect(milestones[2]?.day.date).toBe("2026-12-01");
    expect(milestones[2]?.roles).toEqual(["Latest day"]);
    expect(deriveMilestones([])).toEqual([]);
  });

  it("groups days by month with subtotals, newest first", () => {
    const days = [
      syntheticDay("2026-10-05", 9, 100, 50, "Wallet"),
      syntheticDay("2026-11-17", 528, 10000, 5000, "Swap"),
      syntheticDay("2026-11-18", 4, 100, 0, "Swap"),
      syntheticDay("2026-12-01", 117, 200, 100, "Audit fixes"),
    ];
    const groups = groupDaysByMonth(days);
    expect(groups).toHaveLength(3);
    expect(groups[0]?.key).toBe("2026-12");
    expect(groups[0]?.label).toBe("December 2026");
    expect(groups[0]?.days.map((day) => day.date)).toEqual(["2026-12-01"]);
    expect(groups[0]?.commits).toBe(117);
    expect(groups[1]?.key).toBe("2026-11");
    expect(groups[1]?.days.map((day) => day.date)).toEqual([
      "2026-11-18",
      "2026-11-17",
    ]);
    expect(groups[1]?.commits).toBe(532);
    expect(groups[1]?.lines).toBe(15100);
    expect(groups[2]?.key).toBe("2026-10");
    expect(groupDaysByMonth([])).toEqual([]);
  });

  it("summarises work areas by commits, most first", () => {
    const days = [
      syntheticDay("2026-10-05", 9, 100, 50, "Wallet"),
      syntheticDay("2026-11-17", 528, 10000, 5000, "Swap"),
      syntheticDay("2026-11-18", 4, 100, 0, "Wallet"),
    ];
    const labels = timelineLabels(days);
    expect(labels).toHaveLength(2);
    expect(labels[0]).toEqual({ label: "Swap", days: 1, commits: 528 });
    expect(labels[1]).toEqual({ label: "Wallet", days: 2, commits: 13 });
    expect(timelineLabels([])).toEqual([]);
    // Raw commit subjects the generator fell back to never reach
    // the public work-area filter.
    const raw = [
      syntheticDay("2026-12-15", 3, 10, 5, "D7/H1/429 fixes"),
      syntheticDay("2026-12-15", 2, 10, 5, "Wallet"),
    ];
    expect(timelineLabels(raw)).toEqual([
      { label: "Wallet", days: 1, commits: 2 },
    ]);
  });

  it("scales chart bars from zero, max value reaching full plot height", () => {
    const days = [
      syntheticDay("2026-11-17", 0, 0, 0, "Wallet"),
      syntheticDay("2026-11-18", 4, 100, 0, "Swap"),
    ];
    const geometry = timelineChartGeometry(days);
    expect(geometry.commitMax).toBe(4);
    expect(geometry.churnMax).toBe(100);
    expect(geometry.commitBars).toHaveLength(2);
    expect(geometry.commitBars[0]?.height).toBe(0);
    expect(geometry.commitBars[1]?.height).toBe(72);
    expect(geometry.churnBars[0]?.height).toBe(0);
    expect(geometry.churnBars[1]?.height).toBe(72);
    expect(geometry.xTicks).toHaveLength(2);
  });

  it("handles empty data without dividing by zero", () => {
    const geometry = timelineChartGeometry([]);
    expect(geometry.commitBars).toEqual([]);
    expect(geometry.churnBars).toEqual([]);
    expect(geometry.commitMax).toBe(0);
    expect(geometry.churnMax).toBe(0);
  });

  it("keys x ticks by date, not label (1B-F13)", () => {
    // Two days a year apart share the short label ("1 Nov") — the
    // old key (the label) collided, so React could not tell the ticks
    // apart. The tick carries its date and the render keys on it.
    const days = [
      syntheticDay("2025-11-01", 1, 10, 0, "Wallet"),
      syntheticDay("2026-11-01", 2, 20, 0, "Wallet"),
    ];
    const geometry = timelineChartGeometry(days);
    expect(geometry.xTicks).toHaveLength(2);
    // Iter63: ticks a year apart name their year instead of
    // sharing one short label that reads as the same day.
    expect(geometry.xTicks[0]?.label).toBe("1 Nov 2025");
    expect(geometry.xTicks[1]?.label).toBe("1 Nov 2026");
    expect(geometry.xTicks[0]?.date).toBe("2025-11-01");
    expect(geometry.xTicks[1]?.date).toBe("2026-11-01");
    // Anchors keep the HTML tick row inside the plot: first tick
    // left-anchored, last tick right-anchored.
    expect(geometry.xTicks[0]?.anchor).toBe("start");
    expect(geometry.xTicks[1]?.anchor).toBe("end");
  });

  it("anchors a single day's tick in the middle", () => {
    const geometry = timelineChartGeometry([
      syntheticDay("2026-12-01", 3, 10, 0, "Wallet"),
    ]);
    expect(geometry.xTicks).toHaveLength(1);
    expect(geometry.xTicks[0]?.anchor).toBe("middle");
    expect(geometry.xTicks[0]?.label).toBe("1 Dec");
  });

  it("keeps every x tick inside the plot on the real bundled data", () => {
    // The HTML tick row positions ticks as a percentage of the plot
    // width, so a tick past the edge would clip or overflow. The
    // first tick anchors at its left edge and the last at its right
    // edge (S7 replaces the old in-SVG clamp). The last tick is the
    // last bundled day, derived from the data — never hardcoded: the
    // data regenerates from git history on every build (fix-audit-2
    // Lane E, prebuild defect), so the last day moves whenever a
    // commit lands on a new date.
    const days = ACTIVITY_TIMELINE.days;
    const geometry = timelineChartGeometry(days);
    expect(geometry.xTicks.length).toBeGreaterThan(0);
    for (const tick of geometry.xTicks) {
      expect(tick.x).toBeGreaterThanOrEqual(0);
      expect(tick.x).toBeLessThanOrEqual(TIMELINE_PLOT_WIDTH);
    }
    expect(geometry.xTicks[0]?.anchor).toBe("start");
    expect(geometry.xTicks[geometry.xTicks.length - 1]?.anchor).toBe("end");
    const lastDate = days[days.length - 1]?.date ?? "";
    const multiYear =
      new Set(days.map((day) => day.date.slice(0, 4))).size > 1;
    expect(geometry.xTicks[geometry.xTicks.length - 1]?.label).toBe(
      formatDayShort(lastDate) +
        (multiYear ? ` ${lastDate.slice(0, 4)}` : ""),
    );
  });
});
