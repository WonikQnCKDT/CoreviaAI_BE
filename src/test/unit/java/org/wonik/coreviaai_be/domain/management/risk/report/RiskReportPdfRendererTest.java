package org.wonik.coreviaai_be.domain.management.risk.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;

import org.junit.jupiter.api.Test;

import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskDashboardSummary;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskScoreHistoryResponse;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskScoreResponse;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskTaskDetailResponse;

import org.wonik.coreviaai_be.domain.management.risk.engine.judge.DelayJudgment;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactCause;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactStatus;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;

import org.wonik.coreviaai_be.domain.management.risk.engine.result.PersonLoadResult;

import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.Assessment;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.Candidate;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.EvaluationStatus;
import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskMitigationEvaluator.RankedResponse;

import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.Change;
import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.ChangeType;

import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationRecommendationService.RecommendationView;

import org.wonik.coreviaai_be.domain.management.risk.service.RiskScenarioService.ScenarioView;

import org.wonik.coreviaai_be.domain.management.risk.service.RiskSimulationService.AnalysisSide;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskSimulationService.SimulationView;

class RiskReportPdfRendererTest {

    @Test
    void resolvesKoreanParticlesAfterRestoringAliasesWithoutCallingLlm() {
        var names = java.util.Map.of(
                "TASK_A", "A API 개발",
                "TASK_B", "B 화면 연동",
                "TASK_C", "자료 조사",
                "TASK_D", "API",
                "PERSON_A", "creator01 이름",
                "PERSON_B", "김예지",
                "OPTION_A", "단독 대안 전체 순위 1 (A API 개발)");
        assertThat(RiskReportPdfRenderer.resolveAdvisoryAliases(
                "TASK_A는 TASK_B와 연결됩니다. PERSON_A가 확인하고 PERSON_B은 검토합니다.", names))
                .isEqualTo("A API 개발은 B 화면 연동과 연결됩니다. creator01 이름이 확인하고 김예지는 검토합니다.");
        assertThat(RiskReportPdfRenderer.resolveAdvisoryAliases(
                "TASK_B를 TASK_A으로 연결하고 TASK_C을 확인합니다. OPTION_A는 검토합니다.", names))
                .isEqualTo("B 화면 연동을 A API 개발로 연결하고 자료 조사를 확인합니다. 단독 대안 전체 순위 1 (A API 개발)은 검토합니다.");
        assertThat(RiskReportPdfRenderer.resolveAdvisoryAliases(
                "TASK_A에서 PERSON_A의 계획을 확인합니다. TASK_D은 검토합니다.", names))
                .isEqualTo("A API 개발에서 creator01 이름의 계획을 확인합니다. API 업무는 검토합니다.");
        assertThat(RiskReportPdfRenderer.resolveAdvisoryAliases(
                "TASK_A와 TASK_B를 검토하고 TASK_C과 연결합니다. PERSON_A로도 확인합니다.", names))
                .isEqualTo("A API 개발과 B 화면 연동을 검토하고 자료 조사와 연결합니다. creator01 이름으로도 확인합니다.");
        assertThat(RiskReportPdfRenderer.resolveAdvisoryAliases(
                "TASK_A 이외의 업무와 이름은 변경하지 않습니다.", names))
                .isEqualTo("A API 개발 이외의 업무와 이름은 변경하지 않습니다.");
    }

    private static final Long PROJECT_ID = 1L;

    private static final Long SNAPSHOT_ID = 101L;

    private static final LocalDate BASE_DATE =
            LocalDate.of(2026, 12, 9);

    private static final LocalDate START_DATE =
            LocalDate.of(2026, 12, 10);

    private static final LocalDate END_DATE =
            LocalDate.of(2026, 12, 16);

    private static final LocalDate PLANNED_END =
            LocalDate.of(2026, 12, 18);

    private static final LocalDate EXPECTED_END =
            LocalDate.of(2026, 12, 21);

    private static final Instant CALCULATED_AT =
            Instant.parse("2026-12-09T09:30:00Z");

    private final RiskReportPdfRenderer renderer =
            new RiskReportPdfRenderer();

