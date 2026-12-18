package org.wonik.coreviaai_be.domain.management.risk.report;

import java.awt.Color;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;

/**
 * AI 리스크 분석 보고서 공통 PDF 레이아웃.
 *
 * PDF의 시각적 구성만 담당하며,
 * 위험 점수 및 위험 판정에는 관여하지 않는다.
 */
final class RiskReportPdfLayout implements AutoCloseable {

    static final float PAGE_WIDTH =
            PDRectangle.A4.getWidth();

    static final float PAGE_HEIGHT =
            PDRectangle.A4.getHeight();

    static final float MARGIN = 32;

    static final float CONTENT_WIDTH =
            PAGE_WIDTH - MARGIN * 2;

    static final float CONTENT_BOTTOM =
            PAGE_HEIGHT - 50;

    // 기본 색상
    static final Color WHITE = Color.WHITE;

    static final Color INK =
            Color.decode("#182437");

    static final Color MUTED =
            Color.decode("#536278");

    static final Color BORDER =
            Color.decode("#DFE6ED");

    static final Color BACKGROUND =
            Color.decode("#F5F8FB");

    static final Color BLUE =
            Color.decode("#2964E8");

    static final Color LIGHT_BLUE =
            Color.decode("#EDF5FF");

    static final Color RED =
            Color.decode("#AD2846");

    static final Color LIGHT_RED =
            Color.decode("#FFF0F2");

    static final Color AMBER =
            Color.decode("#A45A08");

    static final Color LIGHT_AMBER =
            Color.decode("#FFF9E7");

    static final Color GREEN =
            Color.decode("#107960");

    static final Color LIGHT_GREEN =
            Color.decode("#E8F8F2");

    private static final float CELL_FONT_SIZE = 9;
    private static final float CELL_LINE_HEIGHT = 13;
    private static final float CELL_PADDING = 6;

    private final PDDocument document;

    private final RiskReportFonts fonts;

    private final String projectName;

    private PDPageContentStream stream;

    private int pageNumber;

    private float cursor;

    private String currentTitle;

    private String currentSubtitle;

    RiskReportPdfLayout(
            final PDDocument document,
            final RiskReportFonts fonts,
            final String projectName) {

        this.document = document;
        this.fonts = fonts;
        this.projectName = projectName;
    }

    /**
     * 새로운 페이지 생성.
     */
    void newPage(
            final String title,
            final String subtitle) throws IOException {

        finishPage();

        currentTitle = title;
        currentSubtitle = subtitle;

        final PDPage page =
                new PDPage(PDRectangle.A4);

        document.addPage(page);

        stream = new PDPageContentStream(
                document,
                page);

        pageNumber++;

        fillRect(
                0,
                0,
                PAGE_WIDTH,
                PAGE_HEIGHT,
                BACKGROUND);

        fillRect(
                0,
                0,
                PAGE_WIDTH,
                56,
                WHITE);

        roundedRect(
                MARGIN,
                15,
                26,
                26,
                6,
                BLUE,
                null);

        drawCenteredText(
                MARGIN + 13,
                34,
                "C",
                15,
                true,
                WHITE);

        drawText(
                MARGIN + 35,
                33,
                "CoreviaAI",
                14,
                true,
                INK);

        drawRightText(
                PAGE_WIDTH - MARGIN,
                33,
                projectName,
                10,
                true,
                MUTED,
                300);

        line(
                0,
                56,
                PAGE_WIDTH,
                56,
                BORDER,
                0.7f);

        drawText(
                MARGIN,
                89,
                fit(title, 19, true, CONTENT_WIDTH),
                19,
                true,
                INK);

        drawText(
                MARGIN,
                111,
                fit(subtitle, 9, false, CONTENT_WIDTH),
                9,
                false,
                MUTED);

        cursor = 130;
    }

    /**
     * 필요한 공간이 부족하면 후속 페이지 생성.
     */
    void ensureSpace(
            final float height) throws IOException {

        if (cursor + height > CONTENT_BOTTOM) {

            newPage(
                    currentTitle,
                    currentSubtitle);
        }
    }

    float cursor() {
        return cursor;
    }

