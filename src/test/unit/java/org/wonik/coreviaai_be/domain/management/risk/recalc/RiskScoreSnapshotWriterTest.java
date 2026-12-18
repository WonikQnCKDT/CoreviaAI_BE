package org.wonik.coreviaai_be.domain.management.risk.recalc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskResult;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskScoreBasis;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskSnapshot;
import org.wonik.coreviaai_be.domain.management.risk.repository.ProjectRiskLatestRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskPersonLoadResultRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskTaskResultRepository;
import tools.jackson.databind.ObjectMapper;

class RiskScoreSnapshotWriterTest {

    @Test
    void savesScoreAndBasisTogetherAndPreservesNullForUnscoredResult() {
        var snapshots = mock(RiskSnapshotRepository.class);
        var mapper = mock(ObjectMapper.class);
        var writer = new RiskSnapshotWriter(snapshots, mock(RiskTaskResultRepository.class),
                mock(RiskPersonLoadResultRepository.class), mock(ProjectRiskLatestRepository.class), mapper);
        var captured = new java.util.ArrayList<RiskSnapshot>();
        when(snapshots.save(any(RiskSnapshot.class))).thenAnswer(invocation -> {
            captured.add(invocation.getArgument(0));
            var persisted = mock(RiskSnapshot.class);
            when(persisted.getId()).thenReturn((long) captured.size());
            return persisted;
        });
        LocalDate date = LocalDate.of(2026, 12, 9);
        var basis = new RiskScoreBasis("S1", "V1", date.plusDays(9), 7, 4, 2, 1, 1, 1,
                1, new BigDecimal("116"), 1, 2, 3, new BigDecimal("8.57"), new BigDecimal("6.95"),
                new BigDecimal("24.29"));
        when(mapper.writeValueAsString(basis)).thenReturn("{\"planVersion\":\"V1\"}");
        var scored = new RiskResult(1, date, date.plusDays(9), date.plusDays(12), 1,
                List.of(), List.of(), basis);
        var unscored = new RiskResult(1, date, date.plusDays(9), date.plusDays(12), 1,
                List.of(), List.of());
        writer.save(scored, "PDF01-2", Instant.EPOCH);
        writer.save(unscored, "PDF01-2", Instant.EPOCH.plusSeconds(1));

        assertThat(captured.get(0).getRiskScore()).isEqualByComparingTo("39.81");
        assertThat(captured.get(0).getScoreBasis()).contains("V1");
        assertThat(captured.get(1).getRiskScore()).isNull();
        assertThat(captured.get(1).getScoreBasis()).isNull();
    }
}
