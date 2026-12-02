package com.grove.Domain;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

/** A page's editable content as JSON, e.g. the public home page ("home"). */
@Entity
@Table(name = "site_content")
public class SiteContent {

	@Id
	@Column(name = "content_key", length = 50)
	private String key;

	@Lob
	@Column(name = "content_json", nullable = false, length = 1_000_000)
	private String json;

	@Column(name = "updated_at")
	private LocalDateTime updatedAt;

	/** Who last saved it; null for the starting content. */
	@Column(name = "updated_by")
	private Long updatedBy;

	public SiteContent() {}

	public SiteContent(String key, String json) {
		this.key = key;
		this.json = json;
	}

	public String getKey() { return key; }
	public void setKey(String key) { this.key = key; }

	public String getJson() { return json; }
	public void setJson(String json) { this.json = json; }

	public LocalDateTime getUpdatedAt() { return updatedAt; }
	public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

	public Long getUpdatedBy() { return updatedBy; }
	public void setUpdatedBy(Long updatedBy) { this.updatedBy = updatedBy; }
}
