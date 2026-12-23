import ws from 'k6/ws';
import http from 'k6/http';
import { check } from 'k6';

export const options = {
  vus: 50,
  duration: '30s',
};

const BASE_HTTP = __ENV.BASE_HTTP || 'http://localhost:8080';
const BASE_WS = __ENV.BASE_WS || 'ws://localhost:8080/ws';
const MATCH_ID = __ENV.MATCH_ID || 'demo';

export function setup() {
  const res = http.get(`${BASE_HTTP}/api/matches`);
  const body = res.json();
  const demo = body.matches.find((m) => m.id === MATCH_ID);
  return { startSeq: demo ? demo.lastSeq : 0 };
}

export default function (data) {
  const url = `${BASE_WS}?matchId=${MATCH_ID}&since=${data.startSeq}`;
  const seen = new Set();
  let duplicates = 0;

  const res = ws.connect(url, {}, (socket) => {
    socket.on('message', (raw) => {
      const msg = JSON.parse(raw);
      if (msg.type === 'ball') {
        if (seen.has(msg.seq)) {
          duplicates += 1;
        }
        seen.add(msg.seq);
      }
    });

    socket.setTimeout(() => {
      socket.close();
    }, 25000);
  });

  check(res, {
    'WS handshake 101': (r) => r && r.status === 101,
    'Zero duplicate balls': () => duplicates === 0,
  });
}
