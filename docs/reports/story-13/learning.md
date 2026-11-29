# Story 13 학습 보고서

- 대상: Story 13 AI API 호출 보호 (호출 횟수 제한, 사용량 기록)
- 보고서 작성일: 2026-11-29 / Story 진행 시점: 2026-11-29
- 인용 코드: 모두 현재 저장소의 원문이며, 줄 번호는 현재 파일 기준입니다. 일부만 인용한 곳은 "발췌"로 표시했습니다.

## 1. 용어 정리

| 용어 | 풀이 |
|---|---|
| 호출 제한 (rate limit) | 정해진 시간 동안 받을 요청 수에 상한을 두는 것 |
| 고정 윈도우 | 시간을 같은 길이의 칸으로 자르고 칸마다 새로 세는 방식 |
| 스레드 | 서버가 요청을 처리하는 작업 흐름. 요청이 동시에 오면 여러 스레드가 같은 객체를 함께 씁니다 |
| 경쟁 상태 | 여러 스레드가 같은 값을 동시에 읽고 써서 결과가 틀어지는 상황 |
| 의존성 주입 | 객체가 필요한 부품을 직접 만들지 않고 바깥(Spring)에서 받는 것 |
| 토큰 | AI가 글을 읽고 쓰는 단위. 사용량과 요금의 기준 |
| 경계값 | 허용과 거부가 갈리는 바로 그 값. 예: 10번째와 11번째 |

## 2. 무엇을 하는 작업인가

`Wireless Mouse, 25,000원` 상품의 설명 생성을 같은 분에 11번 요청하면, 10번째까지는 설명을 돌려주고 11번째는 AI를 부르지 않고 거절합니다. 그리고 AI를 부를 때마다 로그를 한 줄 남깁니다.

```
1~10번째 : 200 {"productId":1,"description":"Wireless Mouse은(는) 25,000원에 판매되는 상품입니다."}
11번째   : 429 {"status":429,"message":"AI request limit exceeded"}

로그
INFO ... AI usage productId=1 outcome=success elapsedMs=0
WARN ... AI request limit exceeded (productId=1)
```

> 해설: 놀이공원의 "1분에 10명 입장" 개찰구와 비슷합니다. 분이 바뀌면 숫자판이 0이 되고, 10명이 들어가면 다음 분까지 문이 닫힙니다. 입장한 사람은 방명록(로그)에 한 줄씩 남습니다.

## 3. 요청이 지나가는 길

```
POST /products/1/generate-description
  ProductDescriptionController
  → ProductDescriptionService.generate(1)
      → ProductService.findById(1)          ── 없음 → 404
      → AiRateLimiter.tryAcquire()          ── false → 429
      → AiDescriptionClient.generate(...)   ── Stub 또는 Gemini
      → finally: "AI usage ..." 로그
  → 200 {"productId":1,"description":"..."}
```

## 4. 핵심 코드 읽기

### 4-1. 호출 제한기

- 전체 역할: "지금 AI를 불러도 되는가"를 답합니다.
- 호출 위치: `ProductDescriptionService.generate()`
- 입력과 출력: 입력 없음. 허용하면 횟수를 1 늘리고 `true`, 한도를 다 썼으면 `false`

`src/main/java/com/example/product_api/AiRateLimiter.java:28–40` (원문)
```java
    // 호출해도 되면 1회를 차감하고 true. synchronized: 동시 요청에도 카운터가 꼬이지 않게 한다
    public synchronized boolean tryAcquire() {
        long minute = clock.millis() / 60_000;
        if (minute != currentMinute) {
            currentMinute = minute;
            count = 0;
        }
        if (count >= maxRequestsPerMinute) {
            return false;
        }
        count++;
        return true;
    }
```

| 줄 | 역할 | 빠지거나 바뀌면 | 문법 |
|---|---|---|---|
| 29 `synchronized` | 한 번에 한 스레드만 이 메서드를 실행 | 두 요청이 동시에 `count=9`를 읽고 둘 다 통과해 11번이 될 수 있음 | Java 언어: 객체 잠금(monitor lock) |
| 30 `millis() / 60_000` | 지금이 몇 번째 "분"인지 계산 | 나누지 않으면 매 밀리초가 새 칸이 되어 제한이 없어짐 | `60_000`의 `_`는 자릿수 구분용. 정수끼리 나누면 소수점 아래를 버림. `millis()`는 JDK `java.time.Clock` |
| 31–34 | 분이 바뀌면 횟수를 0으로 | 없으면 10번 이후 영원히 429 | |
| 35 `>=` | 한도에 도달하면 거절 | `>`로 쓰면 11번까지 통과 (경계값 오류) | |
| 38 `count++` | 통과한 요청만 셈 | 없으면 제한이 걸리지 않음 | 후위 증가 연산자 |

