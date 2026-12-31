package com.grove.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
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

import com.grove.Domain.Challenge;
import com.grove.Domain.ChallengeEntry;
import com.grove.Domain.GoalMeasure;
import com.grove.Domain.GoalMeasure.Unit;
import com.grove.Domain.NotificationKind;
import com.grove.Domain.Role;
import com.grove.Domain.User;
import com.grove.Domain.WeeklyStat;
import com.grove.Repository.ChallengeEntryRepository;
import com.grove.Repository.ChallengeRepository;
import com.grove.Repository.UserRepository;
import com.grove.Service.DailyStatsService.Span;

/**
 * Challenges: one employee takes on others over some days, on one or more of the numbers goals are set on.
 * Someone challenged is only in it once they accept, since everyone in it sees each other's numbers. No one
 * else does, except managers and up.
 *
 * The numbers are the ones the salon's pull saves after closing, so places change once a day. Each item gives
 * a point for every person you're ahead of (between two people, whoever leads more items is ahead). At 8am,
 * anyone who traded places with someone is told, unless they turned that off for the challenge.
 */
@Service
public class ChallengeService {

	private static final Logger log = LoggerFactory.getLogger(ChallengeService.class);
	private static final int MAX_DAYS = 60;
	private static final int MAX_PEOPLE = 10;
	private static final int PAST_SHOWN = 10;
	/** With days still missing this long after the last one, it finishes on the numbers there are. */
	private static final int WAIT_DAYS = 3;
	private static final String PAGE = "/challenges";
	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMM d", Locale.US);

	public record ChallengeInput(List<Long> userIds, List<GoalMeasure> measures, LocalDate startDate, LocalDate endDate) {}

	/** Leaving one out keeps it as it is. */
	public record AnswerInput(Boolean accept, Boolean tellChanges) {}

	public record PersonView(Long userId, String name) {}

	public record MeasureView(GoalMeasure measure, String label, Unit unit) {}

	/**
	 * {@code accepted}: null until they answer. {@code values}: one for each measure, null where it isn't in for
	 * everyone yet. {@code points}, {@code rank}, and {@code values} are null for anyone not in it, before there
	 * are numbers, and when the viewer isn't in it.
	 */
	public record EntryView(Long userId, String name, Boolean accepted, Integer rank, Integer points, List<BigDecimal> values) {}

	/** {@code status}: UPCOMING, LIVE, ENDED (waiting for the last numbers), or FINISHED. {@code mine}: the viewer's entry, if any. */
	public record ChallengeView(Long id, List<MeasureView> measures, LocalDate startDate, LocalDate endDate, String status,
		String createdByName, LocalDate through, List<EntryView> entries, Mine mine, boolean canCancel) {}

	public record Mine(boolean madeIt, Boolean accepted, boolean tellChanges) {}

	/** {@code canChallenge}: false when their account has no numbers to go by. {@code people}: who they can pick. */
	public record Challenges(boolean canChallenge, List<PersonView> people, List<MeasureView> measures, List<ChallengeView> challenges) {}

	private final ChallengeRepository challenges;
	private final ChallengeEntryRepository entries;
	private final UserRepository users;
	private final DailyStatsService days;
	private final PushService push;
	private final ZoneId zone;

	public ChallengeService(ChallengeRepository challenges, ChallengeEntryRepository entries, UserRepository users, DailyStatsService days,
			PushService push, @Value("${app.time-zone:America/Chicago}") String zone) {
		this.challenges = challenges;
		this.entries = entries;
		this.users = users;
		this.days = days;
		this.push = push;
		this.zone = ZoneId.of(zone);
	}

