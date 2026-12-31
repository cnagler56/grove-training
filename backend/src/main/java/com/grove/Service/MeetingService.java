package com.grove.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.grove.Domain.Dtos.Person;
import com.grove.Domain.EmployeeMeeting;
import com.grove.Domain.MeetingAssignment;
import com.grove.Domain.MeetingFrequency;
import com.grove.Domain.MeetingSkip;
import com.grove.Domain.MeetingTopic;
import com.grove.Domain.MeetingTopicDone;
import com.grove.Domain.NotificationKind;
import com.grove.Domain.OpenMeeting;
import com.grove.Domain.Permission;
import com.grove.Domain.Role;
import com.grove.Domain.User;
import com.grove.Repository.EmployeeMeetingRepository;
import com.grove.Repository.EmployeeMeetingRepository.Latest;
import com.grove.Repository.MeetingAssignmentRepository;
import com.grove.Repository.MeetingGoalRepository;
import com.grove.Repository.MeetingSkipRepository;
import com.grove.Repository.MeetingTopicRepository;
import com.grove.Repository.MeetingTopicDoneRepository;
import com.grove.Repository.OpenMeetingRepository;
import com.grove.Repository.UserRepository;
import com.grove.Service.ReviewNumbersService.ReviewNumbers;

/**
 * Employee meetings. Managers and up assign a manager to an employee, weekly or monthly; the manager records each meeting with notes of what was discussed.
 *
 * Notes are read by the employee, the manager assigned to them now, and owners, no one
 * else. General managers and managers see who is meeting with whom and what's due for people
 * ranked below them, but only read the notes of people they meet with themselves.
 *
 * Once the manager starts a meeting, the employee sees the same numbers on their own Meetings
 * page. Not call ins, and not the owner's topics for the manager: those stay with managers.
 */
@Service
public class MeetingService {

	private static final Logger log = LoggerFactory.getLogger(MeetingService.class);

	static final int MAX_NOTES = 4000;
	/** A meeting this many days away or closer is on the manager's to-do list. */
	private static final int TODO_DAYS = 7;
	private static final String PAGE = "/meetings";
	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMM d");

	public enum DueStatus {
		UPCOMING, DUE_TODAY, OVERDUE,
		/** The employee is taking time off, so nothing is expected until they're back. */
		ON_LEAVE,
		/** The manager left or can't meet with this person anymore (a role changed). */
		NEEDS_MANAGER
	}

	/**
	 * Who meets with whom, how often, and where it stands. {@code started}: at least one meeting held or skipped under it.
	 * {@code goals}: how many of the employee's goals are still running. {@code history}: there's something in their past meetings.
	 * {@code openSince}: when the manager started a meeting they haven't saved yet, or null.
	 */
	public record AssignmentView(Long id, Long employeeId, String employeeName, Long managerId, String managerName,
		MeetingFrequency frequency, LocalDate lastMeeting, LocalDate nextDue, DueStatus status, boolean started, boolean canChange,
		LocalDateTime openSince, int goals, boolean history) {}

	/** A meeting that was skipped, and why. */
	public record SkipView(Long id, LocalDate dueDate, String managerName, String reason, LocalDate skippedOn) {}

	public record SkipInput(String reason) {}

	/** Someone whose meetings ended and haven't been assigned again. {@code managerName}: who met with them last. */
	public record EndedView(Long employeeId, String employeeName, String managerName, MeetingFrequency frequency, LocalDate endedOn, int goals) {}

	public record MeetingView(Long id, Long employeeId, String employeeName, String managerName, LocalDate date, String notes,
		LocalDateTime editedAt, boolean canEdit, boolean canDelete) {}

	/** The numbers from one meeting. {@code haircuts} is null when there weren't any on screen. */
	public record MeetingNumbers(ReviewNumbers numbers, HaircutTimesService.HaircutTimes haircuts) {}

	/** The Meetings page: the people you meet with, who meets with you, and your own meetings. */
	public record MyMeetings(List<AssignmentView> people, AssignmentView withMe, List<MeetingView> meetings, List<SkipView> skips) {}

	/**
	 * Who meets with whom, on the Meetings page for managers and up. {@code managers} and {@code employees} are who can be picked when assigning
	 * (employees who already have someone are left out).
	 * {@code ended} is people whose meetings ended with something to look back on: all of them for owners, and
	 * the ones a manager used to meet with for that manager. {@code history} is everyone with meetings on file, for owners only.
	 */
	public record MeetingRecord(List<AssignmentView> assignments, List<Person> managers, List<Person> employees, List<EndedView> ended,
		List<Person> history) {}

	public record AssignInput(Long managerId, List<Long> employeeIds, MeetingFrequency frequency, LocalDate firstDue) {}

	public record ChangeInput(Long managerId, MeetingFrequency frequency, LocalDate firstDue) {}

	/** {@code topicIds}: the owner's topics the manager checked off in this meeting; ignored when editing. */
	public record MeetingInput(Long employeeId, LocalDate date, String notes, List<Long> topicIds) {}

	/**
	 * A topic on the owner's list. {@code employeeId} and {@code employeeName} are null for everyone.
	 * {@code waitingWith}: who it still has to be brought up with, by name.
	 */
	public record TopicView(Long id, String text, Long employeeId, String employeeName, String addedBy, LocalDateTime createdAt,
		List<String> waitingWith) {}

