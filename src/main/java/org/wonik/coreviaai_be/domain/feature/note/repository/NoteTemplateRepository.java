package org.wonik.coreviaai_be.domain.feature.note.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.feature.note.entity.NoteTemplate;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTemplateScope;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTag;

public interface NoteTemplateRepository extends JpaRepository<NoteTemplate, Long> {

	Optional<NoteTemplate> findByIdAndScope(Long id, NoteTemplateScope scope);

	/**
	 * 템플릿 목록(커서, id 내림차순). ownerUserId·projectId가 null이면 그 조건은 걸지 않는다.
	 * 호출자가 size + 1개를 요청한다.
	 */
	@Query("""
		select t from NoteTemplate t
		where t.scope = :scope
		  and (:ownerUserId is null or t.ownerUserId = :ownerUserId)
		  and (:projectId is null or t.projectId = :projectId)
		  and (:cursorId is null or t.id < :cursorId)
		order by t.id desc
		""")
	List<NoteTemplate> findPage(
		@Param("scope") NoteTemplateScope scope,
		@Param("ownerUserId") Long ownerUserId,
		@Param("projectId") Long projectId,
		@Param("cursorId") Long cursorId,
		Pageable pageable
	);

	@Query("""
		select distinct t from NoteTemplate t join t.tags tag
		where t.scope = :scope and (:ownerUserId is null or t.ownerUserId = :ownerUserId)
		  and (:projectId is null or t.projectId = :projectId) and tag = :tag
		  and (:cursorId is null or t.id < :cursorId)
		order by t.id desc
		""")
	List<NoteTemplate> findPageByTag(@Param("scope") NoteTemplateScope scope,
		@Param("ownerUserId") Long ownerUserId, @Param("projectId") Long projectId,
		@Param("tag") NoteTag tag, @Param("cursorId") Long cursorId, Pageable pageable);
}
