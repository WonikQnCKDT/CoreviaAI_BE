package org.wonik.coreviaai_be.domain.management.risk.engine.graph;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Kahn 알고리즘 위상 정렬. 선행 노드가 항상 먼저 나오도록 정렬하고, 순환이 있으면 실패한다.
 * 같은 단계에서는 ID 오름차순으로 골라 결과를 항상 같게 만든다.
 */
public final class TopologicalSorter {

    /** from이 to보다 먼저 처리되어야 함을 뜻한다. */
    public record Edge(long from, long to) {
    }

    private TopologicalSorter() {
    }

    public static List<Long> sort(final Collection<Long> nodes, final Collection<Edge> edges) {
        Map<Long, Integer> indegree = new HashMap<>();
        Map<Long, List<Long>> next = new HashMap<>();
        for (Long node : nodes) {
            indegree.put(node, 0);
            next.put(node, new ArrayList<>());
        }
        for (Edge edge : edges) {
            if (!indegree.containsKey(edge.from()) || !indegree.containsKey(edge.to())) {
                throw new IllegalArgumentException("노드 목록에 없는 관계가 있습니다: " + edge);
            }
            next.get(edge.from()).add(edge.to());
            indegree.merge(edge.to(), 1, Integer::sum);
        }

        TreeSet<Long> ready = new TreeSet<>();
        indegree.forEach((node, count) -> {
            if (count == 0) {
                ready.add(node);
            }
        });

        List<Long> order = new ArrayList<>(nodes.size());
        Deque<Long> queue = new ArrayDeque<>();
        while (!ready.isEmpty()) {
            Long node = ready.pollFirst();
            order.add(node);
            for (Long succ : next.get(node)) {
                if (indegree.merge(succ, -1, Integer::sum) == 0) {
                    ready.add(succ);
                }
            }
        }
        if (order.size() != nodes.size()) {
            throw new IllegalStateException("선후행 관계에 순환이 있어 계산할 수 없습니다.");
        }
        return order;
    }
}
