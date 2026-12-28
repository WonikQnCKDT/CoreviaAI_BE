# CoreviaAI_BE

> 상태: Draft
> 담당자: 미정 (팀에서 지정 필요)
> 마지막 검토일: 2026-11-24
> 적용 범위: `CoreviaAI_BE/` 백엔드 (Spring Boot)

## 1. 프로젝트 개요

- 개발 규칙: [공통 코드·다국어·테마 적용과 PR 완료 기준](https://jnu-team-aaptc1y6.atlassian.net/wiki/spaces/CoreviaAI/pages/21397670). Codex·Claude·Cursor 지침과 PR 체크리스트에 같은 기준을 적용한다(SCRUM-171 / NFR-20).

- 목적: CoreviaAI(원익큐앤씨 전사 AI 협업관리 웹앱)의 백엔드 API. 요구사항 기준은 Confluence [요구사항명세 최종안 : 전사관리](https://jnu-team-aaptc1y6.atlassian.net/wiki/spaces/CoreviaAI/pages/8126909)다.
- 구현된 기능
  - FR-ADM-01 로그인·계정 (Jira SCRUM-96): ID/PW 로그인·로그아웃, 토큰 재발급, 내 계정 조회, 비밀번호 변경, 관리자 비밀번호 초기화, 5회 연속 실패 잠금, 30분 무활동 세션 만료, 로그인 시도 기록
  - FR-ADM-02 사용자·조직 관리 (Jira SCRUM-97): 사용자 추가·수정·활성/비활성, 시스템 역할 변경, 부서(계층) 관리, 변경 이력(감사 로그) 조회
  - FR-PRJ-01 프로젝트 생성 (Jira SCRUM-98): 생성 권한 제한 없음(활성 일반 사용자 전원), 단계형 생성(기본 정보 → 템플릿·운영 방식 → 사용자 정의 단계 → 액터 → 기능 구성 → 멤버(선택) → 게이트 승인자(선택)), 기간·주관 부서(0~N개) 후입력, 생성자 PM 자동 지정, 템플릿 기본 단계 또는 사용자 지정 단계 생성, 공개 범위에 따른 목록(필터·커서)·상세·멤버 목록(커서) 조회. MVP는 방법론 없음·폭포수, SW 액터만 선택 가능
  - FR-PRJ-06·09 기능 구성·템플릿(일부): 생성 시 기능 모듈 선택(Git 연동 비활성), 빈/IT 프로젝트 템플릿 기본값 제공. 관리자 템플릿 관리 화면과 설정 변경(FR-PRJ-14)은 후속
  - FR-ADM-07 공통 코드 관리 (Jira SCRUM-168): 코드 그룹(위험 수준·업무 진행 상태·요청 처리 결과·프로젝트 상태)과 코드 테이블, 관리자 정렬 순서 변경(코드 값은 고정: 추가·수정·삭제와 사용 여부 변경은 마이그레이션으로만, 감사 로그), 화면용 그룹별 코드 조회
  - FR-ADM-06 다국어 라벨 관리 (Jira SCRUM-169): 한국어·영어·번체 중국어 라벨 테이블(`i18n_labels`, 라벨 키 + 언어별 컬럼), 화면용 언어별 라벨 묶음 조회(로그인 전 공개, 번역 누락은 한국어), 관리자 라벨 등록·문구 수정(낙관적 잠금)·키/문구 검색·번역 누락 필터, 문구 변경 이력(감사 로그), 사용자별 표시 언어 저장·조회 및 저장 언어 기준 라벨 조회. 해외법인 기본값은 별도 법인 모델 확정 전 범위에서 제외
  - FR-ADM-09 에러 로그 관리 (Jira SCRUM-170) + NFR-06 패턴 마스킹 일부 (Jira SCRUM-114): 전역 예외 처리기에 도달한 미처리 예외(500)를 `error_logs`에 별도 트랜잭션으로 기록(발생 시각·메서드·경로·사용자 ID·예외 클래스·마스킹한 메시지·원인 포함 스택), 사용자에게는 공통 500만 응답, 시스템 관리자 조회(기간·유형·경로 필터, 커서, 상세), UTC 기준 1년 초과 로그의 시간별 배치 정리
  - FR-WBS-01 계층형 WBS (Jira SCRUM-107): 작업 > 하위작업 2단계 트리 조회(한 번에, 담당자 이름 포함), 작업·하위작업 등록·수정(낙관적 잠금)·삭제(연결 있으면 거부)·드래그 이동(순서·계층 변경), 상위 작업 기간을 하위작업 기간으로 자동 산출(저장값 갱신). 권한은 3.3 WBS-01(PM 전체, 개발자·QA 본인 담당 작업 수정·그 아래 하위작업 추가). '단계' 레벨 표현은 미결
  - FR-WBS-03 선후행 관계 (Jira SCRUM-118): 완료→시작 선행 작업 목록 조회·전체 교체·해제, 같은 프로젝트 작업만 허용하고 자기 참조·간접 순환을 차단. 선행 작업이 종료일을 넘긴 채 미완료이면 한국 날짜 기준 지연 일수와 후행 영향 여부를 계산. 권한은 PM 전체, 개발자·QA 본인 담당 후행 작업 변경, 프로젝트 열람 가능자는 조회
  - FR-WBS-04 마일스톤 (Jira SCRUM-108): 마일스톤 목록(목표일 순)·상세, 등록(출처 MANUAL)·이름·목표일 수정(낙관적 잠금)·삭제(연결 정보 함께 삭제, 감사 로그), 연결 작업 전체 교체(같은 프로젝트 작업만). D-day와 지연 경고(목표일 당일부터, 연결 작업 중 미완료가 있으면)를 조회 때 한국 시간 기준으로 계산(저장 안 함). 권한은 3.3 WBS-04(PM C·U·D, 그 밖 조회). 알림(FR-NTF-01)은 Sprint 3
  - FR-TSK-01 업무 CRUD (Jira SCRUM-109): 업무 = WBS 작업·하위작업. 업무 상세 조회, 유형(TASK·DEFECT)·우선순위(HIGH·MEDIUM·LOW)·완료 조건 수정(낙관적 잠금, WBS 등록 때 선택 입력 가능), 변경 이력(`task_histories`: 등록·배정·해제·일정·상세·이동·삭제, 업무별 시간순 커서 조회). 등록·담당자 배정·기간·삭제는 FR-WBS-01 API를 그대로 쓴다. 담당자 TODO와 개인 통합 일정은 `assignee_user_id` 원본을 조회하므로 배정·재배정·기간·상태 변경이 복제 없이 즉시 반영
  - FR-PRJ-04 멤버·역할 관리 (Jira SCRUM-106): 멤버 초대·역할 변경·제외(PM만), 복수 PM(역할 변경으로 추가·해제, 최소 1명), 멤버 이력, PM 재지정(활성 PM이 없을 때 시스템 관리자). 담당 업무 수는 완료 여부와 관계없이 해당 프로젝트의 담당 업무·하위 업무를 집계하며, 미완료 담당 업무가 있으면 멤버를 제외할 수 없다.
  - FR-AIR-01 일정 지연 감지 (Jira SCRUM-127): 매일 UTC cron으로 규칙 기반 계산(LLM 미사용). 마감 경과(`OVERDUE`), 진척률이 기간 경과율보다 낮음(`PROGRESS_BEHIND`), 선행 지연 전파(`PREDECESSOR_DELAY`), 마일스톤 지연·예상(`MILESTONE_AT_RISK`)을 `risk_analysis_runs`·`risk_detections`에 저장. AI 진척률 추정은 미사용. 조회 API·점수·알림·병목·편중은 후속
  - FR-DOC-09 파일 메뉴·개인 파일 (Jira SCRUM-206): 파일 메뉴용 내 프로젝트 목록(멤버·FILE 기능·보관 아님, `pm`·`canUpload`), 개인 파일 업로드·목록(커서)·다운로드·소프트 삭제·폴더 만들기·폴더 이동. 소유자 본인만 다루고 남의 파일·폴더는 404. 시스템 관리자도 개인 파일을 쓰지만 프로젝트 목록은 404. 저장·암호화·크기 제한은 프로젝트 파일과 같고 사람당 전체 용량 제한은 없다
  - FR-DOC-09 파일 기능 (Jira SCRUM-207, 구 SCRUM-208·209·210 포함): 프로젝트·개인 파일 목록에 검색 `q`·정렬 `sort`·종류 `type`·즐겨찾기 `favorite` 조건과 항목별 `favorite`, 즐겨찾기 켜기·끄기(사람별·멱등), 폴더 이름 바꾸기·삭제(안의 파일은 폴더 없음, 하위 폴더는 상위로), 파일 복사(프로젝트 → 내 파일, 내 파일 → 프로젝트, 프로젝트 → 다른 프로젝트, 새 저장 키로 다시 암호화, requestId 멱등)
  - FR-KB-03 AI KB 질문 응답 (Jira SCRUM-143): 질문을 받아 질문자가 볼 수 있는 지식 허브의 승인된 버전에서 근거 문서(최대 5건)를 찾고, aiserver가 그 문서만으로 답(3~6문장)을 만들어 근거 문서 링크 정보와 함께 돌려준다. 근거가 없으면 AI를 부르지 않고 '관련 문서 없음'으로 답한다. AI 호출은 28초까지만 기다린다(NFR-03). 지식사전·게시글·허브에 등록하지 않은 회의록 검색과 질문·답 저장은 후속
- 기술 stack: Java 17, Spring Boot 4.1.2 (Web MVC, Security, Data JPA, Data Redis, Validation, Flyway), jjwt 0.13, PostgreSQL, Redis 7.4

## 2. 개발 환경

| 항목 | 요구사항 |
|---|---|
| JDK | 17 |
| Build | Gradle Wrapper 9.8.2 (저장소에 포함) |
| DB | PostgreSQL (운영은 회사 제공 DB, NFR-16). 버전은 회사 DB 확정 후 기록 |
| 세션 저장소 | Redis 7.4 (`compose.yaml`로 함께 기동) |
| Container | Docker, Docker Compose v2 |
| 테스트 | 외부 서비스 불필요 (H2 PostgreSQL 호환 모드 + 메모리 세션 저장소) |

## 3. 설치·실행·검증

Windows는 `gradlew.bat`을 쓴다.

```
./gradlew test             # 단위 테스트(src/test/unit). 성공 기준: BUILD SUCCESSFUL, 실패 0건
./gradlew integrationTest  # 통합 테스트(src/test/integration). 성공 기준 같음
./gradlew check            # 단위 + 통합 + 커버리지 리포트(CI와 같은 기준)
./gradlew bootJar    # 성공 기준: build/libs/CoreviaAI_BE-0.0.1-SNAPSHOT.jar 생성
```

Docker Compose로 실행 (BE + Redis):

```
cp .env.example .env   # 값 채우기 (아래 4절)
docker compose up -d --build
docker compose logs -f corevia-be   # 성공 기준: "Started CoreviaAiBeApplication" 로그
```

로컬에서 `bootRun`으로 실행할 때는 Redis만 띄우고 환경변수를 셸에 설정한다.

```
docker compose up -d redis
./gradlew bootRun
```

- format·lint: 아직 도구가 없다(checkstyle·spotless 미도입). CI 구성 시 추가 필요.
- DB 스키마는 기동 시 Flyway가 적용하고, Hibernate는 `ddl-auto=validate`로 엔티티와 스키마가 맞는지만 확인한다.

## 4. 설정과 환경

| 환경변수 | 필수 | 의미 | 예시 형식 |
|---|---|---|---|
| `DB_URL` | 필수 | PostgreSQL JDBC URL | `jdbc:postgresql://<host>:5432/<db>` |
| `DB_USERNAME` / `DB_PASSWORD` | 필수 | DB 계정 | |
| `JWT_SECRET` | 필수 | JWT 서명 키. Base64, 디코딩 후 32바이트 이상 | `openssl rand -base64 48` 결과 |
| `AUTH_COOKIE_SECURE` | 선택(기본 true) | 쿠키 Secure 속성. HTTPS가 아닌 로컬에서만 false | `true` |
| `REDIS_HOST` / `REDIS_PORT` | 선택(기본 localhost/6379) | Redis 주소. compose에서는 자동 설정 | |
| `BE_PORT` | 선택(기본 8001) | compose가 호스트에 여는 포트 | |
| `INITIAL_ADMIN_LOGIN_ID` / `_PASSWORD` / `_NAME` | 최초 1회 | 시스템 관리자가 없을 때 첫 관리자 생성. 생성 후 비워 둔다 | 비밀번호는 영문·숫자·특수문자 포함 8자 이상 |
| `AI_LLM_BASE_URL` | AI 기능 사용 시 필수 | LLM 서버 주소. OpenAI 호환 `POST {주소}/chat/completions`의 앞부분이며 `/chat/completions`는 붙이지 않는다. 비어 있으면 AI 기능은 503 `AI_NOT_READY` | `https://api.bizrouter.ai/v1` |
| `AI_LLM_MODEL` | AI 기능 사용 시 필수 | 기본 모델 코드. 초안 생성(WBS·회의록·업무일지 등)에 쓴다. 현재 키로 쓸 수 있는 모델은 `openai/gpt-6.2-sol`, `anthropic/claude-haiku-5.5` 두 개다 | `openai/gpt-6.2-sol` |
| `AI_LLM_FAST_MODEL` | 선택 | 빠른 응답용 경량 모델 코드. 같은 주소·키로 호출한다. 어떤 기능이 쓸지는 `app.ai.fast-model.features`(현재 `KB_ANSWER`·`CHAT_ASSISTANT`)로 정하고, 비우면 `AI_LLM_MODEL`을 쓴다(NFR-09, MVP는 설정으로 고정) | `anthropic/claude-haiku-5.5` |
| `AI_LLM_API_KEY` | 서버가 요구할 때 | LLM API 키. 있으면 `Authorization: Bearer`로 보낸다. 코드·로그·문서·테스트에 남기지 않는다 | |
| `AI_RAG_ENABLED` | 선택(기본 false) | KB 의미 검색(RAG, FR-KB-03) 사용 여부. false면 키워드 검색만 쓴다. true로 켜려면 DB에 pgvector 확장이 있어야 하고 아래 임베딩 값이 필요하다 | `false` |
| `AI_EMBEDDING_MODEL_DIR` / `AI_EMBEDDING_MODEL_SHA256` / `AI_EMBEDDING_MODEL_DATA_SHA256` / `AI_EMBEDDING_TOKENIZER_SHA256` | 의미 검색 사용 시 | bge-m3 ONNX 모델 폴더(`model.onnx`, `model.onnx_data`, `tokenizer.json`)와 파일별 SHA-256. 해시가 다르면 모델을 불러오지 않는다. 모델 파일은 git에 넣지 않는다 | `sha256sum model.onnx` 결과 |

- 로컬은 `.env`(커밋 금지, `.gitignore` 등록)로 주입한다. 저장소에는 값이 없는 `.env.example`만 둔다.
- 테스트 설정은 `src/test/integration/resources/application-test.properties` (테스트 전용 키, 운영 비밀값 아님).
- 운영 secret 관리·rotation 책임: 미정. 배포 가이드(NFR-16) 수령 후 결정 필요. `JWT_SECRET`을 바꾸면 발급된 모든 토큰이 무효가 되어 전원 재로그인한다.

### 최초 관리자 계정

비밀번호를 코드·SQL에 남기지 않기 위해, 시스템 관리자가 한 명도 없을 때만 `INITIAL_ADMIN_*` 값으로 첫 관리자를 만든다. 이 계정은 첫 로그인 후 비밀번호를 바꿔야 다른 기능을 쓸 수 있다. 관리자가 이미 있으면 값이 남아 있어도 무시한다.

## 5. 구조와 Architecture

WebUI_BE의 `authserver / erpweb / global` 구성을 따른다. 인증 서버(`authserver`)는 이후 사내 SSO로 교체될 수 있으므로 업무 모듈과 분리한다. AI 기능(`aiserver`)은 별도 FastAPI 서버(CoreviaAI_AI) 코드를 Java로 옮겨 이 애플리케이션 안의 모듈로 둔다.

```
org.wonik
├─ CoreviaAiBeApplication
├─ authserver/                       인증 서버 (로컬 ID/PW). 사내 SSO 도입 시 교체 대상
│  ├─ domain/auth
│  │  ├─ controller                  AuthController, MyPasswordController, AdminPasswordController
│  │  ├─ authenticator               CredentialAuthenticator(인터페이스) + LocalCredentialAuthenticator
│  │  ├─ service                     AuthService(로그인·재발급·로그아웃), PasswordService
│  │  ├─ session                     AuthSessionStore(인터페이스) + RedisAuthSessionStore, AuthSessionProperties
│  │  ├─ policy                      LoginLockPolicy(5회), PasswordPolicy
│  │  ├─ loginhistory                로그인 시도 기록 (append-only)
│  │  ├─ bootstrap                   최초 관리자 생성
│  │  └─ dto
│  ├─ domain/credential              LocalCredential(local_credentials): 비밀번호 해시·실패 횟수·잠금·변경 강제
│  └─ security                       AuthServerSecurityConfig, AuthSessionLoginResolver, AuthSessionTerminator
├─ aiserver/                         AI 모듈. FastAPI(CoreviaAI_AI) 코드를 Java로 옮기는 중. 업무 모듈을 import하지 않는다
│  ├─ llm                            LLM 호출 부품: LlmClient(인터페이스), WixAiLlmClient(Wix AI 호출, timeout·재시도, 사용 토큰 로그), AiLlmProperties(app.ai.llm.*)
│  ├─ rag                            의미 검색 부품(FR-KB-03, document_chunks): TextChunker(글 자르기), EmbeddingClient(임베딩 약속), DisabledDocumentChunkIndex(기본값: 꺼짐), OnnxEmbeddingClient(bge-m3를 ONNX로 실행, 켰을 때만), AiEmbeddingProperties(app.ai.embedding.*), ModelFileVerifierModelFileVerifier(모델 파일 SHA-256 확인), PgVectorDocumentChunkIndex(document_chunks 저장·검색, pgvector, 켰을 때만)
│  │  └─ api                         업무 모듈에 공개하는 계약: DocumentChunkIndex + record(AiChunkDocument·AiChunkHit·AiChunkSourceType)
│  ├─ domain/wbs
│  │  ├─ api                         업무 모듈에 공개하는 계약: WbsDraftGenerator + 요청·응답 record(AiWbs*, 02. AI 생성 API 형태)
│  │  ├─ service                     LlmWbsDraftGenerator: 질문(WbsPromptBuilder) → LLM 호출 → 답 읽기 → 공수 반올림 → 결과 검사를 순서대로 실행(읽기·반올림·검사 규칙은 policy)
│  │  └─ policy                      WBS 초안 규칙: WbsDraftResponseParser(답 읽기), WbsDraftResultNormalizer(공수 반올림), WbsDraftResultValidator(결과 검사)
│  ├─ domain/kb
│  │  ├─ api                         업무 모듈에 공개하는 계약: KbAnswerGenerator + 요청·응답 record(AiKbAnswerRequest·AiKbDocument·AiKbAnswerResult)
│  │  ├─ service                     LlmKbAnswerGenerator: 질문(KbPromptBuilder) → LLM 호출(KB_ANSWER, 28초 제한) → 답 읽기·검사를 순서대로 실행
│  │  └─ policy                      KbAnswerResponseParser(답 읽기·검사: 형식 오류·빈 답·요청에 없는 문서 번호·길이 초과는 502)
│  └─ domain/meeting
│     ├─ api                         업무 모듈에 공개하는 계약: MeetingSummaryGenerator + 요청·응답 record(AiMeeting*)
│     ├─ service                     LlmMeetingSummaryGenerator: 질문(MeetingPromptBuilder) → LLM 호출(MEETING_SUMMARY) → 답 읽기 → 결과 정리 → 결과 검사를 순서대로 실행(읽기·정리·검사 규칙은 policy)
│     └─ policy                      회의록 규칙: MeetingSummaryResponseParser(답 읽기), MeetingSummaryResultNormalizer(공백·중복 정리, 멤버가 아닌 담당자 비움), MeetingSummaryResultValidator(결과 검사)
├─ coreviaai_be/                     업무 모듈
│  ├─ domain/department              Department(departments): 부서 계층(parentId). 사용자 소속·이후 프로젝트 주관 부서의 기준
│  ├─ common/web                     CoreviaExceptionHandler: 업무 모듈 전체의 동시 수정 충돌 → 409 (authserver 응답은 그대로)
│  ├─ domain/project                 프로젝트 (FR-PRJ-01, FR-PRJ-04)
│  │  ├─ controller                  ProjectController(생성·목록·상세·단계), ProjectMemberController(멤버·이력·PM 추가·해제)
│  │  ├─ service                     ProjectCreationService(생성), ProjectQueryService(목록·상세·단계), ProjectMemberService(멤버·이력·복수 PM), ProjectPmService(관리자 PM 재지정)
│  │  ├─ policy                      ProjectCreationPolicy(생성 규칙), ProjectMemberPolicy(멤버·역할·PM 최소 인원 규칙), ProjectAccessPolicy(조회 404·PM 전용 403), ProjectVisibilityPolicy(공개 범위·경영진 소속 범위)
│  │  ├─ service                     ProjectCreationService(템플릿 기본값 또는 요청 단계 생성) + ProjectPhaseService(단계 CRUD·순서)
│  │  ├─ entity                      Project, ProjectActorAssignment, ProjectMember, ProjectMemberHistory, ProjectPhase, type/(enum)
│  │  └─ dto                         request / response
│  ├─ domain/code                    공통 코드(FR-ADM-07, code_groups·codes): CodeGroup, CommonCode, 화면용 조회 CodeController(/api/codes/{groupCode})·CodeQueryService
│  ├─ domain/i18n                    다국어 라벨(FR-ADM-06, i18n_labels): I18nLabel, LabelLanguage(표시 언어 결정), 화면용 묶음 LabelController(/api/i18n/labels)·LabelBundleService
│  ├─ domain/aiagent                 챗봇 AI Agent 연동 계약(SCRUM-204): AiAgentService(챗봇이 부르는 창구), command/(AgentRequest·AgentMessage·AgentPageContext), result/(AgentResult·AgentOutcome·AgentIntent·AgentSource·AgentSourceType·AgentPendingAction), AgentProgressListener·AgentStage(진행 상태). 구현은 domain/assistant의 ToolCallingAiAgentService(Spring AI @Tool 도구 호출)
│  ├─ domain/risk                    일정 지연 감지(FR-AIR-01): RiskAnalysisRunner·DelayDetectionService, policy/(Overdue·ProgressBehind·PredecessorDelay·MilestoneAtRisk), DelayRiskAnalysisScheduler
│  ├─ domain/wbs                     WBS·일정·업무 (FR-WBS-01 계층형 WBS, FR-WBS-04 마일스톤, FR-PRJ-07 AI 초안 생성·반영, FR-TSK-01 업무 상세·변경 이력)
│  │  ├─ controller                  WbsTaskController(트리 조회·등록·수정·이동·삭제), TaskController(업무 상세·상세 필드 수정·변경 이력), MilestoneController, WbsAiDraftController(초안 생성·승인 반영)
│  │  ├─ service                     WbsTaskService(직접 편집·상위 기간 산출), TaskDetailService(업무 상세), TaskHistoryRecorder(변경 이력 기록, 모든 쓰기 경로가 사용), WbsTreeReader(트리 조립), WbsDraftGenerationService(AI 호출·토큰 발급), WbsDraftApplyService(토큰 소비·반영), WbsDraftContextReader, WbsItemWriter
│  │  ├─ policy                      WbsTaskAccessPolicy(공개 범위·WBS 기능·프로젝트 행 잠금), WbsEditor(역할별 변경 권한), WbsTaskRules(기간·담당자), WbsDraftAccessPolicy(PM·단계 존재·WBS 기능), WbsDraftValidator(참조·기간·순환·담당자)
│  │  ├─ client                      WbsDraftAiClient: 도메인 입력·결과 ↔ aiserver 계약(`aiserver.domain.wbs.api`) 변환
│  │  ├─ drafttoken                  WbsDraftTokenStore(인터페이스) + RedisWbsDraftTokenStore: 1회용 draftToken
│  │  ├─ entity                      WbsTask, TaskHistory, WbsDependency, Milestone, MilestoneTask, TaskDetails(기본 필드), TaskAttributes(상세 필드), TaskSnapshot(이력용 전·후 값), type/(enum)
│  │  └─ dto                         request / response (service/command·result는 서비스 입출력)
│  ├─ domain/admin                   관리자 콘솔 (FR-ADM-02, FR-ADM-06, FR-ADM-07, FR-ADM-09)
│  │  ├─ controller                  AdminUserController, AdminDepartmentController, AdminProjectController(PM 재지정), AdminCodeController(공통 코드), AdminLabelController(다국어 라벨), AdminErrorLogController(에러 로그 조회)
│  │  ├─ service                     AdminUserService, AdminDepartmentService, AdminCodeService, AdminLabelService, AdminErrorLogService
│  │  │  ├─ command                  서비스 입력 (요청 DTO와 분리)
│  │  │  └─ result                   서비스 결과 (응답 DTO는 컨트롤러에서 변환)
│  │  └─ dto                         request / response
│  ├─ domain/personalfile            개인 파일(SCRUM-206·207): PersonalFileController(/api/me/files), PersonalFileService(소유자 본인만, 저장은 global.storage), UserFile·UserFileFolder·UserFileFavorite, OwnPersonalFileReader(복사 원본 읽기). 파일 메뉴 프로젝트 목록은 domain/project의 FileMenuProjectController·FileMenuProjectService
│  ├─ common/file                    파일 복사 공통 계약(SCRUM-207): FileCopyRequest·FileCopyCommand(본문 검사), 원본 읽기 인터페이스 ProjectFileSourceReader(구현 ProjectFileAccess)·PersonalFileSourceReader(구현 OwnPersonalFileReader). 프로젝트·개인 파일 도메인이 서로 import하지 않게 한다
│  ├─ domain/kb                      지식 허브 질문 응답 (FR-KB-03, SCRUM-143)
│  │  ├─ controller                  KbQaController(POST /api/kb/qa)
│  │  ├─ service                     KbQaService(근거 찾기 → AI 호출 → 근거 연결 → 감사 로그), KbEvidenceFinder(의미 검색 → 없으면 키워드 검색, 근거 문서 5건 이내), KbChunkSyncService(승인 버전과 의미 검색 색인 맞추기)
│  │  ├─ policy                      KbKeywordExtractor(질문에서 검색 단어 추출), KbMarkdownCleaner(색인 전 이미지 표시 제거)
│  │  ├─ scheduler                   KbChunkSyncScheduler(의미 검색을 켰을 때만 5분마다 색인 동기화, 전용 스레드)
│  │  └─ dto                         request / response (service/result는 서비스 결과)
│  └─ security                       CoreviaSecurityConfig
└─ global/                           공통. authserver·coreviaai_be를 import하지 않는다
   ├─ user                           User(users): 사람·조직 정보(소속 부서·직무 포함). authserver·업무 모듈이 함께 사용
   ├─ audit                          AuditLog(audit_logs), AuditLogger, AuditActor: 감사 로그. 변경과 같은 트랜잭션에서 기록
   ├─ errorlog                       ErrorLog(error_logs), ErrorLogRecorder(REQUIRES_NEW 기록), StackTraceFormatter: 미처리 예외 에러 로그
   ├─ jwt                            JwtTokenProvider, AuthCookieManager, JwtProperties, LoginUser(principal)
   ├─ security                       JwtAuthenticationFilter, LoginSessionResolver·UserSessionTerminator(인터페이스), ApiSecuritySupport
   ├─ common/type                    SystemRole
   ├─ common/entity                  BaseTimeEntity (createdAt·updatedAt, UTC Instant)
   ├─ common/exception               ErrorCode, CustomException, GlobalExceptionHandler(최종 Exception 처리 → 공통 500 + 에러 로그)
   ├─ common/masking                 SensitiveValueMasker: 비밀 키 값·JWT·Bearer·DB 상세 값·이메일·전화·주민번호 패턴 마스킹(NFR-06)
   ├─ common/response                ApiResponse
   ├─ common/pagination              CursorCodec, CursorPageRequest, CursorPage (커서 목록)
   ├─ common/time                    BusinessCalendar: 업무 날짜 기준 시간대(Asia/Seoul)와 Clock 기준 '오늘'
   └─ config                         Clock, JPA auditing, PasswordEncoder, 401/403 JSON 응답, AuditActor 인자 주입(web)
```

- 의존 방향: `authserver → global`, `coreviaai_be → global`, `aiserver → global`, `coreviaai_be → aiserver.*.api`(공개 계약만). aiserver는 업무 모듈을, 업무 모듈은 aiserver 구현 패키지를 import하지 않는다. 기능별 AI 요청·응답 타입은 global이 아니라 aiserver 계약 패키지에 둔다. 업무 코드는 인증 결과를 `@AuthenticationPrincipal LoginUser`(global)로만 받고 `authserver`를 import하지 않는다. 그래서 SSO로 바뀌면 `authserver`만 교체하면 된다.
- 인증 방식 분리는 두 단계로 되어 있다: 패키지 단위(`authserver` 교체)와, 같은 서버 안에서 자격 증명 확인만 바꾸는 `CredentialAuthenticator` 구현체 교체.
- 보안 체인은 경로를 소유한 모듈이 갖는다(WebUI_BE ADR-0007 방식).
  - `@Order(1)` `authserver.security.AuthServerSecurityConfig`: `/api/auth/**`, `/api/users/me/password`, `/api/admin/users/*/password-reset`
  - `@Order(2)` `coreviaai_be.security.CoreviaSecurityConfig`: 나머지 `/api/**` (로그인 필수, `/api/admin/**`은 시스템 관리자, `/api/projects/**`은 일반 사용자·경영진만. 시스템 관리자는 프로젝트 데이터 접근 불가)
  - 마지막 `global.config.security.WebSecurityConfig`: 위에 속하지 않는 경로는 모두 거부(`/error`만 허용)
  - 공통 설정과 JWT 필터는 `global.security`에 있고, 세션 확인은 `LoginSessionResolver` 인터페이스로만 한다. 구현(`AuthSessionLoginResolver`, Redis 세션)은 authserver에 있어 SSO 교체 시 이것만 바꾸면 업무 체인은 그대로 쓴다.
- 사용자와 로그인 정보 분리: 사람·조직 정보(`users`, `global.user`)와 로컬 ID/PW 로그인 정보(`local_credentials`, `authserver.domain.credential`)를 나눴다. `LocalCredential`은 `User`와 JPA 연관관계 없이 `user_id`만 갖는다. SSO로 바꾸면 `local_credentials` 테이블과 `authserver`만 제거하고, `users`와 이를 참조하는 업무 데이터는 그대로 둔다. FR-ADM-02의 사용자 추가는 `users` 생성(업무 모듈) + 임시 비밀번호 발급(authserver 관리자 초기화 API) 두 단계가 된다.
- 관리자 기능의 계층: 컨트롤러는 요청 DTO를 command로 바꿔 서비스에 넘기고, 서비스 결과(result)를 응답 DTO로 바꾼다. 감사 로그 행위자(`AuditActor`)는 `AuditActorArgumentResolver`가 로그인 사용자와 접속 IP로 채운다.
- 세션 끊기: 관리자가 역할을 바꾸거나 계정을 비활성화하면 업무 모듈이 `UserSessionTerminator`(global)를 호출하고, authserver 구현(`AuthSessionTerminator`)이 Redis 세션을 지운다. 세션에 저장된 역할로 인가하므로 기존 세션을 끊어야 바뀐 권한이 즉시 적용된다. 업무 모듈은 authserver를 import하지 않는다.
- ADR: 아직 없음. 세션+JWT 인증 방식과 이 패키지 구성은 ADR로 남길 대상이다(팀 결정 필요).

## 6. API

- API 명세 위치: Confluence CoreviaAI [API 명세서](https://jnu-team-aaptc1y6.atlassian.net/wiki/spaces/CoreviaAI/folder/12877843) (공통 규약은 `00. 공통 규약`, 관리 API는 `BE_API/02. 관리`). 이 절은 요약이다.
- 응답 형식: `{"success": bool, "response": ..., "error": {"message": "...", "status": 400}}`

| Method | Path | 인증 | 설명 |
|---|---|---|---|
| POST | `/api/auth/login` | 불필요 | `{loginId, password}` → 쿠키 발급, 계정 정보 응답 |
| POST | `/api/auth/refresh` | RefreshToken 쿠키 | AccessToken 재발급 |
| POST | `/api/auth/logout` | 불필요(있으면 세션 종료) | 세션 삭제, 쿠키 만료 |
| GET | `/api/auth/me` | 필요 | 내 계정 정보 (`mustChangePassword` 포함) |
| PATCH | `/api/users/me/password` | 필요 | `{currentPassword, newPassword}` → 성공 시 모든 세션 종료, 재로그인 |
| POST | `/api/admin/users/{userId}/password-reset` | SYSTEM_ADMIN | 임시 비밀번호 발급(응답에 1회), 잠금 해제, 대상 사용자 세션 종료, 감사 로그(`PASSWORD_RESET`) 기록 |
| GET | `/api/admin/users` | SYSTEM_ADMIN | 사용자 목록(커서). `cursor`, `size`, `departmentId`, `status`, `systemRole`, `keyword` |
| GET | `/api/admin/users/{userId}` | SYSTEM_ADMIN | 사용자 상세 |
| POST | `/api/admin/users` | SYSTEM_ADMIN | 사용자 추가. 비밀번호는 이어서 password-reset으로 발급 |
| PATCH | `/api/admin/users/{userId}` | SYSTEM_ADMIN | 이름·부서·직무 수정(보낸 값으로 덮어씀) |
| PATCH | `/api/admin/users/{userId}/system-role` | SYSTEM_ADMIN | 역할 변경 + 대상 세션 종료 |
| PATCH | `/api/admin/users/{userId}/status` | SYSTEM_ADMIN | 활성·비활성. 비활성 시 대상 세션 종료 |
| GET | `/api/admin/users/{userId}/histories` | SYSTEM_ADMIN | 변경 이력(감사 로그, 커서) |
| GET | `/api/admin/departments` | SYSTEM_ADMIN | 부서 목록(커서, id 오름차순). `cursor`, `size`, `status` |
| POST | `/api/admin/departments` | SYSTEM_ADMIN | 부서 추가 |
| PATCH | `/api/admin/departments/{departmentId}` | SYSTEM_ADMIN | 이름 변경·상위 부서 이동 |
| PATCH | `/api/admin/departments/{departmentId}/status` | SYSTEM_ADMIN | 활성·비활성 |
| GET | `/api/admin/code-groups` | SYSTEM_ADMIN | 공통 코드 그룹 목록(id 오름차순, 페이지 없음) |
| GET | `/api/admin/code-groups/{groupCode}/codes` | SYSTEM_ADMIN | 그룹의 코드 전체(사용 안 함 포함, 정렬 순서) |
| PATCH | `/api/admin/code-groups/{groupCode}/codes/{code}` | SYSTEM_ADMIN | 정렬 순서(`sortOrder`) 변경. 코드 추가·수정·삭제와 사용 여부 변경 API는 없음(마이그레이션으로만). 감사 로그 `CODE_CHANGED` |
| GET | `/api/codes/{groupCode}` | 로그인 사용자 | 화면용 사용 중 코드 목록(코드·라벨 키·정렬 순서) |
| GET | `/api/admin/i18n/labels` | SYSTEM_ADMIN | 다국어 라벨 목록(커서, id 오름차순). `cursor`, `size`, `keyword`(라벨 키·한국어 문구 부분 일치), `missing`(`en`·`zh-TW` 번역 누락만) |
| POST | `/api/admin/i18n/labels` | SYSTEM_ADMIN | 라벨 등록(`labelKey`, `textKo` 필수, `textEn`·`textZhTw` 선택). 같은 키 409. 감사 로그 `I18N_LABEL_CREATED` |
| PATCH | `/api/admin/i18n/labels/{labelId}` | SYSTEM_ADMIN | 문구 수정(세 언어 덮어쓰기 + `version`, 다르면 409). 라벨 키 변경·삭제 API 없음. 바뀐 언어마다 감사 로그 `I18N_LABEL_CHANGED` |
| GET | `/api/admin/error-logs` | SYSTEM_ADMIN | 에러 로그 목록(커서, 최신순, 스택 제외). `cursor`, `size`, `from`(포함)·`to`(제외) ISO-8601 UTC, `errorType`(예외 클래스 정확히 일치), `apiPath`(경로 앞부분 일치). from ≥ to면 400 `INVALID_PERIOD` |
| GET | `/api/admin/error-logs/{errorLogId}` | SYSTEM_ADMIN | 에러 로그 상세(마스킹된 스택 트레이스 포함). 없으면 404 `ERROR_LOG_NOT_FOUND`. 수정·삭제 API 없음 |
| GET | `/api/i18n/labels` | 불필요(공개) | 화면용 라벨 묶음 `{lang, labels: {키: 문구}}`. 언어 `lang` → `Accept-Language` → ko, 번역 누락은 한국어. 비밀번호 변경 강제 세션도 허용 |
| GET·PUT | `/api/me/language` | 로그인 사용자 | 본인의 저장 언어(`ko`·`en`·`zh-TW`, null이면 ko) 조회·변경. PUT은 `version` 낙관적 잠금과 감사 로그를 사용 |
| GET | `/api/me/language/labels` | 로그인 사용자 | 저장된 사용자 언어로 라벨 묶음 조회. 응답은 `no-store` |
| GET | `/api/projects/creation-options` | USER·EXECUTIVE | 생성 화면 ②·③·④ 선택지(템플릿 기본값, 운영 방식, 부서 유형별 액터, 기능 모듈. `enabled`·`required`) |
| GET | `/api/projects/code-availability` | 활성 USER | `?code=` 코드 중복 확인(대문자로 정규화한 코드와 `available`) |
| POST | `/api/projects` | 활성 USER | 프로젝트 생성. `template`·`features`·`departmentIds`(0~N) 필수 형식, 기간·`phases` 선택. `phases` 생략 시 템플릿 기본값, 빈 배열이면 0개, 값이 있으면 사용자 정의 단계 생성. 생성자 PM 자동 지정, 감사 로그(`PROJECT_CREATED`). 응답은 상세 |
| GET | `/api/projects` | USER·EXECUTIVE | 프로젝트 목록(커서, id 내림차순). `cursor`, `size`, `status`, `departmentId`(주관 부서 중 하나), `pmUserId`(PM 중 한 명). 항목의 `departments`·`pms`는 배열. 공개 범위 밖은 제외 |
| GET | `/api/projects/{projectId}` | USER·EXECUTIVE | 상세(운영 방식과 무관한 공통 정보: 기본 정보·템플릿·운영 방식·주관 부서·PM 목록·지정 액터·기능 구성). 볼 수 없으면 404 |
| GET | `/api/projects/{projectId}/members` | USER·EXECUTIVE | 멤버 목록(커서, id 오름차순 = 등록순). `cursor`, `size`. 공개 범위는 상세와 같음. 항목에 해당 프로젝트의 완료 업무를 포함한 `assignedTaskCount` |
| POST | `/api/projects/{projectId}/members` | PM | 멤버 초대(한 번에 최대 100명). 이미 멤버가 있으면 전체 거부(409 `ALREADY_PROJECT_MEMBER`) |
| PATCH | `/api/projects/{projectId}/members/{userId}/role` | PM | 역할 변경. `PM`으로 바꾸면 PM 추가, PM을 다른 역할로 바꾸면 PM 해제(마지막 PM이면 409 `LAST_PM_REQUIRED`). 같은 역할이면 변경·이력 없음 |
| DELETE | `/api/projects/{projectId}/members/{userId}` | PM | 멤버 제외. 마지막 PM·게이트 승인자는 409 |
| GET | `/api/projects/{projectId}/members/histories` | USER·EXECUTIVE | 멤버 이력(커서, id 내림차순). 공개 범위는 상세와 같음 |
| PUT | `/api/admin/projects/pm` | SYSTEM_ADMIN | PM 재지정(활성 PM이 하나도 없을 때만). `projectCode`, `newPmUserId`. 응답은 재지정 후 PM 목록(`pms`) |
| POST | `/api/projects/{projectId}/complete` | PM | 프로젝트 완료(SCRUM-133). `{version}` → 200 상세(`status=COMPLETED`, version +1). 완료되지 않은 말단 업무가 있으면 409 `PROJECT_HAS_ACTIVE_TASKS`, version 불일치 409 `CONCURRENT_MODIFICATION`. 이미 완료면 version을 보지 않고 현재 상세. 감사 로그 `PROJECT_COMPLETED` |
| POST | `/api/projects/{projectId}/reopen` | PM | 완료한 프로젝트를 다시 진행(SCRUM-133). `{version}` → 200 상세(`status=IN_PROGRESS`, version +1). 완료 상태가 아니면 바꾸지 않고 현재 상세. 감사 로그 `PROJECT_REOPENED` |
| GET | `/api/projects/{projectId}/phases` | USER·EXECUTIVE | 사용자 정의 단계·게이트를 순서대로 조회. 공개 범위는 상세와 같고 단계가 없으면 빈 배열 |
| POST | `/api/projects/{projectId}/phases` | PM | 단계 추가(최대 20개) |
| PATCH | `/api/projects/{projectId}/phases/{phaseId}` | PM | 단계 이름 변경 |
| PUT | `/api/projects/{projectId}/phases/order` | PM | 전체 단계 순서 변경 |
| DELETE | `/api/projects/{projectId}/phases/{phaseId}` | PM | 단계 삭제. WBS에서 참조 중이면 409(phase 연결 도입 후) |
| GET | `/api/projects/{projectId}/wbs/tasks` | USER·EXECUTIVE | WBS 트리(작업 표시 순서, 각 작업 아래 하위작업). 공개 범위는 상세와 같음, WBS 기능을 끄면 404 `FEATURE_DISABLED` |
| POST | `/api/projects/{projectId}/wbs/tasks` | PM · 개발자·QA(담당 작업 하위) | 작업(`parentTaskId` 없음)·하위작업 등록. 최상위 작업의 `phaseId`는 같은 프로젝트 단계여야 하며 생략 시 첫 단계, 하위작업은 상위 단계 상속. 응답은 `taskId`와 바뀐 뒤 트리 |
| PATCH | `/api/projects/{projectId}/wbs/tasks/{taskId}` | PM · 개발자·QA(본인 담당) | 이름·설명·담당자(PM만)·기간·예상 공수·최상위 작업 단계 덮어쓰기. `version` 불일치 409 |
| PUT | `/api/projects/{projectId}/wbs/tasks/{taskId}/position` | PM | 드래그 이동: `parentTaskId`(null=최상위), `index`(0부터), `version` |
| DELETE | `/api/projects/{projectId}/wbs/tasks/{taskId}` | PM | 삭제. 하위작업·선후행·마일스톤 연결이 있으면 409 `WBS_TASK_IN_USE`. 변경 이력은 남고 `DELETED` 이력 추가 |
| GET | `/api/projects/{projectId}/wbs/tasks/{taskId}/predecessors` | USER·EXECUTIVE | 완료→시작 선행 작업 목록과 현재 날짜 기준 지연 일수·후행 영향 여부 |
| PUT | `/api/projects/{projectId}/wbs/tasks/{taskId}/predecessors` | PM · 개발자·QA(본인 담당) | `predecessorTaskIds` 전체 교체. 빈 배열은 모두 해제, 다른 프로젝트·자기 참조 400, 순환 400 |
| GET | `/api/projects/{projectId}/tasks/{taskId}` | USER·EXECUTIVE | 업무 상세(WBS 항목 필드 + 유형·우선순위·완료 조건·완료 시각·칸반 컬럼·상태 변경 시각·등록자). 공개 범위는 WBS와 같음, WBS·칸반 둘 다 꺼야 404 `FEATURE_DISABLED` |
| PATCH | `/api/projects/{projectId}/tasks/{taskId}` | PM · 개발자·QA(본인 담당) | 유형·우선순위·완료 조건 덮어쓰기. `version`(WBS 수정과 공유) 불일치 409 |
| PATCH | `/api/projects/{projectId}/tasks/{taskId}/progress` | PM · 개발자·QA(본인 담당) | 진척률 0~100 수정. 하위작업이 있으면 상위 작업은 직접 수정 불가, 예상 공수 가중 평균으로 자동 갱신 |
| GET | `/api/projects/{projectId}/tasks/{taskId}/histories` | USER·EXECUTIVE | 업무 변경 이력(커서, id 오름차순 = 시간순). `activityType`, `before`·`after`(JSON), `actor`, `occurredAt` |
| GET | `/api/projects/{projectId}/board` | USER·EXECUTIVE | 칸반 보드: 컬럼(표시 순서)과 컬럼별 카드(작업·하위작업, 종료일·ID 순). `assigneeUserId`로 담당자 필터(카드만 줄고 `cardCount`·`wipExceeded`는 전체 기준). 칸반 기능 꺼짐 404 |
| PUT | `/api/projects/{projectId}/board/cards/{taskId}/column` | PM · 개발자·QA(본인 카드) | 카드 이동 `{columnId, version}` → 상태 = 컬럼 상태, DONE이면 완료 시각·진척률 100. 응답 `card`·`column`·`wipWarning`(한도 초과 경고, 이동은 반영) |
| POST | `/api/projects/{projectId}/board/columns` | PM | 컬럼 추가 `{name(비우면 기본 이름), statusCategory, wipLimit}`. 맨 뒤, 프로젝트당 20개 |
| PATCH | `/api/projects/{projectId}/board/columns/{columnId}` | PM | 이름·WIP 한도 덮어쓰기(null = 기본 이름·한도 없음) |
| PUT | `/api/projects/{projectId}/board/columns/order` | PM | 컬럼 순서 `{columnIds}`(모든 컬럼을 한 번씩) |
| DELETE | `/api/projects/{projectId}/board/columns/{columnId}` | PM | 컬럼 삭제. 카드가 있으면 409 `BOARD_COLUMN_NOT_EMPTY`, 상태별 마지막 컬럼이면 409 `BOARD_COLUMN_LAST_OF_STATUS` |
| GET | `/api/projects/{projectId}/wbs/milestones` | USER·EXECUTIVE | 마일스톤 전체(목표일·ID 순, 페이지 없음, 최대 200개). 항목마다 `dDay`·`delayed`·연결/미완료 작업 수·연결 작업 요약 |
| GET | `/api/projects/{projectId}/wbs/milestones/{milestoneId}` | USER·EXECUTIVE | 마일스톤 상세(목록 항목과 같은 형식) |
| POST | `/api/projects/{projectId}/wbs/milestones` | PM | 등록: `name`, `targetDate`(프로젝트 기간 안), `taskIds`(선택, 같은 프로젝트 작업, 최대 200). 출처 MANUAL |
| PATCH | `/api/projects/{projectId}/wbs/milestones/{milestoneId}` | PM | 이름·목표일 덮어쓰기. `version` 불일치 409 |
| PUT | `/api/projects/{projectId}/wbs/milestones/{milestoneId}/tasks` | PM | 연결 작업 전체 교체(`taskIds`, 빈 배열=모두 해제, `version`). 바뀌면 version +1 |
| DELETE | `/api/projects/{projectId}/wbs/milestones/{milestoneId}` | PM | 삭제(연결 정보 함께 삭제, 작업은 남음). 감사 로그 `MILESTONE_DELETED` |
| POST | `/api/projects/{projectId}/wbs/ai-draft` | PM | AI WBS 초안 생성(저장 없음). 응답에 초안과 1회용 `draftToken`(1시간) |
| POST | `/api/projects/{projectId}/wbs/ai-draft/apply` | PM | PM이 승인·수정한 항목과 각 작업의 `phaseId`를 WBS에 반영. 생략 시 첫 단계, 다른 프로젝트 단계면 400. 응답은 tempId → 정식 ID |
| GET | `/api/me/file-projects` | USER·EXECUTIVE | 파일 메뉴용 내 프로젝트 목록(배열, 이름·id 오름차순). 활성 멤버·삭제/보관 아님·FILE 기능 켜짐. 항목 `projectId`·`code`·`name`·`pm`·`canUpload`(FILE_UPLOAD 판정, 표시용). 시스템 관리자 404 |
| GET | `/api/me/files` | 로그인 사용자(시스템 관리자 포함) | 본인 개인 파일 목록(커서, id 내림차순, 삭제 제외). `cursor`, `size` |
| POST | `/api/me/files` | 로그인 사용자(시스템 관리자 포함) | multipart 파트 `file`(필수)·`folderId`(선택, 본인 폴더). 201. 빈 파일 400 `PERSONAL_FILE_EMPTY`, 크기 초과 413 `PERSONAL_FILE_TOO_LARGE`, 남의·없는 폴더 404 `PERSONAL_FILE_FOLDER_NOT_FOUND`. 감사 로그 `FILE_UPLOADED`(대상 `PERSONAL_FILE`) |
| GET | `/api/me/files/{fileId}/download` | 로그인 사용자(시스템 관리자 포함) | 복호화한 원본(attachment, nosniff). 남의·없는·삭제된 파일 404 `PERSONAL_FILE_NOT_FOUND`. 감사 로그 `FILE_DOWNLOADED` |
| DELETE | `/api/me/files/{fileId}` | 로그인 사용자(시스템 관리자 포함) | 소프트 삭제, 200 `response=null`. 감사 로그 `FILE_DELETED` |
| GET·POST | `/api/me/files/folders` | 로그인 사용자(시스템 관리자 포함) | 본인 폴더 목록(배열, id 오름차순) · 만들기 `{name, parentId?}` 201(이름 규칙은 프로젝트 폴더와 같음, 400 `INVALID_FILE_FOLDER`) |
| PATCH | `/api/me/files/{fileId}/folder` | 로그인 사용자(시스템 관리자 포함) | `{folderId}`(null = 폴더 밖)로 이동 |
| GET | `/api/me/files`·`/api/projects/{projectId}/files` 목록 조건 | 각 목록과 같음 | SCRUM-207: `q`(이름 부분 일치, 대소문자 무시, 공백 제거 뒤 100자 이하, `%`·`_`·`\`는 글자 그대로), `sort`(`latest`·`oldest`), `type`(`pdf`·`excel`·`word`·`ppt`·`hwp`·`image`·`archive`·`other`, 마지막 확장자 기준), `favorite`(`true`·`false`). 조건은 AND, 그 밖의 값 400 `INVALID_FILE_LIST_QUERY`. 커서는 범위·조건에 묶여 다른 조건이면 400 `INVALID_CURSOR`. 항목에 요청한 사람 기준 `favorite` |
| PUT·DELETE | `/api/me/files/{fileId}/favorite` | 로그인 사용자(시스템 관리자 포함) | 즐겨찾기 켜기·끄기. 204, 멱등. 남의·없는·삭제된 파일 404 `PERSONAL_FILE_NOT_FOUND`. 감사 없음 |
| PUT·DELETE | `/api/projects/{projectId}/files/{fileId}/favorite` | 프로젝트 멤버(FILE_UPLOAD 불필요) | 즐겨찾기 켜기·끄기. 204, 사람별·멱등. 다른 프로젝트·없는·삭제된 파일 404 `PROJECT_FILE_NOT_FOUND`. 감사 없음 |
| PATCH·DELETE | `/api/me/files/folders/{folderId}` | 로그인 사용자(시스템 관리자 포함) | 이름 바꾸기 `{name}` 200 `{id, name, parentId}`(400 `INVALID_FILE_FOLDER`) · 삭제 204. 남의·없는 폴더 404 `PERSONAL_FILE_FOLDER_NOT_FOUND`. 삭제는 감사 `FILE_FOLDER_DELETED`(대상 `PERSONAL_FILE_FOLDER`, 옮긴 파일 수만) |
| PATCH·DELETE | `/api/projects/{projectId}/files/folders/{folderId}` | 멤버 + FILE_UPLOAD | 이름 바꾸기 200 · 삭제 204. 권한 확인 뒤 폴더 404 `FILE_FOLDER_NOT_FOUND`, 그 뒤 이름 규칙 400. 삭제는 폴더 행을 잠그고 안의 파일(소프트 삭제 포함)을 폴더 없음으로, 하위 폴더를 상위로 옮긴 뒤 행 삭제. 감사 `FILE_FOLDER_DELETED`(대상 `FILE_FOLDER`, 폴더 이름·옮긴 파일 수) |
| POST | `/api/projects/{projectId}/files/copies` | 멤버 + FILE_UPLOAD | `{requestId, source{space PROJECT\|PERSONAL, projectId?, fileId}, folderId}` → 201 목록 항목(`favorite=false`). 판정: 대상 접근 → FILE_UPLOAD 403 → 본문 400 `INVALID_FILE_COPY_REQUEST` → 대상 폴더 404 → 원본(프로젝트는 다운로드와 같은 판정, 개인은 본인 것만 404 `PERSONAL_FILE_NOT_FOUND`) → 413. requestId 멱등(다른 본문 409 `REQUEST_ID_CONFLICT`). 감사 `FILE_COPIED`(대상 `PROJECT_FILE`) |
| POST | `/api/me/files/copies` | 로그인 사용자 | 프로젝트 파일 → 내 파일. `source.space`는 `PROJECT`만(그 밖 400), 판정: 본문 400 → 본인 폴더 404 → 원본(시스템 관리자 404 `PROJECT_NOT_FOUND`) → 413 `PERSONAL_FILE_TOO_LARGE`. 201 PersonalFileResponse. requestId 멱등. 감사 `FILE_COPIED`(대상 `PERSONAL_FILE`, 원본 projectId·fileId만) |
| POST | `/api/kb/qa` | 로그인 사용자 | 지식 허브 질문 응답(AI). `{question}`(필수, 500자 이하) → `{found, answer, aiGenerated, sources[{registrationId, versionNo, title}]}`. 질문자가 볼 수 있는 승인된 허브 버전만 근거로 쓰고, 근거가 없으면 AI를 부르지 않고 `found=false`·`answer="관련 문서 없음"`. 응답은 저장하지 않음, 감사 로그 `AI_KB_QA_REQUESTED` |

### 인증 방식 (세션 + JWT)

1. 로그인 성공 시 Redis에 세션을 만들고, 세션 ID(`sid`)를 담은 JWT 두 개를 HttpOnly 쿠키로 내려준다.
   - `AccessToken` (10분, path `/`), `RefreshToken` (12시간, path `/api/auth`). 둘 다 브라우저 세션 쿠키, SameSite=Lax.
2. 요청마다 AccessToken 검증 → Redis 세션 존재 확인 → 세션 TTL을 30분으로 갱신. 역할·비밀번호 변경 강제 여부는 세션 값으로 판단한다.
3. 30분 동안 API 요청이 없으면 Redis 세션이 사라져 AccessToken·RefreshToken 모두 거부된다(NFR-04). 토큰 재발급(refresh)은 활동으로 치지 않는다.
4. 로그아웃·비밀번호 변경·관리자 초기화는 Redis 세션을 지워 즉시 무효화한다.

| 상황 | 응답 | FE 처리 |
|---|---|---|
| 쿠키 없음 | 401 `로그인이 필요합니다` | 로그인 화면 |
| AccessToken 만료 | 401 `인증 토큰이 만료되었습니다` | `/api/auth/refresh` 후 원 요청 재시도 |
| 세션 만료·로그아웃됨 | 401 `세션이 만료되었습니다…` | 로그인 화면 |
| 비밀번호 변경 필요 | 403 `비밀번호를 변경한 뒤…` | 비밀번호 변경 화면 |
| 권한 없음 (/api/admin/**, 시스템 관리자의 /api/projects/**) | 404 | 존재 비노출 |

### 로그인 규칙

- 없는 ID와 틀린 비밀번호는 같은 400 오류로 응답한다(계정 존재 비노출). 로그에는 구분해 남긴다.
- 5회 연속 실패 시 잠금(423). 성공하면 연속 실패 횟수 초기화. 잠금은 관리자 비밀번호 초기화로만 풀린다.
- 비활성 계정은 비밀번호가 맞을 때 403.
- 비밀번호 규칙: 영문·숫자·특수문자 각 1자 이상, 8~64자, 공백·비ASCII 불가. 대문자 필수 아님.
- CSRF: 토큰 대신 SameSite=Lax 쿠키로 막는다. FE와 BE가 nginx로 같은 origin에서 서비스된다는 전제이며, origin이 달라지면 재검토해야 한다. CORS는 설정하지 않았다(same-origin).
- pagination·idempotency: 이 기능에는 해당 없음(목록 API 없음, 로그인은 재시도해도 새 세션만 생김).

### 사용자·조직 관리 규칙 (FR-ADM-02)

- 사용자는 1개 부서에 소속된다. 시스템 관리자가 아니면 부서 필수, 비활성 부서에는 새로 배치할 수 없다.
- 아이디: 영문·숫자·`.`·`_`·`-`, 50자 이하.
- 프로젝트 생성 권한은 따로 부여하지 않는다(최종안 3.1: 활성 일반 사용자 전원 생성 가능). 기존 `users.can_create_project`와 권한 부여 API는 V5에서 삭제했다.
- 본인 계정의 역할·상태는 바꿀 수 없고, 마지막 활성 시스템 관리자는 강등·비활성화할 수 없다.
- 부서 이름은 같은 상위 부서 안에서 중복 불가(최상위끼리 포함). 자기 자신·하위 부서 밑으로 이동 불가. 활성 소속 인원이나 활성 하위 부서가 있으면 비활성화 불가.
- 사용자·부서는 삭제하지 않고 비활성화한다. 모든 변경과 관리자 비밀번호 초기화는 `audit_logs`에 변경 전·후 값·변경자·IP와 함께 남는다(임시 비밀번호는 기록하지 않음).

### 프로젝트 생성·조회 규칙 (FR-PRJ-01)

- 생성 권한 제한은 없다. 활성 일반 사용자는 누구나 생성하고 생성자가 첫 PM이 된다. 경영진(읽기 전용)·비활성 사용자는 403 `PROJECT_CREATION_FORBIDDEN`, 시스템 관리자는 프로젝트 API 자체가 404. PM은 `project_members.actor = PM`으로만 관리하고, `created_by`는 최초 생성자 기록이다.
- 단계형 화면(① 기본 정보 → ② 템플릿·운영 방식 → ③ 액터 → ④ 기능 구성 → ⑤ 멤버 → ⑥ 게이트 승인자)의 입력은 FE가 모아 마지막에 한 번 `POST /api/projects`로 보낸다. 한 트랜잭션으로 프로젝트·주관 부서·액터·기능·멤버·단계를 만들어, 반쯤 만든 프로젝트가 남지 않는다.
- 필수: 이름(100자 이하), 코드, 공개 범위, 템플릿, 운영 방식, 부서 유형, 액터, 기능 구성(빈 배열 허용). 선택: 기간(둘 다 있으면 시작일 ≤ 종료일, 과거 허용), 주관 부서(0~20개, 모두 활성, 중복 불가). 코드는 영문·숫자로 시작하는 영문·숫자·하이픈 2~20자, 대문자로 저장한다(대소문자만 다르면 중복).
- 템플릿(`EMPTY`·`IT_PROJECT`)은 ②~④의 기본값만 정한다(선택지 API의 `templates`). 사용자가 바꾼 조합도 서버가 받아들이고, 템플릿은 프로젝트에 기록만 한다.
- 기능 구성(FR-PRJ-06): `WBS`·`KANBAN`·`BOARD`·`MEETING`·`DELIVERABLE`(산출물·게이트)·`ISSUE`·`FILE`·`GIT`. `GIT`은 FR-DEV-01 전까지 비활성, `DELIVERABLE`은 단계가 하나 이상일 때만 켤 수 있다(400 `FEATURE_NOT_AVAILABLE`).
- MVP 선택 범위: 운영 방식은 단계 없음(`NONE`)·폭포수, 부서 유형은 SW만, 액터는 PM·현업 담당자(`BUSINESS_OWNER`)·개발자·QA만. 비활성 값은 FE가 막더라도 서버에서 다시 거부한다. 활성 여부는 `Methodology`·`DepartmentType`·`ProjectFeature` enum의 `enabled`가 기준이라, 애자일(FR-PRJ-10)·제조 모듈(4.14)을 열 때 enum 값만 바꾸면 선택지 API와 검증이 함께 바뀐다.
- 액터: PM은 필수, 나머지는 선택. 초대 멤버의 역할은 지정한 액터 중에서만 고르고 PM 역할은 줄 수 없다. 한 사람은 한 프로젝트에서 역할 하나.
- 초대 대상: 활성 일반 사용자(다른 부서 포함). 생성자 본인, 경영진(프로젝트 읽기 전용), 시스템 관리자, 비활성·없는 사용자는 거부.
- 게이트 승인자(선택, 단계가 하나 이상일 때): 초대한 멤버 중 PM이 아닌 1명. 생성되는 모든 단계 게이트에 적용된다. 이후 지정·변경과 미지정 시 단계 전환 차단은 FR-PRJ-05 범위.
- 공개 범위: 전사 공개는 전원, 부서 공개는 주관 부서 중 하나에 소속된 사용자(하위 부서 제외)와 멤버, 멤버 전용은 멤버만 본다. 주관 부서가 없는 부서 공개 프로젝트는 멤버만 본다. 경영진은 주관 부서 중 하나라도 본인 부서·모든 하위 부서에 속한 프로젝트를 멤버 전용까지 보고, 그 밖은 전사 공개만 본다. 상세에서 볼 수 없는 프로젝트는 404로 존재를 드러내지 않는다.
- 상세 응답은 운영 방식과 무관한 공통 정보만 담고, 운영 방식별 구조는 별도 API로 조회한다(폭포수: `/phases`, 애자일은 FR-PRJ-10에서 별도 API 추가). 운영 방식이 늘어도 상세 계약이 바뀌지 않게 하기 위해서다. FE는 `methodology`로 어느 구조 API를 부를지 고른다(목록에도 있어 상세와 병렬 호출 가능).
- 멤버는 인원 제한이 없어 상세에 넣지 않고 커서 목록(`/members`)으로 따로 조회한다. 커서가 id만 담으므로 역할순이 아니라 등록순(id 오름차순)이다. 생성 직후에는 생성자 PM이 첫 행이지만 PM은 여러 명일 수 있어 FE는 `actor`나 상세의 `pms`로 PM을 구분한다.
- 목록 정렬은 최신 생성순 하나만 제공한다. 종료일·이름순 정렬과 리스크 등급 필터(FR-AIR-06)는 후속.
- 프로젝트 상태(`PLANNED`·`IN_PROGRESS`·`ON_HOLD`·`COMPLETED`·`CANCELLED`, 생성 시 `PLANNED`)는 명세에 정의가 없어 팀 확정 전 초안이다. 상태 변경 API는 PM의 완료(`COMPLETED`)·다시 진행(`IN_PROGRESS`)뿐이다(SCRUM-133). 완료 조건은 삭제(FR-PRJ-18)와 같이 완료되지 않은 말단 업무가 없는 것이며 단계 상태는 보지 않는다. 권한은 단계 시작·완료와 같고(PM + `PROJECT_SETTINGS` 행위 권한, 보관 프로젝트 불가), 완료 뒤에도 수정은 막지 않는다(상태 표시만 바뀜).

### 멤버·역할 관리 규칙 (FR-PRJ-04)

- 권한: 조회(멤버 목록·이력)는 상세를 볼 수 있는 사람 전원, 변경(초대·역할 변경·제외)은 PM만(복수 PM은 동일 권한). 볼 수 없는 프로젝트는 404, 볼 수 있지만 PM이 아니면 403 `PROJECT_PM_ONLY`(경영진 포함).
- 복수 PM: 프로젝트당 PM 1명 이상. PM은 다른 멤버의 역할을 `PM`으로 바꿔 추가하고(`PM_ADDED`), PM을 다른 지정 액터로 바꿔 해제한다(`PM_RELEASED`). 마지막 PM은 해제·제외할 수 없다(409 `LAST_PM_REQUIRED`). 초대로는 PM을 줄 수 없다(초대 후 역할 변경). 비활성 사용자는 PM으로 추가할 수 없다(400 `INVALID_PM_TARGET`). 단일 PM 위임 API(`/pm-delegation`)는 폐지했다.
- 초대: 생성 시 초대와 같은 기준(활성 일반 사용자, 지정 액터 중 PM 외 역할). 이미 멤버·요청 안 중복·초대 불가 사용자가 하나라도 있으면 아무도 추가하지 않는다.
- 게이트 승인자: 역할 변경은 허용, 멤버 제외는 409 `GATE_APPROVER_NOT_REMOVABLE`, PM이 될 수 없다(PM 추가·재지정 모두 400 `PM_TARGET_IS_GATE_APPROVER`). 승인자 변경(FR-PRJ-05) 전까지는 승인자인 멤버를 제외할 수 없다.
- PM 재지정(요구사항 명세서 3.1 예외): 활성 PM이 하나도 남지 않았을 때만 시스템 관리자가 프로젝트 코드와 새 PM 사용자 ID로 배치한다(인사 발령 기준이라 관리자용 프로젝트 조회 API는 두지 않음). 새 PM이 멤버면 역할을 PM으로 바꾸고, 아니면 PM으로 추가한다. 남아 있던 비활성 PM은 모두 멤버에서 뺀다. 없는 코드와 활성 PM이 있는 프로젝트는 같은 409 `PM_REASSIGN_NOT_ALLOWED`로 응답해 프로젝트 존재를 드러내지 않는다.
- 이력: 변경마다 `project_member_histories`(업무 이력, 프로젝트와 함께 보관)와 `audit_logs`(감사 로그, 1년 보관)를 같은 트랜잭션에 남긴다. 한 행은 사람 한 명의 역할 변화이며 재지정은 새 PM 한 행과 제외된 비활성 PM마다 한 행이다. 기존 `PM_DELEGATED` 이력은 조회용으로 남는다. FR-PRJ-01 생성 시 초대한 멤버는 이력 없이 시작한다(`PROJECT_CREATED` 감사 로그에 남음).
- 동시 수정: PM 구성이 바뀔 수 있는 변경(역할 변경·제외·재지정)은 `projects` 행을 비관적 잠금(`SELECT ... FOR UPDATE`)으로 잡고 처리해, 두 PM이 동시에 서로를 해제해도 PM이 0명이 되지 않는다. 잠금 획득 실패는 409 `CONCURRENT_MODIFICATION`. 같은 사용자를 동시에 초대하면 `uk_project_members_project_id_user_id` 위반을 409 `ALREADY_PROJECT_MEMBER`로 바꾼다.

### 계층형 WBS 규칙 (FR-WBS-01)

- 계층: DB는 프로젝트 단계(`phase_id`, nullable) > 작업(`parent_task_id` NULL) > 하위작업 2단계(ERD 04). 하위작업 아래 등록·이동, 하위작업을 가진 작업을 다른 작업 아래로 옮기기는 400 `INVALID_WBS_HIERARCHY`.
- 권한(3.3 WBS-01): 판정 순서 404 `PROJECT_NOT_FOUND`(볼 수 없음) → 404 `FEATURE_DISABLED`(WBS 기능 꺼짐) → 403. PM은 전체, 개발자·QA는 본인이 담당한 작업 아래 하위작업 추가(담당자는 비우거나 본인)·본인 담당 항목 수정만(그 밖 403 `WBS_TASK_ASSIGNEE_ONLY`), 담당자 변경·최상위 작업 등록·이동·삭제는 PM만(403 `PROJECT_PM_ONLY`). 현업 담당자·경영진·멤버 아닌 열람자는 조회만.
- 상위 기간 자동 산출: 하위작업이 있는 작업의 `start_date`·`end_date`는 하위작업의 최소 시작일~최대 종료일로 저장한다. 하위작업 등록·기간 수정·이동·삭제와 AI 초안 반영 때 같은 트랜잭션에서 다시 맞춘다. 간트·지연 감지 등은 저장값을 그대로 읽으면 된다. 이런 작업의 기간을 직접 바꾸면 400 `WBS_SCHEDULE_DERIVED`(응답 `scheduleDerived: true`). 마지막 하위작업이 빠지면 마지막 산출값이 작업 자신의 기간으로 남는다.
- 값 규칙: 시작일 ≤ 종료일, 프로젝트 기간이 있으면 그 안(있는 쪽만, 400 `INVALID_WBS_SCHEDULE`). 하위작업 기간은 상위 작업 기간에 묶지 않는다(상위가 하위로 산출되므로). 담당자는 프로젝트 멤버이면서 활성 계정(400 `INVALID_TASK_ASSIGNEE`), 바꿀 때만 검증.
- 동시성: 모든 변경은 프로젝트 행을 잠그고(`SELECT ... FOR UPDATE`) 시작해 같은 프로젝트의 WBS 변경을 차례로 처리한다(AI 초안 반영 포함). 수정·이동은 `version`이 다르면 409 `CONCURRENT_MODIFICATION`. 같은 값 수정·같은 위치 이동 재전송은 version을 보지 않고 성공(멱등). 형제 순서 재정렬은 `version`을 올리지 않는다(구조 정보는 프로젝트 잠금으로 보호).
- 이동: `index`는 옮길 곳 형제 목록(옮기는 항목 제외)에서 0부터 센 위치, 형제 수보다 크면 400 `INVALID_WBS_POSITION`. 옛·새 부모의 형제 순서를 1부터 다시 매긴다.
- 삭제: PM만. 삭제 정책 미정(ERD 04 3절)이라 하위작업·선후행·마일스톤 연결이 하나라도 있으면 409 `WBS_TASK_IN_USE`(연쇄 삭제 없음). 감사 로그 `WBS_TASK_DELETED`(대상 `WBS_TASK`, 프로젝트·상위 작업·이름). 등록·수정·이동은 감사 로그 대상이 아니다(업무 변경 이력은 FR-TSK-01).
- 트리는 페이지로 나누지 않는다(드래그 편집에 전체가 필요). 대신 프로젝트당 항목(작업+하위작업) 2,000개 상한(409 `WBS_TASK_LIMIT_EXCEEDED`, NFR-02 1,000건의 2배). 조회는 쿼리 2회(항목 전체, 담당자 이름)로 조립한다.
- 범위 밖: 상태 변경(칸반 FR-TSK-02, 아래). 업무 상세 필드·변경 이력은 아래 FR-TSK-01. 새 작업은 칸반 대기(TODO) 첫 컬럼에 놓인다.

### 업무 상세·변경 이력 규칙 (FR-TSK-01)

- 업무 = WBS 작업·하위작업(`wbs_tasks`)이라 ID가 같다. 등록·기본 필드·담당자 배정/해제(PM만)·이동·삭제는 FR-WBS-01 API, 상세 필드(`taskType`·`priority`·`completionCriteria`)는 `/api/projects/{projectId}/tasks/{taskId}`. WBS 등록 요청에도 세 필드를 선택으로 넣을 수 있다(비우면 TASK·MEDIUM·없음). 트리 항목에는 `taskType`·`priority`가 더해졌다(추가 필드, 기존 계약 유지).
- 권한(3.3 TSK-01): 조회·이력 조회는 프로젝트를 볼 수 있는 사용자 전원(현업 담당자·경영진 R 포함). 상세 필드 수정은 PM, 그 업무를 담당한 개발자·QA(그 밖 403 `WBS_TASK_ASSIGNEE_ONLY`). 판정 순서·프로젝트 행 잠금·같은 값 멱등·`version` 409는 WBS와 같다. 다른 프로젝트의 업무 ID는 404 `WBS_TASK_NOT_FOUND`.
- 변경 이력(`task_histories`, append-only): `TaskHistoryRecorder`가 변경과 같은 트랜잭션에서(MANDATORY) 남긴다. `CREATED`(직접 등록·AI 초안 반영), `ASSIGNED`·`UNASSIGNED`(담당자), `DATE_CHANGED`(직접 수정과 하위작업 변경에 따른 상위 기간 산출), `DETAILS_CHANGED`(이름·설명·예상 공수·유형·우선순위·완료 조건 중 바뀐 필드만), `MOVED`(부모·순서, 형제 재정렬은 기록 안 함), `DELETED`(삭제 직전 값), 칸반 카드 이동의 `STATUS_CHANGED`(status·boardColumnId)·`BOARD_COLUMN_CHANGED`(같은 상태 다른 컬럼)·`PROGRESS_CHANGED`(완료 전환 시 100). 전·후 값은 서버가 정한 필드만 JSONB로 저장하고, 화면은 문자열 값을 텍스트로만 표시한다.
- 진척률(FR-TSK-04, SCRUM-119): 말단 작업은 0~100을 직접 입력하고 완료 상태 전환 시 100으로 자동 반영한다. 상위 작업은 하위작업, 단계와 프로젝트는 최상위 작업의 예상 공수 가중 평균(정수 반올림)이다. 예상 공수가 없으면 1인일 가중치로 포함한다. 프로젝트 상세와 단계 목록 응답에 집계 `progress`를 제공한다.
- 삭제와 이력(결정·미결): `task_histories.task_id`에는 FK를 두지 않는다(ERD 05의 FK와 다름). 이력은 지우지 않으므로 FK(NO ACTION)를 두면 이력이 있는 작업을 지울 수 없게 된다. 작업 삭제는 막지 않고 이력(삭제 이력 포함)을 남긴다. 지운 업무의 이력은 API로 조회할 수 없다(업무 404). 삭제 정책이 정해지면 FK 추가 여부를 다시 정한다.
- 담당자 TODO·일정 반영(FR-PSN-01·02): 별도 저장 없이 FR-PSN-01(SCRUM-111)이 조회 시점에 `wbs_tasks.assignee_user_id`로 합친다. 일정은 Sprint 3.
- 완료 시각(`completed_at`): 칸반 카드 이동(FR-TSK-02)이 DONE으로 바꿀 때 `WbsTask.markCompleted`, 되돌릴 때 `clearCompleted`로 기록한다. 이 API는 바꾸지 않는다.
- 기능 모듈: 업무 상세·수정·이력 API는 WBS·칸반 중 하나만 켜져 있어도 쓸 수 있다(칸반 카드에서도 같은 업무를 연다). 등록·담당자·기간은 WBS API라 WBS 모듈이 필요하다.

### 칸반 보드 규칙 (FR-TSK-02)

- 카드 = 업무 = WBS 작업·하위작업 전부(업무 CRUD와 같은 단위). 하위작업 카드에는 상위 작업 이름을 같이 준다. 컬럼 안 카드 순서는 저장하지 않고 종료일·ID 순으로 보여 준다(같은 컬럼 안 순서 변경은 범위 밖).
- 컬럼(`board_columns`, V12): 프로젝트를 만들면 운영 방식·템플릿·칸반 모듈 사용 여부와 관계없이 기본 4개(대기·진행·검토·완료 = `TODO`·`IN_PROGRESS`·`REVIEW`·`DONE`)를 같은 트랜잭션에서 만든다(`ProjectDefaultDataInitializer` → `DefaultBoardColumnsInitializer`). 컬럼마다 매핑 상태(`statusCategory`, TASK_STATUS 코드)가 있고 만든 뒤 바꾸지 않는다.
- 컬럼 이름과 다국어: 기본 컬럼은 이름을 저장하지 않고(`name` NULL) 응답 `labelKey`(`code.TASK_STATUS.<상태>`)의 다국어 문구로 보여 준다. 사용자가 붙인 이름은 사용자 입력이라 라벨 키가 아니며 입력한 그대로 보여 준다(50자, 줄바꿈·탭 등 제어 문자 불가, 비우면 기본 이름으로 되돌림).
- 카드 이동: 상태는 옮긴 컬럼의 상태가 된다. 상태가 바뀔 때만 `status_changed_at`(FR-AIR-02 상태 체류, NULL = 등록 이후 변경 없음 → 기준 `created_at`)을 남기고, DONE이 되면 `completed_at`과 진척률 100(FR-TSK-04 '완료 상태 전환 시 100% 자동 반영'), DONE에서 벗어나면 `completed_at`만 지운다(진척률 유지, 진척 입력은 FR-TSK-04). 같은 상태의 다른 컬럼으로 옮기면 컬럼만 바뀐다. 이력은 같은 트랜잭션.
- 권한(3.3 TSK-02): 조회는 프로젝트를 볼 수 있는 사용자 전원. 카드 이동은 PM(전체)·개발자·QA(본인 담당 카드, 그 밖 403 `WBS_TASK_ASSIGNEE_ONLY`). 현업 담당자(담당이어도)·경영진·비멤버는 조회만. 컬럼 관리는 PM만(403 `PROJECT_PM_ONLY`). 판정 순서: 404 `PROJECT_NOT_FOUND` → 404 `FEATURE_DISABLED`(KANBAN) → 404 `WBS_TASK_NOT_FOUND` → 403 → 404 `BOARD_COLUMN_NOT_FOUND` → 같은 컬럼 200(멱등) → 409 `CONCURRENT_MODIFICATION`(업무 `version`, WBS·업무 API와 공유).
- WIP: `wipLimit`(1~999, NULL = 없음)보다 카드 수가 많으면 `wipExceeded`·이동 응답 `wipWarning`이 true. 경고만 하고 이동은 막지 않는다(인수 기준). 카드 수는 필터와 무관한 컬럼 전체 기준.
- 컬럼 불변식: 상태마다 컬럼 1개 이상(마지막이면 삭제 409 `BOARD_COLUMN_LAST_OF_STATUS`), 카드가 있는 컬럼 삭제 409 `BOARD_COLUMN_NOT_EMPTY`(카드 연쇄 이동 없음), 프로젝트당 20개(409 `BOARD_COLUMN_LIMIT_EXCEEDED`), 순서 변경은 모든 컬럼 ID를 한 번씩(400 `INVALID_BOARD_COLUMN_ORDER`). 새 작업(WBS 등록·AI 초안 반영)은 대기 상태 첫 컬럼에 놓인다. 컬럼이 비어 있는 작업은 같은 상태의 첫 컬럼에 보인다.
- 동시성: 카드 이동·컬럼 관리도 WBS 변경과 같은 프로젝트 행 잠금으로 직렬화한다(컬럼 삭제와 카드 이동·작업 등록 경쟁 방지). `board_columns`에는 version이 없어(ERD 05) 같은 컬럼을 두 PM이 고치면 나중 요청이 이긴다.
- 감사 로그(설정 변경·삭제): `BOARD_COLUMN_CREATED`·`BOARD_COLUMN_CHANGED`·`BOARD_COLUMN_DELETED`(대상 `BOARD_COLUMN`), `BOARD_COLUMNS_REORDERED`(대상 `PROJECT`). 카드 이동은 업무 이력으로 남긴다.
- 조회 비용: 컬럼 1회 + 업무 1회 + 담당자 이름 1회(N+1 없음). 업무는 프로젝트당 최대 2,000개라 WBS 트리처럼 페이지 없이 한 번에 준다. 카드 이동의 WIP 판정과 컬럼 삭제의 카드 유무는 보드 전체를 읽지 않고 COUNT 쿼리로 센다(그 컬럼에 놓인 카드 + 그 상태의 첫 컬럼이면 컬럼이 비어 있는 같은 상태 카드, 조회 배치 규칙과 같음).
- 보드 조회 필터: `assigneeUserId`와 `phaseId`를 각각 또는 함께 지정한다. `phaseId`는 같은 프로젝트 단계여야 하며 카드 응답에도 포함된다. 같은 컬럼 안 카드 순서와 상위 작업 상태의 하위작업 연동은 후속 범위다.

### 선후행 관계 규칙 (FR-WBS-03)

- 현재 지원 유형은 ERD의 `FINISH_TO_START`(완료→시작)뿐이다. 후행 작업별 선행 작업 ID 전체를 교체하며 중복은 한 번만 저장하고, 빈 배열은 모두 해제한다. 같은 목록 재전송은 저장하지 않는 멱등 요청이다.
- 권한(3.3 WBS-03): 조회는 프로젝트를 볼 수 있는 사용자 전원. 변경은 PM 전체, 개발자·QA는 본인 담당 후행 작업만 가능하다. 판정 순서는 404 `PROJECT_NOT_FOUND` → 404 `FEATURE_DISABLED` → 404 `WBS_TASK_NOT_FOUND` → 403이다.
- 선행 작업은 같은 프로젝트의 다른 WBS 작업만 허용한다. 자기 참조·다른 프로젝트·없는 작업은 존재 여부를 구분하지 않고 400 `INVALID_WBS_DEPENDENCY`, 직접·간접 순환은 400 `WBS_DEPENDENCY_CYCLE`이다.
- 변경은 다른 WBS 편집과 같은 프로젝트 행 잠금으로 직렬화한다. 전체 프로젝트 그래프를 위상 정렬로 검증한 뒤 빠진 연결만 삭제하고 새 연결만 추가한다. ERD의 유일 제약과 인덱스를 그대로 사용하며 스키마 변경은 없다.
- 지연은 조회 시 한국 날짜 기준으로 계산한다. 선행 작업이 미완료이고 종료일이 오늘보다 전이면 `delayed=true`, `delayDays=종료일~오늘`이며 후행 작업도 미완료이면 `impactsSuccessor=true`이다. 저장값은 변경하지 않는다.

### 마일스톤 규칙 (FR-WBS-04)

- 권한(3.3 WBS-04): 조회는 프로젝트를 볼 수 있는 사용자 전원(멤버, 공개 범위 열람자, 소속 범위 경영진). 등록·수정·연결·삭제는 PM만(403 `PROJECT_PM_ONLY`). 판정 순서와 프로젝트 행 잠금은 계층형 WBS와 같다. 다른 프로젝트의 마일스톤 ID는 404 `MILESTONE_NOT_FOUND`.
- '오늘'(업무 날짜): 주입한 `Clock`의 시점을 `BusinessCalendar.ZONE`(Asia/Seoul) 날짜로 바꾼다. 서버·JVM 기본 시간대는 쓰지 않는다. 근거: 프로젝트·작업 기간과 목표일은 회사 달력 날짜(DATE)이고 본사·MVP 사용 조직이 한국에 있다. 거점 시간대별 마감 표시는 NFR-19에서 후속(C).
- D-day: `dDay = 목표일 - 오늘`(일). 양수 D-n, 0 D-day, 음수 D+n(지남). 화면 표기는 FE가 한다.
- 지연 경고(`delayed`): 오늘 ≥ 목표일(당일 포함, 인수 기준의 '기한 도래')이고 연결 작업 중 유효 상태가 `DONE`이 아닌 것이 하나 이상. 연결 작업이 없으면 경고하지 않는다(`linkedTaskCount` 0). 미완료 수(`incompleteTaskCount`)는 경고 전에도 돌려준다. 조회 때마다 규칙으로 계산하고 저장하지 않는다.
- 연결 작업 완료·상태 판정(FE `wbsRules.deriveDisplayStatus`와 동일): 하위작업이 없는 작업(말단·하위작업)은 저장된 `status`를 그대로 사용한다. 하위작업이 있는 상위 작업은 하위작업 상태로부터 유효 상태를 파생한다(모두 `DONE` → `DONE`, 모두 `TODO` → `TODO`, 모두 `REVIEW` 또는 `DONE` → `REVIEW`, 그 외 → `IN_PROGRESS`). 응답의 `tasks[].status`·`incompleteTaskCount`·`delayed`에 모두 이 유효 상태를 반영하며, 하위작업 상태는 배치 조회 1회로 읽어 N+1을 만들지 않는다.
- 목표일: 프로젝트 기간이 있으면 그 안(있는 쪽만, 400 `INVALID_MILESTONE_TARGET_DATE`). 지난 날짜도 등록 가능.
- 연결 작업: 같은 프로젝트의 작업·하위작업만(없는 ID·다른 프로젝트 ID 모두 400 `INVALID_MILESTONE_TASK`, 존재 여부를 구분하지 않음). 중복 ID는 한 번만 연결. 교체는 빠진 연결 삭제 + 새 연결 추가(남는 연결 행은 유지). 같은 목록 재전송은 version을 보지 않고 200(멱등). 연결이 바뀌면 마일스톤 `version`을 올려 이름 수정과 같은 낙관적 잠금으로 보호한다.
- 삭제: PM만. 연결 정보(`milestone_tasks`)는 마일스톤에 딸린 데이터라 함께 지우고 작업은 남는다(작업 삭제는 마일스톤 연결이 있으면 409로 막는 것과 짝). 감사 로그 `MILESTONE_DELETED`(대상 `MILESTONE`, 프로젝트·이름·목표일·해제한 연결 수).
- 목록은 페이지로 나누지 않는다(간트·대시보드가 전체를 그림). 대신 프로젝트당 200개 상한(409 `MILESTONE_LIMIT_EXCEEDED`, AI 초안 반영에도 적용), 마일스톤당 연결 작업 200개. 연결 작업은 조인 쿼리 한 번으로 읽는다(N+1 없음).
- 범위 밖: 마감 알림(FR-NTF-01, Sprint 3). 마일스톤 지연·예상 저장은 FR-AIR-01(`MILESTONE_AT_RISK`)이 맡는다(조회 API는 후속).

### 일정 지연 감지 규칙 (FR-AIR-01, SCRUM-127)

- 주체: BE 스케줄러(`DelayRiskAnalysisScheduler`). 기본 cron `0 30 0 * * *`(UTC), `app.risk-analysis.enabled`로 끌 수 있다. 임계값 UI(FR-ADM-03) 전까지 `app.risk-analysis.progress-behind-margin-percent`를 설정·환경변수로 두고 실행 시 `settings_snapshot`에 남긴다.
- 대상: WBS 기능이 켜진 프로젝트 중 `COMPLETED`·`CANCELLED`가 아닌 것. 업무 날짜는 `BusinessCalendar`(Asia/Seoul).
- 사유 코드(`detection_type=DELAY`): `OVERDUE`(미완료이고 종료일이 오늘보다 이전), `PROGRESS_BEHIND`(저장된 progress가 기간 경과율−마진보다 낮음, AI 추정 미사용), `PREDECESSOR_DELAY`(선행 마감 경과·미완료 → 미완료 후행, 후행당 최대 지연만), `MILESTONE_AT_RISK`(목표일 도래+미완료 연결, 또는 연결 작업 end_date가 목표일을 넘는 예상).
- 저장: 하루 1회 `risk_analysis_runs`(UK `run_date`). 성공한 당일 재실행은 건너뛰고, FAILED·중단은 같은 행을 재사용한다. 감지 행은 `risk_detections`.
- 범위 밖: 조회 API(UC-AIR-02), 병목·편중·파급효과·점수·대응·알림, `project_risk_scores`·`risk_responses` 테이블.
- ERD: [10. AI 리스크·AI 초안 (ERD)](https://jnu-team-aaptc1y6.atlassian.net/wiki/spaces/CoreviaAI/pages/20512774).

### AI WBS 초안 규칙 (FR-PRJ-07)

- 흐름: FE → `coreviaai_be`(권한·토큰·반영) → `aiserver` 계약 `WbsDraftGenerator`(같은 프로세스 호출). LLM 호출은 aiserver만 한다. aiserver는 `LlmWbsDraftGenerator`가 초안을 만든다(아래 'aiserver 생성 흐름'). LLM 연결 정보(`AI_LLM_BASE_URL`·`AI_LLM_MODEL`)가 없으면 503 `AI_NOT_READY`를 돌려준다. 민감정보 마스킹은 팀 결정으로 미구현이라 요구사항 원문이 aiserver로 그대로 간다.
- 대상: PM(복수 PM 누구나), 단계가 하나 이상인 프로젝트(0개면 404 `PHASES_NOT_AVAILABLE`), WBS 기능을 켠 프로젝트(끄면 404 `FEATURE_DISABLED`). 방법론과 단계 구성은 독립적이며 프로젝트 기간은 없어도 된다(aiserver에는 null로 보내고, 반영 검증은 있는 쪽만 적용).
- 초안 기록과 승인(NFR-07·08): 생성 결과는 `ai_drafts`에 `DRAFT`(feature `WBS_DRAFT`, AI 결과 JSON·응답 시간)로, AI 실패는 `FAILED`로 남긴다. WBS 테이블은 바꾸지 않는다. 반영하면 같은 트랜잭션에서 `ACCEPTED`(제외 항목이 있으면 `PARTIALLY_ACCEPTED`)와 결정자·시각을 남긴다. 반영하지 않은 초안은 `DRAFT`로 남는다(거절 API 없음). 요구사항 원문 등 사용자 입력은 저장하지 않는다.
- 반영 토큰: Redis에 `draftToken`(프로젝트·PM·`ai_drafts.id`에 묶임, 1시간)을 둔다. 반영 API는 FE가 보낸 승인 항목만 WBS에 저장한다.
- 반영: 토큰을 원자적으로 소비한 뒤 한 트랜잭션에서 PM·기능을 다시 확인하고, 참조·기간·순환·담당자를 서버에서 전부 검증한 뒤 작업·하위작업·선후행·마일스톤·감사 로그를 저장한다. 실패하면 토큰을 되돌려 같은 토큰으로 다시 반영할 수 있다. 이미 반영한 토큰은 409 `AI_DRAFT_ALREADY_APPLIED`.
- 단계 연결: `wbs_tasks.phase_id`로 사용자 정의 단계에 연결한다. AI 초안 생성에는 기존 작업의 `phaseId`를 보내고, 반영 요청의 `phaseId`를 최상위 작업과 하위작업에 함께 저장한다.
- 감사 로그: `AI_WBS_DRAFT_REQUESTED`(`aiDraftId`, 입력 길이·결과·제안 개수. 원문 미기록, AI 호출 뒤 별도 트랜잭션), `AI_WBS_DRAFT_APPLIED`(`aiDraftId`, 반영·제외 개수, 반영과 같은 트랜잭션).
- 반영도 직접 편집과 같은 프로젝트 행 잠금·항목 수 상한(2,000개, 409 `WBS_TASK_LIMIT_EXCEEDED`)을 쓰고, 하위작업이 있는 작업의 기간은 하위작업 기간으로 맞춘다(FR-WBS-01).
- AI 오류는 사용자에게 고정 메시지만 준다: 502 `AI_GENERATION_FAILED`(생성 실패·AI 답이 비었거나 JSON 형식이 아님·결과 검사 위반·프로젝트에 없는 단계), 503 `AI_NOT_READY`(LLM 연결 정보 없음·잘못된 주소·연결 실패와 재시도 소진·인증 거부 같은 재시도 불가 4xx), 504 `AI_TIMEOUT`(LLM 응답 시간 초과·전체 제한 시간 초과).
- aiserver 생성 흐름(SCRUM-112): `LlmWbsDraftGenerator.generate`가 ① 질문 만들기(`WbsPromptBuilder`) → ② LLM 호출(`LlmClient`) → ③ 답 읽기(`WbsDraftResponseParser`) → ④ 공수 반올림(`WbsDraftResultNormalizer`) → ⑤ 결과 검사(`WbsDraftResultValidator`) 순서로 실행한다. 각 부품이 던지는 `CustomException`은 바꾸지 않고 그대로 올린다. 목적·요구사항이 모두 비어 있으면 질문을 만들 수 없어 `IllegalArgumentException`이 나므로 업무 모듈이 먼저 걸러야 한다.
- LLM 호출: OpenAI 호환 `POST {AI_LLM_BASE_URL}/chat/completions`(`stream=false`, system·user 메시지 2개, 키가 있으면 `Authorization: Bearer`), 답은 `choices[0].message.content`. HTTP는 `aiserver.llm`의 클라이언트에서만 쓴다. API 키와 LLM 원문 답은 로그·예외 메시지에 남기지 않는다(답 읽기·결과 검사 실패는 원인 없이 502만 던진다). 응답에 담긴 사용 토큰 수만 `LLM 사용량:` 로그로 남기고 질문·답 내용은 남기지 않는다.
- 프롬프트: 시스템 지시에 역할·목적·입력 설명·작업 순서·출력 JSON 형식·규칙·점검표·예시 1개를 담고, 사용자 질문은 프로젝트 정보를 JSON으로 보낸다(오늘 날짜 포함, 기존 단계·작업·멤버는 없으면 빈 목록). 출력은 JSON만 요구하고, 읽기 단계는 첫 `{`부터 마지막 `}`까지만 읽는다. 프롬프트 작성 방식은 팀 규칙이 아니라 외부 자료를 참고한 이 구현의 선택이며, 실제 LLM 출력을 본 뒤 조정한다.
- 공수 반올림: 업무 모듈 반영 규칙(인일, 0.1 이상·소수 첫째 자리)에 맞추려고 AI가 준 공수를 소수 첫째 자리로 반올림(HALF_UP)한 뒤 검사한다. 0.04처럼 반올림하면 0.1 미만이 되는 값은 검사에서 거부한다. 이 단계는 팀 규칙이 아니라 안전장치이며, 실제 LLM이 항상 규칙을 지키거나 업무 모듈이 알아서 처리하면 없앨 수 있다.
- 결과 검사: 단계(`phaseId`)가 요청의 기존 단계에 있는지, `tempId` 존재·길이·중복, 이름·설명 길이, 공수 ≥ 0.1, 기간(시작 ≤ 종료, 프로젝트 기간은 있는 쪽만), 선후행(작업끼리만·자기 참조·순환 없음), 마일스톤 날짜·연결 작업, 개수 상한(작업 200·하위작업 작업당 50·마일스톤 50), `feasibility.status` 값, 빈 초안을 본다. 업무 모듈 반영 검증(`WbsDraftValidator`)과 별개로, AI 답을 PM에게 보여 주기 전에 걸러 낸다.

### AI KB 질문 응답 규칙 (FR-KB-03, SCRUM-143)

- 흐름: FE → `coreviaai_be`(`KbQaController` → `KbQaService`) → `aiserver` 계약 `KbAnswerGenerator`(같은 프로세스 호출). 근거 문서 찾기·권한·감사 로그는 업무 모듈이, LLM 호출은 aiserver(`LlmKbAnswerGenerator`)만 한다. LLM 연결 정보(`AI_LLM_BASE_URL`·`AI_LLM_MODEL`)가 없으면 503 `AI_NOT_READY`를 돌려준다. 모델은 경량 모델 `AI_LLM_FAST_MODEL`(비우면 `AI_LLM_MODEL`)을 쓴다. `KB_ANSWER`가 `app.ai.fast-model.features`에 들어 있기 때문이다.
- 범위(이번 구현): **지식 허브의 승인된 버전만** 근거로 쓴다. 승인 전·해제된 버전과 이미지·첨부 본문은 쓰지 않는다. 지식사전·게시글·허브에 등록하지 않은 회의록은 BE에 해당 기능이 없거나 허브에 없어 포함하지 않았고, 포함 범위는 팀(PM) 확인 대기다.
- 권한: `KnowledgeHubBrowseService`가 질문자의 열람 권한과 '승인된 버전만 공개' 규칙으로 문서를 걸러 준다. AI에는 그렇게 걸러진 문서만 보낸다(권한 판단을 AI에 맡기지 않는다).
- 근거 찾기: 의미 검색(아래)을 쓸 수 있으면 먼저 쓰고, 꺼져 있거나 실패하거나 결과가 없으면 키워드 검색을 쓴다. 키워드 검색은 질문에서 핵심 단어를 최대 5개 뽑고(`KbKeywordExtractor`: 질문 말·한 글자 단어·끝의 조사 제거), 단어마다 허브를 검색해(단어당 10건) 여러 단어에 걸린 문서를 앞에 둔다(걸린 수가 같으면 최근 등록 문서). 근거 문서는 최대 5건이다. 키워드 검색은 입력한 글자가 그대로 들어 있는지만 보는 방식이라 말투가 다르면 못 찾을 수 있다.
- 의미 검색(RAG, 진행 중): ERD 09. 지식의 `document_chunks`(ai_server 소유)를 쓴다. 공개 계약은 `aiserver.rag.api.DocumentChunkIndex`이고, 기본값(`app.ai.rag.enabled` 없음·false)은 `DisabledDocumentChunkIndex`라 항상 꺼져 있어 기존 키워드 검색만 동작한다. 켜면 `KbChunkSyncScheduler`가 5분마다(`app.ai.rag.kb-sync-interval`) 지식 허브를 읽기만 해서 승인 버전을 색인하고(이미지 표시 제거, 800자 조각, 한 번에 50건), 재승인은 바꾸고 해제·삭제는 뺀다. 지식 허브 코드는 고치지 않는다. 검색으로 찾은 문서도 `KnowledgeHubBrowseService.getPublished`로 질문자 권한·공개 상태를 다시 확인한 뒤 근거로 쓴다. 임베딩은 bge-m3를 애플리케이션 안에서 ONNX로 실행한다(`OnnxEmbeddingClient`, 켰을 때만). 모델 폴더와 파일별 SHA-256은 `app.ai.embedding.*`로 지정하고, 시작할 때 해시가 맞아야만 모델을 읽는다. 의존성: `com.microsoft.onnxruntime:onnxruntime:1.32.0`, `ai.djl.huggingface:tokenizers:0.41.0`(버전 고정). 저장·검색은 `PgVectorDocumentChunkIndex`가 한다(켰을 때만): 원본별로 기존 조각을 지우고 새 조각을 넣으며(제목은 벡터 계산에만 쓰고 저장하지 않음), 질문 벡터와 코사인 거리가 가까운 조각을 HNSW 인덱스로 찾아 원본별 최고 점수로 묶는다. 벡터 계산은 트랜잭션 밖에서 하고 DB 쓰기만 짧게 묶는다. DB 오류는 503으로 바꿔 키워드 검색으로 대신한다. 테이블은 PostgreSQL 전용 마이그레이션 `db/vendor/postgresql/V80__create_document_chunks.sql`이 만든다(pgvector 0.5.0 이상 필요, 배포 전 DB에 확장 설치 확인).회사 노트는 등록 ID가 없어 응답의 근거(`registrationId`)로 가리킬 수 없으므로 포함하지 않았다(PM 확인 대기).
- 근거가 없으면 AI를 부르지 않는다: 후보가 0건이면 `found=false`, `answer="관련 문서 없음"`, `aiGenerated=false`, `sources=[]`. AI가 `found=false`로 답하거나 AI가 쓴 근거 번호가 후보에 하나도 맞지 않을 때도 같은 응답이다(추측 답변 금지).
- 성공 응답: `found=true`, `answer`(3~6문장), `aiGenerated=true`('AI 초안' 표시는 FE가 한다, NFR-10), `sources`(1건 이상: `registrationId`·`versionNo`·`title`. 문서 본문은 내려주지 않는다). 근거는 AI가 실제로 쓴 문서만, AI가 준 순서대로 담는다.
- 시간 제한(NFR-03): LLM 호출은 별도 스레드에서 28초까지만 기다리고 넘으면 호출을 중단하고 504 `AI_TIMEOUT`을 준다(근거 검색·감사 기록에 쓸 2초를 남겨 둔 값). 동시에 16건을 넘는 LLM 호출은 503 `AI_NOT_READY`다. 실제 LLM(`anthropic/claude-haiku-5.5`) 수동 확인에서 응답은 1.3~1.9초였다.
- 프롬프트(`KbPromptBuilder`): 질문과 문서를 JSON 자료로 보내고, 문서 안에 지시문처럼 보이는 글이 있어도 따르지 않게 지시한다. 문서 본문은 한 건당 3,000자까지만 보낸다(잘리면 `truncated`). 답은 3~6문장이고 답에 문서 번호를 쓰지 않게 한다. 이 작성 방식은 팀 규칙이 아니라 이 구현의 선택이다.
- 답 검사(`KbAnswerResponseParser`): JSON 형식이 아님·빈 답·요청에 없는 문서 번호·3,000자 초과는 502 `AI_GENERATION_FAILED`.
- 모델: `AiFeature.KB_ANSWER`는 사내 문서를 다루므로 사내 모델 범위(`INTERNAL`)로 고정한다. 설정에서 외부 모델로 지정해도 이 기능은 사내 범위를 유지한다.
- 저장: 질문과 답은 저장하지 않는다(`ai_drafts` 미사용). 이 기능에는 스키마·마이그레이션 변경이 없다. 저장 여부는 팀 결정 대기.
- 감사 로그(NFR-07): `AI_KB_QA_REQUESTED`(대상 USER = 요청자). 값은 `questionLength`, `evidenceCount`, `usedDocumentCount`, `latencyMs`, `outcome`(`ANSWERED`·`NO_EVIDENCE`, AI 실패는 오류 코드 이름)이다. 질문·답 원문은 기록하지 않는다. 기록은 AI 호출 뒤 별도 트랜잭션이며, 기록이 실패해도 원래 응답(AI 오류 포함)은 그대로 돌려준다.
- 오류: 400(질문이 비었거나 500자 초과), 401(미로그인), 502·503·504(AI 오류. WBS 초안과 같은 고정 메시지).
- 후속·미구현: 지식사전·게시글·미등록 회의록 검색, 질문·답 저장(`ai_drafts`), 의미 기반 검색(현재는 글자 포함 검색), FE 근거 링크 경로 확정.
### 챗봇 AI Agent 연동 계약 (SCRUM-204)
- 역할: 챗봇(SCRUM-203)은 인증·세션·대화 저장·컨텍스트 압축·deadline·SSE·저장 승인을, AI Agent(SCRUM-204)는 질문 재구성·의도 분석·Tool 실행·자료 검색(KB·노트·파일 의미 검색, 일정·업무 조회)·최종 답변·출처·자료별 권한 확인을 맡는다. 두 쪽은 `AiAgentService.answer(actor, AgentRequest, AgentProgressListener)` 하나로만 만난다.
- 입력(`AgentRequest`): sessionId, question(500자 이하, 기존 KB 질의응답과 같음), contextSummary, recentMessages(현재 질문 제외), pageContext(권한 근거 아님), deadline(절대 시각). 질문자는 인증 정보의 `AuditActor`로 따로 받는다.
- 결과(`AgentResult`): outcome(ANSWERED·NO_EVIDENCE·NEEDS_CONFIRMATION·UNSUPPORTED), answer, aiGenerated(NFR-10), sources(종류·ID·제목·버전·날짜, 본문·경로·URL 제외, 같은 원본은 하나로), pendingAction(NEEDS_CONFIRMATION일 때만), intent, navigation(화면 이동 안내 target·projectId. ANSWERED일 때만 있을 수 있고 없으면 null). 장애·시간 초과는 결과로 숨기지 않고 503·504·502 오류로 알린다.
- 진행 상태: Agent가 `AgentProgressListener.onStage`로 ANALYZING·SEARCHING·TOOL_EXECUTING·GENERATING·VERIFYING을 알리고 챗봇이 SSE로 보낸다. 최종 답은 반환값으로 한 번만 준다. SSE가 끊겨도 끝까지 생성한다(`isCancelled()`는 나중 취소용, 기본 false).
- 저장: Agent는 노트 저장을 제안(`AgentPendingAction`, 제목 200자·본문 50,000자로 기존 노트 생성 규칙과 같음)만 하고, 사용자 확인 후 챗봇이 기존 노트 서비스로 저장한다. `propose_note_draft`는 항상 개인 노트에 저장을 제안하고(폴더가 없거나 0이면 수신함, 프로젝트 노트·지식 허브는 지원하지 않는다) 결과의 `location`으로 저장 위치를 알린다. 이번 답변에서 도구가 모은 출처(종류·제목, 지식 허브는 버전)는 본문 맨 아래 `출처` 줄로 붙이며(최대 10건, 붙이면 본문 최대 길이를 넘을 때는 붙이지 않는다) 별도 저장 칸은 만들지 않는다.
- 재시도는 공통 LLM 클라이언트에서만 한다. Tool 제한(4라운드·6회·결과 8KB·같은 호출 반복 차단)은 Agent가 맡는다.
- 현재 상태: `domain/assistant`의 `ToolCallingAiAgentService`가 구현한다(SCRUM-203에서 `NotReadyAiAgentService` 삭제). 도구는 `AgentToolNames`의 14개다. 조회가 연결된 도구는 `search_knowledge`·`search_notes`·`search_calendar`·`search_tasks`·`search_projects`·`search_meetings`·`read_document`·`get_project_status`·`search_worklogs`·`get_project_risks`·`get_risk_recommendations`·`search_project_notes`, 화면 이동 안내 도구는 `open_risk_report`, 승인 제안 도구는 `propose_note_draft`이다.
- 답변 모델: 챗봇 답변(`AiFeature.CHAT_ASSISTANT`)은 경량 모델(`AI_LLM_FAST_MODEL`, Haiku)을 쓰고, 값이 비어 있으면 기본 모델을 쓴다. 대화 요약(`CHAT_CONTEXT_SUMMARY`)은 기본 모델 그대로다. BizRouter의 Haiku 스트리밍 응답은 마지막 조각을 뺀 나머지에 `id`·`model`·`created`·`object`가 없고, 조건 없이 부른 도구의 `arguments`를 빈 글자로 보낸다. `StreamChunkIdFiller`가 응답의 빠진 항목을 채우고 요청의 빈 `arguments`를 `{}`로 바꾼다(값이 있으면 바꾸지 않는다). 화면은 답을 일반 글자로 보여 주므로 `EmphasisMarkFilter`가 답변의 마크다운 강조 기호(`**`)를 뺀다. 챗봇을 기본 모델로 되돌리려면 `app.ai.fast-model.features`에서 `CHAT_ASSISTANT`를 뺀다.
- `search_calendar`(FR-PSN-02·FR-PRJ-06): `scope`로 두 캘린더 중 하나를 조회한다. `MY`(기본)는 질문자 본인의 개인 일정과 담당 업무 기간을 `CalendarService`로(GET `/api/me/calendar`와 같은 권한·범위), `PROJECT`는 프로젝트 등록 일정과 프로젝트 업무 기간을 `ProjectCalendarService`로(GET `/api/projects/{projectId}/calendar`와 같은 권한·범위) 조회한다. `PROJECT`의 대상은 모델이 준 projectId, 없거나 0 이하면 현재 화면의 프로젝트이며, 화면 정보는 대상을 고르는 데만 쓰고 권한은 서비스가 다시 확인한다. 모델은 기간 종류(`TODAY`·`TOMORROW`·`THIS_WEEK`(월~일)·`NEXT_WEEK`·`THIS_MONTH`·`CUSTOM`)만 보내고 날짜는 서버가 한국 시간으로 계산한다. `CUSTOM`은 `yyyy-MM-dd` 양끝 포함 최대 31일이다. 한 번에 15건까지 돌려주고 남으면 `hasMore=true`이며, 결과에 조회 범위(`scope`, `PROJECT`면 `projectId`)·실제 조회 기간(`from`·`to`)·오늘 날짜와 요일을 담는다. 모델에는 제목(100자)·시각과, 내 캘린더 업무의 상태·진척률·프로젝트 ID만 보내고 출처는 `PERSONAL_EVENT`·`PROJECT_EVENT`·`TASK`로 남긴다(NFR-10). 잘못된 기간은 `INVALID_PERIOD`, 잘못된 `scope`는 `INVALID_SCOPE`, 대상 프로젝트를 알 수 없으면 `PROJECT_REQUIRED`를 조회 없이 돌려준다. 서비스 오류는 원문 없이 `PROJECT_CALENDAR_DISABLED`(프로젝트 캘린더 기능 꺼짐)·`PROJECT_NOT_FOUND`(없거나 볼 수 없는 프로젝트)·`CALENDAR_UNAVAILABLE`(그 밖)만 돌려준다.
- `search_tasks`(FR-PSN-01·FR-WBS-01·FR-TSK-04): `scope`로 범위를 고른다. `MY`(기본)는 사이드바 '할 일'과 같은 `TodoFeedService`로(GET `/api/me/todos`와 같은 권한·범위) 본인 개인 할 일과 참여한 모든 프로젝트의 본인 담당 미완료 업무를 한 번에 최대 100건 읽는다. 같은 목록의 산출물 승인 요청은 업무가 아니므로 빼고, 결과에 `approvalRequestsIncluded=false`로 표시한다. `PROJECT`는 프로젝트 WBS를 `WbsTaskService.findTree`로(GET `/api/projects/{projectId}/wbs/tasks`와 같은 권한·범위) 읽어 작업·하위작업을 거르며, 대상은 모델이 준 projectId, 없거나 0 이하면 현재 화면의 프로젝트다. 마감 조건 `due`는 `ANY`(기본)·`OVERDUE`·`TODAY`·`THIS_WEEK`(월~일)·`NEXT_WEEK`·`THIS_MONTH`이고 날짜는 서버가 한국 시간으로 계산한다. 지연은 FR-AIR-01과 같이 마감일이 오늘보다 앞선 미완료 항목이며, 하위작업이 있는 작업의 상태는 화면과 같이 하위작업 상태로 정한다. `PROJECT`만 `status`(`OPEN`(기본, 미완료)·`ALL`·`TODO`·`IN_PROGRESS`·`REVIEW`·`DONE`)와 `mineOnly`(본인 담당만)를 받고, `MY`에 `OPEN`이 아닌 상태를 주면 `PROJECT_ONLY_FILTER`를 돌려준다. 결과는 `MY`는 할 일 화면 순서, `PROJECT`는 마감일 순(마감 없음은 끝)으로 15건까지다. `hasMore`, 모두 확인했는지(`complete`), `PROJECT`면 조건에 맞는 전체 수(`matched`)를 함께 담아 일부만 보고 '전체'라고 답하지 않게 한다. 모델에는 제목(100자)·마감일·지연 여부·상태와, `PROJECT`면 시작일·진척률·하위작업 여부·본인 담당 여부만 보낸다. 담당자 이름·프로젝트 이름은 보내지 않는다(NFR-09). 출처는 `PERSONAL_TODO`(`personal_todos.id`, `AgentSourceType`에 추가)·`TASK`로 남긴다(NFR-10). 잘못된 입력은 조회 없이 `INVALID_SCOPE`·`INVALID_DUE`·`INVALID_STATUS`·`PROJECT_REQUIRED`를, 서비스 오류는 원문 없이 `PROJECT_TASKS_DISABLED`(WBS 기능 꺼짐)·`PROJECT_NOT_FOUND`·`TASKS_UNAVAILABLE`만 돌려준다.
- `search_projects`(FR-PRJ-01): 이름이나 코드의 일부(`query`)로 내가 볼 수 있는 프로젝트를 찾아 `projectId`를 알려 준다. 다른 도구(`search_tasks`·`search_calendar`의 `PROJECT`)에 쓸 프로젝트 ID를 얻는 첫 단계다. 프로젝트 목록 화면(GET `/api/projects`)과 같은 `ProjectQueryService.findPage`를 보관 제외(`archived=false`)로 한 번에 100건씩 최대 3번 읽어 서버에서 이름·코드를 거른다(이름 검색 조건이 서비스에 없어서다). 띄어쓰기·대소문자는 무시하고 끝의 '프로젝트'는 뗀 채 비교하며, 이름이나 코드가 그대로 같으면 `exactMatch=true`로 앞에 둔다. 검색어를 비우면 볼 수 있는 프로젝트 목록을 준다. 한 번에 15건까지 돌려주고, 조건에 맞는 전체 수(`matched`)·완전 일치 수(`exactMatches`)·`hasMore`·모두 확인했는지(`complete`)를 함께 담는다. 3번 읽어도 목록이 남아 있으면 `complete=false`로 알려 일부만 보고 '없다'고 답하지 않게 한다. 모델에는 ID·코드·이름·상태·기간·내 역할(`myRoles`)만 보내고 PM·부서 이름은 보내지 않는다(NFR-09). 출처를 남기지 않으며 '조회했음'도 표시하지 않는다(표시하면 출처가 없다는 이유로 최종 답이 '관련 문서 없음'으로 바뀐다). 프로젝트 ID는 다른 도구를 부르기 위한 중간 값이고, 그 도구들이 출처를 남긴다. 잘못된 입력은 조회 없이 `UNAUTHORIZED`·`INVALID_QUERY`를, 서비스 오류는 원문 없이 `PROJECTS_UNAVAILABLE`만 돌려준다.
- `search_meetings`: 프로젝트 회의록을 찾아 결정 사항과 할 일을 알려 준다. 대상은 모델이 준 `projectId`, 없거나 0 이하면 현재 화면의 프로젝트이고, 둘 다 없으면 조회 없이 `PROJECT_REQUIRED`를 돌려준다. 회의록 목록 화면과 같은 `MeetingService.findPage`(제목·본문·결정·할 일에서 `query` 검색, 최신순)를 한 번에 100건씩 최대 3번 읽고, 기간은 서버가 한국 시간으로 거른다(서비스에 날짜 조건이 없어서다). 모델은 기간 종류(`ANY`(기본)·`THIS_WEEK`(월~일)·`LAST_WEEK`·`THIS_MONTH`·`LAST_MONTH`·`CUSTOM`)만 보내고, `CUSTOM`은 `yyyy-MM-dd` 양끝 포함 최대 366일이다. 조건에 맞는 최신 회의 5건까지만 `MeetingService.get`으로 열어 제목·시각·결정(최대 8개, 150자)·할 일(최대 8개: 내용·기한·상태·연결된 업무 ID)을 보낸다. 검색어가 제목·결정·할 일에는 없고 본문에만 있으면 그 둘레 약 300자를 `excerpt`로 함께 보낸다(본문 일부가 외부 LLM으로 나가므로 NFR-09 팀 확인이 필요하다). 참석자·작성자·담당자 이름은 보내지 않는다(NFR-09). 결과는 `GuardedToolCallback`의 4,000자 제한에 잘리지 않게 3,200자 안에서 끊고, 담지 못한 회의는 출처로도 남기지 않는다. 조건에 맞는 전체 수(`matched`)·`hasMore`·모두 확인했는지(`complete`)를 함께 담아, 일부만 보고 '없다'고 답하지 않게 한다. 출처는 회의별 `MEETING`(meetings.id)이다. '조회했음'은 표시하지 않는다(표시하면 0건일 때 출처가 없다는 이유로 최종 답이 '관련 문서 없음'으로 바뀐다). 잘못된 입력은 조회 없이 `UNAUTHORIZED`·`INVALID_QUERY`·`INVALID_PERIOD`를, 서비스 오류는 원문 없이 `MEETINGS_DISABLED`(회의록 기능 꺼짐)·`PROJECT_NOT_FOUND`(없거나 볼 수 없는 프로젝트)·`MEETINGS_UNAVAILABLE`(그 밖)만 돌려준다.
- `search_knowledge`(FR-KB-03): 지식 허브 문서를 찾는다. 관리자가 직접 쓴 전사 공용 문서(`COMPANY_NOTE`, 최대 3건)를 먼저, 승인된 등록 문서(`KB`)를 그다음에 두고 합쳐서 최대 5건을 돌려준다. 두 종류는 ID 체계가 달라 결과마다 `sourceType`을 함께 보낸다. 관리자 문서는 의미 검색 색인에 없어 `KnowledgeHubCompanyNoteFinder`가 제목·본문에 질문의 핵심 단어가 절반 이상 들어 있는지로 찾으므로, 뜻만 같고 단어가 다르면 찾지 못한다. 본문은 `read_document`가 `KnowledgeHubCompanyNoteService.get`으로 읽으며, 개인 노트 ID면 `NOT_FOUND`다.
- `read_document`: 검색 결과 한 건의 본문을 읽어 온다(요약은 모델이 한다). `sourceType`은 `NOTE`·`KB`·`COMPANY_NOTE`·`MEETING`·`TASK`(대소문자 무관), 그 밖은 `INVALID_SOURCE_TYPE`이다. 노트는 화면이 여는 `NoteService.getNote`와 같은 규칙(소유자·공유받은 사람)이고 `sourceId`가 없거나 0 이하면 화면에서 보고 있는 노트를 읽는다. 지식 허브는 `KnowledgeHubBrowseService.getPublished`로 열람 권한과 공개 상태를 확인해 승인된 버전만 읽고 `versionNo`를 함께 보낸다. 회의록은 `MeetingService.get`, 업무는 `TaskDetailService.find`(업무 상세 화면과 같음)로 읽으며, 둘은 `projectId`가 없거나 0 이하면 현재 화면의 프로젝트를 쓰고 둘 다 없으면 `PROJECT_REQUIRED`를 돌려준다. 업무는 설명을 본문으로, 완료 조건·기간·상태·진행률을 함께 보낸다. 챗봇 파일 업로드와 프로젝트 파일은 대상이 아니다(추출 방식 미정). 본문은 한 번에 최대 3,000자씩 주고, 결과 전체가 `GuardedToolCallback`의 4,000자 제한 안(3,900자)에 들도록 줄바꿈·따옴표가 많으면 조각을 줄인다(이모지 한가운데서는 끊지 않는다). 남은 본문이 있으면 `totalLength`·`hasMore`·`nextOffset`으로 알려 모델이 앞부분만 읽었다고 밝히거나 `offset`으로 이어 읽게 한다. 회의록의 결정 사항(최대 8개)·할 일(최대 6개)과 업무의 완료 조건·기간은 첫 조각(`offset` 0)에만 담는다. 참석자·작성자·담당자·등록자 이름과 업무 댓글은 보내지 않는다(NFR-09). 단, 본문 안에 적힌 이름과 노트·지식 허브·회의록·업무 본문 자체가 외부 LLM으로 나가므로 NFR-09 팀 확인이 필요하다. 없는 문서와 볼 수 없는 문서는 같은 `NOT_FOUND`로 알려 존재를 드러내지 않는다. 노트·지식 허브의 그 밖의 읽기 실패는 `DOCUMENT_UNAVAILABLE`, 회의록·업무는 `PROJECT_NOT_FOUND`·`MEETINGS_DISABLED`/`TASKS_DISABLED`·`MEETINGS_UNAVAILABLE`/`TASKS_UNAVAILABLE`, 시스템 관리자는 `PROJECT_DATA_NOT_ALLOWED`이며 서비스 원문 메시지는 보내지 않는다. 그 밖의 입력 오류는 `UNAUTHORIZED`·`SOURCE_ID_REQUIRED`·`INVALID_OFFSET`이다. 읽어도 '조회했음'은 표시하지 않고, 읽은 문서는 `NOTE`·`KB`·`COMPANY_NOTE`·`MEETING`·`TASK` 출처로 남긴다.
- `get_project_status`: 프로젝트의 진행 현황을 서버가 센 숫자로 돌려준다(진척률·단계, 이번 기간에 끝낸·진행 중인·다음 기간 업무, 마일스톤, 이슈, 지연·병목·과부하 건수, 업무일지 수). `period`는 `THIS_WEEK`(기본)·`LAST_WEEK`·`THIS_MONTH`·`LAST_MONTH`·`CUSTOM`(`from`·`to`, 31일 이내)이고 날짜는 서버가 한국 시간으로 계산한다. 기존 주간 보고서 초안 서비스(`WeeklyReportService.draft`)를 호출하므로 프로젝트 PM만 쓸 수 있다(아니면 `PM_ONLY`, 보관된 프로젝트는 `PROJECT_ARCHIVED`). 위험 건수는 가장 최근 성공한 분석 기준이라 0이 "위험 없음"을 뜻하지 않는다. 보고서를 저장하지 않으며 최종 문장은 모델이 이 숫자와 앞선 대화로 쓴다. 업무·마일스톤은 각 4건까지만 보내고 근거로 남긴다.
- `search_worklogs`: 질문자 본인의 업무일지를 기간으로 읽는다(읽기만 하며 저장·수정하지 않는다). `period`는 `TODAY`·`YESTERDAY`·`THIS_WEEK`(월~일)·`LAST_WEEK`·`THIS_MONTH`·`LAST_MONTH`·`CUSTOM`(`from`·`to`, 31일 이내)이고 날짜는 서버가 한국 시간으로 계산한다. 일지 글은 `WorklogRepository`를 사용자 ID로만 조회해 남의 일지가 나올 수 없다. 글이 비어 있어도 그날 업무 기록이 있으면 함께 돌려주고(`content`는 빈 값, `textWritten=false`), 글도 업무 기록도 없는 날은 뺀다(업무 기록을 남기면 서버가 글 없는 일지 행을 만들기 때문이며, 이 날이 AI가 업무일지 초안을 써 줘야 하는 날이다). 선택 인자 `query`가 있으면 일지 글에 그 말이 든 일지만 남기고(대소문자 무시, 글이 빈 일지는 제외), 비워 두면 거르지 않으며, 200자를 넘으면 `INVALID_QUERY`를 돌려준다. 일지마다 그날의 업무 기록(업무 ID·내용 100자·진행률·사용 시간(분)·완료 여부)을 `WorklogTaskService.findOwned`(업무일지 화면과 같은 권한·범위)로 함께 보내며, 업무 기록을 읽지 못하면 일지 글은 그대로 두고 `taskRecordsUnavailable=true`, 10건을 넘으면 `taskRecordsHasMore=true`로 알린다. 가장 최근 일지 10건까지만 날짜순으로 돌려주고 남으면 `hasMore=true`이며, 결과에 조회 기간(`from`·`to`)·오늘 날짜와 요일을 담는다. 일지 글은 400자까지 보내고, 모델에 보내는 글(일지·업무 기록)은 `AssistantTextMasker`로 가린다(SCRUM-114, NFR-09). 출처는 일지 한 건당 `WORKLOG` 한 장(제목 `yyyy-MM-dd 업무일지`)이다(NFR-10). AI 업무일지 요약 서비스(`WorklogSummaryService`)는 초안을 저장하므로 부르지 않고, 요약은 모델이 이 결과로 답하면서 한다. 잘못된 기간은 `INVALID_PERIOD`, 로그인 정보가 없으면 `UNAUTHORIZED`를 조회 없이 돌려준다.
- `get_project_risks`: 프로젝트의 가장 최근 위험 분석 결과를 읽는다(읽기만 하며 분석을 새로 돌리거나 저장하지 않는다). 대상은 모델이 준 `projectId`, 없거나 0 이하면 현재 화면의 프로젝트이고 둘 다 없으면 조회 없이 `PROJECT_REQUIRED`를 돌려준다. 위험 분석 화면과 같은 `RiskScoreQueryService.find`로 위험 점수·분석 기준일(`baseDate`)·분석한 날(`calculatedDate`, 한국 날짜)·업무 수·지연 발생/지연 위험/진척 부진/정상/완료 건수·과부하 인원(`summary`)과 종료일·마일스톤·후속 업무 영향 건수·계획/예상 종료일·예상 지연 일수(`impact`)를 읽고, `RiskDetectionQueryService.findDelays`로 지연 원인 업무·마일스톤을 영향 일수가 큰 순서로 5건까지(사유 코드 `reasonCode`, 전체 수 `total`) 읽는다. 점수·건수·날짜는 서버가 이미 계산한 값이며 모델이 새로 만들지 않는다. 프로젝트 구성원이면 쓸 수 있고(PM만이 아니다), 계정 종류에 따라 서비스가 줄인 상세(과부하 인원 등)는 null로 오므로 `detailRestricted=true`로 알린다. 분석이 한 번도 없으면 `NO_ANALYSIS`를 돌려 '위험 없음'이라고 답하지 않게 한다. 모델에는 마스킹한 업무·마일스톤 이름과 숫자만 보내고 담당자 이름은 보내지 않는다(NFR-09, SCRUM-114). 원인으로 보여 준 업무·마일스톤은 `TASK`·`MILESTONE` 출처로 남기고(위험 점수에는 맞는 출처 종류가 없어 남기지 않는다), '조회했음'은 표시하지 않는다(표시하면 원인이 0건일 때 최종 답이 '관련 문서 없음'으로 바뀐다). 입력·상태 오류는 조회 없이 `UNAUTHORIZED`·`PROJECT_REQUIRED`·`PROJECT_DATA_NOT_ALLOWED`를, 서비스 오류는 원문 없이 `PROJECT_NOT_FOUND`·`RISK_UNAVAILABLE`만 돌려준다. 대응 방안 추천은 `get_risk_recommendations`가 맡는다.
- `get_risk_recommendations`: 위험을 줄이는 대응 방안을 읽는다(읽기만 하며 분석을 새로 돌리거나 저장하지 않고 실제 업무·계획은 바뀌지 않는다). PM이 위험 분석 화면에서 직접 실행해 저장한 가장 최근 '수동 분석'을 `RiskSnapshotRepository.findManualAnalysisHistory`로 찾고, 위험 분석 화면의 대응 방안 API와 같은 `RiskMitigationRecommendationService.recommend`로 서버가 가상 시뮬레이션해 효과가 확인된 방안을 순위대로 읽는다(5건까지: 순위·방안 이름·종류·대상 업무·위험 점수와 예상 종료일·지연 일수의 적용 전후). AI 설명을 만드는 `RiskMitigationExplanationService.explain`은 LLM을 부르므로 쓰지 않는다. 대상은 모델이 준 `projectId`, 없거나 0 이하면 현재 화면의 프로젝트이고 둘 다 없으면 조회 없이 `PROJECT_REQUIRED`를 돌려준다. 수동 분석 이력을 찾기 전에 `RiskDetectionQueryService.findDelays`로 같은 위험 상세 열람 권한을 먼저 확인하며 대상 업무 이름도 여기서 얻는다(지연 목록에 없는 업무는 이름을 비운다). PM만이 아니라 위험 상세를 볼 수 있는 구성원이면 쓸 수 있다. 수동 분석이 한 번도 없으면 `NO_MANUAL_ANALYSIS`를 돌려 방안을 지어내지 않고 PM이 위험 분석 화면에서 분석을 먼저 실행하도록 안내하게 한다. 모델에는 마스킹한 대상 업무 이름과 숫자만 보내고 담당자 이름·ID는 보내지 않는다(NFR-09, SCRUM-114). 대상 업무는 `TASK` 출처로 남기고, '조회했음'은 표시하지 않는다(방안이 0건이라는 것도 답이므로). 입력·상태 오류는 조회 없이 `UNAUTHORIZED`·`PROJECT_REQUIRED`·`PROJECT_DATA_NOT_ALLOWED`를, 서비스 오류는 원문 없이 `PROJECT_NOT_FOUND`·`RISK_UNAVAILABLE`만 돌려준다.
- `open_risk_report`: 사용자를 프로젝트의 리스크 보고서 탭으로 안내한다(시나리오 2-6). 보고서를 만들거나 저장하지 않고 데이터도 바꾸지 않으며, 이동 안내 값 `AgentNavigation`(`target=RISK_REPORT`, `projectId`)만 수집함(`ToolCallCollector.navigate`, 한 요청에 한 건)에 담는다. 안내하기 전에 `RiskDetectionQueryService.findDelays`로 위험 분석 화면과 같은 열람 권한을 확인하고(시스템 관리자는 `ProjectDataGuard`로 먼저 막는다) 권한이 없으면 이동 안내를 담지 않는다. 대상은 `projectId`, 없거나 0 이하면 현재 화면의 프로젝트이고 둘 다 없으면 `PROJECT_REQUIRED`다. 출처를 남기지 않고 '조회했음'도 표시하지 않는다(표시하면 출처가 없다는 이유로 최종 답이 '관련 문서 없음'으로 바뀌어 안내 문장이 사라진다). 최종 결과(`ToolCallingAiAgentService.toResult`)에서 이동 안내가 있으면 `ANSWERED`로 돌려주고, 모델이 문장을 쓰지 않았으면 '리스크 보고서 탭으로 이동합니다.'를 쓴다. 화면(FE)과의 약속: 챗봇 SSE `result` 이벤트에 `navigation: { target: "RISK_REPORT", projectId }`를 추가했고(없으면 null, 기존 필드는 그대로), 화면은 이 값이 있으면 해당 프로젝트의 리스크 보고서 탭으로 이동한다. 오류는 조회 없이 `UNAUTHORIZED`·`PROJECT_REQUIRED`·`PROJECT_DATA_NOT_ALLOWED`를, 서비스 오류는 원문 없이 `PROJECT_NOT_FOUND`·`RISK_UNAVAILABLE`만 돌려준다.
- `search_project_notes`: 프로젝트 노트 탭에 공유된 노트에서 찾는다(내 개인 노트는 `search_notes`가 맡는다). 프로젝트 노트 화면 API(`ProjectNoteController`)와 같은 순서로 `ProjectAccessPolicy.getVisibleProject`와 노트 기능 사용 여부를 확인하고, `NoteService.listProjectNotes`로 목록을 읽은 뒤 노트마다 `NoteAccessPolicy.canRead`를 다시 확인한다. `query`는 띄어쓰기로 나눈 단어(5개까지)가 제목·본문에 모두 들어 있는 노트를 고르고(대소문자 무시), 비우면 최근 노트를 준다(200자를 넘으면 `INVALID_QUERY`). 한 번에 5건까지 돌려주고 남으면 `hasMore=true`이며, 모델에는 제목과 본문 앞 400자만 `AssistantTextMasker`로 가려 보낸다(NFR-09). 대상은 `projectId`, 없거나 0 이하면 현재 화면의 프로젝트이고 둘 다 없으면 `PROJECT_REQUIRED`다. 읽은 노트는 `NOTE` 출처로 남기고 '조회했음'을 표시해 결과가 없으면 '관련 문서 없음'으로 답하게 한다. 오류는 조회 없이 `UNAUTHORIZED`·`INVALID_QUERY`·`PROJECT_DATA_NOT_ALLOWED`를, 서비스 상태로 `NOTES_DISABLED`(노트 기능 꺼짐)·`PROJECT_NOT_FOUND`(없거나 볼 수 없는 프로젝트)·`NOTE_SEARCH_UNAVAILABLE`(그 밖)만 돌려준다.
- 프로젝트 데이터 차단: 화면 API는 보안 설정에서 `/api/projects/**`를 USER·EXECUTIVE에게만 열지만, 챗봇은 `/api/ai/assistant`로 들어와 서비스를 직접 부른다. 그래서 프로젝트 데이터를 읽는 도구(`search_projects`, `search_meetings`, `get_project_risks`, `get_risk_recommendations`, `search_project_notes`, `search_calendar`·`search_tasks`의 `PROJECT`, `read_document`의 `MEETING`·`TASK`)는 서비스를 부르기 전에 `ProjectDataGuard`로 같은 기준을 다시 확인하고, 시스템 관리자에게는 조회 없이 `PROJECT_DATA_NOT_ALLOWED`를 돌려준다(요구사항 명세서 3.1). `MY`는 각 서비스가 시스템 관리자에게 본인 개인 데이터만 보여 주므로 따로 확인하지 않는다.
### 개인 일정 API (FR-PSN-02, SCRUM-120)

- `GET /api/me/events?from&to&page&size`: 본인 일정 중 `[from, to)`와 겹치는 일정. `from < to`, 최대 366일.
- offset 페이지: `page`는 0부터(기본 0), `size`는 1~100(기본 20). `response`는 `{items, page, size, hasNext}`이며 `startAt`, `id` 오름차순이다. `hasNext`일 때 다음 페이지를 요청한다.
- `POST /api/me/events`는 등록(201), `PATCH /api/me/events/{eventId}`는 전체 필드 교체이다. 타인 일정 수정과 없는 일정은 모두 404이다.
- V17은 `personal_events`를 추가한다. develop의 기존 V15·V16을 보존한다. 이미 이전 번호로 적용한 DB에는 자동 repair를 실행하지 말고 이력을 점검한다.
- `GET /api/me/calendar?from&to&page&size`는 개인 일정과 현재 담당 업무를 통합 조회한다. 업무 기간은 한국 날짜의 시작부터 종료일 다음 날 00:00까지이며 재배정·기간·상태 변경을 WBS 원본에서 즉시 읽는다.
- 마일스톤·회의 일정 통합과 프로젝트별 색상은 후속 범위다.
- API 명세: [06-2. 개인 일정·업무일지](https://jnu-team-aaptc1y6.atlassian.net/wiki/spaces/CoreviaAI/pages/23396356).

### 업무일지 API (FR-PSN-03, SCRUM-121)

- `GET /api/me/worklogs?from&to`: 날짜 양끝 포함 최대 366일의 본인 노트, 저장된 날짜만 반환한다. 날짜당 1건이므로 최대 366건이다.
- `GET /api/me/worklogs/{logDate}`: 본인 노트 조회, 없으면 404. `PUT`은 생성·교체이며 본문은 최대 10,000자, 같은 내용 재저장 시 수정 시각을 유지한다.
- 첫 동시 저장은 `users` 행 잠금과 `(user_id, log_date)` 유일 제약으로 직렬화한다. 직접 JPA 잠금의 timeout/실패는 원문·DB 정보를 노출하지 않는 409 `CONCURRENT_MODIFICATION`으로 변환한다.
- `PUT /api/me/worklogs/{logDate}/tasks/{taskId}`는 본인 담당 업무의 연결 본문·진척률·당일 소요 시간·완료를 한 트랜잭션으로 반영한다. 완료는 100%를 요구하고 하위업무 변경 시 상위 진척률을 가중 집계한다.
- `GET /api/me/worklogs/{logDate}/tasks`는 본인 연결 기록, `GET /api/projects/{projectId}/worklogs?from&to`는 PM에게 해당 프로젝트의 연결 기록만 반환한다. 개인 날짜별 본문은 PM에게 노출하지 않는다.
- V18은 `worklogs`, V19는 `worklog_tasks`, V20은 사용자 표시 언어를 추가한다.
- 연동 결정은 [ADR 폴더](https://jnu-team-aaptc1y6.atlassian.net/wiki/spaces/CoreviaAI/folder/30343178), 개인 본문 저장은 [06-4](docs/sequence/06-4-worklog-upsert.drawio), 연결 업무 저장은 [06-5](docs/sequence/06-5-worklog-task-save.drawio)를 본다.

### 목록 페이지네이션 (커서)

- 요청: `?cursor={이전 응답의 nextCursor}&size=20` (기본 20, 최대 100). 첫 페이지는 `cursor` 없이 요청한다.
- 응답: `{"items": [...], "nextCursor": "..." | null, "hasNext": true | false}`
- 정렬은 API마다 고정한다: 사용자 목록·변경 이력·프로젝트 목록은 id 내림차순(최신순), 부서 목록은 id 오름차순(상위 부서가 먼저 와서 트리 구성이 쉬움), 프로젝트 멤버 목록은 id 오름차순(등록순), 프로젝트 멤버 이력은 id 내림차순(최신순).
- 커서는 불투명 문자열이며 형식이 틀리면 400 `INVALID_CURSOR`. size+1개를 읽어 다음 페이지 여부를 판단한다(count 쿼리 없음).

### 중복 요청(idempotency)

- 사용자 추가: `loginId`가 자연 키다. 같은 요청을 다시 보내면 409 `DUPLICATE_LOGIN_ID`로 끝나고 계정은 하나만 생긴다. 별도 Idempotency-Key는 쓰지 않는다.
- 부서 추가: (상위 부서, 이름)이 자연 키다. 재전송은 409 `DUPLICATE_DEPARTMENT_NAME`.
- AI 초안 반영: `draftToken`이 1회용 키다. 재전송·동시 반영은 409 `AI_DRAFT_ALREADY_APPLIED`. 초안 생성은 부수효과가 없어 재전송하면 새 초안·새 토큰이 나온다.
- 프로젝트 생성: `code`가 자연 키다. 재전송은 409 `DUPLICATE_PROJECT_CODE`로 끝나고 프로젝트는 하나만 생긴다(사전 검사 + `uk_projects_code`).
- 멤버 초대: (프로젝트, 사용자)가 자연 키다. 재전송은 409 `ALREADY_PROJECT_MEMBER`. 제외 재전송은 404 `PROJECT_MEMBER_NOT_FOUND`, 역할 변경 재전송은 같은 역할이라 변경 없음.
- 수정·상태 변경(PATCH): 현재와 같은 값이면 변경·이력 없이 현재 상태를 돌려준다. 역할 변경·비활성화는 DB 커밋 후 세션을 끊는데, 세션 저장소 장애로 실패하면 오류가 반환되고 같은 요청을 다시 보내면 세션 끊기만 다시 수행된다.

## 7. Database와 Migration

- 저장소: PostgreSQL (`users`, `local_credentials`, `login_history`, `departments`, `audit_logs`, `projects`, `project_departments`, `project_actors`, `project_features`, `project_members`, `project_phases`, `project_member_histories`, `wbs_tasks`, `wbs_dependencies`, `milestones`, `milestone_tasks`, `task_histories`, `board_columns`, `ai_drafts`, `risk_analysis_runs`, `risk_detections`, `user_files`, `user_file_folders`, `file_favorites`, `user_file_favorites`, `code_groups`, `codes`, `i18n_labels`, `error_logs`), Redis (세션, AI 초안 토큰). 테이블 정의는 Confluence [BE_ERD](https://jnu-team-aaptc1y6.atlassian.net/wiki/spaces/CoreviaAI/folder/12878096) 도메인 페이지 참고. ERD 원본은 `docs/erd/`의 drawio·png, 시퀀스 원본은 `docs/sequence/`의 drawio·png다. 설명 문서는 Confluence에 있다.
- 시각은 모두 UTC instant(`timestamptz`)로 저장한다. KST 표시는 응답·화면 경계에서 변환한다.
- 동시성: 로그인 시 `users` → `local_credentials` 순서로 `SELECT … FOR UPDATE`해 같은 계정의 동시 로그인과 실패 횟수 갱신을 순서대로 처리한다. 비밀번호 변경·초기화는 `local_credentials`만 잠근다. 두 테이블 모두 `version`으로 낙관적 잠금도 건다.
- 동시성(관리자 기능): `users`·`departments`는 `version` 낙관적 잠금으로 동시 수정을 막고 충돌 시 409 `CONCURRENT_MODIFICATION`. 마지막 관리자 보호는 활성 관리자 행을 `FOR UPDATE`로 잠근 뒤 확인한다. 아이디·부서 이름 중복은 사전 검사 + DB 유니크 제약으로 막는다(최상위 부서 이름은 NULL 특성상 사전 검사만).
- V2(`V2__create_departments_and_audit_logs.sql`): `departments`, `audit_logs` 생성, `users`에 NULL 허용·기본값 컬럼만 추가해 기존 행과 V1 기준 코드에 영향 없음(expand). 되돌릴 때는 추가 컬럼·테이블을 지우는 새 버전을 추가한다.
- V3(`V3__create_projects.sql`): `projects`, `project_actors`, `project_members`, `project_phases` 테이블만 새로 만든다(기존 테이블 변경 없음). 프로젝트 기간은 달력 날짜라 `DATE`로 저장한다(UTC 시각 아님). enum 컬럼은 `audit_logs.action`과 같이 CHECK 제약 없이 이름을 저장한다. 되돌릴 때는 네 테이블을 지우는 새 버전을 추가한다.
- V4(`V4__create_project_member_histories.sql`): `project_member_histories`만 새로 만든다(기존 테이블 변경 없음). `change_type`은 닫힌 값이라 CHECK 제약을 두고, `before_actor`·`after_actor`는 `project_members.actor`와 같이 CHECK 없이 저장한다. 되돌릴 때는 이 테이블을 지우는 새 버전을 추가한다.
- V5(`V5__align_projects_with_final_spec.sql`, 요구사항명세 최종안 반영): `users.can_create_project` 삭제, `projects.start_date`·`end_date` NULL 허용, `projects.template` 추가(기존 행은 `IT_PROJECT`), `project_departments` 신설 후 `projects.department_id` 이관·삭제, `projects.pm_user_id` 삭제(PM은 `project_members.actor = PM`), `project_features` 신설(기존 행은 IT 템플릿 기본 모듈), 멤버 이력 CHECK에 `PM_ADDED`·`PM_RELEASED` 추가. 컬럼을 지우므로 같은 버전의 애플리케이션과 함께 배포해야 한다(이전 버전은 지운 컬럼을 읽음). 되돌릴 때는 컬럼을 다시 추가하고 새 테이블에서 값을 채우는 새 버전을 추가한다(roll-forward). 실행 전 운영 DB 백업을 확인한다.
- V6(`V6__create_wbs.sql`): `wbs_tasks`, `wbs_dependencies`, `milestones`, `milestone_tasks`만 새로 만든다(기존 테이블 변경 없음). 단계(`project_phases`) 연결 컬럼은 두지 않는다(ERD 04). `source`·`dependency_type`은 닫힌 값이라 CHECK, `wbs_tasks.status`는 공통 코드 TASK_STATUS로 값이 늘 수 있어 CHECK 없음. 업무 상세 컬럼(유형·우선순위·칸반 컬럼 등)은 FR-TSK-01·02에서 추가한다. 되돌릴 때는 네 테이블을 지우는 새 버전을 추가한다.
- V7(`V7__create_ai_drafts.sql`): `ai_drafts`(ERD 10)만 새로 만든다. `feature`·`status`는 닫힌 값이라 CHECK(AI 기능이 늘면 CHECK도 새 버전으로 수정). `output`은 TEXT(AI 결과 JSON). 보관 기간(1년, NFR-07) 정리는 FR-ADM-04. 되돌릴 때는 테이블을 지우는 새 버전을 추가한다.
- V21(`V21__create_risk_analysis.sql`): `risk_analysis_runs`·`risk_detections`(ERD 10)만 새로 만든다. `status`·`detection_type`·`reason_code`·`target_type` CHECK, `uk_risk_analysis_runs_run_date`, 감지 인덱스 2개. 점수·대응 테이블은 후속. 되돌릴 때는 두 테이블을 지우는 새 버전을 추가한다.
- V8(`V8__create_code_groups_and_codes.sql`): `code_groups`, `codes`만 새로 만들고 4개 그룹(RISK_LEVEL·TASK_STATUS·REQUEST_RESULT·PROJECT_STATUS)과 코드를 시드한다(기존 테이블 변경 없음). 되돌릴 때는 두 테이블을 지우는 새 버전을 추가한다.
- V89(`V89__create_user_files.sql`, SCRUM-206): 개인 파일 `user_file_folders`·`user_files`만 새로 만든다(기존 테이블 변경 없음, DB 방식 A). 폴더 연결은 `(id, owner_user_id)` 복합 FK라 같은 소유자의 폴더만 가리킨다. develop에 V87(`V87__unify_request_idempotency.sql`)과 V88(`V88__add_risk_impact_detail_columns.sql`, 리스크 지표 명세 정합)이 이미 반영되어 있어 V89로 매겼다. 되돌릴 때는 두 테이블을 지우는 새 버전을 추가한다. 사람당 전체 용량 제한이 없어 서버 디스크가 찰 수 있다(운영 모니터링 필요, 미정).
- V93(`V93__create_file_favorites.sql`, SCRUM-207): 즐겨찾기 `file_favorites`·`user_file_favorites`(PK `(user_id, file_id)`, 파일 FK `ON DELETE CASCADE`, 파일 쪽 인덱스)를 새로 만들고, `user_files`에 UK `(id, owner_user_id)`를 더해 개인 즐겨찾기가 복합 FK로 본인 파일만 가리키게 한다(expand, 기존 행 영향 없음). `db/vendor/postgresql`에 V92까지 있어 V93으로 매겼다. 되돌릴 때는 두 테이블과 UK를 지우는 새 버전을 추가한다. 폴더 이름 바꾸기·삭제와 복사는 스키마 변경이 없다.
- 공통 코드 규칙(FR-ADM-07, NFR-20): 화면은 상태값을 하드코딩하지 않고 `GET /api/codes/{groupCode}`의 코드·`labelKey`로 표시한다. 코드 값·라벨 키는 고정이고 관리자는 정렬 순서만 바꾼다(재배포 없음). 코드 추가·삭제와 사용 여부(`active`) 변경은 마이그레이션으로만 한다(FR-ADM-07 인수 기준: 코드 값 수정·삭제 불가). 표시 텍스트는 라벨 키로 다국어 라벨(FR-ADM-06)에서 바꾼다. 라벨 키 규칙: 그룹 `codeGroup.<GROUP>`, 코드 `code.<GROUP>.<CODE>`(서버가 만듦, `CommonCode.groupLabelKey`·`codeLabelKey`). 코드 그룹·코드 추가와 enum과 짝인 그룹(TASK_STATUS = `WbsTaskStatus`, PROJECT_STATUS = `ProjectStatus`)의 값 변경은 기능 수정이라 새 마이그레이션 + enum 변경을 함께 한다(`CodeSeedConsistencyTest`가 어긋나면 실패).
- V9(`V9__create_i18n_labels.sql`): `i18n_labels`만 새로 만들고 V8 공통 코드의 라벨 키 18개(그룹 4 + 코드 14)를 한국어·영어·번체 중국어로 시드한다(기존 테이블 변경 없음). 되돌릴 때는 테이블을 지우는 새 버전을 추가한다.
- V10(`V10__create_error_logs.sql`): `error_logs`와 인덱스 `idx_error_logs_occurred_at`, `idx_error_logs_error_type_occurred_at`만 새로 만든다(기존 테이블 변경 없음). 되돌릴 때는 테이블을 지우는 새 버전을 추가한다.
- V11(`V11__add_task_details_and_histories.sql`): `wbs_tasks`에 `task_type`(NOT NULL 기본 'TASK', CHECK TASK·DEFECT)·`priority`(NOT NULL 기본 'MEDIUM', CHECK HIGH·MEDIUM·LOW)·`completion_criteria`·`completed_at`을 추가(expand, 기존 행은 기본값)하고 `task_histories`(JSONB 전·후 값, `actor_user_id` FK, `task_id` FK 없음, `idx_task_histories_task_id_id`)를 만든다. `activity_type`은 코드 enum 기준이라 CHECK 없음. 기존 작업의 과거 이력은 만들지 않는다. 되돌릴 때는 이력 테이블을 지우고 네 컬럼을 삭제하는 새 버전을 추가한다(코드 배포 뒤 contract).
- V12(`V12__create_board_columns.sql`): `board_columns`(CHECK 상태·이름 공백 불가·순서 > 0·WIP > 0, `idx_board_columns_project_id`)를 만들고 `wbs_tasks`에 `board_column_id`(FK, NULL 허용, `idx_wbs_tasks_board_column_id`)·`status_changed_at`을 추가한다. 백필: 모든 기존 프로젝트에 기본 컬럼 4개, 기존 작업은 자기 상태의 기본 컬럼(이전에는 모두 TODO), `status_changed_at`은 NULL. 새 상태 코드를 추가하면 CHECK·`WbsTaskStatus`·V8 시드를 함께 바꾼다. 되돌릴 때는 FK·컬럼·테이블을 지우는 새 버전(코드 배포 뒤 contract).
- 다국어 라벨 규칙(FR-ADM-06, NFR-19·20): 화면 코드는 문구를 하드코딩하지 않고 라벨 키만 쓴다. 문구는 `GET /api/i18n/labels`로 언어별로 받아 표시하고(번역 누락은 한국어), 관리자가 `/api/admin/i18n/labels`에서 바꾸면 다음 조회부터 반영된다(서버 캐시 없음, 재배포 불필요). 라벨 키 형식은 영문자로 시작하고 점으로 구분한 영문·숫자·밑줄·하이픈 100자 이하(예: `menu.project.list`), 문구는 500자 이하·제어 문자(줄바꿈 등) 불가. 빈 번역은 NULL(누락)로 저장한다. 새 화면 문구의 라벨은 관리자 API로 등록하거나 마이그레이션으로 시드한다. 공통 코드는 마이그레이션으로만 추가하므로(FR-ADM-07) 코드 그룹·코드를 추가할 때는 라벨 시드도 함께 넣는다(`LabelSeedConsistencyTest`가 1:1을 검증). 라벨은 화면에 텍스트로만 출력한다(HTML로 해석하지 않음).
- Migration: `src/main/resources/db/migration/V{n}__설명.sql`, 기동 시 Flyway 자동 적용. 이미 적용된 파일은 수정하지 않고 새 버전을 추가한다(roll-forward).
- PostgreSQL에서만 되는 migration(pgvector 등)은 `src/main/resources/db/vendor/postgresql/`에 둔다(`spring.flyway.locations`의 `{vendor}`). H2 테스트에서는 실행되지 않는다. Flyway는 폴더 안쪽까지 읽으므로 `db/migration` 안에 하위 폴더로 두지 않는다. 버전 번호는 `db/migration`과 겹치지 않게 이어서 매긴다.
- backup·보존: DB 백업은 NFR-13(일 1회) 기준으로 회사 DB 측 운영. `login_history`·`audit_logs` 1년 보관(NFR-07) 정리 작업은 FR-ADM-04에서 구현 예정. `audit_logs`는 추가만 하고 수정·삭제 API가 없다.

## 8. 외부 연동

| 대상 | timeout | retry | 실패 시 |
|---|---|---|---|
| Redis (세션) | connect 2s, command 2s | 없음 (인증 판정을 추측으로 대신하지 않음) | 503 `외부 서비스에 일시적으로 연결할 수 없습니다` |
| PostgreSQL | HikariCP 기본값 | 없음 | 500 |
| Redis (AI 초안 토큰) | 세션과 같음 | 없음 | 503 |
| LLM 서버 (aiserver) | connect 5s, read 120s, 전체 180s (`app.ai.llm.*`) | 최대 2회. 연결 오류와 429·502·503·504만 재시도(읽기 시간 초과·400번대 요청 오류는 재시도 없음), 지수 대기(0.5s→최대 4s)+지터 | 시간 초과 504 `AI_TIMEOUT`, 연결 정보·연결 실패·재시도 불가 4xx 503 `AI_NOT_READY`, 답 오류 502 `AI_GENERATION_FAILED` |

- timeout 값 근거: 세션 조회는 모든 요청 경로에 있어 NFR-01(2초 응답)을 넘기지 않도록 2초로 정했다. Redis의 overall deadline은 아직 따로 두지 않았다(미정).
- LLM timeout 값 근거: WBS 초안은 출력이 길어 응답이 1분을 넘을 수 있어 read 120초, 재시도를 포함한 전체 180초로 정했다. 요구사항 NFR-03(30초 목표)과 맞지 않으므로 실제 호출(`gpt-6.2-sol`, 작업 8개 이내 제한 입력 1회)에서 약 32초가 걸려 작은 입력에서도 30초를 넘었다. 팀이 목표 또는 값을 조정해야 한다(미정). 재시도는 같은 요청을 다시 보내도 부수효과가 없는 조건(연결 오류·일시 오류 상태)에서만 한다.
- LLM timeout 알려진 한계: JDK `HttpClient`의 요청 시간 제한은 응답 본문을 천천히 받는 중에는 전체 제한을 보장하지 못할 수 있다. 문제가 되면 `sendAsync`와 `orTimeout`으로 바꾼다.
- KB 질문 응답(SCRUM-143)은 위 LLM 값과 별개로 `LlmKbAnswerGenerator`가 LLM 호출을 28초까지만 기다린다(NFR-03 30초). 넘으면 호출을 중단하고 504 `AI_TIMEOUT`이다. WBS 초안과 회의록 정리에는 적용하지 않았다.
- test 대체: `InMemoryAuthSessionStore`·`InMemoryWbsDraftTokenStore`(src/test/integration), AI 호출은 통합 테스트에서 `WbsDraftAiClient`를 `@MockitoBean`으로 대체, H2. LLM 호출 부품은 로컬 가짜 HTTP 서버로, 생성기는 가짜 `LlmClient`로 단위 테스트하며 실제 LLM 서버가 필요 없다.

## 9. 오류 처리와 관측성

- 챗봇 시연 시 `.env`의 `ASSISTANT_STREAM_LOG_LEVEL`을 `DEBUG`로 바꾸고 `docker compose up -d corevia-be`로 다시 띄운 뒤 `docker compose logs -f corevia-be`에서 `assistant.stream`을 찾는다. `POST /api/ai/assistant/stream` 한 건을 SSE의 `requestId`로 따라갈 수 있다. `started`는 처리 시작, `first_model_text`는 모델의 첫 답변 조각 수신, `done`은 서버의 완료 이벤트 전송을 뜻한다. 완료 줄에는 처리 결과와 `aiGenerated`, 경과 시간(ms)이 나온다. 실패하면 오류 코드나 연결 종료 사유가 나온다. 질문·답변·도구 인자·세션 ID는 이 로그에 기록하지 않는다. 전용 로거의 기본값은 INFO라 평소에는 이 로그가 나오지 않는다. 시연이 끝나면 INFO로 되돌리고 같은 명령으로 다시 띄운다.

- 오류 응답은 `ErrorCode` + `ApiResponse.error`. stack trace·내부 정보는 응답에 넣지 않는다.
- 에러 로그(FR-ADM-09): `GlobalExceptionHandler`의 최종 `Exception` 처리기가 미처리 예외를 공통 500(`INTERNAL_SERVER_ERROR`)으로 응답하고 `ErrorLogRecorder`로 `error_logs`에 남긴다. 기록은 별도 트랜잭션(REQUIRES_NEW)이라 원래 작업이 롤백돼도 남고, 기록이 실패해도 응답은 같다(실패는 애플리케이션 로그로만). 업무 예외(`CustomException`)·입력 오류·인증/권한 거부·매핑 없는 경로(공통 404 본문)·스프링 표준 4xx(처리기가 다시 던져 기본 처리)는 기록하지 않는다. 요청 본문·헤더(Authorization, Cookie)·쿼리 문자열은 저장하지 않고 사용자는 ID만 남긴다.
- 마스킹(NFR-06 일부): 에러 로그의 메시지·스택(원인 `Caused by` 메시지 포함)·경로는 `SensitiveValueMasker`로 가린 뒤 자른다(메시지 2000자, 스택 50,000자, 원인 8단계·원인별 프레임 30개). 대상: 비밀 키 이름(password·secret·token·authorization·cookie·apiKey·credential·sessionId 등)의 값, JWT, Bearer/Basic 값, PostgreSQL `Key (..)=(값)`·`Failing row contains (..)`, 이메일, 주민등록번호·휴대폰·전화번호 형태. 고객사명·공정 정보는 대상이 아니다. 애플리케이션 로그(`log.error`)는 아직 마스킹하지 않는다(미정).
- 미구현: 에러 로그 1년 보관 정리(NFR-07). 삭제 정책·스케줄러는 감사 로그 정리(FR-ADM-04)와 함께 정한다.
- 비밀번호·토큰은 로그에 남기지 않는다(요청 DTO `toString` 마스킹, 임시 비밀번호 비로깅).
- 미정: correlation ID, metric·trace, SLO·alert, health check(actuator 미도입), 로그 보존 기간·접근 권한, incident runbook. 운영 배포 전 결정 필요.

## 9-1. 문서와 보안 운영 메타데이터

- 문서 담당자·검증일: 상단 참고 (담당자 미정).
- 민감 정보: 비밀번호(해시만 저장), JWT 서명 키, 로그인 IP·감사 로그 IP(개인정보). 감사 로그 details에는 비밀값을 넣지 않는다. 에러 로그는 저장 전 패턴 마스킹하고 시스템 관리자만 조회한다. 분류 기준·로그 접근 권한: 미정.
- secret rotation·incident 대응 절차: 미정.

## 10. 테스트

테스트는 `src/test` 아래 두 폴더로 나눈다(`build.gradle`의 `test`·`integrationTest` source set).

| 폴더 | 종류 | 실행 | 기준 |
|---|---|---|---|
| `src/test/unit/java` | 단위 테스트 | `./gradlew test` | Spring 컨텍스트·DB 없이 도는 domain 규칙·policy·util. 빠르고 결정적 |
| `src/test/integration/java` | 통합 테스트 | `./gradlew integrationTest` | `@SpringBootTest` + MockMvc + H2(PostgreSQL 모드) + 메모리 세션 저장소로 API·DB·보안 경계 검증 |

`./gradlew check`가 둘 다 돌리고 커버리지 리포트(`build/reports/jacoco/test`)를 합쳐 만든다. 통합 테스트는 단위 테스트 보조 클래스(`support.MutableClock`)를 그대로 쓴다.

- unit: `PasswordPolicyTest`, `LocalCredentialTest`(잠금·초기화), `JwtTokenProviderTest`(만료·위조·용도), `TemporaryPasswordGeneratorTest`, `InitialAdminInitializerTest`, `UserTest`, `CursorCodecTest`, `CursorPageTest`, `AuditChangesTest`
- unit(FR-PRJ-01·06·09): `ProjectCreationPolicyTest`(기간 후입력·순서, 주관 부서 0~N·중복, 운영 방식 활성, 템플릿과 다른 조합 허용, 액터, 기능 모듈, 멤버, 게이트 승인자), `ProjectTypeRulesTest`(운영 방식·기능 모듈·템플릿 기본값 일관성)
- unit(FR-PRJ-04): `ProjectMemberPolicyTest`(초대, 역할 변경·PM 추가·해제·최소 1명, 제외)
- integration(FR-ADM-01): `AuthApiIntegrationTest` (시간 이동 가능한 Clock). 미인증 차단, 로그인 성공·실패 기록, 5회 잠금, 비활성 계정, 30분 무활동 만료·연장, 로그아웃, 비밀번호 변경, 관리자 초기화 흐름, 로컬 로그인 정보가 없는 사용자, 모듈별 보안 체인.
- integration(FR-ADM-02): `AdminUserApiIntegrationTest`(추가→비밀번호 발급→로그인·초기화 감사 로그, 중복 재전송, 부서 필수·비활성 부서, 비활성화 로그인 차단·세션 종료, 역할 변경·세션 종료, 본인 변경 금지, 마지막 관리자 보호, 생성 권한 API 폐지, 이력, 커서 목록·필터·잘못된 커서), `AdminDepartmentApiIntegrationTest`, `AdminSessionTerminationFailureTest`
- integration(FR-PRJ-01): `ProjectCreateApiIntegrationTest`(생성자 PM·5단계·승인자·기능·감사 로그, 기간·주관 부서 생략, 복수 주관 부서, 단계 없음 생성, 단계 없음 규칙·Git 비활성, 코드 정규화·중복, 필수 항목, 생성 권한 개방·경영진 403·관리자 404, 비활성 부서, 선택지), `ProjectQueryApiIntegrationTest`(공개 범위, 복수·무 주관 부서 공개 범위, 상세 404, 멤버·단계 API, 필터, 커서 경계)
- unit(FR-PRJ-07): `AiDraftTest`(DRAFT에서 한 번만 결정, FAILED·결정된 초안은 409), `WbsDraftValidatorTest`(tempId 중복, 참조, 기간·프로젝트 기간 없음·한쪽만 있음, 순환, 담당자), `WbsDraftAiClientTest`(aiserver 계약 변환, 기간 null·기존 작업 단계 null, 없는 단계 502)
- unit(SCRUM-112 aiserver): `AiLlmPropertiesTest`(설정 값 검증), `WixAiLlmClientTest`(요청 형식, 재시도, 시간 초과, 오류 매핑), `WbsPromptBuilderTest`(질문 JSON 구성, 빈 입력 거부), `WbsDraftResponseParserTest`(JSON 읽기, 느슨한 숫자·엄격한 날짜, 형식 오류 502), `WbsDraftResultValidatorTest`(검사 규칙별 통과·위반·경계), `WbsDraftResultNormalizerTest`(공수 반올림 경계, null, 원본 불변), `LlmWbsDraftGeneratorTest`(성공, LLM 오류 전달, 답 형식 오류·검사 위반 502, 빈 입력 시 LLM 미호출)
- integration(FR-PRJ-07): `WbsAiDraftApiIntegrationTest`(ai_drafts DRAFT·FAILED·ACCEPTED·PARTIALLY_ACCEPTED 기록, 생성·반영·토큰 1회용·만료·다른 프로젝트 토큰, 검증 실패 후 같은 토큰으로 재반영, 멤버 아닌 담당자, 기간 없는 프로젝트, 단계 없음·WBS 기능 꺼짐 404, PM 아님 403, AI 사용 불가 503, 감사 로그)
- unit(FR-WBS-01): `WbsTaskTest`(상위 기간 산출·하위작업 없음, 같은 값 판정·공수 scale, 상태 유지), `WbsEditorTest`(역할별 허용·거부: PM, 개발자·QA 본인/남의 작업, 현업 담당자, 역할 없음), `WbsTaskRulesTest`(기간 경계·프로젝트 기간 없음/한쪽, 활성 멤버 담당자)
- integration(FR-WBS-01): `WbsTaskApiIntegrationTest`(3레벨 등록 후 재조회 유지, 조회 권한·404·기능 꺼짐·관리자, 쓰기 권한 매트릭스, 3단계 중첩 거부, 이동·승격·재조회·상위 기간 재산출·형제 version 유지, 같은 위치 재전송 멱등·낡은 version 409·위치 경계, 수정 409·상위 기간 직접 변경 400, 값 검증 경계·다른 프로젝트 작업 404, 항목 수 상한, 삭제 거부·재산출·감사 로그)
- unit(FR-WBS-03): `WbsDependencyCycleValidatorTest`(분기·합류 비순환 그래프, 자기 참조·간접 순환, 중복 간선)
- integration(FR-WBS-03): `TaskDependencyApiIntegrationTest`(전체 교체·해제·멱등, 지연 일수·후행 영향, 역할별 조회·변경 권한, 자기 참조·간접 순환·다른 프로젝트·없는 작업, 입력 개수·ID·기능 경계)
- unit(FR-TSK-01): `WbsTaskTest`(상세 기본값·수정·같은 값 판정, 완료 시각 기록·유지·취소, 유형·우선순위 필수), `TaskHistoryRecorderTest`(변경 없음·공수 scale 무시, 배정·해제, 여러 종류 동시 변경 순서·바뀐 필드만, 이동·상태, 삭제 전 값)
- integration(FR-TSK-01): `TaskApiIntegrationTest`(기본값·지정값 등록과 상세·트리·CREATED 이력, 조회 권한·비공개 404·다른 프로젝트 업무 404·기능 꺼짐·관리자, 수정 권한 매트릭스, DETAILS_CHANGED 전·후 값·같은 값 멱등·낡은 version 409·WBS와 version 공유, 경계값 2000/2001자·누락·허용 밖 값, 배정·변경·해제 이력·개발자 배정 403, 일정·상위 기간 산출·상세 이력·실패 시 이력 없음, 이동·삭제 후 이력 보존·JSONB 객체 저장, 커서 페이지·size 경계·잘못된 커서, V11 기본값·CHECK), `WbsAiDraftApiIntegrationTest.applyDerivesParentSchedule`(AI 반영 CREATED 이력)
- unit(FR-TSK-02): `BoardColumnTest`(기본 4개·라벨 키, WIP 경계: 한도와 같음/+1/없음/1), `BoardLayoutTest`(저장 컬럼·빈 컬럼·없는 컬럼 → 같은 상태 첫 컬럼, 카드 순서, 빈 보드), `WbsTaskTest`(컬럼 이동: 상태·변경 시각, 완료 시각·진척률 100, 같은 상태 컬럼, 완료 이탈), `TaskHistoryRecorderTest`(STATUS_CHANGED 상태·컬럼, BOARD_COLUMN_CHANGED, PROGRESS_CHANGED)
- integration(FR-TSK-02): `BoardApiIntegrationTest`(생성 시 기본 컬럼·단계 없음 프로젝트, 새 작업 배치, 조회·담당자 필터·카드 수, 조회 권한·비공개 404·칸반 꺼짐·관리자, 칸반만 켠 프로젝트(업무 상세 허용·WBS 404·빈 컬럼 작업), 이동 상태 동기화·완료·이력, 멱등·낡은 version 409·WBS와 version 공유, 이동 권한 매트릭스·IDOR 404·입력 400, WIP 경고 경계·필터 무관, 컬럼이 비어 있는 카드의 카드 수(첫 컬럼만)·WIP·삭제 판정, 컬럼 추가·변경·경계값(제어 문자 포함)·감사 로그, 컬럼 20개 상한, 순서 변경·잘못된 순서, 삭제 불변식, 관리 권한, 마일스톤 지연 경고 해제), `migration.V12BoardColumnsMigrationTest`(V11 데이터에 V12 적용: 백필·CHECK), `WbsAiDraftApiIntegrationTest.apply`(AI 반영 작업의 컬럼)
- integration(FR-PRJ-04): `ProjectMemberApiIntegrationTest`(초대·역할 변경·제외·이력), `ProjectMultiPmApiIntegrationTest`(PM 추가·동일 권한·해제·최소 1명·PM 제외·추가 규칙·위임 API 폐지·동시 해제 경쟁), `AdminProjectPmApiIntegrationTest`(재지정, 비활성 PM 전원 제외, 활성 PM 있으면 409, 새 PM 규칙, 관리자 전용), `common.web.CoreviaExceptionHandlerTest`(동시 수정 409)
- unit(FR-ADM-07): `CommonCodeTest`(라벨 키 규칙·최대 길이, 코드·그룹 코드 형식과 길이 경계)
- integration(FR-ADM-07): `AdminCodeApiIntegrationTest`(관리자 전용 404·401, 그룹·코드 목록, 코드 추가·수정·삭제 404, 정렬 순서 변경과 감사 로그 전·후, 본문의 코드 값·라벨 키·사용 여부 무시, 경계값 0/9999, 범위·누락 400, 없는 그룹·코드 404, 같은 값 재전송 무변경), `CodeApiIntegrationTest`(로그인 사용자 조회, 사용 중 코드만·정렬, 관리자 정렬 변경 즉시 반영, 빈 그룹·없는 그룹·형식 오류·비로그인), `code.CodeSeedConsistencyTest`(TASK_STATUS·PROJECT_STATUS 시드 = enum 값·순서, 라벨 키 규칙)
- unit(FR-ADM-06): `LabelLanguageTest`(태그 해석·간체 거부·길이 경계, lang → Accept-Language → ko 순서, 가중치·q=0·형식 오류·과도한 길이), `I18nLabelTest`(정규화·누락 한국어 대체·변경 감지·라벨 키/문구 형식과 길이 경계), `AdminLabelServiceLikePatternTest`(LIKE 이스케이프)
- integration(FR-ADM-06): `AdminLabelApiIntegrationTest`(관리자 전용 404·401, 등록·정규화·감사 로그, 중복 409·형식 400·경계값 100/500자, 수정·언어별 이력, 같은 값 재전송, 옛 version 409, 키 변경·삭제 불가, 커서·키/문구 검색·와일드카드 이스케이프, 누락 필터·잘못된 필터), `LabelApiIntegrationTest`(로그인 없이 조회, 언어 결정 순서, 누락 한국어 대체, 수정 즉시 반영, 비밀번호 변경 강제 세션 허용, 위조 쿠키, Vary 헤더), `LabelSeedConsistencyTest`(코드 라벨 키 1:1·시드 번역)
- unit(FR-ADM-09·NFR-06): `SensitiveValueMaskerTest`(패턴별 마스킹·키 이름 유지, 가릴 것 없는 문장·스택 프레임·고객사·공정 문구 무변경, 숫자 경계, 여러 Caused by, 20만 자 악의적 입력 5초 제한), `ErrorLogTest`(요청 정보·원인 스택, null 값, 가린 뒤 자르기·2000자 경계, 원인 단계·프레임 제한·순환), `AdminErrorLogServicePrefixPatternTest`
- integration(FR-ADM-09): `AdminErrorLogApiIntegrationTest`(관리자 전용 404·401, 미처리 예외 500 공통 응답·내부 정보 미노출·요청 정보·마스킹·쿼리/헤더 미저장, checked 예외, 업무 롤백과 기록 분리, 업무 예외·입력 오류·권한·매핑 없는 경로·415 미기록, 최신순 커서·목록 스택 제외·상세·404, 기간·유형·경로 필터와 경계·400), `ErrorLogRecordFailureTest`(기록 실패 시 같은 500). 예외는 테스트 전용 `support.ErrorTriggerTestController`(/api/test-errors)로 일으킨다
- unit(FR-KB-03, aiserver): `KbPromptBuilderTest`(고정 시스템 지시의 핵심 규칙, 질문·문서 JSON 구성, 3,000자 잘림·`truncated`, 질문·문서 없음 거부), `KbAnswerResponseParserTest`(문서 번호와 답 읽기, JSON 앞뒤 글·코드 블록 무시, 번호 형식·중복 정리, 답 없음 처리, 규칙을 어긴 답 502), `LlmKbAnswerGeneratorTest`(`KB_ANSWER`로 호출해 답 읽기, 답 없음, 요청에 없는 문서 번호 502, LLM 오류 그대로 전달, 문서 없으면 LLM 미호출, 제한 시간 초과 504, 제한 시간 값 검증), `AiGovernancePropertiesTest`(`KB_ANSWER`는 외부 모델 설정이어도 사내 범위 유지)
- unit(FR-KB-03): `KbKeywordExtractorTest`(조사·질문 말 제거, 영문 소문자, 최대 5개, 너무 짧아지는 조사는 유지·중복 제거), `KbEvidenceFinderTest`(여러 단어에 걸린 문서 우선, 5건 제한·같으면 최근 문서, 핵심 단어가 없으면 검색 안 함, 질문자 권한으로 검색), `KbQaRequestTest`(질문 필수·500자 경계, `toString`에 질문 미노출), `KbQaResultTest`(근거 없는 답·빈 답 거부), `KbQaResponseTest`(근거는 링크 정보만), `KbQaServiceTest`(근거 없음이면 AI 미호출, AI가 쓴 문서만 순서대로 근거로 연결, 후보에 없는 번호·답 없음은 '관련 문서 없음', 감사 로그에 질문 원문 미기록, AI 실패 기록 후 원래 오류 전달, 감사 기록이 실패해도 원래 오류 전달)
- integration(FR-KB-03): `KbQaApiIntegrationTest`(승인된 허브 문서로 답·근거·`aiGenerated`, 근거가 없으면 AI 미호출, 승인 전·해제된 문서 미사용, AI 실패 응답과 감사 로그, 빈 질문·긴 질문 400, 미로그인 401)
- unit(SCRUM-206): `FileNameRulesTest`(표시 파일명·Content-Type 정규화, 폴더 이름 0·1·100·101자와 경로 구분자)
- unit(SCRUM-207): `FileKindTest`(확장자 종류·마지막 확장자·점으로 끝남·숨김 파일·대소문자, 쿼리 값), `FileListQueryTest`(q 공백 제거·100/101자, sort·favorite 허용 값, LIKE 이스케이프, 커서 범위·조건 묶음·위조·길이), `FileCopyCommandTest`(공간별 projectId 규칙, 필수 값, 0·음수 ID, 받지 않는 공간)
- integration(SCRUM-207): `ProjectFileApiIntegrationTest`·`PersonalFileApiIntegrationTest`(조건 조합·커서·사람별 즐겨찾기·잘못된 조건 400, 즐겨찾기 멱등·권한·404, 폴더 이름 바꾸기·삭제의 판정 순서·지운 파일 포함 이동·하위 폴더 올림·감사·재삭제 404·지운 폴더로 옮기기 404, 복사 세 방향·새 저장 키·원본 삭제 후 사본 유지·재전송 같은 응답·다른 본문 409·판정 순서·크기 413·시스템 관리자 404)
- integration(SCRUM-206): `PersonalFileApiIntegrationTest`(암호화 저장·201·다운로드 헤더·감사 대상 `PERSONAL_FILE`, 남의 파일·폴더 404와 무변경, 빈 파일·최대 크기 경계 413, 잘못된 요청 400, 소프트 삭제·재삭제 404, 커서·size 경계·잘못된 커서, 폴더 만들기·이동·이름 규칙, 시스템 관리자 사용, 미로그인 401), `FileMenuProjectApiIntegrationTest`(멤버·FILE 기능·보관 제외와 이름·id 정렬, `pm`·`canUpload` 반영, 빈 목록, 시스템 관리자 404·미로그인 401)
- unit(SCRUM-204): `StreamChunkIdFillerTest`(실제로 받은 Haiku 스트리밍 응답을 가짜 서버로 보내 글자와 나뉘어 온 도구 호출을 읽는지, 빠진 항목만 채우고 있는 값은 그대로 두는지, 빈 도구 `arguments`가 `{}`로 바뀌어 전송되는지), `EmphasisMarkFilterTest`(강조 기호 제거, 두 조각에 나뉜 기호, 하나만 쓴 별표 유지).
- 수동(SCRUM-204): `AssistantToolIntentEvalLiveTest`(실제 LLM: 운영과 같은 시스템 지시·도구 14개·가드로 자연어 질문 45개를 보내 `search_projects`·`search_calendar`·`search_tasks`·`search_meetings`·`read_document`·`propose_note_draft`·`get_project_status`·`search_worklogs`·`get_project_risks`·`get_risk_recommendations`·`open_risk_report`·`search_project_notes`·`search_notes`와 조건(프로젝트 이름, 범위·기간·마감·상태·내 담당, 읽을 문서 종류와 ID, 저장 위치, 현황 기간, 업무일지 기간·찾을 말, 위험을 물은 프로젝트, 프로젝트 노트와 개인 노트의 구분·찾을 말)이 맞는지 잰다. 업무·프로젝트·회의록·노트·업무 상세·주간 현황·업무일지·위험 분석·위험 대응 방안·프로젝트 노트 서비스는 가짜 데이터(회의록은 키워드가 든 회의만 돌려준다), 오늘은 2026-12-17 고정, 목표 80% 이상. `AI_LLM_API_KEY`가 없으면 건너뛴다). 2026-12-18 `openai/gpt-6.2-sol` 기준 질문 23개일 때 22/23(프로젝트 이름을 찾은 뒤 업무·일정·회의록을 조회하는 복합 질문, 찾은 뒤 `read_document`로 본문을 읽는 질문 포함)이었고, 그 뒤 노트 저장 질문 2개(C24·C25)와 프로젝트 현황 질문 4개(C26~C29)와 업무일지 질문 3개(C30~C32)와 위험 조회 질문 3개(C33~C35)와 노트 질문 3개(C36~C38, 프로젝트 노트 2개·개인 노트 1개)를 추가해 질문 38개가 되었고, 최신 develop 병합(SCRUM-114 마스킹 포함) 뒤인 2026-12-19에 같은 모델로 다시 재서 32/32(1.00)였고, 위험 조회·노트 질문 6개를 더한 38개도 같은 날 같은 모델로 38/38(1.00)이었고, 위험 대응 방안 질문 3개(C39~C41)를 더한 41개도 같은 날 같은 모델로 41/41(1.00)이었다. 그 뒤 업무일지 작성 요청 질문 2개(C42 작성만, C43 작성 뒤 개인 노트 저장)를 더해 43개가 되었고, 리스크 보고서 탭 이동 질문 2개(C44 화면 프로젝트, C45 프로젝트 이름으로 찾은 뒤 이동)를 더해 45개가 되었다. 이 45개를 같은 날(2026-12-19) 같은 모델로 재서 45/45(1.00)였다(업무일지 작성은 오늘 업무 기록을 읽고 AI 초안으로 답하고 노트 저장 승인 요청까지 이어졌으며, 리스크 보고서 탭 이동 질문 2개도 `open_risk_report`를 불러 이동을 안내했다). 틀린 1건(C09)은 답은 맞았고 모델이 프로젝트 ID를 비움을 뜻하는 0으로 보낸 것을 채점이 틀린 것으로 본 것이라 채점 기준에서 0을 허용하게 고쳤다(고친 뒤 2026-12-19 재측정에서 통과했다). 가짜 데이터 기준이라 실제 DB 동작은 개발서버에서 따로 확인해야 한다. 2026-12-26 `anthropic/claude-haiku-5.5`로 같은 45개를 재서 44/45(0.98)였고 오류는 없었다. 틀린 1건(C12 휴가 규정)은 자료가 없을 때 프로젝트 노트까지 찾아본 것이며 답은 "관련 문서 없음"으로 맞았다. 처음에는 42/45(0.93)였고, 회의록 요약 질문 2개(C22·C25)는 `search_meetings` 설명에 본문을 읽고 답하라는 안내를 넣은 뒤 맞았다.
- 미검증: 같은 사용자 동시 초대·같은 코드 동시 생성의 유니크 제약 경쟁은 DB 제약으로 막지만 자동 테스트는 없다. H2로 검증하므로 PostgreSQL 고유 동작(잠금 대기 시간 등)은 운영 DB에서 확인이 필요하다.
- 테스트 공통(`src/test/integration`): `support.ApiIntegrationTestSupport`(로그인·요청·오류 검증), `support.DatabaseCleaner`(테스트 클래스 간 공유 H2를 FK 역순으로 비움. 테이블을 추가하면 여기도 추가)
- 미검증: `RedisAuthSessionStore`·`RedisWbsDraftTokenStore`는 실제 Redis가 필요해 자동 테스트가 없다(Testcontainers 도입 시 추가). aiserver의 실제 LLM 연결은 수동 테스트 `LlmWbsDraftGeneratorLiveTest`로 1회 확인했다(`AI_LLM_API_KEY`가 없으면 건너뛰고, 자동 테스트는 가짜 LLM 응답만 쓴다). 기간 없는 프로젝트·긴 요구사항 같은 다양한 입력의 안정성과 프롬프트·시간 제한 조정은 남아 있다.
- CI gate: `.github/workflows/DevelopCI.yml`이 PR마다 `./gradlew clean check bootJar`(단위 + 통합 테스트)를 실행한다.

## 11. Build·배포·운영

- `Dockerfile`(multi-stage, JRE 17, non-root) → `compose.yaml`로 BE + Redis 기동. 운영 배포 방식은 NFR-16 배포 가이드 수령 후 확정.
- BE 포트는 nginx 뒤에서만 접근하게 둔다. `server.forward-headers-strategy=framework`로 `X-Forwarded-For`를 접속 IP로 쓰므로, BE 포트를 외부에 직접 열면 IP를 위조할 수 있다.
- graceful shutdown: `server.shutdown=graceful`, 30초.

## 12. 주요 Dependency

| Dependency | 목적 |
|---|---|
| spring-boot-starter-security | 인증·인가 체인 |
| spring-boot-starter-data-redis | 세션 저장소, AI 초안 토큰 |
| spring-boot-starter-flyway, flyway-database-postgresql | 스키마 migration |
| io.jsonwebtoken:jjwt 0.13.0 | JWT 발급·검증 (Apache-2.0) |
| com.h2database:h2 (test) | 테스트 DB |

- Gradle dependency lockfile은 아직 없다(도입 필요, security 가이드 MUST).

## 13. License

- 미정 (사내 프로젝트).

## 14. 개인 TODO (SCRUM-111)

- 기준: FR-PSN-01·권한 매트릭스 3.3. 최초 구현은 원격 `develop`의 `6d39260`, 이후 `14b1322` 병합 검증 기록은 Confluence에 있다.
- 개인 TODO 등록·상세·제목/마감/완료 변경·소프트 삭제와 배정 WBS 실시간 통합 조회를 구현했다. 사용자 결정에 따라 승인 요청 원천은 후속 연결, 삭제는 소프트 삭제, 마감 임박 기본값은3일이다. 이 BE 변경이 승인 원천 기능·FE 화면까지 구현한 것은 아니다.
- API 계약: [Confluence 06. 개인 업무](https://jnu-team-aaptc1y6.atlassian.net/wiki/spaces/CoreviaAI/pages/21561547). ERD 원본은 `docs/erd/06-personal-todos-scrum.drawio`, 생성 시퀀스 원본은 `docs/sequence/06-1-personal-todo-create.drawio`다. 검수 기록은 Confluence에 있다.
- 경로: `GET/POST /api/me/todos`, `GET/PATCH/DELETE /api/me/todos/{todoId}`. 소유자는 로그인 주체에서만 정한다. 기본 목록은 미삭제·미완료 개인 TODO·현재 담당 업무, 완료 개인은 `done=true`. `dueSoonDays` 기본3·명시1~365, `size` 기본20·최대100, 불투명 cursor를 사용한다.
- 날짜: `Asia/Seoul`의 오늘을 기준으로 오늘→임박→지연→이후→마감없음 정렬, 지연은 `overdue`로 표시한다. 커서를 이어가는 동안 정렬 날짜를 고정하고 권한·행 상태는 매번 새로 확인한다.
- 등록은 클라이언트 UUID `requestId`가 필수다. 본인 범위 같은 키·같은 입력의 재전송은 처음 응답, 다른 입력은409. 현재 할 일 내용을 바꿔도 최초 요청 해시를 보존한다.
- DELETE는 본인 항목에 `deleted_at`을 기록하고 최소 정보의 `PERSONAL_TODO_DELETED` 감사 로그를 같은 트랜잭션에 남긴다. 최초·재요청 모두204, 감사는 최초1건이다. 타인·없는 항목과 삭제 후 GET/PATCH는404다. 삭제행의 생성 키는 보존하며 같은 생성 요청 재전송은409 `TODO_DELETED`로 부활·복제를 막는다.
- 삭제행·멱등키의 보존 기간·물리 purge·복구는 운영 결정 미정이며 자동 작업을 도입하지 않았다. 승인 원천은 사용자 승인 후속 범위다. FE는 배정 후1분 이내 표시를 위해1분 이내 재조회해야 한다.
- Migration V13은 `personal_todos`만 추가한다. **운영 V8~V12 예약 작업을 통합·승인하고 순서대로 적용한 뒤 V13을 migrate해야 한다. V13 단독 선적용 금지.** 기본 Flyway outOfOrder=false에서 뒤늦은 V8~V12는 적용에 실패하므로 번호 변경·outOfOrder 임의 활성화로 우회하지 않는다.
- V14는 V13을 수정하지 않고 nullable `deleted_at`·조회 인덱스를 추가한다. V8~V12 → V13 → V14 → 새 API 순서로 배포한다. 구 API는 삭제행을 필터하지 않으므로 삭제 활성화 후 구/신 API 혼용·구 리더로 rollback하지 않는다. 소프트 삭제 보안·검수 기록은 Confluence에 있다.
- 기존 표준 테스트 명령은 그대로다. 현재 오프라인 환경에는 JaCoCo agent0.8.15가 없어 표준 test/check·커버리지 증거를 확보하지 못했다. 별도 작업 공간 init으로 instrumentation만 끈 대체 테스트·빌드 증거와 기존 formatter/lint/lock/security-scan 미구축 한계는 검수 문서에 기록한다.

## 15. 회의록 (SCRUM-122)

- FR-DOC-01: 프로젝트 회의록 작성·목록 검색·상세·수정·삭제. 참석자, 결정사항, 액션아이템은 V22의 별도 테이블에 저장한다. AI 정리와 업무 전환은 후속 기능이다.
- `POST/GET /api/projects/{projectId}/meetings`, `GET/PATCH/DELETE /api/projects/{projectId}/meetings/{meetingId}`. 프로젝트 공개 범위 내 조회, 멤버 생성, 작성자 또는 PM 수정·삭제를 허용하고 회의록 기능이 꺼진 프로젝트는 차단한다. 삭제는 감사 로그를 남긴다.
- 목록은 회의 일시·ID 내림차순 커서, 기본 20건·최대 100건. 제목·본문·결정사항·액션아이템을 부분 검색한다. 수정은 `version`을 요구하고 참석자·결정사항·액션아이템 목록을 전체 교체한다. AI 출처 또는 업무 전환·승인된 항목이 있으면 수정·삭제를 거부해 정보를 보존한다.
- 회의 시각은 UTC instant, 액션아이템 기한은 날짜다. 참석자는 사내 활성 사용자 또는 외부 이름 중 하나를 입력한다. 제목 200자, 본문 50,000자, 결정사항·액션아이템 각 1,000자, 각 목록 최대 100개다.
- 검증: `gradlew.bat check bootJar` 통과. `origin/develop`의 V21 적용 후 V22를 적용한다. 통합 전 최신 마이그레이션 번호를 다시 확인해야 한다.
- 생성 요청에 클라이언트 UUID `requestId`가 필수다. 프로젝트·작성자 범위에서 같은 키와 같은 입력의 재전송은 현재 회의록을 201로 반환하고, 같은 키에 다른 입력은 409다. 수정 후 재전송은 최초 응답이 아니라 현재 상태를 반환한다. 회의록 삭제 후에도 요청 키를 보존하며 동일 요청 재전송은 409로 거부한다. 키 보존·정리 기간은 운영 정책 확정 전까지 무기한이다.
- V23은 `meeting_create_requests`를 추가한다. V22 다음 V23을 적용한 뒤 신 API를 배포해야 하며 구 API와 혼용하면 중복 방지가 보장되지 않는다. 기존 회의록은 생성 키가 없고 변경 전 요청 재전송은 중복 방지 대상이 아니다. 롤백 시 신 API를 중지하고 키 테이블을 보존한다.
