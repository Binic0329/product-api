# Story 13 코드 리뷰 보고서

- 대상: Story 13 AI API 호출 보호 (호출 횟수 제한, 사용량 기록)
- 보고서 작성일: 2026-11-29 / Story 진행 시점: 2026-11-29 (커밋 `05a6490`, PR #21 병합 커밋 `b0390a0`)
- 작성 방식: 작성자(AI)의 **자체 검토**입니다. 사람이 수행한 독립 리뷰가 아닙니다.

## 1. 용어

| 용어 | 뜻 |
|---|---|
| 호출 제한 (rate limit) | 정해진 시간 동안 허용하는 요청 수의 상한 |
| 고정 윈도우 | 시간을 같은 길이의 칸(여기서는 시계의 1분)으로 나누고, 칸마다 따로 세는 방식 |
| 429 Too Many Requests | "요청이 너무 많다"를 뜻하는 HTTP 상태 코드 |
| 사용량 로그 | AI 호출 1번마다 결과, 걸린 시간, 토큰 수를 서버 로그에 남긴 줄 |
| 토큰 | AI가 글을 읽고 쓰는 단위. 요금과 사용 한도의 기준 |
| thinking 토큰 | 모델이 답을 내기 전에 내부 추론에 쓴 토큰 |
| Stub 모드 | 실제 AI를 부르지 않고 고정 문구를 돌려주는 모드 |

## 2. 작업 목표와 구현 범위

**목표**: 설명 생성 요청이 몰려도 우리 서버가 먼저 AI 호출 수를 막고, 호출이 몇 번 있었고 어떻게 끝났는지 로그로 알 수 있게 합니다.

> 해설: 이전에는 `POST /products/{id}/generate-description`을 100번 보내면 Gemini도 100번 호출했습니다. 무료 한도가 바닥나거나(503), 유료라면 비용이 계속 나갑니다. 로그에는 실패만 남아서 성공한 호출이 몇 번이었는지도 알 수 없었습니다. 이제는 같은 분에 11번째 요청부터 AI를 부르지 않고 429를 돌려주며, 실제로 부른 호출은 성공이든 실패든 한 줄씩 남습니다.

**범위에 포함**
- 호출 제한기 `AiRateLimiter`와 429 응답 (`AI request limit exceeded`)
- 한도 설정 `ai.rate-limit.max-requests-per-minute` (환경 변수 `AI_RATE_LIMIT_PER_MINUTE`, 기본 10)
- 사용량 로그 `AI usage ...`, Gemini 토큰 로그 `AI tokens ...`
- 품질 측정 스크립트의 429 처리, Docker Compose의 환경 변수 전달, 문서 갱신

**범위에서 제외**
- 재시도: 실패할 때 다시 부르면 호출 수가 늘어납니다.
- 대체 문구 응답: "AI 실패 시 임의의 성공 응답을 만들지 않는다"는 기존 규칙과 맞지 않습니다.
- 서버 여러 대가 공유하는 제한(Redis 등): 배포하지 않으므로 필요하지 않습니다.
- `Retry-After` 응답 헤더, 사용량의 DB 저장

## 3. 수용 기준별 충족 여부

| 기준 | 결과 | 근거 |
|---|---|---|
| 한도를 넘으면 AI를 호출하지 않고 429 | 충족 | `ProductDescriptionService.java:33–36`이 AI 호출(41줄)보다 앞에 있음. `ProductDescriptionServiceTest.exceededLimitReturnsTooManyRequestsWithoutCallingAi` |
| 오류 응답 형식 유지 | 충족 | `ResponseStatusException`을 써서 기존 `GlobalExceptionHandler`가 `{"status","message"}`로 변환 |
| 없는 상품은 한도를 쓰지 않음 | 충족 | 상품 조회(30줄)가 제한 검사보다 앞. `AiRateLimitIntegrationTest` |
| 실패한 AI 호출도 1회로 셈 | 충족 | 호출 전에 차감하고 되돌리지 않음 (`AiRateLimiter.java:38`) |
| 동시 요청에도 한도를 넘지 않음 | 충족 | `synchronized` (`AiRateLimiter.java:29`), `concurrentCallsNeverExceedLimit` |
| 호출마다 결과와 시간 기록 | 충족 | `finally` 블록 (`ProductDescriptionService.java:61–65`) |
| Gemini 토큰 수 기록 | 충족 (실제 Gemini는 미확인) | `GeminiAiDescriptionClient.java:115, 119–126`. 가짜 Gemini 서버 테스트로만 검증 |
| 로그에 API 키·설명 본문이 없음 | 충족 | `logsTokenUsageWithoutKeyOrText`, `logsUsageForEveryAiCall` |
| 기존 인터페이스 유지 | 충족 | `AiDescriptionClient`와 Stub 구현은 바꾸지 않음 |

## 4. 변경 파일과 목적

| 파일 | 변경 | 목적 |
|---|---|---|
| `src/main/java/.../AiRateLimiter.java` | 추가 | 1분 단위 호출 제한 |
| `src/main/java/.../ProductDescriptionService.java` | 수정 | 제한 검사(429), 걸린 시간 측정과 사용량 로그 |
| `src/main/java/.../GeminiAiDescriptionClient.java` | 수정 | `usageMetadata` 파싱, 토큰 로그 |
| `src/main/java/.../ProductApiApplication.java` | 수정 | `Clock` Bean 등록 |
| `src/main/resources/application.properties` | 수정 | 한도 설정 |
| `src/test/resources/application.properties` | 수정 | 테스트용 한도 1000 |
| `src/test/java/.../AiRateLimiterTest.java` | 추가 | 제한기의 경계값, 초기화, 동시 호출 |
| `src/test/java/.../AiRateLimitIntegrationTest.java` | 추가 | 앱 전체에서 429 확인 |
| `ProductDescriptionServiceTest`, `ProductDescriptionControllerTest`, `GeminiAiDescriptionClientTest` | 수정 | 429, 사용량·토큰 로그. 생성자 인자 추가 반영 |
| `scripts/collect-descriptions.ps1` | 수정 | 429면 파일을 저장하지 않고 중단 |
| `compose.yaml`, `.env.example` | 수정 | Docker에 `AI_RATE_LIMIT_PER_MINUTE` 전달 |
| `README.md`, `CLAUDE.md`, `api.http` | 수정 | API 계약, 설정, 테스트 설명, 확인 방법 |

DB 구조는 바뀌지 않아 Flyway 마이그레이션은 추가하지 않았습니다.

## 5. 실제 실행과 데이터 흐름

```
POST /products/{id}/generate-description
  → ProductDescriptionController
  → ProductDescriptionService.generate(id)
       1) productService.findById(id)      없으면 404 (한도 사용 안 함)
       2) aiRateLimiter.tryAcquire()       false면 429 (AI 호출 안 함)
       3) aiDescriptionClient.generate()   Gemini면 응답을 받은 뒤 "AI tokens ..." 로그
            성공 → 200
            AiTimeoutException     → 504
            AiUnavailableException → 503
            AiClientException, 빈 응답 → 502
            그 밖의 예외          → 500
       4) finally: "AI usage productId=.. outcome=.. elapsedMs=.." 로그
```

> 해설: 429와 503은 둘 다 "지금은 못 한다"지만 막은 주체가 다릅니다. 429는 **우리 서버**가 AI를 부르기 전에 막은 것이고, 503은 **Gemini**가 429를 돌려줘서 우리가 바꿔 전달한 것입니다. 상태 코드만 보고 어느 쪽 한도에 걸렸는지 알 수 있습니다.

## 6. 설계 결정

1~4번은 개발자가 선택지를 보고 결정했습니다.

| # | 결정 | 고른 것 | 대안 | 선택 이유 |
|---|---|---|---|---|
| 1 | 초과 시 상태 코드 | 429 새로 추가 | 기존 503 재사용 | 우리 서버의 제한과 Gemini의 제한을 구분 |
| 2 | 제한 단위 | 서버 전체 카운터 1개 | IP별 | 로그인 기능이 없고, 목적이 Gemini 한도 보호 |
| 3 | 한도 값 | 1분 10회 | 5회, 30회 | Gemini 무료 한도보다 먼저 우리 서버에서 막기 위함 |
| 4 | 기록 위치 | 서버 로그 | DB 테이블 | 스키마와 API 계약 변경이 필요 없음 |

아래는 구현하면서 승인된 계획에 따라 정한 내용입니다.

| 항목 | 선택 | 대안과 비교 |
|---|---|---|
| 제한 알고리즘 | 고정 윈도우 | 토큰 버킷은 더 고르게 막지만 코드가 복잡함 |
| 토큰 수 전달 | Gemini 구현체가 직접 로그 | 인터페이스 반환 타입을 바꾸면 Stub과 기존 테스트까지 수정해야 함 |
| 시간 주입 | `Clock` Bean | 시간을 직접 읽으면 테스트가 실제로 1분을 기다려야 함 |
| 음수 한도 | 서버 시작 실패 | 허용하면 모든 요청이 조용히 429가 됨. 0은 전부 차단 용도로 허용 |

관련 ADR은 없습니다.

## 7. 자체 리뷰 발견 사항

### 7-1. 커밋 전에 고친 항목

AI 코드 리뷰 명령(`/code-review`)의 지적을 개발자가 확인하고 모두 고치도록 결정했습니다.

| 문제 | 조치 |
|---|---|
| 품질 측정 스크립트가 429 응답을 평가 기록에 실패로 저장 | 429면 중단하고 파일을 저장하지 않음 |
| `api.http`의 "1분 안에 11번" 안내가 실제 동작과 다름 | "시계의 같은 분에, 앞선 호출을 합쳐"로 수정 |
| 음수 한도에도 서버가 시작됨 | `IllegalStateException`으로 시작 실패 |
| H2 확인용 서버는 테스트 설정(한도 1000)을 읽어 429를 볼 수 없음 | `CLAUDE.md`에 한도 옵션 안내 추가 |
| thinking 토큰이 로그에 없어 합계가 맞지 않을 수 있음 | `thoughtsTokenCount` 기록 |
| Docker에서 한도 환경 변수가 전달되지 않음 | `compose.yaml`, `.env.example` 수정 |

### 7-2. 남아 있는 한계

검토 범위: `AiRateLimiter.java`, `ProductDescriptionService.java`, `GeminiAiDescriptionClient.java` 변경분, 설정 파일, 새 테스트, `collect-descriptions.ps1` 변경분.

**확정한 결함 없음.** 아래는 알고 선택했거나 확인해 둘 한계입니다.

| 심각도 | 위치 | 문제 | 영향 | 제안 |
|---|---|---|---|---|
| 낮음 | `AiRateLimiter.java:29–40` | 고정 윈도우라 분 경계 앞뒤로 짧은 시간에 최대 20회 통과 | Gemini의 분당 한도에 먼저 걸려 503이 날 수 있음 | 문제가 되면 토큰 버킷이나 이동 윈도우로 변경 |
| 낮음 | `AiRateLimiter.java:14–15` | 횟수가 서버 메모리에만 있음 | 재시작하면 0부터 셈. 서버가 여러 대면 대수만큼 한도가 늘어남 | 배포·확장할 때 공유 저장소 검토 |
| 낮음 | `GeminiAiDescriptionClient.java:124–125` | 토큰 로그에 `productId`가 없음 | 동시 호출이면 어느 상품의 토큰인지 짝짓기 어려움 | 요청 식별자를 로그에 함께 남기는 방식 검토 |
| 정보 | `AiRateLimiter` 전체 | 한도를 모든 사용자가 공유함 | 한 사용자가 다 쓰면 다른 사용자도 429 | 로그인 기능이 생기면 사용자별 제한 검토 |
| 정보 | `AiRateLimiter.java:31` | 시계가 이전 분으로 되돌아가도 카운터가 초기화됨 | 서버 시간이 크게 보정될 때만 해당 | 현재는 조치하지 않음 |
| 정보 | `GeminiAiDescriptionClient.java:98–115` | Gemini가 오류 상태 코드를 주거나 응답이 없으면 토큰 로그가 없음 | `AI usage`의 `outcome`으로만 확인 가능 | 현재는 조치하지 않음 |
| 정보 | `scripts/collect-descriptions.ps1:49–51` | 429 외의 실패(502, 503, 504)는 이전처럼 기록에 저장됨 | AI 장애가 기록에 섞일 수 있음 | 필요하면 200이 아닌 응답 모두 중단 |

## 8. 검증 결과

| 출처 | 내용 |
|---|---|
| 사용자 제공 (H2 + Stub 서버) | 한도 10에서 10번째까지 200, 11번째 429. 없는 상품 404, 분이 바뀐 뒤 200. 서버 로그에서 `AI usage`와 `AI request limit exceeded` 확인 |
| 로컬 실행 결과 (AI, H2 + Stub 서버) | 품질 측정 스크립트: 한도 3이면 4번째에서 중단하고 파일을 만들지 않으며 상품 목록은 `[]`. 한도 10이면 8건 저장 |
| 로컬 실행 결과 (AI, Docker Compose 확인용 프로젝트) | 한도 3 설정이 컨테이너에 전달됨. 1~3번째 200, 4번째 429. 확인 후 컨테이너·볼륨·네트워크 삭제 |
| 자동 테스트 | 테스트별 역할은 `CLAUDE.md` "테스트" 표 참고. 이 보고서에는 실행 결과를 싣지 않음 |
| 미검증 | 실제 Gemini 호출의 토큰 로그, thinking 토큰이 오는 실제 응답 |

## 9. 놓치기 쉬운 부분과 후속 조치

- **Stub 모드에도 제한이 적용됩니다.** 개발 중에 설명 생성을 반복하면 429가 날 수 있습니다.
- **"1분에 10번"은 시계의 분 기준입니다.** 마지막 요청부터 60초가 아니라, 분이 바뀌면 초기화됩니다.
- **H2 확인용 서버는 테스트 설정을 읽습니다.** 429를 보려면 `--ai.rate-limit.max-requests-per-minute=10`을 지정합니다.
- **품질 측정 스크립트는 샘플이 8개**라서 서버 한도가 8 미만이면 한 번에 끝낼 수 없습니다.
- **로그는 파일로 저장하지 않습니다.** 콘솔을 닫으면 사용량 기록도 사라집니다.
- 후속 후보: 실제 Gemini 토큰 로그 확인, 제한 방식 ADR 작성, 로그에 요청 식별자 추가. 모두 필요할 때 별도 작업으로 진행합니다.
