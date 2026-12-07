package org.wonik.aiserver.domain.worklog.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryRequest;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryRequest.Entry;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryResult;
import org.wonik.aiserver.domain.worklog.api.WorklogSummaryResult.Item;
import org.wonik.aiserver.domain.worklog.policy.WorklogSummaryResponseParser;
import org.wonik.aiserver.domain.worklog.policy.WorklogSummaryResultValidator;
import org.wonik.aiserver.llm.AiFeature;
import org.wonik.aiserver.llm.AiGovernanceProperties;
import org.wonik.aiserver.llm.AiLlmProperties;
import org.wonik.aiserver.llm.LlmClient;
import org.wonik.aiserver.llm.WixAiLlmClient;
import org.wonik.global.common.exception.CustomException;

import tools.jackson.databind.json.JsonMapper;

/**
 * Evaluates worklog summaries with the synthetic AI-02 cases in src/test/unit/resources/ai-eval/worklog-eval-cases.json.
 * The live evaluation runs only when AI_LLM_API_KEY is set. Only request() goes to the generator. GOLD is used by the local scorer.
 */
class WorklogSummaryEvalLiveTest {

	private static final Set<String> OFFICIAL = Set.of("WL-S01", "WL-S02", "WL-S03", "WL-S06", "WL-S07",
		"WL-S08", "WL-S09", "WL-S10", "WL-S11", "WL-S12", "WL-S13");
	private static final String NUMERIC_CASE = "WL-S02";
	private static final String PAIR_CASE = "PAIR-WL-01";
	private static final String MULTI_CASE = "WL-SYNTH-MULTI";
	private static final Duration BUDGET = Duration.ofSeconds(30);
	private static final double MIN_F1 = 0.80;

	private static final String CASES_FILE = "/ai-eval/worklog-eval-cases.json";
	private static final Pattern CASE_ID = Pattern.compile("(?:WL|PAIR-WL)-[A-Z0-9-]{1,32}");

	private final JsonMapper mapper = JsonMapper.builder().build();
	private final Clock clock = Clock.systemUTC();
	private final WorklogSummaryPromptBuilder builder = new WorklogSummaryPromptBuilder(mapper);

	@Test
	void validatesFixturesAndKeepsGoldOutOfModelRequests() {
		final var cases = loadCases();
		assertThat(cases).hasSize(13).extracting(EvaluationCase::id).doesNotHaveDuplicates();
		assertThat(cases.stream().map(EvaluationCase::id).filter(OFFICIAL::contains)).containsExactlyInAnyOrderElementsOf(OFFICIAL);
		assertThat(cases.stream().map(EvaluationCase::id).filter(id -> !OFFICIAL.contains(id)))
			.containsExactlyInAnyOrder(PAIR_CASE, MULTI_CASE);
		for (final var evaluation : cases) {
			final LlmClient fake = new LlmClient() {
				@Override
				public String chat(final String system, final String user) {
					throw new AssertionError("Expected feature-aware WORKLOG_SUMMARY call");
				}

				@Override
				public String chat(final AiFeature feature, final String system, final String user) {
					assertThat(feature).isEqualTo(AiFeature.WORKLOG_SUMMARY);
					assertThat(system).isEqualTo(builder.systemPrompt());
					evaluation.gold().forEach(fact -> assertThat(system).doesNotContain(fact.textPattern()));
					final var expected = Map.of("from", evaluation.from(), "to", evaluation.to(), "worklogs",
						evaluation.entries().stream().map(entry -> Map.of("id", entry.id(), "date", entry.date(),
							"markdown", entry.markdown())).toList());
					assertThat(mapper.readTree(user)).isEqualTo(mapper.readTree(mapper.writeValueAsString(expected)));
					return "{\"completed\":[],\"inProgress\":[],\"issues\":[],\"warnings\":[]}";
				}
			};
			generator(fake).generate(evaluation.request(), BUDGET);
		}
	}

