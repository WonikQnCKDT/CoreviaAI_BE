# SCRUM-89 프로젝트 위험 점수 조회 · 분석 이력 (STEP6)

기존 STEP2/4/5에서 계산·저장한 S1 점수만 읽는다. 새로운 테이블/배치/점수 계산식/FE 변경은 없다.

## API

| Method | Path | Query |
| --- | --- | --- |
| GET | /api/projects/{projectId}/risk-score | snapshotId: 생략 시 최신 포인터, 지정 시 같은 프로젝트의 스냅샷 |
| GET | /api/projects/{projectId}/risk-score/history | size: 1~100(기본 20), cursor: 다음 페이지 토큰 |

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

위는 제한 권한의 예시다. 기존 과부하 상세 조회 권한에 맞춰 내부 PM은 전체 scoreBasis(D/W/I 입력, 하위 점수, 기준 분모)를 읽는다. 다른 열람 가능 사용자는 승인 계획 버전·배점 버전·승인 종료일과 총점만 조회한다. 단순히 하위 점수만 숨겨도 공개된 계산식과 입력으로 과부하 영역을 역산할 수 있으므로 입력도 숨긴다. 기존 프로젝트 가시성 및 인증을 유지한다. 총점 자체에 과부하 정보가 간접 반영된다는 점은 권한 정책 최종 검토 시 고려한다.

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
      "ruleVersion": "PDF01-2"
    }
  ],
  "nextCursor": null,
  "hasNext": false
}
```

조회 프로젝트를 제한한 뒤 calculatedAt DESC, snapshotId DESC 기준으로 정렬하고 size+1건만 조회한다. 동일 시각에도 ID로 구분한다. 커서는 발급한 프로젝트에 묶고 재요청 시 그대로 전달한다. 이력은 저장 당시의 승인 버전과 점수를 반환하며 현재 계획과 섞지 않는다. 전체 건수 조회나 별도 그래프 API는 만들지 않는다. 대규모 데이터 적재 후 조회 비용을 측정하여 필요 시 복합 인덱스(project_id, calculated_at, id)를 검토한다.

## 검증 범위

- 단위 테스트: 최신/과거 결과, 0점/미산정/미분석, 반올림, 권한별 제한, 잘못된 커서, 접근 불가.
- API 통합 테스트: 실제 JPA 조회/JSON 저장·역직렬화, 최신 포인터, 타 프로젝트 격리, 동일 시각의 페이지 경계, 제한 필드 미노출.
- 분석 기간, 기존 대시보드 일괄 조회, AI 대응안·FE 화면은 다음 단계에서 다룬다.
