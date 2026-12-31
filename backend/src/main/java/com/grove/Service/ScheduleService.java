package com.grove.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.grove.Domain.Dtos.ModDay;
import com.grove.Domain.Dtos.ModInput;
import com.grove.Domain.Dtos.PendingWeek;
import com.grove.Domain.Dtos.Person;
import com.grove.Domain.Dtos.RosterEntry;
import com.grove.Domain.Dtos.ShiftInput;
import com.grove.Domain.Dtos.ShiftView;
import com.grove.Domain.Dtos.TimeOffDay;
import com.grove.Domain.Dtos.WeekReview;
import com.grove.Domain.Dtos.WeekSchedule;
import com.grove.Domain.ManagerOnDuty;
import com.grove.Domain.NotificationKind;
import com.grove.Domain.Permission;
import com.grove.Domain.Role;
import com.grove.Domain.ScheduleNote;
import com.grove.Domain.ScheduleSignOff;
import com.grove.Domain.ScheduleWeek;
import com.grove.Domain.Shift;
import com.grove.Domain.ShiftType;
import com.grove.Domain.TimeOffRequest;
import com.grove.Domain.User;
import com.grove.Repository.ManagerOnDutyRepository;
import com.grove.Repository.ScheduleNoteRepository;
import com.grove.Repository.ScheduleSignOffRepository;
import com.grove.Repository.ScheduleWeekRepository;
import com.grove.Repository.ShiftRepository;
import com.grove.Repository.TimeOffRequestRepository;
import com.grove.Repository.UserRepository;

/**
 * The weekly salon schedule. Weeks run Saturday through Friday.
 *
 * Flow: a manager, general manager, or owner (EDIT_SCHEDULE) fills in a week and
 * submits the draft to the other two roles. One person in each says it looks good,
 * or sends it back with comments. Once both have, someone with APPROVE_SCHEDULE
 * (owners and general managers) can post it. Changing the week clears the reviews.
 * Staff only see posted weeks, and once a week is posted only people who can post
 * can change it. The owner decides which roles have each
 * permission on the Settings page.
 */
@Service
public class ScheduleService {

	private static final DayOfWeek WEEK_STARTS = DayOfWeek.SATURDAY;
	private static final DateTimeFormatter EMAIL_DATE = DateTimeFormatter.ofPattern("MMM d");
	private static final Logger log = LoggerFactory.getLogger(ScheduleService.class);
	private static final int MAX_NOTE = 500;
	/** The roles that go over each schedule. Whoever submits it stands for their own. */
	private static final List<Role> REVIEW_ROLES = List.of(Role.OWNER, Role.GENERAL_MANAGER, Role.MANAGER);

	private final ShiftRepository shifts;
	private final ScheduleWeekRepository weeks;
	private final UserRepository users;
	private final PermissionService perms;
	private final Mailer mailer;
	private final TimeOffRequestRepository timeOff;
	private final ScheduleNoteRepository notes;
	private final PushService push;
	private final ManagerOnDutyRepository mods;
	private final ManagerOnDutyService modRules;
	private final ScheduleSignOffRepository signOffs;
	private final ZoneId zone;

	public ScheduleService(ShiftRepository shifts, ScheduleWeekRepository weeks, UserRepository users,
			PermissionService perms, Mailer mailer, TimeOffRequestRepository timeOff, ScheduleNoteRepository notes,
			PushService push, ManagerOnDutyRepository mods, ManagerOnDutyService modRules,
			ScheduleSignOffRepository signOffs, @Value("${app.time-zone:America/Chicago}") String zone) {
		this.shifts = shifts;
		this.weeks = weeks;
		this.users = users;
		this.perms = perms;
		this.mailer = mailer;
		this.timeOff = timeOff;
		this.notes = notes;
		this.push = push;
		this.mods = mods;
		this.modRules = modRules;
		this.signOffs = signOffs;
		this.zone = ZoneId.of(zone);
	}

	/** The Saturday on or before {@code day}. */
	public static LocalDate weekStart(LocalDate day) {
		return day.with(TemporalAdjusters.previousOrSame(WEEK_STARTS));
	}

