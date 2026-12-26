package org.wonik.coreviaai_be.domain.ai.assistant.policy;

/**
 * 답변 글자 조각에서 마크다운 강조 기호({@code **})를 뺀다. 챗봇 화면은 답을 일반 글자로 보여 주는데,
 * 모델이 지시와 달리 강조 기호를 섞어 보내는 일이 있기 때문이다.
 * <p>
 * 기호가 두 조각에 나뉘어 올 수 있어 끝에 온 별표 하나는 다음 조각까지 들고 있는다. 그래서 답변 하나마다 새로 만든다.
 * 곱셈({@code 2 * 3})처럼 하나만 쓴 별표는 그대로 둔다.
 */
public final class EmphasisMarkFilter {

	private static final String STAR = "*";
	private static final String EMPHASIS = "**";

	private boolean heldStar;

	/** 강조 기호를 뺀 글자를 돌려준다. 보낼 글자가 없으면 빈 글자다. */
	public String accept(final String text) {
		if (text == null || text.isEmpty()) {
			return "";
		}
		final String joined = (heldStar ? STAR + text : text).replace(EMPHASIS, "");
		heldStar = joined.endsWith(STAR);
		return heldStar ? joined.substring(0, joined.length() - 1) : joined;
	}

	/** 답변이 끝났을 때 들고 있던 별표를 돌려준다. */
	public String finish() {
		final String rest = heldStar ? STAR : "";
		heldStar = false;
		return rest;
	}
}