	/** The owner's topics, plus everyone a topic can be for: all employees, whoever meets with them. */
	public record TopicList(List<TopicView> topics, List<Person> people) {}

	/** {@code employeeId} null means everyone. */
	public record TopicInput(String text, Long employeeId) {}

	/** A topic for the manager to bring up, on their meeting form. */
	public record PendingTopic(Long id, String text, boolean forEveryone) {}

	private static final int TOPIC_LENGTH = 500;

	private final MeetingAssignmentRepository assignments;
	private final HaircutTimesService haircuts;
	private final MeetingTopicRepository topics;
	private final MeetingTopicDoneRepository topicsDone;
	private final EmployeeMeetingRepository meetings;
	private final UserRepository users;
	private final PushService push;
	private final ReviewNumbersService numbers;
	private final PermissionService perms;
	private final OpenMeetingRepository open;
	private final MeetingGoalRepository goals;
	private final MeetingSkipRepository skips;
	private final ObjectMapper json;
	private final ZoneId zone;

	public MeetingService(MeetingAssignmentRepository assignments, EmployeeMeetingRepository meetings, UserRepository users,
			PushService push, ReviewNumbersService numbers, HaircutTimesService haircuts, MeetingTopicRepository topics, MeetingTopicDoneRepository topicsDone, PermissionService perms,
			OpenMeetingRepository open, MeetingGoalRepository goals, MeetingSkipRepository skips, ObjectMapper json, @Value("${app.time-zone:America/Chicago}") String zone) {
		this.assignments = assignments;
		this.meetings = meetings;
		this.users = users;
		this.push = push;
		this.numbers = numbers;
		this.haircuts = haircuts;
		this.topics = topics;
		this.topicsDone = topicsDone;
		this.perms = perms;
		this.open = open;
		this.goals = goals;
		this.skips = skips;
		this.json = json;
		this.zone = ZoneId.of(zone);
	}

	// ---- The Meetings page ---------------------------------------------------

	public MyMeetings mine(User viewer) {
		requireStaff(viewer);
		List<AssignmentView> current = current(viewer, today());
		return new MyMeetings(
			current.stream().filter(a -> meetsWith(viewer, a)).toList(),
			current.stream().filter(a -> a.employeeId().equals(viewer.getUserId()) && a.status() != DueStatus.NEEDS_MANAGER)
				.findFirst().orElse(null),
			views(viewer, meetings.findByEmployeeIdOrderByDateDescIdDesc(viewer.getUserId())), skipViews(viewer.getUserId()));
	}

	/** The viewer's meetings that are overdue or due within a week, for their to-do list. */
	public List<AssignmentView> todo(User viewer) {
		requireStaff(viewer);
		LocalDate today = today();
		return current(viewer, today).stream()
			.filter(a -> meetsWith(viewer, a) && a.status() != DueStatus.ON_LEAVE)
			.filter(a -> !a.nextDue().isAfter(today.plusDays(TODO_DAYS)))
			.toList();
	}

	/** Every meeting an employee has had, with notes, newest first. */
	public List<MeetingView> forEmployee(User viewer, Long employeeId) {
		if (!canRead(viewer, employeeId)) throw forbidden("You can only see meetings for people you meet with");
		return views(viewer, meetings.findByEmployeeIdOrderByDateDescIdDesc(employeeId));
	}

	/** The meetings skipped with this employee, newest first, for the same people as their notes. */
	public List<SkipView> skipsFor(User viewer, Long employeeId) {
		if (!canRead(viewer, employeeId)) throw forbidden("You can only see meetings for people you meet with");
		return skipViews(employeeId);
	}

	private List<SkipView> skipViews(Long employeeId) {
		List<MeetingSkip> all = skips.findByEmployeeIdOrderByDueDateDescIdDesc(employeeId);
		Map<Long, User> people = byId(users.findAllById(all.stream().map(MeetingSkip::getManagerId).distinct().toList()));
		return all.stream().map(s -> new SkipView(s.getId(), s.getDueDate(), nameOf(people.get(s.getManagerId())), s.getReason(),
			s.getCreatedAt().toLocalDate())).toList();
	}

	/** Skip the next meeting, for whoever would hold it. The one after is a week or month later, and the reason stays on file. */
	public synchronized AssignmentView skip(User viewer, Long employeeId, SkipInput input) {
		MeetingAssignment a = assignmentHeldBy(viewer, employeeId);
		if (a == null) throw forbidden("You can only skip meetings with people assigned to you");
		String reason = input == null || input.reason() == null ? "" : input.reason().trim();
		if (reason.isEmpty()) throw bad("Give a reason for skipping it");
		if (reason.length() > TOPIC_LENGTH) throw bad("Keep the reason under " + TOPIC_LENGTH + " characters");
		if (openFor(employeeId) != null) throw conflict("This meeting has started. Save it, or close it without saving, first.");
		LocalDate due = view(viewer, employeeId).nextDue();
		skips.save(new MeetingSkip(a, viewer.getUserId(), due, due.isBefore(today()) ? today() : due, reason, LocalDateTime.now(zone)));
		return view(viewer, employeeId);
	}

	private AssignmentView view(User viewer, Long employeeId) {
		return current(viewer, today()).stream().filter(a -> a.employeeId().equals(employeeId)).findFirst().orElseThrow();
	}

