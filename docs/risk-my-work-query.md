# SCRUM-89 내 업무 리스크 연결 (STEP8B)

저장된 업무별 일정 판정과 본인 공수 전망을 제공한다. 새 테이블·마이그레이션·리스크 저장 API는 없다.

## 1. 기존 GET /api/me/todos

기존 커서/정렬/필터/권한/업무 구분을 유지하고 TASK 행에 아래 필드를 추가한다. 동일 UNION 쿼리에서 최신 포인터와 업무 결과를 연결한다.

```json
{
  "id": 101,
  "source": "TASK",
  "projectId": 12,
  "taskProgress": 45,
  "taskVersion": 3,
  "leafTask": true,
  "risk": {
    "snapshotId": 701,
    "baseDate": "2026-12-09",
    "calculatedAt": "2026-12-09T09:05:00Z",
    "ruleVersion": "PDF01-2",
    "delayJudgment": "DELAY_OCCURRED"
  }
}
```

- TASK: STEP8A 등 동일 스냅샷의 delayJudgment 사용. DELAY_OCCURRED / DELAY_RISK / PROGRESS_BEHIND / NORMAL / COMPLETED. 최신 포인터 누락, 미분석 업무, 상위 작업이면 risk=null. 정상으로 치환하지 않는다.
- PERSONAL: 신규 필드 null. 개인 할 일은 일정 분석용 공수/진척률이 없으므로 기존 dueDate, overdue, done으로만 표시한다(지연 발생 / 일정 정상 / 완료 등). AI 판정으로 표시하지 않는다. 마감 미입력은 별도 표시.
- DELIVERABLE_APPROVAL: 신규 필드 null. 기존 승인 탭 처리 유지.
- taskProgress / taskVersion은 현재 WBS 값이며 risk는 마지막 분석 시점의 값이다. 진척률 변경 직후 재계산 이전에 서로 다를 수 있다.
- 기존 업무 API PATCH /api/projects/{projectId}/tasks/{taskId}/progress (progress, version)를 그대로 사용한다. FE에서는 본인 배정 말단 업무만 수정 버튼 대상이며, 권한은 서버의 기존 검증을 따른다. leafTask는 구조 여부이지 수정권한 보장이 아니다. 신규 쓰기 API 없음.
- 마감 임박(D-5) 조회는 기존 dueSoonDays=5 요청으로 처리한다. 기본값/기존 페이지의 정렬은 바꾸지 않는다.
- 업무 상태 클릭 시 프로젝트 AI 리스크 일정 지연 감지 섹션으로 이동하여 taskId와 snapshotId를 사용한다. 별도 팝업/새 판정 화면 불필요.

## 2. GET /api/me/risk-overloads

본인 공수 전망에만 필요한 신규 GET. 개인 식별자는 인증 세션에서 얻으며 요청에 다른 사용자 ID를 받지 않는다. 공식 프로젝트 과부하 계산과 같은 W07, W01~W04 및 100% 초과 판정 기준을 사용한다. 본인이 참여한 활성 프로젝트의 계산 가능한 말단 WBS 업무를 합산하며, 개인 TODO 및 산출물 승인 건은 제외한다.

| Query | 설명 |
| --- | --- |
| 생략 | 이번 주 월~일 (한국 시간 기준) |
| startDate, endDate | 달력 기간 양끝 포함; 둘 다 지정, 최대 90일 |

예시: GET /api/me/risk-overloads?startDate=2026-12-14&endDate=2026-12-20

```json
{
  "baseDate": "2026-12-15",
  "calculatedAt": "2026-12-16T03:00:00Z",
  "startDate": "2026-12-14",
  "endDate": "2026-12-20",
  "effectiveStartDate": "2026-12-16",
  "effectiveEndDate": "2026-12-18",
  "workdays": 3,
  "status": "READY",
  "thresholdPercent": 100,
  "requiredMd": 4.8,
  "availableMd": 3,
  "excessMd": 1.8,
  "loadPct": 160,
  "judgment": "OVERLOAD_RISK",
  "tasks": [
    {"projectId": 12, "taskId": 101, "requiredMd": 4.8}
  ],
  "hasRestrictedTasks": false
}
```

- 선택 기간은 월~일로 표시할 수 있지만 계산은 현재일 이후의 평일(월~금, 현재일 포함)만 사용한다. 주말 제외, 1일=1MD. 현재 시스템에는 별도 공휴일/휴가 용량 캘린더가 없다.
- 이번 주 중 이미 지난 날은 제외한다. 전주 등 전체 과거 기간은 NO_REMAINING_WORKDAYS, 계산 입력 없음은 NO_INPUT이다. 과거 진척률 이력으로 재계산하지 않으며, 이때 수치/판정은 null이다.
- 선택 범위만 바꾸는 조회용 전망이므로 공식 스냅샷, 위험 점수, 승인 기준 계획을 변경하지 않는다.
- excessMd는 W03(필요-가용) 원값이며 음수는 여유 공수. UI에 초과/여유로 분리 표시한다.
- taskId/projectId별 기여량은 반올림 전 W07로 제공한다. 필요한 이름은 기존 프로젝트/업무 데이터에서 연결한다. 조회 불가 프로젝트의 ID는 제외하되 본인 공수 총합에 포함되며 hasRestrictedTasks=true로 표시한다.
- 기존 /api/projects/{projectId}/risk-overloads/preview는 PM 및 경영진용이며 그대로 유지한다. 본인 업무 API는 다른 사람의 공수나 정보에 접근하지 않는다.

## 검증

- 기존 개인 TODO API 통합 테스트: 스냅샷 포인터, 배정 해제, 새 업무 미분석, 현재 진척률과 저장된 분석 판정 구분, 개인 할 일 비분석.
- 내 공수 전망 통합 테스트: 다중 프로젝트 합산, 타인 업무 제외, 이번 주/다음 주, 프로젝트 기간 전망과 동일 수치, 전주 미산정, 잘못된 기간·인증.
- FE와 연결할 때 조회 실패/미분석/정상 상태를 명확히 구분한다.
