package com.grove.Domain;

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
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * One person's usual entry for one day of the week: a shift, or RO. The schedule
 * editor fills a week in from these. At most one per person per day.
 */
@Entity
@Table(name = "schedule_template_shifts",
	uniqueConstraints = @UniqueConstraint(name = "uk_template_shift_user_day", columnNames = {"user_id", "day_index"}))
public class TemplateShift {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	/** Days after the week's Saturday: 0 is Saturday, 6 is Friday. */
	@Column(name = "day_index", nullable = false)
	private int day;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private ShiftType type;

	/** Null for RO. */
	@Column(name = "start_time")
	private LocalTime start;

	@Column(name = "end_time")
	private LocalTime end;

	@Column(length = 100)
	private String note;

	public TemplateShift() {}

	public TemplateShift(Long userId, int day, ShiftType type, LocalTime start, LocalTime end, String note) {
		this.userId = userId;
		this.day = day;
		this.type = type;
		this.start = start;
		this.end = end;
		this.note = note;
	}

	public Long getUserId() { return userId; }
	public int getDay() { return day; }
	public ShiftType getType() { return type; }
	public LocalTime getStart() { return start; }
	public LocalTime getEnd() { return end; }
	public String getNote() { return note; }
}
