# FE 연동 가이드: 여행 국가·지역별 조회 API

여행 앨범은 **국가 목록 → 선택 국가의 지역 목록 → 지역 상세** 순서로 탐색하며, 각 depth에서 다른 GraphQL 조회를 사용한다. 여기서 depth는 앨범 탐색 단계이며 지도 줌 0~3단계와는 별개다.

이 문서는 국가 계층(V13), 사용자 기본 국가(V14), 아래 GraphQL 필드가 포함된 백엔드를 기준으로 한다.

## 1. 화면별 API 선택

| Depth / 화면 | 사용할 API | 전달할 값 | 반환 단위 |
| --- | --- | --- | --- |
| 0. 여행 국가 목록 | `partyVisitedCountries` | `partyId` | 팟에 기록이 있는 국가당 카드 1개 |
| 1. 선택 국가의 여행 지역 목록 | `partyVisitedRegions` | `partyId`, 선택한 `countryCode` | 그 국가에 기록된 지역 핀당 카드 1개 |
| 2. 지역 상세·사진 뷰어 진입 | `partyTripInRegion` | `partyId`, 선택한 `regionCode` | 해당 지역의 `Trip`과 멤버별 기록 |
| 등록 화면의 하위 지역 선택 | `regions` | 선택한 `countryCode` | 기록 가능한 하위 지역 사전 |

`partyVisitedCountries`는 **팟 전체의 방문 국가 목록**이다. 사용자 기본 국가로 필터링하지 않으며, 신규 등록을 위한 전 세계 국가 선택 목록으로 사용하지 않는다.

`regions`는 기록 유무와 관계없는 지역 사전이다. 여행 기록 목록을 표시할 때는 `partyVisitedRegions`를 사용한다.

모든 요청은 `POST /graphql`로 보낸다. `Authorization: Bearer <accessToken>`이 필요하고, 팟 조회는 팟 멤버만 사용할 수 있다. 국가명·지역명의 언어는 `Accept-Language`로 선택한다.

## 2. Depth 0: 여행 국가 목록

```graphql
query VisitedCountries($partyId: ID!) {
  partyVisitedCountries(partyId: $partyId) {
    countryCode
    countryName
    memberCount
    recordedMemberCount
    hasUnrecordedTrip
    slots {
      member { id nickname }
      image { id originalUrl thumbnailUrl }
    }
  }
}
```

- 한국 지역 기록은 `KR` 카드 하나로 묶인다. 같은 국가의 국가 단위 기록과 도시 기록도 한 국가 카드로 묶인다.
- `slots`는 현재 팟 멤버의 가입 순서다. 같은 멤버가 여러 지역에 사진을 올렸으면 가장 최근에 업로드한 사진 한 장을 선택한다. 촬영일 기준이 아니다.
- `recordedMemberCount`는 사진이 있는 현재 멤버 수다. 같은 사람이 여러 도시를 기록해도 한 명으로 센다.
- `hasUnrecordedTrip`은 그 국가 전체에 내 기록이 하나도 없을 때 `true`다. 일부 도시에 기록하지 않았더라도 다른 지역에 내 기록이 있으면 `false`다.
- 정렬은 국가 안에서 가장 최근에 생성된 핀의 생성 시각 내림차순이다. 사진을 수정한 시각 기준이 아니다.

국가 카드를 누르면 응답의 `countryCode`를 화면 상태나 경로에 보관하고 다음 depth로 전달한다.

## 3. Depth 1: 선택 국가의 여행 지역 목록

```graphql
query VisitedRegions($partyId: ID!, $countryCode: String) {
  partyVisitedRegions(partyId: $partyId, countryCode: $countryCode) {
    regionCode
    regionName
    memberCount
    recordedMemberCount
    hasUnrecordedTrip
    slots {
      member { id nickname }
      image { id originalUrl thumbnailUrl }
    }
  }
}
```

일본 카드를 눌렀다면 다음 변수를 전달한다.

```json
{ "partyId": "123", "countryCode": "JP" }
```

- 한국은 기존 지역 코드와 카드 단위를 유지한다. 예: 서울 `11`, 강릉 `32030`.
- 현재 국가 단위로만 기록하는 해외 국가는 `regionCode: "JP"`처럼 국가 자체의 카드가 반환된다.
- 나중에 도시가 추가되면 기존 국가 미분류 카드와 도시 카드가 함께 반환될 수 있다. 기존 국가 기록은 자동으로 특정 도시로 이동하지 않는다.
- `hasUnrecordedTrip`은 이 지역에 내 기록이 없을 때 `true`다. 국가 카드의 상태로 지역 카드의 상태를 대신 판단하지 않는다.
- 카드·멤버 자리 순서는 서버 응답을 유지한다. 사진이 없는 자리의 `image: null`도 그대로 표시한다.

지역 카드를 누르면 응답의 `regionCode`를 그대로 상세 조회에 전달한다. 국가 코드나 지역 코드의 길이로 화면 depth를 판단하지 않는다.

## 4. Depth 2: 지역 상세

