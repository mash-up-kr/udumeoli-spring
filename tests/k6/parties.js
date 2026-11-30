import { sleep } from 'k6';
import { user, gql, thresholds } from './common.js';

export const options = {
  scenarios: { parties: { executor: 'constant-vus', vus: Number(__ENV.VUS || 10), duration: __ENV.DURATION || '1m', gracefulStop: '15s' } },
  thresholds: { ...thresholds, api_time: ['p(95)<1000'] },
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
};

export default function () {
  gql(user(__VU).token, 'myParties', 'query { myParties { id name inviteCode owner { id nickname } members { id nickname } } }');
  sleep(2 + Math.random());
}
