package org.wonik.coreviaai_be.domain.project.policy;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.wonik.coreviaai_be.domain.project.entity.ProjectMember;
import org.wonik.coreviaai_be.domain.project.entity.type.ProjectActor;
import org.wonik.coreviaai_be.domain.project.service.command.InitialMember;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

/**
 * 멤버·역할 규칙(FR-PRJ-04 인수 기준, 요구사항 명세서 3.2 공통 규칙). 서비스가 DB에서 읽은 값만 넘겨받아 판정하고,
 * 사용자 상태처럼 다른 테이블을 봐야 하는 검증은 서비스가 한다(ProjectCreationPolicy와 같은 나눔).
 * <ul>
 *   <li>PM은 프로젝트당 1명 이상(복수 가능). PM은 기존 멤버의 역할을 PM으로 바꿔 추가하고, 다른 지정 액터로 바꿔 해제한다.
 *       마지막 PM은 해제·제외할 수 없다.</li>
 *   <li>초대로는 PM을 줄 수 없다. 초대 후 역할 변경으로 PM을 추가한다.</li>
 *   <li>멤버 역할은 프로젝트에 지정한 액터 중에서만 고른다(PM은 필수 액터라 항상 지정돼 있다).</li>
 *   <li>게이트 승인자는 PM이 될 수 없고 멤버에서 빠질 수 없다. 승인자 변경(FR-PRJ-05)을 먼저 해야 한다.</li>
 * </ul>
 */
@Component
public class ProjectMemberPolicy {

	/** 프로젝트에 남아 있어야 하는 최소 PM 수. */
	public static final long MIN_PM_COUNT = 1L;

	/**
	 * 초대(생성 시 ⑤ 포함)로 줄 수 있는 역할인지. PM은 생성자 자동 지정이나 역할 변경으로만 정해진다.
	 * ProjectCreationPolicy도 같은 규칙을 쓰므로 정적 메서드로 둔다.
	 */
	public static void requireInvitableRole(final Set<ProjectActor> assignedActors, final ProjectActor role) {
		if (role == ProjectActor.PM) {
			throw new CustomException(ErrorCode.PM_ROLE_NOT_INVITABLE);
		}
		if (!assignedActors.contains(role)) {
			throw new CustomException(ErrorCode.MEMBER_ACTOR_NOT_ASSIGNED);
		}
	}

	/**
	 * @param existingMemberUserIds 초대 대상 중 이미 멤버인 사용자
	 */
	public void validateInvite(
		final Set<ProjectActor> assignedActors,
		final List<InitialMember> members,
		final Collection<Long> existingMemberUserIds
	) {
		final Set<Long> userIds = new HashSet<>();
		for (final InitialMember member : members) {
			ProjectMemberActors.requireNonEmpty(member.actors());
			member.actors().forEach(role -> requireInvitableRole(assignedActors, role));
			if (!userIds.add(member.userId())) {
				throw new CustomException(ErrorCode.DUPLICATE_PROJECT_MEMBER);
			}
		}
		if (!existingMemberUserIds.isEmpty()) {
			throw new CustomException(ErrorCode.ALREADY_PROJECT_MEMBER);
		}
	}

	/**
	 * 역할(액터 집합) 변경. PM 추가(PM이 새로 들어옴)와 PM 해제(PM이 빠짐)도 여기서 판정한다.
	 *
	 * @param currentActors 지금 맡은 액터 집합
	 * @param newActors     바꿀 액터 집합(비어 있으면 안 된다, 지정 액터 안에서만 고른다)
	 * @param pmCount       현재 프로젝트의 PM 수
	 * @param targetActive     대상 사용자가 활성인지(PM 추가 시에만 본다)
	 * @param gateApproverActor 프로젝트의 게이트 승인 액터(없으면 null). PM은 이 액터를 가질 수 없다.
	 * @param otherApproverHolderExists 승인 액터를 가진 다른 멤버가 있는지(승인 액터를 내려놓을 때만 본다)
	 */
	public void validateRoleChange(
		final Set<ProjectActor> assignedActors,
		final Set<ProjectActor> currentActors,
		final Set<ProjectActor> newActors,
		final long pmCount,
		final boolean targetActive,
		final ProjectActor gateApproverActor,
		final boolean otherApproverHolderExists
	) {
		ProjectMemberActors.requireNonEmpty(newActors);
		if (!assignedActors.containsAll(newActors)) {
			throw new CustomException(ErrorCode.MEMBER_ACTOR_NOT_ASSIGNED);
		}
		final boolean wasPm = currentActors.contains(ProjectActor.PM);
		final boolean becomesPm = newActors.contains(ProjectActor.PM);
		if (wasPm && !becomesPm) {
			requireAnotherPm(pmCount);
		}
		if (!wasPm && becomesPm && !targetActive) {
			throw new CustomException(ErrorCode.INVALID_PM_TARGET);
		}
		if (gateApproverActor != null) {
			final boolean keepsApprover = newActors.contains(gateApproverActor);
			if (becomesPm && keepsApprover) {
				// PM이 새로 들어오는 쪽이 승인 액터를 이미 가졌는지, PM 보유자에게 승인 액터가 더해지는지로 오류를 나눈다.
				throw new CustomException(wasPm
					? ErrorCode.GATE_APPROVER_CANNOT_BE_PM
					: ErrorCode.PM_TARGET_IS_GATE_APPROVER);
			}
			if (currentActors.contains(gateApproverActor) && !keepsApprover && !otherApproverHolderExists) {
				throw new CustomException(ErrorCode.GATE_APPROVER_NOT_REMOVABLE);
			}
		}
	}

	/**
	 * PM은 다른 PM이 남아 있을 때만 제외할 수 있다. 승인 액터의 마지막 보유자는 제외할 수 없다.
	 *
	 * @param lastApproverHolder 제외 대상이 승인 액터를 가진 유일한 멤버인지
	 */
	public void validateRemoval(final ProjectMember member, final boolean lastApproverHolder, final long pmCount) {
		if (member.getActor() == ProjectActor.PM) {
			requireAnotherPm(pmCount);
		}
		if (lastApproverHolder) {
			throw new CustomException(ErrorCode.GATE_APPROVER_NOT_REMOVABLE);
		}
	}

	private void requireAnotherPm(final long pmCount) {
		if (pmCount <= MIN_PM_COUNT) {
			throw new CustomException(ErrorCode.LAST_PM_REQUIRED);
		}
	}
}
