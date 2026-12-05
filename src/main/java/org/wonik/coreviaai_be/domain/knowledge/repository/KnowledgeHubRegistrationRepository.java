package org.wonik.coreviaai_be.domain.knowledge.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.wonik.coreviaai_be.domain.knowledge.entity.KnowledgeHubRegistration;
import org.wonik.coreviaai_be.domain.knowledge.entity.type.KnowledgeRegistrationStatus;

public interface KnowledgeHubRegistrationRepository extends JpaRepository<KnowledgeHubRegistration, Long> {

	Optional<KnowledgeHubRegistration> findByNoteId(Long noteId);

	List<KnowledgeHubRegistration> findAllByOrderByIdDesc();

	List<KnowledgeHubRegistration> findAllByStatusOrderByIdDesc(KnowledgeRegistrationStatus status);

	List<KnowledgeHubRegistration> findAllByRequesterUserIdOrderByIdDesc(Long requesterUserId);
}
