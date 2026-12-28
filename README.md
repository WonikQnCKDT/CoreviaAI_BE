# CoreviaAI_BE

## 1. 개요

CoreviaAI(원익큐앤씨 전사 AI 협업관리 웹앱)의 백엔드 API다. 요구사항 기준은 Confluence [요구사항명세 최종안 : 전사관리](https://jnu-team-aaptc1y6.atlassian.net/wiki/spaces/CoreviaAI/pages/38731798)다.

기술 stack: Java 17, Spring Boot 4.1.2, jjwt 0.13.0, PostgreSQL, Redis 7.4

## 2. 개발 환경

| 항목 | 요구사항 |
|---|---|
| JDK | 17 |
| Build | Gradle Wrapper 9.8.2 (저장소에 포함) |
| DB | PostgreSQL. 운영은 회사 제공 DB(NFR-16). Compose는 DB를 띄우지 않는다 |
| 세션 저장소 | Redis 7.4 (`compose.yaml`) |
| Container | Docker, Docker Compose v2 |
| 테스트 | 외부 서비스 없이 실행. H2 PostgreSQL 호환 모드와 메모리 세션 저장소 |

## 3. 설치·실행·검증

```
./gradlew test             # 단위 테스트. 성공 기준: BUILD SUCCESSFUL, 실패 0건
./gradlew integrationTest  # 통합 테스트. 성공 기준 같음
./gradlew check            # 단위 + 통합 + 커버리지 리포트
./gradlew bootJar          # 성공 기준: build/libs/CoreviaAI_BE-0.0.1-SNAPSHOT.jar 생성
```

Docker Compose로 실행한다. PostgreSQL은 `DB_URL`로 연결한다.

```
cp .env.example .env
docker compose up -d --build
docker compose logs -f corevia-be   # 성공 기준: Started CoreviaAiBeApplication
```

로컬 `bootRun`은 Redis만 띄운 뒤 실행한다.

```
docker compose up -d redis
./gradlew bootRun
```

- 스키마는 기동 시 Flyway가 적용한다. Hibernate는 `ddl-auto=validate`로 확인만 한다.
- CI는 `.github/workflows/DevelopCI.yml`에서 `./gradlew clean check bootJar`를 실행한다.

## 4. 설정과 환경

로컬은 `.env`로 주입한다. 테스트 설정은 `src/test/integration/resources/application-test.properties`다.

| 환경변수 | 필수 | 의미 | 예시 형식 |
|---|---|---|---|
| `DB_URL` | 필수 | PostgreSQL JDBC URL | `jdbc:postgresql://<host>:5432/<db>` |
| `DB_USERNAME` / `DB_PASSWORD` | 필수 | DB 계정 | |
| `JWT_SECRET` | 필수 | JWT 서명 키. Base64, 디코딩 후 32바이트 이상 | `openssl rand -base64 48` 결과 |
| `FILE_ENCRYPTION_KEY` | 필수 | 파일 암호화 키. 32바이트 Base64 | `openssl rand -base64 32` 결과 |
| `NOTE_ENCRYPTION_KEY` | 필수 | 노트 본문 암호화 키. 32바이트 Base64 | `openssl rand -base64 32` 결과 |
| `FILE_STORAGE_ROOT` | 선택 | 파일 저장 경로. 비우면 로컬 `./data/files`, Compose `/app/storage` | |
| `AUTH_COOKIE_SECURE` | 선택(기본 true) | 쿠키 Secure. HTTPS가 아닌 로컬에서만 false | `true` |
| `REDIS_HOST` / `REDIS_PORT` | 선택(기본 localhost/6379) | Redis 주소. Compose에서는 자동 설정 | |
| `REDIS_PASSWORD` | 선택 | Redis 비밀번호. 기본 Compose Redis는 비워 둔다 | |
| `BE_PORT` | 선택(기본 8001) | 서버 포트 | |
| `INITIAL_ADMIN_LOGIN_ID` / `INITIAL_ADMIN_PASSWORD` / `INITIAL_ADMIN_NAME` | 최초 1회 | 시스템 관리자가 없을 때만 첫 관리자를 만든다. 생성 후 비워 둔다 | 비밀번호는 영문·숫자·특수문자 포함 8자 이상 |
| `AI_LLM_BASE_URL` | AI 사용 시 필수 | OpenAI 호환 chat completions 주소의 앞부분. `/chat/completions`는 붙이지 않는다 | `https://api.bizrouter.ai/v1` |
| `AI_LLM_MODEL` | AI 사용 시 필수 | 기본 모델 코드 | `openai/gpt-6.2-sol` |
| `AI_LLM_FAST_MODEL` | 선택 | 경량 모델. 비우면 `AI_LLM_MODEL`을 쓴다. 사용 기능은 `app.ai.fast-model.features` | `anthropic/claude-haiku-5.5` |
| `AI_LLM_API_KEY` | 서버가 요구할 때 | LLM API 키. 코드·로그·문서·테스트에 남기지 않는다 | |
| `AI_LLM_EXTERNAL_MODEL` | 선택 | 외부 모델 코드. 비우면 사내 모델만 쓴다 | |
| `APP_AI_RAG_ENABLED` / `AI_RAG_ENABLED` | 선택(기본 false) | 의미 검색 사용 여부. 켜려면 pgvector와 임베딩 값이 필요하다 | `false` |
| `APP_AI_INDEXING_ENABLED` | 선택(기본 false) | 노트·지식 색인 대기열 | `false` |
| `AI_EMBEDDING_MODEL_DIR` 및 SHA-256 3개 | 의미 검색 사용 시 | bge-m3 ONNX 폴더와 파일 해시. 모델 파일은 git에 넣지 않는다 | `sha256sum model.onnx` 결과 |
| `APP_AI_WORKLOG_SUMMARY_ENABLED` | 선택(기본 false) | 업무일지 AI 요약 | `false` |
| `APP_AI_RISK_RESPONSE_ENABLED` | 선택(기본 false) | 리스크 대응안 생성 | `false` |
| `APP_AI_MASKING_TERMS` | 선택 | AI 마스킹 업무 용어. 쉼표 구분 | |
| `ASSISTANT_STREAM_LOG_LEVEL` | 선택(기본 INFO) | 챗봇 스트림 로그. 필요할 때만 DEBUG | `INFO` |

시스템 관리자가 한 명도 없을 때만 `INITIAL_ADMIN_*`로 첫 관리자를 만든다. 이 계정은 첫 로그인 후 비밀번호를 바꿔야 한다. 관리자가 이미 있으면 값이 남아 있어도 무시한다.

`JWT_SECRET`을 바꾸면 발급된 토큰이 모두 무효가 된다.

## 5. 구조

요청은 controller에서 받고, 업무 규칙은 service·policy·entity에 둔다. 인증은 `authserver`, 업무는 `coreviaai_be`, AI 호출은 `aiserver`, 공통 부품은 `global`이다.

```
org.wonik
├─ authserver          로컬 ID/PW 인증. 이후 SSO로 교체할 수 있게 업무 모듈과 분리
├─ aiserver            LLM·RAG와 AI 생성 계약. 업무 모듈을 import하지 않음
├─ coreviaai_be        업무 API
│  └─ domain
│     ├─ organization  계정·사용자·부서
│     ├─ project       프로젝트
│     ├─ feature       WBS·보드·회의·노트·이슈·산출물·프로젝트 일정
│     ├─ personal      할 일·개인 일정·개인 파일
│     ├─ knowledge     지식 허브
│     ├─ management    리스크·보고서·업무일지
│     ├─ ai            챗봇·초안·색인
│     └─ system        관리자·공통 코드·다국어·메뉴·알림
└─ global              사용자, 감사 로그, JWT, 보안, 파일 저장, 공통 응답
```

의존 방향은 `authserver → global`, `coreviaai_be → global`, `aiserver → global`, `coreviaai_be → aiserver`의 공개 계약이다. 업무 코드는 `@AuthenticationPrincipal LoginUser`로만 로그인 사용자를 받고 `authserver`를 import하지 않는다.

보안 체인은 경로를 소유한 모듈이 가진다.

- `authserver`: `/api/auth/**`, 본인 비밀번호 변경, 관리자 비밀번호 초기화
- `coreviaai_be`: 나머지 `/api/**`. `/api/admin/**`은 시스템 관리자, `/api/projects/**`는 일반 사용자·경영진
- 위에 없는 경로는 거부한다

인증은 Redis 세션과 JWT 쿠키를 함께 쓴다. AccessToken은 10분, RefreshToken은 12시간이다. 30분 동안 API 요청이 없으면 세션이 만료된다.

## 6. API

- 버전: 현재 단일 버전 `/api`
- 응답: 본문이 있는 성공·실패는 `ApiResponse` (`success`, `response`, `error`). 본문 없는 성공은 JSON을 보내지 않는다
- 인증: 로그인 후 HttpOnly 쿠키. 로그인·토큰 재발급·로그아웃·공개 라벨 조회·계정 요청 일부는 인증 없이 호출한다
- 목록: 데이터가 늘어날 수 있는 목록은 커서 또는 페이지를 쓴다. 기본·최대 크기는 각 API 명세를 따른다
- 화면용 코드와 라벨: `GET /api/codes/{groupCode}`, `GET /api/i18n/labels`. 지원 언어는 `ko`, `en`, `zh-TW`이고, 번역이 없으면 한국어를 쓴다

권한의 기준은 요구사항 명세서 3.3이다. 볼 수 없는 프로젝트는 404로 응답해 존재를 드러내지 않는다.

## 7. Database

- 저장소: PostgreSQL. 세션과 AI 초안 토큰은 Redis
- 스키마 기준: `src/main/resources/db/migration/V{n}__설명.sql`. PostgreSQL 전용은 `src/main/resources/db/vendor/postgresql/`
- 이름 규칙: 테이블·컬럼은 `snake_case`. PK는 `id`, FK 컬럼은 `{대상}_id`. 제약과 인덱스는 `pk_`, `uk_`, `fk_`, `ck_`, `idx_` 뒤에 테이블·컬럼 이름을 붙인다
- 시각은 UTC `timestamptz`로 저장하고, 업무 날짜 계산은 `Asia/Seoul`을 쓴다
- 초기 데이터: 공통 코드·라벨 시드는 마이그레이션에 있다. 첫 관리자는 4절의 `INITIAL_ADMIN_*`로 만든다

## 8. 테스트

| 위치 | 종류 | 실행 |
|---|---|---|
| `src/test/unit` | 단위 테스트 | `./gradlew test` |
| `src/test/integration` | 통합 테스트 | `./gradlew integrationTest` |

통합 테스트는 `@SpringBootTest`와 MockMvc, H2, 메모리 세션 저장소를 쓴다. 테스트 클래스 사이 데이터는 `support.DatabaseCleaner`가 비운다. 공통 요청 도우미는 `support.ApiIntegrationTestSupport`다.

실제 Redis 저장소와 실제 LLM 호출은 자동 테스트 범위 밖이다. LLM 수동 확인은 `AI_LLM_API_KEY`가 있을 때만 실행하고, 자동 테스트는 가짜 응답을 쓴다. H2로 검증하므로 PostgreSQL 고유 동작은 운영 DB에서 확인한다.

## 9. 외부 연동

| 대상 | timeout | retry | 실패 시 |
|---|---|---|---|
| Redis | connect 2s, command 2s | 없음 | 503 |
| PostgreSQL | HikariCP 기본값 | 없음 | 500 |
| LLM | connect 5s, read 120s, 전체 180s | 최대 2회. 연결 오류와 429·502·503·504만 | 504 `AI_TIMEOUT`, 연결 실패 503 `AI_NOT_READY`, 답 오류 502 `AI_GENERATION_FAILED` |

세션 조회 timeout 2초는 모든 요청 경로에 있어 NFR-01을 넘기지 않으려는 값이다. Redis overall deadline은 아직 없다. LLM read 120초·전체 180초는 긴 초안 응답을 위한 값이며, KB 질문 응답은 LLM 호출을 28초까지만 기다린다.

## 10. 오류와 관측성

오류 응답은 `ErrorCode`와 `ApiResponse.error`다. stack trace와 내부 정보는 응답에 넣지 않는다. 미처리 예외는 공통 500으로 응답하고 `error_logs`에 남긴다. 비밀번호·토큰은 로그에 남기지 않는다.

correlation ID, metric·trace, health check, SLO·alert, incident runbook은 미정이다. 운영 정보는 운영 문서에 두고, 정해지면 이 절에서 링크한다.

## 11. Build·배포

`Dockerfile`은 JRE 17 non-root 이미지로 `bootJar` 결과를 실행한다. Compose는 BE와 Redis를 기동한다. 운영 배포 방식은 NFR-16 배포 가이드 수령 후 확정한다.

BE 포트는 nginx 뒤에서만 연다. `server.forward-headers-strategy=framework`이므로 포트를 외부에 직접 열면 접속 IP를 위조할 수 있다. 종료는 `server.shutdown=graceful`, 제한 30초다.
