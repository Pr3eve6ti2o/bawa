import { useMemo, useState } from "react";
import { EmptyState, PageHeader } from "../ui/components/patterns";
import {
  ACTIVITY_TIMELINE,
  type ActivityTimelineDay,
} from "../wallet/activity-timeline-data";

/**
 * Development Activity Timeline (Lane H, second deep-audit programme,
 * redesigned S7, UI/UX REDO 2): the build log for this wallet — what
 * changed, day by day — generated from the project's git history at
 * build time (see scripts/generate-activity-timeline.mjs). This is the
 * development log, not transaction activity: it needs no vault, no
 * network and no account, and it renders the same locked, unlocked or
 * with no wallet at all. The data is a bundled snapshot, so the screen
 * never reads .git at runtime — there is no loading state and no fetch
 * error state to design: the only states are the populated log, the
 * honest empty state (no history bundled) and the filtered-empty
 * state (no day carries the chosen work area).
 *
 * Layout (S7): a summary strip of the totals, a chart that answers
 * "when did the work land, and how big was it?", milestones on a
 * vertical rail, and the day-by-day log grouped by month with a
 * work-area filter. The log rows are full-width hairline rows (the
 * dashboard Recent activity pattern), not one card per day.
 *
 * Chart style follows the price chart (screens/price-chart.tsx):
 * lightweight inline SVG, no new dependency, ink on paper with sun
 * for the commit bars. The SVG draws bars only — axis labels are
 * HTML beside and below the plots. The old in-SVG text scaled with
 * the 320-unit viewBox stretched full-width and rendered at ~38 px
 * on desktop while the test only checked the font-size attribute
 * (1B-F13's blind spot); HTML labels render at text size at every
 * width. Both bar plots start at zero (data-analyst skill: y-axis at
 * zero for bars) and use a square-root height scale, disclosed in the
 * caption — commit and line counts span 1 to 528 and 14 to 77,694, so
 * a linear scale would render every quiet day invisible. Exact counts
 * live in the log below the chart, so the chart shows the shape and
 * the list shows the numbers.
 */

// Plot geometry only: the y-axis labels and day ticks are HTML, so the
// viewBox carries no text and no axis margin.
export const TIMELINE_PLOT_WIDTH = 600;
const PLOT_HEIGHT = 72;

const longDate = new Intl.DateTimeFormat("en-GB", {
  day: "numeric",
  month: "long",
  year: "numeric",
});
const shortDate = new Intl.DateTimeFormat("en-GB", {
  day: "numeric",
  month: "short",
});
const longMonth = new Intl.DateTimeFormat("en-GB", {
  month: "long",
  year: "numeric",
});

// Noon local time: a date-only value parsed at midnight UTC would
// shift to the previous day west of Greenwich.
function parseDay(date: string): Date {
  return new Date(`${date}T12:00:00`);
}

// Iter61: an invalid or empty day (callers pass "" as a
// fallback) made Intl throw RangeError and took the
// screen down; an unknown day names itself instead.
function formatDayWith(
  formatter: Intl.DateTimeFormat,
  date: string,
  unknown: string,
): string {
  const parsed = parseDay(date);
  return Number.isNaN(parsed.getTime()) ? unknown : formatter.format(parsed);
}

export function formatDayLong(date: string): string {
  return formatDayWith(longDate, date, "an unknown day");
}

export function formatDayShort(date: string): string {
  return formatDayWith(shortDate, date, "unknown");
}

export function formatMonthLong(date: string): string {
  return formatDayWith(longMonth, date, "an unknown month");
}

function formatCount(value: number): string {
  // Iter61: a count is a non-negative whole number; a
  // malformed figure read "NaN", "-1" or "1.5" commits.
  const count = Number.isFinite(value) ? Math.max(0, Math.floor(value)) : 0;
  return count.toLocaleString("en-GB");
}

