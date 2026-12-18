package org.wonik.coreviaai_be.domain.management.risk.recalc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import org.wonik.coreviaai_be.domain.management.risk.engine.input.ApprovedPlan;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskAnalysisPeriod;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;

import org.wonik.coreviaai_be.domain.management.risk.entity.RiskSnapshot;

import org.wonik.coreviaai_be.domain.management.risk.repository.ProjectRiskLatestRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskPersonLoadResultRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskTaskResultRepository;

import tools.jackson.databind.ObjectMapper;

class RiskManualSnapshotWriterTest {

    @Test
    void 수동_분석은_기간과_입력을_저장하고_최신_포인터를_변경하지_않는다() {

        var snapshots =
                mock(RiskSnapshotRepository.class);

        var tasks =
                mock(RiskTaskResultRepository.class);

        var persons =
                mock(RiskPersonLoadResultRepository.class);

        var latest =
                mock(ProjectRiskLatestRepository.class);

        var objectMapper =
                mock(ObjectMapper.class);

        var writer =
                new RiskSnapshotWriter(
                        snapshots,
                        tasks,
                        persons,
                        latest,
                        objectMapper);

        var persisted =
                mock(RiskSnapshot.class);

        when(persisted.getId())
                .thenReturn(100L);

        when(snapshots.save(any(RiskSnapshot.class)))
                .thenReturn(persisted);

        when(objectMapper.writeValueAsString(any()))
                .thenReturn("{}");

        LocalDate baseDate =
                LocalDate.of(2026, 12, 9);

        var projectTasks = List.of(
                new TaskInput(
                        1L,
                        1L,
                        11L,
                        baseDate,
                        baseDate.plusDays(2),
                        new BigDecimal("4"),
                        0,
                        false));

        var input =
                new RiskInput(
                        1L,
                        baseDate.plusDays(9),
                        baseDate,
                        projectTasks,
                        projectTasks,
                        List.of(),
                        List.of(),
                        new ApprovedPlan(
                                1,
                                baseDate.plusDays(9),
                                1,
                                1,
                                0),

                        new RiskAnalysisPeriod(
                                baseDate.plusDays(1),
                                baseDate.plusDays(2)));

        long snapshotId =
                writer.saveManual(
                        input,
                        99L,
                        "PDF01-2",
                        Instant.EPOCH);

        var captor =
                ArgumentCaptor.forClass(
                        RiskSnapshot.class);

        verify(snapshots).save(captor.capture());

        RiskSnapshot saved =
                captor.getValue();

        assertThat(snapshotId)
                .isEqualTo(100L);

        assertThat(saved.isManualAnalysis())
                .isTrue();

        assertThat(saved.getAnalysisRequestedBy())
                .isEqualTo(99L);

        assertThat(saved.getAnalysisStartDate())
                .isEqualTo(baseDate.plusDays(1));

        assertThat(saved.getAnalysisEndDate())
                .isEqualTo(baseDate.plusDays(2));

        assertThat(saved.getAnalysisInput())
                .isEqualTo("{}");

        assertThat(saved.getRiskScore())
                .isNotNull();

        verify(tasks).saveAll(any());

        verify(persons).saveAll(any());

        // 수동 분석은 대시보드의 최신 결과를 바꾸지 않는다.
        verifyNoInteractions(latest);
    }
}