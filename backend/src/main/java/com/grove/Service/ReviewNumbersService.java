package com.grove.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.IntStream;

import org.springframework.stereotype.Service;

import com.grove.Domain.MeetingFrequency;
import com.grove.Domain.Role;
import com.grove.Domain.User;
import com.grove.Domain.WeeklyStat;
import com.grove.Repository.CallInRepository;
import com.grove.Repository.VideoCompletionRepository;
import com.grove.Repository.WeeklyStatRepository;

/**
 * How an employee has done since their last meeting, next to the period before it, for the
 * manager about to meet with them. The same numbers managers see on the leaderboards: no
 * pay or tips. A Saturday-to-Friday week belongs to the period its Friday falls in, and
 * figures are averages per week worked, so periods of different lengths compare fairly.
 */
@Service
public class ReviewNumbersService {

	public enum Unit {
		MONEY, CENTS, NUMBER,
		/** A plain count for the whole period, not an average. */
		COUNT
	}

	/** {@code weeks}: how many weeks they worked that have numbers. */
	public record Period(LocalDate from, LocalDate to, int weeks) {}

	/**
	 * Null means there's nothing to show for that period. {@code weekly}: this number in each of
	 * {@link ReviewNumbers#weeks}, null for a week they didn't work; null altogether for a COUNT.
	 */
	public record Line(String label, Unit unit, BigDecimal since, BigDecimal before, List<BigDecimal> weekly) {}

	/**
	 * {@code linked}: their account is matched to a name in Salon Ultimate. {@code lastMeeting} is null
	 * before the first one. {@code beforeIsReview}: the earlier period runs between two meetings;
	 * otherwise it's the same number of days, for comparison. {@code weeks}: the Saturdays the last
	 * {@value #TREND_WEEKS} finished weeks started on, oldest first, for the week-by-week trend.
	 */
	public record ReviewNumbers(boolean linked, LocalDate lastMeeting, Period since, Period before, boolean beforeIsReview,
		List<LocalDate> weeks, List<Line> lines) {}

	/** About two months. */
	private static final int TREND_WEEKS = 8;

	private final WeeklyStatRepository weeks;
	private final CallInRepository callIns;
	private final VideoCompletionRepository videos;
	private final StatsService stats;

	public ReviewNumbersService(WeeklyStatRepository weeks, CallInRepository callIns, VideoCompletionRepository videos, StatsService stats) {
		this.weeks = weeks;
		this.callIns = callIns;
		this.videos = videos;
		this.stats = stats;
	}

	/** {@code last} and {@code previous} are the latest two meetings, null if there weren't any. */
	ReviewNumbers compare(User employee, LocalDate last, LocalDate previous, MeetingFrequency frequency, LocalDate today, boolean withCallIns) {
		stats.catchUp();
		// Before the first meeting, look back one week or month.
		LocalDate start = last != null ? last.plusDays(1)
			: frequency == MeetingFrequency.WEEKLY ? today.minusWeeks(1).plusDays(1) : today.minusMonths(1).plusDays(1);
		long days = Math.max(today.toEpochDay() - start.toEpochDay() + 1, frequency == MeetingFrequency.WEEKLY ? 7 : 28);
		LocalDate beforeStart = previous != null ? previous.plusDays(1) : start.minusDays(days);

		String name = employee.getSalonUltimateName();
		boolean linked = name != null && !name.isBlank();
		List<WeeklyStat> all = !linked ? List.of() : weeks.findBySuNameIgnoreCaseOrderByWeekStartDesc(name);
		List<WeeklyStat> since = between(all, start, today);
		List<WeeklyStat> before = between(all, beforeStart, start.minusDays(1));

		LocalDate latest = stats.latestCompleteWeek();
		List<LocalDate> trendWeeks = IntStream.range(0, TREND_WEEKS).mapToObj(i -> latest.minusWeeks(TREND_WEEKS - 1L - i)).toList();
		List<WeeklyStat> trend = trendWeeks.stream()
			.map(w -> all.stream().filter(s -> s.getWeekStart().equals(w) && worked(s)).findFirst().orElse(null)).toList();

		List<Line> lines = new ArrayList<>();
		add(lines, "Service sales", Unit.MONEY, since, before, trend, WeeklyStat::serviceSalesWithCredit);
		add(lines, "PPH", Unit.CENTS, since, before, trend, s -> positive(s.getFloorHours()) ? PayService.exactPph(s) : null);
		add(lines, "Clients", Unit.NUMBER, since, before, trend, s -> number(s.getClients()));
		add(lines, "Retail", Unit.MONEY, since, before, trend, WeeklyStat::getRetailSales);
		add(lines, "Retail per guest", Unit.CENTS, since, before, trend, WeeklyStat::getProductPerGuest);
		// Receptionists don't count toward these anywhere on the site.
		if (employee.getRoles() != Role.RECEPTIONIST) {
			add(lines, "Colors", Unit.NUMBER, since, before, trend, s -> number(s.getColors()));
			add(lines, "Treatments", Unit.NUMBER, since, before, trend, s -> number(s.getTreatments()));
			add(lines, "Waxes", Unit.NUMBER, since, before, trend, s -> number(s.getWaxes()));
		}
		if (withCallIns) {
			lines.add(new Line("Call ins", Unit.COUNT, callIns(employee, start, today), callIns(employee, beforeStart, start.minusDays(1)), null));
		}
		lines.add(new Line("Training videos watched", Unit.COUNT, videos(employee, start, today),
			videos(employee, beforeStart, start.minusDays(1)), null));
		return new ReviewNumbers(linked, last, new Period(start, today, since.size()),
			new Period(beforeStart, start.minusDays(1), before.size()), previous != null, trendWeeks, lines);
	}

