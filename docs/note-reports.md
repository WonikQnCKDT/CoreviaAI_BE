# v14 노트 보고서
공통 경로 /api/projects/{projectId}/note-reports. 기존 독립 weekly-report-drafts API와 리스크 분석은 변경하지 않는다.
- GET /sources?kind=MEETING&personal=false 로 공유 노트를, personal=true 로 본인 개인 노트를 요청한다. 응답 selectedByDefault를 최초 선택 상태로 사용한다. before는 마지막 ID, 최대 50건.
- MEETING → MEETING, PROGRESS → PROGRESS_REPORT, WEEKLY → WEEKLY_REPORT. 주간은 week=YYYY-MM-DD 선택. 월~일, 이번 주는 오늘까지 작성한 노트만 포함한다.
- POST /drafts 로 {"kind":"WEEKLY","noteIds":[12,35]}를 보낸다. WEEKLY만 week를 추가할 수 있다. 1~30개로 중복 없이 명시적으로 선택한다. 전체 추출 본문 16,000자, 300개 항목, 행당 2,000자 한도다.
- 프로젝트 구성원이 생성한다. 제목과 자료 목록은 서버가 구성한다. 읽을 수 없는 ID, 다른 프로젝트, 다른 태그, 다른 사람의 개인 노트, 기간 외 자료는 거절한다. 선택한 문장을 마스킹하여 요약하고, 모델 출력의 근거와 수치, 일부 상태 표현을 검사한다. 검사를 통과하지 못한 항목은 원문으로 대체한다. ranked=true는 일부 이상 응답을 채택했다는 뜻이다.
- 신규 초안은 serverMetrics=null, worklogReview=[]이다. WBS, 업무일지, 리스크 수치 자동 추가 없음. 기존 발행본은 보존한다. 리스크 기간 GET /risk-period는 별도 기능이다.
- GET /{id}, PUT /{id} (title,body,revision,confirmed=true), DELETE /{id}?revision=0. 작성자만 수정한다. 공개 전 개인 노트 본문 인용을 검토한다. Markdown 화면에서 원시 HTML을 차단한다.
- GET ?kind=WEEKLY&search=검색어&page=1 공개본 검색, GET /{id}/markdown 다운로드. POST /{id}/note 에 {"folderId":123}으로 프로젝트 노트에 복사한다. 사본은 원본 보고서와 독립적이다.

## v14.2 기간별 리스크 연동

- 진행은 선택한 노트의 최초 작성일~오늘, 주간은 해당 주 월요일~일요일 중 프로젝트 시작일 이후 및 오늘까지의 분석 기준일을 사용한다. 회의록은 분석을 조회하지 않는다.
- SCRUM-89 공식 자동 분석 이력에서 기준일별 마지막 결과를 조회한다. 수동 분석, 다른 프로젝트, 기간 밖의 분석, 원본 엔진 입력, 사람 이름과 ID는 제외한다. 분석일은 공수 예측 대상일과 구분한다.
- 최신 상태와 그보다 큰 기간 최댓값을 구분한다. 여러 날의 건수를 더하지 않는다. 미분석은 정상으로 간주하지 않는다. 원본 분석의 업무별 조치 문구는 생성하지 않는다.
- 모델은 선택한 노트의 문장을 요약하고 노트와 리스크 근거를 함께 선택한다. 서버가 선택된 근거로 상단 현황을 만들고 하단에 지표를 표시한다. 리스크가 있는데 결합 근거를 검증하지 못하면 ranked=false로 저장하고 검증된 노트 또는 원문과 분석값을 표시한다.
- 권한이 있을 때만 업무 과부하 집계를 모델에 제공한다. 자동 생성한 과부하 표시 행은 상세 권한이 없는 사용자와 프로젝트 노트 사본에서 가린다. 직접 편집하거나 재작성한 문장은 공개 전 작성자가 확인해야 한다.
- 검증은 Git Bash에서 설치 스크립트에 --live를 붙인다. 테스트 DB의 예시 분석을 사용한다. 결과는 build/reports/V147-notes-21.zip에 저장한다. linked는 회의록의 리스크 제외 또는 진행·주간 보고서에서 두 근거의 결합을 검사한다. rewritten은 검증된 문장 중 원문과 다른 문장 수다.

## v14.3 모델 응답과 테스트

highlights에 근거 번호와 요약문을 받고 riskIds에 기간별 리스크 번호를 받는다. 채택된 문장 중 우선순위가 높은 세 개와 유효한 리스크 번호를 조합한다. 리스크가 있는 경우 번호 누락·중복·권한 밖의 번호는 결합 실패로 처리한다. 상세 본문에는 원문 보완 항목도 포함하므로 quality=true만으로 AI 요약 성공을 판단하지 않는다.

