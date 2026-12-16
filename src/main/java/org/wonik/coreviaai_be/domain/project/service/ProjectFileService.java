package org.wonik.coreviaai_be.domain.project.service;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;

import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.wonik.coreviaai_be.domain.project.dto.request.CreateFileFolderRequest;
import org.wonik.coreviaai_be.domain.project.entity.FileFolder;
import org.wonik.coreviaai_be.domain.project.entity.ProjectFile;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionGate;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.project.repository.FileFolderRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFileRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectMemberRepository;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.common.pagination.CursorPageRequest;
import org.wonik.global.storage.FileStorage;
import org.wonik.global.storage.FileStorageProperties;

import lombok.RequiredArgsConstructor;
import org.wonik.global.idempotency.IdempotentRequestExecutor;
import org.wonik.global.idempotency.RequestFingerprint;
import org.wonik.coreviaai_be.domain.project.service.result.ProjectFileResult;
import org.wonik.coreviaai_be.domain.project.service.result.FileFolderResult;
import java.util.UUID;
import java.util.HexFormat;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.DigestInputStream;
import java.io.OutputStream;

/**
 * 프로젝트 파일 업로드·목록·다운로드·삭제(FR-DOC-09). 접근 규칙은 다음과 같다.
 * <ul>
 *   <li>올리기·받기·목록: 프로젝트 멤버(PM 포함). 기능 모듈 FILE이 꺼져 있으면 막는다.</li>
 *   <li>삭제: 올린 사람 또는 PM.</li>
 * </ul>
 * 저장 내용은 FileStorage가 암호화하며, 다운로드·삭제·업로드는 감사 로그를 남긴다(NFR-07). 삭제는 소프트 삭제다.
 */
@Service
@RequiredArgsConstructor
public class ProjectFileService {

	private static final String DEFAULT_CONTENT_TYPE = "application/octet-stream";
	private static final int NAME_MAX_LENGTH = 255;
	private static final int CONTENT_TYPE_MAX_LENGTH = 100;

	private final ProjectAccessPolicy accessPolicy;
	private final IdempotentRequestExecutor idempotentRequests;

	private static final String PROJECT_FILE_UPLOAD = "PROJECT_FILE_UPLOAD";
	private static final String PROJECT_FILE_FOLDER_CREATE = "PROJECT_FILE_FOLDER_CREATE";
	private final ProjectActionGate projectActionGate;
	private final ProjectMemberRepository memberRepository;
	private final ProjectFeatureAssignmentRepository featureRepository;
	private final ProjectFileRepository fileRepository;
	private final FileFolderRepository folderRepository;
	private final FileStorage fileStorage;
	private final FileStorageProperties properties;
	private final AuditLogger auditLogger;
	private final ProjectActivityRecorder activityRecorder;

	/**
	 * 같은 requestId 재전송에는 최초 업로드 결과를 돌려주고 파일을 다시 저장하지 않는다. 같은 requestId에 다른 내용이면 409.
	 * 지문에 파일 내용의 SHA-256을 넣는다.
	 */
	@Transactional
	public ProjectFileResult uploadIdempotent(final AuditActor actor, final UUID requestId, final Long projectId,
		final MultipartFile file) {
		// 권한·빈 파일·크기를 먼저 확인한다. 거부될 요청의 파일 전체를 지문 계산에 읽지 않기 위해서다.
		// 이 확인은 재생 요청에도 매번 실행되므로 재생 전 권한 확인을 겸한다.
		requireUploadable(actor, projectId, file);
		final String hash = RequestFingerprint.of(projectId, file.getOriginalFilename(), file.getContentType(),
			file.getSize(), contentDigest(file));
		return idempotentRequests.execute(actor.userId(), PROJECT_FILE_UPLOAD, requestId, hash,
			ProjectFileResult.class, IdempotentRequestExecutor.NO_REPLAY_GUARD, () -> upload(actor, projectId, file));
	}

	@Transactional
	public FileFolderResult createFolderIdempotent(final AuditActor actor, final UUID requestId, final Long projectId,
		final CreateFileFolderRequest request) {
		final String hash = RequestFingerprint.of(projectId, request.parentId(), request.name());
		return idempotentRequests.execute(actor.userId(), PROJECT_FILE_FOLDER_CREATE, requestId, hash,
			FileFolderResult.class, () -> requireFolderManager(actor, projectId),
			() -> createFolder(actor, projectId, request));
	}

