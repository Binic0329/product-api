# Product API

상품을 등록·조회·수정·삭제하는 Spring Boot 기반 REST API입니다.
MySQL에 데이터를 저장하고, 입력값 검증과 일관된 오류 응답, 계층별 자동화 테스트를 갖추고 있습니다.

AI 코딩 에이전트(Claude Code)를 개발 전 과정에 적극 활용한 프로젝트입니다.
AI에게 코드를 맡기되, **요구사항 정의와 설계 결정은 직접 내리고, 결과는 테스트와 실제 DB로 검증**하는 방식으로 개발했습니다.

## AI 활용 개발 방식

### 1. Story 단위로 요구사항을 정의해 지시

기능을 작은 Story로 나누고, 매번 **목표 · 제약 조건 · 완료 기준 · 보고 형식**을 명시해 AI에게 전달했습니다.

> 예: "POST 요청에 id가 포함되면 400 반환 / 기존 GET·DELETE 동작 유지 /
> Entity·Service는 아직 수정하지 말 것 / 변경 파일과 테스트 결과를 보고할 것"

### 2. 설계 결정은 개발자가 직접

AI가 선택지와 장단점을 제시하면, 검토한 뒤 최종 결정은 직접 내렸습니다.
AI의 추천을 따르지 않은 경우도, 검토 후 채택한 경우도 있습니다.

| 결정 사항 | 선택지 | AI 추천 | 최종 결정 |
|---|---|---|---|
| POST 본문에 id가 포함된 경우 | 무시하고 저장 / 400으로 거절 | 무시하고 저장 | **400으로 거절** — 클라이언트가 보낸 id를 조용히 무시하면 그 번호로 저장됐다고 오해할 수 있어, 잘못된 요청임을 명확히 알리기 위해 |
| 테스트에 개발용 프로필이 적용되는 문제 | A: 개발 서버 실행 시에만 적용 / B: 테스트에서 별도 프로필 강제 | A | **검토 후 A 채택** — 증상만 막는 대신 원인(전역 환경 변수)을 제거 |
| Entity 전환 범위 | 1: 임시 호환 코드 추가 / 2: 관련 계층 일괄 전환 | 1 | **2 선택, 단 내부 5단계로 나눠 진행** — 곧 삭제될 임시 코드를 피하면서, 변경이 커지는 위험은 단계 분할로 관리 |

### 3. 변경 범위 통제

"이번 단계에서는 이 파일만 수정", "기존 데이터 삭제 금지"처럼 범위를 제한하고,
AI가 구현 중 문제를 발견하면 **임의로 수정하지 않고 먼저 보고**하도록 했습니다.

> 실제 사례: id 타입을 `int`에서 `Long`으로 바꾸는 단계에서, AI가 기존 코드의
> `Long == Long` 비교가 값이 아닌 객체를 비교해 **큰 id에서만 조용히 실패하는 버그**가 될 수 있음을 발견하고
> 구현을 멈춰 보고했습니다. 이를 검토한 뒤 전환 계획을 다시 정했습니다.

### 4. 테스트 통과에서 끝내지 않는 검증

AI가 "완료"라고 보고해도 아래 단계로 직접 확인했습니다.

1. 자동화 테스트 실행 (현재 182개)
2. 실제 서버를 띄워 API 요청으로 상태 코드 확인
3. MySQL에 직접 접속해 `SELECT`로 저장 결과 확인
4. 서버 재시작 후에도 데이터가 유지되는지 확인

### 5. 민감 정보는 AI에게 공유하지 않음

DB 비밀번호는 AI에게 알려 주지 않고 환경 변수로 직접 설정했으며,
AI는 값이 아닌 **설정 여부만** 확인하도록 했습니다.

### 6. AI가 작성한 코드를 직접 설명할 수 있도록 학습

각 Story 이후 핵심 개념(계층 구조, Entity와 DTO, 트랜잭션과 변경 감지, 테스트 환경 분리 등)을
복습 문제로 점검하며, 코드의 동작 원리와 설계 이유를 설명할 수 있도록 정리했습니다.

## 기술 스택

| 구분 | 기술 |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 4.0.9 (Spring Web MVC, Validation) |
| Database | MySQL 8.4 |
| ORM | Spring Data JPA, Hibernate |
| DB Migration | Flyway (`src/main/resources/db/migration`) |
| Test | JUnit, Mockito, MockMvc, H2 (테스트 전용 메모리 DB) |
| Build | Maven (Maven Wrapper 포함) |
| CI | GitHub Actions (PR·push 시 전체 테스트 자동 실행) |
| Container | Docker, Docker Compose (앱 + MySQL) |
| AI API | Google Gemini API (`gemini-3.5-flash-lite`, `generateContent` REST, Spring `RestClient`) |
| Monitoring | Spring Boot Actuator (`/actuator/health`만 공개) |
| AI Tool | Claude Code |

## API

