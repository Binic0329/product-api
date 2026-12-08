# Story 14 학습 보고서

- 대상: Story 14 공개 전 보호 (쓰기·AI 호출에 API 키 요구)
- 보고서 작성일: 2026-12-08 / Story 진행 시점: 2026-12-07
- 인용 코드: 모두 현재 저장소의 원문이며, 줄 번호는 현재 파일 기준입니다. 일부만 인용한 곳은 "발췌"로 표시했습니다.

## 1. 용어 정리

| 용어 | 풀이 |
|---|---|
| API 키 | 서버와 요청자가 미리 나눠 가진 비밀 문자열. 요청에 함께 보내 허락된 요청임을 보여 줍니다 |
| HTTP 헤더 | 요청 본문과 별도로 붙는 부가 정보. `X-API-Key: 값` 형태로 한 줄씩 붙습니다 |
| 인터셉터 | 요청이 Controller에 닿기 전(`preHandle`)과 뒤에 끼어드는 Spring MVC 부품. 여기서는 "들여보낼지"를 정합니다 |
| 환경 변수 | 코드 밖(운영체제, 터미널)에서 프로그램에 넘기는 설정값. 값을 저장소에 넣지 않으려고 씁니다 |
| 의존성 주입 | 객체가 필요한 값이나 부품을 직접 만들지 않고 바깥(Spring)에서 받는 것 |
| 상수 시간 비교 | 같든 다르든 걸리는 시간이 같은 비교. 응답 시간으로 키를 추측하는 공격을 막습니다 |
| fail-closed | 설정이 빠졌을 때 열어 두는 대신 아예 시작하지 못하게 하는 방식 |
| 401 Unauthorized | 인증(누구인지 확인)에 실패했다는 상태 코드. 404나 400과는 의미가 다릅니다 |

## 2. 무엇을 하는 작업인가

`Keyboard, 50,000원` 상품을 등록하려는 요청이 두 가지로 들어옵니다. 키 헤더가 없는 요청은 거절하고, 서버와 같은 키를 붙인 요청만 저장합니다.

```
키 없이  POST /products {"name":"Keyboard","price":50000}
  → 401 {"status":401,"message":"Invalid or missing API key"}      (DB에 저장되지 않음)

키 붙여  POST /products  X-API-Key: <서버와 같은 값>
  → 201 {"id":42,"name":"Keyboard","price":50000,"description":null}

키 없이  GET /products
  → 200 [ ... ]                                                     (조회는 열려 있음)
```

> 해설: 회사 건물에서 로비는 누구나 들어올 수 있고(조회), 사무실 문을 열고 물건을 바꾸거나 치우려면 방문증이 필요한(쓰기) 구조와 같습니다. 방문증이 없으면 문 앞에서 돌려보내므로 사무실 안(Controller, DB)은 누가 왔었는지도 모릅니다.

## 3. 요청이 지나가는 길

```
POST /products/1/generate-description   (X-API-Key 없음)
  → ApiKeyInterceptor.preHandle        ── GET이 아니므로 검사 → 키 없음 → 401 예외
  → GlobalExceptionHandler             ── {"status":401,"message":"Invalid or missing API key"}
  (ProductDescriptionController, AI 호출, DB는 실행되지 않음)

POST /products/1/generate-description   (X-API-Key: 맞는 값)
  → ApiKeyInterceptor.preHandle        ── 통과
  → ProductDescriptionController → ProductDescriptionService → 호출 제한 → AI → 200
```

## 4. 핵심 코드 읽기

### 4-1. 인터셉터의 구조와 시작 검사

- 전체 역할: "이 요청에 올바른 키가 있는가"를 요청마다 답합니다.
- 호출 위치: Spring MVC가 요청을 Controller에 넘기기 직전
- 입력과 출력: 입력은 요청(메서드, `X-API-Key` 헤더). 출력은 통과(`true`) 또는 401 예외

