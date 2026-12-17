package org.wonik.coreviaai_be.domain.management.risk.report;

import static org.wonik.coreviaai_be.domain.management.risk.report.RiskReportPdfLayout.*;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.springframework.stereotype.Component;

import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskTaskDetailResponse;

import org.wonik.coreviaai_be.domain.management.risk.engine.judge.DelayJudgment;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.ImpactStatus;
import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;

import org.wonik.coreviaai_be.domain.management.risk.engine.simulation.RiskSimulationEngine.Change;

import org.wonik.coreviaai_be.domain.management.risk.report.RiskReportData.TaskRow;

import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationPriority;

/**
 * AI 리스크 분석 PDF 보고서 생성.
 *
 * 저장된 위험 점수, 파생 지표 및 시뮬레이션 결과를
 * 보고서의 정해진 양식에 출력한다.
 *
 * LLM 호출, 위험 점수 재계산,
 * 실제 업무 데이터 변경은 수행하지 않는다.
 */
@Component
public class RiskReportPdfRenderer {

    private static final DateTimeFormatter SHORT_DATE =
            DateTimeFormatter.ofPattern("MM/dd");

    /**
     * PDF 파일을 메모리에서 생성한다.
     */
    public byte[] render(
            final RiskReportData data) throws IOException {

        Objects.requireNonNull(data, "data");

        try (PDDocument document = new PDDocument();
                ByteArrayOutputStream output =
                        new ByteArrayOutputStream()) {

            document.getDocumentInformation()
                    .setTitle("AI 리스크 분석 보고서");

            document.getDocumentInformation()
                    .setAuthor("CoreviaAI");

            document.getDocumentInformation()
                    .setSubject(data.projectName());

            final RiskReportFonts fonts =
                    RiskReportFonts.load(document);

            try (RiskReportPdfLayout pdf =
                    new RiskReportPdfLayout(
                            document,
                            fonts,
                            data.projectName())) {

                renderOverview(pdf, data);

                renderMemberActions(pdf, data);

                renderDetails(pdf, data);

                renderRecommendations(pdf, data);

                renderScenarios(pdf, data);
            }

            document.save(output);

            return output.toByteArray();
        }
    }

    /**
     * 1. 프로젝트 종합 현황.
     */
    private void renderOverview(
            final RiskReportPdfLayout pdf,
            final RiskReportData data) throws IOException {

        pdf.newPage(
                "AI 리스크 분석 보고서",
                subtitle(data));

        final var summary =
                data.score().summary();

        final long delayCount =
                summary.delayOccurred()
                        + summary.delayRisk()
                        + summary.progressBehind();

        final long impactCount =
                summary.projectEndImpact()
                        + summary.milestoneImpact()
                        + summary.successorImpact();

        final float cardWidth =
                (CONTENT_WIDTH - 16) / 3;

        metricCard(
                pdf,
                MARGIN,
                130,
                cardWidth,
                "지연 신호",
                delayCount + "건",
                delayCount > 0 ? RED : INK);

        metricCard(
                pdf,
                MARGIN + cardWidth + 8,
                130,
                cardWidth,
                "업무 과부하",
                count(summary.overloadedCount(), "명"),
                summary.overloadedCount() != null
                        && summary.overloadedCount() > 0
                        ? AMBER
                        : INK);

        metricCard(
                pdf,
                MARGIN + (cardWidth + 8) * 2,
                130,
                cardWidth,
                "일정 영향도",
                impactCount + "건",
                impactCount > 0 ? AMBER : INK);

        renderScoreCard(pdf, data);

        renderPriorityCard(pdf, data);

        renderHistoryChart(pdf, data);

        pdf.moveTo(659);

        pdf.section("분석 기준 및 참고 사항");

        pdf.paragraph(
                "분석 기간: "
                        + period(
                                data.analysisStartDate(),
                                data.analysisEndDate())
                        + " / 승인 계획: "
                        + value(data.planVersion()),
                MUTED);

        pdf.paragraph(
                "선택한 분석 스냅샷의 저장 결과를 사용합니다. "
                        + "대응 방안과 개선 효과는 가상 조건에 대한 "
                        + "예상값이며 실제 업무 변경을 의미하지 않습니다.",
                MUTED);
    }

    private void metricCard(
            final RiskReportPdfLayout pdf,
            final float x,
            final float y,
            final float width,
            final String label,
            final String metric,
            final Color color) throws IOException {

        pdf.card(
                x,
                y,
                width,
                50,
                WHITE);

        pdf.drawText(
                x + 12,
                y + 17,
                label,
                9,
                false,
                MUTED);

        pdf.drawText(
                x + 12,
                y + 38,
                metric,
                17,
                true,
                color);
    }

    /**
     * 프로젝트 위험 점수 게이지 및 영역별 점수.
     */
    private void renderScoreCard(
            final RiskReportPdfLayout pdf,
            final RiskReportData data) throws IOException {

        final float x = MARGIN;
        final float y = 192;
        final float width = 195;

        pdf.card(
                x,
                y,
                width,
                258,
                WHITE);

        pdf.drawText(
                x + 12,
                y + 20,
                "프로젝트 위험 점수",
                12,
                true,
                INK);

        pdf.gauge(
                x + width / 2,
                y + 95,
                55,
                data.score().riskScore());

        renderScoreDelta(pdf, data, x, y, width);

        final var basis =
                data.score().scoreBasis();

        scoreBar(
                pdf,
                x + 12,
                y + 156,
                width - 24,
                "일정 지연",
                basis == null
                        ? null
                        : basis.delayPoints(),
                30);

        scoreBar(
                pdf,
                x + 12,
                y + 185,
                width - 24,
                "업무 과부하",
                basis == null
                        ? null
                        : basis.loadPoints(),
                25);

        scoreBar(
                pdf,
                x + 12,
                y + 214,
                width - 24,
                "일정 영향도",
                basis == null
                        ? null
                        : basis.impactPoints(),
                45);

        pdf.drawText(
                x + 12,
                y + 249,
                "점수가 높을수록 위험",
                8,
                false,
                MUTED);
    }

