package org.wonik.coreviaai_be.domain.feature.board.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.feature.board.entity.BoardPost;

import jakarta.persistence.LockModeType;

public interface BoardPostRepository extends JpaRepository<BoardPost, Long> {

	Optional<BoardPost> findByIdAndProjectIdAndDeletedAtIsNull(Long id, Long projectId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
		select p from BoardPost p
		where p.id = :id and p.projectId = :projectId and p.deletedAt is null
		""")
	Optional<BoardPost> findActiveForUpdate(@Param("id") Long id, @Param("projectId") Long projectId);

	/**
	 * 고정 글이 먼저, 같은 그룹에서는 id가 큰 글이 먼저. 커서는 마지막으로 본 (pinned, id) 다음만 가져온다.
	 * cursorId가 null이면 첫 페이지다.
	 */
	@Query("""
		select p from BoardPost p
		where p.projectId = :projectId
		  and p.deletedAt is null
		  and (
		    :cursorId is null
		    or (p.pinned = :cursorPinned and p.id < :cursorId)
		    or (:cursorPinned = true and p.pinned = false)
		  )
		order by p.pinned desc, p.id desc
		""")
	List<BoardPost> findPage(
		@Param("projectId") Long projectId,
		@Param("cursorId") Long cursorId,
		@Param("cursorPinned") boolean cursorPinned,
		Pageable pageable
	);
}
