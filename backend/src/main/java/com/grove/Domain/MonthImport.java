package com.grove.Domain;

import java.time.LocalDate;
import java.time.LocalDateTime;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** The last attempt to pull one month's numbers from Salon Ultimate, and how it went. */
@Entity
@Table(name = "month_imports")
public class MonthImport {

	@Id
	@Column(name = "month_start")
	private LocalDate monthStart;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(length = 20, nullable = false)
	private StatsImport.Status status;

	@Column(length = 1000)
	private String message;

	@Column(name = "row_count")
	private Integer rowCount;

	/** The last day the pull covered: the month's last day, or yesterday for the month in progress. */
	@Column(name = "through_date")
	private LocalDate through;

	@Column(name = "attempted_at", nullable = false)
	private LocalDateTime attemptedAt;

	public MonthImport() {}

	public MonthImport(LocalDate monthStart, StatsImport.Status status, String message, Integer rowCount,
			LocalDate through, LocalDateTime attemptedAt) {
		this.monthStart = monthStart;
		this.status = status;
		this.message = message;
		this.rowCount = rowCount;
		this.through = through;
		this.attemptedAt = attemptedAt;
	}

	public LocalDate getMonthStart() { return monthStart; }
	public StatsImport.Status getStatus() { return status; }
	public String getMessage() { return message; }
	public Integer getRowCount() { return rowCount; }
	public LocalDate getThrough() { return through; }
	public LocalDateTime getAttemptedAt() { return attemptedAt; }
}
