package org.wonik.coreviaai_be.domain.ai.assistant.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChatRequestHashTest {

    @Test
    @DisplayName("동일한 요청은 동일한 해시값을 생성한다")
    void sameRequestProducesSameHash() {
        final String first =
                ChatRequestHash.of("업무일지 요약해 줘", 10L, 20L);

        final String second =
                ChatRequestHash.of("업무일지 요약해 줘", 10L, 20L);

        assertThat(first).isEqualTo(second);
    }

    @Test
    @DisplayName("질문이 변경되면 해시값이 달라진다")
    void differentQuestionProducesDifferentHash() {
        final String first =
                ChatRequestHash.of("업무일지 요약해 줘", 10L, 20L);

        final String second =
                ChatRequestHash.of("이번 주 일정 알려 줘", 10L, 20L);

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    @DisplayName("현재 노트가 변경되면 해시값이 달라진다")
    void differentNoteProducesDifferentHash() {
        final String first =
                ChatRequestHash.of("이 노트 요약해 줘", 10L, 20L);

        final String second =
                ChatRequestHash.of("이 노트 요약해 줘", 11L, 20L);

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    @DisplayName("현재 프로젝트가 변경되면 해시값이 달라진다")
    void differentProjectProducesDifferentHash() {
        final String first =
                ChatRequestHash.of("프로젝트 일정 알려 줘", null, 20L);

        final String second =
                ChatRequestHash.of("프로젝트 일정 알려 줘", null, 21L);

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    @DisplayName("페이지 컨텍스트가 없는 경우도 해시를 생성한다")
    void supportsNullPageContext() {
        final String first =
                ChatRequestHash.of("안녕하세요", null, null);

        final String second =
                ChatRequestHash.of("안녕하세요", 10L, null);

        assertThat(first)
                .matches("[0-9a-f]{64}")
                .isNotEqualTo(second);
    }

    @Test
    @DisplayName("노트 ID와 프로젝트 ID의 위치를 구분한다")
    void distinguishesFieldBoundaries() {
        final String first =
                ChatRequestHash.of("일정 알려 줘", 1L, 23L);

        final String second =
                ChatRequestHash.of("일정 알려 줘", 12L, 3L);

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    @DisplayName("질문 원문의 공백을 임의로 제거하지 않는다")
    void preservesOriginalQuestion() {
        final String first =
                ChatRequestHash.of("안녕하세요", null, null);

        final String second =
                ChatRequestHash.of(" 안녕하세요 ", null, null);

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    @DisplayName("비어 있는 질문은 해시를 생성하지 않는다")
    void rejectsEmptyQuestion() {
        assertThatThrownBy(() ->
                ChatRequestHash.of("", null, null))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() ->
                ChatRequestHash.of("   ", null, null))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() ->
                ChatRequestHash.of(null, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}