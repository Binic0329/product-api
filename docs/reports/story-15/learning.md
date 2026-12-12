# Story 15 학습 보고서

- 대상: Story 15 배포와 소규모 실사용 피드백 (health check, `PORT` 설정, 읽기 전용 화면, Railway 배포, 테스터 피드백 반영)
- 보고서 작성일: 2026-12-12 / Story 진행 시점: 2026-12-08 ~ 2026-12-10
- 인용 코드: 모두 현재 저장소의 원문이며, 줄 번호는 현재 파일 기준입니다. 일부만 인용한 곳은 "발췌"로 표시했습니다.

## 1. 용어 정리

| 용어 | 풀이 |
|---|---|
| 배포 | 내 PC가 아닌 인터넷 서버에서 앱을 실행해, 주소만 알면 누구나 접속할 수 있게 하는 것 |
| PaaS | 서버 운영체제·네트워크 관리 없이 코드 저장소만 연결하면 빌드·실행·HTTPS 주소를 대신 해 주는 클라우드 서비스. 이번에 쓴 Railway가 여기에 속합니다 |
| health check | 서버가 살아 있고 요청을 받을 수 있는지 확인하는 주소. 배포 플랫폼이 새 버전을 띄운 뒤 이 주소가 성공해야 교체합니다 |
| Actuator | Spring Boot의 운영용 주소 모음 라이브러리. health 외에 설정값(env), 등록된 객체(beans) 같은 내부 정보를 보여 주는 주소도 있습니다 |
| 플레이스홀더 `${...}` | 설정 파일에서 "이 자리는 환경 변수 값으로 채워라"라는 표시. `${PORT:8080}`은 `PORT`가 없으면 8080을 씁니다 |
| 정적 리소스 | 서버가 가공하지 않고 파일 그대로 보내는 HTML·CSS·JavaScript |
| `fetch` | 브라우저 JavaScript가 HTTP 요청을 보내는 표준 함수 |
| `textContent` / `innerHTML` | 화면 요소에 글자를 넣는 두 방법. `textContent`는 글자 그대로, `innerHTML`은 HTML로 해석해서 넣습니다 |
| XSS | 화면에 넣은 글자가 HTML·스크립트로 해석되어 다른 사람의 브라우저에서 실행되는 공격 |

## 2. 무엇을 하는 작업인가

내 PC에서만 돌던 상품 API를 인터넷 서버(Railway)에 올리고, 친구 4명이 휴대폰으로 상품 목록 화면을 열어 보게 했습니다. 화면에는 "기계식 키보드 적축, 89,000원" 같은 상품 6개와 AI가 초안을 쓰고 사람이 검토한 설명이 보입니다. 테스터들은 조회만 할 수 있고, 등록·수정·삭제는 키가 있는 개발자만 할 수 있습니다.

```
테스터 휴대폰  GET /                       → 200  상품 목록 화면 (index.html)
화면 JS        GET /products               → 200  [{"id":1,"name":"...","price":25000,"description":"..."}, ...]
Railway        GET /actuator/health        → 200  {"status":"UP"}
누군가         GET /actuator/env           → 404  (설정값을 보여 주는 주소는 닫혀 있음)
누군가         POST /products (키 없음)    → 401  {"status":401,"message":"Invalid or missing API key"}
```

> 해설: 동네 마트의 진열대를 손님에게 공개한 것과 같습니다. 손님(테스터)은 가격표와 설명을 볼 수 있지만, 가격표를 바꾸거나 상품을 치우는 일은 열쇠(API 키)를 가진 직원만 합니다. 마트 본사(Railway)는 "가게 문이 열려 있나"만 주기적으로 확인하고(health check), 금고 안(설정값, 내부 구조)은 보여 주지 않습니다.

## 3. 요청이 지나가는 길

**배포**
```
PR 병합 → GitHub Actions CI(테스트) 통과 → Railway가 Dockerfile로 빌드
  → 컨테이너 시작 (PORT 값으로 포트 결정, 첫 시작이면 Flyway가 V1·V2 적용)
  → Railway가 GET /actuator/health → 200 UP → 새 버전으로 교체
```

