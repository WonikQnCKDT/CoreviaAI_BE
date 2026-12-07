package org.wonik.coreviaai_be.domain.note.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.coreviaai_be.domain.note.entity.NoteFolder;

public interface NoteFolderRepository extends JpaRepository<NoteFolder, Long> {

	List<NoteFolder> findAllByUserIdAndProjectIdIsNullOrderBySortOrderAscIdAsc(Long userId);

	Optional<NoteFolder> findByIdAndUserIdAndProjectIdIsNull(Long id, Long userId);

	Optional<NoteFolder> findByIdAndProjectId(Long id, Long projectId);

	List<NoteFolder> findAllByProjectIdOrderBySortOrderAscIdAsc(Long projectId);

	boolean existsByProjectIdAndParentIdIsNullAndDefaultFolderTrue(Long projectId);

	Optional<NoteFolder> findFirstByUserIdAndProjectIdIsNullAndDefaultFolderTrue(Long userId);

	/** 같은 부모 아래 폴더 수. parentId가 null이면 최상위 폴더 수다. */
	long countByUserIdAndProjectIdIsNullAndParentId(Long userId, Long parentId);
}
