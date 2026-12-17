# SCRUM-89 업무 과부하 분석 기간 조회 (STEP7)

기간 선택은 현재 WBS·진척률의 잔여 공수 전망을 비교할 때 사용한다. 기존 공식 위험 점수는 매일/업무 변경 시 산정하는 기준일 이후 5영업일의 결과만 사용한다.

- 일정 지연 감지는 현재 진척률과 업무별 계획 마감일 기준, 일정 영향도는 남은 업무와 선후행 관계 기준이다. 기간 선택으로 해당 판정에 필요한 업무를 잘라내거나 승인 마감일을 변경하지 않는다.
- 새 테이블, 사용자별 기간 설정 저장, 새 재계산 요청은 불필요하다. FE가 선택 기간을 쿼리로 전달한다.
- 기존 GET /api/projects/{projectId}/risk-overloads는 기존 최신 공식 결과를 계속 반환한다.

## 기간 전망 API

GET /api/projects/{projectId}/risk-overloads/preview?startDate=2026-12-10&endDate=2026-12-16

| 필드 | 설명 |
| --- | --- |
| projectId | 대상 프로젝트. 기존 가시성 및 과부하 열람 권한 적용 |
| startDate / endDate | ISO 날짜(필수). 양끝 포함 최대 90달력일 |
| baseDate | KST 현재일의 전날. 현재 저장된 업무 데이터를 전망에 사용 |
| effectiveStartDate / effectiveEndDate | 선택 기간 중 기준일 이후 첫/마지막 영업일 |
| workdays | 해당 기간의 실제 계산 영업일 수. 평일만 집계 |
| status | READY / NO_REMAINING_WORKDAYS / NO_INPUT |
| scope | ASSIGNEES(PM 상세) / DEPARTMENTS(기존 경영진 부서 범위) |
| assigneeCount | PM에게만 제공하는 계산 대상 인원 수 |
| overloadedCount | 범위 내 과부하 인원 수. 미분석은 null |
| assignees | PM: 전체 계산 가능한 배정 담당자별 W01~W04, 정상과 과부하 모두 반환 |
| departments | 경영진: 기존 소속 범위의 부서별 과부하 인원. 개인 정보는 반환하지 않음 |

예시(공통 ApiResponse.response):

```json
{
  "projectId": 12,
  "scope": "ASSIGNEES",
  "baseDate": "2026-12-09",
  "calculatedAt": "2026-12-10T03:00:00Z",
  "startDate": "2026-12-10",
  "endDate": "2026-12-16",
  "effectiveStartDate": "2026-12-10",
  "effectiveEndDate": "2026-12-16",
  "workdays": 5,
  "status": "READY",
  "thresholdPercent": 100,
  "assigneeCount": 1,
  "overloadedCount": 1,
  "assignees": [
    {"userId": 11, "name": "개발자 1", "requiredMd": 5.8, "availableMd": 5, "excessMd": 0.8, "loadPct": 116, "judgment": "OVERLOAD_RISK"}
  ],
  "departments": []
}
```

## 규칙

- W01~W04, 공동 담당자 공수 분배, W03 > 0 판정 등 기존 산식을 재사용한다. 해당 담당자의 타 활성 프로젝트 잔여 업무도 합산하되 타 프로젝트 업무명·목록은 제공하지 않는다.
- 이전의 고정 기간에는 항상 포함됐던 마감 경과 잔여량은 기준일 다음 첫 영업일이 선택 기간에 들어갈 때만 반영한다. 다음 주 이후의 모든 구간에 중복 합산하지 않는다.
- 날짜가 지나간 구간은 W02·W06에서 제외한다. 기간 내 남은 영업일이 없으면 NO_REMAINING_WORKDAYS, 계산 가능한 입력 또는 담당자가 없으면 NO_INPUT. 둘 다 정상 0건으로 간주하지 않는다.
- 완전히 과거인 기간의 당시 공수/가용량은 현행 WBS로 정확하게 복원할 수 없다. 과거 공식 분석 결과는 STEP6 이력에서만 조회한다.
- 요청 날짜 역전 또는 90일 초과는 INVALID_RISK_ANALYSIS_PERIOD(400), 기능 미사용은 FEATURE_DISABLED(404). 기존 인증/가시성/과부하 열람 오류 유지.
- 공식 위험 점수와 최신 포인터, 분석 이력에는 영향을 주지 않는다. 개인별 내 업무 주차 이동 UI/본인 집계 API는 별도 연동 단계에서 다룬다.

## 테스트

OverloadPeriodIndicatorsTest: 기본 5영업일과 동일 계산, 선택 기간 이동, 마감 경과 중복 방지, 주말/과거 제외, 복수 담당자.

OverloadPeriodApiIntegrationTest: 실제 WBS·복수 프로젝트 입력, 권한, 없는 업무/과거 기간, 날짜 오류, 공식 스냅샷 불변.
