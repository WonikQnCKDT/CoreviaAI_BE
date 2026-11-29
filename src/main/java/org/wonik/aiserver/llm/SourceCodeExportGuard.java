package org.wonik.aiserver.llm;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 외부 모델로 소스 본문을 보내지 않기 위해 코드 블록을 메타데이터로 바꾼다(NFR-09).
 * 펜스가 닫히지 않아 본문을 떼어 낼 수 없으면 전송을 막는다.
 */
public final class SourceCodeExportGuard {

	public record Redaction(String text, boolean blocked) {
	}

	/** 닫힌 펜스만 메타데이터로 바꾼다. 본문 길이에 상한을 둬 역추적을 막는다. */
	private static final Pattern FENCE = Pattern.compile(
		"```([A-Za-z0-9_+-]{0,20}+)?[ \\t]*+\\r?\\n([\\s\\S]{0,20000}?)```"
	);

	/** 한 줄짜리 코드. 한국어 문장에 섞인 class 같은 단어도 빼는 쪽을 택한다. */
	private static final Pattern CODE_LINE = Pattern.compile(
		"(?m)^[^\\n]{0,400}+(?:\\b(?:package|import|public class|class|function|def|#include)\\b|=>)[^\\n]*+$"
	);

	private SourceCodeExportGuard() {
	}

	public static Redaction redact(final String text) {
		if (text == null || text.isEmpty()) {
			return new Redaction(text, false);
		}
		final Matcher fence = FENCE.matcher(text);
		final StringBuffer withoutFence = new StringBuffer();
		boolean sawSource = false;
		while (fence.find()) {
			sawSource = true;
			final String language = fence.group(1) == null || fence.group(1).isBlank() ? "unknown" : fence.group(1);
			final int lines = fence.group(2).split("\\R", -1).length;
			fence.appendReplacement(withoutFence, Matcher.quoteReplacement(
				"[source-omitted language=" + language + " lines=" + lines + "]"
			));
		}
		fence.appendTail(withoutFence);
		if (withoutFence.indexOf("```") >= 0) {
			return new Redaction(withoutFence.toString(), true);
		}

		final Matcher codeLine = CODE_LINE.matcher(withoutFence);
		final StringBuffer redacted = new StringBuffer();
		while (codeLine.find()) {
			sawSource = true;
			codeLine.appendReplacement(redacted, Matcher.quoteReplacement("[source-line-omitted]"));
		}
		codeLine.appendTail(redacted);
		if (!sawSource) {
			return new Redaction(text, false);
		}
		return new Redaction(redacted.toString(), false);
	}
}
