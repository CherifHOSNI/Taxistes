// k6 load test of the API (TODO.md "test de charge k6 des limites de débit"). Two parts:
//  - reads: the public map, ranking and taxonomy under a steady arrival rate, with latency thresholds;
//  - limits: bursts on the capped write endpoints, checking that exactly the configured number gets through
//    and that the rest gets 429 with Retry-After, per network address and per install.
//
// Run it against a staging stack, never production: the limits part sends real reports.
//   docker run --rm -i --network host -e BASE_URL=http://localhost:8097 grafana/k6:1.3.0 run - < infra/load/rate-limits.js
// Limits are read from the env so they match the backend's (TAXISTES_*_MAX_PER_HOUR_*). Buckets last an hour
// in the API's memory: a second run within the hour sees fewer accepted calls, which still passes.
import http from 'k6/http';
import { check } from 'k6';
import { Counter } from 'k6/metrics';

const BASE = (__ENV.BASE_URL || 'http://localhost:8080').replace(/\/$/, '');
const REPORTS_PER_IP = Number(__ENV.REPORTS_PER_IP || 20);
const REPORTS_PER_INSTALL = Number(__ENV.REPORTS_PER_INSTALL || 10);
const AUTH_PER_IP = Number(__ENV.AUTH_PER_IP || 60);
const READ_RATE = Number(__ENV.READ_RATE || 50); // requests per second

const RUN = Date.now();
const accepted = new Counter('limited_calls_let_through');
const limited = new Counter('limited_calls_429');

export const options = {
  // a local stack behind Caddy's internal CA (infra/prod README, "Try it locally")
  insecureSkipTLSVerify: __ENV.INSECURE === '1',
  scenarios: {
    reads: {
      executor: 'constant-arrival-rate',
      exec: 'reads',
      rate: READ_RATE,
      timeUnit: '1s',
      duration: __ENV.READ_DURATION || '1m',
      preAllocatedVUs: 20,
      maxVUs: 200,
    },
    limits: { executor: 'shared-iterations', exec: 'limits', vus: 1, iterations: 1, startTime: '5s' },
  },
  thresholds: {
    'http_req_duration{kind:read}': ['p(95)<500', 'p(99)<1500'],
    'http_req_failed{kind:read}': ['rate<0.01'],
    'checks{part:limits}': ['rate==1'],
  },
};

const BOXES = [
  '10.10,36.75,10.30,36.90', // Tunis
  '10.55,35.78,10.70,35.88', // Sousse
  '10.70,34.70,10.80,34.78', // Sfax
  '7.5,30.2,11.6,37.6', // all of Tunisia
];
const HEADERS = { 'Accept-Language': 'fr', 'X-Client-Platform': 'WEB' };

export function reads() {
  const box = BOXES[Math.floor(Math.random() * BOXES.length)];
  const pick = Math.random();
  const url = pick < 0.5 ? `${BASE}/api/v1/reports?bbox=${box}`
    : pick < 0.7 ? `${BASE}/api/v1/reports/heatmap?bbox=${box}&zoom=11`
    : pick < 0.85 ? `${BASE}/api/v1/taxis/ranking`
    : `${BASE}/api/v1/incident-types`;
  const res = http.get(url, { headers: HEADERS, tags: { kind: 'read' } });
  check(res, { 'read is 200': (r) => r.status === 200 }, { part: 'reads' });
}

function uuid() {
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
    const r = (Math.random() * 16) | 0;
    return (c === 'x' ? r : (r & 0x3) | 0x8).toString(16);
  });
}

/** Sends `count` calls and returns how many were let through (anything but 429). */
function burst(count, send) {
  let through = 0;
  let sawRetryAfter = true;
  for (let i = 0; i < count; i++) {
    const res = send(i);
    if (res.status === 429) {
      limited.add(1);
      sawRetryAfter = sawRetryAfter && Number(res.headers['Retry-After']) > 0;
    } else {
      accepted.add(1);
      through++;
    }
  }
  return { through, sawRetryAfter };
}

const report = (installId) => http.post(`${BASE}/api/v1/reports`, JSON.stringify({ incidentType: 'SMOKING' }), {
  headers: { ...HEADERS, 'Content-Type': 'application/json', 'X-Install-Id': installId, 'X-Client-Platform': 'ANDROID' },
  tags: { kind: 'limited' },
});

export function limits() {
  // per install: one install id, fewer calls than the address cap
  const install = burst(REPORTS_PER_INSTALL + 3, () => report('k6-one-install-' + RUN));
  check(install, {
    [`at most ${REPORTS_PER_INSTALL} reports per install`]: (b) => b.through <= REPORTS_PER_INSTALL,
    'the install is then refused, with Retry-After': (b) => b.through < REPORTS_PER_INSTALL + 3 && b.sawRetryAfter,
  }, { part: 'limits' });

  // per address: a new install id each time, so only the address cap applies
  const address = burst(REPORTS_PER_IP + 3, () => report(uuid()));
  check(address, {
    [`at most ${REPORTS_PER_IP} reports per address`]: (b) => b.through + install.through <= REPORTS_PER_IP,
    'the address is then refused': (b) => b.through < REPORTS_PER_IP + 3 && b.sawRetryAfter,
  }, { part: 'limits' });

  // auth endpoints share one cap per address
  const auth = burst(AUTH_PER_IP + 3, () => http.post(`${BASE}/api/v1/auth/challenge`, null,
    { headers: HEADERS, tags: { kind: 'limited' } }));
  check(auth, {
    [`at most ${AUTH_PER_IP} auth calls per address`]: (b) => b.through <= AUTH_PER_IP,
    'auth is then refused': (b) => b.through < AUTH_PER_IP + 3 && b.sawRetryAfter,
  }, { part: 'limits' });

  // reads are never capped, even from a refused address
  check(http.get(`${BASE}/api/v1/incident-types`, { headers: HEADERS }), {
    'reads still work after the caps': (r) => r.status === 200,
  }, { part: 'limits' });
}
