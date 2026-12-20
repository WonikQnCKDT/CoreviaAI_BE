package org.wonik.coreviaai_be.domain.management.risk.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.wonik.aiserver.domain.risk.service.RiskMitigationGenerator;
import org.wonik.aiserver.domain.risk.service.RiskMitigationGenerator.ProjectAdvice;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationCandidateGenerator.Diagnostics;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationRecommendationService.RecommendationView;

/**
 * Read-only project-level interpretation of already validated recommendations.
 * Only generated aliases and numeric/enum evidence are sent to the model.
 * The original IDs are returned to the authorized API caller, never sent to the model.
 */
public final class RiskMitigationProjectAdvisory {
    private RiskMitigationProjectAdvisory() {}

    public record OptionRef(String alias, String candidateId, String combinationId) {}
    public record View(Long snapshotId, String status, String source, ProjectAdvice advice,
                       Map<String, Long> taskRefs, Map<String, Long> personRefs, List<OptionRef> optionRefs,
                       String candidateAvailability, Diagnostics candidateDiagnostics) {}

    static View build(RecommendationView view, RiskMitigationGenerator generator) {
        if (!view.scoreAvailable() || view.riskScore() == null) {
            return empty(view, "SCORE_UNAVAILABLE");
        }
        if (view.riskScore() == 0) return empty(view, "NOT_REQUIRED");

        var ds = view.decisionSupport();
        var diagnostics = ds.diagnostics();
        String availability = availability(view, diagnostics);
        var tasks = new LinkedHashMap<Long, String>();
        var people = new LinkedHashMap<Long, String>();
        var options = new ArrayList<OptionRef>();
        var evidence = new StringBuilder("프로젝트 기준 위험 점수=").append(view.riskScore())
                .append(", 예상 종료=").append(view.projectExpectedEnd())
                .append(", 종료 지연 영업일=").append(view.projectDelayDays())
                .append(", 후보 탐색 제한=").append(view.searchLimited())
                .append(", 복합 탐색 제한=").append(ds.combinationSearch().searchLimited())
                .append(". 기술 역량 및 실시간 투입 가능 여부 미검증.\n")
                .append("담당자 부하는 분석 기간의 참여 프로젝트 업무 합산 기준. ")
                .append("개별 업무 부족MD와 인력 합산 과부하는 별개이며 프로젝트별 기여량은 제공하지 않음.\n")
                .append("대안 검증 상태=").append(availability).append(". ").append(diagnosis(availability)).append("\n")
                .append("엔진 후보 검증 집계: 지원 가능 인력=").append(diagnostics.availableHelperCount())
                .append(", 검토 대상=").append(diagnostics.eligibleTaskCount())
                .append(", 평가=").append(diagnostics.evaluatedCount())
                .append(", 제약 불충족=").append(diagnostics.invalidCount())
                .append(", 개선 효과 미확인=").append(diagnostics.noImprovementCount())
                .append(", 종료 악화=").append(diagnostics.laterEndCount())
                .append(", 신규 과부하=").append(diagnostics.overloadTransferCount())
                .append(", 채택=").append(diagnostics.acceptedCount()).append("\n");
        diagnostics.invalidReasons().entrySet().stream().sorted(Map.Entry.comparingByKey())
                .forEach(entry -> evidence.append("제약 사유: ").append(entry.getKey().label())
                        .append("=").append(entry.getValue()).append("건\n"));
        if (diagnostics.searchLimited() || ds.combinationSearch().searchLimited()) {
            evidence.append("탐색 한도 도달: 미평가 대안이 있을 수 있으며 대안 부재를 일반화하지 말 것.\n");
        }
        var byCandidate = new LinkedHashMap<String, String>();
        for (var ranked : view.recommendations()) {
            var a = ranked.assessment();
            var candidateId = a.candidate().candidateId();
            String key = alias("OPTION", options.size());
            byCandidate.put(candidateId, key);
            options.add(new OptionRef(key, candidateId, null));
            evidence.append(key).append(" 엔진 순위=").append(ranked.priority())
                    .append(", 점수=").append(a.displayBeforeScore()).append("→").append(a.displayAfterScore())
                    .append(", 정확 감소=").append(a.riskReduction())
                    .append(", 종료 지연=").append(a.beforeDelayDays()).append("→").append(a.afterDelayDays())
                    .append(", 종료 예정=").append(a.afterExpectedEnd()).append(", 변경:");
            for (var c : a.candidate().changes()) {
                evidence.append(" ").append(ref(tasks, "TASK", c.taskId())).append(" ").append(c.type())
                        .append(" 공수=").append(c.estimatedMd()).append(" 투입일=").append(c.startDate());
                if (c.assigneeIds() != null) {
                    for (Long id : c.assigneeIds().stream().sorted().toList()) {
                        evidence.append(" ").append(ref(people, "PERSON", id));
                    }
                }
            }
            evidence.append("\n");
        }
        for (var group : ds.taskGroups()) {
            evidence.append("우선 업무 그룹 순위=").append(group.priority()).append("\n");
            for (var task : group.tasks()) appendTask(evidence, tasks, people, task);
            for (var alt : group.alternatives()) {
                evidence.append(byCandidate.get(alt.candidateId())).append(" 적용 전=").append(alt.before())
                        .append(" 적용 후=").append(alt.after())
                        .append(", 최고부하/초과공수 전=").append(alt.beforeWorkload())
                        .append(" 후=").append(alt.afterWorkload()).append(", 개선=").append(alt.effects())
                        .append(", 증가 판정=").append(alt.countIncreases())
                        .append(", 멤버 확인=").append(alt.currentMembersConfirmed()).append("\n");
                for (var p : alt.personnel()) {
                    evidence.append(ref(people, "PERSON", p.userId())).append(" 역할=").append(p.currentActor())
                            .append(", 역할 일치=").append(p.actorMatch()).append(", 지원MD=").append(p.supportMd())
                            .append(", 기존 부하=").append(p.beforeLoad()).append(", 적용후 부하=").append(p.afterLoad()).append("\n");
                }
                for (var p : alt.affectedPeople()) {
                    evidence.append("영향 인력 ").append(ref(people, "PERSON", p.userId()))
                            .append(" 부하 전=").append(p.beforeLoad()).append(" 후=").append(p.afterLoad()).append("\n");
                }
            }
        }
        evidence.append("정량 대안이 직접 포함하지 않은 위험 업무 (엔진의 추가 검토 목록 순서이며 정량 대안 순위가 아님):\n");
        for (var task : ds.reviewTasks()) appendTask(evidence, tasks, people, task);
        int pair = 0;
        for (var combo : ds.combinationSearch().options()) {
            String key = alias("COMBO", pair++);
            options.add(new OptionRef(key, null, combo.combinationId()));
            evidence.append(key).append(" 구성=").append(combo.candidateIds().stream().map(byCandidate::get).toList())
                    .append(", 목표=").append(combo.objectives()).append(", 점수=").append(combo.beforeScore())
                    .append("→").append(combo.afterScore()).append(", 종료=").append(combo.expectedEnd())
                    .append(", 적용 후=").append(combo.after()).append(", 부하=").append(combo.afterWorkload())
                    .append(", 가용 소진 인력=").append(combo.capacityExhaustedUserIds().stream().map(id -> ref(people, "PERSON", id)).toList())
                    .append(", 역할 확인 인력=").append(combo.roleConfirmationUserIds().stream().map(id -> ref(people, "PERSON", id)).toList()).append("\n");
            for (var p : combo.affectedPeople()) {
                evidence.append("영향 인력 ").append(ref(people, "PERSON", p.userId()))
                        .append(" 부하 전=").append(p.beforeLoad()).append(" 후=").append(p.afterLoad()).append("\n");
            }
        }
        appendDependencyEvidence(evidence, tasks, ds.dependencyLinks());
        var allowedOptions = options.stream().map(OptionRef::alias).toList();
        var references = new ArrayList<>(allowedOptions);
        references.addAll(tasks.values());
        references.addAll(people.values());
        ProjectAdvice advice = generator.advise(evidence.toString(), allowedOptions, List.copyOf(references));
        String source = advice == null ? "RULE_BASED" : "LLM";
        if (advice == null) advice = fallback(options, ds.reviewTasks().size(), availability);
        return new View(view.snapshotId(), "READY", source, advice, reverse(tasks), reverse(people), List.copyOf(options), availability, diagnostics);
    }