	public WeekSchedule week(User viewer, LocalDate anyDay) {
		LocalDate start = weekStart(anyDay);
		LocalDate end = start.plusDays(6);
		ScheduleWeek w = weeks.findById(start).orElse(null);
		boolean published = w != null && w.isPublished();
		boolean canApprove = perms.has(viewer, Permission.APPROVE_SCHEDULE);
		boolean canBuild = perms.has(viewer, Permission.EDIT_SCHEDULE);
		// Posted weeks are locked to people who can post.
		boolean canEdit = canApprove || (canBuild && !published);
		boolean seesDrafts = canApprove || canBuild;
		List<Shift> weekShifts = shifts.findByDateBetweenOrderByDateAscStartAsc(start, end);
		boolean visible = published || seesDrafts;
		List<RosterEntry> roster = roster(weekShifts);
		List<TimeOffDay> daysOff = visible ? approvedDaysOff(start, end, roster) : List.of();
		// Someone with a shift is always listed, whatever was removed before.
		Set<Long> withShifts = weekShifts.stream().map(Shift::getUserId).collect(Collectors.toSet());
		Set<Long> removed = w == null ? Set.of() : w.getRemovedPeople().stream()
			.filter(id -> !withShifts.contains(id) && roster.stream().anyMatch(r -> r.userId().equals(id))).collect(Collectors.toSet());
		List<ShiftView> list = visible ? withApprovedDays(toViews(weekShifts),
			daysOff.stream().filter(d -> !removed.contains(d.userId())).toList(), roster) : List.of();
		boolean pending = w != null && w.isPending();
		String state = published ? "POSTED" : pending ? "PENDING" : "DRAFT";
		List<WeekReview> reviews = seesDrafts && !published ? reviews(w, start, viewer) : List.of();
		return new WeekSchedule(start, end, published, w == null ? null : w.getPublishedAt(), state,
			canEdit, canApprove,
			w == null ? null : nameOf(w.getSubmittedBy()),
			w == null ? null : w.getSubmittedAt(),
			w == null ? null : w.getReturnNote(),
			w == null ? null : nameOf(w.getReturnedBy()),
			reviews, pending && canSignOff(w, viewer, reviews), pending && canSendBack(w, viewer),
			canApprove && !published && isReviewed(pending, reviews),
			seesDrafts && w != null ? w.getPostAt() : null,
			seesDrafts && w != null ? nameOf(w.getPostBy()) : null,
			roster, list, daysOff, seesDrafts ? builderNotes(start) : Map.of(),
			visible ? managersOnDuty(start, end) : List.of(),
			canEdit ? modRules.choices() : List.of(),
			seesDrafts ? removed.stream().sorted().toList() : List.of());
	}

	/** The MOD row: each day this week that has a manager on duty. */
	private List<ModDay> managersOnDuty(LocalDate start, LocalDate end) {
		List<ManagerOnDuty> days = mods.findByDateBetweenOrderByDateAsc(start, end);
		Map<Long, User> people = users.findAllById(days.stream().map(ManagerOnDuty::getUserId).distinct().toList())
			.stream().collect(Collectors.toMap(User::getUserId, Function.identity()));
		return days.stream().map(m -> {
			User u = people.get(m.getUserId());
			return new ModDay(m.getDate(), m.getUserId(), u == null ? "Former employee" : name(u));
		}).toList();
	}

	private Map<Long, String> builderNotes(LocalDate start) {
		return notes.findByWeekStart(start).stream().collect(Collectors.toMap(ScheduleNote::getUserId, ScheduleNote::getNote));
	}

	/** Every day this week that someone on the roster has approved time off. */
	private List<TimeOffDay> approvedDaysOff(LocalDate start, LocalDate end, List<RosterEntry> roster) {
		Map<Long, RosterEntry> people = roster.stream().collect(Collectors.toMap(RosterEntry::userId, Function.identity()));
		List<TimeOffDay> days = new java.util.ArrayList<>();
		for (TimeOffRequest r : timeOff.overlapping(List.of(TimeOffRequest.Status.APPROVED), start, end)) {
			RosterEntry person = people.get(r.getUserId());
			if (person == null) continue;
			for (LocalDate d = r.getStartDate().isBefore(start) ? start : r.getStartDate();
					!d.isAfter(end) && !d.isAfter(r.getEndDate()); d = d.plusDays(1)) {
				days.add(new TimeOffDay(person.userId(), person.name(), d));
			}
		}
		return days;
	}

