package org.wonik.coreviaai_be.domain.management.risk.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.wonik.coreviaai_be.domain.project.entity.Project;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectFeature;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.project.repository.ProjectFeatureAssignmentRepository;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.ApprovedPlan;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskInput;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.TaskInput;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskBaseline;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskInputLoader;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskRecalcQueue;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskBaselineRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

class RiskBaselineServiceTest {

    private final ProjectAccessPolicy access = mock(ProjectAccessPolicy.class);
    private final ProjectFeatureAssignmentRepository features = mock(ProjectFeatureAssignmentRepository.class);
    private final RiskBaselineRepository repository = mock(RiskBaselineRepository.class);
    private final RiskInputLoader loader = mock(RiskInputLoader.class);
    private final RiskRecalcQueue queue = mock(RiskRecalcQueue.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-10T03:00:00Z"), ZoneOffset.UTC);
    private final RiskBaselineService service = new RiskBaselineService(access, features, repository, loader,
            queue, clock, mock(EntityManager.class));

    @Test
    void approvalUsesCurrentWbsCountsAndAddsVersionWithoutUpdatingOldPlan() {
        LocalDate end = LocalDate.of(2026, 12, 18);
        prepare(end);
        var previous = new RiskBaseline(1L, new ApprovedPlan(1, end.minusDays(3), 1, 1, 0), 11L,
                clock.instant());
        when(repository.findFirstByProjectIdOrderByVersionDesc(1L)).thenReturn(Optional.of(previous));
        var tasks = List.of(
                new TaskInput(1, 1, Set.of(11L, 12L), end.minusDays(4), end, BigDecimal.ONE, 0, false),
                new TaskInput(2, 1, Set.of(12L), end.minusDays(3), end, BigDecimal.ONE, 0, false));
        when(loader.load(1L, LocalDate.of(2026, 12, 9))).thenReturn(Optional.of(
                new RiskInput(1, end, LocalDate.of(2026, 12, 9), tasks, tasks, List.of(), List.of())));
        when(repository.save(any(RiskBaseline.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var result = service.approve(11L, 1L, 1);

        assertThat(result.version()).isEqualTo(2);
        assertThat(result.taskCount()).isEqualTo(2);
        assertThat(result.assigneeCount()).isEqualTo(2);
        assertThat(previous.getVersion()).isEqualTo(1);
        assertThat(previous.getPlannedEnd()).isEqualTo(end.minusDays(3));
        verify(queue).enqueueInputChanged(1L);
    }

    @Test
    void staleVersionDoesNotSave() {
        LocalDate end = LocalDate.of(2026, 12, 18);
        prepare(end);
        when(repository.findFirstByProjectIdOrderByVersionDesc(1L)).thenReturn(Optional.of(
                new RiskBaseline(1L, new ApprovedPlan(1, end, 1, 1, 0), 11L, clock.instant())));
        assertThatThrownBy(() -> service.approve(11L, 1L, 0)).isInstanceOf(CustomException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void nonPmCannotQueueOrApprove() {
        when(access.getManagedProject(11L, 1L)).thenThrow(new CustomException(ErrorCode.PROJECT_PM_ONLY));
        assertThatThrownBy(() -> service.approve(11L, 1L, 0)).isInstanceOf(CustomException.class);
        verify(queue, never()).enqueueInputChanged(1L);
        verify(repository, never()).save(any());
    }

    @Test
    void missingProjectDeadlineDoesNotApprove() {
        prepare(null);
        when(repository.findFirstByProjectIdOrderByVersionDesc(1L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.approve(11L, 1L, 0)).isInstanceOf(CustomException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void firstAnalysisInitializesOnceAndLaterRequestsKeepApprovedVersion() {
        LocalDate end = LocalDate.of(2026, 12, 18);
        LocalDate base = LocalDate.of(2026, 12, 9);
        prepare(end);
        var tasks = List.of(new TaskInput(1, 1, Set.of(11L), base, end, BigDecimal.ONE, 45, false));
        when(loader.load(1L, base)).thenReturn(Optional.of(
                new RiskInput(1, end, base, tasks, tasks, List.of(), List.of())));
        var existing = new RiskBaseline(1L, new ApprovedPlan(1, end, 1, 1, 0), 11L, clock.instant());
        when(repository.findFirstByProjectIdOrderByVersionDesc(1L))
                .thenReturn(Optional.empty(), Optional.of(existing));
        when(repository.save(any(RiskBaseline.class))).thenAnswer(invocation -> invocation.getArgument(0));

        assertThat(service.requestAnalysis(11L, 1L).baselineVersion()).isEqualTo(1);
        var second = service.requestAnalysis(11L, 1L);
        assertThat(second.baselineVersion()).isEqualTo(1);
        assertThat(second.requestedAt()).isEqualTo(clock.instant());
        verify(repository, times(1)).save(any());
        verify(queue, times(2)).enqueueInputChanged(1L);
    }

    @Test
    void firstAnalysisWithoutCalculableInputDoesNotInitializeBaseline() {
        prepare(LocalDate.of(2026, 12, 18));
        when(repository.findFirstByProjectIdOrderByVersionDesc(1L)).thenReturn(Optional.empty());
        when(loader.load(1L, LocalDate.of(2026, 12, 9))).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.requestAnalysis(11L, 1L))
                .isInstanceOfSatisfying(CustomException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.RISK_BASELINE_INCOMPLETE));
        verify(repository, never()).save(any());
    }

    @Test
    void analysisRequestByNonPmCannotQueueOrCreateBaseline() {
        when(access.getManagedProject(11L, 1L)).thenThrow(new CustomException(ErrorCode.PROJECT_PM_ONLY));
        assertThatThrownBy(() -> service.requestAnalysis(11L, 1L)).isInstanceOf(CustomException.class);
        verify(queue, never()).enqueueInputChanged(1L);
        verify(repository, never()).save(any());
    }

    private void prepare(final LocalDate end) {
        Project project = mock(Project.class);
        when(project.getEndDate()).thenReturn(end);
        when(access.getManagedProject(11L, 1L)).thenReturn(project);
        when(access.getManagedProjectForUpdate(11L, 1L)).thenReturn(project);
        when(features.existsByProjectIdAndFeature(1L, ProjectFeature.WBS)).thenReturn(true);
    }
}
