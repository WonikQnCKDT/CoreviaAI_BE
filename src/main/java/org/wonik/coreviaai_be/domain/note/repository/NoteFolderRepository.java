package org.wonik.coreviaai_be.domain.note.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.coreviaai_be.domain.note.entity.NoteFolder;

public interface NoteFolderRepository extends JpaRepository<NoteFolder, Long> {

	List<NoteFolder> findAllByUserIdOrderBySortOrderAscIdAsc(Long userId);

	Optional<NoteFolder> findByIdAndUserId(Long id, Long userId);

	Optional<NoteFolder> findFirstByUserIdAndDefaultFolderTrue(Long userId);

	Optional<NoteFolder> findFirstByUserIdAndNameOrderByIdAsc(Long userId, String name);

	/** 같은 부모 아래 폴더 수. parentId가 null이면 최상위 폴더 수다. */
	long countByUserIdAndParentId(Long userId, Long parentId);
}