| Method | URL | 설명 | 성공 | 실패 |
|---|---|---|---|---|
| GET | `/products` | 전체 상품 조회 | 200 | - |
| GET | `/products/{id}` | 상품 단건 조회 | 200 | 404 |
| POST | `/products` | 상품 등록 | 201 | 400, 401 |
| PUT | `/products/{id}` | 상품 수정 | 200 | 400, 401, 404 |
| DELETE | `/products/{id}` | 상품 삭제 | 204 | 401, 404 |
| POST | `/products/{id}/generate-description` | AI 상품 설명 초안 생성 (저장 안 함) | 200 | 401, 404, 429, 502, 503, 504 |
| PUT | `/products/{id}/description` | 검토한 상품 설명 저장 | 200 | 400, 401, 404 |
| GET | `/actuator/health` | 서버·DB 상태 확인 (배포 플랫폼용) | 200 `{"status":"UP"}` | 503 `{"status":"DOWN"}` |
| GET | `/` | 상품 목록 조회 화면 (읽기 전용, `GET /products` 사용) | 200 | - |

**API 키 (Story 14)**: 쓰기 요청(POST·PUT·DELETE)과 AI 호출에는 `X-API-Key` 헤더가 필요합니다. 값은 서버의 환경 변수 `API_KEY`와 같아야 하며, 없거나 틀리면 401 `Invalid or missing API key`입니다. 조회(GET), `/hello`, `/actuator/health`, 조회 화면(`/`)은 키 없이 쓸 수 있습니다. 키 검사가 먼저라서 없는 상품이어도 키가 없으면 404가 아니라 401입니다.

**AI 설명 검토·저장 흐름 (Story 10)**

AI가 만든 문장을 그대로 상품 정보로 쓰지 않고, 사람이 확인·수정한 뒤 저장합니다.

```
① POST /products                           상품 등록 (description = null)
② POST /products/{id}/generate-description AI 초안 생성 → 응답만, DB 저장 안 함
③ 사람이 초안을 확인하고 필요하면 수정        (api.http 등 API 클라이언트에서)
④ PUT  /products/{id}/description          검토한 설명 저장
⑤ GET  /products/{id}                      저장된 설명과 함께 조회
```

**상품 응답 형식** (모든 상품 API 공통, `ProductResponse`)

```json
{
  "id": 1,
  "name": "Wireless Mouse",
  "price": 25000,
  "description": "가볍게 쓰기 좋은 무선 마우스입니다."
}
```

설명을 저장하지 않은 상품은 `"description": null`입니다.

**요청 본문 (POST, PUT)**

```json
{
  "name": "Monitor",
  "price": 200000
}
```

- `id`는 DB가 자동으로 생성합니다. 요청 본문에 `id`가 포함되면 400을 반환합니다.
- `name`: 필수, 공백만 있는 값 불가, 최대 255자
- `price`: 필수, 0 이상
- 상품 등록·수정으로는 설명을 바꿀 수 없습니다. 이름·가격을 수정해도 저장된 설명은 유지됩니다.

**설명 저장 (`PUT /products/{id}/description`)**

```json
{
  "description": "가볍게 쓰기 좋은 무선 마우스입니다."
}
```

- `description`: 필수, 공백만 있는 값 불가, 최대 1000자 (DB 컬럼 `VARCHAR(1000)`)
- 다시 저장하면 이전 설명을 덮어씁니다 (이력은 남기지 않음)

**AI 상품 설명 초안 생성 (`POST /products/{id}/generate-description`)**

상품 이름과 가격만으로 한국어 설명(1~3문장)을 생성합니다.
요청 본문은 없으며, 생성한 설명은 응답으로만 돌려주고 DB에는 저장하지 않습니다.

```json
{
  "productId": 1,
  "description": "가볍게 들고 다니며 쓰기 좋은 무선 마우스로, 25,000원에 만나볼 수 있습니다."
}
```

AI 구현체는 설정(`AI_CLIENT` 환경 변수)으로 고릅니다. 기본값은 Stub입니다.

| 모드 | 구현체 | 동작 |
|---|---|---|
| `stub` (기본값) | `StubAiDescriptionClient` | 실제 호출 없이 고정 문구 반환 (`Keyboard은(는) 50,000원에 판매되는 상품입니다.`) |
| `gemini` | `GeminiAiDescriptionClient` | Google Gemini API(`gemini-3.5-flash-lite`)를 실제로 호출 |

| 상황 | 상태 코드 | message |
|---|---|---|
| 없는 상품 (AI 호출 안 함) | 404 | `Product not found` |
| AI 오류 응답(인증 실패, 5xx 등), 연결 실패, 빈 응답, 잘못된 응답 구조, 끝까지 생성되지 않은 응답(`finishReason`이 `STOP`이 아님) | 502 | `AI service error` |
| 우리 서버의 호출 제한 초과 (AI 호출 안 함) | 429 | `AI request limit exceeded` |
| AI 요청 한도 초과 (Gemini 429) | 503 | `AI service unavailable` |
| AI 응답 지연 (타임아웃) | 504 | `AI service timeout` |

**프롬프트 규칙**: 제공된 상품 이름·가격만 사용하고, 제공되지 않은 성능·규격·기능·브랜드는 지어내지 않도록 지시합니다.
Story 12에서 실제 응답을 측정해 규칙을 보강했습니다: 존댓말로 끝내기, 줄바꿈 없이 한 문단, 상품 이름은 한 번만, 이름에서 알 수 있는 용도 설명, 뻔한 홍보 문구 금지 (아래 "AI 설명 품질 측정").
규칙은 Gemini의 system instruction으로, 상품 정보는 사용자 메시지로 나눠 보냅니다.

