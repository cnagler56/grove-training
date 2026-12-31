package com.grove.Domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Request/response shapes for the video and team APIs. */
public final class Dtos {

	private Dtos() {}

	/** A video as listed in the library, with whether the viewer has watched it. */
	public record VideoSummary(
		Long id,
		String title,
		String description,
		String category,
		VideoSource source,
		VideoStatus status,
		Integer durationSeconds,
		String thumbnailUrl,
		boolean completed,
		LocalDateTime createdAt,
		/** Shown only to assigned people (managers always see it). */
		boolean assignedOnly,
		/** The viewer is one of the people it's assigned to. */
		boolean assignedToMe) {}

	/** Who can see a video: everyone on staff, or only {@code userIds}. */
	public record VideoAudience(boolean everyone, List<Long> userIds) {}

	/** One video plus a short-lived signed player URL (null until READY). */
	public record VideoDetail(VideoSummary video, String embedUrl) {}

	/** Admin create/edit body. */
	public record VideoRequest(String title, String description, String category) {}

	/** Admin adds a YouTube, Instagram, or TikTok video by link instead of uploading a file. */
	public record VideoLinkRequest(String url, String title, String description, String category) {}

	/**
	 * What the browser needs to upload a file straight to Bunny over TUS, so the
	 * video bytes never pass through our server.
	 */
	public record UploadTicket(
		Long videoId,
		String endpoint,
		String libraryId,
		String bunnyVideoId,
		long expires,
		String signature) {}

	/** Who has / hasn't watched a video (admin). */
	public record CompletionReport(Long videoId, List<CompletionRow> employees) {}

	public record CompletionRow(Long userId, String name, String email, LocalDateTime completedAt) {}

	/** An employee on the Employee info pages. */
	public record TeamMember(
		Long userId,
		String firstName,
		String lastName,
		String email,
		String phone,
		LocalDate hireDate,
		LocalDate birthday,
		Role role,
		boolean active,
		LocalDateTime disabledAt,
		/** Off the schedule since this date (time off); null = on the schedule. */
		LocalDate inactiveSince,
		/** Name as Salon Ultimate shows it; links their weekly numbers. */
		String salonUltimateName,
		long videosCompleted,
		LocalDateTime createdAt) {}

	/** Manager edit of an employee's details. Email is also their sign-in. */
	public record EmployeeDetails(
		String firstName,
		String lastName,
		String email,
		String phone,
		LocalDate hireDate,
		LocalDate birthday) {}

	/** {@code inactive}: true takes them off the schedule (time off), false puts them back. */
	public record TeamMemberUpdate(Boolean active, Role role, Boolean inactive) {}

	/** An owner adding someone directly (instead of them signing up with the team code). */
	public record NewEmployee(
		String firstName,
		String lastName,
		String email,
		String phone,
		LocalDate hireDate,
		LocalDate birthday,
		Role role,
		String password) {}

	public record PasswordReset(String password) {}

	public record PasswordChange(String currentPassword, String newPassword) {}

	/** What the public /apply form sends. {@code website} is a honeypot: real people leave it empty. */
	public record ApplicationRequest(
		String firstName,
		String lastName,
		String email,
		String phone,
		String position,
		Boolean licensed,
		String licenseNumber,
		Integer yearsExperience,
		String availability,
		String portfolio,
		String message,
		String website) {}

	/** Owner's changes to an application. */
	public record ApplicationUpdate(ApplicationStatus status, String ownerNotes) {}

	/** One shift as shown on a schedule. */
	public record ShiftView(
		Long id,
		Long userId,
		String name,
		Role role,
		LocalDate date,
		/** WORK, or REQUESTED_OFF ("RO", no times). */
		ShiftType type,
		LocalTime start,
		LocalTime end,
		String note) {}

