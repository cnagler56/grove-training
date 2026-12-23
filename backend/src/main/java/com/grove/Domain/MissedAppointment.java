package com.grove.Domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/**
 * One visit a client missed, from Salon Ultimate: a no-show (marked on the appointment
 * book) or a cancellation made less than 4 hours before the appointment (from the
 * Appointment Audits report). One row per visit, however many services it had.
 */
@Entity
@Table(name = "missed_appointments", indexes = {
	@Index(name = "idx_missed_appt_date", columnList = "appt_date"),
	@Index(name = "idx_missed_client", columnList = "client_id") })
public class MissedAppointment {

	public enum Kind { NO_SHOW, LATE_CANCEL }

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(length = 20, nullable = false)
	private Kind kind;

	/** Salon Ultimate's client id. */
	@Column(name = "client_id", nullable = false)
	private Long clientId;

	@Column(name = "client_name", length = 200, nullable = false)
	private String clientName;

	@Column(name = "appt_date", nullable = false)
	private LocalDate apptDate;

	@Column(name = "appt_time")
	private LocalTime apptTime;

	@Column(length = 200)
	private String stylist;

	@Column(length = 500)
	private String services;

	/** What the visit was booked for (no-shows; the audit doesn't give prices). */
	@Column(name = "booked_value", precision = 10, scale = 2)
	private BigDecimal value;

	/** When the cancellation was made (late cancellations only). */
	@Column(name = "cancelled_at")
	private LocalDateTime cancelledAt;

	/** Minutes between the cancellation and the appointment; negative = after it should have started. */
	@Column(name = "notice_minutes")
	private Integer noticeMinutes;

	/** Cancelled through online booking rather than by someone at the salon. */
	@Column(nullable = false)
	private boolean online;

	public MissedAppointment() {}

	public MissedAppointment(Kind kind, Long clientId, String clientName, LocalDate apptDate, LocalTime apptTime,
			String stylist, String services, BigDecimal value, LocalDateTime cancelledAt, Integer noticeMinutes, boolean online) {
		this.kind = kind;
		this.clientId = clientId;
		this.clientName = clientName;
		this.apptDate = apptDate;
		this.apptTime = apptTime;
		this.stylist = stylist;
		this.services = services;
		this.value = value;
		this.cancelledAt = cancelledAt;
		this.noticeMinutes = noticeMinutes;
		this.online = online;
	}

	public Long getId() { return id; }
	public Kind getKind() { return kind; }
	public Long getClientId() { return clientId; }
	public String getClientName() { return clientName; }
	public LocalDate getApptDate() { return apptDate; }
	public LocalTime getApptTime() { return apptTime; }
	public String getStylist() { return stylist; }
	public String getServices() { return services; }
	public BigDecimal getValue() { return value; }
	public LocalDateTime getCancelledAt() { return cancelledAt; }
	public Integer getNoticeMinutes() { return noticeMinutes; }
	public boolean isOnline() { return online; }
}
