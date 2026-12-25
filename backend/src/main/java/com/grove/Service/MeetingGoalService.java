package com.grove.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.grove.Domain.GoalMeasure;
import com.grove.Domain.GoalMeasure.Unit;
import com.grove.Domain.MeetingGoal;
import com.grove.Domain.NotificationKind;
import com.grove.Domain.ScheduleWeek;
import com.grove.Domain.User;
import com.grove.Domain.WeeklyStat;
import com.grove.Repository.MeetingGoalRepository;
import com.grove.Repository.ScheduleWeekRepository;
import com.grove.Repository.ShiftRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.WeeklyStatRepository;
import com.grove.Service.DailyStatsService.WeekSoFar;

/**
 * Goals set in employee meetings: a weekly number (Saturday to Friday) to reach by a date. Only the
 * manager who meets with someone sets them; the employee, that manager, and owners see them.
 *
 * Where someone is now comes from two places, each shown with its dates: the last finished week
 * they worked, and this week so far, which grows each night after the salon's pull.
 */
@Service
public class MeetingGoalService {

	private static final Logger log = LoggerFactory.getLogger(MeetingGoalService.class);
	private static final BigDecimal MAX_TARGET = new BigDecimal("100000");
	/** Numbers older than this aren't mentioned in a reminder. */
	private static final int OLD_DAYS = 21;
	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMM d", Locale.US);
	private static final DateTimeFormatter WEEKDAY = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US);

	/** One week's number. */
	public record WeekValue(LocalDate weekStart, BigDecimal value) {}

	/**
	 * {@code rate}: an average, so there's no "to go". {@code startedAt}: the last finished week when it was
	 * set. {@code latest}: the last finished week they worked. {@code soFar}: this week, null when nothing is
	 * in. {@code weeksReached} of {@code weeksCounted}: finished weeks since it was set. {@code reached}: the
	 * latest finished week made it, or this week's total already has. {@code current}: false once its date
	 * passed or it was stopped.
	 */
	public record GoalView(Long id, GoalMeasure measure, String label, Unit unit, boolean rate, BigDecimal target, LocalDate setOn,
		LocalDate reachBy, LocalDate stoppedOn, String setByName, WeekValue startedAt, WeekValue latest, BigDecimal soFar,
		int weeksReached, int weeksCounted, boolean reached, boolean current) {}

	/** Something a goal can be set on, with their latest finished week as a starting point. */
	public record MeasureView(GoalMeasure measure, String label, Unit unit, WeekValue latest) {}

	/**
	 * Current goals first, then past ones, newest first. {@code through}: the last day in this week's numbers,
	 * null when none are in; {@code missing}: earlier days this week that aren't in them. {@code measures} is
	 * empty unless the viewer can set goals.
	 */
	public record GoalList(boolean linked, boolean canSet, LocalDate through, List<LocalDate> missing, List<GoalView> goals,
		List<MeasureView> measures) {}

	public record GoalInput(GoalMeasure measure, BigDecimal target, LocalDate reachBy) {}

	private final MeetingGoalRepository goals;
	private final MeetingService meetings;
	private final UserRepository users;
	private final WeeklyStatRepository weeks;
	private final DailyStatsService days;
	private final ShiftRepository shifts;
	private final ScheduleWeekRepository schedule;
	private final ClosedDayService closedDays;
	private final PushService push;
	private final ZoneId zone;

	public MeetingGoalService(MeetingGoalRepository goals, MeetingService meetings, UserRepository users, WeeklyStatRepository weeks,
			DailyStatsService days, ShiftRepository shifts, ScheduleWeekRepository schedule, ClosedDayService closedDays,
			PushService push, @Value("${app.time-zone:America/Chicago}") String zone) {
		this.goals = goals;
		this.meetings = meetings;
		this.users = users;
		this.weeks = weeks;
		this.days = days;
		this.shifts = shifts;
		this.schedule = schedule;
		this.closedDays = closedDays;
		this.push = push;
		this.zone = ZoneId.of(zone);
	}

	// ---- Seeing and setting goals ---------------------------------------------

	public GoalList list(User viewer, Long employeeId) {
		if (!meetings.canRead(viewer, employeeId)) throw forbidden("You can only see goals for people you meet with");
		return list(viewer, employee(employeeId), today());
	}

	/** Synchronized so two taps don't set the same goal twice. */
	public synchronized GoalList add(User viewer, Long employeeId, GoalInput input) {
		requireManagerOf(viewer, employeeId);
		User employee = employee(employeeId);
		if (input == null || input.measure() == null) throw bad("Pick what the goal is for");
		if (!linked(employee)) throw bad("Match their account to a Salon Ultimate name first, so there are numbers to go by");
		if (!input.measure().appliesTo(employee.getRoles())) throw bad("Receptionists don't have " + input.measure().label().toLowerCase() + " numbers");
		LocalDate today = today();
		if (goals.findByEmployeeIdOrderByIdAsc(employeeId).stream().anyMatch(g -> g.isCurrent(today) && g.getMeasure() == input.measure())) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "There's already a goal for " + input.measure().label() + ". Change that one instead.");
		}
		MeetingGoal g = new MeetingGoal();
		g.setEmployeeId(employeeId);
		g.setMeasure(input.measure());
		g.setSetOn(today);
		g.setSetBy(viewer.getUserId());
		g.setCreatedAt(LocalDateTime.now(zone));
		fill(g, input, today);
		goals.save(g);
		return list(viewer, employee, today);
	}

	/** A new target or date. What it measures stays. */
	public GoalList change(User viewer, Long id, GoalInput input) {
		MeetingGoal g = currentGoal(viewer, id);
		if (input == null) throw bad("Enter the goal");
		fill(g, input, today());
		goals.save(g);
		return list(viewer, employee(g.getEmployeeId()), today());
	}

	/** Stop a goal. One set today was likely a mistake and goes away; an older one moves to past goals. */
	public GoalList stop(User viewer, Long id) {
		MeetingGoal g = currentGoal(viewer, id);
		if (g.getSetOn().equals(today())) {
			goals.delete(g);
		} else {
			g.setStoppedOn(today());
			goals.save(g);
		}
		return list(viewer, employee(g.getEmployeeId()), today());
	}

	private static void fill(MeetingGoal g, GoalInput input, LocalDate today) {
		BigDecimal target = input.target();
		if (target == null || target.signum() <= 0) throw bad("Enter a goal above zero");
		if (target.compareTo(MAX_TARGET) > 0) throw bad("That goal is too high to be a week's number");
		if (input.reachBy() == null) throw bad("Pick the day to reach it by");
		if (!input.reachBy().isAfter(today)) throw bad("Pick a day after today");
		if (input.reachBy().isAfter(today.plusYears(1))) throw bad("Pick a day within the next year");
		boolean whole = g.getMeasure().unit() == Unit.NUMBER;
		BigDecimal rounded = target.setScale(whole ? 0 : 2, RoundingMode.HALF_UP);
		if (rounded.signum() == 0) throw bad("Enter a goal above zero");
		g.setTarget(rounded);
		g.setReachBy(input.reachBy());
	}

	private MeetingGoal currentGoal(User viewer, Long id) {
		MeetingGoal g = goals.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "That goal is gone"));
		requireManagerOf(viewer, g.getEmployeeId());
		if (!g.isCurrent(today())) throw bad("That goal has ended. Set a new one instead.");
		return g;
	}

	private void requireManagerOf(User viewer, Long employeeId) {
		if (meetings.assignmentHeldBy(viewer, employeeId) == null) throw forbidden("You can only set goals for people you meet with");
	}

	private GoalList list(User viewer, User employee, LocalDate today) {
		Numbers n = numbers(employee, today);
		boolean canSet = meetings.assignmentHeldBy(viewer, employee.getUserId()) != null;
		List<MeetingGoal> all = goals.findByEmployeeIdOrderByIdAsc(employee.getUserId());
		Map<Long, String> names = users.findAllById(all.stream().map(MeetingGoal::getSetBy).distinct().toList()).stream()
			.collect(Collectors.toMap(User::getUserId, StatsService::name));
		List<GoalView> views = new ArrayList<>(all.stream().filter(g -> g.isCurrent(today))
			.map(g -> view(g, n, names.getOrDefault(g.getSetBy(), "Former employee"), today)).toList());
		all.stream().filter(g -> !g.isCurrent(today)).sorted(Comparator.comparing(MeetingGoal::getId).reversed())
			.map(g -> view(g, n, names.getOrDefault(g.getSetBy(), "Former employee"), today)).forEach(views::add);
		List<MeasureView> measures = !canSet || !n.linked() ? List.of() : Arrays.stream(GoalMeasure.values())
			.filter(m -> m.appliesTo(employee.getRoles()))
			.map(m -> new MeasureView(m, m.label(), m.unit(), latest(n, m, null))).toList();
		return new GoalList(n.linked(), canSet, n.soFar() == null ? null : n.soFar().through(),
			n.soFar() == null ? List.of() : n.soFar().missing(), views, measures);
	}

	// ---- Where they are now ----------------------------------------------------

	/** {@code worked}: finished weeks they worked, newest first. {@code soFar}: null once this week's own report is in. */
	private record Numbers(boolean linked, List<WeeklyStat> worked, WeekSoFar soFar) {}

	private Numbers numbers(User employee, LocalDate today) {
		if (!linked(employee)) return new Numbers(false, List.of(), null);
		String name = employee.getSalonUltimateName();
		List<WeeklyStat> all = weeks.findBySuNameIgnoreCaseOrderByWeekStartDesc(name);
		WeekSoFar soFar = weeks.findByWeekStart(GoalsService.weekStart(today)).isEmpty() ? days.weekSoFar(name, today) : null;
		return new Numbers(true, all.stream().filter(ReviewNumbersService::worked).toList(), soFar);
	}

	private static BigDecimal value(GoalMeasure m, WeeklyStat s) {
		BigDecimal v = m.of(s, PayService::exactPph);
		return v == null ? null : v.setScale(2, RoundingMode.HALF_UP);
	}

	/** The newest finished week with this number, among weeks that ended before {@code before} (null = any). */
	private static WeekValue latest(Numbers n, GoalMeasure m, LocalDate before) {
		return n.worked().stream().filter(s -> before == null || s.getWeekStart().plusDays(6).isBefore(before))
			.map(s -> new WeekValue(s.getWeekStart(), value(m, s))).filter(v -> v.value() != null).findFirst().orElse(null);
	}

	private static GoalView view(MeetingGoal g, Numbers n, String setBy, LocalDate today) {
		GoalMeasure m = g.getMeasure();
		boolean current = g.isCurrent(today);
		LocalDate last = g.getStoppedOn() != null ? g.getStoppedOn() : g.getReachBy();
		// Weeks that ended while it was running, plus the one its last day falls in.
		List<WeekValue> counted = n.worked().stream()
			.filter(s -> !s.getWeekStart().plusDays(6).isBefore(g.getSetOn()) && !s.getWeekStart().isAfter(last))
			.map(s -> new WeekValue(s.getWeekStart(), value(m, s))).filter(v -> v.value() != null).toList();
		int reachedWeeks = (int) counted.stream().filter(v -> v.value().compareTo(g.getTarget()) >= 0).count();
		WeekValue latest = current ? latest(n, m, null) : counted.stream().findFirst().orElse(null);
		BigDecimal soFar = current && n.soFar() != null ? value(m, n.soFar().totals()) : null;
		boolean reached = current
			? (!counted.isEmpty() && counted.get(0).value().compareTo(g.getTarget()) >= 0)
				|| (!m.isRate() && soFar != null && soFar.compareTo(g.getTarget()) >= 0)
			: reachedWeeks > 0;
		return new GoalView(g.getId(), m, m.label(), m.unit(), m.isRate(), g.getTarget(), g.getSetOn(), g.getReachBy(), g.getStoppedOn(),
			setBy, latest(n, m, g.getSetOn()), latest, soFar, reachedWeeks, counted.size(), reached, current);
	}

	// ---- Reminders ---------------------------------------------------------------

	/** 8am: last night's numbers were checked again at 6. */
	@Scheduled(cron = "0 0 8 * * *", zone = "${app.time-zone:America/Chicago}")
	public void sendReminders() {
		remind(today());
	}

	/**
	 * One message to each person with goals, on days they work: where they are this week and the last day
	 * that counts. Anyone can turn these off (they start on). Skipped on a day the salon is closed, a day
	 * they're not on the posted schedule, and while they're on leave.
	 */
	public void remind(LocalDate today) {
		if (closedDays.closedBetween(today, today).containsKey(today)) return;
		boolean posted = schedule.findById(GoalsService.weekStart(today)).map(ScheduleWeek::isPublished).orElse(false);
		Map<Long, List<MeetingGoal>> byEmployee = goals.findByStoppedOnIsNullAndReachByGreaterThanEqualOrderByIdAsc(today).stream()
			.collect(Collectors.groupingBy(MeetingGoal::getEmployeeId));
		byEmployee.forEach((id, list) -> {
			try {
				User u = users.findById(id).orElse(null);
				if (u == null || !u.isActive() || !u.getRoles().isScheduled() || u.getInactiveSince() != null) return;
				if (posted && !works(id, today)) return;
				push.notify(NotificationKind.GOAL_REMINDERS, List.of(id), list.size() == 1 ? "Your goal this week" : "Your goals this week",
					reminder(list, numbers(u, today), today), "/meetings");
			} catch (RuntimeException e) {
				log.warn("Goal reminder for {} failed", id, e);
			}
		});
	}

	private boolean works(Long userId, LocalDate day) {
		return shifts.findByUserIdAndDateBetweenOrderByDateAsc(userId, day, day).stream()
			.anyMatch(s -> !s.isRequestedOff() && s.getStart() != null && s.getEnd() != null);
	}

	/** Every number comes with the days it covers, so an old one never reads as today's. */
	private static String reminder(List<MeetingGoal> list, Numbers n, LocalDate today) {
		if (n.soFar() != null) {
			WeekSoFar w = n.soFar();
			String lines = list.stream().map(g -> {
				String label = g.getMeasure().label();
				BigDecimal now = value(g.getMeasure(), w.totals());
				String target = show(g.getMeasure(), g.getTarget());
				if (now == null) return label + ": goal " + target + ", no number yet";
				if (g.getMeasure().isRate()) return label + ": " + show(g.getMeasure(), now) + ", goal " + target;
				if (now.compareTo(g.getTarget()) >= 0) return label + ": " + show(g.getMeasure(), now) + ", goal of " + target + " reached";
				return label + ": " + show(g.getMeasure(), now) + " of " + target;
			}).collect(Collectors.joining(". "));
			String missing = w.missing().isEmpty() ? "" : " Not counting "
				+ w.missing().stream().map(d -> d.format(DateTimeFormatter.ofPattern("EEE", Locale.US))).collect(Collectors.joining(", ")) + ".";
			return "This week through " + w.through().format(WEEKDAY) + ". " + lines + "." + missing;
		}
		return "No numbers for this week yet. " + list.stream().map(g -> {
			GoalMeasure m = g.getMeasure();
			WeekValue last = latest(n, m, null);
			String line = m.label() + ": goal " + show(m, g.getTarget());
			if (last == null || last.weekStart().plusDays(6).isBefore(today.minusDays(OLD_DAYS))) return line;
			return line + ", " + show(m, last.value()) + " the week of " + DAY.format(last.weekStart()) + " to " + DAY.format(last.weekStart().plusDays(6));
		}).filter(Objects::nonNull).collect(Collectors.joining(". ")) + ".";
	}

	private static String show(GoalMeasure m, BigDecimal n) {
		NumberFormat f = m.unit() == Unit.NUMBER ? NumberFormat.getIntegerInstance(Locale.US) : NumberFormat.getCurrencyInstance(Locale.US);
		boolean cents = m.unit() == Unit.CENTS;
		f.setMinimumFractionDigits(cents ? 2 : 0);
		f.setMaximumFractionDigits(cents ? 2 : 0);
		// Never round up to a goal that isn't there yet.
		f.setRoundingMode(cents ? RoundingMode.HALF_UP : RoundingMode.DOWN);
		return f.format(n);
	}

	// ---- Helpers --------------------------------------------------------------------

	private static boolean linked(User u) {
		return u.getSalonUltimateName() != null && !u.getSalonUltimateName().isBlank();
	}

	private User employee(Long id) {
		return users.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "That person isn't on the team"));
	}

	private LocalDate today() {
		return LocalDate.now(zone);
	}

	private static ResponseStatusException forbidden(String message) {
		return new ResponseStatusException(HttpStatus.FORBIDDEN, message);
	}

	private static ResponseStatusException bad(String message) {
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
	}
}
