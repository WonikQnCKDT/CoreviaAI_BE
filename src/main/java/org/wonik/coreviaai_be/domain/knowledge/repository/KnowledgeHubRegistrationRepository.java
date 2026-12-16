package org.wonik.coreviaai_be.domain.knowledge.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.knowledge.entity.KnowledgeHubRegistration;
import org.wonik.coreviaai_be.domain.knowledge.entity.type.KnowledgeRegistrationStatus;
import org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeHubEntryView;

public interface KnowledgeHubRegistrationRepository extends JpaRepository<KnowledgeHubRegistration, Long> {

	Optional<KnowledgeHubRegistration> findByNoteId(Long noteId);

	Optional<KnowledgeHubRegistration> findByNoteIdAndStatus(Long noteId, KnowledgeRegistrationStatus status);

	List<KnowledgeHubRegistration> findAllByOrderByIdDesc();

	List<KnowledgeHubRegistration> findAllByStatusOrderByIdDesc(KnowledgeRegistrationStatus status);

	List<KnowledgeHubRegistration> findAllByRequesterUserIdOrderByIdDesc(Long requesterUserId);

	/**
	 * 공개 중인 항목의 승인 버전을 id 내림차순으로 가져온다. cursorId가 있으면 그보다 작은 항목만 가져온다.
	 * 본문은 암호화돼 있어 DB에서 키워드로 거를 수 없다. 키워드 검색은 pageable을 unpaged로 주고, 서비스가 복호화한 뒤 메모리에서 거른다.
	 */
	@Query("""
		select new org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeHubEntryView(
			r.id, r.noteId, v.id, v.versionNo, v.title, v.content)
		from KnowledgeHubRegistration r, org.wonik.coreviaai_be.domain.feature.note.entity.NoteVersion v
		where r.status = org.wonik.coreviaai_be.domain.knowledge.entity.type.KnowledgeRegistrationStatus.APPROVED
		  and v.id = r.approvedVersionId
		  and (:cursorId is null or r.id < :cursorId)
		order by r.id desc
		""")
	List<KnowledgeHubEntryView> findPublishedEntries(@Param("cursorId") Long cursorId, Pageable pageable);
}