	/** The viewer's own, except ones they turned down; everyone's for managers and up. Ones going on first, then the last few past ones. */
	public Challenges list(User viewer) {
		requireAccess(viewer);
		boolean can = ContestService.canEnter(viewer);
		List<PersonView> people = !can ? List.of() : users.findAll().stream()
			.filter(u -> ContestService.canEnter(u) && !u.getUserId().equals(viewer.getUserId()))
			.map(u -> new PersonView(u.getUserId(), StatsService.name(u)))
			.sorted(Comparator.comparing((PersonView p) -> p.name().toLowerCase())).toList();
		Map<Long, List<ChallengeEntry>> byChallenge = entries.findAll().stream().sorted(Comparator.comparing(ChallengeEntry::getId))
			.collect(Collectors.groupingBy(ChallengeEntry::getChallengeId));
		List<Challenge> seen = challenges.findAll().stream()
			.filter(c -> canSee(viewer, byChallenge.getOrDefault(c.getId(), List.of()))).toList();
		List<Challenge> shown = new ArrayList<>(seen.stream().filter(c -> c.getFinishedAt() == null)
			.sorted(Comparator.comparing(Challenge::getEndDate).thenComparing(Challenge::getId)).toList());
		seen.stream().filter(c -> c.getFinishedAt() != null)
			.sorted(Comparator.comparing(Challenge::getEndDate).thenComparing(Challenge::getId).reversed()).limit(PAST_SHOWN).forEach(shown::add);
		return new Challenges(can, people, Arrays.stream(GoalMeasure.values()).map(ChallengeService::measure).toList(),
			shown.stream().map(c -> view(c, byChallenge.get(c.getId()), viewer)).toList());
	}

	@Transactional
	public ChallengeView create(User viewer, ChallengeInput input) {
		requireAccess(viewer);
		if (!ContestService.canEnter(viewer)) throw bad("Your account isn't linked to Salon Ultimate yet, so there are no numbers to go by. Ask a manager to link it.");
		if (input == null) throw bad("Fill in the challenge");
		LinkedHashSet<Long> ids = new LinkedHashSet<>(input.userIds() == null ? List.of() : input.userIds());
		ids.remove(null);
		if (ids.contains(viewer.getUserId())) throw bad("You can't challenge yourself");
		if (ids.isEmpty()) throw bad("Pick who to challenge");
		if (ids.size() > MAX_PEOPLE) throw bad("Challenge " + MAX_PEOPLE + " people at most");
		if (users.findAllById(ids).stream().filter(ContestService::canEnter).count() < ids.size()) throw bad("Pick people from the list");
		List<GoalMeasure> measures = input.measures() == null ? List.of()
			: input.measures().stream().filter(Objects::nonNull).distinct().sorted().toList();
		if (measures.isEmpty()) throw bad("Pick at least one item");
		LocalDate start = input.startDate();
		LocalDate end = input.endDate();
		if (start == null || end == null) throw bad("Pick the first and last day");
		if (start.isBefore(today())) throw bad("The first day can't be in the past");
		if (end.isBefore(start)) throw bad("The last day can't be before the first day");
		if (ChronoUnit.DAYS.between(start, end) + 1 > MAX_DAYS) throw bad("Challenges can run " + MAX_DAYS + " days at most");

		Challenge c = challenges.save(new Challenge(viewer.getUserId(), measures, start, end, LocalDateTime.now(zone)));
		List<ChallengeEntry> list = new ArrayList<>();
		list.add(entries.save(new ChallengeEntry(c.getId(), viewer.getUserId(), true)));
		for (Long id : ids) list.add(entries.save(new ChallengeEntry(c.getId(), id, null)));
		push.notify(NotificationKind.CHALLENGES, List.copyOf(ids), StatsService.name(viewer) + " challenged you",
			"Most " + items(c) + ", " + start.format(DAY) + " to " + end.format(DAY) + ". Accept or turn it down.", PAGE);
		return view(c, list, viewer);
	}

