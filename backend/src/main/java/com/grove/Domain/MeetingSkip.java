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

/** An employee meeting the manager chose to skip, and why. It stays with the employee's past meetings. */
@Entity
@Table(name = "meeting_skips", indexes = @Index(name = "ix_meeting_skip_employee", columnList = "employee_id"))
public class MeetingSkip {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "assignment_id", nullable = false)
	private Long assignmentId;

	@Column(name = "employee_id", nullable = false)
	private Long employeeId;

	/** Who skipped it. */
	@Column(name = "manager_id", nullable = false)
	private Long managerId;

	/** When the skipped meeting was due. */
	@Column(name = "due_date", nullable = false)
	private LocalDate dueDate;

	/** The next one is a week or month after this: the day it was due, or the day it was skipped if that was later. */
	@Column(name = "counts_from", nullable = false)
	private LocalDate countsFrom;

	@Column(length = 500, nullable = false)
	private String reason;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	protected MeetingSkip() {}

	public MeetingSkip(MeetingAssignment a, Long managerId, LocalDate dueDate, LocalDate countsFrom, String reason, LocalDateTime createdAt) {
		this.assignmentId = a.getId();
		this.employeeId = a.getEmployeeId();
		this.managerId = managerId;
		this.dueDate = dueDate;
		this.countsFrom = countsFrom;
		this.reason = reason;
		this.createdAt = createdAt;
	}

	public Long getId() { return id; }
	public Long getAssignmentId() { return assignmentId; }
	public Long getEmployeeId() { return employeeId; }
	public Long getManagerId() { return managerId; }
	public LocalDate getDueDate() { return dueDate; }
	public LocalDate getCountsFrom() { return countsFrom; }
	public String getReason() { return reason; }
	public LocalDateTime getCreatedAt() { return createdAt; }
}
