package org.wonik.coreviaai_be.domain.knowledge.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.knowledge.entity.KnowledgeHubRegistration;
import org.wonik.coreviaai_be.domain.knowledge.entity.type.KnowledgeRegistrationStatus;
import org.wonik.coreviaai_be.domain.knowledge.indexing.KnowledgeIndexPublisher;
import org.wonik.coreviaai_be.domain.knowledge.policy.KnowledgeHubAdminPolicy;
import org.wonik.coreviaai_be.domain.knowledge.repository.KnowledgeHubRegistrationRepository;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.entity.NoteVersion;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteRepository;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteVersionRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/**
 * 지식 허브 등록·승인 관리(FR-KB-05). 요청은 개인 노트 소유자만, 승인·반려·공개 해제는 지식 허브 관리자만 한다.
 * 본인이 요청한 노트는 본인이 승인할 수 없다(자기 승인 금지).
 */
@Service
@RequiredArgsConstructor
public class KnowledgeHubRegistrationService {

	private final KnowledgeHubRegistrationRepository registrationRepository;
	private final NoteRepository noteRepository;
	private final NoteVersionRepository noteVersionRepository;
	private final KnowledgeHubAdminPolicy adminPolicy;
	private final Clock clock;
	private final KnowledgeIndexPublisher knowledgeIndexPublisher;

	/** 개인 노트를 등록 요청한다. 반려·해제된 노트는 같은 등록 행을 다시 대기 상태로 만든다. */
	@Transactional
	public KnowledgeHubRegistration request(final Long userId, final Long noteId) {
		final Note note = noteRepository.findByIdAndUserId(noteId, userId)
			.filter(Note::isPersonal)
			.orElseThrow(() -> new CustomException(ErrorCode.NOTE_NOT_FOUND));
		return registrationRepository.findByNoteId(note.getId())
			.map(existing -> reRequestIfAllowed(existing))
			.orElseGet(() -> registrationRepository.save(KnowledgeHubRegistration.request(note.getId(), userId)));
	}

	@Transactional(readOnly = true)
	public List<KnowledgeHubRegistration> listMine(final Long userId) {
		return registrationRepository.findAllByRequesterUserIdOrderByIdDesc(userId);
	}

	@Transactional(readOnly = true)
	public List<KnowledgeHubRegistration> listForAdmin(final Long adminId, final KnowledgeRegistrationStatus status) {
		adminPolicy.requireKnowledgeHubAdmin(adminId);
		return status == null
			? registrationRepository.findAllByOrderByIdDesc()
			: registrationRepository.findAllByStatusOrderByIdDesc(status);
	}

	/** 관리자 검토 화면이 원본 노트 제목과 본문을 확인한다. 본문은 승인 버전으로 복사하지 않고 기존 Note를 반환한다. */
	@Transactional(readOnly = true)
	public Note getSourceNoteForAdmin(final Long adminId, final Long registrationId) {
		adminPolicy.requireKnowledgeHubAdmin(adminId);
		final KnowledgeHubRegistration registration = find(registrationId);
		return noteRepository.findById(registration.getNoteId())
			.orElseThrow(() -> new CustomException(ErrorCode.NOTE_NOT_FOUND));
	}

	/** 승인하면 현재 본문을 버전 스냅샷으로 남기고, 그 버전을 공개 버전으로 지정한다. */
	@Transactional
	public KnowledgeHubRegistration approve(final Long adminId, final Long registrationId) {
		adminPolicy.requireKnowledgeHubAdmin(adminId);
		final KnowledgeHubRegistration registration = find(registrationId);
		if (registration.getRequesterUserId().equals(adminId)) {
			throw new CustomException(ErrorCode.KNOWLEDGE_SELF_APPROVAL_FORBIDDEN);
		}
		if (!registration.isAwaitingDecision()) {
			throw new CustomException(ErrorCode.KNOWLEDGE_REGISTRATION_INVALID_STATE);
		}
		final Note note = noteRepository.findById(registration.getNoteId())
			.orElseThrow(() -> new CustomException(ErrorCode.NOTE_NOT_FOUND));
		final int nextVersionNo = noteVersionRepository.findTopByNoteIdOrderByVersionNoDesc(note.getId())
			.map(latest -> latest.getVersionNo() + 1)
			.orElse(1);
		final NoteVersion snapshot = noteVersionRepository.save(
			NoteVersion.of(note.getId(), nextVersionNo, note.getTitle(), note.getContent()));
		registration.approve(snapshot.getId(), adminId, Instant.now(clock));
		knowledgeIndexPublisher.enqueueUpsert(registration.getId());
		return registration;
	}

	@Transactional
	public KnowledgeHubRegistration reject(final Long adminId, final Long registrationId, final String reason) {
		adminPolicy.requireKnowledgeHubAdmin(adminId);
		final KnowledgeHubRegistration registration = find(registrationId);
		registration.reject(adminId, normalizeReason(reason), Instant.now(clock));
		return registration;
	}

	/** 공개 중인 노트의 공개를 거둔다. 원본 노트와 버전 이력은 그대로 남는다. */
	@Transactional
	public KnowledgeHubRegistration revoke(final Long adminId, final Long registrationId) {
		adminPolicy.requireKnowledgeHubAdmin(adminId);
		final KnowledgeHubRegistration registration = find(registrationId);
		registration.revoke(adminId, Instant.now(clock));
		knowledgeIndexPublisher.enqueueDelete(registration.getId());
		return registration;
	}

	/** 노트 제목·본문이 바뀌면 호출된다. 공개 중이면 재승인 대기로 표시만 하고 공개 버전은 그대로 둔다. */
	@Transactional
	public void markChanged(final Long noteId) {
		registrationRepository.findByNoteId(noteId).ifPresent(KnowledgeHubRegistration::markChangedAfterApproval);
	}

	/** 원본 노트를 지우기 전에 등록과 버전 이력을 함께 지운다(FR-KB-05 원본 삭제 시 등록 해제). */
	@Transactional
	public void unregisterNote(final Long noteId) {
		registrationRepository.findByNoteId(noteId).ifPresent(registrationRepository::delete);
		noteVersionRepository.deleteAllByNoteId(noteId);
	}

	private KnowledgeHubRegistration reRequestIfAllowed(final KnowledgeHubRegistration existing) {
		if (existing.getStatus() == KnowledgeRegistrationStatus.PENDING
			|| existing.getStatus() == KnowledgeRegistrationStatus.APPROVED) {
			throw new CustomException(ErrorCode.KNOWLEDGE_REGISTRATION_DUPLICATED);
		}
		existing.reRequest();
		return existing;
	}

	private KnowledgeHubRegistration find(final Long registrationId) {
		return registrationRepository.findById(registrationId)
			.orElseThrow(() -> new CustomException(ErrorCode.KNOWLEDGE_REGISTRATION_NOT_FOUND));
	}

	private static String normalizeReason(final String reason) {
		if (reason == null || reason.isBlank()) {
			return null;
		}
		return reason.trim();
	}
}
