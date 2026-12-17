package org.wonik.coreviaai_be.domain.ai.aiagent.service.result;

import java.time.LocalDate;

/**
 * AI Agent 답변의 출처 한 건(SCRUM-204). Agent가 실제로 조회했고 질문자가 볼 수 있는 자료만 출처로 담는다.
 * <p>
 * 본문·청크·파일 저장 경로·URL은 담지 않는다. FE는 {@link #type()}과 {@link #sourceId()}로 원본 화면 링크를 만들고,
 * 링크를 연 뒤의 권한은 원본 API가 그때 다시 확인한다. 같은 원본의 여러 조각은 출처 한 건으로 묶는다.
 *
 * @param type      출처 종류
 * @param sourceId  원본 ID. 종류마다 가리키는 테이블이 다르다({@link AgentSourceType} 참고)
 * @param title     표시할 제목
 * @param versionNo 버전이 있는 자료(예: 지식 허브 승인 버전)의 버전 번호. 없으면 null
 * @param date      날짜가 의미 있는 자료(일정·업무·업무일지)의 날짜. 없으면 null
 */
public record AgentSource(
	AgentSourceType type,
	Long sourceId,
	String title,
	Integer versionNo,
	LocalDate date
) {

	public AgentSource {
		if (type == null) {
			throw new IllegalArgumentException("type은 비어 있을 수 없다");
		}
		if (sourceId == null || sourceId <= 0) {
			throw new IllegalArgumentException("sourceId는 0보다 커야 한다");
		}
		if (title == null || title.isBlank()) {
			throw new IllegalArgumentException("title은 비어 있을 수 없다");
		}
		title = title.strip();
		if (versionNo != null && versionNo <= 0) {
			throw new IllegalArgumentException("versionNo는 0보다 커야 한다");
		}
	}
}

