# SCRUM-89 공식 리스크 분석 요청 및 분석 회차

- `POST /api/projects/{projectId}/risk-baseline/analyze`: 프로젝트 PM이 현재 저장된 WBS 입력의 공식 재계산을 요청합니다. 응답은 `baselineVersion`, `requestedAt`이며 완료를 의미하지 않습니다. 프로젝트별 기존 재계산 큐를 이용하고, 여러 요청은 같은 항목으로 합쳐질 수 있습니다.
- 최초 요청에 승인 계획이 없을 때만 기존 승인 계획 저장 절차를 이용하고 이후 요청은 기존 계획을 유지합니다. 기존 기준일(한국시간 전일), 계획 대비 판정 및 공수 계산식, 모델 호출, 수동 분석 및 WBS 변경 정책을 수정하지 않습니다.
- 공식 결과의 calculatedAt이 요청 시각 이후이고 snapshotId가 바뀌며 기준 계획 버전이 일치할 때 FE가 표시를 갱신합니다. 원본 입력이 없던 과거 스냅샷은 임의 복원하지 않습니다.
- `GET /api/projects/{projectId}/risk-score/history` 응답 items에 `analysisVersion`(long)을 추가합니다. 동일 프로젝트에서 저장된 공식 분석 결과를 calculatedAt, snapshotId 오름차순으로 세어 1회차부터 순번을 부여합니다. 기존 승인 계획 planVersion과 별개입니다. 실패해서 저장되지 않은 실행, 큐에서 병합된 요청 및 별도 수동 분석은 회차에 포함하지 않습니다. 기존 이력 제한과 커서 페이지네이션을 유지합니다.
- 대응 우선순위별 예상 효과는 기존 GET recommendations 응답을 사용합니다. 정량 대안은 LLM 호출 없이 분석 입력으로부터 평가되며 대안별 displayRiskReduction(양수 감소, 0 변화 없음, 음수 증가, null 미산정) 및 예상 종료일을 반환합니다. 정수 표시가 같아도 원점수나 일정은 달라질 수 있습니다.
- 대안의 candidate.changes를 기존 POST simulations에 그대로 전달하면 동일 스냅샷에 대한 결과를 재현합니다. 실제 WBS 수정 또는 공식 분석 추가는 발생하지 않습니다. 기존 AI 대응안·추천 근거·시나리오·보고서 API 및 권한은 유지합니다. 별도 추천 근거 버튼 제거와 대안 표시 문구는 FE 변경 범위입니다.
