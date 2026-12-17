package org.wonik.coreviaai_be.domain.management.risk.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import org.junit.jupiter.api.Test;

class RiskReportPdfLayoutTest {

    @Test
    void generatesPdfWithKoreanText() throws Exception {

        final byte[] bytes;

        try (PDDocument document = new PDDocument();
                ByteArrayOutputStream output =
                        new ByteArrayOutputStream()) {

            final RiskReportFonts fonts =
                    RiskReportFonts.load(document);

            try (RiskReportPdfLayout layout =
                    new RiskReportPdfLayout(
                            document,
                            fonts,
                            "사내 업무포털 고도화")) {

                layout.newPage(
                        "AI 리스크 분석 보고서",
                        "프로젝트 종합 현황");

                layout.section(
                        "프로젝트 위험 점수");

                layout.paragraph(
                        "일정 지연 감지 및 업무 과부하 분석",
                        RiskReportPdfLayout.INK);
            }

            document.save(output);

            bytes = output.toByteArray();
        }

        assertThat(bytes.length).isPositive();

        try (PDDocument document =
                Loader.loadPDF(bytes)) {

            assertThat(document.getNumberOfPages())
                    .isEqualTo(1);

            final String content =
                    new PDFTextStripper()
                            .getText(document);

            assertThat(content)
                    .contains(
                            "사내 업무포털 고도화",
                            "AI 리스크 분석 보고서",
                            "프로젝트 위험 점수",
                            "일정 지연 감지 및 업무 과부하 분석");
        }
    }

    @Test
    void createsAdditionalPagesForLongTables()
            throws Exception {

        final byte[] bytes;

        try (PDDocument document = new PDDocument();
                ByteArrayOutputStream output =
                        new ByteArrayOutputStream()) {

            final RiskReportFonts fonts =
                    RiskReportFonts.load(document);

            try (RiskReportPdfLayout layout =
                    new RiskReportPdfLayout(
                            document,
                            fonts,
                            "테스트 프로젝트")) {

                layout.newPage(
                        "세부 분석 결과",
                        "업무별 일정 지연");

                final List<String[]> rows =
                        new ArrayList<>();

                for (int i = 1; i <= 100; i++) {

                    rows.add(new String[]{
                            "업무 " + i,
                            "분석 결과 확인",
                            "지연 위험"
                    });
                }

                layout.table(
                        new String[]{
                                "업무",
                                "분석 내용",
                                "판정"
                        },
                        new float[]{
                                130,
                                250,
                                120
                        },
                        rows);
            }

            document.save(output);

            bytes = output.toByteArray();
        }

        try (PDDocument document =
                Loader.loadPDF(bytes)) {

            assertThat(document.getNumberOfPages())
                    .isGreaterThan(1);

            final String content =
                    new PDFTextStripper()
                            .getText(document);

            assertThat(content)
                    .contains(
                            "업무 1",
                            "업무 100",
                            "지연 위험");
        }
    }

    @Test
    void distinguishesZeroScoreFromUnavailableScore()
            throws Exception {

        final byte[] bytes;

        try (PDDocument document = new PDDocument();
                ByteArrayOutputStream output =
                        new ByteArrayOutputStream()) {

            final RiskReportFonts fonts =
                    RiskReportFonts.load(document);

            try (RiskReportPdfLayout layout =
                    new RiskReportPdfLayout(
                            document,
                            fonts,
                            "테스트 프로젝트")) {

                layout.newPage(
                        "위험 점수",
                        "점수 표시 검증");

                layout.gauge(
                        150,
                        250,
                        60,
                        0);

                layout.gauge(
                        390,
                        250,
                        60,
                        null);
            }

            document.save(output);

            bytes = output.toByteArray();
        }

        try (PDDocument document =
                Loader.loadPDF(bytes)) {

            final String content =
                    new PDFTextStripper()
                            .getText(document);

            assertThat(content)
                    .contains(
                            "0",
                            "/ 100점",
                            "산정 불가");
        }
    }

    @Test
    void replacesUnsupportedCharacters()
            throws Exception {

        final byte[] bytes;

        try (PDDocument document = new PDDocument();
                ByteArrayOutputStream output =
                        new ByteArrayOutputStream()) {

            final RiskReportFonts fonts =
                    RiskReportFonts.load(document);

            try (RiskReportPdfLayout layout =
                    new RiskReportPdfLayout(
                            document,
                            fonts,
                            "테스트 프로젝트")) {

                layout.newPage(
                        "문자 출력 테스트",
                        "한글 및 특수문자");

                layout.paragraph(
                        "업무 내용 🚀",
                        RiskReportPdfLayout.INK);
            }

            document.save(output);

            bytes = output.toByteArray();
        }

        try (PDDocument document =
                Loader.loadPDF(bytes)) {

            final String content =
                    new PDFTextStripper()
                            .getText(document);

            assertThat(content)
                    .contains("업무 내용");
        }
    }
}