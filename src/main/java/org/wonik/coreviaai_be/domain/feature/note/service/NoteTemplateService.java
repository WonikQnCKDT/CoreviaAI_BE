package org.wonik.coreviaai_be.domain.feature.note.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.entity.NoteTemplate;
import org.wonik.coreviaai_be.domain.feature.note.dto.request.NoteTemplateWorklogFields;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTemplateKind;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTemplateScope;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTag;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteRepository;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteTemplateRepository;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;

import lombok.RequiredArgsConstructor;
import org.wonik.coreviaai_be.domain.feature.note.service.result.NoteResult;
import org.wonik.coreviaai_be.domain.feature.note.service.result.NoteTemplateResult;
import org.wonik.global.idempotency.IdempotentRequestExecutor;
import org.wonik.global.idempotency.RequestFingerprint;
import java.util.UUID;

/**
 * 노트 템플릿 관리(FR-PSN-08). 권한은 범위별로 판정한다.
 * PERSONAL은 소유자만, PROJECT는 볼 수 있는 사용자가 읽고 PM만 쓴다, SYSTEM은 모두 읽고 시스템 관리자만 쓴다(관리자 API에서 호출).
 * 템플릿으로 만든 노트와 원본 노트는 복사본이라 템플릿을 바꿔도 기존 노트는 바뀌지 않는다.
 */
@Service
@RequiredArgsConstructor
public class NoteTemplateService {

	/** 미리보기·노트 생성의 {{date}}는 업무 달력 기준(KST)으로 채운다. 시스템 기본 시간대에 기대지 않는다. */
	private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");
	private static final int MAX_NAME_LENGTH = 100;

	private final NoteTemplateRepository templateRepository;
	private final NoteRepository noteRepository;
	private final NoteService noteService;
	private final ProjectAccessPolicy projectAccessPolicy;
	private final Clock clock;
	private final IdempotentRequestExecutor idempotentRequests;

	private static final String NOTE_TEMPLATE_CREATE = "NOTE_TEMPLATE_CREATE";
	private static final String NOTE_FROM_TEMPLATE_CREATE = "NOTE_FROM_TEMPLATE_CREATE";
	private static final String SYSTEM_NOTE_TEMPLATE_CREATE = "SYSTEM_NOTE_TEMPLATE_CREATE";

	/** 범위별 목록(커서, 최신순). PERSONAL은 본인 것만, PROJECT는 projectId가 필요하고 볼 수 있어야 한다. */
	@Transactional(readOnly = true)
	public CursorPage<NoteTemplate> list(final Long userId, final NoteTemplateScope scope, final Long projectId,
		final CursorPageRequest page) {
		return list(userId, scope, projectId, null, page);
	}

	@Transactional(readOnly = true)
	public CursorPage<NoteTemplate> list(final Long userId, final NoteTemplateScope scope, final Long projectId,
		final NoteTag tag, final CursorPageRequest page) {
		Long ownerUserId = null;
		Long targetProjectId = null;
		switch (scope) {
			case PERSONAL -> {
				requireNoProject(projectId);
				ownerUserId = userId;
			}
			case PROJECT -> {
				requireProject(projectId);
				projectAccessPolicy.getVisibleProject(userId, projectId);
				targetProjectId = projectId;
			}
			case SYSTEM -> requireNoProject(projectId);
		}
		return CursorPage.of(
			tag == null ? templateRepository.findPage(scope, ownerUserId, targetProjectId, page.cursorId(), page.fetchPageable())
				: templateRepository.findPageByTag(scope, ownerUserId, targetProjectId, tag, page.cursorId(), page.fetchPageable()),
			page.size(),
			NoteTemplate::getId
		);
	}

	@Transactional(readOnly = true)
	public NoteTemplate get(final Long userId, final Long templateId) {
		final NoteTemplate template = findTemplate(templateId);
		requireVisible(userId, template);
		return template;
	}

	/** 템플릿 생성. sourceNoteId를 주면 본인 노트 본문을 복사해 저장하며 원본 노트는 바뀌지 않는다(PERSONAL만 가능). */
	@Transactional
	public NoteTemplate create(final Long userId, final NoteTemplateScope scope, final Long projectId,
		final NoteTemplateKind kind, final String name, final String content, final Long sourceNoteId) {
		final String normalizedName = normalizeName(name);
		final NoteTemplateKind resolvedKind = kind == null ? NoteTemplateKind.CUSTOM : kind;
		return switch (scope) {
			case PERSONAL -> {
				requireNoProject(projectId);
				final String body = sourceNoteId == null ? content : copySourceNote(userId, sourceNoteId, content);
				yield templateRepository.save(NoteTemplate.personal(userId, resolvedKind, normalizedName, body));
			}
			case PROJECT -> {
				requireProject(projectId);
				requireNoSource(sourceNoteId);
				projectAccessPolicy.getManagedProject(userId, projectId);
				yield templateRepository.save(
					NoteTemplate.project(projectId, userId, resolvedKind, normalizedName, content));
			}
			case SYSTEM -> throw new CustomException(ErrorCode.NOTE_TEMPLATE_FORBIDDEN);
		};
	}