	/**
	 * A Saturday-to-Friday week. Unposted weeks show staff no shifts. The roster
	 * is the Name column: everyone in a scheduled role, receptionists last.
	 */
	public record WeekSchedule(
		LocalDate weekStart,
		LocalDate weekEnd,
		boolean published,
		LocalDateTime publishedAt,
		/** DRAFT, PENDING (submitted, not posted yet), or POSTED. */
		String state,
		/** Viewer can build/save this week (always false for a posted week unless they can approve). */
		boolean canEdit,
		/** Viewer can post (once it's reviewed), take down, and change posted weeks. */
		boolean canApprove,
		String submittedByName,
		LocalDateTime submittedAt,
		/** Note from a reviewer who sent the week back, shown to builders. */
		String returnNote,
		String returnedByName,
		/** The other roles that have to say it looks good before it can be posted (for builders). */
		List<WeekReview> reviews,
		/** Submitted, and it's this viewer's turn to say it looks good. */
		boolean canSignOff,
		/** Submitted by someone else, so this viewer can send it back with comments. */
		boolean canSendBack,
		/** This viewer can post it now. */
		boolean canPost,
		/** When it posts on its own (salon time), if someone picked a time. Only sent to builders. */
		LocalDateTime postAt,
		String postByName,
		List<RosterEntry> roster,
		List<ShiftView> shifts,
		/** Every day this week someone is approved off (also merged into shifts as RO where the day is empty). */
		List<TimeOffDay> timeOff,
		/** Private notes by employee id. Only sent to people who can build or approve the schedule. */
		Map<Long, String> builderNotes,
		/** The manager on duty for each day that has one (the MOD row). */
		List<ModDay> managersOnDuty,
		/** Who can be picked as manager on duty (only for people who can edit this week). */
		List<Person> modChoices,
		/** People on the roster who were taken off this week's list. Only sent to builders. */
		List<Long> removed) {}

	/** One row of the schedule. {@code active=false} only for a former employee with shifts that week. */
	public record RosterEntry(Long userId, String name, Role role, boolean active) {}

	/** One cell from the schedule editor. {@code type} null means WORK; REQUESTED_OFF ignores the times. */
	public record ShiftInput(Long userId, LocalDate date, ShiftType type, LocalTime start, LocalTime end, String note) {}

	/** The manager on duty (MOD) for one day. */
	public record ModDay(LocalDate date, Long userId, String name) {}

	/** One day's manager on duty from the editor. A day left out (or with no userId) has none. */
	public record ModInput(LocalDate date, Long userId) {}

	/** The whole week from the editor; replaces whatever was saved before. */
	/** {@code notes}: private notes by employee id. Left out, the saved notes stay as they are. */
	/** {@code managersOnDuty}: the MOD row. Left out, the saved managers on duty stay as they are. */
	/** {@code removed}: people taken off this week's list. Left out, that stays as it is. */
	public record WeekSave(List<ShiftInput> shifts, Map<Long, String> notes, List<ModInput> managersOnDuty, List<Long> removed) {}

	/**
	 * The salon's usual week, which the schedule editor fills weeks in from. {@code day} is
	 * days after the week's Saturday: 0 is Saturday, 6 is Friday.
	 */
	public record ScheduleTemplate(List<RosterEntry> roster, List<TemplateShiftDay> shifts, Map<Long, String> notes,
		List<TemplateModDay> managersOnDuty, List<Person> modChoices, List<Long> removed) {}

	public record TemplateShiftDay(Long userId, Integer day, ShiftType type, LocalTime start, LocalTime end, String note) {}

	public record TemplateModDay(Integer day, Long userId) {}

	/** The whole template from its editor; replaces whatever was saved before. */
	public record TemplateSave(List<TemplateShiftDay> shifts, Map<Long, String> notes, List<TemplateModDay> managersOnDuty,
		List<Long> removed) {}

	public record WeekPublish(boolean published) {}

	/** When to post on its own, in the salon's time. Null cancels it. */
	public record WeekPostAt(LocalDateTime postAt) {}

	/** What the signed-in person can do with the schedule (drives tabs and buttons). */
	public record MyPermissions(boolean viewSchedule, boolean editSchedule, boolean approveSchedule, boolean approveTimeOff, boolean postUpdates,
		boolean payrollNotes, boolean salesCredits, boolean viewPayroll, boolean viewGoals, boolean callIns, boolean conversations, boolean viewMarketing, boolean manageMarketing,
		boolean viewLoyalty, boolean lookUpClients, boolean viewMissed, boolean viewBestDays,
		boolean viewFavorites, boolean viewPersonalInfo, boolean viewHiringTerms, boolean employmentRecords) {}

