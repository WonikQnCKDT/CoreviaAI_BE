package org.wonik.coreviaai_be.common.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class FileCopyCommandTest {

	private static final UUID REQUEST_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
	private static final Set<FileSpace> ALL = EnumSet.allOf(FileSpace.class);

	@Test
	@DisplayName("프로젝트 원본은 projectId·fileId를, 개인 원본은 fileId만 받는다. folderId는 null이나 양수")
	void acceptsValidSources() {
		final FileCopyCommand project = FileCopyCommand.from(
			new FileCopyRequest(REQUEST_ID, new FileCopyRequest.Source("PROJECT", 3L, 7L), 1L), ALL);
		assertThat(project).isEqualTo(new FileCopyCommand(REQUEST_ID, FileSpace.PROJECT, 3L, 7L, 1L));

		final FileCopyCommand personal = FileCopyCommand.from(
			new FileCopyRequest(REQUEST_ID, new FileCopyRequest.Source("PERSONAL", null, 1L), null), ALL);
		assertThat(personal).isEqualTo(new FileCopyCommand(REQUEST_ID, FileSpace.PERSONAL, null, 1L, null));
	}

	@Test
	@DisplayName("필수 값이 비면 400 INVALID_FILE_COPY_REQUEST")
	void rejectsMissingValues() {
		assertInvalid(null, ALL);
		assertInvalid(new FileCopyRequest(null, new FileCopyRequest.Source("PROJECT", 1L, 1L), null), ALL);
		assertInvalid(new FileCopyRequest(REQUEST_ID, null, null), ALL);
		assertInvalid(source(null, 1L, 1L), ALL);
		assertInvalid(source("PROJECT", 1L, null), ALL);
		assertInvalid(source("PROJECT", null, 1L), ALL);
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "project", "Personal", "FILE", " PROJECT"})
	@DisplayName("공간 값은 PROJECT·PERSONAL만(대소문자 그대로)")
	void rejectsUnknownSpace(final String space) {
		assertInvalid(source(space, 1L, 1L), ALL);
	}

	@ParameterizedTest
	@ValueSource(longs = {0L, -1L})
	@DisplayName("ID는 양수여야 한다(0·음수 거부)")
	void rejectsNonPositiveIds(final long id) {
		assertInvalid(source("PROJECT", id, 1L), ALL);
		assertInvalid(source("PROJECT", 1L, id), ALL);
		assertInvalid(new FileCopyRequest(REQUEST_ID, new FileCopyRequest.Source("PROJECT", 1L, 1L), id), ALL);
	}

	@Test
	@DisplayName("개인 원본에 projectId를 보내거나, 받지 않는 공간이면 거부한다")
	void rejectsMismatchedSpace() {
		assertInvalid(source("PERSONAL", 1L, 1L), ALL);
		assertInvalid(source("PERSONAL", null, 1L), EnumSet.of(FileSpace.PROJECT));
	}

	private static FileCopyRequest source(final String space, final Long projectId, final Long fileId) {
		return new FileCopyRequest(REQUEST_ID, new FileCopyRequest.Source(space, projectId, fileId), null);
	}

	private static void assertInvalid(final FileCopyRequest request, final Set<FileSpace> allowed) {
		assertThatThrownBy(() -> FileCopyCommand.from(request, allowed))
			.isInstanceOfSatisfying(CustomException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_FILE_COPY_REQUEST));
	}
}
