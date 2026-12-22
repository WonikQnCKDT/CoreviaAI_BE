package org.wonik.coreviaai_be.domain.management.risk.service;

import org.wonik.coreviaai_be.domain.management.risk.engine.calc.RiskScoreCalculator;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskScoreHistoryResponse;
import org.wonik.coreviaai_be.domain.management.risk.dto.response.RiskScoreResponse;
import org.wonik.coreviaai_be.domain.management.risk.engine.input.RiskAnalysisPeriod;
import org.wonik.coreviaai_be.domain.management.risk.engine.result.RiskScoreBasis;
import org.wonik.coreviaai_be.domain.management.risk.entity.RiskSnapshot;
import org.wonik.coreviaai_be.domain.management.risk.repository.RiskSnapshotRepository;
import org.wonik.coreviaai_be.domain.management.risk.recalc.RiskRecalcWorker;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;

/**
 * 최신 또는 지정 리스크 분석 스냅샷 조회.
 *
 * 프로젝트 공개 범위에 따라 상세 분석 결과를 제공한다.
 * 현재 WBS 재계산이나 최신 포인터 갱신은 수행하지 않는다.
 */
@Service
@RequiredArgsConstructor
public class RiskScoreQueryService {

    private final ProjectAccessPolicy accessPolicy;
    private final RiskSnapshotRepository snapshots;
    private final ObjectMapper objectMapper;
    private final RiskDashboardQueryService dashboard;

    @Transactional(readOnly = true)
    public RiskScoreResponse find(
            final Long viewerId,
            final Long projectId,
            final Long snapshotId) {

        return find(
                viewerId,
                projectId,
                snapshotId,
                false);
    }

    @Transactional(readOnly = true)
    public RiskScoreResponse find(
            final Long viewerId,
            final Long projectId,
            final Long snapshotId,
            final boolean includeTasks) {

        // 기존 프로젝트 공개 범위 검증
        accessPolicy.getVisibleProject(viewerId, projectId);

        final var snapshot = snapshotId == null

                ? snapshots.findLatestForProject(projectId)
                        .orElse(null)

                : snapshots.findByProjectIdAndId(
                                projectId,
                                snapshotId)
                        .orElseThrow(() ->
                                new CustomException(
                                        ErrorCode.RISK_SNAPSHOT_NOT_FOUND));

        if (snapshot == null) {
            return null;
        }

        // PM 여부가 아닌 프로젝트 공개 범위에 따라
        // 상세 위험 점수와 공수 분석 근거를 제공한다.
        final boolean full =
                accessPolicy.canViewRiskDetails(
                        viewerId,
                        projectId);

        return new RiskScoreResponse(
                projectId,
                snapshot.getId(),
                snapshot.getBaseDate(),
                snapshot.getCalculatedAt(),
                snapshot.getRuleVersion(),
                displayScore(snapshot),

                RiskScoreResponse.Basis.from(
                        readBasis(snapshot),
                        full),

                dashboard.summary(snapshot, full),

                includeTasks
                        ? dashboard.tasks(snapshot.getId())
                        : null,
                full && snapshot.hasAnalysisInput()
                        && RiskRecalcWorker.RULE_VERSION.equals(snapshot.getRuleVersion()));
    }

    /**
     * Returns the workload analysis period recorded in this specific snapshot.
     * Legacy snapshots without stored dates use the original five-workday rule.
     */
    @Transactional(readOnly = true)
    public RiskAnalysisPeriod findAnalysisPeriod(
            final Long viewerId,
            final Long projectId,
            final Long snapshotId) {

        accessPolicy.requireRiskDetails(viewerId, projectId);
        final var snapshot = snapshots.findByProjectIdAndId(projectId, snapshotId)
                .orElseThrow(() -> new CustomException(ErrorCode.RISK_SNAPSHOT_NOT_FOUND));

        if (snapshot.getAnalysisStartDate() == null
                || snapshot.getAnalysisEndDate() == null) {
            return RiskAnalysisPeriod.defaultFor(snapshot.getBaseDate());
        }

        return new RiskAnalysisPeriod(
                snapshot.getAnalysisStartDate(),
                snapshot.getAnalysisEndDate());
    }

