package org.wonik.coreviaai_be.domain.personal.personalfile.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import org.wonik.coreviaai_be.domain.personal.personalfile.entity.UserFileFolder;

public interface UserFileFolderRepository extends JpaRepository<UserFileFolder, Long> {

	List<UserFileFolder> findAllByOwnerUserIdOrderByIdAsc(Long ownerUserId);

	boolean existsByIdAndOwnerUserId(Long id, Long ownerUserId);

	/** 본인 폴더 행을 잠그고 찾는다(프로젝트 폴더와 같은 이유). 남의 폴더는 빈 결과다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select f from UserFileFolder f where f.id = :id and f.ownerUserId = :ownerUserId")
	Optional<UserFileFolder> findForUpdate(@Param("id") Long id, @Param("ownerUserId") Long ownerUserId);

	/** 지울 폴더의 하위 폴더를 지울 폴더의 상위로 올린다. 복합 FK라 같은 소유자 폴더끼리만 연결된다. */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update UserFileFolder f set f.parentId = :newParentId where f.parentId = :folderId")
	int reparentChildren(@Param("folderId") Long folderId, @Param("newParentId") Long newParentId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from UserFileFolder f where f.id = :id")
	int deleteRow(@Param("id") Long id);
}