	/** Starting a Team board post. {@code withPhotos}: photos follow, so the text may be blank. */
	public record TeamPostInput(String body, boolean withPhotos) {}

	public record TeamCommentInput(String body) {}

	/** A device's push subscription, from the browser. */
	public record PushSubscribeInput(String endpoint, String p256dh, String auth) {}

	public record PushUnsubscribeInput(String endpoint) {}

	/** What a push service answered to a test: status 0 means it couldn't be reached. */
	public record PushTestResult(String service, int status, String answer) {}

	public record TeamPinInput(boolean pinned) {}

	public record TeamCommentView(Long id, String authorName, String body, LocalDateTime createdAt, boolean canDelete) {}

	public record TeamPostView(
		Long id,
		String authorName,
		String body,
		boolean pinned,
		LocalDateTime createdAt,
		List<Long> imageIds,
		int likes,
		boolean likedByMe,
		List<TeamCommentView> comments,
		boolean canDelete) {}

	public record TeamFeed(List<TeamPostView> posts, boolean hasMore) {}

	/** What an employee sends to ask for days off. {@code endDate} is the last day off. */
	public record TimeOffInput(LocalDate startDate, LocalDate endDate, String note) {}

	/** The employee's answer to a request that was sent back: the dates they want now, and a reply. */
	public record TimeOffResend(LocalDate startDate, LocalDate endDate, String reply) {}

	/** An approver's answer. Required when sending a request back. */
	public record TimeOffDecision(String message) {}

	/** A time off request. {@code status} is PENDING, APPROVED, or SENT_BACK. */
	public record TimeOffView(
		Long id,
		Long userId,
		String name,
		LocalDate startDate,
		LocalDate endDate,
		String note,
		String status,
		String responseNote,
		String decidedByName,
		LocalDateTime decidedAt,
		LocalDateTime createdAt,
		/** The employee cleared the answer from their Home page. */
		boolean dismissed,
		/** Each role whose yes it needs, owner first, and who gave it. Empty for ones answered before both were needed. */
		List<TimeOffApproval> approvals,
		/** This viewer's yes is still needed. */
		boolean canApprove,
		/** This viewer can send it back, or undo it once approved. */
		boolean canSendBack,
		/** This viewer can read and add internal notes: owners and general managers, never on their own request. */
		boolean canNote,
		/** Internal notes, oldest first. Always empty for anyone who can't read them. */
		List<TimeOffNoteView> internalNotes,
		/** Everything said between the employee and the people answering, oldest first. */
		List<TimeOffMessageView> messages) {}

	/** One message on a request. {@code text} or {@code datesChange} can be null, not both; {@code at} is null on old ones. */
	public record TimeOffMessageView(String author, boolean mine, boolean fromEmployee, String text, String datesChange, LocalDateTime at) {}

	/** One internal note on a time off request. {@code mine}: the viewer wrote it, so they can delete it. */
	public record TimeOffNoteView(Long id, String author, String text, LocalDateTime at, boolean mine) {}

	/** One role's yes to a time off request; name and at are null until they give it. */
	public record TimeOffApproval(String role, String roleLabel, String name, LocalDateTime at) {}

	/** A day no one can ask for off, with the reason staff see. */
	public record BlackoutView(LocalDate date, String note) {}

	/** Setting a blackout's reason (optional). */
	public record BlackoutInput(String note) {}

	/** One day on the owner's business card. total is null until the day is saved (BLOCKED or FAILED). */
	public record DailySalesDay(
		LocalDate date,
		/** OK, BLOCKED (a timecard was open), or FAILED. */
		String status,
		String message,
		/** Saved, and someone worked. */
		boolean open,
		/** Services after discounts plus retail. */
		BigDecimal total,
		BigDecimal netServiceSales,
		BigDecimal retailSales,
		BigDecimal tips,
		Integer clients,
		Integer services,
		Integer staffWorked) {}

