# Nginx 이미지 캐시 구조와 운영 방법

현재 사진 조회는 Spring이 발급한 서명 URL을 통해 API 서버의 Nginx로 들어온다.
Nginx에 캐시가 있으면 바로 사진을 반환하고, 없으면 Go 이미지 서버가 Oracle에서
메타데이터를 조회한 뒤 OCI Object Storage에서 사진을 가져온다.
캐시를 적용하면 같은 서명 URL의 반복 조회에서 Go·DB·OCI 작업을 생략한다.

이 문서는 2026년 11월 29일 기준 구현과 운영 설정을 설명한다.

## 요청 흐름

```mermaid
sequenceDiagram
    participant Client as 앱 또는 브라우저
    participant Spring as Spring API
    participant Nginx as API 서버 Nginx
    participant Go as Go 이미지 서버
    participant DB as Oracle DB
    participant OCI as OCI Object Storage

    Client->>Spring: GraphQL로 사진 목록 조회
    Spring-->>Client: /api/images/original/... URL
    Client->>Spring: 사진 URL GET 요청 (Nginx 경유)
    Spring-->>Client: 302 Location: /stream/...?type=...&expires=...&sig=...
    Client->>Nginx: 서명 URL GET 요청
    alt 캐시 HIT
        Nginx-->>Client: 캐시된 이미지와 X-Photo-Cache: HIT
    else 캐시 MISS
        Nginx->>Go: 서명 URL 전달
        Go->>Go: 서명과 만료 시각 검증
        Go->>DB: object_key로 사진 정보 조회
        DB-->>Go: 원본·썸네일 URL과 암호화 키 정보
        Go->>OCI: 이미지 다운로드 (필요하면 SSE-C 사용)
        OCI-->>Go: 이미지 스트림
        Go-->>Nginx: 이미지와 절대 캐시 만료 시각
        Nginx-->>Client: 이미지와 X-Photo-Cache: MISS
        Note over Nginx: 응답을 디스크 캐시에 저장
    end
```

사진 업로드는 앱이 발급받은 업로드 URL로 OCI에 직접 PUT하는 별도 흐름이다.
이 문서의 캐시는 사진을 읽을 때 적용되며 썸네일 생성 작업과도 구분된다.

## 캐시를 거치는 사진

| 사진 종류 | API가 내려주는 조회 경로 |
|---|---|
| 일반 원본 | `/api/images/original/{fileName}` |
| 일반 썸네일 | `/api/images/original/{fileName}/thumbnail` |
| 캠페인 원본 | `/api/images/original/campaign/{fileName}` |
| 캠페인 썸네일 | `/api/images/original/campaign/{fileName}/thumbnail` |

`Image.toPayload`는 암호화된 사진 또는 `original/`로 시작하는 객체 키에 API 경로를 사용한다.
오래된 `thumb_*` 객체 키의 공개 사진은 기존 OCI URL을 유지하므로 이 캐시를 거치지 않는다.
썸네일 URL이 비어 있으면 API 응답은 원본 조회 경로를 사용한다.
Go에서도 `type=thumb` 요청에 썸네일이 없으면 원본을 반환한다.

## 서명 URL 발급

Spring의 `ImageStreamController`가 요청을 받을 때 HMAC-SHA256 서명을 만든다.
발급 URL을 DB에 저장하거나 주기 작업으로 미리 생성하지 않는다.

```text
/stream/original/photo.jpg?type=thumb&expires=<Unix 시각>&sig=<서명>

expires = (floor(now / 300) + 1) * 300 + 600
signature payload = objectKey + ":" + expires
sig = Base64URL without padding(HMAC-SHA256(KMS_MASTER_KEY, payload))
```

| 발급 시각 | URL의 만료 시각 |
|---|---|
| 12:00:00 | 12:15:00 |
| 12:04:59 | 12:15:00 |
| 12:05:00 | 12:20:00 |

같은 객체·종류에 대해 5분 구간 안에서는 같은 URL을 발급한다.
만료까지 약 10~15분을 남겨 마지막 순간에 발급받은 URL도 바로 만료되지 않게 한다.
다음 5분 구간에는 새 서명 URL과 별도 캐시 항목이 생긴다.
원본과 썸네일은 `type` 값이 달라 별도 캐시 항목이다.
서명 자체의 입력은 `objectKey`와 `expires`이고, `type`은 서명 입력에 포함되지 않는다.

