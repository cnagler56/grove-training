package com.grove.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.grove.Domain.Dtos.TimeOffApproval;
import com.grove.Domain.Dtos.TimeOffInput;
import com.grove.Domain.Dtos.TimeOffMessageView;
import com.grove.Domain.Dtos.TimeOffNoteView;
import com.grove.Domain.Dtos.TimeOffQueue;
import com.grove.Domain.Dtos.TimeOffResend;
import com.grove.Domain.Dtos.TimeOffView;
import com.grove.Domain.NotificationKind;
import com.grove.Domain.Permission;
import com.grove.Domain.Role;
import com.grove.Domain.Shift;
import com.grove.Domain.BlackoutDate;
import com.grove.Domain.CalendarNote;
import com.grove.Domain.Dtos.DayNote;
import com.grove.Domain.Dtos.BlackoutView;
import com.grove.Domain.Dtos.TimeOffCalendar;
import com.grove.Domain.TimeOffMessage;
import com.grove.Domain.TimeOffNote;
import com.grove.Domain.TimeOffRequest;
import com.grove.Domain.TimeOffRequest.Status;
import com.grove.Domain.User;
import com.grove.Repository.ShiftRepository;
import com.grove.Repository.BlackoutDateRepository;
import com.grove.Repository.CalendarNoteRepository;
import com.grove.Repository.TimeOffMessageRepository;
import com.grove.Repository.TimeOffNoteRepository;
import com.grove.Repository.TimeOffRequestRepository;
import com.grove.Repository.UserRepository;

/**
 * Time off requests. An employee asks for dates; an owner and a general manager
 * both have to approve them, and either can send them back with a message.
 * Managers see the requests and who has approved them. Approved days show as RO on
 * the schedule automatically (see {@link ScheduleService}). Nobody approves their
 * own request, and a role with nobody else to answer isn't waited for. Owners and
 * general managers can leave each other internal notes on a request.
 * Blackouts and calendar notes are for roles with APPROVE_TIME_OFF (Settings).
 */
@Service
public class TimeOffService {

	/** The note on a day that's RO because its time off was approved. */
	public static final String APPROVED_NOTE = "Approved time off";
	/** A request needs a yes from someone in each of these. */
	private static final List<Role> DECIDERS = List.of(Role.OWNER, Role.GENERAL_MANAGER);
	private static final int MAX_DAYS = 60;
	private static final int MAX_NOTE = 500;
	/** How long sent-back requests stay on the approvers' list. */
	private static final int RECENT_DAYS = 30;
	private static final DateTimeFormatter EMAIL_DATE = DateTimeFormatter.ofPattern("MMM d");

	private final TimeOffRequestRepository requests;
	private final TimeOffNoteRepository internalNotes;
	private final TimeOffMessageRepository messages;
	private final BlackoutDateRepository blackouts;
	private final CalendarNoteRepository notes;
	private final UserRepository users;
	private final ShiftRepository shifts;
	private final PermissionService perms;
	private final Mailer mailer;
	private final PushService push;
	private final ZoneId zone;

	public TimeOffService(TimeOffRequestRepository requests, TimeOffNoteRepository internalNotes,
			TimeOffMessageRepository messages, BlackoutDateRepository blackouts, CalendarNoteRepository notes,
			UserRepository users, ShiftRepository shifts,
			PermissionService perms, Mailer mailer, PushService push, @Value("${app.time-zone:America/Chicago}") String zone) {
		this.requests = requests;
		this.internalNotes = internalNotes;
		this.messages = messages;
		this.blackouts = blackouts;
		this.notes = notes;
		this.users = users;
		this.shifts = shifts;
		this.perms = perms;
		this.mailer = mailer;
		this.push = push;
		this.zone = ZoneId.of(zone);
	}

	/** The viewer's own requests, latest dates first. */
	public List<TimeOffView> mine(User viewer) {
		return requests.findByUserIdOrderByStartDateDesc(viewer.getUserId()).stream().map(r -> view(r, viewer)).toList();
	}

