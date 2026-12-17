package org.wonik.coreviaai_be.domain.feature.wbs.service.result;

import java.util.Map;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;

/**
 * 보드 카드 하나.
 *
 * @param parentTaskName 하위작업이면 상위 작업 이름, 작업이면 null
 * @param assigneeNames 담당자 ID별 이름
 */
public record BoardCard(WbsTask task, String parentTaskName, Map<Long, String> assigneeNames) {
}
