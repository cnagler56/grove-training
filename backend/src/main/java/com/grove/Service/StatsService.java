package com.grove.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.grove.Domain.Dtos.MyStats;
import com.grove.Domain.Dtos.SalonUltimateName;
import com.grove.Domain.Dtos.StatLine;
import com.grove.Domain.Dtos.StatsImportView;
import com.grove.Domain.Dtos.TeamServiceWeek;
import com.grove.Domain.Dtos.TeamStatRow;
import com.grove.Domain.Dtos.TeamStats;
import com.grove.Domain.Role;
import com.grove.Domain.StatsImport;
import com.grove.Domain.StatsImport.Status;
import com.grove.Domain.User;
import com.grove.Domain.WeeklyStat;
import com.grove.Repository.StatsImportRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.WeeklyStatRepository;

/**
 * Each employee's weekly numbers from Salon Ultimate. Every Saturday morning
 * (salon time) the week that just ended is pulled and saved; weeks are kept so
 * they can be compared. Staff see only their own weeks; managers and up see
 * everyone's (the leaderboards).
 *
 * If the server was asleep on Saturday, the first visit to a stats page
 * afterwards starts the pull in the background instead.
 */
@Service
public class StatsService {

	private static final Logger log = LoggerFactory.getLogger(StatsService.class);
	/** Don't retry a failed or blocked week on page visits more often than this. */
	private static final int RETRY_MINUTES = 60;

	private final WeeklyStatRepository stats;
	private final StatsImportRepository imports;
	private final UserRepository users;
	private final SalonUltimateClient salonUltimate;
	private final PayService pay;
	private final com.grove.Repository.SalesCreditRepository credits;
	private final ClosedDayService closedDays;
	private final ZoneId zone;

	public StatsService(WeeklyStatRepository stats, StatsImportRepository imports, UserRepository users,
			SalonUltimateClient salonUltimate, PayService pay, com.grove.Repository.SalesCreditRepository credits,
			ClosedDayService closedDays, @Value("${app.time-zone:America/Chicago}") String zone) {
		this.stats = stats;
		this.imports = imports;
		this.users = users;
		this.salonUltimate = salonUltimate;
		this.pay = pay;
		this.credits = credits;
		this.closedDays = closedDays;
		this.zone = ZoneId.of(zone);
	}

