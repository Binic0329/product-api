# Story 7~8 코드 리뷰 보고서 (소급 작성)

- 대상: Story 7 POST 201 응답과 상품명 길이 검증, Story 8 AI 상품 설명 생성 API (Stub)
- 보고서 작성일: 2026-11-29 / Story 진행 시점: Story 7은 2026-10-28 (커밋 `f3ddc83`, PR #2 병합 `338b06b`), Story 8은 2026-10-29 (커밋 `18ae839`, PR #6 병합 `ca7df1a`)
- 근거: Git 기록, 해당 커밋 시점의 코드와 README. 줄 번호는 **해당 커밋 시점 파일** 기준이며 지금 코드와 다를 수 있습니다.
- 작성 방식: 작성자(AI)의 **자체 검토**입니다. 사람이 수행한 독립 리뷰가 아닙니다.

## 1. 용어

| 용어 | 뜻 |
|---|---|
| 201 Created | 요청으로 새 자원이 만들어졌다는 HTTP 상태 코드 |
| 502 Bad Gateway | 뒤에서 부른 다른 서비스가 실패했다는 상태 코드 |
| 504 Gateway Timeout | 뒤에서 부른 다른 서비스가 제때 응답하지 않았다는 상태 코드 |
| 경계값 | 허용과 거부가 갈리는 값 (여기서는 255자와 256자) |
| Stub | 실제 대상 대신 정해진 값을 돌려주는 대체 구현 |
| 인터페이스 | "무엇을 할 수 있는지"만 정한 규격. 실제 동작은 구현 클래스가 담당 |

## 2. 작업 목표와 구현 범위

**Story 7 목표**: 상품 등록 성공을 201로 알리고, DB에 들어가지 않는 긴 상품명을 500이 아닌 400으로 거절합니다.

**Story 8 목표**: `POST /products/{id}/generate-description`을 만들되, 실제 AI 없이도 성공과 실패 흐름을 완성합니다.

> 해설: Story 7 전에는 300자 이름을 보내면 검증을 통과한 뒤 DB에서 실패해 "Internal server error"가 나갔습니다(커밋 메시지 기록). 보낸 쪽은 무엇이 틀렸는지 알 수 없었습니다. Story 8은 AI 회사를 정하기 전에 "AI가 앉을 자리"를 먼저 만든 작업입니다.

**범위에 포함**
- Story 7: `@ResponseStatus(HttpStatus.CREATED)`, `@Size(max = 255)`, 경계값 테스트, README·`api.http` 갱신
- Story 8: Controller, Service, 응답 record, AI 인터페이스, Stub, AI 예외 2종, 테스트, README·`CLAUDE.md`·`api.http` 갱신

**범위에서 제외**
- 실제 AI 모델 연동 (Story 9로 분리)
- 생성한 설명의 DB 저장 (Story 10에서 추가)
- AI 호출 횟수 제한 (Story 13에서 추가)

## 3. 수용 기준별 충족 여부

| Story | 기준 | 결과 | 근거 |
|---|---|---|---|
| 7 | 등록 성공 시 201 | 충족 | `ProductController.java:39`, `ProductControllerTest.createProductReturnsSavedProductWithGeneratedId` |
| 7 | 255자 허용 | 충족 | `ProductRequest.java:18`, `createProductAllowsNameWith255Characters`, `nameWith255CharactersIsSaved` |
| 7 | 256자 이상 400, Service에 닿지 않음 | 충족 | `createProductRejectsNameWith256Characters` (`verifyNoInteractions`) |
| 7 | PUT에도 같은 규칙 | 충족 | 같은 `ProductRequest`를 사용. 수정 검증 테스트의 잘못된 본문 목록에 256자 추가 |
| 8 | 성공 시 200과 `{productId, description}` | 충족 | `ProductDescriptionController.java:20–23`, `ProductDescriptionResponse.java:4` |
| 8 | DB에 저장하지 않음 | 충족 | Service에 저장 호출이 없음. `generateDescriptionUsesStubAndDoesNotChangeDatabase` |
| 8 | 없는 상품은 AI 호출 없이 404 | 충족 | `ProductDescriptionService.java:24`가 AI 호출(28줄)보다 앞. `generateThrowsNotFoundWithoutCallingAi` |
| 8 | AI 실패·빈 응답 502, 지연 504 | 충족 | `ProductDescriptionService.java:29–42` |
| 8 | AI 내부 메시지 비노출 | 충족 | `aiErrorDoesNotExposeInternalDetails` |
| 8 | AI 예외가 아닌 오류는 500 | 충족 | `catch`가 AI 예외만 잡음. `unexpectedErrorIsNotConvertedToAiError` |
| 8 | 기존 CRUD 코드 유지 | 충족 | 커밋의 변경 파일에 기존 상품 CRUD 소스가 없음 |

## 4. 변경 파일과 목적

**Story 7 (`f3ddc83`)**

| 파일 | 변경 | 목적 |
|---|---|---|
| `src/main/java/.../ProductController.java` | 수정 | POST 성공 코드 201 |
| `src/main/java/.../ProductRequest.java` | 수정 | 상품명 255자 제한 |
| `ProductControllerTest`, `ProductApiIntegrationTest` | 수정 | 201 반영, 경계값과 DB 미저장 확인 |
| `README.md`, `api.http` | 수정 | API 표, 요청 규칙, 256자 확인 요청 |

**Story 8 (`18ae839`)**

| 파일 | 변경 | 목적 |
|---|---|---|
| `ProductDescriptionController.java` | 추가 | 새 엔드포인트 |
| `ProductDescriptionService.java` | 추가 | 상품 조회, AI 호출, 예외를 상태 코드로 변환 |
| `ProductDescriptionResponse.java` | 추가 | 응답 형식 |
| `AiDescriptionClient.java` | 추가 | AI 호출 규격 |
| `StubAiDescriptionClient.java` | 추가 | 고정 문구 구현 |
| `AiClientException.java`, `AiTimeoutException.java` | 추가 | AI 실패의 종류 구분 |
| `ProductDescription{Controller,Service,Integration}Test`, `StubAiDescriptionClientTest` | 추가 | 계층별 검증 |
| `README.md`, `CLAUDE.md`, `api.http` | 수정 | API 계약과 확인 방법. README에 빠져 있던 Story 7 기록 추가 |

두 Story 모두 DB 구조는 바꾸지 않았습니다.

## 5. 실제 실행과 데이터 흐름

**Story 7**
```
POST /products {"name":"a"×256,"price":1000}
  → ProductController (@Valid)
       실패 → GlobalExceptionHandler → 400 {"status":400,"message":"name must be at most 255 characters"}
       통과 → ProductService.create → ProductRepository.save → 201
```

**Story 8**
```
POST /products/{id}/generate-description
  → ProductDescriptionController
  → ProductDescriptionService.generate(id)
       1) productService.findById(id)        없으면 404 (AI 호출 안 함)
       2) aiDescriptionClient.generate(name, price)
            AiTimeoutException → 504 "AI service timeout"
            AiClientException  → 502 "AI service error"
            그 밖의 예외       → 500
       3) 응답이 null·빈 문자열·공백 → 502
       4) 200 {"productId":..,"description":".."}
```

## 6. 설계 결정

당시 선택 과정의 기록은 남아 있지 않습니다. 아래 "선택 이유"는 커밋 메시지와 코드 주석에 있는 내용이고, "대안"은 작성자가 덧붙인 비교입니다. Story 7·8에 해당하는 ADR은 없습니다.

| 항목 | 고른 것 | 선택 이유 (기록) | 대안 (작성자 비교) |
|---|---|---|---|
| 길이 검사 위치 | 요청 DTO의 `@Size` | DB에 가기 전에 400으로 거절 | DB 예외를 잡아 400으로 변환: DB 종류에 의존 |
| AI 호출부 | 인터페이스 + 구현체 | Service가 어떤 AI를 쓰는지 모르게 함 | Service에서 직접 호출: 모델을 바꿀 때 Service 수정 |
| Controller 분리 | 새 `ProductDescriptionController` | 기존 CRUD 코드·테스트를 건드리지 않음 | `ProductController`에 추가: 기존 테스트 설정 변경 |
| 성공 코드 | 200 | 저장하지 않으므로 201이 아님 | 201: 만들어진 자원이 없어 맞지 않음 |
| 트랜잭션 | `@Transactional` 없음 | 느린 AI 호출 동안 트랜잭션을 잡지 않음 | 전체를 트랜잭션으로 묶기: DB 연결 장시간 점유 |
| 예외 구조 | `AiTimeoutException extends AiClientException` | 지연만 따로 504로 구분 | 예외 하나 + 코드 값: 분기를 직접 작성 |

## 7. 자체 리뷰 발견 사항

검토 범위: 두 커밋의 `src/main` 변경분과 테스트 이름·핵심 본문.

### 7-1. 이후 작업에서 고쳐진 항목

| 심각도 | 위치 (당시) | 문제 | 영향 | 이후 조치 |
|---|---|---|---|---|
| 중간 | `src/main/resources/application.properties` (open-in-view 기본값) | `@Transactional`을 빼도 Spring의 기본 설정 때문에 요청이 끝날 때까지 DB 연결을 잡음 | 실제 AI를 붙이면 대기 중 DB 연결 부족 가능 | 2026-11-09 `3188515`에서 `spring.jpa.open-in-view=false` |
| 낮음 | `ProductDescriptionService.java:23–44` | 호출 횟수 제한이 없음 | 실제 AI에서는 한도·비용 소모 | Story 13에서 429 제한 추가 |

> 해설: 첫 항목은 코드의 주석("트랜잭션을 잡지 않도록")만 읽으면 해결된 것처럼 보입니다. 트랜잭션을 없애는 것과 DB 연결을 놓는 것은 별개였습니다.

### 7-2. 남아 있던 한계

| 심각도 | 위치 | 문제 | 영향 | 제안 |
|---|---|---|---|---|
| 정보 | `ProductController.java:38–42` (`f3ddc83`) | 201 응답에 `Location` 헤더가 없음 | 새 자원의 주소를 본문의 `id`로 만들어야 함 | 필요해지면 추가 |
| 정보 | `ProductRequest.java:18` | `@Size`는 Java 문자열 길이(UTF-16 단위)를 셈. 이모지는 2로 계산 | MySQL 글자 수보다 엄격해 255자보다 짧은 이름도 거절될 수 있음. DB 오류는 나지 않는 방향 | 현재는 조치 불필요 |
| 정보 | `StubAiDescriptionClient.java:14` | 조사를 `은(는)`으로 고정 | Stub 문구가 어색함 | Stub 용도라 조치 불필요 |

그 밖에 두 커밋 범위에서 확정한 결함은 없습니다.

## 8. 검증 결과

| 출처 | 내용 |
|---|---|
| 코드 대조 (이 보고서 작성 시) | 3절의 근거 파일과 줄, 테스트 이름을 해당 커밋에서 확인 |
| 자동 테스트 | 위 표의 테스트가 각 기준을 확인합니다. 이 보고서에는 실행 결과를 싣지 않았고, 작성하면서 다시 실행하지 않았습니다 |
| 미검증 | 당시 서버·MySQL에서의 동작. Story 8은 실제 AI를 호출하지 않음 |

## 9. 놓치기 쉬운 부분과 후속 조치

- **POST만 201입니다.** `PUT`은 200, `DELETE`는 204 그대로입니다.
- **상태 코드 변경은 API 계약 변경입니다.** 200을 성공으로 확인하던 클라이언트는 201도 받아야 합니다. 기존 테스트의 기대값도 이 때문에 바뀌었습니다.
- **`catch` 순서가 의미를 가집니다.** `AiTimeoutException`을 부모인 `AiClientException`보다 뒤에 두면 컴파일 오류가 납니다.
- **Stub의 설명 길이는 상품명에 따라 늘어납니다.** 저장 기능이 생긴 뒤의 길이 제한(1000자)은 Story 10 보고서를 참고합니다.
- 후속 작업은 이미 진행됐습니다: 실제 AI 연동(Story 9), 저장(Story 10), 호출 제한(Story 13).