	/** The owner's Home page card: the last 30 days, the latest open day, and this month's projection. */
	public record DailySalesView(
		/** False when the server has no Salon Ultimate sign-in. */
		boolean configured,
		/** When today's numbers are pulled (30 minutes after closing). */
		LocalDateTime todayPullsAt,
		List<DailySalesDay> days,
		DailySalesDay latest,
		/** Today's pull, once it has run; null before then. */
		DailySalesDay today,
		BigDecimal monthToDate,
		int openDaysSoFar,
		BigDecimal averagePerOpenDay,
		int openDaysInMonth,
		BigDecimal projectedMonth,
		/** The same weekday 52 weeks before each chart day (364 days back), for comparison. */
		List<DailySalesDay> yearAgo,
		/** The latest finished week's pull (payroll and leaderboards), so an open timecard shows; null before it's tried. */
		StatsImportView week) {}

	/** A note on one day of the calendar. */
	public record DayNote(LocalDate date, String text) {}

	/** The time off calendar for some dates: blacked-out days, waiting or approved time off that touches them, and notes on days. */
	public record TimeOffCalendar(LocalDate from, LocalDate to, List<BlackoutView> blackouts, List<TimeOffView> timeOff,
		List<DayNote> notes) {}

	/** What managers and up see: waiting requests, approved time off still to come, and the last 30 days' sent-back ones. */
	public record TimeOffQueue(List<TimeOffView> waiting, List<TimeOffView> approved, List<TimeOffView> sentBack) {}

	/** What an employee sends to ask for paid time off. */
	public record VacationPayInput(BigDecimal hours, LocalDate checkDate) {}

	/** A paid time off request. {@code status} is PENDING, APPROVED, or SENT_BACK. */
	public record VacationPayView(
		Long id,
		Long userId,
		String name,
		BigDecimal hours,
		LocalDate checkDate,
		String status,
		String responseNote,
		String decidedByName,
		LocalDateTime decidedAt,
		LocalDateTime createdAt,
		/** Set once the hours are entered into payroll. */
		String finishedByName,
		LocalDateTime finishedAt) {}

	/** What an owner sees: requests waiting on them, and approved ones not yet paid. */
	public record VacationPayQueue(List<VacationPayView> waiting, List<VacationPayView> approved) {}

	/** A day someone is approved off, on the week it falls in. */
	public record TimeOffDay(Long userId, String name, LocalDate date) {}

	/** One permission on the owner's Settings page and the roles that have it. */
	public record PermissionRule(Permission permission, String label, String description, List<Role> roles) {}

	/** Owner's changes: permission name → roles. */
	public record PermissionUpdate(java.util.Map<Permission, List<Role>> roles) {}

	/** Someone the schedule can be sent to for approval. */
	public record Person(Long userId, String name, Role role) {}

	/** A week waiting for the viewer's approval (Home page card). */
	/** {@code ready}: everyone has said it looks good, so it's waiting to be posted, not reviewed. */
	public record PendingWeek(LocalDate weekStart, String submittedByName, LocalDateTime submittedAt, boolean ready) {}

	/** One role's review of a submitted week. {@code signedByName} is null until someone in it says it looks good. */
	public record WeekReview(Role role, String roleLabel, String signedByName, LocalDateTime signedAt) {}

	public record WeekSendBack(String note) {}

	/**
	 * A birthday or work anniversary. {@code years} is set for anniversaries only;
	 * ages are never shared.
	 */
	public record Celebration(Long userId, String name, String kind, LocalDate date, Integer years) {}

	/** Today's celebrations (everyone on staff) and the next week's (managers and up). */
	/** {@code upcomingUntil}: the last day {@code upcoming} covers, the end of next month. */
	public record Celebrations(LocalDate today, List<Celebration> todays, List<Celebration> upcoming, LocalDate upcomingUntil) {}

