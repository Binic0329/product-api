# CLAUDE.md

이 파일은 이 저장소에서 작업하는 AI 코딩 에이전트(Claude Code)를 위한 작업 지침이다.
사람용 소개와 실행 방법은 README.md를 본다.

## 프로젝트 개요

- 상품을 등록·조회·수정·삭제하고, AI로 상품 설명 초안을 만드는 Spring Boot REST API다.
- 기능은 Story 단위로 나눠 개발하고, 설계 결정은 개발자가 직접 내린다. AI는 선택지와 근거를 제시하고, 결정이 필요하면 멈춰서 묻는다.

## 기술 스택 (pom.xml 기준)

- Java 21, Spring Boot 4.0.9, Maven (Maven Wrapper 사용)
- spring-boot-starter-webmvc, spring-boot-starter-validation, spring-boot-starter-data-jpa (Hibernate)
- MySQL 8.4 (mysql-connector-j, runtime)
- Flyway (spring-boot-starter-flyway, flyway-mysql)
- spring-boot-starter-actuator: `/actuator/health`만 공개 (Story 15)
- 테스트: spring-boot-starter-webmvc-test (JUnit, Mockito, MockMvc), Testcontainers MySQL (spring-boot-testcontainers, testcontainers-mysql, test 전용, Docker 필요)
- 실행 환경(선택): Docker, Docker Compose (`eclipse-temurin:21`, `mysql:8.4`)
- JSON은 Jackson 3: `JsonMapper`, `TypeReference`는 `tools.jackson.*`, 어노테이션(`@JsonInclude` 등)은 `com.fasterxml.jackson.annotation`

## 구조

`src/main/java/com/example/product_api` 아래를 기능별 패키지로 나눈다. 새 기능은 해당 기능 패키지에 두고, 여러 기능이 함께 쓰는 것만 `common`에 둔다.

| 패키지 | 들어 있는 것 |
|---|---|
| (루트) | `ProductApiApplication` (`Clock` Bean) |
| `product` | 상품 CRUD와 설명 저장: `Product`, `ProductRepository`, `ProductService`, `ProductController`, `ProductRequest`, `ProductResponse`, `ProductDescriptionRequest`, `ProductSearchCondition`, `ProductCategoryRequest`, `ProductNotFoundException` |
| `description` | AI 설명 초안 생성: `ProductDescriptionController`, `ProductDescriptionService`, `ProductDescriptionResponse` |
| `category` | 상품 카테고리 (Story 17): `Category`, `CategoryRepository`, `CategoryService`, `CategoryController`, `CategoryRequest`, `CategoryResponse` |
| `ai` | 외부 AI 호출과 호출 제한: `AiDescriptionClient`, `StubAiDescriptionClient`, `GeminiAiDescriptionClient`, `AiRateLimiter`, `AiClientException`, `AiUnavailableException`, `AiTimeoutException` |
| `common.error` | 오류 응답: `GlobalExceptionHandler`, `ApiErrorResponse`, `ErrorCode`, `BusinessException` |
| `common.security` | `ApiKeyInterceptor` |

테스트는 같은 패키지 구조를 따른다. 여러 패키지의 통합 테스트가 쓰는 `TestApiKey`, `TestcontainersConfiguration`은 테스트 루트 패키지에 있다.

클래스별 역할:

