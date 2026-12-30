package com.grove.Domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** The schedule template's private note about one employee, such as the days they prefer. */
@Entity
@Table(name = "schedule_template_notes")
public class TemplateNote {

	@Id
	@Column(name = "user_id")
	private Long userId;

	@Column(nullable = false, length = 500)
	private String note;

	public TemplateNote() {}

	public TemplateNote(Long userId, String note) {
		this.userId = userId;
		this.note = note;
	}

	public Long getUserId() { return userId; }
	public String getNote() { return note; }
}