// Axis labels only: compact, so "77,658" fits the 40 px HTML axis
// column at text size. Exact counts are in the log below.
function formatCompact(value: number): string {
  // Iter61: a negative or fractional axis count passed
  // through raw ("-5", "1.5"); a count is whole and
  // non-negative, as formatCount already names it.
  const count = Number.isFinite(value) ? Math.max(0, Math.floor(value)) : 0;
  if (count < 1000) return String(count);
  // Iter59: a million read "1000k"; promote to millions once
  // the rounded thousands reach 1000. Iter61: the same at
  // the next unit — a billion read "1000M" — and a scaled
  // figure past four digits groups.
  const units: ReadonlyArray<readonly [number, string]> = [
    [1_000_000_000, "B"],
    [1_000_000, "M"],
    [1000, "k"],
  ];
  for (let index = 0; index < units.length; index += 1) {
    const [threshold, suffix] = units[index] as readonly [number, string];
    if (count < threshold) continue;
    const scaled = count / threshold;
    const rounded =
      scaled >= 100 ? Math.round(scaled) : Math.round(scaled * 10) / 10;
    if (rounded >= 1000 && index > 0) {
      const [higher, higherSuffix] = units[index - 1] as readonly [
        number,
        string,
      ];
      const promoted = Math.round((count / higher) * 10) / 10;
      return `${promoted.toLocaleString("en-GB")}${higherSuffix}`;
    }
    return `${rounded.toLocaleString("en-GB")}${suffix}`;
  }
  return String(count);
}

export type TimelineMilestone = {
  day: ActivityTimelineDay;
  roles: string[];
};

/**
 * Milestones, derived from the data (nothing extra is stored): the
 * first day in the log, the busiest day (most commits), the biggest
 * change (most lines changed) and the latest day. A day holding two
 * roles is listed once with both.
 */
export function deriveMilestones(days: ActivityTimelineDay[]): TimelineMilestone[] {
  if (days.length === 0) return [];
  const first = days[0];
  if (first === undefined) return [];
  const last = days[days.length - 1];
  let busiest = first;
  let biggest = first;
  for (const day of days) {
    if (day.commits > busiest.commits) busiest = day;
    if (day.insertions + day.deletions > biggest.insertions + biggest.deletions) {
      biggest = day;
    }
  }
  const byDate = new Map<string, TimelineMilestone>();
  const add = (day: ActivityTimelineDay | undefined, role: string) => {
    if (day === undefined) return;
    const existing = byDate.get(day.date);
    if (existing === undefined) {
      byDate.set(day.date, { day, roles: [role] });
    } else if (!existing.roles.includes(role)) {
      existing.roles.push(role);
    }
  };
  add(first, "First day");
  add(busiest, "Busiest day");
  add(biggest, "Biggest change");
  add(last, "Latest day");
  return [...byDate.values()];
}

export type TimelineMonthGroup = {
  key: string;
  label: string;
  days: ActivityTimelineDay[];
  commits: number;
  lines: number;
  filesChanged: number;
};

/**
 * Groups days by calendar month, newest month first, days newest
 * first inside each group. The input is the bundled order (oldest
 * first); each group carries its own subtotals for the heading.
 */
export function groupDaysByMonth(
  days: ActivityTimelineDay[],
): TimelineMonthGroup[] {
  const groups: TimelineMonthGroup[] = [];
  for (const day of [...days].reverse()) {
    const key = day.date.slice(0, 7);
    const last = groups[groups.length - 1];
    if (last !== undefined && last.key === key) {
      last.days.push(day);
      last.commits += day.commits;
      last.lines += day.insertions + day.deletions;
      last.filesChanged += day.filesChanged;
    } else {
      groups.push({
        key,
        label: formatMonthLong(day.date),
        days: [day],
        commits: day.commits,
        lines: day.insertions + day.deletions,
        filesChanged: day.filesChanged,
      });
    }
  }
  return groups;
}

export type TimelineLabelSummary = {
  label: string;
  days: number;
  commits: number;
};

/**
 * Named work areas the generator assigns. Anything else in the data
 * is a raw commit subject the generator fell back to (internal
 * shorthand, phase names, loop names) and must not reach the public
 * filter list.
 */
const NAMED_WORK_AREAS = new Set([
  'Documentation',
  'Security',
  'Tests',
  'Token verification',
  'Android app',
  'Interface polish',
  'QR cards',
  'Send',
  'Prices',
  'Merge',
  'History',
  'Audit fixes',
  'Chain support',
  'Wallet',
  'Watch-only wallets',
  'Captcha guides',
  'Swap',
  'WalletConnect',
]);

/**
 * Work areas for the log filter: the named areas in the data, with
 * how many days carry each and how many commits it covers, most
 * commits first (ties broken by label, en-GB).
 */
