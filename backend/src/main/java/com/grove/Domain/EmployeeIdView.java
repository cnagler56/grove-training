package com.grove.Domain;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/** A record that someone looked at an employee's full SSN, passport, or license number. Never holds the number. */
@Entity
@Table(name = "employee_id_views", indexes = @Index(name = "ix_employee_id_view_user", columnList = "user_id"))
public class EmployeeIdView {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** Whose number it was. */
	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Column(name = "viewer_id", nullable = false)
	private Long viewerId;

	@Column(name = "field_name", nullable = false, length = 40)
	private String field;

	@Column(name = "viewed_at", nullable = false)
	private LocalDateTime viewedAt;

	public EmployeeIdView() {}

	public EmployeeIdView(Long userId, Long viewerId, String field, LocalDateTime viewedAt) {
		this.userId = userId;
		this.viewerId = viewerId;
		this.field = field;
		this.viewedAt = viewedAt;
	}

	public Long getId() { return id; }
	public Long getUserId() { return userId; }
	public Long getViewerId() { return viewerId; }
	public String getField() { return field; }
	public LocalDateTime getViewedAt() { return viewedAt; }
}
