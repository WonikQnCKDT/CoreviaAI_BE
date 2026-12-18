package org.wonik.coreviaai_be.domain.ai.aiagent.service.result;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AgentPendingActionTest {

	@Test
	@DisplayName("개인 노트 저장 제안은 폴더를 비우면 수신함으로 가고, 제목 앞뒤 공백을 없앤다")
	void personalNote() {
		final AgentPendingAction action = AgentPendingAction.saveNote("  주간 보고서  ", "초안 본문", null, null);

		assertThat(action.type()).isEqualTo(AgentPendingAction.Type.SAVE_NOTE);
		assertThat(action.title()).isEqualTo("주간 보고서");
		assertThat(action.folderId()).isNull();
		assertThat(action.projectId()).isNull();
	}

	@Test
	@DisplayName("프로젝트 노트 저장 제안은 폴더가 있어야 한다")
	void projectNoteNeedsFolder() {
		assertThat(AgentPendingAction.saveNote("회의 정리", "본문", 7L, 12L).projectId()).isEqualTo(12L);

		assertThatThrownBy(() -> AgentPendingAction.saveNote("회의 정리", "본문", null, 12L))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("제목은 200자, 본문은 50,000자까지 허용한다(기존 노트 생성 규칙과 같다)")
	void lengthLimits() {
		final String title = "가".repeat(AgentPendingAction.MAX_TITLE_LENGTH);
		final String content = "나".repeat(AgentPendingAction.MAX_CONTENT_LENGTH);
		assertThat(AgentPendingAction.saveNote(title, content, null, null).title()).hasSize(200);

		assertThatThrownBy(() -> AgentPendingAction.saveNote(title + "가", "본문", null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> AgentPendingAction.saveNote("제목", content + "나", null, null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("종류·제목·본문이 없거나 ID가 0 이하이면 거부한다")
	void rejectsInvalid() {
		assertThatThrownBy(() -> new AgentPendingAction(null, "제목", "본문", null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> AgentPendingAction.saveNote(" ", "본문", null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> AgentPendingAction.saveNote("제목", " ", null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> AgentPendingAction.saveNote("제목", "본문", 0L, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> AgentPendingAction.saveNote("제목", "본문", 7L, -1L))
			.isInstanceOf(IllegalArgumentException.class);
	}
}
