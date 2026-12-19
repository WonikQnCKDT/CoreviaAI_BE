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
            String assumption) {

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
                                        candidate.evidence(),
                                        candidate.fallbackAction(),
                                        candidate.assumption()))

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

                "최신 진척률과 잔여 공수 확인 필요");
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

                "초과 공수를 확인하고 업무 재배분 또는 "
                        + "일정 조정을 검토하세요.",

                "담당자의 전체 배정 업무와 "
                        + "다른 인력의 가용 공수 확인 필요");
    }

    /**
     * 일정 영향도 대응 후보.
     */
    private Candidate impactCandidate(
            final RiskTaskDetailResponse task,
            final int priority) {

        final String evidence =
                "영향 범위: " + task.impactStatus()

                        + ", 지연 원인 판정: "
                        + task.impactCause()

                        + ", 예상 지연(I03): "
                        + task.i03() + "영업일"

                        + ", 선행 업무 영향(I05): "
                        + task.i05() + "영업일"

                        + ", 영향 후행 업무(I06): "
                        + task.i06() + "건"

                        + ", 영향 마일스톤(I07): "
                        + task.i07() + "건"

                        + ", 프로젝트 종료일 초과(I12): "
                        + task.i12() + "영업일"

                        + ", 자체 추가 지연(I14): "
                        + task.i14() + "영업일";

        final String action;

        if (task.i14() > 0) {

            action =
                    "자체 추가 지연을 줄일 수 있도록 "
                            + "잔여 업무 및 공수 확보 방안을 검토하세요.";

        } else {

            action =
                    "선행 업무 지연을 우선 확인하고 "
                            + "후행 업무 및 마일스톤의 일정을 검토하세요.";
        }

        return new Candidate(

                "IMPACT",
                priority,
                task.taskId(),

                task.impactStatus().name(),

                evidence,
                action,

                "선후행 관계와 승인 기준 일정 확인 필요");
    }
}
