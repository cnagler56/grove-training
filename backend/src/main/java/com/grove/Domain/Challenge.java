package com.grove.Domain;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One employee challenging others on one or more goal items between two dates. */
@Entity
@Table(name = "challenges")
public class Challenge {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "created_by", nullable = false)
	private Long createdBy;

	/** {@link GoalMeasure} names with commas between, in the order they're shown. */
	@Column(name = "measures", nullable = false, length = 200)
	private String measures;

	@Column(name = "start_date", nullable = false)
	private LocalDate startDate;

	@Column(name = "end_date", nullable = false)
	private LocalDate endDate;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	/** Set once the final places went out. */
	@Column(name = "finished_at")
	private LocalDateTime finishedAt;

	protected Challenge() {}

	public Challenge(Long createdBy, List<GoalMeasure> measures, LocalDate startDate, LocalDate endDate, LocalDateTime createdAt) {
		this.createdBy = createdBy;
		this.measures = measures.stream().map(Enum::name).collect(Collectors.joining(","));
		this.startDate = startDate;
		this.endDate = endDate;
		this.createdAt = createdAt;
	}

	public Long getId() { return id; }
	public Long getCreatedBy() { return createdBy; }
	public List<GoalMeasure> getMeasures() { return Arrays.stream(measures.split(",")).map(GoalMeasure::valueOf).toList(); }
	public LocalDate getStartDate() { return startDate; }
	public LocalDate getEndDate() { return endDate; }
	public LocalDateTime getCreatedAt() { return createdAt; }

	public LocalDateTime getFinishedAt() { return finishedAt; }
	public void setFinishedAt(LocalDateTime finishedAt) { this.finishedAt = finishedAt; }
}
