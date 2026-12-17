package org.wonik.coreviaai_be.domain.feature.note.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.entity.NoteShare;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteShareType;

public interface NoteShareRepository extends JpaRepository<NoteShare, Long> {

	List<NoteShare> findAllByNoteIdOrderByIdAsc(Long noteId);

	List<NoteShare> findAllByNoteIdAndShareType(Long noteId, NoteShareType shareType);

	List<NoteShare> findAllByShareTypeAndTargetIdOrderByIdAsc(NoteShareType shareType, Long targetId);

	Optional<NoteShare> findByIdAndNoteId(Long id, Long noteId);

	boolean existsByNoteIdAndShareTypeAndTargetId(Long noteId, NoteShareType shareType, Long targetId);

	/**
	 * 사용자 본인이 이 노트를 읽을 수 있는 공유가 있는지 센다. 0보다 크면 읽기 가능.
	 * 프로젝트 공유는 지금 멤버인 프로젝트만 해당하므로, 멤버에서 빠지면 즉시 0이 된다.
	 */
	@Query("""
		select count(s) from NoteShare s
		where s.noteId = :noteId
		  and ((s.shareType = :userType and s.targetId = :userId)
		    or (s.shareType = :projectType and s.targetId in (
		          select m.projectId from ProjectMember m where m.userId = :userId)))
		""")
	long countReadableShares(
		@Param("noteId") Long noteId,
		@Param("userId") Long userId,
		@Param("userType") NoteShareType userType,
		@Param("projectType") NoteShareType projectType
	);

	/** 나에게 공유된 노트 목록(커서, id 내림차순). 본인 노트는 제외한다. 호출자가 size + 1개를 요청한다. */
	@Query("""
		select n from Note n
		where n.userId <> :userId
		  and (:cursorId is null or n.id < :cursorId)
		  and n.id in (
		    select s.noteId from NoteShare s
		    where (s.shareType = :userType and s.targetId = :userId)
		       or (s.shareType = :projectType and s.targetId in (
		             select m.projectId from ProjectMember m where m.userId = :userId))
		  )
		order by n.id desc
		""")
	List<Note> findSharedWithUser(
		@Param("userId") Long userId,
		@Param("cursorId") Long cursorId,
		@Param("userType") NoteShareType userType,
		@Param("projectType") NoteShareType projectType,
		Pageable pageable
	);
}
