# SCRUM-89 프로젝트 위험 점수 조회 · 분석 이력 (STEP6)

기존 STEP2/4/5에서 계산·저장한 S1 점수만 읽는다. 새로운 테이블/배치/점수 계산식/FE 변경은 없다.

## API

| Method | Path | Query |
| --- | --- | --- |
| GET | /api/projects/{projectId}/risk-score | snapshotId: 생략 시 최신 포인터, 지정 시 같은 프로젝트의 스냅샷 |
| GET | /api/projects/{projectId}/risk-score/history | size: 1~100(기본 20), cursor: 다음 페이지 토큰 |
| POST | /api/projects/{projectId}/risk-baseline/analyze | PM의 공식 분석 요청 (비동기 접수) |

기존 공통 ApiResponse의 response에 아래 응답을 넣는다.

```json
{
  "projectId": 12,
  "snapshotId": 701,
  "baseDate": "2026-12-09",
  "calculatedAt": "2026-12-09T09:05:00Z",
  "ruleVersion": "PDF01-2",
  "riskScore": 40,
  "scoreBasis": {
    "scoreVersion": "S1",
    "planVersion": "V1",
    "approvedEnd": "2026-12-18"
  }
}
```

위는 제한 권한의 예시다. 현재 프로젝트 공개 범위 및 리스크 상세 열람 정책에 따라 외부 계정이 아닌 USER 유형의 열람 가능 사용자는 전체 scoreBasis(D/W/I 입력, 하위 점수, 기준 분모)를 읽는다. 상세 제한 계정은 승인 계획 버전·배점 버전·승인 종료일과 총점만 조회한다. 단순히 하위 점수만 숨겨도 공개된 계산식과 입력으로 과부하 영역을 역산할 수 있으므로 입력도 숨긴다. 기존 프로젝트 가시성 및 인증을 유지한다. 총점 자체에 과부하 정보가 간접 반영된다는 점은 권한 정책 최종 검토 시 고려한다.

- 저장 원점수는 표시 시에만 HALF_UP 정수로 반올림한다.
- 최신 포인터가 없으면 response: null. 기존 미산정 스냅샷은 snapshotId를 제공하고 riskScore/scoreBasis는 null이다. 실제 0점과 구별한다.
- 지정 이력의 ID가 없거나 다른 프로젝트이면 동일한 404(RISK_SNAPSHOT_NOT_FOUND)이다.
- 잘못된 커서는 400(INVALID_CURSOR)이다. 프로젝트 열람 불가이면 기존 오류를 따른다.
- 기존 GET은 현재 WBS 재계산이나 스냅샷 저장을 하지 않는다.

## 이력 응답

```json
{
  "items": [
    {
      "snapshotId": 701,
      "baseDate": "2026-12-09",
      "calculatedAt": "2026-12-09T09:05:00Z",
      "riskScore": 40,
      "planVersion": "V1",
      "scoreVersion": "S1",
      "ruleVersion": "PDF01-2",
      "analysisVersion": 1
    }
  ],
  "nextCursor": null,
  "hasNext": false
}
```

조회 프로젝트를 제한한 뒤 calculatedAt DESC, snapshotId DESC 기준으로 정렬하고 size+1건만 조회한다. 동일 시각에도 ID로 구분한다. 커서는 발급한 프로젝트에 묶고 재요청 시 그대로 전달한다. 이력은 저장 당시의 승인 버전과 점수를 반환하며 현재 계획과 섞지 않는다. 분석 회차는 페이지의 마지막 공식 스냅샷까지의 프로젝트별 저장 건수를 기준으로 산정한다. 이를 위해 한 번의 count 조회를 추가하며 전체 건수 응답이나 별도 그래프 API는 만들지 않는다. 대규모 데이터 적재 후 조회 비용을 측정하여 필요 시 복합 인덱스(project_id, calculated_at, id)를 검토한다.

## 검증 범위

- 단위 테스트: 최신/과거 결과, 0점/미산정/미분석, 반올림, 권한별 제한, 잘못된 커서, 접근 불가.
- API 통합 테스트: 실제 JPA 조회/JSON 저장·역직렬화, 최신 포인터, 타 프로젝트 격리, 동일 시각의 페이지 경계, 제한 필드 미노출.
- 분석 기간, 기존 대시보드 일괄 조회, AI 대응안·FE 화면은 다음 단계에서 다룬다.

## SCRUM-89 자동 분석 → 개선 추천 연동 (V107)

- 신규 공식 자동 분석은 기존 워커가 계산한 결과와 **그 계산에 사용한 동일 RiskInput**을 같은 트랜잭션으로 저장한다. 자동 분석 실행자 ID는 계속 null이며, 수동 분석의 실행/이력/최신 포인터 정책은 변경하지 않는다.
- 점수 응답에 `simulationAvailable`(boolean)을 추가한다. 리스크 상세 열람 권한이 있고, 동결 입력과 현재 산정 규칙이 있는 분석에서 true이다. 기존 저장 결과 전용 스냅샷은 false다. 입력 원문이나 타 프로젝트 업무는 응답하지 않는다.
- 기존 GET recommendations, POST simulations, POST recommendations/explanations, POST recommendations/advisory 및 scenario API는 동일 프로젝트의 입력 저장 자동·수동 스냅샷을 기준으로 동작한다. 원래의 조회/PM 저장 권한과 재현 검증 정책은 그대로 적용한다. GET recommendations는 LLM 호출 및 WBS 수정 없이 기존 대응 후보를 재계산한다.
- V107은 기존 DB 제약조건만 교체하고 입력이 없는 최신 자동 분석을 재계산 큐에 한 번 등록한다. 이미 대기 중인 요청은 건드리지 않는다. 과거 입력은 소급 생성하지 않는다. 활성 프로젝트의 신규 분석 완료 후 최신 포인터가 이동하며, 기존 이력은 보존된다.
- PDF 조회는 입력이 저장된 자동 분석에도 동일 추천과 시나리오를 포함한다. 표시명은 현재 WBS를 참조할 수 있지만 담당자 및 계획 기한은 저장 입력을 사용한다. 기존 LLM 호출 정책과 점수 계산식은 변경하지 않는다.
- Confluence 10-1의 '수동 분석 전용' 시뮬레이션/추천/시나리오 범위를 저장 입력이 있는 공식 자동 분석까지 확대하는 변경안이다. 수동 분석 API 및 PM 권한 자체는 유지한다.

공식 분석 실행 및 회차 계약은 [risk-analysis-request-version.md](risk-analysis-request-version.md)를 참조한다.
