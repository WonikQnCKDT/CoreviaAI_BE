package org.wonik.coreviaai_be.domain.personal.personalfile.service;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.common.file.CopySourceFile;
import org.wonik.coreviaai_be.common.file.PersonalFileSourceReader;
import org.wonik.coreviaai_be.domain.personal.personalfile.entity.UserFile;
import org.wonik.coreviaai_be.domain.personal.personalfile.repository.UserFileRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/** 내 파일 → 프로젝트 복사의 원본 읽기(SCRUM-207). 소유자 조건을 걸어 남의 파일은 없는 파일과 같은 404다. */
@Component
@RequiredArgsConstructor
public class OwnPersonalFileReader implements PersonalFileSourceReader {

	private final UserFileRepository fileRepository;

	@Override
	@Transactional(readOnly = true)
	public CopySourceFile readOwnFile(final Long ownerId, final Long fileId) {
		final UserFile file = fileRepository.findByIdAndOwnerUserIdAndDeletedAtIsNull(fileId, ownerId)
			.orElseThrow(() -> new CustomException(ErrorCode.PERSONAL_FILE_NOT_FOUND));
		return new CopySourceFile(file.getOriginalName(), file.getContentType(), file.getSizeBytes(), file.getFilePath());
	}
}
