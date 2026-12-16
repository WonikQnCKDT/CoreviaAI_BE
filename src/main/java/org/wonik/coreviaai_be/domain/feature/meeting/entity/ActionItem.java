package org.wonik.coreviaai_be.domain.feature.meeting.entity;

import java.time.Instant;
import java.time.LocalDate;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.type.ActionItemStatus;
import org.wonik.coreviaai_be.domain.feature.meeting.entity.type.MeetingItemSource;
import org.wonik.global.common.entity.BaseTimeEntity;
import org.wonik.global.common.exception.CustomException;
import org.wonik.global.common.exception.ErrorCode;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "action_items")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ActionItem extends BaseTimeEntity {

	public static final int CONTENT_MAX_LENGTH = 1000;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "meeting_id", nullable = false, updatable = false)
	private Meeting meeting;

	@Column(nullable = false, length = CONTENT_MAX_LENGTH)
	private String content;

	@Column(name = "assignee_user_id")
	private Long assigneeUserId;

	@Column(name = "due_date")
	private LocalDate dueDate;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private ActionItemStatus status;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private MeetingItemSource source;

	@Column(name = "task_id")
	private Long taskId;

	@Column(name = "approved_by")
	private Long approvedBy;

	@Column(name = "approved_at")
	private Instant approvedAt;

	static ActionItem manual(
		final Meeting meeting,
		final String content,
		final Long assigneeUserId,
		final LocalDate dueDate
	) {
		final ActionItem item = new ActionItem();
		item.meeting = meeting;
		item.content = content;
		item.assigneeUserId = assigneeUserId;
		item.dueDate = dueDate;
		item.status = ActionItemStatus.OPEN;
		item.source = MeetingItemSource.MANUAL;
		return item;
	}

	/** 업무로 전환할 수 있는 상태인지. 이미 전환했거나 전환할 수 없는 항목이면 409다. */
	public void requireConvertible() {
		if (status != ActionItemStatus.OPEN) {
			throw new CustomException(ErrorCode.ACTION_ITEM_NOT_CONVERTIBLE);
		}
	}

	/** PM 승인과 함께 업무로 연결한다(FR-DOC-03). 연결된 항목은 회의록 수정·삭제에서 보호된다. */
	public void convertToTask(final Long taskId, final Long approverId, final Instant approvedAt) {
		requireConvertible();
		this.status = ActionItemStatus.CONVERTED;
		this.taskId = taskId;
		this.approvedBy = approverId;
		this.approvedAt = approvedAt;
	}

	/**
	 * 수정 요청으로 바꿀 수 있는 항목인지. 업무로 연결되었거나 승인되었거나 후속 기능이 만든 항목은 보존한다(FR-DOC-01·03).
	 */
	public boolean isReplaceable() {
		return source == MeetingItemSource.MANUAL && status == ActionItemStatus.OPEN && taskId == null
			&& approvedBy == null && approvedAt == null;
	}
}