AI 호출부는 `AiDescriptionClient` 인터페이스로 분리되어 있어(Story 8), Story 9에서는 기존 코드를 거의 바꾸지 않고 Gemini 구현체만 추가했습니다.

**호출 제한과 사용량 기록 (Story 13)**

- 설명 생성은 서버 전체에서 **1분에 10회**까지 허용합니다. 넘으면 AI를 호출하지 않고 429를 응답합니다. Stub 모드에도 적용됩니다.
- 환경 변수 `AI_RATE_LIMIT_PER_MINUTE`로 바꿀 수 있습니다 (Docker Compose는 `.env`에 적어도 됩니다). 0은 전부 차단하고, 음수면 서버가 시작되지 않습니다.
- 없는 상품(404) 요청은 세지 않고, AI 호출이 실패해도 1회로 셉니다.
- 고정 윈도우 방식이라 분이 바뀌는 경계에서는 짧은 시간에 최대 20회가 통과할 수 있습니다. 횟수는 서버 메모리에 있어 재시작하면 0부터 셉니다.
- AI를 호출할 때마다 서버 로그에 결과(`success`, `timeout`, `unavailable`, `error`)와 걸린 시간을 남기고, Gemini 모드에서는 토큰 수도 남깁니다. API 키와 설명 본문은 남기지 않습니다.

```
AI tokens model=gemini-3.5-flash-lite prompt=120 candidates=35 thoughts=0 total=155
AI usage productId=1 outcome=success elapsedMs=842
```

**오류 응답 형식**

모든 오류는 같은 형식으로 응답하며, stack trace 등 내부 구현 정보는 노출하지 않습니다.

```json
{
  "status": 400,
  "message": "name must not be blank"
}
```

## 프로젝트 구조

```
src/main/java/com/example/product_api
├── ProductController.java      # HTTP 요청 처리, 입력값 검증(@Valid)
├── ProductService.java         # 비즈니스 로직, 트랜잭션
├── ProductRepository.java      # DB 접근 (Spring Data JPA)
├── Product.java                # Entity (products 테이블)
├── ProductRequest.java         # 요청 DTO + 검증 규칙
├── ProductResponse.java        # 상품 응답 DTO (id, name, price, description)
├── ProductDescriptionRequest.java    # 설명 저장 요청 DTO + 검증 규칙
├── GlobalExceptionHandler.java # 전역 예외 처리
├── ApiErrorResponse.java       # 오류 응답 형식
├── ApiKeyInterceptor.java      # 쓰기·AI 호출의 X-API-Key 검사 (Story 14)
├── HelloController.java        # GET /hello 학습용 엔드포인트 (상품 API와 무관)
├── ProductDescriptionController.java # AI 상품 설명 생성 API
├── ProductDescriptionService.java    # 상품 조회 → 호출 제한 → AI 호출 → 오류 변환, 사용량 로그
├── AiRateLimiter.java                # 1분 단위 AI 호출 제한 (Story 13)
├── ProductDescriptionResponse.java   # 설명 생성 응답 DTO
├── AiDescriptionClient.java          # AI 호출 인터페이스
├── StubAiDescriptionClient.java      # 실제 호출 없는 Stub 구현 (Story 8, 기본값)
├── GeminiAiDescriptionClient.java    # Google Gemini API 구현 (Story 9)
└── AiClientException.java, AiUnavailableException.java, AiTimeoutException.java # AI 실패 / 한도 초과 / 응답 지연

src/main/resources/static
└── index.html    # 테스터용 읽기 전용 상품 목록 화면 (JavaScript로 GET /products 호출, Story 15)

src/main/resources/db/migration
├── V1__create_products_table.sql      # 기존 products 테이블 (id, name, price)
└── V2__add_product_description.sql    # description VARCHAR(1000) NULL 추가 (Story 10)

(프로젝트 루트, Story 11)
├── Dockerfile      # 멀티 스테이지 빌드 (JDK로 jar 빌드 → JRE로 실행)
├── compose.yaml    # 앱 + MySQL 함께 실행
├── .env.example    # Compose용 환경 변수 양식 (실제 값은 .env, Git 제외)
└── .dockerignore   # 이미지 빌드에서 제외할 파일

(Story 12)
├── scripts/collect-descriptions.ps1   # 샘플 상품 8개의 실제 AI 설명을 받아 JSON으로 저장
└── src/test/resources/eval/           # 프롬프트 버전별 실제 Gemini 응답 기록 (prompt-v1~v4.json)
```

요청 흐름: `Controller → Service → Repository → MySQL`

설명 생성 흐름: `ProductDescriptionController → ProductDescriptionService → (ProductService로 상품 조회) → AiRateLimiter → AiDescriptionClient`

## 실행 방법

### 1. MySQL 준비

데이터베이스와 애플리케이션 전용 계정을 만듭니다.
root 계정은 사용하지 않고, 전용 계정에는 `product_api` DB에 필요한 권한만 부여합니다.

```sql
CREATE DATABASE product_api;
CREATE USER 'product_user'@'localhost' IDENTIFIED BY '<비밀번호>';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, INDEX, ALTER
    ON product_api.* TO 'product_user'@'localhost';
```

### 2. 환경 변수 설정

