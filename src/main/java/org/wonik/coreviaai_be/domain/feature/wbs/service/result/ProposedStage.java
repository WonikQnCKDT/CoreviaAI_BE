package org.wonik.coreviaai_be.domain.feature.wbs.service.result;

import java.util.List;

/**
 * 단계별 제안 작업. 단계가 없는 프로젝트에서 제안된 작업의 단계 정보는 null이다.
 */
public record ProposedStage(Long phaseId, String phaseName, List<ProposedTask> tasks) {
}
