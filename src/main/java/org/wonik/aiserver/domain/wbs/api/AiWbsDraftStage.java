package org.wonik.aiserver.domain.wbs.api;

import java.util.List;

/**
 * 단계별 제안 작업. 단계가 없는 프로젝트에서는 phaseId가 null이다.
 */
public record AiWbsDraftStage(Long phaseId, List<AiWbsDraftTask> tasks) {
}
