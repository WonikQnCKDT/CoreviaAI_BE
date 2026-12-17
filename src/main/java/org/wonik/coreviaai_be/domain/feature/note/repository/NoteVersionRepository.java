package org.wonik.coreviaai_be.domain.feature.note.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.coreviaai_be.domain.feature.note.entity.NoteVersion;

public interface NoteVersionRepository extends JpaRepository<NoteVersion, Long> {

	Optional<NoteVersion> findTopByNoteIdOrderByVersionNoDesc(Long noteId);

	List<NoteVersion> findAllByNoteIdOrderByVersionNoDesc(Long noteId);

	void deleteAllByNoteId(Long noteId);
}