	/** Whether uploads are wired up — the admin page shows setup help when false. */
	public record AdminStatus(boolean bunnyConfigured, boolean signupOpen) {}
	/** One week of someone's numbers. {@code serviceSalesPerHour} is figured like payroll's PPH: (after-discount sales + 20% of discounts) ÷ floor hours (null with no hours). */
	public record StatLine(
		LocalDate weekStart,
		BigDecimal serviceSales,
		BigDecimal netServiceSales,
		BigDecimal retailSales,
		BigDecimal productPerGuest,
		BigDecimal floorHours,
		BigDecimal offFloorHours,
		BigDecimal serviceSalesPerHour,
		/** Production per hour as payroll figures it: (after-discount sales + 20% of discounts) ÷ floor hours. */
		BigDecimal pph,
		/** That week's hourly rate from the pay matrix and their code. Only ever sent to the employee themselves. */
		BigDecimal payRate,
		/** The rest are also only for the employee themselves (null elsewhere, or for weeks pulled before tips were saved). */
		BigDecimal tips,
		/** Tips ÷ floor hours. */
		BigDecimal tipsPerHour,
		/** Pay rate + tips per hour. */
		BigDecimal totalPerHour,
		/** Services done and clients seen that week (null for weeks pulled before these were saved). */
		Integer services,
		Integer clients,
		/** Color, treatment, and waxing services (null for weeks pulled before these were saved). */
		Integer colors,
		Integer treatments,
		Integer waxes) {}

	/** The whole team's services by type for one week. */
	public record TeamServiceWeek(LocalDate weekStart, Long colors, Long treatments, Long waxes) {}

	/** How the last pull of a week went. */
	public record StatsImportView(LocalDate weekStart, String status, String message, Integer rowCount, LocalDateTime attemptedAt) {}

	/** The signed-in person's own weeks, newest first. {@code linked=false}: no Salon Ultimate name set yet. */
	public record MyStats(boolean linked, String salonUltimateName, List<StatLine> weeks, List<TeamServiceWeek> teamWeeks) {}

	/** One person on the leaderboard. {@code userId} is null if no site account is linked to this name. */
	public record TeamStatRow(String suName, Long userId, String name, StatLine stats) {}

	/** Everyone's numbers for one week (managers and up). */
	public record TeamStats(
		LocalDate weekStart,
		/** The latest week that has finished (the one pulled automatically on Saturday). */
		LocalDate latestCompleteWeek,
		/** Every week with numbers, newest first. */
		List<LocalDate> weeks,
		boolean configured,
		StatsImportView lastImport,
		List<TeamStatRow> rows,
		List<TeamServiceWeek> teamWeeks) {}

	/** How the last pull of one month went; {@code through} is the last day it covered. */
	public record MonthImportView(LocalDate monthStart, String status, String message, Integer rowCount,
		LocalDate through, LocalDateTime attemptedAt) {}

	/**
	 * Everyone's numbers for one calendar month (managers and up). {@code through} is the
	 * last day the month can cover now (yesterday while it's in progress).
	 */
	public record MonthStats(LocalDate monthStart, LocalDate currentMonth, boolean configured,
		MonthImportView lastImport, LocalDate through, List<TeamStatRow> rows) {}

	/** A name from Salon Ultimate and who on the site it's linked to, for the Employee info page picker. */
	public record SalonUltimateName(String name, Long linkedUserId, String linkedTo) {}

	public record SalonUltimateLink(String name) {}

	/** A matrix step as it appears in the payroll skill's matrix.json. */
	public record PayMatrixEntry(BigDecimal pph, BigDecimal rate) {}


	/** The owner loading the skill's two files. {@code codes} is keyed "Last, First", like the file. */
	public record PayRulesUpload(List<PayMatrixEntry> matrix) {}


	/** What's loaded, for the owner's Settings page. */
	public record PayRules(List<PayMatrixEntry> matrix, BigDecimal minimumRate, BigDecimal receptionistRate,
		BigDecimal leadBump, BigDecimal leadProdBump, BigDecimal managerBump,
		List<PayPerson> people) {}

	/**
	 * Someone on the owner's pay table. {@code role} is their site role when linked (LEAD and MANAGER
	 * get a bump). {@code ownRate} is a base rate set just for them (null: they use {@code defaultRate},
	 * their role's). {@code paidRate} is their base plus any bump: the least they're paid an hour.
	 */
	public record PayPerson(String name, Role role, BigDecimal ownRate, BigDecimal defaultRate, BigDecimal paidRate,
		/** Null: their role decides (leads and managers). Otherwise NONE, LEAD, LEAD_PROD, MANAGER, or CUSTOM. */
		String bumpKind,
		/** What their bump comes to per hour. */
		BigDecimal bump) {}