DB 계정 정보는 소스 코드에 저장하지 않고 환경 변수로 전달합니다.

| 이름 | 설명 |
|---|---|
| `DB_USERNAME` | MySQL 사용자 (예: `product_user`) |
| `DB_PASSWORD` | MySQL 비밀번호 |
| `API_KEY` | 쓰기 요청과 AI 호출에 요구하는 키 (요청의 `X-API-Key` 헤더와 같아야 함). 비어 있으면 서버가 시작되지 않습니다 (`API_KEY is not set`) |
| `PORT` | (선택) 서버 포트. 없으면 8080. 배포 플랫폼이 자동으로 넣어 줍니다 |

```powershell
# Windows (PowerShell) - 현재 터미널 창에서만 유효
$env:API_KEY = "<직접 정한 긴 임의 문자열>"
```

### 3. 서버 실행

```bash
# macOS / Linux
./mvnw spring-boot:run
```

```powershell
# Windows (PowerShell)
.\mvnw.cmd spring-boot:run
```

- 테이블은 **Flyway**가 `db/migration`의 SQL 파일(V1, V2 ...)을 순서대로 적용해 만들고 바꿉니다. 서버를 시작할 때 아직 적용되지 않은 파일만 실행합니다.
- Hibernate는 테이블을 바꾸지 않고, Entity와 테이블이 맞는지만 검사합니다 (`ddl-auto=validate`). 맞지 않으면 서버가 시작되지 않습니다.
- 빈 DB라면 처음 실행할 때 V1, V2가 모두 적용됩니다. Story 9 이전에 만든 기존 DB는 아래 "기존 DB를 Flyway로 전환"을 먼저 진행해야 합니다.
- 기본 포트는 `8080`이며, `api.http`에 확인용 요청이 정리되어 있습니다 (VS Code REST Client).
- 아무 설정 없이 실행하면 AI 설명 생성은 **Stub 모드**로 동작합니다 (API 키 불필요).

### 4. (선택) Gemini 모드로 실행