    /**
     * 직전 분석과 동일한 비교 기준에서만 표시 점수의 변화량을 표시한다.
     * 직전 점수가 미산정이거나 기준이 달라지면 비교하지 않는다.
     */
    private void renderScoreDelta(
            final RiskReportPdfLayout pdf,
            final RiskReportData data,
            final float x,
            final float y,
            final float width) throws IOException {

        final var rows = data.history();
        int selected = -1;
        for (int i = 0; i < rows.size(); i++) {
            if (Objects.equals(rows.get(i).item().snapshotId(), data.snapshotId())) {
                selected = i;
                break;
            }
        }

        String label = "직전 비교 가능 분석 없음";
        Color foreground = MUTED;
        Color background = BACKGROUND;

        if (data.score().riskScore() != null && selected > 0) {
            final var current = rows.get(selected);
            final var previous = rows.get(selected - 1);
            if (previous.item().riskScore() != null
                    && Objects.equals(current.item().riskScore(), data.score().riskScore())
                    && comparable(previous, current)) {
                final int delta = data.score().riskScore() - previous.item().riskScore();
                if (delta > 0) {
                    label = "직전 분석 대비 " + delta + "점 증가";
                    foreground = AMBER;
                    background = LIGHT_AMBER;
                } else if (delta < 0) {
                    label = "직전 분석 대비 " + (-delta) + "점 감소";
                    foreground = GREEN;
                    background = LIGHT_GREEN;
                } else {
                    label = "직전 분석 대비 변동 없음";
                }
            }
        }

        final float badgeWidth = Math.min(width - 24, pdf.width(label, 8.5f, true) + 12);
        pdf.badge(x + (width - badgeWidth) / 2, y + 119, label,
                width - 24, foreground, background);
    }

    private void scoreBar(
            final RiskReportPdfLayout pdf,
            final float x,
            final float y,
            final float width,
            final String label,
            final BigDecimal value,
            final int maximum) throws IOException {

        pdf.drawText(
                x,
                y,
                label,
                9,
                false,
                INK);

        pdf.drawRightText(
                x + width,
                y,
                decimal(value)
                        + " / "
                        + maximum
                        + "점",
                9,
                true,
                INK,
                90);

        pdf.progressBar(
                x,
                y + 5,
                width,
                5,
                value == null
                        ? Double.NaN
                        : value.doubleValue(),
                maximum,
                BLUE);
    }

    /**
     * 검증된 대응 방안의 상위 3개 표시.
     *
     * 정량적 추천 결과가 없는 경우
     * 기존 유형별 대응 우선순위를 활용한다.
     */
    private void renderPriorityCard(
            final RiskReportPdfLayout pdf,
            final RiskReportData data) throws IOException {

        final float x = MARGIN + 207;
        final float y = 192;

        final float width =
                CONTENT_WIDTH - 207;

        pdf.card(
                x,
                y,
                width,
                258,
                WHITE);

        pdf.drawText(
                x + 12,
                y + 20,
                "대응 우선순위",
                12,
                true,
                INK);

        final boolean delayed =
                data.projectDelayDays() > 0;

        pdf.fillRect(
                x + 12,
                y + 31,
                width - 24,
                43,
                data.projectExpectedEnd() == null ? BACKGROUND
                        : delayed ? LIGHT_AMBER : LIGHT_GREEN);

        final String forecast =
                data.projectExpectedEnd() == null
                        ? "예상 종료일 산정 불가"
                        : delayed
                                ? "프로젝트 종료 "
                                        + data.projectDelayDays()
                                        + "영업일 지연 전망"
                                : "프로젝트 종료일 초과 없음";

        pdf.drawText(
                x + 21,
                y + 48,
                forecast,
                10,
                true,
                data.projectExpectedEnd() == null ? MUTED : delayed ? AMBER : GREEN);

        pdf.drawText(
                x + 21,
                y + 64,
                "계획 "
                        + date(data.projectPlannedEnd())
                        + " / 예상 "
                        + date(data.projectExpectedEnd()),
                9,
                false,
                MUTED);

        final var recommendations =
                data.recommendations();

        if (recommendations != null
                && !recommendations.recommendations().isEmpty()) {

            final var top =
                    recommendations.recommendations()
                            .stream()
                            .limit(3)
                            .toList();

            for (int i = 0; i < top.size(); i++) {

                final var ranked =
                        top.get(i);

                final var assessment =
                        ranked.assessment();

                final float rowY =
                        y + 92 + i * 43;

                pdf.fillRect(
                        x + 12,
                        rowY - 11,
                        20,
                        18,
                        LIGHT_BLUE);

                pdf.drawCenteredText(
                        x + 22,
                        rowY + 2,
                        String.valueOf(ranked.priority()),
                        9,
                        true,
                        BLUE);

                final String target =
                        assessment.candidate().changes()
                                .stream()
                                .map(change ->
                                        taskName(
                                                data,
                                                change.taskId()))
                                .distinct()
                                .collect(Collectors.joining(", "));

                pdf.drawText(
                        x + 40,
                        rowY,
                        pdf.fit(
                                target,
                                10,
                                true,
                                width - 132),
                        10,
                        true,
                        INK);

                pdf.drawRightText(
                        x + width - 12,
                        rowY,
                        reduction(
                                assessment.displayRiskReduction()),
                        9,
                        true,
                        reductionColor(assessment.displayRiskReduction()),
                        85);

                final String description =
                        assessment.candidate().title()
                                + " / 적용 후 "
                                + score(
                                        assessment.displayAfterScore());

                pdf.drawText(
                        x + 40,
                        rowY + 15,
                        pdf.fit(
                                description,
                                9,
                                false,
                                width - 52),
                        9,
                        false,
                        MUTED);

                pdf.line(
                        x + 12,
                        rowY + 24,
                        x + width - 12,
                        rowY + 24,
                        BORDER,
                        0.6f);
            }

            if (top.size() == 1) {
                final var best = top.get(0).assessment();
                final float boxX = x + 12;
                final float boxY = y + 126;
                final float boxWidth = width - 24;
                pdf.roundedRect(boxX, boxY, boxWidth, 104, 6, BACKGROUND, BORDER);
                pdf.drawText(boxX + 12, boxY + 18, "최우선 대응안 적용 시",
                        9, true, MUTED);
                pdf.drawText(boxX + 12, boxY + 46,
                        score(best.displayBeforeScore()) + " -> " + score(best.displayAfterScore()),
                        20, true, INK);
                pdf.drawRightText(boxX + boxWidth - 12, boxY + 46,
                        reduction(best.displayRiskReduction()), 11, true,
                        reductionColor(best.displayRiskReduction()), 100);
                pdf.drawText(boxX + 12, boxY + 69,
                        "예상 종료 " + date(best.beforeExpectedEnd()) + " -> "
                                + date(best.afterExpectedEnd()), 9, false, INK);
                pdf.drawText(boxX + 12, boxY + 89,
                        "종료 지연 " + best.beforeDelayDays() + "일 -> "
                                + best.afterDelayDays() + "일", 9, false, MUTED);
            }

            pdf.drawText(
                    x + 12,
                    y + 249,
                    "예상 감소량은 대응안별 단독 적용 기준",
                    8,
                    false,
                    MUTED);

        } else {

            // 정량 추천이 없을 때 기존 판정별 우선순위 사용
            renderFallbackPriorities(
                    pdf,
                    data,
                    x,
                    y,
                    width);
        }
    }

