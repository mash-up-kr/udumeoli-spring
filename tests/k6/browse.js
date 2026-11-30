import { sleep } from 'k6';
import { user, gql, thresholds } from './common.js';

export const options = {
  scenarios: { browse: { executor: 'constant-vus', vus: Number(__ENV.VUS || 10), duration: __ENV.DURATION || '1m', gracefulStop: '15s' } },
  thresholds: {
    ...thresholds,
    'api_time{operation:me}': ['p(95)<1500'],
    'api_time{operation:myParties}': ['p(95)<1500'],
    'api_time{operation:partyMapOverview}': ['p(95)<1500'],
    'api_time{operation:partyVisitedRegions}': ['p(95)<1500'],
    'api_time{operation:partyTripInRegion}': ['p(95)<1500'],
  },
  summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};
const pause = () => sleep((2 + Math.random()) * Number(__ENV.THINK_SCALE || 1));
export default function () {
  const u = user(__VU);
  gql(u.token, 'me', 'query { me { id nickname profileImage } }');
  gql(u.token, 'myParties', 'query { myParties { id name inviteCode owner { id nickname } members { id nickname } } }');
  pause();
  gql(u.token, 'partyMapOverview', `query($p:ID!){ partyMapOverview(partyId:$p){ memberCount country {regionCode regionCount recordedMemberCount hasUnrecordedTrip} provinces {regionCode regionName regionCount} municipalities {regionCode regionName regionCount recordedMemberCount hasUnrecordedTrip} } }`, {p:u.partyId});
  pause();
  gql(u.token, 'partyVisitedRegions', 'query($p:ID!){ partyVisitedRegions(partyId:$p){regionCode regionName memberCount recordedMemberCount hasUnrecordedTrip slots {member {id nickname} image {id thumbnailUrl}}} }', {p:u.partyId});
  pause();
  gql(u.token, 'partyTripInRegion', 'query($p:ID!,$r:String!){partyTripInRegion(partyId:$p,regionCode:$r){id regionName records {member {id nickname} recorded keyword comment image {id thumbnailUrl}}}}', {p:u.partyId,r:u.regionCode});
  pause();
  if (Math.random() < Number(__ENV.MUTATION_RATE || 0)) {
    gql(u.token, 'recordTrip', 'mutation($x:RecordTripInput!){recordTrip(input:$x){id records{member{id} keyword comment}}}', {
      x: {tripId:u.tripIds[0], keyword:'PHOTO', image:{imageId:u.imageId}, comment:'k6 record update'},
    });
  }
}
