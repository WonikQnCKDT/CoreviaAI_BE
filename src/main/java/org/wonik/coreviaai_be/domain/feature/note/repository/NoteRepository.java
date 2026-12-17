package org.wonik.coreviaai_be.domain.feature.note.repository;

import java.util.List;
import java.util.Optional;
import java.time.LocalDate;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteOwnerType;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTag;
import org.wonik.coreviaai_be.domain.feature.note.service.result.VersionedNote;

import jakarta.persistence.LockModeType;

public interface NoteRepository extends JpaRepository<Note, Long> {

	Optional<Note> findByIdAndUserId(Long id, Long userId);

	@Query("""
		select new org.wonik.coreviaai_be.domain.feature.note.service.result.VersionedNote(n, v.id, v.versionNo)
		from Note n left join NoteVersion v on v.noteId = n.id and v.versionNo = (
			select max(previous.versionNo) from NoteVersion previous where previous.noteId = n.id
		)
		where n.ownerType = :ownerType order by n.id desc
		""")
	List<VersionedNote> findPublishedNotes(@Param("ownerType") NoteOwnerType ownerType);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select n from Note n where n.id = :id and n.ownerType = :ownerType")
	Optional<Note> findByIdAndOwnerTypeForUpdate(@Param("id") Long id, @Param("ownerType") NoteOwnerType ownerType);

	long countByUserIdAndFolderId(Long userId, Long folderId);

	long countByFolderId(Long folderId);

	@Query("""
		select n from Note n
		where n.userId = :userId
		  and n.calendarDate between :from and :to
		  and n.ownerType = org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteOwnerType.PERSONAL
		  and not exists (select f.id from NoteFolder f where f.id = n.folderId and f.projectId is not null)
		order by n.calendarDate asc, n.updatedAt desc, n.id desc
		""")
	List<Note> findCalendarNotes(@Param("userId") Long userId, @Param("from") LocalDate from,
		@Param("to") LocalDate to);
	@Query("""
		select n from Note n
		where n.id in (
		  select s.noteId from NoteShare s
		  where s.shareType = org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteShareType.PROJECT
		    and s.targetId = :projectId
		)
		order by n.updatedAt desc
		""")
	List<Note> findProjectNotes(@Param("projectId") Long projectId);

	/** 노트 목록(커서, id 내림차순). folderId가 null이면 전체, 아니면 그 폴더만. 호출자가 size + 1개를 요청한다. */
	@Query("""
		select n from Note n
		where n.userId = :userId
		  and n.ownerType = org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteOwnerType.PERSONAL
		  and not exists (select f.id from NoteFolder f where f.id = n.folderId and f.projectId is not null)
		  and (:folderId is null or n.folderId = :folderId)
		  and (:cursorId is null or n.id < :cursorId)
		order by n.id desc
		""")
	List<Note> findPage(
		@Param("userId") Long userId,
		@Param("folderId") Long folderId,
		@Param("cursorId") Long cursorId,
		Pageable pageable
	);

	@Query("""
		select distinct n from Note n join n.tags tag
		where n.userId = :userId and n.ownerType = org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteOwnerType.PERSONAL
		  and not exists (select f.id from NoteFolder f where f.id = n.folderId and f.projectId is not null)
		  and tag = :tag and (:cursorId is null or n.id < :cursorId)
		order by n.id desc
		""")
	List<Note> findPageByTag(@Param("userId") Long userId, @Param("tag") NoteTag tag,
		@Param("cursorId") Long cursorId, Pageable pageable);

	/** 질문자가 소유한 개인 노트(프로젝트 폴더 제외)를 제목·본문 부분 일치로 찾는다. pattern은 escape 된 LIKE다. */
	@Query("""
		select n from Note n
		where n.userId = :userId
		  and n.ownerType = org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteOwnerType.PERSONAL
		  and not exists (select f.id from NoteFolder f where f.id = n.folderId and f.projectId is not null)
		  and (
		    lower(n.title) like lower(:pattern) escape '\\'
		    or lower(coalesce(n.content, '')) like lower(:pattern) escape '\\'
		  )
		order by n.id desc
		""")
	List<Note> searchOwnedPersonal(
		@Param("userId") Long userId,
		@Param("pattern") String pattern,
		Pageable pageable
	);
}
