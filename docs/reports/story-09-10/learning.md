# Story 9~10 학습 보고서 (소급 작성)

- 대상: Story 9 Google Gemini API 연동, Story 10 AI 설명 검토 후 저장과 Flyway 도입 (후속 수정 포함)
- 보고서 작성일: 2026-11-29 / Story 진행 시점: Story 9는 2026-11-01 (커밋 `842a4d4`), Story 10은 2026-11-02 (커밋 `ea2f5e8`), 후속 수정은 2026-11-09 (커밋 `3188515`)
- 인용 코드: **각 항목에 적은 커밋 시점의 코드**이며 줄 번호도 그 시점 파일 기준입니다. 이후 바뀐 부분은 해당 위치에 표시했습니다.

## 1. 용어 정리

| 용어 | 풀이 |
|---|---|
| API 키 | 외부 서비스가 호출자를 확인하는 비밀 문자열. 환경 변수로만 전달 |
| 타임아웃 | 정해진 시간 안에 응답이 없으면 포기하는 것 |
| 프롬프트 | AI에게 보내는 지시와 자료 |
| DTO | 요청·응답에만 쓰는 데이터 객체 |
| Entity | DB 테이블 한 줄과 연결되는 클래스(`Product`) |
| 변경 감지 | 트랜잭션 안에서 Entity 값을 바꾸면 JPA가 끝날 때 `UPDATE`를 실행하는 것 |
| 마이그레이션 | DB 구조를 바꾸는 SQL 파일. 번호 순서대로 한 번씩 적용 |
| 텍스트 블록 | `"""`로 여러 줄 문자열을 쓰는 Java 문법 |

## 2. 무엇을 하는 작업인가

**Story 9**: Wireless Mouse(25,000원) 상품의 설명을 요청하면, 서버가 Google Gemini에 이름과 가격을 보내고 돌아온 문장을 응답합니다. 설정이 없으면 지금까지처럼 Stub이 대답합니다.

**Story 10**: 그 초안을 사람이 읽고 "가볍게 들고 다니며 쓰기 좋은 무선 마우스입니다."로 고쳐 `PUT /products/1/description`으로 보내면 **그 문장만** 저장됩니다.

> 해설: AI는 초안을 쓰는 보조 작가이고, 사람은 편집장입니다. 보조 작가의 원고는 인쇄(저장)되지 않습니다. 편집장이 확정해 보낸 문장만 실립니다.

## 3. 요청이 지나가는 길

```
① POST /products                              → DB 저장, description = null
② POST /products/1/generate-description       → 상품 조회 → Gemini 호출 → 200 초안 (DB 변화 없음)
③ 사람이 초안을 확인·수정
④ PUT /products/1/description                 → 검증 → UPDATE → 200 상품
⑤ GET /products/1                             → 저장한 설명 포함
```

## 4. 핵심 코드 읽기

### 4-1. 구현체 고르기 (Story 9)

`src/main/java/com/example/product_api/GeminiAiDescriptionClient.java:27–29` (원문, `842a4d4`)
```java
@Component
@ConditionalOnProperty(name = "ai.client", havingValue = "gemini")
public class GeminiAiDescriptionClient implements AiDescriptionClient {
```

`src/main/java/com/example/product_api/StubAiDescriptionClient.java:10–12` (원문, `842a4d4`)
```java
@Component
@ConditionalOnProperty(name = "ai.client", havingValue = "stub", matchIfMissing = true)
public class StubAiDescriptionClient implements AiDescriptionClient {
```

