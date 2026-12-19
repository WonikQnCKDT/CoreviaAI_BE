package org.wonik.coreviaai_be.domain.ai.aiagent.service.result;

/**
 * 챗봇이 화면에 알려 주는 이동 안내(SCRUM-204). Agent는 어디로 가면 되는지만 알려 주고 화면 이동은 하지 않는다.
 * <p>
 * 화면(FE)은 응답에 이 값이 있을 때만 해당 화면으로 이동한다. 없으면 이전과 같이 답변만 보여 준다.
 * 이동 대상의 열람 권한은 도구가 안내하기 전에 확인하고, 화면에서도 기존 API가 다시 확인한다.
 *
 * @param target    이동할 화면 종류
 * @param projectId 이동할 화면의 프로젝트. 0보다 커야 한다
 */
public record AgentNavigation(
	Target target,
	Long projectId
) {

	/** 이동할 화면 종류 */
	public enum Target {
		/** 프로젝트의 리스크 보고서 탭 */
		RISK_REPORT
	}

	public AgentNavigation {
		if (target == null) {
			throw new IllegalArgumentException("target은 비어 있을 수 없다");
		}
		if (projectId == null || projectId <= 0) {
			throw new IllegalArgumentException("projectId는 0보다 커야 한다");
		}
	}

	/** 프로젝트의 리스크 보고서 탭으로 이동하는 안내를 만든다 */
	public static AgentNavigation riskReport(final Long projectId) {
		return new AgentNavigation(Target.RISK_REPORT, projectId);
	}
}