    private void renderFallbackPriorities(
            final RiskReportPdfLayout pdf,
            final RiskReportData data,
            final float x,
            final float y,
            final float width) throws IOException {

        final var tasks =
                data.tasks()
                        .stream()
                        .map(TaskRow::result)
                        .toList();

        final var delay =
                RiskMitigationPriority.delay(tasks);

        final var impact =
                RiskMitigationPriority.impact(tasks);

        final var overload =
                RiskMitigationPriority.overload(
                        data.persons()
                                .stream()
                                .map(
                                        RiskReportData.PersonRow::result)
                                .toList());

        final List<String> checks =
                new ArrayList<>();

        if (!delay.isEmpty()) {

            checks.add(
                    "일정 지연: "
                            + taskName(
                                    data,
                                    delay.get(0).taskId()));
        }

        if (!overload.isEmpty()) {

            checks.add(
                    "업무 과부하: "
                            + personName(
                                    data,
                                    overload.get(0).personId()));
        }

        if (!impact.isEmpty()) {

            checks.add(
                    "일정 영향: "
                            + taskName(
                                    data,
                                    impact.get(0).taskId()));
        }

        pdf.drawText(
                x + 12,
                y + 94,
                "유형별 우선 확인 대상",
                9,
                true,
                MUTED);

        for (int i = 0; i < checks.size(); i++) {

            pdf.drawText(
                    x + 12,
                    y + 116 + i * 24,
                    pdf.fit(
                            checks.get(i),
                            10,
                            false,
                            width - 24),
                    10,
                    false,
                    INK);
        }

        if (checks.isEmpty()) {

            pdf.drawText(
                    x + 12,
                    y + 116,
                    "우선 대응 대상 없음",
                    10,
                    false,
                    MUTED);
        }

        pdf.drawText(
                x + 12,
                y + 249,
                recommendationsMessage(data),
                8,
                false,
                MUTED);
    }

    /**
     * 위험 점수 추이 그래프.
     *
     * 미산정 점수는 0점으로 변환하지 않는다.
     * 비교 기준이 변경된 구간은 선을 연결하지 않는다.
     */
    private void renderHistoryChart(
            final RiskReportPdfLayout pdf,
            final RiskReportData data) throws IOException {

        final float top = 462;
        final float height = 184;

        pdf.card(
                MARGIN,
                top,
                CONTENT_WIDTH,
                height,
                WHITE);

        pdf.drawText(
                MARGIN + 12,
                top + 22,
                "프로젝트 위험 점수 추이",
                12,
                true,
                INK);

        pdf.drawRightText(
                PAGE_WIDTH - MARGIN - 12,
                top + 22,
                "분석 "
                        + data.history().size()
                        + "회",
                9,
                false,
                MUTED,
                100);

        final float left =
                MARGIN + 42;

        final float right =
                PAGE_WIDTH - MARGIN - 22;

        final float chartTop = top + 48;
        final float chartBottom = top + 145;

        for (int tick = 0;
                tick <= 100;
                tick += 25) {

            final float y =
                    chartBottom
                            - (chartBottom - chartTop)
                                    * tick / 100;

            pdf.drawRightText(
                    left - 8,
                    y + 3,
                    String.valueOf(tick),
                    8,
                    false,
                    MUTED,
                    30);

            pdf.line(
                    left,
                    y,
                    right,
                    y,
                    BORDER,
                    0.6f);
        }

        final var rows =
                data.history();

        Float previousX = null;
        Float previousY = null;

        RiskReportData.HistoryRow previousRow =
                null;

        for (int i = 0; i < rows.size(); i++) {

            final var row =
                    rows.get(i);

            final float x =
                    rows.size() == 1

                            ? (left + right) / 2

                            : left
                                    + (right - left)
                                            * i
                                            / (rows.size() - 1);

            final Integer score =
                    row.item().riskScore();

            if (score != null) {

                final float y =
                        chartBottom
                                - (chartBottom - chartTop)
                                        * score / 100f;

                if (previousX != null
                        && previousY != null
                        && comparable(
                                previousRow,
                                row)) {

                    pdf.line(
                            previousX,
                            previousY,
                            x,
                            y,
                            BLUE,
                            1.8f);
                }

                pdf.dot(
                        x,
                        y,
                        3.5f,
                        BLUE);

                pdf.drawCenteredText(
                        x,
                        y - 8,
                        String.valueOf(score),
                        8,
                        true,
                        INK);

                previousX = x;
                previousY = y;

            } else {

                previousX = null;
                previousY = null;
            }

            previousRow = row;

            pdf.drawCenteredText(
                    x,
                    chartBottom + 14,
                    shortDate(
                            row.item().baseDate()),
                    7,
                    false,
                    MUTED);
        }

        pdf.drawText(
                MARGIN + 12,
                top + 175,
                "기준 계획, 분석 기간 또는 산정 규칙이 다른 구간은 연결하지 않음",
                8,
                false,
                MUTED);
    }