    float remainingSpace() {
        return CONTENT_BOTTOM - cursor;
    }

    void moveTo(final float position) {
        cursor = position;
    }

    void gap(final float height) {
        cursor += height;
    }

    /**
     * 섹션 제목.
     */
    void section(
            final String title) throws IOException {

        // 제목만 페이지 하단에 남지 않도록
        // 본문 출력 공간까지 고려한다.
        ensureSpace(90);

        drawText(
                MARGIN,
                cursor + 15,
                fit(title, 13, true, CONTENT_WIDTH),
                13,
                true,
                INK);

        cursor += 28;
    }

    /**
     * 자동 줄바꿈이 적용된 본문.
     */
    void paragraph(
            final String value,
            final Color color) throws IOException {

        final List<String> lines =
                wrap(
                        value,
                        10,
                        false,
                        CONTENT_WIDTH);

        for (String row : lines) {

            ensureSpace(17);

            drawText(
                    MARGIN,
                    cursor + 12,
                    row,
                    10,
                    false,
                    color);

            cursor += 16;
        }

        cursor += 6;
    }

    /**
     * 강조 안내 카드.
     */
    void callout(
            final String title,
            final String description,
            final Color background,
            final Color accent) throws IOException {

        final List<String> lines =
                wrap(
                        description,
                        10,
                        false,
                        CONTENT_WIDTH - 32);

        final float height =
                38 + lines.size() * 15;

        // 긴 안내문은 일반 본문으로 분할 출력한다.
        if (height > CONTENT_BOTTOM - 130) {

            section(title);
            paragraph(description, accent);

            return;
        }

        ensureSpace(height + 12);

        roundedRect(
                MARGIN,
                cursor,
                CONTENT_WIDTH,
                height,
                6,
                background,
                null);

        fillRect(
                MARGIN + 1,
                cursor + 8,
                3,
                height - 16,
                accent);

        drawText(
                MARGIN + 16,
                cursor + 20,
                fit(
                        title,
                        11,
                        true,
                        CONTENT_WIDTH - 32),
                11,
                true,
                accent);

        for (int i = 0;
                i < lines.size();
                i++) {

            drawText(
                    MARGIN + 16,
                    cursor + 38 + i * 15,
                    lines.get(i),
                    10,
                    false,
                    INK);
        }

        cursor += height + 12;
    }

    /**
     * 텍스트 출력.
     */
    void drawText(
            final float x,
            final float y,
            final String value,
            final float size,
            final boolean bold,
            final Color color) throws IOException {

        final PDType0Font font =
                font(bold);

        final String text =
                safeText(value, font);

        stream.beginText();

        stream.setFont(
                font,
                size);

        stream.setNonStrokingColor(color);

        stream.newLineAtOffset(
                x,
                PAGE_HEIGHT - y);

        stream.showText(text);

        stream.endText();
    }

    void drawCenteredText(
            final float centerX,
            final float y,
            final String value,
            final float size,
            final boolean bold,
            final Color color) throws IOException {

        final float textWidth =
                width(value, size, bold);

        drawText(
                centerX - textWidth / 2,
                y,
                value,
                size,
                bold,
                color);
    }

    void drawRightText(
            final float rightX,
            final float y,
            final String value,
            final float size,
            final boolean bold,
            final Color color,
            final float maxWidth) throws IOException {

        final String text =
                fit(
                        value,
                        size,
                        bold,
                        maxWidth);

        drawText(
                rightX - width(text, size, bold),
                y,
                text,
                size,
                bold,
                color);
    }

    /**
     * 둥근 모서리의 공통 카드.
     */
    void card(
            final float x,
            final float y,
            final float width,
            final float height,
            final Color background) throws IOException {

        roundedRect(
                x,
                y,
                width,
                height,
                7,
                background,
                BORDER);
    }

