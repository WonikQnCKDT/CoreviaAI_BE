package org.wonik.coreviaai_be.domain.management.risk.controller;

import java.io.IOException;

import jakarta.validation.constraints.Positive;

import lombok.RequiredArgsConstructor;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import org.springframework.security.core.annotation.AuthenticationPrincipal;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import org.wonik.coreviaai_be.domain.management.risk.report.RiskReportData;
import org.wonik.coreviaai_be.domain.management.risk.report.RiskReportPdfRenderer;

import org.wonik.coreviaai_be.domain.management.risk.service.RiskReportService;

import org.wonik.global.jwt.LoginUser;

/**
 * 프로젝트 AI 리스크 분석 PDF 보고서 다운로드 API.
 *
 * 프로젝트 공개 범위 및 기존 상세 리스크 조회 권한을 따른다.
 * 실제 프로젝트 업무, 분석 결과 및 시나리오는 변경하지 않는다.
 */
@RestController
@RequestMapping("/api/projects/{projectId}/risk-report")
@RequiredArgsConstructor
public class RiskReportController {

    private final RiskReportService reportService;

    private final RiskReportPdfRenderer pdfRenderer;

    /**
     * 프로젝트 리스크 분석 보고서를 다운로드한다.
     *
     * snapshotId 생략: 최신 공식 분석 결과
     * snapshotId 지정: 해당 분석 스냅샷의 결과
     */
    @GetMapping
    public ResponseEntity<byte[]> download(
            @AuthenticationPrincipal final LoginUser viewer,

            @PathVariable
            @Positive final Long projectId,

            @RequestParam(required = false)
            @Positive final Long snapshotId

    ) throws IOException {

        // 기존 프로젝트 조회 및 상세 분석 권한 검증.
        // 선택한 분석 스냅샷을 기준으로 보고서 데이터를 구성한다.
        final RiskReportData data =
                reportService.find(
                        viewer.userId(),
                        projectId,
                        snapshotId);

        // 메모리에서 PDF 생성
        final byte[] pdf =
                pdfRenderer.render(data);

        // 프로젝트명 대신 검증된 식별자를 사용하여
        // 파일명 충돌 및 특수문자 문제를 방지한다.
        final String filename =
                "CoreviaAI_Risk_Report_"
                        + data.projectId()
                        + "_"
                        + data.snapshotId()
                        + ".pdf";

        final ContentDisposition disposition =
                ContentDisposition.attachment()
                        .filename(filename)
                        .build();

        return ResponseEntity.ok()

                .contentType(MediaType.APPLICATION_PDF)

                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        disposition.toString())

                // 담당자별 업무 공수가 포함되므로
                // 브라우저 및 중간 캐시 저장 방지
                .cacheControl(CacheControl.noStore())

                .contentLength(pdf.length)

                .body(pdf);
    }
}