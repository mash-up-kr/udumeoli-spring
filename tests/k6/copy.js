import { user, gql, thresholds } from './common.js';
import { Trend } from 'k6/metrics';
const copyTime = new Trend('copy_time', true);
export const options = {
  scenarios: { copy: { executor: 'per-vu-iterations', vus: Number(__ENV.VUS || 5), iterations: Number(__ENV.ITERATIONS || 1), maxDuration: '2m' } },
  thresholds: { ...thresholds, copy_time: ['p(95)<3000'] },
  summaryTrendStats: ['avg','med','p(95)','p(99)','max'],
};
export default function () {
  const u = user(__VU);
  const start = Date.now();
  const data = gql(u.token, 'copyParty', 'mutation($c:String!){copyParty(inviteCode:$c){id name members{id}}}', {c:u.inviteCode});
  copyTime.add(Date.now()-start);
  if (data) gql(u.ownerToken, 'deleteCopiedParty', 'mutation($p:ID!){deleteParty(partyId:$p)}', {p:data.copyParty.id});
}