| 파일 | 역할 |
|---|---|
| `ProductController` | HTTP 요청·응답만 담당. `@Valid` 검증, 상태 코드 지정, Entity → `ProductResponse` 변환. 비즈니스 로직을 두지 않는다. 설명 저장 `PUT /products/{id}/description`도 여기 있다 |
| `ProductService` | 비즈니스 로직과 트랜잭션(`@Transactional`). 없는 상품은 `ProductNotFoundException`(→ 404). 값은 `Product.changeInfo`/`changeDescription`으로 바꾸고, `updateDescription`은 설명만 바꾼다 |
| `ProductRepository` | `JpaRepository<Product, Long>`. DB 접근만 담당 |
| `Product` | JPA Entity (`products` 테이블). id는 `@GeneratedValue(IDENTITY)`로 DB가 생성. setter 없이 `changeInfo(name, price)`(설명 유지), `changeDescription(description)`으로만 값을 바꾼다. `description`(최대 1000자, null 허용). `@DynamicUpdate`로 바뀐 컬럼만 UPDATE (설명 저장과 가격 수정이 서로 덮어쓰지 않게) |
| `ProductSearchCondition` | `GET /products` 쿼리 파라미터 DTO(`@Valid`). 검증 규칙은 여기에 둔다 |
| `ProductRequest` | POST/PUT 요청 DTO. 검증 규칙은 여기에 둔다. description은 받지 않는다 |
| `ProductResponse` | 상품 응답 record `{id, name, price, description, category}`. 상품 API는 Entity를 그대로 응답하지 않는다 |
| `ProductDescriptionRequest` | 설명 저장 요청 DTO. `@NotBlank`, `@Size(max = 1000)` |
| `GlobalExceptionHandler` | `@RestControllerAdvice`. 모든 오류를 `ApiErrorResponse` 형식으로 변환. `BusinessException`은 `ErrorCode`의 상태 코드와 메시지로 응답 |
| `ErrorCode` | 서비스·인터셉터가 쓰는 오류의 상태 코드와 응답 메시지 (401, 404, 429, 502, 503, 504). 메시지는 API 계약이다 |
| `BusinessException` | 서비스 계층 예외. `ErrorCode`를 담고, 예외 메시지(detail)는 로그용이라 응답에 넣지 않는다. 서비스는 `ResponseStatusException`을 직접 던지지 않는다 |
| `ProductNotFoundException` | `BusinessException(PRODUCT_NOT_FOUND)`. detail에 id를 남긴다 |
| `ApiErrorResponse` | 오류 응답 record `{status, message}` |
| `ProductDescriptionController` | `POST /products/{id}/generate-description`. `ProductController`와 분리해 CRUD 코드·테스트를 건드리지 않는다 |
| `ProductDescriptionService` | 상품 조회(404 재사용) → 호출 제한(429) → AI 호출 → AI 예외를 `BusinessException`(502/503/504)으로 변환, 사용량 로그. 느린 AI 호출 중 DB 연결을 잡지 않도록 `@Transactional`을 붙이지 않고 `spring.jpa.open-in-view=false`를 유지한다 |
| `AiRateLimiter` | AI 호출을 서버 전체에서 1분 단위로 제한(고정 윈도우, `synchronized`). `Clock`은 `ProductApiApplication`의 Bean (Story 13) |
| `AiDescriptionClient` | AI 호출 인터페이스. 구현체는 HTTP·SDK 예외를 `AiClientException`/`AiUnavailableException`/`AiTimeoutException`으로 바꿔 던진다 |
| `StubAiDescriptionClient` | 실제 호출 없이 고정 문구를 돌려주는 구현체 (Story 8). `ai.client`가 없거나 `stub`일 때 등록 |
| `GeminiAiDescriptionClient` | Gemini `generateContent` REST 호출 (Story 9). `ai.client=gemini`일 때만 등록. `RestClient` + JDK HttpClient 타임아웃, 키는 `x-goog-api-key` 헤더 |
| `AiClientException`, `AiUnavailableException`, `AiTimeoutException` | AI 실패(→502), 요청 한도 초과 429(→503), AI 응답 지연(→504). 뒤의 둘은 `AiClientException`을 상속하므로 Service에서 먼저 잡는다 |
| `ProductDescriptionResponse` | 설명 생성 응답 record `{productId, description}`. DB에 저장하지 않는다 |
| `ApiKeyInterceptor` | 쓰기(GET·HEAD·OPTIONS 외 모든 메서드)와 AI 호출에 `X-API-Key` 헤더를 요구하는 인터셉터 + `WebMvcConfigurer` (Story 14). 없거나 틀리면 `BusinessException(INVALID_API_KEY)` → 401 `Invalid or missing API key`. 키(`app.api-key`, 환경 변수 `API_KEY`)가 비어 있으면 서버 시작 실패(`API_KEY is not set`) |
| `static/index.html` | 테스터용 읽기 전용 화면 (Story 15). JavaScript로 기존 `GET /products`를 호출해 카드로 표시. API를 쓰는 화면이라 Thymeleaf·화면용 컨트롤러를 두지 않는다. AI 설명이 섞이므로 `textContent`만 쓰고 `innerHTML` 금지. 키·쓰기 요청을 넣지 않는다 |

- 의존성은 생성자 주입으로 받는다. 직접 `new`로 Service/Repository를 만들지 않는다.
- Controller에는 `Product` Entity가 아닌 `ProductRequest`/`ProductDescriptionRequest`를 요청 본문으로 받고, 응답은 `ProductResponse`로 돌려준다.

## 현재 API 계약 (유지 대상)

| Method | URL | 성공 | 실패 |
|---|---|---|---|
| GET | `/products` | 200 | 400 |
| GET | `/products/{id}` | 200 | 404 |
| POST | `/products` | 201 | 400, 401 |
| PUT | `/products/{id}` | 200 | 400, 401, 404 |
| DELETE | `/products/{id}` | 204 | 401, 404 |
| POST | `/products/{id}/generate-description` | 200 | 401, 404, 429, 502, 503, 504 |
| PUT | `/products/{id}/description` | 200 | 400, 401, 404 |
| PUT | `/products/{id}/category` | 200 | 400, 401, 404 |
| GET | `/categories` | 200 | - |
| POST | `/categories` | 201 | 400, 401, 409 |
| GET | `/actuator/health` | 200 `{"status":"UP"}` | 503 (DB 등 DOWN) |
| GET | `/` (`static/index.html`) | 200 | - |

