# AI 리스크 대응 방안 API

- 관련 이슈: SCRUM-89
- 기능: AI 리스크 분석 및 대응 방안 생성

## 1. 기능 개요

기존 리스크 분석 스냅샷을 기준으로 일정 지연,
업무 과부하, 일정 영향도의 대응 우선순위를 선정하고
LLM 기반 대응 방안을 생성한다.

위험 점수 및 판정 결과는 기존 규칙 기반 엔진에서
산출하며 LLM은 해당 결과를 변경하지 않는다.

## 2. API

POST /api/projects/{projectId}/risk-response

## 3. 요청 파라미터

| 항목 | 타입 | 필수 | 설명 |
|---|---|---|---|
| projectId | Long | Y | 프로젝트 ID |
| snapshotId | Long | N | 분석 스냅샷 ID |

snapshotId를 생략하면 최신 분석 결과를 사용한다.

## 4. 응답 필드

| 항목 | 타입 | 설명 |
|---|---|---|
| projectId | Long | 프로젝트 ID |
| snapshotId | Long | 분석 스냅샷 ID |
| baseDate | LocalDate | 분석 기준일 |
| riskScore | Integer | 저장된 프로젝트 위험 점수 |
| source | String | LLM 또는 RULE_BASED |
| sourceUrl | String | 원본 분석 조회 API |
| delayCandidateCount | Integer | 일정 지연 대응 후보 수 |
| overloadCandidateCount | Integer | 업무 과부하 대응 후보 수 |
| impactCandidateCount | Integer | 일정 영향도 대응 후보 수 |
| recommendations | Array | 대응 방안 목록 |

## 5. 대응 방안 상세 필드

| 항목 | 타입 | 설명 |
|---|---|---|
| type | String | DELAY, OVERLOAD, IMPACT |
| priority | Integer | 유형별 대응 우선순위 |
| targetId | Long | 업무 또는 담당자 ID |
| judgment | String | 기존 리스크 판정 결과 |
| evidence | String | 정량적 분석 근거 |
| action | String | 대응 방안 |
| assumption | String | 대응 전 확인 사항 |

DELAY, IMPACT의 targetId는 업무 ID이다.
OVERLOAD의 targetId는 담당자 ID이다.

유형별 상위 3건, 최대 9건을 제공한다.
priority는 전체 통합 순위가 아닌 유형별 순위이다.

## 6. 권한 및 예외 처리

- 프로젝트 PM만 호출할 수 있다.
- 접근할 수 없는 프로젝트: 404
- PM 권한이 없는 사용자: 403
- 분석 스냅샷이 존재하지 않는 경우: 404
- 다른 프로젝트의 스냅샷 접근: 404
- LLM 호출 실패 또는 응답 오류:
  규칙 기반 대응 방안 반환

## 7. LLM 적용 정책

- 기존 Spring AI ChatModel 및 GovernedChatModel 재사용
- AI 기능 유형: RISK_RESPONSE
- 사내 모델 정책 적용
- 담당자 이름 및 업무 원문 전달하지 않음
- LLM은 정량 지표 및 위험 점수를 변경하지 않음
- 실제 업무 일정 및 담당자를 자동 변경하지 않음

## 8. 실행 설정

app.ai.risk-response.enabled

기본값: false

false인 경우 규칙 기반 대응 방안을 제공한다.
true인 경우 LLM 대응 방안 생성을 시도한다.

## 9. 분석 범위 및 제한 사항

- 과부하 분석은 저장된 공식 스냅샷 기준이다.
- 기준일 다음 영업일부터 5영업일을 적용한다.
- 담당자별 과부하는 참여 프로젝트 업무를 합산한다.
- 위험 점수 감소량을 임의로 산출하지 않는다.
- 대응 방안은 실제 업무에 자동 반영하지 않는다.