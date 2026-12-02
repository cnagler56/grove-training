package com.grove.Domain;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * An ad on the calendar: where it ran (the medium, like "Valpak mailer"), the
 * day it goes out, the day its offers expire, and the offers themselves.
 */
@Entity
@Table(name = "marketing_items")
public class MarketingItem {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 100)
	private String medium;

	/** The day the ad goes out. */
	@Column(name = "start_date", nullable = false)
	private LocalDate startDate;

	/** The last day its offers are good. */
	@Column(name = "end_date", nullable = false)
	private LocalDate endDate;

	@Column(length = 2000)
	private String offers;

	/** The strip's color, one of MarketingService.COLORS. */
	@Column(length = 20)
	private String color;

	@Column(name = "created_by")
	private Long createdBy;

	@Column(name = "created_at")
	private LocalDateTime createdAt;

	public MarketingItem() {}

	public Long getId() { return id; }

	public String getMedium() { return medium; }
	public void setMedium(String medium) { this.medium = medium; }

	public LocalDate getStartDate() { return startDate; }
	public void setStartDate(LocalDate startDate) { this.startDate = startDate; }

	public LocalDate getEndDate() { return endDate; }
	public void setEndDate(LocalDate endDate) { this.endDate = endDate; }

	public String getOffers() { return offers; }
	public void setOffers(String offers) { this.offers = offers; }

	public String getColor() { return color; }
	public void setColor(String color) { this.color = color; }

	public Long getCreatedBy() { return createdBy; }
	public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }

	public LocalDateTime getCreatedAt() { return createdAt; }
	public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
