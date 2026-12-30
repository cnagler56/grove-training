package com.grove.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.grove.Domain.AppSetting;
import com.grove.Domain.Dtos.Person;
import com.grove.Domain.GuessQuestion;
import com.grove.Domain.MonthImport;
import com.grove.Domain.MonthlyStat;
import com.grove.Domain.Role;
import com.grove.Domain.StatsImport;
import com.grove.Domain.TeamGuess;
import com.grove.Domain.User;
import com.grove.Repository.AppSettingRepository;
import com.grove.Repository.MonthImportRepository;
import com.grove.Repository.MonthlyStatRepository;
import com.grove.Repository.SalesCreditRepository;
import com.grove.Repository.TeamGuessRepository;
import com.grove.Repository.UserRepository;

/**
 * Everyone on staff is asked once who they think leads the team for the year: a pop-up when they
 * open the site. Owners see the guesses next to the real numbers, and who came closest.
 *
 * The real numbers add up the year's calendar months ({@link MonthlyStat}). The app has no clock-in
 * times, so an owner picks who is always late and who arrives earliest.
 */
@Service
public class TeamGuessService {

	/** Averages need this many clients in the year, so a handful of visits can't win. */
	static final int MIN_CLIENTS = 100;
	/** Points for picking the leader, second, and third. */
	private static final int[] POINTS = {3, 2, 1};

	public record QuestionView(String key, String label) {}

	/** The pop-up: {@code ask} is false once they've answered or the asking is over. */
	public record GuessForm(boolean ask, int year, List<QuestionView> questions, List<Person> people) {}

	/** Question key to the picked person's id. */
	public record GuessInput(Map<String, Long> picks) {}

	/** One person's real number; rank 1 is the leader, and ties share a rank. */
	public record Standing(Long userId, String name, int rank, BigDecimal value) {}

	public record Pick(String name, String picked, int points) {}

	/** One question. {@code counted}: from saved numbers, otherwise the owner picks {@code answerId}. */
	public record QuestionResult(String key, String label, boolean counted, Long answerId, List<Standing> top, List<Pick> picks) {}

	/** How one person did: how many leaders they named, and their points. */
	public record Score(String name, int right, int points) {}

	/** {@code answered}: questions with a real answer so far. {@code missing}: months not in yet. */
	public record GuessResults(int year, LocalDate through, List<LocalDate> missing, int answered, List<Score> scores,
		List<QuestionResult> questions, List<String> notAnswered, List<Person> people) {}

	public record AnswerInput(String question, Long userId) {}

	private final TeamGuessRepository guesses;
	private final UserRepository users;
	private final MonthlyStatRepository months;
	private final MonthImportRepository imports;
	private final SalesCreditRepository credits;
	private final AppSettingRepository settings;
	private final ZoneId zone;
	private final int year;
	private final LocalDate askUntil;

	public TeamGuessService(TeamGuessRepository guesses, UserRepository users, MonthlyStatRepository months,
			MonthImportRepository imports, SalesCreditRepository credits, AppSettingRepository settings,
			@Value("${app.time-zone:America/Chicago}") String zone,
			@Value("${app.team-guesses.year:2026}") int year,
			@Value("${app.team-guesses.ask-until:2027-01-31}") String askUntil) {
		this.guesses = guesses;
		this.users = users;
		this.months = months;
		this.imports = imports;
		this.credits = credits;
		this.settings = settings;
		this.zone = ZoneId.of(zone);
		this.year = year;
		this.askUntil = LocalDate.parse(askUntil);
	}

	public GuessForm form(User viewer) {
		boolean ask = viewer.getRoles().isStaff() && open() && !guesses.existsByYearAndUserId(year, viewer.getUserId());
		return new GuessForm(ask, year,
			ask ? Arrays.stream(GuessQuestion.values()).map(q -> new QuestionView(q.name(), q.label())).toList() : List.of(),
			ask ? people() : List.of());
	}

