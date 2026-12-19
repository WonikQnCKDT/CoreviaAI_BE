package org.wonik.coreviaai_be.domain.ai.assistant.policy;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.wonik.coreviaai_be.domain.feature.meeting.service.result.MeetingDetailResult;
import org.wonik.coreviaai_be.domain.feature.wbs.service.result.TaskDetail;
import org.wonik.global.common.masking.SensitiveValueMasker;

/**
 * 챗봇의 대화와 조회 도구가 모델에 보낼 텍스트 전용이다. 표기된 필드와 공통 민감값, 등록 용어, 이 문서에서 확인한 이름을 가린다.
 * 표기나 사전 정보가 없는 임의의 고유명사까지 식별하는 것은 아니다.
 */
@Component
public final class AssistantTextMasker {

	// 여러 단어로 된 상호나 이름도 다음 표기 또는 문장·필드 경계까지 숨긴다.
	private static final Pattern BOUNDARY = Pattern.compile(
		"(?i)((?<![\\p{L}\\p{N}_])(?:담당(?:자)?|작성자|등록자|참석자|이름|성명"
			+ "|고객(?:사)?|거래처|공정(?:\\h?정보)?|assignee|author|customer|client|process)"
			+ "(?:\\h?명|[ _-]?name)?[\"'*]{0,3}+(?:\\h*+[:=：|]\\h*+"
			+ "|\\h++(?!(?:업무|일정|할\\h?일)(?:[을를은는]|\\h|$))))"
			+ "|[\\r\\n;|。！？]|[.!?](?=\\s|$)");

	private final List<String> terms;
	private final @Nullable Pattern literals;

	/** APP_AI_MASKING_TERMS에 쉼표로 구분한 보호 용어를 설정할 수 있다. 실제 용어는 저장소에 두지 않는다. */
	@Autowired
	public AssistantTextMasker(@Value("${app.ai.masking.terms:}") final String terms) {
		this(List.of(terms.split(",")));
	}

	private AssistantTextMasker(final Collection<String> values) {
		this.terms = values.stream()
			.filter(value -> value != null && !value.isBlank())
			.map(String::strip)
			.distinct()
			.sorted(Comparator.comparingInt(String::length).reversed())
			.toList();
		this.literals = terms.isEmpty() ? null : Pattern.compile(
			terms.stream().map(Pattern::quote).collect(Collectors.joining("|")),
			Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
	}

	/** 문서별로만 이름을 추가한다. 다른 요청이나 다른 사용자의 문서와 공유하지 않는다. */
	AssistantTextMasker withNames(final Collection<String> names) {
		return names.isEmpty() ? this
			: new AssistantTextMasker(Stream.concat(terms.stream(), names.stream()).toList());
	}

	public AssistantTextMasker forMeeting(final MeetingDetailResult detail) {
		final List<String> names = new ArrayList<>();
		names.add(detail.authorName());
		if (detail.attendees() != null) {
			detail.attendees().forEach(attendee -> names.add(attendee.name()));
		}
		if (detail.actionItems() != null) {
			detail.actionItems().forEach(item -> names.add(item.assigneeName()));
		}
		return withNames(names);
	}

	public AssistantTextMasker forTask(final TaskDetail detail) {
		final List<String> names = new ArrayList<>();
		names.add(detail.createdByName());
		if (detail.assigneeNames() != null) {
			names.addAll(detail.assigneeNames().values());
		}
		return withNames(names);
	}

	public String mask(final @Nullable String text) {
		if (text == null || text.isEmpty()) {
			return "";
		}
		final String common = SensitiveValueMasker.mask(text);
		final String masked = literals == null ? common : literals.matcher(common).replaceAll(SensitiveValueMasker.MASK);
		return maskFields(masked);
	}

	private static String maskFields(final String text) {
		final Matcher boundary = BOUNDARY.matcher(text);
		final StringBuilder result = new StringBuilder();
		int start = 0;
		boolean sensitive = false;
		while (boundary.find()) {
			final boolean label = boundary.group(1) != null;
			if (sensitive) {
				result.append(SensitiveValueMasker.MASK);
				if (label) {
					result.append(' ');
				}
			} else if (!label) {
				continue;
			} else {
				result.append(text, start, boundary.start());
			}
			result.append(boundary.group());
			start = boundary.end();
			sensitive = label;
		}
		if (sensitive) {
			return result.append(SensitiveValueMasker.MASK).toString();
		}
		return start == 0 ? text : result.append(text, start, text.length()).toString();
	}
}
