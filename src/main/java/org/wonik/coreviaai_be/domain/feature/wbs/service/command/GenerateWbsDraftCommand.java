package org.wonik.coreviaai_be.domain.feature.wbs.service.command;

import java.util.List;

/**
 * AI WBS 초안 생성 입력(FR-PRJ-07). 목적·요구사항 중 하나 이상은 값이 있다(요청 검증).
 * 빈 문자열은 null로 정규화되어 들어온다. 첨부 노트(noteIds), 지식 허브 승인 문서(knowledgeIds),
 * 전사 공용 문서(companyNoteIds)는 ID만 담고, 내용은 열람 권한을 확인한 뒤 읽는다.
 */
public record GenerateWbsDraftCommand(
	String projectPurpose,
	String requirementsText,
	List<String> constraints,
	String userInstruction,
	List<Long> noteIds,
	List<Long> knowledgeIds,
	List<Long> companyNoteIds
) {
}