	/** Start a meeting: the employee is told, and sees the same numbers from now until it's saved or closed. */
	public synchronized AssignmentView start(User viewer, Long employeeId) {
		if (assignmentHeldBy(viewer, employeeId) == null) throw forbidden("You can only start meetings with people assigned to you");
		if (openFor(employeeId) == null) {
			open.save(new OpenMeeting(employeeId, viewer.getUserId(), LocalDateTime.now(zone)));
			push.notify(NotificationKind.MEETINGS, List.of(employeeId), "Your meeting has started",
				name(viewer) + " started your meeting. Open Meetings to see your numbers together.", PAGE);
		}
		return view(viewer, employeeId);
	}

	/** Close a started meeting without saving it. Nothing goes on record. */
	public void close(User viewer, Long employeeId) {
		if (assignmentHeldBy(viewer, employeeId) == null) throw forbidden("You can only close meetings with people assigned to you");
		open.deleteByEmployeeId(employeeId);
	}

	/** The meeting in progress with this employee, or null. One started by a manager who no longer meets with them doesn't count. */
	private OpenMeeting openFor(Long employeeId) {
		return open.findById(employeeId)
			.filter(o -> users.findById(o.getManagerId()).filter(m -> assignmentHeldBy(m, employeeId) != null).isPresent())
			.orElse(null);
	}

	/**
	 * The current assignment, if {@code viewer} may see this employee's numbers now: the manager who meets
	 * with them, or the employee themselves while their meeting is in progress.
	 */
	private MeetingAssignment inMeeting(User viewer, Long employeeId) {
		if (viewer.getUserId().equals(employeeId)) {
			if (openFor(employeeId) == null) throw forbidden("You'll see your numbers here once your meeting starts");
			return assignments.findFirstByEmployeeIdAndEndedAtIsNull(employeeId).orElseThrow(MeetingService::assignmentGone);
		}
		MeetingAssignment a = assignmentHeldBy(viewer, employeeId);
		if (a == null) throw forbidden("You can only see numbers for people you meet with");
		return a;
	}

	/** An employee never sees call ins here, even their own: that's for whoever the owner lets track them. */
	private boolean seesCallIns(User viewer, Long employeeId) {
		return !viewer.getUserId().equals(employeeId) && perms.has(viewer, Permission.CALL_INS);
	}

	/** How an employee has done since their last meeting, for the manager who meets with them, and for them once it starts. */
	public ReviewNumbers numbers(User viewer, Long employeeId) {
		MeetingAssignment a = inMeeting(viewer, employeeId);
		return numbersNow(a, seesCallIns(viewer, employeeId));
	}

	private ReviewNumbers numbersNow(MeetingAssignment a, boolean withCallIns) {
		Long employeeId = a.getEmployeeId();
		List<LocalDate> held = meetings.findByEmployeeIdOrderByDateDescIdDesc(employeeId).stream().map(EmployeeMeeting::getDate).toList();
		return numbers.compare(users.findById(employeeId).orElseThrow(), held.isEmpty() ? null : held.get(0),
			held.size() < 2 ? null : held.get(1), a.getFrequency(), today(), withCallIns);
	}

	/**
	 * The numbers from a meeting already held, for anyone who can read its notes: what was on screen when it
	 * was saved. For one from before those were kept, worked out again as of that day, without haircut times.
	 */
	public MeetingNumbers savedNumbers(User viewer, Long id) {
		EmployeeMeeting m = find(id);
		if (!canRead(viewer, m.getEmployeeId())) throw forbidden("You can only see meetings for people you meet with");
		MeetingNumbers saved = stored(m);
		if (saved == null) {
			List<LocalDate> earlier = meetings.findByEmployeeIdOrderByDateDescIdDesc(m.getEmployeeId()).stream()
				.map(EmployeeMeeting::getDate).filter(d -> d.isBefore(m.getDate())).toList();
			MeetingFrequency frequency = assignments.findById(m.getAssignmentId()).map(MeetingAssignment::getFrequency).orElse(MeetingFrequency.WEEKLY);
			saved = new MeetingNumbers(numbers.compare(users.findById(m.getEmployeeId()).orElseThrow(), earlier.isEmpty() ? null : earlier.get(0),
				earlier.size() < 2 ? null : earlier.get(1), frequency, m.getDate(), true), null);
		}
		return seesCallIns(viewer, m.getEmployeeId()) ? saved
			: new MeetingNumbers(ReviewNumbersService.withoutCallIns(saved.numbers()), saved.haircuts());
	}

	private MeetingNumbers stored(EmployeeMeeting m) {
		if (m.getNumbers() == null) return null;
		try {
			return json.readValue(m.getNumbers(), MeetingNumbers.class);
		} catch (JsonProcessingException e) {
			log.warn("Couldn't read the numbers saved with meeting {}", m.getId(), e);
			return null;
		}
	}

	/** What's on screen now, to keep with the meeting. Call ins are kept too and left out again for whoever can't see them. */
	private String snapshot(MeetingAssignment a) {
		try {
			return json.writeValueAsString(new MeetingNumbers(numbersNow(a, true),
				haircuts.shownToday(users.findById(a.getEmployeeId()).orElseThrow(), today())));
		} catch (JsonProcessingException e) {
			log.warn("Couldn't keep the numbers with a meeting", e);
			return null;
		}
	}