	/** Accept, turn down, or leave one, and whether to be told about trading places. They can change their mind until it's over. */
	@Transactional
	public ChallengeView answer(User viewer, Long id, AnswerInput input) {
		requireAccess(viewer);
		Challenge c = find(id);
		List<ChallengeEntry> list = entries.findByChallengeIdOrderByIdAsc(id);
		ChallengeEntry mine = list.stream().filter(e -> e.getUserId().equals(viewer.getUserId())).findFirst().orElseThrow(ChallengeService::gone);
		if (c.getFinishedAt() != null || c.getEndDate().isBefore(today())) throw bad("This challenge is over");
		if (input == null) throw bad("Accept it or turn it down");
		if (input.tellChanges() != null) mine.setTellChanges(input.tellChanges());
		if (input.accept() != null && !input.accept().equals(mine.getAccepted())) {
			boolean made = c.getCreatedBy().equals(viewer.getUserId());
			if (made) throw bad("It's your challenge. Cancel it instead.");
			boolean leaving = mine.isIn();
			mine.setAccepted(input.accept());
			mine.setScore(null);
			String name = StatsService.name(viewer);
			push.notify(NotificationKind.CHALLENGES, List.of(c.getCreatedBy()), title(c),
				name + (input.accept() ? " accepted your challenge." : leaving ? " left your challenge." : " turned down your challenge."), PAGE);
		}
		entries.save(mine);
		return view(c, list, viewer);
	}