	private String contentDigest(final MultipartFile file) {
		try (InputStream content = file.getInputStream()) {
			final MessageDigest digest = MessageDigest.getInstance("SHA-256");
			new DigestInputStream(content, digest).transferTo(OutputStream.nullOutputStream());
			return HexFormat.of().formatHex(digest.digest());
		} catch (final IOException e) {
			throw new CustomException(ErrorCode.FILE_STORAGE_ERROR, e);
		} catch (final NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 알고리즘을 사용할 수 없습니다.", e);
		}
	}

	private void requireFolderManager(final AuditActor actor, final Long projectId) {
		requireAccess(actor.userId(), projectId);
		projectActionGate.require(actor.userId(), projectId, ProjectAction.FILE_UPLOAD);
	}

	private void requireUploadable(final AuditActor actor, final Long projectId, final MultipartFile file) {
		requireFolderManager(actor, projectId);
		if (file.isEmpty()) {
			throw new CustomException(ErrorCode.PROJECT_FILE_EMPTY);
		}
		if (file.getSize() > properties.maxSizeBytes()) {
			throw new CustomException(ErrorCode.PROJECT_FILE_TOO_LARGE);
		}
	}

	@Transactional
	public ProjectFileResult upload(final AuditActor actor, final Long projectId, final MultipartFile file) {
		requireUploadable(actor, projectId, file);
		final String storageKey;
		try (InputStream content = file.getInputStream()) {
			storageKey = fileStorage.save(content);
		} catch (final IOException e) {
			throw new CustomException(ErrorCode.FILE_STORAGE_ERROR, e);
		}
		final ProjectFile saved;
		try {
			saved = fileRepository.save(ProjectFile.of(
				projectId,
				actor.userId(),
				displayName(file.getOriginalFilename()),
				contentType(file.getContentType()),
				file.getSize(),
				storageKey
			));
		} catch (final RuntimeException e) {
			// 메타데이터 저장이 실패하면 방금 쓴 암호문도 지워 고아 파일을 남기지 않는다.
			fileStorage.delete(storageKey);
			throw e;
		}
		auditLogger.record(actor, AuditAction.FILE_UPLOADED, AuditTargetType.PROJECT_FILE, saved.getId(),
			AuditChanges.create().value("projectId", projectId).value("sizeBytes", saved.getSizeBytes()));
		activityRecorder.record(projectId);
		return ProjectFileResult.from(saved);
	}

	@Transactional(readOnly = true)
	public CursorPage<ProjectFileResult> findPage(final Long viewerId, final Long projectId, final CursorPageRequest page) {
		requireAccess(viewerId, projectId);
		return CursorPage.of(
			fileRepository.findPageByProjectId(projectId, page.cursorId(), page.fetchPageable()),
			page.size(),
			ProjectFile::getId
		).map(ProjectFileResult::from);
	}

	@Transactional
	public Download download(final AuditActor actor, final Long projectId, final Long fileId) {
		requireAccess(actor.userId(), projectId);
		final ProjectFile file = findFile(projectId, fileId);
		final InputStream content = fileStorage.open(file.getFilePath());
		auditLogger.record(actor, AuditAction.FILE_DOWNLOADED, AuditTargetType.PROJECT_FILE, fileId,
			AuditChanges.create().value("projectId", projectId).value("sizeBytes", file.getSizeBytes()));
		return new Download(file.getOriginalName(), file.getContentType(), file.getSizeBytes(), content);
	}

	@Transactional
	public void delete(final AuditActor actor, final Long projectId, final Long fileId) {
		requireAccess(actor.userId(), projectId);
		projectActionGate.require(actor.userId(), projectId, ProjectAction.FILE_UPLOAD);
		final ProjectFile file = findFile(projectId, fileId);
		if (!file.getUploadedBy().equals(actor.userId()) && !accessPolicy.isPm(actor.userId(), projectId)) {
			throw new CustomException(ErrorCode.PROJECT_FILE_DELETE_FORBIDDEN);
		}
		// 소프트 삭제: 행은 남기고 deleted_at만 채운다. 저장 파일은 보관 정책이 정해질 때까지 지우지 않는다.
		file.softDelete(Instant.now());
		auditLogger.record(actor, AuditAction.FILE_DELETED, AuditTargetType.PROJECT_FILE, fileId,
			AuditChanges.create().value("projectId", projectId).value("sizeBytes", file.getSizeBytes()));
		activityRecorder.record(projectId);
	}

