package org.wonik.coreviaai_be.domain.knowledge.policy;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class KnowledgeKeywordExtractorTest {

	private final KnowledgeKeywordExtractor extractor = new KnowledgeKeywordExtractor();

	@Test
	void dropsParticlesAndQuestionWords() {
		assertThat(extractor.extract("배포 일정은 언제야?")).containsExactly("배포", "일정");
		assertThat(extractor.extract("예산이랑 담당자가 누구야")).containsExactly("예산", "담당자");
	}

	@Test
	void keepsEnglishWordsInLowerCase() {
		assertThat(extractor.extract("API 설계는 어떻게 했어?")).containsExactly("api", "설계");
	}

	@Test
	void returnsEmptyWhenNothingUsable() {
		assertThat(extractor.extract(null)).isEmpty();
		assertThat(extractor.extract("   ")).isEmpty();
		assertThat(extractor.extract("뭐?")).isEmpty();
	}

	@Test
	void keepsAtMostFiveKeywords() {
		assertThat(extractor.extract("가나다 라마바 사아자 차카타 파하거 너더러 머버서"))
			.containsExactly("가나다", "라마바", "사아자", "차카타", "파하거");
	}

	@Test
	void doesNotCutParticleWhenWordBecomesTooShortAndRemovesDuplicates() {
		assertThat(extractor.extract("회의")).containsExactly("회의");
		assertThat(extractor.extract("일정 일정은 일정이")).containsExactly("일정");
	}
}
