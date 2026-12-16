package org.wonik.coreviaai_be.domain.feature.note.service;

import java.time.Clock;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.feature.meeting.repository.MeetingRepository;
import org.wonik.coreviaai_be.domain.knowledge.entity.KnowledgeHubRegistration;
import org.wonik.coreviaai_be.domain.knowledge.entity.type.KnowledgeRegistrationStatus;
import org.wonik.coreviaai_be.domain.knowledge.repository.KnowledgeHubRegistrationRepository;
import org.wonik.coreviaai_be.domain.feature.note.dto.request.SaveSelectionRequest;
import org.wonik.coreviaai_be.domain.feature.note.dto.response.SavedSelectionResponse;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.entity.NoteFolder;
import org.wonik.coreviaai_be.domain.feature.note.entity.NoteLink;
import org.wonik.coreviaai_be.domain.feature.note.entity.NoteVersion;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteLinkTargetType;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteOwnerType;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteShareType;
import org.wonik.coreviaai_be.domain.feature.note.policy.SelectionText;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteFolderRepository;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteLinkRepository;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteRepository;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteVersionRepository;
import org.wonik.coreviaai_be.domain.feature.note.repository.NoteShareRepository;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.feature.wbs.policy.WbsTaskAccessPolicy;
import org.wonik.coreviaai_be.domain.feature.wbs.repository.WbsTaskRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/**
 * 조회할 수 있는 화면의 선택 텍스트를 개인 노트에 저장한다(FR-PSN-07).
 * 지원 원본은 업무, 회의록, 지식 노트, 게시글이다. 게시글 테이블이 없으면 게시글은 거절한다.
 */
@Service
@RequiredArgsConstructor
public class SelectionNoteService {

	private static final String INBOX_NAME = "수신함";

	private final ProjectAccessPolicy accessPolicy;
	private final ProjectFeatureAssignmentRepository featureRepository;
	private final WbsTaskAccessPolicy taskAccessPolicy;
	private final WbsTaskRepository taskRepository;
	private final MeetingRepository meetingRepository;
	private final NoteRepository noteRepository;
	private final NoteVersionRepository noteVersionRepository;
	private final KnowledgeHubRegistrationRepository registrationRepository;
	private final NoteFolderRepository folderRepository;
	private final NoteLinkRepository linkRepository;
	private final NoteShareRepository shareRepository;
	private final JdbcTemplate jdbc;
	private final Clock clock;

	@Transactional
	public SavedSelectionResponse save(final Long userId, final SaveSelectionRequest request) {
		if (request.sourceType() == NoteLinkTargetType.KNOWLEDGE) {
			return saveKnowledge(userId, request);
		}
		if (Boolean.TRUE.equals(request.wholeDocument())) {
			throw new CustomException(ErrorCode.INVALID_SELECTION);
		}
		final String text = SelectionText.normalize(request.selectedText());
		final String path = requireVisible(userId, request);
		final NoteFolder folder = folder(userId, request.folderId());
		final Note note = noteRepository.save(Note.of(
			userId, folder.getId(), SelectionText.titleOf(text), "원본: " + path + "\n\n" + text));
		linkRepository.save(NoteLink.of(note.getId(), request.sourceType(), request.sourceId(), clock.instant()));
		return new SavedSelectionResponse(note.getId(), folder.getId());
	}

	private SavedSelectionResponse saveKnowledge(final Long userId, final SaveSelectionRequest request) {
		final KnowledgeSource source = knowledgeSource(userId, request);
		final String content = Boolean.TRUE.equals(request.wholeDocument())
			? SelectionText.document(source.content())
			: SelectionText.normalize(request.selectedText());
		final NoteFolder folder = folder(userId, request.folderId());
		final Note note = noteRepository.save(Note.of(userId, folder.getId(), SelectionText.titleOf(content), content));
		linkRepository.save(NoteLink.knowledgeSource(note.getId(), request.sourceId(), source.title(),
			source.versionId(), source.versionNo(), clock.instant()));
		return new SavedSelectionResponse(note.getId(), folder.getId());
	}

	private KnowledgeSource knowledgeSource(final Long userId, final SaveSelectionRequest request) {
		final Note source = noteRepository.findById(request.sourceId())
			.orElseThrow(() -> new CustomException(ErrorCode.NOTE_NOT_FOUND));
		if (source.getOwnerType() == NoteOwnerType.COMPANY) {
			requireReadableNote(userId, source.getId());
			final NoteVersion latest = noteVersionRepository.findTopByNoteIdOrderByVersionNoDesc(source.getId())
				.orElse(null);
			if (request.sourceVersionId() != null && (latest == null || !request.sourceVersionId().equals(latest.getId()))) {
				throw new CustomException(ErrorCode.NOTE_NOT_FOUND);
			}
			return latest == null ? new KnowledgeSource(source.getTitle(), source.getContent(), null, null)
				: KnowledgeSource.from(latest);
		}
		final KnowledgeHubRegistration registration = registrationRepository
			.findByNoteIdAndStatus(source.getId(), KnowledgeRegistrationStatus.APPROVED)
			.filter(item -> item.getApprovedVersionId() != null && item.getApprovedVersionId().equals(request.sourceVersionId()))
			.orElseThrow(() -> new CustomException(ErrorCode.NOTE_NOT_FOUND));
		return noteVersionRepository.findById(registration.getApprovedVersionId())
			.filter(item -> item.getNoteId().equals(source.getId()))
			.map(KnowledgeSource::from)
			.orElseThrow(() -> new CustomException(ErrorCode.NOTE_NOT_FOUND));
	}

