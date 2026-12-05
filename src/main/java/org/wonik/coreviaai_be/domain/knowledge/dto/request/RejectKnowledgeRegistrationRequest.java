package org.wonik.coreviaai_be.domain.knowledge.dto.request;

import jakarta.validation.constraints.Size;

public record RejectKnowledgeRegistrationRequest(@Size(max = 500) String reason) {
}
