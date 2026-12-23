package com.grove.Domain;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Something an owner wants brought up in employee meetings: with one employee, or with everyone.
 * It shows on the manager's meeting form until a meeting with that employee is recorded after it was added.
 */
@Entity
@Table(name = "meeting_topics")
public class MeetingTopic {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 500)
	private String text;

	/** Null for everyone. */
	@Column(name = "employee_id")
	private Long employeeId;

	@Column(name = "created_by_id")
	private Long createdById;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	public Long getId() { return id; }

	public String getText() { return text; }
	public void setText(String text) { this.text = text; }

	public Long getEmployeeId() { return employeeId; }
	public void setEmployeeId(Long employeeId) { this.employeeId = employeeId; }

	public Long getCreatedById() { return createdById; }
	public void setCreatedById(Long createdById) { this.createdById = createdById; }

	public LocalDateTime getCreatedAt() { return createdAt; }
	public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
