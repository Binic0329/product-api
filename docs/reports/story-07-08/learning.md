# Story 7~8 학습 보고서 (소급 작성)

- 대상: Story 7 POST 201 응답과 상품명 길이 검증, Story 8 AI 상품 설명 생성 API (Stub)
- 보고서 작성일: 2026-11-29 / Story 진행 시점: Story 7은 2026-10-28 (커밋 `f3ddc83`), Story 8은 2026-10-29 (커밋 `18ae839`)
- 인용 코드: **해당 커밋 시점의 코드**이며 줄 번호도 그 시점 파일 기준입니다. 이후 바뀐 부분은 해당 위치에 표시했습니다.

## 1. 용어 정리

| 용어 | 풀이 |
|---|---|
| 상태 코드 | 처리 결과를 알리는 숫자. 200(성공), 201(생성됨), 400(요청 잘못), 404(없음), 502·504(뒤의 서비스 문제) |
| Bean Validation | `@NotBlank`, `@Size` 같은 어노테이션으로 입력값을 검사하는 표준 |
| 인터페이스 | 메서드의 모양만 정한 규격. 실제 코드는 구현 클래스에 있음 |
| Bean | Spring이 만들어 보관하고 필요한 곳에 넣어 주는 객체 |
| Stub | 실제 대상 대신 정해진 값을 돌려주는 대체 구현 |
| record | 값을 담기 위한 Java의 짧은 클래스 문법 |
| unchecked 예외 | `RuntimeException`의 자식. `throws` 선언 없이 던질 수 있음 |

## 2. 무엇을 하는 작업인가

**Story 7**: `{"name":"Keyboard","price":50000}`을 등록하면 200 대신 **201 Created**가 옵니다. 이름이 256자면 DB에 보내기 전에 **400**과 "name must be at most 255 characters"를 돌려줍니다.

> 해설: 우편함 투입구보다 큰 소포는 넣다가 걸리기 전에, 접수 창구에서 "크기 초과"라고 알려 주는 편이 낫습니다. DB 컬럼이 투입구(255자)이고 `@Size`가 창구의 검사입니다.

**Story 8**: Keyboard(50,000원) 상품의 번호로 `POST /products/1/generate-description`을 보내면 `"Keyboard은(는) 50,000원에 판매되는 상품입니다."`가 옵니다. DB는 바뀌지 않습니다. 아직 진짜 AI는 없고, 정해진 문장을 만드는 Stub이 대신합니다.

> 해설: 콘센트 규격(인터페이스)을 먼저 벽에 설치하고, 시험용 전구(Stub)를 끼워 배선을 확인한 것입니다. 진짜 가전(Gemini)은 Story 9에서 같은 콘센트에 꽂습니다.

## 3. 요청이 지나가는 길

```
Story 7
POST /products  {"name":"Keyboard","price":50000}
  → ProductController.createProduct   @Valid 검사 (실패하면 여기서 400)
  → ProductService.create             @Transactional
  → ProductRepository.save            INSERT
  → 201 {"id":1,"name":"Keyboard","price":50000}

Story 8
POST /products/1/generate-description
  → ProductDescriptionController.generateDescription
  → ProductDescriptionService.generate
        ProductService.findById(1)    SELECT, 없으면 404
        AiDescriptionClient.generate  (실제 객체는 StubAiDescriptionClient)
  → 200 {"productId":1,"description":"Keyboard은(는) 50,000원에 판매되는 상품입니다."}
```

## 4. 핵심 코드 읽기

### 4-1. 상품명 길이 검증 (Story 7)

전체 역할: POST·PUT 본문을 담는 `ProductRequest`의 필드에 규칙을 적습니다. Controller의 `@Valid`가 이 규칙을 실행합니다. 입력은 JSON에서 만든 객체, 출력은 통과 또는 `MethodArgumentNotValidException`입니다.

`src/main/java/com/example/product_api/ProductRequest.java:16–19` (원문, `f3ddc83`)
```java
    // DB 컬럼이 varchar(255)라서, 더 긴 이름은 DB에 가기 전에 400으로 거절한다
    @NotBlank(message = "name must not be blank")
    @Size(max = 255, message = "name must be at most 255 characters")
    private String name;
```

- `@NotBlank` — 역할: `null`, `""`, `"   "`를 거절합니다. 문법: Jakarta Validation(표준 라이브러리 API) 어노테이션입니다.
- `@Size(max = 255, ...)` — 역할: 길이가 255를 넘으면 거절합니다. 빠지면: 256자 이름이 DB까지 가서 저장에 실패하고, 예상하지 못한 오류로 처리돼 500이 됩니다. 문법: 괄호 안의 `이름 = 값`은 어노테이션의 속성입니다. `max = 255`는 255를 **포함**해 허용합니다.
- `message` — 역할: 오류 응답에 그대로 들어갈 문장입니다. 빠지면: 라이브러리의 기본 문장이 나갑니다.

거절된 메시지는 이 코드가 모읍니다.

