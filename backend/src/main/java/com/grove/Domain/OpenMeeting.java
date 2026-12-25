package com.grove.Domain;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A meeting a manager has started and not saved yet. While it's here the employee sees the same
 * numbers on their Meetings page. Saving or closing the meeting removes it.
 */
@Entity
@Table(name = "open_meetings")
public class OpenMeeting {

	/** One at a time per employee. */
	@Id
	@Column(name = "employee_id")
	private Long employeeId;

	@Column(name = "manager_id", nullable = false)
	private Long managerId;

	@Column(name = "started_at", nullable = false)
	private LocalDateTime startedAt;

	protected OpenMeeting() {}

	public OpenMeeting(Long employeeId, Long managerId, LocalDateTime startedAt) {
		this.employeeId = employeeId;
		this.managerId = managerId;
		this.startedAt = startedAt;
	}

	public Long getEmployeeId() { return employeeId; }
	public Long getManagerId() { return managerId; }
	public LocalDateTime getStartedAt() { return startedAt; }
}