    private boolean comparable(
            final RiskReportData.HistoryRow first,
            final RiskReportData.HistoryRow second) {

        return first != null
                && Objects.equals(
                        first.item().planVersion(),
                        second.item().planVersion())
                && Objects.equals(
                        first.item().scoreVersion(),
                        second.item().scoreVersion())
                && Objects.equals(
                        first.item().ruleVersion(),
                        second.item().ruleVersion())
                && Objects.equals(
                        first.analysisStartDate(),
                        second.analysisStartDate())
                && Objects.equals(
                        first.analysisEndDate(),
                        second.analysisEndDate());
    }

    /**
     * 2. 구성원별 확인 사항.
     */
    private void renderMemberActions(
            final RiskReportPdfLayout pdf,
            final RiskReportData data) throws IOException {

        pdf.newPage(
                "구성원별 확인 사항",
                subtitle(data));

        pdf.section("위험 업무 및 담당자별 확인 사항");

        final List<String[]> actions =
                data.tasks()
                        .stream()
                        .filter(row ->
                                needsAttention(row.result()))
                        .map(row -> new String[]{
                                row.taskName(),
                                assignees(row),
                                delayLabel(
                                        row.result().delayJudgment()),
                                taskAction(row.result())
                        })
                        .toList();

        pdf.table(
                new String[]{
                        "업무",
                        "담당자",
                        "일정 상태",
                        "확인 사항"
                },
                new float[]{
                        130,
                        90,
                        78,
                        CONTENT_WIDTH - 298
                },
                actions);

        pdf.section("과부하 위험 담당자");

        final List<String[]> workload =
                data.persons()
                        .stream()
                        .filter(row ->
                                row.result().judgment()
                                        == OverloadJudge.Judgment.OVERLOAD_RISK)
                        .map(row -> new String[]{
                                row.personName(),
                                percent(row.result().w04()),
                                md(row.result().w03()),
                                "잔여 공수와 업무 재배분 가능 여부 확인"
                        })
                        .toList();

        pdf.table(
                new String[]{
                        "담당자",
                        "부하율",
                        "공수 차이",
                        "확인 사항"
                },
                new float[]{
                        100,
                        80,
                        85,
                        CONTENT_WIDTH - 265
                },
                workload);

        pdf.section("일정 영향 업무");

        final var impactPriority = RiskMitigationPriority.impact(
                data.tasks().stream().map(TaskRow::result).toList());
        if (!impactPriority.isEmpty()) {
            final var main = impactPriority.get(0);
            pdf.callout(
                    "일정 영향 우선 확인: " + taskName(data, main.taskId()),
                    "영향 범위 " + impactLabel(main.impactStatus())
                            + " / 후행 업무 " + count(main.i06(), "건")
                            + " / 마일스톤 " + count(main.i07(), "건")
                            + " / 해당 업무 분석의 종료 초과 " + main.i12() + "영업일"
                            + " / 자체 추가 지연 " + main.i14() + "영업일",
                    LIGHT_AMBER, AMBER);
        }

        final List<String[]> impacts =
                data.tasks()
                        .stream()
                        .filter(row ->
                                row.result().impactStatus()
                                        != ImpactStatus.NONE)
                        .map(row -> new String[]{
                                row.taskName(),
                                date(row.plannedEnd()),
                                date(row.result().i02()),
                                count(row.result().i06(), "건"),
                                count(row.result().i07(), "건"),
                                impactLabel(
                                        row.result().impactStatus())
                        })
                        .toList();

        pdf.table(
                new String[]{
                        "업무",
                        "계획 완료",
                        "예상 완료",
                        "후행 영향",
                        "마일스톤",
                        "영향 범위"
                },
                new float[]{
                        CONTENT_WIDTH - 342,
                        72,
                        72,
                        62,
                        62,
                        74
                },
                impacts);

        pdf.paragraph(
                "영향 업무와 마일스톤 수는 저장된 업무별 "
                        + "분석 결과이며, 업무 간 중복 영향이 있을 수 있습니다.",
                MUTED);

        pdf.paragraph(
                "최종 업무 배정 및 일정 변경은 프로젝트 관리자가 "
                        + "구성원과 협의한 뒤 결정합니다.",
                MUTED);
    }

    private boolean needsAttention(
            final RiskTaskDetailResponse task) {

        if (task.delayJudgment()
                == DelayJudgment.COMPLETED) {

            return false;
        }

        return task.delayJudgment()
                        == DelayJudgment.DELAY_OCCURRED

                || task.delayJudgment()
                        == DelayJudgment.DELAY_RISK

                || task.delayJudgment()
                        == DelayJudgment.PROGRESS_BEHIND

                || task.impactStatus()
                        != ImpactStatus.NONE;
    }

    private String taskAction(
            final RiskTaskDetailResponse task) {

        final List<String> actions =
                new ArrayList<>();

        switch (task.delayJudgment()) {

            case DELAY_OCCURRED ->
                    actions.add(
                            "잔여 "
                                    + md(task.d07())
                                    + " 및 완료 가능 일정 확인");

            case DELAY_RISK ->
                    actions.add(
                            "부족 공수 "
                                    + md(task.d09())
                                    + " 확보 가능 여부 확인");

            case PROGRESS_BEHIND ->
                    actions.add(
                            "계획 대비 "
                                    + decimal(task.d05())
                                    + "%p 진척 차이 확인");

            default -> {
            }
        }

        if (task.i14() > 0) {

            actions.add(
                    "자체 추가 지연 "
                            + task.i14()
                            + "영업일 점검");
        }

        if (task.i05() > 0) {

            actions.add(
                    "선행 업무 완료 일정 확인");
        }

        if (task.i12() > 0) {

            actions.add(
                    "프로젝트 종료 영향 점검");
        }

        return actions.isEmpty()
                ? "업무 진행 상황 확인"
                : String.join(" / ", actions);
    }