`src/main/java/com/example/product_api/ApiKeyInterceptor.java:20–35` (원문)
```java
@Component
public class ApiKeyInterceptor implements HandlerInterceptor, WebMvcConfigurer {

    static final String HEADER = "X-API-Key";

    private static final Set<String> OPEN_METHODS = Set.of("GET", "HEAD", "OPTIONS");

    private final byte[] expectedKey;

    public ApiKeyInterceptor(@Value("${app.api-key:}") String apiKey) {
        // 키가 없으면 서버 시작 단계에서 바로 실패시킨다 (배포 때 설정을 빼먹어도 무방비로 열리지 않게). 키 값은 메시지에 넣지 않음
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("API_KEY is not set");
        }
        this.expectedKey = apiKey.getBytes(StandardCharsets.UTF_8);
    }
```

**중요한 줄 설명**

- `@Component` (20줄)
  - 역할: Spring이 이 클래스의 객체를 하나 만들어 관리하게 합니다.
  - 빠지면: 객체가 만들어지지 않아 검사도, 시작 시 키 확인도 일어나지 않습니다. 보호가 조용히 사라집니다.
  - 문법: 어노테이션은 클래스·메서드에 붙이는 표식입니다. Spring이 시작할 때 이 표식을 찾아 객체를 등록합니다. (Spring)
- `implements HandlerInterceptor, WebMvcConfigurer` (21줄)
  - 역할: 한 클래스가 두 가지 역할을 합니다. 하나는 요청을 검사하는 인터셉터이고, 다른 하나는 "이 인터셉터를 등록하는 설정"입니다.
  - 빠지면: `WebMvcConfigurer`가 없으면 별도 설정 클래스를 하나 더 만들어야 합니다.
  - 문법: Java는 클래스를 하나만 상속(`extends`)할 수 있지만 인터페이스는 여러 개 `implements`할 수 있습니다. (Java 언어)
- `static final String HEADER` (23줄)
  - 역할: 헤더 이름을 한 곳에 둡니다. 테스트도 이 값을 같이 씁니다(`ApiKeyInterceptor.HEADER`).
  - 문법: `static`은 객체 없이 클래스에서 바로 쓰는 값, `final`은 바뀌지 않는 값입니다. `private`이 없어서 같은 패키지의 테스트가 읽을 수 있습니다. (Java 언어)
- `Set.of("GET", "HEAD", "OPTIONS")` (25줄)
  - 역할: 검사하지 않을 메서드 목록입니다.
  - 빠지면: 목록이 바뀌면 조회가 막히거나 쓰기가 열립니다.
  - 문법: `Set.of(...)`는 바꿀 수 없는 집합을 만드는 JDK 표준 메서드입니다. `contains`로 있는지 빠르게 확인합니다. (JDK 표준 API)
- `private final byte[] expectedKey` (27줄)
  - 역할: 서버 키를 바이트 배열로 한 번만 바꿔 저장합니다. 요청마다 다시 변환하지 않습니다.
  - 문법: `final` 필드는 생성자에서 한 번만 값을 넣을 수 있습니다. `byte[]`는 바이트 배열입니다. (Java 언어)
- `@Value("${app.api-key:}") String apiKey` (29줄)
  - 역할: 설정 `app.api-key`의 값을 생성자 인자로 받습니다. `:` 뒤가 비어 있으므로 값이 없으면 빈 문자열이 들어옵니다.
  - 빠지면: 키를 코드에 직접 적어야 하고, 저장소에 노출됩니다.
  - 문법: 생성자 주입입니다. 객체가 필요한 값을 직접 만들지 않고 생성자 인자로 받습니다. `${...}`는 설정 파일과 환경 변수를 읽는 자리표시입니다. (Spring)
- `throw new IllegalStateException("API_KEY is not set")` (32줄)
  - 역할: 키가 비어 있으면 객체 생성에 실패하고, 그 결과 서버 시작이 실패합니다.
  - 빠지면: 배포할 때 환경 변수를 빼먹어도 서버가 뜨고, 키를 빈 문자열로 비교하게 되어 보호가 약해집니다. 메시지에는 키 값이 없고 변수 이름만 있습니다.
  - 문법: `throw`는 예외를 던집니다. 생성자에서 던지면 객체가 만들어지지 않습니다. (Java 언어)