`src/main/resources/application.properties:11–19` (원문, `842a4d4`. 이후 줄 번호가 밀렸습니다)
```properties
# AI 구현체 선택: stub(기본값, 실제 호출 없음) / gemini (환경 변수 AI_CLIENT로 바꿈)
ai.client=${AI_CLIENT:stub}

# Gemini 설정 (ai.client=gemini 일 때만 사용). API 키는 환경 변수로만 받는다 - 이 파일에 키를 적지 말 것
ai.gemini.base-url=https://generativelanguage.googleapis.com/v1beta
ai.gemini.model=gemini-3.5-flash-lite
ai.gemini.api-key=${GEMINI_API_KEY:}
ai.gemini.connect-timeout=5s
ai.gemini.read-timeout=20s
```

- `@ConditionalOnProperty` — 역할: 설정값이 맞을 때만 Bean을 만듭니다. 빠지면: `AiDescriptionClient` Bean이 두 개가 되어 Service에 무엇을 넣을지 정하지 못하고 시작이 실패합니다. 문법: Spring Boot 라이브러리의 어노테이션입니다.
- `matchIfMissing = true` — 설정이 아예 없어도 Stub을 등록합니다. 테스트 설정에는 `ai.client`가 없어서 이 덕분에 Stub으로 동작합니다.
- `${AI_CLIENT:stub}` — 환경 변수 `AI_CLIENT`를 읽고, 없으면 `:` 뒤의 `stub`을 씁니다. `${GEMINI_API_KEY:}`는 기본값이 빈 문자열입니다.

### 4-2. 시작할 때 설정 확인과 타임아웃 (Story 9)

`src/main/java/com/example/product_api/GeminiAiDescriptionClient.java:54–67` (원문, `842a4d4`)
```java
        // 키가 없으면 서버 시작 단계에서 바로 실패시킨다 (키 값은 메시지에 넣지 않음)
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("GEMINI_API_KEY is not set");
        }
        HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(connectTimeout)
            .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(readTimeout);

        this.restClient = RestClient.builder()
            .baseUrl(baseUrl)
            .requestFactory(requestFactory)
            .build();
```

- 키 검사 — 빠지면: 서버는 켜지고, 첫 설명 요청 때에야 인증 실패(502)로 드러납니다.
- `HttpClient`(JDK 표준 API)에는 연결 타임아웃, `requestFactory`(Spring API)에는 응답 대기 타임아웃을 줍니다. 빠지면: 응답이 없는 호출을 오래 기다리게 됩니다.
- `.newBuilder()....build()` — 설정을 이어 붙인 뒤 객체를 만드는 빌더 방식입니다.

### 4-3. 호출과 실패 분류 (Story 9)

전체 역할: 요청을 보내고, 어떤 방식으로 실패했는지에 따라 예외를 고릅니다. `ProductDescriptionService`가 호출합니다. 입력은 이름·가격, 출력은 설명 문자열 또는 AI 예외입니다.

`src/main/java/com/example/product_api/GeminiAiDescriptionClient.java:80–106` (원문, `842a4d4`. 지금은 토큰 로그가 추가됐습니다)
```java
        try {
            // 키는 URL(?key=)이 아닌 헤더로 보낸다. URL은 예외 메시지와 로그에 찍힐 수 있기 때문
            response = restClient.post()
                .uri("/models/{model}:generateContent", model)
                .header("x-goog-api-key", apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(GeminiResponse.class);
        } catch (RestClientResponseException ex) {
            // Gemini가 오류 상태 코드로 응답한 경우 (401/403 인증 실패, 429 한도 초과, 5xx 장애 등)
            int status = ex.getStatusCode().value();
            if (status == 429) {
                throw new AiUnavailableException("Gemini rate limited (429)", ex);
            }
            throw new AiClientException("Gemini returned HTTP " + status, ex);
        } catch (ResourceAccessException ex) {
            // 응답을 받지 못한 경우: 시간 초과인지, 연결 자체가 안 됐는지 구분한다
            if (isTimeout(ex)) {
                throw new AiTimeoutException("Gemini request timed out", ex);
            }
            throw new AiClientException("Gemini connection failed", ex);
        } catch (RestClientException ex) {
            // 응답 본문이 JSON이 아니거나 읽을 수 없는 경우
            throw new AiClientException("Gemini response could not be read", ex);
        }
        return extractText(response);
```