	/**
	 * Approved days show as RO without anyone adding them. A day that already has
	 * an entry keeps it; the editor warns if that's a working shift.
	 */
	private List<ShiftView> withApprovedDays(List<ShiftView> list, List<TimeOffDay> daysOff, List<RosterEntry> roster) {
		Set<String> taken = list.stream().map(s -> s.userId() + "@" + s.date()).collect(Collectors.toSet());
		Map<Long, Role> roles = roster.stream().collect(Collectors.toMap(RosterEntry::userId, RosterEntry::role));
		List<ShiftView> merged = new java.util.ArrayList<>(list);
		for (TimeOffDay d : daysOff) {
			if (taken.contains(d.userId() + "@" + d.date())) continue;
			merged.add(new ShiftView(null, d.userId(), d.name(), roles.get(d.userId()), d.date(),
				ShiftType.REQUESTED_OFF, null, null, TimeOffService.APPROVED_NOTE));
		}
		return merged;
	}

	/**
	 * The Name column: every active stylist, lead, manager, and general manager
	 * (alphabetical), then receptionists. People marked inactive (time off) are
	 * left off. Plus anyone inactive or no longer on staff who still has shifts
	 * that week, so those weeks keep their history.
	 */
	private List<RosterEntry> roster(List<Shift> weekShifts) {
		Set<Long> withShifts = weekShifts.stream().map(Shift::getUserId).collect(Collectors.toSet());
		return users.findAll().stream()
			.filter(u -> (u.isActive() && u.getInactiveSince() == null && u.getRoles().isScheduled())
				|| withShifts.contains(u.getUserId()))
			.sorted(Comparator.comparing((User u) -> u.getRoles() == Role.RECEPTIONIST)
				.thenComparing(u -> name(u).toLowerCase()))
			.map(u -> new RosterEntry(u.getUserId(), name(u), u.getRoles(), u.isActive() && u.getRoles().isScheduled()))
			.toList();
	}

	private boolean canBuildOrPost(User u) {
		return perms.has(u, Permission.EDIT_SCHEDULE) || perms.has(u, Permission.APPROVE_SCHEDULE);
	}

	/** Everyone who can review a week submitted by {@code submitter}, by role. Their own role is left out. */
	private Map<Role, List<User>> reviewers(User submitter) {
		Map<Role, List<User>> byRole = new java.util.LinkedHashMap<>();
		List<User> all = users.findAll();
		for (Role role : REVIEW_ROLES) {
			if (submitter != null && submitter.getRoles() == role) continue;
			List<User> people = all.stream().filter(u -> u.getRoles() == role && canBuildOrPost(u)).toList();
			if (!people.isEmpty()) byRole.put(role, people);
		}
		return byRole;
	}

	/** Who has to say this week looks good, and who has. Before it's submitted, as if the viewer submitted it. */
	private List<WeekReview> reviews(ScheduleWeek w, LocalDate start, User viewer) {
		boolean submitted = w != null && w.getSubmittedBy() != null;
		User submitter = submitted ? users.findById(w.getSubmittedBy()).orElse(null) : viewer;
		Map<Role, ScheduleSignOff> signed = submitted
			? signOffs.findByWeekStart(start).stream().collect(Collectors.toMap(ScheduleSignOff::getRole, Function.identity()))
			: Map.of();
		return reviewers(submitter).keySet().stream().map(role -> {
			ScheduleSignOff s = signed.get(role);
			return new WeekReview(role, role.label(), s == null ? null : nameOf(s.getUserId()), s == null ? null : s.getSignedAt());
		}).toList();
	}

	private boolean canSignOff(ScheduleWeek w, User viewer, List<WeekReview> reviews) {
		return canBuildOrPost(viewer) && !viewer.getUserId().equals(w.getSubmittedBy())
			&& reviews.stream().anyMatch(r -> r.role() == viewer.getRoles() && r.signedByName() == null);
	}

	private boolean canSendBack(ScheduleWeek w, User viewer) {
		return canBuildOrPost(viewer) && !viewer.getUserId().equals(w.getSubmittedBy());
	}

