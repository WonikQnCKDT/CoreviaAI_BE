package org.wonik.coreviaai_be.domain.ai.assistant.action;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentPendingAction;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteService;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.support.MutableClock;

class PendingActionConfirmServiceTest {

	private final Clock clock = Clock.fixed(Instant.parse("2026-12-16T00:00:00Z"), ZoneOffset.UTC);
	private final MemoryPendingActionStore store = new MemoryPendingActionStore(new MutableClock(clock.instant()));
	private final NoteService noteService = mock(NoteService.class);
	private final AuditLogger auditLogger = mock(AuditLogger.class);
	private final PendingActionConfirmService service = new PendingActionConfirmService(
		store, noteService, auditLogger, Duration.ofMinutes(30));

	@Test
	@DisplayName("본인 제안만 한 번 승인하면 개인 노트를 만들고, 다시 승인하면 없다")
	void confirmsOnceForOwner() {
		final Note note = Note.of(5L, null, "일정", "월요일");
		setId(note, 21L);
		when(noteService.createNote(5L, null, "일정", "월요일")).thenReturn(note);
		service.remember(new PendingAction(
			"11111111-1111-1111-1111-111111111111",
			5L,
			9L,
			AgentPendingAction.saveNote("일정", "월요일", null, null)));

		assertThat(service.confirm(new AuditActor(5L, "127.0.0.1"), "11111111-1111-1111-1111-111111111111"))
			.isEqualTo(21L);
		assertThatThrownBy(() -> service.confirm(new AuditActor(5L, "127.0.0.1"), "11111111-1111-1111-1111-111111111111"))
			.isInstanceOf(CustomException.class)
			.extracting(ex -> ((CustomException) ex).getErrorCode())
			.isEqualTo(ErrorCode.PENDING_ACTION_NOT_FOUND);
		verify(noteService).createNote(5L, null, "일정", "월요일");
	}

	@Test
	@DisplayName("다른 사용자의 제안은 없는 요청과 같이 거절한다")
	void hidesAnotherUsersAction() {
		service.remember(new PendingAction(
			"22222222-2222-2222-2222-222222222222",
			5L,
			9L,
			AgentPendingAction.saveNote("일정", "월요일", null, null)));

		assertThatThrownBy(() -> service.reject(new AuditActor(8L, "127.0.0.1"), "22222222-2222-2222-2222-222222222222"))
			.isInstanceOf(CustomException.class)
			.extracting(ex -> ((CustomException) ex).getErrorCode())
			.isEqualTo(ErrorCode.PENDING_ACTION_NOT_FOUND);
		assertThat(store.find("22222222-2222-2222-2222-222222222222")).isPresent();
	}

	private static void setId(final Note note, final Long id) {
		try {
			final var field = Note.class.getDeclaredField("id");
			field.setAccessible(true);
			field.set(note, id);
		} catch (ReflectiveOperationException exception) {
			throw new IllegalStateException(exception);
		}
	}
}