export function timelineLabels(
  days: ActivityTimelineDay[],
): TimelineLabelSummary[] {
  const byLabel = new Map<string, TimelineLabelSummary>();
  for (const day of days) {
    for (const entry of day.labels) {
      if (!NAMED_WORK_AREAS.has(entry.label)) continue;
      const existing = byLabel.get(entry.label);
      if (existing === undefined) {
        byLabel.set(entry.label, {
          label: entry.label,
          days: 1,
          commits: entry.commits,
        });
      } else {
        existing.days += 1;
        existing.commits += entry.commits;
      }
    }
  }
  return [...byLabel.values()].sort(
    (a, b) =>
      b.commits - a.commits || a.label.localeCompare(b.label, "en-GB"),
  );
}

type ChartBar = {
  x: number;
  y: number;
  width: number;
  height: number;
};

export type TimelineTickAnchor = "start" | "middle" | "end";

export type TimelineChartGeometry = {
  commitBars: ChartBar[];
  churnBars: ChartBar[];
  commitMax: number;
  churnMax: number;
  xTicks: {
    x: number;
    label: string;
    date: string;
    anchor: TimelineTickAnchor;
  }[];
};

export function timelineChartGeometry(
  days: ActivityTimelineDay[],
): TimelineChartGeometry {
  const commitMax = days.reduce((max, day) => Math.max(max, day.commits), 0);
  const churnMax = days.reduce(
    (max, day) => Math.max(max, day.insertions + day.deletions),
    0,
  );
  const slot = days.length === 0 ? 0 : TIMELINE_PLOT_WIDTH / days.length;
  const barWidth = Math.max(3, slot * 0.62);
  const bar = (
    index: number,
    value: number,
    max: number,
  ): ChartBar => {
    const ratio = max === 0 ? 0 : Math.sqrt(value) / Math.sqrt(max);
    const barHeight = Math.round(ratio * PLOT_HEIGHT * 10) / 10;
    return {
      x: Math.round((slot * index + (slot - barWidth) / 2) * 10) / 10,
      y: Math.round((PLOT_HEIGHT - barHeight) * 10) / 10,
      width: Math.round(barWidth * 10) / 10,
      height: barHeight,
    };
  };
  // Up to four x ticks, evenly spaced, first and last included. The
  // ticks are positioned by the HTML tick row as a percentage of the
  // plot width, so no clamping is needed: the first tick anchors at
  // its left edge and the last at its right edge, and the middle
  // ticks centre on their bars. A single day anchors in the middle.
  // The tick carries its date, so the render keys on the date — two
  // days a year apart share the short label ("1 Nov") and a label key
  // would collide (1B-F13). Iter63: that shared label also read as
  // the same day on the axis; when the span crosses a year each
  // tick names its year, and a single-year span stays short.
  const tickIndices =
    days.length === 0
      ? []
      : [...new Set([0, Math.floor(days.length / 3), Math.floor((days.length * 2) / 3), days.length - 1])];
  const multiYear =
    new Set(days.map((day) => day.date.slice(0, 4))).size > 1;
  return {
    commitBars: days.map((day, index) =>
      bar(index, day.commits, commitMax),
    ),
    churnBars: days.map((day, index) =>
      bar(index, day.insertions + day.deletions, churnMax),
    ),
    commitMax,
    churnMax,
    xTicks: tickIndices.map((index, position) => ({
      x:
        Math.round((slot * index + slot / 2) * 10) / 10,
      label:
        formatDayShort(days[index]?.date ?? "") +
        (multiYear && /^\d{4}-/.test(days[index]?.date ?? "")
          ? ` ${(days[index]?.date ?? "").slice(0, 4)}`
          : ""),
      date: days[index]?.date ?? "",
      anchor:
        tickIndices.length <= 1
          ? "middle"
          : position === 0
            ? "start"
            : position === tickIndices.length - 1
              ? "end"
              : "middle",
    })),
  };
}

function dayCounts(day: ActivityTimelineDay): string {
  return (
    `${formatCount(day.commits)} ${day.commits === 1 ? "commit" : "commits"} · ` +
    `${formatCount(day.filesChanged)} ${day.filesChanged === 1 ? "file" : "files"} · ` +
    `+${formatCount(day.insertions)} −${formatCount(day.deletions)}`
  );
}

