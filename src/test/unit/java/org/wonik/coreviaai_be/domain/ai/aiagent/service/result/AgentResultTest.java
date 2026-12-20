package org.wonik.coreviaai_be.domain.ai.aiagent.service.result;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AgentResultTest {

	private static final AgentSource KB_41 = new AgentSource(AgentSourceType.KB, 41L, "보안 규정", 2, null);
	private static final AgentPendingAction SAVE = AgentPendingAction.saveNote("주간 보고서", "초안", null, null);

	@Test
	@DisplayName("답변 결과는 답·AI 표시·출처·의도를 그대로 담고 저장 제안은 없다")
	void answered() {
		final AgentResult result = AgentResult.answered(AgentIntent.KB_SEARCH, "11월부터 적용됩니다.", true,
			List.of(KB_41));

		assertThat(result.outcome()).isEqualTo(AgentOutcome.ANSWERED);
		assertThat(result.aiGenerated()).isTrue();
		assertThat(result.sources()).containsExactly(KB_41);
		assertThat(result.pendingAction()).isNull();
		assertThat(result.intent()).isEqualTo(AgentIntent.KB_SEARCH);
	}

	@Test
	@DisplayName("근거 없음은 정해진 문구이고 AI가 쓴 글이 아니며 출처가 없다")
	void noEvidence() {
		final AgentResult result = AgentResult.noEvidence(AgentIntent.NOTE_SEARCH);

		assertThat(result.outcome()).isEqualTo(AgentOutcome.NO_EVIDENCE);
		assertThat(result.answer()).isEqualTo(AgentResult.NO_EVIDENCE_MESSAGE);
		assertThat(result.aiGenerated()).isFalse();
		assertThat(result.sources()).isEmpty();
	}

	@Test
	@DisplayName("근거 없음인데 출처가 있거나 AI가 쓴 글이면 거부한다")
	void rejectsInvalidNoEvidence() {
		assertThatThrownBy(() -> new AgentResult(AgentOutcome.NO_EVIDENCE, "없음", false, List.of(KB_41), null,
			AgentIntent.KB_SEARCH)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AgentResult(AgentOutcome.NO_EVIDENCE, "없음", true, List.of(), null,
			AgentIntent.KB_SEARCH)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("저장 제안은 확인 필요 결과에만 있고, 확인 필요 결과에는 반드시 있다")
	void pendingActionOnlyWithConfirmation() {
		final AgentResult result = AgentResult.needsConfirmation(AgentIntent.SAVE_NOTE, "노트에 저장할까요?", true,
			List.of(), SAVE);
		assertThat(result.pendingAction()).isEqualTo(SAVE);

		assertThatThrownBy(() -> new AgentResult(AgentOutcome.NEEDS_CONFIRMATION, "저장할까요?", true, List.of(), null,
			AgentIntent.SAVE_NOTE)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AgentResult(AgentOutcome.ANSWERED, "답", true, List.of(), SAVE,
			AgentIntent.SAVE_NOTE)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("지원 불가는 의도가 UNSUPPORTED이고 출처가 없으며, 출처가 있으면 거부한다")
	void unsupported() {
		final AgentResult result = AgentResult.unsupported("메일 보내기는 지원하지 않습니다.");
		assertThat(result.intent()).isEqualTo(AgentIntent.UNSUPPORTED);
		assertThat(result.sources()).isEmpty();

		assertThatThrownBy(() -> new AgentResult(AgentOutcome.UNSUPPORTED, "안 됨", false, List.of(KB_41), null,
			AgentIntent.UNSUPPORTED)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("같은 종류·ID의 출처는 처음 것 하나만 남기고, 종류가 다르면 ID가 같아도 따로 둔다")
	void distinctSources() {
		final AgentSource kb41Again = new AgentSource(AgentSourceType.KB, 41L, "보안 규정(다른 조각)", 2, null);
		final AgentSource note41 = new AgentSource(AgentSourceType.NOTE, 41L, "회의 메모", null, null);

		final AgentResult result = AgentResult.answered(AgentIntent.COMPOSITE, "정리했습니다.", true,
			List.of(KB_41, kb41Again, note41));

		assertThat(result.sources()).containsExactly(KB_41, note41);
	}

	@Test
	@DisplayName("결과 종류·의도·답이 없거나 출처에 빈 항목이 있으면 거부한다")
	void rejectsMissing() {
		assertThatThrownBy(() -> new AgentResult(null, "답", true, List.of(), null, AgentIntent.KB_SEARCH))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AgentResult(AgentOutcome.ANSWERED, "답", true, List.of(), null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> AgentResult.answered(AgentIntent.KB_SEARCH, " ", true, List.of()))
			.isInstanceOf(IllegalArgumentException.class);

		final List<AgentSource> withNull = new ArrayList<>();
		withNull.add(null);
		assertThatThrownBy(() -> AgentResult.answered(AgentIntent.KB_SEARCH, "답", true, withNull))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("출처는 종류·0보다 큰 ID·제목이 있어야 하고, 버전은 비어 있거나 0보다 커야 한다")
	void source() {
		final AgentSource event = new AgentSource(AgentSourceType.PROJECT_EVENT, 5L, "  중간보고 회의 ", null,
			LocalDate.of(2026, 12, 18));
		assertThat(event.title()).isEqualTo("중간보고 회의");

		assertThatThrownBy(() -> new AgentSource(null, 1L, "제목", null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AgentSource(AgentSourceType.KB, 0L, "제목", null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AgentSource(AgentSourceType.KB, 1L, " ", null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AgentSource(AgentSourceType.KB, 1L, "제목", 0, null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("이동 안내가 있는 답변은 안내를 그대로 담고, 안내가 없으면 null이다")
	void answeredWithNavigation() {
		final AgentNavigation navigation = AgentNavigation.riskReport(7L);

		final AgentResult moved = AgentResult.answered(AgentIntent.COMPOSITE, "보고서 탭으로 이동합니다.", true,
			List.of(), navigation);
		final AgentResult plain = AgentResult.answered(AgentIntent.COMPOSITE, "답", true, List.of());

		assertThat(moved.outcome()).isEqualTo(AgentOutcome.ANSWERED);
		assertThat(moved.navigation()).isEqualTo(navigation);
		assertThat(plain.navigation()).isNull();
	}

	@Test
	@DisplayName("이동 안내는 답변(ANSWERED)에만 있을 수 있고, 다른 결과에 있으면 거부한다")
	void navigationOnlyWithAnswer() {
		final AgentNavigation navigation = AgentNavigation.riskReport(7L);

		assertThatThrownBy(() -> new AgentResult(AgentOutcome.NO_EVIDENCE, AgentResult.NO_EVIDENCE_MESSAGE, false,
			List.of(), null, AgentIntent.COMPOSITE, navigation)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AgentResult(AgentOutcome.UNSUPPORTED, "안 됨", false, List.of(), null,
			AgentIntent.UNSUPPORTED, navigation)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AgentResult(AgentOutcome.NEEDS_CONFIRMATION, "저장할까요?", true, List.of(), SAVE,
			AgentIntent.SAVE_NOTE, navigation)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("이동 안내는 대상이 비었거나 프로젝트 ID가 0 이하이면 만들지 못한다")
	void rejectsInvalidNavigation() {
		assertThatThrownBy(() -> new AgentNavigation(null, 7L)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> AgentNavigation.riskReport(null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> AgentNavigation.riskReport(0L)).isInstanceOf(IllegalArgumentException.class);
	}
}
