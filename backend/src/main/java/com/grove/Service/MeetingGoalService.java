package com.grove.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.Duration;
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
import com.grove.Domain.Shift;
import com.grove.Domain.User;
import com.grove.Domain.WeeklyStat;
import com.grove.Repository.MeetingGoalRepository;
import com.grove.Repository.ScheduleWeekRepository;
import com.grove.Repository.ShiftRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.WeeklyStatRepository;
import com.grove.Service.DailyStatsService.WeekSoFar;

/**
 * Goals set in employee meetings: a number to average each week (Saturday to Friday) until a date. Only
 * the manager who meets with someone sets them; the employee, that manager, and owners see them.
 *
 * On track or not goes by the average of the finished weeks they worked since it was set, so one slow
 * week or a vacation doesn't decide it. Today's target is what's left of this week's number, split over
 * the shifts they have left by hours.
 *
 * Where someone is now comes from two places, each shown with its dates: the last finished week
 * they worked, and this week so far, which grows each night after the salon's pull.
 */
@Service
public class MeetingGoalService {

	private static final Logger log = LoggerFactory.getLogger(MeetingGoalService.class);
	private static final BigDecimal MAX_TARGET = new BigDecimal("100000");
	/** At this share of the goal or more, but under it, they're close rather than behind. */
	private static final BigDecimal CLOSE = new BigDecimal("0.90");
	/** Numbers older than this aren't mentioned in a reminder. */
	private static final int OLD_DAYS = 21;
	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMM d", Locale.US);
	private static final DateTimeFormatter WEEKDAY = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US);

	/** STARTED: no full week to go by yet. MET and MISSED are for goals that ended. */
	public enum Standing { STARTED, ON_TRACK, CLOSE, BEHIND, MET, MISSED }

	/** One week's number. */
	public record WeekValue(LocalDate weekStart, BigDecimal value) {}

	/**
	 * {@code rate}: an average, so there's no "to go". {@code startedAt}: the last finished week when it was
	 * set. {@code latest}: the last finished week they worked. {@code soFar}: this week, null when nothing is
	 * in. {@code weeksReached} of {@code weeksCounted}: finished weeks they worked since it was set, going by
	 * each week's Friday. {@code reached}: the latest finished week made it, or this week's total already has.
	 * {@code current}: false once its date passed or it was stopped.
	 *
	 * {@code standing}: null when it ended without a full week. {@code average}: of the weeks counted, null
	 * without any. {@code weeksLeft}: including this one. {@code needed}: what each of those has to be for the
	 * average to make it, when it's under now; null for a rate. {@code leftThisWeek}: null for a rate or when
	 * that isn't known. {@code today}: today's target, null when they're off, it isn't known, or what's left
	 * is less than one a shift.
	 */
	public record GoalView(Long id, GoalMeasure measure, String label, Unit unit, boolean rate, BigDecimal target, LocalDate setOn,
		LocalDate reachBy, LocalDate stoppedOn, String setByName, WeekValue startedAt, WeekValue latest, BigDecimal soFar,
		int weeksReached, int weeksCounted, boolean reached, boolean current, Standing standing, BigDecimal average, int weeksLeft,
		BigDecimal needed, BigDecimal leftThisWeek, BigDecimal today) {}

	/**
	 * Their shifts this week. {@code posted}: the schedule is out, so the rest is known. {@code worksToday}:
	 * they have a shift today that isn't in the numbers yet. {@code waitingFor}: days they worked this week
	 * whose numbers aren't in, so there's no telling what's left.
	 */
	public record WeekPlan(boolean posted, boolean worksToday, int shiftsLeft, List<LocalDate> waitingFor) {}

	/** Something a goal can be set on, with their latest finished week as a starting point. */
	public record MeasureView(GoalMeasure measure, String label, Unit unit, WeekValue latest) {}

	/**
	 * Current goals first, then past ones, newest first. {@code through}: the last day in this week's numbers,
	 * null when none are in; {@code missing}: earlier days this week that aren't in them. {@code measures} is
	 * empty unless the viewer can set goals. {@code canStop}: also true for owners, and for whoever met with
	 * them last once the meetings ended, so no goal is left running with nobody to stop it.
	 */
	public record GoalList(boolean linked, boolean canSet, boolean canStop, LocalDate through, List<LocalDate> missing, List<GoalView> goals,
		List<MeasureView> measures, WeekPlan plan) {}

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
		MeetingGoal g = findGoal(id);
		requireManagerOf(viewer, g.getEmployeeId());
		requireCurrent(g);
		if (input == null) throw bad("Enter the goal");
		fill(g, input, today());
		goals.save(g);
		return list(viewer, employee(g.getEmployeeId()), today());
	}

	/** Stop a goal. One set today was likely a mistake and goes away; an older one moves to past goals. */
	public GoalList stop(User viewer, Long id) {
		MeetingGoal g = findGoal(id);
		if (!meetings.canStopGoals(viewer, g.getEmployeeId())) throw forbidden("Only an owner or the manager who meets with them can stop a goal");
		requireCurrent(g);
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

	private MeetingGoal findGoal(Long id) {
		return goals.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "That goal is gone"));
	}

	private void requireCurrent(MeetingGoal g) {
		if (!g.isCurrent(today())) throw bad("That goal has ended. Set a new one instead.");
	}

	private void requireManagerOf(User viewer, Long employeeId) {
		if (meetings.assignmentHeldBy(viewer, employeeId) == null) throw forbidden("You can only set goals for people you meet with");
	}

	private GoalList list(User viewer, User employee, LocalDate today) {
		Numbers n = numbers(employee, today);
		Plan plan = plan(employee, n, today);
		boolean canSet = meetings.assignmentHeldBy(viewer, employee.getUserId()) != null;
		List<MeetingGoal> all = goals.findByEmployeeIdOrderByIdAsc(employee.getUserId());
		Map<Long, String> names = users.findAllById(all.stream().map(MeetingGoal::getSetBy).distinct().toList()).stream()
			.collect(Collectors.toMap(User::getUserId, StatsService::name));
		List<GoalView> views = new ArrayList<>(all.stream().filter(g -> g.isCurrent(today))
			.map(g -> view(g, n, plan, names.getOrDefault(g.getSetBy(), "Former employee"), today)).toList());
		all.stream().filter(g -> !g.isCurrent(today)).sorted(Comparator.comparing(MeetingGoal::getId).reversed())
			.map(g -> view(g, n, plan, names.getOrDefault(g.getSetBy(), "Former employee"), today)).forEach(views::add);
		List<MeasureView> measures = !canSet || !n.linked() ? List.of() : Arrays.stream(GoalMeasure.values())
			.filter(m -> m.appliesTo(employee.getRoles()))
			.map(m -> new MeasureView(m, m.label(), m.unit(), latest(n, m, null))).toList();
		return new GoalList(n.linked(), canSet, meetings.canStopGoals(viewer, employee.getUserId()), n.soFar() == null ? null : n.soFar().through(),
			n.soFar() == null ? List.of() : n.soFar().missing(), views, measures, plan.week());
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

	/**
	 * {@code share}: today's part of the hours they have left this week; null when they're off today.
	 * {@code over}: the week's own report is in.
	 */
	private record Plan(WeekPlan week, BigDecimal share, boolean over) {}

	private Plan plan(User employee, Numbers n, LocalDate today) {
		LocalDate start = GoalsService.weekStart(today);
		LocalDate end = start.plusDays(6);
		boolean posted = schedule.findById(start).map(ScheduleWeek::isPublished).orElse(false);
		boolean over = n.worked().stream().anyMatch(s -> s.getWeekStart().equals(start));
		if (!posted || over) return new Plan(new WeekPlan(posted, false, 0, List.of()), null, over);
		Map<LocalDate, String> closed = closedDays.closedBetween(start, end);
		LocalDate through = n.soFar() == null ? null : n.soFar().through();
		List<LocalDate> waiting = new ArrayList<>();
		long left = 0;
		long now = 0;
		int count = 0;
		for (Shift s : shifts.findByUserIdAndDateBetweenOrderByDateAsc(employee.getUserId(), start, end)) {
			long minutes = minutes(s);
			LocalDate d = s.getDate();
			if (minutes == 0 || closed.containsKey(d)) continue;
			boolean in = through != null && !d.isAfter(through) && !n.soFar().missing().contains(d);
			if (in) continue;
			if (d.isBefore(today)) {
				waiting.add(d);
				continue;
			}
			left += minutes;
			count++;
			if (d.equals(today)) now += minutes;
		}
		BigDecimal share = now == 0 ? null : BigDecimal.valueOf(now).divide(BigDecimal.valueOf(left), 6, RoundingMode.HALF_UP);
		return new Plan(new WeekPlan(true, now > 0, count, waiting), share, false);
	}

	/** 0 for a requested-off day or one without times. */
	private static long minutes(Shift s) {
		if (s.isRequestedOff() || s.getStart() == null || s.getEnd() == null) return 0;
		return Math.max(0, Duration.between(s.getStart(), s.getEnd()).toMinutes());
	}

	/** What's left of this week's number: 0 once it's there, null for a rate or when it isn't known. */
	private static BigDecimal leftThisWeek(MeetingGoal g, Numbers n, Plan plan) {
		if (g.getMeasure().isRate() || plan.over() || !plan.week().posted() || !plan.week().waitingFor().isEmpty()) return null;
		// Nothing in and nothing missing: they haven't had a shift yet this week.
		BigDecimal done = n.soFar() == null ? BigDecimal.ZERO : value(g.getMeasure(), n.soFar().totals());
		return done == null ? null : g.getTarget().subtract(done).max(BigDecimal.ZERO);
	}

	/** Rounded up to a whole dollar or service, so hitting each day's target always gets there. */
	private static BigDecimal todaysTarget(MeetingGoal g, BigDecimal left, Plan plan) {
		if (plan.share() == null) return null;
		if (g.getMeasure().isRate()) return g.getTarget();
		if (left == null || left.signum() == 0) return null;
		if (g.getMeasure().unit() == Unit.NUMBER && left.compareTo(BigDecimal.valueOf(plan.week().shiftsLeft())) < 0) return null;
		return left.multiply(plan.share()).setScale(2, RoundingMode.HALF_UP).setScale(0, RoundingMode.CEILING);
	}

	private static BigDecimal average(List<WeekValue> weeks) {
		return weeks.isEmpty() ? null : weeks.stream().map(WeekValue::value).reduce(BigDecimal.ZERO, BigDecimal::add)
			.divide(BigDecimal.valueOf(weeks.size()), 2, RoundingMode.HALF_UP);
	}

	private static Standing standing(BigDecimal average, BigDecimal target, boolean current) {
		if (average == null) return current ? Standing.STARTED : null;
		boolean made = average.compareTo(target) >= 0;
		if (!current) return made ? Standing.MET : Standing.MISSED;
		if (made) return Standing.ON_TRACK;
		return average.compareTo(target.multiply(CLOSE)) >= 0 ? Standing.CLOSE : Standing.BEHIND;
	}

	private static GoalView view(MeetingGoal g, Numbers n, Plan plan, String setBy, LocalDate today) {
		GoalMeasure m = g.getMeasure();
		boolean current = g.isCurrent(today);
		LocalDate last = g.getStoppedOn() != null ? g.getStoppedOn() : g.getReachBy();
		// Weeks whose Friday came after it was set, through its last day: four weeks out is four of them.
		List<WeekValue> counted = n.worked().stream()
			.filter(s -> s.getWeekStart().plusDays(6).isAfter(g.getSetOn()) && !s.getWeekStart().plusDays(6).isAfter(last))
			.map(s -> new WeekValue(s.getWeekStart(), value(m, s))).filter(v -> v.value() != null).toList();
		int reachedWeeks = (int) counted.stream().filter(v -> v.value().compareTo(g.getTarget()) >= 0).count();
		WeekValue latest = current ? latest(n, m, null) : counted.stream().findFirst().orElse(null);
		BigDecimal soFar = current && n.soFar() != null ? value(m, n.soFar().totals()) : null;
		boolean reached = current
			? (!counted.isEmpty() && counted.get(0).value().compareTo(g.getTarget()) >= 0)
				|| (!m.isRate() && soFar != null && soFar.compareTo(g.getTarget()) >= 0)
			: reachedWeeks > 0;
		BigDecimal average = average(counted);
		int weeksLeft = 0;
		LocalDate thisWeek = GoalsService.weekStart(today);
		if (current) {
			for (LocalDate friday = thisWeek.plusDays(6); !friday.isAfter(last); friday = friday.plusWeeks(1)) {
				LocalDate start = friday.minusDays(6);
				if (friday.isAfter(g.getSetOn()) && counted.stream().noneMatch(v -> v.weekStart().equals(start))) weeksLeft++;
			}
		}
		BigDecimal needed = null;
		if (weeksLeft > 0 && !m.isRate() && average != null && average.compareTo(g.getTarget()) < 0) {
			BigDecimal total = counted.stream().map(WeekValue::value).reduce(BigDecimal.ZERO, BigDecimal::add);
			needed = g.getTarget().multiply(BigDecimal.valueOf(counted.size() + weeksLeft)).subtract(total)
				.divide(BigDecimal.valueOf(weeksLeft), 0, RoundingMode.CEILING);
		}
		BigDecimal left = current ? leftThisWeek(g, n, plan) : null;
		return new GoalView(g.getId(), m, m.label(), m.unit(), m.isRate(), g.getTarget(), g.getSetOn(), g.getReachBy(), g.getStoppedOn(),
			setBy, latest(n, m, g.getSetOn()), latest, soFar, reachedWeeks, counted.size(), reached, current,
			standing(average, g.getTarget(), current), average, weeksLeft, needed, left, current ? todaysTarget(g, left, plan) : null);
	}

	// ---- Reminders ---------------------------------------------------------------

	/** 8am: last night's numbers were checked again at 6. */
	@Scheduled(cron = "0 0 8 * * *", zone = "${app.time-zone:America/Chicago}")
	public void sendReminders() {
		remind(today());
	}

	/**
	 * One message to each person with goals, on days they work: today's targets, or where they are this week
	 * and the last day that counts when those can't be worked out. Anyone can turn these off (they start on). Skipped on a day the salon is closed, a day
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
				Numbers n = numbers(u, today);
				Plan plan = plan(u, n, today);
				if (plan.share() != null && plan.week().waitingFor().isEmpty()) {
					push.notify(NotificationKind.GOAL_REMINDERS, List.of(id), list.size() == 1 ? "Today's target" : "Today's targets",
						targets(list, n, plan), "/home");
				} else {
					push.notify(NotificationKind.GOAL_REMINDERS, List.of(id), list.size() == 1 ? "Your goal this week" : "Your goals this week",
						reminder(list, n, today), "/meetings");
				}
			} catch (RuntimeException e) {
				log.warn("Goal reminder for {} failed", id, e);
			}
		});
	}

	private boolean works(Long userId, LocalDate day) {
		return shifts.findByUserIdAndDateBetweenOrderByDateAsc(userId, day, day).stream()
			.anyMatch(s -> !s.isRequestedOff() && s.getStart() != null && s.getEnd() != null);
	}

	/** "Service sales: $340. Waxes: 2 more this week. PPH: $46.50." */
	private static String targets(List<MeetingGoal> list, Numbers n, Plan plan) {
		return list.stream().map(g -> {
			GoalMeasure m = g.getMeasure();
			BigDecimal left = leftThisWeek(g, n, plan);
			BigDecimal target = todaysTarget(g, left, plan);
			if (target != null) return m.label() + ": " + show(m, target);
			if (left == null) return m.label() + ": goal " + show(m, g.getTarget()) + " this week";
			return m.label() + ": " + (left.signum() == 0 ? "this week's goal reached" : show(m, left) + " more this week");
		}).collect(Collectors.joining(". ")) + ".";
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