	/** Whoever made it, or a manager and up. Everyone still in it or asked is told. */
	@Transactional
	public void cancel(User viewer, Long id) {
		requireAccess(viewer);
		Challenge c = find(id);
		List<ChallengeEntry> list = entries.findByChallengeIdOrderByIdAsc(id);
		if (!canSee(viewer, list)) throw gone();
		if (!canCancel(viewer, c)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the person who made it can cancel it");
		boolean over = c.getFinishedAt() != null;
		entries.deleteByChallengeId(id);
		challenges.delete(c);
		if (!over) push.notify(NotificationKind.CHALLENGES,
			list.stream().filter(e -> !Boolean.FALSE.equals(e.getAccepted())).map(ChallengeEntry::getUserId).filter(u -> !u.equals(viewer.getUserId())).toList(),
			title(c), StatsService.name(viewer) + " cancelled this challenge.", PAGE);
	}

	/** 8:05, after the 6am recheck of the day before. */
	@Scheduled(cron = "0 5 8 * * *", zone = "${app.time-zone:America/Chicago}")
	public void checkAll() {
		checkAll(today());
	}

	public void checkAll(LocalDate today) {
		for (Challenge c : challenges.findByFinishedAtIsNullAndStartDateLessThanEqual(today)) {
			try {
				check(c, today);
			} catch (RuntimeException e) {
				log.warn("Checking challenge {} failed", c.getId(), e);
			}
		}
	}

	/** Tell people who traded places since the last check, or once the last day is in, how it ended. */
	private void check(Challenge c, LocalDate today) {
		List<ChallengeEntry> in = entries.findByChallengeIdOrderByIdAsc(c.getId()).stream().filter(ChallengeEntry::isIn).toList();
		Map<Long, User> people = people(in);
		Span span = days.span(c.getStartDate(), c.getEndDate());
		Standings now = standings(c, in, people, span);
		boolean over = today.isAfter(c.getEndDate())
			&& (span.complete() || !today.isBefore(c.getEndDate().plusDays(WAIT_DAYS)));
		if (over) {
			c.setFinishedAt(LocalDateTime.now(zone));
			challenges.save(c);
			finish(c, in, people, now);
			return;
		}
		if (now == null) return;

		Map<Long, Integer> before = new HashMap<>();
		in.forEach(e -> before.put(e.getUserId(), e.getScore()));
		in.forEach(e -> e.setScore(now.points().get(e.getUserId())));
		entries.saveAll(in);
		for (ChallengeEntry me : in) {
			if (!me.isTellChanges() || before.get(me.getUserId()) == null) continue;
			List<String> passed = new ArrayList<>(), passedBy = new ArrayList<>(), tied = new ArrayList<>();
			for (ChallengeEntry o : in) {
				if (o == me || before.get(o.getUserId()) == null) continue;
				int was = Integer.compare(before.get(me.getUserId()), before.get(o.getUserId()));
				int is = Integer.compare(me.getScore(), o.getScore());
				if (was == is) continue;
				(is > 0 ? passed : is < 0 ? passedBy : tied).add(nameOf(people, o.getUserId()));
			}
			if (passed.isEmpty() && passedBy.isEmpty() && tied.isEmpty()) continue;
			List<String> text = new ArrayList<>();
			if (!passed.isEmpty()) text.add("You moved ahead of " + join(passed) + ".");
			if (!passedBy.isEmpty()) text.add(join(passedBy) + " moved ahead of you.");
			if (!tied.isEmpty()) text.add("You're now tied with " + join(tied) + ".");
			text.add("You're " + place(me.getUserId(), now) + " of " + in.size() + ".");
			push.notify(NotificationKind.CHALLENGES, List.of(me.getUserId()), title(c), String.join(" ", text), PAGE);
		}
	}

	private void finish(Challenge c, List<ChallengeEntry> in, Map<Long, User> people, Standings now) {
		// No one took it up: nothing to announce.
		if (in.size() < 2) return;
		String title = title(c) + " is over";
		if (now == null) {
			push.notify(NotificationKind.CHALLENGES, in.stream().map(ChallengeEntry::getUserId).toList(), title,
				"The numbers never came in, so there's no winner.", PAGE);
			return;
		}
		List<Long> first = in.stream().map(ChallengeEntry::getUserId).filter(id -> now.rank(id) == 1).toList();
		for (ChallengeEntry e : in) {
			Long me = e.getUserId();
			String text;
			if (first.contains(me)) {
				List<String> others = first.stream().filter(id -> !id.equals(me)).map(id -> nameOf(people, id)).toList();
				text = others.isEmpty() ? "You won!" : "You tied for 1st with " + join(others) + ".";
			} else {
				text = join(first.stream().map(id -> nameOf(people, id)).toList()) + (first.size() == 1 ? " won." : " tied for 1st.")
					+ " You finished " + place(me, now) + " of " + in.size() + ".";
			}
			push.notify(NotificationKind.CHALLENGES, List.of(me), title, text, PAGE);
		}
	}

	// ---- Working out places -------------------------------------------------------

	/** By user id: a number for each measure (null when it doesn't count yet), and points. */
	private record Standings(Map<Long, List<BigDecimal>> values, Map<Long, Integer> points) {
		int rank(Long id) {
			return 1 + (int) points.values().stream().filter(p -> p > points.get(id)).count();
		}
	}

	/** Null until at least two people are in and there's a number for all of them. */
	private static Standings standings(Challenge c, List<ChallengeEntry> in, Map<Long, User> people, Span span) {
		if (in.size() < 2 || span.through() == null) return null;
		List<GoalMeasure> measures = c.getMeasures();
		Map<Long, List<BigDecimal>> values = new HashMap<>();
		Map<Long, Integer> points = new HashMap<>();
		for (ChallengeEntry e : in) {
			User u = people.get(e.getUserId());
			WeeklyStat totals = span.totals().apply(u == null || u.getSalonUltimateName() == null ? "" : u.getSalonUltimateName());
			values.put(e.getUserId(), new ArrayList<>(measures.stream().map(m -> value(m, totals)).toList()));
			points.put(e.getUserId(), 0);
		}
		boolean any = false;
		for (int i = 0; i < measures.size(); i++) {
			int item = i;
			// A day's report that couldn't be read leaves a hole; the item waits rather than favor someone.
			if (values.values().stream().anyMatch(v -> v.get(item) == null)) {
				values.values().forEach(v -> v.set(item, null));
				continue;
			}
			any = true;
			values.forEach((id, v) -> points.merge(id,
				(int) values.values().stream().filter(o -> o.get(item).compareTo(v.get(item)) < 0).count(), Integer::sum));
		}
		return any ? new Standings(values, points) : null;
	}

	/** An average for someone who hasn't worked yet is zero, so one day off doesn't hold up everyone. */
	private static BigDecimal value(GoalMeasure m, WeeklyStat s) {
		BigDecimal v = m.of(s, PayService::exactPph);
		if (v == null && m == GoalMeasure.PPH && s.getFloorHours() != null) v = BigDecimal.ZERO;
		if (v == null && m == GoalMeasure.RETAIL_PER_GUEST && s.getClients() != null && s.getRetailSales() != null) v = BigDecimal.ZERO;
		return v == null ? null : v.setScale(2, RoundingMode.HALF_UP);
	}

	private static String place(Long id, Standings s) {
		boolean tied = s.points().entrySet().stream().anyMatch(o -> !o.getKey().equals(id) && o.getValue().equals(s.points().get(id)));
		return (tied ? "tied for " : "") + ContestService.ordinal(s.rank(id));
	}

	// ---- Showing them ----------------------------------------------------------------

	private ChallengeView view(Challenge c, List<ChallengeEntry> list, User viewer) {
		Map<Long, User> people = people(list);
		ChallengeEntry mine = list.stream().filter(e -> e.getUserId().equals(viewer.getUserId())).findFirst().orElse(null);
		boolean seesNumbers = viewer.isAdmin() || (mine != null && mine.isIn());
		Span span = days.span(c.getStartDate(), c.getEndDate());
		Standings s = seesNumbers ? standings(c, list.stream().filter(ChallengeEntry::isIn).toList(), people, span) : null;
		List<EntryView> views = list.stream().map(e -> {
			boolean shown = s != null && e.isIn();
			Long id = e.getUserId();
			return new EntryView(id, nameOf(people, id), e.getAccepted(), shown ? s.rank(id) : null,
				shown ? s.points().get(id) : null, shown ? s.values().get(id) : null);
		}).sorted(Comparator.comparing(EntryView::rank, Comparator.nullsLast(Comparator.naturalOrder()))
			.thenComparing(e -> !Boolean.TRUE.equals(e.accepted())).thenComparing(e -> e.name().toLowerCase())).toList();
		return new ChallengeView(c.getId(), c.getMeasures().stream().map(ChallengeService::measure).toList(), c.getStartDate(), c.getEndDate(),
			status(c), users.findById(c.getCreatedBy()).map(StatsService::name).orElse("Former employee"), span.through(), views,
			mine == null ? null : new Mine(c.getCreatedBy().equals(viewer.getUserId()), mine.getAccepted(), mine.isTellChanges()),
			canCancel(viewer, c));
	}

	private String status(Challenge c) {
		LocalDate today = today();
		if (c.getFinishedAt() != null) return "FINISHED";
		if (c.getStartDate().isAfter(today)) return "UPCOMING";
		return c.getEndDate().isBefore(today) ? "ENDED" : "LIVE";
	}

	private static MeasureView measure(GoalMeasure m) {
		return new MeasureView(m, m.label(), m.unit());
	}

	private static boolean canSee(User viewer, List<ChallengeEntry> list) {
		return viewer.isAdmin() || list.stream().anyMatch(e -> e.getUserId().equals(viewer.getUserId()) && !Boolean.FALSE.equals(e.getAccepted()));
	}

	private static boolean canCancel(User viewer, Challenge c) {
		return viewer.isAdmin() || c.getCreatedBy().equals(viewer.getUserId());
	}

	/** "Retail and Waxes challenge". */
	private static String title(Challenge c) {
		return items(c) + " challenge";
	}

	private static String items(Challenge c) {
		return join(c.getMeasures().stream().map(GoalMeasure::label).toList());
	}

	private static String join(List<String> parts) {
		return parts.size() < 2 ? String.join("", parts)
			: String.join(", ", parts.subList(0, parts.size() - 1)) + " and " + parts.get(parts.size() - 1);
	}

	private Map<Long, User> people(Collection<ChallengeEntry> list) {
		return users.findAllById(list.stream().map(ChallengeEntry::getUserId).toList()).stream()
			.collect(Collectors.toMap(User::getUserId, Function.identity()));
	}

	private static String nameOf(Map<Long, User> people, Long id) {
		return people.containsKey(id) ? StatsService.name(people.get(id)) : "Former employee";
	}

	private Challenge find(Long id) {
		return challenges.findById(id).orElseThrow(ChallengeService::gone);
	}

	private LocalDate today() {
		return LocalDate.now(zone);
	}

	private static void requireAccess(User viewer) {
		if (!viewer.getRoles().isStaff() || viewer.getRoles() == Role.RECEPTIONIST) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Challenges are for people who do services");
		}
	}

	private static ResponseStatusException gone() {
		return new ResponseStatusException(HttpStatus.NOT_FOUND, "That challenge isn't here anymore");
	}

	private static ResponseStatusException bad(String message) {
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
	}
}
