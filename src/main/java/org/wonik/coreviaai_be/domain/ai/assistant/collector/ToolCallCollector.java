package org.wonik.coreviaai_be.domain.ai.assistant.collector;

import java.util.ArrayList;
import java.util.List;

import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentPendingAction;
import org.wonik.coreviaai_be.domain.ai.aiagent.service.result.AgentSource;

/** 한 번의 Agent 요청에서 도구가 모은 출처와 저장 제안. 모델 인자로 사용자 ID를 바꾸지 못한다. */
public final class ToolCallCollector {

	private final List<AgentSource> sources = new ArrayList<>();
	private AgentPendingAction pendingAction;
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

	public List<AgentSource> sources() {
		return List.copyOf(sources);
	}

	public AgentPendingAction pendingAction() {
		return pendingAction;
	}

	public boolean searched() {
		return searched;
	}

	public boolean notConnected() {
		return notConnected;
	}
}