진행 보고서 S3 세 번 모두 결합에 실패하면 추가 모델 호출을 중단한다. 그 외에는 총 21회를 실행한다. S7은 배경 설명이 긴 교육 자료 배포 문장을 핵심 업무와 완료 상태를 유지한 채 줄였는지도 확인한다. 이전과 입력 및 기준이 달라 통과율을 직접 비교하지 않는다.

## v14.4 다중 노트 검증

일반 모델 호출에 JSON 출력을 요청한다. 전송 시 별도 format 및 response_format 옵션을 지정하지 않는다. JSON 파싱, 근거 일치 및 리스크 ID 검증은 서버가 수행한다. CALL_ERROR에는 예외 종류와 확인 가능한 오류 코드만 남긴다.

테스트 프로젝트에 개발·현업 팀원의 노트 작성 권한을 설정한다. 7개 시나리오에서 본인 개인 노트 14개와 두 팀원의 프로젝트 노트 46개를 선택한다. 다른 사용자의 개인 노트, 다른 태그, 미선택 자료와 다른 주 자료 24개는 선택에서 제외한다. 테스트 DB에서만 작성일을 조정한다. 진행은 4일 또는 7일, 주간은 직전 월~일이다. 위험 분석은 테스트 DB에 준비한 예시 이력을 쓰며 실제 모델은 보고서 생성에만 호출한다. mixed=true는 최종 검증을 통과한 모델 근거에 두 출처가 모두 있다는 뜻이다. AI가 모든 노트를 다시 썼다는 뜻은 아니다.

## v14.5 근거 검증

모델이 단일 근거 번호와 KEEP을 반환하면 서버가 해당 입력 행을 인용한다. 선택된 원문은 rewritten에 포함하지 않는다. 검증에 실패한 행은 기존처럼 상세 본문에서 보완하고 모델 채택 근거로 계산하지 않는다. 상단 진행 현황은 검증된 실적·이슈·계획에서 개인·프로젝트 출처를 함께 고려한다. S2와 S5는 자료 2의 직접 채택을 요구한다. S5는 상단에서도 필요·가용 공수를 확인한다.

## v14.6 Risk30

--risk30은 홀수 프로젝트에 진행 보고서, 짝수 프로젝트에 주간 보고서를 실행한다. --risk60은 반대 조합도 추가한다. --live는 기존 7종 21회 검증만 실행한다.
risk30-results.zip의 P01~P30-analysis.json에서 2026-12-09 기준 수동 분석 집계 8개를 추출했다. 공수 예측 12월 10~16일은 분석 기준일과 구분한다. 점수는 대조용으로만 표시한다. 각 사례의 노트 8건은 합성한 자료다. 선택·권한·DB 조회는 기존 통합 테스트에서 검증하고 Risk30 실행은 선택 이후의 요약 서비스에 직접 주입한다. 기간별 추세와 운영 DB 수동 분석 연동은 검증 대상에 포함하지 않는다. 세 번 연속 ranked=false면 중단한다.

## v14.7
상단에 권한 범위 안의 양수 지표가 있는 위험 범주를 보완한다. 모델 선택 목록과 결합 판정은 그대로 유지한다. 모델에 작성일을 전달하며 진행과 주간의 우선순위를 구분한다.

## 최종 보완 API
- View.tag는 종류에서 자동 산출한다. 기존 DB 변경 없음.
- GET /{id}/html: 권한 확인 후 저장된 Markdown의 제목/목록/문단을 안전한 HTML로 다운로드. 원시 HTML은 실행하지 않는다.
- FE는 body를 편집 가능한 Markdown 원본으로 사용하고 PUT으로 title, body, revision, confirmed를 전달한다. 태그는 수정 요청으로 받지 않는다.
- 리스크 PDF 연동은 아래 최종 연동 계약을 따른다.

## SCRUM-154 보고서 목록과 노트 반영

