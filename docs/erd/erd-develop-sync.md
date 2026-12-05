# ERD develop 동기화 (e2cd24b)

## SCRUM-183 외부 사용자 계정 (V57)

- `users.account_type`은 `INTERNAL`/`EXTERNAL`, `external_expires_on`은 외부 계정의 마지막 유효일이다. 내부 계정은 만료일이 NULL이다.
- `external_account_projects`는 외부 사용자의 명시적 프로젝트 범위이며 사용자·프로젝트 조합은 UNIQUE다.
- 만료일은 Asia/Seoul 기준 포함 날짜로 해석한다. 다음 날 00:00 스케줄이 계정을 비활성화하고 세션을 끊는다.

## ERD 구현 컬럼 재대조 (develop c44684a)

- Flyway CREATE/ALTER 기준 구현 테이블의 컬럼 이름을 Confluence 도메인 표와 대조했다. `users.preferred_language`, `wbs_tasks.phase_id`, `project_phases.gate_approver_actor` 누락을 표에 보완했다.
- 관리·AI 그림에 `account_requests.pending_login_id`, `ai_drafts.input_hash`를 추가했다. 사용자 그림에는 `department_id`, `job_title`, `preferred_language`를 추가했다.
- 범위에서 제외된 SCRUM-133·178·189·192의 세부 다이어그램과 미구현 지식 허브 스키마는 별도 검토 대상이다. 계획 테이블은 실제 구현으로 표시하지 않는다.

## 스프린트 4 남은 ERD 검토 (develop 9005579)

- SCRUM-196: `user_additional_roles`는 V37에서 구현되며 `users` FK, `(user_id, role)` UNIQUE 및 role CHECK를 갖는다.
- SCRUM-134·195: 지식 허브는 승인된 원본 노트 버전을 참조한다. 독립 본문을 보관하는 기존 KB 그림·표는 과거 계획이며 신규 스키마는 아직 확정되지 않았다.
- SCRUM-190·191: 기존 worklogs·meetings 구조는 구현되어 있으나, 공통 노트·템플릿 연동의 상세 구조는 후속 범위다.
- SCRUM-194: 노트 템플릿의 스키마와 CRUD는 아직 구현되지 않았다.

## SCRUM-193·188·139 및 101·182 확인 (develop 7ba119a)

- `project_action_permissions` (V39): 프로젝트별 액터·행위 권한. `project_id`는 projects FK, `(project_id, actor, action_key)`는 UNIQUE, `scope`는 NONE/OWN/ALL CHECK다. 그림의 같은 UK 표시는 세 컬럼을 함께 뜻한다.
- `project_templates` (V25): `version BIGINT NOT NULL DEFAULT 0`이 있다. 빈 템플릿 키는 `EMPTY`, `status`는 NOT NULL이며 DB 기본값은 없다. `default_config`는 VARCHAR(4000) JSON 텍스트로 phases, actors, features, requiredDeliverables를 저장한다. 보드 컬럼과 액터별 기본 권한은 포함하지 않는다.
- `audit_logs.details`는 VARCHAR(4000)이다. 프로젝트 기본 정보·액터 권한 변경 및 파일 다운로드는 감사 로그에 기록된다. 감사 로그와 login_history는 1년 경과분을 정리한다.
- `files`·`file_folders`는 V38 구조와 일치한다. 파일 저장소 구현 선택 및 순차 인가 검증은 DB ERD로 판정할 수 없다.

기준은 `origin/develop` `e2cd24b`의 Flyway다. V29~V32, V34는 라벨 시드라 테이블 구조에 넣지 않았다. 그림은 기존 drawio의 표 문구만 바꿨고, 표 위치와 연결선은 그대로다.

## meeting_create_requests (V23)

회의록 생성 멱등 키. 기존 회의록은 키 없이 유지한다. 회의록을 삭제하면 이 행은 남고 `meeting_id`만 NULL이 된다. PostgreSQL UNIQUE는 NULL을 여러 행 허용한다.

| 컬럼 | 타입 | NULL | 제약 |
| --- | --- | --- | --- |
| `id` | BIGINT | N | PK, IDENTITY |
| `project_id` | BIGINT | N | FK → projects.id |
| `author_user_id` | BIGINT | N | FK → users.id |
| `request_id` | VARCHAR(36) | N | UK(project_id, author_user_id, request_id) |
| `request_hash` | VARCHAR(64) | N |  |
| `meeting_id` | BIGINT | Y | FK → meetings.id, UNIQUE |

제약 이름: `uk_meeting_create_request`, `uk_meeting_create_request_meeting`. FK 이름은 SQL에 없어 PostgreSQL 기본 이름 `meeting_create_requests_project_id_fkey`, `meeting_create_requests_author_user_id_fkey`, `meeting_create_requests_meeting_id_fkey`다. 새 상자와 새 선은 그리지 않았다.

## ai_drafts.input_hash (V33)

`VARCHAR(64)` NULL, 기본값 없음. 입력 원문의 SHA-256 16진수 64자이고 원문은 저장하지 않는다. 기존 행은 NULL이라 재사용 대상이 아니다.

인덱스 `idx_ai_drafts_reuse (feature, project_id, requested_by, input_hash, created_at)`.

같은 `WBS_DRAFT`·프로젝트·요청자·해시의 DRAFT를 기본 10분(`app.wbs.ai-draft.reuse-window`) 동안 재사용한다. 재사용은 AI를 다시 부르지 않는다. 반영 토큰은 재사용이어도 새로 발급한다. 출력이 없거나 JSON을 읽지 못하면 새로 생성한다.

## notifications (V27)

구현. CHECK 유형은 ASSIGNED, MENTIONED, STATUS_CHANGED, DUE_SOON, APPROVAL_REQUESTED, MISSING_TASK, RISK_UP, PROJECT_INACTIVE. 현재 기록하는 값은 ASSIGNED, STATUS_CHANGED, DUE_SOON이다. 나머지 다섯은 예약이다. 채널 CHECK는 IN_APP만. 미확인은 `read_at` NULL. 발생 이력은 지우거나 본문을 고치지 않는다.

## risk_detections

`detection_type`은 DELAY와 OVERLOAD를 저장한다. DELAY 사유는 OVERDUE, PROGRESS_BEHIND, PREDECESSOR_DELAY, MILESTONE_AT_RISK. OVERLOAD 사유는 OVER_ALLOCATION. BOTTLENECK, MISSING, 파급효과는 후속이다.

## project_phases

운영 방식과 무관하게 사용자 정의 0~20개.

## worklogs 조회

`worklogs` 본문은 작성자 본인만 조회한다. PM은 `worklog_tasks`로 연결된 업무의 진척만 본다. 시스템 관리자 캘린더는 개인 일정만 포함한다.
