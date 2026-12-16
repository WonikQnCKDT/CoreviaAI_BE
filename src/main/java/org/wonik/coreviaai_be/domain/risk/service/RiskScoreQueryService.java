package org.wonik.coreviaai_be.domain.risk.service;

import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.coreviaai_be.domain.risk.dto.response.RiskScoreHistoryResponse;
import org.wonik.coreviaai_be.domain.risk.dto.response.RiskScoreResponse;
import org.wonik.coreviaai_be.domain.risk.engine.result.RiskScoreBasis;
import org.wonik.coreviaai_be.domain.risk.entity.RiskSnapshot;
import org.wonik.coreviaai_be.domain.risk.repository.RiskSnapshotRepository;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;
import org.wonik.global.common.type.SystemRole;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;

/** 최신 또는 지정 스냅샷 조회. 현재 WBS 재계산이나 최신 포인터 갱신은 하지 않는다. */
@Service
@RequiredArgsConstructor
public class RiskScoreQueryService {

	private final ProjectAccessPolicy accessPolicy;
	private final RiskSnapshotRepository snapshots;
	private final ObjectMapper objectMapper;
	private final RiskDashboardQueryService dashboard;

	@Transactional(readOnly = true)
	public RiskScoreResponse find(final Long viewerId, final Long projectId, final Long snapshotId) {
		return find(viewerId, projectId, snapshotId, false);
	}

	@Transactional(readOnly = true)
	public RiskScoreResponse find(final Long viewerId, final Long projectId, final Long snapshotId,
		final boolean includeTasks) {
		accessPolicy.getVisibleProject(viewerId, projectId);
		final var snapshot = snapshotId == null
			? snapshots.findLatestForProject(projectId).orElse(null)
			: snapshots.findByProjectIdAndId(projectId, snapshotId)
				.orElseThrow(() -> new CustomException(ErrorCode.RISK_SNAPSHOT_NOT_FOUND));
		if (snapshot == null) {
			return null;
		}
		final var viewer = accessPolicy.getViewer(viewerId);
		// 기존 과부하 상세 권한에 맞춰 PM만 점수의 공수 산정 근거까지 조회한다.
		final boolean full = !viewer.isExternal() && viewer.getSystemRole() != SystemRole.EXECUTIVE
			&& accessPolicy.isPm(viewerId, projectId);
		return new RiskScoreResponse(projectId, snapshot.getId(), snapshot.getBaseDate(),
			snapshot.getCalculatedAt(), snapshot.getRuleVersion(), displayScore(snapshot),
			RiskScoreResponse.Basis.from(readBasis(snapshot), full),
			dashboard.summary(snapshot, full),
			includeTasks ? dashboard.tasks(snapshot.getId()) : null);
	}

	@Transactional(readOnly = true)
	public RiskScoreHistoryResponse history(final Long viewerId, final Long projectId, final String cursor,
		final int size) {
		accessPolicy.getVisibleProject(viewerId, projectId);
		if (size < 1 || size > 100) {
			throw new CustomException(ErrorCode.INVALID_RISK_HISTORY_SIZE);
		}
		final var page = PageRequest.of(0, size + 1);
		final List<RiskSnapshot> rows;
		if (cursor == null) {
			rows = snapshots.findScoreHistory(projectId, page);
		} else {
			final var position = Cursor.decode(cursor, projectId);
			rows = snapshots.findScoreHistoryAfter(projectId, position.calculatedAt(), position.snapshotId(), page);
		}
		final boolean hasNext = rows.size() > size;
		final var visibleRows = hasNext ? rows.subList(0, size) : rows;
		final var items = visibleRows.stream().map(this::toHistoryItem).toList();
		final String nextCursor = hasNext
			? Cursor.encode(projectId, visibleRows.get(visibleRows.size() - 1))
			: null;
		return new RiskScoreHistoryResponse(items, nextCursor, hasNext);
	}

	private RiskScoreHistoryResponse.Item toHistoryItem(final RiskSnapshot row) {
		final var basis = readBasis(row);
		return new RiskScoreHistoryResponse.Item(row.getId(), row.getBaseDate(), row.getCalculatedAt(),
			displayScore(row), basis == null ? null : basis.planVersion(), basis == null ? null : basis.scoreVersion(),
			row.getRuleVersion());
	}

	private RiskScoreBasis readBasis(final RiskSnapshot row) {
		if (row.getRiskScore() == null) {
			return null;
		}
		// V93 스키마의 점수/근거 동시 존재 조건을 이용한다. 읽기에서 누락값을 추정하지 않는다.
		final var basis = objectMapper.readValue(row.getScoreBasis(), RiskScoreBasis.class);
		if (basis == null) {
			throw new IllegalStateException("Missing score basis for snapshot " + row.getId());
		}
		return basis;
	}

	static Integer displayScore(final RiskSnapshot row) {
		return row.getRiskScore() == null ? null : row.getRiskScore().setScale(0, RoundingMode.HALF_UP).intValueExact();
	}

	/** 커서는 프로젝트에 묶인 정렬 위치이며 인증 토큰이 아니다. 모든 조회는 프로젝트 조건을 별도로 검증한다. */
	private record Cursor(Instant calculatedAt, long snapshotId) {

		static String encode(final Long projectId, final RiskSnapshot row) {
			final String value = projectId + "|" + row.getCalculatedAt() + "|" + row.getId();
			return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
		}

		static Cursor decode(final String token, final Long projectId) {
			try {
				if (token.isBlank() || token.length() > 128) {
					throw new IllegalArgumentException("cursor length");
				}
				final String raw = new String(Base64.getUrlDecoder().decode(token), StandardCharsets.UTF_8);
				final String[] parts = raw.split("\\|", -1);
				if (parts.length != 3 || Long.parseLong(parts[0]) != projectId.longValue()) {
					throw new IllegalArgumentException("cursor project");
				}
				final Instant timestamp = Instant.parse(parts[1]);
				final long id = Long.parseLong(parts[2]);
				// DB timestamp 범위 밖의 조작된 커서는 SQL로 전달하지 않는다.
				if (id < 1 || timestamp.isBefore(Instant.parse("0001-01-01T00:00:00Z"))
					|| timestamp.isAfter(Instant.parse("9999-12-31T23:59:59.999999Z"))) {
					throw new IllegalArgumentException("cursor position");
				}
				return new Cursor(timestamp, id);
			} catch (final IllegalArgumentException | java.time.DateTimeException ex) {
				throw new CustomException(ErrorCode.INVALID_CURSOR);
			}
		}
	}
}
