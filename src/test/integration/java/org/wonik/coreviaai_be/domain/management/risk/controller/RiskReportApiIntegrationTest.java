package org.wonik.coreviaai_be.domain.management.risk.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;

import jakarta.servlet.http.Cookie;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;

import org.wonik.coreviaai_be.domain.project.controller.ProjectApiTestSupport;

import org.wonik.coreviaai_be.domain.management.risk.engine.judge.OverloadJudge;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskScoreBasis;

import org.wonik.coreviaai_be.domain.management.risk.entity.ProjectRiskLatest;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskPersonLoadResult;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskSnapshot;

import org.wonik.coreviaai_be.domain.management.risk.repository.ProjectRiskLatestRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskPersonLoadResultRepository;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;

import org.wonik.global.common.exception.ErrorCode;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RiskReportApiIntegrationTest
        extends ProjectApiTestSupport {

    private static final String REPORT =
            PROJECTS + "/{projectId}/risk-report";

    private static final Instant NOW =
            Instant.parse("2026-12-10T03:00:00Z");

    private static final LocalDate BASE_DATE =
            LocalDate.of(2026, 12, 9);

    @Autowired
    private RiskSnapshotRepository snapshots;

    @Autowired
    private ProjectRiskLatestRepository latest;

    @Autowired
    private RiskPersonLoadResultRepository loads;

    private long projectId;

    private Cookie pm;

    private Cookie member;

    @BeforeEach
    void setup() throws Exception {

        clock.setInstant(NOW);

        projectId =
                createProject(
                        validCreateBody("RISK-PDF-1"));

        pm =
                loginAs(creator);

        member =
                loginAs(developer);
    }

    /**
     * 최신 공식 분석 결과를 PDF로 다운로드한다.
     */
    @Test
    void downloadsLatestReport() throws Exception {

        final long snapshotId =
                createSnapshot(projectId, NOW);

        latest.saveAndFlush(
                new ProjectRiskLatest(
                        projectId,
                        snapshotId,
                        NOW));

        final MockHttpServletResponse response =
                getAs(
                        pm,
                        REPORT,
                        projectId)

                        .andExpect(status().isOk())

                        .andReturn()
                        .getResponse();

        final String text =
                assertPdf(
                        response,
                        projectId,
                        snapshotId);

        assertThat(text)
                .contains("AI 리스크 분석 보고서")
                .contains("프로젝트 위험 점수")
                .contains("대응 우선순위")
                .contains("일정 지연 감지")
                .contains("업무 과부하 감지")
                .contains("일정 영향도 분석")
                .contains("리스크 개선 방안")
                .contains("리스크 개선 시나리오")
                .contains("40")
                .contains("116%");

        assertThat(
                latest.findById(projectId)
                        .orElseThrow()
                        .getSnapshotId())

                .isEqualTo(snapshotId);
    }

    /**
     * 지정한 과거 분석 결과를 다운로드한다.
     * 최신 분석 결과로 대체되지 않아야 한다.
     */
    @Test
    void downloadsSelectedSnapshot() throws Exception {

        final long older =
                createSnapshot(
                        projectId,
                        NOW.minusSeconds(60));

        final long current =
                createSnapshot(
                        projectId,
                        NOW);

        latest.saveAndFlush(
                new ProjectRiskLatest(
                        projectId,
                        current,
                        NOW));

        final MockHttpServletResponse response =
                getAs(
                        pm,
                        REPORT
                                + "?snapshotId={snapshotId}",
                        projectId,
                        older)

                        .andExpect(status().isOk())

                        .andReturn()
                        .getResponse();

        final String text =
                assertPdf(
                        response,
                        projectId,
                        older);

        assertThat(text)
                .contains("분석 스냅샷 ID: " + older)
                .doesNotContain(
                        "분석 스냅샷 ID: " + current + " /");

        assertThat(
                latest.findById(projectId)
                        .orElseThrow()
                        .getSnapshotId())

                .isEqualTo(current);
    }

    /**
     * PM이 아닌 프로젝트 구성원도 보고서를 다운로드할 수 있다.
     */
    @Test
    void allowsProjectMemberToDownload()
            throws Exception {

        final long snapshotId =
                createSnapshot(
                        projectId,
                        NOW);

        final MockHttpServletResponse response =
                getAs(
                        member,
                        REPORT
                                + "?snapshotId={snapshotId}",
                        projectId,
                        snapshotId)

                        .andExpect(status().isOk())

                        .andReturn()
                        .getResponse();

        final String text =
                assertPdf(
                        response,
                        projectId,
                        snapshotId);

        // 프로젝트 구성원에게 상세 과부하 결과도 제공된다.
        assertThat(text)
                .contains("업무 과부하 감지")
                .contains("116%");
    }

    /**
     * 멤버 공개 프로젝트를 외부 구성원이 열람할 수 없다.
     */
    @Test
    void rejectsNonVisibleProject()
            throws Exception {

        final var request =
                validCreateBody("RISK-PDF-2");

        request.put(
                "visibility",
                "MEMBERS_ONLY");

        final long privateProjectId =
                createProject(request);

        final long snapshotId =
                createSnapshot(
                        privateProjectId,
                        NOW);

        expectError(
                getAs(
                        loginAs(outsider),
                        REPORT
                                + "?snapshotId={snapshotId}",
                        privateProjectId,
                        snapshotId),

                ErrorCode.PROJECT_NOT_FOUND);
    }

    /**
     * 다른 프로젝트에 속한 분석 스냅샷은 조회할 수 없다.
     */
    @Test
    void rejectsOtherProjectsSnapshot()
            throws Exception {

        final long otherProject =
                createProject(
                        validCreateBody("RISK-PDF-3"));

        final long foreignSnapshot =
                createSnapshot(
                        otherProject,
                        NOW);

        expectError(
                getAs(
                        pm,
                        REPORT
                                + "?snapshotId={snapshotId}",
                        projectId,
                        foreignSnapshot),

                ErrorCode.RISK_SNAPSHOT_NOT_FOUND);
    }

    /**
     * 존재하지 않는 분석 스냅샷을 요청하면 오류를 반환한다.
     */
    @Test
    void rejectsUnknownSnapshot()
            throws Exception {

        expectError(
                getAs(
                        pm,
                        REPORT
                                + "?snapshotId={snapshotId}",
                        projectId,
                        Long.MAX_VALUE),

                ErrorCode.RISK_SNAPSHOT_NOT_FOUND);
    }

    /**
     * 공식 분석이 없는 경우 임의의 점수로 보고서를 생성하지 않는다.
     */
    @Test
    void rejectsProjectWithoutLatestSnapshot()
            throws Exception {

        expectError(
                getAs(
                        pm,
                        REPORT,
                        projectId),

                ErrorCode.RISK_SNAPSHOT_NOT_FOUND);
    }

    /**
     * 잘못된 분석 스냅샷 ID를 거부한다.
     */
    @Test
    void rejectsInvalidSnapshotId()
            throws Exception {

        getAs(
                pm,
                REPORT
                        + "?snapshotId=0",
                projectId)

                .andExpect(status().isBadRequest());
    }

    /**
     * 수동 분석 보고서도 다운로드할 수 있으며,
     * 보고서 생성 시 새 분석 스냅샷을 저장하지 않는다.
     */
    @Test
    void downloadsManualAnalysisWithoutModification()
            throws Exception {

        // 실제 업무 생성
        readResponse(
                postJson(
                        PROJECTS + "/"
                                + projectId
                                + "/wbs/tasks",

                        pm,

                        body(
                                "requestId", newRequestId(),
                                "parentTaskId", null,
                                "name", "API 개발 업무",
                                "assigneeUserId", developer.getId(),
                                "startDate", "2026-12-10",
                                "endDate", "2026-12-11",
                                "estimatedEffort", 4.0)));

        // 승인 계획 저장
        readResponse(
                postJson(
                        PROJECTS + "/"
                                + projectId
                                + "/risk-baseline",

                        pm,

                        body(
                                "expectedVersion", 0)));

        // 수동 분석 실행
        final var analysis =
                readResponse(
                        postJson(
                                PROJECTS + "/"
                                        + projectId
                                        + "/risk-analyses",

                                pm,

                                body(
                                        "startDate", "2026-12-10",
                                        "endDate", "2026-12-11")));

        final long snapshotId =
                analysis.get("snapshotId")
                        .asLong();

        final long countBefore =
                snapshots.count();

        final String originalInput =
                snapshots.findById(snapshotId)
                        .orElseThrow()
                        .getAnalysisInput();

        final MockHttpServletResponse response =
                getAs(
                        member,
                        REPORT
                                + "?snapshotId={snapshotId}",
                        projectId,
                        snapshotId)

                        .andExpect(status().isOk())

                        .andReturn()
                        .getResponse();

        final String text =
                assertPdf(
                        response,
                        projectId,
                        snapshotId);

        assertThat(text)
                .contains("수동 분석")
                .contains("API 개발 업무")
                .contains("2026-12-10")
                .contains("2026-12-11");

        assertThat(snapshots.count())
                .isEqualTo(countBefore);

        assertThat(
                snapshots.findById(snapshotId)
                        .orElseThrow()
                        .getAnalysisInput())

                .isEqualTo(originalInput);
    }

    /**
     * 테스트용 공식 분석 스냅샷 생성.
     * 분석 엔진 자체가 아닌 PDF 다운로드 기능을 검증하기 위해
     * 이미 저장된 분석 결과를 준비한다.
     */
    private long createSnapshot(
            final long targetProjectId,
            final Instant calculatedAt) {

        final RiskScoreBasis basis =
                new RiskScoreBasis(
                        "S1",
                        "V1",
                        BASE_DATE.plusDays(2),
                        7,
                        4,
                        2,
                        1,
                        1,
                        1,
                        1,
                        new BigDecimal("116"),
                        1,
                        2,
                        3,
                        new BigDecimal("8.571428571"),
                        new BigDecimal("6.95"),
                        new BigDecimal("24.285714286"));

        final RiskSnapshot snapshot =
                snapshots.saveAndFlush(
                        new RiskSnapshot(
                                targetProjectId,
                                BASE_DATE,
                                calculatedAt,
                                "PDF01-2",
                                BASE_DATE.plusDays(2),
                                BASE_DATE.plusDays(3),
                                1,
                                7,
                                new BigDecimal(
                                        "39.807142857142857"),
                                jsonMapper.writeValueAsString(
                                        basis)));

        loads.saveAndFlush(
                new RiskPersonLoadResult(
                        snapshot.getId(),
                        developer.getId(),
                        new BigDecimal("5.8"),
                        new BigDecimal("5"),
                        new BigDecimal("0.8"),
                        new BigDecimal("116"),
                        OverloadJudge.Judgment.OVERLOAD_RISK));

        return snapshot.getId();
    }

    /**
     * 실제 PDF 응답 형식과 파일 내용을 함께 검증한다.
     */
    private String assertPdf(
            final MockHttpServletResponse response,
            final long expectedProjectId,
            final long expectedSnapshotId)
            throws Exception {

        assertThat(response.getContentType())
                .isEqualTo(
                        MediaType.APPLICATION_PDF_VALUE);

        assertThat(
                response.getHeader(
                        HttpHeaders.CONTENT_DISPOSITION))

                .contains("attachment")
                .contains(
                        "CoreviaAI_Risk_Report_"
                                + expectedProjectId
                                + "_"
                                + expectedSnapshotId
                                + ".pdf");

        assertThat(
                response.getHeader(
                        HttpHeaders.CACHE_CONTROL))

                .contains("no-store");

        final byte[] bytes =
                response.getContentAsByteArray();

        assertThat(bytes.length)
                .isGreaterThan(5);

        assertThat(
                new String(
                        bytes,
                        0,
                        5,
                        StandardCharsets.US_ASCII))

                .isEqualTo("%PDF-");

        assertThat(
                response.getHeader(
                        HttpHeaders.CONTENT_LENGTH))

                .isEqualTo(
                        String.valueOf(bytes.length));

        // 실제 PDF 문서가 열리는지 검증한다.
        try (PDDocument document =
                     Loader.loadPDF(bytes)) {

            assertThat(
                    document.getNumberOfPages())

                    .isGreaterThanOrEqualTo(2);

            final String text =
                    new PDFTextStripper()
                            .getText(document);

            assertThat(text)
                    .contains("CoreviaAI")
                    .contains("AI 리스크 분석 보고서");

            return text;
        }
    }
}
