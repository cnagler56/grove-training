package com.grove.Domain;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/** What was said in a conversation with an employee, written down by someone above them. Never shown to that employee. */
@Entity
@Table(name = "conversations", indexes = @Index(name = "idx_conversation_date", columnList = "conversation_date"))
public class Conversation {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** Who it was with. */
	@Column(name = "employee_id", nullable = false)
	private Long employeeId;

	/** The day they talked. */
	@Column(name = "conversation_date", nullable = false)
	private LocalDate date;

	@Column(nullable = false, length = 4000)
	private String notes;

	@Column(name = "created_by", nullable = false)
	private Long createdBy;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	/** The last time its writer changed it; null if they never did. */
	@Column(name = "changed_at")
	private LocalDateTime changedAt;

	public Conversation() {}

	public Conversation(Long employeeId, Long createdBy, LocalDateTime createdAt) {
		this.employeeId = employeeId;
		this.createdBy = createdBy;
		this.createdAt = createdAt;
	}

	public Long getId() { return id; }
	public Long getEmployeeId() { return employeeId; }
	public Long getCreatedBy() { return createdBy; }
	public LocalDateTime getCreatedAt() { return createdAt; }

	public LocalDate getDate() { return date; }
	public void setDate(LocalDate date) { this.date = date; }

	public String getNotes() { return notes; }
	public void setNotes(String notes) { this.notes = notes; }

	public LocalDateTime getChangedAt() { return changedAt; }
	public void setChangedAt(LocalDateTime changedAt) { this.changedAt = changedAt; }
}