API 키 (Story 14):
- POST·PUT·DELETE(= AI 호출 포함)는 `X-API-Key` 헤더가 서버의 `API_KEY`와 같아야 한다. 아니면 401 `Invalid or missing API key`. GET, `/actuator/health`는 키 없이 열려 있다
- 키 검사가 컨트롤러보다 먼저라서 없는 상품도 키가 없으면 404가 아니라 401이다. 401이면 DB·AI에 닿지 않는다
- 키 값은 코드·로그·응답·문서에 넣지 않는다. 비교는 `MessageDigest.isEqual`(상수 시간)

상품 응답 (`ProductResponse`): `{"id": 1, "name": "...", "price": 1000, "description": null, "category": null}`. 필드 순서는 id, name, price, description, category. category는 `{"id": 1, "name": "..."}` 또는 null

카테고리 (Story 17):
- 상품 → 카테고리 다대일, 한 방향(`@ManyToOne(LAZY)`), 선택 사항. 조회는 `ProductRepository`의 `@EntityGraph`로 카테고리를 함께 가져온다 (`open-in-view=false`, N+1 방지)
- `POST /categories` `{"name": "..."}`: `@NotBlank`, `@Size(max = 50)`, id 보내면 400, 중복(대소문자 무시)은 409 `Category name already exists`. 수정·삭제 API는 없다
- `PUT /products/{id}/category` `{"categoryId": 1}`: null이면 해제, 필드가 없으면 400 `categoryId must be provided`, 없는 카테고리는 404 `Category not found`
- `PUT /products/{id}`와 설명 저장은 카테고리를 유지한다
- `GET /products?categoryId=`: 없는 id면 빈 배열

목록 검색·필터·정렬 (Story 16, `GET /products`):
- 선택 쿼리 파라미터 `q`, `minPrice`, `maxPrice`, `sort`, `order`. 하나도 없으면 기존처럼 전체를 id 오름차순으로 돌려주고 응답은 배열 그대로다 (`index.html`이 의존한다). 페이징은 없다
- `q`: 이름만 부분 일치, `lower()`로 대소문자 무시, `%`·`_`·`!`는 이스케이프(`!`)해서 글자 그대로 검색, 공백만 있으면 무시, 최대 255자
- 가격: `@Min(0)`, 양 끝 포함, `minPrice` ≤ `maxPrice`. `sort`는 `id|name|price`만(허용 목록), `order`는 `asc|desc`(대소문자 무시). 정렬 기준이 id가 아니면 id 오름차순을 2차 기준으로 붙인다
- 규칙 위반은 400이고 틀린 값을 무시하지 않는다. 메시지 예: `sort must be one of: id, name, price`, `order must be asc or desc`, `maxPrice must be greater than or equal to minPrice`
- 숫자가 아닌 가격·`Integer` 범위 초과(타입 변환 실패)는 `<필드> must be a valid integer`. Spring 기본 문구에 Java 클래스명이 들어 있어서 `GlobalExceptionHandler.handleMethodArgumentNotValid`가 `isBindingFailure()`일 때 고정 문구로 바꾼다. 정수가 아닌 필드를 DTO로 받게 되면 이 문구를 함께 고친다
- 조건 조립은 `JpaSpecificationExecutor`(Specification). 새 라이브러리 없음

설명 검토·저장 (Story 10):
- AI 초안 생성(`generate-description`)은 미리보기 전용이다. DB에 저장하지 않는다
- 사람이 검토한 설명은 `PUT /products/{id}/description`으로만 저장한다. 요청 `{"description": "..."}`, 응답은 수정된 상품(`ProductResponse`)
- `description`: `@NotBlank`(`description must not be blank`), `@Size(max = 1000)`(`description must be at most 1000 characters`), DB 컬럼 varchar(1000)
- `PUT /products/{id}`(이름·가격 수정)는 저장된 설명을 유지한다
- 다시 저장하면 덮어쓴다. 설명 이력은 관리하지 않는다

