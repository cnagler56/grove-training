package com.grove.Domain;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/** Which to-do was made for whose birthday or anniversary, so each is made only once a year. */
@Entity
@Table(name = "celebration_todos", uniqueConstraints = @UniqueConstraint(name = "uq_celebration_todo",
	columnNames = {"celebrated_id", "kind", "celebration_year", "task"}))
public class CelebrationTodo {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** Whose birthday or anniversary it is. */
	@Column(name = "celebrated_id", nullable = false)
	private Long celebratedId;

	@Column(name = "kind", nullable = false, length = 20)
	private String kind;

	@Column(name = "celebration_year", nullable = false)
	private Integer year;

	@Column(name = "task", nullable = false, length = 40)
	private String task;

	@Column(name = "celebration_date", nullable = false)
	private LocalDate date;

	@Column(name = "todo_id", nullable = false)
	private Long todoId;

	/** An owner took it off, so it isn't made again. */
	@Column(name = "removed")
	private Boolean removed;

	public Long getId() { return id; }

	public Long getCelebratedId() { return celebratedId; }
	public void setCelebratedId(Long celebratedId) { this.celebratedId = celebratedId; }

	public String getKind() { return kind; }
	public void setKind(String kind) { this.kind = kind; }

	public Integer getYear() { return year; }
	public void setYear(Integer year) { this.year = year; }

	public String getTask() { return task; }
	public void setTask(String task) { this.task = task; }

	public LocalDate getDate() { return date; }
	public void setDate(LocalDate date) { this.date = date; }

	public Long getTodoId() { return todoId; }
	public void setTodoId(Long todoId) { this.todoId = todoId; }

	public boolean isRemoved() { return Boolean.TRUE.equals(removed); }
	public void setRemoved(Boolean removed) { this.removed = removed; }
}
