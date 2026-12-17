package org.wonik.coreviaai_be.domain.knowledge.service;

import java.util.List;
import java.util.Locale;

import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.knowledge.entity.KnowledgeHubRegistration;
import org.wonik.coreviaai_be.domain.knowledge.repository.KnowledgeHubRegistrationRepository;
import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeHubEntryView;
import org.wonik.coreviaai_be.domain.feature.note.entity.NoteVersion;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteVersionRepository;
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
		final String needle = normalizeKeyword(keyword);
		if (needle == null) {
			return CursorPage.of(registrationRepository.findPublishedEntries(page.cursorId(), page.fetchPageable()),
				page.size(), KnowledgeHubEntryView::registrationId);
		}
		// 본문은 암호화돼 있어 DB에서 거를 수 없다. 공개 항목을 복호화해 메모리에서 거른 뒤 size + 1개까지 자른다.
		final List<KnowledgeHubEntryView> matched = registrationRepository
			.findPublishedEntries(page.cursorId(), Pageable.unpaged())
			.stream()
			.filter(entry -> matches(entry, needle))
			.limit(page.size() + 1L)
			.toList();
		return CursorPage.of(matched, page.size(), KnowledgeHubEntryView::registrationId);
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

	private static boolean matches(final KnowledgeHubEntryView entry, final String needle) {
		return entry.title().toLowerCase(Locale.ROOT).contains(needle)
			|| (entry.content() != null && entry.content().toLowerCase(Locale.ROOT).contains(needle));
	}

	/** 키워드를 소문자·공백 제거 형태로 만든다. 비어 있으면 null이며 전체 목록을 뜻한다. */
	private static String normalizeKeyword(final String keyword) {
		if (keyword == null || keyword.isBlank()) {
			return null;
		}
		return keyword.trim().toLowerCase(Locale.ROOT);
	}
}
