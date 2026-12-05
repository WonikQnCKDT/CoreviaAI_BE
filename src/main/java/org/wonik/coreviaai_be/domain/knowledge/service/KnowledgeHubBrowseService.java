package org.wonik.coreviaai_be.domain.knowledge.service;

import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.knowledge.entity.KnowledgeHubRegistration;
import org.wonik.coreviaai_be.domain.knowledge.repository.KnowledgeHubRegistrationRepository;
import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeHubEntryView;
import org.wonik.coreviaai_be.domain.note.entity.NoteVersion;
import org.wonik.coreviaai_be.domain.note.repository.NoteVersionRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.user.entity.User;
import org.wonik.global.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * 지식 허브 승인 버전 열람·검색·버전 이력(FR-KB-01).
 * 공개 대상은 승인 버전 스냅샷뿐이다. 원본을 고쳐도 재승인 전에는 바뀐 내용이 보이지 않는다.
 * 열람 범위는 활성 사용자로 제한한다. 공개 범위 세부 정책은 명세 확인 전까지 이 한 곳에서만 바꾼다.
 */
@Service
@RequiredArgsConstructor
public class KnowledgeHubBrowseService {

	private final KnowledgeHubRegistrationRepository registrationRepository;
	private final NoteVersionRepository noteVersionRepository;
	private final UserRepository userRepository;

	@Transactional(readOnly = true)
	public CursorPage<KnowledgeHubEntryView> browse(final Long viewerId, final String keyword,
		final CursorPageRequest page) {
		requireBrowser(viewerId);
		final List<KnowledgeHubEntryView> fetched = registrationRepository.findPublishedEntries(
			page.cursorId(), toPattern(keyword), page.fetchPageable());
		return CursorPage.of(fetched, page.size(), KnowledgeHubEntryView::registrationId);
	}

	@Transactional(readOnly = true)
	public KnowledgeHubEntryView getPublished(final Long viewerId, final Long registrationId) {
		requireBrowser(viewerId);
		final KnowledgeHubRegistration registration = findPublished(registrationId);
		final NoteVersion version = noteVersionRepository.findById(registration.getApprovedVersionId())
			.orElseThrow(() -> new CustomException(ErrorCode.KNOWLEDGE_REGISTRATION_NOT_FOUND));
		return new KnowledgeHubEntryView(registration.getId(), registration.getNoteId(), version.getId(),
			version.getVersionNo(), version.getTitle(), version.getContent());
	}

	/** 승인된 버전 이력(최신순). 공개 중인 항목만 이력을 보여준다. */
	@Transactional(readOnly = true)
	public List<NoteVersion> versionHistory(final Long viewerId, final Long registrationId) {
		requireBrowser(viewerId);
		final KnowledgeHubRegistration registration = findPublished(registrationId);
		return noteVersionRepository.findAllByNoteIdOrderByVersionNoDesc(registration.getNoteId());
	}

	private KnowledgeHubRegistration findPublished(final Long registrationId) {
		return registrationRepository.findById(registrationId)
			.filter(KnowledgeHubRegistration::isPublic)
			.orElseThrow(() -> new CustomException(ErrorCode.KNOWLEDGE_REGISTRATION_NOT_FOUND));
	}

	private void requireBrowser(final Long viewerId) {
		userRepository.findById(viewerId)
			.filter(User::isActive)
			.orElseThrow(() -> new CustomException(ErrorCode.UNAUTHORIZED));
	}

	private static String toPattern(final String keyword) {
		if (keyword == null || keyword.isBlank()) {
			return null;
		}
		return "%" + keyword.trim().toLowerCase(Locale.ROOT) + "%";
	}
}
