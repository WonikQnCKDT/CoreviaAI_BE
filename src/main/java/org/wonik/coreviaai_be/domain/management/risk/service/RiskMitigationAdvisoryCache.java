package org.wonik.coreviaai_be.domain.management.risk.service;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.function.LongSupplier;

import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationRecommendationService.RecommendationView;

/** Short-lived process-local advisory cache; no persistence or model calls. */
final class RiskMitigationAdvisoryCache {
    private static final int MAX_ENTRIES = 64;
    private static final long TTL_NANOS = Duration.ofMinutes(30).toNanos();
    private record Key(Long viewerId, RecommendationView recommendation) {}
    private record Entry(RiskMitigationProjectAdvisory.View view, long created) {}

    private final LinkedHashMap<Key, Entry> entries = new LinkedHashMap<>(16, .75f, true);
    private final LongSupplier clock;

    RiskMitigationAdvisoryCache() { this(System::nanoTime); }
    RiskMitigationAdvisoryCache(LongSupplier clock) { this.clock = clock; }

    synchronized RiskMitigationProjectAdvisory.View get(Long viewerId, RecommendationView recommendation) {
        if (viewerId == null || recommendation == null) return null;
        Key key = new Key(viewerId, recommendation);
        Entry entry = entries.get(key);
        if (entry == null) return null;
        if (clock.getAsLong() - entry.created() >= TTL_NANOS) {
            entries.remove(key);
            return null;
        }
        return entry.view();
    }

    synchronized void put(Long viewerId, RecommendationView recommendation, RiskMitigationProjectAdvisory.View view) {
        if (viewerId == null || recommendation == null || view == null
                || !"READY".equals(view.status()) || !"LLM".equals(view.source()) || view.advice() == null
                || !Objects.equals(recommendation.snapshotId(), view.snapshotId())
                || !Objects.equals(recommendation.decisionSupport().diagnostics(), view.candidateDiagnostics())) return;
        long now = clock.getAsLong();
        entries.entrySet().removeIf(e -> now - e.getValue().created() >= TTL_NANOS);
        entries.put(new Key(viewerId, recommendation), new Entry(view, now));
        while (entries.size() > MAX_ENTRIES) entries.remove(entries.keySet().iterator().next());
    }
}
