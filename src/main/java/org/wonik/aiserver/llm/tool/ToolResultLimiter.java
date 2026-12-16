package org.wonik.aiserver.llm.tool;

/**
 * 도구 결과가 프롬프트 예산을 넘지 않게 자른다.
 * 잘린 뒤에는 모델이 잘림을 알 수 있는 표시만 붙이고 원문 뒷부분은 보내지 않는다.
 */
public final class ToolResultLimiter {

	public static final int DEFAULT_MAX_CHARS = 4000;

	private static final String MARK = "…[truncated]";

	private final int maxChars;

	public ToolResultLimiter(final int maxChars) {
		if (maxChars < MARK.length() + 1) {
			throw new IllegalArgumentException("maxChars가 너무 작다");
		}
		this.maxChars = maxChars;
	}

	public String limit(final String result) {
		if (result == null) {
			return "";
		}
		if (result.length() <= maxChars) {
			return result;
		}
		return result.substring(0, maxChars - MARK.length()) + MARK;
	}
}
