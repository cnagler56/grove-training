package com.grove.Domain;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/** One box a manager checked on a stylist's new hire checklist. Unchecking removes it. */
@Entity
@Table(name = "checklist_marks",
	uniqueConstraints = @UniqueConstraint(name = "uk_checklist_mark", columnNames = {"user_id", "item_key"}))
public class ChecklistMark {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	/** From NewHireChecklistItems, like "paper.i9" or "cut.fade:training". */
	@Column(name = "item_key", nullable = false, length = 80)
	private String itemKey;

	@Column(name = "marked_by")
	private Long markedBy;

	@Column(name = "marked_at", nullable = false)
	private LocalDateTime markedAt;

	public ChecklistMark() {}

	public ChecklistMark(Long userId, String itemKey, Long markedBy, LocalDateTime markedAt) {
		this.userId = userId;
		this.itemKey = itemKey;
		this.markedBy = markedBy;
		this.markedAt = markedAt;
	}

	public Long getId() { return id; }
	public Long getUserId() { return userId; }
	public String getItemKey() { return itemKey; }
	public Long getMarkedBy() { return markedBy; }
	public LocalDateTime getMarkedAt() { return markedAt; }
}
