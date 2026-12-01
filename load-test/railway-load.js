// k6 load test for the railway platform (through the API gateway, over TLS).
//
//   docker run --rm --network railway_default --env-file .env -e SSL_CERT_FILE=/certs/ca.crt \
//     -v "$PWD/certs/ca.crt:/certs/ca.crt:ro" -v "$PWD/load-test:/scripts" grafana/k6:1.8.3 \
//     run /scripts/railway-load.js
//
// It targets the gateway directly inside the Docker network: through the edge, nginx's per-IP limit would
// (correctly) throttle a load generator that is a single IP. Certificates are verified against the internal CA
// (SSL_CERT_FILE). Tokens: Keycloak client-credentials grant for the machine clients railway-dispatcher-bot and
// railway-viewer-bot; their secrets come from the environment (--env-file .env).
//
// Scenarios
//   browse      - read-heavy traffic (viewer): stations, lines, trips, notifications  (constant arrival rate)
//   dispatch    - dispatchers registering trains and driving full trip lifecycles     (ramping VUs)
//   contention  - bursts of dispatchers fighting for the SAME train: exactly one schedule must win per round,
//                 others get 409 -> exercises the pessimistic lock + partial unique index under load
// k6 runtime, not Node: modules and __ENV are provided by k6, and k6 calls the exported options/setup/teardown
/* global __ENV */
// noinspection NpmUsedModulesInstalled,JSUnusedGlobalSymbols
import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { Counter } from 'k6/metrics';
import exec from 'k6/execution';

const BASE = __ENV.BASE_URL || 'https://api-gateway:8443';
const TOKEN_URL = __ENV.TOKEN_URL || 'https://keycloak:8443/auth/realms/railway/protocol/openid-connect/token';
const DURATION = __ENV.DURATION || '60s';
// short per-run id so train numbers never collide with a previous run (max 16 chars)
const RUN = (Date.now() % 46656).toString(36).toUpperCase();

// 409 is an expected business answer (train already booked / illegal transition), not a failure
http.setResponseCallback(http.expectedStatuses({ min: 200, max: 299 }, 409));

const contentionWins = new Counter('contention_wins');
const contentionRejected = new Counter('contention_rejected_409');
const unexpectedStatus = new Counter('unexpected_status');

export const options = {
  scenarios: {
    browse: {
      executor: 'constant-arrival-rate',
      exec: 'browse',
      rate: Number(__ENV.BROWSE_RPS || 60), timeUnit: '1s', duration: DURATION,
      preAllocatedVUs: 30, maxVUs: 150,
    },
    dispatch: {
      executor: 'ramping-vus',
      exec: 'dispatch',
      startVUs: 1,
      stages: [{ duration: '15s', target: 10 }, { duration: DURATION, target: 10 }, { duration: '10s', target: 0 }],
    },
    contention: {
      executor: 'per-vu-iterations',
      exec: 'contention',
      vus: 20, iterations: 5, startTime: '20s', maxDuration: '2m',
    },
  },
  thresholds: {
    'http_req_failed': ['rate<0.01'],                                   // <1% errors (409 excluded)
    'http_req_duration{scenario:browse}': ['p(95)<300', 'p(99)<800'],
    'http_req_duration{scenario:dispatch}': ['p(95)<600'],
    'checks': ['rate>0.99'],
    'unexpected_status': ['count==0'],
    'contention_wins': ['count==5'],                                    // exactly one winner per contested train
  },
};

