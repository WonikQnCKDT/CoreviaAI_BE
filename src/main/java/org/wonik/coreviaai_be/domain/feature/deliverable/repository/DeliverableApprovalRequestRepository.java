package org.wonik.coreviaai_be.domain.feature.deliverable.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.feature.deliverable.entity.DeliverableApprovalRequest;
import org.wonik.coreviaai_be.domain.feature.deliverable.entity.type.DeliverableApprovalStatus;

import jakarta.persistence.LockModeType;

public interface DeliverableApprovalRequestRepository extends JpaRepository<DeliverableApprovalRequest, Long> {

	boolean existsByDeliverableIdAndStatus(Long deliverableId, DeliverableApprovalStatus status);

	Optional<DeliverableApprovalRequest> findByIdAndProjectId(Long id, Long projectId);

	Optional<DeliverableApprovalRequest> findFirstByDeliverableIdOrderByIdDesc(Long deliverableId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select r from DeliverableApprovalRequest r where r.id = :id and r.projectId = :projectId")
	Optional<DeliverableApprovalRequest> findByIdAndProjectIdForUpdate(
		@Param("id") Long id,
		@Param("projectId") Long projectId
	);

	@Query("""
		select r from DeliverableApprovalRequest r
		where r.deliverableId in :deliverableIds
		  and r.id = (
		    select max(other.id) from DeliverableApprovalRequest other
		    where other.deliverableId = r.deliverableId
		  )
		""")
	List<DeliverableApprovalRequest> findLatestByDeliverableIdIn(
		@Param("deliverableIds") Collection<Long> deliverableIds
	);
}
