package org.wonik.coreviaai_be.domain.feature.note.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.coreviaai_be.domain.feature.note.entity.NoteLink;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteLinkTargetType;

public interface NoteLinkRepository extends JpaRepository<NoteLink, Long> {

	List<NoteLink> findAllByNoteIdOrderByIdAsc(Long noteId);

	Optional<NoteLink> findByIdAndNoteId(Long id, Long noteId);

	boolean existsByNoteIdAndTargetTypeAndTargetId(Long noteId, NoteLinkTargetType targetType, Long targetId);
}