    void roundedRect(
            final float x,
            final float y,
            final float width,
            final float height,
            final float radius,
            final Color fill,
            final Color stroke) throws IOException {

        if (width <= 0 || height <= 0) {
            return;
        }

        final float r =
                Math.max(
                        0,
                        Math.min(
                                radius,
                                Math.min(width, height) / 2));

        final float k =
                r * 0.55228475f;

        final float right = x + width;

        final float bottom = y + height;

        stream.saveGraphicsState();

        stream.setNonStrokingColor(fill);

        if (stroke != null) {

            stream.setStrokingColor(stroke);
            stream.setLineWidth(0.7f);
        }

        move(x + r, y);

        pathLine(right - r, y);

        pathCurve(
                right - r + k, y,
                right, y + r - k,
                right, y + r);

        pathLine(
                right,
                bottom - r);

        pathCurve(
                right, bottom - r + k,
                right - r + k, bottom,
                right - r, bottom);

        pathLine(x + r, bottom);

        pathCurve(
                x + r - k, bottom,
                x, bottom - r + k,
                x, bottom - r);

        pathLine(x, y + r);

        pathCurve(
                x, y + r - k,
                x + r - k, y,
                x + r, y);

        stream.closePath();

        if (stroke == null) {

            stream.fill();

        } else {

            stream.fillAndStroke();
        }

        stream.restoreGraphicsState();
    }

    private void move(
            final float x,
            final float y) throws IOException {

        stream.moveTo(
                x,
                PAGE_HEIGHT - y);
    }

    private void pathLine(
            final float x,
            final float y) throws IOException {

        stream.lineTo(
                x,
                PAGE_HEIGHT - y);
    }

    private void pathCurve(
            final float x1,
            final float y1,
            final float x2,
            final float y2,
            final float x3,
            final float y3) throws IOException {

        stream.curveTo(
                x1, PAGE_HEIGHT - y1,
                x2, PAGE_HEIGHT - y2,
                x3, PAGE_HEIGHT - y3);
    }

    void fillRect(
            final float x,
            final float y,
            final float width,
            final float height,
            final Color color) throws IOException {

        if (width <= 0 || height <= 0) {
            return;
        }

        stream.setNonStrokingColor(color);

        stream.addRect(
                x,
                PAGE_HEIGHT - y - height,
                width,
                height);

        stream.fill();
    }

    void line(
            final float x1,
            final float y1,
            final float x2,
            final float y2,
            final Color color,
            final float lineWidth) throws IOException {

        stream.setStrokingColor(color);
        stream.setLineWidth(lineWidth);

        move(x1, y1);

        pathLine(x2, y2);

        stream.stroke();
    }

    /**
     * 상태별 배지.
     */
    void badge(
            final float x,
            final float y,
            final String label,
            final float maxWidth,
            final Color textColor,
            final Color background) throws IOException {

        final float fontSize = 8.5f;

        final String text =
                fit(
                        label,
                        fontSize,
                        true,
                        maxWidth - 12);

        final float boxWidth =
                Math.min(
                        maxWidth,
                        width(text, fontSize, true) + 12);

        roundedRect(
                x,
                y,
                boxWidth,
                18,
                4,
                background,
                null);

        drawCenteredText(
                x + boxWidth / 2,
                y + 12,
                text,
                fontSize,
                true,
                textColor);
    }

    /**
     * 차트 데이터 포인트.
     */
    void dot(
            final float x,
            final float y,
            final float radius,
            final Color color) throws IOException {

        final float k =
                radius * 0.55228475f;

        stream.setNonStrokingColor(color);

        move(
                x + radius,
                y);

        pathCurve(
                x + radius, y - k,
                x + k, y - radius,
                x, y - radius);

        pathCurve(
                x - k, y - radius,
                x - radius, y - k,
                x - radius, y);

        pathCurve(
                x - radius, y + k,
                x - k, y + radius,
                x, y + radius);

        pathCurve(
                x + k, y + radius,
                x + radius, y + k,
                x + radius, y);

        stream.closePath();

        stream.fill();
    }