- `.body(GeminiResponse.class)` — 응답 JSON을 이 타입의 객체로 바꿉니다. `.class`는 "어떤 타입으로 만들지"를 값으로 넘기는 Java 문법입니다.
- `catch` 순서 — 앞의 두 예외는 `RestClientException`의 자식입니다. 부모를 맨 위에 두면 나머지에 도달할 수 없어 컴파일 오류가 납니다.
- 429만 따로 — 빠지면: 한도 초과도 502가 되어 "잠시 후 다시"와 "고장"을 구분할 수 없습니다.

`src/main/java/com/example/product_api/GeminiAiDescriptionClient.java:133–140` (원문, `842a4d4`)
```java
    private boolean isTimeout(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof HttpTimeoutException || cause instanceof SocketTimeoutException) {
                return true;
            }
        }
        return false;
    }
```

- `for`로 `getCause()`를 따라갑니다. 시간 초과 예외는 다른 예외 안에 감싸여 오기 때문에 겉만 보면 알 수 없습니다.
- `instanceof` — 객체가 그 타입인지 검사하는 Java 언어 문법입니다.

### 4-4. 응답에서 글자 꺼내기 (Story 9 + 후속 수정)

`src/main/java/com/example/product_api/GeminiAiDescriptionClient.java:127–131` (원문, `3188515`에서 추가)
```java
        // STOP이 아닌 이유로 멈춘 응답은 문장이 잘렸을 수 있으므로 쓰지 않는다 (finishReason이 없는 응답은 허용)
        String finishReason = candidate.finishReason();
        if (finishReason != null && !"STOP".equals(finishReason)) {
            throw new AiClientException("Gemini response was not completed (finishReason=" + finishReason + ")");
        }
```

- 빠지면: `MAX_TOKENS`로 중간에 끊긴 "가볍게 쓰기 좋은" 같은 문장이 200 성공으로 나갑니다.
- `"STOP".equals(finishReason)` — 문자열 내용 비교는 `==`가 아니라 `equals`를 씁니다.

`src/main/java/com/example/product_api/GeminiAiDescriptionClient.java:126–130` (원문, `842a4d4`)
```java
        return content.parts().stream()
            .map(Part::text)
            .filter(Objects::nonNull)
            .collect(Collectors.joining())
            .strip();
```

- `Part::text`, `Objects::nonNull` — 메서드 참조입니다. `part -> part.text()`를 줄여 쓴 것입니다.
- 여러 조각으로 온 글을 이어 붙이고 앞뒤 공백을 지웁니다. 비어 있으면 Service의 빈 응답 검사에서 502가 됩니다.

### 4-5. 응답 DTO와 저장 API (Story 10)

`src/main/java/com/example/product_api/ProductResponse.java:4–13` (원문, `ea2f5e8`)
```java
public record ProductResponse(Long id, String name, Integer price, String description) {

    public static ProductResponse from(Product product) {
        return new ProductResponse(
            product.getId(),
            product.getName(),
            product.getPrice(),
            product.getDescription()
        );
    }
```

`src/main/java/com/example/product_api/ProductController.java:29–34` (원문, `ea2f5e8`)
```java
    @GetMapping
    public List<ProductResponse> getProducts() {
        return productService.findAll().stream()
            .map(ProductResponse::from)
            .toList();
    }
```

- `static ... from(Product)` — 객체 없이 `ProductResponse.from(...)`으로 부르는 변환 메서드입니다.
- `List<ProductResponse>` — 제네릭입니다. 목록에 담기는 타입을 컴파일 때 확인합니다.
- DTO가 없으면: Entity에 컬럼을 추가할 때마다 응답 JSON이 저절로 바뀝니다.

