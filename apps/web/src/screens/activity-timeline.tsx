import { useMemo } from "react";
import {
  ACTIVITY_TIMELINE,
  type ActivityTimelineDay,
} from "../wallet/activity-timeline-data";

/**
 * Development Activity Timeline (Lane H, second deep-audit programme):
 * the build log for this wallet — what changed, day by day — generated
 * from the project's git history at build time (see
 * scripts/generate-activity-timeline.mjs). This is the development log,
 * not transaction activity: it needs no vault, no network and no
 * account, and it renders the same locked, unlocked or with no wallet
 * at all. The data is a bundled snapshot, so the screen never reads
 * .git at runtime.
 *
 * Chart style follows the price chart (screens/price-chart.tsx):
 * lightweight inline SVG, no new dependency, ink on paper with sun
 * for the commit bars. Both bar plots share the day axis; each starts
 * at zero (data-analyst skill: y-axis at zero for bars) and uses a
 * square-root height scale, disclosed in the caption — commit and line
 * counts span 1 to 528 and 14 to 77,694, so a linear scale would
 * render every quiet day invisible. Exact counts live in the log
 * below the chart, so the chart shows the shape and the list shows
 * the numbers.
 */

const CHART_WIDTH = 320;
const CHART_HEIGHT = 156;
const COMMITS_TOP = 0;
const COMMITS_HEIGHT = 56;
const CHURN_TOP = 72;
const CHURN_HEIGHT = 56;
const X_LABEL_Y = 152;
const Y_AXIS_WIDTH = 40;

const longDate = new Intl.DateTimeFormat("en-GB", {
  day: "numeric",
  month: "long",
  year: "numeric",
});
const shortDate = new Intl.DateTimeFormat("en-GB", {
  day: "numeric",
  month: "short",
});

// Noon local time: a date-only value parsed at midnight UTC would
// shift to the previous day west of Greenwich.
function parseDay(date: string): Date {
  return new Date(`${date}T12:00:00`);
}

export function formatDayLong(date: string): string {
  return longDate.format(parseDay(date));
}

export function formatDayShort(date: string): string {
  return shortDate.format(parseDay(date));
}

function formatCount(value: number): string {
  return value.toLocaleString("en-GB");
}

// Axis ticks only: compact, so "77,658" fits the 40 px axis margin
// at the 12 px minimum label size (1B-F13).
// Exact counts are in the log below.
function formatCompact(value: number): string {
  if (value < 1000) return String(value);
  const thousands = value / 1000;
  const rounded =
    thousands >= 100 ? Math.round(thousands) : Math.round(thousands * 10) / 10;
  return `${rounded}k`;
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
  add(first, "First day in this log");
  add(busiest, "Busiest day");
  add(biggest, "Biggest change");
  add(last, "Latest day");
  return [...byDate.values()];
}

type ChartBar = {
  x: number;
  y: number;
  width: number;
  height: number;
};

export type TimelineChartGeometry = {
  commitBars: ChartBar[];
  churnBars: ChartBar[];
  commitMax: number;
  churnMax: number;
  xTicks: { x: number; label: string; date: string }[];
};

export function timelineChartGeometry(
  days: ActivityTimelineDay[],
): TimelineChartGeometry {
  const commitMax = days.reduce((max, day) => Math.max(max, day.commits), 0);
  const churnMax = days.reduce(
    (max, day) => Math.max(max, day.insertions + day.deletions),
    0,
  );
  const plotWidth = CHART_WIDTH - Y_AXIS_WIDTH;
  const slot = days.length === 0 ? 0 : plotWidth / days.length;
  const barWidth = Math.max(3, slot * 0.62);
  const bar = (
    index: number,
    value: number,
    max: number,
    top: number,
    height: number,
  ): ChartBar => {
    const ratio = max === 0 ? 0 : Math.sqrt(value) / Math.sqrt(max);
    const barHeight = Math.round(ratio * height * 10) / 10;
    return {
      x: Math.round((Y_AXIS_WIDTH + slot * index + (slot - barWidth) / 2) * 10) / 10,
      y: Math.round((top + height - barHeight) * 10) / 10,
      width: Math.round(barWidth * 10) / 10,
      height: barHeight,
    };
  };
  // Up to four x ticks, evenly spaced, first and last included.
  // Tick labels are clamped inside the plot: a middle-anchored label
  // on the first or last bar would run past the viewBox edge ("1 Dec"
  // rendered as "1 De" before this clamp). Half of a 12 px "1 Dec"
  // label is ~16 px (1B-F13; was 13 px at the old 9 px size).
  const HALF_TICK_LABEL = 16;
  const tickIndices =
    days.length === 0
      ? []
      : [...new Set([0, Math.floor(days.length / 3), Math.floor((days.length * 2) / 3), days.length - 1])];
  return {
    commitBars: days.map((day, index) =>
      bar(index, day.commits, commitMax, COMMITS_TOP, COMMITS_HEIGHT),
    ),
    churnBars: days.map((day, index) =>
      bar(
        index,
        day.insertions + day.deletions,
        churnMax,
        CHURN_TOP,
        CHURN_HEIGHT,
      ),
    ),
    commitMax,
    churnMax,
    xTicks: tickIndices.map((index) => ({
      x:
        Math.round(
          Math.min(
            Math.max(
              Y_AXIS_WIDTH + slot * index + slot / 2,
              Y_AXIS_WIDTH + HALF_TICK_LABEL,
            ),
            CHART_WIDTH - HALF_TICK_LABEL,
          ) * 10,
        ) / 10,
      label: formatDayShort(days[index]?.date ?? ""),
      // 1B-F13: the tick carries its date, so the render keys on the
      // date — two days a year apart share the short label ("1 Nov")
      // and a label key would collide.
      date: days[index]?.date ?? "",
    })),
  };
}