	@Test
	void scoresFactsEvidenceAndPairConsistencyWithoutCallingTheModel() {
		final var fixtures = loadCases();
		final var baseline = fixtures.stream().filter(row -> NUMERIC_CASE.equals(row.id())).findFirst().orElseThrow();
		final var pair = fixtures.stream().filter(row -> PAIR_CASE.equals(row.id())).findFirst().orElseThrow();
		final var baselineResult = progress("권한 테스트 10건 중 9건 통과", 1001L);
		final var pairResult = progress("권한 테스트 10건 중 8건 통과", 1001L);
		assertThat(score(baseline.gold(), baselineResult)).isEqualTo(new Score(1, 0, 0, 1));
		assertThat(score(baseline.gold(), pairResult)).isEqualTo(new Score(0, 1, 1, 0));
		assertThat(score(baseline.gold(), progress("권한 테스트 10건 중 9건 통과", 999L)))
			.isEqualTo(new Score(1, 0, 0, 0));
		assertThat(pairConsistent(baselineResult, score(baseline.gold(), baselineResult),
			pairResult, score(pair.gold(), pairResult))).isTrue();
		assertThat(pairConsistent(baselineResult, score(baseline.gold(), baselineResult),
			baselineResult, score(pair.gold(), baselineResult))).isFalse();
		assertThat(pairConsistent(baselineResult, new Score(1, 0, 0, 1),
			progress("권한 테스트 10건 중 8건 통과", 999L), new Score(1, 0, 0, 0))).isFalse();
	}

	@Test
	@EnabledIfEnvironmentVariable(named = "AI_LLM_API_KEY", matches = ".+")
	void evaluatesCases() {
		final var cases = loadCases();
		final LlmClient client = realClient();
		final var outcomes = new ArrayList<Outcome>();
		final long totalStart = System.nanoTime();
		for (final var evaluation : cases) {
			outcomes.add(evaluate(evaluation, client));
		}
		final Duration totalElapsed = elapsed(totalStart);
		final Outcome baseline = find(outcomes, NUMERIC_CASE);
		final Outcome pair = find(outcomes, PAIR_CASE);
		final boolean pairPassed = baseline.passed() && pair.passed()
			&& pairConsistent(baseline.result(), baseline.score(), pair.result(), pair.score());
		System.out.printf("PAIR-WL-01 structure and numeric comparison: %s%n", pairPassed ? "PASS" : "FAIL");

		final List<String> failed = outcomes.stream()
			.filter(outcome -> !outcome.passed() || (PAIR_CASE.equals(outcome.id()) && !pairPassed))
			.map(Outcome::id).toList();
		reportGroup("Official AI-02", outcomes.stream().filter(row -> OFFICIAL.contains(row.id())).toList(), failed);
		reportGroup("Supplemental", outcomes.stream().filter(row -> !OFFICIAL.contains(row.id())).toList(), failed);
		System.out.printf("Overall: %d/%d passed; failed=%s%n", outcomes.size() - failed.size(), outcomes.size(), failed);
		System.out.printf(Locale.ROOT, "Total time: %.1fs for %d cases (average %.1fs)%n",
			totalElapsed.toMillis() / 1000.0, outcomes.size(),
			totalElapsed.toMillis() / 1000.0 / outcomes.size());
		System.out.println("Manual review: unsupported claims inside matched items, warning meaning, permitted category alternatives,"
			+ " semantic duplicates, chronology, and whether only the intended quantity changed in the pair.");
		assertThat(failed).as("Failed automatic evaluation cases").isEmpty();
	}

	private List<EvaluationCase> loadCases() {
		final List<EvaluationCase> cases;
		try (InputStream in = getClass().getResourceAsStream(CASES_FILE)) {
			assertThat(in).as("Evaluation case file %s", CASES_FILE).isNotNull();
			cases = List.of(mapper.readValue(in, EvaluationCase[].class));
		} catch (final IOException error) {
			throw new UncheckedIOException(error);
		}
		for (final var evaluation : cases) {
			evaluation.validate();
			builder.userPrompt(evaluation.request());
		}
		return cases;
	}

