package org.wonik.coreviaai_be.domain.ai.assistant.service;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** 챗봇 요청 내용의 동일 여부를 확인하기 위한 해시 생성기. */
public final class ChatRequestHash {

    private ChatRequestHash() {
    }

    public static String of(
            final String question,
            final Long currentNoteId,
            final Long currentProjectId
    ) {
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("Empty question");
        }

        try {
            final MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            add(digest, question);

            add(digest, currentNoteId == null
                    ? null
                    : currentNoteId.toString());

            add(digest, currentProjectId == null
                    ? null
                    : currentProjectId.toString());

            return HexFormat.of().formatHex(digest.digest());

        } catch (final NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(
                    "Java runtime must support SHA-256",
                    impossible
            );
        }
    }

    private static void add(
            final MessageDigest digest,
            final String value
    ) {
        if (value == null) {
            digest.update(
                    ByteBuffer.allocate(Integer.BYTES)
                            .putInt(-1)
                            .array()
            );
            return;
        }

        final byte[] bytes =
                value.getBytes(StandardCharsets.UTF_8);

        digest.update(
                ByteBuffer.allocate(Integer.BYTES)
                        .putInt(bytes.length)
                        .array()
        );

        digest.update(bytes);
    }
}