	/** Anyone who works on the schedule can ask for days off. */
	public TimeOffView request(User employee, TimeOffInput input) {
		if (!employee.getRoles().isScheduled()) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Time off is for people on the schedule");
		}
		LocalDate start = input == null ? null : input.startDate();
		LocalDate end = input == null ? null : input.endDate();
		requireOpenDays(employee, start, end);

		TimeOffRequest r = new TimeOffRequest();
		r.setUserId(employee.getUserId());
		r.setStartDate(start);
		r.setEndDate(end);
		r.setNote(clean(input.note()));
		r.setCreatedAt(LocalDateTime.now(zone));
		TimeOffRequest saved = requests.save(r);

		// Managers are told too, but only the people who answer get the email.
		tellManagers(saved, employee, "Time off request", name(employee) + ": " + range(saved));
		mailer.send(deciders(saved).stream().map(User::getEmail).toList(), "Time off request: " + name(employee), String.join("\n",
			name(employee) + " asked for time off: " + range(saved) + ".",
			saved.getNote() == null ? "" : "\n\"" + saved.getNote() + "\"\n",
			"Approve it or send it back:",
			mailer.link("/time-off")));
		return view(saved, employee);
	}

	/**
	 * The employee answers a request that was sent back: new dates, a reply, or both.
	 * It goes back to waiting and needs every approval again.
	 */
	@Transactional
	public TimeOffView sendAgain(User employee, Long id, TimeOffResend input) {
		TimeOffRequest r = findToAnswer(id);
		if (!r.getUserId().equals(employee.getUserId())) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found");
		if (r.getStatus() != Status.SENT_BACK) throw bad("Only a request that was sent back can be sent again");
		requireOpenDays(employee, input.startDate(), input.endDate());
		String reply = clean(input.reply());
		if (reply == null && input.startDate().equals(r.getStartDate()) && input.endDate().equals(r.getEndDate())) {
			throw bad("Change the dates or write a reply first");
		}
		boolean moved = !input.startDate().equals(r.getStartDate()) || !input.endDate().equals(r.getEndDate());
		String oldDates = range(r);
		keepOldMessages(r);
		r.sendAgain(input.startDate(), input.endDate());
		TimeOffRequest saved = requests.save(r);
		messages.save(new TimeOffMessage(id, employee.getUserId(), reply, moved ? datesChange(oldDates, range(saved)) : null, LocalDateTime.now(zone)));

		tellManagers(saved, employee, "Time off request sent again", name(employee) + ": " + range(saved)
			+ (reply == null ? "" : ". \"" + reply + "\""));
		mailer.send(deciders(saved).stream().map(User::getEmail).toList(), "Time off request sent again: " + name(employee), String.join("\n",
			name(employee) + " answered your message and sent their request again" + (moved ? " with new dates" : "") + ": " + range(saved) + ".",
			reply == null ? "" : "\n\"" + reply + "\"\n",
			"Approve it or send it back:",
			mailer.link("/time-off")));
		return view(saved, employee);
	}

	/** Real dates, not past or blacked out, and not already in another of their requests. */
	private void requireOpenDays(User employee, LocalDate start, LocalDate end) {
		if (start == null || end == null) throw bad("Pick the first and last day you want off");
		if (end.isBefore(start)) throw bad("The last day can't be before the first day");
		if (start.isBefore(LocalDate.now(zone))) throw bad("Time off can't start in the past");
		if (ChronoUnit.DAYS.between(start, end) + 1 > MAX_DAYS) throw bad("Ask for " + MAX_DAYS + " days or fewer at a time");
		List<BlackoutDate> blocked = blackouts.findByDateBetweenOrderByDateAsc(start, end);
		if (!blocked.isEmpty()) {
			throw bad((blocked.size() == 1 ? "This day is blacked out, so it can't be requested: " : "These days are blacked out, so they can't be requested: ")
				+ String.join(", ", blocked.stream().map(b -> b.getDate().format(EMAIL_DATE)).toList()));
		}
		boolean overlaps = requests.overlapping(List.of(Status.PENDING, Status.APPROVED), start, end).stream()
			.anyMatch(r -> r.getUserId().equals(employee.getUserId()));
		if (overlaps) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "You already have a request that includes some of those days");
		}
	}

	/** Blacked-out days from today on, for the request form. Anyone signed in can see these. */
	public List<BlackoutView> upcomingBlackouts() {
		return blackouts.findByDateGreaterThanEqualOrderByDateAsc(LocalDate.now(zone)).stream().map(TimeOffService::view).toList();
	}

	/**
	 * The time off calendar from {@code from} to {@code to}: blackouts plus every waiting or
	 * approved request touching those days. For managers and up; notes only for people who can write them.
	 */
	public TimeOffCalendar calendar(User viewer, LocalDate from, LocalDate to) {
		requireSees(viewer);
		if (from == null || to == null || to.isBefore(from)) throw bad("Pick the dates to show");
		if (ChronoUnit.DAYS.between(from, to) > 62) throw bad("Show two months or less at a time");
		return new TimeOffCalendar(from, to,
			blackouts.findByDateBetweenOrderByDateAsc(from, to).stream().map(TimeOffService::view).toList(),
			requests.overlapping(List.of(Status.PENDING, Status.APPROVED), from, to).stream()
				.sorted(java.util.Comparator.comparing(TimeOffRequest::getStartDate))
				.map(r -> view(r, viewer)).toList(),
			!perms.has(viewer, Permission.APPROVE_TIME_OFF) ? List.of() : notes.findByDateBetweenOrderByDateAsc(from, to).stream().map(n -> new DayNote(n.getDate(), n.getText())).toList());
	}

	/** Write, change, or (with a blank note) remove the note on a day. */
	public DayNote setNote(User approver, LocalDate date, String text) {
		requireManagesDays(approver);
		if (date == null) throw bad("Pick a day");
		String t = text == null || text.isBlank() ? null : text.trim();
		if (t == null) {
			notes.findById(date).ifPresent(notes::delete);
			return new DayNote(date, null);
		}
		if (t.length() > 500) t = t.substring(0, 500);
		CalendarNote n = notes.findById(date).orElse(null);
		LocalDateTime now = LocalDateTime.now(zone);
		if (n == null) n = new CalendarNote(date, t, approver.getUserId(), now);
		else {
			n.setText(t);
			n.setUpdatedBy(approver.getUserId());
			n.setUpdatedAt(now);
		}
		CalendarNote saved = notes.save(n);
		return new DayNote(saved.getDate(), saved.getText());
	}

	/** Black out a day (or change its reason). Requests already made for it are left alone. */
	public BlackoutView blackOut(User approver, LocalDate date, String note) {
		requireManagesDays(approver);
		if (date == null) throw bad("Pick a day");
		String reason = note == null || note.isBlank() ? null : note.trim();
		if (reason != null && reason.length() > 200) reason = reason.substring(0, 200);
		BlackoutDate b = blackouts.findById(date).orElse(null);
		if (b == null) b = new BlackoutDate(date, reason, approver.getUserId(), LocalDateTime.now(zone));
		else b.setNote(reason);
		return view(blackouts.save(b));
	}

	public void clearBlackout(User approver, LocalDate date) {
		requireManagesDays(approver);
		blackouts.findById(date).ifPresent(blackouts::delete);
	}

	private static BlackoutView view(BlackoutDate b) {
		return new BlackoutView(b.getDate(), b.getNote());
	}

	/**
	 * Take back your own request while it's waiting or after it was sent back, or once it's
	 * approved, up through its first day. An approved one comes off the schedule and approvers are told, since
	 * they may have planned around it. Once it's under way, an approver can undo it.
	 */
	@Transactional
	public void cancel(User employee, Long id) {
		TimeOffRequest r = find(id);
		if (!r.getUserId().equals(employee.getUserId())) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found");
		boolean wasSentBack = r.getStatus() == Status.SENT_BACK;
		boolean wasApproved = r.getStatus() == Status.APPROVED;
		if (wasApproved && r.getStartDate().isBefore(LocalDate.now(zone))) {
			throw bad("This time off has already started. Ask a manager to change it.");
		}
		if (wasApproved) removeApprovedDays(r);
		internalNotes.deleteAll(internalNotes.findByRequestIdOrderByIdAsc(id));
		messages.deleteAll(messages.findByRequestIdOrderByIdAsc(id));
		requests.delete(r);
		// Whoever sent it back is waiting to hear, so they get a notification but no email.
		if (wasSentBack) tellManagers(r, employee, "Time off request cancelled", name(employee) + ": " + range(r));
		if (!wasApproved) return;

		tellManagers(r, employee, "Approved time off cancelled", name(employee) + ": " + range(r));
		mailer.send(deciders(r).stream().map(User::getEmail).toList(), "Approved time off cancelled: " + name(employee), String.join("\n",
			name(employee) + " cancelled their approved time off: " + range(r) + ".",
			"Those days came off the schedule as RO.",
			"",
			mailer.link("/schedule")));
	}

	/** What managers and up see: everyone else's waiting requests, and approved time off still to come. */
	public TimeOffQueue queue(User approver) {
		requireSees(approver);
		LocalDate today = LocalDate.now(zone);
		List<TimeOffView> waiting = requests.findByStatusOrderByStartDateAsc(Status.PENDING).stream()
			.filter(r -> !r.getUserId().equals(approver.getUserId()))
			.map(r -> view(r, approver)).toList();
		List<TimeOffView> approved = requests.findByStatusOrderByStartDateAsc(Status.APPROVED).stream()
			.filter(r -> !r.getEndDate().isBefore(today) && !r.getUserId().equals(approver.getUserId()))
			.map(r -> view(r, approver)).toList();
		LocalDateTime since = LocalDateTime.now(zone).minusDays(RECENT_DAYS);
		List<TimeOffView> sentBack = requests.findByStatusOrderByStartDateAsc(Status.SENT_BACK).stream()
			.filter(r -> r.getDecidedAt() != null && r.getDecidedAt().isAfter(since) && !r.getUserId().equals(approver.getUserId()))
			.map(r -> view(r, approver)).toList();
		return new TimeOffQueue(waiting, approved, sentBack);
	}

	/** The employee has seen the answer: it leaves their Home page but stays in their history. */
	public TimeOffView dismiss(User employee, Long id) {
		TimeOffRequest r = find(id);
		if (!r.getUserId().equals(employee.getUserId())) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found");
		if (r.getStatus() == Status.PENDING) throw bad("This request hasn't been answered yet");
		if (r.getDismissedAt() == null) r.setDismissedAt(LocalDateTime.now(zone));
		return view(requests.save(r), employee);
	}

	/**
	 * The owner removes a request completely, e.g. one made for testing. Any RO days an approval
	 * put on the schedule come off. Nobody is told.
	 */
	@Transactional
	public void delete(Long id) {
		TimeOffRequest r = find(id);
		if (r.getStatus() == Status.APPROVED) removeApprovedDays(r);
		internalNotes.deleteAll(internalNotes.findByRequestIdOrderByIdAsc(id));
		messages.deleteAll(messages.findByRequestIdOrderByIdAsc(id));
		requests.delete(r);
	}

	/** One role's yes. Once nobody else's is needed, the request is approved and the employee is told. */
	@Transactional
	public TimeOffView approve(User approver, Long id, String message) {
		requireDecider(approver);
		TimeOffRequest r = findToAnswer(id);
		requireNotOwn(approver, r);
		if (r.getStatus() != Status.PENDING) throw bad("This request has already been answered");
		if (!canApprove(approver, r)) throw bad("The " + approver.getRoles().label().toLowerCase() + " has already approved this");
		if (r.approvedBy(approver.getRoles()) == null) {
			r.approveAs(approver.getRoles(), approver.getUserId(), LocalDateTime.now(zone));
		}
		String employee = users.findById(r.getUserId()).map(TimeOffService::name).orElse("Former employee");
		if (clean(message) != null) say(r, approver, clean(message));
		String note = clean(message) == null ? r.getResponseNote() : clean(message);
		List<Role> left = stillNeeded(r);
		if (!left.isEmpty()) {
			r.setResponseNote(note);
			TimeOffRequest saved = requests.save(r);
			tellManagers(saved, approver, "Time off needs one more approval", name(approver) + " approved " + employee + ": " + range(saved)
				+ ". Still needs the " + left.get(0).label().toLowerCase() + ".");
			return view(saved, approver);
		}
		decide(r, Status.APPROVED, approver, note);
		TimeOffRequest saved = requests.save(r);
		tell(saved, "Time off approved: " + range(saved), "Your time off is approved: " + range(saved) + ".");
		tellManagers(saved, approver, "Time off approved", employee + ": " + range(saved));
		return view(saved, approver);
	}

	/**
	 * Return a request to the employee with a message. Also how an approval is
	 * undone: the RO days it put on the schedule come back off.
	 */
	@Transactional
	public TimeOffView sendBack(User approver, Long id, String message) {
		requireDecider(approver);
		String note = clean(message);
		if (note == null) throw bad("Add a message for them");
		TimeOffRequest r = findToAnswer(id);
		requireNotOwn(approver, r);
		if (r.getStatus() == Status.SENT_BACK) throw bad("This request was already sent back");
		if (r.getStatus() == Status.APPROVED) removeApprovedDays(r);
		say(r, approver, note);
		decide(r, Status.SENT_BACK, approver, note);
		TimeOffRequest saved = requests.save(r);
		tell(saved, "Time off sent back: " + range(saved),
			name(approver) + " sent back your time off request for " + range(saved) + ".");
		tellManagers(saved, approver, "Time off sent back", name(approver) + " sent back "
			+ users.findById(saved.getUserId()).map(TimeOffService::name).orElse("a former employee") + "'s request: " + range(saved));
		return view(saved, approver);
	}

	private void say(TimeOffRequest r, User author, String text) {
		keepOldMessages(r);
		messages.save(new TimeOffMessage(r.getId(), author.getUserId(), text, null, LocalDateTime.now(zone)));
	}

	/** Before the first message is saved on an older request, save the ones it already had. */
	private void keepOldMessages(TimeOffRequest r) {
		if (messages.findByRequestIdOrderByIdAsc(r.getId()).isEmpty()) messages.saveAll(oldMessages(r));
	}

	/** What a request from before messages were kept still knows: up to two answers and the reply between them. */
	private static List<TimeOffMessage> oldMessages(TimeOffRequest r) {
		List<TimeOffMessage> old = new java.util.ArrayList<>();
		if (r.getSentBackNote() != null) {
			old.add(new TimeOffMessage(r.getId(), r.getSentBackBy(), r.getSentBackNote(), null, null));
			String dates = r.getPreviousStart() == null ? null : datesChange(range(r.getPreviousStart(), r.getPreviousEnd()), range(r));
			if (r.getReply() != null || dates != null) old.add(new TimeOffMessage(r.getId(), r.getUserId(), r.getReply(), dates, null));
		}
		if (r.getResponseNote() != null) {
			old.add(new TimeOffMessage(r.getId(), r.getDecidedBy(), r.getResponseNote(), null, r.getDecidedAt()));
		}
		return old;
	}

	private static String datesChange(String from, String to) {
		return "Changed the dates from " + from + " to " + to;
	}

	private List<TimeOffMessageView> messages(TimeOffRequest r, User viewer) {
		List<TimeOffMessage> all = messages.findByRequestIdOrderByIdAsc(r.getId());
		return (all.isEmpty() ? oldMessages(r) : all).stream().map(m -> new TimeOffMessageView(
			m.getUserId() == null ? "Manager" : users.findById(m.getUserId()).map(TimeOffService::name).orElse("Former employee"),
			viewer.getUserId().equals(m.getUserId()), r.getUserId().equals(m.getUserId()), m.getText(), m.getDatesChange(), m.getCreatedAt())).toList();
	}

	/** Leave a note for the other owners and general managers. They're told there is one, not what it says. */
	public TimeOffView addInternalNote(User author, Long id, String text) {
		TimeOffRequest r = findToNote(author, id);
		String note = clean(text);
		if (note == null) throw bad("Write a note first");
		internalNotes.save(new TimeOffNote(id, author.getUserId(), note, LocalDateTime.now(zone)));
		push.notify(NotificationKind.TIME_OFF_REQUESTS, deciders(r).stream().map(User::getUserId)
				.filter(u -> !u.equals(author.getUserId())).toList(), "Internal note on a time off request",
			name(author) + " added a note about " + users.findById(r.getUserId()).map(TimeOffService::name).orElse("a former employee")
				+ "'s request: " + range(r), "/time-off");
		return view(r, author);
	}

	public TimeOffView deleteInternalNote(User author, Long id, Long noteId) {
		TimeOffRequest r = findToNote(author, id);
		TimeOffNote n = internalNotes.findById(noteId).filter(x -> x.getRequestId().equals(id))
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Note not found"));
		if (!n.getUserId().equals(author.getUserId())) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the person who wrote a note can delete it");
		}
		internalNotes.delete(n);
		return view(r, author);
	}

	private TimeOffRequest findToNote(User user, Long id) {
		if (!DECIDERS.contains(user.getRoles())) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Internal notes are for owners and general managers");
		}
		TimeOffRequest r = find(id);
		if (!canNote(user, r)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can't see internal notes on your own request");
		return r;
	}

	/** Owners and general managers, but never on their own request. */
	private static boolean canNote(User viewer, TimeOffRequest r) {
		return DECIDERS.contains(viewer.getRoles()) && !r.getUserId().equals(viewer.getUserId());
	}

	private List<TimeOffNoteView> internalNotes(TimeOffRequest r, User viewer) {
		if (!canNote(viewer, r)) return List.of();
		return internalNotes.findByRequestIdOrderByIdAsc(r.getId()).stream().map(n -> new TimeOffNoteView(n.getId(),
			users.findById(n.getUserId()).map(TimeOffService::name).orElse("Former employee"), n.getText(), n.getCreatedAt(),
			n.getUserId().equals(viewer.getUserId()))).toList();
	}

	private void removeApprovedDays(TimeOffRequest r) {
		List<Shift> days = shifts.findByUserIdAndDateBetweenOrderByDateAsc(r.getUserId(), r.getStartDate(), r.getEndDate()).stream()
			.filter(s -> s.isRequestedOff() && APPROVED_NOTE.equals(s.getNote()))
			.toList();
		shifts.deleteAll(days);
	}

	private void decide(TimeOffRequest r, Status status, User approver, String message) {
		r.setStatus(status);
		r.setResponseNote(message);
		r.setDecidedBy(approver.getUserId());
		r.setDecidedAt(LocalDateTime.now(zone));
	}

	private void tell(TimeOffRequest r, String subject, String firstLine) {
		push.notify(NotificationKind.MY_REQUESTS, List.of(r.getUserId()), subject, r.getResponseNote() == null ? firstLine : r.getResponseNote(), "/time-off");
		users.findById(r.getUserId()).ifPresent(u -> mailer.send(List.of(u.getEmail()), subject, String.join("\n",
			firstLine,
			r.getResponseNote() == null ? "" : "\n\"" + r.getResponseNote() + "\"\n",
			mailer.link("/time-off"))));
	}

	/** Tell managers and up, except the person asking and whoever just did it. */
	private void tellManagers(TimeOffRequest r, User actor, String title, String body) {
		push.notify(NotificationKind.TIME_OFF_REQUESTS, users.findAll().stream()
			.filter(u -> u.isActive() && u.isAdmin() && !u.getUserId().equals(r.getUserId()) && !u.getUserId().equals(actor.getUserId()))
			.map(User::getUserId).toList(), title, body, "/time-off");
	}

	/** The owners and general managers who can answer this request: working here now, and not the person asking. */
	private List<User> deciders(TimeOffRequest r) {
		return users.findAll().stream()
			.filter(u -> u.isActive() && u.getInactiveSince() == null && DECIDERS.contains(u.getRoles()) && !u.getUserId().equals(r.getUserId()))
			.toList();
	}

	/** Roles that haven't said yes yet. One with nobody to answer (say, the only general manager is asking) is skipped. */
	private List<Role> stillNeeded(TimeOffRequest r) {
		Set<Role> there = deciders(r).stream().map(User::getRoles).collect(java.util.stream.Collectors.toSet());
		return DECIDERS.stream().filter(role -> r.approvedBy(role) == null && there.contains(role)).toList();
	}

	/** Their role hasn't said yes, or nobody else is left to (the other role's only person left), so they can finish it. */
	private boolean canApprove(User viewer, TimeOffRequest r) {
		return r.getStatus() == Status.PENDING && DECIDERS.contains(viewer.getRoles()) && !r.getUserId().equals(viewer.getUserId())
			&& (r.approvedBy(viewer.getRoles()) == null || stillNeeded(r).isEmpty());
	}

	private List<TimeOffApproval> approvals(TimeOffRequest r) {
		List<Role> needed = r.getStatus() == Status.PENDING ? stillNeeded(r) : List.of();
		return DECIDERS.stream().filter(role -> r.approvedBy(role) != null || needed.contains(role))
			.map(role -> new TimeOffApproval(role.name(), role.label(),
				r.approvedBy(role) == null ? null : users.findById(r.approvedBy(role)).map(TimeOffService::name).orElse("Former employee"),
				r.approvedAt(role)))
			.toList();
	}

	private static void requireDecider(User user) {
		if (!DECIDERS.contains(user.getRoles())) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only owners and general managers can answer time off requests");
		}
	}

	/** Managers and up, plus any role the owner lets manage days on the calendar. */
	private void requireSees(User user) {
		if (!user.isAdmin()) perms.require(user, Permission.APPROVE_TIME_OFF, "You don't have permission to see time off requests");
	}

	private void requireManagesDays(User user) {
		perms.require(user, Permission.APPROVE_TIME_OFF, "You don't have permission to change days on the calendar");
	}

	private static void requireNotOwn(User approver, TimeOffRequest r) {
		if (r.getUserId().equals(approver.getUserId())) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Someone else needs to answer your own request");
		}
	}

	private TimeOffRequest findToAnswer(Long id) {
		return requests.findToAnswer(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found"));
	}

	private TimeOffRequest find(Long id) {
		return requests.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found"));
	}

	private TimeOffView view(TimeOffRequest r, User viewer) {
		User u = users.findById(r.getUserId()).orElse(null);
		return new TimeOffView(r.getId(), r.getUserId(), u == null ? "Former employee" : name(u), r.getStartDate(), r.getEndDate(),
			r.getNote(), r.getStatus().name(), r.getResponseNote(),
			r.getDecidedBy() == null ? null : users.findById(r.getDecidedBy()).map(TimeOffService::name).orElse(null),
			r.getDecidedAt(), r.getCreatedAt(), r.getDismissedAt() != null,
			approvals(r), canApprove(viewer, r),
			r.getStatus() != Status.SENT_BACK && DECIDERS.contains(viewer.getRoles()) && !r.getUserId().equals(viewer.getUserId()),
			canNote(viewer, r), internalNotes(r, viewer),
			messages(r, viewer));
	}

	private static String range(TimeOffRequest r) {
		return range(r.getStartDate(), r.getEndDate());
	}

	private static String range(LocalDate start, LocalDate end) {
		String first = start.format(EMAIL_DATE);
		return start.equals(end) ? first : first + " through " + end.format(EMAIL_DATE);
	}

	private static String clean(String s) {
		if (s == null || s.isBlank()) return null;
		String t = s.trim();
		return t.length() <= MAX_NOTE ? t : t.substring(0, MAX_NOTE);
	}

	private static String name(User u) {
		String n = ((u.getFirstName() == null ? "" : u.getFirstName()) + " " + (u.getLastName() == null ? "" : u.getLastName())).trim();
		return n.isEmpty() ? u.getEmail() : n;
	}

	private static ResponseStatusException bad(String message) {
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
	}
}
