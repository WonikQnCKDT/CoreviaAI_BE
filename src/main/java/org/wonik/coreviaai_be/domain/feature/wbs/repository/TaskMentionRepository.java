package org.wonik.coreviaai_be.domain.feature.wbs.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.feature.wbs.entity.TaskMention;

public interface TaskMentionRepository extends Repository<TaskMention, Long> {

	TaskMention save(TaskMention mention);

	List<TaskMention> findAllByCommentIdInOrderByIdAsc(Collection<Long> commentIds);

	@Modifying
	@Query("delete from TaskMention m where m.commentId = :commentId")
	void deleteByCommentId(@Param("commentId") Long commentId);
}
