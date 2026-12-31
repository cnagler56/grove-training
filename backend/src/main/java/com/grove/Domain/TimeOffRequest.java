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

/** An employee asking for days off. Once approved, those days show as RO on the schedule. */
@Entity
@Table(name = "time_off_requests", indexes = @Index(name = "ix_time_off_user", columnList = "user_id"))
public class TimeOffRequest {

	public enum Status { PENDING, APPROVED, SENT_BACK }

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Column(name = "start_date", nullable = false)
	private LocalDate startDate;

	/** Last day off, inclusive. */
	@Column(name = "end_date", nullable = false)
	private LocalDate endDate;

	/** The employee's reason, if they gave one. */
	@Column(length = 500)
	private String note;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(length = 20, nullable = false)
	private Status status = Status.PENDING;

	/** The approver's message back to the employee. */
	@Column(name = "response_note", length = 500)
	private String responseNote;

	@Column(name = "decided_by")
	private Long decidedBy;

	@Column(name = "decided_at")
	private LocalDateTime decidedAt;

	/** The owner's yes. A request is approved once both an owner and a general manager have said yes. */
	@Column(name = "owner_approved_by")
	private Long ownerApprovedBy;

	@Column(name = "owner_approved_at")
	private LocalDateTime ownerApprovedAt;

	/** The general manager's yes. */
	@Column(name = "gm_approved_by")
	private Long gmApprovedBy;

	@Column(name = "gm_approved_at")
	private LocalDateTime gmApprovedAt;

	// Set when the employee sends a returned request again: what it was sent back with, who by,
	// their reply, and the dates it had if they changed them.
	@Column(name = "sent_back_note", length = 500)
	private String sentBackNote;

	@Column(name = "sent_back_by")
	private Long sentBackBy;

	@Column(length = 500)
	private String reply;

	@Column(name = "previous_start")
	private LocalDate previousStart;

	@Column(name = "previous_end")
	private LocalDate previousEnd;

	@Column(name = "created_at")
	private LocalDateTime createdAt;

	/** When the employee cleared the answer from their Home page; it stays in their history. */
	@Column(name = "dismissed_at")
	private LocalDateTime dismissedAt;

	public Long getId() { return id; }

	public String getSentBackNote() { return sentBackNote; }
	public Long getSentBackBy() { return sentBackBy; }
	public String getReply() { return reply; }
	public LocalDate getPreviousStart() { return previousStart; }
	public LocalDate getPreviousEnd() { return previousEnd; }

	/** A returned request goes back to waiting, needing every approval again. */
	public void sendAgain(LocalDate start, LocalDate end, String newReply) {
		boolean moved = !start.equals(startDate) || !end.equals(endDate);
		previousStart = moved ? startDate : null;
		previousEnd = moved ? endDate : null;
		startDate = start;
		endDate = end;
		reply = newReply;
		sentBackNote = responseNote;
		sentBackBy = decidedBy;
		responseNote = null;
		decidedBy = null;
		decidedAt = null;
		dismissedAt = null;
		ownerApprovedBy = null;
		ownerApprovedAt = null;
		gmApprovedBy = null;
		gmApprovedAt = null;
		status = Status.PENDING;
	}

	public Long getUserId() { return userId; }
	public void setUserId(Long userId) { this.userId = userId; }

	public LocalDate getStartDate() { return startDate; }
	public void setStartDate(LocalDate startDate) { this.startDate = startDate; }

	public LocalDate getEndDate() { return endDate; }
	public void setEndDate(LocalDate endDate) { this.endDate = endDate; }

	public String getNote() { return note; }
	public void setNote(String note) { this.note = note; }

	public Status getStatus() { return status; }
	public void setStatus(Status status) { this.status = status; }

	public String getResponseNote() { return responseNote; }
	public void setResponseNote(String responseNote) { this.responseNote = responseNote; }

	public Long getDecidedBy() { return decidedBy; }
	public void setDecidedBy(Long decidedBy) { this.decidedBy = decidedBy; }

	public LocalDateTime getDecidedAt() { return decidedAt; }
	public void setDecidedAt(LocalDateTime decidedAt) { this.decidedAt = decidedAt; }

	/** Who said yes for this role (OWNER or GENERAL_MANAGER), or null. */
	public Long approvedBy(Role role) { return role == Role.OWNER ? ownerApprovedBy : gmApprovedBy; }
	public LocalDateTime approvedAt(Role role) { return role == Role.OWNER ? ownerApprovedAt : gmApprovedAt; }
	public void approveAs(Role role, Long userId, LocalDateTime at) {
		if (role == Role.OWNER) {
			ownerApprovedBy = userId;
			ownerApprovedAt = at;
		} else {
			gmApprovedBy = userId;
			gmApprovedAt = at;
		}
	}

	public LocalDateTime getCreatedAt() { return createdAt; }
	public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

	public LocalDateTime getDismissedAt() { return dismissedAt; }
	public void setDismissedAt(LocalDateTime dismissedAt) { this.dismissedAt = dismissedAt; }
}
