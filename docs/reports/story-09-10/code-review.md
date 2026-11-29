# Story 9~10 코드 리뷰 보고서 (소급 작성)

- 대상: Story 9 Google Gemini API 연동, Story 10 AI 설명 검토 후 저장과 Flyway 도입 (후속 수정 포함)
- 보고서 작성일: 2026-11-29 / Story 진행 시점:
  - Story 9: 2026-11-01 (커밋 `842a4d4`, PR #7 병합 `97b095e`)
  - Story 10: 2026-11-02 (커밋 `ea2f5e8`, PR #8 병합 `dc0d5b0`)
  - 후속 수정: 2026-11-09 (커밋 `3188515`, PR #9 병합 `9e17e64`)
- 근거: Git 기록, 해당 커밋 시점의 코드·README, ADR `docs/adr/0001-separate-ai-draft-and-save.md`. 줄 번호는 **해당 커밋 시점 파일** 기준이며 지금 코드와 다를 수 있습니다.
- 작성 방식: 작성자(AI)의 **자체 검토**입니다. 사람이 수행한 독립 리뷰가 아닙니다.

## 1. 용어

| 용어 | 뜻 |
|---|---|
| REST 호출 | HTTP 요청으로 다른 서비스의 기능을 사용하는 것 |
| system instruction | AI에게 상품 정보와 따로 주는 작성 규칙 |
| finishReason | Gemini가 글쓰기를 멈춘 이유. `STOP`은 정상 종료 |
| 429 / 503 | 요청이 너무 많음 / 지금은 서비스를 쓸 수 없음 |
| 마이그레이션 | DB 구조 변경을 순서 있는 SQL 파일로 남기고 적용하는 것 |
| Flyway | 마이그레이션 파일을 적용하고 기록하는 도구 |
| baseline | 이미 있는 DB를 "이 버전까지는 적용됨"으로 표시하는 것 |
| open-in-view | 요청이 끝날 때까지 JPA 세션(와 DB 연결)을 열어 두는 Spring 설정 |

## 2. 작업 목표와 구현 범위

**Story 9 목표**: Stub 대신 실제 Gemini를 선택해 쓸 수 있게 하고, 외부 서비스의 실패를 구분해서 알립니다.

**Story 10 목표**: AI 초안을 사람이 확인·수정한 뒤에만 저장합니다. 컬럼을 추가해야 하므로 DB 구조 관리를 Flyway로 바꿉니다.

> 해설: Story 9까지는 AI가 문장을 만들어도 보여 주고 끝이었습니다. Story 10 뒤에는 "초안 만들기 → 사람이 읽고 고치기 → 저장하기"의 세 단계가 되고, 저장은 사람이 보낸 문장만 받습니다.

**범위에 포함**
- Story 9: `GeminiAiDescriptionClient`, `AI_CLIENT`로 구현체 전환, 503 추가, 타임아웃, 프롬프트 규칙, 가짜 Gemini 서버 테스트
- Story 10: `PUT /products/{id}/description`, `ProductResponse`, `Product.description`, Flyway V1·V2, `ddl-auto=validate`, DB 백업 파일의 Git 제외
- 후속 수정: `open-in-view=false`, 정상 종료가 아닌 Gemini 응답을 502 처리, 오래된 주석 수정

**범위에서 제외**
- Story 9: AWS Bedrock (원래 계획이었으나 신규 AWS 계정 확인이 기한 안에 끝나지 않아 Gemini로 변경. README 기록), 재시도, 호출 횟수 제한(Story 13)
- Story 10: 설명 이력, 검토 화면, 상품 등록·수정에서 설명 받기

## 3. 수용 기준별 충족 여부

| Story | 기준 | 결과 | 근거 |
|---|---|---|---|
| 9 | 설정에 따라 구현체 하나만 등록 | 충족 | `GeminiAiDescriptionClient.java:28`, `StubAiDescriptionClient.java:11`, `AiClientSelectionTest` |
| 9 | 키가 없으면 시작 실패 | 충족 | `GeminiAiDescriptionClient.java:55–57`, `geminiWithoutApiKeyFailsToStart` |
| 9 | 키를 URL에 넣지 않음 | 충족 | `GeminiAiDescriptionClient.java:84`, `sendsModelPathApiKeyHeaderAndPrompt` |
| 9 | 429→503, 타임아웃→504, 그 밖의 실패→502 | 충족 | `GeminiAiDescriptionClient.java:89–105`, `ProductDescriptionService.java:29–39` |
| 9 | 제공되지 않은 사양을 쓰지 말라고 지시 | 지시는 충족, 준수는 보장 안 됨 | `GeminiAiDescriptionClient.java:32–41` |
| 9 | 테스트가 실제 Google을 호출하지 않음 | 충족 | `FakeGeminiServer` (localhost) |
| 10 | 초안 생성은 저장하지 않음 | 충족 | `generatedDraftIsSavedOnlyAfterReview` |
| 10 | 검토한 설명 저장, 응답은 상품 | 충족 | `ProductController.java:56–62` |
| 10 | 빈 값·1001자 400, 1000자 허용 | 충족 | `ProductDescriptionRequest.java:10–11`, `descriptionWith1000CharactersIsSaved`, `tooLongDescriptionIsRejectedBeforeDatabase` |
| 10 | 이름·가격 수정 시 설명 유지 | 충족 (순차 요청 기준) | `ProductService.java:38–44`가 설명을 바꾸지 않음, `updatingProductKeepsSavedDescription`. 동시 요청은 7-2 참고 |
| 10 | 스키마를 파일로 관리 | 충족 | `db/migration/V1`, `V2`, `FlywayMigrationTest` |
| 후속 | AI 대기 중 DB 연결 점유 방지 | 설정 적용 | `application.properties:12` (`3188515`). 연결 점유를 직접 확인하는 테스트는 커밋에 없음 |
| 후속 | 잘린 응답 502 | 충족 | `GeminiAiDescriptionClient.java:127–131` (`3188515`), `truncatedTextBecomesAiClientException` |

## 4. 변경 파일과 목적

**Story 9 (`842a4d4`)**

| 파일 | 변경 | 목적 |
|---|---|---|
| `GeminiAiDescriptionClient.java` | 추가 | 요청 생성, 응답 파싱, 실패 분류 |
| `AiUnavailableException.java` | 추가 | 요청 한도 초과 구분 |
| `ProductDescriptionService.java` | 수정 | 503 변환 |
| `StubAiDescriptionClient.java` | 수정 | `stub`이거나 설정이 없을 때만 등록 |
| `application.properties` | 수정 | AI 선택, 모델, 주소, 키 참조, 타임아웃 |
| `FakeGeminiServer`, `GeminiAiDescriptionClientTest`, `AiClientSelectionTest`, `GeminiDescriptionIntegrationTest` | 추가 | 외부 호출 없는 검증 |
| `ProductDescriptionServiceTest`, `ProductDescriptionControllerTest` | 수정 | 503 |
| `README.md`, `CLAUDE.md`, `api.http` | 수정 | 설정 방법, API 계약 |

**Story 10 (`ea2f5e8`)**

| 파일 | 변경 | 목적 |
|---|---|---|
| `ProductResponse.java` | 추가 | 상품 응답 형식 고정 |
| `ProductDescriptionRequest.java` | 추가 | 저장 요청 검증 |
| `ProductController.java` | 수정 | 설명 저장 API, 응답을 DTO로 변환 |
| `ProductService.java` | 수정 | `updateDescription` |
| `Product.java` | 수정 | `description` 필드 |
| `db/migration/V1__create_products_table.sql`, `V2__add_product_description.sql` | 추가 | 테이블 구조 |
| `pom.xml` | 수정 | Flyway 의존성 2개 |
| `application.properties`, `application-local.properties`, 테스트 설정 | 수정 | `ddl-auto=validate`, baseline 설정 |
| `.gitignore` | 수정 | DB 백업 파일 제외 |
| 테스트 4개 파일, `README.md`, `CLAUDE.md`, `api.http` | 추가·수정 | 검증, 문서, 기존 DB 전환 절차 |

`application-local.properties`와 `local` 프로필은 이후 Story 11에서 제거됐습니다.

**후속 수정 (`3188515`)**: `GeminiAiDescriptionClient.java`, `GlobalExceptionHandler.java`(주석), 설정 파일 2개, `GeminiAiDescriptionClientTest`, `README.md`, `CLAUDE.md`

## 5. 실제 실행과 데이터 흐름

**초안 생성 (Story 9, 후속 수정 반영)**
```
POST /products/{id}/generate-description
  → ProductDescriptionService.generate
       상품 없음 → 404
       GeminiAiDescriptionClient.generate
         → POST {base-url}/models/{model}:generateContent   (헤더 x-goog-api-key)
             HTTP 429                    → AiUnavailableException → 503
             그 밖의 오류 상태           → AiClientException      → 502
             시간 초과                   → AiTimeoutException     → 504
             연결 실패·JSON 아님         → AiClientException      → 502
             후보 없음·finishReason≠STOP → AiClientException      → 502
             빈 텍스트                   → Service 검사           → 502
             정상                        → 200 (저장 안 함)
```

**검토 후 저장 (Story 10)**
```
PUT /products/{id}/description {"description":"..."}
  → ProductController (@Valid)          실패 → 400
  → ProductService.updateDescription    @Transactional, 없으면 404
  → 변경 감지 → UPDATE products ...
  → 200 {"id","name","price","description"}
```

## 6. 설계 결정

1번은 ADR 0001에 선택지와 이유가 남아 있습니다. 나머지의 "선택 이유"는 커밋 메시지·README·코드 주석의 기록이고, "대안"은 작성자가 덧붙인 비교입니다.

| # | 항목 | 고른 것 | 선택 이유 (기록) | 대안 |
|---|---|---|---|---|
| 1 | 저장 방식 | 생성과 저장 API 분리 | AI 문장이 검토 없이 상품 정보가 되지 않게 함 | 생성 즉시 저장 / 이력까지 관리 (ADR 0001) |
| 2 | 구현체 선택 | `@ConditionalOnProperty`, 기본 Stub | 키 없이도 실행 가능, 구현체 하나만 등록 | 코드에서 `if`로 분기: Service가 AI 종류를 알게 됨 |
| 3 | HTTP 도구 | `RestClient` + JDK `HttpClient` | 연결·읽기 타임아웃 지정 | Google SDK: 새 의존성 |
| 4 | 키 전달 | `x-goog-api-key` 헤더 | URL은 예외 메시지·로그에 남을 수 있음 | `?key=` 쿼리 |
| 5 | 429 처리 | 503으로 분리 | 잠시 후 다시 시도할 수 있는 상태를 구분 | 502에 합치기 |
| 6 | 응답 객체 | `ProductResponse` DTO | Entity를 그대로 응답하지 않고 필드·순서를 고정 | Entity 반환: 컬럼 추가가 곧 API 변경 |
| 7 | 스키마 관리 | Flyway + `validate` | 변경 이력을 파일로 남기고 어긋나면 시작 실패 | `ddl-auto=update`: 무엇이 바뀌었는지 남지 않음 |
| 8 | 기존 DB 전환 | `baseline-on-migrate=false`, 한 번만 수동으로 켬 | 실수로 다른 DB에 적용되는 것 방지 | 항상 `true` |

## 7. 자체 리뷰 발견 사항

검토 범위: 세 커밋의 `src/main` 변경분, 설정, 마이그레이션 SQL, 주요 테스트.

### 7-1. 당시 있었고 후속 수정으로 고친 항목

| 심각도 | 위치 (당시) | 문제 | 영향 | 조치 (`3188515`) |
|---|---|---|---|---|
| 중간 | `application.properties` (`ea2f5e8`) | open-in-view 기본값으로 AI 대기 중 DB 연결 점유 | 동시 요청이 많으면 다른 API까지 지연 가능 | `spring.jpa.open-in-view=false` |
| 중간 | `GeminiAiDescriptionClient.java:122–130` (`842a4d4`) | `finishReason`을 읽고도 확인하지 않음 | 중간에 잘린 문장이 200으로 나감 | 값이 있고 `STOP`이 아니면 502 |
| 낮음 | `GlobalExceptionHandler.java:41, 52` | 실제 동작과 다른 주석 | 코드 이해에 혼동 | 주석 수정 |

### 7-2. 남아 있는 한계 (지금 코드에도 해당)

| 심각도 | 위치 | 문제 | 영향 | 제안 |
|---|---|---|---|---|
| 중간 | `Product` Entity, `ProductService.java:38–52` (`ea2f5e8`) | `@Version`도 `@DynamicUpdate`도 없어 Hibernate가 조회 시점 값으로 컬럼을 함께 씀 | 이름 수정과 설명 저장이 동시에 오면 한쪽 변경이 덮어써질 수 있음. 코드 분석이며 재현하지 않음 | 낙관적 잠금 또는 변경 컬럼만 UPDATE (별도 fix) |
| 낮음 | `GeminiAiDescriptionClient.java:32–41` (`842a4d4`) | 프롬프트 규칙과 "상품 이름의 지시문 무시"는 요청일 뿐 | 없는 사양이나 이상한 문장이 초안에 나올 수 있음 | 사람의 검토를 유지 (Story 10), 품질 측정은 Story 12 |
| 정보 | `PUT /products/{id}/description` | 저장하는 문장이 AI 초안인지, 누가 검토했는지 확인하지 않음 | 로그인이 없어 누구나 저장 가능 | 인증 기능이 생기면 검토 |
| 정보 | `ProductDescriptionRequest.java:10` | `@NotBlank`라 저장한 설명을 비우는(`null`) 방법이 없음 | 지우려면 DB를 직접 수정해야 함 | 필요해지면 삭제 API 검토 |

## 8. 검증 결과

| 출처 | 내용 |
|---|---|
| 코드 대조 (이 보고서 작성 시) | 3절의 근거 파일과 줄, 테스트 이름을 해당 커밋에서 확인 |
| 과거 기록 | 커밋 메시지: Story 10에서 "기존 MySQL은 백업 후 한 번만 baseline해서 V2 적용함". 이 보고서에서 다시 확인하지 않음 |
| 자동 테스트 | 위 표의 테스트가 각 기준을 확인합니다. 이 보고서에는 실행 결과를 싣지 않았고, 작성하면서 다시 실행하지 않았습니다 |
| 미검증 | 실제 Gemini 호출, 실제 MySQL 마이그레이션 결과, 동시 수정 |

## 9. 놓치기 쉬운 부분과 후속 조치

- **적용한 마이그레이션 파일은 수정하지 않습니다.** 변경은 `V3__...` 새 파일로 합니다.
- **Story 9 이전에 만든 DB는 그냥 켜면 시작이 거부됩니다.** README "기존 DB를 Flyway로 전환" 절차(백업 → 구조 확인 → baseline 한 번)가 필요합니다.
- **`ddl-auto=validate`는 구조를 고치지 않습니다.** Entity만 바꾸고 SQL을 빠뜨리면 서버가 시작되지 않습니다.
- **Gemini 모드와 Stub 모드는 환경 변수로 갈립니다.** 이전 터미널의 `AI_CLIENT`가 남아 있으면 실제 호출이 일어납니다.
- 후속 후보: 동시 수정 덮어쓰기 수정(별도 fix로 보류 중).