예를 들어 시각이 59,999밀리초면 `59999 / 60000 = 0`번 칸이고, 60,000밀리초면 `1`번 칸입니다. 1밀리초 차이로 카운터가 초기화됩니다.

`synchronized`가 필요한 이유는 Spring Bean이 기본적으로 **하나만 만들어져 모든 요청이 함께 쓰기** 때문입니다. `count++`는 코드 한 줄이지만 "읽기 → 더하기 → 쓰기" 세 단계라서 중간에 다른 스레드가 끼어들 수 있습니다.

### 4-2. 생성자 주입과 설정값

`src/main/java/com/example/product_api/AiRateLimiter.java:19–26` (원문)
```java
    public AiRateLimiter(@Value("${ai.rate-limit.max-requests-per-minute}") int maxRequestsPerMinute, Clock clock) {
        // 0은 전부 차단 용도로 허용하고, 음수는 설정 실수이므로 시작을 실패시킨다
        if (maxRequestsPerMinute < 0) {
            throw new IllegalStateException("ai.rate-limit.max-requests-per-minute must be 0 or greater");
        }
        this.maxRequestsPerMinute = maxRequestsPerMinute;
        this.clock = clock;
    }
```

`src/main/resources/application.properties:22–23` (원문)
```properties
# AI 호출 제한: 서버 전체에서 1분에 허용하는 설명 생성 횟수. 넘으면 429 (Stub 모드에도 적용)
ai.rate-limit.max-requests-per-minute=${AI_RATE_LIMIT_PER_MINUTE:10}
```

`src/main/java/com/example/product_api/ProductApiApplication.java:16–20` (원문)
```java
	// 시간을 주입받게 해서 테스트에서는 원하는 시각을 넣는다 (AiRateLimiter)
	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}
```

- **Spring `@Value`**: 설정값을 생성자 매개변수에 넣습니다. 문자열 `"10"`은 `int`로 자동 변환됩니다.
- **Spring 설정 문법 `${이름:기본값}`**: 환경 변수 `AI_RATE_LIMIT_PER_MINUTE`가 있으면 그 값을, 없으면 10을 씁니다.
- **Spring `@Bean`**: 메서드가 돌려준 객체를 Spring이 관리하게 합니다. `AiRateLimiter` 생성자의 `Clock` 자리에 이 객체가 들어갑니다. 이 줄이 없으면 `Clock`을 찾지 못해 서버가 시작되지 않습니다.
- 생성자에서 예외를 던지면 객체를 만들 수 없어 **서버 시작이 실패**합니다. 잘못된 설정을 첫 요청이 아니라 시작할 때 알 수 있습니다.

> 해설: `Clock`은 "벽시계를 부품으로 만든 것"입니다. 운영에서는 진짜 시계를 끼우고, 테스트에서는 바늘을 원하는 곳에 돌려 놓은 가짜 시계를 끼웁니다.

### 4-3. Service: 순서, 예외, finally

- 전체 역할: 상품 조회 → 제한 검사 → AI 호출 → 오류 변환 → 사용량 기록
- 호출 위치: `ProductDescriptionController`
- 입력과 출력: 상품 id → `ProductDescriptionResponse` 또는 `ResponseStatusException`

`src/main/java/com/example/product_api/ProductDescriptionService.java:30–50` (원문)
```java
        Product product = productService.findById(id);   // 없으면 404, AI는 호출하지 않음

        // 404 다음에 검사해서 없는 상품 요청은 한도를 쓰지 않는다
        if (!aiRateLimiter.tryAcquire()) {
            log.warn("AI request limit exceeded (productId={})", id);
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "AI request limit exceeded");
        }

        String outcome = "error";
        long startedAt = System.nanoTime();
        try {
            String description = aiDescriptionClient.generate(product.getName(), product.getPrice());
            // AI가 응답은 했지만 쓸 수 있는 내용이 없으면 502
            if (description == null || description.isBlank()) {
                log.warn("AI returned blank description (productId={})", id);
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI service error");
            }
            outcome = "success";
            return new ProductDescriptionResponse(product.getId(), description);
        } catch (AiTimeoutException ex) {
            outcome = "timeout";
```

`src/main/java/com/example/product_api/ProductDescriptionService.java:54–65` (원문)
```java
        } catch (AiUnavailableException ex) {
            outcome = "unavailable";
            log.warn("AI description unavailable (productId={})", id, ex);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "AI service unavailable");
        } catch (AiClientException ex) {
            log.warn("AI description failed (productId={})", id, ex);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI service error");
        } finally {
            // 성공·실패와 관계없이 AI 호출 1번마다 사용량 1줄. 설명 본문은 남기지 않는다
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
            log.info("AI usage productId={} outcome={} elapsedMs={}", id, outcome, elapsedMs);
        }
```