    // Aliases only: neither snapshot task IDs nor names are ever emitted to the LLM.
    static void appendDependencyEvidence(StringBuilder out, Map<Long, String> tasks,
            List<RiskMitigationDecisionSupport.DependencyEvidence> links) {
        out.append("분석 스냅샷의 실제 완료 후 시작 선후행 연결(FINISH_TO_START):\n");
        if (links.isEmpty()) {
            out.append("스냅샷에서 확인된 직접 연결 없음. 연결을 추정하지 말 것.\n");
            return;
        }
        for (var edge : links) {
            out.append(ref(tasks, "TASK", edge.predecessorId())).append(" → ")
                    .append(ref(tasks, "TASK", edge.successorId()))
                    .append(" 선행 예상 지연=").append(edge.predecessorExpectedDelayWorkdays())
                    .append(", 후행 예상 지연=").append(edge.successorExpectedDelayWorkdays())
                    .append(", 후행 전체 선행 영향(I05)=").append(edge.successorInboundDelayWorkdays())
                    .append(", 후행 자체 추가 지연(I14)=").append(edge.successorOwnAdditionalDelayWorkdays())
                    .append(" 영업일\n");
        }
        out.append("I05는 해당 후행 업무에 유입된 전체 영향이며 특정 선행 업무의 단독 기여량이 아님. ")
                .append("연결만으로 지연 전파를 단정하지 말고 I05 및 I14와 함께 해석할 것.\n");
    }

