package org.wonik.aiserver.rag;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TextChunkerTest {

	private final TextChunker chunker = new TextChunker();

	@Test
	@DisplayName("글이 비어 있거나 공백뿐이면 조각을 만들지 않는다")
	void blankTextGivesNoChunks() {
		assertThat(chunker.chunk(null)).isEmpty();
		assertThat(chunker.chunk("  \n\n  ")).isEmpty();
	}

	@Test
	@DisplayName("짧은 글은 문단을 줄바꿈으로 이어 조각 하나로 만들고, 윈도우 줄바꿈도 정리한다")
	void shortTextBecomesOneChunk() {
		assertThat(chunker.chunk("# 제목\r\n\r\n첫 문단입니다.\n\n둘째 문단입니다."))
			.containsExactly("# 제목\n첫 문단입니다.\n둘째 문단입니다.");
	}

	@Test
	@DisplayName("긴 문단은 문장 단위로 나누고, 모든 조각이 상한을 넘지 않으며 문장 중간에서 끊지 않는다")
	void longParagraphSplitsBySentence() {
		final List<String> chunks = chunker.chunk("가나다라마바사 아자차카타파하입니다. ".repeat(60));

		assertThat(chunks).hasSizeGreaterThan(1);
		assertThat(chunks).allSatisfy(chunk -> assertThat(chunk).hasSizeLessThanOrEqualTo(TextChunker.MAX_CHARS));
		assertThat(chunks).allSatisfy(chunk -> assertThat(chunk).endsWith("입니다."));
	}

	@Test
	@DisplayName("다음 조각 앞에는 앞 조각의 끝부분이 겹쳐 붙는다")
	void nextChunkStartsWithOverlap() {
		final String paragraph = IntStream.rangeClosed(1, 100)
			.mapToObj(i -> String.format("문장%03d번입니다.", i))
			.collect(Collectors.joining(" "));

		final List<String> chunks = chunker.chunk(paragraph);

		assertThat(chunks).hasSizeGreaterThan(1);
		final String firstLineOfSecond = chunks.get(1).substring(0, chunks.get(1).indexOf('\n'));
		assertThat(chunks.get(0)).contains(firstLineOfSecond);
	}

	@Test
	@DisplayName("상한보다 긴 한 문장은 글자 수로 끊고, 이어 붙이면 원래 글과 같다")
	void veryLongSentenceIsCutByLength() {
		final String sentence = "가".repeat(2000);

		final List<String> chunks = chunker.chunk(sentence);

		assertThat(chunks).extracting(String::length).containsExactly(800, 800, 400);
		assertThat(String.join("", chunks)).isEqualTo(sentence);
	}

	@Test
	@DisplayName("글자 수로 끊을 때 이모지처럼 두 칸을 쓰는 글자를 반으로 자르지 않는다")
	void doesNotSplitSurrogatePair() {
		final String text = "가".repeat(TextChunker.MAX_CHARS - 1) + "😀" + "나".repeat(10);

		final List<String> chunks = chunker.chunk(text);

		assertThat(chunks).noneSatisfy(chunk ->
			assertThat(Character.isHighSurrogate(chunk.charAt(chunk.length() - 1))).isTrue());
		assertThat(String.join("", chunks)).isEqualTo(text);
	}

	@Test
	@DisplayName("아주 긴 문서도 조각은 상한 개수까지만 만든다")
	void stopsAtMaxChunks() {
		final String document = IntStream.range(0, 400)
			.mapToObj(i -> ("문단" + i + " ").repeat(80))
			.collect(Collectors.joining("\n\n"));

		final List<String> chunks = chunker.chunk(document);

		assertThat(chunks).hasSize(TextChunker.MAX_CHUNKS);
		assertThat(chunks).allSatisfy(chunk -> assertThat(chunk).hasSizeLessThanOrEqualTo(TextChunker.MAX_CHARS));
	}
}

