package org.wonik.global.user.repository;

import java.util.Collection;
import java.util.List;
import java.util.Set;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.wonik.global.user.entity.ExternalAccountProject;

public interface ExternalAccountProjectRepository extends JpaRepository<ExternalAccountProject, Long> {
	boolean existsByUserIdAndProjectId(Long userId, Long projectId);
	List<ExternalAccountProject> findAllByUserId(Long userId);
	List<ExternalAccountProject> findAllByUserIdIn(Collection<Long> userIds);
	void deleteAllByUserId(Long userId);

	@Query("select e.projectId from ExternalAccountProject e where e.userId = :userId")
	Set<Long> findProjectIdsByUserId(@Param("userId") Long userId);
}
