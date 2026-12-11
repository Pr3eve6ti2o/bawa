/**
 * Price-feed demo: live BTC/USDT and SOL/USDT ticks from Binance
 * (miniTicker), Bybit (tickers) and OKX (tickers), keyless, with
 * per-venue latency p50/p95. Run: node tools/price-feed-demo.mjs
 * Optional seconds argument, default 12.
 *
 * Public market data only, one short-lived connection per venue,
 * well inside published limits. The memecoin pool leg is not in
 * this demo: it stays off until the owner confirms a demo token
 * whose Raydium v4 pool clears the $50,000 liquidity floor (the
 * best Bonk pool measured $18,867 on 2026-12-11). See
 * docs/PRICE-FEED.md.
 */
const seconds = Number(process.argv[2] ?? 12);
const deadline = Date.now() + seconds * 1000;
const stats = new Map();

function record(venue, symbol, price, exchangeTsMs) {
  const latency = Math.max(0, Date.now() - exchangeTsMs);
  let entry = stats.get(venue);
  if (!entry) {
    entry = { count: 0, latencies: [], last: {} };
    stats.set(venue, entry);
  }
  entry.count += 1;
  entry.latencies.push(latency);
  entry.last[symbol] = price;
}

function connect(url, onOpen, onMessage) {
  const socket = new WebSocket(url);
  socket.onopen = () => onOpen(socket);
  socket.onmessage = (event) => {
    try {
      onMessage(JSON.parse(event.data));
    } catch {
      // Malformed frame: dropped, demo continues.
    }
  };
  socket.onerror = () => {};
  return socket;
}

const sockets = [
  connect(
    'wss://data-stream.binance.vision/stream?streams=btcusdt@miniTicker/solusdt@miniTicker',
    () => {},
    (frame) => {
      if (frame.data?.e === '24hrMiniTicker') {
        record('binance', frame.data.s, frame.data.c, frame.data.E);
      }
    },
  ),
  connect(
    'wss://stream.bybit.com/v5/public/spot',
    (socket) =>
      socket.send(
        JSON.stringify({
          op: 'subscribe',
          args: ['tickers.BTCUSDT', 'tickers.SOLUSDT'],
        }),
      ),
    (frame) => {
      if (frame.topic?.startsWith('tickers.') && frame.data?.lastPrice) {
        record('bybit', frame.data.symbol, frame.data.lastPrice, frame.ts);
      }
    },
  ),
  connect(
    'wss://ws.okx.com:8443/ws/v5/public',
    (socket) =>
      socket.send(
        JSON.stringify({
          op: 'subscribe',
          args: [
            { channel: 'tickers', instId: 'BTC-USDT' },
            { channel: 'tickers', instId: 'SOL-USDT' },
          ],
        }),
      ),
    (frame) => {
      for (const row of frame.data ?? []) {
        if (row.last) record('okx', row.instId, row.last, Number(row.ts));
      }
    },
  ),
];

function percentile(values, p) {
  if (values.length === 0) return null;
  const sorted = [...values].sort((a, b) => a - b);
  return sorted[Math.min(sorted.length - 1, Math.floor((p / 100) * sorted.length))];
}

const timer = setInterval(() => {
  if (Date.now() < deadline) return;
  clearInterval(timer);
  for (const socket of sockets) socket.close();
  for (const [venue, entry] of stats) {
    console.log(
      venue +
        ' ticks=' +
        entry.count +
        ' latency p50=' +
        percentile(entry.latencies, 50) +
        'ms p95=' +
        percentile(entry.latencies, 95) +
        'ms last=' +
        JSON.stringify(entry.last),
    );
  }
  process.exit(0);
}, 250);
