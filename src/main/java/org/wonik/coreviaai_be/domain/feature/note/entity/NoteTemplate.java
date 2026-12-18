package org.wonik.coreviaai_be.domain.feature.note.entity;

import java.util.LinkedHashSet;
import java.util.Set;

import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTemplateKind;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTemplateScope;
import org.wonik.coreviaai_be.domain.feature.note.entity.type.NoteTag;
import org.wonik.global.common.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 노트 템플릿(FR-PSN-08). 노트와 연결 컬럼이 없어서 템플릿을 고쳐도 기존 노트는 바뀌지 않는다.
 * 범위별 소유 컬럼은 정확히 하나만 채운다(PERSONAL은 owner_user_id, PROJECT는 project_id, SYSTEM은 둘 다 NULL).
 */
@Getter
@Entity
@Table(name = "note_templates")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NoteTemplate extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "scope", nullable = false, length = 20)
	private NoteTemplateScope scope;

	@Column(name = "owner_user_id")
	private Long ownerUserId;

	@Column(name = "project_id")
	private Long projectId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "kind", nullable = false, length = 30)
	private NoteTemplateKind kind;

	@Column(name = "name", nullable = false, length = 100)
	private String name;

	@Column(name = "content")
	private String content;

	@Column(name = "created_by")
	private Long createdBy;

	@ElementCollection(fetch = FetchType.EAGER)
	@CollectionTable(name = "note_template_tags", joinColumns = @JoinColumn(name = "template_id"))
	@Column(name = "tag_code", nullable = false, length = 30)
	@Enumerated(EnumType.STRING)
	@BatchSize(size = 50)
	private Set<NoteTag> tags = new LinkedHashSet<>();

	private NoteTemplate(final NoteTemplateScope scope, final Long ownerUserId, final Long projectId,
		final NoteTemplateKind kind, final String name, final String content, final Long createdBy) {
		this.scope = scope;
		this.ownerUserId = ownerUserId;
		this.projectId = projectId;
		this.kind = kind;
		this.name = name;
		this.content = content;
		this.createdBy = createdBy;
		this.tags = new LinkedHashSet<>(NoteTag.forTemplateKind(kind));
	}

	public static NoteTemplate personal(final Long ownerUserId, final NoteTemplateKind kind, final String name,
		final String content) {
		return new NoteTemplate(NoteTemplateScope.PERSONAL, ownerUserId, null, kind, name, content, ownerUserId);
	}

	public static NoteTemplate project(final Long projectId, final Long createdBy, final NoteTemplateKind kind,
		final String name, final String content) {
		return new NoteTemplate(NoteTemplateScope.PROJECT, null, projectId, kind, name, content, createdBy);
	}

	/** 시스템 기본 템플릿. 작성자는 시드 행처럼 NULL일 수 있다. */
	public static NoteTemplate system(final NoteTemplateKind kind, final String name, final String content,
		final Long createdBy) {
		return new NoteTemplate(NoteTemplateScope.SYSTEM, null, null, kind, name, content, createdBy);
	}

	/** null인 항목은 바꾸지 않는다. 본문을 비우려면 빈 문자열을 보낸다. */
	public void update(final String newName, final String newContent) {
		if (newName != null) {
			this.name = newName;
		}
		if (newContent != null) {
			this.content = newContent;
		}
	}

	public boolean isOwnedBy(final Long userId) {
		return scope == NoteTemplateScope.PERSONAL && userId.equals(ownerUserId);
	}

	public boolean hasTag(final NoteTag tag) {
		return tags.contains(tag);
	}
}