**테스터의 화면**
```
GET /  → ApiKeyInterceptor(GET이라 통과) → 정적 리소스 index.html
       → 브라우저가 JavaScript 실행 → fetch('/products')
       → ProductController → ProductService → ProductRepository → MySQL
       → JSON 배열 → 카드마다 이름·가격·설명을 textContent로 표시
```

새로 만든 백엔드 Java 코드는 없습니다. 바뀐 것은 설정 파일, 정적 HTML 파일, 그리고 이 둘을 지키는 테스트입니다.

## 4. 핵심 코드 읽기

### 4-1. 포트와 Actuator 설정

- 전체 역할: 배포 플랫폼이 정한 포트로 서버를 띄우고, 운영용 주소는 health 하나만 공개합니다.
- 읽는 시점: 서버가 시작할 때 Spring Boot가 읽습니다.
- 입력과 출력: 입력은 환경 변수 `PORT`(없을 수도 있음). 출력은 서버 포트와 공개되는 주소 목록입니다.

`src/main/resources/application.properties:3–10` (원문)
```properties
# 배포 플랫폼(Railway 등)은 포트를 환경 변수 PORT로 넘긴다. 없으면 8080
server.port=${PORT:8080}

# Actuator는 health 하나만 공개한다 (env·beans 등은 설정값·내부 구조가 드러나므로 닫음)
# health는 상태(UP/DOWN)만 응답하고 DB 종류 등 상세 정보는 숨긴다. /actuator 목록 페이지도 닫음
management.endpoints.web.exposure.include=health
management.endpoint.health.show-details=never
management.endpoints.web.discovery.enabled=false
```

**중요한 줄 설명**

- `server.port=${PORT:8080}` (4줄)
  - 역할: Railway에서는 플랫폼이 넣어 준 `PORT`로, 내 PC에서는 기존처럼 8080으로 서버를 띄웁니다.
  - 바뀌면: `server.port=8080`으로 고정하면 플랫폼이 다른 포트로 요청을 보낼 때 아무도 받지 않아 접속이 실패합니다. `:8080`을 빼면 `PORT`가 없는 내 PC에서 설정 값을 채우지 못해 시작이 실패합니다.
  - 문법: `${이름:기본값}`은 Spring의 플레이스홀더 문법입니다. 콜론 뒤가 기본값입니다. Java 문법이 아니라 Spring 설정 기능입니다. (Spring)
- `management.endpoints.web.exposure.include=health` (8줄)
  - 역할: Actuator의 여러 주소 중 health만 HTTP로 엽니다.
  - 바뀌면: `*`로 바꾸면 `/actuator/env`에서 설정값이, `/actuator/beans`에서 내부 객체 구성이 보입니다. 비밀번호는 가려지더라도 공격자에게 구조를 알려 주는 셈입니다.
  - 문법: Spring Boot Actuator의 설정 키입니다. 값은 쉼표로 여러 개를 쓸 수 있습니다. (Spring Boot)
- `management.endpoint.health.show-details=never` (9줄)
  - 역할: health 응답을 `{"status":"UP"}`만으로 줄입니다. DB 종류, 디스크 용량 같은 세부 항목(`components`)을 숨깁니다.
  - 바뀌면: `always`면 응답에 DB가 MySQL이라는 것과 남은 디스크 용량 등이 나옵니다.
  - 문법: Spring Boot Actuator 설정. `never`, `when-authorized`, `always` 중 하나입니다. (Spring Boot)
- `management.endpoints.web.discovery.enabled=false` (10줄)
  - 역할: `/actuator` 주소(열린 주소 목록 페이지)를 닫습니다.
  - 바뀌면: `/actuator`를 열면 어떤 운영 주소가 있는지 목록이 보입니다. health 하나뿐이라도 "Actuator를 쓰는 Spring 앱"이라는 정보를 줍니다.

> 해설: 같은 설정이 테스트용 `src/test/resources/application.properties:16–18`에도 있습니다. 테스트가 실제 서버와 다른 설정으로 돌면 "health만 열려 있다"를 검증해도 의미가 없기 때문입니다.

### 4-2. 화면의 JavaScript: API를 불러 카드 그리기

