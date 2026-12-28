package org.wonik.coreviaai_be.domain.knowledge.service;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;
import org.wonik.coreviaai_be.domain.feature.note.entity.Note;
import org.wonik.coreviaai_be.domain.feature.note.service.result.VersionedNote;
import org.wonik.coreviaai_be.domain.knowledge.policy.KnowledgeKeywordExtractor;

import lombok.RequiredArgsConstructor;

/**
 * 지식 허브의 전사 공용 문서 중 관리자가 직접 쓴 문서(회사 노트, FR-KB-05)를 질문의 핵심 단어로 찾는다(FR-KB-03).
 * 등록 신청 후 승인된 문서는 {@link KnowledgeEvidenceFinder}가 찾는다.
 * 회사 노트는 의미 검색 색인(document_chunks)에 넣지 않으므로 제목과 본문에 단어가 들어 있는지로 찾는다.
 * 읽기는 로그인한 사용자 모두 가능해 권한은 따로 검사하지 않는다({@link KnowledgeHubCompanyNoteService} 참고).
 * <p>
 * "종류"처럼 흔한 단어 하나만 걸린 문서가 섞이지 않도록 핵심 단어의 절반 이상이 들어 있는 문서만 돌려준다.
 * 제목에 많이 걸린 문서를 앞에 두고, 같으면 전체에 많이 걸린 문서, 그다음 최근 문서 순서다.
 */
@Service
@RequiredArgsConstructor
public class KnowledgeHubCompanyNoteFinder {

	/** 한 번에 돌려주는 최대 문서 수. */
	public static final int MAX_NOTES = 3;

	private final KnowledgeHubCompanyNoteService companyNoteService;
	private final KnowledgeKeywordExtractor keywordExtractor;

	public List<VersionedNote> find(final String question) {
		final List<String> keywords = keywordExtractor.extract(question);
		if (keywords.isEmpty()) {
			return List.of();
		}
		return companyNoteService.list().stream()
			.map(note -> Match.of(note, keywords))
			.filter(match -> match.totalHits() * 2 >= keywords.size())
			.sorted(Comparator.comparingInt(Match::titleHits)
				.thenComparingInt(Match::totalHits)
				.thenComparing(match -> match.note().note().getId())
				.reversed())
			.limit(MAX_NOTES)
			.map(Match::note)
			.toList();
	}

	private record Match(VersionedNote note, int titleHits, int totalHits) {

		static Match of(final VersionedNote versioned, final List<String> keywords) {
			final Note note = versioned.note();
			final String title = normalize(note.getTitle());
			final String content = normalize(note.getContent());
			int titleHits = 0;
			int totalHits = 0;
			for (final String keyword : keywords) {
				final boolean inTitle = title.contains(keyword);
				if (inTitle) {
					titleHits++;
				}
				if (inTitle || content.contains(keyword)) {
					totalHits++;
				}
			}
			return new Match(versioned, titleHits, totalHits);
		}

		/** 띄어쓰기가 달라도("신입 사원"과 "신입사원") 찾도록 공백을 없앤다. */
		private static String normalize(final String text) {
			return text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
		}
	}
}
