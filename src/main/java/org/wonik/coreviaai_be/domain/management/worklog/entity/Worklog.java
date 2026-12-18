package org.wonik.coreviaai_be.domain.management.worklog.entity;

import java.time.LocalDate;

import org.wonik.global.common.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 날짜별 업무 노트. 사용자당 날짜마다 한 건이다(uk_worklogs_user_id_log_date).
 * projectId가 있으면 프로젝트 노트로 작성한 업무일지이며, 원문은 작성자와 해당 프로젝트 PM만 조회한다(FR-PSN-03).
 */
@Getter
@Entity
@Table(name = "worklogs")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Worklog extends BaseTimeEntity {

	/** API 명세 06-2의 Markdown 본문 입력 상한. */
	public static final int CONTENT_MAX_LENGTH = 10_000;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@Column(name = "user_id", nullable = false, updatable = false)
	private Long userId;
	@Column(name = "log_date", nullable = false, updatable = false)
	private LocalDate logDate;
	@Column
	private String content;
	@Column(name = "project_id")
	private Long projectId;

	public static Worklog create(final Long userId, final LocalDate logDate, final String content) {
		return create(userId, logDate, content, null);
	}

	public static Worklog create(final Long userId, final LocalDate logDate, final String content,
		final Long projectId) {
		final Worklog log = new Worklog();
		log.userId = userId;
		log.logDate = logDate;
		log.content = content;
		log.projectId = projectId;
		return log;
	}

	/** 값이 같으면 JPA 더티 체킹이 UPDATE를 생략하므로 같은 내용의 재저장은 수정 시각을 바꾸지 않는다. */
	public void replaceContent(final String content, final Long projectId) {
		this.content = content;
		this.projectId = projectId;
	}
}
