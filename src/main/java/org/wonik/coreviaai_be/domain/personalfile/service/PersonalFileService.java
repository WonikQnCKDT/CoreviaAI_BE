package org.wonik.coreviaai_be.domain.personalfile.service;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.util.List;
import java.util.Set;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.wonik.coreviaai_be.domain.personalfile.dto.response.PersonalFileFolderResponse;
import org.wonik.coreviaai_be.domain.personalfile.dto.response.PersonalFileResponse;
import org.wonik.coreviaai_be.domain.personalfile.entity.UserFile;
import org.wonik.coreviaai_be.domain.personalfile.entity.UserFileFavorite;
import org.wonik.coreviaai_be.domain.personalfile.entity.UserFileFolder;
import org.wonik.coreviaai_be.domain.personalfile.repository.UserFileFavoriteRepository;
import org.wonik.coreviaai_be.domain.personalfile.repository.UserFileFolderRepository;
import org.wonik.coreviaai_be.domain.personalfile.repository.UserFileRepository;
import org.wonik.global.audit.AuditAction;
import org.wonik.global.audit.AuditActor;
import org.wonik.global.audit.AuditChanges;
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

/**
 * 개인 파일 업로드·목록·다운로드·삭제·폴더(SCRUM-206, Confluence 06-4).
 * <ul>
 *   <li>소유자는 로그인 주체(AuditActor.userId)에서만 정한다. 시스템 관리자를 포함한 모든 로그인 사용자가 본인 파일만 쓴다.</li>
 *   <li>모든 조회에 소유자 조건을 걸어, 남의 파일·폴더와 없는 파일·폴더를 같은 404로 답한다(존재 비노출).</li>
 *   <li>저장·크기 제한·파일명 규칙은 프로젝트 파일(ProjectFileService)과 같다. 사람당 전체 용량 제한은 두지 않는다.</li>
 * </ul>
 * 업로드·다운로드·삭제는 감사 로그를 남긴다(NFR-07). 파일명은 감사 로그에 남기지 않는다.
 */
@Service
@RequiredArgsConstructor
public class PersonalFileService {

	private final UserFileRepository fileRepository;
	private final UserFileFolderRepository folderRepository;
	private final UserFileFavoriteRepository favoriteRepository;
	private final FileStorage fileStorage;
	private final FileStorageProperties properties;
	private final AuditLogger auditLogger;
	private final Clock clock;

	@Transactional
	public PersonalFileResponse upload(final AuditActor actor, final MultipartFile file, final Long folderId) {
		final Long ownerId = actor.userId();
		if (file.isEmpty()) {
			throw new CustomException(ErrorCode.PERSONAL_FILE_EMPTY);
		}
		if (file.getSize() > properties.maxSizeBytes()) {
			throw new CustomException(ErrorCode.PERSONAL_FILE_TOO_LARGE);
		}
		if (folderId != null) {
			requireOwnFolder(folderId, ownerId);
		}
		final String storageKey;
		try (InputStream content = file.getInputStream()) {
			storageKey = fileStorage.save(content);
		} catch (final IOException e) {
			throw new CustomException(ErrorCode.FILE_STORAGE_ERROR, e);
		}
		final UserFile saved;
		try {
			saved = fileRepository.save(UserFile.of(
				ownerId,
				folderId,
				FileNameRules.displayName(file.getOriginalFilename()),
				FileNameRules.contentType(file.getContentType()),
				file.getSize(),
				storageKey
			));
		} catch (final RuntimeException e) {
			// 메타데이터 저장이 실패하면 방금 쓴 암호문도 지워 고아 파일을 남기지 않는다(프로젝트 파일과 같음).
			fileStorage.delete(storageKey);
			throw e;
		}
		auditLogger.record(actor, AuditAction.FILE_UPLOADED, AuditTargetType.PERSONAL_FILE, saved.getId(),
			AuditChanges.create().value("sizeBytes", saved.getSizeBytes()));
		return PersonalFileResponse.from(saved, false);
	}

	/**
	 * 검색·정렬·종류·즐겨찾기 조건 목록(SCRUM-207, 프로젝트 파일 목록과 같은 규칙). 커서는 소유자와 조건에 묶인다.
	 * 쪽 조회 1회 + 즐겨찾기 표시 조회 1회로 끝낸다(count 쿼리 없음).
	 */
	@Transactional(readOnly = true)
	public CursorPage<PersonalFileResponse> findPage(final Long ownerId, final FileListQuery query, final String cursor,
		final int size) {
		final String scope = "owner:" + ownerId;
		final Long cursorId = query.decodeCursor(scope, cursor);
		final Specification<UserFile> spec = UserFileRepository.ownedBy(ownerId)
			.and(FileListSpecification.of(query, UserFileFavorite.class, ownerId, cursorId));
		final CursorPage<UserFile> page = query.toPage(scope,
			fileRepository.findBy(spec, fluent -> fluent.sortBy(query.sort()).limit(size + 1).all()),
			size, UserFile::getId);
		final Set<Long> favoriteIds = page.items().isEmpty() ? Set.of()
			: Set.copyOf(favoriteRepository.findFileIds(ownerId, page.items().stream().map(UserFile::getId).toList()));
		return page.map(file -> PersonalFileResponse.from(file, favoriteIds.contains(file.getId())));
	}