    /**
     * 반원형 프로젝트 위험 점수 게이지.
     */
    void gauge(
            final float centerX,
            final float centerY,
            final float radius,
            final Integer score) throws IOException {

        arc(
                centerX,
                centerY,
                radius,
                100,
                BORDER);

        if (score != null) {

            arc(
                    centerX,
                    centerY,
                    radius,
                    Math.max(0, Math.min(100, score)),
                    AMBER);
        }

        drawCenteredText(
                centerX,
                centerY - 3,
                score == null
                        ? "-"
                        : String.valueOf(score),
                32,
                true,
                INK);

        drawCenteredText(
                centerX,
                centerY + 13,
                score == null
                        ? "산정 불가"
                        : "/ 100점",
                9,
                false,
                MUTED);
    }

    private void arc(
            final float cx,
            final float cy,
            final float radius,
            final int value,
            final Color color) throws IOException {

        if (value <= 0) {
            return;
        }

        stream.saveGraphicsState();

        stream.setStrokingColor(color);
        stream.setLineWidth(10);
        stream.setLineCapStyle(1);
        stream.setLineJoinStyle(1);

        move(
                cx - radius,
                cy);

        final int steps =
                Math.max(1, value);

        for (int i = 1;
                i <= steps;
                i++) {

            final double angle =
                    Math.PI * value / 100.0
                            * i / steps;

            final float x =
                    cx - radius
                            * (float) Math.cos(angle);

            final float y =
                    cy - radius
                            * (float) Math.sin(angle);

            pathLine(x, y);
        }

        stream.stroke();

        stream.restoreGraphicsState();
    }

    /**
     * 일반 진행 막대.
     */
    void progressBar(
            final float x,
            final float y,
            final float width,
            final float height,
            final double value,
            final double max,
            final Color color) throws IOException {

        roundedRect(
                x,
                y,
                width,
                height,
                height / 2,
                BORDER,
                null);

        if (!Double.isFinite(value)
                || !Double.isFinite(max)
                || max <= 0) {

            return;
        }

        final double ratio =
                Math.max(
                        0,
                        Math.min(
                                1,
                                value / max));

        roundedRect(
                x,
                y,
                (float) (width * ratio),
                height,
                height / 2,
                color,
                null);
    }

    /**
     * 업무 부하율 막대.
     *
     * 최대 표시 범위 안에서 실제 부하율을 표시하고
     * 100% 기준선을 그린다.
     */
    void workloadBar(
            final float x,
            final float y,
            final float width,
            final float height,
            final double value,
            final double max) throws IOException {

        final double scale =
                Math.max(100, max);

        final Color color =
                value > 100
                        ? RED
                        : BLUE;

        progressBar(
                x,
                y,
                width,
                height,
                value,
                scale,
                color);

        final float threshold =
                x + (float) (
                        width * 100 / scale);

        line(
                threshold,
                y - 3,
                threshold,
                y + height + 3,
                MUTED,
                0.8f);
    }