function MonthGroupList({ groups }: { groups: TimelineMonthGroup[] }) {
  return (
    <>
      {groups.map((group) => (
          <div
            key={group.key}
            className="min-w-0 overflow-hidden rounded-flat-lg border border-ink bg-paper"
          >
            <div className="flex min-w-0 flex-wrap items-baseline justify-between gap-x-3 border-b border-border px-4 py-3">
              <h3 className="font-semibold text-ink">
                {group.label}
              </h3>
              <p className="text-sm text-muted-foreground">
                {`${formatCount(group.days.length)} ${group.days.length === 1 ? "day" : "days"} · ${formatCount(group.commits)} ${group.commits === 1 ? "commit" : "commits"}`}
              </p>
            </div>
            <ul className="divide-y divide-border">
              {group.days.map((day) => (
                <li
                  key={day.date}
                  data-day={day.date}
                  className="min-w-0 px-4 py-3"
                >
                  <div className="flex min-w-0 flex-wrap items-baseline gap-x-3">
                    <p className="font-semibold text-ink">
                      {formatDayLong(day.date)}
                    </p>
                    <p className="text-sm text-muted-foreground">
                      {dayCounts(day)}
                    </p>
                  </div>
                  <ul className="mt-2 flex flex-wrap gap-2">
                    {day.labels.map((entry) => (
                      <li
                        key={entry.label}
                        // Deep Audit 2 (C-F14): long labels
                        // truncate with "…" and were unreadable
                        // anywhere — the full label rides on
                        // title now.
                        aria-label={`${entry.label}, ${formatCount(entry.commits)} ${entry.commits === 1 ? "commit" : "commits"}`}
                        className="min-w-0 rounded-flat-sm border border-ink bg-paper px-2 py-1 text-sm font-semibold text-ink"
                      >
                        {entry.label}{" "}
                        <span className="font-normal text-muted-foreground">
                          ×{formatCount(entry.commits)}
                        </span>
                      </li>
                    ))}
                  </ul>
                </li>
              ))}
            </ul>
          </div>
      ))}
    </>
  );
}

