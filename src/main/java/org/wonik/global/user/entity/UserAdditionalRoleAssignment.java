package org.wonik.global.user.entity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.wonik.global.common.entity.BaseTimeEntity;
import org.wonik.global.common.type.AdditionalRole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 기본 시스템 역할을 유지한 채 사용자에게 중첩해서 부여하는 추가 역할. */
@Getter
@Entity
@Table(
	name = "user_additional_roles",
	uniqueConstraints = @UniqueConstraint(name = "uk_user_additional_roles_user_role", columnNames = {"user_id", "role"})
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserAdditionalRoleAssignment extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "role", nullable = false, length = 40)
	private AdditionalRole role;

	private UserAdditionalRoleAssignment(final Long userId, final AdditionalRole role) {
		this.userId = userId;
		this.role = role;
	}

	public static UserAdditionalRoleAssignment of(final Long userId, final AdditionalRole role) {
		return new UserAdditionalRoleAssignment(userId, role);
	}
}
