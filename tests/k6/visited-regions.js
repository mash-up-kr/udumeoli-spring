import { sleep } from 'k6';
import { user, gql, thresholds } from './common.js';

export const options = {
  scenarios: { visited: { executor: 'constant-vus', vus: Number(__ENV.VUS || 10), duration: __ENV.DURATION || '1m', gracefulStop: '15s' } },
  thresholds: { ...thresholds, api_time: ['p(95)<1000'] },
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
};

export default function () {
  const u = user(__VU);
  gql(u.token, 'partyVisitedRegions', 'query($p:ID!){partyVisitedRegions(partyId:$p){regionCode regionName memberCount recordedMemberCount hasUnrecordedTrip slots{member{id nickname} image{id thumbnailUrl}}}}', {p:u.partyId});
  sleep(2 + Math.random());
}
