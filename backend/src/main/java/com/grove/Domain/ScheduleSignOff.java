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
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/** One role's "Looks good" on a submitted schedule week. Cleared if the week changes or is sent back. */
@Entity
@Table(name = "schedule_sign_offs",
	uniqueConstraints = @UniqueConstraint(name = "uk_schedule_sign_off_week_role", columnNames = {"week_start", "role"}))
public class ScheduleSignOff {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "week_start", nullable = false)
	private LocalDate weekStart;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 30)
	private Role role;

	/** Kept if the account is deleted, so the week can still be posted. */
	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Column(name = "signed_at", nullable = false)
	private LocalDateTime signedAt;

	public ScheduleSignOff() {}

	public ScheduleSignOff(LocalDate weekStart, Role role, Long userId) {
		this.weekStart = weekStart;
		this.role = role;
		this.userId = userId;
		this.signedAt = LocalDateTime.now();
	}

	public LocalDate getWeekStart() { return weekStart; }
	public Role getRole() { return role; }
	public Long getUserId() { return userId; }
	public LocalDateTime getSignedAt() { return signedAt; }
}
