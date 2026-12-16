package org.wonik.coreviaai_be.domain.management.risk.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.WbsTask;

/** 리스크 입력 조립용 읽기 전용 조회. WBS 모듈 리포지토리는 바꾸지 않는다. */
public interface RiskWbsTaskRepository extends JpaRepository<WbsTask, Long> {

	List<WbsTask> findAllByProjectIdIn(Collection<Long> projectIds);

	@Query("select distinct t from WbsTask t join t.assigneeUserIds userId where userId in :assigneeUserIds")
	List<WbsTask> findAllByAssigneeUserIdsIn(@Param("assigneeUserIds") Collection<Long> assigneeUserIds);
}
