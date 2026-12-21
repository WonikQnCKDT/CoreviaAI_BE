package org.wonik.coreviaai_be.domain.feature.wbs.dto.request;

import java.util.List;

import org.wonik.coreviaai_be.domain.feature.wbs.service.command.GenerateWbsDraftCommand;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * AI WBS 초안 생성 요청(FR-PRJ-07). 프로젝트 목적과 요구사항 문서 텍스트 중 하나 이상이 필요하다.
 * 길이 상한은 AI 입력 크기를 제한하기 위한 값이다(02. AI 생성 API 미결 사항 6: 입력 크기, 팀 확정 전 초안).
 * 근거 자료는 노트(noteIds), 지식 허브 승인 문서(knowledgeIds), 전사 공용 문서(companyNoteIds)를 합쳐 최대 5개까지 첨부한다.
 */
public record GenerateWbsDraftRequest(
	@Size(max = 2000, message = "프로젝트 목적은 2000자 이하로 입력해 주세요")
	String projectPurpose,

	@Size(max = 20000, message = "요구사항은 20000자 이하로 입력해 주세요")
	String requirementsText,

	@Size(max = 20, message = "제약조건은 최대 20개까지 입력할 수 있습니다")
	List<@NotBlank(message = "제약조건을 입력해 주세요") @Size(max = 200, message = "제약조건은 200자 이하로 입력해 주세요") String> constraints,

	@Size(max = 1000, message = "추가 지시는 1000자 이하로 입력해 주세요")
	String userInstruction,

	@Size(max = 5, message = "노트는 최대 5개까지 첨부할 수 있습니다")
	List<@NotNull(message = "노트 ID를 입력해 주세요") @Positive(message = "노트 ID가 올바르지 않습니다") Long> noteIds,

	@Size(max = 5, message = "지식 허브 문서는 최대 5개까지 첨부할 수 있습니다")
	List<@NotNull(message = "지식 허브 문서 ID를 입력해 주세요") @Positive(message = "지식 허브 문서 ID가 올바르지 않습니다") Long> knowledgeIds,

	@Size(max = 5, message = "전사 공용 문서는 최대 5개까지 첨부할 수 있습니다")
	List<@NotNull(message = "전사 공용 문서 ID를 입력해 주세요") @Positive(message = "전사 공용 문서 ID가 올바르지 않습니다") Long> companyNoteIds
) {

	/** 노트·지식 허브 문서·전사 공용 문서를 합친 첨부 상한. 같은 ID를 두 번 보내도 한 번으로 센다. */
	public static final int MAX_ATTACHMENTS = 5;

	@AssertTrue(message = "프로젝트 목적이나 요구사항 중 하나 이상 입력해 주세요")
	public boolean isPurposeOrRequirementsPresent() {
		return hasText(projectPurpose) || hasText(requirementsText);
	}

	@AssertTrue(message = "노트와 지식 허브·전사 공용 문서는 합쳐서 최대 5개까지 첨부할 수 있습니다")
	public boolean isAttachmentCountWithinLimit() {
		return distinctCount(noteIds) + distinctCount(knowledgeIds) + distinctCount(companyNoteIds) <= MAX_ATTACHMENTS;
	}

	public GenerateWbsDraftCommand toCommand() {
		return new GenerateWbsDraftCommand(
			trimToNull(projectPurpose),
			trimToNull(requirementsText),
			constraints == null ? List.of() : constraints.stream().map(String::strip).toList(),
			trimToNull(userInstruction),
			noteIds == null ? List.of() : noteIds.stream().distinct().toList(),
			knowledgeIds == null ? List.of() : knowledgeIds.stream().distinct().toList(),
			companyNoteIds == null ? List.of() : companyNoteIds.stream().distinct().toList()
		);
	}

	private static long distinctCount(final List<Long> ids) {
		return ids == null ? 0 : ids.stream().distinct().count();
	}

	private static boolean hasText(final String value) {
		return value != null && !value.isBlank();
	}

	private static String trimToNull(final String value) {
		return hasText(value) ? value.strip() : null;
	}
}
