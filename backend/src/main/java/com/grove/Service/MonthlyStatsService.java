package com.grove.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.grove.Domain.Dtos.MonthStats;
import com.grove.Domain.Dtos.MonthImportView;
import com.grove.Domain.Dtos.StatLine;
import com.grove.Domain.Dtos.TeamStatRow;
import com.grove.Domain.MonthImport;
import com.grove.Domain.MonthlyStat;
import com.grove.Domain.Role;
import com.grove.Domain.StatsImport.Status;
import com.grove.Domain.User;
import com.grove.Repository.MonthImportRepository;
import com.grove.Repository.MonthlyStatRepository;

/**
 * Everyone's numbers for whole calendar months, for the monthly leaderboards. Same
 * three Salon Ultimate reports as the weekly numbers ({@link StatsService}), run for
 * the 1st through the last day of the month, or through yesterday for the month in
 * progress (refreshed each morning).
 *
 * Every 15 minutes one month that needs it is pulled, newest first: the month in
 * progress, last month's final numbers once it ends, then past months back
 * {@link #BACKFILL_MONTHS} months. Older months can be pulled from the page.
 */
@Service
public class MonthlyStatsService {

	private static final Logger log = LoggerFactory.getLogger(MonthlyStatsService.class);
	/** How many months back the background fill goes, counting the current one. */
	static final int BACKFILL_MONTHS = 24;
	/** Yesterday's numbers are final the next morning, like the daily sales re-pull. */
	private static final int MORNING_HOUR = 6;
	/** A failed or blocked month is retried after this many hours. */
	private static final int RETRY_HOURS = 6;

	private final MonthlyStatRepository stats;
	private final MonthImportRepository imports;
	private final SalonUltimateClient salonUltimate;
	private final StatsService weekly;
	private final ZoneId zone;

	public MonthlyStatsService(MonthlyStatRepository stats, MonthImportRepository imports,
			SalonUltimateClient salonUltimate, StatsService weekly,
			@Value("${app.time-zone:America/Chicago}") String zone) {
		this.stats = stats;
		this.imports = imports;
		this.salonUltimate = salonUltimate;
		this.weekly = weekly;
		this.zone = ZoneId.of(zone);
	}

	/** The last day a month's numbers can cover now: its last day, or yesterday while it's in progress. */
	public static LocalDate through(YearMonth month, LocalDate today) {
		LocalDate end = month.atEndOfMonth();
		LocalDate yesterday = today.minusDays(1);
		return end.isBefore(yesterday) ? end : yesterday;
	}

	/** True when a month should be pulled (again) now. */
	public static boolean due(YearMonth month, MonthImport last, LocalDateTime now) {
		LocalDate through = through(month, now.toLocalDate());
		if (through.isBefore(month.atDay(1))) return false;           // the 1st: nothing to pull yet
		if (now.getHour() < MORNING_HOUR && YearMonth.from(through).equals(YearMonth.from(now.toLocalDate()))) {
			return last == null;                                      // yesterday isn't final until morning
		}
		if (last == null) return true;
		if (last.getStatus() == Status.NOT_CONFIGURED) return false;
		if (last.getStatus() != Status.OK) return last.getAttemptedAt().isBefore(now.minusHours(RETRY_HOURS));
		return last.getThrough() == null || last.getThrough().isBefore(through);
	}

	@Scheduled(cron = "0 7/15 * * * *", zone = "${app.time-zone:America/Chicago}")
	public void fillOne() {
		if (!salonUltimate.isConfigured()) return;
		LocalDateTime now = LocalDateTime.now(zone);
		YearMonth current = YearMonth.from(now.toLocalDate());
		for (int i = 0; i < BACKFILL_MONTHS; i++) {
			YearMonth m = current.minusMonths(i);
			if (due(m, imports.findById(m.atDay(1)).orElse(null), now)) {
				MonthImportView result = importMonth(m);
				log.info("Monthly stats for {}: {} {}", m, result.status(), result.message() == null ? "" : result.message());
				return;
			}
		}
	}

