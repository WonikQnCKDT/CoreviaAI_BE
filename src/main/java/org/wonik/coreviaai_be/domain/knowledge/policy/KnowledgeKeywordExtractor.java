package org.wonik.coreviaai_be.domain.knowledge.policy;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.stereotype.Component;

/**
 * 질문 문장에서 검색에 쓸 핵심 단어를 뽑는다(FR-KB-03).
 * 지금 검색은 "입력한 글자가 그대로 들어 있는지"만 보므로 문장을 통째로 넣으면 아무것도 안 걸린다.
 * 그래서 문장을 단어로 쪼개고, 질문 말과 한 글자 단어를 빼고, 끝에 붙은 조사(은/는/이/가…)를 뗀다.
 * "결정했어"처럼 못 거른 말투는 검색에 안 걸릴 뿐이라 결과에는 영향이 없다.
 */
@Component
public class KnowledgeKeywordExtractor {

	public static final int MAX_KEYWORDS = 5;
	private static final int MIN_LENGTH = 2;

	/** 이 말로 시작하는 단어는 검색 단서가 아니라서 뺀다. */
	private static final List<String> STOP_PREFIXES = List.of(
		"무엇", "무슨", "어떤", "어떻게", "어디", "언제", "누가", "누구",
		"알려", "말해", "해줘", "했어", "했나", "했지", "있어", "있나",
		"지난", "최근", "그리고", "그런데");

	/** 단어 끝에 붙는 조사. 긴 것부터 떼야 "에서"를 "서"로 잘못 떼지 않는다. */
	private static final List<String> PARTICLES = List.of(
		"에서는", "으로는", "에서", "에게", "한테", "으로", "까지", "부터", "이나", "이랑",
		"은", "는", "이", "가", "을", "를", "에", "의", "도", "로", "와", "과", "만");

	public List<String> extract(final String question) {
		if (question == null || question.isBlank()) {
			return List.of();
		}
		final Set<String> keywords = new LinkedHashSet<>();
		for (final String token : question.strip().toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
			final String word = stripParticle(token);
			if (word.length() >= MIN_LENGTH && !isStopWord(word)) {
				keywords.add(word);
			}
			if (keywords.size() >= MAX_KEYWORDS) {
				break;
			}
		}
		return List.copyOf(keywords);
	}

	private static boolean isStopWord(final String word) {
		return STOP_PREFIXES.stream().anyMatch(word::startsWith);
	}

	/** 조사를 떼고 남는 글자가 2자 이상일 때만 뗀다. "회의"의 "의"를 떼면 안 되기 때문이다. */
	private static String stripParticle(final String token) {
		for (final String particle : PARTICLES) {
			if (token.endsWith(particle) && token.length() - particle.length() >= MIN_LENGTH) {
				return token.substring(0, token.length() - particle.length());
			}
		}
		return token;
	}
}