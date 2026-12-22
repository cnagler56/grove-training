package com.grove.Domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * One employee's numbers for one calendar month (the 1st through the last day, or
 * through yesterday for the month in progress), pulled from the same Salon Ultimate
 * reports as {@link WeeklyStat}. Feeds the monthly leaderboards. Tips aren't kept:
 * the leaderboards never show them.
 */
@Entity
@Table(name = "monthly_stats",
	uniqueConstraints = @UniqueConstraint(name = "uk_monthly_stat_month_name", columnNames = {"month_start", "su_name"}))
public class MonthlyStat {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** The 1st of the month. */
	@Column(name = "month_start", nullable = false)
	private LocalDate monthStart;

	@Column(name = "su_name", nullable = false, length = 120)
	private String suName;

	@Column(name = "floor_hours", precision = 8, scale = 2)
	private BigDecimal floorHours;

	@Column(name = "off_floor_hours", precision = 8, scale = 2)
	private BigDecimal offFloorHours;

	@Column(name = "service_sales", precision = 12, scale = 2)
	private BigDecimal serviceSales;

	@Column(name = "net_service_sales", precision = 12, scale = 2)
	private BigDecimal netServiceSales;

	@Column(name = "retail_sales", precision = 12, scale = 2)
	private BigDecimal retailSales;

	@Column(name = "product_per_guest", precision = 8, scale = 2)
	private BigDecimal productPerGuest;

	private Integer services;
	private Integer clients;
	private Integer colors;
	private Integer treatments;
	private Integer waxes;

	@Column(name = "imported_at")
	private LocalDateTime importedAt;

	public Long getId() { return id; }

	public LocalDate getMonthStart() { return monthStart; }
	public void setMonthStart(LocalDate monthStart) { this.monthStart = monthStart; }

	public String getSuName() { return suName; }
	public void setSuName(String suName) { this.suName = suName; }

	public BigDecimal getFloorHours() { return floorHours; }
	public void setFloorHours(BigDecimal floorHours) { this.floorHours = floorHours; }

	public BigDecimal getOffFloorHours() { return offFloorHours; }
	public void setOffFloorHours(BigDecimal offFloorHours) { this.offFloorHours = offFloorHours; }

	public BigDecimal getServiceSales() { return serviceSales; }
	public void setServiceSales(BigDecimal serviceSales) { this.serviceSales = serviceSales; }

	public BigDecimal getNetServiceSales() { return netServiceSales; }
	public void setNetServiceSales(BigDecimal netServiceSales) { this.netServiceSales = netServiceSales; }

	public BigDecimal getRetailSales() { return retailSales; }
	public void setRetailSales(BigDecimal retailSales) { this.retailSales = retailSales; }

	public BigDecimal getProductPerGuest() { return productPerGuest; }
	public void setProductPerGuest(BigDecimal productPerGuest) { this.productPerGuest = productPerGuest; }

	public Integer getServices() { return services; }
	public void setServices(Integer services) { this.services = services; }

	public Integer getClients() { return clients; }
	public void setClients(Integer clients) { this.clients = clients; }

	public Integer getColors() { return colors; }
	public void setColors(Integer colors) { this.colors = colors; }

	public Integer getTreatments() { return treatments; }
	public void setTreatments(Integer treatments) { this.treatments = treatments; }

	public Integer getWaxes() { return waxes; }
	public void setWaxes(Integer waxes) { this.waxes = waxes; }

	public LocalDateTime getImportedAt() { return importedAt; }
	public void setImportedAt(LocalDateTime importedAt) { this.importedAt = importedAt; }

	/**
	 * The same numbers as a stand-in week (never saved), so the monthly boards
	 * figure per hour and PPH exactly the way the weekly ones do.
	 */
	public WeeklyStat asWeek() {
		WeeklyStat s = new WeeklyStat();
		s.setWeekStart(monthStart);
		s.setSuName(suName);
		s.setFloorHours(floorHours);
		s.setOffFloorHours(offFloorHours);
		s.setServiceSales(serviceSales);
		s.setNetServiceSales(netServiceSales);
		s.setRetailSales(retailSales);
		s.setProductPerGuest(productPerGuest);
		s.setServices(services);
		s.setClients(clients);
		s.setColors(colors);
		s.setTreatments(treatments);
		s.setWaxes(waxes);
		return s;
	}
}