    /**
     * 3. 세부 분석 결과 및 파생 지표.
     */
    private void renderDetails(
            final RiskReportPdfLayout pdf,
            final RiskReportData data) throws IOException {

        pdf.newPage(
                "세부 리스크 분석 결과",
                subtitle(data));

        final var summary =
                data.score().summary();

        pdf.section(
                "일정 지연 감지");

        pdf.paragraph(
                "지연 발생 "
                        + summary.delayOccurred()
                        + "건 / 지연 위험 "
                        + summary.delayRisk()
                        + "건 / 진행 부진 "
                        + summary.progressBehind()
                        + "건",
                MUTED);

        final List<String[]> delayRows =
                data.tasks()
                        .stream()
                        .map(row -> {

                            final var task =
                                    row.result();

                            return new String[]{
                                    row.taskName(),
                                    assignees(row),
                                    date(row.plannedEnd()),
                                    percent(task.d06()),
                                    decimal(task.d05()) + "%p",
                                    md(task.d09()),
                                    task.d11() + "일",
                                    delayLabel(
                                            task.delayJudgment())
                            };
                        })
                        .toList();

        pdf.table(
                new String[]{
                        "업무",
                        "담당자",
                        "마감일",
                        "진척률",
                        "진척 차이",
                        "공수 차이",
                        "경과일",
                        "판정"
                },
                new float[]{
                        CONTENT_WIDTH - 415,
                        70,
                        68,
                        46,
                        62,
                        58,
                        41,
                        70
                },
                delayRows);

        pdf.paragraph(
                "공수 차이(D09)는 잔여 필요 공수와 가용 공수의 차이입니다. "
                        + "양수는 부족 공수이며 음수는 여유 공수입니다.",
                MUTED);

        pdf.section("업무 과부하 감지");

        pdf.paragraph(
                "공수 분석 기간: "
                        + period(
                                data.analysisStartDate(),
                                data.analysisEndDate())
                        + " / 기준 부하율 100%",
                MUTED);

        renderWorkloadChart(pdf, data);

        final List<String[]> overloadRows =
                data.persons()
                        .stream()
                        .map(row -> new String[]{
                                row.personName(),
                                md(row.result().w01()),
                                md(row.result().w02()),
                                md(row.result().w03()),
                                percent(row.result().w04()),
                                row.result().judgment()
                                        == OverloadJudge.Judgment.OVERLOAD_RISK
                                        ? "과부하 위험"
                                        : "정상"
                        })
                        .toList();

        pdf.table(
                new String[]{
                        "담당자",
                        "W01 필요",
                        "W02 가용",
                        "W03 차이",
                        "W04 부하율",
                        "판정"
                },
                new float[]{
                        CONTENT_WIDTH - 390,
                        78,
                        78,
                        76,
                        80,
                        78
                },
                overloadRows);

        pdf.paragraph(
                "담당자별 공수는 기존 과부하 분석과 동일한 범위를 사용합니다. "
                        + "타 프로젝트의 개별 업무 목록은 보고서에 포함하지 않습니다.",
                MUTED);

        pdf.section("일정 영향도 분석");

        final List<String[]> impactRows =
                data.tasks()
                        .stream()
                        .map(row -> {

                            final var task =
                                    row.result();

                            return new String[]{
                                    row.taskName(),
                                    date(task.i02()),
                                    task.i03() + "일",
                                    task.i05() + "일",
                                    task.i14() + "일",
                                    task.i06() + "건",
                                    task.i07() + "건",
                                    task.i12() + "일",
                                    impactLabel(
                                            task.impactStatus())
                            };
                        })
                        .toList();

        pdf.table(
                new String[]{
                        "업무",
                        "예상 완료",
                        "예상 지연",
                        "전달 지연",
                        "자체 추가",
                        "후행",
                        "마일스톤",
                        "종료 초과",
                        "영향 범위"
                },
                new float[]{
                        CONTENT_WIDTH - 393,
                        70,
                        47,
                        47,
                        47,
                        36,
                        36,
                        46,
                        64
                },
                impactRows);

        pdf.paragraph(
                "예상 지연(I03), 전달 지연(I05), 자체 추가 지연(I14), "
                        + "영향 후행 업무(I06), 마일스톤(I07), "
                        + "종료 초과(I12)를 저장된 결과 그대로 표시합니다.",
                MUTED);
    }

    /**
     * 전체 담당자 표에 앞서 과부하 위험 및 높은 부하율 순으로 최대 5명을 시각화한다.
     * 부하율 미산정은 0으로 처리하지 않는다.
     */
    private void renderWorkloadChart(
            final RiskReportPdfLayout pdf,
            final RiskReportData data) throws IOException {

        if (data.persons().isEmpty()) {
            return;
        }

        final var people = data.persons().stream()
                .sorted(java.util.Comparator
                        .comparingInt((RiskReportData.PersonRow row) ->
                                row.result().judgment() == OverloadJudge.Judgment.OVERLOAD_RISK ? 0 : 1)
                        .thenComparing(row -> row.result().w04(),
                                java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder()))
                        .thenComparingLong(row -> row.result().personId()))
                .limit(5)
                .toList();

        final double max = Math.max(150, data.persons().stream()
                .map(row -> row.result().w04())
                .filter(Objects::nonNull)
                .mapToDouble(BigDecimal::doubleValue)
                .max().orElse(0));

        final long overloaded = data.persons().stream()
                .filter(row -> row.result().judgment() == OverloadJudge.Judgment.OVERLOAD_RISK)
                .count();
        final BigDecimal highest = data.persons().stream()
                .map(row -> row.result().w04()).filter(Objects::nonNull)
                .max(BigDecimal::compareTo).orElse(null);
        final BigDecimal excess = data.persons().stream()
                .anyMatch(row -> row.result().w03() == null)
                ? null
                : data.persons().stream().map(row -> row.result().w03().max(BigDecimal.ZERO))
                        .reduce(BigDecimal.ZERO, BigDecimal::add);

        final float height = 67 + people.size() * 23;
        pdf.ensureSpace(height + 12);

        final float top = pdf.cursor();
        final float barX = MARGIN + 130;
        final float barWidth = CONTENT_WIDTH - 230;
        final float valueRight = MARGIN + CONTENT_WIDTH - 12;
        pdf.card(MARGIN, top, CONTENT_WIDTH, height, WHITE);
        pdf.drawText(MARGIN + 12, top + 18,
                "담당자별 부하율", 10, true, INK);
        pdf.drawRightText(valueRight, top + 18,
                people.size() + " / " + data.persons().size() + "명 표시",
                8, false, MUTED, 140);

