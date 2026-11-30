# ERD develop 동기화 (e2cd24b)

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
