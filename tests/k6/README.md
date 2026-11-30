# 개발 환경 k6 사용자 시나리오

`browse.js`는 로그인한 사용자가 내 정보·팟 목록·지도·지역 목록·지역 상세를 보는 흐름을 재현한다.
`copy.js`는 초대코드로 팟을 복사하는 동시 요청을 측정하고 생성한 복사 팟을 삭제한다.
`parties.js`는 내 팟 목록만 조회하고 2~3초 쉬는 흐름으로, 다른 API 부하와 분리해 p95 1초 목표를 확인한다.
`visited-regions.js`는 같은 대기 간격으로 방문 지역만 조회해, 사진·멤버 자리 조립 경로를 따로 측정한다.
부하 테스트는 개발 API `https://dev-pinnned.duckdns.org`에서만 실행되도록 제한한다.

## 측정 범위

| 항목 | 동작 |
|---|---|
| 테스트 계정 | 별도 `k6-<runId>-<번호>` 소셜 식별자로 생성 |
| 팟 구성 | 5명씩 한 팟, 기본 지역 5곳, 멤버별 기록 |
| 조회 흐름 | `me`, `myParties`, `partyMapOverview`, `partyVisitedRegions`, `partyTripInRegion` |
| 기록 수정 | `MUTATION_RATE=0.1`이면 순환의 약 10%에서 기존 기록을 수정 |
| 사용자 대기 | 화면 사이에 무작위 2~3초, 순환당 4회 |
| 이미지 | 메타데이터 URL을 조회하며 이미지 파일 다운로드는 부하에 포함하지 않음 |
| 소셜 로그인 | 외부 Apple·Google·Kakao 서버를 부하 테스트하지 않음 |
| 판정 | GraphQL 오류율 1% 미만, API p95 1.5초 미만, 복사 p95 3초 미만 |

VUs는 요청을 동시에 전송 중인 연결 수가 아니라 화면을 보며 기다리는 가상 사용자 수다.
조회 한 순환은 API 5회와 대기 약 10초로 구성된다.
모든 사용자가 쉬지 않고 연속 요청하는 최대 RPS 테스트와 구분한다.
GraphQL은 HTTP 200에도 오류를 담을 수 있어 `graphql_errors`를 별도로 판정한다.
오류율 기준을 넘으면 20초의 초기 평가 대기 후 실행을 중단한다.

## 개발 배포 준비

운영에서 검증된 최신 네이티브 이미지와 최신 Go 실행 파일을 개발 서버에도 배포한다.
개발 API의 `API_BASE_URL`은 반드시 개발 도메인이어야 한다.
이미지 서버 주소는 `10.0.0.220:8080`을 사용하고, Nginx 캐시는
[이미지 캐시 문서](../../infra/nginx/README.md)의 설정을 설치한다.
설정 적용 후 `nginx -t`, 헬스체크, 실제 이미지의 `MISS → HIT`를 확인한다.

개발 서버는 Discord 알림을 상시 비활성화한다. 개발 `.env`의 아래 네 가지 웹훅 값을 비워 재배포 후에도 유지한다.
일회성 실행에서 명시적으로 비울 때는 다음과 같이 실행할 수 있다.

```sh
DISCORD_LOG_WEBHOOK_URL= DISCORD_KPI_WEBHOOK_URL= \
DISCORD_FEEDBACK_WEBHOOK_URL= DISCORD_PARTY_COPY_WEBHOOK_URL= \
docker compose up -d --force-recreate
```

개발 API와 Go의 `KMS_MASTER_KEY`는 서로 일치해야 한다.

## 테스트 데이터 준비

k6와 Python 3가 필요하다. `fixtures.py`는 표준 라이브러리만 사용한다.
개발 서버에서만 개발 JWT 시크릿을 `K6_SIGNUP_SECRET` 환경변수로 주입한다.
시크릿을 명령줄 인자나 파일에 직접 적지 않는다.

```sh
python3 fixtures.py prepare --file fixtures.json --users 100 --trips 5
```

준비 도구는 개발용 가입 토큰을 생성한 뒤 실제 가입 API로 전용 계정을 만든다.
인증 검증을 우회하는 서버 엔드포인트를 추가하지 않는다.
생성한 계정은 실제 팟 생성·가입·업로드·기록 API를 통해 테스트 데이터를 준비한다.
개발 JWT 시크릿과 실제 외부 소셜 로그인 토큰을 혼동하지 않는다.

