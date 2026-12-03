package org.wonik.coreviaai_be.domain.project.dto.request;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.Set;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;

/**
 * 멤버 역할(액터 집합) 변경(FR-PRJ-04). 지정한 액터 중에서 고른다. PM을 넣으면 PM 추가, 빼면 PM 해제다(서비스에서 판정).
 */
public record ChangeMemberRoleRequest(
	@NotEmpty(message = "변경할 역할을 선택해 주세요")
	Set<@NotNull(message = "역할 값을 확인해 주세요") ProjectActor> actors
) {
}