        pdf.drawText(MARGIN + 12, top + 34,
                "과부하 위험 " + overloaded + " / " + data.persons().size() + "명"
                        + "   |   최고 확인 부하율 " + percent(highest)
                        + "   |   총 초과 공수 " + md(excess),
                9, false, INK);

        for (int i = 0; i < people.size(); i++) {
            final var row = people.get(i);
            final float y = top + 51 + i * 23;
            final BigDecimal load = row.result().w04();

            pdf.drawText(MARGIN + 12, y + 6,
                    pdf.fit(row.personName(), 9, true, 108), 9, true, INK);
            if (load != null) {
                pdf.workloadBar(barX, y, barWidth, 7, load.doubleValue(), max);
            } else {
                pdf.drawText(barX, y + 6, "부하율 미산정", 9, false, MUTED);
            }
            pdf.drawRightText(valueRight, y + 6, percent(load), 9, true,
                    row.result().judgment() == OverloadJudge.Judgment.OVERLOAD_RISK
                            ? RED : MUTED, 86);
        }

        pdf.drawText(MARGIN + 12, top + height - 8,
                "기준선 100% / 과부하 위험 우선 표시 / 전체 담당자는 아래 표 참조",
                8, false, MUTED);
        pdf.moveTo(top + height + 12);
    }

    /**
     * 4. 대응 방안별 예상 위험 개선 효과.
     */
    private void renderRecommendations(
            final RiskReportPdfLayout pdf,
            final RiskReportData data) throws IOException {

        pdf.newPage(
                "리스크 개선 방안",
                subtitle(data));

        final var recommendation =
                data.recommendations();

        pdf.section("대응 방안별 예상 효과");

        if (recommendation == null
                || recommendation.recommendations().isEmpty()) {

            pdf.paragraph(
                    recommendationsMessage(data),
                    MUTED);

            pdf.paragraph(
                    "정량적 감소 효과가 확인되지 않은 대응안을 "
                            + "임의의 개선 점수로 표시하지 않습니다.",
                    MUTED);

            return;
        }

        pdf.paragraph(
                "평가 후보 "
                        + recommendation.evaluatedCount()
                        + "건 / 개선 효과 확인 후 반환된 대응안 "
                        + recommendation.recommendations().size()
                        + "건",
                MUTED);

        if (recommendation.searchLimited()) {

            pdf.paragraph(
                    "후보 평가 한도에 도달했습니다. "
                            + "추천 결과는 전체 가능한 대안의 최적해를 "
                            + "보장하지 않습니다.",
                    AMBER);
        }

        final List<String[]> rows =
                recommendation.recommendations()
                        .stream()
                        .map(ranked -> {

                            final var assessment =
                                    ranked.assessment();

                            final String conditions =
                                    assessment.candidate()
                                            .changes()
                                            .stream()
                                            .map(change ->
                                                    changeDescription(
                                                            data,
                                                            change))
                                            .collect(
                                                    Collectors.joining(" / "));

                            return new String[]{
                                    String.valueOf(
                                            ranked.priority()),
                                    assessment.candidate().title()
                                            + " / "
                                            + conditions,
                                    score(
                                            assessment.displayAfterScore()),
                                    reduction(
                                            assessment.displayRiskReduction()),
                                    date(
                                            assessment.afterExpectedEnd()),
                                    assessment.afterDelayDays()
                                            + "일"
                            };
                        })
                        .toList();

        pdf.table(
                new String[]{
                        "순위",
                        "대응 방안 및 변경 조건",
                        "적용 후",
                        "예상 효과",
                        "예상 종료",
                        "지연일"
                },
                new float[]{
                        42,
                        CONTENT_WIDTH - 292,
                        58,
                        67,
                        75,
                        50
                },
                rows);

        /*
         * 가장 우선순위가 높은 대응안 요약.
         */
        final var best =
                recommendation.recommendations()
                        .get(0)
                        .assessment();

        pdf.section("최우선 대응 방안");

        renderEffectCards(pdf, best.displayBeforeScore(), best.displayAfterScore(),
                best.displayRiskReduction());

        pdf.paragraph(
                best.candidate().title()
                        + " / 위험 점수 "
                        + score(best.displayBeforeScore())
                        + " -> "
                        + score(best.displayAfterScore())
                        + " / 예상 감소량 "
                        + reduction(
                                best.displayRiskReduction()),
                GREEN);

        pdf.paragraph(
                "예상 종료일 "
                        + date(best.beforeExpectedEnd())
                        + " -> "
                        + date(best.afterExpectedEnd()),
                INK);

        pdf.table(
                new String[]{"비교 항목", "적용 전", "적용 후"},
                new float[]{CONTENT_WIDTH - 252, 126, 126},
                List.of(
                        new String[]{"예상 종료일", date(best.beforeExpectedEnd()),
                                date(best.afterExpectedEnd())},
                        new String[]{"종료 지연", best.beforeDelayDays() + "영업일",
                                best.afterDelayDays() + "영업일"}));

        pdf.callout("적용 전 확인 사항",
                "변경 조건의 실현 가능성, 실제 인력 가용 여부 및 업무 인수인계 조건을 "
                        + "구성원과 확인한 후 프로젝트 관리자가 적용 여부를 결정합니다.",
                LIGHT_BLUE, BLUE);

        pdf.paragraph(
                "각 대응 방안은 동일한 기준 분석에 독립적으로 적용한 "
                        + "결과입니다. 예상 감소량을 단순 합산해서는 안 됩니다.",
                MUTED);
    }

    private void renderEffectCards(
            final RiskReportPdfLayout pdf,
            final Integer before,
            final Integer after,
            final Integer reduction) throws IOException {

        pdf.ensureSpace(64);
        final float y = pdf.cursor();
        final float width = (CONTENT_WIDTH - 16) / 3;

        metricCard(pdf, MARGIN, y, width, "적용 전 위험 점수", score(before), INK);
        metricCard(pdf, MARGIN + width + 8, y, width, "적용 후 예상 점수",
                score(after), INK);
        final float x = MARGIN + 2 * (width + 8);
        final Color accent = reductionColor(reduction);
        final Color background = reduction == null || reduction == 0 ? WHITE
                : reduction > 0 ? LIGHT_GREEN : LIGHT_AMBER;
        pdf.card(x, y, width, 50, background);
        pdf.drawText(x + 12, y + 17, "예상 개선 효과", 9, false, MUTED);
        pdf.drawText(x + 12, y + 38,
                pdf.fit(reduction(reduction), 17, true, width - 24), 17, true, accent);
        pdf.moveTo(y + 64);
    }

    private Color reductionColor(final Integer amount) {
        return amount == null || amount == 0 ? MUTED : amount > 0 ? GREEN : AMBER;
    }

    /**
     * 5. 저장된 시나리오 비교 및 분석 기준.
     */
    private void renderScenarios(
            final RiskReportPdfLayout pdf,
            final RiskReportData data) throws IOException {

        pdf.newPage(
                "리스크 개선 시나리오",
                subtitle(data));

        pdf.section("저장된 시나리오 비교");

        pdf.paragraph(
                "동일한 기준 분석의 저장 시나리오 "
                        + data.totalScenarioCount()
                        + "건 중 "
                        + data.scenarios().size()
                        + "건 표시",
                MUTED);

        final List<String[]> comparisons =
                data.scenarios()
                        .stream()
                        .map(scenario -> {

                            final var sim =
                                    scenario.simulation();

                            return new String[]{
                                    scenario.name(),
                                    score(
                                            sim.before()
                                                    .riskScore()),
                                    score(
                                            sim.after()
                                                    .riskScore()),
                                    reduction(
                                            sim.displayRiskReduction()),
                                    date(
                                            sim.after()
                                                    .projectExpectedEnd()),
                                    sim.after()
                                            .overloadedCount()
                                            + "명"
                            };
                        })
                        .toList();

        pdf.table(
                new String[]{
                        "시나리오",
                        "기준 점수",
                        "적용 후",
                        "예상 효과",
                        "예상 종료",
                        "과부하"
                },
                new float[]{
                        CONTENT_WIDTH - 325,
                        60,
                        60,
                        70,
                        75,
                        60
                },
                comparisons);

        boolean firstScenario = true;
        for (var scenario : data.scenarios()) {

            final var sim =
                    scenario.simulation();

            final var after =
                    sim.after();

            pdf.section(
                    "시나리오: "
                            + scenario.name());

            if (firstScenario) {
                renderEffectCards(pdf, sim.before().riskScore(), sim.after().riskScore(),
                        sim.displayRiskReduction());
                firstScenario = false;
            }
            for (var change : sim.changes()) {

                pdf.paragraph(
                        changeDescription(data, change),
                        INK);
            }

            pdf.paragraph(
                    "적용 후 남는 위험: 지연 발생 "
                            + after.delayedCount()
                            + "건 / 지연 위험 "
                            + after.delayRiskCount()
                            + "건 / 진행 부진 "
                            + after.progressBehindCount()
                            + "건 / 과부하 "
                            + after.overloadedCount()
                            + "명",
                    AMBER);

            pdf.paragraph(
                    "영향 마일스톤 "
                            + count(
                                    after.affectedMilestones(),
                                    "건")
                            + " / 영향 후행 업무 "
                            + count(
                                    after.affectedSuccessors(),
                                    "건")
                            + " / 종료일 지연 "
                            + after.projectDelayDays()
                            + "영업일",
                    MUTED);
        }

        renderHistoryTable(pdf, data);

        renderAnalysisNotes(pdf, data);
    }

    /**
     * 그래프에 표시된 분석 시점의 상세 기준.
     */
    private void renderHistoryTable(
            final RiskReportPdfLayout pdf,
            final RiskReportData data) throws IOException {

        pdf.section("위험 점수 추이 상세");

        final List<String[]> rows =
                data.history()
                        .stream()
                        .map(row -> new String[]{
                                date(row.item().baseDate()),
                                period(
                                        row.analysisStartDate(),
                                        row.analysisEndDate()),
                                value(
                                        row.item().planVersion()),
                                score(
                                        row.item().riskScore()),
                                value(
                                        row.item().ruleVersion())
                        })
                        .toList();

        pdf.table(
                new String[]{
                        "분석 기준일",
                        "분석 기간",
                        "승인 계획",
                        "위험 점수",
                        "규칙 버전"
                },
                new float[]{
                        85,
                        CONTENT_WIDTH - 310,
                        70,
                        75,
                        80
                },
                rows);
    }

    /**
     * 분석 데이터와 예상 결과에 대한 해석 기준.
     */
    private void renderAnalysisNotes(
            final RiskReportPdfLayout pdf,
            final RiskReportData data) throws IOException {

        pdf.section("보고서 해석 기준");

        pdf.paragraph(
                "1. 프로젝트 위험 점수는 일정 지연 30점, "
                        + "업무 과부하 25점, 일정 영향도 45점으로 구성됩니다.",
                MUTED);

        pdf.paragraph(
                "2. 위험 점수와 감소 점수는 기존 엔진의 표시값을 사용합니다. "
                        + "영역별 점수 및 소수 공수는 최대 소수점 둘째 자리까지 표시하며 "
                        + "표시된 세부 점수의 합과 총점은 반올림으로 인해 다를 수 있습니다.",
                MUTED);

        pdf.paragraph(
                "3. 분석 기간은 공수 분석에 적용합니다. "
                        + "일정 지연과 일정 영향도는 기존 분석 엔진의 기준을 따릅니다.",
                MUTED);

        pdf.paragraph(
                "4. 미산정 점수 및 확인할 수 없는 데이터는 "
                        + "실제 0과 구분하여 표시합니다.",
                MUTED);

        pdf.paragraph(
                "5. 대응 방안 및 시나리오 결과는 실제 변경을 반영하지 않은 "
                        + "가상 분석 결과입니다.",
                MUTED);

        if (data.manualAnalysis()) {

            pdf.paragraph(
                    "6. 업무 계획일과 담당자 배정 정보는 수동 분석 당시 "
                            + "저장한 입력을 사용합니다. "
                            + "업무명과 사용자명은 현재 표시 정보를 참조합니다.",
                    MUTED);

        } else {

            pdf.paragraph(
                    "6. 자동 분석의 업무명, 담당자 및 계획일은 "
                            + "현재 WBS 표시 정보를 참조하므로 분석 당시와 "
                            + "다를 수 있습니다.",
                    MUTED);
        }

        pdf.paragraph(
                "분석 스냅샷 ID: "
                        + data.snapshotId()
                        + " / 분석 규칙: "
                        + value(data.score().ruleVersion())
                        + " / 승인 계획: "
                        + value(data.planVersion()),
                MUTED);
    }

    /**
     * 실제 시뮬레이션 변경 조건을
     * 사람이 읽을 수 있는 문구로 변환한다.
     */
    private String changeDescription(
            final RiskReportData data,
            final Change change) {

        final List<String> details =
                new ArrayList<>();

        final String type =
                change.type().name();

        final String task =
                change.taskId() == null

                        ? value(change.taskName())

                        : taskName(
                                data,
                                change.taskId());

        details.add(task);

        details.add(
                switch (type) {

                    case "SUPPORT" ->
                            "지원 인력 투입";

                    case "ASSIGNEES" ->
                            "담당자 재배정";

                    case "EFFORT", "ESTIMATED_MD" ->
                            "예상 공수 변경";

                    case "SCHEDULE", "DATES" ->
                            "업무 일정 변경";

                    case "PROGRESS" ->
                            "진척률 변경 가정";

                    case "ADD_TASK" ->
                            "업무 추가";

                    default ->
                            "변경 유형 " + type;
                });

        if (change.assigneeIds() != null) {

            final String names =
                    change.assigneeIds()
                            .stream()
                            .sorted()
                            .map(id ->
                                    personName(data, id))
                            .collect(
                                    Collectors.joining(", "));

            details.add(
                    "담당자 "
                            + (names.isBlank()
                                    ? "미배정"
                                    : names));
        }

        if (change.estimatedMd() != null) {

            details.add(
                    ("SUPPORT".equals(type)
                            ? "지원 공수 "
                            : "예상 공수 ")
                            + md(change.estimatedMd()));
        }

        if (change.startDate() != null) {

            details.add(
                    "시작 "
                            + date(change.startDate()));
        }

        if (change.endDate() != null) {

            details.add(
                    "종료 "
                            + date(change.endDate()));
        }

        if (change.progressPercent() != null) {

            details.add(
                    "진척률 "
                            + change.progressPercent()
                            + "%");
        }

        if (change.predecessorIds() != null) {

            final String predecessors =
                    change.predecessorIds()
                            .stream()
                            .sorted()
                            .map(id ->
                                    taskName(data, id))
                            .collect(
                                    Collectors.joining(", "));

            details.add(
                    "선행 업무 "
                            + (predecessors.isBlank()
                                    ? "없음"
                                    : predecessors));
        }

        return String.join(" / ", details);
    }

    private String taskName(
            final RiskReportData data,
            final Long taskId) {

        if (taskId == null) {
            return "신규 업무";
        }

        return data.tasks()
                .stream()
                .filter(row ->
                        Objects.equals(
                                row.taskId(),
                                taskId))
                .map(TaskRow::taskName)
                .findFirst()
                .orElse("업무 #" + taskId);
    }

    private String personName(
            final RiskReportData data,
            final Long personId) {

        return data.persons()
                .stream()
                .filter(row ->
                        Objects.equals(
                                row.result().personId(),
                                personId))
                .map(RiskReportData.PersonRow::personName)
                .findFirst()
                .orElse("사용자 #" + personId);
    }

    private String assignees(
            final TaskRow row) {

        return row.assigneeNames().isEmpty()
                ? "미배정 또는 확인 불가"
                : String.join(
                        ", ",
                        row.assigneeNames());
    }

    private String subtitle(
            final RiskReportData data) {

        return "분석 기준일 "
                + date(data.score().baseDate())
                + " / 승인 계획 "
                + value(data.planVersion())
                + " / "
                + (data.manualAnalysis()
                        ? "수동 분석"
                        : "자동 분석");
    }

    private String recommendationsMessage(
            final RiskReportData data) {

        if (data.recommendations() == null) {

            return "정량적 대응안 조회 결과 없음";
        }

        return "검증된 위험 감소 대응안 없음";
    }

    private String delayLabel(
            final DelayJudgment judgment) {

        return switch (judgment) {

            case DELAY_OCCURRED -> "지연 발생";
            case DELAY_RISK -> "지연 위험";
            case PROGRESS_BEHIND -> "진행 부진";
            case COMPLETED -> "완료";
            case NORMAL -> "정상";

            default -> judgment.name();
        };
    }

    private String impactLabel(
            final ImpactStatus status) {

        return switch (status) {

            case PROJECT_END -> "프로젝트 종료";
            case MILESTONE -> "마일스톤";
            case SUCCESSOR -> "후행 업무";
            case NONE -> "없음";
        };
    }

    private String decimal(
            final BigDecimal number) {

        return number == null

                ? "-"

                : number.setScale(
                                2,
                                RoundingMode.HALF_UP)
                        .stripTrailingZeros()
                        .toPlainString();
    }

    private String md(
            final BigDecimal number) {

        return number == null
                ? "-"
                : decimal(number) + " MD";
    }

    private String percent(
            final BigDecimal number) {

        return number == null
                ? "미산정"
                : decimal(number) + "%";
    }

    private String count(
            final Number number,
            final String unit) {

        return number == null
                ? "-"
                : number + unit;
    }

    private String score(
            final Integer number) {

        return number == null
                ? "미산정"
                : number + "점";
    }

    private String reduction(
            final Integer number) {

        if (number == null) {
            return "미산정";
        }

        if (number > 0) {
            return number + "점 감소";
        }

        if (number < 0) {
            return Math.abs(number) + "점 증가";
        }

        return "표시상 0점";
    }

    private String date(
            final LocalDate value) {

        return value == null
                ? "-"
                : value.toString();
    }

    private String shortDate(
            final LocalDate value) {

        return value == null
                ? "-"
                : value.format(SHORT_DATE);
    }

    private String period(
            final LocalDate start,
            final LocalDate end) {

        if (start == null || end == null) {

            return "저장된 기간 없음";
        }

        return date(start)
                + " ~ "
                + date(end);
    }

    private String value(
            final Object value) {

        return value == null
                ? "-"
                : value.toString();
    }
}
