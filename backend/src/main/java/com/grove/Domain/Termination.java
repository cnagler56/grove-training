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

/** One time someone's job here ended. Someone rehired who leaves again gets another. */
@Entity
@Table(name = "terminations", indexes = @Index(name = "idx_termination_user", columnList = "user_id"))
public class Termination {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Column(name = "termination_date", nullable = false)
	private LocalDate date;

	@Column(name = "termination_reason", nullable = false, length = 1000)
	private String reason;

	/** Null = not answered yet. */
	@Column(name = "can_rehire")
	private Boolean rehire;

	/** Null = not answered yet. */
	@Column(name = "key_returned")
	private Boolean keyReturned;

	@Column(name = "created_by")
	private Long createdBy;

	/** At or after the account was disabled, which is how the current one is told from earlier ones. */
	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	public Termination() {}

	public Termination(Long userId, Long createdBy, LocalDateTime createdAt) {
		this.userId = userId;
		this.createdBy = createdBy;
		this.createdAt = createdAt;
	}

	public Long getId() { return id; }
	public Long getUserId() { return userId; }
	public LocalDate getDate() { return date; }
	public void setDate(LocalDate date) { this.date = date; }
	public String getReason() { return reason; }
	public void setReason(String reason) { this.reason = reason; }
	public Boolean getRehire() { return rehire; }
	public void setRehire(Boolean rehire) { this.rehire = rehire; }
	public Boolean getKeyReturned() { return keyReturned; }
	public void setKeyReturned(Boolean keyReturned) { this.keyReturned = keyReturned; }
	public Long getCreatedBy() { return createdBy; }
	public LocalDateTime getCreatedAt() { return createdAt; }
}
