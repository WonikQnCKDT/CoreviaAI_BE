package org.wonik.coreviaai_be.domain.ai.assistant.collector;

import java.util.ArrayList;
import java.util.List;

import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentNavigation;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentPendingAction;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSource;

/** 한 번의 Agent 요청에서 도구가 모은 출처, 저장 제안, 화면 이동 안내. 모델 인자로 사용자 ID를 바꾸지 못한다. */
public final class ToolCallCollector {

	private final List<AgentSource> sources = new ArrayList<>();
	private AgentPendingAction pendingAction;
	private AgentNavigation navigation;
	private boolean searched;
	private boolean notConnected;

	public void addSource(final AgentSource source) {
		if (source != null) {
			sources.add(source);
		}
	}

	public void markSearched() {
		searched = true;
	}

	public void markNotConnected() {
		notConnected = true;
	}

	/** 저장 제안은 한 건만 유지한다. 두 번째 제안은 무시하고 false를 돌려준다. */
	public boolean propose(final AgentPendingAction action) {
		if (action == null || pendingAction != null) {
			return false;
		}
		pendingAction = action;
		return true;
	}

	/** 이동 안내는 한 건만 유지한다. 두 번째 안내는 무시하고 false를 돌려준다. */
	public boolean navigate(final AgentNavigation target) {
		if (target == null || navigation != null) {
			return false;
		}
		navigation = target;
		return true;
	}

	public List<AgentSource> sources() {
		return List.copyOf(sources);
	}

	public AgentPendingAction pendingAction() {
		return pendingAction;
	}

	public AgentNavigation navigation() {
		return navigation;
	}

	public boolean searched() {
		return searched;
	}

	public boolean notConnected() {
		return notConnected;
	}
}