	/** Submitted and everyone has signed off. With nobody else to review it, a draft can go straight up. */
	private static boolean isReviewed(boolean pending, List<WeekReview> reviews) {
		return (pending || reviews.isEmpty()) && reviews.stream().allMatch(r -> r.signedByName() != null);
	}

	/** The viewer's own shifts from {@code from} through {@code to}, from posted weeks only. */
	public List<ShiftView> mine(User viewer, LocalDate from, LocalDate to) {
		Set<LocalDate> posted = new HashSet<>();
		for (LocalDate s = weekStart(from); !s.isAfter(to); s = s.plusDays(7)) {
			LocalDate ws = s;
			weeks.findById(ws).filter(ScheduleWeek::isPublished).ifPresent(w -> posted.add(ws));
		}
		return toViews(shifts.findByUserIdAndDateBetweenOrderByDateAsc(viewer.getUserId(), from, to).stream()
			.filter(s -> posted.contains(weekStart(s.getDate())))
			.toList());
	}

	/** Submitted weeks this person can review now, or that are reviewed and ready for them to post (for the Home page). */
	public List<PendingWeek> waitingFor(User viewer) {
		if (!canBuildOrPost(viewer)) return List.of();
		boolean canPost = perms.has(viewer, Permission.APPROVE_SCHEDULE);
		List<PendingWeek> waiting = new java.util.ArrayList<>();
		for (ScheduleWeek w : weeks.findAll().stream().filter(ScheduleWeek::isPending)
				.sorted(Comparator.comparing(ScheduleWeek::getWeekStart)).toList()) {
			List<WeekReview> reviews = reviews(w, w.getWeekStart(), viewer);
			boolean ready = isReviewed(true, reviews);
			if (ready ? canPost && w.getPostAt() == null : canSignOff(w, viewer, reviews)) {
				waiting.add(new PendingWeek(w.getWeekStart(), nameOf(w.getSubmittedBy()), w.getSubmittedAt(), ready));
			}
		}
		return waiting;
	}

	/**
	 * Replace a whole week with what the editor sent, including the MOD row
	 * ({@code managersOnDuty} null leaves the saved managers on duty alone, and so does {@code removed}
	 * with who's off the list).
	 */
	@Transactional
	public WeekSchedule saveWeek(User editor, LocalDate start, List<ShiftInput> input, Map<Long, String> builderNotes,
			List<ModInput> managersOnDuty, List<Long> removed) {
		requireSaturday(start);
		ScheduleWeek existing = weeks.findById(start).orElse(null);
		boolean canApprove = perms.has(editor, Permission.APPROVE_SCHEDULE);
		if (!canApprove) {
			perms.require(editor, Permission.EDIT_SCHEDULE, "You don't have permission to build the schedule");
			if (existing != null && existing.isPublished()) {
				throw new ResponseStatusException(HttpStatus.FORBIDDEN,
					"This week is already posted. Only someone who can post the schedule can change it.");
			}
		}
		LocalDate end = start.plusDays(6);
		List<ShiftInput> list = input == null ? List.of() : input;

		Map<Long, User> staff = users.findAllById(list.stream().map(ShiftInput::userId).filter(id -> id != null).toList())
			.stream().collect(Collectors.toMap(User::getUserId, Function.identity()));
		Set<String> seen = new HashSet<>();
		for (ShiftInput s : list) {
			User u = s.userId() == null ? null : staff.get(s.userId());
			if (u == null || !u.isActive()) throw bad("One of the people on this schedule isn't an active employee");
			if (!u.getRoles().isScheduled()) {
				throw bad(name(u) + " is " + u.getRoles().label().toLowerCase() + ", and that role isn't on the schedule");
			}
			if (s.date() == null || s.date().isBefore(start) || s.date().isAfter(end)) {
				throw bad("Every shift has to fall between " + start + " and " + end);
			}
			if (s.type() != ShiftType.REQUESTED_OFF) {
				if (s.start() == null || s.end() == null) throw bad("Every shift needs a start and end time");
				if (!s.end().isAfter(s.start())) throw bad("A shift for " + name(u) + " ends before it starts");
			}
			if (!seen.add(s.userId() + "@" + s.date())) throw bad(name(u) + " has two shifts on " + s.date());
			if (s.note() != null && s.note().length() > 100) throw bad("Shift notes are limited to 100 characters");
		}
		Map<LocalDate, Long> modPicks = managersOnDuty == null ? null : checkManagersOnDuty(start, end, managersOnDuty);

		boolean changed = existing != null && existing.isPending() && isChange(start, end, list, modPicks);
		if (builderNotes != null) saveNotes(start, builderNotes);
		shifts.deleteByDateBetween(start, end);
		shifts.flush();
		for (ShiftInput s : list) {
			Shift shift = new Shift();
			shift.setUserId(s.userId());
			shift.setDate(s.date());
			boolean off = s.type() == ShiftType.REQUESTED_OFF;
			shift.setType(off ? ShiftType.REQUESTED_OFF : ShiftType.WORK);
			shift.setStart(off ? null : s.start());
			shift.setEnd(off ? null : s.end());
			shift.setNote(s.note() == null || s.note().isBlank() ? null : s.note().trim());
			shifts.save(shift);
		}
		if (modPicks != null) saveManagersOnDuty(start, end, modPicks);
		ScheduleWeek w = existing != null ? existing : newWeek(start);
		w.setUpdatedAt(LocalDateTime.now());
		if (removed != null) {
			Set<Long> off = users.findAllById(removed.stream().filter(java.util.Objects::nonNull).toList()).stream()
				.map(User::getUserId).filter(id -> !staff.containsKey(id)).collect(Collectors.toSet());
			w.setRemovedPeople(off);
		}
		Long scheduledBy = w.getPostBy();
		if (changed) w.postLater(null, null);
		weeks.save(w);
		if (changed) clearSignOffs(editor, start, scheduledBy);
		return week(editor, start);
	}

