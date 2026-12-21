package org.wonik.coreviaai_be.domain.management.risk.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;

import org.wonik.aiserver.domain.risk.service.RiskMitigationGenerator;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskTaskDetailResponse;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskAnalysisPeriod;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.PersonLoadResult;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskPersonLoadResultRepository;

import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class RiskMitigationService {

    private static final int RECOMMENDATION_LIMIT = 3;

    private final ProjectAccessPolicy accessPolicy;
    private final RiskScoreQueryService scoreQueryService;
    private final RiskPersonLoadResultRepository personRepository;
    private final RiskMitigationGenerator generator;

    public record Recommendation(

            String type,
            int priority,
            Long targetId,

            String judgment,
            String evidence,
            String action,
            String assumption) {
    }

    public record Response(

            Long projectId,
            Long snapshotId,
            LocalDate baseDate,

            Integer riskScore,

            String source,
            String sourceUrl,

            int delayCandidateCount,
            int overloadCandidateCount,
            int impactCandidateCount,

            List<Recommendation> recommendations) {
    }

    private record Candidate(

            String type,
            int priority,
            Long targetId,

            String judgment,
            String evidence,
            String fallbackAction,
            String assumption,
            List<String> facts) {

        String key() {
            return type + "_" + priority;
        }
    }

    public Response generate(
            final Long viewerId,
            final Long projectId,
            final Long snapshotId) {

        // 프로젝트 공개 범위 및 리스크 상세 조회 권한 확인
        accessPolicy.requireRiskDetails(
                viewerId,
                projectId);

        // 기존 리스크 분석 스냅샷 조회
        final var score =
                scoreQueryService.find(
                        viewerId,
                        projectId,
                        snapshotId,
                        true);

        if (score == null) {

            throw new CustomException(
                    ErrorCode.RISK_SNAPSHOT_NOT_FOUND);
        }

        if (score.summary().overloadedCount() == null) {

            throw new CustomException(
                    ErrorCode.PROJECT_ACTION_FORBIDDEN);
        }

        final Long selectedSnapshotId =
                score.snapshotId();

        final List<RiskTaskDetailResponse> tasks =
                score.tasks();

        // 동일 스냅샷의 개인별 과부하 결과 조회
        final List<PersonLoadResult> persons =
                personRepository

                        .findAllBySnapshotIdOrderByPersonIdAsc(
                                selectedSnapshotId)

                        .stream()

                        .map(row -> new PersonLoadResult(

                                row.getPersonId(),
                                row.getW01(),
                                row.getW02(),
                                row.getW03(),
                                row.getW04(),
                                row.getJudgment()))

                        .toList();

        // 기존 우선순위 계산 재사용
        final var delayCandidates =
                RiskMitigationPriority.delay(tasks);

        final var overloadCandidates =
                RiskMitigationPriority.overload(persons);

        final var impactCandidates =
                RiskMitigationPriority.impact(tasks);

        final List<Candidate> candidates =
                new ArrayList<>();

        // 일정 지연 대응 후보
        for (int i = 0;

                i < Math.min(
                        RECOMMENDATION_LIMIT,
                        delayCandidates.size());

                i++) {

            candidates.add(
                    delayCandidate(
                            delayCandidates.get(i),
                            i + 1));
        }

        // Use the selected snapshot's period, not the current date or default window.
        final RiskAnalysisPeriod overloadPeriod = overloadCandidates.isEmpty()
                ? null
                : scoreQueryService.findAnalysisPeriod(
                        viewerId, projectId, selectedSnapshotId);

        // 업무 과부하 대응 후보
        for (int i = 0;

                i < Math.min(
                        RECOMMENDATION_LIMIT,
                        overloadCandidates.size());

                i++) {

            candidates.add(
                    overloadCandidate(
                            overloadCandidates.get(i),
                            i + 1, overloadPeriod, score.baseDate()));
        }

        // 일정 영향도 대응 후보
        for (int i = 0;

                i < Math.min(
                        RECOMMENDATION_LIMIT,
                        impactCandidates.size());

                i++) {

            candidates.add(
                    impactCandidate(
                            impactCandidates.get(i),
                            i + 1));
        }

        // LLM에는 담당자 이름이나 업무 원문을 보내지 않는다.
        final var input =
                candidates.stream()

                        .map(candidate ->
                                new RiskMitigationGenerator.Candidate(

                                        candidate.key(),
                                        candidate.evidence() + switch (candidate.type()) {
                                            case "DELAY" -> "; 서버 확인: 현재 지연 판정과 잔여 부족 공수는 별개이며 대응 효과는 아직 미검증";
                                            case "OVERLOAD" -> "; 서버 확인: 담당자의 전체 배정 업무 합산 부하만 확인됨. 참여 프로젝트 수, 개별 업무 공수 부족 여부, 프로젝트별 기여량은 이 행에서 미확인";
                                            case "IMPACT" -> "; 서버 확인: 일정 영향 지표는 예상치이며 실제 지연 발생과 다름. 자체 추가 예상 지연과 전체 선행 예상 영향은 별개이며 특정 선행 업무의 단독 기여량 미확인";
                                            default -> "";
                                        },
                                        candidate.fallbackAction(),
                                        candidate.assumption(), candidate.facts()))

                        .toList();

        final var generated =
                generator.generate(input);

        final List<Recommendation> recommendations =
                new ArrayList<>();

        for (int i = 0; i < candidates.size(); i++) {

            final Candidate candidate =
                    candidates.get(i);

            final var suggestion =
                    generated.suggestions().get(i);

            recommendations.add(

                    new Recommendation(

                            candidate.type(),
                            candidate.priority(),
                            candidate.targetId(),

                            candidate.judgment(),
                            candidate.evidence(),

                            suggestion.action(),
                            suggestion.assumption()));
        }

        final String sourceUrl =
                "/api/projects/" + projectId
                        + "/risk-score?snapshotId="
                        + selectedSnapshotId
                        + "&includeTasks=true";

        return new Response(

                projectId,
                selectedSnapshotId,

                score.baseDate(),
                score.riskScore(),

                generated.source(),
                sourceUrl,

                delayCandidates.size(),
                overloadCandidates.size(),
                impactCandidates.size(),

                List.copyOf(recommendations));
    }

    private static String signCode(String name, Number value) {
        if (value == null) return name + "_UNKNOWN";
        int sign = new java.math.BigDecimal(value.toString()).signum();
        return name + (sign > 0 ? "_POSITIVE" : sign < 0 ? "_NEGATIVE" : "_ZERO");
    }

    /**
     * 일정 지연 대응 후보.
     */
    private Candidate delayCandidate(
            final RiskTaskDetailResponse task,
            final int priority) {

        final String evidence =
                "판정: " + task.delayJudgment()

                        + ", 계획 대비 진척률 차이(D05): "
                        + task.d05() + "%p"

                        + ", 실제 진척률: "
                        + task.d04().add(task.d05()).stripTrailingZeros().toPlainString() + "%"

                        + ", 완료 환산 공수(D06): "
                        + task.d06().stripTrailingZeros().toPlainString() + "MD"

                        + ", 남은 공수(D07): "
                        + task.d07() + "MD"

                        + ", 가용 공수(D08): "
                        + task.d08() + "MD"

                        + ", 부족 공수(D09): "
                        + task.d09() + "MD"

                        + ", 마감 경과일(D11): "
                        + task.d11() + "영업일";

        final String action =
                switch (task.delayJudgment()) {

                    case DELAY_OCCURRED ->

                            "미완료 업무의 잔여 공수를 확인하고 "
                                    + "완료 예정일 및 복구 계획을 검토하세요.";

                    case DELAY_RISK ->

                            "부족 공수를 확인하고 "
                                    + "인력 지원 또는 업무 일정 조정을 검토하세요.";

                    case PROGRESS_BEHIND ->

                            "현재 진척률을 확인하고 "
                                    + "계획 대비 진행 부진 원인을 점검하세요.";

                    default ->

                            "현재 업무 진행 상태를 확인하세요.";
                };

        return new Candidate(

                "DELAY",
                priority,
                task.taskId(),

                task.delayJudgment().name(),

                evidence,
                action,

                "최신 진척률과 잔여 공수를 확인해야 합니다.",
                List.of("DELAY_JUDGMENT_" + task.delayJudgment().name(),
                        signCode("TASK_SHORTAGE", task.d09()), signCode("PROGRESS_GAP", task.d05()),
                        signCode("OVERDUE_DAYS", task.d11())));
    }

    /**
     * 업무 과부하 대응 후보.
     */
    private Candidate overloadCandidate(
            final PersonLoadResult person,
            final int priority,
            final RiskAnalysisPeriod period,
            final LocalDate baseDate) {

        final String loadRate =
                person.w04() == null

                        ? "가용 공수 부족으로 산정 불가"

                        : person.w04() + "%";

        final String evidence =
                "분석 범위: " + period.startDate() + " ~ " + period.endDate()
                        + " (" + period.workdayCount(baseDate) + "영업일)"

                        + ", 참여 프로젝트 업무 합산"

                        + ", 필요 공수(W01): "
                        + person.w01() + "MD"

                        + ", 가용 공수(W02): "
                        + person.w02() + "MD"

                        + ", 초과 공수(W03): "
                        + person.w03() + "MD"

                        + ", 부하율(W04): "
                        + loadRate;

        return new Candidate(

                "OVERLOAD",
                priority,
                person.personId(),

                person.judgment().name(),

                evidence,

                "담당자의 전체 배정 일정을 확인하고 다른 인력에게 업무를 분담하거나 일정 조정이 가능한지 검토하세요.",

                "다른 인력의 투입 가능 시간과 조정할 업무의 마감 조건을 확인해야 합니다.",
                List.of("OVERLOAD_JUDGMENT_" + person.judgment().name(),
                        signCode("EXCESS_WORK", person.w03()),
                        person.w04() == null ? "LOAD_RATE_UNKNOWN" : "LOAD_RATE_KNOWN",
                        "COMBINED_PERSON_LOAD"));
    }

    /**
     * 일정 영향도 대응 후보.
     */
    private Candidate impactCandidate(
            final RiskTaskDetailResponse task,
            final int priority) {

        final String evidence =
                "일정 영향 예상치. 현재 지연 판정: " + task.delayJudgment()
                        + ", 마감 경과일(D11): " + task.d11() + "영업일"
                        + ", 영향 범위: " + task.impactStatus()

                        + ", 지연 원인 판정: "
                        + task.impactCause()

                        + ", 예상 지연(I03): "
                        + task.i03() + "영업일"

                        + ", 선행 업무 예상 영향(I05): "
                        + task.i05() + "영업일"

                        + ", 영향 후행 업무(I06): "
                        + task.i06() + "건"

                        + ", 영향 마일스톤(I07): "
                        + task.i07() + "건"

                        + ", 프로젝트 종료일 예상 초과(I12): "
                        + task.i12() + "영업일"

                        + ", 자체 추가 예상 지연(I14): "
                        + task.i14() + "영업일";

        final String action;

        if (task.i14() > 0) {

            action =
                    "해당 업무의 예상 지연을 줄일 수 있도록 "
                            + "잔여 업무 및 공수 확보 방안을 검토하세요.";

        } else {

            action =
                    "앞선 업무의 완료 전망을 우선 확인하고 "
                            + "후행 업무 및 마일스톤의 일정을 검토하세요.";
        }

        return new Candidate(

                "IMPACT",
                priority,
                task.taskId(),

                task.impactStatus().name(),

                evidence,
                action,

                "선후행 관계와 승인 기준 일정을 확인해야 합니다.",
                List.of("IMPACT_STATUS_" + task.impactStatus().name(),
                        signCode("INBOUND_DELAY", task.i05()), signCode("OWN_ADDITIONAL_DELAY", task.i14()),
                        signCode("PROJECT_END_OVERRUN", task.i12()),
                        "DELAY_JUDGMENT_" + task.delayJudgment().name(), signCode("OVERDUE_DAYS", task.d11())));
    }
}