	/** The owner choosing someone's bump: kind null or ROLE follows their role; CUSTOM uses amount. */
	public record PersonBumpInput(String name, String kind, BigDecimal amount) {}

	/** The owner setting one person's base rate; null puts them back on their role's default. */
	public record PayPersonInput(String name, BigDecimal baseRate) {}

	public record MinimumInput(BigDecimal amount) {}

	/** The owner setting the lead or manager bump. */
	/** The owner setting the amount of one kind of bump: LEAD, LEAD_PROD, or MANAGER. */
	public record BumpInput(String role, BigDecimal amount) {}

	/**
	 * One of the two weeks a check pays for, whether it's over (30 minutes after Friday's closing),
	 * and how its Salon Ultimate pull went (null: never pulled).
	 */
	public record PayrollWeek(LocalDate weekStart, boolean over, StatsImportView pull) {}

	/** Someone's numbers for one week, as the payroll skill reports them for ADP. */
	public record PayrollPayWeek(
		BigDecimal rate,
		BigDecimal pph,
		BigDecimal floorHours,
		BigDecimal offFloorHours,
		BigDecimal tips,
		BigDecimal retail,
		BigDecimal productPerGuest,
		BigDecimal commission,
		/** Services the owner credited that week (already in pph and rate); null for none. */
		BigDecimal credit) {}

	/** The owner crediting a stylist with a service Salon Ultimate didn't record. date picks the week. */
	public record SalesCreditInput(String suName, LocalDate date, BigDecimal amount, String note) {}

	/**
	 * One sales credit. {@code counted} is false while Salon Ultimate has no numbers for them that
	 * week yet; it counts as soon as the week is pulled.
	 */
	public record SalesCreditView(Long id, String suName, String name, LocalDate date, LocalDate weekStart,
		BigDecimal amount, String note, String createdByName, LocalDateTime createdAt, boolean counted) {}

	/** A pay period's sales credits, and who can be credited (everyone in either week's numbers). */
	public record SalesCredits(List<SalesCreditView> credits, List<String> people) {}

	/** One person on the payroll report. A week is null when they weren't in that week's report. */
	public record PayrollPayRow(
		String suName,
		/** "Last, First", like the skill. */
		String name,
		/** Their site role when linked; leads and managers get a bump. */
		Role role,
		/** Something to fix before trusting the rate, e.g. not linked to a site account; null when fine. */
		String problem,
		PayrollPayWeek week1,
		PayrollPayWeek week2) {}

	/** Hours and pay for a pay period, built from the two weeks pulled from Salon Ultimate. */
	public record PayrollReport(
		/** False until the owner loads the pay matrix on Settings; rates are blank until then. */
		boolean ratesLoaded,
		/** False when the server has no Salon Ultimate sign-in. */
		boolean salonUltimateConfigured,
		List<PayrollWeek> weeks,
		List<PayrollPayRow> rows,
		BigDecimal floorHours,
		BigDecimal offFloorHours,
		BigDecimal tips,
		BigDecimal commission) {}

	/** A pay period: the check date and the two Saturday-to-Friday weeks it pays for. */
	public record PayPeriod(LocalDate checkDate, LocalDate workStart, LocalDate workEnd) {}

	/** The pay periods to pick from, newest first, and the one to show by default. */
	public record PayPeriods(List<PayPeriod> periods, LocalDate defaultCheckDate) {}

	/** What someone enters on the Payroll notes tab. kind is ADDITION, DEDUCTION, BONUS, or COMMENT; amount is dollars. */
	public record PayrollNoteInput(Long userId, LocalDate checkDate, String kind, BigDecimal amount, String note) {}

	public record PayrollNoteView(
		Long id,
		Long userId,
		String name,
		LocalDate checkDate,
		String kind,
		BigDecimal amount,
		String note,
		String createdByName,
		LocalDateTime createdAt,
		String updatedByName,
		LocalDateTime updatedAt,
		/** NEW, ACKNOWLEDGED, or FINISHED (entered into payroll). */
		String status,
		String acknowledgedByName,
		LocalDateTime acknowledgedAt,
		String finishedByName,
		LocalDateTime finishedAt) {}