	/** Whoever built the (saved) week submits it to the other roles, who are told about it. */
	public WeekSchedule submit(User builder, LocalDate start) {
		requireSaturday(start);
		if (!canBuildOrPost(builder)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You don't have permission to build the schedule");
		}
		ScheduleWeek w = weeks.findById(start).orElseGet(() -> newWeek(start));
		if (w.isPublished()) throw bad("This week is already posted");
		if (w.isPending()) throw bad("This week is already submitted");
		signOffs.deleteAll(signOffs.findByWeekStart(start));
		w.setSubmittedBy(builder.getUserId());
		w.setSubmittedAt(LocalDateTime.now());
		w.setReturnNote(null);
		w.setReturnedBy(null);
		weeks.save(w);

		tell(reviewers(builder).values().stream().flatMap(List::stream).toList(), start, "Schedule to review",
			name(builder) + " submitted the schedule for the week of " + range(start)
				+ ". Say it looks good, or send it back with comments.");
		return week(builder, start);
	}

	/** One person signs off for their role. Once every role has, the people who can post it are told. */
	public WeekSchedule looksGood(User reviewer, LocalDate start) {
		requireSaturday(start);
		if (!canBuildOrPost(reviewer)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You don't have permission to review the schedule");
		}
		ScheduleWeek w = weeks.findById(start).filter(ScheduleWeek::isPending)
			.orElseThrow(() -> bad("This week isn't waiting for review"));
		if (!canSignOff(w, reviewer, reviews(w, start, reviewer))) throw bad("This week isn't waiting for your review");
		signOffs.save(new ScheduleSignOff(start, reviewer.getRoles(), reviewer.getUserId()));

		if (isReviewed(true, reviews(w, start, reviewer))) {
			tell(users.findAll().stream()
				.filter(u -> !u.getUserId().equals(reviewer.getUserId())
					&& (perms.has(u, Permission.APPROVE_SCHEDULE) || (u.isActive() && u.getUserId().equals(w.getSubmittedBy()))))
				.toList(), start, "Schedule ready to post",
				"Everyone says the week of " + range(start) + " looks good. It's ready to post.");
		}
		return week(reviewer, start);
	}

	/** Post a reviewed week for staff, or take it down. */
	public WeekSchedule setPublished(User approver, LocalDate start, boolean published) {
		requireSaturday(start);
		perms.require(approver, Permission.APPROVE_SCHEDULE, "Only people who can post the schedule can do that");
		ScheduleWeek w = weeks.findById(start).orElseGet(() -> newWeek(start));
		boolean newlyPosted = published && !w.isPublished();
		if (newlyPosted) requireReviewed(w, start, approver);
		return publish(w, approver, published, newlyPosted);
	}

