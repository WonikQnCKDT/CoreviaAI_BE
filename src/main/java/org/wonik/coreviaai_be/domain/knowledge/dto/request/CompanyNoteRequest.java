package org.wonik.coreviaai_be.domain.knowledge.dto.request;

import jakarta.validation.constraints.Size;

/** 회사 노트 작성·수정 요청. 생성 시 제목은 서비스가 필수로 검사하며, 수정 시 null은 그대로 둔다. */
public record CompanyNoteRequest(@Size(max = 200) String title, @Size(max = 50000) String content) {
}
