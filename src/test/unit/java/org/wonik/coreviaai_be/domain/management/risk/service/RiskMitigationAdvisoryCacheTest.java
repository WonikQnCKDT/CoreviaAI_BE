package org.wonik.coreviaai_be.domain.management.risk.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.wonik.aiserver.domain.risk.service.RiskMitigationGenerator.ProjectAdvice;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationRecommendationService.RecommendationView;

class RiskMitigationAdvisoryCacheTest {
    private RecommendationView input(long snapshot, long project, int score) {
        return new RecommendationView(snapshot, project, LocalDate.of(2026, 12, 9),
                LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 16), "V1", "PDF01-2",
                score, BigDecimal.valueOf(score), LocalDate.of(2026, 12, 18), 0, true, 0, false, List.of());
    }
    private RiskMitigationProjectAdvisory.View result(RecommendationView input, String source) {
        return new RiskMitigationProjectAdvisory.View(input.snapshotId(), "READY", source,
                new ProjectAdvice("NONE", "원인", "대안", "근거", "순위", "조건", "조치"),
                Map.of(), Map.of(), List.of(), "NO_AVAILABLE_HELPER", input.decisionSupport().diagnostics());
    }
    @Test void isolatesViewerProjectSnapshotAndChangedInputAndExpires() {
        var clock = new AtomicLong();
        var cache = new RiskMitigationAdvisoryCache(clock::get);
        var rec = input(1, 1, 4);
        var advice = result(rec, "LLM");
        cache.put(11L, rec, advice);
        assertThat(cache.get(11L, input(1, 1, 4))).isEqualTo(advice);
        assertThat(cache.get(12L, rec)).isNull();
        assertThat(cache.get(11L, input(1, 2, 4))).isNull();
        assertThat(cache.get(11L, input(2, 1, 4))).isNull();
        assertThat(cache.get(11L, input(1, 1, 5))).isNull();
        clock.set(Duration.ofMinutes(30).toNanos());
        assertThat(cache.get(11L, rec)).isNull();
    }
    @Test void doesNotCacheFallbackAndBoundsEntries() {
        var cache = new RiskMitigationAdvisoryCache(() -> 0L);
        var rec = input(1, 1, 4);
        cache.put(11L, rec, result(rec, "RULE_BASED"));
        assertThat(cache.get(11L, rec)).isNull();
        for (long i = 1; i <= 65; i++) {
            var item = input(i, 1, 4);
            cache.put(11L, item, result(item, "LLM"));
        }
        assertThat(cache.get(11L, rec)).isNull();
        assertThat(cache.get(11L, input(65, 1, 4))).isNotNull();
    }
}