	/** 같은 requestId 재전송에는 최초 등록 결과를 돌려준다. 같은 requestId에 다른 입력이면 409. */
	@Transactional
	public NoteTemplateResult createIdempotent(final Long userId, final UUID requestId, final NoteTemplateScope scope,
		final Long projectId, final NoteTemplateKind kind, final String name, final String content,
		final Long sourceNoteId) {
		final String hash = RequestFingerprint.of(scope, projectId, kind, name, content, sourceNoteId);
		return idempotentRequests.execute(userId, NOTE_TEMPLATE_CREATE, requestId, hash, NoteTemplateResult.class,
			() -> {
				if (scope == NoteTemplateScope.PROJECT && projectId != null) {
					projectAccessPolicy.getManagedProject(userId, projectId);
				}
			}, () -> NoteTemplateResult.from(create(userId, scope, projectId, kind, name, content, sourceNoteId)));
	}

	@Transactional
	public NoteResult createNoteFromTemplateIdempotent(final Long userId, final UUID requestId, final Long templateId,
		final Long folderId, final String title, final NoteTemplateWorklogFields worklogFields,
		final String contentOverride) {
		final String hash = RequestFingerprint.of(templateId, folderId, title, worklogFields, contentOverride);
		return idempotentRequests.execute(userId, NOTE_FROM_TEMPLATE_CREATE, requestId, hash, NoteResult.class,
			() -> get(userId, templateId), () -> NoteResult.from(createNoteFromTemplate(userId, templateId, folderId, title, worklogFields,
				contentOverride)));
	}

	@Transactional
	public NoteTemplateResult createSystemIdempotent(final Long actorId, final UUID requestId,
		final NoteTemplateKind kind, final String name, final String content) {
		final String hash = RequestFingerprint.of(kind, name, content);
		return idempotentRequests.execute(actorId, SYSTEM_NOTE_TEMPLATE_CREATE, requestId, hash,
			NoteTemplateResult.class, IdempotentRequestExecutor.NO_REPLAY_GUARD,
			() -> NoteTemplateResult.from(createSystem(actorId, kind, name, content)));
	}

	@Transactional
	public NoteTemplate update(final Long userId, final Long templateId, final String name, final String content) {
		final NoteTemplate template = findTemplate(templateId);
		requireWritable(userId, template);
		template.update(normalizeOptionalName(name), content);
		return template;
	}

	@Transactional
	public void delete(final Long userId, final Long templateId) {
		final NoteTemplate template = findTemplate(templateId);
		requireWritable(userId, template);
		templateRepository.delete(template);
	}

	/** 자리표시자를 채운 결과를 돌려준다. 저장하지 않으므로 어떤 노트도 바뀌지 않는다. */
	@Transactional(readOnly = true)
	public String preview(final Long userId, final Long templateId, final String title) {
		return preview(userId, templateId, title, null);
	}

	@Transactional(readOnly = true)
	public String preview(final Long userId, final Long templateId, final String title,
		final NoteTemplateWorklogFields worklogFields) {
		final NoteTemplate template = get(userId, templateId);
		final String shownTitle = title == null ? template.getName() : title;
		return NoteTemplateRenderer.render(template.getContent(), placeholders(shownTitle, template, worklogFields));
	}

	/** 템플릿으로 새 노트를 만든다. 노트는 템플릿의 복사본이므로 이후 템플릿을 고쳐도 이 노트는 그대로다. */
	@Transactional
	public Note createNoteFromTemplate(final Long userId, final Long templateId, final Long folderId,
		final String title) {
		return createNoteFromTemplate(userId, templateId, folderId, title, null);
	}

	@Transactional
	public Note createNoteFromTemplate(final Long userId, final Long templateId, final Long folderId,
		final String title, final NoteTemplateWorklogFields worklogFields) {
		return createNoteFromTemplate(userId, templateId, folderId, title, worklogFields, null);
	}

	@Transactional
	public Note createNoteFromTemplate(final Long userId, final Long templateId, final Long folderId,
		final String title, final NoteTemplateWorklogFields worklogFields, final String contentOverride) {
		final NoteTemplate template = get(userId, templateId);
		final String noteTitle = title == null ? template.getName() : title;
		final String rendered = NoteTemplateRenderer.render(template.getContent(), placeholders(noteTitle, template, worklogFields));
		final String noteContent = contentOverride == null ? rendered : contentOverride;
		final boolean worklog = template.hasTag(NoteTag.WORKLOG);
		final Long targetFolder = worklog ? noteService.ensureWorklogFolder(userId) : folderId;
		return noteService.createNote(userId, targetFolder, noteTitle, noteContent, template.getTags());
	}