	/** How long their haircuts take next to the time booked for them. Seen by the same people as {@link #numbers}. */
	public HaircutTimesService.HaircutTimes haircutTimes(User viewer, Long employeeId) {
		inMeeting(viewer, employeeId);
		User employee = users.findById(employeeId).orElseThrow();
		// The employee gets what their manager is looking at, without asking Salon Ultimate twice.
		HaircutTimesService.HaircutTimes shown = viewer.getUserId().equals(employeeId) ? haircuts.shownToday(employee, today()) : null;
		return shown != null ? shown : haircuts.forStylist(employee, today());
	}

	public MeetingView add(User viewer, MeetingInput input) {
		if (input == null || input.employeeId() == null) throw bad("Pick an employee");
		MeetingAssignment a = assignmentHeldBy(viewer, input.employeeId());
		if (a == null) throw forbidden("You can only record meetings with people assigned to you");
		EmployeeMeeting m = new EmployeeMeeting();
		m.setAssignmentId(a.getId());
		m.setEmployeeId(a.getEmployeeId());
		m.setManagerId(viewer.getUserId());
		m.setCreatedAt(LocalDateTime.now(zone));
		fill(m, input);
		m.setNumbers(snapshot(a));
		EmployeeMeeting saved = meetings.save(m);
		open.deleteByEmployeeId(saved.getEmployeeId());
		checkOff(saved, input.topicIds());
		// The notes themselves stay off phone lock screens.
		push.notify(NotificationKind.MEETINGS, List.of(saved.getEmployeeId()), "Meeting notes added",
			name(viewer) + " added notes from your meeting on " + DAY.format(saved.getDate()) + ". Your numbers are there too.", PAGE);
		return views(viewer, List.of(saved)).get(0);
	}

	/** Whoever wrote a meeting up can fix it while they're still assigned to that employee. It shows as edited. */
	public MeetingView edit(User viewer, Long id, MeetingInput input) {
		EmployeeMeeting m = find(id);
		if (!canEdit(viewer, m, assignmentHeldBy(viewer, m.getEmployeeId()) != null)) {
			throw forbidden("Only the manager who recorded this meeting can change it");
		}
		if (input == null) throw bad("Write what was discussed");
		fill(m, input);
		m.setEditedAt(LocalDateTime.now(zone));
		return views(viewer, List.of(meetings.save(m))).get(0);
	}

	/** Owners only, so a manager can't take a meeting off the record. */
	public void delete(User viewer, Long id) {
		if (viewer.getRoles() != Role.OWNER) throw forbidden("Only owners can delete a meeting");
		meetings.delete(find(id));
	}

	private void fill(EmployeeMeeting m, MeetingInput input) {
		LocalDate today = today();
		if (input.date() == null) throw bad("Pick the day you met");
		if (input.date().isAfter(today)) throw bad("The meeting date can't be in the future");
		if (input.date().isBefore(today.minusYears(1))) throw bad("The meeting date can't be more than a year ago");
		String notes = input.notes() == null ? "" : input.notes().trim();
		if (notes.isEmpty()) throw bad("Write what was discussed");
		if (notes.length() > MAX_NOTES) throw bad("Notes are limited to " + MAX_NOTES + " characters");
		if (meetings.findByEmployeeIdAndDate(m.getEmployeeId(), input.date()).filter(x -> !x.getId().equals(m.getId())).isPresent()) {
			throw new ResponseStatusException(HttpStatus.CONFLICT,
				"There's already a meeting on " + DAY.format(input.date()) + ". Change that one instead.");
		}
		m.setDate(input.date());
		m.setNotes(notes);
	}

	// ---- Who meets with whom: managers and up --------------------------------

	/** Who is meeting with whom. A general manager sees it for the people ranked below them. */
	public MeetingRecord record(User viewer) {
		requireAssigner(viewer);
		List<User> everyone = users.findAll();
		Map<Long, User> byId = byId(everyone);
		List<AssignmentView> all = current(viewer, today());
		Set<Long> taken = all.stream().map(AssignmentView::employeeId).collect(Collectors.toSet());
		Set<Long> withMeetings = meetings.latest().stream().map(Latest::getEmployeeId).collect(Collectors.toSet());
		return new MeetingRecord(
			all.stream().filter(a -> outranks(viewer, byId.get(a.employeeId()))).toList(),
			people(everyone, u -> canBeManager(viewer, u)),
			people(everyone, u -> isEmployee(u) && outranks(viewer, u) && !taken.contains(u.getUserId())),
			ended(viewer, byId, withMeetings),
			viewer.getRoles() != Role.OWNER ? List.of() : people(everyone, u -> withMeetings.contains(u.getUserId())));
	}

	private List<EndedView> ended(User viewer, Map<Long, User> byId, Set<Long> withMeetings) {
		Set<Long> current = assignments.findByEndedAtIsNull().stream().map(MeetingAssignment::getEmployeeId).collect(Collectors.toSet());
		Map<Long, MeetingAssignment> last = new HashMap<>();
		for (MeetingAssignment a : assignments.findByEndedAtIsNotNull()) {
			if (!current.contains(a.getEmployeeId())) last.merge(a.getEmployeeId(), a, (x, y) -> x.getId() > y.getId() ? x : y);
		}
		Map<Long, Integer> running = runningGoals(today());
		Set<Long> skipped = skips.findAll().stream().map(MeetingSkip::getEmployeeId).collect(Collectors.toSet());
		return last.values().stream()
			.filter(a -> byId.containsKey(a.getEmployeeId()) && isEmployee(byId.get(a.getEmployeeId())))
			.filter(a -> viewer.getRoles() == Role.OWNER
				|| (a.getManagerId().equals(viewer.getUserId()) && stillHolds(viewer, byId.get(a.getEmployeeId()))))
			.filter(a -> withMeetings.contains(a.getEmployeeId()) || skipped.contains(a.getEmployeeId()) || running.containsKey(a.getEmployeeId()))
			.map(a -> new EndedView(a.getEmployeeId(), name(byId.get(a.getEmployeeId())), nameOf(byId.get(a.getManagerId())),
				a.getFrequency(), a.getEndedAt().toLocalDate(), running.getOrDefault(a.getEmployeeId(), 0)))
			.sorted(Comparator.comparing((EndedView e) -> e.employeeName().toLowerCase())).toList();
	}