	/** Pick a time for a reviewed week to post on its own, or (null) cancel it. */
	public WeekSchedule postLater(User approver, LocalDate start, LocalDateTime at) {
		requireSaturday(start);
		perms.require(approver, Permission.APPROVE_SCHEDULE, "Only people who can post the schedule can do that");
		ScheduleWeek w = weeks.findById(start).orElseGet(() -> newWeek(start));
		if (w.isPublished()) throw bad("This week is already posted");
		if (at != null) {
			requireReviewed(w, start, approver);
			if (!at.isAfter(LocalDateTime.now(zone))) throw bad("Pick a time that hasn't passed yet");
		}
		w.postLater(at, approver.getUserId());
		weeks.save(w);
		return week(approver, start);
	}

	/** Every minute: post the weeks whose picked time has come. */
	@Scheduled(cron = "0 * * * * *")
	public void postDue() {
		postDue(LocalDateTime.now(zone));
	}

	void postDue(LocalDateTime now) {
		for (ScheduleWeek w : weeks.findByPublishedFalseAndPostAtLessThanEqual(now)) {
			try {
				// A change or a send back cancels the time, so what's here is what everyone reviewed.
				User by = users.findById(w.getPostBy()).orElse(null);
				if (by != null) publish(w, by, true, true);
			} catch (Exception e) {
				log.warn("Posting the week of {} on its own failed", w.getWeekStart(), e);
			}
		}
	}

	private WeekSchedule publish(ScheduleWeek w, User approver, boolean published, boolean newlyPosted) {
		LocalDate start = w.getWeekStart();
		Long builderId = w.getSubmittedBy();
		w.setPublished(published);
		w.setPublishedAt(published ? LocalDateTime.now() : null);
		w.postLater(null, null);
		if (published) {
			// The submission and its reviews stay, so a week taken down can go back up.
			w.setReturnNote(null);
			w.setReturnedBy(null);
		}
		weeks.save(w);

		if (newlyPosted) {
			Set<Long> viewers = users.findAll().stream()
				.filter(u -> !u.getUserId().equals(approver.getUserId()) && perms.has(u, Permission.VIEW_SCHEDULE))
				.map(User::getUserId).collect(Collectors.toSet());
			push.notify(NotificationKind.SCHEDULE, viewers, "New schedule posted", "The week of " + range(start) + " is up.", "/schedule");
		}

		// Let the builder know their week went up.
		if (newlyPosted && builderId != null && !builderId.equals(approver.getUserId())) {
			users.findById(builderId).ifPresent(b -> mailer.send(List.of(b.getEmail()),
				"Schedule posted: week of " + range(start),
				name(approver) + " posted the schedule for the week of " + range(start) + "."));
		}
		return week(approver, start);
	}

	/** A reviewer returns a submitted week to whoever built it, with comments. */
	public WeekSchedule sendBack(User reviewer, LocalDate start, String note) {
		requireSaturday(start);
		if (!canBuildOrPost(reviewer)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You don't have permission to review the schedule");
		}
		ScheduleWeek w = weeks.findById(start).filter(ScheduleWeek::isPending)
			.orElseThrow(() -> bad("This week isn't waiting for review"));
		if (!canSendBack(w, reviewer)) throw bad("You submitted this week. Change it and save instead.");
		String trimmed = note == null ? "" : note.trim();
		if (trimmed.isEmpty()) throw bad("Add a note so they know what to change");
		if (trimmed.length() > 500) throw bad("Keep the note under 500 characters");
		Long builderId = w.getSubmittedBy();
		w.clearSubmission();
		w.setReturnNote(trimmed);
		w.setReturnedBy(reviewer.getUserId());
		weeks.save(w);
		signOffs.deleteAll(signOffs.findByWeekStart(start));

		if (builderId != null) {
			push.notify(NotificationKind.SCHEDULE, List.of(builderId), "Schedule sent back",
				name(reviewer) + ": " + trimmed, "/schedule/edit?week=" + start);
			users.findById(builderId).ifPresent(b -> mailer.send(List.of(b.getEmail()),
				"Schedule sent back: week of " + range(start), String.join("\n",
					name(reviewer) + " sent back the schedule for the week of " + range(start) + ":",
					"",
					trimmed,
					"",
					mailer.link("/schedule/edit?week=" + start))));
		}
		return week(reviewer, start);
	}

