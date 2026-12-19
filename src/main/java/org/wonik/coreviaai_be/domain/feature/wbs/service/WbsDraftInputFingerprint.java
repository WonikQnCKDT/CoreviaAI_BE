package org.wonik.coreviaai_be.domain.feature.wbs.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

import org.wonik.coreviaai_be.domain.feature.wbs.service.command.DraftNote;
import org.wonik.coreviaai_be.domain.feature.wbs.service.command.GenerateWbsDraftCommand;

/**
 * AI WBS 초안 입력의 지문(SHA-256 16진수 64자). 같은 입력이 다시 왔는지 판단할 때만 쓰며 입력 원문은 남기지 않는다.
 * <p>
 * 값마다 길이를 앞에 붙여 이어 붙인다. 그래서 ("ab", "c")와 ("a", "bc")가 같은 지문이 되지 않는다.
 * null은 "-"로, 제약조건은 개수를 먼저 적어 목록 경계를 구분한다. 제약조건 순서가 바뀌면 다른 입력으로 본다.
 */
public final class WbsDraftInputFingerprint {

	private static final String ALGORITHM = "SHA-256";

	private WbsDraftInputFingerprint() {
	}

	public static String of(final GenerateWbsDraftCommand command) {
		return of(command, List.of());
	}

	/** 노트 ID·제목·본문(잘린 뒤 값)을 지문에 넣어, 노트 내용이 바뀌면 다른 입력으로 본다. */
	public static String of(final GenerateWbsDraftCommand command, final List<DraftNote> notes) {
		final StringBuilder material = new StringBuilder();
		appendValue(material, command.projectPurpose());
		appendValue(material, command.requirementsText());
		final List<String> constraints = command.constraints() == null ? List.of() : command.constraints();
		material.append(constraints.size()).append(';');
		for (final String constraint : constraints) {
			appendValue(material, constraint);
		}
		appendValue(material, command.userInstruction());
		material.append(notes.size()).append(';');
		for (final DraftNote note : notes) {
			material.append(note.noteId()).append(';');
			appendValue(material, note.title());
			appendValue(material, note.content());
		}
		return digest(material.toString());
	}

	private static void appendValue(final StringBuilder material, final String value) {
		if (value == null) {
			material.append("-;");
			return;
		}
		material.append(value.length()).append(':').append(value).append(';');
	}

	private static String digest(final String material) {
		try {
			final MessageDigest digest = MessageDigest.getInstance(ALGORITHM);
			return HexFormat.of().formatHex(digest.digest(material.getBytes(StandardCharsets.UTF_8)));
		} catch (final NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 알고리즘을 쓸 수 없습니다", e);
		}
	}
}
