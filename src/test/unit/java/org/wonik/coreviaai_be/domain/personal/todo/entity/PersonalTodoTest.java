package org.wonik.coreviaai_be.domain.personal.todo.entity;
import static org.assertj.core.api.Assertions.assertThat;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
class PersonalTodoTest {
	private static final Instant NOW = Instant.parse("2026-11-21T00:00:00Z");
	@Test void newTodoIsOpenAndKeepsDateOnly() {
		final PersonalTodo todo = PersonalTodo.create(1L, "Plan", LocalDate.of(2026,11,21));
		assertThat(todo.isDone()).isFalse(); assertThat(todo.getDoneAt()).isNull();
		assertThat(todo.getDueDate()).isEqualTo(LocalDate.of(2026,11,21));
	}
	@Test void completionRetryKeepsTimestampAndReopenClearsIt() {
		final PersonalTodo todo = PersonalTodo.create(1L, "Plan", null);
		todo.update("Plan", null, true, NOW); todo.update("Plan", null, true, NOW.plusSeconds(1));
		assertThat(todo.getDoneAt()).isEqualTo(NOW);
		todo.update("Plan", null, false, NOW.plusSeconds(2));
		assertThat(todo.getDoneAt()).isNull(); assertThat(todo.isDone()).isFalse();
	}
	@Test void mutableFieldsCanChangeAfterCreation() {
		final PersonalTodo todo = PersonalTodo.create(1L, "Plan", null);
		todo.update("Changed", LocalDate.of(2027,1,1), true, NOW);
		assertThat(todo.matches("Changed", LocalDate.of(2027,1,1), true)).isTrue();
		assertThat(todo.matches("Plan", null, false)).isFalse();
	}

	@Test void softDeleteKeepsOriginalInstant() {
		final PersonalTodo todo=PersonalTodo.create(1L,"Plan",null);
		assertThat(todo.softDelete(NOW)).isTrue();
		assertThat(todo.softDelete(NOW.plusSeconds(1))).isFalse();
		assertThat(todo.getDeletedAt()).isEqualTo(NOW);
	}
}
