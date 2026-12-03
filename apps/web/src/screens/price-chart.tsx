import { useEffect, useMemo, useRef, useState } from 'react';
import {
  fetchCoinMarketStats,
  fetchPriceHistory,
  formatChangePct,
  formatCompactUsd,
  formatUnitPriceUsd,
  type CoinMarketStats,
  type PriceHistoryPoint,
} from '../wallet/prices';
import { Button } from '../ui/components/button';
import { Skeleton } from '../ui/components/skeleton';

/**
 * S2 (UI/UX next-phase): the live price chart for one asset.
 * Intervals are the windows CoinGecko market_chart fills honestly
 * (measured live 2026-12-02: 24H 288 five-minute points, 7D 169
 * hourly, 30D 721 hourly, 1Y 366 daily) — one on-demand call per
 * interval, cached per mount so toggling back costs nothing, plus a
 * manual Refresh. There is no timer and no live dot: the keyless
 * budget measured the same day allows ~5 rapid calls before a 429
 * (Retry-After 60 s), and market_chart granularity is five minutes
 * at best, so polling would burn the shared budget for numbers that
 * barely move. The footer says when the data was fetched instead.
 * The data is real history only (see fetchPriceHistory): CoinGecko
 * first, Coinbase daily candles as fallback — except for 24H, where
 * daily closes cannot fill an intraday window, so a CoinGecko
 * failure stays a failure. The chart footer names whichever source
 * served, never a hardcoded provider. The desktop rail shows 24 h
 * market stats from /coins/markets (one call per asset, never
 * blocking the chart); when that call fails the rail falls back to
 * the plotted window's own high/low, labelled with the window.
 * Drawing style follows the design system: a 2 px ink line on
 * paper, the last point marked in sun. No new colours, no new
 * dependency. A missing id, an empty chart, a rate limit or any
 * fetch failure renders the honest state below — never invented
 * points, never a flat line through one price.
 */

const MAX_PLOTTED_POINTS = 48;

// 1B-F31: the chart's aspect ratio is preserved (the svg has no
// preserveAspectRatio="none" — it letterboxes with meet), so the
// viewBox size is the single source of truth for the geometry and
// the tap mapping.
const CHART_VIEWBOX_WIDTH = 640;
const CHART_VIEWBOX_HEIGHT = 180;

/** One interval the chart offers: the CoinGecko days value it fetches. */
const CHART_INTERVALS = [
  {
    id: '24h',
    days: 1,
    label: '24H',
    title: '24 hours',
    summary: '24 hours',
    ariaLabel: 'Last 24 hours',
  },
  {
    id: '7d',
    days: 7,
    label: '7D',
    title: '7 days',
    summary: '7 days',
    ariaLabel: 'Last 7 days',
  },
  {
    id: '30d',
    days: 30,
    label: '30D',
    title: '30 days',
    summary: '30 days',
    ariaLabel: 'Last 30 days',
  },
  {
    id: '1y',
    days: 365,
    label: '1Y',
    title: '1 year',
    summary: '1 year',
    ariaLabel: 'Last 1 year',
  },
] as const;

type ChartIntervalId = (typeof CHART_INTERVALS)[number]['id'];

type ChartReady = {
  status: 'ready';
  source: 'CoinGecko' | 'Coinbase';
  points: PriceHistoryPoint[];
  fetchedAtMs: number;
};

type ChartState =
  | { status: 'loading' }
  | ChartReady
  | { status: 'unavailable' }
  | { status: 'error'; reason: string };

type StatsState =
  | { status: 'loading' }
  | { status: 'ok'; stats: CoinMarketStats }
  | { status: 'unavailable' }
  | { status: 'error'; reason: string };

function downsample(
  points: PriceHistoryPoint[],
  max: number,
): PriceHistoryPoint[] {
  if (points.length <= max) return points;
  const stride = Math.ceil(points.length / max);
  const sampled = points.filter((_, index) => index % stride === 0);
  const last = points[points.length - 1];
  if (last !== undefined && sampled[sampled.length - 1] !== last) {
    sampled.push(last);
  }
  return sampled;
}