	/** The Saturday that starts the most recent week that has ended. */
	public LocalDate latestCompleteWeek() {
		LocalDateTime now = LocalDateTime.now(zone);
		LocalDate thisWeek = now.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.SATURDAY));
		return latestCompleteWeek(now, closedIn(thisWeek));
	}

	/**
	 * A Saturday-to-Friday week is over 30 minutes after Friday's closing, when the daily
	 * pull runs ({@link DailySalesService#pullTime}); before that, it's the week before.
	 * When the salon is closed that Friday, it's over after the last day it was open.
	 */
	public static LocalDate latestCompleteWeek(LocalDateTime now, Set<LocalDate> closed) {
		LocalDate thisWeek = now.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.SATURDAY));
		return now.isBefore(overAt(thisWeek, closed)) ? thisWeek.minusWeeks(1) : thisWeek;
	}

	/** When a week's numbers are all in. A week closed every day still waits for its Friday. */
	private static LocalDateTime overAt(LocalDate week, Set<LocalDate> closed) {
		for (int i = 6; i >= 0; i--) {
			if (!closed.contains(week.plusDays(i))) return DailySalesService.pullTime(week.plusDays(i));
		}
		return DailySalesService.pullTime(week.plusDays(6));
	}

	private Set<LocalDate> closedIn(LocalDate week) {
		return closedDays.closedBetween(week, week.plusDays(6)).keySet();
	}

	/**
	 * Friday at 6:30pm, 30 minutes after Friday's 6pm closing (the owner's choice), with retries
	 * that night and Saturday in case a timecard was still open or Salon Ultimate didn't answer.
	 * The Thursday and earlier Friday runs are for a week that ended early because Friday is closed.
	 * Once the week has pulled fine the later runs do nothing. Scheduled jobs run one at a time,
	 * so this never overlaps the daily pull at the same minute.
	 */
	@Scheduled(cron = "0 30 20,22 * * THU", zone = "${app.time-zone:America/Chicago}")
	@Scheduled(cron = "0 30 6,10,14,18,20,22 * * FRI", zone = "${app.time-zone:America/Chicago}")
	@Scheduled(cron = "0 0 6,10,14,18 * * SAT", zone = "${app.time-zone:America/Chicago}")
	public void pullLastWeek() {
		LocalDate week = latestCompleteWeek();
		if (isDone(week) || !salonUltimate.isConfigured()) return;
		StatsImportView result = importWeek(week);
		log.info("Weekly stats for {}: {} {}", week, result.status(), result.message() == null ? "" : result.message());
	}

	/** Start last week's pull in the background if it's missing and wasn't just tried. */
	public void catchUp() {
		LocalDate week = latestCompleteWeek();
		if (isDone(week) || !salonUltimate.isConfigured()) return;
		StatsImport last = imports.findById(week).orElse(null);
		if (last != null && last.getAttemptedAt().isAfter(LocalDateTime.now(zone).minusMinutes(RETRY_MINUTES))) return;
		CompletableFuture.runAsync(() -> importWeek(week));
	}

	/** Saved, and not before the week was over: a Friday marked closed and then opened after all needs pulling again. */
	private boolean isDone(LocalDate week) {
		return imports.findById(week)
			.map(i -> i.getStatus() == Status.OK && !i.getAttemptedAt().isBefore(overAt(week, closedIn(week)))).orElse(false);
	}

	/**
	 * Pull one finished week from Salon Ultimate and replace whatever was saved
	 * for it. One pull at a time.
	 */
	public synchronized StatsImportView importWeek(LocalDate weekStart) {
		if (weekStart.getDayOfWeek() != DayOfWeek.SATURDAY) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Weeks start on a Saturday");
		}
		if (weekStart.isAfter(latestCompleteWeek())) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That week isn't over yet");
		}
		LocalDateTime now = LocalDateTime.now(zone);
		if (!salonUltimate.isConfigured()) {
			return record(new StatsImport(weekStart, Status.NOT_CONFIGURED,
				"Salon Ultimate sign-in isn't set up on the server (SALON_ULTIMATE_USERNAME and SALON_ULTIMATE_PASSWORD).",
				null, now));
		}
		String html;
		try {
			html = salonUltimate.weekReport(weekStart, weekStart.plusDays(6));
		} catch (SalonUltimateClient.LoginFailed e) {
			return record(new StatsImport(weekStart, Status.FAILED,
				"Salon Ultimate didn't accept the sign-in. Check SALON_ULTIMATE_USERNAME and SALON_ULTIMATE_PASSWORD.", null, now));
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return record(new StatsImport(weekStart, Status.FAILED, "The pull was interrupted. Try again.", null, now));
		} catch (Exception e) {
			log.warn("Salon Ultimate pull for {} failed", weekStart, e);
			return record(new StatsImport(weekStart, Status.FAILED, "Couldn't reach Salon Ultimate: " + e.getMessage(), null, now));
		}

		List<SalonUltimateReport.Row> rows = SalonUltimateReport.parse(html);
		if (rows.isEmpty()) {
			String blocked = SalonUltimateReport.blockedBy(html);
			return record(blocked != null
				? new StatsImport(weekStart, Status.BLOCKED,
					"Salon Ultimate won't run the report until these timecards are closed: " + blocked, null, now)
				: new StatsImport(weekStart, Status.FAILED,
					"Salon Ultimate's report had no one in it. Its layout may have changed.", null, now));
		}

		Map<String, SalonUltimateReport.Counts> counts = serviceCounts(weekStart);
		Map<String, SalonUltimateReport.ServiceTypes> types = serviceTypes(weekStart);
		// The owner's sales credits for this week go back on the fresh rows.
		Map<String, BigDecimal> credited = new HashMap<>();
		credits.findByWeekStart(weekStart).forEach(c -> credited.merge(c.getSuName().toLowerCase(), c.getAmount(), BigDecimal::add));
		stats.deleteWeek(weekStart);
		stats.saveAll(rows.stream().map(r -> {
			WeeklyStat s = toEntity(weekStart, r, counts.get(r.name().toLowerCase()), now);
			s.setCreditedSales(credited.get(r.name().toLowerCase()));
			// When the report came back, someone it doesn't list did none of these services.
			if (!types.isEmpty()) {
				var t = types.getOrDefault(r.name().toLowerCase(), SalonUltimateReport.ServiceTypes.NONE);
				s.setColors(t.colors());
				s.setTreatments(t.treatments());
				s.setWaxes(t.waxes());
			}
			return s;
		}).toList());
		linkByName(rows);
		return record(new StatsImport(weekStart, Status.OK, null, rows.size(), now));
	}

	/**
	 * Each stylist's services and clients from the Stylist Comparison report. A
	 * problem here doesn't stop the week saving; those two numbers are just left out.
	 */
	private Map<String, SalonUltimateReport.Counts> serviceCounts(LocalDate weekStart) {
		try {
			String html = salonUltimate.stylistComparison(weekStart, weekStart.plusDays(6));
			return html == null ? Map.of() : SalonUltimateReport.parseStylistComparison(html);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return Map.of();
		} catch (Exception e) {
			log.warn("Stylist Comparison for {} failed; saving the week without services and clients", weekStart, e);
			return Map.of();
		}
	}

	/** Each stylist's color, treatment, and waxing counts. Like {@link #serviceCounts}, a problem here doesn't stop the week saving. */
	private Map<String, SalonUltimateReport.ServiceTypes> serviceTypes(LocalDate weekStart) {
		try {
			String html = salonUltimate.detailedServiceByEmployee(weekStart, weekStart.plusDays(6));
			return html == null ? Map.of() : SalonUltimateReport.parseDetailedService(html);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return Map.of();
		} catch (Exception e) {
			log.warn("Detailed Service for {} failed; saving the week without colors, treatments, and waxes", weekStart, e);
			return Map.of();
		}
	}

	private List<TeamServiceWeek> teamWeeks() {
		return stats.teamServices().stream()
			.map(t -> new TeamServiceWeek(t.getWeekStart(), t.getColors(), t.getTreatments(), t.getWaxes()))
			.toList();
	}

	/** The viewer's own weeks, newest first, with each week's pay rate (only ever shown to them). */
	public MyStats mine(User viewer) {
		catchUp();
		String name = viewer.getSalonUltimateName();
		if (name == null || name.isBlank()) return new MyStats(false, null, List.of(), List.of());
		var rates = pay.rates(name);
		return new MyStats(true, name, stats.findBySuNameIgnoreCaseOrderByWeekStartDesc(name).stream()
			.map(s -> ownLine(s, rates.apply(s))).toList(), teamWeeks());
	}

	/**
	 * One employee's weeks for their Employee info profile, newest first: the same numbers as their
	 * My week. Pay rate and tips only with {@code withPay} (people who can see the Payroll
	 * tab); otherwise just what managers see on the leaderboards.
	 */
	public MyStats person(Long userId, boolean withPay) {
		User u = users.findById(userId)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "That person isn't on the team"));
		String name = u.getSalonUltimateName();
		if (name == null || name.isBlank()) return new MyStats(false, null, List.of(), List.of());
		var rates = withPay ? pay.rates(name) : null;
		boolean receptionist = u.getRoles() == Role.RECEPTIONIST;
		return new MyStats(true, name, stats.findBySuNameIgnoreCaseOrderByWeekStartDesc(name).stream()
			.map(s -> rates != null ? ownLine(s, rates.apply(s)) : line(s, null))
			.map(l -> receptionist ? withoutServiceTypes(l) : l)
			.toList(), List.of());
	}

	/** Everyone's numbers for one week (latest finished week by default). */
	public TeamStats team(LocalDate week) {
		catchUp();
		LocalDate latest = latestCompleteWeek();
		LocalDate shown = week == null ? latest : week.with(TemporalAdjusters.previousOrSame(DayOfWeek.SATURDAY));
		Map<String, User> linked = linkedUsers();
		List<TeamStatRow> rows = stats.findByWeekStart(shown).stream()
			.map(s -> {
				User u = linked.get(s.getSuName().toLowerCase());
				StatLine numbers = u != null && u.getRoles() == Role.RECEPTIONIST ? withoutServiceTypes(line(s, null)) : line(s, null);
				return new TeamStatRow(s.getSuName(), u == null ? null : u.getUserId(), u == null ? s.getSuName() : name(u), numbers);
			})
			.sorted(Comparator.comparing((TeamStatRow r) -> r.stats().serviceSales()).reversed())
			.toList();
		return new TeamStats(shown, latest, stats.weeks(), salonUltimate.isConfigured(),
			imports.findById(shown).map(StatsService::view).orElse(null), rows, teamWeeks());
	}

	/** Every name Salon Ultimate has reported and who it's linked to (for the Employee info page). */
	public List<SalonUltimateName> names() {
		Map<String, User> linked = linkedUsers();
		return stats.names().stream()
			.map(n -> {
				User u = linked.get(n.toLowerCase());
				return new SalonUltimateName(n, u == null ? null : u.getUserId(), u == null ? null : name(u));
			})
			.toList();
	}

	/** Link (or with a blank name, unlink) someone's account to a Salon Ultimate name. */
	public void link(User user, String suName) {
		String name = suName == null || suName.isBlank() ? null : suName.trim();
		if (name != null) {
			User other = linkedUsers().get(name.toLowerCase());
			if (other != null && !other.getUserId().equals(user.getUserId())) {
				throw new ResponseStatusException(HttpStatus.CONFLICT, name + " is already linked to " + name(other));
			}
		}
		user.setSalonUltimateName(name);
		users.save(user);
	}

	/** Link accounts whose site name matches a Salon Ultimate name exactly, if they aren't linked yet. */
	private void linkByName(List<SalonUltimateReport.Row> rows) {
		Map<String, User> taken = linkedUsers();
		Map<String, List<User>> bySiteName = users.findAll().stream()
			.filter(u -> u.getSalonUltimateName() == null && u.getRoles().isStaff())
			.collect(Collectors.groupingBy(u -> name(u).toLowerCase()));
		for (SalonUltimateReport.Row r : rows) {
			String key = r.name().toLowerCase();
			List<User> matches = bySiteName.getOrDefault(key, List.of());
			if (matches.size() == 1 && !taken.containsKey(key)) {
				User u = matches.get(0);
				u.setSalonUltimateName(r.name());
				users.save(u);
				taken.put(key, u);
			}
		}
	}

	Map<String, User> linkedUsers() {
		Map<String, User> out = new HashMap<>();
		users.findAll().stream()
			.filter(u -> u.getSalonUltimateName() != null)
			.forEach(u -> out.putIfAbsent(u.getSalonUltimateName().toLowerCase(), u));
		return out;
	}

	private StatsImportView record(StatsImport i) {
		return view(imports.save(i));
	}

	/** How the last pull of this week went, or null if it was never pulled. */
	public StatsImportView importStatus(LocalDate weekStart) {
		return imports.findById(weekStart).map(StatsService::view).orElse(null);
	}

	public boolean isConfigured() {
		return salonUltimate.isConfigured();
	}

	private static StatsImportView view(StatsImport i) {
		return new StatsImportView(i.getWeekStart(), i.getStatus().name(), i.getMessage(), i.getRowCount(), i.getAttemptedAt());
	}

	private static WeeklyStat toEntity(LocalDate week, SalonUltimateReport.Row r, SalonUltimateReport.Counts counts, LocalDateTime now) {
		WeeklyStat s = new WeeklyStat();
		s.setWeekStart(week);
		s.setSuName(r.name());
		s.setSuPayrollId(r.payrollId());
		s.setFloorHours(r.floorHours());
		s.setOffFloorHours(r.offFloorHours());
		s.setTips(r.tips());
		s.setServiceSales(r.serviceSales());
		s.setNetServiceSales(r.netServiceSales());
		s.setRetailSales(r.retailSales());
		s.setProductPerGuest(r.productPerGuest());
		if (counts != null) {
			s.setServices(counts.services());
			s.setClients(counts.clients());
		}
		s.setImportedAt(now);
		return s;
	}

	/** One week on the employee's own page: adds their pay rate, tips, and per-hour pay. */
	static StatLine ownLine(WeeklyStat s, BigDecimal payRate) {
		StatLine base = line(s, null);
		BigDecimal hours = base.floorHours();
		BigDecimal tips = s.getTips();
		BigDecimal tipsPerHour = tips != null && hours.signum() > 0 ? tips.divide(hours, 2, RoundingMode.HALF_UP) : null;
		BigDecimal total = payRate != null && tipsPerHour != null ? payRate.add(tipsPerHour) : null;
		return new StatLine(base.weekStart(), base.serviceSales(), base.netServiceSales(), base.retailSales(),
			base.productPerGuest(), hours, base.offFloorHours(), base.serviceSalesPerHour(), base.pph(),
			payRate, tips, tipsPerHour, total, base.services(), base.clients(), base.colors(), base.treatments(), base.waxes());
	}

	/** One week's numbers as managers see them: no pay or tips. */
	static StatLine line(WeeklyStat s, BigDecimal payRate) {
		BigDecimal hours = zeroIfNull(s.getFloorHours());
		// Sales include any service the owner credited to them that Salon Ultimate didn't record.
		BigDecimal sales = s.serviceSalesWithCredit();
		// Same as payroll: after-discount sales plus 20% of the discounts, per floor hour.
		BigDecimal perHour = hours.signum() > 0 ? PayService.pph(s) : null;
		return new StatLine(s.getWeekStart(), sales, s.netServiceSalesWithCredit(), zeroIfNull(s.getRetailSales()),
			zeroIfNull(s.getProductPerGuest()), hours, zeroIfNull(s.getOffFloorHours()), perHour, PayService.pph(s), payRate,
			null, null, null, s.getServices(), s.getClients(), s.getColors(), s.getTreatments(), s.getWaxes());
	}

	/** Receptionists don't count toward colors, treatments, and waxes: left blank, so they stay off those boards and totals. */
	static StatLine withoutServiceTypes(StatLine l) {
		return new StatLine(l.weekStart(), l.serviceSales(), l.netServiceSales(), l.retailSales(), l.productPerGuest(), l.floorHours(),
			l.offFloorHours(), l.serviceSalesPerHour(), l.pph(), l.payRate(), l.tips(), l.tipsPerHour(), l.totalPerHour(),
			l.services(), l.clients(), null, null, null);
	}

	private static BigDecimal zeroIfNull(BigDecimal n) {
		return n == null ? BigDecimal.ZERO : n;
	}

	static String name(User u) {
		String n = ((u.getFirstName() == null ? "" : u.getFirstName()) + " " + (u.getLastName() == null ? "" : u.getLastName())).trim();
		return n.isEmpty() ? u.getEmail() : n;
	}
}
