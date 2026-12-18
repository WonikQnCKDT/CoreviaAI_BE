package org.wonik.coreviaai_be.domain.ai.aidraft.repository;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.coreviaai_be.domain.ai.aidraft.entity.AiDraft;
import org.wonik.coreviaai_be.domain.ai.aidraft.entity.type.AiDraftFeature;
import org.wonik.coreviaai_be.domain.ai.aidraft.entity.type.AiDraftStatus;

public interface AiDraftRepository extends JpaRepository<AiDraft, Long> {

	/** 같은 기능·프로젝트·요청자·입력 지문이고 기준 시각 이후에 만든 초안 중 가장 최근 것 */
	Optional<AiDraft> findFirstByFeatureAndProjectIdAndRequestedByAndInputHashAndStatusAndCreatedAtAfterOrderByCreatedAtDesc(
		AiDraftFeature feature,
		Long projectId,
		Long requestedBy,
		String inputHash,
		AiDraftStatus status,
		Instant createdAfter
	);
}