- 전체 역할: 페이지가 열리면 `GET /products`를 보내고, 받은 상품마다 카드를 하나씩 만듭니다.
- 호출 위치: 브라우저가 `index.html`을 읽다가 `<script>`에 도착하면 바로 실행합니다.
- 입력과 출력: 입력은 `GET /products`의 JSON 배열. 출력은 화면의 상품 카드와 상태 문구("상품 6개", 실패 시 오류 문구)입니다.

`src/main/resources/static/index.html:49–80` (원문)
```javascript
  // 설명은 AI가 만든 문장이라 HTML로 해석하지 않도록 textContent만 쓴다 (XSS 방지)
  function el(tag, className, text) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    node.textContent = text;
    return node;
  }

  const statusText = document.getElementById('status');
  const list = document.getElementById('products');

  fetch('/products')
    .then(response => {
      if (!response.ok) throw new Error(response.status);
      return response.json();
    })
    .then(products => {
      statusText.textContent = products.length === 0 ? '등록된 상품이 없습니다.' : '상품 ' + products.length + '개';
      for (const p of products) {
        const card = el('article', 'card', '');
        card.append(
          el('h2', '', p.name),
          el('p', 'price', p.price.toLocaleString('ko-KR') + '원'),
          p.description ? el('p', 'desc', p.description) : el('p', 'desc empty', '설명 없음')
        );
        list.append(card);
      }
    })
    .catch(() => {
      statusText.className = 'error';
      statusText.textContent = '상품 목록을 불러오지 못했습니다. 페이지를 새로고침해 주세요.';
    });
```

**중요한 줄 설명**

- `node.textContent = text;` (53줄)
  - 역할: 상품 이름과 설명을 글자 그대로 넣습니다. 설명에 `<script>`라는 글자가 있어도 실행되지 않고 화면에 문자로 보입니다.
  - 바뀌면: `innerHTML`로 바꾸면 AI가 만든 문장이나 누군가 저장한 설명에 들어 있는 HTML이 실제 태그로 해석됩니다. 설명은 사람이 검토하지만, 화면 코드가 검토에 기대지 않도록 막아 둔 것입니다.
  - 문법: `textContent`는 브라우저가 제공하는 DOM API의 속성입니다. JavaScript 언어 문법이 아니라 웹 표준 API입니다. (브라우저 API)
- `fetch('/products')` (60줄)
  - 역할: 같은 서버의 `GET /products`를 호출합니다. 주소에 도메인이 없어서 화면이 열린 서버(내 PC든 Railway든)로 요청이 갑니다.
  - 바뀌면: `http://localhost:8080/products`처럼 주소를 고정하면 배포 환경에서 테스터의 휴대폰이 자기 자신에게 요청해 실패합니다.
  - 문법: `fetch`는 응답을 바로 주지 않고 "나중에 올 결과"(Promise)를 돌려줍니다. (브라우저 API)
- `.then(response => { ... })` (61–64줄)
  - 역할: 응답이 오면 상태 코드를 확인하고, 성공(200번대)일 때만 JSON으로 읽습니다.
  - 바뀌면: `if (!response.ok)` 줄이 없으면 500 오류 응답(`{"status":500,...}`)을 상품 배열로 착각해 `products.length`에서 엉뚱한 결과가 나옵니다.
  - 문법: `response => { ... }`는 화살표 함수입니다. `function (response) { ... }`를 짧게 쓴 것입니다. `.then`은 Promise의 결과가 오면 실행할 함수를 등록합니다. (JavaScript 언어)
- `throw new Error(...)` → `.catch(() => { ... })` (62줄, 77–80줄)
  - 역할: 오류 응답이나 네트워크 실패를 모두 한 곳(`catch`)으로 보내 오류 문구를 띄웁니다.
  - 문법: Promise 사슬 안에서 `throw`하면 이후의 `.then`을 건너뛰고 `.catch`로 갑니다. Java의 `try`/`catch`와 비슷한 흐름입니다. (JavaScript 언어)
- `p.price.toLocaleString('ko-KR') + '원'` (71줄)
  - 역할: `25000`을 `25,000원`으로 표시합니다.
  - 문법: `toLocaleString`은 숫자를 지역 형식으로 바꾸는 JavaScript 표준 메서드입니다. 서버의 Stub 설명이 Java `Locale.KOREA`로 쉼표를 넣는 것과 같은 역할입니다. (JavaScript 표준)
