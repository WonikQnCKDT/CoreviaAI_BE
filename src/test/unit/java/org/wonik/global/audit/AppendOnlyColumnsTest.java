package org.wonik.global.audit;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;

import org.junit.jupiter.api.Test;
import org.wonik.authserver.domain.auth.loginhistory.LoginHistory;

import jakarta.persistence.Column;

/** NFR-07 "수정·삭제 불가": 감사·로그인 이력 엔티티의 모든 컬럼이 갱신 대상에서 빠져 있어야 한다. */
class AppendOnlyColumnsTest {

	@Test
	void auditLogColumnsAreNeverUpdated() {
		assertNoUpdatableColumns(AuditLog.class);
	}

	@Test
	void loginHistoryColumnsAreNeverUpdated() {
		assertNoUpdatableColumns(LoginHistory.class);
	}

	private static void assertNoUpdatableColumns(final Class<?> type) {
		int checked = 0;
		for (Field field : type.getDeclaredFields()) {
			Column column = field.getAnnotation(Column.class);
			if (column == null) {
				continue;
			}
			checked++;
			assertThat(column.updatable())
				.as("%s.%s must be insert-only", type.getSimpleName(), field.getName())
				.isFalse();
		}
		assertThat(checked).isPositive();
	}
}