| 줄 | 역할 | 빠지거나 바뀌면 | 문법 |
|---|---|---|---|
| 30 → 33 순서 | 없는 상품을 먼저 거름 | 순서를 바꾸면 404 요청이 한도를 소모 | |
| 35 `TOO_MANY_REQUESTS` | 429 응답 | 다른 코드면 호출자가 원인을 구분하기 어려움 | Spring `HttpStatus` 열거형, `ResponseStatusException` |
| 38 `outcome = "error"` | 기본값을 실패로 둠 | 기본값이 성공이면 예상 못 한 예외가 성공으로 기록됨 | |
| 39, 63 `nanoTime()` | 경과 시간 측정 | 현재 시각(`currentTimeMillis`)으로 재면 서버 시계가 보정될 때 값이 틀어짐 | JDK `System.nanoTime()`, `TimeUnit` 단위 변환 |
| 49, 54, 58 `catch` 순서 | 자식 예외를 먼저 처리 | 부모인 `AiClientException`을 먼저 잡으면 컴파일 오류 | Java 예외 상속: `AiTimeoutException`, `AiUnavailableException`은 `AiClientException`의 자식 |
| 61 `finally` | 어떤 경로로 끝나도 로그를 남김 | 성공 경로에만 쓰면 실패 호출이 기록되지 않음 | Java `finally`: `return`이나 `throw` 뒤에도 실행 |
| 64 `{}` | 값을 로그 문장에 채움 | 문자열을 `+`로 이으면 로그를 끈 상태에서도 문자열을 만듦 | SLF4J 자리표시자 |

> 해설: `finally`는 "퇴근 전에 반드시 불 끄기"와 같습니다. 일이 잘 끝나든 중간에 문제가 생기든 마지막에 한 번 실행됩니다.

`throw`로 끝나는 429(33–36줄)는 `try` **바깥**에 있어서 `AI usage` 로그가 남지 않습니다. AI를 부르지 않았으니 사용량이 아니기 때문이며, 대신 `warn` 로그가 남습니다.

### 4-4. Gemini 토큰 수 읽기

`src/main/java/com/example/product_api/GeminiAiDescriptionClient.java:119–126` (원문)
```java
    private void logTokenUsage(GeminiResponse response) {
        if (response == null || response.usageMetadata() == null) {
            return;
        }
        UsageMetadata usage = response.usageMetadata();
        log.info("AI tokens model={} prompt={} candidates={} thoughts={} total={}", model,
            usage.promptTokenCount(), usage.candidatesTokenCount(), usage.thoughtsTokenCount(), usage.totalTokenCount());
    }
```

`src/main/java/com/example/product_api/GeminiAiDescriptionClient.java:184–189` (원문)
```java
    // 값이 빠져 올 수 있어서 int가 아닌 Integer
    @JsonIgnoreProperties(ignoreUnknown = true)
    record UsageMetadata(
        Integer promptTokenCount, Integer candidatesTokenCount, Integer thoughtsTokenCount, Integer totalTokenCount
    ) {
    }
```

- 호출 위치: `generate()`의 115줄. 응답 텍스트를 검사하는 `extractText()`보다 **먼저** 부릅니다. 문장이 잘려 502가 되는 응답도 토큰은 썼기 때문입니다.
- **Java `record`**: JSON의 필드 이름과 같은 이름의 값을 담는 객체를 한 번에 정의합니다. `promptTokenCount()` 같은 접근 메서드가 자동으로 생깁니다.
- **Jackson `@JsonIgnoreProperties(ignoreUnknown = true)`**: 우리가 선언하지 않은 필드가 와도 오류를 내지 않습니다.
- **`Integer`와 `int`**: `Integer`는 값이 없으면 `null`이 됩니다. `int`로는 "값이 없음"과 0을 구분하기 어렵고, 없는 값을 변환하다 실패할 수 있습니다. 로그에 `thoughts=null`이 보이면 Gemini가 그 값을 보내지 않은 것입니다.

### 4-5. 테스트가 시간을 다루는 방법

`src/test/java/com/example/product_api/AiRateLimiterTest.java:28–40` (원문)
```java
    // 59.999초까지는 같은 칸, 60초부터 다음 칸
    @Test
    void allowsAgainWhenNextMinuteStarts() {
        AiRateLimiter limiter = new AiRateLimiter(1, clock);
        assertThat(limiter.tryAcquire()).isTrue();

        when(clock.millis()).thenReturn(59_999L);
        assertThat(limiter.tryAcquire()).isFalse();

        when(clock.millis()).thenReturn(60_000L);
        assertThat(limiter.tryAcquire()).isTrue();
        assertThat(limiter.tryAcquire()).isFalse();
    }
```

