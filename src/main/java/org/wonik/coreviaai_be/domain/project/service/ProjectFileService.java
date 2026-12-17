package org.wonik.coreviaai_be.domain.project.service;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;

import java.util.EnumSet;
import java.util.Set;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.wonik.coreviaai_be.common.file.CopySourceFile;
import org.wonik.coreviaai_be.common.file.FileCopyCommand;
import org.wonik.coreviaai_be.common.file.FileCopyRequest;
import org.wonik.coreviaai_be.common.file.FileSpace;
import org.wonik.coreviaai_be.common.file.PersonalFileSourceReader;
import org.wonik.coreviaai_be.domain.project.dto.request.CreateFileFolderRequest;
import org.wonik.coreviaai_be.domain.project.entity.FileFavorite;
import org.wonik.coreviaai_be.domain.project.entity.FileFolder;
import org.wonik.coreviaai_be.domain.project.entity.ProjectFile;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectAction;
import org.wonik.coreviaai_be.domain.project.policy.ProjectActionGate;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.repository.FileFavoriteRepository;
import org.wonik.coreviaai_be.domain.project.repository.FileFolderRepository;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFileRepository;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditChanges;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditLogger;
import org.wonik.global.audit.AuditTargetType;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.pagination.CursorPage;
import org.wonik.global.storage.FileListQuery;
import org.wonik.global.storage.FileListSpecification;
import org.wonik.global.storage.FileNameRules;
import org.wonik.global.storage.FileStorage;
import org.wonik.global.storage.FileStorageProperties;