설명 생성 (`/generate-description`):
- 요청 본문 없음. 응답 `{"productId": 1, "description": "..."}`, DB에 저장하지 않으므로 201이 아닌 200
- 없는 상품이면 AI를 호출하지 않고 404
- `AiClientException`(오류 상태 코드, 연결 실패, 응답 구조 이상, `finishReason`이 있는데 `STOP`이 아님), AI 응답이 `null`/빈 문자열/공백만: 502 `AI service error`
- `AiUnavailableException`(Gemini 429): 503 `AI service unavailable`
- `AiTimeoutException`: 504 `AI service timeout`
- 호출 제한 초과: 429 `AI request limit exceeded`, AI를 호출하지 않는다. Gemini의 429(→503)와 구분한다
- 제한은 서버 전체 1분 10회(`ai.rate-limit.max-requests-per-minute`, 환경 변수 `AI_RATE_LIMIT_PER_MINUTE`). 404는 세지 않고, 실패한 AI 호출은 센다. 0은 전부 차단, 음수면 시작 실패
- 사용량 로그: 호출마다 `AI usage productId= outcome= elapsedMs=`, Gemini는 `AI tokens ...` 추가. API 키·프롬프트·설명 본문은 로그에 넣지 않는다
- 그 밖의 예외는 502로 감추지 않는다 (기존 규칙대로 500)
- AI 호출 실패 시 임의의 성공 응답(대체 문구)을 만들어 반환하지 않는다
- 프롬프트 규칙(`GeminiAiDescriptionClient.SYSTEM_INSTRUCTION`): 한국어 1~3문장, 존댓말로 끝냄, 제공된 이름·가격만 사용, 없는 사양·브랜드를 지어내지 않음, 본문만 출력, 줄바꿈 없이 한 문단, 이름은 한 번만, 이름에서 알 수 있는 용도 설명, 뻔한 홍보 문구 금지 (Story 12, 현재 v4)

프롬프트 품질 측정 (Story 12):
- 채점기 `DescriptionQualityChecker`는 테스트 코드에만 있다. 측정 전용이며 실제 API 응답을 거부하지 않는다 (계약 변경 없음)
- 실제 응답 기록은 `src/test/resources/eval/prompt-vN.json`. 사용자가 Gemini 모드 서버를 띄우고 `scripts/collect-descriptions.ps1 -Output "..."`로 만든다. AI는 실제 Gemini를 호출하지 않는다
- 프롬프트를 바꾸면 새 버전 기록(`prompt-v5.json` 등)을 받고, `DescriptionQualityEvaluationTest`의 "현재 프롬프트" 테스트를 새 파일로 옮긴다. 이전 기록은 점수만 출력한다
- 현재 프롬프트는 샘플 8개 중 실패 1건까지 허용한다 (응답이 매번 달라짐). 결과에 맞춰 채점 기준(20자, 300자 등)을 낮추지 않는다. 기준을 바꿔야 하면 이유를 설명하고 사용자 결정을 받는다

요청 본문 검증 (`ProductRequest`):
- `id`: 보내면 400 (`id must not be provided`). id는 DB가 정하고, PUT은 URL의 id만 사용한다
- `name`: `@NotBlank`, `@Size(max = 255)` (DB 컬럼 varchar(255))
- `price`: `Integer` + `@NotNull`, `@Min(0)` (누락을 0으로 받지 않기 위해 Integer 사용)

오류 응답 형식은 항상 `{"status": 400, "message": "..."}` 이다.
- `@Valid` 실패: 필드 메시지를 정렬해 `", "`로 연결
- JSON 파싱 실패: `Malformed JSON request or missing required field`
- `BusinessException`: `ErrorCode`의 메시지 사용 (예: `Product not found`)
- 그 밖의 Spring 예외(405, 415 등)와 `ResponseStatusException`: 지정한 reason 또는 표준 문구
- 예상하지 못한 예외: 500 `Internal server error`, 상세 원인은 서버 로그에만 남긴다
- 응답에 stack trace, 예외 클래스명, 내부 메시지를 넣지 않는다

명시적인 요청 없이 위 상태 코드, 오류 메시지, 응답 형식을 바꾸지 않는다.

## 설정과 실행