function chartErrorText(reason: string): string {
  // Chisel (Numeric Licensing Cascade): no duration is promised here —
  // the retry delay is CoinGecko's Retry-After, which this component
  // never sees, so "try again in a minute" would be an invented
  // number. The state is named, the wait is not.
  if (reason === 'rate-limited') {
    return 'Chart unavailable — CoinGecko is rate-limiting charts right now.';
  }
  if (reason === 'timeout') {
    return 'Chart unavailable — the price-history request timed out.';
  }
  if (reason === 'network') {
    return 'Chart unavailable — check your connection and try again.';
  }
  return 'Chart unavailable — the price-history feed could not be read.';
}

/**
 * S2: the window the plotted data actually covers. Normally the
 * interval's own name — except 1Y served by Coinbase: its candles
 * endpoint returns at most 300 daily closes, so the line covers
 * ~300 days, not a year, and the title and summary say so instead
 * of claiming a full year. CoinGecko 1Y is the full year, so the
 * rule only applies to the Coinbase source.
 */
function windowText(
  intervalId: ChartIntervalId,
  source: 'CoinGecko' | 'Coinbase' | undefined,
  first: PriceHistoryPoint | undefined,
  lastPoint: PriceHistoryPoint | undefined,
): { title: string; summary: string } {
  const interval =
    CHART_INTERVALS.find((candidate) => candidate.id === intervalId) ??
    CHART_INTERVALS[1];
  if (
    intervalId === '1y' &&
    source === 'Coinbase' &&
    first !== undefined &&
    lastPoint !== undefined
  ) {
    const spanDays = Math.round(
      (lastPoint.timeMs - first.timeMs) / 86_400_000,
    );
    if (spanDays < 330) {
      return {
        title: `${spanDays} days`,
        summary: `the last ${spanDays} days`,
      };
    }
  }
  return { title: interval.title, summary: interval.summary };
}

function formatPointTime(timeMs: number): string {
  const date = new Date(timeMs);
  const month = date.toLocaleString('en-GB', { month: 'short' });
  const hours = String(date.getHours()).padStart(2, '0');
  const minutes = String(date.getMinutes()).padStart(2, '0');
  return `${date.getDate()} ${month}, ${hours}:${minutes}`;
}

function formatAxisLabel(timeMs: number, intervalId: ChartIntervalId): string {
  const date = new Date(timeMs);
  if (intervalId === '24h') {
    const hours = String(date.getHours()).padStart(2, '0');
    const minutes = String(date.getMinutes()).padStart(2, '0');
    return `${hours}:${minutes}`;
  }
  const month = date.toLocaleString('en-GB', { month: 'short' });
  return `${date.getDate()} ${month}`;
}

function formatUpdatedTime(fetchedAtMs: number): string {
  return new Date(fetchedAtMs).toLocaleTimeString('en-GB', {
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  });
}