- `p.description ? ... : ...` (72줄)
  - 역할: 설명이 `null`이면 "설명 없음"을 회색으로 보여 줍니다.
  - 문법: `조건 ? 참일 때 : 거짓일 때`는 삼항 연산자입니다. JavaScript에서 `null`과 빈 문자열은 조건에서 거짓으로 취급됩니다. (JavaScript 언어)

### 4-3. 한글 줄바꿈 CSS

- 전체 역할: 한글 문장이 휴대폰 폭에서 단어 중간이 아니라 띄어쓰기 위치에서 줄바꿈되게 합니다.
- 배경: 테스터 한 명이 "문장 띄어쓰기가 화면에서 보기 불편했다"고 답했습니다. 확인해 보니 "움직 / 이며", "유 / 지하며"처럼 단어가 잘려 있었습니다.

`src/main/resources/static/index.html:9` (원문)
```css
  body { font-family: system-ui, "Malgun Gothic", sans-serif; margin: 0; background: #FFE9A8; color: #2B2414; line-height: 1.5; word-break: keep-all; }
```

`src/main/resources/static/index.html:21, 28` (발췌)
```css
  .card h2 { font-size: 1.15rem; font-weight: 700; margin: 0; overflow-wrap: anywhere; }
    color: #3A3324; line-height: 1.7; white-space: pre-wrap; overflow-wrap: anywhere;
```

**중요한 줄 설명**

- `word-break: keep-all` (9줄 끝)
  - 역할: 한글은 기본적으로 글자 사이 어디서든 줄을 바꿀 수 있습니다. 이 설정은 한글도 영어처럼 띄어쓰기 위치에서만 줄을 바꾸게 합니다.
  - 빠지면: 화면 폭이 좁은 휴대폰에서 "움직 / 이며"처럼 단어가 둘로 나뉩니다. PC처럼 넓은 화면에서는 잘 드러나지 않아 개발 중에는 놓쳤습니다.
  - 문법: CSS 속성입니다. `body`에 두면 안쪽의 모든 요소가 물려받습니다(상속). (CSS 표준)
- `overflow-wrap: anywhere` (21줄, 28줄)
  - 역할: 띄어쓰기가 없는 아주 긴 영문 이름(예: 255자 상품명)이 화면 밖으로 넘치지 않게, 그런 경우에만 아무 곳에서나 줄을 바꿉니다.
  - 두 설정의 관계: `keep-all`이 "가능하면 단어를 지켜라", `anywhere`가 "그래도 넘치면 잘라라"를 맡아서 함께 씁니다.

> 해설: 신문 칼럼을 생각하면 쉽습니다. 좁은 칸에서 "움직 / 이며"처럼 단어를 자르면 읽다가 멈추게 됩니다. 사람이 쓴 신문은 단어 단위로 줄을 넘기고, 정말 긴 외국어 단어만 하이픈으로 자릅니다. 두 CSS 설정이 그 규칙을 흉내 냅니다.

### 4-4. health check 테스트

- 전체 역할: 키 없이 health가 열리고 상세 정보가 없는지, 다른 Actuator 주소는 모두 404인지 확인합니다.
- 입력과 출력: 입력은 키 헤더 없는 GET 요청. 출력은 상태 코드와 JSON 검사 결과입니다.

`src/test/java/com/example/product_api/HealthCheckIntegrationTest.java:25–48` (원문)
```java
    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void healthIsOpenWithoutKeyAndHidesDetails() throws Exception {
        mockMvc.perform(get("/actuator/health"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("UP"))
            // DB 종류·디스크 용량 같은 내부 정보는 응답에 넣지 않는다
            .andExpect(jsonPath("$.components").doesNotExist())
            .andExpect(jsonPath("$.details").doesNotExist());
    }

    @Test
    void otherActuatorEndpointsAreNotExposed() throws Exception {
        // /actuator는 노출된 엔드포인트 목록(discovery) 페이지라서 함께 닫는다
        for (String path : new String[] {"/actuator", "/actuator/env", "/actuator/beans",
                "/actuator/configprops", "/actuator/mappings", "/actuator/info"}) {
            mockMvc.perform(get(path))
                .andExpect(status().isNotFound());
        }
    }
```