	/**
	 * Pull one month from Salon Ultimate and replace whatever was saved for it.
	 * One pull at a time.
	 */
	public synchronized MonthImportView importMonth(YearMonth month) {
		LocalDate start = month.atDay(1);
		LocalDateTime now = LocalDateTime.now(zone);
		LocalDate end = through(month, now.toLocalDate());
		if (end.isBefore(start)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That month has no finished days yet");
		}
		if (!salonUltimate.isConfigured()) {
			return record(new MonthImport(start, Status.NOT_CONFIGURED,
				"Salon Ultimate sign-in isn't set up on the server (SALON_ULTIMATE_USERNAME and SALON_ULTIMATE_PASSWORD).",
				null, null, now));
		}
		String html;
		try {
			html = salonUltimate.weekReport(start, end);
		} catch (SalonUltimateClient.LoginFailed e) {
			return record(new MonthImport(start, Status.FAILED,
				"Salon Ultimate didn't accept the sign-in. Check SALON_ULTIMATE_USERNAME and SALON_ULTIMATE_PASSWORD.", null, null, now));
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return record(new MonthImport(start, Status.FAILED, "The pull was interrupted. Try again.", null, null, now));
		} catch (Exception e) {
			log.warn("Salon Ultimate pull for {} failed", month, e);
			return record(new MonthImport(start, Status.FAILED, "Couldn't reach Salon Ultimate: " + e.getMessage(), null, null, now));
		}

		List<SalonUltimateReport.Row> rows = SalonUltimateReport.parse(html);
		if (rows.isEmpty()) {
			String blocked = SalonUltimateReport.blockedBy(html);
			return record(blocked != null
				? new MonthImport(start, Status.BLOCKED,
					"Salon Ultimate won't run the report until these timecards are closed: " + blocked, null, null, now)
				: new MonthImport(start, Status.FAILED,
					"Salon Ultimate's report had no one in it. Its layout may have changed.", null, null, now));
		}

		Map<String, SalonUltimateReport.Counts> counts = serviceCounts(start, end);
		Map<String, SalonUltimateReport.ServiceTypes> types = serviceTypes(start, end);
		stats.deleteMonth(start);
		stats.saveAll(rows.stream().map(r -> {
			MonthlyStat s = new MonthlyStat();
			s.setMonthStart(start);
			s.setSuName(r.name());
			s.setFloorHours(r.floorHours());
			s.setOffFloorHours(r.offFloorHours());
			s.setServiceSales(r.serviceSales());
			s.setNetServiceSales(r.netServiceSales());
			s.setRetailSales(r.retailSales());
			s.setProductPerGuest(r.productPerGuest());
			SalonUltimateReport.Counts c = counts.get(r.name().toLowerCase());
			if (c != null) {
				s.setServices(c.services());
				s.setClients(c.clients());
			}
			// When the report came back, someone it doesn't list did none of these services.
			if (!types.isEmpty()) {
				var t = types.getOrDefault(r.name().toLowerCase(), SalonUltimateReport.ServiceTypes.NONE);
				s.setColors(t.colors());
				s.setTreatments(t.treatments());
				s.setWaxes(t.waxes());
			}
			s.setImportedAt(now);
			return s;
		}).toList());
		return record(new MonthImport(start, Status.OK, null, rows.size(), end, now));
	}

	/** Services and clients (Stylist Comparison). A problem here doesn't stop the month saving. */
	private Map<String, SalonUltimateReport.Counts> serviceCounts(LocalDate start, LocalDate end) {
		try {
			String html = salonUltimate.stylistComparison(start, end);
			return html == null ? Map.of() : SalonUltimateReport.parseStylistComparison(html);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return Map.of();
		} catch (Exception e) {
			log.warn("Stylist Comparison for {} to {} failed; saving the month without services and clients", start, end, e);
			return Map.of();
		}
	}

	/** Colors, treatments, and waxes (Detailed Service). A problem here doesn't stop the month saving. */
	private Map<String, SalonUltimateReport.ServiceTypes> serviceTypes(LocalDate start, LocalDate end) {
		try {
			String html = salonUltimate.detailedServiceByEmployee(start, end);
			return html == null ? Map.of() : SalonUltimateReport.parseDetailedService(html);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return Map.of();
		} catch (Exception e) {
			log.warn("Detailed Service for {} to {} failed; saving the month without colors, treatments, and waxes", start, end, e);
			return Map.of();
		}
	}

	/** Everyone's numbers for one month (this month by default), best service sales first. */
	public MonthStats team(YearMonth requested) {
		LocalDateTime now = LocalDateTime.now(zone);
		YearMonth current = YearMonth.from(now.toLocalDate());
		YearMonth month = requested == null || requested.isAfter(current) ? current : requested;
		MonthImport last = imports.findById(month.atDay(1)).orElse(null);
		// A page visit starts a missing or stale pull in the background (the server may have been asleep).
		if (salonUltimate.isConfigured() && due(month, last, now)
				&& (last == null || last.getAttemptedAt().isBefore(now.minusMinutes(60)))) {
			CompletableFuture.runAsync(() -> importMonth(month));
		}
		Map<String, User> linked = weekly.linkedUsers();
		List<TeamStatRow> rows = new ArrayList<>(stats.findByMonthStart(month.atDay(1)).stream()
			.map(s -> {
				User u = linked.get(s.getSuName().toLowerCase());
				StatLine line = StatsService.line(s.asWeek(), null);
				StatLine numbers = u != null && u.getRoles() == Role.RECEPTIONIST ? StatsService.withoutServiceTypes(line) : line;
				return new TeamStatRow(s.getSuName(), u == null ? null : u.getUserId(), u == null ? s.getSuName() : StatsService.name(u), numbers);
			})
			.toList());
		rows.sort(Comparator.comparing((TeamStatRow r) -> r.stats().serviceSales()).reversed());
		return new MonthStats(month.atDay(1), current.atDay(1), salonUltimate.isConfigured(),
			last == null ? null : view(last), through(month, now.toLocalDate()), rows);
	}

	private MonthImportView record(MonthImport i) {
		return view(imports.save(i));
	}

	private static MonthImportView view(MonthImport i) {
		return new MonthImportView(i.getMonthStart(), i.getStatus().name(), i.getMessage(), i.getRowCount(),
			i.getThrough(), i.getAttemptedAt());
	}
}
