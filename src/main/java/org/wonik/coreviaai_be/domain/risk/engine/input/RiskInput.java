package org.wonik.coreviaai_be.domain.risk.engine.input;

import java.time.LocalDate;
import java.util.List;

/**
 * 엔진 입력.
 *
 * @param baseDate 기준일 (전날 업무 종료 시점). 엔진은 시계를 읽지 않고 이 값만 쓴다.
 * @param projectTasks 계산 대상 프로젝트의 업무 (지연·파급효과 계산에 사용)
 * @param personTasks 담당자들이 맡은 모든 프로젝트의 업무 (과부하 계산에 사용). projectTasks를 포함해야 한다.
 */
public record RiskInput(
        long projectId,
        LocalDate projectPlannedEnd,
        LocalDate baseDate,
        List<TaskInput> projectTasks,
        List<TaskInput> personTasks,
        List<DependencyInput> dependencies,
        List<MilestoneInput> milestones,
        ApprovedPlan approvedPlan) {

    public RiskInput(long projectId, LocalDate projectPlannedEnd, LocalDate baseDate,
            List<TaskInput> projectTasks, List<TaskInput> personTasks,
            List<DependencyInput> dependencies, List<MilestoneInput> milestones) {
        this(projectId, projectPlannedEnd, baseDate, projectTasks, personTasks, dependencies, milestones, null);
    }

    public RiskInput {
        projectTasks = List.copyOf(projectTasks);
        personTasks = List.copyOf(personTasks);
        dependencies = List.copyOf(dependencies);
        milestones = List.copyOf(milestones);
        if (baseDate == null || projectPlannedEnd == null) {
            throw new IllegalArgumentException("기준일과 프로젝트 계획 종료일은 필수입니다.");
        }
    }
}
