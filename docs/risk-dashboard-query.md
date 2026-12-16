# SCRUM-89 리스크 대시보드 공통 조회 (STEP8A)

기존 공식 스냅샷의 저장된 판정만 읽는다. 신규 DB 테이블, 마이그레이션, 계산식, 배치, 중복 리스크 API는 없다.

## 기존 API 확장

| API | 추가 응답 |
| --- | --- |
| GET /api/projects | 목록 각 항목의 risk |
| GET /api/projects/{projectId}/risk-score | summary |
| GET /api/projects/{projectId}/risk-score?includeTasks=true | summary 및 tasks |
| GET /api/projects/{projectId}/risk-score?snapshotId=...&includeTasks=true | 지정한 스냅샷의 동일 요약/업무 근거 |

기존 필드, 경로, 목록 커서는 유지한다. 목록은 이미 가시성 검증한 현재 페이지를 대상으로 최신 포인터와 판정별 집계를 일괄 조회한다. 상세는 선택된 스냅샷의 ID를 사용한다. FE는 동일한 snapshotId를 기준으로 목록, 프로젝트 개요, AI 리스크를 연결한다.

`risk`와 `summary`는 같은 구조다.

```json
{
  "snapshotId": 701,
  "baseDate": "2026-12-09",
  "calculatedAt": "2026-12-09T09:05:00Z",
  "ruleVersion": "PDF01-2",
  "riskScore": 40,
  "taskCount": 7,
  "delayOccurred": 1,
  "delayRisk": 1,
  "progressBehind": 1,
  "normal": 4,
  "completed": 0,
  "overloadedCount": 1,
  "projectEndImpact": 4,
  "milestoneImpact": 0,
  "successorImpact": 0,
  "plannedEnd": "2026-12-18",
  "expectedEnd": "2026-12-21",
  "projectDelayDays": 1
}
```

- 위 응답은 형식 예시다. 최신 포인터가 없으면 risk 또는 기존 score 응답 자체가 null. 점수 미산정은 riskScore=null이며 정상 0점과 다르다. taskCount=0 역시 업무 없음으로 표시한다.
- 과부하 인원 수는 STEP6과 동일하게 내부 PM만 제공하며 그 외 null(조회 제한)이다. 경영진 부서별 값은 기존 과부하 API, 기간 지정은 STEP7 preview를 사용한다. 미분석/제한을 0명으로 렌더링하지 않는다.
- 업무 일정 판정 수는 말단 업무별 상호 배타적 집계. 일정 영향도 세 수치는 각 영향 등급에 속한 업무의 건수이며, 중복된 후행/마일스톤 수를 합산한 값이 아니다.
- plannedEnd/expectedEnd/projectDelayDays는 스냅샷의 일정 예측 기준. 승인 계획에 대한 점수 산정 근거(approvedEnd/overrunWorkdays)와 혼동하지 않는다.
- tasks는 opt-in일 때만 반환한다. taskId, delayJudgment, impactStatus, impactCause, 저장된 D01~D11(제로 가용 여부 포함), I01/I02/I03/I05/I06/I07/I12/I14가 들어간다. 업무 이름/담당자/기한/현재 진척률은 기존 업무 API에서 taskId로 연결한다. 과거 결과에 현재 업무 메타데이터를 과거 값처럼 표시하지 않는다. 스냅샷 이후 추가된 업무는 미분석으로 표시한다.
- 진척률 수정은 기존 업무 API와 기존 재계산 큐를 사용한다. 읽기 요청은 분석을 실행하지 않는다. 이전 snapshotId는 수정 후에도 그대로 유지된다.
- 내 업무 배정 업무 API와 FE 화면 연결은 후속 단계다. 기존 operational risk-detections는 다른 기능의 호환을 위해 이 단계에서 제거하거나 응답을 갈아끼우지 않는다.
