package org.wonik.coreviaai_be.domain.ai.assistant.policy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChatDeadlinePolicyTest {

    private static final Instant NOW =
            Instant.parse("2026-12-14T00:00:00Z");

    private ChatDeadlinePolicy policyAt(final Instant instant) {
        return new ChatDeadlinePolicy(
                Clock.fixed(instant, ZoneOffset.UTC),
                30
        );
    }

    @Test
    @DisplayName("요청 접수 시 30초 뒤의 마감 시각을 생성한다")
    void createsDeadline() {
        final ChatDeadlinePolicy policy = policyAt(NOW);

        assertThat(policy.createDeadline())
                .isEqualTo(NOW.plusSeconds(30));
    }

    @Test
    @DisplayName("전체 제한 시간 설정을 반환한다")
    void returnsRequestTimeout() {
        final ChatDeadlinePolicy policy = policyAt(NOW);

        assertThat(policy.getRequestTimeout())
                .isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    @DisplayName("10초가 경과하면 남은 시간은 20초다")
    void calculatesRemainingTime() {
        final ChatDeadlinePolicy policy =
                policyAt(NOW.plusSeconds(10));

        final Instant deadline = NOW.plusSeconds(30);

        assertThat(policy.remaining(deadline))
                .isEqualTo(Duration.ofSeconds(20));
    }

    @Test
    @DisplayName("마감 시각 이전에는 오류가 발생하지 않는다")
    void allowsBeforeDeadline() {
        final ChatDeadlinePolicy policy =
                policyAt(NOW.plusSeconds(29));

        assertThatCode(() ->
                policy.checkDeadline(NOW.plusSeconds(30)))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("마감 시각에 도달하면 시간 초과 오류가 발생한다")
    void rejectsAtDeadline() {
        final ChatDeadlinePolicy policy =
                policyAt(NOW.plusSeconds(30));

        assertThatThrownBy(() ->
                policy.checkDeadline(NOW.plusSeconds(30)))
                .isInstanceOfSatisfying(
                        CustomException.class,
                        exception -> assertThat(exception.getErrorCode())
                                .isEqualTo(ErrorCode.AI_TIMEOUT)
                );
    }

    @Test
    @DisplayName("마감 시각을 초과하면 시간 초과 오류가 발생한다")
    void rejectsAfterDeadline() {
        final ChatDeadlinePolicy policy =
                policyAt(NOW.plusSeconds(31));

        assertThatThrownBy(() ->
                policy.remaining(NOW.plusSeconds(30)))
                .isInstanceOfSatisfying(
                        CustomException.class,
                        exception -> assertThat(exception.getErrorCode())
                                .isEqualTo(ErrorCode.AI_TIMEOUT)
                );
    }

    @Test
    @DisplayName("설정값 변경 시 변경된 시간으로 마감 시각을 생성한다")
    void supportsConfiguredTimeout() {
        final ChatDeadlinePolicy policy =
                new ChatDeadlinePolicy(
                        Clock.fixed(NOW, ZoneOffset.UTC),
                        40
                );

        assertThat(policy.createDeadline())
                .isEqualTo(NOW.plusSeconds(40));
    }

    @Test
    @DisplayName("전체 제한 시간은 반드시 양수여야 한다")
    void rejectsInvalidTimeout() {
        final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

        assertThatThrownBy(() ->
                new ChatDeadlinePolicy(clock, 0))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() ->
                new ChatDeadlinePolicy(clock, -1))
                .isInstanceOf(IllegalArgumentException.class);
    }
}