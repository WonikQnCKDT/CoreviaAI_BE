package org.wonik.coreviaai_be.domain.management.risk.report;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.font.PDType0Font;

/**
 * 리스크 분석 PDF 보고서의 한글 폰트.
 *
 * 운영체제에 설치된 폰트에 의존하지 않고
 * 프로젝트에 포함된 나눔고딕 폰트를 사용한다.
 *
 * PDF 문서별로 폰트를 생성하며
 * 실제 사용하는 글자만 PDF에 포함한다.
 */
public record RiskReportFonts(
        PDType0Font regular,
        PDType0Font bold
) {

    private static final String FONT_DIRECTORY =
            "/fonts/risk/";

    private static final String REGULAR_FONT =
            FONT_DIRECTORY + "NanumGothic-Regular.ttf";

    private static final String BOLD_FONT =
            FONT_DIRECTORY + "NanumGothic-Bold.ttf";

    public RiskReportFonts {

        Objects.requireNonNull(
                regular,
                "Regular font must not be null");

        Objects.requireNonNull(
                bold,
                "Bold font must not be null");
    }

    /**
     * PDF 문서에 사용할 기본 및 강조 폰트를 불러온다.
     */
    public static RiskReportFonts load(
            final PDDocument document)
            throws IOException {

        Objects.requireNonNull(document, "document");

        return new RiskReportFonts(

                loadFont(
                        document,
                        REGULAR_FONT),

                loadFont(
                        document,
                        BOLD_FONT));
    }

    /**
     * classpath에 포함된 TTF 폰트를
     * 현재 PDF 문서에 임베딩한다.
     */
    private static PDType0Font loadFont(
            final PDDocument document,
            final String resourcePath)
            throws IOException {

        try (InputStream input =
                RiskReportFonts.class
                        .getResourceAsStream(resourcePath)) {

            if (input == null) {

                throw new IOException(
                        "Missing risk report font: "
                                + resourcePath);
            }

            // true: 사용된 글자만 포함하여 PDF 용량을 줄인다.
            return PDType0Font.load(
                    document,
                    input,
                    true);
        }
    }
}