`src/main/java/com/example/product_api/GlobalExceptionHandler.java:34–38` (일부 발췌, `f3ddc83`)
```java
        String message = ex.getBindingResult().getFieldErrors().stream()
            .map(error -> error.getDefaultMessage())
            .sorted()
            .collect(Collectors.joining(", "));
        return error(HttpStatus.BAD_REQUEST, message);
```

- `.stream()` — 목록을 하나씩 가공하는 흐름으로 바꿉니다 (JDK 표준 API).
- `.map(error -> error.getDefaultMessage())` — 람다입니다. `->` 왼쪽은 입력, 오른쪽은 결과입니다. 오류 객체를 메시지 문자열로 바꿉니다.
- `.sorted()` — 빠지면: 오류가 여러 개일 때 메시지 순서가 실행마다 달라질 수 있어 클라이언트와 테스트가 불안정해집니다.
- `joining(", ")` — 문자열들을 `, `로 이어 붙입니다.

### 4-2. 성공 상태 코드 201 (Story 7)

`src/main/java/com/example/product_api/ProductController.java:38–42` (원문, `f3ddc83`. 지금은 반환 타입이 `ProductResponse`입니다)
```java
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Product createProduct(@Valid @RequestBody ProductRequest request) {
        return productService.create(request);
    }
```

- `@ResponseStatus(HttpStatus.CREATED)` — 역할: 메서드가 정상 종료하면 201로 응답합니다. 빠지면: 기본값 200이 됩니다. 문법: `HttpStatus`는 Spring의 enum(정해진 값 목록)입니다. 예외가 나면 이 값이 아니라 예외 처리기의 상태 코드가 쓰입니다.
- `@Valid` — 역할: 4-1의 규칙을 실행합니다. 빠지면: 어노테이션을 적어 둬도 검사하지 않습니다.
- `@RequestBody` — 역할: JSON 본문을 `ProductRequest` 객체로 바꿉니다.

### 4-3. AI 호출 규격과 Stub (Story 8)

전체 역할: Service는 "이름과 가격을 주면 문자열을 주는 무언가"만 압니다. 입력은 `name`, `price`, 출력은 설명 문자열입니다.

`src/main/java/com/example/product_api/AiDescriptionClient.java:5–8` (원문, `18ae839`)
```java
public interface AiDescriptionClient {

    String generate(String name, Integer price);
}
```

`src/main/java/com/example/product_api/StubAiDescriptionClient.java:8–16` (원문, `18ae839`. Story 9에서 조건부 등록 어노테이션이 추가됩니다)
```java
@Component
public class StubAiDescriptionClient implements AiDescriptionClient {

    // 서버의 기본 언어 설정과 관계없이 항상 "50,000"처럼 쉼표가 찍히도록 Locale.KOREA를 명시한다
    @Override
    public String generate(String name, Integer price) {
        return String.format(Locale.KOREA, "%s은(는) %,d원에 판매되는 상품입니다.", name, price);
    }
}
```

- `interface` — 메서드 본문 없이 모양만 선언합니다 (Java 언어 문법).
- `implements AiDescriptionClient` — 이 규격을 지키겠다는 선언입니다. 메서드를 빠뜨리면 컴파일되지 않습니다.
- `@Component` — 역할: Spring Bean으로 등록합니다. 빠지면: Service에 넣어 줄 구현체가 없어 서버 시작이 실패합니다.
- `%,d` — 정수에 천 단위 구분 기호를 넣습니다 (JDK `String.format`). `Locale.KOREA`를 빼면 서버 PC의 언어 설정에 따라 구분 기호가 달라질 수 있습니다.

### 4-4. 예외 두 종류 (Story 8)

`src/main/java/com/example/product_api/AiTimeoutException.java:3–13` (원문, `18ae839`)
```java
// AI가 제때 응답하지 않은 경우. Service에서 504로 바뀐다
public class AiTimeoutException extends AiClientException {

    public AiTimeoutException(String message) {
        super(message);
    }

    public AiTimeoutException(String message, Throwable cause) {
        super(message, cause);
    }
}
```

- `extends AiClientException` — "시간 초과도 AI 실패의 한 종류"라는 관계입니다. `AiClientException`은 `RuntimeException`을 상속하므로 unchecked 예외입니다.
- `super(message, cause)` — 부모 생성자를 호출합니다. `cause`에 원래 예외를 담으면 로그에서 근본 원인을 볼 수 있습니다.

### 4-5. 흐름의 중심: ProductDescriptionService (Story 8)

전체 역할: 상품을 찾고, AI를 부르고, 실패를 HTTP 상태 코드로 번역합니다. `ProductDescriptionController`가 호출합니다. 입력은 상품 id, 출력은 `ProductDescriptionResponse` 또는 `ResponseStatusException`입니다.

