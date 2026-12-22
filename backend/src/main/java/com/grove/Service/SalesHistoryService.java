package com.grove.Service;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.grove.Domain.AppSetting;
import com.grove.Domain.SalesHistoryDay;
import com.grove.Repository.AppSettingRepository;
import com.grove.Repository.SalesHistoryRepository;

/**
 * Every day's sales as far back as Salon Ultimate has them, for the owner's ten best days.
 * Each morning the current month is read again (through yesterday; the month before too in a
 * month's first week, for late fixes), then older months fill in, a few per run, until
 * half a year before the first day with sales.
 */
@Service
public class SalesHistoryService {

	private static final Logger log = LoggerFactory.getLogger(SalesHistoryService.class);

	/** Older months read per run, so Salon Ultimate isn't hit all at once. */
	static final int MONTHS_PER_RUN = 8;
	/** Months in a row without sales that mean the history has ended (longer than the 2020 shutdown). */
	static final int EMPTY_MONTHS = 6;
	/** The oldest month read so far ("2023-10"). */
	static final String OLDEST_KEY = "sales-history.oldest-month";
	/** The last day the current month was read again. */
	static final String REFRESHED_KEY = "sales-history.refreshed";

	private final SalonUltimateClient salonUltimate;
	private final SalesHistoryRepository history;
	private final AppSettingRepository settings;
	private final ZoneId zone;

	public SalesHistoryService(SalonUltimateClient salonUltimate, SalesHistoryRepository history, AppSettingRepository settings,
			@Value("${app.time-zone:America/Chicago}") String zone) {
		this.salonUltimate = salonUltimate;
		this.history = history;
		this.settings = settings;
		this.zone = ZoneId.of(zone);
	}

	/** Off the quarter hour, so it doesn't run on top of the daily sales and check-in pulls. */
	@Scheduled(cron = "0 7/15 * * * *", zone = "${app.time-zone:America/Chicago}")
	public void run() {
		if (!salonUltimate.isConfigured()) return;
		try {
			pullDue(LocalDateTime.now(zone));
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (Exception e) {
			log.warn("Sales history pull failed", e);
		}
	}

	synchronized void pullDue(LocalDateTime now) throws IOException, InterruptedException {
		LocalDate today = now.toLocalDate();
		LocalDate yesterday = today.minusDays(1);
		YearMonth newest = YearMonth.from(yesterday);
		boolean morning = !now.toLocalTime().isBefore(DailySalesService.MORNING_REFRESH);
		if (morning && !today.toString().equals(setting(REFRESHED_KEY))) {
			if (yesterday.getDayOfMonth() <= 7) pull(newest.minusMonths(1), yesterday);
			pull(newest, yesterday);
			settings.save(new AppSetting(REFRESHED_KEY, today.toString()));
		}
		String saved = setting(OLDEST_KEY);
		YearMonth oldest = saved == null ? newest.plusMonths(1) : YearMonth.parse(saved);
		for (int i = 0; i < MONTHS_PER_RUN && !complete(oldest, newest); i++) {
			oldest = oldest.minusMonths(1);
			pull(oldest, yesterday);
			settings.save(new AppSetting(OLDEST_KEY, oldest.toString()));
		}
	}

	/** Read far enough before the first day with sales to know there's nothing earlier. */
	private boolean complete(YearMonth oldest, YearMonth newest) {
		YearMonth first = history.findFirstByOrderByDateAsc().map(d -> YearMonth.from(d.getDate())).orElse(newest.plusMonths(1));
		return !oldest.isAfter(first.minusMonths(EMPTY_MONTHS));
	}

	private void pull(YearMonth month, LocalDate yesterday) throws IOException, InterruptedException {
		LocalDate from = month.atDay(1);
		LocalDate to = month.atEndOfMonth().isAfter(yesterday) ? yesterday : month.atEndOfMonth();
		List<SalesHistoryDay> days = SalonUltimateReport.parseDailySales(salonUltimate.dailySalesSummary(from, to)).stream()
			.filter(d -> !d.date().isBefore(from) && !d.date().isAfter(to))
			.map(d -> new SalesHistoryDay(d.date(), d.services(), d.retail()))
			.filter(d -> d.getTotal().signum() != 0)
			.toList();
		history.saveAll(days);
		// A day whose sales were since voided.
		Set<LocalDate> kept = days.stream().map(SalesHistoryDay::getDate).collect(Collectors.toSet());
		history.deleteAll(history.findByDateBetween(from, to).stream().filter(d -> !kept.contains(d.getDate())).toList());
	}

	/** Services plus retail from one day through another, or empty until every one of those days has been read. */
	public Optional<BigDecimal> salesBetween(LocalDate from, LocalDate to) {
		String oldest = setting(OLDEST_KEY);
		String refreshed = setting(REFRESHED_KEY);
		if (oldest == null || YearMonth.parse(oldest).isAfter(YearMonth.from(from))) return Optional.empty();
		// Each morning's read goes through the day before it.
		if (refreshed == null || !LocalDate.parse(refreshed).isAfter(to)) return Optional.empty();
		return Optional.of(history.findByDateBetween(from, to).stream().map(SalesHistoryDay::getTotal)
			.reduce(BigDecimal.ZERO, BigDecimal::add));
	}

	private String setting(String key) {
		return settings.findById(key).map(AppSetting::getValue).orElse(null);
	}

	/** One of the best days: services after discounts, retail, and the two together. */
	public record BestDay(LocalDate date, BigDecimal services, BigDecimal retail, BigDecimal total) {}

	/**
	 * The ten highest days, best first, and the ten highest Sundays (shorter hours, so they
	 * never make the main list). {@code since} is the first day with sales read so far;
	 * {@code complete} false means older months are still filling in, so the lists can change.
	 */
	public record BestDays(boolean configured, List<BestDay> days, List<BestDay> sundays, LocalDate since, boolean complete) {}

	public BestDays bestDays() {
		List<BestDay> best = history.findTop10ByOrderByTotalDescDateDesc().stream().map(SalesHistoryService::bestDay).toList();
		List<BestDay> sundays = history.findAllByOrderByTotalDescDateDesc().stream()
			.filter(d -> d.getDate().getDayOfWeek() == DayOfWeek.SUNDAY)
			.limit(10).map(SalesHistoryService::bestDay).toList();
		LocalDate since = history.findFirstByOrderByDateAsc().map(SalesHistoryDay::getDate).orElse(null);
		String oldest = setting(OLDEST_KEY);
		boolean complete = oldest != null && complete(YearMonth.parse(oldest), YearMonth.from(LocalDate.now(zone).minusDays(1)));
		return new BestDays(salonUltimate.isConfigured(), best, sundays, since, complete);
	}

	private static BestDay bestDay(SalesHistoryDay d) {
		return new BestDay(d.getDate(), d.getServiceSales(), d.getRetailSales(), d.getTotal());
	}
}
