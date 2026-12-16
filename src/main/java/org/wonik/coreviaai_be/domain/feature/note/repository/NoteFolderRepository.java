package org.wonik.coreviaai_be.domain.feature.note.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.coreviaai_be.domain.feature.note.entity.NoteFolder;

public interface NoteFolderRepository extends JpaRepository<NoteFolder, Long> {

	List<NoteFolder> findAllByUserIdAndProjectIdIsNullOrderBySortOrderAscIdAsc(Long userId);

	Optional<NoteFolder> findByIdAndUserIdAndProjectIdIsNull(Long id, Long userId);

	Optional<NoteFolder> findByIdAndProjectId(Long id, Long projectId);

	List<NoteFolder> findAllByProjectIdOrderBySortOrderAscIdAsc(Long projectId);

	long countByProjectIdAndParentId(Long projectId, Long parentId);

	boolean existsByProjectIdAndParentIdIsNullAndDefaultFolderTrue(Long projectId);

	Optional<NoteFolder> findFirstByUserIdAndProjectIdIsNullAndDefaultFolderTrue(Long userId);

	Optional<NoteFolder> findFirstByUserIdAndNameOrderByIdAsc(Long userId, String name);

	/** 같은 부모 아래 폴더 수. parentId가 null이면 최상위 폴더 수다. */
	long countByUserIdAndProjectIdIsNullAndParentId(Long userId, Long parentId);

	/** 기존 프로젝트 생성 흐름과의 호환. 프로젝트 폴더는 세지 않는다. */
	default long countByUserIdAndParentId(final Long userId, final Long parentId) {
		return countByUserIdAndProjectIdIsNullAndParentId(userId, parentId);
	}
}