- `src/main/resources/application.properties`: MySQL `localhost:3306/product_api`, 계정은 환경 변수 `DB_USERNAME`, `DB_PASSWORD`, `ddl-auto=validate`, `spring.jpa.open-in-view=false`(켜면 AI 대기 중 DB 연결을 점유한다. 테스트 설정도 같은 값)
- 프로필별 설정 파일은 없다
- 포트: `server.port=${PORT:8080}` (배포 플랫폼이 `PORT`를 넣음)
- Actuator (Story 15): `exposure.include=health`, `show-details=never`, `discovery.enabled=false`. health 외 엔드포인트(env, beans 등)를 열지 않는다. 테스트 설정에도 같은 값을 둔다
- `src/test/resources/application.properties`: 테스트 DB는 `TestcontainersConfiguration`이 띄우는 MySQL 컨테이너(`mysql:8.4`, 실행 전체에서 1개)이고, 접속 정보는 `@ServiceConnection`이 넣는다. `ddl-auto=validate`, 테이블은 Flyway가 만든다. 이 파일을 삭제하거나 `spring.datasource.*`(특히 로컬 MySQL 주소)를 적지 않는다. 테스트가 실제 MySQL에 연결되면 `deleteAll()`로 실제 데이터를 지울 수 있다
- `@SpringBootTest` 통합 테스트는 반드시 `@Import(TestcontainersConfiguration.class)`를 붙인다. Docker가 꺼져 있으면 `Could not find a valid Docker environment`로 실패할 뿐 로컬 MySQL에는 접속하지 않는다
- API 키 (Story 14): `app.api-key=${API_KEY:}`. 비어 있으면 서버가 시작되지 않는다. 테스트 설정은 더미 `app.api-key=test-app-key`이고, 통합 테스트는 `TestApiKey.defaultRequest()`로 모든 요청에 헤더를 붙인다 (`ApiKeyProtectionIntegrationTest`만 헤더 없이 검증). `spring-boot:run`·확인용 서버·Compose·`scripts/collect-descriptions.ps1`에는 `API_KEY` 환경 변수가 필요하다. AI는 키 값을 만들어 설정하거나 출력하지 않는다
- AI 설정 (`application.properties`): `ai.client=${AI_CLIENT:stub}`, `ai.gemini.*`(base-url, model, connect-timeout, read-timeout), `ai.gemini.api-key=${GEMINI_API_KEY:}`
  - 테스트 설정은 호출 제한을 1000으로 둔다 (카운터를 테스트끼리 공유). 제한 테스트만 낮춰서 실행
  - 기본값은 Stub. Gemini 모드인데 키가 비어 있으면 서버 시작 시 `GEMINI_API_KEY is not set`으로 실패한다
  - 테스트 설정 파일에는 `ai.client`가 없어서 테스트는 기본적으로 Stub 모드다. Gemini 테스트는 `FakeGeminiServer`(localhost)를 쓰고 실제 Google 서버를 호출하지 않는다
  - 실제 Gemini 호출 확인은 사용자가 환경 변수를 직접 설정해 수동으로 한다. AI는 키 값을 요청·출력하지 않는다

Docker (Story 11):
- `Dockerfile`(멀티 스테이지, `-DskipTests`, non-root `app` 사용자), `compose.yaml`(`db` = `mysql:8.4` + 볼륨 `db-data` + healthcheck, `app`은 `SPRING_DATASOURCE_URL`로 `db`에 접속), `.dockerignore`
- 계정은 `.env`(Git 제외)로 받는다. 커밋하는 것은 값이 빈 `.env.example`뿐이다. `.env`를 읽거나 만들지 않는다
- MySQL 포트는 호스트에 열지 않는다 (사용자의 로컬 MySQL이 3306 사용). 앱 호스트 포트는 `APP_PORT`(기본 8080)
- 확인용 실행은 사용자의 스택과 겹치지 않게 `docker compose -p product-api-verify`, `APP_PORT=18080`, 그 명령 안에서만 쓰는 임시 계정으로 하고, 끝나면 `down -v`로 확인용 볼륨까지 지운다. 사용자 프로젝트(`product-api`)의 볼륨은 `down -v` 하지 않는다 (데이터 삭제 = 위험한 작업)
- Compose는 `.env`보다 터미널 환경 변수를 우선한다. 이 PC에는 `spring-boot:run`용 `DB_USERNAME`·`DB_PASSWORD`가 있으므로, `.env` 값을 쓰려면 그 창에서만 `Remove-Item Env:DB_USERNAME, Env:DB_PASSWORD`
- MySQL 계정은 볼륨이 비어 있을 때 한 번만 만들어진다. 같은 볼륨으로 다른 비밀번호를 넘기면 앱이 접속에 실패한다

DB 스키마 (Flyway, Story 10):
- 테이블 구조는 `src/main/resources/db/migration`의 SQL 파일로만 바꾼다. `V1__create_products_table.sql`(기존 테이블), `V2__add_product_description.sql`(description 추가), `V3__add_category.sql`(categories, category_id 추가)
- **이미 적용된 마이그레이션 파일은 수정하지 않는다.** 변경은 새 버전 파일(`V3__...`)로 추가한다. Entity와 마이그레이션은 같은 작업에서 함께 고친다
- `ddl-auto`를 `update`/`create`/`create-drop`으로 되돌리지 않는다 (Flyway와 충돌)
- `spring.flyway.baseline-on-migrate=false`가 기본값이다. 기록 테이블 없는 기존 MySQL을 전환할 때만 사용자가 백업 후 `SPRING_FLYWAY_BASELINE_ON_MIGRATE=true`로 한 번 실행한다 (README "기존 DB를 Flyway로 전환")
- 실제 MySQL에 마이그레이션을 적용하는 것은 "위험한 작업"이다. AI가 실행하지 않고, 사용자가 백업과 승인 후 직접 한다

