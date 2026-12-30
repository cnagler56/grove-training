package com.grove.Domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** The schedule template's usual manager on duty for one day of the week. */
@Entity
@Table(name = "schedule_template_mods")
public class TemplateMod {

	/** Days after the week's Saturday: 0 is Saturday, 6 is Friday. */
	@Id
	@Column(name = "day_index")
	private Integer day;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	public TemplateMod() {}

	public TemplateMod(Integer day, Long userId) {
		this.day = day;
		this.userId = userId;
	}

	public Integer getDay() { return day; }
	public Long getUserId() { return userId; }
}
