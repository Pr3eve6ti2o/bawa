import { useEffect, useMemo, useRef, useState } from 'react';
import {
  MAX_QUOTE_AGE_MS,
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
 * first, Coinbase candles as fallback — hourly for 7D, six-hourly
 * for 30D, daily beyond — and for 24H hourly Coinbase candles, or
 * DefiLlama five-minute samples for the ids Coinbase has no candles
 * for (USDC, USDT). S4-02 retired the old no-fallback-for-24H rule:
 * its "daily closes" premise died when the Coinbase granularity
 * started following the window.
 * The chart footer names whichever source served, never a hardcoded
 * provider, and reads "· stale" once the snapshot is older than the
 * codebase's 10-minute quote-age bar. The desktop rail shows 24 h
 * market stats from /coins/markets (one call per asset, never
 * blocking the chart); when that call fails the rail falls back to
 * the plotted window's own high/low, labelled with the window, and
 * the volume / market-cap rows read "Not available" instead of
 * vanishing, so the rail keeps its shape in every state. Lane 2B
 * (mobile): a tap selects on pointerup, not pointerdown, so a scroll
 * drag starting on the plot inspects no point; tapping anywhere
 * outside the plot dismisses the inspected point; on a touch-only
 * device the hint says "Tap a point…" instead of "Hover or tap…".
 * Drawing style follows the design system: a 2 px ink line on
 * paper, the last point marked in sun, every real point plotted —
 * no downsampling, no smoothing, no invented points. No new
 * colours, no new dependency. A missing id, an empty chart, a rate
 * limit or any fetch failure renders the honest state below —
 * never invented points, never a flat line through one price.
 * S4-01: the plot is 280 px tall (research digest: one main chart,
 * 280–360 tall) and the range switcher is a segmented control —
 * one joined strip, not four separate buttons.
 */

// Lane 2A: the plotted line keeps every real point the provider
// sent. CoinGecko answers at most 721 for these windows (30D
// hourly), Coinbase at most ~350 — and SVG handles under 1,000
// points without downsampling (ui-ux-pro-max chart rule). The old
// cap of 48 stride-sampled 169 hourly 7D points down to ~43, which
// is what made the 7D line sparse and angular; the 1Y Coinbase
// fallback fared worse (350 daily closes down to 45). The cap
// survives only as a safety valve for a runaway payload.
const MAX_PLOTTED_POINTS = 1000;

/** A snapshot older than the quote-age bar is stale, never fresh. */
export function isChartStale(fetchedAtMs: number, nowMs: number): boolean {
  return nowMs - fetchedAtMs > MAX_QUOTE_AGE_MS;
}

// The svg stretches its viewBox to the element
// (preserveAspectRatio="none"), so the plotted line spans the full
// element width and the tap maps straight off the element rect (see
// nearestIndexAt). 1B-F31's letterbox mapping applied to the old
// meet geometry; the viewBox size stays the single source of truth
// for the drawn geometry.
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
  source: 'CoinGecko' | 'Coinbase' | 'DefiLlama';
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

// Chart loading-error fix (owner report 2026-12-14: 30D and 1Y
// errored): the per-mount cache meant every revisit and every
// range tap re-hit CoinGecko's ~5 calls/min keyless budget, so
// later ranges (30D, 1Y) landed on a 429 — and when the Coinbase
// fallback host was also throttled the chart showed an error
// instead of the history it had already fetched once. The last
// good window per asset+range now persists: a fresh copy (< the
// 10-minute quote-age bar) serves with no network call, a stale
// copy renders immediately labelled stale while a refresh runs,
// and a failed refresh keeps the stale line instead of replacing
// it with an error. Points are the provider's own, never invented.
const CHART_CACHE_PREFIX = 'bawa:chart-cache:v1:';
const CHART_CACHE_MAX_AGE_MS = 24 * 60 * 60 * 1000;

function readPersistedChart(cacheKey: string): ChartReady | null {
  try {
    const raw = globalThis.localStorage?.getItem(
      CHART_CACHE_PREFIX + cacheKey,
    );
    if (raw === null || raw === undefined) return null;
    // Iter48: bound the raw cache before parsing it; the
    // point cap below cannot limit parse cost on its own.
    if (raw.length > 1_000_000) return null;
    const parsed = JSON.parse(raw) as Partial<ChartReady>;
    if (
      parsed.status !== 'ready' ||
      (parsed.source !== 'CoinGecko' &&
        parsed.source !== 'Coinbase' &&
        parsed.source !== 'DefiLlama') ||
      !Array.isArray(parsed.points) ||
      parsed.points.length < 2 ||
      // Iter45: points were unbounded although plotting caps
      // at MAX_PLOTTED_POINTS, and a future fetchedAtMs never
      // expired (the age check was one-sided).
      parsed.points.length > 10_000 ||
      typeof parsed.fetchedAtMs !== 'number' ||
      !Number.isFinite(parsed.fetchedAtMs) ||
      parsed.fetchedAtMs <= 0 ||
      parsed.fetchedAtMs > Date.now() + 60_000 ||
      Date.now() - parsed.fetchedAtMs > CHART_CACHE_MAX_AGE_MS
    ) {
      return null;
    }
    const points = parsed.points.filter(
      (point) =>
        typeof point?.timeMs === 'number' &&
        Number.isFinite(point.timeMs) &&
        point.timeMs > 0 &&
        point.timeMs <= Date.now() + 24 * 60 * 60 * 1000 &&
        typeof point?.price === 'number' &&
        Number.isFinite(point.price) &&
        point.price > 0,
    );
    if (points.length < 2) return null;
    return {
      status: 'ready',
      source: parsed.source,
      points,
      fetchedAtMs: parsed.fetchedAtMs,
    };
  } catch {
    return null;
  }
}

function writePersistedChart(cacheKey: string, ready: ChartReady): void {
  try {
    globalThis.localStorage?.setItem(
      CHART_CACHE_PREFIX + cacheKey,
      JSON.stringify(ready),
    );
  } catch {
    // Storage full/blocked: the in-memory cache still serves.
  }
}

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
    // S4-02: this only surfaces when every provider failed at the
    // transport layer — CoinGecko twice plus each fallback leg —
    // so no price provider could be reached from this device. A
    // CoinGecko 429 on its own never lands here: its response
    // carries no CORS headers, so the browser reports it as a
    // transport failure, and the fallback legs serve the chart
    // instead (see fetchPriceHistory). Say what happened; the
    // connection check is the action, not the diagnosis.
    return 'Chart unavailable — no price provider could be reached. Check your connection and try again.';
  }
  return 'Chart unavailable — the price-history feed could not be read.';
}

