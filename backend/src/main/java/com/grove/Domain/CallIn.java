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
import jakarta.persistence.UniqueConstraint;

/**
 * An employee called in (didn't come to work) on a day, logged on the Call ins tab
 * by someone the owner allows. At most one per person per day.
 */
@Entity
@Table(name = "call_ins",
	uniqueConstraints = @UniqueConstraint(name = "uk_call_in_user_date", columnNames = {"user_id", "call_in_date"}),
	indexes = @Index(name = "idx_call_in_date", columnList = "call_in_date"))
public class CallIn {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Column(name = "call_in_date", nullable = false)
	private LocalDate date;

	/** Optional, e.g. "Sick" or "Car trouble". */
	@Column(length = 500)
	private String note;

	@Column(name = "created_by")
	private Long createdBy;

	@Column(name = "created_at")
	private LocalDateTime createdAt;

	public CallIn() {}

	public CallIn(Long userId, LocalDate date, String note, Long createdBy, LocalDateTime createdAt) {
		this.userId = userId;
		this.date = date;
		this.note = note;
		this.createdBy = createdBy;
		this.createdAt = createdAt;
	}

	public Long getId() { return id; }
	public Long getUserId() { return userId; }
	public LocalDate getDate() { return date; }
	public String getNote() { return note; }
	public Long getCreatedBy() { return createdBy; }
	public LocalDateTime getCreatedAt() { return createdAt; }
}
