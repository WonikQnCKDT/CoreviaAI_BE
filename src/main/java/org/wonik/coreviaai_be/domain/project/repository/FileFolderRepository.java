package org.wonik.coreviaai_be.domain.project.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import org.wonik.coreviaai_be.domain.project.entity.FileFolder;

public interface FileFolderRepository extends JpaRepository<FileFolder, Long> {

	List<FileFolder> findAllByProjectIdOrderByIdAsc(Long projectId);

	boolean existsByIdAndProjectId(Long id, Long projectId);

	/**
	 * 폴더 행을 잠그고 찾는다. 폴더 삭제와, 그 폴더로 파일을 옮기거나 하위 폴더·파일을 넣는 요청을 순서대로 처리해
	 * 지운 폴더를 가리키는 행이 생기지 않게 한다(SCRUM-207).
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select f from FileFolder f where f.id = :id and f.projectId = :projectId")
	Optional<FileFolder> findForUpdate(@Param("id") Long id, @Param("projectId") Long projectId);

	/** 지울 폴더의 하위 폴더를 지울 폴더의 상위로 올린다. */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update FileFolder f set f.parentId = :newParentId where f.parentId = :folderId")
	int reparentChildren(@Param("folderId") Long folderId, @Param("newParentId") Long newParentId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from FileFolder f where f.id = :id")
	int deleteRow(@Param("id") Long id);
}
