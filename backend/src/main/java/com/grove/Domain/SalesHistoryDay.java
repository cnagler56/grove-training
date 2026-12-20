package com.grove.Domain;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One past day's sales from Salon Ultimate's "Daily Sales Summary", as far back as it goes,
 * for the owner's best days. Days without sales aren't kept.
 */
@Entity
@Table(name = "sales_history")
public class SalesHistoryDay {

	@Id
	@Column(name = "sales_date")
	private LocalDate date;

	/** Services after discounts. */
	@Column(name = "service_sales", nullable = false, precision = 10, scale = 2)
	private BigDecimal serviceSales;

	@Column(name = "retail_sales", nullable = false, precision = 10, scale = 2)
	private BigDecimal retailSales;

	/** Services plus retail, kept so the database can rank the days. */
	@Column(nullable = false, precision = 10, scale = 2)
	private BigDecimal total;

	public SalesHistoryDay() {}

	public SalesHistoryDay(LocalDate date, BigDecimal serviceSales, BigDecimal retailSales) {
		this.date = date;
		this.serviceSales = serviceSales;
		this.retailSales = retailSales;
		this.total = serviceSales.add(retailSales);
	}

	public LocalDate getDate() { return date; }
	public BigDecimal getServiceSales() { return serviceSales; }
	public BigDecimal getRetailSales() { return retailSales; }
	public BigDecimal getTotal() { return total; }
}
