package org.wonik.coreviaai_be.domain.feature.issue.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.feature.issue.entity.Issue;
import org.wonik.coreviaai_be.domain.feature.issue.entity.type.IssueStatus;

public interface IssueRepository extends Repository<Issue, Long> {

	Issue save(Issue issue);

	Optional<Issue> findByIdAndProjectId(Long id, Long projectId);

	@Query("""
		select i from Issue i
		where i.projectId = :projectId and i.status <> org.wonik.coreviaai_be.domain.feature.issue.entity.type.IssueStatus.CLOSED
		order by i.id desc
		""")
	List<Issue> findOpen(@Param("projectId") Long projectId, Pageable pageable);

	@Query("""
		select i from Issue i
		where i.projectId = :projectId
		  and (:status is null or i.status = :status)
		  and (:cursorId is null or i.id < :cursorId)
		order by i.id desc
		""")
	List<Issue> findPage(
		@Param("projectId") Long projectId,
		@Param("status") IssueStatus status,
		@Param("cursorId") Long cursorId,
		Pageable pageable
	);
}