    @Test
    void scoreGradesHaveExplicitBoundaries() {
        assertThat(RiskReportPdfRenderer.grade(null)).isEqualTo("미산정");
        assertThat(RiskReportPdfRenderer.grade(0)).isEqualTo("안전");
        assertThat(RiskReportPdfRenderer.grade(1)).isEqualTo("주의");
        assertThat(RiskReportPdfRenderer.grade(29)).isEqualTo("주의");
        assertThat(RiskReportPdfRenderer.grade(30)).isEqualTo("위험");
        assertThat(RiskReportPdfRenderer.grade(100)).isEqualTo("위험");
    }

    @Test
    void historyConnectsOnlyComparableAnalysisWindows() {
        var first = history(98L, 30, BASE_DATE.minusDays(1));
        var second = history(99L, 32, BASE_DATE);
        assertThat(RiskReportPdfRenderer.comparable(first, second, true)).isTrue();

        var rollingFirst = org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskAnalysisPeriod
                .defaultFor(first.item().baseDate());
        var rollingSecond = org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskAnalysisPeriod
                .defaultFor(second.item().baseDate());
        first = new RiskReportData.HistoryRow(first.item(), rollingFirst.startDate(), rollingFirst.endDate());
        second = new RiskReportData.HistoryRow(second.item(), rollingSecond.startDate(), rollingSecond.endDate());
        assertThat(RiskReportPdfRenderer.comparable(first, second, true)).isFalse();
        assertThat(RiskReportPdfRenderer.comparable(first, second, false)).isTrue();

        var changed = new RiskReportData.HistoryRow(second.item(),
                second.analysisStartDate(), second.analysisEndDate().plusDays(1));
        assertThat(RiskReportPdfRenderer.comparable(first, changed, false)).isFalse();
    }

    @Test
    void rendersCachedAdviceAndRejectsWrongSnapshot() throws Exception {
        var data = sampleData();
        var rec = data.recommendations();
        var advice = new org.wonik.aiserver.domain.risk.service.RiskMitigationGenerator.ProjectAdvice(
                "NONE", "TASK_A의 잔여 공수를 PERSON_A와 확인합니다.", "대안 비교", "판단 근거",
                "우선 검토 근거", "실제 기술 역량 확인", "TASK_A의 완료 계획을 확인합니다.");
        var view = new org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationProjectAdvisory.View(
                data.snapshotId(), "READY", "LLM", advice,
                java.util.Map.of("TASK_A", data.tasks().get(0).taskId()),
                java.util.Map.of("PERSON_A", data.persons().get(0).result().personId()),
                java.util.List.of(), "OPTIONS_AVAILABLE", rec.decisionSupport().diagnostics());
        String markdown=renderer.conclusionMarkdown(data,view);
        assertThat(markdown).contains("결론 — 종합 판단 및 후속 조치", "AI 분석 의견 (LLM", "대안 비교",
                "판단 근거", "우선 검토 근거", "실제 기술 역량 확인", "완료 계획을 확인합니다.", "우선 검토 대안 미선택")
                .doesNotContain("TASK_A","PERSON_A");
        try (var pdf = Loader.loadPDF(renderer.render(data, view))) {
            String text = new PDFTextStripper().getText(pdf);
            assertThat(text).contains("AI 분석 의견 (LLM)", "잔여 공수", "완료 계획을 확인합니다.")
                    .doesNotContain("TASK_A", "PERSON_A");
        }
        var stale = new org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationProjectAdvisory.View(
                data.snapshotId() + 1, "READY", "LLM", advice, view.taskRefs(), view.personRefs(),
                view.optionRefs(), view.candidateAvailability(), view.candidateDiagnostics());
        assertThat(renderer.conclusionMarkdown(data,stale))
                .contains("재사용 가능한 검증된 LLM 의견이 확인되지 않았습니다.", "PM 후속 조치")
                .doesNotContain("대안 비교","완료 계획을 확인합니다.");
        try (var pdf = Loader.loadPDF(renderer.render(data, stale))) {
            assertThat(new PDFTextStripper().getText(pdf)).doesNotContain("AI 분석 의견 (LLM)");
        }
    }

