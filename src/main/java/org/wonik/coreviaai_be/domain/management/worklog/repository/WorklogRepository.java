package org.wonik.coreviaai_be.domain.management.worklog.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.management.worklog.entity.Worklog;

public interface WorklogRepository extends JpaRepository<Worklog, Long> {

	Optional<Worklog> findByUserIdAndLogDate(Long userId, LocalDate logDate);

	List<Worklog> findByUserIdAndLogDateBetweenOrderByLogDateAsc(Long userId, LocalDate from, LocalDate to);

	/** 프로젝트 노트 업무일지. 작성자가 지금도 그 프로젝트 멤버인 경우만 반환한다(제외된 멤버의 원문 미노출). */
	@Query("""
		select w from Worklog w
		where w.projectId = :projectId and w.logDate between :from and :to
		  and exists (select m.id from ProjectMember m where m.projectId = :projectId and m.userId = w.userId)
		order by w.logDate asc, w.id asc
		""")
	List<Worklog> findProjectNotes(@Param("projectId") Long projectId, @Param("from") LocalDate from,
		@Param("to") LocalDate to);
}
