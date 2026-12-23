package com.grove.Domain;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/** A manager checked off an owner's topic in a meeting with this employee. It no longer shows for them. */
@Entity
@Table(name = "meeting_topic_done",
	uniqueConstraints = @UniqueConstraint(name = "uk_topic_done_employee", columnNames = {"topic_id", "employee_id"}))
public class MeetingTopicDone {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "topic_id", nullable = false)
	private Long topicId;

	@Column(name = "employee_id", nullable = false)
	private Long employeeId;

	/** The meeting it was covered in. */
	@Column(name = "meeting_id")
	private Long meetingId;

	@Column(name = "done_at")
	private LocalDateTime doneAt;

	public MeetingTopicDone() {}

	public MeetingTopicDone(Long topicId, Long employeeId, Long meetingId, LocalDateTime doneAt) {
		this.topicId = topicId;
		this.employeeId = employeeId;
		this.meetingId = meetingId;
		this.doneAt = doneAt;
	}

	public Long getId() { return id; }
	public Long getTopicId() { return topicId; }
	public Long getEmployeeId() { return employeeId; }
	public Long getMeetingId() { return meetingId; }
	public LocalDateTime getDoneAt() { return doneAt; }
}
