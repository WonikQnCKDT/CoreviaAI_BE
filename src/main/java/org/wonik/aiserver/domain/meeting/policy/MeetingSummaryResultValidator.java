package org.wonik.aiserver.domain.meeting.policy;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.wonik.aiserver.domain.meeting.api.AiMeetingActionItem;
import org.wonik.aiserver.domain.meeting.api.AiMeetingMember;
import org.wonik.aiserver.domain.meeting.api.AiMeetingSummaryRequest;
import org.wonik.aiserver.domain.meeting.api.AiMeetingSummaryResult;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * AI가 만든 회의록 초안이 업무 모듈이 받아 줄 수 있는 모양인지 확인한다(회의 저장 규칙 기준: 결정사항·액션아이템 내용
 * 1000자 이하, 각 100개 이하). 틀리면 502 {@code AI_GENERATION_FAILED}다. 값을 바꾸지 않고 확인만 한다.
 * <p>
 * 오류 메시지와 로그에는 AI가 쓴 내용을 남기지 않고, 어떤 규칙에서 틀렸는지만 남긴다.
 * <p>
 * LLM의 글 → 읽기(Parser) → 정리(Normalizer) → 검사(Validator) → 완성
 */
@Component
public class MeetingSummaryResultValidator {

	private static final Logger log = LoggerFactory.getLogger(MeetingSummaryResultValidator.class);

	private static final int MAX_TEXT_LENGTH = 1000;
	private static final int MAX_DECISIONS = 100;
	private static final int MAX_ACTION_ITEMS = 100;

	/**
	 * @throws CustomException 결과가 규칙에 맞지 않을 때(502 AI_GENERATION_FAILED)
	 */
	public void validate(final AiMeetingSummaryRequest request, final AiMeetingSummaryResult result) {
		if (request == null || result == null) {
			throw reject("결과가 비어 있음");
		}

		if (isBlank(result.summary())) {
			throw reject("요약이 비어 있음");
		}
		if (result.summary().length() > MAX_TEXT_LENGTH) {
			throw reject("요약이 너무 김");
		}

		validateDecisions(result.decisions());
		validateActionItems(memberIds(request), result.actionItems());

		if (result.warnings() == null) {
			throw reject("경고 목록이 없음");
		}
	}

	private void validateDecisions(final List<String> decisions) {
		if (decisions == null) {
			throw reject("결정사항 목록이 없음");
		}
		if (decisions.size() > MAX_DECISIONS) {
			throw reject("결정사항이 너무 많음");
		}
		for (String decision : decisions) {
			if (isBlank(decision)) {
				throw reject("빈 결정사항");
			}
			if (decision.length() > MAX_TEXT_LENGTH) {
				throw reject("결정사항이 너무 김");
			}
		}
	}

	private void validateActionItems(final Set<Long> memberIds, final List<AiMeetingActionItem> actionItems) {
		if (actionItems == null) {
			throw reject("액션아이템 목록이 없음");
		}
		if (actionItems.size() > MAX_ACTION_ITEMS) {
			throw reject("액션아이템이 너무 많음");
		}
		for (AiMeetingActionItem item : actionItems) {
			if (item == null || isBlank(item.content())) {
				throw reject("빈 액션아이템");
			}
			if (item.content().length() > MAX_TEXT_LENGTH) {
				throw reject("액션아이템 내용이 너무 김");
			}
			if (item.assigneeUserId() != null && !memberIds.contains(item.assigneeUserId())) {
				throw reject("요청에 없는 담당자");
			}
		}
	}

	private static Set<Long> memberIds(final AiMeetingSummaryRequest request) {
		Set<Long> ids = new HashSet<>();
		if (request.members() != null) {
			for (AiMeetingMember member : request.members()) {
				if (member != null && member.userId() != null) {
					ids.add(member.userId());
				}
			}
		}
		return ids;
	}

	private static boolean isBlank(final String value) {
		return value == null || value.isBlank();
	}

	private static CustomException reject(final String rule) {
		log.warn("AI 회의록 정리 검증 실패: {}", rule);
		return new CustomException(ErrorCode.AI_GENERATION_FAILED);
	}
}
