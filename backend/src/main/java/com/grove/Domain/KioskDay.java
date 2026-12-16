package com.grove.Domain;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One day at the iVision check-in kiosk: how many different people used it (by phone number),
 * for the check-in rate against Salon Ultimate's clients that day. Phone numbers aren't kept.
 */
@Entity
@Table(name = "kiosk_days")
public class KioskDay {

	@Id
	@Column(name = "kiosk_date")
	private LocalDate date;

	/** Different phone numbers that checked in, joined, or redeemed at the kiosk. */
	private Integer visitors;

	/** Every kiosk entry, repeats included. */
	private Integer entries;

	/** Coupons redeemed at the kiosk. */
	private Integer redemptions;

	@Column(name = "pulled_at")
	private LocalDateTime pulledAt;

	/** When check-ins by stylist were worked out for this day (after the day's kiosk pull). */
	@Column(name = "stylists_pulled_at")
	private LocalDateTime stylistsPulledAt;

	public KioskDay() {}

	public KioskDay(LocalDate date) {
		this.date = date;
	}

	public LocalDate getDate() { return date; }

	public Integer getVisitors() { return visitors; }
	public void setVisitors(Integer visitors) { this.visitors = visitors; }

	public Integer getEntries() { return entries; }
	public void setEntries(Integer entries) { this.entries = entries; }

	public Integer getRedemptions() { return redemptions; }
	public void setRedemptions(Integer redemptions) { this.redemptions = redemptions; }

	public LocalDateTime getPulledAt() { return pulledAt; }
	public void setPulledAt(LocalDateTime pulledAt) { this.pulledAt = pulledAt; }

	public LocalDateTime getStylistsPulledAt() { return stylistsPulledAt; }
	public void setStylistsPulledAt(LocalDateTime stylistsPulledAt) { this.stylistsPulledAt = stylistsPulledAt; }
}
