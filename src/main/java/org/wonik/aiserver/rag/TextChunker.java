package org.wonik.aiserver.rag;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * 검색용으로 긴 글을 작은 조각(청크)으로 나눈다(FR-KB-03, document_chunks.content).
 * 문단(빈 줄) → 문장 → 글자 수 순서로 나누고, 조각을 최대 {@link #MAX_CHARS}자까지 묶는다.
 * 다음 조각 앞에는 앞 조각의 끝부분을 조금 겹쳐 붙여서, 경계에서 잘린 문장의 뜻이 이어지게 한다.
 * KB·용어·회의록·게시글이 함께 쓰는 부품이라 특정 기능에 묶지 않는다.
 */
@Component
public class TextChunker {

	/** 조각 하나의 최대 글자 수. KB 답변이 문서당 보내는 3,000자 안에 넉넉히 들어간다. */
	public static final int MAX_CHARS = 800;
	/** 다음 조각 앞에 겹쳐 붙이는 앞 조각 끝부분의 대략적인 글자 수 */
	public static final int OVERLAP_CHARS = 100;
	/** 문서 하나에서 만드는 조각 수의 상한. 아주 긴 문서가 색인을 무겁게 만들지 않게 한다. */
	public static final int MAX_CHUNKS = 200;

	private static final Pattern PARAGRAPH_BREAK = Pattern.compile("\\n\\s*\\n");
	private static final Pattern SENTENCE_BREAK = Pattern.compile("(?<=[.!?。])\\s+|\\n");

	/**
	 * 글을 조각으로 나눈다. 비어 있으면 빈 목록을 돌려준다.
	 *
	 * @param text 나눌 글(Markdown 그대로 받는다)
	 * @return 앞에서부터 순서대로 놓인 조각 목록. 각 조각은 {@link #MAX_CHARS}자를 넘지 않는다
	 */
	public List<String> chunk(final String text) {
		if (text == null || text.isBlank()) {
			return List.of();
		}
		final String normalized = text.replace("\r\n", "\n").replace('\r', '\n').strip();
		final List<String> pieces = new ArrayList<>();
		for (final String paragraph : PARAGRAPH_BREAK.split(normalized)) {
			final String trimmed = paragraph.strip();
			if (trimmed.isEmpty()) {
				continue;
			}
			if (trimmed.length() <= MAX_CHARS) {
				pieces.add(trimmed);
			} else {
				splitLongParagraph(trimmed, pieces);
			}
		}
		return pack(pieces);
	}

	/** 긴 문단은 문장으로 나누고, 그래도 긴 문장은 글자 수로 끊는다. */
	private static void splitLongParagraph(final String paragraph, final List<String> out) {
		for (final String sentence : SENTENCE_BREAK.split(paragraph)) {
			String rest = sentence.strip();
			while (rest.length() > MAX_CHARS) {
				final int cut = safeCut(rest, MAX_CHARS);
				out.add(rest.substring(0, cut));
				rest = rest.substring(cut).strip();
			}
			if (!rest.isEmpty()) {
				out.add(rest);
			}
		}
	}

	/** 조각을 순서대로 이어 붙이다가 길이를 넘기면 새 조각을 시작한다. 새 조각 앞에는 앞 조각 끝부분을 붙인다. */
	private static List<String> pack(final List<String> pieces) {
		final List<String> chunks = new ArrayList<>();
		final StringBuilder current = new StringBuilder();
		for (final String piece : pieces) {
			if (current.length() > 0 && current.length() + 1 + piece.length() > MAX_CHARS) {
				chunks.add(current.toString());
				if (chunks.size() == MAX_CHUNKS) {
					return chunks;
				}
				final String overlap = tail(current.toString());
				current.setLength(0);
				if (!overlap.isEmpty() && overlap.length() + 1 + piece.length() <= MAX_CHARS) {
					current.append(overlap);
				}
			}
			if (current.length() > 0) {
				current.append('\n');
			}
			current.append(piece);
		}
		if (current.length() > 0) {
			chunks.add(current.toString());
		}
		return chunks;
	}

	/** 조각 끝에서 약 {@link #OVERLAP_CHARS}자를 공백 경계에서 잘라 돌려준다. 깔끔한 경계가 없으면 겹치지 않는다. */
	private static String tail(final String chunk) {
		if (chunk.length() <= OVERLAP_CHARS) {
			return "";
		}
		for (int i = chunk.length() - OVERLAP_CHARS; i < chunk.length(); i++) {
			if (Character.isWhitespace(chunk.charAt(i))) {
				return chunk.substring(i).strip();
			}
		}
		return "";
	}

	/** 이모지처럼 두 칸을 쓰는 글자를 반으로 자르지 않도록 자를 위치를 하나 앞당긴다. */
	private static int safeCut(final String text, final int index) {
		return Character.isHighSurrogate(text.charAt(index - 1)) ? index - 1 : index;
	}
}