    private static void appendTask(StringBuilder out, Map<Long, String> tasks, Map<Long, String> people,
            RiskMitigationDecisionSupport.TaskEvidence t) {
        out.append(ref(tasks, "TASK", t.taskId())).append(" 지연=").append(t.delayJudgment())
                .append(", 영향=").append(t.impactStatus()).append(", 잔여MD=").append(t.remainingMd())
                .append(t.shortageMd() != null && t.shortageMd().signum() < 0
                        ? ", 가용 여유MD=" + t.shortageMd().abs() : ", 부족MD=" + t.shortageMd())
                .append(", 진척 차=").append(t.progressGapPercentPoints())
                .append(", 마감 경과=").append(t.overdueWorkdays()).append(", 자체 추가 지연=").append(t.ownAdditionalDelayWorkdays())
                .append(", 예상 지연=").append(t.expectedDelayWorkdays()).append(", 후행 영향=").append(t.affectedSuccessors())
                .append(", 마일스톤 영향=").append(t.affectedMilestones()).append(", 종료 초과=").append(t.projectEndOverrunWorkdays())
                .append(", 담당자 과부하=").append(t.assigneeOverloaded()).append(", 기존 담당자=");
        for (var p : t.originalAssignees()) {
            out.append(ref(people, "PERSON", p.userId())).append("(").append(p.currentActor())
                    .append(", 멤버=").append(p.currentProjectMember()).append(") ");
        }
        out.append("\n");
    }

    private static String ref(Map<Long, String> map, String prefix, Long id) {
        return id == null ? "UNKNOWN" : map.computeIfAbsent(id, k -> alias(prefix, map.size()));
    }

    private static String alias(String prefix, int index) {
        String suffix = "";
        for (int n = index + 1; n > 0; n = (n - 1) / 26) {
            suffix = (char) ('A' + (n - 1) % 26) + suffix;
        }
        return prefix + "_" + suffix;
    }

    private static Map<String, Long> reverse(Map<Long, String> map) {
        var result = new LinkedHashMap<String, Long>();
        map.forEach((id, key) -> result.put(key, id));
        return Map.copyOf(result);
    }

    private static String availability(RecommendationView view, Diagnostics d) {
        if (!view.recommendations().isEmpty() || !view.decisionSupport().combinationSearch().options().isEmpty())
            return "OPTIONS_AVAILABLE";
        if (d.availableHelperCount() == 0) return "NO_AVAILABLE_HELPER";
        if (d.eligibleTaskCount() == 0) return "NO_ELIGIBLE_TASK";
        if (d.evaluatedCount() == 0) return "NO_EVALUATED_OPTION";
        return "NO_VERIFIED_OPTION";
    }

    private static String diagnosis(String status) {
        return switch (status) {
            case "OPTIONS_AVAILABLE" -> "엔진에서 검증된 대응 대안이 있습니다.";
            case "NO_AVAILABLE_HELPER" -> "현재 분석 입력 및 자격 조건 안에서 추가 지원 가능한 인력이 없습니다. 다른 인력의 실시간 가용성은 미검증입니다.";
            case "NO_ELIGIBLE_TASK" -> "현재 탐색 조건에 맞는 대상 업무가 없습니다.";
            case "NO_EVALUATED_OPTION" -> "현재 조건에서 평가된 대안이 없습니다.";
            default -> "평가된 후보 중 채택된 정량 개선 대안이 없습니다. 제약 위반, 개선 효과 없음 등 실제 제외 내역은 후보 검증 집계를 참조합니다.";
        };
    }

    private static View empty(RecommendationView view, String status) {
        return new View(view.snapshotId(), status, "NOT_REQUIRED", null, Map.of(), Map.of(), List.of(), "NOT_APPLICABLE", view.decisionSupport().diagnostics());
    }

    private static ProjectAdvice fallback(List<OptionRef> options, int reviewCount, String availability) {
        boolean available = !options.isEmpty();
        String first = available ? options.get(0).alias() : "NONE";
        return new ProjectAdvice(first, "업무별 부족 공수와 자체 지연, 담당자 과부하 및 일정 영향 근거를 함께 확인하세요.",
                available ? "정량 비교표에서 단독 및 복합 대안의 종료 지연, 부하, 대응 후 남는 위험을 비교하세요."
                        : diagnosis(availability) + " 임의 개선 효과를 제시하지 않습니다.",
                "위험 점수 감소와 일정 개선 여부, 지원 인력의 가용 공수 및 남는 위험을 함께 검토하세요.",
                available ? "엔진의 상위 대안을 우선 검토하되 실제 적용 가능성은 별도 확인하세요." : "자체 지연 및 종료 영향이 있는 업무의 원인과 현재 진척을 확인하세요.",
                "지원 시점의 실제 가용 공수, 업무 역량, 역할과 기존 업무 충돌 여부를 확인하세요.",
                (reviewCount > 0 ? "정량 대안에 직접 포함되지 않은 위험 업무도 점검하세요. " : "")
                        + "필요한 조건을 확인한 뒤 승인된 변경만 반영하고 재분석하세요.");
    }
}