    /**
     * 실제 보고서 PDF 생성 및 주요 정보 검증.
     */
    @Test
    void generatesCompleteRiskReport() throws Exception {

        final byte[] bytes =
                renderer.render(sampleData());

        assertThat(bytes.length)
                .isPositive();

        try (PDDocument document =
                Loader.loadPDF(bytes)) {

            assertThat(new PDFTextStripper().getText(document))
                    .contains("AI 리스크 분석 보고서", "목차", "3. 후속 조치");

            final String content =
                    new PDFTextStripper()
                            .getText(document);

            assertThat(content)
                    .contains(
                            "CoreviaAI",
                            "AI 리스크 분석 보고서",
                            "프로젝트 위험 점수",
                            "대응 우선순위",
                            "프로젝트 위험 점수 추이",
                            "구성원별 확인 사항",
                            "일정 지연 감지",
                            "업무 과부하 감지",
                            "일정 영향도 분석",
                            "리스크 개선 방안",
                            "리스크 개선 시나리오",
                            "후속 조치");

            assertThat(content).doesNotContain("W01 필요", "W02 가용", "보고서 해석 기준", "4. 분석 기준 및 참고 사항");
            assertThat(content)
                    .contains(
                            "API 개발",
                            "개발자 1",
                            "개발자 2",
                            "33점 감소",
                            "인력 지원 시나리오");

            // The TOC must refer to the actual physical page, including cover and contents.
            var stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            stripper.setStartPage(1);
            stripper.setEndPage(1);
            assertThat(stripper.getText(document)).contains("AI 리스크 분석 보고서");
            stripper.setStartPage(2);
            stripper.setEndPage(2);
            String contents = stripper.getText(document);
            assertThat(contents).contains("목차");
            var chapters = List.of("I. 서론 - 프로젝트 종합 현황",
                    "1. 프로젝트 위험 점수", "2. 대응 우선순위", "3. 프로젝트 위험 점수 추이",
                    "II. 본론 - 세부 리스크 분석 결과", "1. 일정 지연 감지", "2. 업무 과부하 감지", "3. 일정 영향도 분석",
                    "4. 구성원별 확인 사항", "5. 리스크 개선 방안", "6. 리스크 개선 시나리오",
                    "III. 결론 - 종합 판단 및 후속 조치", "1. 종합 분석 의견",
                    "2. 권고 대응안", "3. 후속 조치");
            for (String chapter : chapters) {
                int foundPage = 0;
                int occurrences = 0;
                for (int page = 3; page <= document.getNumberOfPages(); page++) {
                    stripper.setStartPage(page);
                    stripper.setEndPage(page);
                    if (stripper.getText(document).contains(chapter)) {
                        if (foundPage == 0) foundPage = page;
                        occurrences++;
                    }
                }
                assertThat(foundPage).as(chapter).isPositive();
                assertThat(occurrences).as("chapter repeated on continuation: %s", chapter).isEqualTo(1);
                assertThat(contents).containsPattern(java.util.regex.Pattern.quote(chapter)
                        + "\\s+" + String.format("%02d", foundPage));
            }

            // 실제 모든 페이지를 이미지로 렌더링하여
            // PDF 페이지 출력 가능 여부를 확인한다.
            final PDFRenderer pdfRenderer =
                    new PDFRenderer(document);

            for (int i = 0;
                    i < document.getNumberOfPages();
                    i++) {

                final var image =
                        pdfRenderer.renderImageWithDPI(
                                i,
                                72);

                assertThat(image.getWidth())
                        .isPositive();

                assertThat(image.getHeight())
                        .isPositive();

                // RGB anti-aliasing may create neutral shades; only chromatic pixels are checked.
                for (int y = 0; y < image.getHeight(); y += 3) {
                    for (int x = 0; x < image.getWidth(); x += 3) {
                        int rgb = image.getRGB(x, y);
                        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
                        int max = Math.max(r, Math.max(g, b));
                        int min = Math.min(r, Math.min(g, b));
                        if (max - min > 24) {
                            assertThat(b).as("blue/cyan/purple at page %s (%s,%s)", i + 1, x, y)
                                    .isLessThanOrEqualTo(Math.max(r, g));
                        }
                    }
                }
                image.flush();
            }
        }
    }

