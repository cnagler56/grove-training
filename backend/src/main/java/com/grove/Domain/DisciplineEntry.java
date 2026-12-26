package com.grove.Domain;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/** One warning or other discipline in someone's log. */
@Entity
@Table(name = "discipline_log", indexes = @Index(name = "idx_discipline_user", columnList = "user_id"))
public class DisciplineEntry {

	public enum Type {
		VERBAL("Verbal warning"), WRITTEN("Written warning"), FINAL("Final warning"), SUSPENSION("Suspension"), OTHER("Other");

		private final String label;

		Type(String label) { this.label = label; }

		public String label() { return label; }
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Column(name = "entry_date", nullable = false)
	private LocalDate date;

	/** A {@link Type} by name, kept as plain text so more can be added later. */
	@Column(name = "entry_type", nullable = false, length = 40)
	private String type;

	@Column(name = "entry_note", nullable = false, length = 2000)
	private String note;

	@Column(name = "created_by")
	private Long createdBy;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	public DisciplineEntry() {}

	public DisciplineEntry(Long userId, LocalDate date, Type type, String note, Long createdBy, LocalDateTime createdAt) {
		this.userId = userId;
		this.date = date;
		this.type = type.name();
		this.note = note;
		this.createdBy = createdBy;
		this.createdAt = createdAt;
	}

	public Long getId() { return id; }
	public Long getUserId() { return userId; }
	public LocalDate getDate() { return date; }
	public Type getType() { return Type.valueOf(type); }
	public String getNote() { return note; }
	public Long getCreatedBy() { return createdBy; }
	public LocalDateTime getCreatedAt() { return createdAt; }
}