- GET /api/projects/{projectId}/note-reports/page?kind=RISK&search=검색어&page=1&size=10&sort=LATEST
- 응답 response: items, totalElements(검색 및 권한 적용 후 총 건수), totalPages, page(1부터), size(10/20/50), sort(LATEST 최신순, OLDEST 오래된순). kind 생략 시 전체. 공개 시각이 같으면 ID로 정렬한다. 결과가 없으면 총 0건, totalPages=0, items=[]. 검색·정렬·크기 변경 시 1페이지부터 요청한다. 기존 GET /note-reports 배열 계약은 유지한다.
- noteId가 null이면 미반영, 있으면 반영 완료. 공개본 작성자가 POST /{id}/note {"folderId":123}으로 최초 반영한다. 재호출은 기존 ID만 반환한다. 원본 수정으로 상태가 바뀌지 않고 노트를 덮어쓰지 않는다. 연결 노트 삭제 후 다시 조회하면 미반영이다. 반영 후 revision을 포함한 목록/상세를 새로 조회한다.
- V103 적용 필요. 리스크 PDF는 프로젝트 노트에 자동 태그 없이 날짜와 원본 링크를 기록한다. 개인 공수, AI 의견, 사용자 입력 제목과 PDF 본문은 복제하지 않는다. 링크는 인증된 동일 프로젝트 GET /api/projects/{projectId}/note-reports/{id}/pdf로 열며 FE는 Markdown 상대 경로를 인증된 API로 처리한다. 원본 삭제 또는 권한 상실 시 PDF는 열리지 않는다. 기존 노트는 자동 삭제되지 않는다.

## SCRUM-154 최종 연동 계약

공통 URL: /api/projects/{projectId}/note-reports. 기존 weekly-report-drafts API는 다른 호출자의 호환성을 위해 삭제하지 않는다.

- 보고서 목록 GET ?kind=RISK|PROGRESS|WEEKLY|MEETING&search=...&page=1 (kind 생략 시 전체, 페이지당 10개). 반환 format=PDF 또는 HTML, tag는 PDF만 null. PDF 상세 권한과 WBS 기능이 없는 사용자의 목록에서 PDF 제외. body는 목록에서 반환하지 않는다.
- Markdown 생성 POST /drafts, 응답 body를 기존 안전한 Markdown 에디터에 연결한다. 제목 및 본문 클릭 즉시 편집 가능해야 하며 편집 후 PUT /{id}에 {title,body,revision,confirmed:true} 전송. 수정 내용은 Markdown 그대로 저장한다. 원시 HTML 비활성화, 링크 허용 프로토콜 제한, 에디터가 출력한 HTML 대신 Markdown을 전송한다. 미리보기의 표/목록/제목을 지원하고 저장한 응답으로 상태를 갱신한다.
- GET /{id}/html은 제한된 Markdown 제목·목록·표·강조·코드·문단을 안전하게 렌더링한다. 스크립트/외부 리소스/HTML 삽입 불가. 전체 CommonMark 기능을 구현한 것은 아니다. /markdown도 유지한다. POST /{id}/note는 같은 태그를 지정한 프로젝트 노트를 복사한다. 나중에 노트를 수정해도 보고서 원본은 변경되지 않는다.
- AI 리스크 PDF 생성: GET /risk-period → asOf(한국 업무 시간대의 오늘), start(다음 영업일), end, workdays. POST /api/projects/{projectId}/risk-analyses {startDate,endDate}로 기존 분석을 실행한다. 수동 분석의 기준일을 오늘로 수정했으며 자동 분석 배치의 기준일 정책은 변경하지 않았다. 기존 분석 응답 snapshotId를 보존한다.
- PDF 미리보기: 기존 GET /api/projects/{projectId}/risk-report?snapshotId=... (기존 렌더러). 저장: POST /risk-pdf {snapshotId,title}. 기존 PM 수동 분석 조회 권한 위임, 동일 프로젝트의 수동 스냅샷만 허용. 실제 렌더링한 PDF bytes를 기존 노트 암호화 방식으로 저장(최대 10 MiB, V101). PDF는 생성 시점의 내용으로 고정된다. 저장 후 GET /{id}/pdf (다운로드/미리보기 모두 이 응답 사용). 저장된 PDF는 본문 편집/HTML/Markdown 불가, 노트에는 권한 확인 링크만 반영, 작성자 삭제만 가능. 기존 분석 스냅샷 삭제나 PDF 렌더러 수정 없음. 저장 시마다 새로운 보고서 ID가 생성되므로 저장 요청 중 버튼 잠금 필요.
- 장문 입력은 문장 경계에서 분리하되 원본 의미·근거 번호·분류·수치의 검증 정책을 유지한다. 기존 16,000자/300항목 한도 유지. 검증 실패 항목은 원문으로 보완하며 PARTIAL은 전체 요약 품질 보증이 아니다.
- 실제 모델 테스트 결과: build/reports/SCRUM154-final-notes-21.zip 및 SCRUM154-final-risk-60.zip. 각 Markdown과 HTML을 같이 저장한다. 기존 21/60 테스트의 성공 기준, 오류 연속 중단 규칙은 변경하지 않는다. 60회는 기존 리스크 집계 + 합성 노트로 요약 서비스에 직접 주입하는 테스트이며 운영 DB 30개 프로젝트를 실행하는 테스트가 아니다.