	/** How many goals each employee has running; people without any aren't in it. */
	private Map<Long, Integer> runningGoals(LocalDate today) {
		return goals.findByStoppedOnIsNullAndReachByGreaterThanEqualOrderByIdAsc(today).stream()
			.collect(Collectors.toMap(g -> g.getEmployeeId(), g -> 1, Integer::sum));
	}

	/** Assign one manager to several employees. All or nothing. Synchronized so no one ends up with two managers. */
	public synchronized void assign(User viewer, AssignInput input) {
		requireAssigner(viewer);
		if (input == null || input.managerId() == null) throw bad("Pick a manager");
		if (input.employeeIds() == null || input.employeeIds().isEmpty()) throw bad("Pick at least one employee");
		if (input.frequency() == null) throw bad("Pick weekly or monthly");
		User manager = pickManager(viewer, input.managerId());
		LocalDate firstDue = input.firstDue() == null ? input.frequency().after(today()) : checkDue(input.firstDue());
		List<MeetingAssignment> created = new ArrayList<>();
		List<String> names = new ArrayList<>();
		for (Long id : new LinkedHashSet<>(input.employeeIds())) {
			User employee = id == null ? null : users.findById(id).orElse(null);
			if (employee == null || !isEmployee(employee)) throw bad("One of those people isn't on the team anymore");
			if (!outranks(viewer, employee)) throw forbidden("Only someone with a higher role than yours can assign meetings with " + name(employee));
			checkPair(manager, employee);
			if (assignments.findFirstByEmployeeIdAndEndedAtIsNull(id).isPresent()) {
				throw new ResponseStatusException(HttpStatus.CONFLICT, name(employee) + " already has someone assigned. Change that one instead.");
			}
			MeetingAssignment a = new MeetingAssignment();
			a.setEmployeeId(id);
			a.setManagerId(manager.getUserId());
			a.setFrequency(input.frequency());
			a.setFirstDue(firstDue);
			a.setAssignedBy(viewer.getUserId());
			a.setAssignedAt(LocalDateTime.now(zone));
			created.add(a);
			names.add(name(employee));
		}
		assignments.saveAll(created);
		tellManager(viewer, manager, input.frequency(), names);
	}

	/** Change the manager, how often, or (until the first meeting is held) when the first one is due. */
	public synchronized void change(User viewer, Long id, ChangeInput input) {
		MeetingAssignment a = changeable(viewer, id);
		if (input == null || input.managerId() == null) throw bad("Pick a manager");
		if (input.frequency() == null) throw bad("Pick weekly or monthly");
		User employee = users.findById(a.getEmployeeId()).orElseThrow(MeetingService::assignmentGone);
		User manager = pickManager(viewer, input.managerId());
		checkPair(manager, employee);
		if (input.firstDue() != null && !input.firstDue().equals(a.getFirstDue()) && !meetings.existsByAssignmentId(a.getId())
				&& skips.findByEmployeeIdOrderByDueDateDescIdDesc(a.getEmployeeId()).stream().noneMatch(s -> s.getAssignmentId().equals(a.getId()))) {
			a.setFirstDue(checkDue(input.firstDue()));
		}
		boolean newManager = !manager.getUserId().equals(a.getManagerId());
		a.setManagerId(manager.getUserId());
		a.setFrequency(input.frequency());
		assignments.save(a);
		if (newManager) {
			// A meeting the last manager left open isn't the new one's.
			open.deleteByEmployeeId(a.getEmployeeId());
			tellManager(viewer, manager, input.frequency(), List.of(name(employee)));
		}
	}

	/**
	 * Stop the weekly or monthly meetings. Everything already on file stays, and shows again if they're assigned
	 * later. Not while a goal is running or a meeting is in progress, so neither is left behind.
	 */
	public synchronized void end(User viewer, Long id) {
		MeetingAssignment a = changeable(viewer, id);
		String employee = nameOf(users.findById(a.getEmployeeId()).orElse(null));
		if (openFor(a.getEmployeeId()) != null) {
			throw conflict(employee + "'s meeting has started and isn't saved. Save it, or close it without saving, before ending their meetings.");
		}
		int running = runningGoals(today()).getOrDefault(a.getEmployeeId(), 0);
		if (running > 0) {
			throw conflict(employee + " still has " + (running == 1 ? "a goal" : running + " goals") + " running. An owner or the manager who meets with them has to stop "
				+ (running == 1 ? "it" : "them") + " before their meetings can end.");
		}
		a.setEndedAt(LocalDateTime.now(zone));
		assignments.save(a);
		open.deleteByEmployeeId(a.getEmployeeId());
	}

