package com.grove.Domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One payroll's totals for the whole salon, copied from ADP by the owner. Totals only:
 * nothing about any one person.
 */
@Entity
@Table(name = "payroll_costs")
public class PayrollCost {

	@Id
	@Column(name = "check_date")
	private LocalDate checkDate;

	/** What the payroll took in all: ADP's "Cash required" (pay, tips, all payroll taxes, retirement plan). */
	@Column(nullable = false, precision = 10, scale = 2)
	private BigDecimal total;

	/** The part of the total that is clients' tips, which the salon only passes on. */
	@Column(nullable = false, precision = 10, scale = 2)
	private BigDecimal tips;

	@Column(name = "updated_at")
	private LocalDateTime updatedAt;

	public LocalDate getCheckDate() { return checkDate; }
	public void setCheckDate(LocalDate checkDate) { this.checkDate = checkDate; }
	public BigDecimal getTotal() { return total; }
	public void setTotal(BigDecimal total) { this.total = total; }
	public BigDecimal getTips() { return tips; }
	public void setTips(BigDecimal tips) { this.tips = tips; }
	public LocalDateTime getUpdatedAt() { return updatedAt; }
	public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