    /**
     * 디자인 검토용 PDF 파일을 생성한다.
     *
     * build 디렉터리의 테스트 산출물이므로
     * 실제 프로젝트 분석 결과는 변경하지 않는다.
     */
    @Test
    void createsPreviewPdfFile() throws Exception {

        final byte[] bytes =
                renderer.render(sampleData());

        final Path directory =
                Path.of(
                        "build",
                        "reports",
                        "risk-report");

        Files.createDirectories(directory);

        final Path file =
                directory.resolve(
                        "CoreviaAI_Risk_Report_Preview.pdf");

        Files.write(
                file,
                bytes);

        assertThat(file)
                .exists()
                .isRegularFile();

        assertThat(Files.size(file))
                .isPositive();

        try (PDDocument document =
                Loader.loadPDF(
                        file.toFile())) {

            assertThat(new PDFTextStripper().getText(document))
                    .contains("AI 리스크 분석 보고서", "목차", "3. 후속 조치");
        }

        System.out.println(
                "PDF preview: "
                        + file.toAbsolutePath());
    }

    /**
     * 기준 계획이 없어 위험 점수를 산정하지
     * 못한 경우에도 보고서를 생성할 수 있어야 한다.
     */
    @Test
    void generatesReportWithoutCalculatedScore()
            throws Exception {

        final RiskReportData data =
                emptyData(null);

        final byte[] bytes =
                renderer.render(data);

        try (PDDocument document =
                Loader.loadPDF(bytes)) {

            final String content =
                    new PDFTextStripper()
                            .getText(document);

            assertThat(content)
                    .contains(
                            "산정 불가",
                            "정량적 대응안 조회 결과 없음");

            assertThat(document.getNumberOfPages())
                    .isPositive();
            assertThat(content).contains("목차", "3. 후속 조치");
        }
    }

    /**
     * 실제 0점은 미산정 점수와 구분한다.
     */
    @Test
    void preservesActualZeroScore()
            throws Exception {

        final RiskReportData data =
                emptyData(0);

        final byte[] bytes =
                renderer.render(data);

        try (PDDocument document =
                Loader.loadPDF(bytes)) {

            final String content =
                    new PDFTextStripper()
                            .getText(document);

            assertThat(content)
                    .contains("/ 100점");

            assertThat(content)
                    .doesNotContain("산정 불가");
        }
    }

    /**
     * 업무가 많고 업무명이 길어져도
     * 보고서 페이지가 자동으로 추가되어야 한다.
     */
    @Test
    void supportsLargeTaskLists()
            throws Exception {

        final RiskReportData original =
                sampleData();

        final List<RiskReportData.TaskRow> tasks =
                new ArrayList<>();

        for (int i = 1; i <= 80; i++) {

            tasks.add(
                    new RiskReportData.TaskRow(
                            task(
                                    1000L + i,
                                    true),

                            "업무-" + i
                                    + " 업무포털 사용자 권한 및 "
                                    + "시스템 관리 기능 개선 작업",

                            List.of("개발자 1"),

                            PLANNED_END));
        }

        final RiskReportData large =
                new RiskReportData(
                        original.projectId(),
                        original.projectName(),
                        original.score(),
                        original.analysisStartDate(),
                        original.analysisEndDate(),
                        original.projectPlannedEnd(),
                        original.projectExpectedEnd(),
                        original.projectDelayDays(),
                        true,
                        original.history(),
                        tasks,
                        original.persons(),
                        null,
                        List.of(),
                        0);

        final byte[] bytes =
                renderer.render(large);

        try (PDDocument document =
                Loader.loadPDF(bytes)) {

            assertThat(document.getNumberOfPages())
                    .isGreaterThan(1);

            final String content =
                    new PDFTextStripper()
                            .getText(document);

            // Match complete IDs so that e.g. 업무-10 cannot stand in for 업무-1.
            for (int i = 1; i <= tasks.size(); i++) {
                assertThat(content).as("missing task %s", i)
                        .containsPattern("업무-" + i + "(?![0-9])");
            }
        }
    }

