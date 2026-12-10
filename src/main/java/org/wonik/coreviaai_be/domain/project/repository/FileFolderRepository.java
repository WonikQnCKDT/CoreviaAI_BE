package org.wonik.coreviaai_be.domain.project.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.coreviaai_be.domain.project.entity.FileFolder;

public interface FileFolderRepository extends JpaRepository<FileFolder, Long> {

	Optional<FileFolder> findByIdAndProjectId(Long id, Long projectId);

	List<FileFolder> findAllByProjectIdOrderByIdAsc(Long projectId);
}