	// ---- helpers -------------------------------------------------------------

	private void requireReviewed(ScheduleWeek w, LocalDate start, User poster) {
		List<WeekReview> reviews = reviews(w, start, poster);
		if (isReviewed(w.isPending(), reviews)) return;
		if (!w.isPending()) throw bad("Submit this draft first, so the others can say it looks good");
		throw bad("Still waiting for a looks good from: " + reviews.stream().filter(r -> r.signedByName() == null)
			.map(r -> r.roleLabel().toLowerCase()).collect(Collectors.joining(", ")));
	}

	/** The week isn't the one people said looks good anymore: they have to look again. */
	private void clearSignOffs(User editor, LocalDate start, Long scheduledBy) {
		List<ScheduleSignOff> old = signOffs.findByWeekStart(start);
		if (old.isEmpty()) return;
		signOffs.deleteAll(old);
		Set<Long> signers = old.stream().map(ScheduleSignOff::getUserId).collect(Collectors.toSet());
		signers.remove(editor.getUserId());
		if (scheduledBy != null && !scheduledBy.equals(editor.getUserId())) {
			tell(users.findAllById(List.of(scheduledBy)).stream().filter(this::canBuildOrPost).toList(), start, "Schedule won't post on its own",
				name(editor) + " changed the week of " + range(start) + ", so the time you picked was cancelled. It needs to be reviewed again first.");
		}
		tell(users.findAllById(signers).stream().filter(this::canBuildOrPost).toList(), start, "Schedule changed",
			name(editor) + " changed the week of " + range(start) + " after you said it looks good. Please look again.");
	}

	/**
	 * Whether saving this would change the shifts or managers on duty. Private notes don't
	 * count, and neither do approved days off, which the editor sends back as RO on its own.
	 */
	private boolean isChange(LocalDate start, LocalDate end, List<ShiftInput> input, Map<LocalDate, Long> modPicks) {
		Set<List<Object>> before = shifts.findByDateBetweenOrderByDateAscStartAsc(start, end).stream()
			.map(s -> entry(s.getUserId(), s.getDate(), s.isRequestedOff(), s.getStart(), s.getEnd(), s.getNote()))
			.filter(java.util.Objects::nonNull).collect(Collectors.toSet());
		Set<List<Object>> after = input.stream()
			.map(s -> entry(s.userId(), s.date(), s.type() == ShiftType.REQUESTED_OFF, s.start(), s.end(), s.note()))
			.filter(java.util.Objects::nonNull).collect(Collectors.toSet());
		if (!before.equals(after)) return true;
		return modPicks != null && !modPicks.equals(mods.findByDateBetweenOrderByDateAsc(start, end).stream()
			.collect(Collectors.toMap(ManagerOnDuty::getDate, ManagerOnDuty::getUserId)));
	}

	private static List<Object> entry(Long userId, LocalDate date, boolean off, LocalTime from, LocalTime to, String note) {
		String text = note == null ? "" : note.trim();
		if (off && text.equals(TimeOffService.APPROVED_NOTE)) return null;
		return off ? List.of(userId, date, "RO", text) : List.of(userId, date, from, to, text);
	}

	/** Push and email about a week in the editor. */
	private void tell(List<User> people, LocalDate start, String title, String message) {
		if (people.isEmpty()) return;
		String page = "/schedule/edit?week=" + start;
		push.notify(NotificationKind.SCHEDULE, people.stream().map(User::getUserId).toList(), title, message, page);
		mailer.send(people.stream().map(User::getEmail).toList(), title + ": week of " + range(start),
			String.join("\n", message, "", mailer.link(page)));
	}