	private record KnowledgeSource(String title, String content, Long versionId, Integer versionNo) {
		private static KnowledgeSource from(final NoteVersion version) {
			return new KnowledgeSource(version.getTitle(), version.getContent(), version.getId(), version.getVersionNo());
		}
	}

	private String requireVisible(final Long userId, final SaveSelectionRequest request) {
		final NoteLinkTargetType type = request.sourceType();
		if (type == NoteLinkTargetType.PERSONAL_EVENT || type == NoteLinkTargetType.MILESTONE) {
			throw new CustomException(ErrorCode.INVALID_SELECTION);
		}
		final Long projectId = request.projectId();
		if (type != NoteLinkTargetType.KNOWLEDGE && projectId == null) {
			throw new CustomException(ErrorCode.INVALID_SELECTION);
		}
		return switch (type) {
			case TASK -> {
				taskAccessPolicy.getReadableProject(userId, projectId, WbsTaskAccessPolicy.TASK_FEATURES);
				if (taskRepository.findByIdAndProjectId(request.sourceId(), projectId).isEmpty()) {
					throw new CustomException(ErrorCode.WBS_TASK_NOT_FOUND);
				}
				yield "/projects/" + projectId + "/tasks/" + request.sourceId();
			}
			case MEETING -> {
				accessPolicy.getVisibleProject(userId, projectId);
				if (meetingRepository.findByIdAndProjectId(request.sourceId(), projectId).isEmpty()) {
					throw new CustomException(ErrorCode.MEETING_NOT_FOUND);
				}
				yield "/projects/" + projectId + "/collab/meetings?meeting=" + request.sourceId();
			}
			case BOARD_POST -> {
				accessPolicy.getVisibleProject(userId, projectId);
				if (!featureRepository.existsByProjectIdAndFeature(projectId, ProjectFeature.BOARD)) {
					throw new CustomException(ErrorCode.FEATURE_DISABLED);
				}
				if (!boardPostVisible(projectId, request.sourceId())) {
					throw new CustomException(ErrorCode.BOARD_POST_NOT_FOUND);
				}
				yield "/projects/" + projectId + "/posts/" + request.sourceId();
			}
			case KNOWLEDGE -> {
				throw new CustomException(ErrorCode.INVALID_SELECTION);
			}
			default -> throw new CustomException(ErrorCode.INVALID_SELECTION);
		};
	}

	private boolean boardPostVisible(final Long projectId, final Long postId) {
		final Integer tables = jdbc.queryForObject(
			"select count(*) from information_schema.tables where upper(table_name) = 'BOARD_POSTS'",
			Integer.class);
		if (tables == null || tables == 0) {
			throw new CustomException(ErrorCode.BOARD_POST_NOT_FOUND);
		}
		final Integer rows = jdbc.queryForObject(
			"select count(*) from board_posts where id = ? and project_id = ? and deleted_at is null",
			Integer.class, postId, projectId);
		return rows != null && rows > 0;
	}

	private void requireReadableNote(final Long userId, final Long noteId) {
		final var note = noteRepository.findById(noteId).orElseThrow(() -> new CustomException(ErrorCode.NOTE_NOT_FOUND));
		if (note.getOwnerType() == NoteOwnerType.COMPANY || note.getUserId().equals(userId)) {
			return;
		}
		if (shareRepository.countReadableShares(noteId, userId, NoteShareType.USER, NoteShareType.PROJECT) == 0) {
			throw new CustomException(ErrorCode.NOTE_NOT_FOUND);
		}
	}

	private NoteFolder folder(final Long userId, final Long folderId) {
		if (folderId == null) {
			return folderRepository.findFirstByUserIdAndProjectIdIsNullAndDefaultFolderTrue(userId)
				.orElseGet(() -> folderRepository.save(NoteFolder.of(userId, null, INBOX_NAME, 0, true)));
		}
		return folderRepository.findByIdAndUserIdAndProjectIdIsNull(folderId, userId)
			.orElseThrow(() -> new CustomException(ErrorCode.NOTE_FOLDER_NOT_FOUND));
	}
}
