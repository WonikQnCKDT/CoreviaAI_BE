package org.wonik.coreviaai_be.domain.personalfile.repository;

import java.util.Optional;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.wonik.coreviaai_be.domain.personalfile.entity.UserFile;

/** 모든 조회는 소유자 조건을 함께 건다. 남의 파일은 없는 파일과 같게 빈 결과다. */
public interface UserFileRepository extends JpaRepository<UserFile, Long>, JpaSpecificationExecutor<UserFile> {

	Optional<UserFile> findByIdAndOwnerUserIdAndDeletedAtIsNull(Long id, Long ownerUserId);

	/** 목록 범위 조건: 본인의 삭제되지 않은 파일. 목록 조건(FileListSpecification)과 함께 쓴다. */
	static Specification<UserFile> ownedBy(final Long ownerUserId) {
		return (root, query, cb) -> cb.and(cb.equal(root.get("ownerUserId"), ownerUserId), cb.isNull(root.get("deletedAt")));
	}
}
