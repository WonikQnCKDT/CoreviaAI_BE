package org.wonik.coreviaai_be.common.file;

import java.util.Set;
import java.util.UUID;

import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/** 검사를 마친 파일 복사 입력. 어긋나면 400 INVALID_FILE_COPY_REQUEST. */
public record FileCopyCommand(UUID requestId, FileSpace space, Long sourceProjectId, Long sourceFileId, Long folderId) {

	/**
	 * @param allowedSpaces 이 대상이 받는 원본 공간. 내 파일로 복사는 PROJECT만 받는다(내 파일끼리는 복사하지 않음)
	 */
	public static FileCopyCommand from(final FileCopyRequest request, final Set<FileSpace> allowedSpaces) {
		if (request == null || request.requestId() == null || request.source() == null) {
			throw invalid();
		}
		final FileCopyRequest.Source source = request.source();
		final FileSpace space = parseSpace(source.space());
		if (!allowedSpaces.contains(space) || !positive(source.fileId()) || !optionalPositive(request.folderId())) {
			throw invalid();
		}
		// 프로젝트 원본은 projectId가 있어야 하고, 개인 원본은 projectId를 보내면 안 된다.
		final boolean validProjectId = space == FileSpace.PROJECT
			? positive(source.projectId())
			: source.projectId() == null;
		if (!validProjectId) {
			throw invalid();
		}
		return new FileCopyCommand(request.requestId(), space, source.projectId(), source.fileId(), request.folderId());
	}

	private static FileSpace parseSpace(final String raw) {
		if (raw == null) {
			throw invalid();
		}
		for (final FileSpace space : FileSpace.values()) {
			if (space.name().equals(raw)) {
				return space;
			}
		}
		throw invalid();
	}

	private static boolean positive(final Long id) {
		return id != null && id > 0;
	}

	private static boolean optionalPositive(final Long id) {
		return id == null || id > 0;
	}

	private static CustomException invalid() {
		return new CustomException(ErrorCode.INVALID_FILE_COPY_REQUEST);
	}
}
