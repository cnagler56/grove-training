package com.grove.Domain;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One stylist's day: their different clients (Salon Ultimate's Service History) and how many
 * of those clients' phone numbers used the iVision kiosk that day. No names or numbers of
 * clients are kept.
 */
@Entity
@Table(name = "kiosk_stylist_days")
public class KioskStylistDay {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "kiosk_date", nullable = false)
	private LocalDate date;

	/** The stylist's name in Salon Ultimate. */
	@Column(nullable = false)
	private String stylist;

	private Integer clients;

	@Column(name = "checked_in")
	private Integer checkedIn;

	public KioskStylistDay() {}

	public KioskStylistDay(LocalDate date, String stylist, int clients, int checkedIn) {
		this.date = date;
		this.stylist = stylist;
		this.clients = clients;
		this.checkedIn = checkedIn;
	}

	public Long getId() { return id; }
	public LocalDate getDate() { return date; }
	public String getStylist() { return stylist; }
	public Integer getClients() { return clients; }
	public Integer getCheckedIn() { return checkedIn; }
}