명령어 (Windows PowerShell 기준):
- 서버 실행: `.\mvnw.cmd spring-boot:run`
- Docker로 실행: `docker compose up --build -d` / 종료 `docker compose down`
- 전체 테스트: `.\mvnw.cmd test`
- 테스트 하나만: `.\mvnw.cmd test "-Dtest=ProductServiceTest"`
- Claude Code 입력란의 `!` 명령은 PowerShell이 아니라 Git Bash로 실행된다. 사용자에게 `!`로 PowerShell 스크립트를 안내할 때는 `! pwsh -File scripts/...` 형식으로 쓴다
- 실행·실패 개수는 `target/surefire-reports/TEST-*.xml`의 `tests`/`failures`/`errors`/`skipped`를 합산해 확인한다 (`-q` 실행 시 요약이 출력되지 않음)
- 출력의 stack trace는 오류 처리 테스트가 의도적으로 남기는 로그다. 성공·실패 판단은 위 XML 합산으로만 한다
- 확인용 서버를 띄울 때는 사용자의 서버와 겹치지 않도록 다른 포트를 쓰고, 확인 후 반드시 종료한다: `.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--server.port=18080"`
- 실제 MySQL을 건드리지 않는 확인용 서버는 위 Docker 항목의 확인용 실행(`docker compose -p product-api-verify`, `APP_PORT=18080`, 그 명령 안에서만 쓰는 임시 계정과 `API_KEY`, 끝나면 `down -v`)으로 띄운다. H2 확인용 서버는 H2 의존성을 뺐으므로 쓰지 않는다
  - 이 스택은 운영 설정을 읽으므로 AI 호출 제한은 기본 10이다. 요청 헤더 `X-API-Key`에는 임시로 넘긴 `API_KEY`와 같은 값을 쓴다
- 확인용 서버 종료: `Get-NetTCPConnection -LocalPort 18080 -State Listen | ForEach-Object { Stop-Process -Id $_.OwningProcess }`

CI (GitHub Actions):
- 설정 파일: `.github/workflows/ci.yml`. `main` push와 `main` 대상 PR에서 Java 21로 `./mvnw -B test` 실행
- 통합 테스트는 Testcontainers가 러너의 Docker로 MySQL 컨테이너를 띄워 실행한다. CI에 MySQL 서비스, DB 계정 환경 변수, `secrets`를 추가하지 않는다
- 권한은 `contents: read`만 둔다. 늘려야 하면 먼저 이유를 설명하고 확인을 받는다
- `mvnw`는 Git에 실행 권한(`100755`)으로 기록되어 있다. 이 권한이 빠지면 CI가 실패한다

## 테스트

테스트 클래스별 역할:

