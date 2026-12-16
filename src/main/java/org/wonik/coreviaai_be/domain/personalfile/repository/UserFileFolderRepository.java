package org.wonik.coreviaai_be.domain.personalfile.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.coreviaai_be.domain.personalfile.entity.UserFileFolder;

public interface UserFileFolderRepository extends JpaRepository<UserFileFolder, Long> {

	boolean existsByIdAndOwnerUserId(Long id, Long ownerUserId);

	List<UserFileFolder> findAllByOwnerUserIdOrderByIdAsc(Long ownerUserId);
}
