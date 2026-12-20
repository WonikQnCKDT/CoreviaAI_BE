package org.wonik.coreviaai_be.domain.management.risk.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;

import org.wonik.coreviaai_be.domain.management.risk.report.RiskReportData;
import org.wonik.coreviaai_be.domain.management.risk.report.RiskReportPdfRenderer;

class RiskReportPdfServiceTest {

    private final RiskReportService reports = mock(RiskReportService.class);
    private final RiskMitigationExplanationService explanations = mock(RiskMitigationExplanationService.class);
    private final RiskReportPdfRenderer renderer = mock(RiskReportPdfRenderer.class);
    private final RiskReportPdfService service = new RiskReportPdfService(reports, explanations, renderer);

    @Test
    void deniedReadStopsBeforeCacheAndRendering() {
        var denied = new SecurityException();
        when(reports.find(1L, 2L, 3L)).thenThrow(denied);
        assertThatThrownBy(() -> service.generate(1L, 2L, 3L)).isSameAs(denied);
        verifyNoInteractions(explanations, renderer);
    }

    @Test
    void selectedSnapshotUsesOnlyMatchingCachedAdvice() throws Exception {
        var data = mock(RiskReportData.class);
        var recommendations = mock(RiskMitigationRecommendationService.RecommendationView.class);
        var advice = mock(RiskMitigationProjectAdvisory.View.class);
        when(reports.find(1L, 2L, 3L)).thenReturn(data);
        when(data.projectId()).thenReturn(2L);
        when(data.snapshotId()).thenReturn(3L);
        when(data.recommendations()).thenReturn(recommendations);
        when(explanations.cachedAdvice(1L, recommendations)).thenReturn(advice);
        when(renderer.render(data, advice)).thenReturn(new byte[]{1, 2});
        var result = service.generate(1L, 2L, 3L);
        assertThat(result.projectId()).isEqualTo(2L);
        assertThat(result.snapshotId()).isEqualTo(3L);
        assertThat(result.bytes()).containsExactly(1, 2);
        verify(explanations).cachedAdvice(1L, recommendations);
        verifyNoMoreInteractions(explanations);
    }

    @Test
    void latestSnapshotWithoutCachedAdviceStillRenders() throws Exception {
        var data = mock(RiskReportData.class);
        when(reports.find(1L, 2L, null)).thenReturn(data);
        when(data.snapshotId()).thenReturn(42L);
        when(data.projectId()).thenReturn(2L);
        when(renderer.render(data, null)).thenReturn(new byte[]{3});
        var result = service.generate(1L, 2L, null);
        assertThat(result.snapshotId()).isEqualTo(42L);
        assertThat(result.bytes()).containsExactly(3);
        verify(explanations).cachedAdvice(1L, null);
        verifyNoMoreInteractions(explanations);
    }
}