- `apiKey.getBytes(StandardCharsets.UTF_8)` (34줄)
  - 역할: 문자열을 UTF-8 바이트로 바꿉니다. 인코딩을 지정해 환경에 따라 결과가 달라지지 않게 합니다. (JDK 표준 API)

### 4-2. 요청마다 검사하는 부분

`src/main/java/com/example/product_api/ApiKeyInterceptor.java:37–54` (원문)
```java
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (OPEN_METHODS.contains(request.getMethod())) {
            return true;
        }
        String given = request.getHeader(HEADER);
        // 일치하는 앞부분 길이로 시간 차이가 나지 않도록 MessageDigest.isEqual로 비교한다
        if (given == null || !MessageDigest.isEqual(given.getBytes(StandardCharsets.UTF_8), expectedKey)) {
            // 던진 예외는 GlobalExceptionHandler를 거쳐 {status, message} 형식으로 나간다
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid or missing API key");
        }
        return true;
    }
```

**중요한 줄 설명**

- `registry.addInterceptor(this)` (39줄)
  - 역할: "이 객체를 요청 검사 목록에 올려라"입니다. `this`는 자기 자신입니다.
  - 빠지면: 인터셉터가 만들어져도 아무 요청도 거치지 않아, 키 없이도 모든 요청이 통과합니다. 테스트가 없다면 눈치채기 어려운 실수입니다.
  - 문법: `addInterceptors`는 `WebMvcConfigurer`가 정한 메서드이고, Spring이 시작할 때 호출합니다. (Spring)
- `@Override` (37, 42줄)
  - 역할: "부모의 메서드를 내가 새로 구현한다"는 표시입니다. 메서드 이름이나 인자를 잘못 쓰면 컴파일러가 알려 줍니다. (Java 언어)
- `if (OPEN_METHODS.contains(request.getMethod())) return true;` (44–46줄)
  - 역할: GET, HEAD, OPTIONS는 검사 없이 통과시킵니다. `true`는 "계속 진행해도 됨"입니다.
  - 빠지면: 조회까지 막혀 면접관이 키 없이 목록을 볼 수 없습니다.
  - 문법: `preHandle`이 `true`를 돌려주면 다음 단계(Controller)로 넘어가고, 예외를 던지면 그 자리에서 멈춥니다. (Spring)
- `request.getHeader(HEADER)` (47줄)
  - 역할: 요청의 `X-API-Key` 헤더 값을 꺼냅니다. 헤더가 없으면 `null`입니다. (Jakarta Servlet API)
- `given == null || !MessageDigest.isEqual(...)` (49줄)
  - 역할: 헤더가 없거나(`null`) 서버 키와 다르면 거절합니다. `||`는 앞이 참이면 뒤를 보지 않으므로, `null`일 때 비교 코드가 실행되어 오류가 나는 일이 없습니다.
  - 빠지면: `null`을 검사하지 않으면 헤더가 없는 요청에서 `NullPointerException`이 나서 401이 아닌 500이 됩니다.
  - 문법: `||`는 "또는"이고 왼쪽부터 평가합니다(단락 평가). `!`는 부정입니다. (Java 언어)
- `MessageDigest.isEqual(a, b)` (49줄)
  - 역할: 두 바이트 배열이 같은지 비교합니다. `String.equals`는 첫 글자부터 비교하다 다르면 바로 끝나서, 앞부분이 맞을수록 조금 더 걸립니다. `isEqual`은 항상 끝까지 비교합니다.
  - 빠지면: 이론적으로는 응답 시간 차이로 키를 한 글자씩 추측하는 공격 여지가 생깁니다.
  - 문법: JDK 표준 클래스 `java.security.MessageDigest`의 정적 메서드입니다. (JDK 표준 API)