/**
 * S2: the window the plotted data actually covers. Normally the
 * interval's own name — except 1Y served by Coinbase: its candles
 * endpoint returns about 350 daily closes (measured live
 * 2026-12-02), so the line covers ~349 days, not a year, and the
 * title and summary say so instead of claiming a full year.
 * CoinGecko 1Y is the full year, so the rule only applies to the
 * Coinbase source. Lane 2B: the summary is the bare span ("349
 * days"), not "the last 349 days" — both call sites prepend their
 * own "over the last" / "over", so the old wording doubled it in
 * the svg aria-label ("over the last the last 349 days") and made
 * the summary line 45 px too wide for a 390 px viewport.
 */
function windowText(
  intervalId: ChartIntervalId,
  source: 'CoinGecko' | 'Coinbase' | 'DefiLlama' | undefined,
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
    // Iter59: a one-day span read "1 days" and a malformed
    // span could read "0 days" or negative; only a real span
    // under a year names itself, singular kept.
    if (spanDays >= 1 && spanDays < 360) {
      const label = spanDays === 1 ? '1 day' : `${spanDays} days`;
      return { title: label, summary: label };
    }
  }
  return { title: interval.title, summary: interval.summary };
}

function formatPointTime(timeMs: number): string {
  const date = new Date(timeMs);
  // Iter60: a malformed point stamp read "NaN Invalid Date,
  // NaN:NaN"; name the time unknown instead.
  if (!Number.isFinite(timeMs) || Number.isNaN(date.getTime())) {
    return 'unknown time';
  }
  const month = date.toLocaleString('en-GB', { month: 'short' });
  const hours = String(date.getHours()).padStart(2, '0');
  const minutes = String(date.getMinutes()).padStart(2, '0');
  // Iter62: a point from another year names it, instead of
  // reading as this year's date.
  const year =
    date.getFullYear() === new Date().getFullYear()
      ? ''
      : ` ${date.getFullYear()}`;
  return `${date.getDate()} ${month}${year}, ${hours}:${minutes}`;
}

