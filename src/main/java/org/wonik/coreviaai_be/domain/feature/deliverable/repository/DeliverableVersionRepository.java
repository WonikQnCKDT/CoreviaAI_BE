package org.wonik.coreviaai_be.domain.feature.deliverable.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.feature.deliverable.entity.DeliverableVersion;

/** 산출물 버전 저장소. 추가·조회만 연다. */
public interface DeliverableVersionRepository extends Repository<DeliverableVersion, Long> {

	DeliverableVersion save(DeliverableVersion version);

	List<DeliverableVersion> findAllByDeliverableIdOrderByVersionNoAsc(Long deliverableId);

	Optional<DeliverableVersion> findFirstByDeliverableIdOrderByVersionNoDesc(Long deliverableId);

	@Query("""
		select v.deliverableId as deliverableId, max(v.versionNo) as versionNo
		from DeliverableVersion v
		where v.deliverableId in :deliverableIds
		group by v.deliverableId
		""")
	List<VersionNoView> findMaxVersionNoByDeliverableIdIn(@Param("deliverableIds") Collection<Long> deliverableIds);

	interface VersionNoView {
		Long getDeliverableId();
		int getVersionNo();
	}
}
