package org.wonik.coreviaai_be.domain.project.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Pageable;
import org.wonik.coreviaai_be.domain.project.entity.ProjectFile;

public interface ProjectFileRepository extends JpaRepository<ProjectFile, Long> {

	/** 삭제되지 않은 파일만 찾는다. */
	Optional<ProjectFile> findByIdAndProjectIdAndDeletedAtIsNull(Long id, Long projectId);

	/** 같은 프로젝트의 삭제되지 않은 파일만 고른다. 다른 프로젝트·삭제 파일은 빠진다. */
	List<ProjectFile> findAllByIdInAndProjectIdAndDeletedAtIsNull(Collection<Long> ids, Long projectId);

	/** 삭제되지 않은 프로젝트 파일 목록(최신순, 커서 방식). */
	@Query("""
		select f from ProjectFile f
		where f.projectId = :projectId
		  and f.deletedAt is null
		  and (:cursorId is null or f.id < :cursorId)
		order by f.id desc
		""")
	List<ProjectFile> findPageByProjectId(
		@Param("projectId") Long projectId,
		@Param("cursorId") Long cursorId,
		Pageable pageable
	);
}