const json = (token) => ({ headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` } });

function unexpected(res, where) {
  unexpectedStatus.add(1);
  console.warn(`${where}: ${res.request.method} ${res.url} -> ${res.status} ${res.error || ''} ${String(res.body).slice(0, 300)}`);
}

// Keycloak client-credentials grant; access tokens live 5 minutes, longer than the whole test
function login(role) {
  const secret = __ENV[`${role.toUpperCase()}_CLIENT_SECRET`];
  if (!secret) throw new Error(`${role.toUpperCase()}_CLIENT_SECRET not set (run k6 with --env-file .env)`);
  const res = http.post(TOKEN_URL,
    { grant_type: 'client_credentials', client_id: `railway-${role}-bot`, client_secret: secret },
    { tags: { name: 'keycloak token' } });
  check(res, { [`token ${role}`]: (r) => r.status === 200 });
  return res.json('access_token');
}

export function setup() {
  const dispatcher = login('dispatcher');
  // shared trains for the contention scenario: one per round
  const rounds = 5;
  const contested = [];
  for (let i = 0; i < rounds; i++) {
    const number = `CT-${Date.now() % 100000}-${i}`;
    const r = http.post(`${BASE}/api/trains`, JSON.stringify({ number, type: 'INTERCITY', capacity: 500 }), json(dispatcher));
    check(r, { 'contention train created': (x) => x.status === 201 });
    contested.push(number);
  }
  return { viewer: login('viewer'), dispatcher, contested };
}

export function browse(data) {
  const p = json(data.viewer);
  const pick = Math.random();
  let res;
  if (pick < 0.3) res = http.get(`${BASE}/api/stations`, { ...p, tags: { name: 'GET /stations' } });
  else if (pick < 0.55) res = http.get(`${BASE}/api/lines`, { ...p, tags: { name: 'GET /lines' } });
  else if (pick < 0.8) res = http.get(`${BASE}/api/trips?status=SCHEDULED`, { ...p, tags: { name: 'GET /trips' } });
  else res = http.get(`${BASE}/api/notifications?limit=20`, { ...p, tags: { name: 'GET /notifications' } });
  if (!check(res, { 'browse 200': (r) => r.status === 200 })) unexpected(res, 'browse');
}

const LINES = [
  { code: 'L1', middle: 'VINNYTSIA' },
  { code: 'L3', middle: 'POLTAVA-KYI' },
];

export function dispatch(data) {
  const p = json(data.dispatcher);
  const line = LINES[Math.floor(Math.random() * LINES.length)];
  const number = `L${RUN}-${exec.vu.idInTest}-${exec.vu.iterationInScenario}`.slice(0, 16);

  group('trip lifecycle', () => {
    let r = http.post(`${BASE}/api/trains`, JSON.stringify({ number, type: 'REGIONAL', capacity: 300 }),
      { ...p, tags: { name: 'POST /trains' } });
    if (!check(r, { 'train registered': (x) => x.status === 201 || x.status === 409 })) { unexpected(r, 'dispatch'); return; }

    r = http.post(`${BASE}/api/trips`, JSON.stringify({
      trainNumber: number, lineCode: line.code, scheduledDeparture: new Date().toISOString(),
    }), { ...p, tags: { name: 'POST /trips' } });
    if (!check(r, { 'trip scheduled': (x) => x.status === 201 })) { unexpected(r, 'dispatch'); return; }
    const id = r.json('id');

    const steps = [
      ['depart', `${BASE}/api/trips/${id}/depart`, null],
      ['position', `${BASE}/api/trips/${id}/position`, { stationCode: line.middle }],
      ['delay', `${BASE}/api/trips/${id}/delay`, { minutes: 3, reason: 'load test' }],
      ['arrive', `${BASE}/api/trips/${id}/arrive`, null],
    ];
    for (const [name, url, body] of steps) {
      r = http.post(url, body ? JSON.stringify(body) : null, { ...p, tags: { name: `POST /trips/{id}/${name}` } });
      if (!check(r, { [`trip ${name}`]: (x) => x.status === 200 })) unexpected(r, 'dispatch');
    }
  });
  sleep(0.5);
}

// 20 VUs x 5 rounds: in round N all VUs try to book contested[N] at (almost) the same moment
export function contention(data) {
  const round = exec.vu.iterationInScenario;
  const r = http.post(`${BASE}/api/trips`, JSON.stringify({
    trainNumber: data.contested[round], lineCode: 'L1', scheduledDeparture: new Date().toISOString(),
  }), { ...json(data.dispatcher), tags: { name: 'POST /trips (contended)' } });
  if (r.status === 201) contentionWins.add(1);
  else if (r.status === 409) contentionRejected.add(1);
  else unexpected(r, 'contention');
  sleep(1);
}

export function teardown(data) {
  // invariant check: every contested train has exactly one trip
  for (const number of data.contested) {
    const trips = http.get(`${BASE}/api/trips?status=SCHEDULED&train=${number}`, json(data.viewer)).json('content');
    check(trips, { [`train ${number} booked exactly once`]: (t) => t.length === 1 });
  }
}
