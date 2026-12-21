package org.wonik.coreviaai_be.domain.management.risk.report;

import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskAnalysisPeriod;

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

import org.wonik.coreviaai_be.domain.management.risk.engine.RiskSimulationEngine.Change;

import org.wonik.coreviaai_be.domain.management.risk.report.RiskReportData.TaskRow;

import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationPriority;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationDecisionSupport;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationCombination;
import org.wonik.coreviaai_be.domain.management.risk.service.RiskMitigationProjectAdvisory;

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
        return render(data, null);
    }

    public byte[] render(final RiskReportData data,
            final RiskMitigationProjectAdvisory.View advisory) throws IOException {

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

                pdf.cover(subtitle(data),
                        "공수 분석 기간 " + period(data.analysisStartDate(), data.analysisEndDate()),
                        "분석 스냅샷 ID: " + data.snapshotId() + " / 규칙 " + value(data.score().ruleVersion()));
                pdf.reserveContents();
                renderOverview(pdf, data);
                renderDetails(pdf, data);
                renderMemberActions(pdf, data);
                renderRecommendations(pdf, data, matchingAdvisory(data, advisory));
                renderScenarios(pdf, data);
                renderConclusion(pdf, data, matchingAdvisory(data, advisory));
                pdf.writeContents();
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

        pdf.chapter("I. 서론 - 프로젝트 종합 현황", subtitle(data));
        pdf.drawCenteredText(PAGE_WIDTH / 2, 125,
                "공수 분석 기간 " + period(data.analysisStartDate(), data.analysisEndDate()), 9, false, MUTED);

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
                138,
                cardWidth,
                "지연 신호",
                delayCount + "건",
                delayCount > 0 ? RED : GREEN);

        metricCard(
                pdf,
                MARGIN + cardWidth + 8,
                138,
                cardWidth,
                "업무 과부하",
                count(summary.overloadedCount(), "명"),
                summary.overloadedCount() == null ? MUTED
                        : summary.overloadedCount() > 0 ? RED : GREEN);

        metricCard(
                pdf,
                MARGIN + (cardWidth + 8) * 2,
                138,
                cardWidth,
                "일정 영향도",
                impactCount + "건",
                impactCount > 0 ? AMBER : GREEN);

        pdf.recordSubsection("1. 프로젝트 위험 점수");
        renderScoreCard(pdf, data);

        pdf.recordSubsection("2. 대응 우선순위");
        renderPriorityCard(pdf, data);

        pdf.recordSubsection("3. 프로젝트 위험 점수 추이");
        renderHistoryChart(pdf, data);

        pdf.moveTo(782);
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
        final float y = 207;
        final float width = 232;

        pdf.card(
                x,
                y,
                width,
                322,
                WHITE);

        pdf.drawText(
                x + 12,
                y + 20,
                "1. 프로젝트 위험 점수",
                12,
                true,
                INK);

        pdf.gauge(
                x + width / 2,
                y + 136,
                72,
                data.score().riskScore());

        gradeBadge(pdf, x + width / 2, y + 158, data.score().riskScore());
        renderScoreDelta(pdf, data, x, y, width);

        final var basis =
                data.score().scoreBasis();

        scoreBar(
                pdf,
                x + 12,
                y + 221,
                width - 24,
                "일정 지연",
                basis == null
                        ? null
                        : basis.delayPoints(),
                30);

        scoreBar(
                pdf,
                x + 12,
                y + 250,
                width - 24,
                "업무 과부하",
                basis == null
                        ? null
                        : basis.loadPoints(),
                25);

        scoreBar(
                pdf,
                x + 12,
                y + 279,
                width - 24,
                "일정 영향도",
                basis == null
                        ? null
                        : basis.impactPoints(),
                45);

        pdf.drawText(
                x + 12,
                y + 310,
                "0 안전 / 1~29 주의 / 30~100 위험",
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
                    && comparable(previous, current, data.manualAnalysis())) {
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
        pdf.badge(x + (width - badgeWidth) / 2, y + 186, label,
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
                (value == null ? "-" : value.setScale(0, RoundingMode.HALF_UP).toPlainString())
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
                value == null ? MUTED : value.signum() == 0 ? GREEN
                        : value.doubleValue() >= maximum * .5 ? RED : AMBER);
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

        final float x = MARGIN + 243;
        final float y = 207;

        final float width =
                CONTENT_WIDTH - 243;

        pdf.card(
                x,
                y,
                width,
                322,
                WHITE);

        pdf.drawText(
                x + 12,
                y + 20,
                "2. 대응 우선순위",
                12,
                true,
                INK);

        final boolean delayed = data.projectDelayDays() > 0;
        final Color accent = data.projectExpectedEnd() == null ? MUTED : delayed ? RED : GREEN;
        pdf.roundedRect(x + 12, y + 34, width - 24, 87, 7,
                data.projectExpectedEnd() == null ? BACKGROUND : delayed ? LIGHT_RED : LIGHT_GREEN, null);
        pdf.drawText(x + 22, y + 51, "프로젝트 종료 전망", 10, true, accent);
        pdf.drawText(x + 22, y + 80, data.projectExpectedEnd() == null ? "미산정"
                : delayed ? data.projectDelayDays() + "일 지연" : "목표 내", 23, true, accent);
        pdf.drawRightText(x + width - 22, y + 77, "영업일 기준", 8, false, MUTED, 75);
        pdf.drawText(x + 22, y + 98, "계획 마감일 " + date(data.projectPlannedEnd()), 9, false, MUTED);
        pdf.drawText(x + 22, y + 112, "예상 종료일 " + date(data.projectExpectedEnd()), 9, false, MUTED);

        final var recommendations =
                data.recommendations();

        if (recommendations != null
                && !recommendations.recommendations().isEmpty()) {

            // Show one best returned option per task group on the overview.
            // The detailed table retains every original ranked alternative.
            final var groups = recommendations.decisionSupport().taskGroups();
            final var combinations = recommendations.decisionSupport().combinationSearch().options();
            final var combination = combinations.stream()
                    .filter(o -> o.objectives().contains(RiskMitigationCombination.Objective.SCORE_REDUCTION))
                    .findFirst().orElse(null);
            final int overviewLimit = combination == null ? 3 : 2;
            final var top = groups.isEmpty()
                    ? recommendations.recommendations().stream().limit(overviewLimit).toList()
                    : groups.stream().limit(overviewLimit)
                            .map(group -> group.alternatives().get(0).candidateId())
                            .map(id -> recommendations.recommendations().stream()
                                    .filter(r -> r.assessment().candidate().candidateId().equals(id))
                                    .findFirst().orElseThrow())
                            .toList();

            for (int i = 0; i < top.size(); i++) {

                final var ranked =
                        top.get(i);

                final var assessment =
                        ranked.assessment();

                final float rowY =
                        y + 144 + i * 43;

                pdf.fillRect(
                        x + 12,
                        rowY - 11,
                        20,
                        18,
                        TABLE_HEADER);

                pdf.drawCenteredText(
                        x + 22,
                        rowY + 2,
                        String.valueOf(i + 1),
                        9,
                        true,
                        INK);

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

            if (combination != null) {
                final float boxX = x + 12;
                final float boxY = y + 231;
                final float boxWidth = width - 24;
                pdf.roundedRect(boxX, boxY, boxWidth, 68, 6, LIGHT_GREEN, BORDER);
                pdf.drawText(boxX + 10, boxY + 15, "복합 대응안 (가상 동시 적용)", 9, true, GREEN);
                pdf.drawText(boxX + 10, boxY + 34,
                        score(combination.beforeScore()) + " -> " + score(combination.afterScore()), 15, true, INK);
                pdf.drawRightText(boxX + boxWidth - 10, boxY + 34,
                        reduction(combination.displayRiskReduction()), 9, true, GREEN, 82);
                pdf.drawText(boxX + 10, boxY + 49,
                        "종료 지연 " + data.projectDelayDays() + "일 -> "
                                + combination.after().projectDelayDays() + "일", 9, false, INK);
                pdf.drawText(boxX + 10, boxY + 61, "지원 가능 공수 및 역할 확인 필요", 8, false, AMBER);
            } else if (top.size() == 1) {
                final var best = top.get(0).assessment();
                final float boxX = x + 12;
                final float boxY = y + 181;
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
                    y + 311,
                    pdf.fit(groups.size() > overviewLimit
                                    ? "개선 효과 상위 " + overviewLimit + "개 업무 / 상세 대안은 본문"
                                    : combination == null ? "개선 효과 기준 / 예상 감소량은 단독 적용 기준"
                                            : "개선 효과 기준 / 복합 대안은 동시 적용",
                            8, false, width - 24),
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

    private void renderFallbackPriorities(RiskReportPdfLayout pdf, RiskReportData data,
            float x, float y, float width) throws IOException {
        var tasks = data.tasks().stream().map(TaskRow::result).toList();
        var delay = RiskMitigationPriority.delay(tasks);
        var impact = RiskMitigationPriority.impact(tasks);
        var overload = RiskMitigationPriority.overload(data.persons().stream().map(RiskReportData.PersonRow::result).toList());
        List<String[]> checks = new ArrayList<>();
        if (!delay.isEmpty()) {
            var t = delay.get(0);
            checks.add(new String[]{"일정 지연", taskName(data,t.taskId()),
                    t.d09() != null && t.d09().signum() > 0 ? "부족 공수 " + md(t.d09()) : delayLabel(t.delayJudgment())});
        }
        if (!overload.isEmpty()) {
            var t = overload.get(0);
            checks.add(new String[]{"업무 과부하", personName(data,t.personId()), "부하율 " + percent(t.w04())});
        }
        if (!impact.isEmpty()) {
            var t = impact.get(0);
            checks.add(new String[]{"일정 영향", taskName(data,t.taskId()),
                    "후행 " + t.i06() + "건 / 마일스톤 " + t.i07() + "건"});
        }
        pdf.drawText(x + 12, y + 141, "유형별 우선 확인 대상", 10, true, INK);
        for (int i = 0; i < checks.size(); i++) {
            var row = checks.get(i);
            float top = y + 150 + i * 44;
            pdf.roundedRect(x + 12, top, width - 24, 39, 4, BACKGROUND, null);
            boolean delayType = row[0].equals("일정 지연");
            pdf.badge(x + 19, top + 10, row[0], 72, delayType ? AMBER : RED, delayType ? LIGHT_AMBER : LIGHT_RED);
            pdf.drawText(x + 100, top + 15, pdf.fit(row[1], 10, true, width - 112), 10, true, INK);
            pdf.drawText(x + 100, top + 30, pdf.fit(row[2], 9, false, width - 112), 9, false, MUTED);
        }
        if (checks.isEmpty()) pdf.drawText(x + 12, y + 168, "우선 대응 대상 없음", 10, false, MUTED);
        pdf.drawText(x + 12, y + 305, pdf.fit(recommendationsMessage(data), 10, true, width - 24),
                10, true, checks.isEmpty() ? GREEN : AMBER);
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

        final float top = 544;
        final float height = 238;

        pdf.card(
                MARGIN,
                top,
                CONTENT_WIDTH,
                height,
                WHITE);

        pdf.drawText(
                MARGIN + 12,
                top + 22,
                "3. 프로젝트 위험 점수 추이",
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
        final float chartBottom = top + (data.history().size() == 1 ? 161 : 194);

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
                                row,
                                data.manualAnalysis())) {

                    pdf.line(
                            previousX,
                            previousY,
                            x,
                            y,
                            MUTED,
                            1.8f);
                }

                pdf.dot(
                        x,
                        y,
                        3.5f,
                        gradeColor(score));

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

        if (rows.size() == 1) {
            // One observation has no trend. Preserve all detail on the overview card itself.
            final var row = rows.get(0);
            pdf.drawText(MARGIN + 12, top + 205,
                    "분석 기간 " + period(row.analysisStartDate(), row.analysisEndDate())
                            + " / 승인 계획 " + value(row.item().planVersion()),
                    8, false, MUTED);
            pdf.drawText(MARGIN + 12, top + 220,
                    "규칙 " + value(row.item().ruleVersion())
                            + " / 위험 점수 " + score(row.item().riskScore())
                            + " (" + grade(row.item().riskScore()) + ")",
                    8, false, MUTED);
            return;
        }

        pdf.drawText(
                MARGIN + 12,
                top + 230,
                data.manualAnalysis()
                        ? "승인 계획, 분석 기간 또는 산정 규칙이 다른 수동 분석은 연결하지 않음"
                        : "동일 승인 계획·산정 규칙의 기본 분석 기간(이동 구간)만 연결",
                8,
                false,
                MUTED);
    }

    static boolean comparable(
            final RiskReportData.HistoryRow first,
            final RiskReportData.HistoryRow second,
            final boolean manualAnalysis) {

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
                && (manualAnalysis
                        ? first.analysisStartDate() != null && first.analysisEndDate() != null
                                && Objects.equals(first.analysisStartDate(), second.analysisStartDate())
                                && Objects.equals(first.analysisEndDate(), second.analysisEndDate())
                        : defaultPeriod(first) && defaultPeriod(second));
    }

    private static boolean defaultPeriod(final RiskReportData.HistoryRow row) {
        final var period = RiskAnalysisPeriod.defaultFor(row.item().baseDate());
        return Objects.equals(period.startDate(), row.analysisStartDate())
                && Objects.equals(period.endDate(), row.analysisEndDate());
    }

    /**
     * 2. 구성원별 확인 사항.
     */
    private void renderMemberActions(
            final RiskReportPdfLayout pdf,
            final RiskReportData data) throws IOException {

        if (data.tasks().stream().noneMatch(row -> needsAttention(row.result()))
                && data.persons().stream().noneMatch(row ->
                        row.result().judgment() == OverloadJudge.Judgment.OVERLOAD_RISK)) {
            pdf.beginGroup("4. 구성원별 확인 사항", subtitle(data), 125);
            pdf.paragraph("현재 분석에서 추가 확인이 필요한 일정 위험 또는 과부하가 없습니다.", GREEN);
            return;
        }
        pdf.beginGroup("4. 구성원별 확인 사항", subtitle(data), 400);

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

        final String[] memberImpactHeaders = {"업무", "계획 완료", "예상 완료", "후행 영향", "마일스톤", "영향 범위"};
        final float[] memberImpactWidths = {CONTENT_WIDTH - 342, 72, 72, 62, 62, 74};
        final var impactPriority = RiskMitigationPriority.impact(
                data.tasks().stream().map(TaskRow::result).toList());
        String impactTitle = null;
        String impactText = null;
        if (!impactPriority.isEmpty()) {
            final var main = impactPriority.get(0);
            impactTitle = "일정 영향 우선 확인: " + taskName(data, main.taskId());
            impactText = "자체 추가 지연 " + main.i14() + "일 / 후행 업무 " + count(main.i06(), "건")
                    + " / 마일스톤 " + count(main.i07(), "건")
                    + " / 종료 초과 " + main.i12() + "일 (영업일 기준)";
        }
        pdf.keepBlock(pdf.sectionHeight("일정 영향 업무")
                + (impactText == null ? 0 : pdf.calloutHeight(impactText))
                + pdf.tableStartHeight(memberImpactHeaders, memberImpactWidths, impacts));
        pdf.section("일정 영향 업무");
        if (impactText != null) pdf.callout(impactTitle, impactText, LIGHT_AMBER, AMBER);
        pdf.table(memberImpactHeaders, memberImpactWidths, impacts);

        pdf.paragraph(
                "영향 업무와 마일스톤 수는 저장된 업무별 "
                        + "분석 결과이며, 업무 간 중복 영향이 있을 수 있습니다.",
                MUTED);

        // Approval and simulation notice is printed in the page footer, not as an orphan paragraph.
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

                || task.impactStatus() != ImpactStatus.NONE
                || task.i03() > 0;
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

        if (task.delayJudgment() == DelayJudgment.NORMAL && task.i03() > 0) {
            actions.add("개별 지연 판정은 정상이나 예상 완료일이 계획보다 "
                    + task.i03() + "영업일 늦음");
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
                : String.join("\n", actions);
    }

    /**
     * 3. 세부 분석 결과 및 파생 지표.
     */
    private void renderDetails(
            final RiskReportPdfLayout pdf,
            final RiskReportData data) throws IOException {

        pdf.chapter(
                "II. 본론 - 세부 리스크 분석 결과",
                subtitle(data));

        final var summary =
                data.score().summary();

        pdf.subsection("1. 일정 지연 감지");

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
                                    percent(task.d04().add(task.d05())),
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

        pdf.ensureSpace(25 + 25 + 67 + Math.min(5, data.persons().size()) * 23 + 12);
        pdf.subsection("2. 업무 과부하 감지");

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
                                md(row.result().w03() == null ? null : row.result().w03().max(BigDecimal.ZERO)),
                                percent(row.result().w04()),
                                row.result().judgment()
                                        == OverloadJudge.Judgment.OVERLOAD_RISK
                                        ? "과부하 위험"
                                        : "정상"
                        })
                        .toList();

        pdf.keepBlock(94);
        pdf.section("담당자별 공수 상세");
        pdf.table(
                new String[]{
                        "담당자",
                        "필요 공수",
                        "가용 공수",
                        "초과 공수",
                        "부하율",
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
                                    task.impactStatus() == ImpactStatus.PROJECT_END ? "종료일" : impactLabel(task.impactStatus())
                            };
                        })
                        .toList();

        final String[] impactHeaders = {"업무", "예상 완료", "예상 지연", "선행 영향", "자체 추가",
                "후행", "마일스톤", "종료 초과", "영향 범위"};
        final float[] impactWidths = {CONTENT_WIDTH - 411, 70, 49, 49, 49, 36, 50, 46, 62};
        pdf.keepBlock(pdf.sectionHeight("3. 일정 영향도 분석")
                + pdf.tableStartHeight(impactHeaders, impactWidths, impactRows));
        pdf.subsection("3. 일정 영향도 분석");
        pdf.table(impactHeaders, impactWidths, impactRows);

        // Indicator key is collected in the final report interpretation section.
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
                        .comparing((RiskReportData.PersonRow row) -> row.result().w04(),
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
                "부하율 상위 5명까지 표시 / 기준선 100% / 전체 담당자는 상세 표 참고",
                8, false, MUTED);
        pdf.moveTo(top + height + 12);
    }

    /**
     * 4. 대응 방안별 예상 위험 개선 효과.
     */
    private void renderRecommendations(
            final RiskReportPdfLayout pdf,
            final RiskReportData data,
            final RiskMitigationProjectAdvisory.View advisory) throws IOException {

        final var groups = data.recommendations() == null
                ? List.<RiskMitigationDecisionSupport.TaskGroup>of()
                : data.recommendations().decisionSupport().taskGroups();
        if (!groups.isEmpty()) {
            pdf.newPage(null, null);
            pdf.subsection("5. 리스크 개선 방안");
            renderGroupedRecommendations(pdf, data);
            if (advisory != null) {
                String priorityReason = advisoryText(data, advisory, advisory.advice().priorityReason());
                pdf.keepBlock(Math.max(pdf.sectionHeight("AI 대응안 비교 및 선정 근거") + 67,
                        pdf.sectionHeight("AI 대응안 비교 및 선정 근거") + pdf.paragraphHeight(priorityReason)));
                pdf.section("AI 대응안 비교 및 선정 근거");
                pdf.paragraph(priorityReason, INK);
                pdf.paragraph(advisoryText(data, advisory, advisory.advice().alternativeTradeoffs()), INK);
                pdf.section("AI 분석 의견 (LLM)");
                pdf.paragraph(advisoryText(data, advisory, advisory.advice().rootCause()), INK);
                renderDependencyEvidence(pdf, data);
                pdf.paragraph(advisoryText(data, advisory, advisory.advice().decisionBasis()), INK);
                pdf.paragraph(advisoryText(data, advisory, advisory.advice().preconditions()), INK);
            }
            return;
        }
        pdf.beginGroup("5. 리스크 개선 방안", subtitle(data));

        final var recommendation =
                data.recommendations();

        if (recommendation == null
                || recommendation.recommendations().isEmpty()) {

            pdf.callout(recommendationsMessage(data),
                    recommendation != null && recommendation.scoreAvailable() && recommendation.riskScore() != null
                            && recommendation.riskScore() == 0 ? "현재 정량 개선 조치 불필요" : "정량 개선 효과가 확인된 대응안 없음",
                    recommendation != null && recommendation.riskScore() != null && recommendation.riskScore() == 0
                            ? LIGHT_GREEN : LIGHT_AMBER,
                    recommendation != null && recommendation.riskScore() != null && recommendation.riskScore() == 0 ? GREEN : AMBER);
            if (recommendation != null && !recommendation.decisionSupport().reviewTasks().isEmpty()) {
                var d = recommendation.decisionSupport().diagnostics();
                pdf.paragraph("평가 " + d.evaluatedCount() + "건 / 개선 효과 미확인 "
                        + d.noImprovementCount() + "건 / 조건 불충족 " + d.invalidCount()
                        + "건 / 종료일 악화 " + d.laterEndCount() + "건 / 신규 과부하 "
                        + d.overloadTransferCount() + "건", MUTED);
                if (!d.invalidReasons().isEmpty()) {
                    String reasons = d.invalidReasons().entrySet().stream()
                            .sorted(java.util.Map.Entry.comparingByKey())
                            .map(e -> e.getKey().label() + " " + e.getValue() + "건")
                            .collect(Collectors.joining(" / "));
                    pdf.paragraph("조건 불충족 사유: " + reasons, MUTED);
                }
                pdf.section("검토해야 할 사항");
                pdf.paragraph("· 남은 업무와 부족 공수, 선행 업무 완료 일정 확인", INK);
                pdf.paragraph("· 추가 인력 확보, 업무 범위 조정 또는 일정 재협의 검토", INK);
                if (recommendation.searchLimited()) {
                    pdf.paragraph("후보 평가 한도에 도달하여 추가 대안이 존재할 수 있습니다.", AMBER);
                }
            }
            renderReviewTasks(pdf, data);
            renderAdvisoryDetails(pdf, data, advisory);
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

        var bestDetails = recommendation.decisionSupport().taskGroups().stream()
                .flatMap(group -> group.alternatives().stream())
                .filter(alt -> alt.candidateId().equals(best.candidate().candidateId()))
                .findFirst();
        if (bestDetails.isPresent()) {
            var alt = bestDetails.get();
            var before = alt.before();
            var after = alt.after();
            pdf.ensureSpace(185);
            pdf.section("적용 후 남는 위험");
            pdf.table(new String[]{"비교 항목", "적용 전", "적용 후"},
                    new float[]{CONTENT_WIDTH - 252, 126, 126},
                    List.of(
                            new String[]{"지연 발생", before.delayedCount() + "건", after.delayedCount() + "건"},
                            new String[]{"지연 위험", before.delayRiskCount() + "건", after.delayRiskCount() + "건"},
                            new String[]{"진행 부진", before.progressBehindCount() + "건", after.progressBehindCount() + "건"},
                            new String[]{"과부하", before.overloadedCount() + "명", after.overloadedCount() + "명"},
                            new String[]{"영향 마일스톤", count(before.affectedMilestones(), "건"), count(after.affectedMilestones(), "건")},
                            new String[]{"영향 후행 업무", count(before.affectedSuccessors(), "건"), count(after.affectedSuccessors(), "건")},
                            new String[]{"최고 확인 부하율", percent(alt.beforeWorkload().highestKnownLoadPct()),
                                    percent(alt.afterWorkload().highestKnownLoadPct())}));
            if (!alt.countIncreases().isEmpty()) {
                pdf.paragraph("일부 판정별 건수가 증가했습니다. 상태 전환 및 추가 확인 사항을 확인하세요.", AMBER);
            }
            if (!alt.currentMembersConfirmed()) {
                pdf.paragraph("추천 인력의 현재 프로젝트 멤버 여부 확인 필요", AMBER);
            }
        }

        pdf.callout("적용 전 확인 사항",
                "액터는 현재 프로젝트 역할이며 업무 역량을 보장하지 않습니다. "
                        + "변경 조건의 실현 가능성, 실제 인력 가용 여부 및 업무 인수인계 조건을 "
                        + "구성원과 확인한 후 프로젝트 관리자가 적용 여부를 결정합니다.",
                LIGHT_AMBER, AMBER);

        pdf.paragraph(
                "각 대응 방안은 동일한 기준 분석에 독립적으로 적용한 "
                        + "결과입니다. 예상 감소량을 단순 합산해서는 안 됩니다.",
                MUTED);
        renderAdvisoryDetails(pdf, data, advisory);
    }

    /** Keep the task and its alternatives together visually. All values are replayed engine results. */
    private void renderGroupedRecommendations(RiskReportPdfLayout pdf, RiskReportData data) throws IOException {
        var recommendation = data.recommendations();
        var decision = recommendation.decisionSupport();
        pdf.paragraph("대응 방안별 예상 효과 / 평가 후보 " + recommendation.evaluatedCount()
                + "건, 반환 " + recommendation.recommendations().size() + "건"
                + (recommendation.searchLimited() ? " / 검색 한도 적용" : ""), MUTED);
        boolean firstGroup = true;
        for (var group : decision.taskGroups()) {
            if (!firstGroup) pdf.newPage(null, null);
            firstGroup = false;
            pdf.ensureSpace(210);
            String tasks = group.taskIds().stream().map(id -> taskName(data, id)).collect(Collectors.joining(", "));
            pdf.section("개선 효과 우선순위 " + group.priority() + ". " + tasks);
            for (var task : group.tasks()) {
                String evidence = "부족 공수 " + md(task.shortageMd().max(BigDecimal.ZERO))
                        + " / 후행 업무 " + task.affectedSuccessors() + "건 / 마일스톤 "
                        + task.affectedMilestones() + "건";
                if (task.assigneeOverloaded()) evidence += " / 담당자 과부하";
                pdf.paragraph(taskName(data, task.taskId()) + " : " + evidence, MUTED);
            }
            int optionNumber = 0;
            for (var alt : group.alternatives()) {
                var item = recommendation.recommendations().stream()
                        .filter(r -> r.assessment().candidate().candidateId().equals(alt.candidateId()))
                        .findFirst().orElseThrow().assessment();
                String title = "대안 " + (++optionNumber) + " - " + item.candidate().title()
                        + " / 전체 후보 순위 " + alt.originalPriority();
                var changes = item.candidate().changes().stream()
                        .map(change -> changeDescription(data, change)).toList();
                String effects = "예상 종료 " + date(item.beforeExpectedEnd()) + " -> " + date(item.afterExpectedEnd())
                        + " / 종료 지연 " + alt.before().projectDelayDays() + "일 -> "
                        + alt.after().projectDelayDays() + "일 / 최고 부하율 "
                        + percent(alt.beforeWorkload().highestKnownLoadPct()) + " -> "
                        + percent(alt.afterWorkload().highestKnownLoadPct());
                var warnings = new ArrayList<String>();
                if (alt.personnel().stream().anyMatch(p -> p.actorMatch()
                        != RiskMitigationDecisionSupport.ActorMatch.SAME_ACTOR)) warnings.add("상이한 또는 미확인 역할: 업무 수행 가능 여부 확인");
                if (!alt.currentMembersConfirmed()) warnings.add("현재 프로젝트 멤버 여부 확인");
                if (!alt.countIncreases().isEmpty()) warnings.add("일부 위험 판정 건수 증가 또는 상태 전환 확인");
                String warning = String.join(" / ", warnings);
                String remaining = remainingText(alt.after());
                int beforeDelay = alt.before().projectDelayDays();
                int afterDelay = alt.after().projectDelayDays();
                String comment = "분석 의견: " + (afterDelay < beforeDelay
                        ? "종료 지연을 " + (beforeDelay - afterDelay) + "영업일 줄이는 대안입니다."
                        : afterDelay > beforeDelay
                        ? "종료 지연이 증가하므로 점수 감소만으로 판단하면 안 됩니다."
                        : "종료 일정 개선 효과는 없습니다.")
                        + (alt.after().overloadedCount() > 0
                        ? " 적용 후 과부하 " + alt.after().overloadedCount() + "명이 남으므로 추가 공수 배분 검토가 필요합니다."
                        : " 적용 후 과부하 위험 인원은 0명입니다.");
                float required = pdf.sectionHeight(title) + 50 + 58 * ((alt.affectedPeople().size() + 1) / 2)
                        + pdf.paragraphHeight(effects) + pdf.paragraphHeight(remaining) + pdf.paragraphHeight(comment)
                        + (warnings.isEmpty() ? 0 : pdf.paragraphHeight(warning)) + 14;
                for (String change : changes) required += pdf.paragraphHeight(change);
                pdf.keepBlock(required);
                pdf.section(title);
                renderScorePair(pdf, item.displayBeforeScore(), item.displayAfterScore(), item.displayRiskReduction());
                for (String change : changes) pdf.paragraph(change, INK);
                renderPeopleCards(pdf, data, alt.affectedPeople(),
                        alt.personnel().stream().map(p -> p.userId()).collect(Collectors.toSet()));
                pdf.paragraph(effects, INK);
                pdf.paragraph(remaining, MUTED);
                pdf.paragraph(comment, INK);
                if (!warnings.isEmpty()) pdf.paragraph(warning, AMBER);
                pdf.gap(8);
                pdf.line(MARGIN, pdf.cursor(), PAGE_WIDTH - MARGIN, pdf.cursor(), BORDER, .6f);
                pdf.gap(6);
            }
        }
        renderCombinedRecommendations(pdf, data, decision.combinationSearch());
        renderReviewTasks(pdf, data);
        pdf.callout("적용 전 확인 사항", "현재 프로젝트 역할은 기술 역량을 보장하지 않습니다. "
                + "지원 가능 시간 및 인수인계 여부를 확인하고 PM이 결정합니다. "
                + "각 개별 대안은 독립 적용 결과로 감소량을 합산하지 않습니다.", LIGHT_AMBER, AMBER);
    }

    private void renderScorePair(RiskReportPdfLayout pdf, Integer before, Integer after, Integer delta) throws IOException {
        pdf.ensureSpace(50);
        float y = pdf.cursor();
        pdf.card(MARGIN, y, CONTENT_WIDTH, 43, WHITE);
        final String previous = score(before) + " -> ";
        pdf.drawText(MARGIN + 12, y + 26, previous, 19, true, INK);
        pdf.drawText(MARGIN + 12 + pdf.width(previous, 19, true), y + 26, score(after), 19, true,
                gradeColor(after));
        pdf.drawRightText(MARGIN + CONTENT_WIDTH - 12, y + 25, reduction(delta), 11, true,
                reductionColor(delta), 165);
        pdf.moveTo(y + 50);
    }

    private void renderPeopleCards(RiskReportPdfLayout pdf, RiskReportData data,
            List<RiskMitigationDecisionSupport.AffectedPerson> people, java.util.Set<Long> proposed) throws IOException {
        float width = (CONTENT_WIDTH - 8) / 2;
        // Single and joint comparisons use a stable left-to-right order: existing owner, then proposed staff.
        people = people.stream()
                .sorted(java.util.Comparator.comparing(
                        (RiskMitigationDecisionSupport.AffectedPerson person) -> proposed.contains(person.userId()))
                        .thenComparing(p -> p.userId()))
                .toList();
        for (int i = 0; i < people.size(); i += 2) {
            pdf.ensureSpace(58);
            float y = pdf.cursor();
            for (int j = i; j < Math.min(i + 2, people.size()); j++) {
                var p = people.get(j);
                var after = p.afterLoad();
                String role = p.currentActor() == null ? "역할 미확인" : switch (p.currentActor().name()) {
                    case "DEVELOPER" -> "개발자";
                    case "BUSINESS_OWNER" -> "현업";
                    case "PM" -> "PM";
                    case "QA" -> "QA";
                    case "PARTNER", "VENDOR", "EXTERNAL" -> "협력사";
                    default -> p.currentActor().name();
                };
                String title = (proposed.contains(p.userId()) ? "추천 인력 " : "기존 담당자 ")
                        + personName(data, p.userId()) + " / " + role;
                String label = pdf.fit(title, 9, false, width - 24);
                String values = (p.beforeLoad() == null ? "미산정" : percent(p.beforeLoad().loadPct()))
                        + " -> " + (after == null ? "미산정" : percent(after.loadPct()));
                Color c = after == null ? MUTED : switch (after.capacityStatus()) {
                    case EXHAUSTED -> AMBER;
                    case OVERLOADED -> RED;
                    case AVAILABLE -> GREEN;
                    case UNKNOWN -> MUTED;
                };
                float x = MARGIN + (j - i) * (width + 8);
                pdf.card(x, y, width, 51, BACKGROUND);
                pdf.drawText(x + 12, y + 15, label, 9, false, MUTED);
                pdf.drawText(x + 12, y + 31, pdf.fit(values, 14, true, width - 24), 14, true, c);
                String status = after == null ? "공수 미산정" : switch (after.capacityStatus()) {
                    case EXHAUSTED -> "가용 공수 소진";
                    case OVERLOADED -> "과부하";
                    case AVAILABLE -> "여유 " + md(after.excessMd().negate());
                    case UNKNOWN -> "공수 미산정";
                };
                pdf.drawText(x + 12, y + 44, pdf.fit(status, 8, false, width - 24), 8, false, c);
            }
            pdf.moveTo(y + 58);
        }
    }

    private void renderRemaining(RiskReportPdfLayout pdf, RiskMitigationDecisionSupport.RiskCounts a) throws IOException {
        pdf.paragraph(remainingText(a), MUTED);
    }

    private String remainingText(RiskMitigationDecisionSupport.RiskCounts a) {
        return "적용 후 남는 위험: 지연 발생 " + a.delayedCount() + "건 / 지연 위험 "
                + a.delayRiskCount() + "건 / 진행 부진 " + a.progressBehindCount() + "건 / 과부하 "
                + a.overloadedCount() + "명 / 영향 마일스톤 " + count(a.affectedMilestones(), "건")
                + " / 후행 업무 " + count(a.affectedSuccessors(), "건");
    }

    private void renderCombinedRecommendations(RiskReportPdfLayout pdf, RiskReportData data,
            RiskMitigationCombination.Search search) throws IOException {
        if (search.evaluatedCount() == 0) return;
        // Include the first combination card when choosing the page for the heading.
        if (!search.options().isEmpty()) pdf.newPage(null, null);
        pdf.ensureSpace(search.options().isEmpty() ? 125 : 280);
        pdf.section("복합 대응 방안");
        pdf.paragraph("서로 다른 업무의 개별 인력 대안 2개를 동시 적용하여 재계산한 결과. 평가 "
                + search.evaluatedCount() + "건 / 조건 위반 " + search.rejectedCount() + "건"
                + (search.searchLimited() ? " / 검색 한도 적용" : "")
                + ". 반환된 개별 후보 범위 내 비교이며 전체 최적해를 보장하지 않습니다.", MUTED);
        if (search.options().isEmpty()) {
            pdf.paragraph("각 단독 대안보다 점수가 개선되며 적용 조건을 충족하는 조합 없음", MUTED);
            return;
        }
        int comboNumber = 0;
        for (var option : search.options()) {
            pdf.ensureSpace(175);
            String title = option.objectives().stream().map(o -> switch (o) {
                case SCORE_REDUCTION -> "점수 감소 우선";
                case SCHEDULE -> "종료 일정 우선";
                case WORKLOAD -> "부하 완화 우선";
            }).collect(Collectors.joining(" / "));
            pdf.section("복합 대안 " + (++comboNumber) + " / " + title);
            renderScorePair(pdf, option.beforeScore(), option.afterScore(), option.displayRiskReduction());
            for (var c : option.changes()) pdf.paragraph(changeDescription(data, c), INK);
            var proposed = option.changes().stream().flatMap(c -> c.assigneeIds().stream()).collect(Collectors.toSet());
            renderPeopleCards(pdf, data, option.affectedPeople(), proposed);
            pdf.paragraph("예상 종료 " + date(option.expectedEnd()) + " / 종료 지연 "
                    + option.after().projectDelayDays() + "일 / 최고 부하율 "
                    + percent(option.afterWorkload().highestKnownLoadPct()), INK);
            renderRemaining(pdf, option.after());
            if (!option.roleConfirmationUserIds().isEmpty()) pdf.paragraph("추천 인력의 역할 및 업무 수행 가능 여부 확인", AMBER);
        }
    }

    private void renderReviewTasks(RiskReportPdfLayout pdf, RiskReportData data) throws IOException {
        if (data.recommendations() == null || data.recommendations().decisionSupport().reviewTasks().isEmpty()) return;
        pdf.section("추가 확인 필요 업무");
        pdf.paragraph("현재 대응안이 없는 업무 중 일정이나 공수 확인이 필요한 업무", MUTED);
        var rows = data.recommendations().decisionSupport().reviewTasks().stream()
                .map(task -> new String[]{taskName(data, task.taskId()), delayLabel(task.delayJudgment()),
                        task.impactStatus() == ImpactStatus.PROJECT_END ? "종료일" : impactLabel(task.impactStatus()), task.expectedDelayWorkdays() + "일",
                        task.ownAdditionalDelayWorkdays() > 0 ? "부족 공수 및 자체 지연 확인"
                                : task.assigneeOverloaded() ? "업무 배분 확인"
                                : task.expectedDelayWorkdays() > 0 ? "선행 업무 확인"
                                : task.delayJudgment() == DelayJudgment.DELAY_OCCURRED ? "완료 계획 확인"
                                : task.delayJudgment() == DelayJudgment.PROGRESS_BEHIND ? "진척 확인"
                                : "영향 범위 확인"})
                .toList();
        pdf.table(new String[]{"업무", "판정", "영향 범위", "예상 지연", "확인 사항"},
                new float[]{CONTENT_WIDTH - 403, 69, 73, 59, 202}, rows);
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
                : reduction > 0 ? LIGHT_GREEN : LIGHT_RED;
        pdf.card(x, y, width, 50, background);
        pdf.drawText(x + 12, y + 17, "예상 개선 효과", 9, false, MUTED);
        pdf.drawText(x + 12, y + 38,
                pdf.fit(reduction(reduction), 17, true, width - 24), 17, true, accent);
        pdf.moveTo(y + 64);
    }

    private Color reductionColor(final Integer amount) {
        return amount == null || amount == 0 ? MUTED : amount > 0 ? GREEN : RED;
    }

    /**
     * 5. 저장된 시나리오 비교 및 분석 기준.
     */
    private void renderScenarios(
            final RiskReportPdfLayout pdf,
            final RiskReportData data) throws IOException {

        pdf.beginGroup("6. 리스크 개선 시나리오", subtitle(data), 330);

        pdf.section("저장된 시나리오 비교");
        final var ordered = data.scenarios().stream()
                .sorted(java.util.Comparator.comparing(
                        (org.wonik.coreviaai_be.domain.management.risk.service.RiskScenarioService.ScenarioView sc)
                                -> sc.simulation().riskReduction(),
                        java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder()))
                        .thenComparing(sc -> sc.scenarioId()))
                .toList();
        pdf.paragraph(
                "동일한 기준 분석의 저장 시나리오 "
                        + data.totalScenarioCount()
                        + "건 중 "
                        + data.scenarios().size()
                        + "건 표시",
                MUTED);

        if (ordered.isEmpty()) pdf.paragraph("저장된 시나리오 없음", MUTED);
        for (var scenario : ordered) {
            pdf.ensureSpace(160);

            final var sim =
                    scenario.simulation();

            final var after =
                    sim.after();

            pdf.section(
                    "시나리오: "
                            + scenario.name());

            renderScenarioComparison(pdf, sim.before().riskScore(), sim.after().riskScore(),
                    sim.before().projectDelayDays(), after.projectDelayDays(), sim.displayRiskReduction(),
                    date(after.projectExpectedEnd()), after.overloadedCount());
            for (var change : sim.changes()) {

                pdf.paragraph(
                        changeDescription(data, change),
                        INK);
            }

            pdf.section("적용 후에도 확인해야 할 사항");
            pdf.paragraph(
                    "지연 발생 "
                            + after.delayedCount()
                            + "건 / 지연 위험 "
                            + after.delayRiskCount()
                            + "건 / 진행 부진 "
                            + after.progressBehindCount()
                            + "건 / 과부하 "
                            + after.overloadedCount()
                            + "명",
                    after.delayedCount() == 0 && after.delayRiskCount() == 0
                            && after.progressBehindCount() == 0 && after.overloadedCount() == 0 ? GREEN : AMBER);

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

        if (data.history().size() != 1) renderHistoryTable(pdf, data);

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
                                score(row.item().riskScore()) + " (" + grade(row.item().riskScore()) + ")",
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
    private void renderConclusion(RiskReportPdfLayout pdf, RiskReportData data,
            RiskMitigationProjectAdvisory.View advisory) throws IOException {
        pdf.chapter("III. 결론 - 종합 판단 및 후속 조치", subtitle(data));
        pdf.subsection("1. 종합 분석 의견");
        var summary = data.score().summary();
        float y = pdf.cursor();
        float gaugeW = 188;
        float x = MARGIN + gaugeW + 10;
        float w = CONTENT_WIDTH - gaugeW - 10;
        pdf.card(MARGIN, y, gaugeW, 155, WHITE);
        pdf.drawText(MARGIN + 14, y + 19, "프로젝트 위험 점수", 11, true, INK);
        pdf.gauge(MARGIN + gaugeW / 2, y + 97, 55, data.score().riskScore());
        gradeBadge(pdf, MARGIN + gaugeW / 2, y + 113, data.score().riskScore());
        pdf.drawCenteredText(MARGIN + gaugeW / 2, y + 146, "0 안전 / 1~29 주의 / 30~100 위험", 8, false, MUTED);
        pdf.card(x, y, w, 155, WHITE);
        pdf.drawText(x + 14, y + 19, "핵심 위험 지표", 11, true, INK);
        long signals = summary.delayOccurred() + summary.delayRisk() + summary.progressBehind();
        long ending = summary.projectEndImpact();
        conclusionBar(pdf, x, y + 39, w, "지연 신호 업무", signals, data.tasks().size(), "건", AMBER);
        conclusionBar(pdf, x, y + 81, w, "과부하 위험 담당자", summary.overloadedCount(), data.persons().size(), "명", RED);
        conclusionBar(pdf, x, y + 123, w, "프로젝트 종료 영향 업무", ending, data.tasks().size(), "건", AMBER);
        pdf.moveTo(y + 163);
        y = pdf.cursor();
        pdf.roundedRect(MARGIN, y, CONTENT_WIDTH, 58, 7, BACKGROUND, null);
        float col = CONTENT_WIDTH / 3;
        for (int i = 1; i < 3; i++) pdf.line(MARGIN + col * i, y + 9, MARGIN + col * i, y + 49, BORDER, .7f);
        String[] labels = {"계획 마감일", "예상 종료일", "예상 지연"};
        String[] values = {date(data.projectPlannedEnd()), date(data.projectExpectedEnd()),
                data.projectExpectedEnd() == null ? "미산정" : data.projectDelayDays() + "일"};
        for (int i = 0; i < 3; i++) {
            float cx = MARGIN + col * i + 13;
            pdf.drawText(cx, y + 18, labels[i], 10, true, MUTED);
            pdf.drawText(cx, y + 43, values[i], 19, true, i == 2 && data.projectExpectedEnd() != null
                    ? data.projectDelayDays() > 0 ? RED : GREEN : INK);
        }
        pdf.drawRightText(MARGIN + CONTENT_WIDTH - 10, y + 42, "영업일 기준", 8, false, MUTED, 77);
        pdf.moveTo(y + 64);
        BigDecimal highest = data.persons().stream().map(row -> row.result().w04()).filter(Objects::nonNull)
                .max(BigDecimal::compareTo).orElse(null);
        BigDecimal excess = data.persons().stream().anyMatch(row -> row.result().w03() == null) ? null
                : data.persons().stream().map(row -> row.result().w03().max(BigDecimal.ZERO)).reduce(BigDecimal.ZERO, BigDecimal::add);
        pdf.paragraph("지연 발생 " + summary.delayOccurred() + "건 / 진행 부진 " + summary.progressBehind()
                + "건 / 최고 부하율 " + percent(highest) + " / 초과 공수 " + md(excess), MUTED);

        var rec = data.recommendations();
        boolean noAttention = data.score().riskScore() != null && data.score().riskScore() == 0
                && data.tasks().stream().noneMatch(row -> needsAttention(row.result()))
                && data.persons().stream().noneMatch(row -> row.result().judgment() == OverloadJudge.Judgment.OVERLOAD_RISK);
        boolean hasOptions = rec != null && (!rec.recommendations().isEmpty() || !rec.decisionSupport().combinationSearch().options().isEmpty());
        pdf.subsection("2. 권고 대응안");
        if (hasOptions) {
            var chosen = advisory == null ? null : advisory.optionRefs().stream()
                    .filter(ref -> ref.alias().equals(advisory.advice().preferredOption())).findFirst().orElse(null);
            String title = "엔진 기준 우선 검토 대안";
            Integer before = data.score().riskScore(), after = null, delta = null;
            if (chosen != null && chosen.combinationId() != null) {
                var c = rec.decisionSupport().combinationSearch().options().stream()
                        .filter(o -> chosen.combinationId().equals(o.combinationId())).findFirst().orElseThrow();
                title = "LLM 우선 검토: 복합 대응안";
                before = c.beforeScore(); after = c.afterScore(); delta = c.displayRiskReduction();
            } else if (!rec.recommendations().isEmpty()) {
                var first = rec.recommendations().get(0);
                if (chosen != null && chosen.candidateId() != null) {
                    first = rec.recommendations().stream().filter(o -> chosen.candidateId().equals(o.assessment().candidate().candidateId())).findFirst().orElse(first);
                    title = "LLM 우선 검토: " + first.assessment().candidate().title();
                } else title += ": " + first.assessment().candidate().title();
                before = first.assessment().displayBeforeScore(); after = first.assessment().displayAfterScore();
                delta = first.assessment().displayRiskReduction();
            }
            if (after != null) {
                pdf.paragraph(title, INK);
                renderScorePair(pdf, before, after, delta);
            }
            if (advisory != null && "NONE".equals(advisory.advice().preferredOption()))
                pdf.paragraph("LLM 의견: 우선 검토 대안 미선택", AMBER);
        } else if (noAttention) {
            pdf.callout("현재 추가 조치 대상 없음", "기존 계획 유지 및 진척 업데이트 확인", LIGHT_GREEN, GREEN);
        } else {
            pdf.callout(recommendationsMessage(data), noOptionConclusion(data), LIGHT_AMBER, AMBER);
        }
        if (!data.scenarios().isEmpty()) {
            var saved = data.scenarios().stream().sorted(java.util.Comparator
                    .comparing((org.wonik.coreviaai_be.domain.management.risk.service.RiskScenarioService.ScenarioView sc)
                            -> sc.simulation().riskReduction(), java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder()))
                    .thenComparing(sc -> sc.scenarioId())).findFirst().orElseThrow();
            var sim = saved.simulation();
            pdf.keepBlock(105);
            pdf.paragraph("저장 시나리오: " + saved.name(), INK);
            renderScenarioComparison(pdf, sim.before().riskScore(), sim.after().riskScore(),
                    sim.before().projectDelayDays(), sim.after().projectDelayDays(), sim.displayRiskReduction(),
                    date(sim.after().projectExpectedEnd()), sim.after().overloadedCount());
        }
        List<String> followSteps = new ArrayList<>();
        List<String> followLabels = new ArrayList<>();
        if (advisory != null) {
            String next = advisoryText(data, advisory, advisory.advice().pmNextSteps());
            for (String step : next.split("(?<=[.!?])\\s+")) {
                if (!step.isBlank()) {
                    followSteps.add(step);
                    followLabels.add("");
                }
            }
        } else if (noAttention) {
            followSteps.add("기존 계획 유지 및 다음 진척 업데이트 확인");
            followLabels.add("진척 점검");
        } else {
            followSteps.add("남은 업무 및 부족 공수, 선행 업무 완료 일정 확인");
            followLabels.add("일정 점검");
            followSteps.add(hasOptions ? "지원 인력의 실제 역량 및 가용 공수 확인"
                    : "추가 인력 확보 또는 기존 업무 범위 조정 검토");
            followLabels.add("인력 조정 검토");
            followSteps.add("마감일 및 변경 범위 협의 후 재분석");
            followLabels.add("PM 결정");
        }
        // Keep the heading and complete compact cards together whenever they fit on one page.
        float followHeight = pdf.sectionHeight("3. 후속 조치");
        if (advisory != null) followHeight += pdf.paragraphHeight("LLM 제안 반영");
        for (int i = 0; i < followSteps.size(); i++) {
            followHeight += followUpHeight(pdf, followLabels.get(i), followSteps.get(i)) + 6;
        }
        pdf.keepBlock(Math.max(followHeight, 85));
        pdf.subsection("3. 후속 조치");
        if (advisory != null) pdf.paragraph("LLM 제안 반영", MUTED);
        for (int i = 0; i < followSteps.size(); i++) {
            followUp(pdf, i + 1, followLabels.get(i), followSteps.get(i));
        }
    }

    static String grade(Integer score) {
        return score == null ? "미산정" : score == 0 ? "안전" : score < 30 ? "주의" : "위험";
    }

    static Color gradeColor(Integer score) {
        return score == null ? MUTED : score == 0 ? GREEN : score < 30 ? AMBER : RED;
    }

    private void gradeBadge(RiskReportPdfLayout pdf, float center, float y, Integer score) throws IOException {
        String label = grade(score);
        float width = pdf.width(label, 8.5f, true) + 12;
        pdf.badge(center - width / 2, y, label, width + 1, gradeColor(score),
                score == null ? BACKGROUND : score == 0 ? LIGHT_GREEN : score < 30 ? LIGHT_AMBER : LIGHT_RED);
    }

    private void conclusionBar(RiskReportPdfLayout pdf, float x, float y, float w,
            String label, Number count, int total, String unit, Color color) throws IOException {
        pdf.drawText(x + 14, y, label, 10, false, MUTED);
        pdf.drawRightText(x + w - 14, y, (count == null ? "-" : count) + " / " + total + unit,
                12, true, count == null ? MUTED : count.longValue() == 0 ? GREEN : color, 100);
        pdf.progressBar(x + 14, y + 8, w - 28, 6,
                count == null || total == 0 ? Double.NaN : count.doubleValue(),
                Math.max(1, total), count != null && count.longValue() == 0 ? GREEN : color);
    }

    private float followUpHeight(RiskReportPdfLayout pdf, String title, String text) throws IOException {
        return (title.isBlank() ? 18 : 32) + pdf.wrap(text, 10.5f, false, CONTENT_WIDTH - 58).size() * 15;
    }

    private void followUp(RiskReportPdfLayout pdf, int index, String title, String text) throws IOException {
        var lines = pdf.wrap(text, 10.5f, false, CONTENT_WIDTH - 58);
        float height = followUpHeight(pdf, title, text);
        pdf.keepBlock(height + 6);
        float y = pdf.cursor();
        pdf.card(MARGIN, y, CONTENT_WIDTH, height, WHITE);
        pdf.drawText(MARGIN + 12, y + 25, String.valueOf(index), 16, true, MUTED);
        if (!title.isBlank()) pdf.drawText(MARGIN + 36, y + 17, title, 11, true, INK);
        float firstLine = title.isBlank() ? y + 19 : y + 34;
        for (int j = 0; j < lines.size(); j++) pdf.drawText(MARGIN + 36, firstLine + j * 15, lines.get(j), 10.5f, false, INK);
        pdf.moveTo(y + height + 6);
    }

    private void renderScenarioComparison(RiskReportPdfLayout pdf, Integer before, Integer after,
            int beforeDays, int afterDays, Integer delta, String expectedEnd, long overloaded) throws IOException {
        pdf.keepBlock(90);
        float y = pdf.cursor(), w = CONTENT_WIDTH / 2;
        pdf.card(MARGIN, y, CONTENT_WIDTH, 82, WHITE);
        pdf.line(MARGIN + w, y + 9, MARGIN + w, y + 62, BORDER, .7f);
        String[] labels = {"위험 점수", "종료 지연"};
        String[] a = {score(before), beforeDays + "일"};
        String[] b = {score(after), afterDays + "일"};
        Color endColor = afterDays > 0 ? RED : GREEN;
        for (int i = 0; i < 2; i++) {
            float x = MARGIN + w * i;
            Color c = i == 0 ? gradeColor(after) : endColor;
            pdf.drawText(x + 12, y + 15, labels[i], 10, true, INK);
            pdf.drawCenteredText(x + w * .34f, y + 31, "적용 전", 8, false, MUTED);
            pdf.drawCenteredText(x + w * .78f, y + 31, "적용 후", 8, false, c);
            pdf.drawCenteredText(x + w * .34f, y + 49, a[i], 17, true, MUTED);
            pdf.drawCenteredText(x + w * .56f, y + 49, "→", 12, false, MUTED);
            pdf.drawCenteredText(x + w * .78f, y + 49, b[i], 17, true, c);
            if (i == 0) {
                pdf.drawCenteredText(x + w * .34f, y + 61, grade(before), 8, true, gradeColor(before));
                pdf.drawCenteredText(x + w * .78f, y + 61, grade(after), 8, true, c);
            }
        }
        pdf.drawText(MARGIN + 12, y + 74, "예상 종료일 " + expectedEnd + " / 과부하 " + overloaded + "명", 8, false, MUTED);
        pdf.drawRightText(MARGIN + CONTENT_WIDTH - 12, y + 74,
                delta != null && delta == 0 ? "표시상 동일" : reduction(delta), 8, true, reductionColor(delta), 100);
        pdf.moveTo(y + 90);
    }

    /** Show a bounded, verified graph excerpt; I05 is aggregate for each successor. */
    private void renderDependencyEvidence(RiskReportPdfLayout pdf, RiskReportData data) throws IOException {
        var groups = data.recommendations().decisionSupport().dependencyLinks().stream()
                .filter(e -> e.successorInboundDelayWorkdays() > 0)
                .collect(Collectors.groupingBy(RiskMitigationDecisionSupport.DependencyEvidence::successorId));
        if (groups.isEmpty()) return;
        var rows = groups.values().stream().sorted(java.util.Comparator
                .<List<RiskMitigationDecisionSupport.DependencyEvidence>>comparingInt(
                        list -> list.get(0).successorInboundDelayWorkdays()).reversed()
                .thenComparingLong(list -> list.get(0).successorId())).limit(3)
                .map(edges -> {
                    var e = edges.get(0);
                    String predecessors = edges.stream().map(link -> taskName(data, link.predecessorId()))
                            .distinct().collect(Collectors.joining(", "));
                    return predecessors + " → " + taskName(data, e.successorId())
                            + " / 후행 전체 선행 영향 " + e.successorInboundDelayWorkdays()
                            + "일 / 자체 추가 지연 " + e.successorOwnAdditionalDelayWorkdays() + "일";
                }).collect(Collectors.joining("\n"));
        pdf.callout("스냅샷 선후행 연결 (영업일 기준, 최대 3개 후행 업무)",
                rows + "\n· 선행 영향은 후행 업무 기준 합계이며 개별 선행 업무의 기여량이 아님",
                BACKGROUND, INK);
    }

    private void renderAdvisoryDetails(RiskReportPdfLayout pdf, RiskReportData data,
            RiskMitigationProjectAdvisory.View advisory) throws IOException {
        if (advisory == null) return;
        pdf.section("AI 분석 의견 (LLM)");
        pdf.paragraph(advisoryText(data, advisory, advisory.advice().rootCause()), INK);
        renderDependencyEvidence(pdf, data);
        pdf.paragraph(advisoryText(data, advisory, advisory.advice().priorityReason()), INK);
        pdf.paragraph(advisoryText(data, advisory, advisory.advice().alternativeTradeoffs()), INK);
        pdf.paragraph(advisoryText(data, advisory, advisory.advice().decisionBasis()), INK);
        pdf.paragraph(advisoryText(data, advisory, advisory.advice().preconditions()), INK);
    }





    /**
     * Markdown companion of the conclusion and validated project advisory.
     * Uses the same snapshot/diagnostics/option checks and alias restoration
     * as the PDF. Never calls a model or computes a new risk assessment.
     */
    public String conclusionMarkdown(RiskReportData data, RiskMitigationProjectAdvisory.View supplied) {
        var advisory = matchingAdvisory(data, supplied);
        var summary = data.score().summary();
        var rec = data.recommendations();
        boolean noAttention = data.score().riskScore() != null && data.score().riskScore() == 0
                && data.tasks().stream().noneMatch(row -> needsAttention(row.result()))
                && data.persons().stream().noneMatch(row -> row.result().judgment() == OverloadJudge.Judgment.OVERLOAD_RISK);
        boolean hasOptions = rec != null && (!rec.recommendations().isEmpty()
                || !rec.decisionSupport().combinationSearch().options().isEmpty());
        StringBuilder out = new StringBuilder("### 결론 — 종합 판단 및 후속 조치\n\n");
        out.append("**1. 종합 분석 의견**\n\n")
                .append("- 프로젝트 위험 점수: ").append(score(data.score().riskScore()))
                .append(" (").append(grade(data.score().riskScore())).append(")\n")
                .append("- 지연 발생 ").append(summary.delayOccurred()).append("건 / 지연 위험 ")
                .append(summary.delayRisk()).append("건 / 진행 부진 ").append(summary.progressBehind()).append("건\n")
                .append("- 과부하 위험 담당자 ").append(summary.overloadedCount()).append(" / ").append(data.persons().size()).append("명 / 프로젝트 종료 영향 업무 ")
                .append(summary.projectEndImpact()).append(" / ").append(data.tasks().size()).append("건\n")
                .append("- 계획 종료일: ").append(date(data.projectPlannedEnd())).append(" / 예상 종료일: ")
                .append(date(data.projectExpectedEnd())).append(" / 예상 종료 지연: ")
                .append(data.projectExpectedEnd() == null ? "미산정" : data.projectDelayDays() + "영업일").append("\n\n");
        BigDecimal highest = data.persons().stream().map(row -> row.result().w04()).filter(Objects::nonNull)
                .max(BigDecimal::compareTo).orElse(null);
        BigDecimal excess = data.persons().stream().anyMatch(row -> row.result().w03() == null) ? null
                : data.persons().stream().map(row -> row.result().w03().max(BigDecimal.ZERO)).reduce(BigDecimal.ZERO, BigDecimal::add);
        out.append("- 최고 확인 부하율: ").append(percent(highest)).append(" / 초과 공수: ").append(md(excess)).append("\n\n");
        if (advisory != null) {
            out.append("**AI 분석 의견 (LLM · 저장 시 검증된 의견)**\n\n")
                .append(mdConclusionText(advisoryText(data, advisory, advisory.advice().rootCause()))).append("\n\n")
                .append("**AI 대응안 비교 및 선정 근거**\n\n")
                .append(mdConclusionText(advisoryText(data, advisory, advisory.advice().priorityReason()))).append("\n\n")
                .append(mdConclusionText(advisoryText(data, advisory, advisory.advice().alternativeTradeoffs()))).append("\n\n")
                .append("**판단 근거**\n\n")
                .append(mdConclusionText(advisoryText(data, advisory, advisory.advice().decisionBasis()))).append("\n\n")
                .append("**적용 전 확인 조건**\n\n")
                .append(mdConclusionText(advisoryText(data, advisory, advisory.advice().preconditions()))).append("\n\n");
        } else {
            out.append("저장 시 재사용 가능한 검증된 LLM 의견이 확인되지 않았습니다. 새로운 모델 호출 없이 서버 분석 근거와 규칙 기반 권고를 제공합니다.\n\n");
        }
        out.append("**2. 권고 대응안**\n\n");
        if (hasOptions) {
            var chosen = advisory == null ? null : advisory.optionRefs().stream()
                    .filter(ref -> ref.alias().equals(advisory.advice().preferredOption())).findFirst().orElse(null);
            if (chosen != null && chosen.combinationId() != null) {
                var c = rec.decisionSupport().combinationSearch().options().stream()
                        .filter(o -> chosen.combinationId().equals(o.combinationId())).findFirst().orElseThrow();
                out.append("- LLM 우선 검토: 복합 대응안\n- 위험 점수: ")
                        .append(score(c.beforeScore())).append(" → ").append(score(c.afterScore()))
                        .append(" / 변화: ").append(reduction(c.displayRiskReduction()))
                        .append(" / 예상 종료일: ").append(date(c.expectedEnd())).append("\n");
            } else if (!rec.recommendations().isEmpty()) {
                var first = rec.recommendations().get(0);
                if (chosen != null && chosen.candidateId() != null)
                    first = rec.recommendations().stream().filter(o -> chosen.candidateId().equals(o.assessment().candidate().candidateId())).findFirst().orElse(first);
                var a = first.assessment();
                out.append("- ").append(chosen != null && chosen.candidateId() != null ? "LLM 우선 검토: " : "엔진 기준 우선 검토 대안: ")
                        .append(mdConclusionText(a.candidate().title())).append("\n- 위험 점수: ")
                        .append(score(a.displayBeforeScore())).append(" → ").append(score(a.displayAfterScore()))
                        .append(" / 변화: ").append(reduction(a.displayRiskReduction())).append("\n- 예상 종료 지연: ")
                        .append(a.beforeDelayDays()).append(" → ").append(a.afterDelayDays()).append("영업일 / 예상 종료일: ")
                        .append(date(a.afterExpectedEnd())).append("\n");
            } else {
                out.append("- 검증된 복합 대응안이 있습니다. 위 복합 대응안 표의 결과를 비교해 주세요.\n");
            }
            if (advisory != null && "NONE".equals(advisory.advice().preferredOption()))
                out.append("- LLM 의견: 우선 검토 대안 미선택\n");
        } else if (noAttention) {
            out.append("현재 추가 조치 대상이 없습니다. 기존 계획을 유지하고 진척 업데이트를 확인해 주세요.\n");
        } else {
            out.append(mdConclusionText(recommendationsMessage(data))).append("\n\n")
                    .append(mdConclusionText(noOptionConclusion(data))).append("\n");
        }
        if (!data.scenarios().isEmpty()) {
            var saved = data.scenarios().stream().sorted(java.util.Comparator
                    .comparing((org.wonik.coreviaai_be.domain.management.risk.service.RiskScenarioService.ScenarioView sc)
                            -> sc.simulation().riskReduction(), java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder()))
                    .thenComparing(sc -> sc.scenarioId())).findFirst().orElseThrow();
            var sim = saved.simulation();
            out.append("\n- 저장 시나리오: ").append(mdConclusionText(saved.name())).append("\n")
                    .append("- 위험 점수: ").append(score(sim.before().riskScore())).append(" → ").append(score(sim.after().riskScore()))
                    .append(" / 변화: ").append(reduction(sim.displayRiskReduction()))
                    .append(" / 종료 지연: ").append(sim.before().projectDelayDays()).append(" → ")
                    .append(sim.after().projectDelayDays()).append("영업일 / 예상 종료일: ")
                    .append(date(sim.after().projectExpectedEnd())).append(" / 적용 후 과부하 위험: ")
                    .append(sim.after().overloadedCount()).append("명\n");
        }
        out.append("\n**3. PM 후속 조치**\n\n");
        if (advisory != null) {
            for (String step : advisoryText(data, advisory, advisory.advice().pmNextSteps()).split("(?<=[.!?])\\s+")) {
                if (!step.isBlank()) out.append("- ").append(mdConclusionText(step)).append("\n");
            }
        } else if (noAttention) {
            out.append("- 기존 계획 유지 및 다음 진척 업데이트를 확인해 주세요.\n");
        } else {
            out.append("- 남은 업무 및 부족 공수, 선행 업무 완료 일정을 확인해 주세요.\n")
                    .append(hasOptions ? "- 지원 인력의 실제 역량 및 가용 공수를 확인해 주세요.\n"
                            : "- 추가 인력 확보 또는 기존 업무 범위 조정을 검토해 주세요.\n")
                    .append("- 마감일 및 변경 범위 협의 후 재분석해 주세요.\n");
        }
        return out.append("\n대응 방안은 가상 결과이며, 실제 변경은 PM 결정 후 반영됩니다.\n").toString();
    }

    private static String mdConclusionText(String value) {
        return value == null ? "" : value.replaceAll("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]", " ")
                .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\\", "\\\\").replace("*", "\\*").replace("_", "\\_")
                .replace("[", "\\[").replace("]", "\\]").replace("`", "\\`");
    }

    private RiskMitigationProjectAdvisory.View matchingAdvisory(RiskReportData data,
            RiskMitigationProjectAdvisory.View advisory) {
        if (advisory == null || data.recommendations() == null
                || !"READY".equals(advisory.status()) || !"LLM".equals(advisory.source()) || advisory.advice() == null
                || !Objects.equals(data.snapshotId(), advisory.snapshotId())
                || !Objects.equals(data.recommendations().decisionSupport().diagnostics(), advisory.candidateDiagnostics())) return null;
        var optionIds = data.recommendations().recommendations().stream()
                .map(r -> r.assessment().candidate().candidateId()).collect(Collectors.toSet());
        var combinationIds = data.recommendations().decisionSupport().combinationSearch().options().stream()
                .map(o -> o.combinationId()).collect(Collectors.toSet());
        if (advisory.optionRefs().stream().anyMatch(ref -> ref.candidateId() != null
                ? !optionIds.contains(ref.candidateId()) : !combinationIds.contains(ref.combinationId()))) return null;
        return advisory;
    }

    private String advisoryText(RiskReportData data, RiskMitigationProjectAdvisory.View advisory, String text) {
        if (text == null) return "";
        text = text.replace("잔존 위험", "대응 후 남는 위험")
                .replace("잔존 과부하", "대응 후 남는 과부하")
                .replace("잔존 지연", "대응 후 남는 지연")
                .replace("BUSINESS_OWNER", "현업")
                .replace("DEVELOPER", "개발자")
                .replace("DELAY_OCCURRED", "지연 발생")
                .replace("DELAY_RISK", "지연 위험")
                .replace("PROGRESS_BEHIND", "진행 부진")
                .replace("PROJECT_END", "프로젝트 종료")
                .replace("FINISH_TO_START", "완료 후 시작");
        var names = new java.util.HashMap<String, String>();
        advisory.taskRefs().forEach((key, id) -> names.put(key, taskName(data, id)));
        advisory.personRefs().forEach((key, id) -> names.put(key, personName(data, id)));
        int pair = 0;
        for (var ref : advisory.optionRefs()) {
            if (ref.candidateId() != null) {
                var ranked = data.recommendations().recommendations().stream()
                        .filter(r -> ref.candidateId().equals(r.assessment().candidate().candidateId()))
                        .findFirst().orElse(null);
                if (ranked != null) names.put(ref.alias(), "단독 대안 전체 순위 " + ranked.priority() + " ("
                        + ranked.assessment().candidate().changes().stream().map(c -> taskName(data, c.taskId()))
                                .distinct().collect(Collectors.joining(", ")) + ")");
            } else if (ref.combinationId() != null) {
                var option = data.recommendations().decisionSupport().combinationSearch().options().stream()
                        .filter(o -> ref.combinationId().equals(o.combinationId())).findFirst().orElse(null);
                if (option != null) names.put(ref.alias(), "복합 대안 " + (++pair) + " ("
                        + option.changes().stream().map(c -> taskName(data, c.taskId()))
                                .distinct().collect(Collectors.joining(", ")) + ")");
            }
        }
        names.put("NONE", "선택할 검증 대안 없음");
        names.put("NO_AVAILABLE_HELPER", "지원 가능 인력 없음");
        names.put("NO_ELIGIBLE_TASK", "탐색 조건에 맞는 대상 업무 없음");
        names.put("NO_EVALUATED_OPTION", "평가 후보 없음");
        names.put("NO_VERIFIED_OPTION", "검증된 개선 대안 없음");
        names.put("OPTIONS_AVAILABLE", "검증 대안 있음");
        return resolveAdvisoryAliases(text, names);
    }

    // Display only: choose the particle after restoring the authorized label.
    static String resolveAdvisoryAliases(String text, java.util.Map<String, String> names) {
        var matcher = java.util.regex.Pattern.compile(
                "(?<![A-Z_])(TASK_[A-Z]+|PERSON_[A-Z]+|OPTION_[A-Z]+|COMBO_[A-Z]+"
                + "|NO_AVAILABLE_HELPER|NO_ELIGIBLE_TASK|NO_EVALUATED_OPTION|NO_VERIFIED_OPTION|OPTIONS_AVAILABLE|NONE)(?![A-Z_])"
                + "(?:(이라고|라고|이라면|라면|이랑|랑|이나|나|으로|로|은|는|이|가|을|를|과|와)"
                + "(?=$|[^\\p{L}\\p{N}_]|(?:도|는|만)(?=$|[^\\p{L}\\p{N}_])))?")
                .matcher(text);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String alias = matcher.group(1);
            String label = names.getOrDefault(alias, "확인 필요 대상");
            String particle = matcher.group(2);
            if (particle != null) {
                int ending = labelEnding(label);
                // Avoid guessing how an arbitrary Latin name, digit or acronym is read.
                if (ending < 0) {
                    label += alias.startsWith("TASK_") ? " 업무"
                            : alias.startsWith("PERSON_") ? " 담당자"
                            : alias.startsWith("OPTION_") || alias.startsWith("COMBO_") ? " 대응안" : " 항목";
                    ending = labelEnding(label);
                }
                boolean batchim = ending != 0;
                particle = switch (particle) {
                    case "은", "는" -> batchim ? "은" : "는";
                    case "이", "가" -> batchim ? "이" : "가";
                    case "을", "를" -> batchim ? "을" : "를";
                    case "과", "와" -> batchim ? "과" : "와";
                    case "으로", "로" -> batchim && ending != 8 ? "으로" : "로";
                    case "이나", "나" -> batchim ? "이나" : "나";
                    case "이랑", "랑" -> batchim ? "이랑" : "랑";
                    case "이라고", "라고" -> batchim ? "이라고" : "라고";
                    case "이라면", "라면" -> batchim ? "이라면" : "라면";
                    default -> particle;
                };
                label += particle;
            }
            matcher.appendReplacement(result, java.util.regex.Matcher.quoteReplacement(label));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private static int labelEnding(String label) {
        String value = label.stripTrailing();
        while (!value.isEmpty() && ")]}》〉」』”’\"'".indexOf(value.charAt(value.length() - 1)) >= 0) {
            value = value.substring(0, value.length() - 1).stripTrailing();
        }
        if (value.isEmpty()) return -1;
        char last = value.charAt(value.length() - 1);
        return last >= '가' && last <= '힣' ? (last - '가') % 28 : -1;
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

                    case "SCHEDULE", "DATES", "TASK_DATES" ->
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

    private String noOptionConclusion(RiskReportData data) {
        var rec = data.recommendations();
        if (rec == null) return "후보 평가 정보 미조회 / 분석 결과 확인";
        if (!rec.scoreAvailable()) return "승인 기준 계획 확인 후 다시 분석";
        var d = rec.decisionSupport().diagnostics();
        String check = "\n· 검토: 부족 공수, 추가 인력, 업무 범위 및 일정 조정";
        if (d.availableHelperCount() == 0) {
            return "현재 분석·자격 범위에서 지원 후보 부재 / 평가 " + d.evaluatedCount() + "건" + check;
        }
        if (d.evaluatedCount() == 0) return "현재 조건에서 평가된 후보 없음" + check;
        String reasons = d.invalidReasons().entrySet().stream()
                .sorted(java.util.Map.Entry.comparingByKey())
                .map(e -> e.getKey().label() + " " + e.getValue() + "건").collect(Collectors.joining(" / "));
        return "평가 " + d.evaluatedCount() + "건 / 개선 효과 미확인 " + d.noImprovementCount()
                + "건 / 조건 불충족 " + d.invalidCount() + "건"
                + (d.laterEndCount() > 0 ? " / 종료 악화 " + d.laterEndCount() + "건" : "")
                + (d.overloadTransferCount() > 0 ? " / 신규 과부하 " + d.overloadTransferCount() + "건" : "")
                + (reasons.isBlank() ? "" : "\n· 조건: " + reasons)
                + (d.searchLimited() ? "\n· 탐색 한도 도달" : "") + check;
    }

    private String recommendationsMessage(
            final RiskReportData data) {

        if (data.recommendations() == null) {

            return "정량적 대응안 조회 결과 없음";
        }

        var recommendation = data.recommendations();
        if (!recommendation.scoreAvailable()) return "승인 기준 계획 확인 필요";
        if (recommendation.exactRiskScore() != null && recommendation.exactRiskScore().signum() == 0
                && recommendation.decisionSupport().reviewTasks().isEmpty()) return "현재 정량 개선 조치 불필요";
        var diagnostics = recommendation.decisionSupport().diagnostics();
        if (diagnostics.availableHelperCount() == 0
                && !recommendation.decisionSupport().reviewTasks().isEmpty()) return "분석 범위 내 지원 가능한 인력 없음";
        if (diagnostics.eligibleTaskCount() == 0) return "탐색 조건에 맞는 대상 업무 없음";
        if (diagnostics.evaluatedCount() == 0) return "평가 가능한 대응 후보 없음";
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
