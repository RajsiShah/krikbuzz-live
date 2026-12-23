// Krikbuzz Live — Phase 13: 50-client raw WebSocket load & reconnect-replay verifier
// Uses Node.js 24 built-in WebSocket (zero external dependencies).
// Usage: node load-tests/ws-load-test.mjs

const BASE_HTTP = process.env.BASE_HTTP || 'http://localhost:8080';
const BASE_WS = process.env.BASE_WS || 'ws://localhost:8080/ws';
const MATCH_ID = process.env.MATCH_ID || 'demo';
const TOTAL_CLIENTS = Number(process.env.CLIENTS || 50);
const RECONNECT_COUNT = Number(process.env.RECONNECT_CLIENTS || 10);
const DURATION_MS = Number(process.env.DURATION_MS || 22_000);
const DISCONNECT_AT_MS = Math.floor(DURATION_MS * 0.35);
const RECONNECT_AFTER_MS = 7_500; // Wait long enough for 2+ balls at 3s interval

async function fetchCurrentSeq() {
  const res = await fetch(`${BASE_HTTP}/api/matches`);
  if (!res.ok) throw new Error(`GET /api/matches failed with HTTP ${res.status}`);
  const body = await res.json();
  const match = body.matches.find((m) => m.id === MATCH_ID);
  if (!match) throw new Error(`Match '${MATCH_ID}' not found`);
  return match.lastSeq;
}

function percentile(values, p) {
  if (values.length === 0) return 0;
  const sorted = [...values].sort((a, b) => a - b);
  const idx = Math.min(sorted.length - 1, Math.ceil((p / 100) * sorted.length) - 1);
  return sorted[idx];
}