[Google AI Studio](https://aistudio.google.com/)에서 Gemini API 키를 발급받은 뒤, 키는 파일이 아닌 **환경 변수**로만 전달합니다.

| 이름 | 설명 |
|---|---|
| `AI_CLIENT` | `gemini`로 설정하면 Gemini 호출 (없거나 `stub`이면 Stub) |
| `GEMINI_API_KEY` | Gemini API 키. Gemini 모드인데 비어 있으면 서버가 시작되지 않습니다 (`GEMINI_API_KEY is not set`) |

```powershell
# Windows (PowerShell) - 현재 터미널 창에서만 유효
$env:AI_CLIENT = "gemini"
$env:GEMINI_API_KEY = "<발급받은 키>"
.\mvnw.cmd spring-boot:run
```

```bash
# macOS / Linux
AI_CLIENT=gemini GEMINI_API_KEY=<발급받은 키> ./mvnw spring-boot:run
```

- Stub 모드로 돌아가려면 새 터미널에서 실행하거나 `Remove-Item Env:AI_CLIENT`로 변수를 지웁니다.
- 모델 이름, API 주소, 타임아웃(연결 5초, 응답 20초)은 `src/main/resources/application.properties`의 `ai.gemini.*`에서 바꿀 수 있습니다.
- 키는 URL이 아닌 `x-goog-api-key` 헤더로 보내며, 코드·설정 파일·로그·테스트에 남기지 않습니다.
- 무료 등급은 분당·일일 요청 수 제한이 있습니다. 한도를 넘으면 Gemini가 429를 돌려주고, 이 API는 503 `AI service unavailable`로 응답합니다. 이와 별개로 우리 서버의 1분 호출 제한을 넘으면 429입니다. 정확한 한도는 Google AI Studio의 안내를 확인하세요.

### 5. 기존 DB를 Flyway로 전환 (Story 9 이전에 만든 DB, 한 번만)

Story 9까지는 Hibernate가 `products` 테이블을 만들었기 때문에, Flyway의 기록 테이블(`flyway_schema_history`)이 없습니다.
이런 DB에서 그냥 서버를 켜면 Flyway가 **"기록 없이 데이터가 있는 DB"로 판단해 시작을 거부**합니다 (`spring.flyway.baseline-on-migrate=false`, 실수로 다른 DB를 바꾸지 않도록 하는 안전장치).

1. 백업: `mysqldump -u product_user -p product_api > product_api_backup.sql`
2. 현재 테이블이 V1과 같은지 확인: `SHOW CREATE TABLE products;` (`id BIGINT AUTO_INCREMENT`, `name VARCHAR(255) NOT NULL`, `price INT NOT NULL`)
3. **이번 한 번만** baseline 옵션을 켜고 실행합니다. 기존 테이블을 V1로 기록하고 V2(description 컬럼 추가)만 적용합니다.
   ```powershell
   $env:SPRING_FLYWAY_BASELINE_ON_MIGRATE = "true"
   .\mvnw.cmd spring-boot:run
   ```
4. 확인 후 옵션을 지웁니다: `Remove-Item Env:SPRING_FLYWAY_BASELINE_ON_MIGRATE`
5. 확인: `SELECT version, description, success FROM flyway_schema_history;` (1 = baseline, 2 = add product description), `DESCRIBE products;`

> 한 번 적용된 마이그레이션 파일(V1, V2)은 수정하지 않습니다. 테이블 변경이 필요하면 새 버전 파일(V3 ...)을 추가합니다.

### 6. Docker Compose로 실행 (Story 11)

Java·MySQL 설치 없이 Docker만으로 앱과 MySQL을 함께 띄웁니다. Docker Desktop이 실행 중이어야 합니다.

1. `.env.example`을 `.env`로 복사하고 `DB_USERNAME`, `DB_PASSWORD`, `MYSQL_ROOT_PASSWORD`, `API_KEY`를 채웁니다 (`.env`는 Git에 올라가지 않습니다). `DB_USERNAME`에는 `root`를 쓸 수 없습니다.
2. 실행·종료
   ```powershell
   docker compose up --build -d   # 빌드 후 백그라운드 실행 → http://localhost:8080
   docker compose logs -f app     # 앱 로그 보기
   docker compose down            # 종료 (데이터는 볼륨에 남음)
   ```

- 컨테이너 MySQL은 **로컬 MySQL과 별개인 새 DB**입니다. 처음 실행할 때 Flyway가 V1·V2를 적용하며, 로컬 MySQL의 데이터는 옮겨지지도 바뀌지도 않습니다.
- MySQL 포트는 호스트에 열지 않습니다 (로컬 MySQL 3306과 충돌 방지). DB를 직접 보려면 `docker compose exec db mysql -u <DB_USERNAME> -p product_api`를 씁니다.
- 앱은 MySQL healthcheck가 통과한 뒤에 시작합니다. 이미지 빌드 때 테스트는 건너뜁니다 (테스트는 CI와 `mvnw test`가 담당).
- **터미널에 설정된 환경 변수가 `.env`보다 우선**합니다. PowerShell에 `DB_USERNAME`·`DB_PASSWORD`가 이미 있으면 그 값이 쓰입니다.
- DB 계정은 **볼륨이 비어 있을 때 처음 한 번만** 만들어집니다. 나중에 `.env`의 비밀번호를 바꾸면 앱이 접속하지 못합니다. 이때는 `docker compose down -v`로 볼륨을 지우고 다시 시작합니다 (**컨테이너 DB의 데이터가 모두 삭제됨**).
- `spring-boot:run`과 Compose는 둘 다 8080을 씁니다. 동시에 띄우려면 `.env`에 `APP_PORT=18080`처럼 다른 포트를 지정합니다.
- Gemini 모드는 `.env`에 `AI_CLIENT=gemini`, `GEMINI_API_KEY`를 적습니다. 기본값은 Stub입니다.

## 테스트

```bash
# macOS / Linux
./mvnw test
```

```powershell
# Windows (PowerShell)
.\mvnw.cmd test
```

테스트는 MySQL이나 환경 변수 없이 H2 메모리 DB로 실행됩니다 (`src/test/resources/application.properties`).
테스트 DB의 테이블도 실제 서버와 같은 Flyway 마이그레이션(V1, V2)으로 만들어집니다.

`main` 브랜치 대상 PR을 만들거나 `main`에 push하면 GitHub Actions가 같은 테스트를 자동으로 실행합니다 (`.github/workflows/ci.yml`).
결과는 PR의 Checks 또는 저장소의 Actions 탭에서 확인할 수 있습니다.

| 테스트 | 방식 | 검증 내용 |
|---|---|---|
| `ProductServiceTest` | Mockito (가짜 Repository) | 조회·등록·수정·삭제, 404 처리, 설명 저장, 수정 시 설명 유지 |
| `ProductControllerTest` | MockMvc + 가짜 Service | 상태 코드, 입력값 검증, 응답 필드 순서, 설명 1000자 허용 / 1001자 거부 |
| `GlobalExceptionHandlerTest` | MockMvc | 오류 응답 형식, 내부 정보 비노출 |
| `ProductApiIntegrationTest` | Spring Boot + H2 | Controller부터 DB까지 실제 저장·수정·삭제 |
| `StubAiDescriptionClientTest` | 단위 테스트 | Stub 설명 문구, 가격 쉼표 형식, 경계값 |
| `ProductDescriptionServiceTest` | Mockito (가짜 Service, 가짜 AI) | 404 시 AI 미호출, 호출 제한 429, AI 실패 502, 한도 초과 503, 지연 504, 빈 응답 502, 사용량 로그 |
| `ProductDescriptionControllerTest` | MockMvc + 가짜 Service | 상태 코드, 오류 형식, AI 내부 메시지 비노출 |
| `ProductDescriptionIntegrationTest` | Spring Boot + H2 (Stub 모드) | 설명 생성 후 DB가 바뀌지 않았는지 확인 |
| `GeminiAiDescriptionClientTest` | 가짜 Gemini 서버 (localhost) | 요청 형식(모델 경로, 키 헤더, 프롬프트), 응답 파싱, 401/403/5xx·429·타임아웃·연결 실패·잘못된 응답·잘린 응답 구분, 토큰 수 로그 |
| `AiRateLimiterTest` | 가짜 Clock | 10회 허용 / 11회 거부, 다음 분에 초기화, 한도 0, 음수면 시작 실패, 동시 호출 |
| `AiRateLimitIntegrationTest` | Spring Boot + H2 (한도 2) | 3번째 호출 429, 404는 한도를 쓰지 않음 |
| `AiClientSelectionTest` | Spring 컨텍스트 | 설정에 따라 Stub/Gemini 중 하나만 등록, 키 없으면 시작 실패 |
| `GeminiDescriptionIntegrationTest` | Spring Boot + H2 + 가짜 Gemini 서버 | Gemini 모드에서 Controller부터 Gemini 호출까지 연결, 오류별 상태 코드 |
| `DescriptionReviewFlowIntegrationTest` | Spring Boot + H2 | 등록 → 초안 생성(저장 안 됨) → 검토한 설명 저장 → 조회, 수정 시 설명 유지 |
| `FlywayMigrationTest` | Spring Boot + H2 | V1·V2 적용, `description` 컬럼(VARCHAR(1000), NULL 허용) |
| `ApiKeyProtectionIntegrationTest` | Spring Boot + H2 | 키 없음·틀린 키(앞부분만 일치, 길이 다름, 대소문자, 빈 값)면 401이고 DB가 바뀌지 않음, 올바른 키면 통과, 키가 없어도 GET은 200, 없는 상품도 키가 없으면 401 |
| `ApiKeyStartupTest` | Spring 컨텍스트 | `API_KEY`가 없거나 공백이면 시작 실패 |
| `HealthCheckIntegrationTest` | Spring Boot + H2 | 키 없이 `/actuator/health` 200, 상세 정보 비노출, `/actuator`·env·beans 등 다른 엔드포인트 404 |
| `WebViewIntegrationTest` | Spring Boot + H2 | 키 없이 `/` 화면 200, `GET /products` 사용, `innerHTML`·키·쓰기 요청 없음, 한글 단어 단위 줄바꿈(`word-break: keep-all`) (화면 동작은 브라우저로 확인) |
| `DescriptionQualityCheckerTest` | 단위 테스트 | AI 설명 채점기의 규칙별 정상·위반·경계값 (3/4문장, 300/301자, 내용 19/20자 등) |
| `DescriptionQualityEvaluationTest` | 기록 파일 채점 | 실제 Gemini 응답 기록(v1~v4)을 채점, 현재 프롬프트(v4)는 실패 1건 이하 |

AI 관련 테스트는 실제 Google 서버 대신 내 PC 안에 띄운 가짜 Gemini 서버나 미리 저장한 응답 기록을 사용하므로, CI에서도 API 키 없이 실행됩니다.

### AI 설명 품질 측정 (Story 12)

AI 설명이 프롬프트 규칙을 지키는지 숫자로 확인하고, 그 결과로 프롬프트를 고쳤습니다.
샘플 상품 8개(영문·한글 이름, 0원, 숫자가 든 이름, 255자 이름 등)의 실제 Gemini 응답을 기록하고, 채점기(`DescriptionQualityChecker`, 테스트 코드)로 채점합니다.

| 채점 규칙 | 실패 예 |
|---|---|
| 1~3문장, 존댓말(`~니다`, `~요`)로 끝남 | `가격은 89,000원이다.` |
| 한국어 위주, Markdown·따옴표·줄바꿈 없음, 상품 이름을 뺀 본문 300자 이하 | 문장 사이 줄바꿈 |
| 상품 이름은 한 번만 | `Wireless Mouse 상품을 … 좋은 Wireless Mouse입니다.` |
| 가격을 쓰면 실제 가격과 같아야 함 (`25,000원`, `2만 5천원` 등) | 25,000원 상품에 `30,000원` |
| 이름·가격을 빼고 남는 한글 20자 이상 (내용 없는 설명 방지) | `기계식 키보드는 89,000원에 구매할 수 있습니다.` |

이름·가격에 없는 숫자나 영문 단어(용량, 브랜드 등)는 지어냈을 가능성이 있어 "의심"으로 표시하지만, 실패로 세지는 않고 사람이 확인합니다.

| 프롬프트 | 바꾼 규칙 | 통과 | 남은 문제 |
|---|---|---|---|
| v1 | (최초) | 3/8 | 이름 반복 5건, 줄바꿈 1건 |
| v2 | 줄바꿈 금지, 이름 한 번, 뻔한 홍보 문구 금지 | 0/8 | 규칙은 지켰지만 모두 "이름 + 가격"뿐인 빈 설명 |
| v3 | 이름에서 알 수 있는 용도 설명 | 5/8 | 반말(`~이다`) 3건 |
| v4 (현재) | 존댓말로 끝내기 | 7/8 | 1건이 내용 기준(20자)에 1자 모자람 |

v2에서는 금지 규칙만 늘리자 점수(규칙 위반 수)는 좋아졌지만 설명이 쓸모없어졌습니다. 그래서 "내용 없는 설명" 규칙을 채점기에 추가하고, 금지 대신 무엇을 쓸지 알려 주는 규칙(v3)으로 바꿨습니다.
같은 프롬프트도 응답이 매번 달라지고 버전마다 한 번씩만 기록했으므로, 현재 프롬프트는 실패 1건까지 허용합니다.

응답을 다시 기록하려면 Gemini 모드로 서버를 띄운 뒤 다른 PowerShell 창에서 실행합니다 (PowerShell 7 필요, Gemini 키는 서버만 사용). 서버의 `API_KEY`와 같은 값을 이 창의 `$env:API_KEY`에도 설정해야 합니다.
샘플 상품을 등록해 설명을 받고, 스크립트가 만든 상품만 삭제합니다.

```powershell
.\scripts\collect-descriptions.ps1 -Output "src/test/resources/eval/prompt-v5.json"
```

## 배포와 운영 (Story 15)

Railway에 배포해 비전문가 테스터 4명에게 공개하고, 피드백을 받아 수정·재배포까지 진행했습니다.
목표는 장기 운영이 아니라 **배포 경험과 소규모 실사용 피드백**이어서, 짧게 운영한 뒤 종료합니다.

### 구성

| 항목 | 내용 |
|---|---|
| 플랫폼 | Railway (30일 체험 크레딧) |
| 서비스 | 앱(저장소의 `Dockerfile`로 빌드) + MySQL(볼륨). 앱은 Railway 참조 변수로 DB에 접속 |
| 배포 흐름 | `main` 병합 → GitHub Actions CI 통과를 기다린 뒤 → 자동 빌드·배포 → `/actuator/health` 통과 시 교체 |
| 스키마 | 첫 시작 시 Flyway가 V1·V2 적용 (`ddl-auto=validate` 유지) |
| 비밀값 | DB 계정, `API_KEY`, `GEMINI_API_KEY`는 Railway 변수에 직접 입력. 코드·문서·로그에 없음 |
| 공개 범위 | 조회(`GET`)와 화면만 키 없이 공개. 등록·수정·삭제·AI 호출은 `X-API-Key` 필요 |

![Railway 배포 화면: GitHub PR 병합 커밋으로 자동 배포, ACTIVE, Deployment successful](docs/images/railway-deployment-active.png)

### 공개 전 확인

"주소가 알려진다고 가정한다"는 기준으로, 배포 후 아래를 확인한 뒤에만 테스터에게 주소를 전달했습니다.

| 확인 | 결과 |
|---|---|
| https 접속 | 정상 |
| 키 없는 `POST /products` | 401 `Invalid or missing API key` |
| `/actuator/env` 등 health 외 엔드포인트 | 404 |
| `/actuator/health` | 200 `UP`, DB 등 상세 정보 비노출 |
| 배포 로그 | 키 값 없음 |

![배포 주소에 키 없이 요청: POST 401, actuator/env 404, health UP](docs/images/deploy-security-check.png)

*배포 주소 일부는 가렸습니다.*

### 데모 데이터

배포 DB에는 데모 상품 6개만 넣었습니다(GET이 공개라서). 설명은 Gemini로 초안을 만들고, 검토한 뒤 저장했습니다.

- 초안 6개 중 1개에서 오타와 상품명에 없는 기능("데이터 전송")을 발견해 고친 뒤 저장
- 초안 생성 중 2건이 502로 실패. 로그를 보니 Gemini가 과부하로 503을 반환한 것이었고, 우리 API는 계약대로 502 `AI service error`로 응답. 잠시 후 다시 요청해 성공

### 테스터 피드백

- 대상: 비전문가 4명, 2026-12-09 ~ 12-10, 구글 폼(10문항, 이메일 미수집)
- 요청한 것: 상품 목록 화면(`/`)을 3분 정도 둘러보고 답하기. 쓰기 기능은 자동 테스트로 검증했으므로 테스터는 조회만 함

| 질문 | 결과 |
|---|---|
| 접속 속도 | 3초 이내 3명, 3~10초 1명 |
| 사용 기기 | 휴대폰 4명 |
| 글씨·가격 가독성 | 편함 3명, 보통 1명 |
| 가장 자연스러운 설명 | 텀블러 3명, 마우스 1명 |
| 가장 어색한 설명 | **키보드 4명** |
| 추가되면 좋을 기능 (최대 3개) | 정렬 3, 상세 보기 3, 종류별 보기 2, 가격대 필터 1, 사진 1 |

### 피드백 반영

| 피드백 | 원인 | 조치 |
|---|---|---|
| "문장 띄어쓰기가 화면에서 보기 불편했다" | 휴대폰 폭에서 "움직 / 이며"처럼 한글 단어 중간에서 줄이 바뀜 | 재현 테스트를 먼저 추가한 뒤 CSS `word-break: keep-all` 적용. PR 병합 후 자동 재배포로 반영 |
| 키보드 설명이 가장 어색함 (4명 전원) | "기계식 키보드 적축" 설명에 상품명에 없는 특징("부드러운 타건감")이 들어감 | 운영 DB의 설명만 수정 (코드 변경 없음) |

| 수정 전 | 수정 후 |
|---|---|
| <img src="docs/images/mobile-word-break-before.png" alt="수정 전: 단어 중간에서 줄바꿈" width="300"> | <img src="docs/images/mobile-word-break-after.png" alt="수정 후: 단어 단위 줄바꿈, 키보드 설명 수정" width="300"> |
| "움직 / 이며", "유 / 지하며", "타건감 / 이" | 단어 단위로 줄바꿈, 키보드 설명 수정 |

> **배운 점**: '적축'은 키보드 스위치 종류를 뜻하는 전문 용어입니다. AI가 이 용어를 풀어 설명하려다 특징을 덧붙였고,
> 프롬프트의 "제공된 이름·가격만 사용" 규칙에서 벗어났습니다. 사람 검토에서도 놓쳤지만 실제 사용자는 전원이 어색하다고 짚었습니다.
> 환각을 막는 규칙과 비전문가를 위한 친절한 설명은 서로 부딪힐 수 있고, 사람 검토만으로는 부족할 수 있다는 것을 확인했습니다.

### 운영 지표 (Railway Metrics, 운영 기간 전체)

| 항목 | 값 |
|---|---|
| HTTP 요청 | 총 109건 (배포 확인·데모 데이터 입력, 테스터 접속, 재배포 확인) |
| 메모리 | 1GB 한도 중 약 270~320MiB |
| CPU | 평소 약 0.004코어 (요청이 적어 거의 사용하지 않음) |

![Railway HTTP 요청 그래프: 총 109건, 상태 코드별 막대](docs/images/railway-http-requests.png)

*막대는 왼쪽부터 배포 확인·데모 데이터 입력(12/8 밤), 테스터 접속(12/9~10), 수정 재배포 확인(12/10 밤)입니다. 4xx는 대부분 키 없는 요청 차단(401) 확인과 `/favicon.ico` 404입니다.*

### 그 밖에 관찰한 것

- 로컬과 달리 배포 환경의 health 응답에는 `groups: ["liveness","readiness"]`가 추가로 보임. 클라우드 플랫폼으로 인식되면 Spring Boot가 probe 그룹을 켜는 것으로 추정
- 화면 첫 로드는 빠르지만(약 10ms) `GET /products`는 약 1.7초가 걸린 기록이 있음. 원인은 확인하지 않았고, 테스터 체감은 대부분 3초 이내
- 브라우저가 자동으로 요청하는 `/favicon.ico`가 404 (아이콘 파일 없음, 동작에는 영향 없음)

### 다음 개선 후보

- 피드백에서 나온 기능: 가격순·이름순 정렬, 상품 상세 보기, 종류별·가격대 필터
- 글씨 확대: 현재는 휴대폰의 두 손가락 확대로 가능. 버튼 형태 지원은 범위 밖으로 남김
- Gemini 503(과부하)을 우리 API의 503으로 구분할지 검토 (현재는 429만 503, 나머지는 502)

## 개발 과정

기능을 작은 단위(Story)로 나누어 하나씩 구현했습니다.

| Story | 내용 |
|---|---|
| 1 | 상품 삭제 API (204 / 404) |
| 2 | 중복 상품 ID 등록 방지 (409) — Story 6에서 DB 자동 ID 도입으로 제거 |
| 3 | POST/PUT 입력값 검증 (Bean Validation) |
| 4 | 전역 예외 처리 및 오류 응답 형식 통일 |
| 5 | Controller / Service 계층 분리, 생성자 주입 |
| 6 | 메모리(ArrayList) 저장에서 MySQL + Spring Data JPA로 전환, 요청 DTO 도입, 테스트 환경 분리 |
| 7 | POST 성공 시 201 Created 반환, 상품명 최대 255자 검증 (DB 컬럼보다 긴 이름이 500을 내던 문제를 400으로 수정) |
| 8 | AI 상품 설명 생성 API (AI 호출 인터페이스 분리, Stub 구현, 502/504 오류 처리) |
| 9 | Google Gemini API 실제 연동, Stub/Gemini 설정 전환, 429를 503으로 처리, 연결·응답 타임아웃 |
| 10 | AI 설명 검토 후 저장 (`PUT /products/{id}/description`), 상품 응답 DTO(`ProductResponse`) 도입, Flyway로 스키마 관리 전환 |
| 11 | Dockerfile(멀티 스테이지, non-root 실행) + Docker Compose(앱 + MySQL, healthcheck, 볼륨), 계정은 `.env`로 분리 |
| 12 | AI 설명 품질 측정과 프롬프트 개선 (실제 응답 기록 + 채점기, 프롬프트 v1→v4 통과 3/8→7/8) |
| 13 | AI API 호출 보호 (1분 호출 제한 429, 호출 결과·시간·토큰 로그) |
| 14 | 공개 전 보호 (저장소 비밀값 점검, 쓰기·AI 호출에 `X-API-Key` 요구, 키가 없으면 서버 시작 실패) |
| 15 | Railway 배포 (health check, `PORT` 설정, 읽기 전용 화면), 테스터 4명 피드백 수집과 반영 |

> Story 1~6은 Git 도입 전에 진행했으며, 그 결과가 첫 커밋에 포함되어 있습니다.
> 이후 변경 사항은 Story 단위로 기록합니다.

> Story 9는 원래 AWS Bedrock 연동으로 계획했으나, 신규 AWS 계정 확인이 정해 둔 기한까지 끝나지 않아
> Google Gemini API로 먼저 구현했습니다. Story 8에서 AI 호출부를 인터페이스로 분리해 두었기 때문에,
> 기존 Service·Controller는 거의 그대로 두고 구현체만 추가하는 방식으로 대응할 수 있었습니다.

> Story 10에서는 AI가 생성한 설명을 바로 저장하지 않고, 사람이 검토·수정한 뒤 저장하도록 생성(미리보기)과 저장 API를 분리했습니다.
> AI 출력이 그대로 상품 정보가 되지 않게 하기 위한 설계입니다.