**중요한 줄 설명**

- `MockMvcBuilders.webAppContextSetup(context).build()` (27줄)
  - 역할: 실제 서버와 같은 Spring 설정(인터셉터, Actuator 포함)으로 가짜 요청을 보낼 준비를 합니다. 기본 헤더를 붙이지 않아서 Railway처럼 키 없이 요청합니다.
  - 바뀌면: 다른 통합 테스트처럼 `TestApiKey.defaultRequest()`로 키를 붙이면, "키 없이도 열린다"는 것을 확인하지 못합니다.
  - 문법: `@BeforeEach`는 각 `@Test` 메서드 전에 실행할 메서드를 표시하는 JUnit 어노테이션입니다. (JUnit)
- `jsonPath("$.components").doesNotExist()` (36줄)
  - 역할: 응답 JSON에 `components` 항목이 없어야 통과합니다. `show-details=never`가 지켜지는지 보는 줄입니다.
  - 문법: `$.components`는 JSON의 최상위(`$`) 아래 `components` 필드를 뜻하는 JsonPath 표현식입니다. (Spring Test)
- `for (String path : new String[] {...})` (43–47줄)
  - 역할: 닫혀 있어야 할 6개 주소를 하나씩 요청해 모두 404인지 확인합니다.
  - 문법: `for (타입 변수 : 배열)`은 Java의 향상된 for문입니다. `new String[] {...}`는 그 자리에서 배열을 만드는 문법입니다. (Java 언어)
  - 참고: 404가 나왔다는 것은 "주소가 잘 닫혀 있다"는 정상 동작입니다. 실패가 아니라 기대한 결과입니다.

### 4-5. 줄바꿈 설정을 지키는 테스트

`src/test/java/com/example/product_api/WebViewIntegrationTest.java:54–59` (원문)
```java
    @Test
    void koreanTextWrapsAtWordBoundaries() throws Exception {
        // 테스터 피드백: 휴대폰에서 "움직 / 이며"처럼 단어 중간에서 줄이 바뀌어 읽기 불편했다
        mockMvc.perform(get("/index.html"))
            .andExpect(content().string(containsString("word-break: keep-all")));
    }
```

- 역할: 서버가 보내는 `index.html`에 `word-break: keep-all` 문자열이 들어 있는지 확인합니다. 누군가 나중에 이 줄을 지우면 테스트가 실패합니다.
- 한계: 이 테스트는 **HTML 파일의 글자**를 볼 뿐, 휴대폰에서 실제로 줄이 어떻게 바뀌는지는 보지 않습니다. 실제 줄바꿈은 재배포 후 수정 전후 휴대폰 화면을 비교해 확인했습니다.
- 문법: `containsString`은 "이 글자를 포함하는가"를 검사하는 Hamcrest 매처입니다. 같은 파일의 다른 테스트는 `not(containsString("innerHTML"))`처럼 `not`으로 "포함하지 않는가"를 검사합니다. (Hamcrest)

## 5. 성공과 실패 사례

| 입력 | 처리 | 결과 | 기대와 비교 | 출처 |
|---|---|---|---|---|
| `GET /actuator/health` (키 없음) | Actuator health, DB 연결 확인 | 200 `{"status":"UP"}` | 일치. 상세 정보 없음 | 사용자 제공(배포 환경), 자동 테스트 |
| `GET /actuator/env` (키 없음) | 노출 목록에 없음 | 404 | 일치. 설정값이 보이지 않음 | 사용자 제공(배포 환경), 자동 테스트 |
| `POST /products` (키 없음) | `ApiKeyInterceptor`에서 거절 | 401 `Invalid or missing API key` | 일치. DB 변경 없음 | 사용자 제공(배포 환경) |
| 휴대폰에서 `/` 접속 | `index.html` → `fetch('/products')` | 상품 6개 카드, `89,000원` 형식 | 일치 | 사용자 제공(테스터 4명) |
| Gemini 모드 초안 생성 (데모 데이터 입력 중) | Gemini가 과부하로 503 | 우리 API 502 `AI service error`, 잠시 후 재요청 성공 | 계약대로의 동작. Gemini 429만 503으로 바꾸고 나머지 오류는 502 | 사용자 제공(배포 로그) |
| `fetch` 실패 (서버 꺼짐 등) | `.catch` | "상품 목록을 불러오지 못했습니다. 페이지를 새로고침해 주세요." | 설명용 예측. 직접 확인하지 않음 | 코드 읽기 |
| DB 연결 끊김 상태의 health | Actuator가 DB를 DOWN으로 판단 | 503 `{"status":"DOWN"}` 예상 | 설명용 예측. 배포 환경에서 확인하지 않음 | Spring Boot 기본 동작 |

