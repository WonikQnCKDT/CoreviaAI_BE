package org.wonik.coreviaai_be.domain.knowledge.entity.type;

/** 지식 허브 등록 상태. APPROVED만 공개된다. REVOKED는 공개를 거둔 상태다. */
public enum KnowledgeRegistrationStatus {
	PENDING,
	APPROVED,
	REJECTED,
	REVOKED
}
