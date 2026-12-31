package com.grove.Domain;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/** One message in the conversation between the person asking for time off and whoever answers. They both see it. */
@Entity
@Table(name = "time_off_messages", indexes = @Index(name = "ix_time_off_message_request", columnList = "request_id"))
public class TimeOffMessage {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "request_id", nullable = false)
	private Long requestId;

	/** Who wrote it. Null if that wasn't kept. */
	@Column(name = "user_id")
	private Long userId;

	/** Null when they only changed the dates. */
	@Column(name = "message_text", length = 500)
	private String text;

	/** What happened to the dates, if they changed them: "Changed the dates from Feb 5 to Feb 12". */
	@Column(name = "dates_change", length = 200)
	private String datesChange;

	/** Null for messages from before the time was kept. */
	@Column(name = "created_at")
	private LocalDateTime createdAt;

	protected TimeOffMessage() {}

	public TimeOffMessage(Long requestId, Long userId, String text, String datesChange, LocalDateTime createdAt) {
		this.requestId = requestId;
		this.userId = userId;
		this.text = text;
		this.datesChange = datesChange;
		this.createdAt = createdAt;
	}

	public Long getId() { return id; }
	public Long getRequestId() { return requestId; }
	public Long getUserId() { return userId; }
	public String getText() { return text; }
	public String getDatesChange() { return datesChange; }
	public LocalDateTime getCreatedAt() { return createdAt; }
}
