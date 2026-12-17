package org.wonik.coreviaai_be.domain.management.risk.entity.type;

/** 재계산 요청 사유. DB CHECK(ck_recalc_request_reason)과 값이 같아야 한다. */
public enum RecalcReason {
	INPUT_CHANGED,
	DAILY_BATCH
}