	@Transactional
	public Download download(final AuditActor actor, final Long fileId) {
		final UserFile file = findOwnFile(fileId, actor.userId());
		final InputStream content = fileStorage.open(file.getFilePath());
		auditLogger.record(actor, AuditAction.FILE_DOWNLOADED, AuditTargetType.PERSONAL_FILE, fileId,
			AuditChanges.create().value("sizeBytes", file.getSizeBytes()));
		return new Download(file.getOriginalName(), file.getContentType(), file.getSizeBytes(), content);
	}

	@Transactional
	public void delete(final AuditActor actor, final Long fileId) {
		final UserFile file = findOwnFile(fileId, actor.userId());
		// 소프트 삭제: 행은 남기고 deleted_at만 채운다. 저장 파일은 보관 정책이 정해질 때까지 지우지 않는다.
		file.softDelete(clock.instant());
		auditLogger.record(actor, AuditAction.FILE_DELETED, AuditTargetType.PERSONAL_FILE, fileId,
			AuditChanges.create().value("sizeBytes", file.getSizeBytes()));
	}

	@Transactional(readOnly = true)
	public List<PersonalFileFolderResponse> findFolders(final Long ownerId) {
		return folderRepository.findAllByOwnerUserIdOrderByIdAsc(ownerId).stream()
			.map(PersonalFileFolderResponse::from)
			.toList();
	}

	@Transactional
	public PersonalFileFolderResponse createFolder(final Long ownerId, final String rawName, final Long parentId) {
		final String name = FileNameRules.folderName(rawName);
		if (parentId != null) {
			requireOwnFolder(parentId, ownerId);
		}
		return PersonalFileFolderResponse.from(folderRepository.save(UserFileFolder.of(ownerId, parentId, name)));
	}

	@Transactional
	public PersonalFileResponse move(final Long ownerId, final Long fileId, final Long folderId) {
		final UserFile file = findOwnFile(fileId, ownerId);
		if (folderId != null) {
			requireOwnFolder(folderId, ownerId);
		}
		file.moveTo(folderId);
		return PersonalFileResponse.from(file, favoriteRepository.existsByUserIdAndFileId(ownerId, fileId));
	}

	/** 폴더 이름 바꾸기(SCRUM-207). 남의·없는 폴더 404, 이름 규칙 위반 400. 감사 로그 없음. */
	@Transactional
	public PersonalFileFolderResponse renameFolder(final Long ownerId, final Long folderId, final String rawName) {
		final UserFileFolder folder = requireOwnFolder(folderId, ownerId);
		folder.rename(FileNameRules.folderName(rawName));
		return PersonalFileFolderResponse.from(folder);
	}

	/**
	 * 폴더 삭제(SCRUM-207, 프로젝트 폴더와 같은 순서). 안의 파일(소프트 삭제 포함)은 폴더 없음으로, 하위 폴더는 상위로 옮긴다.
	 * 감사 로그 FILE_FOLDER_DELETED에는 옮긴 파일 수만 남기고 폴더 이름은 남기지 않는다.
	 */
	@Transactional
	public void deleteFolder(final AuditActor actor, final Long folderId) {
		final UserFileFolder folder = requireOwnFolder(folderId, actor.userId());
		final Long parentId = folder.getParentId();
		final int movedFileCount = fileRepository.clearFolder(folderId, clock.instant());
		folderRepository.reparentChildren(folderId, parentId);
		folderRepository.deleteRow(folderId);
		auditLogger.record(actor, AuditAction.FILE_FOLDER_DELETED, AuditTargetType.PERSONAL_FILE_FOLDER, folderId,
			AuditChanges.create().value("movedFileCount", movedFileCount));
	}

	/** 즐겨찾기 켜기(SCRUM-207). 본인 파일만, 멱등. 남의·없는·삭제된 파일은 404. 감사 로그 없음. */
	@Transactional
	public void addFavorite(final Long ownerId, final Long fileId) {
		findOwnFile(fileId, ownerId);
		favoriteRepository.insertIfAbsent(ownerId, fileId, clock.instant());
	}

	/** 즐겨찾기 끄기. 없던 즐겨찾기여도 성공한다(멱등). */
	@Transactional
	public void removeFavorite(final Long ownerId, final Long fileId) {
		findOwnFile(fileId, ownerId);
		favoriteRepository.deleteByUserIdAndFileId(ownerId, fileId);
	}

	private UserFile findOwnFile(final Long fileId, final Long ownerId) {
		return fileRepository.findByIdAndOwnerUserIdAndDeletedAtIsNull(fileId, ownerId)
			.orElseThrow(() -> new CustomException(ErrorCode.PERSONAL_FILE_NOT_FOUND));
	}

	/**
	 * 본인 폴더 행을 잠그고 확인한다. 폴더 삭제와 그 폴더로 넣는 요청(올리기·옮기기·하위 폴더)을 순서대로 처리해
	 * 삭제와 겹친 요청은 삭제 뒤 404가 된다.
	 */
	private UserFileFolder requireOwnFolder(final Long folderId, final Long ownerId) {
		return folderRepository.findForUpdate(folderId, ownerId)
			.orElseThrow(() -> new CustomException(ErrorCode.PERSONAL_FILE_FOLDER_NOT_FOUND));
	}

	/** 다운로드 결과. content는 호출자가 닫는다. */
	public record Download(String originalName, String contentType, long sizeBytes, InputStream content) {
	}
}