- `throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "...")` (51줄)
  - 역할: 상태 코드와 메시지를 담은 예외를 던집니다. 기존 `GlobalExceptionHandler`가 `ResponseStatusException`을 `{"status","message"}`로 바꾸므로, 오류 형식이 하나로 유지됩니다.
  - 빠지면: 응답을 직접 만들면 오류 형식을 관리하는 곳이 두 곳이 됩니다.
  - 문법: 던진 예외는 호출한 쪽으로 올라가고, Spring의 예외 처리가 받아서 응답으로 바꿉니다. (Spring)

### 4-3. 설정값과 테스트용 더미 키

`src/main/resources/application.properties:19–21` (원문)
```properties
# 쓰기 요청(POST·PUT·DELETE)과 AI 호출에 요구하는 키 (X-API-Key 헤더). 환경 변수 API_KEY로만 받는다 - 이 파일에 키를 적지 말 것
# 비어 있으면 서버가 시작되지 않는다
app.api-key=${API_KEY:}
```

`src/test/resources/application.properties:15–16` (원문)
```properties
# 쓰기 요청에 요구하는 키. 테스트 전용 더미 값이며 TestApiKey.VALUE와 같아야 한다
app.api-key=test-app-key
```

- 운영 설정은 `${API_KEY:}`로 환경 변수를 읽고, 없으면 빈 값이 되어 시작이 실패합니다. 키 값은 이 파일에 적지 않습니다.
- 테스트 설정은 일부러 만든 더미 값(`test-app-key`)입니다. 실제 키가 아니고 테스트를 돌릴 때만 쓰입니다. 이 파일이 있어서 CI에도 비밀 값이 필요 없습니다.
- `${변수명:기본값}` 형식은 환경 변수가 없을 때 `:` 뒤의 값을 쓰는 Spring 설정 문법입니다. (Spring)

### 4-4. 테스트가 키를 다루는 방법

`src/test/java/com/example/product_api/TestApiKey.java:15–18` (원문)
```java
    // MockMvc의 모든 요청에 X-API-Key 헤더를 기본으로 붙인다
    static MockHttpServletRequestBuilder defaultRequest() {
        return get("/").header(ApiKeyInterceptor.HEADER, VALUE);
    }
```

기존 통합 테스트 5개는 아래 한 줄을 바꾸는 것으로 끝났습니다. 예: `ProductApiIntegrationTest.java:36` (발췌)
```java
mockMvc = MockMvcBuilders.webAppContextSetup(context).defaultRequest(TestApiKey.defaultRequest()).build();
```

- `defaultRequest(...)`: 이 MockMvc가 보내는 모든 요청에 같은 헤더를 미리 붙입니다. 각 테스트의 `post(...)`마다 헤더를 붙이는 수십 곳을 고치지 않아도 됩니다.
- `webAppContextSetup(context)`: 실제 애플리케이션 설정을 불러서 만듭니다. 그래서 인터셉터도 적용됩니다. 반대로 `standaloneSetup`(Controller 테스트)은 Controller만 따로 올리므로 인터셉터가 없고, 그 테스트들은 바꿀 필요가 없었습니다.
- 서블릿 필터가 아니라 인터셉터를 고른 이유 중 하나입니다. 필터는 이 방식의 `MockMvc`에 자동으로 붙지 않아서 통합 테스트로 검증하기 어렵습니다.

`ApiKeyProtectionIntegrationTest.java:52–64` (원문)
```java
    @Test
    void wrongKeyIsRejectedEvenIfItIsAPrefixOfTheRealKey() throws Exception {
        // 앞부분만 맞아도, 길이가 달라도 통과하면 안 된다
        for (String wrongKey : new String[] {"wrong", "test-app-ke", "test-app-key-extra", "TEST-APP-KEY", ""}) {
            mockMvc.perform(post("/products")
                    .header(ApiKeyInterceptor.HEADER, wrongKey)
                    .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid or missing API key"));
        }

        assertThat(productRepository.count()).isZero();
    }
```

