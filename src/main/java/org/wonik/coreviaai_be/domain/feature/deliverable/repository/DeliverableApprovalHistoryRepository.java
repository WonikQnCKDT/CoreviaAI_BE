package org.wonik.coreviaai_be.domain.feature.deliverable.repository;

import java.util.List;

import org.springframework.data.repository.Repository;
import org.wonik.coreviaai_be.domain.feature.deliverable.entity.DeliverableApprovalHistory;

/** 승인 이력 저장소. 추가·조회만 연다. */
public interface DeliverableApprovalHistoryRepository extends Repository<DeliverableApprovalHistory, Long> {

	DeliverableApprovalHistory save(DeliverableApprovalHistory history);

	List<DeliverableApprovalHistory> findAllByRequestIdOrderByIdAsc(Long requestId);
}
