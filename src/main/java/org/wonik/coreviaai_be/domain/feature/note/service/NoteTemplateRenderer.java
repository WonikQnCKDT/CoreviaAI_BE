package org.wonik.coreviaai_be.domain.feature.note.service;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 템플릿 본문의 {{이름}} 자리표시자를 값으로 바꾼다(FR-PSN-08 미리보기).
 * 알 수 없는 자리표시자는 그대로 둬서 빠진 값을 알아볼 수 있게 한다. 단순 치환이며 입력을 실행하지 않는다.
 */
final class NoteTemplateRenderer {

	private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{(\\w+)}}");

	private NoteTemplateRenderer() {
	}

	static String render(final String content, final Map<String, String> values) {
		if (content == null || content.isEmpty()) {
			return "";
		}
		final Matcher matcher = PLACEHOLDER.matcher(content);
		final StringBuilder rendered = new StringBuilder();
		while (matcher.find()) {
			final String key = matcher.group(1);
			final String replacement = values.getOrDefault(key, matcher.group());
			matcher.appendReplacement(rendered, Matcher.quoteReplacement(replacement));
		}
		matcher.appendTail(rendered);
		return rendered.toString();
	}
}
