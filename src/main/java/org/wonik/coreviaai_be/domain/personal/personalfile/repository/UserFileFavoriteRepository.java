package org.wonik.coreviaai_be.domain.personal.personalfile.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.wonik.coreviaai_be.domain.personal.personalfile.entity.UserFileFavorite;

public interface UserFileFavoriteRepository extends JpaRepository<UserFileFavorite, UserFileFavorite.Key> {

	/** 이미 있으면 아무것도 하지 않는다(PUT 멱등). 남의 파일이면 복합 FK가 거부하므로 호출자가 소유를 먼저 확인한다. */
	@Modifying
	@Query(value = """
		INSERT INTO user_file_favorites (user_id, file_id, created_at) VALUES (:userId, :fileId, :now)
		ON CONFLICT DO NOTHING
		""", nativeQuery = true)
	int insertIfAbsent(@Param("userId") Long userId, @Param("fileId") Long fileId, @Param("now") Instant now);

	/** 없으면 0건(DELETE 멱등). */
	@Modifying
	@Query("delete from UserFileFavorite f where f.userId = :userId and f.fileId = :fileId")
	int deleteByUserIdAndFileId(@Param("userId") Long userId, @Param("fileId") Long fileId);

	boolean existsByUserIdAndFileId(Long userId, Long fileId);

	/** 한 쪽의 파일 중 즐겨찾기한 id. 목록 항목의 favorite 값을 쿼리 1회로 채운다. */
	@Query("select f.fileId from UserFileFavorite f where f.userId = :userId and f.fileId in :fileIds")
	List<Long> findFileIds(@Param("userId") Long userId, @Param("fileIds") Collection<Long> fileIds);
}