- 틀린 키 다섯 개를 반복합니다. `test-app-ke`(한 글자 모자람), `test-app-key-extra`(뒤에 더 붙음), `TEST-APP-KEY`(대소문자만 다름), `""`(빈 값). 모두 경계에 가까운 경우입니다.
- 마지막 `assertThat(productRepository.count()).isZero()`로 **응답이 아니라 DB를 직접 보고** 아무것도 저장되지 않았는지 확인합니다.
- 문법: `for (타입 변수 : 배열)`은 배열의 값을 하나씩 꺼내 반복합니다. `new String[] {...}`는 값을 바로 채운 배열입니다. (Java 언어) `mockMvc.perform`, `status()`, `jsonPath` 같은 것은 Spring MockMvc API이고, `assertThat`은 AssertJ 라이브러리입니다.

`src/test/java/com/example/product_api/ApiKeyStartupTest.java:11–12, 20–26` (발췌, 중간 줄 생략)
```java
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
        .withUserConfiguration(ApiKeyInterceptor.class);

    @Test
    void failsToStartWhenKeyIsMissing() {
        runner.run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).rootCause().hasMessage("API_KEY is not set");
        });
    }
```

- `ApplicationContextRunner`: 서버 전체를 띄우지 않고, 지정한 클래스(`ApiKeyInterceptor`)만 담은 작은 Spring 환경을 만들어 시작해 봅니다. "키가 없을 때 시작이 실패하는가"를 몇 밀리초에 확인할 수 있습니다.
- `context -> { ... }`는 람다식입니다. "시작을 시도한 뒤 이 코드를 실행해 결과를 검사하라"는 뜻입니다. (Java 언어)
- `rootCause()`는 겹겹이 감싼 예외의 가장 안쪽 원인을 꺼냅니다. Spring의 시작 실패는 여러 예외에 싸여 나오기 때문입니다.

## 5. 성공과 실패 사례

### 직접 실행해 확인한 결과 (사용자 제공: 로컬 MySQL, Stub 모드, PowerShell)

| 입력 | 처리 단계 | 실제 결과 | 기대와 비교 |
|---|---|---|---|
| `POST /products` `{"name":"KeyTest","price":1000}`, 키 헤더 없음 | 인터셉터가 POST라서 검사 → 헤더 없음 | **401** | 일치 (거절이 정상 동작) |
| 같은 요청에 맞는 키 | 인터셉터 통과 → 저장 | **201**, id 41 | 일치 |
| `GET /products`, 키 없음 | GET이라 검사하지 않음 | **200** | 일치 |
| `DELETE /products/<id>` (자리 표시자를 그대로 입력) | 키는 통과, URL의 id가 숫자가 아님 | **400** | 키 문제가 아니라 id 형식 오류로 추정 (원인은 사용자가 확인한 것이 아님) |
| `DELETE /products/12` | 키 통과 → 12번 상품 조회 → 없음 | **404** | 일치. 키가 통과했다는 증거이기도 함 |
| `DELETE /products/41` | 키 통과 → 삭제 | **204** | 일치 |

401이 나오는 것은 실패가 아니라 **의도한 보호가 동작한 것**입니다. 400과 404는 키 검사를 통과한 뒤에 나오는 오류라서, 키가 틀렸다면 둘 다 나올 수 없고 401이 먼저 나옵니다.

> 해설: 경비원(인터셉터)은 방문증만 확인합니다. 방문증이 맞으면 들여보내고, 그 뒤에 "그 방은 없습니다"(404)나 "주소가 잘못됐습니다"(400)는 사무실 안에서 나오는 답입니다. 그래서 404가 나왔다는 것은 방문증은 통과했다는 뜻입니다.

### 사용자 제공: `api.http`

`.env`의 `API_KEY`를 읽는 `[정상 1]`은 201, 키가 없는 `[401-1]`은 401, 키 없이 조회하는 `[401-5]`는 200이 나왔습니다.

### 설명을 위한 예측 (직접 실행하지 않음)

