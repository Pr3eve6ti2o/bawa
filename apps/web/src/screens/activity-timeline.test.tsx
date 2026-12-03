// @vitest-environment jsdom
import { describe, expect, it } from "vitest";
import { createRoot } from "react-dom/client";
import { act } from "react-dom/test-utils";
import {
  ActivityTimelineScreen,
  deriveMilestones,
  formatDayLong,
  formatDayShort,
  timelineChartGeometry,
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
      expect(text).toContain("Development activity");
      expect(text).toContain("transaction activity lives under Activity");
      expect(text).toContain("Progress log");
      expect(text).toContain("Milestones");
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
      expect(text).toContain(
        `Generated ${formatDayLong(ACTIVITY_TIMELINE.generatedAt)} from commit ${ACTIVITY_TIMELINE.generatedFrom.slice(0, 7)}.`,
      );
      // 1B-F13: the snapshot's generation date is named, so a stale
      // bundled snapshot is not silent — it is the last day the data
      // covers (the generator runs against live history at build
      // time, and a wall-clock stamp would break --check).
      expect(text).toContain(
        `Snapshot ${formatDayLong(days[days.length - 1]?.date ?? "")} ·`,
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it("renders every chart axis label at 12px or larger (1B-F13)", async () => {
    const mounted = await mountScreen();
    try {
      const texts = [...mounted.div.querySelectorAll("svg text")];
      expect(texts.length).toBeGreaterThan(0);
      // React renders the JSX fontSize prop as the font-size
      // attribute in the DOM.
      for (const text of texts) {
        const size = Number(text.getAttribute("font-size"));
        expect(size).toBeGreaterThanOrEqual(12);
      }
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
      const rows = mounted.div.querySelectorAll(
        'section[aria-label="Progress log"] ol > li',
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
});

describe("development activity timeline helpers", () => {
  it("formats days in en-GB, independent of timezone", () => {
    expect(formatDayLong("2026-12-01")).toBe("1 December 2026");
    expect(formatDayLong("2026-10-05")).toBe("5 October 2026");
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
    expect(milestones[0]?.roles).toEqual(["First day in this log"]);
    expect(milestones[1]?.day.date).toBe("2026-11-17");
    expect(milestones[1]?.roles).toEqual(["Busiest day", "Biggest change"]);
    expect(milestones[2]?.day.date).toBe("2026-12-01");
    expect(milestones[2]?.roles).toEqual(["Latest day"]);
    expect(deriveMilestones([])).toEqual([]);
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
    expect(geometry.commitBars[1]?.height).toBe(56);
    expect(geometry.churnBars[0]?.height).toBe(0);
    expect(geometry.churnBars[1]?.height).toBe(56);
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
    expect(geometry.xTicks[0]?.label).toBe(
      geometry.xTicks[1]?.label,
    );
    expect(geometry.xTicks[0]?.date).toBe("2025-11-01");
    expect(geometry.xTicks[1]?.date).toBe("2026-11-01");
  });

  it("keeps every x tick label inside the chart on the real bundled data", () => {
    // A middle-anchored label on the last bar ran past the viewBox
    // edge ("1 Dec" rendered as "1 De"); ticks are clamped to the
    // plot, so the full short date stays visible at every width.
    // The last tick is the last bundled day, derived from the data —
    // never hardcoded: the data regenerates from git history on every
    // build (fix-audit-2 Lane E, prebuild defect), so the last day
    // moves whenever a commit lands on a new date.
    // 1B-F13: the clamp is half a 12px label (~16px) in a 40px axis
    // margin, not half a 9px one in 34px, so the bounds move from
    // 47/307 to 56/304.
    const days = ACTIVITY_TIMELINE.days;
    const geometry = timelineChartGeometry(days);
    expect(geometry.xTicks.length).toBeGreaterThan(0);
    for (const tick of geometry.xTicks) {
      expect(tick.x).toBeGreaterThanOrEqual(56);
      expect(tick.x).toBeLessThanOrEqual(304);
    }
    expect(geometry.xTicks[geometry.xTicks.length - 1]?.label).toBe(
      formatDayShort(days[days.length - 1]?.date ?? ""),
    );
  });
});
