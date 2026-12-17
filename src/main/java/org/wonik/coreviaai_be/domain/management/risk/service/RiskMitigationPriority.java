package org.wonik.coreviaai_be.domain.management.risk.service;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;

import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskTaskDetailResponse;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.DelayJudgment;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactStatus;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.PersonLoadResult;

/**
 * 리스크 분석 결과에 대한 대응 우선순위 선정.
 * 기존 리스크 판정 및 위험 점수는 변경하지 않는다.
 */
public final class RiskMitigationPriority {

    private static final Comparator<BigDecimal> DESC_NULL_FIRST =
            Comparator.nullsFirst(Comparator.reverseOrder());

    private RiskMitigationPriority() {
    }

    /**
     * 1. 일정 지연 감지 대응 우선순위
     */
    public static List<RiskTaskDetailResponse> delay(
            final List<RiskTaskDetailResponse> tasks) {

        return tasks.stream()
                .filter(task -> delayRank(task.delayJudgment()) < 3)
                .sorted(Comparator
                        .comparingInt((RiskTaskDetailResponse task) ->
                                delayRank(task.delayJudgment()))
                        .thenComparing(RiskMitigationPriority::compareDelay)
                        .thenComparingLong(RiskTaskDetailResponse::taskId))
                .toList();
    }

    private static int delayRank(final DelayJudgment judgment) {

        return switch (judgment) {
            case DELAY_OCCURRED -> 0;
            case DELAY_RISK -> 1;
            case PROGRESS_BEHIND -> 2;
            default -> 3;
        };
    }

    private static int compareDelay(
            final RiskTaskDetailResponse a,
            final RiskTaskDetailResponse b) {

        return switch (a.delayJudgment()) {

            // D11: 마감 경과일이 큰 업무 우선
            case DELAY_OCCURRED ->
                    Integer.compare(b.d11(), a.d11());

            // D10: 잔여 공수 부하율이 높은 업무 우선
            // 동률이면 D09: 공수 부족량이 큰 업무 우선
            case DELAY_RISK -> {
                int rate = DESC_NULL_FIRST.compare(a.d10(), b.d10());

                yield rate != 0
                        ? rate
                        : b.d09().compareTo(a.d09());
            }

            // D05: 계획 대비 진척률 차이가 작은 업무 우선
            case PROGRESS_BEHIND ->
                    a.d05().compareTo(b.d05());

            default -> 0;
        };
    }

    /**
     * 2. 업무 과부하 감지 대응 우선순위.
     * 담당자 데이터의 조회 권한은 호출 계층에서 검증한다.
     */
    public static List<PersonLoadResult> overload(
            final List<PersonLoadResult> persons) {

        return persons.stream()

                // 과부하 위험 담당자만 선정
                .filter(person ->
                        person.judgment()
                                == OverloadJudge.Judgment.OVERLOAD_RISK)

                .sorted(Comparator

                        // W04: 업무 부하율 내림차순
                        .comparing(
                                PersonLoadResult::w04,
                                DESC_NULL_FIRST)

                        // W03: 초과 공수 내림차순
                        .thenComparing(
                                PersonLoadResult::w03,
                                Comparator.reverseOrder())

                        // 동률이면 담당자 ID 순
                        .thenComparingLong(PersonLoadResult::personId))

                .toList();
    }

    /**
     * 3. 일정 영향도 분석 대응 우선순위
     */
    public static List<RiskTaskDetailResponse> impact(
            final List<RiskTaskDetailResponse> tasks) {

        return tasks.stream()

                // 일정 영향이 있는 업무만 선정
                .filter(task ->
                        task.impactStatus() != ImpactStatus.NONE)

                // 완료 업무는 대응 대상에서 제외
                .filter(task ->
                        task.delayJudgment() != DelayJudgment.COMPLETED)

                .sorted(Comparator

                        // 영향 범위 우선순위
                        .comparingInt((RiskTaskDetailResponse task) ->
                                impactRank(task.impactStatus()))

                        // I14: 자체 추가 지연 후보 우선
                        .thenComparingInt(task ->
                                task.i14() > 0 ? 0 : 1)

                        // 영향 범위별 핵심 지표 내림차순
                        .thenComparing(Comparator
                                .comparingInt(RiskMitigationPriority::scopeValue)
                                .reversed())

                        // 자체 추가 지연일 내림차순
                        .thenComparing(Comparator
                                .comparingInt(RiskTaskDetailResponse::i14)
                                .reversed())

                        // 영향 마일스톤 수 내림차순
                        .thenComparing(Comparator
                                .comparingInt(RiskTaskDetailResponse::i07)
                                .reversed())

                        // 영향 후행 업무 수 내림차순
                        .thenComparing(Comparator
                                .comparingInt(RiskTaskDetailResponse::i06)
                                .reversed())

                        // 동률이면 업무 ID 순
                        .thenComparingLong(RiskTaskDetailResponse::taskId))

                .toList();
    }

    /**
     * 영향 범위별 우선순위
     */
    private static int impactRank(final ImpactStatus status) {

        return switch (status) {
            case PROJECT_END -> 0;
            case MILESTONE -> 1;
            case SUCCESSOR -> 2;
            case NONE -> 3;
        };
    }

    /**
     * 영향 범위별 비교 지표
     */
    private static int scopeValue(
            final RiskTaskDetailResponse task) {

        return switch (task.impactStatus()) {
            case PROJECT_END -> task.i12();
            case MILESTONE -> task.i07();
            case SUCCESSOR -> task.i06();
            case NONE -> 0;
        };
    }
}