	/** Every question at once, one time only. */
	@Transactional
	public void save(User viewer, GuessInput input) {
		if (!viewer.getRoles().isStaff()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This is for the team");
		if (!open()) throw bad("Guessing is over");
		if (guesses.existsByYearAndUserId(year, viewer.getUserId())) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "You already sent your guesses");
		}
		Set<Long> allowed = people().stream().map(Person::userId).collect(Collectors.toSet());
		LocalDateTime now = LocalDateTime.now(zone);
		List<TeamGuess> rows = new ArrayList<>();
		for (GuessQuestion q : GuessQuestion.values()) {
			Long picked = input == null || input.picks() == null ? null : input.picks().get(q.name());
			if (picked == null || !allowed.contains(picked)) throw bad("Pick someone for every question");
			rows.add(new TeamGuess(year, viewer.getUserId(), q, picked, now));
		}
		guesses.saveAll(rows);
	}

	/** Owners: the guesses, the real numbers, and who came closest. */
	public GuessResults results(User viewer) {
		requireOwner(viewer);
		List<User> everyone = users.findAll();
		Map<Long, String> names = everyone.stream().collect(Collectors.toMap(User::getUserId, StatsService::name));
		List<Person> people = people();
		Map<GuessQuestion, List<Standing>> standings = standings(everyone);

		Map<GuessQuestion, Map<Long, Long>> picks = new EnumMap<>(GuessQuestion.class);
		Set<Long> guessed = new java.util.HashSet<>();
		for (TeamGuess g : guesses.findByYear(year)) {
			picks.computeIfAbsent(g.getQuestion(), q -> new HashMap<>()).put(g.getUserId(), g.getPickedId());
			guessed.add(g.getUserId());
		}

		Map<Long, int[]> totals = new HashMap<>();
		guessed.forEach(id -> totals.put(id, new int[2]));
		List<QuestionResult> questions = new ArrayList<>();
		int answered = 0;
		for (GuessQuestion q : GuessQuestion.values()) {
			List<Standing> order = standings.getOrDefault(q, List.of());
			if (!order.isEmpty()) answered++;
			Map<Long, Integer> ranks = order.stream().collect(Collectors.toMap(Standing::userId, Standing::rank));
			List<Pick> list = new ArrayList<>();
			picks.getOrDefault(q, Map.of()).forEach((who, picked) -> {
				int rank = ranks.getOrDefault(picked, Integer.MAX_VALUE);
				int points = rank <= POINTS.length ? POINTS[rank - 1] : 0;
				int[] t = totals.get(who);
				if (rank == 1) t[0]++;
				t[1] += points;
				list.add(new Pick(names.getOrDefault(who, "Former employee"), names.getOrDefault(picked, "Former employee"), points));
			});
			list.sort(Comparator.comparingInt(Pick::points).reversed().thenComparing(p -> p.name().toLowerCase()));
			questions.add(new QuestionResult(q.name(), q.label(), q.counted(), q.counted() || order.isEmpty() ? null : order.get(0).userId(),
				order.stream().filter(s -> s.rank() <= 3).toList(), list));
		}
		List<Score> scores = totals.entrySet().stream()
			.map(e -> new Score(names.getOrDefault(e.getKey(), "Former employee"), e.getValue()[0], e.getValue()[1]))
			.sorted(Comparator.comparingInt(Score::points).thenComparingInt(Score::right).reversed()
				.thenComparing(s -> s.name().toLowerCase()))
			.toList();
		List<String> waiting = everyone.stream()
			.filter(u -> u.isActive() && u.getRoles().isStaff() && !guessed.contains(u.getUserId()))
			.map(StatsService::name).sorted(String.CASE_INSENSITIVE_ORDER).toList();

		LocalDate through = null;
		List<LocalDate> missing = new ArrayList<>();
		YearMonth now = YearMonth.now(zone);
		for (int m = 1; m <= 12; m++) {
			YearMonth month = YearMonth.of(year, m);
			// On the 1st, that month has no finished days yet.
			if (MonthlyStatsService.through(month, LocalDate.now(zone)).isBefore(month.atDay(1)) || month.isAfter(now)) break;
			MonthImport i = imports.findById(month.atDay(1)).orElse(null);
			if (i == null || i.getStatus() != StatsImport.Status.OK) missing.add(month.atDay(1));
			else if (i.getThrough() != null) through = i.getThrough();
		}
		return new GuessResults(year, through, missing, answered, scores, questions, waiting, people);
	}

	/** An owner says who is always late, or arrives earliest. Null clears it. */
	public GuessResults answer(User viewer, AnswerInput input) {
		requireOwner(viewer);
		GuessQuestion q;
		try {
			q = GuessQuestion.valueOf(input == null || input.question() == null ? "" : input.question());
		} catch (IllegalArgumentException e) {
			throw bad("Pick a question");
		}
		if (q.counted()) throw bad("That answer comes from Salon Ultimate");
		if (input.userId() == null) {
			settings.findById(key(q)).ifPresent(settings::delete);
		} else {
			if (people().stream().noneMatch(p -> p.userId().equals(input.userId()))) throw bad("Pick an employee");
			settings.save(new AppSetting(key(q), String.valueOf(input.userId())));
		}
		return results(viewer);
	}

	/** The real order for each question, among people still on the team (the ones who can be picked). */
	private Map<GuessQuestion, List<Standing>> standings(List<User> everyone) {
		Map<String, Totals> byName = new HashMap<>();
		for (int m = 1; m <= 12; m++) {
			for (MonthlyStat s : months.findByMonthStart(LocalDate.of(year, m, 1))) {
				byName.computeIfAbsent(s.getSuName().toLowerCase(), k -> new Totals()).add(s);
			}
		}
		// Services the owner credited to someone that Salon Ultimate didn't record.
		credits.findAll().stream().filter(c -> c.getDate().getYear() == year).forEach(c -> {
			Totals t = byName.get(c.getSuName().toLowerCase());
			if (t != null) t.sales = t.sales.add(c.getAmount());
		});

		Map<GuessQuestion, List<Standing>> out = new EnumMap<>(GuessQuestion.class);
		List<User> pickable = everyone.stream().filter(TeamGuessService::pickable).toList();
		for (GuessQuestion q : GuessQuestion.values()) {
			if (!q.counted()) {
				settings.findById(key(q)).flatMap(s -> pickable.stream()
						.filter(u -> String.valueOf(u.getUserId()).equals(s.getValue())).findFirst())
					.ifPresent(u -> out.put(q, List.of(new Standing(u.getUserId(), StatsService.name(u), 1, null))));
				continue;
			}
			record Entry(User user, BigDecimal value) {}
			List<Entry> entries = new ArrayList<>();
			for (User u : pickable) {
				Totals t = u.getSalonUltimateName() == null ? null : byName.get(u.getSalonUltimateName().toLowerCase());
				BigDecimal v = t == null ? null : t.value(q, u.getRoles());
				if (v != null && v.signum() > 0) entries.add(new Entry(u, v));
			}
			entries.sort(Comparator.comparing(Entry::value).reversed().thenComparing(e -> StatsService.name(e.user()).toLowerCase()));
			List<Standing> order = new ArrayList<>();
			for (int i = 0; i < entries.size(); i++) {
				Entry e = entries.get(i);
				int rank = i > 0 && entries.get(i - 1).value().compareTo(e.value()) == 0 ? order.get(i - 1).rank() : i + 1;
				order.add(new Standing(e.user().getUserId(), StatsService.name(e.user()), rank, e.value()));
			}
			out.put(q, order);
		}
		return out;
	}

	/** One person's year. */
	private static final class Totals {
		BigDecimal sales = BigDecimal.ZERO;
		BigDecimal hours = BigDecimal.ZERO;
		int treatments, waxes, clients;
		/** Only from months with a client count, so the averages match up. */
		BigDecimal averagedRetail = BigDecimal.ZERO;
		BigDecimal averagedSales = BigDecimal.ZERO;

		void add(MonthlyStat s) {
			BigDecimal retail = zero(s.getRetailSales());
			BigDecimal total = zero(s.getNetServiceSales()).add(retail);
			sales = sales.add(total);
			hours = hours.add(zero(s.getFloorHours())).add(zero(s.getOffFloorHours()));
			treatments += s.getTreatments() == null ? 0 : s.getTreatments();
			waxes += s.getWaxes() == null ? 0 : s.getWaxes();
			if (s.getClients() != null) {
				clients += s.getClients();
				averagedRetail = averagedRetail.add(retail);
				averagedSales = averagedSales.add(total);
			}
		}

		BigDecimal value(GuessQuestion q, Role role) {
			return switch (q) {
				case PPG -> perClient(averagedRetail);
				case AVERAGE_TICKET -> perClient(averagedSales);
				case SALES -> sales;
				case HOURS -> hours;
				// Receptionists don't count toward these, the same as on the leaderboards.
				case TREATMENTS -> role == Role.RECEPTIONIST ? null : BigDecimal.valueOf(treatments);
				case WAXES -> role == Role.RECEPTIONIST ? null : BigDecimal.valueOf(waxes);
				default -> null;
			};
		}

		private BigDecimal perClient(BigDecimal amount) {
			return clients < MIN_CLIENTS ? null : amount.divide(BigDecimal.valueOf(clients), 2, RoundingMode.HALF_UP);
		}

		private static BigDecimal zero(BigDecimal n) {
			return n == null ? BigDecimal.ZERO : n;
		}
	}

	private boolean open() {
		return !LocalDate.now(zone).isAfter(askUntil);
	}

	private static boolean pickable(User u) {
		return u.isActive() && u.getRoles().isScheduled();
	}

	/** Everyone who can be picked: active employees, A to Z. */
	private List<Person> people() {
		return users.findAll().stream().filter(TeamGuessService::pickable)
			.map(u -> new Person(u.getUserId(), StatsService.name(u), u.getRoles()))
			.sorted(Comparator.comparing(p -> p.name().toLowerCase())).toList();
	}

	private String key(GuessQuestion q) {
		return "teamGuesses." + year + ".answer." + q.name();
	}

	private static void requireOwner(User viewer) {
		if (viewer.getRoles() != Role.OWNER) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only owners can see the guesses");
	}

	private static ResponseStatusException bad(String msg) {
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
	}
}
