# API 언어 선택

REST와 GraphQL 요청에 표준 `Accept-Language` 헤더를 보낸다. `en`과 `en-US`는 영어, `ko`와 `ko-KR`은 한국어로 응답한다. 헤더가 없거나 지원하지 않는 언어면 한국어를 사용한다.

```http
POST /graphql
Accept-Language: en-US
Content-Type: application/json
Authorization: Bearer <access-token>

{"query":"query { regions { regionCode name nameKo nameEn } }"}
```

`regions`는 국가를 생략하면 사용자 기본 국가의 지역과 이름을 반환한다. 기존 사용자의 기본 국가는 KR이므로 기존 한국 코드 168개를 유지한다. 지도 데이터와의 코드 매핑은 FE↔BE 지역 코드 계약을 따른다. `name`은 요청 언어를 따르고, `nameKo`와 `nameEn`은 고정 언어다. 기존 `Trip`, `VisitedRegion`, `MapCell`에서도 `regionName`을 선택하면 같은 규칙으로 이름을 받을 수 있다. `MapCell`의 `KR`은 한국어 `대한민국`, 영어 `South Korea`다.

오류의 `code`, 지역 코드, `TripKeyword` enum 값은 언어에 따라 바뀌지 않는다. 오류 문구와 날짜 스칼라 오류는 요청 언어를 따른다. 사용자가 직접 작성한 팟 이름, 닉네임, 여행 코멘트, 피드백은 번역하지 않는다.

오류 문구는 스프링 `MessageSource`가 `messages.properties`(한국어)와 `messages_en.properties`(영어)에서 메시지 키로 조회한다. 새 언어를 추가할 때 해당 언어의 메시지 파일을 추가하고 지역명 데이터도 준비한다. 정의되지 않은 언어는 한국어 기본 문구를 사용한다.

프론트에서 언어 전환을 제공할 때는 선택된 언어를 매 요청의 헤더에 넣는다. 지역 이름을 화면에 표시할 때 GeoJSON의 이름 대신 API의 `name` 또는 `regionName`을 사용해야 화면 언어가 함께 바뀐다.

## 여행 국가 목록과 여행 지역 목록

여행 기록 목록을 깊이에 따라 두 조회로 분리한다. 인증과 `Accept-Language` 정책은 같다.

```graphql
query {
  partyVisitedCountries(partyId: "123") {
    countryCode countryName memberCount recordedMemberCount hasUnrecordedTrip
    slots { member { id nickname } image { id originalUrl thumbnailUrl } }
  }
  partyVisitedRegions(partyId: "123", countryCode: "KR") {
    regionCode regionName memberCount recordedMemberCount hasUnrecordedTrip
    slots { member { id nickname } image { id originalUrl thumbnailUrl } }
  }
}
```

- `partyVisitedCountries`: 기록이 있는 국가만 반환한다. 국가·도시 핀을 소속 국가로 묶고, 멤버별 가장 최근 업로드 사진 한 장을 선택한다. 같은 멤버의 여러 지역 사진은 기록 인원을 중복 증가시키지 않는다. 자리는 기존처럼 현재 멤버의 가입 순서다.
- 국가 카드의 `hasUnrecordedTrip`은 그 국가 안에 내 기록이 하나도 없으면 true다. 일부 도시가 미기록이어도 다른 지역에 내 기록이 있으면 false다.
- 국가 목록 정렬은 국가 안에서 가장 최근에 생성된 핀의 생성 시각, 핀 ID 내림차순이다. 기록 없는 팟은 빈 목록이다. 탈퇴 사용자와 팟 비멤버는 기존처럼 인증·권한 오류다.
- 기존 `partyVisitedRegions`는 지역별 카드를 반환한다. `countryCode`를 생략하거나 null로 보내면 사용자 기본 국가의 기록을 반환한다. 기존 사용자의 기본 국가는 KR이다. 국가 단위만 지원하는 해외 국가를 지정하면 해당 국가 코드의 카드가 반환된다. 향후 도시 핀이 생기면 국가 미분류 카드와 도시 카드가 함께 반환된다.
- `partyTrips`, `partyTripStats`, `partyMapOverview`도 국가를 생략하면 사용자 기본 국가를 사용하며, 요청에서 국가를 지정하면 그 값이 우선한다. 해외 기록이 기존 한국 지도·리캡에 섞이지 않는다.

지역 사전 `regions`는 여행 기록 목록이 아니다. 국가를 생략하면 사용자 기본 국가의 하위 지역을 반환하며, 기존 사용자(KR)는 한국 코드 168개를 유지한다. `regions(countryCode: "JP")`는 일본의 기록 가능한 하위 지역만 반환하므로, 도시가 아직 없으면 빈 목록이다. 국가 자체는 이 사전의 하위 지역 목록에 섞지 않는다.

`region`은 대한민국을 포함한 ISO alpha-2 국가·지역 249개를 국가 행으로 보관한다. 국가명은 Unicode CLDR 48.0.0을 사용한다(`licenses/Unicode-3.0.txt`). 국가는 이름·소속을 위한 카탈로그이며 지도 폴리곤 제공 범위를 보장하지 않는다.

해외 국가 기록은 기존 `createTrip`에 `regionCode: "JP"`처럼 전달한다. `KR`은 집계용 루트여서 국가 단위 신규 등록을 허용하지 않고 기존 168개 한국 지역에 기록한다. `recordable=false`인 집계용 지역도 신규 등록을 거부한다.

향후 도시 코드는 국가 접두사를 갖는 독립 코드로 시딩한다(최대 32자). `parentRegionCode`는 계층을, `countryCode`는 소속 국가를 표현한다. 국내 코드는 그대로 둔다. 기존 국가 핀과 사진은 도시 추가 후에도 국가에 남아 있고, 자동으로 특정 도시로 옮기지 않는다. 화면에서는 국가 코드를 "상세 지역 미지정"으로 표시할 수 있다.

국가별 필터 조회는 `region(country_code, region_code)`와 기존 `trip(party_id, region_code)` 인덱스를 사용할 수 있다. 여행 국가 카드는 국가·멤버 수에 맞는 행을 한 SQL로 읽고, 사진·지역마다 별도 쿼리를 수행하지 않는다.

## 사용자 기본 국가

`service_user.default_country_code`는 기존 사용자 전체와 신규 가입자의 초기값을 `KR`로 둔다. 언어나 접속 IP로 자동 변경하지 않는다. 국가 변경은 기존 여행·사진을 이동시키지 않는다.

```graphql
query { me { defaultCountryCode } }

mutation {
  updateProfile(input: {nickname: "여행자", defaultCountryCode: "JP"}) {
    defaultCountryCode
  }
}
```

`updateProfile`에서 국가를 생략하거나 null로 보내면 기존 설정을 유지한다. 국가 코드는 앞뒤 공백을 제거하고 대문자로 저장하며, 국가 카탈로그에 있는 코드만 허용한다. 도시 코드·빈 문자열·알 수 없는 코드는 `VALIDATION_ERROR`로 거부한다.

국가 선택 우선순위는 요청의 `countryCode` → 사용자 `defaultCountryCode`다. GraphQL 스키마에는 국가 기본값을 선언하지 않는다. 지역 사전, 여행 목록, 방문 지역, 통계, 지도에 같은 규칙을 적용한다. `partyVisitedCountries`는 기본 국가에 관계없이 전체 방문 국가를 반환한다. 방문 지역과 지도는 기존 SQL 안에서 사용자 기본 국가를 적용하므로, 기본 국가 확인만을 위한 SQL을 추가하지 않는다.