export function ActivityTimelineScreen() {
  const days = ACTIVITY_TIMELINE.days;
  const geometry = useMemo(() => timelineChartGeometry(days), [days]);
  const milestones = useMemo(() => deriveMilestones(days), [days]);
  const labels = useMemo(() => timelineLabels(days), [days]);
  const totals = useMemo(() => {
    let commits = 0;
    let lines = 0;
    let filesChanged = 0;
    for (const day of days) {
      commits += day.commits;
      lines += day.insertions + day.deletions;
      filesChanged += day.filesChanged;
    }
    return { commits, lines, filesChanged };
  }, [days]);

  const [labelFilter, setLabelFilter] = useState("");
  const filteredDays = useMemo(
    () =>
      labelFilter === ""
        ? days
        : days.filter((day) =>
            day.labels.some((entry) => entry.label === labelFilter),
          ),
    [days, labelFilter],
  );
  // Text diet: the latest week shows; older days sit behind one
  // disclosure so the full log stays reachable without a word wall.
  const { monthGroups, earlierGroups, earlierCount } = useMemo(() => {
    const earlier = filteredDays.slice(0, -7);
    return {
      monthGroups: groupDaysByMonth(filteredDays.slice(-7)),
      earlierGroups: groupDaysByMonth(earlier),
      earlierCount: earlier.length,
    };
  }, [filteredDays]);
  const [earlierOpen, setEarlierOpen] = useState(false);

  const busiest = milestones.find((milestone) =>
    milestone.roles.includes("Busiest day"),
  );
  const biggest = milestones.find((milestone) =>
    milestone.roles.includes("Biggest change"),
  );
  const chartLabel =
    days.length === 0
      ? "No development activity to chart."
      : `Commits and lines changed per day from ${formatDayLong(days[0]?.date ?? "")} ` +
        `to ${formatDayLong(days[days.length - 1]?.date ?? "")}. ` +
        `Busiest day: ${busiest !== undefined ? `${formatDayLong(busiest.day.date)}, ${formatCount(busiest.day.commits)} ${busiest.day.commits === 1 ? "commit" : "commits"}` : "unknown"}. ` +
        `Square-root scale; exact counts in the log below.`;
  const churnLabel =
    days.length === 0
      ? "No development activity to chart."
      : `Lines changed per day from ${formatDayLong(days[0]?.date ?? "")} ` +
        `to ${formatDayLong(days[days.length - 1]?.date ?? "")}. ` +
        `Biggest change: ${biggest !== undefined ? `${formatDayLong(biggest.day.date)}, ${formatCount(biggest.day.insertions + biggest.day.deletions)} ${biggest.day.insertions + biggest.day.deletions === 1 ? "line" : "lines"}` : "unknown"}.`;

  return (
    <div className="min-w-0 space-y-6">
      <PageHeader title="What's new" />
      {days.length === 0 ? (
        <EmptyState title="No build history" />
      ) : null}

      {days.length > 0 ? (
        <section
          aria-label="Summary"
          className="min-w-0 rounded-flat-lg border border-ink bg-paper p-4"
        >
          <dl className="grid min-w-0 grid-cols-2 gap-4 lg:grid-cols-4">
            <div className="min-w-0">
              <dt className="text-sm text-muted-foreground">
                Days
              </dt>
              <dd className="font-display text-2xl font-bold tabular-nums text-ink">
                {formatCount(days.length)}
              </dd>
            </div>
            <div className="min-w-0">
              <dt className="text-sm text-muted-foreground">Commits</dt>
              <dd className="font-display text-2xl font-bold tabular-nums text-ink">
                {formatCount(totals.commits)}
              </dd>
            </div>
            <div className="min-w-0">
              <dt className="text-sm text-muted-foreground">
                Lines changed
              </dt>
              <dd className="font-display text-2xl font-bold tabular-nums text-ink">
                {formatCount(totals.lines)}
              </dd>
            </div>
            <div className="min-w-0">
              <dt className="text-sm text-muted-foreground">
                File changes
              </dt>
              <dd className="font-display text-2xl font-bold tabular-nums text-ink">
                {formatCount(totals.filesChanged)}
              </dd>
            </div>
          </dl>
          <p className="mt-3 text-sm text-muted-foreground">
            {`Updated ${formatDayLong(ACTIVITY_TIMELINE.generatedAt)}`}
          </p>
        </section>
      ) : null}

      {days.length > 0 ? (
        <section
          aria-label="What's new chart"
          className="min-w-0 space-y-4 rounded-flat-lg border border-ink bg-paper p-4"
        >
          <div className="min-w-0 space-y-1">
            <p className="text-sm font-semibold text-ink">
              Commits per day
            </p>
            <div className="flex min-w-0 gap-2">
              <div
                aria-hidden="true"
                className="flex h-[72px] w-10 shrink-0 flex-col items-end justify-between text-sm text-muted-foreground"
              >
                <span>{formatCompact(geometry.commitMax)}</span>
                <span>0</span>
              </div>
              <svg
                viewBox={`0 0 ${TIMELINE_PLOT_WIDTH} ${PLOT_HEIGHT}`}
                role="img"
                aria-label={chartLabel}
                className="h-[72px] w-full min-w-0 text-ink"
                preserveAspectRatio="none"
              >
                {geometry.commitBars.map((barRect, index) => (
                  <rect
                    key={`commits-${days[index]?.date ?? index}`}
                    x={barRect.x}
                    y={barRect.y}
                    width={barRect.width}
                    height={barRect.height}
                    fill="var(--bawa-sun)"
                    stroke="currentColor"
                    strokeWidth="1"
                  >
                    <title>
                      {`${formatDayLong(days[index]?.date ?? "")}: ${formatCount(days[index]?.commits ?? 0)} ${(days[index]?.commits ?? 0) === 1 ? "commit" : "commits"}`}
                    </title>
                  </rect>
                ))}
              </svg>
            </div>
          </div>
          <div className="min-w-0 space-y-1">
            <p className="text-sm font-semibold text-ink">
              Lines changed per day
            </p>
            <div className="flex min-w-0 gap-2">
              <div
                aria-hidden="true"
                className="flex h-[72px] w-10 shrink-0 flex-col items-end justify-between text-sm text-muted-foreground"
              >
                <span>{formatCompact(geometry.churnMax)}</span>
                <span>0</span>
              </div>
              <svg
                viewBox={`0 0 ${TIMELINE_PLOT_WIDTH} ${PLOT_HEIGHT}`}
                role="img"
                aria-label={churnLabel}
                className="h-[72px] w-full min-w-0 text-ink"
                preserveAspectRatio="none"
              >
                {geometry.churnBars.map((barRect, index) => (
                  <rect
                    key={`churn-${days[index]?.date ?? index}`}
                    x={barRect.x}
                    y={barRect.y}
                    width={barRect.width}
                    height={barRect.height}
                    fill="currentColor"
                    stroke="currentColor"
                    strokeWidth="1"
                  >
                    <title>
                      {`${formatDayLong(days[index]?.date ?? "")}: ${formatCount((days[index]?.insertions ?? 0) + (days[index]?.deletions ?? 0))} ${((days[index]?.insertions ?? 0) + (days[index]?.deletions ?? 0)) === 1 ? "line" : "lines"} changed`}
                    </title>
                  </rect>
                ))}
              </svg>
            </div>
            <div
              aria-hidden="true"
              className="relative ml-12 h-5 min-w-0"
            >
              {geometry.xTicks.map((tick) => (
                <span
                  key={tick.date}
                  className="absolute top-0 text-sm whitespace-nowrap text-ink"
                  style={{
                    left: `${(tick.x / TIMELINE_PLOT_WIDTH) * 100}%`,
                    transform:
                      tick.anchor === "start"
                        ? undefined
                        : tick.anchor === "end"
                          ? "translateX(-100%)"
                          : "translateX(-50%)",
                  }}
                >
                  {tick.label}
                </span>
              ))}
            </div>
          </div>
        </section>
      ) : null}

      {milestones.length > 0 ? (
        <section
          aria-label="Milestones"
          className="min-w-0 space-y-3 rounded-flat-lg border border-ink bg-paper p-4"
        >
          <h2 className="font-semibold text-ink">Milestones</h2>
          <ol className="min-w-0 space-y-5">
            {milestones.map((milestone) => (
              <li key={milestone.day.date} className="min-w-0">
                <div className="flex min-w-0 flex-wrap items-center gap-2">
                  <strong className="text-base text-ink">
                    {formatDayLong(milestone.day.date)}
                  </strong>
                  {milestone.roles.map((role) => (
                    <span
                      key={role}
                      className="min-w-0 rounded-flat-sm border border-ink bg-paper px-2 py-1 text-sm font-semibold text-ink"
                    >
                      {role}
                    </span>
                  ))}
                </div>
                <p className="mt-1 text-sm text-muted-foreground">
                  {milestone.day.labels[0]?.label ?? "Work in progress"}
                  {` (${dayCounts(milestone.day)})`}
                </p>
              </li>
            ))}
          </ol>
        </section>
      ) : null}

      <section aria-label="Progress log" className="min-w-0 space-y-3">
        <h2 className="font-semibold text-ink">Progress log</h2>
        {days.length === 0 ? null : (
          <>
            <div className="min-w-0 space-y-1 sm:max-w-xs">
              <label htmlFor="timeline-label-filter" className="sr-only">
                Work area
              </label>
              <select
                id="timeline-label-filter"
                aria-label="Filter by work area"
                value={labelFilter}
                onChange={(event) => setLabelFilter(event.target.value)}
                className="h-12 w-full rounded-flat-sm border border-ink bg-paper px-4 text-base text-ink hover:bg-sun"
              >
                <option value="">All work areas</option>
                {labels.map((entry) => (
                  <option key={entry.label} value={entry.label}>
                    {`${entry.label} (${entry.days} ${entry.days === 1 ? "day" : "days"})`}
                  </option>
                ))}
              </select>
            </div>
            <p aria-live="polite" className="sr-only">
              {`Showing ${formatCount(filteredDays.length)} of ${formatCount(days.length)} ${days.length === 1 ? "day" : "days"}`}
              {labelFilter === "" ? "." : ` in ${labelFilter}.`}
            </p>
            {monthGroups.length === 0 ? (
              <EmptyState title="No days match" />
            ) : (
              <div className="min-w-0 space-y-4">
                <MonthGroupList groups={monthGroups} />
                {earlierCount > 0 ? (
                  <details
                    className="rounded-flat-lg border border-ink bg-paper"
                    open={earlierOpen}
                    onToggle={(event) => setEarlierOpen(event.currentTarget.open)}
                  >
                    <summary className="flex min-h-11 cursor-pointer items-center px-4 py-3 text-base font-semibold text-ink">
                      {`Earlier days (${formatCount(earlierCount)})`}
                    </summary>
                    {earlierOpen ? (
                      <div className="space-y-4 px-4 pb-4">
                        <MonthGroupList groups={earlierGroups} />
                      </div>
                    ) : null}
                  </details>
                ) : null}
              </div>
            )}
          </>
        )}
      </section>
    </div>
  );
}