Spring과 Go의 `KMS_MASTER_KEY`는 같아야 한다.
Go는 캐시 MISS로 전달된 요청의 서명과 만료를 검증한다.
HIT에서는 Go를 호출하지 않으므로 Nginx 캐시 만료가 서명보다 늦어지지 않아야 한다.

## Nginx 캐시 설정

API 호스트의 HTTPS 서버에서 `/stream/`을 Go 이미지 서버로 전달한다.
현재 운영 Go 이미지 서버의 사설 주소는 `10.0.0.221:8080`이다.

```nginx
location /stream/ {
    proxy_pass http://10.0.0.221:8080;
    include /etc/nginx/snippets/photo-stream.inc;
}
```

| 항목 | 현재 값과 의미 |
|---|---|
| 캐시 저장 위치 | `/var/cache/nginx/photos` |
| 메타데이터 공유 메모리 | `photo_images:16m` |
| 디스크 캐시 크기 한도 | `max_size=1g` |
| 미사용 항목 정리 | `inactive=20m` |
| 캐시 키 | `$scheme$host$request_uri` |
| 동시 캐시 채우기 | `proxy_cache_lock on` |
| 만료된 응답 사용 | `proxy_cache_use_stale off` |
| 브라우저 캐시 | `Cache-Control: private, no-store` |
| 확인용 응답 헤더 | `X-Photo-Cache` |

캐시 키에는 전체 경로와 쿼리 문자열이 들어간다. `type`, `expires`, `sig`를 제거하지 않는다.
서명이나 만료 시각을 제외하면 다른 서명의 요청에 이미 캐시된 응답을 돌려주거나
만료 검증을 건너뛸 수 있다. 추가 쿼리 문자열도 서로 다른 캐시 항목을 만든다.

`inactive=20m`은 마지막 접근 후 디스크 정리 기준이며 사진을 20분간 유효하게 만드는 설정이 아니다.
응답의 유효 기간은 다음 절의 `X-Accel-Expires`로 결정한다.

## 캐시 만료와 브라우저 응답

Go는 정상 이미지 응답에 다음 헤더를 붙인다.

```text
Cache-Control: public, max-age=min(300, expires - now - 1)
X-Accel-Expires: @<expires - 1>
```

`X-Accel-Expires`의 `@`는 Unix 시각으로 표현한 절대 만료 시각을 뜻한다.
Nginx가 늦게 캐시를 채워도 서명 만료보다 1초 앞서 만료하도록 한다.
남은 유효 시간이 1초 이하이면 Go는 캐시 저장을 허용하지 않는다.
서명 오류, 사진 없음, DB·OCI 오류 응답에는 이 이미지 캐시 만료 헤더를 부여하지 않는다.

Nginx는 Go의 `Cache-Control`을 숨기고 클라이언트에는 `private, no-store`를 전달한다.
브라우저가 HIT 응답의 최초 `max-age`를 새로 적용해 서명 만료 이후까지 사진을 보관하는 것을 피하기 위한 설정이다.
따라서 반복 표시 때도 네트워크 요청은 발생하고, Nginx 캐시에서 처리한다.

## 캐시 MISS에 동일 요청이 몰릴 때

`proxy_cache_lock on`은 같은 캐시 키의 첫 요청이 Go에서 이미지를 가져오는 동안
다른 요청을 기다리게 한다. 캐시가 채워지면 대기 요청은 캐시된 사진을 사용한다.

현재 잠금 대기 시간과 잠금 갱신 기준을 별도로 지정하지 않아 Nginx 기본값을 사용한다.

| 설정 | 기본값 | 시간을 넘겼을 때 |
|---|---|---|
| `proxy_cache_lock_timeout` | 5초 | 대기 요청도 Go로 전달될 수 있다. 그 응답은 캐시하지 않는다. |
| `proxy_cache_lock_age` | 5초 | 캐시를 채우던 요청이 끝나지 않으면 추가 요청 하나를 Go로 보낼 수 있다. |

즉, 정상적으로 빠르게 끝나는 동일 URL의 중복 조회는 합쳐지지만 5초 이상 느린 요청까지
완전히 하나로 묶는 구조는 아니다. 서로 다른 서명 URL과 원본·썸네일 요청도 별도 잠금이다.
Go에는 사진 조회용 `singleflight`가 적용돼 있지 않다.

