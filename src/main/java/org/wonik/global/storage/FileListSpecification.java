package org.wonik.global.storage;

import java.util.ArrayList;
import java.util.List;

import org.springframework.data.jpa.domain.Specification;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

/**
 * 파일 목록 조건({@link FileListQuery})을 JPA 조건으로 바꾼다. 범위 조건(프로젝트·소유자, 삭제 제외)은 호출자가 더한다.
 * 파일 엔티티는 id·originalName, 즐겨찾기 엔티티는 userId·fileId 속성을 가져야 한다.
 */
public final class FileListSpecification {

	private static final String ID = "id";
	private static final String ORIGINAL_NAME = "originalName";

	private FileListSpecification() {
	}

	/**
	 * @param favoriteEntity 즐겨찾기 엔티티(file_favorites·user_file_favorites)
	 * @param viewerId       즐겨찾기 주인(요청한 사람)
	 * @param cursorId       이전 쪽 마지막 id. null이면 첫 쪽
	 */
	public static <T> Specification<T> of(
		final FileListQuery query,
		final Class<?> favoriteEntity,
		final Long viewerId,
		final Long cursorId
	) {
		return (root, criteriaQuery, cb) -> {
			final List<Predicate> predicates = new ArrayList<>();
			final Expression<String> lowerName = cb.lower(root.get(ORIGINAL_NAME));
			final String keywordPattern = query.keywordPattern();
			if (keywordPattern != null) {
				predicates.add(cb.like(lowerName, keywordPattern, FileListQuery.likeEscape()));
			}
			if (query.kind() != null) {
				predicates.add(kindPredicate(query.kind(), lowerName, cb));
			}
			if (query.favoriteOnly()) {
				final Subquery<Integer> favorite = criteriaQuery.subquery(Integer.class);
				final Root<?> fav = favorite.from(favoriteEntity);
				favorite.select(cb.literal(1)).where(
					cb.equal(fav.get("userId"), viewerId),
					cb.equal(fav.get("fileId"), root.get(ID)));
				predicates.add(cb.exists(favorite));
			}
			if (cursorId != null) {
				predicates.add(query.oldestFirst()
					? cb.greaterThan(root.get(ID), cursorId)
					: cb.lessThan(root.get(ID), cursorId));
			}
			return cb.and(predicates.toArray(Predicate[]::new));
		};
	}

	/** 마지막 확장자 판정. '%.확장자'는 점으로 끝나는 이름이나 다른 확장자와 맞지 않아 FileKind.of와 같은 결과다. */
	private static Predicate kindPredicate(final FileKind kind, final Expression<String> lowerName, final CriteriaBuilder cb) {
		if (kind == FileKind.OTHER) {
			return cb.and(FileKind.knownExtensions().stream()
				.map(extension -> cb.notLike(lowerName, "%." + extension))
				.toArray(Predicate[]::new));
		}
		return cb.or(kind.extensions().stream()
			.map(extension -> cb.like(lowerName, "%." + extension))
			.toArray(Predicate[]::new));
	}
}
