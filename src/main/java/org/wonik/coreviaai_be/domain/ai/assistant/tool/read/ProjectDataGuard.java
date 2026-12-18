package org.wonik.coreviaai_be.domain.ai.assistant.tool.read;

import org.springframework.stereotype.Component;
import org.wonik.coreviaai_be.domain.project.policy.ProjectAccessPolicy;
import org.wonik.global.common.type.SystemRole;

/**
 * 챗봇 도구가 프로젝트 데이터를 읽어도 되는 사용자인지 확인한다(SCRUM-204).
 * <p>
 * 화면 API는 보안 설정에서 /api/projects/**를 USER·EXECUTIVE에게만 열어 시스템 관리자를 막는다(요구사항 명세서 3.1).
 * 프로젝트 서비스의 접근 판정({@link ProjectAccessPolicy})은 그 차단을 전제로 시스템 관리자를 따로 거르지 않는다.
 * 챗봇은 /api/ai/assistant로 들어와 서비스를 직접 부르므로, 프로젝트 데이터를 읽는 도구는 서비스를 부르기 전에 이 확인을 거친다.
 */
@Component
public class ProjectDataGuard {

	private final ProjectAccessPolicy accessPolicy;

	public ProjectDataGuard(final ProjectAccessPolicy accessPolicy) {
		this.accessPolicy = accessPolicy;
	}

	/**
	 * /api/projects/**와 같은 기준으로, 시스템 역할이 USER·EXECUTIVE일 때만 true다.
	 *
	 * @throws org.wonik.global.common.exception.CustomException 사용자가 없을 때(USER_NOT_FOUND)
	 */
	public boolean canReadProjects(final Long userId) {
		final SystemRole role = accessPolicy.getViewer(userId).getSystemRole();
		return role == SystemRole.USER || role == SystemRole.EXECUTIVE;
	}
}
