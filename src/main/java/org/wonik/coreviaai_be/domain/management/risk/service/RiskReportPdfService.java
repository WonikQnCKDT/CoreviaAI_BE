package org.wonik.coreviaai_be.domain.management.risk.service;

import java.io.IOException;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import org.wonik.coreviaai_be.domain.management.risk.report.RiskReportPdfRenderer;

/** 다운로드와 저장에서 같은 권한 검증 및 종합 의견 적용 절차를 사용한다. */
@Service
@RequiredArgsConstructor
public class RiskReportPdfService {

    private final RiskReportService reports;
    private final RiskMitigationExplanationService explanations;
    private final RiskReportPdfRenderer renderer;

    public record Document(Long projectId, Long snapshotId, byte[] bytes) {}

    /** snapshotId가 null이면 최신 공식 분석을 사용한다. 저장 권한 검사는 호출자가 별도로 수행한다. */
    public Document generate(Long viewerId, Long projectId, Long snapshotId) throws IOException {
        // 항상 열람 권한을 먼저 검증한다. 캐시가 없어도 모델을 새로 호출하지 않는다.
        var data = reports.find(viewerId, projectId, snapshotId);
        var advice = explanations.cachedAdvice(viewerId, data.recommendations());
        return new Document(data.projectId(), data.snapshotId(), renderer.render(data, advice));
    }
}