    /**
     * 표 출력.
     *
     * - 헤더 자동 줄바꿈
     * - 본문 자동 줄바꿈
     * - 페이지 분할
     * - 후속 페이지 헤더 반복
     * - 위험 판정 색상 적용
     */
    void table(
            final String[] headers,
            final float[] widths,
            final List<String[]> rows) throws IOException {

        final float totalWidth =
                validateTable(
                        headers,
                        widths);

        final List<List<String>> headerCells =
                new ArrayList<>();

        int headerLines = 1;

        for (int i = 0;
                i < headers.length;
                i++) {

            final List<String> lines =
                    wrap(
                            headers[i],
                            8.5f,
                            true,
                            widths[i] - 12);

            headerCells.add(lines);

            headerLines =
                    Math.max(
                            headerLines,
                            lines.size());
        }

        final float headerHeight =
                Math.max(
                        26,
                        headerLines * 12 + 14);

        if (headerHeight + 28
                > CONTENT_BOTTOM - 130) {

            throw new IllegalArgumentException(
                    "표의 헤더 높이가 너무 큽니다.");
        }

        ensureSpace(headerHeight + 30);

        drawTableHeader(
                headerCells,
                widths,
                totalWidth,
                headerHeight);

        if (rows.isEmpty()) {

            fillRect(
                    MARGIN,
                    cursor,
                    totalWidth,
                    30,
                    WHITE);

            drawText(
                    MARGIN + 8,
                    cursor + 19,
                    "표시할 데이터가 없습니다.",
                    9,
                    false,
                    MUTED);

            cursor += 42;

            return;
        }

        for (String[] row : rows) {

            if (row.length != widths.length) {

                throw new IllegalArgumentException(
                        "표 데이터의 열 수가 올바르지 않습니다.");
            }

            final List<List<String>> cells =
                    new ArrayList<>();

            int longest = 1;

            for (int col = 0;
                    col < row.length;
                    col++) {

                final boolean bold =
                        col == 0
                                || isStatusColumn(
                                        headers[col]);

                final List<String> lines =
                        wrap(
                                row[col],
                                CELL_FONT_SIZE,
                                bold,
                                widths[col] - 12);

                cells.add(lines);

                longest =
                        Math.max(
                                longest,
                                lines.size());
            }

            final float wholeRowHeight =
                    Math.max(
                            28,
                            longest
                                    * CELL_LINE_HEIGHT
                                    + 12);

            final float freshPageSpace =
                    CONTENT_BOTTOM
                            - 130
                            - headerHeight;

            /*
             * 한 페이지에 들어가는 데이터 행은
             * 가능하면 중간에 분할하지 않는다.
             */
            if (wholeRowHeight <= freshPageSpace
                    && cursor + wholeRowHeight
                            > CONTENT_BOTTOM) {

                newPage(
                        currentTitle,
                        currentSubtitle);

                drawTableHeader(
                        headerCells,
                        widths,
                        totalWidth,
                        headerHeight);
            }

            int offset = 0;

            while (offset < longest) {

                if (remainingSpace() < 28) {

                    newPage(
                            currentTitle,
                            currentSubtitle);

                    drawTableHeader(
                            headerCells,
                            widths,
                            totalWidth,
                            headerHeight);
                }

                final int capacity =
                        (int) (
                                (remainingSpace() - 12)
                                        / CELL_LINE_HEIGHT);

                if (capacity < 1) {

                    newPage(
                            currentTitle,
                            currentSubtitle);

                    drawTableHeader(
                            headerCells,
                            widths,
                            totalWidth,
                            headerHeight);

                    continue;
                }

                final int count =
                        Math.min(
                                capacity,
                                longest - offset);

                final float height =
                        Math.max(
                                28,
                                count
                                        * CELL_LINE_HEIGHT
                                        + 12);

                if (cursor + height > CONTENT_BOTTOM) {

                    newPage(
                            currentTitle,
                            currentSubtitle);

                    drawTableHeader(
                            headerCells,
                            widths,
                            totalWidth,
                            headerHeight);

                    continue;
                }

                drawDataRow(
                        headers,
                        widths,
                        totalWidth,
                        row,
                        cells,
                        offset,
                        count,
                        height);

                cursor += height;

                offset += count;
            }
        }

        cursor += 12;
    }

    private float validateTable(
            final String[] headers,
            final float[] widths) {

        if (headers.length != widths.length) {

            throw new IllegalArgumentException(
                    "표 헤더와 열 너비 수가 일치하지 않습니다.");
        }

        float total = 0;

        for (float width : widths) {

            if (!Float.isFinite(width)
                    || width <= 12) {

                throw new IllegalArgumentException(
                        "표 열 너비가 올바르지 않습니다.");
            }

            total += width;
        }

        if (total > CONTENT_WIDTH + 0.1f) {

            throw new IllegalArgumentException(
                    "표가 페이지 너비를 초과합니다.");
        }

        return total;
    }

    /**
     * 헤더에 말줄임을 적용하지 않고
     * 실제 열 제목을 여러 줄로 출력한다.
     */
    private void drawTableHeader(
            final List<List<String>> cells,
            final float[] widths,
            final float totalWidth,
            final float height) throws IOException {

        fillRect(
                MARGIN,
                cursor,
                totalWidth,
                height,
                LIGHT_BLUE);

        float x = MARGIN;

        for (int i = 0;
                i < cells.size();
                i++) {

            final List<String> lines =
                    cells.get(i);

            final float firstBaseline =
                    cursor
                            + (height
                                    - lines.size() * 12)
                                    / 2
                            + 9;

            for (int j = 0;
                    j < lines.size();
                    j++) {

                drawText(
                        x + CELL_PADDING,
                        firstBaseline + j * 12,
                        lines.get(j),
                        8.5f,
                        true,
                        MUTED);
            }

            x += widths[i];
        }

        cursor += height;
    }

