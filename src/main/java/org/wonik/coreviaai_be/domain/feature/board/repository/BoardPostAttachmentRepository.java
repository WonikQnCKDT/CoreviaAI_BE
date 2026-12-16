package org.wonik.coreviaai_be.domain.feature.board.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.feature.board.entity.BoardPostAttachment;

public interface BoardPostAttachmentRepository extends JpaRepository<BoardPostAttachment, Long> {

	List<BoardPostAttachment> findByPostIdOrderByIdAsc(Long postId);

	@Query("select a from BoardPostAttachment a where a.postId in :postIds order by a.id asc")
	List<BoardPostAttachment> findByPostIdInOrderByIdAsc(@Param("postIds") Collection<Long> postIds);

	@Modifying(flushAutomatically = true)
	@Query("delete from BoardPostAttachment a where a.postId = :postId")
	void deleteByPostId(@Param("postId") Long postId);
}
