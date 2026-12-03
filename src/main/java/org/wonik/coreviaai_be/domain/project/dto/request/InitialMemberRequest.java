package org.wonik.coreviaai_be.domain.project.dto.request;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.Set;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.service.command.InitialMember;

/**
 * 초대하는 멤버 한 명(생성 화면 ④, FR-PRJ-04 멤버 초대 공용). actors는 지정한 액터 중에서 고르며,
 * PM은 초대로 줄 수 없다(서비스에서 검증). 한 사람이 여러 액터를 맡을 수 있다(허용 권한은 합집합).
 */
public record InitialMemberRequest(
	@NotNull(message = "초대할 사용자를 선택해 주세요")
	@Positive(message = "사용자 ID를 확인해 주세요")
	Long userId,

	@NotEmpty(message = "멤버 역할을 선택해 주세요")
	Set<@NotNull(message = "멤버 역할 값을 확인해 주세요") ProjectActor> actors
) {
	public InitialMember toCommand() {
		return new InitialMember(userId, Set.copyOf(actors));
	}
}
