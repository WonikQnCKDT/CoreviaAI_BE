package org.wonik.global.storage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.UUID;
import java.util.regex.Pattern;

import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * 서버 로컬 폴더에 저장하는 구현체. 파일 이름은 서버가 만든 UUID이므로 사용자 입력이 경로에 섞이지 않는다.
 * 키 형식이 맞지 않거나 루트 밖을 가리키면 존재하지 않는 파일과 같게 응답해 저장 구조를 노출하지 않는다.
 */
public class LocalFileStorage implements FileStorage {

	private static final Pattern KEY_PATTERN = Pattern.compile(
		"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

	private final Path root;

	public LocalFileStorage(final Path root) {
		this.root = root.toAbsolutePath().normalize();
	}

	@Override
	public String save(final InputStream content) {
		final String key = UUID.randomUUID().toString();
		final Path target = resolve(key);
		try {
			Files.createDirectories(root);
			Files.copy(content, target);
			return key;
		} catch (IOException e) {
			// 이미 있는 파일은 다른 저장분일 수 있으므로 지우지 않는다. 그 밖의 실패는 부분 기록을 남기지 않는다.
			if (!(e instanceof FileAlreadyExistsException)) {
				deleteQuietly(target);
			}
			throw new CustomException(ErrorCode.FILE_STORAGE_ERROR, e);
		}
	}

	@Override
	public InputStream open(final String storageKey) {
		try {
			return Files.newInputStream(resolve(storageKey));
		} catch (NoSuchFileException e) {
			throw new CustomException(ErrorCode.FILE_NOT_FOUND, e);
		} catch (IOException e) {
			throw new CustomException(ErrorCode.FILE_STORAGE_ERROR, e);
		}
	}

	@Override
	public void delete(final String storageKey) {
		try {
			Files.deleteIfExists(resolve(storageKey));
		} catch (IOException e) {
			throw new CustomException(ErrorCode.FILE_STORAGE_ERROR, e);
		}
	}

	private Path resolve(final String storageKey) {
		if (storageKey == null || !KEY_PATTERN.matcher(storageKey).matches()) {
			throw new CustomException(ErrorCode.FILE_NOT_FOUND);
		}
		final Path path = root.resolve(storageKey).normalize();
		if (!path.startsWith(root)) {
			throw new CustomException(ErrorCode.FILE_NOT_FOUND);
		}
		return path;
	}

	private static void deleteQuietly(final Path path) {
		try {
			Files.deleteIfExists(path);
		} catch (IOException ignored) {
			// 저장 실패 원인을 가리지 않도록 정리 실패는 무시한다. 남은 파일은 키를 몰라 참조되지 않는다.
		}
	}
}