	/**
	 * One person on the ADP entry window: everything to enter for them this pay period. Hours come
	 * from Salon Ultimate; paid time off and notes from the site, matched through their linked
	 * Salon Ultimate name. A week is null when they weren't in that week's report.
	 */
	public record PayrollEntryPerson(
		/** "Last, First". */
		String name,
		Role role,
		String problem,
		PayrollPayWeek week1,
		PayrollPayWeek week2,
		BigDecimal ptoHours,
		BigDecimal pendingPtoHours,
		BigDecimal additions,
		BigDecimal deductions,
		/** Bonuses from payroll notes (the monthly bonus set on Settings isn't included). */
		BigDecimal bonuses,
		List<PayrollNoteView> notes) {}

	/** The ADP entry window for one pay period: everyone, in the same order as the payroll report. */
	public record PayrollEntry(PayPeriod period, boolean ratesLoaded, List<PayrollEntryPerson> people) {}

	/** One employee on the Payroll tab: their paid time off and notes for the period. */
	public record PayrollEmployee(
		Long userId,
		String name,
		BigDecimal ptoHours,
		BigDecimal pendingPtoHours,
		/** Each paid time off request on this check, so approved ones can be marked Finished. */
		List<PayrollPto> pto,
		BigDecimal additions,
		BigDecimal deductions,
		BigDecimal bonuses,
		List<PayrollNoteView> notes) {}

	/** Everything for one pay period on the Payroll tab. */
	public record PayrollSummary(
		PayPeriod period,
		List<PayrollEmployee> employees,
		BigDecimal ptoHours,
		BigDecimal additions,
		BigDecimal deductions,
		BigDecimal bonuses,
		int pendingPtoRequests,
		/** Notes not yet marked Finished. */
		int openNotes,
		/** Approved paid time off not yet marked Finished. */
		int openPto) {}

	/** One paid time off request on the Payroll tab. status is PENDING or APPROVED. */
	public record PayrollPto(Long id, BigDecimal hours, String status, String finishedByName, LocalDateTime finishedAt) {}

	/** The owner's ADP settings: the company code (ADP's IID) and each person's ADP details. */
	public record AdpSettings(String companyCode, List<AdpPersonView> people) {}

	/**
	 * One person's ADP details on Settings. {@code standardRate} is what their vacation and
	 * off-floor hours pay; their rate in ADP should match it, since imported hours use ADP's rate.
	 */
	public record AdpPersonView(String name, Role role, String employeeId, boolean salaried, BigDecimal monthlyBonus,
		BigDecimal standardRate) {}

	/** The owner changing one person's ADP details. A blank ID or a 0 bonus clears it. */
	public record AdpPersonInput(String name, String employeeId, Boolean salaried, BigDecimal monthlyBonus) {}

	public record AdpCompanyInput(String companyCode) {}

	/**
	 * One row of the ADP file: REG or VAC hours, or CASHTIP, COMM, or BON dollars. {@code week} is 1 or 2
	 * for a REG row (one row per week), null otherwise. ADP adds a person's REG rows together.
	 */
	public record AdpLine(String earningsCode, Integer week, BigDecimal hours, BigDecimal dollars) {}

	/**
	 * Something the file can't carry, to type into ADP by hand. kind is REGULAR or VACATION
	 * (hours at a rate), or ADDITION or DEDUCTION (dollars, with the payroll note).
	 */
	public record AdpHandLine(String kind, BigDecimal hours, BigDecimal rate, BigDecimal dollars, String note) {}

	/**
	 * One person in the ADP file. {@code adpRate} is the hourly rate ADP's review screen should show
	 * for them when the file has hours for them (null otherwise).
	 */
	public record AdpFilePerson(String name, String employeeId, boolean salaried, BigDecimal adpRate,
		List<AdpLine> lines, List<AdpHandLine> byHand) {}

	/**
	 * The ADP import file for one check, before downloading. The file can't be downloaded while
	 * there are {@code problems}; {@code notices} are worth reading but don't stop it.
	 */
	public record AdpFile(PayPeriod period, String companyCode, boolean lastCheckOfMonth, String fileName,
		List<String> problems, List<String> notices, List<AdpFilePerson> people,
		BigDecimal regularHours, BigDecimal vacationHours, BigDecimal tips, BigDecimal commission, BigDecimal bonus) {}
}
