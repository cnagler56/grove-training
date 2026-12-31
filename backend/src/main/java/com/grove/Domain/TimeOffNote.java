package com.grove.Domain;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/** An internal note on a time off request, between owners and general managers. Never shown to the person asking. */
@Entity
@Table(name = "time_off_notes", indexes = @Index(name = "ix_time_off_note_request", columnList = "request_id"))
public class TimeOffNote {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "request_id", nullable = false)
	private Long requestId;

	/** Who wrote it. */
	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Column(name = "note_text", length = 500, nullable = false)
	private String text;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	protected TimeOffNote() {}

	public TimeOffNote(Long requestId, Long userId, String text, LocalDateTime createdAt) {
		this.requestId = requestId;
		this.userId = userId;
		this.text = text;
		this.createdAt = createdAt;
	}

	public Long getId() { return id; }
	public Long getRequestId() { return requestId; }
	public Long getUserId() { return userId; }
	public String getText() { return text; }
	public LocalDateTime getCreatedAt() { return createdAt; }
}
