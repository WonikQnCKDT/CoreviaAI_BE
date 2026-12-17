package org.wonik.coreviaai_be.domain.feature.wbs.service.result;

import java.util.Map;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;

/**
 * 업무 상세 조회 결과.
 *
 * @param assigneeNames 담당자 ID별 이름
 * @param createdByName   등록자 이름. 찾지 못하면 null
 * @param scheduleDerived 하위작업이 있어 기간이 하위작업 기간으로 산출된 작업인지
 */
public record TaskDetail(WbsTask task, Map<Long, String> assigneeNames, String createdByName, boolean scheduleDerived) {
}