    private void drawDataRow(
            final String[] headers,
            final float[] widths,
            final float totalWidth,
            final String[] row,
            final List<List<String>> cells,
            final int offset,
            final int count,
            final float height) throws IOException {

        fillRect(
                MARGIN,
                cursor,
                totalWidth,
                height,
                WHITE);

        float x = MARGIN;

        for (int col = 0;
                col < cells.size();
                col++) {

            final List<String> lines =
                    cells.get(col);

            final boolean status =
                    isStatusColumn(
                            headers[col]);

            final Color color =
                    status
                            ? statusColor(row[col])
                            : INK;

            final boolean bold =
                    col == 0 || status;

            /*
             * 한 줄 상태값은 상태 배지로 표시한다.
             * 긴 상태값은 색상만 적용하여
             * 줄바꿈 정보가 누락되지 않도록 한다.
             */
            if (status
                    && offset == 0
                    && lines.size() == 1
                    && width(
                            row[col],
                            8.5f,
                            true) + 12
                            <= widths[col] - 12) {

                badge(
                        x + CELL_PADDING,
                        cursor + 5,
                        row[col],
                        widths[col] - 12,
                        color,
                        statusBackground(row[col]));

            } else {

                for (int j = 0;
                        j < count;
                        j++) {

                    final int index =
                            offset + j;

                    if (index >= lines.size()) {
                        break;
                    }

                    drawText(
                            x + CELL_PADDING,
                            cursor
                                    + 15
                                    + j * CELL_LINE_HEIGHT,
                            lines.get(index),
                            CELL_FONT_SIZE,
                            bold,
                            color);
                }
            }

            x += widths[col];
        }

        line(
                MARGIN,
                cursor + height,
                MARGIN + totalWidth,
                cursor + height,
                BORDER,
                0.6f);
    }

    private boolean isStatusColumn(
            final String title) {

        final String normalized =
                title.replaceAll("\\s+", "");

        return "판정".equals(normalized)
                || "일정상태".equals(normalized)
                || "영향범위".equals(normalized);
    }

    private Color statusColor(
            final String status) {

        if (status == null) {
            return MUTED;
        }

        return switch (status) {

            case "지연 발생",
                 "과부하 위험",
                 "프로젝트 종료" -> RED;

            case "지연 위험",
                 "마일스톤" -> AMBER;

            case "진행 부진",
                 "후행 업무" -> BLUE;

            case "완료",
                 "목표 내" -> GREEN;

            default -> MUTED;
        };
    }

    private Color statusBackground(
            final String status) {

        final Color color =
                statusColor(status);

        if (RED.equals(color)) {
            return LIGHT_RED;
        }

        if (AMBER.equals(color)) {
            return LIGHT_AMBER;
        }

        if (BLUE.equals(color)) {
            return LIGHT_BLUE;
        }

        if (GREEN.equals(color)) {
            return LIGHT_GREEN;
        }

        return BACKGROUND;
    }