	@Transactional
	public FileFolderResult createFolder(final AuditActor actor, final Long projectId, final CreateFileFolderRequest request) {
		requireAccess(actor.userId(), projectId);
		projectActionGate.require(actor.userId(), projectId, ProjectAction.FILE_UPLOAD);
		final String name = folderName(request.name());
		final Long parentId = request.parentId();
		if (parentId != null) {
			folderRepository.findByIdAndProjectId(parentId, projectId)
				.orElseThrow(() -> new CustomException(ErrorCode.FILE_FOLDER_NOT_FOUND));
		}
		final FileFolder saved = folderRepository.save(FileFolder.of(projectId, parentId, name));
		activityRecorder.record(projectId);
		return FileFolderResult.from(saved);
	}

	@Transactional(readOnly = true)
	public java.util.List<FileFolderResult> findFolders(final Long viewerId, final Long projectId) {
		requireAccess(viewerId, projectId);
		return folderRepository.findAllByProjectIdOrderByIdAsc(projectId).stream().map(FileFolderResult::from).toList();
	}

	@Transactional
	public ProjectFileResult move(final AuditActor actor, final Long projectId, final Long fileId, final Long folderId) {
		requireAccess(actor.userId(), projectId);
		projectActionGate.require(actor.userId(), projectId, ProjectAction.FILE_UPLOAD);
		final ProjectFile file = findFile(projectId, fileId);
		if (folderId != null) {
			folderRepository.findByIdAndProjectId(folderId, projectId)
				.orElseThrow(() -> new CustomException(ErrorCode.FILE_FOLDER_NOT_FOUND));
		}
		file.moveTo(folderId);
		activityRecorder.record(projectId);
		return ProjectFileResult.from(file);
	}

	private static String folderName(final String raw) {
		final String name = raw == null ? "" : raw.strip();
		if (name.isEmpty() || name.length() > 100 || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) {
			throw new CustomException(ErrorCode.INVALID_FILE_FOLDER);
		}
		return name;
	}

	private void requireAccess(final Long userId, final Long projectId) {
		accessPolicy.getVisibleProject(userId, projectId);
		if (!memberRepository.existsByProjectIdAndUserId(projectId, userId)) {
			throw new CustomException(ErrorCode.PROJECT_FILE_FORBIDDEN);
		}
		if (!featureRepository.existsByProjectIdAndFeature(projectId, ProjectFeature.FILE)) {
			throw new CustomException(ErrorCode.FEATURE_DISABLED);
		}
	}

	private ProjectFile findFile(final Long projectId, final Long fileId) {
		return fileRepository.findByIdAndProjectIdAndDeletedAtIsNull(fileId, projectId)
			.orElseThrow(() -> new CustomException(ErrorCode.PROJECT_FILE_NOT_FOUND));
	}

	/** 경로 구분자와 제어 문자를 걷어낸 표시용 파일명. 저장 경로에는 쓰지 않는다. */
	static String displayName(final String raw) {
		final String source = raw == null ? "" : raw;
		final String base = source.substring(Math.max(source.lastIndexOf('/'), source.lastIndexOf('\\')) + 1);
		final String cleaned = base.replaceAll("\\p{Cntrl}", "").strip();
		if (cleaned.isEmpty()) {
			return "file";
		}
		return cleaned.length() > NAME_MAX_LENGTH ? cleaned.substring(0, NAME_MAX_LENGTH) : cleaned;
	}

	/** 형식이 잘못됐거나 너무 긴 Content-Type은 기본값(application/octet-stream)으로 바꾼다. */
	static String contentType(final String raw) {
		if (raw == null || raw.isBlank()) {
			return DEFAULT_CONTENT_TYPE;
		}
		try {
			final MediaType parsed = MediaType.parseMediaType(raw);
			final String type = parsed.getType() + "/" + parsed.getSubtype();
			return type.length() > CONTENT_TYPE_MAX_LENGTH ? DEFAULT_CONTENT_TYPE : type;
		} catch (final InvalidMediaTypeException e) {
			return DEFAULT_CONTENT_TYPE;
		}
	}

	/** 다운로드 결과. content는 호출자가 닫는다. */
	public record Download(String originalName, String contentType, long sizeBytes, InputStream content) {
	}
}