> 해설: 401과 404가 나온 줄은 모두 "잘 막혔다"는 성공 사례입니다. 공개 전 확인의 목적이 "열면 안 되는 문이 잠겨 있는가"였기 때문입니다.

## 6. 검증 한계와 해야 할 일

- **자동 테스트는 화면을 그리지 않습니다.** MockMvc는 HTML 파일의 내용과 HTTP 응답만 확인합니다. 카드 모양, 줄바꿈, 오류 문구는 브라우저에서 사람이 확인했습니다.
- **배포 환경 확인은 사용자가 했습니다.** https, 401, 404, health, 로그, 테스터 피드백, Railway 지표는 모두 사용자 제공 자료입니다.
- **배포는 종료했습니다.** Railway 프로젝트와 배포용 Gemini 키는 사용자가 삭제했습니다. 다시 배포하려면 Railway 변수(DB 계정, `API_KEY`, 필요하면 `AI_CLIENT`·`GEMINI_API_KEY`)를 처음부터 넣어야 합니다. 값은 사용자가 직접 입력합니다.
- **로컬에서 화면 보기**: 서버를 실행한 뒤 브라우저에서 `http://localhost:8080`을 엽니다. 서버 실행에는 `API_KEY` 환경 변수가 필요합니다(Story 14).

## 7. 이해도 확인 질문

**질문 1.** `application.properties`에서 `server.port=${PORT:8080}`을 `server.port=8080`으로 바꾸고 Railway에 배포하면 어떤 일이 생길까요?

> 해설: Railway가 `PORT`로 정한 포트(예: 8081)로 요청을 보내는데 앱은 8080에서만 기다리므로, health check가 응답을 받지 못합니다. 플랫폼은 새 버전이 준비되지 않았다고 판단해 교체하지 않고, 결국 배포가 실패합니다. 내 PC에서는 `PORT`가 없어 8080이 그대로 쓰이므로 문제를 알아채기 어렵습니다.

**질문 2.** 화면 코드에서 `node.textContent = text`를 `node.innerHTML = text`로 바꾸면 겉보기에는 똑같이 동작합니다. 그런데도 왜 바꾸면 안 될까요?

> 해설: 설명에 HTML 태그가 섞여 있으면 `innerHTML`은 그것을 실제 태그로 해석합니다. 설명은 AI 초안을 사람이 검토해 저장하지만, 검토에서 놓치거나 키를 가진 누군가 악의적인 설명을 저장하면 테스터의 브라우저에서 스크립트가 실행될 수 있습니다(XSS). `textContent`는 무엇이 들어와도 글자로만 보여 주므로 검토 실수와 상관없이 안전합니다. `WebViewIntegrationTest`는 `innerHTML`이라는 글자가 파일에 없는지 검사해 이 실수를 막습니다.

**질문 3.** `koreanTextWrapsAtWordBoundaries` 테스트가 통과하면 "휴대폰에서 줄바꿈이 고쳐졌다"고 말해도 될까요?

> 해설: 아닙니다. 이 테스트는 `index.html`에 `word-break: keep-all`이라는 글자가 있는지만 확인합니다. 실제로 줄이 어떻게 바뀌는지는 브라우저가 화면을 그려야 알 수 있고, MockMvc는 화면을 그리지 않습니다. 그래서 "CSS 설정이 유지되는지는 자동 테스트로, 실제 줄바꿈은 수정 전후 휴대폰 화면 비교로 확인했다"고 나눠 말하는 것이 정확합니다.
