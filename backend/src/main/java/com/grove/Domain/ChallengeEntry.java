package com.grove.Domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/** One person in a challenge, including the one who made it. */
@Entity
@Table(name = "challenge_entries", indexes = @Index(name = "ix_challenge_entry_challenge", columnList = "challenge_id"))
public class ChallengeEntry {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "challenge_id", nullable = false)
	private Long challengeId;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	/** Null until they answer; false when they turned it down or left. */
	private Boolean accepted;

	/** Whether they're told when they and someone else trade places. */
	@Column(name = "tell_changes", nullable = false)
	private boolean tellChanges = true;

	/** Their points at the last check, to see who passed whom. Null before the first one. */
	private Integer score;

	protected ChallengeEntry() {}

	public ChallengeEntry(Long challengeId, Long userId, Boolean accepted) {
		this.challengeId = challengeId;
		this.userId = userId;
		this.accepted = accepted;
	}

	public Long getId() { return id; }
	public Long getChallengeId() { return challengeId; }
	public Long getUserId() { return userId; }

	public Boolean getAccepted() { return accepted; }
	public void setAccepted(Boolean accepted) { this.accepted = accepted; }
	public boolean isIn() { return Boolean.TRUE.equals(accepted); }

	public boolean isTellChanges() { return tellChanges; }
	public void setTellChanges(boolean tellChanges) { this.tellChanges = tellChanges; }

	public Integer getScore() { return score; }
	public void setScore(Integer score) { this.score = score; }
}
