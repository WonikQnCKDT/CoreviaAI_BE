package org.wonik.coreviaai_be.domain.management.risk.service;

import static org.assertj.core.api.Assertions.assertThat;
import java.util.LinkedHashMap;
import java.util.List;
import org.junit.jupiter.api.Test;

class RiskMitigationDependencyEvidenceTest {
    @Test
    void sendsVerifiedDirectionAndAggregateDelayUsingAliasesNotIds() {
        var refs = new LinkedHashMap<Long, String>();
        refs.put(98765L, "TASK_A");
        var evidence = new StringBuilder();
        RiskMitigationProjectAdvisory.appendDependencyEvidence(evidence, refs, List.of(
                new RiskMitigationDecisionSupport.DependencyEvidence(98765L, 87654L, 2, 3, 2, 1)));
        assertThat(evidence.toString()).contains("TASK_A → TASK_B", "후행 전체 선행 영향(I05)=2",
                "후행 자체 추가 지연(I14)=1", "단독 기여량이 아님")
                .doesNotContain("98765", "87654");
        assertThat(refs).containsEntry(87654L, "TASK_B");
    }

    @Test
    void noEdgesDoesNotInventAConnection() {
        var evidence = new StringBuilder();
        var refs = new LinkedHashMap<Long, String>();
        RiskMitigationProjectAdvisory.appendDependencyEvidence(evidence, refs, List.of());
        assertThat(evidence.toString()).contains("확인된 직접 연결 없음");
        assertThat(refs).isEmpty();
    }
}
