package com.grove.Domain;

import java.time.LocalDate;
import java.time.LocalDateTime;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/**
 * A manager is to meet with an employee every week or month. Each employee has at most
 * one that hasn't ended. Ending it keeps the row, and the meetings already held.
 */
@Entity
@Table(name = "meeting_assignments", indexes = @Index(name = "ix_meeting_assignment_employee", columnList = "employee_id"))
public class MeetingAssignment {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "employee_id", nullable = false)
	private Long employeeId;

	@Column(name = "manager_id", nullable = false)
	private Long managerId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(length = 20, nullable = false)
	private MeetingFrequency frequency;

	/** When the first meeting is due. After that, each is due a week or month after the last one. */
	@Column(name = "first_due", nullable = false)
	private LocalDate firstDue;

	@Column(name = "assigned_by")
	private Long assignedBy;

	@Column(name = "assigned_at")
	private LocalDateTime assignedAt;

	/** Null while it's current. */
	@Column(name = "ended_at")
	private LocalDateTime endedAt;

	public Long getId() { return id; }

	public Long getEmployeeId() { return employeeId; }
	public void setEmployeeId(Long employeeId) { this.employeeId = employeeId; }

	public Long getManagerId() { return managerId; }
	public void setManagerId(Long managerId) { this.managerId = managerId; }

	public MeetingFrequency getFrequency() { return frequency; }
	public void setFrequency(MeetingFrequency frequency) { this.frequency = frequency; }

	public LocalDate getFirstDue() { return firstDue; }
	public void setFirstDue(LocalDate firstDue) { this.firstDue = firstDue; }

	public Long getAssignedBy() { return assignedBy; }
	public void setAssignedBy(Long assignedBy) { this.assignedBy = assignedBy; }

	public LocalDateTime getAssignedAt() { return assignedAt; }
	public void setAssignedAt(LocalDateTime assignedAt) { this.assignedAt = assignedAt; }

	public LocalDateTime getEndedAt() { return endedAt; }
	public void setEndedAt(LocalDateTime endedAt) { this.endedAt = endedAt; }
}
