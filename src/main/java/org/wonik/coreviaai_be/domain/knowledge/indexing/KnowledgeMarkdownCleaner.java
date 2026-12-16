package org.wonik.coreviaai_be.domain.knowledge.indexing;

import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * 의미 검색 색인에 넣기 전에 노트 본문(Markdown)에서 이미지 표시를 뺀다(FR-KB-03, 이미지·첨부 본문 제외).
 * 이미지 주소(base64 포함)는 뜻이 없는 긴 글자라 검색을 흐리고 조각 수만 늘린다.
 * 일반 링크([글](주소))는 글의 일부이므로 그대로 둔다.
 */
@Component
public class KnowledgeMarkdownCleaner {

	/** ![설명](주소) */
	private static final Pattern INLINE_IMAGE = Pattern.compile("!\\[[^\\]]*]\\([^)]*\\)");
	/** ![설명][참조] */
	private static final Pattern REFERENCE_IMAGE = Pattern.compile("!\\[[^\\]]*]\\[[^\\]]*]");
	/** <img ...> */
	private static final Pattern HTML_IMAGE = Pattern.compile("<img\\b[^>]*>", Pattern.CASE_INSENSITIVE);
	/** 이미지를 뗀 자리에 남은 세 줄 이상의 빈 줄 */
	private static final Pattern BLANK_LINES = Pattern.compile("\\n[ \\t]*\\n([ \\t]*\\n)+");

	/**
	 * 이미지 표시를 뺀 본문을 돌려준다. 비어 있으면 빈 글자를 돌려준다.
	 *
	 * @param markdown 노트 본문
	 * @return 이미지 표시를 빼고 앞뒤 공백을 정리한 본문
	 */
	public String clean(final String markdown) {
		if (markdown == null || markdown.isBlank()) {
			return "";
		}
		String text = markdown.replace("\r\n", "\n").replace('\r', '\n');
		text = INLINE_IMAGE.matcher(text).replaceAll("");
		text = REFERENCE_IMAGE.matcher(text).replaceAll("");
		text = HTML_IMAGE.matcher(text).replaceAll("");
		text = BLANK_LINES.matcher(text).replaceAll("\n\n");
		return text.strip();
	}
}