function dayCounts(day: ActivityTimelineDay): string {
  return (
    `${formatCount(day.commits)} ${day.commits === 1 ? "commit" : "commits"} · ` +
    `${formatCount(day.filesChanged)} ${day.filesChanged === 1 ? "file" : "files"} · ` +
    `+${formatCount(day.insertions)} −${formatCount(day.deletions)} lines`
  );
}

export function ActivityTimelineScreen() {
  const days = ACTIVITY_TIMELINE.days;
  const geometry = useMemo(() => timelineChartGeometry(days), [days]);
  const milestones = useMemo(() => deriveMilestones(days), [days]);
  const totals = useMemo(() => {
    let commits = 0;
    let lines = 0;
    for (const day of days) {
      commits += day.commits;
      lines += day.insertions + day.deletions;
    }
    return { commits, lines };
  }, [days]);

  const busiest = milestones.find((milestone) =>
    milestone.roles.includes("Busiest day"),
  );
  const chartLabel =
    days.length === 0
      ? "No development activity to chart."
      : `Commits and lines changed per day from ${formatDayLong(days[0]?.date ?? "")} ` +
        `to ${formatDayLong(days[days.length - 1]?.date ?? "")}. ` +
        `Busiest day: ${busiest !== undefined ? `${formatDayLong(busiest.day.date)}, ${formatCount(busiest.day.commits)} commits` : "unknown"}.`;

  return (
    <div className="min-w-0 space-y-6">
      <header className="min-w-0 space-y-2">
        <h1 className="font-display text-2xl font-bold text-ink">
          Development activity
        </h1>
        <p className="text-base text-ink">
          The build log for this wallet — what changed, day by day,
          generated from the project&apos;s git history when this build
          was made. This is the development log; your transaction
          activity lives under Activity.
        </p>
        <p className="text-sm text-panel-text-muted">
          {days.length === 0
            ? "No development history was bundled with this build."
            : `${formatCount(days.length)} ${days.length === 1 ? "day" : "days"} · ${formatCount(totals.commits)} commits · ${formatCount(totals.lines)} lines changed · ` +
              `${formatDayLong(days[0]?.date ?? "")} to ${formatDayLong(days[days.length - 1]?.date ?? "")} · ` +
              // 1B-F13: the snapshot's generation date, named — the
              // last day the data covers (see the test note).
              `Snapshot ${formatDayLong(days[days.length - 1]?.date ?? "")} · Generated ${formatDayLong(ACTIVITY_TIMELINE.generatedAt)} from commit ${ACTIVITY_TIMELINE.generatedFrom.slice(0, 7)}.`}
        </p>
      </header>

      {days.length > 0 ? (
        <section
          aria-label="Development activity chart"
          className="min-w-0 space-y-3 rounded-flat-lg border border-ink bg-paper p-4"
        >
          <h2 className="font-semibold text-ink">
            Commits and code churn over time
          </h2>
          <p className="flex min-w-0 flex-wrap items-center gap-x-4 gap-y-1 text-sm text-ink">
            <span className="inline-flex min-w-0 items-center gap-2">
              <span
                aria-hidden="true"
                className="inline-block size-3 shrink-0 border border-ink bg-sun"
              />
              Commits per day
            </span>
            <span className="inline-flex min-w-0 items-center gap-2">
              <span
                aria-hidden="true"
                className="inline-block size-3 shrink-0 bg-ink"
              />
              Lines changed per day
            </span>
          </p>
          <svg
            viewBox={`0 0 ${CHART_WIDTH} ${CHART_HEIGHT}`}
            role="img"
            aria-label={chartLabel}
            className="h-auto w-full text-ink"
            preserveAspectRatio="xMidYMid meet"
          >
            {/* Commits per day (sun bars). */}
            <text
              x={Y_AXIS_WIDTH - 4}
              y={COMMITS_TOP + 10}
              fontSize="12"
              textAnchor="end"
              fill="currentColor"
            >
              {formatCompact(geometry.commitMax)}
            </text>
            <text
              x={Y_AXIS_WIDTH - 4}
              y={COMMITS_TOP + COMMITS_HEIGHT}
              fontSize="12"
              textAnchor="end"
              fill="currentColor"
            >
              0
            </text>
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
                  {`${formatDayLong(days[index]?.date ?? "")}: ${formatCount(days[index]?.commits ?? 0)} commits`}
                </title>
              </rect>
            ))}
            {/* Lines changed per day (ink bars). */}
            <text
              x={Y_AXIS_WIDTH - 4}
              y={CHURN_TOP + 10}
              fontSize="12"
              textAnchor="end"
              fill="currentColor"
            >
              {formatCompact(geometry.churnMax)}
            </text>
            <text
              x={Y_AXIS_WIDTH - 4}
              y={CHURN_TOP + CHURN_HEIGHT}
              fontSize="12"
              textAnchor="end"
              fill="currentColor"
            >
              0
            </text>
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
                  {`${formatDayLong(days[index]?.date ?? "")}: ${formatCount((days[index]?.insertions ?? 0) + (days[index]?.deletions ?? 0))} lines changed`}
                </title>
              </rect>
            ))}
            {geometry.xTicks.map((tick) => (
              <text
                key={tick.date}
                x={tick.x}
                y={X_LABEL_Y}
                fontSize="12"
                textAnchor="middle"
                fill="currentColor"
              >
                {tick.label}
              </text>
            ))}
          </svg>
          <p className="text-xs leading-4 text-panel-text-muted">
            Bar height uses a square-root scale so quiet days stay
            visible; both axes start at zero. Exact counts are in the
            progress log below.
          </p>
        </section>
      ) : null}

      {milestones.length > 0 ? (
        <section
          aria-label="Milestones"
          className="min-w-0 space-y-3 rounded-flat-lg border border-ink bg-paper p-4"
        >
          <h2 className="font-semibold text-ink">Milestones</h2>
          <ul className="space-y-2">
            {milestones.map((milestone) => (
              <li
                key={milestone.day.date}
                className="min-w-0 text-base text-ink"
              >
                <strong>{formatDayLong(milestone.day.date)}</strong>
                {" — "}
                {milestone.roles.join(" · ")}
                {" — "}
                {milestone.day.labels[0]?.label ?? "Work in progress"}
                {` (${dayCounts(milestone.day)})`}
              </li>
            ))}
          </ul>
        </section>
      ) : null}

      <section aria-label="Progress log" className="min-w-0 space-y-3">
        <h2 className="font-semibold text-ink">Progress log</h2>
        {days.length === 0 ? (
          <p className="text-base text-ink">
            No development history was bundled with this build.
          </p>
        ) : (
          <ol className="grid gap-3 desktop:grid-cols-2">
            {[...days].reverse().map((day) => (
              <li
                key={day.date}
                className="min-w-0 space-y-2 rounded-flat-lg border border-ink bg-paper p-4"
              >
                <h3 className="font-semibold text-ink">
                  {formatDayLong(day.date)}
                </h3>
                <p className="text-sm text-panel-text-muted">
                  {dayCounts(day)}
                </p>
                <ul className="flex flex-wrap gap-2">
                  {day.labels.map((entry) => (
                    <li
                      key={entry.label}
                      className="min-w-0 rounded-flat-sm border border-ink bg-paper px-2 py-1 text-sm font-semibold text-ink"
                    >
                      {entry.label}{" "}
                      <span className="font-normal text-panel-text-muted">
                        ×{formatCount(entry.commits)}
                      </span>
                    </li>
                  ))}
                </ul>
              </li>
            ))}
          </ol>
        )}
      </section>
    </div>
  );
}