	/**
	 * The MOD row from the editor, by day. Each pick has to be someone the owner allows
	 * as manager on duty. A day that keeps the person already saved for it is left
	 * alone even if the owner has since taken them off the list, so changing a shift
	 * on an older week doesn't fail.
	 */
	private Map<LocalDate, Long> checkManagersOnDuty(LocalDate start, LocalDate end, List<ModInput> input) {
		Map<LocalDate, Long> saved = mods.findByDateBetweenOrderByDateAsc(start, end).stream()
			.collect(Collectors.toMap(ManagerOnDuty::getDate, ManagerOnDuty::getUserId));
		Map<Long, User> people = users.findAllById(input.stream()
				.filter(m -> m != null && m.userId() != null).map(ModInput::userId).distinct().toList())
			.stream().collect(Collectors.toMap(User::getUserId, Function.identity()));
		Map<LocalDate, Long> picks = new java.util.TreeMap<>();
		for (ModInput m : input) {
			if (m == null || m.userId() == null) continue;
			if (m.date() == null || m.date().isBefore(start) || m.date().isAfter(end)) {
				throw bad("Every manager on duty has to fall between " + start + " and " + end);
			}
			if (picks.containsKey(m.date())) throw bad("There can only be one manager on duty on " + m.date());
			User u = people.get(m.userId());
			if (u == null || !u.isActive()) throw bad("One of the managers on duty isn't an active employee");
			if (!m.userId().equals(saved.get(m.date())) && !modRules.isEligible(u)) {
				throw bad(name(u) + " can't be manager on duty. The owner picks who can on the Settings page.");
			}
			picks.put(m.date(), m.userId());
		}
		return picks;
	}

	/** Make the saved MOD row for this week match {@code picks}. */
	private void saveManagersOnDuty(LocalDate start, LocalDate end, Map<LocalDate, Long> picks) {
		Set<LocalDate> kept = new HashSet<>();
		for (ManagerOnDuty m : mods.findByDateBetweenOrderByDateAsc(start, end)) {
			Long pick = picks.get(m.getDate());
			if (pick == null) {
				mods.delete(m);
				continue;
			}
			kept.add(m.getDate());
			if (!pick.equals(m.getUserId())) {
				m.setUserId(pick);
				mods.save(m);
			}
		}
		picks.forEach((date, userId) -> {
			if (!kept.contains(date)) mods.save(new ManagerOnDuty(date, userId));
		});
	}

	/** Replace a week's private notes. Blank ones are dropped. */
	private void saveNotes(LocalDate start, Map<Long, String> builderNotes) {
		for (String note : builderNotes.values()) {
			if (note != null && note.length() > MAX_NOTE) throw bad("Notes are limited to " + MAX_NOTE + " characters");
		}
		notes.deleteWeek(start);
		notes.flush();
		Set<Long> people = users.findAllById(builderNotes.keySet()).stream().map(User::getUserId).collect(Collectors.toSet());
		notes.saveAll(builderNotes.entrySet().stream()
			.filter(e -> e.getValue() != null && !e.getValue().isBlank() && people.contains(e.getKey()))
			.map(e -> new ScheduleNote(start, e.getKey(), e.getValue().trim()))
			.toList());
	}

	private static ScheduleWeek newWeek(LocalDate start) {
		ScheduleWeek w = new ScheduleWeek();
		w.setWeekStart(start);
		return w;
	}

	private static String range(LocalDate start) {
		return EMAIL_DATE.format(start) + " – " + EMAIL_DATE.format(start.plusDays(6));
	}

	private String nameOf(Long userId) {
		return userId == null ? null : users.findById(userId).map(ScheduleService::name).orElse("Former employee");
	}

	private List<ShiftView> toViews(List<Shift> list) {
		Map<Long, User> people = users.findAllById(list.stream().map(Shift::getUserId).distinct().toList())
			.stream().collect(Collectors.toMap(User::getUserId, Function.identity()));
		return list.stream().map(s -> {
			User u = people.get(s.getUserId());
			return new ShiftView(s.getId(), s.getUserId(), u == null ? "Former employee" : name(u),
				u == null ? null : u.getRoles(), s.getDate(), s.getType(), s.getStart(), s.getEnd(), s.getNote());
		}).toList();
	}

	private static void requireSaturday(LocalDate start) {
		if (start.getDayOfWeek() != WEEK_STARTS) throw bad("Schedule weeks start on a Saturday");
	}

	private static String name(User u) {
		String n = ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
			+ (u.getLastName() == null ? "" : u.getLastName())).trim();
		return n.isEmpty() ? u.getEmail() : n;
	}

	private static ResponseStatusException bad(String msg) {
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
	}
}
