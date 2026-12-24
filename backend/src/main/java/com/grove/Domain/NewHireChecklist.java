package com.grove.Domain;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A stylist's new hire checklist: that they have one, and its written parts. What's checked is in {@link ChecklistMark}. */
@Entity
@Table(name = "new_hire_checklists")
public class NewHireChecklist {

	@Id
	@Column(name = "user_id")
	private Long userId;

	@Column(name = "started_at", nullable = false)
	private LocalDateTime startedAt;

	/** In person and online classes they've taken. */
	@Column(name = "classes_text", length = 4000)
	private String classes;

	@Column(name = "notes_text", length = 4000)
	private String notes;

	public NewHireChecklist() {}

	public NewHireChecklist(Long userId, LocalDateTime startedAt) {
		this.userId = userId;
		this.startedAt = startedAt;
	}

	public Long getUserId() { return userId; }
	public LocalDateTime getStartedAt() { return startedAt; }
	public String getClasses() { return classes; }
	public void setClasses(String classes) { this.classes = classes; }
	public String getNotes() { return notes; }
	public void setNotes(String notes) { this.notes = notes; }
}