- **키 값이 서버와 다를 때**: 헤더는 있지만 `isEqual`이 `false`이므로 401. 헤더가 있는데도 401이 나온다면 키가 같은지부터 확인합니다.
- **서버에 `API_KEY`를 설정하지 않고 실행**: 인터셉터를 만드는 단계에서 `IllegalStateException("API_KEY is not set")`이 나서 서버가 뜨지 않습니다. AI가 H2 확인용 서버에서 확인한 동작입니다.
- **HTTP로 공개 서버에 요청**: 키가 암호화되지 않은 채 전달됩니다. HTTPS로 배포해야 합니다 (Story 15).

## 6. 검증 한계와 해야 할 일

- 자동 테스트의 역할은 `CLAUDE.md`의 테스트 표를 참고합니다. 이 보고서에는 실행 결과를 싣지 않았습니다.
- **MockMvc 테스트는 실제 서버와 같지 않습니다.** 실제 네트워크, HTTPS, 컨테이너 환경은 거치지 않습니다.
- **미검증**: HTTPS 동작, Docker Compose에서 `API_KEY`가 컨테이너로 전달되는지, Gemini 모드와의 조합, 존재하지 않는 경로로의 POST.
- 배포 후 직접 해야 할 일: ① `https://` 주소로 접속되는지 ② 키 없이 쓰기 요청이 401인지 ③ 키 값을 채팅이나 문서에 남기지 않았는지 확인한 뒤에 URL을 공개합니다.
- 키는 사용자만 만들고 설정합니다. 로컬 확인용 키와 배포용 키는 다른 값을 쓰는 것이 안전합니다.

## 7. 이해도 확인 질문

**질문 1.** 키 없이 `DELETE /products/999999`(없는 상품)를 보내면 404가 나올까요, 401이 나올까요? 왜 그렇게 설계했을까요?

> 해설: **401**입니다. 인터셉터가 Controller보다 먼저 실행되어, 상품이 있는지 찾아보기 전에 키부터 확인하기 때문입니다. 만약 404가 먼저 나온다면 키 없는 사람이 상품 번호를 하나씩 넣어 보며 "이 번호의 상품이 있다/없다"를 알아낼 수 있습니다. 순서 자체가 정보 노출을 막는 장치입니다. 테스트 `deleteMissingProductWithoutKeyReturns401NotNotFound`가 이 순서를 지킵니다.

**질문 2.** 서버를 시작할 때 `API_KEY`가 비어 있으면 "경고만 남기고 보호를 끄는" 대신 서버를 아예 시작하지 못하게 한 이유는 무엇일까요? 이 선택의 불편한 점은 무엇일까요?

> 해설: 배포할 때 환경 변수를 빼먹는 실수는 흔하고, 그때 경고만 남기고 뜨면 아무도 모르는 사이에 쓰기가 전부 열린 서버가 공개됩니다. 시작 실패는 실수를 즉시, 눈에 띄게 알립니다. 불편한 점은 로컬 개발이나 확인용 서버, Docker Compose, 품질 측정 스크립트에서도 값을 설정해야 한다는 것입니다. 안전과 편의 중 안전을 고른 결정입니다.

**질문 3.** 보호 대상을 "경로 목록"이 아니라 "GET·HEAD·OPTIONS가 아닌 모든 메서드"로 정했습니다. 이 방식의 장점과, 나중에 문제가 될 수 있는 경우를 설명해 보세요.

> 해설: 장점은 새 쓰기 API(예: 새로운 `POST`)를 추가해도 따로 등록하지 않아도 자동으로 보호된다는 점입니다. 경로 목록 방식은 추가할 때 목록에 넣는 것을 잊으면 그 API만 열려 버립니다. `generate-description`이 POST라서 별도 작업 없이 함께 막힌 것이 그 예입니다. 문제가 되는 경우는 공개해야 하는 POST가 생길 때(예: 회원가입)입니다. 그때는 이 규칙을 직접 고쳐야 합니다.
