package org.wonik.coreviaai_be.domain.feature.wbs.service.result;

import java.time.Instant;
import java.util.List;

/**
 * 업무 코멘트 결과. 멱등 재전송에 최초 응답을 저장하므로 엔티티와 응답 DTO를 담지 않는다.
 * 응답 DTO 변환은 컨트롤러가 {@code TaskCommentResponse.from}으로 한다.
 */
public record TaskCommentResult(
	Long id,
	Long taskId,
	Long authorUserId,
	String authorName,
	String content,
	List<Long> mentionUserIds,
	Instant createdAt,
	Instant updatedAt
) {
}
