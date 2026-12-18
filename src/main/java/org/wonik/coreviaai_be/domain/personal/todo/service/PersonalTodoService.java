package org.wonik.coreviaai_be.domain.personal.todo.service;

import java.time.Clock;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.personal.todo.entity.PersonalTodo;
import org.wonik.coreviaai_be.domain.personal.todo.policy.TodoDatePolicy;
import org.wonik.coreviaai_be.domain.personal.todo.repository.PersonalTodoRepository;
import org.wonik.coreviaai_be.domain.personal.todo.service.command.CreateTodoCommand;
import org.wonik.coreviaai_be.domain.personal.todo.service.command.UpdateTodoCommand;
import org.wonik.coreviaai_be.domain.personal.todo.service.result.PersonalTodoResult;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.idempotency.IdempotentRequestExecutor;
import org.wonik.global.idempotency.RequestFingerprint;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PersonalTodoService {
	private final PersonalTodoRepository repository;
	private final EntityManager entityManager;
	private final Clock clock;
	private final AuditLogger auditLogger;
	private final IdempotentRequestExecutor idempotentRequests;

	private static final String TODO_CREATE = "TODO_CREATE";

	/**
	 * 같은 requestId 재전송에는 최초 등록 결과를 그대로 돌려주고 TODO를 다시 만들지 않는다.
	 * 같은 requestId에 다른 제목·마감일이면 409.
	 */
	@Transactional
	public PersonalTodoResult create(final Long userId, final CreateTodoCommand command) {
		TodoDatePolicy.validate(command.dueDate());
		final String hash = RequestFingerprint.of(command.title(), command.dueDate());
		return idempotentRequests.execute(userId, TODO_CREATE, command.requestId(), hash, PersonalTodoResult.class,
			IdempotentRequestExecutor.NO_REPLAY_GUARD, () -> {
				final PersonalTodo created = repository.saveAndFlush(
					PersonalTodo.create(userId, command.title(), command.dueDate()));
				// Read DB TIMESTAMP(6) precision before the first response so a later retry is byte-for-byte stable.
				entityManager.refresh(created);
				return PersonalTodoResult.from(created);
			});
	}

	public PersonalTodoResult get(final Long userId, final Long todoId) {
		return PersonalTodoResult.from(repository.findByIdAndUserIdAndDeletedAtIsNull(todoId, userId)
			.orElseThrow(() -> new CustomException(ErrorCode.TODO_NOT_FOUND)));
	}

	@Transactional
	public PersonalTodoResult update(final Long userId, final Long todoId, final UpdateTodoCommand command) {
		TodoDatePolicy.validate(command.dueDate());
		final PersonalTodo todo = repository.findOwnedForUpdate(todoId, userId)
			.orElseThrow(() -> new CustomException(ErrorCode.TODO_NOT_FOUND));
		if (todo.getDeletedAt() != null) { throw new CustomException(ErrorCode.TODO_NOT_FOUND); }
		if (!todo.matches(command.title(), command.dueDate(), command.done())) {
			todo.update(command.title(), command.dueDate(), command.done(), clock.instant());
			repository.flush();
			entityManager.refresh(todo);
		}
		return PersonalTodoResult.from(todo);
	}

	@Transactional
	public void delete(final AuditActor actor, final Long todoId) {
		final PersonalTodo todo = repository.findOwnedForUpdate(todoId, actor.userId())
			.orElseThrow(() -> new CustomException(ErrorCode.TODO_NOT_FOUND));
		if (todo.softDelete(clock.instant())) {
			repository.flush();
			entityManager.refresh(todo);
			auditLogger.record(actor, AuditAction.PERSONAL_TODO_DELETED, AuditTargetType.PERSONAL_TODO, todo.getId(),
				AuditChanges.create().value("ownerUserId", todo.getUserId()));
		}
	}

}
