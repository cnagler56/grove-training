package com.grove.Domain;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * One employee's numbers for one day, kept from the pull after closing so a goal can show the
 * week so far. Keyed by their Salon Ultimate name, like {@link WeeklyStat}. No pay or tips.
 */
@Entity
@Table(name = "daily_stats",
	uniqueConstraints = @UniqueConstraint(name = "uk_daily_stat_date_name", columnNames = {"sales_date", "su_name"}))
public class DailyStat {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "sales_date", nullable = false)
	private LocalDate date;

	@Column(name = "su_name", nullable = false, length = 120)
	private String suName;

	@Column(name = "floor_hours", precision = 8, scale = 2)
	private BigDecimal floorHours;

	/** Before discounts. */
	@Column(name = "service_sales", precision = 10, scale = 2)
	private BigDecimal serviceSales;

	/** After discounts. */
	@Column(name = "net_service_sales", precision = 10, scale = 2)
	private BigDecimal netServiceSales;

	@Column(name = "retail_sales", precision = 10, scale = 2)
	private BigDecimal retailSales;

	/** These four are null when Salon Ultimate's report for them couldn't be read that day. */
	private Integer clients;

	private Integer colors;

	private Integer treatments;

	private Integer waxes;

	protected DailyStat() {}

	public DailyStat(LocalDate date, String suName) {
		this.date = date;
		this.suName = suName;
	}

	public Long getId() { return id; }
	public LocalDate getDate() { return date; }
	public String getSuName() { return suName; }

	public BigDecimal getFloorHours() { return floorHours; }
	public void setFloorHours(BigDecimal v) { this.floorHours = v; }

	public BigDecimal getServiceSales() { return serviceSales; }
	public void setServiceSales(BigDecimal v) { this.serviceSales = v; }

	public BigDecimal getNetServiceSales() { return netServiceSales; }
	public void setNetServiceSales(BigDecimal v) { this.netServiceSales = v; }

	public BigDecimal getRetailSales() { return retailSales; }
	public void setRetailSales(BigDecimal v) { this.retailSales = v; }

	public Integer getClients() { return clients; }
	public void setClients(Integer v) { this.clients = v; }

	public Integer getColors() { return colors; }
	public void setColors(Integer v) { this.colors = v; }

	public Integer getTreatments() { return treatments; }
	public void setTreatments(Integer v) { this.treatments = v; }

	public Integer getWaxes() { return waxes; }
	public void setWaxes(Integer v) { this.waxes = v; }
}