	/** Weeks they worked whose Friday is in these days. */
	private static List<WeeklyStat> between(List<WeeklyStat> all, LocalDate from, LocalDate to) {
		return all.stream()
			.filter(s -> !s.getWeekStart().plusDays(6).isBefore(from) && !s.getWeekStart().plusDays(6).isAfter(to))
			.filter(ReviewNumbersService::worked)
			.toList();
	}

	private static boolean worked(WeeklyStat s) {
		return positive(s.getFloorHours()) || positive(s.getOffFloorHours());
	}

	/** Left out when there's nothing but zeros in both periods and the trend (a receptionist's service sales, say). */
	private static void add(List<Line> lines, String label, Unit unit, List<WeeklyStat> since, List<WeeklyStat> before,
			List<WeeklyStat> trend, Function<WeeklyStat, BigDecimal> value) {
		BigDecimal now = average(since, value);
		BigDecimal then = average(before, value);
		// A week they didn't work keeps its place, as null.
		List<BigDecimal> weekly = new ArrayList<>();
		for (WeeklyStat s : trend) weekly.add(s == null ? null : value.apply(s));
		if (zero(now) && zero(then) && weekly.stream().allMatch(ReviewNumbersService::zero)) return;
		lines.add(new Line(label, unit, now, then, weekly));
	}

	private static BigDecimal average(List<WeeklyStat> list, Function<WeeklyStat, BigDecimal> value) {
		List<BigDecimal> values = list.stream().map(value).filter(Objects::nonNull).toList();
		if (values.isEmpty()) return null;
		return values.stream().reduce(BigDecimal.ZERO, BigDecimal::add).divide(BigDecimal.valueOf(values.size()), 2, RoundingMode.HALF_UP);
	}

	private BigDecimal callIns(User u, LocalDate from, LocalDate to) {
		return BigDecimal.valueOf(callIns.countByUserIdAndDateBetween(u.getUserId(), from, to));
	}

	private BigDecimal videos(User u, LocalDate from, LocalDate to) {
		return BigDecimal.valueOf(videos.countByUserIdAndCompletedAtGreaterThanEqualAndCompletedAtLessThan(
			u.getUserId(), from.atStartOfDay(), to.plusDays(1).atStartOfDay()));
	}

	private static BigDecimal number(Integer n) {
		return n == null ? null : BigDecimal.valueOf(n);
	}

	private static boolean zero(BigDecimal n) {
		return n == null || n.signum() == 0;
	}

	private static boolean positive(BigDecimal n) {
		return n != null && n.signum() > 0;
	}
}
