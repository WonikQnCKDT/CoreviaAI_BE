# SCRUM-89 위험 점수 기준 계획

기존 WBS와 리스크 엔진·재계산 큐를 유지한다. 새 기준 계획은 점수용 승인 종료일과 승인 시점의 집계 분모만 저장한다. 업무별 승인 일정 전체를 복제하거나 별도의 결재 흐름을 만들지 않는다.

## API

프로젝트 PM만 사용한다. 기존 프로젝트 가시성, 보관/읽기 전용 및 WBS 기능 권한을 적용한다.

| Method | Path | Request / Response data |
|---|---|---|
| GET | /api/projects/{projectId}/risk-baseline | 최신 기준 계획. 미확정은 version: 0, 나머지 null |
| POST | /api/projects/{projectId}/risk-baseline | {"expectedVersion":0} 최초 확정. 이후에는 현재 version을 전달 |

성공 응답은 기존 ApiResponse의 response 아래 다음 필드를 제공한다.

```json
{
  "version": 1,
  "plannedEnd": "2026-12-18",
  "taskCount": 7,
  "assigneeCount": 4,
  "milestoneCount": 2,
  "approvedBy": 11,
  "approvedAt": "2026-12-16T08:00:00Z"
}
```

POST는 현재 WBS에 대해 서버가 수치를 집계한다. 입력된 version이 최신과 다르면 409(CONCURRENT_MODIFICATION). 프로젝트 실제 종료일, 계산 가능한 말단 업무, 1명 이상의 배정 담당자가 없거나 비활성 프로젝트이면 기준 계획을 저장하지 않는다. 다른 PM의 동시 승인도 같은 버전을 중복 생성할 수 없다. 저장과 재계산 요청은 같은 트랜잭션이며 결과 갱신은 기존 비동기 worker가 처리한다. 아직 최신 점수의 planVersion이 새 승인 버전과 다르면 이전 계산 결과임에 유의한다.

## ERD 변경 (V95)

projects 1:N risk_baseline. risk_baseline의 (project_id, version) 유일 제약으로 프로젝트별 불변 버전을 관리한다. approved_by는 승인 당시 사용자 ID이며 기존 사용자 비활성화 정책에 따라 보존한다. risk_snapshot의 risk_score 및 score_basis(V94)에 산정 당시 planVersion, 승인 집계, 세 하위 점수와 계산 입력을 함께 남긴다. 기존 스냅샷은 갱신하지 않는다.

## 산정 범위

- 기존 D/W/I 상세 규칙, 날짜 및 5영업일 과부하 범위는 변경하지 않는다. S1의 프로젝트 종료 초과일만 승인 종료일을 사용하고, 분모는 승인 업무/담당자/마일스톤 수를 사용한다.
- 분자는 현재 WBS의 엔진 결과로 계산한다. I06/I07은 업무별 합계가 아니라 실제 후행 업무/마일스톤 ID 집합으로 중복 제거한다.
- 계산 가능한 업무는 기존 엔진에 입력되는 말단 업무(유효한 일정이 있는 업무)이다. 담당자는 중복 제거하며 마일스톤은 프로젝트 내 등록된 마일스톤 수를 사용한다.
- 승인 전 또는 계산 대상 업무/담당자 부재 시 점수와 점수 근거는 null. 이를 0점으로 표시하지 않는다.
- 기준 변경은 새 버전으로만 저장한다. 일반 WBS 수정/진척률 변경은 기존 승인 수치에 영향을 주지 않는다.
- STEP5 변경은 저장 및 엔진 연동까지다. 점수·이력 조회와 산정 근거 권한은 STEP6의 risk-score-query.md를 참고한다. 대시보드/FE 연동은 후속 단계다.
