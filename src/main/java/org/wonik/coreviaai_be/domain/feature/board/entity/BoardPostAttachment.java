package org.wonik.coreviaai_be.domain.feature.board.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 게시글이 참조하는 기존 프로젝트 파일. 파일 본문을 복제하지 않는다. */
@Getter
@Entity
@Table(name = "board_post_attachments")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BoardPostAttachment {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "post_id", nullable = false, updatable = false)
	private Long postId;

	@Column(name = "file_id", nullable = false, updatable = false)
	private Long fileId;

	public static BoardPostAttachment of(final Long postId, final Long fileId) {
		final BoardPostAttachment attachment = new BoardPostAttachment();
		attachment.postId = postId;
		attachment.fileId = fileId;
		return attachment;
	}
}