export function PriceChart({
  coingeckoId,
  label,
}: {
  coingeckoId: string | null;
  label: string;
}) {
  const [intervalId, setIntervalId] = useState<ChartIntervalId>('7d');
  const [state, setState] = useState<ChartState>({ status: 'loading' });
  const [statsState, setStatsState] = useState<StatsState>({
    status: 'loading',
  });
  // P0-6: the chart error said "try again" with nothing to tap. A
  // Retry refetches the chart section only: bumping this counter
  // re-runs the fetch below, nothing else on the screen.
  const [reloadCount, setReloadCount] = useState(0);
  const [statsReloadCount, setStatsReloadCount] = useState(0);
  const [selectedIndex, setSelectedIndex] = useState<number | null>(null);
  // S2: one fetched window is cached per mount, keyed by asset and
  // interval — toggling 7D to 30D and back costs one call per
  // interval, not one per toggle. Refresh deletes the current
  // entry so it refetches instead of serving the cache.
  const cacheRef = useRef(new Map<string, ChartReady>());
  const requestRef = useRef(0);
  const intervalButtonRefs = useRef<Array<HTMLButtonElement | null>>([]);
  const svgRef = useRef<SVGSVGElement | null>(null);

  const interval =
    CHART_INTERVALS.find((candidate) => candidate.id === intervalId) ??
    CHART_INTERVALS[1];

  useEffect(() => {
    if (coingeckoId === null) {
      setState({ status: 'unavailable' });
      return;
    }
    const cacheKey = `${coingeckoId}:${interval.id}`;
    const cached = cacheRef.current.get(cacheKey);
    if (cached !== undefined) {
      setState(cached);
      return;
    }
    // A slow fetch for the previous interval must not overwrite the
    // new one: only the latest request applies its result.
    const requestId = ++requestRef.current;
    setState({ status: 'loading' });
    setSelectedIndex(null);
    void fetchPriceHistory(
      globalThis.fetch,
      coingeckoId,
      interval.days,
    ).then((result) => {
      if (requestRef.current !== requestId) return;
      if (result.status === 'ok') {
        const ready: ChartReady = {
          status: 'ready',
          source: result.source,
          points: result.points,
          fetchedAtMs: Date.now(),
        };
        cacheRef.current.set(cacheKey, ready);
        setState(ready);
      } else if (result.status === 'unavailable') {
        setState({ status: 'unavailable' });
      } else {
        setState({ status: 'error', reason: result.reason });
      }
    });
  }, [coingeckoId, interval, reloadCount]);

  // S2: the market-stats call rides beside the chart — one call per
  // asset, never per interval, and its failure never touches the
  // chart state (the rail falls back to the plotted window's range).
  useEffect(() => {
    if (coingeckoId === null) {
      setStatsState({ status: 'unavailable' });
      return;
    }
    let mounted = true;
    setStatsState({ status: 'loading' });
    void fetchCoinMarketStats(globalThis.fetch, coingeckoId).then(
      (result) => {
        if (!mounted) return;
        if (result.status === 'ok') {
          setStatsState({ status: 'ok', stats: result.stats });
        } else if (result.status === 'unavailable') {
          setStatsState({ status: 'unavailable' });
        } else {
          setStatsState({ status: 'error', reason: result.reason });
        }
      },
    );
    return () => {
      mounted = false;
    };
  }, [coingeckoId, statsReloadCount]);

  const plotted = useMemo(
    () =>
      state.status === 'ready'
        ? downsample(state.points, MAX_PLOTTED_POINTS)
        : [],
    [state],
  );

  const geometry = useMemo(() => {
    if (plotted.length < 2) return null;
    const prices = plotted.map((point) => point.price);
    const min = Math.min(...prices);
    const max = Math.max(...prices);
    const span = max - min;
    const width = CHART_VIEWBOX_WIDTH;
    const height = CHART_VIEWBOX_HEIGHT;
    const pad = 6;
    const coords = plotted.map((point, index) => {
      const x =
        pad + (index / (plotted.length - 1)) * (width - pad * 2);
      const y =
        span === 0
          ? height / 2
          : height -
            pad -
            ((point.price - min) / span) * (height - pad * 2);
      return { x, y };
    });
    const last = coords[coords.length - 1];
    if (last === undefined) return null;
    return {
      points: coords
        .map((coord) => `${coord.x.toFixed(1)},${coord.y.toFixed(1)}`)
        .join(' '),
      coords,
      last,
      min,
      max,
    };
  }, [plotted]);

  // S2: the window's own high/low come from the full point list, not
  // the downsampled line — stride sampling can skip the true extreme.
  const windowStats = useMemo(() => {
    if (state.status !== 'ready') return null;
    const prices = state.points.map((point) => point.price);
    return { high: Math.max(...prices), low: Math.min(...prices) };
  }, [state]);

  const first = plotted[0];
  const lastPoint = plotted[plotted.length - 1];
  const periodChange =
    first !== undefined &&
    lastPoint !== undefined &&
    first.price > 0
      ? formatChangePct(((lastPoint.price - first.price) / first.price) * 100)
      : null;
  const changeDirection =
    first !== undefined &&
    lastPoint !== undefined &&
    lastPoint.price > first.price
      ? 'up'
      : lastPoint !== undefined &&
          first !== undefined &&
          lastPoint.price < first.price
        ? 'down'
        : 'flat';
  const { title: windowTitle, summary: windowSummary } = windowText(
    intervalId,
    state.status === 'ready' ? state.source : undefined,
    state.status === 'ready' ? state.points[0] : undefined,
    state.status === 'ready'
      ? state.points[state.points.length - 1]
      : undefined,
  );
  const selectedPoint =
    selectedIndex !== null ? plotted[selectedIndex] : undefined;
  const selectedCoord =
    selectedIndex !== null ? geometry?.coords[selectedIndex] : undefined;

  function refresh(): void {
    if (coingeckoId !== null) {
      cacheRef.current.delete(`${coingeckoId}:${interval.id}`);
    }
    setReloadCount((count) => count + 1);
    setStatsReloadCount((count) => count + 1);
  }

  function selectPointAt(clientX: number): void {
    const svg = svgRef.current;
    if (svg === null || plotted.length === 0) return;
    const rect = svg.getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) return;
    // 1B-F31: the svg letterboxes (meet), so when the element's
    // aspect differs from the viewBox the plotted line does not span
    // the full element width — map the tap against the content rect
    // (the scaled viewBox, centred), not the element rect.
    const scale = Math.min(
      rect.width / CHART_VIEWBOX_WIDTH,
      rect.height / CHART_VIEWBOX_HEIGHT,
    );
    const contentWidth = CHART_VIEWBOX_WIDTH * scale;
    const offsetX = (rect.width - contentWidth) / 2;
    const ratio = Math.min(
      1,
      Math.max(0, (clientX - rect.left - offsetX) / contentWidth),
    );
    const index = Math.min(
      plotted.length - 1,
      Math.round(ratio * (plotted.length - 1)),
    );
    // Tapping the selected point again clears the tooltip.
    setSelectedIndex((previous) => (previous === index ? null : index));
  }

  function onChartKeyDown(event: React.KeyboardEvent): void {
    if (plotted.length === 0) return;
    if (event.key === 'ArrowRight' || event.key === 'ArrowLeft') {
      event.preventDefault();
      const direction = event.key === 'ArrowRight' ? 1 : -1;
      setSelectedIndex((previous) => {
        const base =
          previous ?? (direction === 1 ? -1 : plotted.length);
        return Math.min(
          plotted.length - 1,
          Math.max(0, base + direction),
        );
      });
    } else if (event.key === 'Escape') {
      setSelectedIndex(null);
    }
  }

  function onIntervalKeyDown(event: React.KeyboardEvent): void {
    const index = CHART_INTERVALS.findIndex(
      (candidate) => candidate.id === intervalId,
    );
    let next: number | null = null;
    if (event.key === 'ArrowRight' || event.key === 'ArrowDown') {
      next = (index + 1) % CHART_INTERVALS.length;
    } else if (event.key === 'ArrowLeft' || event.key === 'ArrowUp') {
      next =
        (index - 1 + CHART_INTERVALS.length) % CHART_INTERVALS.length;
    } else if (event.key === 'Home') {
      next = 0;
    } else if (event.key === 'End') {
      next = CHART_INTERVALS.length - 1;
    }
    if (next === null) return;
    event.preventDefault();
    const nextInterval = CHART_INTERVALS[next];
    if (nextInterval === undefined) return;
    setIntervalId(nextInterval.id);
    intervalButtonRefs.current[next]?.focus();
  }

  // The rail rows: true 24 h figures when the markets call served
  // them; otherwise the plotted window's own high/low, labelled
  // with the window so the two are never confused.
  const statRows: Array<{ label: string; value: string }> =
    state.status === 'ready'
      ? statsState.status === 'ok'
        ? [
            ...(statsState.stats.high24h !== undefined
              ? [
                  {
                    label: '24h High',
                    value: formatUnitPriceUsd(
                      String(statsState.stats.high24h),
                    ),
                  },
                ]
              : []),
            ...(statsState.stats.low24h !== undefined
              ? [
                  {
                    label: '24h Low',
                    value: formatUnitPriceUsd(
                      String(statsState.stats.low24h),
                    ),
                  },
                ]
              : []),
            ...(statsState.stats.volume24hUsd !== undefined
              ? [
                  {
                    label: '24h Volume',
                    value: formatCompactUsd(
                      statsState.stats.volume24hUsd,
                    ),
                  },
                ]
              : []),
            ...(statsState.stats.marketCapUsd !== undefined
              ? [
                  {
                    label: 'Market cap',
                    value: formatCompactUsd(
                      statsState.stats.marketCapUsd,
                    ),
                  },
                ]
              : []),
          ]
        : windowStats !== null
          ? [
              {
                label: `High (${windowTitle})`,
                value: formatUnitPriceUsd(String(windowStats.high)),
              },
              {
                label: `Low (${windowTitle})`,
                value: formatUnitPriceUsd(String(windowStats.low)),
              },
            ]
          : []
      : [];

  return (
    <section
      aria-label={`Price chart for ${label}`}
      className="space-y-3 rounded-flat-lg border border-ink bg-paper p-4"
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="font-semibold text-ink">
          Price · last {windowTitle}
        </h2>
        <Button
          type="button"
          variant="secondary"
          size="sm"
          disabled={state.status === 'loading' || coingeckoId === null}
          onClick={refresh}
        >
          Refresh
        </Button>
      </div>
      <div
        role="group"
        aria-label="Chart interval"
        onKeyDown={onIntervalKeyDown}
        className="flex flex-wrap gap-2"
      >
        {CHART_INTERVALS.map((candidate, index) => {
          const active = candidate.id === intervalId;
          return (
            <button
              key={candidate.id}
              ref={(element) => {
                intervalButtonRefs.current[index] = element;
              }}
              type="button"
              aria-pressed={active}
              aria-label={candidate.ariaLabel}
              tabIndex={active ? 0 : -1}
              onClick={() => setIntervalId(candidate.id)}
              className={
                active
                  ? 'h-11 min-w-11 rounded-flat border-2 border-ink bg-sun px-3 text-sm font-semibold text-ink'
                  : 'h-11 min-w-11 rounded-flat border border-ink bg-paper px-3 text-sm font-semibold text-ink'
              }
            >
              {candidate.label}
            </button>
          );
        })}
      </div>
      {state.status === 'loading' ? (
        <Skeleton
          className="h-[120px] w-full lg:h-[160px]"
          label="Loading price chart…"
        />
      ) : state.status === 'unavailable' ? (
        <p className="text-base text-ink">
          No chart data for this asset yet.
        </p>
      ) : state.status === 'error' ? (
        // P0-6: one line + the reason + a Retry that refetches the
        // chart section only. Chart failures are transient provider
        // failures (rate limit, timeout, network), so a refetch can
        // succeed — the Retry is always offered here. The
        // 'unavailable' state above (no CoinGecko id) gets none:
        // there is nothing to refetch.
        <div className="space-y-2">
          <p className="text-base text-ink">{chartErrorText(state.reason)}</p>
          <Button type="button" variant="secondary" onClick={refresh}>
            Retry
          </Button>
        </div>
      ) : geometry === null ||
        first === undefined ||
        lastPoint === undefined ? (
        <p className="text-base text-ink">
          No chart data for this asset yet.
        </p>
      ) : (
        <div className="lg:grid lg:grid-cols-[minmax(0,1fr)_12rem] lg:gap-4">
          <div className="space-y-2">
            <div className="relative">
              <div
                tabIndex={0}
                role="group"
                aria-label="Chart plot. Use left and right arrow keys to inspect a point, Escape to clear."
                onKeyDown={onChartKeyDown}
                className="rounded-flat outline-none focus-visible:ring-2 focus-visible:ring-ink"
              >
                <svg
                  ref={svgRef}
                  viewBox="0 0 640 180"
                  role="img"
                  aria-label={`Price of ${label} over the last ${windowSummary}, ${periodChange ?? 'movement unknown'}`}
                  className="h-[120px] w-full text-ink lg:h-[160px]"
                  onPointerDown={(event) => selectPointAt(event.clientX)}
                >
                  <polyline
                    points={geometry.points}
                    fill="none"
                    stroke="currentColor"
                    strokeWidth="2"
                    strokeLinejoin="round"
                    strokeLinecap="round"
                  />
                  {selectedCoord !== undefined ? (
                    <line
                      x1={selectedCoord.x}
                      y1={0}
                      x2={selectedCoord.x}
                      y2={180}
                      stroke="currentColor"
                      strokeWidth="1"
                      opacity="0.25"
                    />
                  ) : null}
                  {selectedCoord !== undefined &&
                  selectedPoint !== undefined ? (
                    <circle
                      cx={selectedCoord.x}
                      cy={selectedCoord.y}
                      r="5"
                      fill="var(--bawa-sun)"
                      stroke="currentColor"
                      strokeWidth="1.5"
                    />
                  ) : null}
                  <circle
                    cx={geometry.last.x}
                    cy={geometry.last.y}
                    r="4"
                    fill="var(--bawa-sun)"
                    stroke="currentColor"
                    strokeWidth="1.5"
                  />
                </svg>
              </div>
              {/* Axis extremes, as labelled chips: the line's own
                  high/low in abbreviated dollars. The full figures
                  live in the stats rail beside the chart. */}
              <span
                aria-hidden="true"
                className="absolute top-1 left-1 bg-paper px-1 text-xs font-semibold text-ink"
              >
                {formatCompactUsd(geometry.max)}
              </span>
              <span
                aria-hidden="true"
                className="absolute bottom-1 left-1 bg-paper px-1 text-xs font-semibold text-ink"
              >
                {formatCompactUsd(geometry.min)}
              </span>
            </div>
            <div className="flex justify-between text-xs text-panel-text-muted">
              <span>{formatAxisLabel(first.timeMs, intervalId)}</span>
              <span>{formatAxisLabel(lastPoint.timeMs, intervalId)}</span>
            </div>
            <p aria-live="polite" className="text-sm text-ink">
              {selectedPoint !== undefined
                ? `${formatUnitPriceUsd(String(selectedPoint.price))} · ${formatPointTime(selectedPoint.timeMs)}`
                : 'Tap a point to see its price.'}
            </p>
            <p className="text-base text-ink">
              {formatUnitPriceUsd(String(first.price))}
              {' → '}
              {formatUnitPriceUsd(String(lastPoint.price))}
              {/* F5 (polish, D3): the range parenthetical never splits
                  across lines — "(… over 7 / days)" wrapped after the
                  "7" at phone widths. The nowrap span keeps the phrase
                  whole; the line may still break before the "(" instead. */}
              {periodChange !== null ? (
                <span className="whitespace-nowrap">
                  {' ('}
                  {/* S1: the direction glyph (▲ up, ▼ down, none
                      flat), aria-hidden — the +/- sign already says
                      the direction to assistive tech. */}
                  {changeDirection !== 'flat' ? (
                    <span aria-hidden="true">
                      {changeDirection === 'up' ? '▲ ' : '▼ '}
                    </span>
                  ) : null}
                  {`${periodChange} over ${windowSummary})`}
                </span>
              ) : null}
            </p>
          </div>
          {statRows.length > 0 ? (
            <div className="mt-3 lg:mt-0">
              <h3 className="text-sm font-semibold text-ink">
                Market stats
              </h3>
              <dl className="mt-2 grid grid-cols-2 gap-x-4 gap-y-2 lg:flex lg:flex-col lg:gap-2">
                {statRows.map((row) => (
                  <div
                    key={row.label}
                    className="space-y-0.5 lg:flex lg:items-baseline lg:justify-between lg:gap-2 lg:space-y-0"
                  >
                    <dt className="text-xs text-panel-text-muted lg:text-sm">
                      {row.label}
                    </dt>
                    <dd className="text-sm font-semibold text-ink">
                      {row.value}
                    </dd>
                  </div>
                ))}
              </dl>
              {statsState.status === 'error' ||
              statsState.status === 'unavailable' ? (
                <p className="mt-2 text-xs text-panel-text-muted">
                  {`24h figures unavailable. Showing the ${windowTitle} range from the chart.`}
                </p>
              ) : null}
            </div>
          ) : null}
        </div>
      )}
      {/* C-12: the source line only renders when a price was actually
          served — it used to assert "Prices from CoinGecko" on the
          unavailable/error states too, where there is no price at all.
          S2: the line also carries the fetch time, so "live" is an
          honest staleness label, not a pulsing dot. */}
      {state.status === 'ready' ? (
        <p className="text-xs leading-4 text-panel-text-muted">
          {`Updated ${formatUpdatedTime(state.fetchedAtMs)} · Prices from ${state.source}.`}
        </p>
      ) : null}
    </section>
  );
}