function formatAxisLabel(timeMs: number, intervalId: ChartIntervalId): string {
  const date = new Date(timeMs);
  if (!Number.isFinite(timeMs) || Number.isNaN(date.getTime())) return '—';
  if (intervalId === '24h') {
    const hours = String(date.getHours()).padStart(2, '0');
    const minutes = String(date.getMinutes()).padStart(2, '0');
    return `${hours}:${minutes}`;
  }
  const month = date.toLocaleString('en-GB', { month: 'short' });
  // Iter62: an axis end from another year names it.
  const year =
    date.getFullYear() === new Date().getFullYear()
      ? ''
      : ` ${date.getFullYear()}`;
  return `${date.getDate()} ${month}${year}`;
}

function formatUpdatedTime(fetchedAtMs: number): string {
  // Iter60: a malformed persisted stamp read "Updated Invalid
  // Date"; name the time unknown instead.
  const date = new Date(fetchedAtMs);
  if (!Number.isFinite(fetchedAtMs) || Number.isNaN(date.getTime())) {
    return 'at an unknown time';
  }
  return date.toLocaleTimeString('en-GB', {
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
  // Lane 2A: the last point a TAP selected. The tap toggles
  // against this, not against the current selection — a desktop
  // click is always preceded by a mouse move, and that move
  // already hover-selected this very point; toggling against the
  // selection would clear the point the click just landed on.
  const lastTappedIndexRef = useRef<number | null>(null);
  // Lane 2A: the footer ages. A snapshot older than the 10-minute
  // quote-age bar reads "· stale" — the clock time alone never said
  // so. The 60 s tick only re-renders; it fetches nothing, so the
  // price budget is untouched.
  const [nowMs, setNowMs] = useState(() => Date.now());
  useEffect(() => {
    const timer = setInterval(() => {
      if (!document.hidden) setNowMs(Date.now());
    }, 60_000);
    return () => clearInterval(timer);
  }, []);
  // S2: one fetched window is cached per mount, keyed by asset and
  // interval — toggling 7D to 30D and back costs one call per
  // interval, not one per toggle. Refresh deletes the current
  // entry so it refetches instead of serving the cache.
  const cacheRef = useRef(new Map<string, ChartReady>());
  // A manual Refresh bypasses the fresh persisted copy once.
  const bypassPersistedRef = useRef(false);
  const requestRef = useRef(0);
  const intervalButtonRefs = useRef<Array<HTMLButtonElement | null>>([]);
  const svgRef = useRef<SVGSVGElement | null>(null);
  // Lane 2B: the plot wrapper, for the tap-elsewhere dismiss below.
  const plotWrapRef = useRef<HTMLDivElement | null>(null);
  // Lane 2B: a tap selects on pointerup, not pointerdown — a scroll
  // drag starting on the plot fires pointerdown too, and selecting
  // there popped a tooltip up behind a scroll. The down position is
  // kept so pointerup can tell a tap (moved < 10 px) from a drag.
  const downPosRef = useRef<{ x: number; y: number } | null>(null);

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
      // Lane 2A: a cached window is still a different window — the
      // inspected point from the last interval does not exist here.
      setSelectedIndex(null);
      lastTappedIndexRef.current = null;
      setState(cached);
      return;
    }
    // Persisted last-good window: fresh serves with no call at
    // all; stale renders now (footer labels it stale) and the
    // refresh below replaces it — or keeps it on failure.
    const persisted = readPersistedChart(cacheKey);
    const bypassPersisted = bypassPersistedRef.current;
    bypassPersistedRef.current = false;
    if (
      persisted !== null &&
      !bypassPersisted &&
      !isChartStale(persisted.fetchedAtMs, Date.now())
    ) {
      cacheRef.current.set(cacheKey, persisted);
      setSelectedIndex(null);
      lastTappedIndexRef.current = null;
      setState(persisted);
      return;
    }
    // A slow fetch for the previous interval must not overwrite the
    // new one: only the latest request applies its result.
    const requestId = ++requestRef.current;
    setState(persisted ?? { status: 'loading' });
    setSelectedIndex(null);
    lastTappedIndexRef.current = null;
    void fetchPriceHistory(
      globalThis.fetch,
      coingeckoId,
      interval.days,
      undefined,
      // Manual Refresh/Retry bypasses the host cooldown once.
      { bypassCooldown: bypassPersisted },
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
        writePersistedChart(cacheKey, ready);
        setState(ready);
      } else if (persisted !== null) {
        // Refresh failed: keep the stale line, labelled stale by
        // its fetched-at time, instead of an error screen.
        cacheRef.current.set(cacheKey, persisted);
        setState(persisted);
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
    void fetchCoinMarketStats(globalThis.fetch, coingeckoId, {
      bypassCooldown: statsReloadCount > 0,
    }).then(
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

  // Lane 2B: on a touch-only device there is no hover — the hint
  // says "Tap a point…" instead of "Hover or tap…". matchMedia is
  // absent in jsdom, so the hook defaults to the hover copy there.
  const [coarsePointer, setCoarsePointer] = useState<boolean>(() =>
    typeof window.matchMedia === 'function'
      ? window.matchMedia('(hover: none)').matches
      : false,
  );
  useEffect(() => {
    if (typeof window.matchMedia !== 'function') return;
    const query = window.matchMedia('(hover: none)');
    const onChange = (): void => setCoarsePointer(query.matches);
    query.addEventListener('change', onChange);
    return () => query.removeEventListener('change', onChange);
  }, []);

  // Lane 2B: tapping anywhere outside the plot dismisses the
  // inspected point (tap-again already did). The listener runs on
  // document after the plot's own pointerdown, so a tap on the plot
  // is skipped by the containment check and keeps its point.
  useEffect(() => {
    function onDocumentPointerDown(event: PointerEvent): void {
      if (plotWrapRef.current?.contains(event.target as Node)) return;
      lastTappedIndexRef.current = null;
      setSelectedIndex(null);
    }
    document.addEventListener('pointerdown', onDocumentPointerDown);
    return () =>
      document.removeEventListener('pointerdown', onDocumentPointerDown);
  }, []);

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
    // Lane 2A: 5% of the price span as headroom, so the extremes
    // never touch the plot edge (chart-creation-foundations: a line
    // chart may start at min − 5%). The chips below still show the
    // true min/max — only the drawing scale is padded.
    const paddedMin = min - span * 0.05;
    const paddedMax = max + span * 0.05;
    const paddedSpan = paddedMax - paddedMin;
    const firstTime = plotted[0]?.timeMs ?? 0;
    const lastTime = plotted[plotted.length - 1]?.timeMs ?? 0;
    const timeSpan = lastTime - firstTime;
    const coords = plotted.map((point, index) => {
      // Lane 2A: x follows the point's time, not its index — the
      // Coinbase fallback can have uneven gaps, and index spacing
      // would stretch them into even steps. (CoinGecko points are
      // near-even, so nothing moves there.)
      const x =
        timeSpan > 0
          ? pad + ((point.timeMs - firstTime) / timeSpan) * (width - pad * 2)
          : pad + (index / (plotted.length - 1)) * (width - pad * 2);
      const y =
        paddedSpan === 0
          ? height / 2
          : height -
            pad -
            ((point.price - paddedMin) / paddedSpan) * (height - pad * 2);
      return { x, y };
    });
    const last = coords[coords.length - 1];
    const firstCoord = coords[0];
    if (last === undefined || firstCoord === undefined) return null;
    return {
      points: coords
        .map((coord) => `${coord.x.toFixed(1)},${coord.y.toFixed(1)}`)
        .join(' '),
      // Lane 2A: a faint ink wash under the line (currentColor at
      // 6% — no new colour), the filled-area read top-tier wallets
      // use; it also makes a sparse fallback line look deliberate
      // rather than thin. The baseline sits on the bottom pad.
      area:
        `M ${firstCoord.x.toFixed(1)},${(height - pad).toFixed(1)} ` +
        coords
          .map((coord) => `L ${coord.x.toFixed(1)},${coord.y.toFixed(1)}`)
          .join(' ') +
        ` L ${last.x.toFixed(1)},${(height - pad).toFixed(1)} Z`,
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
  // R14 (Lane B): the mid axis label sits at the temporal midpoint of
  // the window — the point closest to (first + last) / 2 — not the
  // middle index, which for an unevenly sampled series is not the
  // temporal midpoint of the range.
  const midPoint =
    first !== undefined && lastPoint !== undefined
      ? plotted.reduce((best, point) =>
          Math.abs(point.timeMs - (first.timeMs + lastPoint.timeMs) / 2) <
          Math.abs(best.timeMs - (first.timeMs + lastPoint.timeMs) / 2)
            ? point
            : best,
        )
      : undefined;
  const periodChange =
    first !== undefined &&
    lastPoint !== undefined &&
    first.price > 0
      ? formatChangePct(((lastPoint.price - first.price) / first.price) * 100)
      : null;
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
    bypassPersistedRef.current = true;
    setReloadCount((count) => count + 1);
    setStatsReloadCount((count) => count + 1);
  }

  // Lane 2A: x is time-based, so the nearest point is the nearest
  // in time — index math would mis-pick where the provider's
  // spacing is uneven. A linear scan is cheap: at most 1,000
  // points, one per pointer event.
  function nearestIndexAt(clientX: number): number | null {
    const svg = svgRef.current;
    if (svg === null || plotted.length === 0) return null;
    const rect = svg.getBoundingClientRect();
    if (rect.width <= 0) return null;
    // The svg stretches its viewBox to the element
    // (preserveAspectRatio="none"), so the plotted line spans the
    // full element width and the tap maps straight off the element
    // rect. 1B-F31's letterbox mapping applied to the old meet
    // geometry; with the stretch there is no letterbox to correct
    // for.
    const ratio = Math.min(
      1,
      Math.max(0, (clientX - rect.left) / rect.width),
    );
    const firstTime = plotted[0]?.timeMs ?? 0;
    const lastTime = plotted[plotted.length - 1]?.timeMs ?? 0;
    const targetTime = firstTime + ratio * (lastTime - firstTime);
    let best = 0;
    let bestGap = Number.POSITIVE_INFINITY;
    for (let index = 0; index < plotted.length; index += 1) {
      const gap = Math.abs((plotted[index]?.timeMs ?? 0) - targetTime);
      if (gap < bestGap) {
        bestGap = gap;
        best = index;
      }
    }
    return best;
  }

  function selectPointAt(clientX: number): void {
    const index = nearestIndexAt(clientX);
    if (index === null) return;
    // Tapping the selected point again clears the tooltip — judged
    // against the last tap, so a hover-selected point survives the
    // click that lands on it (see lastTappedIndexRef above).
    if (lastTappedIndexRef.current === index) {
      lastTappedIndexRef.current = null;
      setSelectedIndex(null);
    } else {
      lastTappedIndexRef.current = index;
      setSelectedIndex(index);
    }
  }

  // Lane 2B: a tap is a pointerdown + pointerup that barely moved.
  // Selecting here (on pointerup) instead of on pointerdown keeps a
  // scroll drag from inspecting a point it only swiped past; a real
  // tap still selects, and a desktop click — down + up with no move —
  // behaves exactly as before.
  function onPlotPointerUp(event: React.PointerEvent): void {
    const down = downPosRef.current;
    downPosRef.current = null;
    if (down === null) return;
    const moved = Math.hypot(
      event.clientX - down.x,
      event.clientY - down.y,
    );
    if (moved >= 10) return;
    selectPointAt(event.clientX);
  }

  // Lane 2A: desktop hover inspects without a tap — moving the
  // mouse over the plot follows the nearest point, leaving the plot
  // clears it. Touch keeps the tap toggle above (pointerType guard).
  function hoverPointAt(clientX: number): void {
    const index = nearestIndexAt(clientX);
    if (index === null) return;
    setSelectedIndex(index);
  }

  function onChartKeyDown(event: React.KeyboardEvent): void {
    if (plotted.length === 0) return;
    if (event.key === 'ArrowRight' || event.key === 'ArrowLeft') {
      event.preventDefault();
      lastTappedIndexRef.current = null;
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
      lastTappedIndexRef.current = null;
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
  // with the window so the two are never confused. Lane 2A: the
  // rail always renders the same four rows once the chart is ready
  // — a figure the provider did not send reads "Not available"
  // (still loading reads "Loading…") instead of vanishing, so the
  // rail keeps its shape between fresh, loading and degraded
  // states. Nothing here is a fabricated zero.
  const statRows: Array<{ label: string; value: string }> =
    state.status === 'ready'
      ? statsState.status === 'ok'
        ? [
            {
              label: '24h High',
              value:
                statsState.stats.high24h !== undefined
                  ? formatUnitPriceUsd(String(statsState.stats.high24h))
                  : 'Not available',
            },
            {
              label: '24h Low',
              value:
                statsState.stats.low24h !== undefined
                  ? formatUnitPriceUsd(String(statsState.stats.low24h))
                  : 'Not available',
            },
            {
              label: '24h Volume',
              value:
                statsState.stats.volume24hUsd !== undefined
                  ? formatCompactUsd(statsState.stats.volume24hUsd)
                  : 'Not available',
            },
            {
              label: 'Market cap',
              value:
                statsState.stats.marketCapUsd !== undefined
                  ? formatCompactUsd(statsState.stats.marketCapUsd)
                  : 'Not available',
            },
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
              {
                label: '24h Volume',
                value:
                  statsState.status === 'loading'
                    ? 'Loading…'
                    : 'Not available',
              },
              {
                label: 'Market cap',
                value:
                  statsState.status === 'loading'
                    ? 'Loading…'
                    : 'Not available',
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
          Price · {windowTitle}
        </h2>
        <Button
          type="button"
          variant="secondary"
          size="sm"
          disabled={state.status === 'loading' || coingeckoId === null}
          onClick={refresh}
        >
          Refresh chart
        </Button>
      </div>
      <div
        role="group"
        aria-label="Chart interval"
        onKeyDown={onIntervalKeyDown}
        className="inline-flex max-w-full flex-wrap rounded-flat border border-ink"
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
                  ? 'h-11 min-w-11 shrink-0 border-r border-ink bg-sun px-3 text-sm font-semibold text-ink last:border-r-0'
                  : 'h-11 min-w-11 shrink-0 border-r border-ink bg-paper px-3 text-sm font-semibold text-ink last:border-r-0 hover:bg-sun/60'
              }
            >
              {candidate.label}
            </button>
          );
        })}
      </div>
      {state.status === 'loading' ? (
        <Skeleton
          className="h-[280px] w-full"
          label="Loading price chart…"
        />
      ) : state.status === 'unavailable' ? (
        <p className="text-base text-ink">
          No chart data yet.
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
          No chart data yet.
        </p>
      ) : (
        <div>
          <div className="space-y-2">
            <div className="relative">
              <div
                ref={plotWrapRef}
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
                  className="h-[280px] w-full touch-pan-y text-ink"
                  preserveAspectRatio="none"
                  onPointerDown={(event) => {
                    downPosRef.current = {
                      x: event.clientX,
                      y: event.clientY,
                    };
                  }}
                  onPointerUp={onPlotPointerUp}
                  onPointerCancel={() => {
                    downPosRef.current = null;
                  }}
                  onPointerMove={(event) => {
                    if (event.pointerType === 'mouse') {
                      hoverPointAt(event.clientX);
                    }
                  }}
                  onPointerLeave={(event) => {
                    downPosRef.current = null;
                    if (event.pointerType === 'mouse') {
                      lastTappedIndexRef.current = null;
                      setSelectedIndex(null);
                    }
                  }}
                >
                  <path
                    d={geometry.area}
                    fill="currentColor"
                    fillOpacity="0.06"
                  />
                  <polyline
                    points={geometry.points}
                    fill="none"
                    stroke="currentColor"
                    strokeWidth="2"
                    strokeLinejoin="round"
                    strokeLinecap="round"
                    vectorEffect="non-scaling-stroke"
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
            <div className="flex justify-between text-xs tabular-nums text-panel-text-muted">
              <span>{formatAxisLabel(first.timeMs, intervalId)}</span>
              {midPoint !== undefined ? (
                <span>{formatAxisLabel(midPoint.timeMs, intervalId)}</span>
              ) : null}
              <span>{formatAxisLabel(lastPoint.timeMs, intervalId)}</span>
            </div>
            <p aria-live="polite" className="text-sm tabular-nums text-ink">
              {selectedPoint !== undefined
                ? `${formatUnitPriceUsd(String(selectedPoint.price))} · ${formatPointTime(selectedPoint.timeMs)}`
                : coarsePointer
                  ? 'Tap a point.'
                  : 'Hover or tap a point.'}
            </p>
            <p className="text-base tabular-nums text-ink">
              {/* Lane 2B: the price pair is one nowrap unit, and the
                  space before the change parenthetical sits OUTSIDE
                  its nowrap span. The old layout glued the last
                  price to the parenthetical (its leading space was
                  inside the span), so the line broke after "→" and
                  the 1Y Coinbase line ran 45 px past a 390 px
                  viewport; the pair itself dangled "→" at line end
                  on 7D too. F5's rule stands: the parenthetical
                  never splits — the line breaks before "(" instead. */}
              <span className="whitespace-nowrap">
                {formatUnitPriceUsd(String(first.price))}
                {' → '}
                {formatUnitPriceUsd(String(lastPoint.price))}
              </span>
              {periodChange !== null ? (
                <>
                  {' '}
                  <span className="whitespace-nowrap">
                    {'('}
                    {/* S1: the direction glyph (▲ up, ▼ down, none
                        flat), aria-hidden — the +/- sign already says
                        the direction to assistive tech. */}
                    {`${periodChange} over ${windowSummary})`}
                  </span>
                </>
              ) : null}
            </p>
          </div>
          {statRows.length > 0 ? (
            <div className="mt-3">
              <dl className="mt-2 grid grid-cols-2 gap-x-4 gap-y-2 lg:flex lg:flex-col lg:gap-2">
                {statRows.map((row) => (
                  <div
                    key={row.label}
                    className="space-y-0.5 lg:flex lg:items-baseline lg:justify-between lg:gap-2 lg:space-y-0"
                  >
                    <dt className="text-sm whitespace-nowrap text-panel-text-muted">
                      {row.label}
                    </dt>
                    <dd className="text-sm font-semibold tabular-nums text-ink">
                      {row.value}
                    </dd>
                  </div>
                ))}
              </dl>
              {statsState.status === 'error' ||
              statsState.status === 'unavailable' ? (
                <p className="mt-2 text-sm text-panel-text-muted">
                  {`24h figures unavailable — ${windowTitle} range shown.`}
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
          honest staleness label, not a pulsing dot. Lane 2A: once
          the snapshot passes the 10-minute quote-age bar the line
          says "· stale" too — the 60 s tick above keeps it honest
          without fetching anything. */}
      {state.status === 'ready' ? (
        <p className="text-sm leading-5 text-panel-text-muted">
          {`Updated ${formatUpdatedTime(state.fetchedAtMs)} · ${state.source}${isChartStale(state.fetchedAtMs, nowMs) ? ' · stale' : ''}`}
        </p>
      ) : null}
    </section>
  );
}