| 테스트 | 방식 |
|---|---|
| `ProductServiceTest` | Mockito로 가짜 `ProductRepository` 주입, 비즈니스 규칙 검증 |
| `ProductControllerTest` | MockMvc standaloneSetup + 가짜 `ProductService`. 상태 코드, 검증, 잘못된 요청이 Service에 닿지 않는지(`verifyNoInteractions`), 검색 파라미터 전달·기본값·잘못된 검색 조건 400 |
| `GlobalExceptionHandlerTest` | 오류 응답 형식, 모든 `ErrorCode`의 상태 코드·메시지, detail·500 시 내부 정보 비노출, 쿼리 파라미터 타입 변환 실패 고정 메시지 (테스트 전용 `FailingController` 사용) |
| `ProductTest` | `changeInfo`가 설명을 유지하는지, `changeDescription`이 이름·가격을 유지하는지 |
| `ProductApiIntegrationTest` | `@SpringBootTest` + MySQL 컨테이너. Controller부터 DB까지 실제 저장·수정·삭제 확인. 설명 저장이 다른 트랜잭션의 가격 수정을 되돌리지 않는지 확인 |
| `ProductSearchIntegrationTest` | `@SpringBootTest` + MySQL 컨테이너. 이름 검색(대소문자, `%`·`_`), 가격 양 끝 포함, 정렬 방향, 같은 값의 id 순서, 조건 조합 |
| `ProductApiApplicationTests` | 컨텍스트 로딩 |
| `StubAiDescriptionClientTest` | Stub 문구, `Locale.KOREA` 천 단위 쉼표, 0원·255자 경계값 |
| `ProductDescriptionServiceTest` | Mockito로 가짜 `ProductService`·`AiDescriptionClient` 주입. 404 시 AI 미호출, 429, 502/503/504 변환, 빈 응답 502, 사용량 로그 |
| `ProductDescriptionControllerTest` | MockMvc standaloneSetup. 상태 코드와 오류 형식, AI 내부 메시지 비노출 |
| `ProductDescriptionIntegrationTest` | `@SpringBootTest` + MySQL 컨테이너 + 실제 Stub. 응답 확인 후 Repository로 DB가 바뀌지 않았는지 확인 |
| `GeminiAiDescriptionClientTest` | `FakeGeminiServer`(JDK `HttpServer`, localhost)에 실제 HTTP 요청. 요청 형식, 파싱, 상태 코드별 예외, 타임아웃, 연결 실패, 잘린 응답 |
| `AiRateLimiterTest` | 가짜 `Clock`. 한도 경계(10/11회), 분이 바뀌면 초기화, 동시 호출 |
| `AiRateLimitIntegrationTest` | `@SpringBootTest` + MySQL 컨테이너 + 고정 `Clock`, 한도 2. 3번째 429 |
| `AiClientSelectionTest` | `ApplicationContextRunner`. `ai.client` 값에 따라 구현체가 하나만 등록되는지, 키 없으면 시작 실패 |
| `GeminiDescriptionIntegrationTest` | `@SpringBootTest` + MySQL 컨테이너 + `ai.client=gemini` + `FakeGeminiServer`. 전체 흐름과 오류별 상태 코드 |
| `DescriptionReviewFlowIntegrationTest` | `@SpringBootTest` + MySQL 컨테이너. 등록 → 초안 생성(저장 안 됨) → 설명 저장 → 조회, 수정 시 설명 유지, 1000/1001자. Repository로 DB 확인 |
| `FlywayMigrationTest` | `@SpringBootTest` + MySQL 컨테이너. V1~V3 적용 여부, `description` 컬럼 길이와 NULL 허용 |
| `CategoryIntegrationTest` | `@SpringBootTest` + MySQL 컨테이너. 카테고리 등록·조회, 50/51자, 중복 409, 지정·해제·유지, 필터, 401 |
| `ApiKeyProtectionIntegrationTest` | `@SpringBootTest` + MySQL 컨테이너, 기본 헤더 없는 MockMvc. 키 없음/틀림(앞부분 일치, 길이 다름, 대소문자, 빈 값) 401과 DB 불변, 올바른 키 201, GET 개방, 없는 상품도 키 없으면 401 |
| `ApiKeyStartupTest` | `ApplicationContextRunner`. `API_KEY`가 없거나 공백이면 시작 실패 |
| `HealthCheckIntegrationTest` | `@SpringBootTest` + MySQL 컨테이너, 헤더 없는 MockMvc. health 200·상세 비노출, `/actuator`·env·beans 등 404 |
| `WebViewIntegrationTest` | `@SpringBootTest` + MySQL 컨테이너, 헤더 없는 MockMvc. `/` → index.html, `fetch('/products')` 사용, `innerHTML`·`X-API-Key`·쓰기 요청 없음, `word-break: keep-all`(테스터 피드백: 단어 중간 줄바꿈) |
| `DescriptionQualityCheckerTest` | 채점기 규칙별 정상·위반·경계값 (3/4문장, 이름 뺀 300/301자, 내용 한글 19/20자, 가격 표기, 존댓말) |
| `DescriptionQualityEvaluationTest` | `eval/prompt-v*.json` 기록 채점. 이전 버전은 점수만 출력, 현재 버전(v4)은 실패 1건 이하 |

규칙:
- 테스트 개수는 이 문서에 고정하지 않는다. 작업 전 `.\mvnw.cmd test`로 현재 결과(실행 개수, 실패 개수)를 기준으로 확인한다.
- 코드를 바꾸면 관련 테스트를 실행하고, 마지막에 전체 테스트를 실행해 결과를 그대로 보고한다. 작업 전 기준과 비교해 늘거나 줄어든 테스트와 그 이유를 함께 적는다.
- 기능 추가·수정 시 정상, 예외, 경계값(예: 255자 허용 / 256자 거부)을 모두 테스트한다.
- 버그를 고칠 때는 먼저 실패하는 테스트로 재현한 뒤 수정한다.
- 테스트에서 사용자의 실제 MySQL(로컬·배포)이나 외부 서비스를 호출하지 않는다. DB가 필요한 테스트는 Testcontainers MySQL 컨테이너를, 나머지는 Mockito를 사용한다. H2로 되돌리지 않는다.
- 로컬에서 전체 테스트를 돌리려면 Docker Desktop이 켜져 있어야 한다. 단위 테스트만 돌릴 때(`-Dtest=ProductServiceTest` 등)는 필요 없다.
- DB 반영 여부는 응답만으로 판단하지 않는다. 통합 테스트에서 Repository로 다시 조회해 확인한다.
- 테스트를 통과시키기 위해 기존 테스트의 기대값을 임의로 바꾸지 않는다. API 계약이 바뀌는 경우에만 바꾸고, 그 사실을 보고한다.

## 문서 갱신

API 동작(엔드포인트, 상태 코드, 요청 규칙, 오류 메시지)이 바뀌면 같은 작업 안에서 함께 고친다.
- `api.http`: 정상 요청과 오류 확인 요청. 기존 MySQL 데이터를 지우는 요청을 넣지 않는다 (삭제 요청은 같은 파일에서 새로 만든 상품만 대상으로)
- `README.md`: API 표, 요청 규칙, 테스트 개수 등. 숫자가 여러 곳에 있으니 모두 확인한다

