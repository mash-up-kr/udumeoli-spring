import http from 'k6/http';
import { check, fail } from 'k6';
import { Rate, Trend } from 'k6/metrics';
import { SharedArray } from 'k6/data';

export const baseURL = (__ENV.BASE_URL || 'https://dev-pinnned.duckdns.org').replace(/\/$/, '');
if (!/^https:\/\/dev-pinnned\.duckdns\.org$/.test(baseURL)) {
  throw new Error('This test is restricted to the development API');
}
export const fixtures = new SharedArray('users', () => {
  const manifest = JSON.parse(open(__ENV.FIXTURES || './.runtime/fixtures.json'));
  if (manifest.baseUrl !== baseURL || !manifest.users.length || manifest.users.some((u) => u.deleted || !u.token)) {
    throw new Error('Prepare a fresh development fixture manifest');
  }
  return manifest.users;
});
export const graphqlErrors = new Rate('graphql_errors');
export const apiTime = new Trend('api_time', true);
export function user(vu) {
  if (vu > fixtures.length) fail('Create at least as many fixture users as VUs');
  return fixtures[vu - 1];
}
export function gql(token, name, query, variables = {}) {
  const response = http.post(`${baseURL}/graphql`, JSON.stringify({ query, variables }), {
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
    tags: { name, operation: name }, timeout: '10s',
  });
  let body;
  try { body = response.json(); } catch (_) { body = {}; }
  const ok = response.status === 200 && body.data && !body.errors;
  graphqlErrors.add(!ok, { operation: name });
  apiTime.add(response.timings.duration, { operation: name });
  check(response, { [`${name} succeeds`]: () => Boolean(ok) });
  return ok ? body.data : null;
}
export const thresholds = {
  graphql_errors: [{ threshold: 'rate<0.01', abortOnFail: true, delayAbortEval: '20s' }],
  http_req_failed: ['rate<0.01'],
  api_time: ['p(95)<1500'],
};
