package org.wonik.coreviaai_be.domain.management.risk.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * 엔진 패키지가 Spring, JPA, 시계(Clock)에 의존하지 않는지 소스 import로 검사한다.
 * 새 라이브러리 없이 소스 파일을 직접 읽는다.
 */
class EngineBoundaryPurityTest {

    private static final Path ENGINE_SOURCE =
            Path.of("src/main/java/org/wonik/coreviaai_be/domain/management/risk/engine");

    private static final List<String> FORBIDDEN = List.of(
            "import org.springframework",
            "import jakarta.persistence",
            "import java.time.Clock",
            "import org.wonik.coreviaai_be.domain.management.risk.entity",
            "import org.wonik.coreviaai_be.domain.management.risk.repository",
            "import org.wonik.coreviaai_be.domain.management.risk.service",
            "import org.wonik.coreviaai_be.domain.feature.wbs.repository");

    @Test
    void 엔진_소스는_금지된_의존을_import하지_않는다() throws IOException {
        List<String> violations;
        try (Stream<Path> files = Files.walk(ENGINE_SOURCE)) {
            violations = files
                    .filter(p -> p.toString().endsWith(".java"))
                    .flatMap(p -> readLines(p).stream()
                            .filter(line -> FORBIDDEN.stream().anyMatch(line::startsWith))
                            .map(line -> p + " : " + line))
                    .toList();
        }
        assertThat(violations).isEmpty();
    }

    private static List<String> readLines(final Path path) {
        try {
            return Files.readAllLines(path);
        } catch (IOException e) {
            throw new IllegalStateException("엔진 소스를 읽을 수 없습니다: " + path, e);
        }
    }
}
