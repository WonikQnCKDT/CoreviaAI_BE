package org.wonik.coreviaai_be.domain.feature.note.entity;

import org.wonik.coreviaai_be.domain.feature.note.crypto.NoteContentConverter;
import org.wonik.global.common.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 노트 버전 스냅샷. 승인 시점과 회사 노트 저장 시점의 제목·본문을 보존한다(FR-KB-05, FR-KB-01 버전 이력). */
@Getter
@Entity
@Table(name = "note_versions")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NoteVersion extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "note_id", nullable = false, updatable = false)
	private Long noteId;

	@Column(name = "version_no", nullable = false, updatable = false)
	private int versionNo;

	@Column(name = "title", nullable = false, length = 200)
	private String title;

	@Convert(converter = NoteContentConverter.class)
	@Column(name = "content")
	private String content;

	private NoteVersion(final Long noteId, final int versionNo, final String title, final String content) {
		this.noteId = noteId;
		this.versionNo = versionNo;
		this.title = title;
		this.content = content;
	}

	public static NoteVersion of(final Long noteId, final int versionNo, final String title, final String content) {
		return new NoteVersion(noteId, versionNo, title, content);
	}
}
