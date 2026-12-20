package com.grove.Domain;

import java.time.LocalDate;

/** How often a manager meets with an employee. */
public enum MeetingFrequency {
	WEEKLY, MONTHLY;

	/** When the next meeting is due after one on {@code date}. */
	public LocalDate after(LocalDate date) {
		return this == WEEKLY ? date.plusWeeks(1) : date.plusMonths(1);
	}
}