## 민감 정보

- 비밀번호, API 키, 토큰을 코드, 설정 파일, 테스트, 문서, 커밋에 넣지 않는다. 환경 변수(`${...}`)로만 참조한다.
- 환경 변수 값을 출력하거나 로그에 남기지 않는다. 확인이 필요하면 설정 여부(true/false)만 확인한다.
- 사용자에게 비밀번호나 키를 채팅으로 요청하지 않는다. 설정 방법만 안내한다.
- 저장소는 Public이다. 커밋 전 `git status`로 의도하지 않은 파일이 없는지 확인한다.

## Git 규칙

- `main`에서 직접 작업하지 않는다. 작업 전 현재 브랜치를 확인하고, `main`이면 멈추고 알린다.
- 브랜치 이름: `종류/story-번호-설명` 또는 `종류/설명` (소문자, 하이픈). 종류: `feat`, `fix`, `chore`, `docs`, `refactor`, `test`
- 커밋 제목: Conventional Commit 형식 `종류: 한국어 요약` (예: `feat: POST 201 응답, 상품명 길이 검증 추가`)
- 커밋 본문: 자연스러운 한국어("~함", "~예정"), 핵심 변경을 목록으로. 교과서 같은 문체는 피한다
- `Co-Authored-By` 문구를 추가하지 않는다
- 커밋, push, PR 생성은 사용자가 요청했을 때만 한다
- 병합은 사용자가 직접 한다. AI는 `gh pr merge`나 자동 병합 설정을 하지 않는다
- 새 브랜치는 `git fetch origin` 후 `origin/main`에서 만든다 (GitHub에서 병합하면 로컬 `main`은 뒤처져 있다)
- 이미 push한 커밋을 amend, rebase, force push로 고치지 않는다. 추가 커밋이나 별도 PR로 수정한다

## 위험한 작업 (실행 전 사용자 승인 필수)

아래 작업은 되돌리기 어렵다. 실행하기 전에 무엇을, 왜, 어떤 영향이 있는지 설명하고 사용자의 명시적인 승인을 받는다. 다른 작업의 승인을 이 작업의 승인으로 간주하지 않는다.

- 실제 MySQL 데이터 삭제: `DELETE`, `TRUNCATE`, 실제 DB에 연결된 상태의 `deleteAll()` 등
- 스키마 초기화·삭제·변경: `DROP`, MySQL 대상 `ddl-auto`를 `create`/`create-drop`으로 바꾸는 것, 테이블·컬럼 구조를 직접 바꾸는 SQL
- 강제 push(`git push --force` 등)와 기록 변경: push된 커밋의 amend, rebase, `git reset --hard`
- 대량 파일 삭제, 폴더 삭제, 원격 브랜치 삭제
- Windows 환경 변수, 전역 Git 설정 등 프로젝트 밖의 설정 변경

## 작업 방식

- 요청 범위 밖의 파일은 수정하지 않는다. 필요해 보이면 먼저 이유를 설명하고 확인을 받는다.
- 요청하지 않은 대규모 리팩터링, 새 라이브러리 도입, 구조 변경을 하지 않는다.
- 구현 중 기존 코드와 충돌하거나 동작이 바뀌는 문제를 발견하면, 임의로 우회하지 말고 멈춰서 원인과 선택지를 보고한다.
- 큰 작업은 작은 단계로 나누고, 단계마다 결과를 확인한다.
- 실제 MySQL의 기존 데이터를 삭제하지 않는다. 꼭 필요하면 위 "위험한 작업" 절차에 따라 승인을 받는다. 확인용 데이터를 만들었다면 보고한다.
- 설명은 결론부터 짧고 쉽게 쓰고, 실제 파일명과 코드를 근거로 든다. 추측은 추측이라고 밝힌다.

## 작업 완료 보고

작업이 끝나면 다음을 보고한다.
1. 변경한 파일과 변경 이유
2. 핵심 코드
3. 테스트 결과 (실행한 명령, 전체 실행 결과의 통과/실패 개수, 작업 전 기준과 비교)
4. 사용자가 직접 확인할 수 있는 방법 (api.http 요청 등)
5. 남은 위험 요소와 다음에 할 일

## 개발 보고서

- 설계 결정 기록(ADR)은 `docs/adr/`에 둔다 (현재 `0001-separate-ai-draft-and-save.md`)
- Story 보고서(코드 리뷰·학습 보고서, 읽기용 PDF)를 쓸 때는 `.claude/skills/story-report/SKILL.md` 양식을 따른다
- Story를 완료하면 작성한다. `fix`, `docs`, `chore` 작업과 지난 Story는 사용자가 요청할 때 작성한다
- PDF는 저장소에 넣지 않고 대화창으로만 전달한다