Go 전체 작업 시간 제한을 먼저 정한 뒤 이보다 긴 Nginx 잠금 시간을 설정하는 개선은 아직 적용하지 않았다.
예를 들어 전체 제한 10초와 잠금 15초는 개선 예시이며 현재 운영값이 아니다.

## 설정 설치와 변경

저장소의 설정 파일은 아래 운영 경로에 설치한다.

| 저장소 파일 | API 서버 경로 |
|---|---|
| `photo-cache.conf` | `/etc/nginx/conf.d/photo-cache.conf` |
| `photo-stream.inc` | `/etc/nginx/snippets/photo-stream.inc` |

`photo-cache.conf`는 `http` 컨텍스트에서 포함하고, `photo-stream.inc`는
기존 HTTPS 서버의 `location /stream/` 안에 포함한다.

```sh
sudo nginx -t
sudo systemctl reload nginx
```

처음 활성화할 때는 절대 만료 헤더를 보내는 Go 버전을 먼저 배포한다.
Nginx 설정 파일 변경은 Spring Docker 이미지 배포만으로 호스트에 자동 적용되지 않는다.

## 동작 확인

존재하는 사진의 API URL로 GET 요청하고 리다이렉트까지 따라간다.
아래 `API_IMAGE_URL`에 원본 또는 썸네일 API URL을 넣는다.

```sh
API_IMAGE_URL='https://<API 도메인>/api/images/original/<실제 파일명>/thumbnail'
curl -sS -L -D - -o /dev/null "$API_IMAGE_URL"
curl -sS -L -D - -o /dev/null "$API_IMAGE_URL"
```

첫 번째 응답 묶음에서 Spring의 `302 Location`을 확인한다.
최종 응답은 `200`, `Content-Type: image/...`, `Cache-Control: private, no-store`여야 한다.
캐시가 비어 있었다면 처음에는 `X-Photo-Cache: MISS`, 같은 URL의 다음 요청은 `HIT`가 된다.
5분 구간을 넘기면 새 서명 URL이 발급되므로 다시 MISS가 나올 수 있다.
서명이 만료된 URL은 사진을 반환하지 않고 Go에서 `401`로 거부해야 한다.

운영 서버에서 로컬 주소로 점검할 때는 기본 HTTP 서버가 아니라 실제 HTTPS 서버 설정을 선택한다.

```sh
curl --resolve '<API 도메인>:443:127.0.0.1' \
  -sS -L -D - -o /dev/null "$API_IMAGE_URL"
```

여러 동시 요청의 `HIT/MISS` 헤더만으로 Go 호출 횟수를 단정하지 않는다.
동시 요청 통합을 검증하려면 Go 또는 Nginx upstream 요청 횟수도 함께 확인한다.

## 현재 적용 범위와 한계

- Nginx 캐시는 API 호스트 한 대에 저장된다. 호스트를 늘리면 캐시와 잠금도 각각 따로 유지된다.
- HIT도 API 호스트의 TLS 처리와 네트워크를 사용한다. CDN으로 직접 전달하는 구조는 아니다.
- 조회 URL에는 아직 팟 멤버 권한 검사가 없다. 서명 URL은 발급 뒤 만료 전까지 재사용할 수 있다.
- DB 수정·삭제는 캐시를 즉시 지우지 않는다. 캐시가 유효한 동안에는 기존 응답이 남을 수 있다.
- 썸네일이 나중에 생성돼도 이미 원본으로 채운 `type=thumb` 캐시는 만료 또는 새 URL 발급 전까지 원본일 수 있다.

## 구현과 공식 문서

- [Spring 서명 URL 발급](../../src/main/kotlin/udumeoli/tripphoto/image/controller/ImageStreamController.kt)
- [GraphQL 사진 URL 변환](../../src/main/kotlin/udumeoli/tripphoto/image/dto/ImagePayload.kt)
- [Go 서명 검증과 이미지 스트리밍](https://github.com/mash-up-kr/udumeoli-thumbnail/blob/master/main.go)
- [Nginx 캐시 잠금](https://nginx.org/en/docs/http/ngx_http_proxy_module.html#proxy_cache_lock)
- [Nginx 응답 헤더와 절대 만료](https://nginx.org/en/docs/http/ngx_http_proxy_module.html#proxy_cache_valid)
