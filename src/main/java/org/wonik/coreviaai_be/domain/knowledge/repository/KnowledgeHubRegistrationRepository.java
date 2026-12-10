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
	 * 공개 중인 항목의 승인 버전(id 내림차순). keyword는 소문자 LIKE 패턴이며 null이면 전체.
	 * 호출자가 size + 1개를 요청한다.
	 */
	@Query("""
		select new org.wonik.coreviaai_be.domain.knowledge.service.result.KnowledgeHubEntryView(
			r.id, r.noteId, v.id, v.versionNo, v.title, v.content)
		from KnowledgeHubRegistration r, org.wonik.coreviaai_be.domain.note.entity.NoteVersion v
		where r.status = org.wonik.coreviaai_be.domain.knowledge.entity.type.KnowledgeRegistrationStatus.APPROVED
		  and v.id = r.approvedVersionId
		  and (:cursorId is null or r.id < :cursorId)
		  and (:keyword is null or lower(v.title) like :keyword or lower(v.content) like :keyword)
		order by r.id desc
		""")
	List<KnowledgeHubEntryView> findPublishedEntries(
		@Param("cursorId") Long cursorId,
		@Param("keyword") String keyword,
		Pageable pageable
	);
}
