package com.grove.Domain;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/**
 * The record of one to-do moving from one person's list to another's. The words and names are
 * copied here, so the record still reads right after the to-do or an account is gone.
 */
@Entity
@Table(name = "todo_transfers", indexes = @Index(name = "ix_todo_transfer_todo", columnList = "todo_id"))
public class TodoTransfer {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "todo_id", nullable = false)
	private Long todoId;

	@Column(name = "item_text", nullable = false, length = 200)
	private String text;

	@Column(name = "from_id", nullable = false)
	private Long fromId;

	@Column(name = "from_name", nullable = false)
	private String fromName;

	@Column(name = "to_id", nullable = false)
	private Long toId;

	@Column(name = "to_name", nullable = false)
	private String toName;

	@Column(name = "by_id", nullable = false)
	private Long byId;

	@Column(name = "by_name", nullable = false)
	private String byName;

	@Column(name = "transferred_at", nullable = false)
	private LocalDateTime transferredAt;

	public Long getId() { return id; }

	public Long getTodoId() { return todoId; }
	public void setTodoId(Long todoId) { this.todoId = todoId; }

	public String getText() { return text; }
	public void setText(String text) { this.text = text; }

	public Long getFromId() { return fromId; }
	public String getFromName() { return fromName; }
	public void setFrom(Long id, String name) { this.fromId = id; this.fromName = name; }

	public Long getToId() { return toId; }
	public String getToName() { return toName; }
	public void setTo(Long id, String name) { this.toId = id; this.toName = name; }

	public Long getById() { return byId; }
	public String getByName() { return byName; }
	public void setBy(Long id, String name) { this.byId = id; this.byName = name; }

	public LocalDateTime getTransferredAt() { return transferredAt; }
	public void setTransferredAt(LocalDateTime transferredAt) { this.transferredAt = transferredAt; }
}
