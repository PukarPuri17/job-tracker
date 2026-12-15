// k6 load test: 20 signed-in users, each with 60 applications, repeatedly loading their list.
// The companies mix exact sponsor matches, prefix-only matches ("Amazon") and companies with no filings,
// like a real tracker. Run: k6 run -e BASE=http://localhost:8080 loadtest/list.js
import http from 'k6/http';
import exec from 'k6/execution';
import { check, fail } from 'k6';

const BASE = __ENV.BASE || 'http://localhost:8080';
const EXACT = ['Meta Platforms, Inc', 'Apple', 'Best Buy', 'Target', 'Microsoft', 'Google', 'Intel', 'Oracle',
  'Salesforce', 'Cisco', 'IBM', 'Deloitte', 'Accenture', 'Walmart', 'Capital One', 'JPMorgan Chase', 'Adobe',
  'Nvidia', 'Qualcomm', 'Wells Fargo'];
const PREFIX = ['Amazon', 'Goldman', 'Morgan', 'Ernst', 'Tata', 'Infosys', 'Cognizant', 'Bank', 'United', 'General',
  'American', 'Medtronic', 'Optum', 'Thomson', 'Boston', 'Johnson', 'Northrop', 'Lockheed', 'Booz', 'Dell'];

export const options = {
  noCookiesReset: true,   // keep each user's session cookie across iterations (k6 clears it by default)
  scenarios: {
    list: { executor: 'constant-vus', vus: 20, duration: '60s' },
  },
  // Thresholds also make k6 export these per-endpoint numbers in the summary.
  thresholds: {
    'http_req_failed{name:list}': ['rate<0.01'],
    'http_req_duration{name:list}': ['p(95)<10000'],
    'http_reqs{name:list}': ['count>0'],
  },
  summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

function csrf() {
  const c = http.cookieJar().cookiesForURL(BASE)['XSRF-TOKEN'];
  return c ? c[0] : '';
}

function post(path, body) {
  http.get(`${BASE}/api/auth/me`, { tags: { name: 'setup' } });   // makes the server issue a fresh CSRF cookie
  return http.post(`${BASE}${path}`, JSON.stringify(body), {
    headers: { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': csrf() },
    tags: { name: 'setup' },
  });
}

export default function () {
  if (exec.vu.iterationInScenario === 0) {
    const email = `load${exec.vu.idInTest}-${Date.now()}@example.com`;
    const reg = post('/api/auth/register', { email, password: 'load-test-password-1', displayName: 'Load' });
    if (reg.status !== 201) fail(`register ${reg.status} ${reg.body}`);
    for (let i = 0; i < 60; i++) {
      const company = i % 3 === 0 ? EXACT[i % EXACT.length]
        : i % 3 === 1 ? PREFIX[i % PREFIX.length] : `Nonexistent Startup ${i}`;
      const res = post('/api/applications', { company, role: 'Software Engineer', status: 'APPLIED' });
      if (res.status !== 201) fail(`create ${res.status} ${res.body}`);
    }
  }
  const res = http.get(`${BASE}/api/applications`, { tags: { name: 'list' } });
  check(res, { 'list ok': r => r.status === 200 && r.json().length === 60 });
}