`src/main/java/com/example/product_api/ProductDescriptionRequest.java:9–12` (원문, `ea2f5e8`)
```java
    // DB 컬럼이 varchar(1000)이라서, 더 긴 설명은 DB에 가기 전에 400으로 거절한다
    @NotBlank(message = "description must not be blank")
    @Size(max = 1000, message = "description must be at most 1000 characters")
    private String description;
```

`src/main/java/com/example/product_api/ProductService.java:46–52` (원문, `ea2f5e8`)
```java
    // 설명만 바꾸고 이름·가격은 그대로 둔다 (변경 감지로 UPDATE 실행)
    @Transactional
    public Product updateDescription(Long id, String description) {
        Product product = findById(id);
        product.setDescription(description);
        return product;
    }
```

- `@Transactional` — 역할: 조회와 변경을 한 트랜잭션으로 묶고, 정상 종료 시 변경을 DB에 반영합니다. 빠지면: `save`를 부르지 않는 이 코드는 DB가 바뀌지 않습니다.
- `findById` — Service 안의 메서드이며, 내부에서 `Optional`의 `orElseThrow`로 없는 상품을 404로 만듭니다.
- 자바 코드가 설명만 바꾸더라도, 실행되는 `UPDATE` SQL은 기본적으로 다른 컬럼도 함께 씁니다. 동시 수정의 한계는 코드 리뷰 보고서 7-2를 참고합니다.

### 4-6. 마이그레이션 (Story 10)

`src/main/resources/db/migration/V1__create_products_table.sql:5–10` (원문)
```sql
CREATE TABLE products (
    id    BIGINT       NOT NULL AUTO_INCREMENT,
    name  VARCHAR(255) NOT NULL,
    price INT          NOT NULL,
    PRIMARY KEY (id)
);
```

`src/main/resources/db/migration/V2__add_product_description.sql:3` (원문)
```sql
ALTER TABLE products ADD COLUMN description VARCHAR(1000) NULL;
```

`src/main/java/com/example/product_api/Product.java:26–28` (원문, `ea2f5e8`)
```java
    // 사람이 검토한 AI 상품 설명 (Story 10). 상품 등록·수정으로는 바뀌지 않고 설명 저장 API로만 바뀐다
    @Column(length = 1000)
    private String description;
```

`src/main/resources/application.properties:8–14` (원문, `ea2f5e8`)
```properties
# 테이블 구조는 Flyway(db/migration)만 바꾼다. Hibernate는 Entity와 테이블이 맞는지 검사만 함
spring.jpa.hibernate.ddl-auto=validate

# 기록 테이블(flyway_schema_history)이 없는 기존 DB를 자동으로 baseline 처리하지 않는다 (실수로 다른 DB에 적용되는 것 방지)
# 기존 MySQL을 처음 Flyway로 전환할 때만 SPRING_FLYWAY_BASELINE_ON_MIGRATE=true로 한 번 실행한다 → V1은 건너뛰고 V2부터 적용
spring.flyway.baseline-on-migrate=false
spring.flyway.baseline-version=1
```

- 파일 이름 `V2__설명.sql` — `V`+번호+밑줄 **두 개**가 Flyway의 규칙입니다.
- `NULL` — 기존 상품에는 설명이 없으므로 비어 있을 수 있어야 합니다. `NOT NULL`이면 기존 행에 넣을 값이 필요합니다.
- 1000이 세 곳(`@Size`, `@Column(length)`, SQL)에 있습니다. 실제 컬럼을 만드는 것은 SQL입니다.

### 4-7. DB 연결 놓아주기 (후속 수정)

`src/main/resources/application.properties:11–12` (원문, `3188515`)
```properties
# 요청이 끝날 때까지 DB 연결을 잡아 두지 않는다. 켜져 있으면 느린 AI 호출을 기다리는 동안 연결을 계속 점유함
spring.jpa.open-in-view=false
```

