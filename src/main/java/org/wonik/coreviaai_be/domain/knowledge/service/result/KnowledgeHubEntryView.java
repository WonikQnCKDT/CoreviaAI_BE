package org.wonik.coreviaai_be.domain.knowledge.service.result;

/** 지식 허브에 공개된 항목: 승인 버전 하나의 제목과 본문. 공개 대상은 항상 승인 시점의 스냅샷이다. */
public record KnowledgeHubEntryView(
	Long registrationId,
	Long noteId,
	Long versionId,
	int versionNo,
	String title,
	String content
) {
}