발급된 앱 토큰이 들어 있는 `fixtures.json`은 0600 권한으로 저장된다.
로컬에서는 `tests/k6/.runtime/fixtures.json`으로 옮기고 디렉터리 권한을 0700으로 설정한다.
`.runtime/` 전체는 Git에서 제외한다. 토큰과 원본 응답은 커밋하거나 결과 문서에 넣지 않는다.
토큰 만료 전에 테스트와 정리를 마친다. 현재 액세스 토큰 수명은 30분이다.
부분 준비 실패 시에도 매 사용자 생성 직후 저장된 매니페스트로 정리를 시도할 수 있다.

## 실행

저장소 루트에서 실행한다.

```sh
VUS=2 DURATION=10s k6 run tests/k6/browse.js
VUS=10 DURATION=60s k6 run --summary-export=tests/k6/.runtime/browse-10.json tests/k6/browse.js
VUS=25 DURATION=60s k6 run --summary-export=tests/k6/.runtime/browse-25.json tests/k6/browse.js
VUS=50 DURATION=60s k6 run --summary-export=tests/k6/.runtime/browse-50.json tests/k6/browse.js
VUS=100 DURATION=60s k6 run --summary-export=tests/k6/.runtime/browse-100.json tests/k6/browse.js
VUS=100 DURATION=60s k6 run --summary-export=tests/k6/.runtime/parties-100.json tests/k6/parties.js
VUS=100 DURATION=60s k6 run --summary-export=tests/k6/.runtime/visited-100.json tests/k6/visited-regions.js

VUS=50 DURATION=60s MUTATION_RATE=0.1 k6 run --summary-export=tests/k6/.runtime/mixed-50.json tests/k6/browse.js

VUS=5 k6 run --summary-export=tests/k6/.runtime/copy-5.json tests/k6/copy.js
```

`FIXTURES`로 다른 매니페스트 경로를 지정할 수 있다. `common.js`를 기준으로 경로를 해석한다.
조회의 `THINK_SCALE` 기본값은 1이다. 대기 시간을 줄이면 같은 사용자 수에서도 요청량이 늘어난다.
팟 복사의 `ITERATIONS` 기본값은 사용자당 1회다.
사용자 수보다 테스트 계정 수가 적으면 실행을 실패시킨다.

복사 팟의 소유자는 원본 소유자이므로 삭제 시 그룹 소유자의 토큰을 사용한다.
복사 실패나 중단으로 남은 팟은 아래 계정 정리 절차로 함께 정리한다.

## 결과 해석

- p95는 요청 95%가 완료된 시간이며 최대 지연과 다르다.
- 조회와 팟 복사는 비용 차이가 커서 결과를 구분한다.
- 낮은 CPU가 DB 대기가 없다는 뜻은 아니다. CPU·메모리·응답 시간·오류율을 함께 본다.
- 1분 실행은 단기 부하 확인이다. 운영 수용량 확정에는 장시간 실행과 실제 기록·인증·이미지 전송 비율이 필요하다.
- 개발과 운영은 별도 테넌시·DB다. 개발 결과를 운영의 보장 수용량으로 사용하지 않는다.
- 이미지 전송을 제외한 결과이므로 운영 API 호스트의 인터넷 대역폭 한계는 반영되지 않는다.

## 정리

```sh
python3 fixtures.py cleanup --file fixtures.json
```

매니페스트에 기록된 전용 계정만 실제 탈퇴 API로 삭제한다.
팟·회원 관계·기록·DB 이미지 정보는 앱의 탈퇴 정책에 따라 정리된다.
각 삭제 성공 직후 매니페스트에 표시하므로 중단 후 다시 실행할 수 있다.
계정 삭제는 물리적 OCI 객체 삭제를 보장하지 않으므로 테스트에 사용한 원본·썸네일 객체도 별도로 정리한다.
객체 삭제는 이 실행에서 생성한 이미지 ID와 정확한 객체 키를 사전에 수집해 그 목록만 대상으로 한다.
테스트가 끝난 뒤에도 개발 Discord 알림은 꺼둔 상태를 유지하고 헬스체크를 확인한다.

## 로컬 측정 기록

결과 문서와 서버 원본 표본은 `tests/k6/results/`에 로컬로 보관하고 Git에는 포함하지 않는다.
인증 토큰이 포함된 매니페스트와 원본 k6 출력은 별도로 `.runtime/`에 보관한다.