    /**
     * 텍스트 자동 줄바꿈.
     *
     * 명시적인 줄바꿈을 유지하고
     * 가능한 경우 단어 사이에서 줄을 나눈다.
     */
    List<String> wrap(
            final String value,
            final float size,
            final boolean bold,
            final float maxWidth) throws IOException {

        if (maxWidth <= 0) {

            throw new IllegalArgumentException(
                    "텍스트 출력 너비는 양수여야 합니다.");
        }

        final List<String> result =
                new ArrayList<>();

        final String source =
                value == null || value.isBlank()
                        ? "-"
                        : value;

        for (String paragraph :
                source.split("\\R", -1)) {

            final String text =
                    safeText(
                            paragraph,
                            font(bold));

            final StringBuilder current =
                    new StringBuilder();

            for (int codePoint :
                    text.codePoints().toArray()) {

                final String ch =
                        new String(
                                Character.toChars(codePoint));

                final String next =
                        current.toString() + ch;

                if (current.length() > 0
                        && width(
                                next,
                                size,
                                bold) > maxWidth) {

                    final int lastSpace =
                            current.lastIndexOf(" ");

                    if (lastSpace > 0) {

                        result.add(
                                current.substring(
                                                0,
                                                lastSpace)
                                        .stripTrailing());

                        final String rest =
                                current.substring(
                                                lastSpace + 1)
                                        .stripLeading();

                        current.setLength(0);
                        current.append(rest);

                        if (current.length() > 0
                                && width(
                                        current.toString() + ch,
                                        size,
                                        bold) > maxWidth) {

                            result.add(
                                    current.toString());

                            current.setLength(0);
                        }

                    } else {

                        result.add(
                                current.toString());

                        current.setLength(0);
                    }
                }

                if (current.length() == 0
                        && ch.isBlank()) {

                    continue;
                }

                current.append(ch);
            }

            if (current.length() > 0) {

                result.add(
                        current.toString()
                                .stripTrailing());
            }
        }

        if (result.isEmpty()) {

            result.add("-");
        }

        return result;
    }

    /**
     * 카드 제목 등의 한 줄 출력에서는
     * 필요한 경우에만 말줄임을 적용한다.
     */
    String fit(
            final String value,
            final float size,
            final boolean bold,
            final float maxWidth) throws IOException {

        final String text =
                safeText(
                        value,
                        font(bold));

        if (width(text, size, bold) <= maxWidth) {

            return text;
        }

        final String suffix = "...";

        if (width(
                suffix,
                size,
                bold) > maxWidth) {

            return "";
        }

        final StringBuilder result =
                new StringBuilder();

        for (int codePoint :
                text.codePoints().toArray()) {

            final String ch =
                    new String(
                            Character.toChars(codePoint));

            final String next =
                    result.toString() + ch + suffix;

            if (width(
                    next,
                    size,
                    bold) > maxWidth) {

                break;
            }

            result.append(ch);
        }

        return result + suffix;
    }

    float width(
            final String value,
            final float size,
            final boolean bold) throws IOException {

        if (value != null && value.isEmpty()) {

            return 0;
        }

        final PDType0Font font =
                font(bold);

        return font.getStringWidth(
                        safeText(value, font))
                / 1000f
                * size;
    }

    private PDType0Font font(
            final boolean bold) {

        return bold
                ? fonts.bold()
                : fonts.regular();
    }

    /**
     * 폰트가 지원하지 않는 문자는
     * PDF 전체 생성 실패를 방지하기 위해
     * '?' 문자로 대체한다.
     */
    private String safeText(
            final String value,
            final PDType0Font font) throws IOException {

        if (value == null || value.isBlank()) {

            return "-";
        }

        final StringBuilder result =
                new StringBuilder();

        for (int codePoint :
                value.codePoints().toArray()) {

            final String ch =
                    Character.isISOControl(codePoint)
                            ? " "
                            : new String(
                                    Character.toChars(
                                            codePoint));

            try {

                font.encode(ch);

                result.append(ch);

            } catch (IllegalArgumentException ex) {

                result.append('?');
            }
        }

        return result.toString();
    }

    /**
     * 푸터 및 페이지 번호.
     */
    private void finishPage()
            throws IOException {

        if (stream == null) {

            return;
        }

        try {

            final float footerY =
                    PAGE_HEIGHT - 38;

            line(
                    MARGIN,
                    footerY,
                    PAGE_WIDTH - MARGIN,
                    footerY,
                    BORDER,
                    0.7f);

            drawText(
                    MARGIN,
                    footerY + 17,
                    "CoreviaAI / AI 리스크 분석 보고서",
                    8,
                    false,
                    MUTED);

            drawRightText(
                    PAGE_WIDTH - MARGIN,
                    footerY + 17,
                    String.format(
                            "%02d",
                            pageNumber),
                    9,
                    true,
                    MUTED,
                    45);

        } finally {

            stream.close();

            stream = null;
        }
    }

    @Override
    public void close() throws IOException {

        finishPage();
    }
}