async function run() {
  const startSeq = await fetchCurrentSeq();
  console.log(`Starting Phase 13 WS load test: matchId=${MATCH_ID} startSeq=${startSeq} clients=${TOTAL_CLIENTS} reconnectors=${RECONNECT_COUNT} durationMs=${DURATION_MS}`);

  const arrivalBySeq = new Map(); // seq -> { firstTs, timestamps[] }
  const clients = [];

  for (let i = 0; i < TOTAL_CLIENTS; i++) {
    clients.push({
      id: i,
      socket: null,
      lastSeq: startSeq,
      seenSeqs: new Set(),
      receivedOrder: [],
      duplicates: 0,
      outOfOrder: 0,
      syncCompletes: 0,
      errors: 0,
      reconnected: false,
    });
  }

  function connectClient(client, sinceSeq) {
    return new Promise((resolve, reject) => {
      const url = `${BASE_WS}?matchId=${encodeURIComponent(MATCH_ID)}&since=${sinceSeq}`;
      const ws = new WebSocket(url);
      client.socket = ws;

      const timer = setTimeout(() => reject(new Error(`Client ${client.id} connect timeout`)), 5000);

      ws.addEventListener('open', () => {
        clearTimeout(timer);
        resolve();
      });

      ws.addEventListener('message', (event) => {
        let msg;
        try {
          msg = JSON.parse(String(event.data));
        } catch {
          client.errors++;
          return;
        }
        if (msg.type === 'sync_complete') {
          client.syncCompletes++;
          if (typeof msg.lastSeq === 'number' && msg.lastSeq > client.lastSeq) {
            client.lastSeq = msg.lastSeq;
          }
          return;
        }
        if (msg.type !== 'ball' || typeof msg.seq !== 'number') {
          return;
        }

        const seq = msg.seq;
        if (client.seenSeqs.has(seq)) {
          client.duplicates++;
          return;
        }
        if (client.receivedOrder.length > 0 && seq <= client.receivedOrder[client.receivedOrder.length - 1]) {
          client.outOfOrder++;
        }
        client.seenSeqs.add(seq);
        client.receivedOrder.push(seq);
        client.lastSeq = seq;

        const now = performance.now();
        // Record fan-out latency only for live deliveries received by non-reconnecting clients
        if (!client.reconnected && seq > startSeq) {
          let bucket = arrivalBySeq.get(seq);
          if (!bucket) {
            bucket = { firstTs: now, deltas: [] };
            arrivalBySeq.set(seq, bucket);
          }
          bucket.deltas.push(now - bucket.firstTs);
        }
      });

      ws.addEventListener('error', () => {
        client.errors++;
      });
    });
  }

  // 1. Connect all 50 clients simultaneously
  await Promise.all(clients.map((c) => connectClient(c, startSeq)));
  console.log(`All ${TOTAL_CLIENTS} WebSocket clients connected.`);

  // 2. Force-disconnect a subset mid-stream, wait for balls to commit, then reconnect with since=lastSeq
  const reconnectTargets = clients.slice(0, RECONNECT_COUNT);
  setTimeout(() => {
    console.log(`Force-disconnecting ${RECONNECT_COUNT} clients for replay test...`);
    for (const c of reconnectTargets) {
      c.reconnected = true;
      try {
        c.socket?.close(1000, 'forced-test-disconnect');
      } catch {
        // ignore
      }
    }
    setTimeout(async () => {
      console.log(`Reconnecting ${RECONNECT_COUNT} clients from their lastSeq...`);
      await Promise.all(reconnectTargets.map((c) => connectClient(c, c.lastSeq)));
    }, RECONNECT_AFTER_MS);
  }, DISCONNECT_AT_MS);

  // 3. Wait for test duration + small drain window
  await new Promise((r) => setTimeout(r, DURATION_MS));

  // Close all cleanly
  for (const c of clients) {
    try {
      c.socket?.close(1000, 'test-complete');
    } catch {
      // ignore
    }
  }

  // 4. Evaluate results across all clients
  const allLiveSeqs = new Set();
  for (const c of clients) {
    for (const s of c.seenSeqs) allLiveSeqs.add(s);
  }
  const expectedSeqs = [...allLiveSeqs].sort((a, b) => a - b);

  let totalMissing = 0;
  let totalDuplicates = 0;
  let totalOutOfOrder = 0;
  let totalErrors = 0;
  let reconnectMissing = 0;

  for (const c of clients) {
    const missing = expectedSeqs.filter((s) => !c.seenSeqs.has(s)).length;
    totalMissing += missing;
    if (c.reconnected) reconnectMissing += missing;
    totalDuplicates += c.duplicates;
    totalOutOfOrder += c.outOfOrder;
    totalErrors += c.errors;
  }

  const allDeltas = [];
  for (const bucket of arrivalBySeq.values()) {
    allDeltas.push(...bucket.deltas);
  }

  const p50 = percentile(allDeltas, 50).toFixed(2);
  const p95 = percentile(allDeltas, 95).toFixed(2);
  const max = percentile(allDeltas, 100).toFixed(2);

  console.log('=== PHASE 13 WS LOAD TEST RESULTS ===');
  console.log(`CLIENTS_TOTAL=${TOTAL_CLIENTS}`);
  console.log(`RECONNECT_CLIENTS=${RECONNECT_COUNT}`);
  console.log(`UNIQUE_BALLS_OBSERVED=${expectedSeqs.length} (${expectedSeqs[0] ?? 'none'}..${expectedSeqs[expectedSeqs.length - 1] ?? 'none'})`);
  console.log(`TOTAL_MISSING=${totalMissing}`);
  console.log(`RECONNECT_MISSING=${reconnectMissing}`);
  console.log(`TOTAL_DUPLICATES=${totalDuplicates}`);
  console.log(`TOTAL_OUT_OF_ORDER=${totalOutOfOrder}`);
  console.log(`TOTAL_ERRORS=${totalErrors}`);
  console.log(`FANOUT_SPREAD_P50_MS=${p50}`);
  console.log(`FANOUT_SPREAD_P95_MS=${p95}`);
  console.log(`FANOUT_SPREAD_MAX_MS=${max}`);

  const passed =
    expectedSeqs.length >= 3 &&
    totalMissing === 0 &&
    totalDuplicates === 0 &&
    totalOutOfOrder === 0 &&
    totalErrors === 0 &&
    Number(p95) < 1000;

  console.log(`RESULT=${passed ? 'PASS' : 'FAIL'}`);
  process.exit(passed ? 0 : 1);
}

run().catch((err) => {
  console.error('LOAD_TEST_ERROR:', err.message);
  process.exit(1);
});
