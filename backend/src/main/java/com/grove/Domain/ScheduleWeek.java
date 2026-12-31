package com.grove.Domain;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Whether a schedule week (Saturday through Friday) has been posted for staff.
 * Until it's posted, only owners and general managers can see its shifts.
 */
@Entity
@Table(name = "schedule_weeks")
public class ScheduleWeek {

	/** Always a Saturday. */
	@Id
	@Column(name = "week_start")
	private LocalDate weekStart;

	@Column(nullable = false)
	private boolean published;

	@Column(name = "published_at")
	private LocalDateTime publishedAt;

	@Column(name = "updated_at")
	private LocalDateTime updatedAt;

	// Review: whoever built the week submits it to the other roles, who each sign off
	// (see ScheduleSignOff). Null until it's submitted. Kept once posted.
	@Column(name = "submitted_by")
	private Long submittedBy;

	@Column(name = "submitted_at")
	private LocalDateTime submittedAt;

	/** Why a reviewer sent the week back; cleared when it's sent again or posted. */
	@Column(name = "return_note", length = 500)
	private String returnNote;

	@Column(name = "returned_by")
	private Long returnedBy;

	/** When to post it on its own, in the salon's time. Null unless someone picked a time. */
	@Column(name = "post_at")
	private LocalDateTime postAt;

	/** Who picked that time. */
	@Column(name = "post_by")
	private Long postBy;

	/** User ids taken off this week's list, with commas between. Null when no one is. */
	@Column(name = "removed_people", length = 1000)
	private String removedPeople;

	public Set<Long> getRemovedPeople() {
		if (removedPeople == null || removedPeople.isBlank()) return Set.of();
		return Arrays.stream(removedPeople.split(",")).map(Long::valueOf).collect(Collectors.toSet());
	}

	public void setRemovedPeople(Set<Long> ids) {
		removedPeople = ids.isEmpty() ? null : ids.stream().sorted().map(String::valueOf).collect(Collectors.joining(","));
	}

	/** Submitted, and not posted yet. */
	public boolean isPending() { return !published && submittedBy != null; }

	public Long getSubmittedBy() { return submittedBy; }
	public void setSubmittedBy(Long submittedBy) { this.submittedBy = submittedBy; }

	public LocalDateTime getSubmittedAt() { return submittedAt; }
	public void setSubmittedAt(LocalDateTime submittedAt) { this.submittedAt = submittedAt; }

	public String getReturnNote() { return returnNote; }
	public void setReturnNote(String returnNote) { this.returnNote = returnNote; }

	public Long getReturnedBy() { return returnedBy; }
	public void setReturnedBy(Long returnedBy) { this.returnedBy = returnedBy; }

	public LocalDateTime getPostAt() { return postAt; }
	public Long getPostBy() { return postBy; }

	/** Post on its own at this time, or (null) don't. */
	public void postLater(LocalDateTime at, Long by) {
		postAt = at;
		postBy = at == null ? null : by;
	}

	/** Back to a plain draft: not submitted. Keeps any send-back note unless told otherwise. */
	public void clearSubmission() {
		submittedBy = null;
		submittedAt = null;
		postLater(null, null);
	}

	public LocalDate getWeekStart() { return weekStart; }
	public void setWeekStart(LocalDate weekStart) { this.weekStart = weekStart; }

	public boolean isPublished() { return published; }
	public void setPublished(boolean published) { this.published = published; }

	public LocalDateTime getPublishedAt() { return publishedAt; }
	public void setPublishedAt(LocalDateTime publishedAt) { this.publishedAt = publishedAt; }

	public LocalDateTime getUpdatedAt() { return updatedAt; }
	public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
