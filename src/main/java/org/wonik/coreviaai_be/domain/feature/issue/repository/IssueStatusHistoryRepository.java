package org.wonik.coreviaai_be.domain.feature.issue.repository;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.feature.issue.entity.IssueStatusHistory;

/** 추가·조회만 연다. */
public interface IssueStatusHistoryRepository extends Repository<IssueStatusHistory, Long> {

	IssueStatusHistory save(IssueStatusHistory history);

	@Query("""
		select h from IssueStatusHistory h
		where h.issueId = :issueId
		  and (:cursorId is null or h.id > :cursorId)
		order by h.id asc
		""")
	List<IssueStatusHistory> findPage(
		@Param("issueId") Long issueId,
		@Param("cursorId") Long cursorId,
		Pageable pageable
	);
}
