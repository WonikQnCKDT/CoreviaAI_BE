package org.wonik.coreviaai_be.domain.project.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Pageable;
import org.wonik.coreviaai_be.domain.project.entity.ProjectFile;

public interface ProjectFileRepository extends JpaRepository<ProjectFile, Long> {

	Optional<ProjectFile> findByIdAndProjectId(Long id, Long projectId);

	/** 프로젝트 파일 목록(최신순, 커서 방식). */
	@Query("""
		select f from ProjectFile f
		where f.projectId = :projectId
		  and (:cursorId is null or f.id < :cursorId)
		order by f.id desc
		""")
	List<ProjectFile> findPageByProjectId(
		@Param("projectId") Long projectId,
		@Param("cursorId") Long cursorId,
		Pageable pageable
	);
}
