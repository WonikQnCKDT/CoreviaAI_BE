package org.wonik.coreviaai_be.domain.system.admin.dto.response;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;

/**
 * AI 제안의 사람 결정 집계(NFR-11 제안 승인률·수정률). 개인별 값은 담지 않는다.
 *
 * @param from 포함
 * @param to   제외
 */
public record AiProposalStatisticsResponse(Instant from, Instant to, Item total, List<Item> items) {

	/**
	 * @param feature          제안 종류. 전체 합계는 TOTAL
	 * @param proposed         생성에 성공해 사람에게 보인 제안 수
	 * @param accepted         승인 수(수정 후 승인 포함)
	 * @param modified         승인한 것 중 고치거나 일부만 받아들인 수
	 * @param rejected         명시적으로 거절한 수
	 * @param undecided        아직 결정하지 않았거나 그대로 닫은 수
	 * @param approvalRate     accepted / proposed 백분율(소수 1자리). proposed가 0이면 null
	 * @param modificationRate modified / accepted 백분율(소수 1자리). accepted가 0이면 null
	 */
	public record Item(
		String feature,
		long proposed,
		long accepted,
		long modified,
		long rejected,
		long undecided,
		BigDecimal approvalRate,
		BigDecimal modificationRate
	) {
		public static Item of(final String feature, final long proposed, final long accepted, final long modified,
			final long rejected) {
			return new Item(feature, proposed, accepted, modified, rejected, proposed - accepted - rejected,
				percent(accepted, proposed), percent(modified, accepted));
		}

		private static BigDecimal percent(final long part, final long whole) {
			return whole == 0 ? null
				: BigDecimal.valueOf(part * 100).divide(BigDecimal.valueOf(whole), 1, RoundingMode.HALF_UP);
		}
	}
}
