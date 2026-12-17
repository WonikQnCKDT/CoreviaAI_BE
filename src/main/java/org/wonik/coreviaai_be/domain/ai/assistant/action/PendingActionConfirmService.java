package org.wonik.coreviaai_be.domain.ai.assistant.action;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentPendingAction;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.service.NoteService;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * 승인 대기를 한 번만 소비한다. 노트 저장은 기존 노트 서비스가 폴더 소유를 다시 확인한다.
 * 거절은 저장하지 않고 대기만 지운다.
 */
@Service
public class PendingActionConfirmService {

	private final PendingActionStore store;
	private final NoteService noteService;
	private final AuditLogger auditLogger;
	private final Duration ttl;

	public PendingActionConfirmService(
		final PendingActionStore store,
		final NoteService noteService,
		final AuditLogger auditLogger,
		@Value("${app.ai.chat.pending-action-ttl:PT30M}") final Duration ttl
	) {
		if (ttl == null || ttl.isZero() || ttl.isNegative()) {
			throw new IllegalArgumentException("pending-action-ttl은 0보다 커야 한다");
		}
		this.store = store;
		this.noteService = noteService;
		this.auditLogger = auditLogger;
		this.ttl = ttl;
	}

	public void remember(final PendingAction action) {
		store.save(action, ttl);
	}

	@Transactional
	public Long confirm(final AuditActor actor, final String actionId) {
		final Long userId = requireUser(actor);
		final PendingAction action = store.find(actionId)
			.filter(found -> found.userId().equals(userId))
			.orElseThrow(() -> new CustomException(ErrorCode.PENDING_ACTION_NOT_FOUND));
		if (!store.consume(actionId, userId)) {
			throw new CustomException(ErrorCode.PENDING_ACTION_NOT_FOUND);
		}
		final AgentPendingAction proposal = action.proposal();
		if (proposal.type() != AgentPendingAction.Type.SAVE_NOTE || proposal.projectId() != null) {
			throw new CustomException(ErrorCode.PENDING_ACTION_NOT_FOUND);
		}
		final Note note = noteService.createNote(userId, proposal.folderId(), proposal.title(), proposal.content());
		auditLogger.record(actor, AuditAction.AI_ASSISTANT_ACTION_CONFIRMED, AuditTargetType.USER, userId,
			AuditChanges.create().value("noteId", note.getId()).value("actionType", proposal.type().name()));
		return note.getId();
	}

	@Transactional
	public void reject(final AuditActor actor, final String actionId) {
		final Long userId = requireUser(actor);
		if (!store.consume(actionId, userId)) {
			throw new CustomException(ErrorCode.PENDING_ACTION_NOT_FOUND);
		}
		auditLogger.record(actor, AuditAction.AI_ASSISTANT_ACTION_REJECTED, AuditTargetType.USER, userId,
			AuditChanges.create().value("actionIdPresent", true));
	}

	private static Long requireUser(final AuditActor actor) {
		if (actor == null || actor.userId() == null) {
			throw new CustomException(ErrorCode.UNAUTHORIZED);
		}
		return actor.userId();
	}
}
