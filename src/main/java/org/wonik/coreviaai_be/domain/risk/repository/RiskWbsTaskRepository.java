package org.wonik.coreviaai_be.domain.risk.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.coreviaai_be.domain.wbs.entity.WbsTask;

/** 리스크 입력 조립용 읽기 전용 조회. WBS 모듈 리포지토리는 바꾸지 않는다. */
public interface RiskWbsTaskRepository extends JpaRepository<WbsTask, Long> {

	List<WbsTask> findAllByProjectIdIn(Collection<Long> projectIds);

	List<WbsTask> findAllByAssigneeUserIdIn(Collection<Long> assigneeUserIds);
}
