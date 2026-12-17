package org.wonik.coreviaai_be.domain.management.risk.engine.input;

import java.time.LocalDate;
import java.util.List;

/**
 * 리스크 분석 엔진 입력.
 *
 * @param projectId 프로젝트 ID
 * @param projectPlannedEnd 프로젝트 계획 종료일
 * @param baseDate 분석 기준일 (전날 업무 종료 시점)
 * @param projectTasks 분석 대상 프로젝트 업무
 * @param personTasks 담당자가 맡은 모든 활성 프로젝트 업무
 * @param dependencies 업무 선후행 관계
 * @param milestones 마일스톤
 * @param approvedPlan 승인 기준 계획
 * @param analysisPeriod 분석 대상 기간
 */
public record RiskInput(
        long projectId,
        LocalDate projectPlannedEnd,
        LocalDate baseDate,
        List<TaskInput> projectTasks,
        List<TaskInput> personTasks,
        List<DependencyInput> dependencies,
        List<MilestoneInput> milestones,
        ApprovedPlan approvedPlan,
        RiskAnalysisPeriod analysisPeriod) {

    /**
     * 기존 호출부 호환용 생성자.
     * 기준 계획 없이 기본 5영업일로 분석한다.
     */
    public RiskInput(
            long projectId,
            LocalDate projectPlannedEnd,
            LocalDate baseDate,
            List<TaskInput> projectTasks,
            List<TaskInput> personTasks,
            List<DependencyInput> dependencies,
            List<MilestoneInput> milestones) {

        this(
                projectId,
                projectPlannedEnd,
                baseDate,
                projectTasks,
                personTasks,
                dependencies,
                milestones,
                null,
                RiskAnalysisPeriod.defaultFor(baseDate));
    }

    /**
     * 기존 호출부 호환용 생성자.
     * 승인 기준 계획을 적용하고 기본 5영업일로 분석한다.
     */
    public RiskInput(
            long projectId,
            LocalDate projectPlannedEnd,
            LocalDate baseDate,
            List<TaskInput> projectTasks,
            List<TaskInput> personTasks,
            List<DependencyInput> dependencies,
            List<MilestoneInput> milestones,
            ApprovedPlan approvedPlan) {

        this(
                projectId,
                projectPlannedEnd,
                baseDate,
                projectTasks,
                personTasks,
                dependencies,
                milestones,
                approvedPlan,
                RiskAnalysisPeriod.defaultFor(baseDate));
    }

    public RiskInput {

        if (baseDate == null || projectPlannedEnd == null) {
            throw new IllegalArgumentException(
                    "기준일과 프로젝트 계획 종료일은 필수입니다.");
        }

        if (analysisPeriod == null) {
            analysisPeriod =
                    RiskAnalysisPeriod.defaultFor(baseDate);
        }

        analysisPeriod.validateFor(baseDate);

        projectTasks = List.copyOf(projectTasks);
        personTasks = List.copyOf(personTasks);
        dependencies = List.copyOf(dependencies);
        milestones = List.copyOf(milestones);
    }

    /**
     * 기존 업무 데이터와 승인 계획은 유지하고
     * 분석 기간만 변경한 새로운 입력을 반환한다.
     */
    public RiskInput withAnalysisPeriod(
            final RiskAnalysisPeriod period) {

        if (period == null) {
            throw new IllegalArgumentException(
                    "분석 기간은 필수입니다.");
        }

        return new RiskInput(
                projectId,
                projectPlannedEnd,
                baseDate,
                projectTasks,
                personTasks,
                dependencies,
                milestones,
                approvedPlan,
                period);
    }
}