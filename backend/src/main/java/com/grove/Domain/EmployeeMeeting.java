package com.grove.Domain;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/** A meeting a manager had with an employee, and what they discussed. The employee can read it. */
@Entity
@Table(name = "employee_meetings",
	uniqueConstraints = @UniqueConstraint(name = "uk_meeting_employee_date", columnNames = {"employee_id", "meeting_date"}))
public class EmployeeMeeting {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** The assignment it was held for. */
	@Column(name = "assignment_id", nullable = false)
	private Long assignmentId;

	@Column(name = "employee_id", nullable = false)
	private Long employeeId;

	/** Who held the meeting and wrote the notes. */
	@Column(name = "manager_id", nullable = false)
	private Long managerId;

	@Column(name = "meeting_date", nullable = false)
	private LocalDate date;

	@Column(nullable = false, length = 4000)
	private String notes;

	@Column(name = "created_at")
	private LocalDateTime createdAt;

	/** Null unless the manager changed it later. */
	@Column(name = "edited_at")
	private LocalDateTime editedAt;

	/** The numbers that were on screen when it was saved, as JSON. Null for meetings from before this was kept. */
	@Lob @Column(name = "numbers_json", length = 1_000_000)
	private String numbers;

	public Long getId() { return id; }

	public Long getAssignmentId() { return assignmentId; }
	public void setAssignmentId(Long assignmentId) { this.assignmentId = assignmentId; }

	public Long getEmployeeId() { return employeeId; }
	public void setEmployeeId(Long employeeId) { this.employeeId = employeeId; }

	public Long getManagerId() { return managerId; }
	public void setManagerId(Long managerId) { this.managerId = managerId; }

	public LocalDate getDate() { return date; }
	public void setDate(LocalDate date) { this.date = date; }

	public String getNotes() { return notes; }
	public void setNotes(String notes) { this.notes = notes; }

	public String getNumbers() { return numbers; }
	public void setNumbers(String numbers) { this.numbers = numbers; }

	public LocalDateTime getCreatedAt() { return createdAt; }
	public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

	public LocalDateTime getEditedAt() { return editedAt; }
	public void setEditedAt(LocalDateTime editedAt) { this.editedAt = editedAt; }
}
