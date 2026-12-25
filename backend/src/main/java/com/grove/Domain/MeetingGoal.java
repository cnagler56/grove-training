package com.grove.Domain;

import java.math.BigDecimal;
import java.time.LocalDate;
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
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/** A weekly number a manager and an employee agreed on in a meeting, to reach by a date. The employee sees it. */
@Entity
@Table(name = "meeting_goals", indexes = @Index(name = "ix_meeting_goal_employee", columnList = "employee_id"))
public class MeetingGoal {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "employee_id", nullable = false)
	private Long employeeId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(length = 30, nullable = false)
	private GoalMeasure measure;

	/** For a Saturday to Friday week. */
	@Column(nullable = false, precision = 10, scale = 2)
	private BigDecimal target;

	@Column(name = "set_on", nullable = false)
	private LocalDate setOn;

	/** The last day it counts. */
	@Column(name = "reach_by", nullable = false)
	private LocalDate reachBy;

	@Column(name = "set_by", nullable = false)
	private Long setBy;

	/** The day a manager stopped it early; null otherwise. */
	@Column(name = "stopped_on")
	private LocalDate stoppedOn;

	@Column(name = "created_at")
	private LocalDateTime createdAt;

	public Long getId() { return id; }

	public Long getEmployeeId() { return employeeId; }
	public void setEmployeeId(Long v) { this.employeeId = v; }

	public GoalMeasure getMeasure() { return measure; }
	public void setMeasure(GoalMeasure v) { this.measure = v; }

	public BigDecimal getTarget() { return target; }
	public void setTarget(BigDecimal v) { this.target = v; }

	public LocalDate getSetOn() { return setOn; }
	public void setSetOn(LocalDate v) { this.setOn = v; }

	public LocalDate getReachBy() { return reachBy; }
	public void setReachBy(LocalDate v) { this.reachBy = v; }

	public Long getSetBy() { return setBy; }
	public void setSetBy(Long v) { this.setBy = v; }

	public LocalDate getStoppedOn() { return stoppedOn; }
	public void setStoppedOn(LocalDate v) { this.stoppedOn = v; }

	public LocalDateTime getCreatedAt() { return createdAt; }
	public void setCreatedAt(LocalDateTime v) { this.createdAt = v; }

	public boolean isCurrent(LocalDate today) {
		return stoppedOn == null && !reachBy.isBefore(today);
	}
}