    /**
     * 디자인 및 렌더링 검증용 샘플 데이터.
     *
     * 실제 리스크 엔진의 계산 검증과는 별개로
     * 보고서 출력 구조를 검사하기 위한 고정 데이터다.
     */
    private RiskReportData sampleData() {

        final var apiTask =
                task(11L, true);

        final var screenTask =
                task(12L, false);

        final List<RiskReportData.TaskRow> tasks =
                List.of(

                        new RiskReportData.TaskRow(
                                apiTask,
                                "API 개발",
                                List.of("개발자 1"),
                                BASE_DATE.plusDays(2)),

                        new RiskReportData.TaskRow(
                                screenTask,
                                "화면 연동",
                                List.of("개발자 2"),
                                BASE_DATE.plusDays(6)));

        final List<RiskReportData.PersonRow> people =
                List.of(

                        new RiskReportData.PersonRow(

                                new PersonLoadResult(
                                        201L,
                                        bd("5.8"),
                                        bd("5"),
                                        bd("0.8"),
                                        bd("116"),
                                        OverloadJudge.Judgment.OVERLOAD_RISK),

                                "개발자 1"),

                        new RiskReportData.PersonRow(

                                new PersonLoadResult(
                                        202L,
                                        bd("2"),
                                        bd("5"),
                                        bd("-3"),
                                        bd("40"),
                                        OverloadJudge.Judgment.NORMAL),

                                "개발자 2"));

        final RiskScoreResponse.Basis basis =
                new RiskScoreResponse.Basis(

                        "RISK-SCORE-V1",
                        "V1",

                        PLANNED_END,

                        2,
                        2,
                        1,

                        0,
                        1,
                        0,
                        1,

                        bd("116"),

                        1,
                        1,
                        1,

                        bd("8"),
                        bd("6"),
                        bd("26"));

        final RiskDashboardSummary summary =
                new RiskDashboardSummary(
                        SNAPSHOT_ID,
                        BASE_DATE,
                        CALCULATED_AT,
                        "TEST-V1",
                        40,

                        2,

                        0,
                        1,
                        0,
                        1,
                        0,

                        1L,

                        1,
                        0,
                        0,

                        PLANNED_END,
                        EXPECTED_END,

                        1);

        final RiskScoreResponse score =
                new RiskScoreResponse(
                        PROJECT_ID,
                        SNAPSHOT_ID,
                        BASE_DATE,
                        CALCULATED_AT,
                        "TEST-V1",
                        40,
                        basis,
                        summary,
                        List.of(
                                apiTask,
                                screenTask));

        final List<RiskReportData.HistoryRow> history =
                List.of(

                        history(
                                98L,
                                30,
                                BASE_DATE.minusDays(3)),

                        history(
                                99L,
                                32,
                                BASE_DATE.minusDays(2)),

                        history(
                                100L,
                                33,
                                BASE_DATE.minusDays(1)),

                        history(
                                SNAPSHOT_ID,
                                40,
                                BASE_DATE));

        final Change support =
                new Change(
                        ChangeType.SUPPORT,
                        11L,
                        Set.of(202L),
                        bd("2"),
                        START_DATE,
                        null,
                        null,
                        null,
                        null);

        final Candidate candidate =
                new Candidate(
                        "SUPPORT-11-202",
                        "지원 인력 투입 2 MD",
                        List.of(support));

        final Assessment assessment =
                new Assessment(
                        candidate,

                        EvaluationStatus.IMPROVED,

                        ImpactStatus.PROJECT_END,

                        bd("40"),
                        bd("7"),
                        bd("33"),

                        40,
                        7,
                        33,

                        EXPECTED_END,
                        PLANNED_END,

                        1,
                        0);

        final RecommendationView recommendation =
                new RecommendationView(
                        SNAPSHOT_ID,
                        PROJECT_ID,
                        BASE_DATE,
                        START_DATE,
                        END_DATE,

                        "V1",
                        "TEST-V1",

                        40,
                        bd("40"),

                        EXPECTED_END,
                        1,

                        true,
                        1,
                        false,

                        List.of(
                                new RankedResponse(
                                        1,
                                        assessment)));

        final AnalysisSide before =
                new AnalysisSide(
                        40,
                        bd("40"),

                        PLANNED_END,
                        EXPECTED_END,

                        1,

                        0,
                        1,
                        0,
                        1,

                        1,
                        1,

                        null,

                        List.of(),
                        List.of());

        final AnalysisSide after =
                new AnalysisSide(
                        7,
                        bd("7"),

                        PLANNED_END,
                        PLANNED_END,

                        0,

                        0,
                        0,
                        1,
                        0,

                        0,
                        0,

                        null,

                        List.of(),
                        List.of());

        final SimulationView simulation =
                new SimulationView(
                        SNAPSHOT_ID,
                        PROJECT_ID,
                        BASE_DATE,
                        START_DATE,
                        END_DATE,

                        "V1",
                        "TEST-V1",

                        List.of(support),

                        before,
                        after,

                        bd("33"),
                        33);

        final ScenarioView scenario =
                new ScenarioView(
                        301L,
                        PROJECT_ID,
                        SNAPSHOT_ID,

                        "인력 지원 시나리오",

                        201L,
                        CALCULATED_AT,

                        simulation);

        return new RiskReportData(
                PROJECT_ID,

                "사내 업무포털 고도화",

                score,

                START_DATE,
                END_DATE,

                PLANNED_END,
                EXPECTED_END,

                1,
                true,

                history,
                tasks,
                people,

                recommendation,

                List.of(scenario),

                1);
    }

