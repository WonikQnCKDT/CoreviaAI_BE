package org.wonik.coreviaai_be.domain.management.risk.report;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskScoreHistoryResponse;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskScoreResponse;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskTaskDetailResponse;

import org.wonik.coreviaai_be.domain.management.risk.engine.result.PersonLoadResult;

import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationRecommendationService.RecommendationView;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskScenarioService.ScenarioView;

/**
 * 리스크 분석 PDF 보고서의 출력 데이터.
 *
 * 기존 리스크 분석 결과 및 저장된 시나리오를 사용한다.
 * 위험 점수와 판정 결과를 보고서에서 다시 계산하지 않는다.
 *
 * 분석 결과와 업무 표시 정보를 분리하여 관리한다.
 * 원본 분석 입력 JSON은 포함하지 않는다.
 */
public record RiskReportData(

        Long projectId,

        String projectName,

        RiskScoreResponse score,

        LocalDate analysisStartDate,

        LocalDate analysisEndDate,

        LocalDate projectPlannedEnd,

        LocalDate projectExpectedEnd,

        int projectDelayDays,

        boolean manualAnalysis,

        List<HistoryRow> history,

        List<TaskRow> tasks,

        List<PersonRow> persons,

        RecommendationView recommendations,

        List<ScenarioView> scenarios,

        long totalScenarioCount

) {

    public RiskReportData {

        Objects.requireNonNull(projectId, "projectId");

        Objects.requireNonNull(score, "score");

        history = List.copyOf(history);

        tasks = List.copyOf(tasks);

        persons = List.copyOf(persons);

        scenarios = List.copyOf(scenarios);
    }

    /**
     * 선택된 분석 결과의 스냅샷 ID.
     */
    public Long snapshotId() {

        return score.snapshotId();
    }

    /**
     * 위험 점수가 실제로 산정되었는지 확인한다.
     *
     * 미산정 점수와 정상 상태의 0점을 구분한다.
     */
    public boolean scoreAvailable() {

        return score.riskScore() != null;
    }

    /**
     * 저장된 승인 계획 버전.
     */
    public String planVersion() {

        return score.scoreBasis() == null
                ? null
                : score.scoreBasis().planVersion();
    }

    /**
     * 위험 점수 이력 및 분석 기간.
     *
     * 서로 다른 분석 기간 또는 승인 계획으로
     * 계산한 점수를 구분할 수 있도록 한다.
     */
    public record HistoryRow(

            RiskScoreHistoryResponse.Item item,

            LocalDate analysisStartDate,

            LocalDate analysisEndDate

    ) {

        public HistoryRow {

            Objects.requireNonNull(item, "item");
        }
    }

    /**
     * 업무별 분석 결과 및 보고서 표시 정보.
     *
     * 위험 판정과 파생지표는 저장된 결과를 사용한다.
     * 업무명 등 표시 정보는 별도로 연결한다.
     */
    public record TaskRow(

            RiskTaskDetailResponse result,

            String taskName,

            List<String> assigneeNames,

            LocalDate plannedEnd

    ) {

        public TaskRow {

            Objects.requireNonNull(result, "result");

            assigneeNames =
                    List.copyOf(assigneeNames);
        }

        public Long taskId() {

            return result.taskId();
        }
    }

    /**
     * 담당자별 과부하 분석 결과.
     *
     * W01: 필요 공수
     * W02: 가용 공수
     * W03: 초과 또는 여유 공수
     * W04: 부하율
     */
    public record PersonRow(

            PersonLoadResult result,

            String personName

    ) {

        public PersonRow {

            Objects.requireNonNull(result, "result");
        }
    }
}