`src/main/java/com/example/product_api/ProductDescriptionService.java:22–44` (원문, `18ae839`. 지금은 503, 429, 사용량 로그가 더 있습니다)
```java
    // AI 호출은 느릴 수 있어서, DB 트랜잭션을 잡은 채 기다리지 않도록 @Transactional을 붙이지 않는다
    public ProductDescriptionResponse generate(Long id) {
        Product product = productService.findById(id);   // 없으면 404, AI는 호출하지 않음

        String description;
        try {
            description = aiDescriptionClient.generate(product.getName(), product.getPrice());
        } catch (AiTimeoutException ex) {
            // 원인은 서버 로그에만 남기고 응답에는 고정 메시지만 보낸다
            log.warn("AI description timed out (productId={})", id, ex);
            throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "AI service timeout");
        } catch (AiClientException ex) {
            log.warn("AI description failed (productId={})", id, ex);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI service error");
        }

        // AI가 응답은 했지만 쓸 수 있는 내용이 없으면 502
        if (description == null || description.isBlank()) {
            log.warn("AI returned blank description (productId={})", id);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI service error");
        }
        return new ProductDescriptionResponse(product.getId(), description);
    }
```

- `findById`가 맨 앞 — 순서를 바꾸면: 없는 상품에도 AI를 부를 수 있습니다.
- `catch (AiTimeoutException ex)`가 먼저 — Java는 위에서부터 맞는 `catch`를 고릅니다. 부모(`AiClientException`)를 위에 두면 자식 `catch`는 도달할 수 없어 컴파일 오류가 납니다.
- `log.warn(..., id, ex)` — `{}` 자리에 `id`가 들어가고, 마지막 인자인 예외는 stack trace까지 기록됩니다 (SLF4J 라이브러리 API).
- `ResponseStatusException` — 상태 코드와 메시지를 담아 던지면 `GlobalExceptionHandler`가 `{"status","message"}`로 바꿉니다.
- `description == null || description.isBlank()` — `||`는 앞이 참이면 뒤를 계산하지 않으므로 `null`에 `isBlank()`를 부르지 않습니다.

`src/main/java/com/example/product_api/ProductDescriptionResponse.java:4` (원문)
```java
public record ProductDescriptionResponse(Long productId, String description) {
```

- `record` — 괄호의 항목으로 필드, 생성자, `productId()` 같은 읽기 메서드가 자동으로 만들어집니다. JSON 필드 이름도 같습니다.

## 5. 성공과 실패 사례

아래 결과는 **설명용 예측**입니다. 코드와 테스트의 기대값을 근거로 했고, 이 보고서를 쓰면서 실행하지 않았습니다.

| 입력 | 처리 단계 | 결과 | 이유 |
|---|---|---|---|
| POST `{"name":"Keyboard","price":50000}` | 검증 통과 → 저장 | 201, 상품 JSON | 새 상품이 생김 |
| POST 이름 `a` 255자 | 검증 통과 | 201 | 경계값 허용 |
| POST 이름 `a` 256자 | 검증 실패 | 400 `name must be at most 255 characters`, DB 변화 없음 | 정상적인 거절 |
| POST `/products/1/generate-description` | 조회 → Stub | 200, `Keyboard은(는) 50,000원에 판매되는 상품입니다.` | DB에는 저장 안 함 |
| POST `/products/999999/generate-description` | 조회 실패 | 404 `Product not found` | AI 호출 없음 |
| AI가 `"   "` 반환 | 빈 응답 검사 | 502 `AI service error` | 쓸 수 없는 응답 |
| AI가 시간 초과 | `AiTimeoutException` | 504 `AI service timeout` | 지연을 구분 |
| 우리 코드의 버그(`IllegalStateException`) | `catch`에 없음 | 500 `Internal server error` | AI 탓으로 감추지 않음 |

## 6. 검증 한계와 해 볼 일

- 이 두 Story의 AI는 Stub이라, 실제 모델의 지연·오류 형식은 확인되지 않았습니다.
- 당시 서버와 MySQL에서의 동작은 이 보고서에서 다시 확인하지 않았습니다.
- 직접 확인하려면 서버를 띄운 뒤 `api.http`의 "[400-10] name 256자", "AI 상품 설명 생성" 요청을 보냅니다. 지금 코드에서는 이후 Story의 변경이 함께 적용됩니다.

## 7. 이해도 확인 질문

**Q1. `@Size(max = 255)`가 있는데도 DB 컬럼 길이 제한이 필요한가요?**
해설: 필요합니다. `@Size`는 이 API로 들어오는 요청만 막습니다. 다른 경로로 DB에 쓰는 경우까지 지키는 것은 컬럼 제한입니다. 둘의 숫자를 맞추면 사용자는 500 대신 400을 받습니다.

**Q2. `catch (AiClientException ex)`만 남기고 `AiTimeoutException`용 `catch`를 지우면 어떻게 되나요?**
해설: 컴파일은 됩니다. 시간 초과도 자식 타입이라 부모 `catch`에 걸려 504가 아닌 502가 됩니다.

**Q3. Story 8의 설명 생성 성공이 201이 아니라 200인 이유는 무엇인가요?**
해설: 201은 자원이 만들어졌다는 뜻입니다. 설명은 응답으로만 보내고 저장하지 않으므로 새로 생긴 자원이 없습니다.
