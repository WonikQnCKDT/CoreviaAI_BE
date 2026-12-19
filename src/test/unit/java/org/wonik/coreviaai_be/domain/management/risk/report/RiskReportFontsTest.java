package org.wonik.coreviaai_be.domain.management.risk.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.text.PDFTextStripper;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RiskReportFontsTest {

    @Test
    @DisplayName("보고서 생성에 필요한 한글 폰트를 불러올 수 있다")
    void loadsKoreanFonts()
            throws Exception {

        try (PDDocument document =
                new PDDocument()) {

            RiskReportFonts fonts =
                    RiskReportFonts.load(document);

            assertThat(fonts.regular())
                    .isNotNull();

            assertThat(fonts.bold())
                    .isNotNull();

            assertThat(fonts.regular())
                    .isNotSameAs(fonts.bold());

            // 실제 보고서에서 사용하는 한글의 너비를 확인한다.
            assertThat(
                    fonts.regular()
                            .getStringWidth("프로젝트 위험 점수"))
                    .isPositive();

            assertThat(
                    fonts.bold()
                            .getStringWidth("AI 리스크 분석 보고서"))
                    .isPositive();
        }
    }

    @Test
    @DisplayName("한글 폰트를 포함한 PDF가 정상 생성된다")
    void createsPdfWithEmbeddedKoreanFonts()
            throws Exception {

        byte[] pdf;

        try (
                PDDocument document =
                        new PDDocument();

                ByteArrayOutputStream output =
                        new ByteArrayOutputStream()
        ) {

            RiskReportFonts fonts =
                    RiskReportFonts.load(document);

            PDPage page =
                    new PDPage(PDRectangle.A4);

            document.addPage(page);

            try (PDPageContentStream content =
                    new PDPageContentStream(
                            document,
                            page)) {

                // 제목: Bold
                content.beginText();

                content.setFont(
                        fonts.bold(),
                        20);

                content.newLineAtOffset(
                        40,
                        780);

                content.showText(
                        "AI 리스크 분석 보고서");

                content.endText();

                // 본문: Regular
                content.beginText();

                content.setFont(
                        fonts.regular(),
                        12);

                content.newLineAtOffset(
                        40,
                        740);

                content.showText(
                        "프로젝트 위험 점수");

                content.endText();

                content.beginText();

                content.setFont(
                        fonts.regular(),
                        11);

                content.newLineAtOffset(
                        40,
                        710);

                content.showText(
                        "일정 지연 / 업무 과부하 / 일정 영향도");

                content.endText();
            }

            document.save(output);

            pdf = output.toByteArray();
        }

        // PDF 파일 형식 확인
        assertThat(pdf.length)
                .isGreaterThanOrEqualTo(5);

        assertThat(
                new String(
                        pdf,
                        0,
                        5,
                        StandardCharsets.US_ASCII))
                .isEqualTo("%PDF-");

        // 생성된 PDF를 다시 열어 한글 텍스트를 확인한다.
        try (PDDocument loaded =
                Loader.loadPDF(pdf)) {

            assertThat(loaded.getNumberOfPages())
                    .isEqualTo(1);

            String text =
                    new PDFTextStripper()
                            .getText(loaded);

            assertThat(text)
                    .contains(
                            "AI 리스크 분석 보고서",
                            "프로젝트 위험 점수",
                            "일정 지연",
                            "업무 과부하",
                            "일정 영향도");
        }
    }

    @Test
    @DisplayName("서로 다른 PDF 문서는 독립적인 폰트를 사용한다")
    void keepsFontsIndependentBetweenDocuments()
            throws Exception {

        try (
                PDDocument first =
                        new PDDocument();

                PDDocument second =
                        new PDDocument()
        ) {

            RiskReportFonts firstFonts =
                    RiskReportFonts.load(first);

            RiskReportFonts secondFonts =
                    RiskReportFonts.load(second);

            assertThat(firstFonts.regular())
                    .isNotSameAs(secondFonts.regular());

            assertThat(firstFonts.bold())
                    .isNotSameAs(secondFonts.bold());
        }
    }
}