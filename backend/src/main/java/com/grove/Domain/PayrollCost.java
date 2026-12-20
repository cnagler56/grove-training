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

	/**
	 * What the payroll took in all: ADP's "Cash required" (pay, all payroll taxes, retirement plan).
	 * Tips aren't in it: they're paid out daily in the salon, and ADP only counts them for taxes.
	 */
	@Column(nullable = false, precision = 10, scale = 2)
	private BigDecimal total;

	/** Not used. The live table was made with this required column, so it's still filled in. */
	@Column(nullable = false, precision = 10, scale = 2)
	private BigDecimal tips = BigDecimal.ZERO;

	@Column(name = "updated_at")
	private LocalDateTime updatedAt;

	public LocalDate getCheckDate() { return checkDate; }
	public void setCheckDate(LocalDate checkDate) { this.checkDate = checkDate; }
	public BigDecimal getTotal() { return total; }
	public void setTotal(BigDecimal total) { this.total = total; }
	public LocalDateTime getUpdatedAt() { return updatedAt; }
	public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