    @Transactional(readOnly = true)
    public RiskScoreHistoryResponse history(
            final Long viewerId,
            final Long projectId,
            final String cursor,
            final int size) {

        accessPolicy.getVisibleProject(viewerId, projectId);

        if (size < 1 || size > 100) {

            throw new CustomException(
                    ErrorCode.INVALID_RISK_HISTORY_SIZE);
        }

        final var page =
                PageRequest.of(0, size + 1);

        final List<RiskSnapshot> rows;

        if (cursor == null) {

            rows = snapshots.findScoreHistory(
                    projectId,
                    page);

        } else {

            final var position =
                    Cursor.decode(cursor, projectId);

            rows = snapshots.findScoreHistoryAfter(
                    projectId,
                    position.calculatedAt(),
                    position.snapshotId(),
                    page);
        }

        final boolean hasNext =
                rows.size() > size;

        final var visibleRows =
                hasNext
                        ? rows.subList(0, size)
                        : rows;

        final var items = new ArrayList<RiskScoreHistoryResponse.Item>(visibleRows.size());
        if (!visibleRows.isEmpty()) {
            // 페이지가 바뀌어도 동일 스냅샷의 회차가 바뀌지 않도록 전체 공식 이력을 센다.
            final var oldest = visibleRows.get(visibleRows.size() - 1);
            final long oldestVersion = snapshots.countOfficialThrough(
                    projectId, oldest.getCalculatedAt(), oldest.getId());
            for (int i = 0; i < visibleRows.size(); i++) {
                items.add(toHistoryItem(visibleRows.get(i), oldestVersion + visibleRows.size() - 1 - i));
            }
        }

        final String nextCursor = hasNext

                ? Cursor.encode(
                        projectId,
                        visibleRows.get(visibleRows.size() - 1))

                : null;

        return new RiskScoreHistoryResponse(
                items,
                nextCursor,
                hasNext);
    }

    private RiskScoreHistoryResponse.Item toHistoryItem(
            final RiskSnapshot row, final long analysisVersion) {

        final var basis = readBasis(row);

        return new RiskScoreHistoryResponse.Item(
                row.getId(),
                row.getBaseDate(),
                row.getCalculatedAt(),
                displayScore(row),

                basis == null
                        ? null
                        : basis.planVersion(),

                basis == null
                        ? null
                        : basis.scoreVersion(),

                row.getRuleVersion(), analysisVersion);
    }

    private RiskScoreBasis readBasis(
            final RiskSnapshot row) {

        if (row.getRiskScore() == null) {
            return null;
        }

        // 저장된 점수와 산정 근거를 사용한다.
        // 조회 과정에서 누락값을 추정하지 않는다.
        final var basis =
                objectMapper.readValue(
                        row.getScoreBasis(),
                        RiskScoreBasis.class);

        if (basis == null) {

            throw new IllegalStateException(
                    "Missing score basis for snapshot "
                            + row.getId());
        }

        return basis;
    }

    static Integer displayScore(
            final RiskSnapshot row) {

        return RiskScoreCalculator.displayScore(row.getRiskScore());
    }

    /**
     * 커서는 프로젝트에 묶인 정렬 위치이며
     * 인증 토큰이 아니다.
     */
    private record Cursor(
            Instant calculatedAt,
            long snapshotId) {

        static String encode(
                final Long projectId,
                final RiskSnapshot row) {

            final String value =
                    projectId
                            + "|"
                            + row.getCalculatedAt()
                            + "|"
                            + row.getId();

            return Base64.getUrlEncoder()
                    .withoutPadding()
                    .encodeToString(
                            value.getBytes(
                                    StandardCharsets.UTF_8));
        }

        static Cursor decode(
                final String token,
                final Long projectId) {

            try {

                if (token.isBlank()
                        || token.length() > 128) {

                    throw new IllegalArgumentException(
                            "cursor length");
                }

                final String raw =
                        new String(
                                Base64.getUrlDecoder()
                                        .decode(token),
                                StandardCharsets.UTF_8);

                final String[] parts =
                        raw.split("\\|", -1);

                if (parts.length != 3
                        || Long.parseLong(parts[0])
                                != projectId.longValue()) {

                    throw new IllegalArgumentException(
                            "cursor project");
                }

                final Instant timestamp =
                        Instant.parse(parts[1]);

                final long id =
                        Long.parseLong(parts[2]);

                if (id < 1

                        || timestamp.isBefore(
                                Instant.parse(
                                        "0001-01-01T00:00:00Z"))

                        || timestamp.isAfter(
                                Instant.parse(
                                        "9999-12-31T23:59:59.999999Z"))) {

                    throw new IllegalArgumentException(
                            "cursor position");
                }

                return new Cursor(timestamp, id);

            } catch (final IllegalArgumentException
                    | java.time.DateTimeException ex) {

                throw new CustomException(
                        ErrorCode.INVALID_CURSOR);
            }
        }
    }
}