	@Transactional
	public NoteTemplate createSystem(final Long actorId, final NoteTemplateKind kind, final String name,
		final String content) {
		return templateRepository.save(NoteTemplate.system(kind, normalizeName(name), content, actorId));
	}

	@Transactional
	public NoteTemplate updateSystem(final Long templateId, final String name, final String content) {
		final NoteTemplate template = findSystemTemplate(templateId);
		template.update(normalizeOptionalName(name), content);
		return template;
	}

	@Transactional
	public void deleteSystem(final Long templateId) {
		templateRepository.delete(findSystemTemplate(templateId));
	}

	private NoteTemplate findTemplate(final Long templateId) {
		return templateRepository.findById(templateId)
			.orElseThrow(() -> new CustomException(ErrorCode.NOTE_TEMPLATE_NOT_FOUND));
	}

	private NoteTemplate findSystemTemplate(final Long templateId) {
		return templateRepository.findByIdAndScope(templateId, NoteTemplateScope.SYSTEM)
			.orElseThrow(() -> new CustomException(ErrorCode.NOTE_TEMPLATE_NOT_FOUND));
	}

	/** 볼 수 없는 템플릿은 존재를 드러내지 않도록 404로 응답한다. */
	private void requireVisible(final Long userId, final NoteTemplate template) {
		switch (template.getScope()) {
			case PERSONAL -> {
				if (!template.isOwnedBy(userId)) {
					throw new CustomException(ErrorCode.NOTE_TEMPLATE_NOT_FOUND);
				}
			}
			case PROJECT -> {
				try {
					projectAccessPolicy.getVisibleProject(userId, template.getProjectId());
				} catch (final CustomException e) {
					throw new CustomException(ErrorCode.NOTE_TEMPLATE_NOT_FOUND, e);
				}
			}
			case SYSTEM -> {
				// 시스템 기본 템플릿은 모든 사용자가 읽을 수 있다.
			}
		}
	}

	/** 쓰기 권한: 개인은 소유자, 프로젝트는 볼 수 있는 사용자 중 PM, 시스템은 이 경로에서 항상 거부(관리자 API 사용). */
	private void requireWritable(final Long userId, final NoteTemplate template) {
		switch (template.getScope()) {
			case PERSONAL -> requireVisible(userId, template);
			case PROJECT -> {
				requireVisible(userId, template);
				projectAccessPolicy.getManagedProject(userId, template.getProjectId());
			}
			case SYSTEM -> throw new CustomException(ErrorCode.NOTE_TEMPLATE_FORBIDDEN);
		}
	}

	private String copySourceNote(final Long userId, final Long sourceNoteId, final String content) {
		if (content != null) {
			throw new CustomException(ErrorCode.NOTE_TEMPLATE_SCOPE_INVALID);
		}
		final Note source = noteRepository.findByIdAndUserId(sourceNoteId, userId)
			.orElseThrow(() -> new CustomException(ErrorCode.NOTE_NOT_FOUND));
		return source.getContent();
	}

	private Map<String, String> placeholders(final String title, final NoteTemplate template,
		final NoteTemplateWorklogFields worklogFields) {
		final Map<String, String> values = new HashMap<>();
		values.put("date", LocalDate.now(clock.withZone(BUSINESS_ZONE)).toString());
		values.put("title", title);
		if (template.getKind() == NoteTemplateKind.WORKLOG) {
			if (worklogFields == null || worklogFields.progress() == null || worklogFields.durationMinutes() == null
				|| worklogFields.completed() == null) {
				throw new CustomException(ErrorCode.NOTE_TEMPLATE_WORKLOG_FIELDS_REQUIRED);
			}
			values.put("linkedTask", worklogFields.linkedTask() == null ? "" : worklogFields.linkedTask());
			values.put("progress", worklogFields.progress() + "%");
			values.put("duration", worklogFields.durationMinutes() + "분");
			values.put("completion", worklogFields.completed() ? "완료" : "진행 중");
		}
		return values;
	}

	private static void requireNoProject(final Long projectId) {
		if (projectId != null) {
			throw new CustomException(ErrorCode.NOTE_TEMPLATE_SCOPE_INVALID);
		}
	}

	private static void requireProject(final Long projectId) {
		if (projectId == null) {
			throw new CustomException(ErrorCode.NOTE_TEMPLATE_SCOPE_INVALID);
		}
	}

	private static void requireNoSource(final Long sourceNoteId) {
		if (sourceNoteId != null) {
			throw new CustomException(ErrorCode.NOTE_TEMPLATE_SCOPE_INVALID);
		}
	}

	private static String normalizeName(final String name) {
		final String trimmed = name == null ? "" : name.trim();
		if (trimmed.isEmpty() || trimmed.length() > MAX_NAME_LENGTH) {
			throw new CustomException(ErrorCode.NOTE_TEMPLATE_NAME_REQUIRED);
		}
		return trimmed;
	}

	private static String normalizeOptionalName(final String name) {
		return name == null ? null : normalizeName(name);
	}
}
