package org.wonik.coreviaai_be.domain.personal.personalfile.repository;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.wonik.coreviaai_be.domain.personal.personalfile.entity.UserFile;

/** 모든 조회는 소유자 조건을 함께 건다. 남의 파일은 없는 파일과 같게 빈 결과다. */
public interface UserFileRepository extends JpaRepository<UserFile, Long>, JpaSpecificationExecutor<UserFile> {

	Optional<UserFile> findByIdAndOwnerUserIdAndDeletedAtIsNull(Long id, Long ownerUserId);

	/** 목록 범위 조건: 본인의 삭제되지 않은 파일. 목록 조건(FileListSpecification)과 함께 쓴다. */
	static Specification<UserFile> ownedBy(final Long ownerUserId) {
		return (root, query, cb) -> cb.and(cb.equal(root.get("ownerUserId"), ownerUserId), cb.isNull(root.get("deletedAt")));
	}

	/** 폴더 삭제 때 그 폴더의 파일(소프트 삭제 파일 포함)을 폴더 없음으로 옮긴다. 옮긴 파일 수를 돌려준다. */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("update UserFile f set f.folderId = null, f.updatedAt = :now where f.folderId = :folderId")
	int clearFolder(@Param("folderId") Long folderId, @Param("now") Instant now);
}