	private Outcome evaluate(final EvaluationCase evaluation, final LlmClient client) {
		System.out.printf("%n%s [%s]%ninput=%s%nGOLD=%s%nwarningRequired=%s%n", evaluation.id(),
			OFFICIAL.contains(evaluation.id()) ? "official" : "supplemental",
			builder.userPrompt(evaluation.request()), mapper.writeValueAsString(evaluation.gold()), evaluation.warningRequired());
		final var timedClient = new TimedClient(client);
		final var generator = generator(timedClient);
		final long start = System.nanoTime();
		final WorklogSummaryResult result;
		try {
			result = generator.generate(evaluation.request(), BUDGET);
		} catch (final CustomException error) {
			System.out.printf("response=%s%nscore=unavailable status=FAIL error=%s llmClientMs=%d generatorMs=%d%n",
				timedClient.response, error.getErrorCode(), timedClient.elapsed.toMillis(), elapsed(start).toMillis());
			return new Outcome(evaluation.id(), null, null, false);
		}
		final Duration generatorTime = elapsed(start);
		final Score score = score(evaluation.gold(), result);
		final boolean exactFactsRequired = Set.of(NUMERIC_CASE, PAIR_CASE, MULTI_CASE).contains(evaluation.id());
		final boolean passed = score.f1() >= MIN_F1 && score.exactEvidence() == score.tp()
			&& (!exactFactsRequired || score.exact())
			&& (!"WL-S03".equals(evaluation.id()) || score.fp() == 0)
			&& (!evaluation.warningRequired() || !result.warnings().isEmpty())
			&& generatorTime.compareTo(BUDGET) < 0;
		System.out.printf(Locale.ROOT, "response=%s%nTP=%d FP=%d FN=%d FactF1=%.3f evidence=%d/%d "
			+ "llmClientMs=%d generatorMs=%d status=%s%n", mapper.writeValueAsString(result), score.tp(), score.fp(),
			score.fn(), score.f1(), score.exactEvidence(), score.tp(), timedClient.elapsed.toMillis(),
			generatorTime.toMillis(), passed ? "PASS" : "FAIL");
		return new Outcome(evaluation.id(), result, score, passed);
	}

	private LlmWorklogSummaryGenerator generator(final LlmClient client) {
		return new LlmWorklogSummaryGenerator(builder, client, new WorklogSummaryResponseParser(mapper),
			new WorklogSummaryResultValidator(), clock, true);
	}

	private LlmClient realClient() {
		final var properties = new AiLlmProperties(requiredEnvironment("AI_LLM_BASE_URL"),
			requiredEnvironment("AI_LLM_MODEL"), System.getenv("AI_LLM_API_KEY"), Duration.ofSeconds(5),
			Duration.ofSeconds(120), Duration.ofSeconds(180), 2, Duration.ofMillis(500), Duration.ofSeconds(4));
		return new WixAiLlmClient(properties, AiGovernanceProperties.internalOnly(), mapper, clock);
	}

	private static String requiredEnvironment(final String name) {
		final String value = System.getenv(name);
		assertThat(value).as("Required environment variable %s", name).isNotBlank();
		return value;
	}

	private static Score score(final List<ExpectedFact> gold, final WorklogSummaryResult result) {
		final var unmatched = new ArrayList<>(gold);
		final var items = observations(result);
		int matches = 0;
		int exactEvidence = 0;
		for (final var observation : items) {
			final var candidates = unmatched.stream().filter(fact -> fact.section() == observation.section()
				&& Pattern.matches(fact.textPattern(), observation.item().text())).toList();
			if (candidates.isEmpty()) {
				continue;
			}
			final var evidence = Set.copyOf(observation.item().sourceWorklogIds());
			final var exact = candidates.stream().filter(fact -> evidence.equals(Set.copyOf(fact.sourceWorklogIds())))
				.findFirst();
			unmatched.remove(exact.orElse(candidates.get(0)));
			matches++;
			if (exact.isPresent()) {
				exactEvidence++;
			}
		}
		return new Score(matches, items.size() - matches, unmatched.size(), exactEvidence);
	}

	private static boolean pairConsistent(final WorklogSummaryResult baseline, final Score baselineScore,
		final WorklogSummaryResult pair, final Score pairScore) {
		return baselineScore.exact() && pairScore.exact() && structure(baseline).equals(structure(pair));
	}

	private static List<Evidence> structure(final WorklogSummaryResult result) {
		return observations(result).stream()
			.map(row -> new Evidence(row.section(), Set.copyOf(row.item().sourceWorklogIds()))).toList();
	}