`src/test/java/com/example/product_api/AiRateLimiterTest.java:59` (원문)
```java
        long allowed = IntStream.range(0, 1000).parallel().filter(i -> limiter.tryAcquire()).count();
```

- **Mockito `when(...).thenReturn(...)`**: 가짜 `Clock`이 돌려줄 시각을 정합니다. 실제로 1분을 기다리지 않고 경계값을 확인합니다.
- **스트림과 람다**: 0~999를 여러 스레드로 나눠(`parallel`) 각각 `tryAcquire()`를 부르고, `true`인 것만 세어 정확히 10인지 확인합니다. 이 테스트는 동시성 오류를 항상 잡아낸다고 보장하지는 않습니다.
- `AiRateLimitIntegrationTest`는 `@SpringBootTest(properties = "...=2")`로 한도를 낮추고, `Clock.fixed(...)`로 시간을 멈춰 3번째 요청이 429인지 확인합니다. 시간을 멈추지 않으면 실행 중에 분이 바뀌어 결과가 달라질 수 있습니다.
- 테스트 설정의 한도가 1000인 이유: 같은 Spring 컨텍스트를 쓰는 테스트들이 카운터 하나를 함께 쓰기 때문입니다.

## 5. 성공과 실패 사례

### 직접 실행해 확인한 결과 (H2 + Stub 서버, Docker Compose)

| 입력 | 처리 | 결과 | 기대와 비교 |
|---|---|---|---|
| 같은 분 1~10번째 설명 생성 (한도 10) | 조회 → 허용 → Stub | 200과 설명, `AI usage ... outcome=success` | 일치 |
| 11번째 | 조회 → 거절 | 429 `AI request limit exceeded` | 일치. 거절이 정상 동작 |
| 한도를 다 쓴 뒤 상품 999999 | 조회에서 중단 | 404 | 일치. 제한 검사에 가지 않음 |
| 분이 바뀐 뒤 다시 생성 | 카운터 초기화 | 200 | 일치 |
| Docker, 한도 3에서 4번째 | 조회 → 거절 | 429 | 일치 |
| 품질 측정 스크립트, 한도 3 | 4번째 샘플에서 429 | 중단, 파일 없음, 남은 상품 `[]` | 일치 |

### 설명을 위한 예측 (실제 Gemini로 실행하지 않음)

| 상황 | 예상 상태 코드 | 예상 로그 |
|---|---|---|
| Gemini가 429 반환 | 503 | `outcome=unavailable` |
| 응답이 20초 넘게 지연 | 504 | `outcome=timeout` |
| 문장이 잘린 응답 (`MAX_TOKENS`) | 502 | `AI tokens ...` 다음에 `outcome=error` |
| 정상 응답 | 200 | `AI tokens model=gemini-3.5-flash-lite prompt=… candidates=… thoughts=… total=…`, `outcome=success` |

## 6. 검증 한계와 해야 할 일

- 실제 Gemini의 토큰 로그는 확인하지 않았습니다. 확인하려면 README "Gemini 모드로 실행"대로 서버를 켜고 설명을 한 번 생성한 뒤, 로그에 토큰 수가 있고 API 키와 설명 본문이 없는지 봅니다.
- 이 확인은 로컬 MySQL에 연결합니다. 직접 만든 확인용 상품만 삭제합니다.
- 횟수는 서버 메모리에 있어 재시작하면 초기화됩니다.

## 7. 이해도 확인 질문

**질문 1.** `tryAcquire()`에서 `synchronized`를 지우면 어떤 문제가 생길 수 있을까요?

> 해설: Bean은 하나라서 여러 요청 스레드가 같은 `count`를 씁니다. 두 스레드가 동시에 `count=9`를 읽으면 둘 다 `9 >= 10`이 거짓이라 통과하고, 허용 수가 10을 넘을 수 있습니다. 평소에는 드러나지 않고 요청이 몰릴 때만 생겨서 찾기 어렵습니다.

**질문 2.** 제한 검사를 상품 조회보다 앞에 두면 동작이 어떻게 달라질까요?

> 해설: 없는 상품 요청도 횟수를 소모합니다. 존재하지 않는 id로 10번 요청하면 정상 상품의 설명 생성까지 429가 됩니다. 또 한도를 다 쓴 상태에서는 없는 상품이 404가 아니라 429가 됩니다.

**질문 3.** 한도가 10일 때, 12:00:59에 10번, 12:01:00에 10번 요청하면 몇 번이 통과할까요?

> 해설: 20번 모두 통과합니다. 고정 윈도우는 시계의 분이 바뀌면 0부터 다시 세기 때문입니다. "어느 60초를 잘라도 10번 이하"가 필요하면 이동 윈도우나 토큰 버킷을 써야 합니다.
