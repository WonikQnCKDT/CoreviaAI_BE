package org.wonik.coreviaai_be.domain.management.risk.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.management.risk.engine.graph.TopologicalSorter;
import org.wonik.coreviaai_be.domain.management.risk.engine.graph.TopologicalSorter.Edge;

class TopologicalSorterTest {

    @Test
    void 선행_노드가_먼저_나온다() {
        List<Long> order = TopologicalSorter.sort(List.of(1L, 2L, 3L),
                List.of(new Edge(3L, 1L), new Edge(1L, 2L)));
        assertThat(order).containsExactly(3L, 1L, 2L);
    }

    @Test
    void 순환이_있으면_실패한다() {
        assertThatThrownBy(() -> TopologicalSorter.sort(List.of(1L, 2L),
                List.of(new Edge(1L, 2L), new Edge(2L, 1L))))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 같은_입력이면_같은_순서를_낸다() {
        List<Long> first = TopologicalSorter.sort(List.of(5L, 4L, 3L), List.of());
        assertThat(first).containsExactly(3L, 4L, 5L);
    }
}
