package org.wonik.coreviaai_be.domain.feature.note.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.Test;

class NoteContentCipherTest {

	private static final String KEY = Base64.getEncoder()
		.encodeToString("0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.US_ASCII));
	private static final String OTHER_KEY = Base64.getEncoder()
		.encodeToString("Z".repeat(32).getBytes(StandardCharsets.US_ASCII));
	private static final String PLAIN = "회의 메모 PLAINTEXT-MARKER 고객사 A 공정 조건";

	@Test
	void 암호화한_본문은_같은_키로_복호화하면_원문과_같다() {
		final NoteContentCipher cipher = new NoteContentCipher(KEY);
		assertThat(cipher.decrypt(cipher.encrypt(PLAIN))).isEqualTo(PLAIN);
	}

	@Test
	void 빈_문자열도_왕복하면_그대로_나온다() {
		final NoteContentCipher cipher = new NoteContentCipher(KEY);
		assertThat(cipher.decrypt(cipher.encrypt(""))).isEmpty();
	}

	@Test
	void 저장_값에는_평문이_없고_같은_본문도_매번_다른_암호문이_된다() {
		final NoteContentCipher cipher = new NoteContentCipher(KEY);
		final String first = cipher.encrypt(PLAIN);
		final String second = cipher.encrypt(PLAIN);

		assertThat(first).doesNotContain("PLAINTEXT-MARKER");
		assertThat(first).isNotEqualTo(second);
	}

	@Test
	void 다른_키로_복호화하면_실패하고_평문을_돌려주지_않는다() {
		final String stored = new NoteContentCipher(KEY).encrypt(PLAIN);
		assertThatThrownBy(() -> new NoteContentCipher(OTHER_KEY).decrypt(stored))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageNotContaining(PLAIN);
	}

	@Test
	void 저장_값이_한_바이트라도_바뀌면_복호화에_실패한다() {
		final NoteContentCipher cipher = new NoteContentCipher(KEY);
		final byte[] raw = Base64.getDecoder().decode(cipher.encrypt(PLAIN));
		raw[raw.length - 1] ^= 0x01;
		final String tampered = Base64.getEncoder().encodeToString(raw);

		assertThatThrownBy(() -> cipher.decrypt(tampered)).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void Base64가_아니거나_너무_짧은_저장_값은_형식_오류로_거부한다() {
		final NoteContentCipher cipher = new NoteContentCipher(KEY);

		assertThatThrownBy(() -> cipher.decrypt("평문 노트입니다!!")).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> cipher.decrypt(Base64.getEncoder().encodeToString(new byte[10])))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("형식");
	}

	@Test
	void 키가_없거나_빈_값이면_생성에_실패한다() {
		assertThatThrownBy(() -> new NoteContentCipher(null))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("app.note-encryption.key");
		assertThatThrownBy(() -> new NoteContentCipher("   ")).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void 키_길이가_32바이트가_아니거나_Base64가_아니면_생성에_실패한다() {
		final String shortKey = Base64.getEncoder().encodeToString(new byte[16]);
		assertThatThrownBy(() -> new NoteContentCipher(shortKey))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("32바이트");
		assertThatThrownBy(() -> new NoteContentCipher("!!not-base64!!"))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("Base64");
	}
}
