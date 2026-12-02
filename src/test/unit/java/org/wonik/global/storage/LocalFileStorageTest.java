package org.wonik.global.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class LocalFileStorageTest {

	@TempDir
	Path tempDir;

	private LocalFileStorage storage() {
		return new LocalFileStorage(tempDir.resolve("files"));
	}

	private static InputStream bytes(final String text) {
		return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
	}

	private static String read(final InputStream in) throws IOException {
		try (in) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	@Test
	void savedContentCanBeReadBackThroughTheReturnedKey() throws IOException {
		var storage = storage();

		String key = storage.save(bytes("회의록 본문"));

		assertThat(UUID.fromString(key)).isNotNull();
		assertThat(read(storage.open(key))).isEqualTo("회의록 본문");
	}

	@Test
	void emptyContentIsStoredAsZeroBytes() throws IOException {
		var storage = storage();

		String key = storage.save(bytes(""));

		assertThat(read(storage.open(key))).isEmpty();
	}

	@Test
	void storedFilesLiveDirectlyUnderConfiguredRootWithServerGeneratedNames() throws IOException {
		var storage = storage();

		String key = storage.save(bytes("x"));

		try (var files = Files.list(tempDir.resolve("files"))) {
			List<String> names = files.map(p -> p.getFileName().toString()).toList();
			assertThat(names).containsExactly(key);
		}
	}

	@Test
	void openingAnUnknownKeyReportsFileNotFound() {
		assertThatThrownBy(() -> storage().open(UUID.randomUUID().toString()))
			.isInstanceOf(CustomException.class)
			.extracting(e -> ((CustomException) e).getErrorCode())
			.isEqualTo(ErrorCode.FILE_NOT_FOUND);
	}

	@Test
	void pathTraversalAndMalformedKeysAreRejectedAsNotFound() throws IOException {
		var storage = storage();
		Files.writeString(tempDir.resolve("secret.txt"), "outside root");

		for (String key : new String[] {"../secret.txt", "..\\secret.txt", "files/../../secret.txt", "", "not-a-uuid", null}) {
			assertThatThrownBy(() -> storage.open(key))
				.isInstanceOf(CustomException.class)
				.extracting(e -> ((CustomException) e).getErrorCode())
				.as("key=%s", key)
				.isEqualTo(ErrorCode.FILE_NOT_FOUND);
			assertThatThrownBy(() -> storage.delete(key))
				.isInstanceOf(CustomException.class)
				.as("delete key=%s", key);
		}
		assertThat(Files.readString(tempDir.resolve("secret.txt"))).isEqualTo("outside root");
	}

	@Test
	void deleteRemovesTheFileAndRepeatingItIsNotAnError() throws IOException {
		var storage = storage();
		String key = storage.save(bytes("to delete"));

		storage.delete(key);
		storage.delete(key);

		assertThatThrownBy(() -> storage.open(key))
			.isInstanceOf(CustomException.class)
			.extracting(e -> ((CustomException) e).getErrorCode())
			.isEqualTo(ErrorCode.FILE_NOT_FOUND);
	}
}
