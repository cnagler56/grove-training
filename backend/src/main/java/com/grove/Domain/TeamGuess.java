package com.grove.Domain;

import java.time.LocalDateTime;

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

/** Who one person thinks comes out on top for one question about a year. */
@Entity
@Table(name = "team_guesses",
	uniqueConstraints = @UniqueConstraint(name = "uk_team_guess", columnNames = {"guess_year", "user_id", "question"}))
public class TeamGuess {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "guess_year", nullable = false)
	private Integer year;

	/** Who guessed. */
	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(length = 30, nullable = false)
	private GuessQuestion question;

	/** Who they picked. */
	@Column(name = "picked_id", nullable = false)
	private Long pickedId;

	@Column(name = "created_at")
	private LocalDateTime createdAt;

	public TeamGuess() {}

	public TeamGuess(Integer year, Long userId, GuessQuestion question, Long pickedId, LocalDateTime createdAt) {
		this.year = year;
		this.userId = userId;
		this.question = question;
		this.pickedId = pickedId;
		this.createdAt = createdAt;
	}

	public Long getId() { return id; }
	public Integer getYear() { return year; }
	public Long getUserId() { return userId; }
	public GuessQuestion getQuestion() { return question; }
	public Long getPickedId() { return pickedId; }
	public LocalDateTime getCreatedAt() { return createdAt; }
}
