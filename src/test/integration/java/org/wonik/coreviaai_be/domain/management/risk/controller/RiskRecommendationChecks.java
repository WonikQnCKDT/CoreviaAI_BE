package org.wonik.coreviaai_be.domain.management.risk.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/** Validate the grouping against the independent ranking, not a historical fixture size. */
final class RiskRecommendationChecks {
    private RiskRecommendationChecks() {}

    static void verify(JsonNode ranked) {
        Map<List<Long>, List<String>> expected = new LinkedHashMap<>();
        Map<String, JsonNode> byId = new LinkedHashMap<>();
        for (var row : ranked.get("recommendations").valueStream().toList()) {
            var candidate = row.get("assessment").get("candidate");
            String id = candidate.get("candidateId").asString();
            assertThat(id).isNotBlank();
            assertThat(byId.putIfAbsent(id, row)).as("duplicate candidate: %s", id).isNull();
            var tasks = candidate.get("changes").valueStream()
                    .map(c -> c.get("taskId").asLong()).distinct().sorted().toList();
            assertThat(tasks).as("tasks of %s", id).isNotEmpty();
            expected.computeIfAbsent(tasks, ignored -> new ArrayList<>()).add(id);
        }

        var support = ranked.get("decisionSupport");
        var groups = support.get("taskGroups").valueStream().toList();
        var keys = new ArrayList<>(expected.keySet());
        assertThat(groups).hasSize(keys.size());
        for (int index = 0; index < groups.size(); index++) {
            var group = groups.get(index);
            var key = keys.get(index);
            assertThat(group.get("priority").asInt()).isEqualTo(index + 1);
            assertThat(group.get("taskIds").valueStream().map(JsonNode::asLong).toList())
                    .containsExactlyElementsOf(key);
            assertThat(group.get("tasks").valueStream().map(t -> t.get("taskId").asLong()).toList())
                    .containsExactlyInAnyOrderElementsOf(key);
            var alternatives = group.get("alternatives").valueStream().toList();
            assertThat(alternatives.stream().map(a -> a.get("candidateId").asString()).toList())
                    .as("ranked alternatives for tasks %s", key)
                    .isNotEmpty().doesNotHaveDuplicates().containsExactlyElementsOf(expected.get(key));
            for (var alt : alternatives) {
                var row = byId.get(alt.get("candidateId").asString());
                assertThat(alt.get("originalPriority").asInt()).isEqualTo(row.get("priority").asInt());
            }
        }

        var search = support.get("combinationSearch");
        // Operational pair-search budget, not a required number of recommendations.
        int evaluated = search.get("evaluatedCount").asInt();
        assertThat(evaluated).isBetween(0, 24);
        assertThat(search.get("rejectedCount").asInt()).isBetween(0, evaluated);
        var options = search.get("options").valueStream().toList();
        assertThat(options.size()).isLessThanOrEqualTo(evaluated);
        if (options.isEmpty()) return;
        assertThat(options.stream().map(o -> o.get("combinationId").asString()).toList())
                .doesNotHaveDuplicates();
        // One winner per objective. One option can win several objectives.
        assertThat(options.stream().flatMap(o -> o.get("objectives").valueStream())
                .map(JsonNode::asString).toList())
                .containsExactlyInAnyOrder("SCORE_REDUCTION", "SCHEDULE", "WORKLOAD");
        for (var option : options) {
            assertThat(option.get("objectives").size()).isPositive();
            var ids = option.get("candidateIds").valueStream().map(JsonNode::asString).toList();
            assertThat(ids).hasSize(2).doesNotHaveDuplicates();
            List<JsonNode> changes = new ArrayList<>();
            for (var id : ids) {
                assertThat(byId).containsKey(id);
                var assessment = byId.get(id).get("assessment");
                assertThat(option.get("exactRiskReduction").decimalValue())
                        .isGreaterThan(assessment.get("riskReduction").decimalValue());
                changes.addAll(assessment.get("candidate").get("changes").valueStream().toList());
            }
            assertThat(option.get("changes").valueStream().toList())
                    .containsExactlyInAnyOrderElementsOf(changes);
        }
    }

    static void verifyExplanations(JsonNode ranked, JsonNode response) {
        var ids = ranked.get("recommendations").valueStream()
                .map(row -> row.get("assessment").get("candidate").get("candidateId").asString()).toList();
        assertThat(response.get("explanations").valueStream()
                .map(row -> row.get("candidateId").asString()).toList())
                .doesNotHaveDuplicates().containsExactlyElementsOf(ids);
    }
}
