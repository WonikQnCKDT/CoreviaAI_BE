package org.wonik.coreviaai_be.domain.personal.personalfile.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.personal.personalfile.entity.UserFile;

/** 모든 조회는 소유자 조건을 함께 건다. 남의 파일은 없는 파일과 같게 빈 결과다. */
public interface UserFileRepository extends JpaRepository<UserFile, Long> {

	Optional<UserFile> findByIdAndOwnerUserIdAndDeletedAtIsNull(Long id, Long ownerUserId);

	/** 본인의 삭제되지 않은 파일(최신순, 커서 방식). 호출자가 size + 1개를 요청한다. */
	@Query("""
		select f from UserFile f
		where f.ownerUserId = :ownerUserId
		  and f.deletedAt is null
		  and (:cursorId is null or f.id < :cursorId)
		order by f.id desc
		""")
	List<UserFile> findPageByOwnerUserId(
		@Param("ownerUserId") Long ownerUserId,
		@Param("cursorId") Long cursorId,
		Pageable pageable
	);
}
