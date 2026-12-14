package org.wonik.aiserver.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModelFileVerifierTest {

	/** "abc"의 SHA-256(표준 시험 값) */
	private static final String ABC_SHA256 = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

	@TempDir
	Path dir;

	@Test
	@DisplayName("파일 내용으로 SHA-256 지문을 계산한다")
	void computesSha256() throws IOException {
		final Path file = write("model.onnx", "abc");

		assertThat(ModelFileVerifier.sha256(file)).isEqualTo(ABC_SHA256);
	}

	@Test
	@DisplayName("지문이 같으면 통과한다(대소문자·앞뒤 공백 무관)")
	void passesWhenSha256Matches() throws IOException {
		final Path file = write("model.onnx", "abc");

		assertThatCode(() -> ModelFileVerifier.verifyRequired(file, ABC_SHA256.toUpperCase() + " "))
			.doesNotThrowAnyException();
	}

	@Test
	@DisplayName("지문이 다르거나, 설정되지 않았거나, 파일이 없으면 거부한다")
	void rejectsMismatchBlankOrMissing() throws IOException {
		final Path file = write("model.onnx", "abc");

		assertThatThrownBy(() -> ModelFileVerifier.verifyRequired(file, "00"))
			.isInstanceOf(IllegalStateException.class).hasMessageContaining("다릅니다");
		assertThatThrownBy(() -> ModelFileVerifier.verifyRequired(file, " "))
			.isInstanceOf(IllegalStateException.class).hasMessageContaining("설정되지");
		assertThatThrownBy(() -> ModelFileVerifier.verifyRequired(dir.resolve("none.onnx"), ABC_SHA256))
			.isInstanceOf(IllegalStateException.class).hasMessageContaining("없습니다");
	}

	@Test
	@DisplayName("없어도 되는 파일은 파일도 지문도 없으면 통과하고, 둘 중 하나만 있으면 거부한다")
	void optionalFileRules() throws IOException {
		final Path absent = dir.resolve("model.onnx_data");

		assertThatCode(() -> ModelFileVerifier.verifyOptional(absent, "")).doesNotThrowAnyException();
		assertThatThrownBy(() -> ModelFileVerifier.verifyOptional(absent, ABC_SHA256))
			.isInstanceOf(IllegalStateException.class).hasMessageContaining("없습니다");

		final Path present = write("model.onnx_data", "abc");
		assertThatThrownBy(() -> ModelFileVerifier.verifyOptional(present, null))
			.isInstanceOf(IllegalStateException.class).hasMessageContaining("설정되지");
		assertThatCode(() -> ModelFileVerifier.verifyOptional(present, ABC_SHA256)).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("오류 메시지에는 서버 폴더 경로 없이 파일 이름만 담는다")
	void messageHasFileNameOnly() throws IOException {
		final Path file = write("model.onnx", "abc");

		assertThatThrownBy(() -> ModelFileVerifier.verifyRequired(file, "00"))
			.hasMessageContaining("model.onnx")
			.hasMessageNotContaining(dir.toString());
	}

	private Path write(final String name, final String content) throws IOException {
		return Files.writeString(dir.resolve(name), content);
	}
}

