package com.grove.Domain;

import java.time.LocalDateTime;

import org.hibernate.annotations.DynamicUpdate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

/**
 * What an employee filled out when they started (or the owner entered for them):
 * personal information, emergency contact, favorite things, and hiring terms.
 * One row per person, keyed by their user id. Each section is a small JSON object of
 * the fields in EmployeeInfoFields. Name, phone, birthday, and hire date stay on
 * {@link User}, so there's only one copy of them.
 *
 * SSN, passport, and license numbers are never collected here; employees give those to ADP.
 */
@Entity
@Table(name = "employee_info")
@DynamicUpdate
public class EmployeeInfo {

	@Id
	@Column(name = "user_id")
	private Long userId;

	@Lob @Column(name = "personal_json", length = 1_000_000)
	private String personal;
	@Lob @Column(name = "emergency_json", length = 1_000_000)
	private String emergency;
	@Lob @Column(name = "favorites_json", length = 1_000_000)
	private String favorites;
	@Lob @Column(name = "hiring_json", length = 1_000_000)
	private String hiring;

	/** When each section was finished; null = not yet. */
	@Column(name = "personal_done_at")
	private LocalDateTime personalDoneAt;
	@Column(name = "emergency_done_at")
	private LocalDateTime emergencyDoneAt;
	@Column(name = "favorites_done_at")
	private LocalDateTime favoritesDoneAt;

	/** Set for new hires added with a private link. Only a hash of the link is kept. */
	@Column(name = "invited_at")
	private LocalDateTime invitedAt;
	@Column(name = "invite_hash", length = 64)
	private String inviteHash;
	@Column(name = "invite_expires_at")
	private LocalDateTime inviteExpiresAt;
	@Column(name = "invite_accepted_at")
	private LocalDateTime inviteAcceptedAt;

	/** When an existing employee was asked to fill this out. */
	@Column(name = "requested_at")
	private LocalDateTime requestedAt;

	/** When the hiring terms were last sent to them to sign. */
	@Column(name = "terms_sent_at")
	private LocalDateTime termsSentAt;
	@Column(name = "signed_at")
	private LocalDateTime signedAt;
	@Column(name = "signed_name", length = 200)
	private String signedName;
	/** Exactly what they signed, kept even if the terms change later. */
	@Lob @Column(name = "signed_terms_json", length = 1_000_000)
	private String signedTerms;

	/** When an owner sent their invite from ADP, which emails them a link to set up payroll. */
	@Column(name = "adp_sent_at")
	private LocalDateTime adpSentAt;
	/** Their own link from ADP, when the owner has it to paste in. */
	@Column(name = "adp_link", length = 2000)
	private String adpLink;
	/** When they said they found ADP's email, or opened the link here. */
	@Column(name = "adp_got_at")
	private LocalDateTime adpGotAt;
	/** When they (or an owner) said their ADP setup is finished, and who said it. */
	@Column(name = "adp_done_at")
	private LocalDateTime adpDoneAt;
	@Column(name = "adp_done_by")
	private Long adpDoneBy;

	public EmployeeInfo() {}
	public EmployeeInfo(Long userId) { this.userId = userId; }

	public Long getUserId() { return userId; }
	public String getPersonal() { return personal; }
	public void setPersonal(String v) { this.personal = v; }
	public String getEmergency() { return emergency; }
	public void setEmergency(String v) { this.emergency = v; }
	public String getFavorites() { return favorites; }
	public void setFavorites(String v) { this.favorites = v; }
	public String getHiring() { return hiring; }
	public void setHiring(String v) { this.hiring = v; }
	public LocalDateTime getPersonalDoneAt() { return personalDoneAt; }
	public void setPersonalDoneAt(LocalDateTime v) { this.personalDoneAt = v; }
	public LocalDateTime getEmergencyDoneAt() { return emergencyDoneAt; }
	public void setEmergencyDoneAt(LocalDateTime v) { this.emergencyDoneAt = v; }
	public LocalDateTime getFavoritesDoneAt() { return favoritesDoneAt; }
	public void setFavoritesDoneAt(LocalDateTime v) { this.favoritesDoneAt = v; }
	public LocalDateTime getInvitedAt() { return invitedAt; }
	public void setInvitedAt(LocalDateTime v) { this.invitedAt = v; }
	public String getInviteHash() { return inviteHash; }
	public void setInviteHash(String v) { this.inviteHash = v; }
	public LocalDateTime getInviteExpiresAt() { return inviteExpiresAt; }
	public void setInviteExpiresAt(LocalDateTime v) { this.inviteExpiresAt = v; }
	public LocalDateTime getInviteAcceptedAt() { return inviteAcceptedAt; }
	public void setInviteAcceptedAt(LocalDateTime v) { this.inviteAcceptedAt = v; }
	public LocalDateTime getRequestedAt() { return requestedAt; }
	public void setRequestedAt(LocalDateTime v) { this.requestedAt = v; }
	public LocalDateTime getTermsSentAt() { return termsSentAt; }
	public void setTermsSentAt(LocalDateTime v) { this.termsSentAt = v; }
	public LocalDateTime getSignedAt() { return signedAt; }
	public void setSignedAt(LocalDateTime v) { this.signedAt = v; }
	public String getSignedName() { return signedName; }
	public void setSignedName(String v) { this.signedName = v; }
	public String getSignedTerms() { return signedTerms; }
	public void setSignedTerms(String v) { this.signedTerms = v; }
	public LocalDateTime getAdpSentAt() { return adpSentAt; }
	public void setAdpSentAt(LocalDateTime v) { this.adpSentAt = v; }
	public String getAdpLink() { return adpLink; }
	public void setAdpLink(String v) { this.adpLink = v; }
	public LocalDateTime getAdpGotAt() { return adpGotAt; }
	public void setAdpGotAt(LocalDateTime v) { this.adpGotAt = v; }
	public LocalDateTime getAdpDoneAt() { return adpDoneAt; }
	public void setAdpDoneAt(LocalDateTime v) { this.adpDoneAt = v; }
	public Long getAdpDoneBy() { return adpDoneBy; }
	public void setAdpDoneBy(Long v) { this.adpDoneBy = v; }
}
