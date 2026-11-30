package org.wonik.aiserver.domain.meeting.policy;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.wonik.aiserver.domain.meeting.api.AiMeetingActionItem;
import org.wonik.aiserver.domain.meeting.api.AiMeetingMember;
import org.wonik.aiserver.domain.meeting.api.AiMeetingSummaryRequest;
import org.wonik.aiserver.domain.meeting.api.AiMeetingSummaryResult;

/**
 * 읽어 온 회의록 결과를 검사 전에 다듬는다. 공백을 정리하고, 빈 항목과 똑같은 항목을 버리고, 요청한 members에 없는
 * 담당자 ID는 비운다(AI가 없는 사람을 지어내는 경우). 원본은 바꾸지 않고 새 결과를 돌려준다.
 * <p>
 * LLM의 글 → 읽기(Parser) → 정리(Normalizer) → 검사(Validator) → 완성
 * <p>
 * 담당자를 비운 건수는 warnings에 한 줄로 알린다. AI가 쓴 내용은 경고 문구에 넣지 않는다.
 */
@Component
public class MeetingSummaryResultNormalizer {

	public AiMeetingSummaryResult normalize(final AiMeetingSummaryRequest request, final AiMeetingSummaryResult result) {
		if (result == null) {
			return null;
		}
		Set<Long> memberIds = memberIds(request);

		List<AiMeetingActionItem> actionItems = new ArrayList<>();
		Set<AiMeetingActionItem> seen = new HashSet<>();
		int clearedAssignees = 0;
		if (result.actionItems() != null) {
			for (AiMeetingActionItem item : result.actionItems()) {
				if (item == null || isBlank(item.content())) {
					continue;
				}
				Long assigneeUserId = item.assigneeUserId();
				if (assigneeUserId != null && !memberIds.contains(assigneeUserId)) {
					assigneeUserId = null;
					clearedAssignees++;
				}
				AiMeetingActionItem normalized =
					new AiMeetingActionItem(item.content().trim(), assigneeUserId, item.dueDate());
				if (seen.add(normalized)) {
					actionItems.add(normalized);
				}
			}
		}

		List<String> warnings = distinctTexts(result.warnings());
		if (clearedAssignees > 0) {
			warnings.add("담당자가 멤버 목록에 없는 액션아이템 " + clearedAssignees + "건은 담당자를 비워 두었다. 직접 지정해 주세요.");
		}

		return new AiMeetingSummaryResult(
			result.summary() == null ? null : result.summary().trim(),
			distinctTexts(result.decisions()),
			actionItems,
			warnings);
	}

	private static Set<Long> memberIds(final AiMeetingSummaryRequest request) {
		Set<Long> ids = new HashSet<>();
		if (request != null && request.members() != null) {
			for (AiMeetingMember member : request.members()) {
				if (member != null && member.userId() != null) {
					ids.add(member.userId());
				}
			}
		}
		return ids;
	}

	/** 앞뒤 공백을 지우고 빈 글과 똑같은 글을 버린다. 순서는 유지한다. */
	private static List<String> distinctTexts(final List<String> values) {
		Set<String> unique = new LinkedHashSet<>();
		if (values != null) {
			for (String value : values) {
				if (!isBlank(value)) {
					unique.add(value.trim());
				}
			}
		}
		return new ArrayList<>(unique);
	}

	private static boolean isBlank(final String value) {
		return value == null || value.isBlank();
	}
}
