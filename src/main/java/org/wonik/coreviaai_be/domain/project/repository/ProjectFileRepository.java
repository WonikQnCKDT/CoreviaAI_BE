package org.wonik.coreviaai_be.domain.project.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.wonik.coreviaai_be.domain.project.entity.ProjectFile;

/** 목록은 JpaSpecificationExecutor로 조건(검색·종류·즐겨찾기·커서)을 조합한다(SCRUM-207). */
public interface ProjectFileRepository extends JpaRepository<ProjectFile, Long>, JpaSpecificationExecutor<ProjectFile> {

	/** 삭제되지 않은 파일만 찾는다. */
	Optional<ProjectFile> findByIdAndProjectIdAndDeletedAtIsNull(Long id, Long projectId);

	/** 같은 프로젝트의 삭제되지 않은 파일만 고른다. 다른 프로젝트·삭제 파일은 빠진다. */
	List<ProjectFile> findAllByIdInAndProjectIdAndDeletedAtIsNull(Collection<Long> ids, Long projectId);

	/** 목록 범위 조건: 이 프로젝트의 삭제되지 않은 파일. */
	static Specification<ProjectFile> inProject(final Long projectId) {
		return (root, query, cb) -> cb.and(cb.equal(root.get("projectId"), projectId), cb.isNull(root.get("deletedAt")));
	}

	/** 폴더 삭제 때 그 폴더의 파일(소프트 삭제 파일 포함)을 폴더 없음으로 옮긴다. 옮긴 파일 수를 돌려준다. */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update ProjectFile f set f.folderId = null, f.updatedAt = :now where f.folderId = :folderId")
	int clearFolder(@Param("folderId") Long folderId, @Param("now") Instant now);
}
