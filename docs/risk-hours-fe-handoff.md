# 예상 시간 입력 및 AI 리스크 분석 변경 (SCRUM-89 / SCRUM-107)

## 업무 공수 계약
- WBS 업무·하위 업무 등록·수정: 예상 소요 시간(h)을 입력한다. 1MD=8시간.
- BE가 BigDecimal로 시간 / 8을 계산하여 소수 첫째 자리까지 무조건 올림(CEILING). WBS 저장 시 1회만 적용하며 위험 분석 과정의 잔여 공수/지원 공수 등에는 추가 올림을 적용하지 않는다.
- 예: 0.8h → 0.1MD, 0.8001h → 0.2MD, 5.111554h → 0.7MD, 8h → 1.0MD, 40.892432h → 5.2MD.
- 기존 0.1MD~99999.9MD의 저장 범위 때문에 시간은 0 초과~799999.2h, 소수 30자리 이내. 등록 시 빈 값(null)은 미지정이다.
- 업무 생성·수정과 캘린더 업무 생성은 estimatedHours만 전송한다. estimatedEffort는 응답 전용이며 숫자를 보내면 400이다. AI 초안 반영은 작업·하위작업 모두 estimatedPersonDays 대신 estimatedHours를 보낸다.
- wbs_tasks.estimated_hours NUMERIC(36,30) nullable 추가. legacy 행은 NULL이며 원본을 추정해 저장하지 않는다. estimated_effort NUMERIC(6,1) 그대로 유지.
- PATCH에서 estimatedHours 생략 또는 null은 기존 MD와 시간 보존. 삭제는 clearEstimatedHours: true로 명시한다. 시간 입력과 삭제를 동시에 요청하면 400. 시간 변경은 MD가 같아도 이력에 남는다.
- 승인 계획·기존 분석 스냅샷·저장 시나리오의 과거 MD는 다시 변환하지 않는다. 수동 재분석/기존 자동 갱신 절차가 새 MD를 사용한다.

## API
| Method | Path | 변경 |
|---|---|---|
| POST | /api/me/effort-preview | 저장 없는 환산. 요청 {"estimatedHours":10} → response: {"estimatedHours":10,"estimatedEffort":1.3} |
| POST | /api/projects/{projectId}/wbs/tasks | estimatedHours: number 또는 null 추가 |
| PATCH | /api/projects/{projectId}/wbs/tasks/{taskId} | estimatedHours 추가; 기존 전체 기본 필드와 version 필수 규칙 유지 |
| GET | /api/projects/{projectId}/wbs/tasks | 각 tasks/subtasks 항목에 estimatedHours 추가; 기존 estimatedEffort 유지 |
| POST/PATCH/PUT/DELETE WBS | 기존 경로 | 응답 tasks 각 항목에 estimatedHours 추가 |
| 업무 상세 조회 | 기존 TaskDetailResponse 경로 | estimatedHours 추가 |
| 업무 변경 이력 | 기존 경로 | 새 시간에 estimatedHours 추가, 같은 MD로 시간 변경 시에도 DETAILS_CHANGED |

등록 요청 예시(다른 필드는 기존 계약에 따른다):
```json
{
  "requestId": "d2728631-9995-4ccb-af19-4b28099672e1",
  "name": "검색 API 개선",
  "startDate": "2026-12-18",
  "endDate": "2026-12-21",
  "assigneeUserIds": [],
  "estimatedHours": 5.111554
}
```
응답 업무 항목 일부:
```json
{"estimatedHours": 5.111554, "estimatedEffort": 0.7}
```

## FE 수정 필요
- WBS 업무·하위 업무 생성/수정 폼, 프로젝트 생성 후 WBS 입력 단계, 업무 상세와 WBS 편집 화면에서 예상 MD 입력을 예상 소요 시간(h) 입력으로 변경.
- 소수 입력을 허용(step=any 또는 소수 입력 필드). 비어 있으면 null. 숫자 검증, 양수/최댓값 검증. 입력 문자열은 편집 중 보존.
- 시간과 환산 예상 MD를 나란히 표시 가능. FE의 미리보기는 참고용이며 정확한 최종 값은 BE 응답 estimatedEffort이다. JS 부동소수점 경계 오차 방지: 단순 Math.ceil(Number(hours)*10/8) 대신 십진수 라이브러리나 정수 기반 계산을 쓰거나 서버 응답만 표시.
- 과거 데이터에 MD만 있으면 MD만 표시하고 시간은 비워 둔다. 다른 필드 수정 시 원본 시간을 추정해 보내지 않는다.
- 캘린더 업무 POST /api/projects/{projectId}/calendar/tasks도 WBS 등록과 동일하다. AI 제안은 기존 estimatedPersonDays와 제안 시간 estimatedHours를 함께 반환하며 반영 시에는 시간만 보낸다.
- 공통 코드/테마/다국어 정책(NFR-20): 시간·환산 MD·기존 MD 안내 및 이력 필드는 DB 라벨(ko/en/zh-TW)을 등록한 뒤 FE가 참조한다. 리스크 대시보드 상태색은 공통 토큰 사용. FE 변경과 라벨 키 배포는 FE 담당자와 조율한다.
- 시뮬레이션·시나리오의 ESTIMATED_MD, ADD_TASK, SUPPORT 수동 입력은 estimatedHours를 사용한다. 기존 추천 SUPPORT 재실행은 estimatedMd 단독 입력도 허용한다(0.75MD 등 정밀도 유지). 엔진/저장/조회 단위는 MD. 회의록 업무 전환은 대상에서 제외.

## 검증
- EffortHoursTest 단위: 경계값, 아주 작은 시간, 최대치, 원본 보존, 기존 MD 호환.
- WbsTaskApiIntegrationTest: 등록, 조회, 수정, 원본 보존, 소수, 잘못된 입력, 두 단위 동시 입력, 멱등 키 충돌.
- RiskThreeProjectE2EIntegrationTest: 시간 등록 → 3.5 / 2.6 / 0.5 MD → 계산 → 대응 추천/시뮬레이션/시나리오 → PDF.
- RiskBulkReferenceTest: 1,000개 프로젝트 수치 검증.
- RiskScoreCalculatorTest 및 RiskSimulationDisplayScoreTest: 저장/표시 점수 경계 일치.
- RiskReportPdfRendererTest: 시각 색상·레이아웃 회귀.
- 실제 백엔드 전체 Gradle 실행은 적용 후 필요. FE 소스 및 운영 DB는 이 패키지에서 수정하지 않았다.