- `ProductDescriptionService.generate`에는 `@Transactional`이 없었지만, open-in-view 기본값(`true`) 때문에 연결이 요청 끝까지 유지됐습니다. 두 가지를 함께 써야 의도대로 동작합니다.

> 해설: 도서관에서 책을 찾은 뒤(상품 조회) 외부에 20초짜리 전화를 거는 동안(AI 호출) 열람석(DB 연결)을 계속 차지하던 것을, 책을 확인하면 자리를 비우도록 바꾼 것입니다.

## 5. 성공과 실패 사례

아래 결과는 **설명용 예측**입니다. 코드와 테스트의 기대값을 근거로 했고, 이 보고서를 쓰면서 실행하지 않았습니다. 3~7행은 후속 수정까지 반영한 동작입니다.

| 입력·상황 | 처리 단계 | 결과 |
|---|---|---|
| 초안 생성, Gemini 정상 | 호출 → `STOP` → 글자 추출 | 200 `{"productId":1,"description":"..."}`, DB의 설명은 `null` 그대로 |
| 없는 상품 999999 | 조회 실패 | 404, Gemini 호출 없음 |
| Gemini 429 | `AiUnavailableException` | 503 `AI service unavailable` |
| Gemini 401·500 | `AiClientException` | 502 `AI service error` |
| 20초 안에 응답 없음 | `AiTimeoutException` | 504 `AI service timeout` |
| `finishReason: MAX_TOKENS` | 완료 검사 | 502 |
| `AI_CLIENT=gemini`, 키 없음 | 시작 검사 | 서버 시작 실패 `GEMINI_API_KEY is not set` |
| 설명 `"타건감이 좋은 키보드입니다."` 저장 | 검증 → UPDATE | 200, 조회하면 같은 문장 |
| 설명 `"   "` | 검증 실패 | 400 `description must not be blank` |
| 설명 1000자 / 1001자 | 경계 | 200 / 400 `description must be at most 1000 characters`, 기존 설명 유지 |
| 설명 저장 후 이름·가격 수정 | `update`는 설명을 바꾸지 않음 | 200, 설명 유지 |

## 6. 검증 한계와 해 볼 일

- 테스트는 가짜 Gemini 서버와 H2를 씁니다. 실제 Gemini의 응답과 실제 MySQL은 따로 확인해야 합니다.
- Gemini 확인: 본인 키를 환경 변수로 설정해 서버를 띄운 뒤 `api.http`의 설명 요청을 보냅니다 (README "Gemini 모드로 실행"). 키를 파일이나 대화에 적지 않습니다.
- Story 9 이전의 기존 DB는 반드시 백업한 뒤 README의 전환 절차를 따릅니다. 실제 DB 구조가 바뀌는 작업입니다.

## 7. 이해도 확인 질문

**Q1. `ai.client=gemini`로 바꿨는데 `ProductDescriptionService`를 수정하지 않아도 되는 이유는 무엇인가요?**
해설: Service는 인터페이스 `AiDescriptionClient`만 알고, 어떤 구현체가 Bean이 될지는 `@ConditionalOnProperty`가 정합니다. 다만 Story 9에서는 새 상태인 503 때문에 `catch` 하나를 추가했습니다.

**Q2. `updateDescription`에 `save()` 호출이 없는데 어떻게 저장되나요?**
해설: 트랜잭션 안에서 조회한 Entity는 JPA가 추적합니다. 값이 바뀌면 커밋할 때 `UPDATE`가 실행됩니다. `@Transactional`이 없으면 이 흐름이 성립하지 않습니다.

**Q3. 이미 적용한 `V2` 파일의 길이를 2000으로 고치면 안 되는 이유는 무엇인가요?**
해설: Flyway는 적용한 파일의 체크섬을 기록합니다. 파일이 달라지면 검증에 실패하고, 이미 적용한 DB에는 수정 내용이 실행되지도 않습니다. `V3` 파일로 `ALTER TABLE`을 추가합니다.