    /**
     * 업무별 분석 결과 샘플.
     */
    private RiskTaskDetailResponse task(
            final Long taskId,
            final boolean risk) {

        return new RiskTaskDetailResponse(
                taskId,

                risk
                        ? DelayJudgment.DELAY_RISK
                        : DelayJudgment.NORMAL,

                risk
                        ? ImpactStatus.PROJECT_END
                        : ImpactStatus.NONE,

                risk
                        ? ImpactCause.SELF_DELAY
                        : ImpactCause.NO_DELAY,

                // D01 ~ D03
                10,
                2,
                8,

                // D04 ~ D10
                bd("80"),
                risk ? bd("-40") : BigDecimal.ZERO,
                risk ? bd("40") : bd("80"),
                bd("4"),
                bd("2"),
                risk ? bd("2") : BigDecimal.ZERO,
                risk ? bd("200") : bd("100"),

                // D11
                0,

                false,

                // I01 ~ I03
                4,

                risk
                        ? EXPECTED_END
                        : PLANNED_END,

                risk ? 1 : 0,

                // I05
                0,

                // I06, I07
                risk ? 1 : 0,
                risk ? 1 : 0,

                // I12, I14
                risk ? 1 : 0,
                risk ? 1 : 0);
    }

    private RiskReportData.HistoryRow history(
            final Long id,
            final Integer score,
            final LocalDate baseDate) {

        return new RiskReportData.HistoryRow(

                new RiskScoreHistoryResponse.Item(
                        id,
                        baseDate,

                        CALCULATED_AT.plusSeconds(
                                java.time.temporal.ChronoUnit.DAYS
                                        .between(
                                                BASE_DATE,
                                                baseDate)
                                        * 86400),

                        score,
                        "V1",
                        "RISK-SCORE-V1",
                        "TEST-V1"),

                START_DATE,
                END_DATE);
    }

    /**
     * 미산정 또는 위험 없는 분석 결과.
     */
    private RiskReportData emptyData(
            final Integer riskScore) {

        final RiskScoreResponse.Basis basis =
                riskScore == null

                        ? null

                        : new RiskScoreResponse.Basis(
                                "RISK-SCORE-V1",
                                "V1",
                                PLANNED_END,

                                0,
                                0,
                                0,

                                0,
                                0,
                                0,
                                0,

                                BigDecimal.ZERO,

                                0,
                                0,
                                0,

                                BigDecimal.ZERO,
                                BigDecimal.ZERO,
                                BigDecimal.ZERO);

        final RiskDashboardSummary summary =
                new RiskDashboardSummary(
                        SNAPSHOT_ID,
                        BASE_DATE,
                        CALCULATED_AT,
                        "TEST-V1",
                        riskScore,

                        0,

                        0,
                        0,
                        0,
                        0,
                        0,

                        0L,

                        0,
                        0,
                        0,

                        PLANNED_END,
                        PLANNED_END,

                        0);

        final RiskScoreResponse score =
                new RiskScoreResponse(
                        PROJECT_ID,
                        SNAPSHOT_ID,
                        BASE_DATE,
                        CALCULATED_AT,
                        "TEST-V1",
                        riskScore,
                        basis,
                        summary,
                        List.of());

        return new RiskReportData(
                PROJECT_ID,
                "리스크 보고서 테스트",

                score,

                START_DATE,
                END_DATE,

                PLANNED_END,
                PLANNED_END,

                0,
                true,

                List.of(
                        history(
                                SNAPSHOT_ID,
                                riskScore,
                                BASE_DATE)),

                List.of(),
                List.of(),

                null,

                List.of(),

                0);
    }

    private static BigDecimal bd(
            final String value) {

        return new BigDecimal(value);
    }
}
