package org.wonik.coreviaai_be.domain.management.report.service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.stereotype.Component;
import org.wonik.aiserver.llm.AiFeature;
import org.wonik.aiserver.llm.AiLlmProperties;
import org.wonik.aiserver.llm.AiPrompt;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 집계된 수치로 주간 리포트 문장을 만든다(FR-RPT-01). 30초를 넘기거나 호출에 실패하면 초안 없이 끝낸다.
 * 업무일지가 들어가므로 사내 모델만 쓴다.
 */
@Component
public class WeeklyReportNarrator {

	static final Duration BUDGET = Duration.ofSeconds(30);
	private static final int SUMMARY_MAX = 2000;
	private static final int REQUEST_MAX = 200;
	private static final int REQUESTS_MAX = 5;

	private final ChatModel chatModel;
	private final AiLlmProperties properties;
	private final JsonMapper jsonMapper;

	public WeeklyReportNarrator(final ChatModel chatModel, final AiLlmProperties properties, final JsonMapper jsonMapper) {
		this.chatModel = chatModel;
		this.properties = properties;
		this.jsonMapper = jsonMapper;
	}

	public Optional<Narrative> narrate(final String facts) {
		if (!properties.isConfigured() || facts == null || facts.isBlank()) {
			return Optional.empty();
		}
		final ExecutorService executor = Executors.newSingleThreadExecutor(task -> {
			final Thread thread = new Thread(task, "weekly-report-draft");
			thread.setDaemon(true);
			return thread;
		});
		try {
			final Future<String> call = executor.submit(() -> AiPrompt.text(chatModel.call(AiPrompt.of(
				AiFeature.WEEKLY_REPORT,
				"너는 프로젝트 주간 리포트 작성자다. 입력된 수치와 이름만 사용하고, 없는 사실은 만들지 마라. "
					+ "JSON만 반환한다. 키는 summary(문자열), requests(문자열 배열)이다.",
				facts))));
			final String raw = call.get(BUDGET.toSeconds(), TimeUnit.SECONDS);
			return parse(raw);
		} catch (final TimeoutException ex) {
			return Optional.empty();
		} catch (final Exception ex) {
			return Optional.empty();
		} finally {
			executor.shutdownNow();
		}
	}

	private Optional<Narrative> parse(final String raw) {
		if (raw == null || raw.isBlank()) {
			return Optional.empty();
		}
		final String json = unwrap(raw);
		try {
			final JsonNode node = jsonMapper.readTree(json);
			final String summary = clip(text(node.get("summary")), SUMMARY_MAX);
			if (summary.isBlank()) {
				return Optional.empty();
			}
			final List<String> requests = new ArrayList<>();
			final JsonNode items = node.get("requests");
			if (items != null && items.isArray()) {
				for (final JsonNode item : items) {
					final String request = clip(text(item), REQUEST_MAX);
					if (!request.isBlank() && requests.size() < REQUESTS_MAX) {
						requests.add(request);
					}
				}
			}
			return Optional.of(new Narrative(summary, List.copyOf(requests)));
		} catch (final RuntimeException ex) {
			return Optional.empty();
		}
	}

	private static String unwrap(final String raw) {
		final String trimmed = raw.trim();
		final int start = trimmed.indexOf('{');
		final int end = trimmed.lastIndexOf('}');
		if (start >= 0 && end > start) {
			return trimmed.substring(start, end + 1);
		}
		return trimmed;
	}

	private static String text(final JsonNode node) {
		if (node == null || node.isNull()) {
			return "";
		}
		return node.asString("").replace('<', ' ').replace('>', ' ').strip();
	}

	private static String clip(final String value, final int max) {
		if (value.length() <= max) {
			return value;
		}
		return value.substring(0, max);
	}

	public record Narrative(String summary, List<String> requests) {
	}
}