	private MeetingAssignment changeable(User viewer, Long id) {
		requireAssigner(viewer);
		MeetingAssignment a = assignments.findById(id).filter(x -> x.getEndedAt() == null).orElseThrow(MeetingService::assignmentGone);
		if (!canChange(viewer, users.findById(a.getEmployeeId()).orElse(null), users.findById(a.getManagerId()).orElse(null))) {
			throw forbidden("Only an owner can change that one");
		}
		return a;
	}

	private User pickManager(User viewer, Long id) {
		return users.findById(id).filter(u -> canBeManager(viewer, u)).orElseThrow(() -> bad("Pick a manager from the list"));
	}

	private static void checkPair(User manager, User employee) {
		if (!outranks(manager, employee)) {
			throw bad(name(manager) + " can't be assigned to meet with " + name(employee) + ". Pick someone with a higher role.");
		}
	}

	private LocalDate checkDue(LocalDate due) {
		if (due.isBefore(today())) throw bad("The first due date can't be in the past");
		return due;
	}

	private void tellManager(User viewer, User manager, MeetingFrequency frequency, List<String> names) {
		if (manager.getUserId().equals(viewer.getUserId())) return;
		push.notify(NotificationKind.MEETINGS, List.of(manager.getUserId()), "Employee meetings assigned to you",
			"Meet " + (frequency == MeetingFrequency.WEEKLY ? "weekly" : "monthly") + " with " + String.join(", ", names) + ".", PAGE);
	}

	// ---- Reminders -----------------------------------------------------------

	@Scheduled(cron = "0 0 9 * * *", zone = "${app.time-zone:America/Chicago}")
	public void sendReminders() {
		remind(today());
	}

	/** One message to each manager: the morning a meeting is due, then once a week while it's overdue. */
	public void remind(LocalDate today) {
		Map<Long, List<AssignmentView>> byManager = current(null, today).stream()
			.filter(a -> a.status() == DueStatus.DUE_TODAY || a.status() == DueStatus.OVERDUE)
			.filter(a -> ChronoUnit.DAYS.between(a.nextDue(), today) % 7 == 0)
			.collect(Collectors.groupingBy(AssignmentView::managerId));
		byManager.forEach((managerId, list) -> push.notify(NotificationKind.MEETINGS, List.of(managerId),
			list.size() == 1 ? "Employee meeting due" : list.size() + " employee meetings due",
			list.stream().map(a -> a.employeeName() + (a.status() == DueStatus.OVERDUE ? " (was due " + DAY.format(a.nextDue()) + ")" : " (today)"))
				.collect(Collectors.joining(", ")), PAGE));
	}

	// ---- Topics owners want brought up ---------------------------------------

	/**
	 * The owner's list, newest first, with who each topic still has to be brought up with. A topic for
	 * everyone covers every employee, including ones without a manager yet: it waits until each is checked off.
	 */
	public TopicList topics(User viewer) {
		requireOwner(viewer);
		List<User> everyone = users.findAll();
		Map<Long, User> byId = byId(everyone);
		Set<String> done = done();
		List<Person> employees = people(everyone, MeetingService::isEmployee);
		List<Long> all = employees.stream().map(Person::userId).toList();
		return new TopicList(topics.findAllByOrderByCreatedAtDescIdDesc().stream().map(t -> {
			List<Long> who = t.getEmployeeId() == null ? all : List.of(t.getEmployeeId());
			List<String> waiting = who.stream().filter(id -> !done.contains(t.getId() + ":" + id))
				.map(id -> byId.containsKey(id) ? name(byId.get(id)) : "A former employee").sorted().toList();
			User employee = t.getEmployeeId() == null ? null : byId.get(t.getEmployeeId());
			User by = t.getCreatedById() == null ? null : byId.get(t.getCreatedById());
			return new TopicView(t.getId(), t.getText(), t.getEmployeeId(), employee == null ? null : name(employee),
				by == null ? null : name(by), t.getCreatedAt(), waiting);
		}).toList(), employees);
	}

	public TopicView addTopic(User viewer, TopicInput input) {
		requireOwner(viewer);
		String text = input == null || input.text() == null ? "" : input.text().trim();
		if (text.isEmpty()) throw bad("Write what to discuss");
		if (text.length() > TOPIC_LENGTH) throw bad("Keep it under " + TOPIC_LENGTH + " characters");
		if (input.employeeId() != null && users.findById(input.employeeId()).filter(MeetingService::isEmployee).isEmpty()) {
			throw bad("Pick someone who works shifts, or everyone");
		}
		MeetingTopic t = new MeetingTopic();
		t.setText(text);
		t.setEmployeeId(input.employeeId());
		t.setCreatedById(viewer.getUserId());
		t.setCreatedAt(LocalDateTime.now(zone));
		Long id = topics.save(t).getId();
		return topics(viewer).topics().stream().filter(v -> v.id().equals(id)).findFirst().orElseThrow();
	}