```graphql
query RegionDetail($partyId: ID!, $regionCode: String!) {
  partyTripInRegion(partyId: $partyId, regionCode: $regionCode) {
    id
    regionCode
    regionName
    records {
      member { id nickname profileImage }
      recorded
      keyword
      comment
      image { id originalUrl thumbnailUrl }
    }
  }
}
```

강릉 카드는 `regionCode: "32030"`, 일본 국가 단위 카드는 `regionCode: "JP"`를 전달한다. 이 API는 코드로 핀을 직접 조회하므로 `countryCode`나 사용자 기본 국가를 별도로 적용하지 않는다.

응답이 `null`이면 해당 핀이 없는 상태다. 등록·삭제 이후 목록과 상세를 갱신한다. 기존 핀에 기록을 추가·수정할 때는 상세 응답의 `Trip.id`를 `recordTrip`의 `tripId`로 사용한다. 국가·지역 코드나 사진 ID를 `tripId`로 보내지 않는다.

상세의 `records`는 나를 먼저, 나머지는 가입 순서로 반환한다. 목록의 `slots` 순서와 별개이므로 각 응답 순서를 따른다.

## 5. 국가를 생략할 때의 동작

국가 선택 우선순위는 **요청에 명시한 `countryCode` → 사용자 `defaultCountryCode`**다. 생략과 `null`은 모두 사용자 기본 국가를 사용한다. 기존 사용자와 신규 가입자의 초기 기본 국가는 `KR`이다.

| 요청 상황 | 사용할 국가 |
| --- | --- |
| 기본 국가 `KR`, 국가 생략 | `KR` |
| 기본 국가 `JP`, 국가 생략 또는 `null` | `JP` |
| 기본 국가 `KR`, 요청에 `JP` 명시 | `JP` |
| 기본 국가 `JP`, 요청에 `KR` 명시 | `KR` |

국가 목록에서 특정 국가를 선택해 진입했다면 **반드시 선택한 국가를 명시한다.** 기본 국가가 `KR`인 사용자가 일본 카드를 눌렀는데 인자를 생략하면 한국 지역을 조회하게 된다.

일시적인 국가 화면 전환은 조회 인자로 처리한다. 사용자 설정을 저장할 때만 `updateProfile`을 호출한다.

```graphql
query DefaultCountry {
  me { defaultCountryCode }
}

mutation SetDefaultCountry($nickname: String!, $countryCode: String!) {
  updateProfile(input: { nickname: $nickname, defaultCountryCode: $countryCode }) {
    defaultCountryCode
  }
}
```

설정 변경 요청에는 현재 닉네임도 전달한다. `defaultCountryCode`를 생략하거나 `null`로 보내면 기존 설정을 유지한다. 국가 변경은 기록이나 사진을 이동시키지 않는다. 언어 선택과 기본 국가 설정은 서로 독립적이다.

`partyTrips`, `partyTripStats`, `partyMapOverview`, `regions`도 국가 생략 시 같은 사용자 기본 국가를 따른다. 선택한 국가의 지도·통계를 같이 표시하면 이 조회들에도 같은 국가를 명시한다.

## 6. 등록·빈 결과·캐시 처리

- 한국 신규 기록은 기존 지역 코드로 생성한다. 해외 국가 기록은 기존 `createTrip`에 `regionCode: "JP"`처럼 전달한다. `KR`은 집계 루트라 국가 단위 신규 기록을 만들 수 없다.
- `regions(countryCode: "JP")`가 빈 배열이어도 일본 국가 기록은 등록할 수 있다. 이 배열은 하위 지역 사전이므로 아직 도시를 지원하지 않으면 비어 있다.
- 여행 국가·지역 목록의 빈 배열은 해당 범위에 기록이 없는 상태다. 인증·권한 실패는 `errors`의 `UNAUTHENTICATED` / `FORBIDDEN`으로 처리한다.
- 캐시는 로그인 사용자·팟·언어별로 구분한다. 지역 목록에는 실제 조회 국가를, 상세에는 `regionCode`를 추가한다. 국가를 생략한 쿼리도 현재 `defaultCountryCode`가 달라지면 다른 조회 결과다.
- 기본 국가 변경 후에는 국가를 생략한 목록·사전·지도·통계 캐시를 갱신한다. 국가 목록에서 선택한 국가는 명시적인 조회 상태로 유지한다.
- 기록 등록·수정·삭제 후에는 해당 지역 상세, 그 국가의 지역 목록, 여행 국가 목록과 관련 지도·통계를 갱신한다. 국가 목록의 대표 사진과 인원수도 바뀔 수 있다.

기준: [GraphQL 스키마](../src/main/resources/graphql/schema.graphqls), [언어·기본 국가 설정](api-localization.md). 기존 앨범 규칙은 위키의 `SPEC-11`~`SPEC-13`, 해외 확장 배경은 `D-014`를 참고한다. 이 변경셋은 기존 국가 기록을 유지하는 방식으로 `Q27`의 데이터 처리안을 구현한다.
