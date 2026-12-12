# Story 15 코드 리뷰 보고서

- 대상: Story 15 배포와 소규모 실사용 피드백 (health check, `PORT` 설정, 읽기 전용 화면, Railway 배포, 테스터 피드백 반영)
- 보고서 작성일: 2026-12-12 / Story 진행 시점: 2026-12-08 ~ 2026-12-10
  - 코드: `66d5054` (PR #26), `709eac1`·`deb526c` (PR #27), `6d0c242` (PR #28)
  - 문서: `089e9c4` (PR #29, 배포·운영 기록). README 재구성(PR #30·#31)은 Story 15 이후의 문서 작업이라 이 보고서 범위에 넣지 않았습니다
- 작성 방식: 작성자(AI)의 **자체 검토**입니다. 사람이 수행한 독립 리뷰가 아닙니다.

## 1. 용어

| 용어 | 뜻 |
|---|---|
| 배포 | 내 PC가 아닌 인터넷의 서버에서 앱을 실행해, 주소만 알면 누구나 접속할 수 있게 하는 것 |
| PaaS (Railway) | 서버 운영체제나 네트워크를 직접 관리하지 않고, 코드 저장소를 연결하면 빌드·실행·HTTPS 주소까지 대신 해 주는 클라우드 서비스. Railway는 그중 하나입니다 |
| health check | "이 서버가 살아 있고 요청을 받을 수 있는가"를 확인하는 주소. 배포 플랫폼이 주기적으로 불러 보고, 실패하면 새 버전으로 교체하지 않습니다 |
| Spring Boot Actuator | health check 같은 운영용 주소를 제공하는 Spring Boot 라이브러리. 설정값·내부 구조를 보여 주는 주소도 있어서 필요한 것만 열어야 합니다 |
| 환경 변수 `PORT` | 배포 플랫폼이 "이 포트로 요청을 받아라"라고 앱에 넘겨 주는 값 |
| 정적 리소스 | 서버가 가공하지 않고 파일 그대로 보내는 HTML·CSS·JavaScript. Spring Boot는 `src/main/resources/static`의 파일을 그대로 제공합니다 |
| XSS | 화면에 표시한 글자가 HTML·스크립트로 해석되어 남의 브라우저에서 실행되는 공격 |
| `word-break: keep-all` | 한글·중국어·일본어 문장을 글자 단위가 아니라 띄어쓰기 단위로만 줄바꿈하게 하는 CSS 설정 |

## 2. 작업 목표와 구현 범위

**목표**: Story 14까지 만든 API를 실제로 인터넷에 올리고, 개발자가 아닌 사람 몇 명에게 써 보게 해서 피드백을 받아 고친 뒤 다시 배포합니다. 장기 운영이 아니라 **배포 경험과 소규모 실사용 피드백**이 목적이라, 짧게 운영한 뒤 종료합니다.

> 해설: 지금까지는 `api.http`로 내 PC의 서버(`localhost:8080`)에 요청을 보냈습니다. 이번에는 Railway가 준 `https://...` 주소에 서버를 올리고, 친구 4명이 휴대폰으로 그 주소를 열어 "Wireless Mouse 25,000원" 같은 상품 목록과 AI가 쓴 설명을 읽어 봅니다. 그 과정에서 "단어 중간에서 줄이 바뀌어 읽기 불편하다"는 의견을 받아 CSS 한 줄을 고치고 다시 배포했습니다.

**범위에 포함**
- 배포 준비: `spring-boot-starter-actuator` 추가, `/actuator/health`만 공개(상세 정보 숨김), `server.port=${PORT:8080}`
- 테스터용 읽기 전용 화면: `static/index.html`이 기존 `GET /products`를 불러 카드로 표시
- Railway 배포: 저장소의 `Dockerfile`로 빌드, MySQL 볼륨, CI 통과 후 자동 배포, health check 통과 시 교체
- 공개 전 보안 확인, 데모 상품 6개와 검토한 설명 입력
- 테스터 4명 피드백 수집(구글 폼)과 반영: 한글 줄바꿈 수정(코드), 키보드 설명 수정(운영 DB 데이터)
- README에 배포·운영 기록 추가

**범위에서 제외**
- 테스터의 쓰기(등록·수정·삭제·AI 호출): 키가 하나뿐이고 사용자 구분이 없어서 키를 나눠 주지 않았습니다. 쓰기 기능은 자동 테스트로 검증합니다.
- 장기 운영, 커스텀 도메인, 모니터링 알림
- 테스터가 요청한 기능(정렬, 상세 보기, 필터): 다음 개선 후보로 남김
- 화면 디자인 프레임워크, 서버 렌더링(Thymeleaf)

## 3. 수용 기준별 충족 여부

| 기준 | 결과 | 근거 |
|---|---|---|
| health check가 키 없이 200 `{"status":"UP"}` | 충족 | `application.properties:8–10`, `HealthCheckIntegrationTest.healthIsOpenWithoutKeyAndHidesDetails` |
| health 응답에 DB 종류 등 상세 정보 없음 | 충족 | `show-details=never`. 같은 테스트에서 `$.components`, `$.details`가 없음을 확인 |
| health 외 Actuator 주소(`/actuator`, env, beans 등)는 열리지 않음 | 충족 | `exposure.include=health`, `discovery.enabled=false`. `otherActuatorEndpointsAreNotExposed`에서 6개 주소 404 |
| 배포 플랫폼의 `PORT`를 쓰고, 없으면 8080 | 충족 | `application.properties:4`. 배포 환경에서 정상 접속(사용자 제공) |
| `/`에서 키 없이 상품 목록 화면 | 충족 | `WebViewIntegrationTest.rootShowsIndexPageWithoutKey` (`index.html`로 forward) |
| 화면은 기존 API를 쓰고, 쓰기·키를 다루지 않음 | 충족 | `index.html:60` `fetch('/products')`. `indexPageIsReadOnlyViewOfProductsApi`에서 `X-API-Key`, `method:` 문자열이 없음을 확인 |
| AI 설명을 HTML로 해석하지 않음 (XSS 방지) | 충족 | `index.html:50–55` `textContent`만 사용. 테스트에서 `innerHTML`이 없음을 확인 |
| 기존 API 계약 유지 | 충족 | 백엔드 Java 코드 변경 없음. `/actuator/health`, `/`만 추가 |
| 공개 전 보안 확인 후에만 주소 전달 | 충족 (사용자 제공) | https, 키 없는 `POST` 401, `/actuator/env` 404, health 상세 비노출, 배포 로그에 키 값 없음을 확인 |
| 테스터 피드백을 받아 수정·재배포 | 충족 | 줄바꿈: `index.html:9` `word-break: keep-all` (PR #28 → CI → 자동 재배포). 수정 전후 휴대폰 화면 비교(사용자 제공) |
| 비밀값이 코드·문서·로그에 없음 | 충족 (제한적) | DB 계정, `API_KEY`, `GEMINI_API_KEY`는 Railway 변수에 사용자가 직접 입력. 배포 주소는 README 캡처에서 일부 가림 |

## 4. 변경 파일과 목적

| 파일 | 변경 | 목적 |
|---|---|---|
| `pom.xml` | 수정 | `spring-boot-starter-actuator` 추가 |
| `src/main/resources/application.properties` | 수정 | `server.port=${PORT:8080}`, Actuator를 health만 공개 |
| `src/test/resources/application.properties` | 수정 | 테스트에도 같은 Actuator 설정 (실제 서버와 같은 조건으로 검증) |
| `src/main/resources/static/index.html` | 추가 → 수정 2회 | 읽기 전용 화면(PR #27), 가격표 테마(PR #27), 한글 줄바꿈 수정(PR #28) |
| `src/test/java/.../HealthCheckIntegrationTest.java` | 추가 | health 개방·상세 비노출, 다른 Actuator 주소 404 |
| `src/test/java/.../WebViewIntegrationTest.java` | 추가 → 수정 | `/` 개방, 읽기 전용, `innerHTML` 없음, `word-break: keep-all` 유지 |
| `README.md`, `CLAUDE.md`, `api.http` | 수정 | API 표, 설정, 테스트 표, 배포·운영 기록(PR #29), health 확인 요청 |
| `docs/images/*.png` (5장) | 추가 (PR #29) | 배포 화면, 보안 확인, 수정 전후 휴대폰 화면, 요청 그래프. 배포 주소는 일부 가림 |

DB 구조는 바뀌지 않아 Flyway 마이그레이션은 없습니다. Railway 설정(빌드 방식, health check 경로, CI 대기)은 Railway 대시보드에서 사용자가 직접 지정했으며 저장소에는 설정 파일이 없습니다.

## 5. 실제 실행과 데이터 흐름

**배포 흐름**
```
main에 PR 병합
  → GitHub Actions CI (전체 테스트, H2)
  → (CI 통과를 기다린 뒤) Railway가 Dockerfile로 이미지 빌드
  → 새 컨테이너 시작: PORT 환경 변수로 포트 결정, Flyway가 V1·V2 적용(첫 시작 때만)
  → Railway가 /actuator/health 호출 → 200 UP이면 새 버전으로 교체
```

**테스터가 화면을 여는 흐름**
```
휴대폰 브라우저 → GET /                     (키 없음)
  → ApiKeyInterceptor: GET이라 통과
  → Spring Boot 정적 리소스 → index.html
브라우저 JavaScript → fetch('/products')    (키 없음)
  → ProductController → ProductService → ProductRepository → MySQL
  → [{"id":1,"name":"...","price":25000,"description":"..."}, ...]
  → 카드마다 이름, "25,000원", 설명(없으면 "설명 없음")을 textContent로 표시
```

> 해설: 화면은 "API를 쓰는 손님" 중 하나일 뿐입니다. `api.http`로 `GET /products`를 보내던 것을 브라우저의 JavaScript가 대신 보내고, 받은 JSON을 카드 모양으로 그립니다. 그래서 백엔드 코드는 한 줄도 바꾸지 않았고, 화면이 보여 주는 데이터는 API 응답과 항상 같습니다.

## 6. 설계 결정

개발자가 선택지를 보고 결정했습니다. 별도 ADR은 없습니다.

| # | 결정 | 고른 것 | 대안 | 선택 이유 |
|---|---|---|---|---|
| 1 | 호스팅 | Railway 30일 체험 (앱 + MySQL 같은 프로젝트) | 무료 MySQL 서비스 + 다른 앱 호스팅 | 카드 등록·자동 결제 없이 앱과 DB를 한곳에 둘 수 있음. 검토 시점에 무료 MySQL 서비스 중 하나는 종료되어 탈락 |
| 2 | 테스터 접근 범위 | 키 없이 조회(GET)만 | 테스터에게 키를 주고 쓰기까지 허용 | 키가 하나뿐이고 사용자 구분이 없어서, 키를 나눠 주면 누구나 모든 상품을 지울 수 있음. 쓰기 기능은 자동 테스트가 검증 |
| 3 | 화면 구현 방식 | `static/index.html` + JavaScript로 기존 `GET /products` 호출 | Thymeleaf 서버 렌더링 + 화면용 컨트롤러 | "API 프로젝트인데 화면이 API를 안 쓰는 건 이상하다"(개발자 판단). 백엔드 변경 없이 API 계약을 그대로 보여 줌 |
| 4 | health check 공개 범위 | health만, 상세 정보 숨김 | Actuator 기본값 / 상세 공개 | env·beans 등은 설정값과 내부 구조를 드러냄. 플랫폼은 UP/DOWN만 알면 충분 |
| 5 | 줄바꿈 수정 | `body`에 `word-break: keep-all` | 문장을 짧게 고치기 / 글자 크기 줄이기 | 데이터는 그대로 두고 표시 방식만 고침. 기존 `overflow-wrap: anywhere`가 남아 있어 띄어쓰기 없는 긴 영문은 여전히 줄바꿈됨 |
| 6 | 키보드 설명 | 운영 DB의 설명만 수정, 상품명 '적축'은 유지 | 상품명 변경 / 프롬프트 수정 | 설명에 상품명에 없는 특징("부드러운 타건감")이 들어간 것이 문제. 상품명은 실제 쓰이는 용어라 유지(개발자 결정) |

구현하면서 정한 내용입니다.

| 항목 | 선택 | 이유 |
|---|---|---|
| 포트 설정 | `${PORT:8080}` | 로컬에서는 기존처럼 8080, 배포 환경에서는 플랫폼이 준 값. 설정 파일 하나로 두 환경 지원 |
| 테스트 설정 | 테스트용 `application.properties`에도 Actuator 설정 복사 | 테스트가 실제 서버와 같은 노출 조건에서 돌아야 "health만 열림"을 검증할 수 있음 |
| 테스트 MockMvc | 기본 헤더 없는 `webAppContextSetup` | 배포 플랫폼과 테스터는 `X-API-Key`를 보내지 않으므로 같은 조건으로 확인 |
| 화면 상단 문구 | `GET /products`를 그대로 표시 | 비전문가에게 어색할 수 있으나, 피드백에서 지적이 나오면 고치기로 함. 실제 지적은 없었음 |

## 7. 자체 리뷰 발견 사항

### 7-1. 진행 중 고친 항목

| 문제 | 조치 |
|---|---|
| 휴대폰 폭에서 "움직 / 이며"처럼 한글 단어 중간에서 줄이 바뀜 (테스터 피드백) | `index.html:9`에 `word-break: keep-all`. 이 설정이 빠지면 실패하는 테스트(`koreanTextWrapsAtWordBoundaries`)를 먼저 추가 |
| 키보드 설명에 상품명에 없는 특징이 들어감 (테스터 4명 전원이 가장 어색한 설명으로 선택) | 운영 DB에서 `PUT /products/{id}/description`으로 설명만 수정. 코드 변경 없음 |
| 데모 설명 초안 6개 중 1개에 오타와 상품명에 없는 기능("데이터 전송") | 검토 단계에서 발견해 고친 뒤 저장 (Story 10의 초안·저장 분리가 실제로 쓰인 사례) |
| 첫 "수정 후" 휴대폰 캡처가 재배포 완료 전에 찍힘 | 배포 상태가 ACTIVE가 된 뒤 다시 캡처 |

### 7-2. 남아 있는 한계

검토 범위: `application.properties`(main·test)의 포트·Actuator 설정, `index.html` 전체, `HealthCheckIntegrationTest`, `WebViewIntegrationTest`, README 배포 기록.

**확정한 결함 없음.** 아래는 알고 선택했거나 확인해 둘 한계입니다.

| 심각도 | 위치 | 문제 | 영향 | 제안 |
|---|---|---|---|---|
| 낮음 | `WebViewIntegrationTest.java:42–59` | 테스트는 HTML 파일에 특정 문자열이 있는지만 봅니다. 실제 화면 그리기, 줄바꿈, 오류 문구는 자동으로 확인하지 않습니다 | CSS나 JavaScript가 문자열은 남긴 채 동작만 깨지면 테스트가 잡지 못함 | 화면이 커지면 브라우저 테스트(Playwright 등) 도입 검토. 지금은 브라우저 수동 확인 |
| 낮음 | `WebViewIntegrationTest.java:51` | 쓰기 요청 금지를 `method:` 문자열이 없는지로만 확인합니다 | `method :`처럼 다르게 쓰면 통과할 수 있음 | 현재 화면에는 쓰기 코드가 없어 실제 위험은 없음. 화면을 고칠 때 함께 확인 |
| 낮음 | 배포 환경 | Gemini 과부하(503)가 우리 API에서는 502 `AI service error`로 응답됨 (데모 데이터 입력 중 2건) | 원인 구분이 어려움. 계약대로의 동작이라 결함은 아님 | Gemini 503을 우리 503으로 구분할지 검토 |
| 정보 | `GET /products` | 페이징 없이 전체 목록을 키 없이 공개 | 데이터가 많아지면 응답이 커짐. 데모 6개에서는 문제없음 | 페이징은 미룬 후속 작업 |
| 정보 | 배포 환경 | `GET /products`가 약 1.7초 걸린 기록이 한 번 있음 | 원인 미확인. 테스터 체감은 4명 중 3명이 3초 이내 | 장기 운영 시 응답 시간 측정 |
| 정보 | 배포 환경 | 브라우저가 자동으로 요청하는 `/favicon.ico`가 404 | 동작 영향 없음. 4xx 그래프에 섞여 보임 | 필요하면 아이콘 추가 |
| 정보 | 배포 환경 | 배포 환경의 health 응답에 `groups: ["liveness","readiness"]`가 추가로 보임 | 상세 정보는 아님. 클라우드 환경으로 인식되면 Spring Boot가 probe 그룹을 켜는 것으로 추정(미확인) | 그대로 둠 |

## 8. 검증 결과

| 출처 | 내용 |
|---|---|
| 사용자 제공 (배포 환경, 공개 전) | https 접속 정상, 키 없는 `POST /products` 401 `Invalid or missing API key`, `/actuator/env` 404, `/actuator/health` 200 `UP`(상세 없음), 배포 로그에 키 값 없음 |
| 사용자 제공 (배포 환경, 데모 데이터) | Gemini 모드로 초안 6개 생성 → 검토 → `PUT .../description`으로 저장. 초안 생성 중 2건 502(로그상 Gemini 503), 다시 요청해 성공 |
| 사용자 제공 (테스터 4명, 구글 폼) | 전원 휴대폰, 접속 3초 이내 3명·3~10초 1명, 가독성 편함 3·보통 1, 가장 어색한 설명 키보드 4명, 띄어쓰기 불편 의견 1건, 원하는 기능 정렬 3·상세 보기 3·종류별 보기 2·가격대 필터 1·사진 1 |
| 사용자 제공 (재배포 후) | 수정 전후 휴대폰 화면 비교: 단어 단위 줄바꿈, 키보드 설명 수정 반영 (README 캡처) |
| 사용자 제공 (Railway Metrics) | 운영 기간 HTTP 요청 총 109건, 메모리 1GB 중 약 270~320MiB, CPU 평소 약 0.004코어 |
| 자동 테스트 | `HealthCheckIntegrationTest`, `WebViewIntegrationTest`가 위 수용 기준을 확인. 테스트별 역할은 `CLAUDE.md` "테스트" 표 참고. 이 보고서에는 실행 결과를 싣지 않음 |
| 미검증 | DB가 끊겼을 때 health가 503 `DOWN`을 주는지(배포 환경), 화면의 오류 문구(`fetch` 실패 시), PC 브라우저 화면, Docker Compose에서의 `/actuator/health` |

> 해설: 자동 테스트는 MockMvc로 HTML 파일과 JSON 응답을 확인할 뿐, 실제 휴대폰 화면을 그려 보지는 않습니다. 그래서 "줄바꿈이 고쳐졌다"는 판단은 테스트가 아니라 재배포 후 휴대폰 화면을 비교한 결과에 근거합니다. 테스트는 그 CSS 설정이 나중에 실수로 지워지지 않게 지키는 역할입니다.

## 9. 놓치기 쉬운 부분과 후속 조치

- **배포는 종료했습니다.** Railway 프로젝트(앱·MySQL)와 배포용 Gemini 키는 사용자가 삭제했습니다. README의 배포 기록과 캡처만 남아 있습니다.
- **health check는 DB도 함께 봅니다.** DB 연결이 끊기면 `UP` 대신 `DOWN`(503)이 되어 플랫폼이 새 버전을 교체하지 않습니다. 배포가 계속 실패하면 앱보다 DB 연결 설정(계정, 주소 변수)을 먼저 확인합니다.
- **화면은 GET만 씁니다.** 화면에 등록·삭제 버튼을 추가하려면 키를 브라우저 코드에 넣어야 하는데, 그러면 누구나 키를 볼 수 있습니다. 쓰기 화면이 필요해지면 로그인 같은 별도 인증부터 설계해야 합니다.
- **사람 검토도 놓칠 수 있습니다.** '적축'(키보드 스위치 종류) 설명은 데모 데이터 입력 때 검토를 통과했지만, 테스터 4명 전원이 가장 어색하다고 골랐습니다. 환각을 막는 규칙("제공된 이름·가격만 사용")과 비전문가를 위한 친절한 설명이 부딪힌 사례입니다.
- 후속 후보: 정렬·상세 보기·종류별·가격대 필터(테스터 요청), Gemini 503 구분, 페이징, 화면 브라우저 테스트.
