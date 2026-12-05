package org.wonik.coreviaai_be.domain.knowledge.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CreateKnowledgeRegistrationRequest(@NotNull @Positive Long noteId) {
}