	@org.springframework.transaction.annotation.Transactional
	public void deleteTopic(User viewer, Long id) {
		requireOwner(viewer);
		if (!topics.existsById(id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "That topic is gone");
		topicsDone.deleteByTopicId(id);
		topics.deleteById(id);
	}

	/** What the owner wants brought up with this employee and hasn't been yet, for the manager who meets with them. */
	public List<PendingTopic> topicsFor(User viewer, Long employeeId) {
		if (assignmentHeldBy(viewer, employeeId) == null) throw forbidden("You can only see topics for people you meet with");
		return pending(employeeId).stream()
			.map(t -> new PendingTopic(t.getId(), t.getText(), t.getEmployeeId() == null)).toList();
	}

	/** The topics still waiting for this employee, oldest first. */
	private List<MeetingTopic> pending(Long employeeId) {
		Set<String> done = done();
		return topics.findAllByOrderByCreatedAtDescIdDesc().stream()
			.filter(t -> t.getEmployeeId() == null || t.getEmployeeId().equals(employeeId))
			.filter(t -> !done.contains(t.getId() + ":" + employeeId))
			.sorted(Comparator.comparing(MeetingTopic::getCreatedAt).thenComparing(MeetingTopic::getId))
			.toList();
	}

	/** Every topic checked off, as "topicId:employeeId". */
	private Set<String> done() {
		return topicsDone.findAll().stream().map(d -> d.getTopicId() + ":" + d.getEmployeeId()).collect(Collectors.toSet());
	}

	/** Marks the topics the manager checked off as covered for this employee. Ids that aren't theirs, or are done, are skipped. */
	private void checkOff(EmployeeMeeting meeting, List<Long> topicIds) {
		if (topicIds == null || topicIds.isEmpty()) return;
		Set<Long> open = pending(meeting.getEmployeeId()).stream().map(MeetingTopic::getId).collect(Collectors.toSet());
		for (Long id : new LinkedHashSet<>(topicIds)) {
			if (open.contains(id)) topicsDone.save(new MeetingTopicDone(id, meeting.getEmployeeId(), meeting.getId(), LocalDateTime.now(zone)));
		}
	}

	private static void requireOwner(User viewer) {
		if (viewer.getRoles() != Role.OWNER) throw forbidden("Only owners can set meeting topics");
	}

	// ---- Rules ---------------------------------------------------------------

	private static boolean isAssigner(User u) {
		return u.getRoles().canManageSite();
	}

	/** Someone meetings can be held with: anyone who works shifts. */
	private static boolean isEmployee(User u) {
		return u.isActive() && u.getRoles().isScheduled();
	}

	private static boolean outranks(User a, User b) {
		return a != null && b != null && a.getRoles().outranks(b.getRoles());
	}

	/** Managers and up can be given meetings; only an owner can give them to an owner. */
	private static boolean canBeManager(User assigner, User u) {
		return u.isActive() && u.getRoles().canManageSite() && (u.getRoles() != Role.OWNER || assigner.getRoles() == Role.OWNER);
	}

	private static boolean canChange(User viewer, User employee, User manager) {
		return isAssigner(viewer) && outranks(viewer, employee)
			&& (viewer.getRoles() == Role.OWNER || manager == null || manager.getRoles() != Role.OWNER);
	}

	/** The manager is still here, is still a manager, and ranks above the employee. */
	private static boolean stillHolds(User manager, User employee) {
		return manager != null && manager.isActive() && manager.getRoles().canManageSite() && outranks(manager, employee);
	}

	private static boolean meetsWith(User viewer, AssignmentView a) {
		return a.managerId().equals(viewer.getUserId()) && a.status() != DueStatus.NEEDS_MANAGER;
	}

	/** The current assignment for this employee, if {@code viewer} is the one who meets with them. */
	MeetingAssignment assignmentHeldBy(User viewer, Long employeeId) {
		User employee = users.findById(employeeId).filter(MeetingService::isEmployee).orElse(null);
		if (!stillHolds(viewer, employee)) return null;
		return assignments.findFirstByEmployeeIdAndEndedAtIsNull(employeeId)
			.filter(a -> a.getManagerId().equals(viewer.getUserId())).orElse(null);
	}

	/** Owners, the employee, and the manager who meets with them, or did last if their meetings ended. */
	boolean canRead(User viewer, Long employeeId) {
		return viewer.getRoles() == Role.OWNER
			|| (viewer.getRoles().isStaff() && viewer.getUserId().equals(employeeId))
			|| metLast(viewer, employeeId);
	}

	/** The manager who meets with this employee now, or who did last and nobody has since. */
	private boolean metLast(User viewer, Long employeeId) {
		return stillHolds(viewer, users.findById(employeeId).filter(MeetingService::isEmployee).orElse(null))
			&& assignments.findFirstByEmployeeIdOrderByIdDesc(employeeId).filter(a -> a.getManagerId().equals(viewer.getUserId())).isPresent();
	}

	boolean canStopGoals(User viewer, Long employeeId) {
		return viewer.getRoles() == Role.OWNER || metLast(viewer, employeeId);
	}

	private static boolean canEdit(User viewer, EmployeeMeeting m, boolean assigned) {
		return assigned && m.getManagerId().equals(viewer.getUserId());
	}

	private static void requireStaff(User viewer) {
		if (!viewer.getRoles().isStaff()) throw forbidden("Staff only");
	}

	private static void requireAssigner(User viewer) {
		if (!isAssigner(viewer)) throw forbidden("Only managers and up can assign meetings");
	}

	// ---- Views ---------------------------------------------------------------

	/** Every current assignment for people still on the team, soonest due first. {@code viewer} is null for reminders. */
	private List<AssignmentView> current(User viewer, LocalDate today) {
		Map<Long, User> people = byId(users.findAll());
		Map<Long, LocalDate> lastByEmployee = new HashMap<>();
		Map<Long, LocalDate> lastByAssignment = new HashMap<>();
		for (Latest l : meetings.latest()) {
			lastByAssignment.put(l.getAssignmentId(), l.getLastDate());
			lastByEmployee.merge(l.getEmployeeId(), l.getLastDate(), (a, b) -> a.isAfter(b) ? a : b);
		}
		Map<Long, LocalDate> skippedByAssignment = new HashMap<>();
		Set<Long> skippedWith = new java.util.HashSet<>();
		for (MeetingSkip s : skips.findAll()) {
			skippedByAssignment.merge(s.getAssignmentId(), s.getCountsFrom(), (a, b) -> a.isAfter(b) ? a : b);
			skippedWith.add(s.getEmployeeId());
		}
		Map<Long, Integer> running = runningGoals(today);
		Map<Long, OpenMeeting> inProgress = open.findAll().stream().collect(Collectors.toMap(OpenMeeting::getEmployeeId, Function.identity()));
		return assignments.findByEndedAtIsNull().stream()
			.filter(a -> people.containsKey(a.getEmployeeId()) && isEmployee(people.get(a.getEmployeeId())))
			.map(a -> {
				User employee = people.get(a.getEmployeeId());
				User manager = people.get(a.getManagerId());
				LocalDate last = lastByAssignment.get(a.getId());
				LocalDate skipped = skippedByAssignment.get(a.getId());
				LocalDate due = nextDue(a, last, skipped);
				OpenMeeting o = inProgress.get(a.getEmployeeId());
				return new AssignmentView(a.getId(), a.getEmployeeId(), name(employee), a.getManagerId(), nameOf(manager),
					a.getFrequency(), lastByEmployee.get(a.getEmployeeId()), due, status(manager, employee, due, today),
					last != null || skipped != null, viewer != null && canChange(viewer, employee, manager),
					o != null && o.getManagerId().equals(a.getManagerId()) && stillHolds(manager, employee) ? o.getStartedAt() : null,
					running.getOrDefault(a.getEmployeeId(), 0), lastByEmployee.containsKey(a.getEmployeeId())
						|| skippedWith.contains(a.getEmployeeId()) || running.containsKey(a.getEmployeeId()));
			})
			.sorted(Comparator.comparing(AssignmentView::nextDue).thenComparing(a -> a.employeeName().toLowerCase()))
			.toList();
	}

	/** A week or month after the last one held or skipped, but never before the first due date (an old meeting can be written up late). */
	private static LocalDate nextDue(MeetingAssignment a, LocalDate held, LocalDate skipped) {
		LocalDate last = held == null || (skipped != null && skipped.isAfter(held)) ? skipped : held;
		if (last == null) return a.getFirstDue();
		LocalDate next = a.getFrequency().after(last);
		return next.isBefore(a.getFirstDue()) ? a.getFirstDue() : next;
	}

	private static DueStatus status(User manager, User employee, LocalDate due, LocalDate today) {
		if (!stillHolds(manager, employee)) return DueStatus.NEEDS_MANAGER;
		if (employee.getInactiveSince() != null) return DueStatus.ON_LEAVE;
		if (due.isBefore(today)) return DueStatus.OVERDUE;
		return due.equals(today) ? DueStatus.DUE_TODAY : DueStatus.UPCOMING;
	}

	/** {@code list} is all one employee's. */
	private List<MeetingView> views(User viewer, List<EmployeeMeeting> list) {
		if (list.isEmpty()) return List.of();
		Long employeeId = list.get(0).getEmployeeId();
		boolean assigned = assignmentHeldBy(viewer, employeeId) != null;
		Map<Long, User> people = byId(users.findAllById(
			Stream.concat(Stream.of(employeeId), list.stream().map(EmployeeMeeting::getManagerId)).distinct().toList()));
		return list.stream().map(m -> new MeetingView(m.getId(), m.getEmployeeId(), nameOf(people.get(m.getEmployeeId())),
			nameOf(people.get(m.getManagerId())), m.getDate(), m.getNotes(), m.getEditedAt(),
			canEdit(viewer, m, assigned), viewer.getRoles() == Role.OWNER)).toList();
	}

	private static List<Person> people(List<User> everyone, Predicate<User> which) {
		return everyone.stream().filter(which)
			.sorted(Comparator.comparing(u -> name(u).toLowerCase()))
			.map(u -> new Person(u.getUserId(), name(u), u.getRoles())).toList();
	}

	private static Map<Long, User> byId(List<User> list) {
		return list.stream().collect(Collectors.toMap(User::getUserId, Function.identity()));
	}

	private LocalDate today() {
		return LocalDate.now(zone);
	}

	private EmployeeMeeting find(Long id) {
		return meetings.findById(id)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "That meeting isn't on record anymore"));
	}

	private static String nameOf(User u) {
		return u == null ? "Former employee" : name(u);
	}

	private static String name(User u) {
		String n = ((u.getFirstName() == null ? "" : u.getFirstName()) + " " + (u.getLastName() == null ? "" : u.getLastName())).trim();
		return n.isEmpty() ? u.getEmail() : n;
	}

	private static ResponseStatusException assignmentGone() {
		return new ResponseStatusException(HttpStatus.NOT_FOUND, "That assignment has already ended");
	}

	private static ResponseStatusException forbidden(String message) {
		return new ResponseStatusException(HttpStatus.FORBIDDEN, message);
	}

	private static ResponseStatusException conflict(String message) {
		return new ResponseStatusException(HttpStatus.CONFLICT, message);
	}

	private static ResponseStatusException bad(String message) {
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
	}
}
