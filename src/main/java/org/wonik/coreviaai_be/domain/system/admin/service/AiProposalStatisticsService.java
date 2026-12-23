package org.wonik.coreviaai_be.domain.system.admin.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.wonik.coreviaai_be.domain.system.admin.dto.response.AiProposalStatisticsResponse;
import org.wonik.coreviaai_be.domain.system.admin.dto.response.AiProposalStatisticsResponse.Item;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

/**
 * NFR-11 제안 승인률·수정률 집계. 사람이 승인·거절할 수 있는 제안만 센다.
 * <ul>
 *   <li>WBS_DRAFT: 일부 항목을 빼고 반영(PARTIALLY_ACCEPTED)하면 수정으로 본다. 거절 API가 없어 반영하지 않은 초안은 미결정이다</li>
 *   <li>TASK_ELABORATION: 문장을 고치거나 한 칸만 받아들이면 수정으로 본다</li>
 *   <li>REPORT_DRAFT: LLM이 정리한 보고서 초안. 저장하면 승인, 본문을 고쳐 저장하면 수정이다</li>
 *   <li>ASSISTANT_NOTE: 챗봇 노트 저장 제안. 제안 원본은 만료되면 남지 않아 결정된 건만 센다. 고쳐서 승인하는 기능은 없다</li>
 * </ul>
 * 회의록 정리·업무일지 요약은 승인 단계가 없어 넣지 않는다. 생성 실패는 제안 수에서 뺀다.
 */
@Service
@RequiredArgsConstructor
public class AiProposalStatisticsService {

	private static final Duration DEFAULT_PERIOD = Duration.ofDays(30);
	private static final String TOTAL = "TOTAL";

	private static final String SQL = """
		select 'WBS_DRAFT' feature, count(*) proposed,
		 coalesce(sum(case when status in ('ACCEPTED', 'PARTIALLY_ACCEPTED') then 1 else 0 end), 0) accepted,
		 coalesce(sum(case when status = 'PARTIALLY_ACCEPTED' then 1 else 0 end), 0) modified,
		 coalesce(sum(case when status = 'REJECTED' then 1 else 0 end), 0) rejected
		from ai_drafts where feature = 'WBS_DRAFT' and status <> 'FAILED' and created_at >= ? and created_at < ?
		union all
		select 'TASK_ELABORATION', count(*),
		 coalesce(sum(case when status = 'ACCEPTED' then 1 else 0 end), 0),
		 coalesce(sum(case when status = 'ACCEPTED' and modified then 1 else 0 end), 0),
		 coalesce(sum(case when status = 'REJECTED' then 1 else 0 end), 0)
		from task_elaboration_drafts where created_at >= ? and created_at < ?
		union all
		select 'REPORT_DRAFT', count(*),
		 coalesce(sum(case when published_at is not null then 1 else 0 end), 0),
		 coalesce(sum(case when published_at is not null and modified then 1 else 0 end), 0),
		 0
		from project_note_reports where kind <> 'RISK' and ranked and created_at >= ? and created_at < ?
		union all
		select 'ASSISTANT_NOTE', count(*),
		 coalesce(sum(case when action = 'AI_ASSISTANT_ACTION_CONFIRMED' then 1 else 0 end), 0),
		 0,
		 coalesce(sum(case when action = 'AI_ASSISTANT_ACTION_REJECTED' then 1 else 0 end), 0)
		from audit_logs where action in ('AI_ASSISTANT_ACTION_CONFIRMED', 'AI_ASSISTANT_ACTION_REJECTED')
		 and occurred_at >= ? and occurred_at < ?
		""";

	private final JdbcTemplate jdbcTemplate;
	private final Clock clock;

	/** 기간을 생략하면 최근 30일이다. */
	@Transactional(readOnly = true)
	public AiProposalStatisticsResponse find(final Instant from, final Instant to) {
		final Instant end = to == null ? clock.instant() : to;
		final Instant start = from == null ? end.minus(DEFAULT_PERIOD) : from;
		if (!start.isBefore(end)) {
			throw new CustomException(ErrorCode.INVALID_QUERY_RANGE);
		}
		final Timestamp lower = Timestamp.from(start);
		final Timestamp upper = Timestamp.from(end);
		final List<Item> items = jdbcTemplate.query(SQL, (rs, row) -> Item.of(rs.getString("feature"),
			rs.getLong("proposed"), rs.getLong("accepted"), rs.getLong("modified"), rs.getLong("rejected")),
			lower, upper, lower, upper, lower, upper, lower, upper);
		final Item total = Item.of(TOTAL,
			items.stream().mapToLong(Item::proposed).sum(), items.stream().mapToLong(Item::accepted).sum(),
			items.stream().mapToLong(Item::modified).sum(), items.stream().mapToLong(Item::rejected).sum());
		return new AiProposalStatisticsResponse(start, end, total, items);
	}
}
