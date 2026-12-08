# Story 14 코드 리뷰 보고서

- 대상: Story 14 공개 전 보호 (쓰기·AI 호출에 API 키 요구)
- 보고서 작성일: 2026-12-08 / Story 진행 시점: 2026-12-07 (커밋 `3f369c5`, PR #24 병합 커밋 `daa344b`)
- 작성 방식: 작성자(AI)의 **자체 검토**입니다. 사람이 수행한 독립 리뷰가 아닙니다.

## 1. 용어

| 용어 | 뜻 |
|---|---|
| API 키 | 서버와 요청자가 미리 나눠 가진 비밀 문자열. 요청에 같이 보내 "허락된 요청"임을 보여 줍니다 |
| 헤더 (`X-API-Key`) | HTTP 요청의 본문과 별도로 붙는 부가 정보. `X-`로 시작하는 이름은 표준이 아니라 직접 정한 헤더라는 관례입니다 |
| 인터셉터 | 요청이 Controller에 닿기 전에 가로채서 검사하는 Spring MVC 부품 |
| 401 Unauthorized | "누구인지 확인되지 않았다(인증 실패)"를 뜻하는 HTTP 상태 코드 |
| 상수 시간 비교 | 비교 결과와 상관없이 걸리는 시간이 같은 비교. 응답 시간 차이로 키를 추측하는 공격을 막습니다 |
| fail-closed | 설정이 빠졌을 때 "열어 두는" 대신 "아예 못 쓰게" 만드는 방식 |
| 환경 변수 | 코드 밖(운영체제)에서 프로그램에 넘기는 설정값. 키를 저장소에 넣지 않으려고 씁니다 |

## 2. 작업 목표와 구현 범위

**목표**: 저장소와 서버를 공개하기 전에, 아무나 상품을 바꾸거나 지우거나 Gemini 호출을 소모하지 못하게 합니다. 조회는 키 없이 볼 수 있게 둡니다.

> 해설: 이전에는 누구든 `POST /products`로 상품을 만들고 `DELETE /products/1`로 지울 수 있었고, `generate-description`을 호출해 Gemini 무료 한도를 쓸 수도 있었습니다. 서버를 인터넷에 올리면 그대로 노출됩니다. 이제는 쓰기와 AI 호출에 `X-API-Key: <서버와 같은 값>` 헤더가 없으면 401로 돌려보냅니다. 상품 목록은 면접관이 키 없이도 볼 수 있습니다.

**범위에 포함**
- 인터셉터 `ApiKeyInterceptor`와 401 응답 (`Invalid or missing API key`)
- 설정 `app.api-key` (환경 변수 `API_KEY`). 비어 있으면 서버 시작 실패
- 테스트 설정의 더미 키와 기존 통합 테스트의 기본 헤더 부착
- `compose.yaml`, `.env.example`, 품질 측정 스크립트, `api.http`, README, CLAUDE.md 갱신

**범위에서 제외**
- 로그인, 사용자별 키, JWT: 이번 목적(데모 서버 보호)에는 과합니다.
- HTTPS: 서버 코드가 아니라 배포 환경이 제공하는 부분이라 Story 15에서 다룹니다.
- 키 시도 횟수 제한, 키 교체 기능
- 조회(GET) 보호: 포트폴리오 데모를 키 없이 볼 수 있게 일부러 열어 둡니다.

## 3. 수용 기준별 충족 여부

| 기준 | 결과 | 근거 |
|---|---|---|
| 키 없이 POST·PUT·DELETE는 401, 데이터 변경 없음 | 충족 | `ApiKeyInterceptor.java:43–52`. `ApiKeyProtectionIntegrationTest`에서 요청 뒤 Repository로 DB를 다시 확인 |
| AI 호출(`generate-description`)도 키 필요 | 충족 | 경로를 나열하지 않고 "GET·HEAD·OPTIONS가 아닌 메서드"로 막아서 POST인 이 경로가 함께 막힘 (`ApiKeyInterceptor.java:25`). `generateDescriptionWithoutKeyReturns401` |
| 틀린 키는 401 (앞부분 일치, 길이 다름, 대소문자, 빈 값 포함) | 충족 | `wrongKeyIsRejectedEvenIfItIsAPrefixOfTheRealKey` |
| 올바른 키는 통과 | 충족 | `postWithCorrectKeyReturns201AndSaves` |
| 조회(GET)와 `/hello`는 키 없이 가능 | 충족 | `readOnlyRequestsStayOpenWithoutKey` |
| 키 검사가 Controller보다 먼저 (없는 상품도 키가 없으면 404가 아닌 401) | 충족 | `deleteMissingProductWithoutKeyReturns401NotNotFound` |
| 401이면 DB·AI에 닿지 않음 | 충족 | 인터셉터가 Controller 앞에서 예외를 던짐. 설명 저장 시도 후 `description`이 `null`인 것을 확인 (`saveDescriptionWithoutKeyReturns401AndKeepsDescriptionNull`) |
| 오류 응답 형식 유지 | 충족 | `ResponseStatusException`을 던져 기존 `GlobalExceptionHandler`가 `{"status","message"}`로 변환 |
| 키가 없으면 서버 시작 실패 | 충족 | `ApiKeyInterceptor.java:31–33`. `ApiKeyStartupTest` (없음·공백) |
| 키 값이 코드·로그·응답·문서에 없음 | 충족 (제한적) | 소스에는 환경 변수 참조만 있고 테스트용 더미 `test-app-key`만 있음. 커밋 전 키 모양 문자열을 저장소에서 검색해 확인했으나, 과거 커밋 이력 전체는 이번에 다시 훑지 않음 |
| 기존 API 계약 유지 | 충족 | 성공 응답과 기존 오류 응답은 그대로. 쓰기·AI 호출에 401만 추가 |

## 4. 변경 파일과 목적

| 파일 | 변경 | 목적 |
|---|---|---|
| `src/main/java/.../ApiKeyInterceptor.java` | 추가 | 키 검사와 시작 시 검증 (핵심) |
| `src/main/resources/application.properties` | 수정 | `app.api-key=${API_KEY:}` |
| `src/test/resources/application.properties` | 수정 | 테스트 전용 더미 키 |
| `src/test/java/.../TestApiKey.java` | 추가 | 통합 테스트가 모든 요청에 키 헤더를 붙이는 도우미 |
| `src/test/java/.../ApiKeyProtectionIntegrationTest.java` | 추가 | 401·201·조회 개방, DB 불변 확인 |
| `src/test/java/.../ApiKeyStartupTest.java` | 추가 | 키가 없거나 공백이면 시작 실패 |
| 기존 통합 테스트 5개 (`ProductApiIntegrationTest`, `ProductDescriptionIntegrationTest`, `GeminiDescriptionIntegrationTest`, `AiRateLimitIntegrationTest`, `DescriptionReviewFlowIntegrationTest`) | 수정 | MockMvc 생성에 기본 헤더 한 줄 추가 |
| `compose.yaml`, `.env.example` | 수정 | 컨테이너에 `API_KEY` 전달, 없으면 실행 거부 |
| `scripts/collect-descriptions.ps1` | 수정 | `API_KEY`가 있으면 헤더로 보냄 |
| `api.http` | 수정 | 쓰기 요청에 키 헤더, 401 확인 요청 추가 |
| `README.md`, `CLAUDE.md` | 수정 | API 표, 설정, 테스트 설명, 확인용 서버 주의점 |

DB 구조는 바뀌지 않아 Flyway 마이그레이션은 추가하지 않았습니다. 컨트롤러·서비스 코드도 바꾸지 않았습니다.

## 5. 실제 실행과 데이터 흐름

```
POST /products   (X-API-Key 헤더 없음)
  → ApiKeyInterceptor.preHandle        ── 키 없음 → ResponseStatusException(401)
  → GlobalExceptionHandler             ── {"status":401,"message":"Invalid or missing API key"}
  (ProductController, Service, DB는 호출되지 않음)

POST /products   (X-API-Key: <맞는 키>)
  → ApiKeyInterceptor.preHandle        ── 통과(true)
  → ProductController → ProductService → ProductRepository → 201

GET /products    (키 없음)
  → ApiKeyInterceptor.preHandle        ── GET이라 검사하지 않고 통과 → 200
```

> 해설: 건물 정문의 경비원이 "방문증(키)을 보여 달라"고 하는 것과 같습니다. 방문증이 없거나 틀리면 안으로 들여보내지 않으므로, 사무실(Controller)과 창고(DB)에는 누가 왔었는지조차 전달되지 않습니다. 로비(GET 조회)는 방문증 없이도 들어갈 수 있습니다.

## 6. 설계 결정

네 가지 모두 개발자가 선택지를 보고 결정했습니다.

| # | 결정 | 고른 것 | 대안 | 선택 이유 |
|---|---|---|---|---|
| 1 | 보호 범위 | 쓰기 + AI 호출만 | 전부 보호 / 쓰기만 | 삭제·변경과 Gemini 소모를 막으면서, 포트폴리오 데모는 키 없이 볼 수 있게. "쓰기만"은 AI 호출이 열려 Gemini 한도를 소진시킬 수 있음 |
| 2 | 키 전달 방식 | `X-API-Key` 헤더 | `Authorization: Bearer` | `api.http`와 curl에서 쓰기 쉽고, Gemini 호출도 헤더 방식이라 일관됨. Bearer는 JWT로 바꿀 때 유리하지만 이번 범위에서는 이점이 작음 |
| 3 | 구현 방식 | 인터셉터 직접 구현 | Spring Security 도입 | 의존성과 설정 클래스 없이 코드 한 파일. 기존 CRUD 테스트 구조에 맞음. Security는 로그인·JWT로 확장하기 쉽지만 이번 목적에는 과함 |
| 4 | 서버에 키가 없을 때 | 시작 실패 | 보호 끔 + 경고 로그 / 쓰기 전부 거부 | `GEMINI_API_KEY` 방식과 같음. 배포 때 환경 변수를 빼먹어도 조용히 무방비로 공개되지 않음. 대신 로컬 실행에도 값이 필요함 |

구현하면서 정한 내용입니다.

| 항목 | 선택 | 대안과 비교 |
|---|---|---|
| 보호 대상 지정 | "GET·HEAD·OPTIONS 외 모든 메서드" | 경로 목록은 새 엔드포인트를 추가할 때 빠뜨리기 쉬움. 대신 앞으로 추가되는 POST는 자동으로 보호되므로, 공개해야 하는 POST가 생기면 이 규칙을 고쳐야 함 |
| 키 비교 | `MessageDigest.isEqual` | `String.equals`는 앞부분이 맞을수록 오래 걸려 응답 시간으로 추측될 여지가 있음 |
| 실패 처리 | `ResponseStatusException` 던지기 | 응답을 직접 쓰면 오류 형식이 두 곳에서 관리됨 |
| 인터셉터 대 필터 | 인터셉터 | 서블릿 필터는 `MockMvc` 통합 테스트에 자동 적용되지 않아 검증이 어려움 |
| 확인용 서버 | 시작 시 키를 요구하는 점을 CLAUDE.md에 기록 | 테스트 클래스패스 서버는 테스트용 더미 키를 읽지 않아 시작 실패함. `--app.api-key=...`를 직접 넘겨야 함 |

관련 ADR은 없습니다.

## 7. 자체 리뷰 발견 사항

### 7-1. 작업 중 고친 항목

| 문제 | 조치 |
|---|---|
| 품질 측정 스크립트가 `API_KEY`가 없을 때 비어 있는 헤더를 보낼 수 있었음 | 값이 있을 때만 헤더를 붙이도록 조건 추가 (`scripts/collect-descriptions.ps1:29`) |
| 확인용 서버(테스트 클래스패스)가 `API_KEY is not set`으로 시작 실패 | `--app.api-key=...` 지정이 필요한 점을 `CLAUDE.md`에 기록 |
| `api.http`의 키 읽기 방식 `{{$processEnv API_KEY}}`와 그 주석이 실제 동작과 다를 가능성 | `{{$dotenv API_KEY}}`(`.env`에서 읽기)로 변경하고 주석 수정. 사용자가 직접 동작을 확인 |
| 새 브랜치가 `origin/main`을 추적해 실수로 `main`에 push될 수 있었음 | 추적 설정을 해제하고 자기 이름의 원격 브랜치로 push |

### 7-2. 남아 있는 한계

검토 범위: `ApiKeyInterceptor.java`, 설정 두 파일, 새 테스트 3개, `compose.yaml`·`.env.example`·스크립트·`api.http` 변경분.

**확정한 결함 없음.** 아래는 알고 선택했거나 확인해 둘 한계입니다.

| 심각도 | 위치 | 문제 | 영향 | 제안 |
|---|---|---|---|---|
| 중간 (배포 시) | 배포 환경 | 키가 헤더로 오가므로 HTTP로 배포하면 중간에서 키가 노출될 수 있음 | 쓰기 보호가 무력화 | HTTPS를 제공하는 호스팅을 쓰고, 배포 후 `https://` 접속과 401 응답을 직접 확인 (Story 15) |
| 낮음 | `ApiKeyInterceptor.java` 전체 | 키 하나를 모든 사용자가 공유하고 교체하려면 서버를 다시 띄워야 함 | 키가 유출되면 서버 재시작과 키 교체가 필요 | 규모가 커지면 사용자별 키나 로그인 도입 검토 |
| 낮음 | `ApiKeyInterceptor.java:43–52` | 틀린 키를 반복해서 시도하는 것을 막지 않음 | 32자리 임의 값이면 현실적인 위험은 낮으나 로그가 쌓일 수 있음 | 필요하면 시도 횟수 제한 추가 |
| 정보 | `ApiKeyInterceptor.java:25` | GET이 열려 있어 목록의 모든 상품과 설명을 누구나 읽음 | 배포 DB에 실제 개인정보를 넣으면 노출됨 | 배포 DB에는 데모 데이터만 사용 |
| 정보 | `ApiKeyInterceptor.java:25` | 새로 추가되는 POST·PUT·DELETE는 자동으로 키가 필요해짐 | 공개해야 하는 쓰기 API가 생기면 이 규칙을 바꿔야 함 | 생길 때 결정 |
| 정보 | 알 수 없는 경로 | 존재하지 않는 주소로 POST할 때 401인지 404인지는 확인하지 않음 | 보호와는 무관하나 응답이 환경에 따라 다를 수 있음 | 필요하면 확인 |

## 8. 검증 결과

| 출처 | 내용 |
|---|---|
| 사용자 제공 (로컬 MySQL, Stub 모드 서버, PowerShell) | 키 없이 등록 → 401, 맞는 키로 등록 → 201, 키 없이 조회 → 200, 확인용 상품 삭제 → 204. 삭제 URL에 숫자가 아닌 값이 들어갔을 때는 400, 없는 id를 지정했을 때는 404. 확인용으로 만든 상품은 모두 삭제함 |
| 사용자 제공 (`api.http`, VS Code REST Client) | `.env`의 `API_KEY`를 읽는 `[정상 1]` 201, `[401-1]` 401, `[401-5]` 200이 예상대로 나옴 |
| 로컬 실행 결과 (AI, H2 + Stub 확인용 서버, 실제 HTTP) | 키 없이 등록 401, 맞는 키로 등록 201, 키 없이 조회 200, 삭제 204. 키가 없을 때 서버 시작 실패(`API_KEY is not set`) |
| 자동 테스트 | 테스트별 역할은 `CLAUDE.md` "테스트" 표 참고. 이 보고서에는 실행 결과를 싣지 않음 |
| 미검증 | HTTPS 환경에서의 동작, Docker Compose에서 `API_KEY`가 컨테이너로 전달되는지, Gemini 모드와의 조합, 존재하지 않는 경로로의 POST |

## 9. 놓치기 쉬운 부분과 후속 조치

- **로컬 실행에도 키가 필요합니다.** `API_KEY`를 설정하지 않으면 서버가 시작하지 않습니다. `.\mvnw.cmd spring-boot:run`, 확인용 서버, Docker Compose, 품질 측정 스크립트 모두 해당됩니다.
- **키는 터미널마다 따로입니다.** 환경 변수는 설정한 터미널에서만 유효합니다. 서버를 띄운 터미널과 요청을 보내는 터미널 양쪽에서 같은 값을 설정해야 합니다. 값이 다르면 맞는 키를 보내도 401입니다.
- **`.env`와 터미널 값을 맞춰야 합니다.** `api.http`는 `.env`의 `API_KEY`를 읽고 서버는 터미널의 `API_KEY`를 읽습니다. 둘이 다르면 401이 납니다.
- **400이 나온 것은 키 문제가 아닙니다.** 키가 틀렸으면 401이 나옵니다. 삭제 URL에 `<id>` 같은 자리 표시자를 그대로 두는 등 id가 숫자가 아닌 경우에 400이 나올 수 있으며, 이번 사례의 정확한 원인은 사용자가 확인한 것이 아니라 추정입니다.
- **빌드가 `NoSuchFileException`으로 실패하면** 서버나 다른 Maven 작업이 `target` 폴더를 같이 쓰고 있는 경우일 수 있습니다. 하나만 남기고 다시 실행합니다.
- 후속 후보: HTTPS 확인, health check를 열 때 `health`만 노출, 배포 후 URL 공개 전에 `https://`에서 키 없는 쓰기가 401인지 확인(모두 Story 15). 시도 횟수 제한은 필요할 때 별도 작업으로 진행합니다.
