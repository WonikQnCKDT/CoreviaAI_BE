# 09. 지식 허브 — AI KB 질문 응답 (API)

> 상태: Draft(PR 전) · 마지막 검토일: 2026-12-07
> 기준: FR-KB-03, Jira SCRUM-143, 요구사항 명세서 NFR-03·07·10, 지식 허브 승인 버전 열람(FR-KB-01)

- 관련: [SCRUM-143](https://jnu-team-aaptc1y6.atlassian.net/browse/SCRUM-143), [전사관리 요구사항](https://jnu-team-aaptc1y6.atlassian.net/wiki/spaces/CoreviaAI/pages/8126909)
- 공통 응답·인증·오류 형식은 Confluence [00. 공통 규약 (API)](https://jnu-team-aaptc1y6.atlassian.net/wiki/spaces/CoreviaAI/pages/12877846)을 따른다.

## 요약

| Method | Path | 설명 | 권한 | 상태 |
| --- | --- | --- | --- | --- |
| POST | `/api/kb/qa` | 질문 한 건에 대해 지식 허브의 승인된 문서를 근거로 AI가 답한다(저장 없음) | 로그인 사용자 | 구현 |

## 공통 사항

- **권한**: 로그인한 사용자 누구나 호출할 수 있다(별도 역할 제한 없음). 미로그인은 `401`. AI에는 **질문자가 볼 수 있는 문서만** 보낸다(권한 판단을 AI에 맡기지 않는다).
- **근거 범위(이번 구현)**: 지식 허브(FR-KB-01)의 **승인된 버전만** 쓴다. 승인 전·해제된 버전과 이미지·첨부 본문은 쓰지 않는다. 지식사전·게시글·허브에 등록하지 않은 회의록은 아직 대상이 아니다(포함 범위는 팀 확인 대기).
- **근거 찾기**: 질문에서 핵심 단어를 최대 5개 뽑아 허브를 검색하고, 여러 단어에 걸린 문서를 앞에 두어 **최대 5건**을 AI에 보낸다. 검색은 입력한 글자가 그대로 들어 있는지만 보므로 말투가 다르면 못 찾을 수 있다.
- **근거가 없으면 AI를 부르지 않는다**: 후보 문서가 없으면 `found=false`, `answer="관련 문서 없음"`, `aiGenerated=false`, `sources=[]`로 `200`을 돌려준다. AI가 "근거 없음"으로 답하거나 AI가 쓴 근거 번호가 후보에 맞지 않을 때도 같은 응답이다(추측 답변 금지).
- **'AI 초안' 표시(NFR-10)**: `aiGenerated=true`이면 화면에 'AI 초안'을 표시한다. 표시는 FE가 한다.
- **응답 시간(NFR-03)**: AI 호출은 **28초**까지만 기다리고, 넘으면 호출을 중단하고 `504`를 준다. 근거 검색·감사 기록에 쓸 2초를 남긴 값이다. FE의 요청 제한 시간은 이보다 조금 길게(예: 35초) 두기를 권장한다.
- **저장·재요청**: 질문과 답은 저장하지 않는다. 같은 질문을 다시 보내면 새로 답을 만든다(AI 호출 비용이 다시 든다).
- **감사 로그(NFR-07)**: 요청마다 `AI_KB_QA_REQUESTED` 1건(대상 = 요청자). `questionLength`, `evidenceCount`, `usedDocumentCount`, `latencyMs`, `outcome`(`ANSWERED`·`NO_EVIDENCE`, AI 실패는 오류 코드 이름)을 남기고 **질문·답 원문은 기록하지 않는다**.
- **모델 범위**: 사내 문서를 다루므로 사내 모델 범위(`INTERNAL`)로 고정한다.

## POST /api/kb/qa — 요청 (`KbQaRequest`)

| 필드 | 타입 | 필수 | 설명 |
| --- | --- | --- | --- |
| `question` | string | 필수 | 질문. 공백만으로는 불가, 500자 이하 |

## 응답 형식 (`KbQaResponse`)

| 필드 | 타입 | 설명 |
| --- | --- | --- |
| `found` | boolean | 근거를 찾아 답했으면 `true`, 근거가 없으면 `false` |
| `answer` | string | AI가 쓴 답(3~6문장). `found=false`이면 `"관련 문서 없음"` |
| `aiGenerated` | boolean | AI가 쓴 답이면 `true`(화면에 'AI 초안' 표시). `found=false`이면 `false` |
| `sources` | array | 근거 문서. `found=true`이면 1건 이상, `found=false`이면 빈 배열. AI가 실제로 쓴 문서만 AI가 준 순서대로 담는다 |
| `sources[].registrationId` | number | 지식 허브 등록 ID |
| `sources[].versionNo` | number | 답을 만든 시점의 승인 버전 번호 |
| `sources[].title` | string | 문서 제목 |

문서 본문은 응답에 넣지 않는다. 본문은 지식 허브 API(`GET /api/knowledge-hub/entries/{registrationId}`, 버전 이력은 `.../versions`)로 읽는다.

### 예시 — 답이 있을 때 (값은 예시)

```json
{
  "success": true,
  "response": {
    "found": true,
    "answer": "정기 배포는 매주 목요일 오후 2시에 진행합니다. 긴급 배포는 팀장 승인을 받으면 언제든 할 수 있습니다. 자세한 절차는 아래 근거 문서를 확인하세요.",
    "aiGenerated": true,
    "sources": [
      { "registrationId": 12, "versionNo": 3, "title": "릴리스 규칙" }
    ]
  }
}
```

### 예시 — 근거가 없을 때

```json
{
  "success": true,
  "response": {
    "found": false,
    "answer": "관련 문서 없음",
    "aiGenerated": false,
    "sources": []
  }
}
```

## 오류

| 상태 | `error.code` | 상황 |
| --- | --- | --- |
| 400 | `BAD_REQUEST` | `question`이 없거나 공백뿐이거나 500자 초과, JSON 형식 오류. `message`는 검증 기본 문구라 화면에 그대로 쓰지 않는다 |
| 401 | `UNAUTHORIZED` | 로그인하지 않음 (`로그인이 필요합니다`) |
| 502 | `AI_GENERATION_FAILED` | AI 답이 비었거나 JSON 형식이 아니거나 규칙을 어김(요청에 없는 문서 번호, 길이 초과 등) |
| 503 | `AI_NOT_READY` | LLM 연결 정보 없음·연결 실패, 또는 동시 AI 호출 한도(16건) 초과 |
| 504 | `AI_TIMEOUT` | AI 응답이 28초를 넘김 |

AI 오류(502·503·504)의 `message`는 고정 문구이며 AI가 쓴 내용은 담지 않는다.

## FE 연동 안내

1. 요청 중에는 로딩을 보여 준다(최대 약 30초).
2. `found=true`: `answer`와 'AI 초안' 표시(`aiGenerated`), `sources`의 문서 링크를 보여 준다. 링크 화면 경로(`registrationId`·`versionNo`)는 FE와 확정이 필요하다.
3. `found=false`: `answer`의 `"관련 문서 없음"`을 보여 주거나 FE 라벨로 바꿔 쓴다.
4. `502`·`503`·`504`: 잠시 후 다시 시도하라고 안내한다. 같은 요청을 다시 보내도 부작용은 없다.

## 미결·후속

- 근거 범위: 지식사전·게시글·허브에 등록하지 않은 회의록은 후속(포함 여부 팀 확인 대기).
- 질문·답 저장(`ai_drafts`) 여부: 팀 결정 대기. 저장하려면 마이그레이션이 필요하다.
- URL 이름(`/api/kb/qa`)과 근거 링크 경로: FE·PM과 확정 필요.
- 검색 방식: 지금은 글자 포함 검색이라 말투가 다르면 못 찾는다. 의미 기반 검색은 후속.

## 변경 이력

| 날짜 | 내용 | 관련 |
| --- | --- | --- |
| 2026-12-07 | 최초 작성(AI KB 질문 응답 API 구현) | SCRUM-143, FR-KB-03 |
