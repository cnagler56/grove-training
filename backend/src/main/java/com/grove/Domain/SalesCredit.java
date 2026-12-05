package com.grove.Domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/**
 * A service the owner credits to a stylist that Salon Ultimate didn't record, e.g. the owner's own
 * haircut that wasn't rung up. It counts toward that Saturday-to-Friday week's sales for pay (PPH)
 * and the leaderboards. Keyed to the stylist by their name as Salon Ultimate shows it.
 */
@Entity
@Table(name = "sales_credits", indexes = @Index(name = "ix_sales_credit_week", columnList = "week_start"))
public class SalesCredit {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "su_name", nullable = false, length = 120)
	private String suName;

	/** The day of the service. */
	@Column(name = "service_date", nullable = false)
	private LocalDate date;

	/** The Saturday that starts the week it counts toward. */
	@Column(name = "week_start", nullable = false)
	private LocalDate weekStart;

	@Column(nullable = false, precision = 10, scale = 2)
	private BigDecimal amount;

	@Column(length = 200)
	private String note;

	@Column(name = "created_by")
	private Long createdBy;

	@Column(name = "created_at")
	private LocalDateTime createdAt;

	public Long getId() { return id; }
	public String getSuName() { return suName; }
	public void setSuName(String suName) { this.suName = suName; }
	public LocalDate getDate() { return date; }
	public void setDate(LocalDate date) { this.date = date; }
	public LocalDate getWeekStart() { return weekStart; }
	public void setWeekStart(LocalDate weekStart) { this.weekStart = weekStart; }
	public BigDecimal getAmount() { return amount; }
	public void setAmount(BigDecimal amount) { this.amount = amount; }
	public String getNote() { return note; }
	public void setNote(String note) { this.note = note; }
	public Long getCreatedBy() { return createdBy; }
	public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }
	public LocalDateTime getCreatedAt() { return createdAt; }
	public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