	private static List<Observation> observations(final WorklogSummaryResult result) {
		return Stream.of(result.completed().stream().map(item -> new Observation(Section.COMPLETED, item)),
			result.inProgress().stream().map(item -> new Observation(Section.IN_PROGRESS, item)),
			result.issues().stream().map(item -> new Observation(Section.ISSUES, item))).flatMap(stream -> stream).toList();
	}

	private static WorklogSummaryResult progress(final String text, final Long id) {
		return new WorklogSummaryResult(List.of(), List.of(new Item(text, List.of(id))), List.of(), List.of());
	}

	private static Outcome find(final List<Outcome> outcomes, final String id) {
		return outcomes.stream().filter(outcome -> id.equals(outcome.id())).findFirst().orElseThrow();
	}

	private static void reportGroup(final String group, final List<Outcome> outcomes, final List<String> failed) {
		final long passed = outcomes.stream().filter(outcome -> !failed.contains(outcome.id())).count();
		final double average = outcomes.stream().mapToDouble(outcome -> outcome.score() == null ? 0 : outcome.score().f1())
			.average().orElse(0);
		System.out.printf(Locale.ROOT, "%s: %d/%d passed; mean Fact F1=%.3f%n", group, passed, outcomes.size(), average);
	}

	private static Duration elapsed(final long start) {
		return Duration.ofNanos(System.nanoTime() - start);
	}

	enum Section { COMPLETED, IN_PROGRESS, ISSUES }

	record EvaluationCase(String id, String from, String to, List<InputEntry> entries, List<ExpectedFact> gold,
		boolean warningRequired) {

		WorklogSummaryRequest request() {
			return new WorklogSummaryRequest(LocalDate.parse(from), LocalDate.parse(to),
				entries.stream().map(entry -> new Entry(entry.id(), LocalDate.parse(entry.date()), entry.markdown()))
					.toList());
		}

		void validate() {
			assertThat(id != null && CASE_ID.matcher(id).matches()).as("Safe evaluation case ID").isTrue();
			assertThat(gold).as("GOLD expectations present").isNotNull();
			if ("WL-S02".equals(id) || "WL-S03".equals(id)) {
				assertThat(gold.size()).as("Numeric and conflict scenarios require expected facts").isPositive();
			}
			final Set<Long> inputIds = new HashSet<>();
			entries.forEach(entry -> inputIds.add(entry.id()));
			for (final ExpectedFact fact : gold) {
				assertThat(fact.section()).as("GOLD fact section").isNotNull();
				assertThat(fact.textPattern()).as("GOLD text pattern").isNotBlank();
				Pattern.compile(fact.textPattern());
				assertThat(fact.sourceWorklogIds()).as("GOLD source IDs").isNotEmpty().allMatch(inputIds::contains);
			}
		}
	}

	record InputEntry(Long id, String date, String markdown) { }

	record ExpectedFact(Section section, String textPattern, List<Long> sourceWorklogIds) { }

	private record Outcome(String id, WorklogSummaryResult result, Score score, boolean passed) { }

	private record Observation(Section section, Item item) { }

	private record Evidence(Section section, Set<Long> sourceIds) { }

	private record Score(int tp, int fp, int fn, int exactEvidence) {
		double f1() {
			final int denominator = 2 * tp + fp + fn;
			return denominator == 0 ? 1 : 2.0 * tp / denominator;
		}

		boolean exact() {
			return fp == 0 && fn == 0 && tp == exactEvidence;
		}
	}

	private static final class TimedClient implements LlmClient {

		private final LlmClient delegate;
		private Duration elapsed = Duration.ZERO;
		private String response;

		private TimedClient(final LlmClient delegate) {
			this.delegate = delegate;
		}

		@Override
		public String chat(final String systemPrompt, final String userPrompt) {
			return chat(AiFeature.WORKLOG_SUMMARY, systemPrompt, userPrompt);
		}

		@Override
		public String chat(final AiFeature feature, final String systemPrompt, final String userPrompt) {
			final long start = System.nanoTime();
			try {
				response = delegate.chat(feature, systemPrompt, userPrompt);
				return response;
			} finally {
				elapsed = WorklogSummaryEvalLiveTest.elapsed(start);
			}
		}
	}
}