import lombok.RequiredArgsConstructor;
import org.wonik.global.idempotency.IdempotentRequestExecutor;
import org.wonik.global.idempotency.RequestFingerprint;
import org.wonik.coreviaai_be.domain.project.service.result.ProjectFileResult;
import org.wonik.coreviaai_be.domain.project.service.result.FileFolderResult;
import org.wonik.coreviaai_be.domain.project.service.result.ProjectFileItem;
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

	private final ProjectAccessPolicy accessPolicy;
	private final IdempotentRequestExecutor idempotentRequests;

	private static final String PROJECT_FILE_UPLOAD = "PROJECT_FILE_UPLOAD";
	private static final String PROJECT_FILE_FOLDER_CREATE = "PROJECT_FILE_FOLDER_CREATE";
	private static final String PROJECT_FILE_COPY = "PROJECT_FILE_COPY";
	private final ProjectActionGate projectActionGate;
	private final ProjectFileAccess fileAccess;
	private final PersonalFileSourceReader personalFileSource;
	private final ProjectFileRepository fileRepository;
	private final FileFolderRepository folderRepository;
	private final FileFavoriteRepository favoriteRepository;
	private final FileStorage fileStorage;
	private final FileStorageProperties properties;
	private final AuditLogger auditLogger;
	private final ProjectActivityRecorder activityRecorder;
	private final Clock clock;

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

	/**
	 * 검색·정렬·종류·즐겨찾기 조건 목록(SCRUM-207). 커서는 프로젝트와 조건에 묶여, 다른 조건의 커서는 400이다.
	 * 쪽 조회 1회 + 즐겨찾기 표시 조회 1회로 끝낸다(count 쿼리 없음).
	 */
	@Transactional(readOnly = true)
	public CursorPage<ProjectFileItem> findPage(final Long viewerId, final Long projectId, final FileListQuery query,
		final String cursor, final int size) {
		requireAccess(viewerId, projectId);
		final String scope = "project:" + projectId;
		final Long cursorId = query.decodeCursor(scope, cursor);
		final Specification<ProjectFile> spec = ProjectFileRepository.inProject(projectId)
			.and(FileListSpecification.of(query, FileFavorite.class, viewerId, cursorId));
		final CursorPage<ProjectFile> page = query.toPage(scope,
			fileRepository.findBy(spec, fluent -> fluent.sortBy(query.sort()).limit(size + 1).all()),
			size, ProjectFile::getId);
		final Set<Long> favoriteIds = page.items().isEmpty() ? Set.of()
			: Set.copyOf(favoriteRepository.findFileIds(viewerId, page.items().stream().map(ProjectFile::getId).toList()));
		return page.map(file -> new ProjectFileItem(ProjectFileResult.from(file), favoriteIds.contains(file.getId())));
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
		file.softDelete(clock.instant());
		auditLogger.record(actor, AuditAction.FILE_DELETED, AuditTargetType.PROJECT_FILE, fileId,
			AuditChanges.create().value("projectId", projectId).value("sizeBytes", file.getSizeBytes()));
		activityRecorder.record(projectId);
	}

	@Transactional
	public FileFolderResult createFolder(final AuditActor actor, final Long projectId, final CreateFileFolderRequest request) {
		requireAccess(actor.userId(), projectId);
		projectActionGate.require(actor.userId(), projectId, ProjectAction.FILE_UPLOAD);
		final String name = FileNameRules.folderName(request.name());
		final Long parentId = request.parentId();
		if (parentId != null) {
			lockFolder(projectId, parentId);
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
	public ProjectFileItem move(final AuditActor actor, final Long projectId, final Long fileId, final Long folderId) {
		requireAccess(actor.userId(), projectId);
		projectActionGate.require(actor.userId(), projectId, ProjectAction.FILE_UPLOAD);
		final ProjectFile file = findFile(projectId, fileId);
		if (folderId != null) {
			// 폴더 삭제와 같은 행을 잠가, 삭제와 겹친 옮기기는 삭제 뒤 404가 된다.
			lockFolder(projectId, folderId);
		}
		file.moveTo(folderId);
		activityRecorder.record(projectId);
		return new ProjectFileItem(ProjectFileResult.from(file),
			favoriteRepository.existsByUserIdAndFileId(actor.userId(), fileId));
	}

	/** 폴더 이름 바꾸기(SCRUM-207). 판정 순서: 접근 → FILE_UPLOAD → 폴더 → 이름 규칙. 감사 로그 없음. */
	@Transactional
	public FileFolderResult renameFolder(final AuditActor actor, final Long projectId, final Long folderId,
		final String rawName) {
		requireFolderManager(actor, projectId);
		final FileFolder folder = lockFolder(projectId, folderId);
		folder.rename(FileNameRules.folderName(rawName));
		activityRecorder.record(projectId);
		return FileFolderResult.from(folder);
	}

	/**
	 * 폴더 삭제(SCRUM-207). 폴더 행을 잠근 뒤 안의 파일(소프트 삭제 포함)은 폴더 없음으로, 하위 폴더는 지운 폴더의
	 * 상위로 옮기고 폴더 행을 지운다. 파일은 지우지 않는다. 감사 로그 FILE_FOLDER_DELETED.
	 */
	@Transactional
	public void deleteFolder(final AuditActor actor, final Long projectId, final Long folderId) {
		requireFolderManager(actor, projectId);
		final FileFolder folder = lockFolder(projectId, folderId);
		final String name = folder.getName();
		final Long parentId = folder.getParentId();
		final int movedFileCount = fileRepository.clearFolder(folderId, clock.instant());
		folderRepository.reparentChildren(folderId, parentId);
		folderRepository.deleteRow(folderId);
		auditLogger.record(actor, AuditAction.FILE_FOLDER_DELETED, AuditTargetType.FILE_FOLDER, folderId,
			AuditChanges.create().value("projectId", projectId).value("name", name)
				.value("movedFileCount", movedFileCount));
		activityRecorder.record(projectId);
	}

	/**
	 * 다른 프로젝트 파일·내 파일을 이 프로젝트로 복사(SCRUM-207). 판정 순서: 대상 접근 → FILE_UPLOAD → 본문(400)
	 * → 대상 폴더(404) → 원본(다운로드와 같은 판정 / 본인 개인 파일) → 크기(413). 이 확인은 재전송에도 매번 먼저 한다.
	 * 같은 requestId·같은 본문 재전송은 최초 응답을 돌려주고 파일을 다시 만들지 않는다. 다른 본문은 409.
	 */
	@Transactional
	public ProjectFileResult copyIdempotent(final AuditActor actor, final Long projectId, final FileCopyRequest request) {
		requireFolderManager(actor, projectId);
		final FileCopyCommand command = FileCopyCommand.from(request, EnumSet.allOf(FileSpace.class));
		// 여기서는 잠그지 않고 있는지만 본다. 잠금은 멱등 실행기가 사용자 행을 잠근 뒤(action 안)에 걸어
		// 폴더 만들기(사용자 → 폴더 순서)와 잠금 순서를 맞춘다.
		if (command.folderId() != null && !folderRepository.existsByIdAndProjectId(command.folderId(), projectId)) {
			throw new CustomException(ErrorCode.FILE_FOLDER_NOT_FOUND);
		}
		final CopySourceFile source = command.space() == FileSpace.PROJECT
			? fileAccess.readProjectFile(actor.userId(), command.sourceProjectId(), command.sourceFileId())
			: personalFileSource.readOwnFile(actor.userId(), command.sourceFileId());
		if (source.sizeBytes() > properties.maxSizeBytes()) {
			throw new CustomException(ErrorCode.PROJECT_FILE_TOO_LARGE);
		}
		final String hash = RequestFingerprint.of(projectId, command.space().name(), command.sourceProjectId(),
			command.sourceFileId(), command.folderId());
		return idempotentRequests.execute(actor.userId(), PROJECT_FILE_COPY, command.requestId(), hash,
			ProjectFileResult.class, IdempotentRequestExecutor.NO_REPLAY_GUARD,
			() -> copy(actor, projectId, command, source));
	}

	private ProjectFileResult copy(final AuditActor actor, final Long projectId, final FileCopyCommand command,
		final CopySourceFile source) {
		if (command.folderId() != null) {
			lockFolder(projectId, command.folderId());
		}
		final String storageKey = fileStorage.copy(source.storageKey());
		final ProjectFile saved;
		try {
			final ProjectFile file = ProjectFile.of(projectId, actor.userId(), source.originalName(),
				source.contentType(), source.sizeBytes(), storageKey);
			file.moveTo(command.folderId());
			saved = fileRepository.save(file);
		} catch (final RuntimeException e) {
			fileStorage.delete(storageKey);
			throw e;
		}
		auditLogger.record(actor, AuditAction.FILE_COPIED, AuditTargetType.PROJECT_FILE, saved.getId(),
			AuditChanges.create().value("projectId", projectId).value("sourceSpace", command.space().name())
				.value("sourceProjectId", command.sourceProjectId()).value("sourceFileId", command.sourceFileId())
				.value("folderId", command.folderId()));
		activityRecorder.record(projectId);
		return ProjectFileResult.from(saved);
	}

	private FileFolder lockFolder(final Long projectId, final Long folderId) {
		return folderRepository.findForUpdate(folderId, projectId)
			.orElseThrow(() -> new CustomException(ErrorCode.FILE_FOLDER_NOT_FOUND));
	}

	/**
	 * 즐겨찾기 켜기(SCRUM-207). 사람별·멱등이며, 파일을 볼 수 있는 멤버면 된다(FILE_UPLOAD 불필요). 감사 로그 없음.
	 */
	@Transactional
	public void addFavorite(final Long userId, final Long projectId, final Long fileId) {
		requireAccess(userId, projectId);
		findFile(projectId, fileId);
		favoriteRepository.insertIfAbsent(userId, fileId, clock.instant());
	}

	/** 즐겨찾기 끄기. 없던 즐겨찾기여도 성공한다(멱등). 파일 확인 규칙은 켜기와 같다. */
	@Transactional
	public void removeFavorite(final Long userId, final Long projectId, final Long fileId) {
		requireAccess(userId, projectId);
		findFile(projectId, fileId);
		favoriteRepository.deleteByUserIdAndFileId(userId, fileId);
	}

	private void requireAccess(final Long userId, final Long projectId) {
		fileAccess.requireAccess(userId, projectId);
	}

	private ProjectFile findFile(final Long projectId, final Long fileId) {
		return fileAccess.findFile(projectId, fileId);
	}

	/** 표시용 파일명. 규칙은 {@link FileNameRules#displayName}. */
	static String displayName(final String raw) {
		return FileNameRules.displayName(raw);
	}

	/** 저장할 Content-Type. 규칙은 {@link FileNameRules#contentType}. */
	static String contentType(final String raw) {
		return FileNameRules.contentType(raw);
	}

	/** 다운로드 결과. content는 호출자가 닫는다. */
	public record Download(String originalName, String contentType, long sizeBytes, InputStream content) {
	}
}
