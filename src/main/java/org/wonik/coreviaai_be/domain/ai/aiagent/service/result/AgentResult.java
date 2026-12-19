package org.wonik.coreviaai_be.domain.ai.aiagent.service.result;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AI Agent가 챗봇(SCRUM-203)에 돌려주는 최종 결과 한 건(SCRUM-204). 진행 상태와 달리 요청마다 한 번만 돌려준다.
 * <p>
 * 다음 규칙은 만들 때 항상 지킨다.
 * <ul>
 *   <li>저장 제안(pendingAction)은 NEEDS_CONFIRMATION일 때만, 그리고 반드시 있다.</li>
 *   <li>NO_EVIDENCE는 출처가 없고 AI가 쓴 글이 아니다(정해진 안내 문구, 기존 KB 질의응답과 같은 방식).</li>
 *   <li>UNSUPPORTED는 출처가 없다.</li>
 *   <li>같은 원본(같은 종류·같은 ID)의 출처는 하나로 합친다(먼저 온 것을 남긴다).</li>
 *   <li>화면 이동 안내(navigation)는 ANSWERED일 때만 있을 수 있다. 없으면 null이다.</li>
 * </ul>
 *
 * @param outcome       처리 결과 종류
 * @param answer        사용자에게 보여 줄 답변 또는 안내문
 * @param aiGenerated   AI가 쓴 글인지. true면 화면에 'AI 초안'을 표시한다(NFR-10)
 * @param sources       답변의 출처. 없으면 빈 목록
 * @param pendingAction 사용자 확인이 필요한 저장 제안. NEEDS_CONFIRMATION일 때만 있다
 * @param intent        Agent가 판단한 의도(로그·화면 참고용)
 * @param navigation    화면이 이동할 곳 안내. ANSWERED일 때만 있을 수 있고 없으면 null
 */
public record AgentResult(
	AgentOutcome outcome,
	String answer,
	boolean aiGenerated,
	List<AgentSource> sources,
	AgentPendingAction pendingAction,
	AgentIntent intent,
	AgentNavigation navigation
) {

	/** 근거가 없을 때 보여 주는 정해진 문구. 기존 KB 질의응답과 같다 */
	public static final String NO_EVIDENCE_MESSAGE = "관련 문서 없음";

	/** 이동 안내 없이 만든다. 기존 생성 방식을 그대로 쓸 수 있게 둔다 */
	public AgentResult(final AgentOutcome outcome, final String answer, final boolean aiGenerated,
		final List<AgentSource> sources, final AgentPendingAction pendingAction, final AgentIntent intent) {
		this(outcome, answer, aiGenerated, sources, pendingAction, intent, null);
	}

	public AgentResult {
		if (outcome == null) {
			throw new IllegalArgumentException("outcome은 비어 있을 수 없다");
		}
		if (intent == null) {
			throw new IllegalArgumentException("intent는 비어 있을 수 없다");
		}
		if (answer == null || answer.isBlank()) {
			throw new IllegalArgumentException("answer는 비어 있을 수 없다");
		}
		sources = distinct(sources);
		if ((outcome == AgentOutcome.NEEDS_CONFIRMATION) != (pendingAction != null)) {
			throw new IllegalArgumentException("저장 제안은 NEEDS_CONFIRMATION일 때만, 그리고 반드시 있어야 한다");
		}
		if (outcome == AgentOutcome.NO_EVIDENCE && (aiGenerated || !sources.isEmpty())) {
			throw new IllegalArgumentException("NO_EVIDENCE는 출처가 없고 AI가 쓴 글이 아니어야 한다");
		}
		if (outcome == AgentOutcome.UNSUPPORTED && !sources.isEmpty()) {
			throw new IllegalArgumentException("UNSUPPORTED는 출처가 없어야 한다");
		}
		if (navigation != null && outcome != AgentOutcome.ANSWERED) {
			throw new IllegalArgumentException("이동 안내는 ANSWERED일 때만 있을 수 있다");
		}
	}

	/** 답변한 경우 */
	public static AgentResult answered(final AgentIntent intent, final String answer, final boolean aiGenerated,
		final List<AgentSource> sources) {
		return new AgentResult(AgentOutcome.ANSWERED, answer, aiGenerated, sources, null, intent);
	}

	/** 답변하면서 화면 이동을 안내하는 경우. 이동 안내가 null이면 일반 답변과 같다 */
	public static AgentResult answered(final AgentIntent intent, final String answer, final boolean aiGenerated,
		final List<AgentSource> sources, final AgentNavigation navigation) {
		return new AgentResult(AgentOutcome.ANSWERED, answer, aiGenerated, sources, null, intent, navigation);
	}

	/** 조회는 정상이었지만 근거가 없는 경우. 정해진 문구만 돌려준다 */
	public static AgentResult noEvidence(final AgentIntent intent) {
		return new AgentResult(AgentOutcome.NO_EVIDENCE, NO_EVIDENCE_MESSAGE, false, List.of(), null, intent);
	}

	/** 사용자 확인이 필요한 저장 제안이 있는 경우 */
	public static AgentResult needsConfirmation(final AgentIntent intent, final String answer,
		final boolean aiGenerated, final List<AgentSource> sources, final AgentPendingAction pendingAction) {
		return new AgentResult(AgentOutcome.NEEDS_CONFIRMATION, answer, aiGenerated, sources, pendingAction, intent);
	}

	/** 처리할 수 없는 요청인 경우. 안내문은 지원 범위를 알려 준다 */
	public static AgentResult unsupported(final String message) {
		return new AgentResult(AgentOutcome.UNSUPPORTED, message, false, List.of(), null, AgentIntent.UNSUPPORTED);
	}

	/** 같은 원본(종류·ID)의 출처를 하나로 합친다. 순서는 처음 나온 순서를 유지한다 */
	private static List<AgentSource> distinct(final List<AgentSource> sources) {
		if (sources == null || sources.isEmpty()) {
			return List.of();
		}
		final Map<String, AgentSource> unique = new LinkedHashMap<>();
		for (final AgentSource source : sources) {
			if (source == null) {
				throw new IllegalArgumentException("sources에 빈 값이 있을 수 없다");
			}
			unique.putIfAbsent(source.type() + ":" + source.sourceId(), source);
		}
		return List.copyOf(unique.values());
	}
}

