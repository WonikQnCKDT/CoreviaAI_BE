package org.wonik.coreviaai_be.domain.personal.todo.service.command;
import java.time.LocalDate;
public record UpdateTodoCommand(String title, LocalDate dueDate, boolean done) { }
