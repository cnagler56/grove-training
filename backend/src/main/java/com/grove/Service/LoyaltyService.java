package com.grove.Service;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.grove.Domain.DailySales;
import com.grove.Domain.KioskDay;
import com.grove.Domain.KioskStylistDay;
import com.grove.Repository.DailySalesRepository;
import com.grove.Repository.KioskDayRepository;
import com.grove.Repository.KioskStylistDayRepository;
import com.grove.Service.SalonClients.Match;
import com.grove.Service.SalonClients.StylistCount;
import com.grove.Service.IVisionPages.ClientEntry;
import com.grove.Service.IVisionPages.ClientTotals;
import com.grove.Service.IVisionPages.CouponNumbers;
import com.grove.Service.IVisionPages.Dashboard;
import com.grove.Service.IVisionPages.Entry;
import com.grove.Service.IVisionPages.ListChange;

/**
 * Numbers from iVision Mobile (the check-in kiosk, coupons, texting):
 * <ul>
 * <li>each day's kiosk visitors, pulled with the day's sales (30 minutes after closing), so Home
 *     can show the check-in rate: different phone numbers at the kiosk over Salon Ultimate's
 *     clients that day. Reward visits and joins count; a second try the same day doesn't.</li>
 * <li>each day's check-ins by stylist: the kiosk's phone numbers found in Salon Ultimate and
 *     matched to that day's Service History, a few days per run after the kiosk pull.</li>
 * <li>the Loyalty tab: a client by name (from Salon Ultimate) or phone and their kiosk history, coupon results for any dates, and
 *     the text list's health. Read on demand and kept a little while.</li>
 * </ul>
 */
@Service
public class LoyaltyService {

	private static final Logger log = LoggerFactory.getLogger(LoyaltyService.class);

	/** How far back kiosk days are kept filled in: this month and last, for Home. */
	static final int DAYS_BACK = 62;
	/** Days on the Home card's list. */
	static final int DAYS_SHOWN = 14;
	/** The gateway allows a month per call; stay under it. */
	static final int DAYS_PER_CALL = 28;
	/** Months on the text list's history. */
	static final int MONTHS_SHOWN = 6;
	/** Days of check-ins by stylist worked out per run (each is a report and a search per kiosk number). */
	static final int STYLIST_DAYS_PER_RUN = 4;
	private static final Duration SHORT = Duration.ofMinutes(30);
	private static final Duration LONG = Duration.ofHours(6);

	private final IVisionClient ivision;
	private final SalonUltimateClient salonUltimate;
	private final KioskDayRepository kioskDays;
	private final KioskStylistDayRepository stylistDays;
	private final DailySalesRepository sales;
	private final ZoneId salon;
	private final ZoneId ivisionZone;
	private final Map<String, Cached> cache = new ConcurrentHashMap<>();

	private record Cached(Object value, Instant at) {}

	public LoyaltyService(IVisionClient ivision, SalonUltimateClient salonUltimate, KioskDayRepository kioskDays,
			KioskStylistDayRepository stylistDays, DailySalesRepository sales,
			@Value("${app.time-zone:America/Chicago}") String salonZone,
			@Value("${app.ivision.time-zone:America/Los_Angeles}") String ivisionZone) {
		this.ivision = ivision;
		this.salonUltimate = salonUltimate;
		this.kioskDays = kioskDays;
		this.stylistDays = stylistDays;
		this.sales = sales;
		this.salon = ZoneId.of(salonZone);
		this.ivisionZone = ZoneId.of(ivisionZone);
	}

	// ---- each day's kiosk visitors ----

	/** Every 15 minutes: any of the last two months' days that are missing, or were pulled before the day was over. */
	@Scheduled(cron = "30 */15 * * * *", zone = "${app.time-zone:America/Chicago}")
	public void run() {
		if (!ivision.isConfigured()) return;
		try {
			pullDue(LocalDateTime.now(salon));
		} catch (Exception e) {
			log.warn("iVision kiosk pull failed", e);
		}
		if (!salonUltimate.isConfigured()) return;
		try {
			pullStylists(LocalDateTime.now(salon));
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (Exception e) {
			log.warn("Check-ins by stylist failed", e);
		}
	}

	/** In the background, if the server was asleep at the usual time (Home asks). */
	public void catchUp() {
		if (ivision.isConfigured()) CompletableFuture.runAsync(this::run);
	}

	synchronized void pullDue(LocalDateTime now) throws IOException, InterruptedException {
		LocalDate today = now.toLocalDate();
		Map<LocalDate, KioskDay> saved = new HashMap<>();
		kioskDays.findByDateBetweenOrderByDateAsc(today.minusDays(DAYS_BACK), today).forEach(d -> saved.put(d.getDate(), d));
		List<LocalDate> due = new ArrayList<>();
		for (int i = DAYS_BACK; i >= 0; i--) {
			LocalDate d = today.minusDays(i);
			if (due(saved.get(d), d, now)) due.add(d);
		}
		if (due.isEmpty()) return;
		// One call per few weeks covers every due day in it.
		LocalDate from = due.get(0);
		LocalDate last = due.get(due.size() - 1);
		while (!from.isAfter(last)) {
			LocalDate to = from.plusDays(DAYS_PER_CALL - 1L);
			if (to.isAfter(last)) to = last;
			pull(from, to, now);
			from = to.plusDays(1);
		}
	}

	/** Not pulled, or pulled before that day's numbers were final (before 30 minutes after closing). */
	static boolean due(KioskDay saved, LocalDate date, LocalDateTime now) {
		LocalDateTime ready = DailySalesService.pullTime(date);
		if (now.isBefore(ready)) return false;
		return saved == null || saved.getPulledAt() == null || saved.getPulledAt().isBefore(ready);
	}

	private void pull(LocalDate from, LocalDate to, LocalDateTime now) throws IOException, InterruptedException {
		List<Entry> visits = IVisionPages.entries(
			ivision.kioskEntries(there(from.atStartOfDay()), there(to.atTime(LocalTime.MAX).withNano(0)), false), ivisionZone, salon);
		List<Entry> redeemed = IVisionPages.entries(
			ivision.kioskEntries(there(from.atStartOfDay()), there(to.atTime(LocalTime.MAX).withNano(0)), true), ivisionZone, salon);
		Map<LocalDate, Set<String>> people = new HashMap<>();
		Map<LocalDate, Integer> entries = new HashMap<>();
		Map<LocalDate, Integer> redemptions = new HashMap<>();
		for (Entry e : visits) {
			LocalDate d = e.at().toLocalDate();
			people.computeIfAbsent(d, k -> new HashSet<>()).add(e.mobile());
			entries.merge(d, 1, Integer::sum);
		}
		for (Entry e : redeemed) {
			LocalDate d = e.at().toLocalDate();
			people.computeIfAbsent(d, k -> new HashSet<>()).add(e.mobile());
			redemptions.merge(d, 1, Integer::sum);
		}
		for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
			if (now.isBefore(DailySalesService.pullTime(d))) continue;
			LocalDate day = d;
			KioskDay k = kioskDays.findById(day).orElseGet(() -> new KioskDay(day));
			k.setVisitors(people.getOrDefault(d, Set.of()).size());
			k.setEntries(entries.getOrDefault(d, 0));
			k.setRedemptions(redemptions.getOrDefault(d, 0));
			k.setPulledAt(now);
			kioskDays.save(k);
		}
	}

	/**
	 * Newest first, a few open days whose kiosk numbers are in but whose check-ins by stylist
	 * aren't (or were worked out before the last kiosk pull).
	 */
	synchronized void pullStylists(LocalDateTime now) throws IOException, InterruptedException {
		LocalDate today = now.toLocalDate();
		Set<LocalDate> open = new HashSet<>();
		sales.findByDateBetweenOrderByDateAsc(today.minusDays(DAYS_BACK), today).stream()
			.filter(DailySales::wasOpen).forEach(d -> open.add(d.getDate()));
		List<KioskDay> due = kioskDays.findByDateBetweenOrderByDateAsc(today.minusDays(DAYS_BACK), today).stream()
			.filter(k -> open.contains(k.getDate()) && k.getPulledAt() != null
				&& (k.getStylistsPulledAt() == null || k.getStylistsPulledAt().isBefore(k.getPulledAt())))
			.sorted(Comparator.comparing(KioskDay::getDate).reversed())
			.limit(STYLIST_DAYS_PER_RUN)
			.toList();
		for (KioskDay k : due) pullStylists(k, now);
	}

	private void pullStylists(KioskDay k, LocalDateTime now) throws IOException, InterruptedException {
		LocalDate day = k.getDate();
		LocalDateTime start = there(day.atStartOfDay());
		LocalDateTime end = there(day.atTime(LocalTime.MAX).withNano(0));
		Set<String> phones = new HashSet<>();
		for (boolean redemptions : new boolean[] { false, true }) {
			for (Entry e : IVisionPages.entries(ivision.kioskEntries(start, end, redemptions), ivisionZone, salon)) {
				String digits = SalonClients.tenDigits(e.mobile());
				if (digits != null && e.at().toLocalDate().equals(day)) phones.add(digits);
			}
		}
		SalonUltimateClient.CheckInPages pages = salonUltimate.checkInDay(day, phones);
		Set<Long> checkedIn = new HashSet<>();
		for (Map.Entry<String, String> search : pages.searches().entrySet()) {
			SalonClients.withPhone(search.getValue(), search.getKey()).forEach(m -> checkedIn.add(m.id()));
		}
		List<SalonClients.Line> lines = SalonClients.serviceLines(pages.serviceHistory());
		if (lines.isEmpty()) log.warn("Service History for {} had no services; check-ins by stylist are empty that day", day);
		List<StylistCount> counts = SalonClients.byStylist(lines, SalonClients.employees(pages.employees()), checkedIn);
		stylistDays.deleteByDate(day);
		for (StylistCount c : counts) stylistDays.save(new KioskStylistDay(day, c.stylist(), c.clients(), c.checkedIn()));
		k.setStylistsPulledAt(now);
		kioskDays.save(k);
	}

	/** A salon time on iVision's clock. */
	private LocalDateTime there(LocalDateTime here) {
		return here.atZone(salon).withZoneSameInstant(ivisionZone).toLocalDateTime();
	}

	// ---- Home ----

	/** One open day: kiosk visitors and Salon Ultimate clients. Either can be null until it's pulled. */
	public record RateDay(LocalDate date, Integer visitors, Integer clients) {}

	/**
	 * The Home card. {@code monthVisitors}/{@code monthClients} add up only days that have both.
	 * {@code coupons...} are iVision's last-30-days figures (null if iVision couldn't be read).
	 */
	public record Home(boolean configured, LocalDateTime todayPullsAt, RateDay latest, int monthVisitors, int monthClients,
		int lastMonthVisitors, int lastMonthClients, List<RateDay> days, Integer couponsIssued, Integer couponsRedeemed,
		String problem) {}

	public Home home() {
		catchUp();
		LocalDate today = LocalDate.now(salon);
		if (!ivision.isConfigured()) {
			return new Home(false, DailySalesService.pullTime(today), null, 0, 0, 0, 0, List.of(), null, null, null);
		}
		YearMonth month = YearMonth.from(today);
		LocalDate from = month.minusMonths(1).atDay(1);
		List<RateDay> days = rateDays(from, today);
		int[] thisMonth = totals(days, month);
		int[] lastMonth = totals(days, month.minusMonths(1));
		RateDay latest = days.stream().filter(d -> d.visitors() != null && d.clients() != null).reduce((a, b) -> b).orElse(null);
		List<RateDay> recent = days.stream().filter(d -> !d.date().isBefore(today.minusDays(DAYS_SHOWN - 1L))).toList();
		Dashboard dash = null;
		String problem = null;
		try {
			dash = dashboard();
		} catch (ResponseStatusException e) {
			problem = e.getReason();
		}
		return new Home(true, DailySalesService.pullTime(today), latest, thisMonth[0], thisMonth[1], lastMonth[0], lastMonth[1],
			recent, dash == null ? null : dash.couponsIssuedLast30Days(), dash == null ? null : dash.couponsRedeemedLast30Days(),
			problem);
	}

	/** Open days (someone worked) from {@code from} through {@code to}, with whatever has come in. */
	private List<RateDay> rateDays(LocalDate from, LocalDate to) {
		Map<LocalDate, KioskDay> kiosk = new HashMap<>();
		kioskDays.findByDateBetweenOrderByDateAsc(from, to).forEach(k -> kiosk.put(k.getDate(), k));
		return rateDays(sales.findByDateBetweenOrderByDateAsc(from, to), kiosk);
	}

	static List<RateDay> rateDays(List<DailySales> salesDays, Map<LocalDate, KioskDay> kiosk) {
		return salesDays.stream()
			.filter(DailySales::wasOpen)
			.map(s -> {
				KioskDay k = kiosk.get(s.getDate());
				return new RateDay(s.getDate(), k == null ? null : k.getVisitors(),
					s.getClients() == null || s.getClients() == 0 ? null : s.getClients());
			})
			.sorted(Comparator.comparing(RateDay::date))
			.toList();
	}

	/** Visitors and clients over a month's days that have both. */
	static int[] totals(List<RateDay> days, YearMonth month) {
		int visitors = 0;
		int clients = 0;
		for (RateDay d : days) {
			if (!YearMonth.from(d.date()).equals(month) || d.visitors() == null || d.clients() == null) continue;
			visitors += d.visitors();
			clients += d.clients();
		}
		return new int[] { visitors, clients };
	}

	// ---- the Loyalty tab ----

	/**
	 * Check-ins by stylist over open days from {@code from} through {@code to}: each stylist's
	 * clients and how many used the kiosk, highest rate first. {@code daysCounted} open days are in;
	 * {@code daysWaiting} are still being worked out (a few at a time).
	 */
	public record Stylists(LocalDate from, LocalDate to, List<StylistCount> stylists, int daysCounted, int daysWaiting,
		String problem) {}

	public Stylists stylists(LocalDate from, LocalDate to) {
		LocalDate today = LocalDate.now(salon);
		if (from == null || to == null || to.isBefore(from)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Pick a start date on or before the end date");
		}
		if (to.isAfter(today)) to = today;
		String problem = !salonUltimate.isConfigured() ? "Salon Ultimate sign-in isn't set up on the server"
			: !ivision.isConfigured() ? "iVision sign-in isn't set up on the server" : null;
		if (problem == null) catchUp();
		Map<LocalDate, KioskDay> kiosk = new HashMap<>();
		kioskDays.findByDateBetweenOrderByDateAsc(from, to).forEach(k -> kiosk.put(k.getDate(), k));
		LocalDateTime now = LocalDateTime.now(salon);
		int counted = 0;
		int waiting = 0;
		for (DailySales d : sales.findByDateBetweenOrderByDateAsc(from, to)) {
			if (!d.wasOpen() || now.isBefore(DailySalesService.pullTime(d.getDate()))) continue;
			KioskDay k = kiosk.get(d.getDate());
			if (k != null && k.getStylistsPulledAt() != null) counted++;
			else waiting++;
		}
		Map<String, int[]> sums = new LinkedHashMap<>();
		for (KioskStylistDay s : stylistDays.findByDateBetween(from, to)) {
			int[] t = sums.computeIfAbsent(s.getStylist(), k -> new int[2]);
			t[0] += s.getClients() == null ? 0 : s.getClients();
			t[1] += s.getCheckedIn() == null ? 0 : s.getCheckedIn();
		}
		List<StylistCount> list = new ArrayList<>();
		sums.forEach((name, t) -> list.add(new StylistCount(name, t[0], t[1])));
		list.sort(Comparator.comparingDouble((StylistCount c) -> c.clients() == 0 ? 0 : (double) c.checkedIn() / c.clients())
			.reversed().thenComparing(StylistCount::stylist));
		return new Stylists(from, to, list, counted, waiting, problem);
	}

	/**
	 * Salon Ultimate's client search, as its Clients screen searches: names (and phone numbers)
	 * that start with what was typed. A phone number is searched the way Salon Ultimate writes
	 * them (763-555-0100).
	 */
	public List<Match> search(String q) {
		String text = q == null ? "" : q.strip();
		if (text.length() < 2) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Type at least two letters of a name");
		if (text.matches("[\\d\\s()+.-]+")) {
			String d = text.replaceAll("\\D", "");
			if (d.length() == 11 && d.startsWith("1")) d = d.substring(1);
			if (d.length() < 3) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Type at least three digits of a phone number");
			text = d.substring(0, 3) + (d.length() > 3 ? "-" + d.substring(3, Math.min(6, d.length())) : "")
				+ (d.length() > 6 ? "-" + d.substring(6, Math.min(10, d.length())) : "");
		}
		String term = text;
		return su(() -> SalonClients.matches(salonUltimate.clientSearch(term)));
	}

	/**
	 * One client's kiosk record by phone. {@code found} false: the kiosk has never seen that number.
	 * {@code names}: Salon Ultimate's clients with that number (empty if it couldn't be read).
	 */
	public record Client(String phone, List<String> names, boolean found, ClientTotals totals, int visitsLastYear,
		List<ClientEntry> entries) {}

	public Client client(String phone) {
		String mobile = IVisionPages.digits(phone);
		if (mobile.length() != 10) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Type a 10-digit phone number");
		}
		LocalDate today = LocalDate.now(salon);
		IVisionClient.ClientPages pages = call(() -> ivision.client(mobile, today));
		ClientTotals totals = IVisionPages.clientTotals(pages.totals(), mobile, today);
		List<ClientEntry> entries = IVisionPages.clientEntries(pages.entries(), today);
		LocalDateTime yearAgo = today.minusYears(1).atStartOfDay();
		int visits = (int) entries.stream()
			.filter(e -> !e.at().isBefore(yearAgo) && !e.what().contains("not counted") && !e.what().startsWith("Redeemed"))
			.map(e -> e.at().toLocalDate()).distinct().count();
		String shown = "(" + mobile.substring(0, 3) + ") " + mobile.substring(3, 6) + "-" + mobile.substring(6);
		List<String> names = List.of();
		if (salonUltimate.isConfigured()) {
			try {
				names = SalonClients.withPhone(salonUltimate.clientSearch(
					mobile.substring(0, 3) + "-" + mobile.substring(3, 6) + "-" + mobile.substring(6)), mobile)
					.stream().map(Match::name).distinct().toList();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			} catch (Exception e) {
				log.warn("Salon Ultimate name lookup failed", e);
			}
		}
		return new Client(shown, names, totals != null || !entries.isEmpty(), totals, visits, entries.stream().limit(100).toList());
	}

	/** Each coupon's numbers for a date range, most issued first. */
	public record Coupons(LocalDate from, LocalDate to, List<CouponNumbers> coupons) {}

	public Coupons coupons(LocalDate from, LocalDate to) {
		LocalDate today = LocalDate.now(salon);
		if (from == null || to == null || to.isBefore(from)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Pick a start date on or before the end date");
		}
		if (to.isAfter(today)) to = today;
		LocalDate end = to;
		return cached("coupons " + from + " " + end, SHORT, () -> {
			IVisionClient.CouponPages pages = call(() -> ivision.coupons(from, end));
			List<CouponNumbers> list;
			try {
				list = new ArrayList<>(IVisionPages.couponNumbers(pages.numbers(), IVisionPages.couponNames(pages.names())));
			} catch (IOException e) {
				throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, e.getMessage());
			}
			list.removeIf(c -> c.issued() == 0 && c.viewed() == 0 && c.redeemed() == 0);
			list.sort(Comparator.comparingInt(CouponNumbers::issued).reversed().thenComparing(CouponNumbers::name));
			return new Coupons(from, end, list);
		});
	}

	/** Longest range of texts read at once (the Sent Log is read in full). */
	static final int MAX_CAMPAIGN_DAYS = 92;

	/**
	 * Every text sent from {@code from} through {@code to}, grouped into campaigns, with how many
	 * of each campaign's people came back to the kiosk, redeemed a coupon there, or opted out.
	 */
	public record Campaigns(LocalDate from, LocalDate to, int texts, List<IVisionTexts.Campaign> campaigns) {}

	public Campaigns campaigns(LocalDate from, LocalDate to) {
		LocalDate today = LocalDate.now(salon);
		if (from == null || to == null || to.isBefore(from)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Pick a start date on or before the end date");
		}
		if (to.isAfter(today)) to = today;
		if (from.plusDays(MAX_CAMPAIGN_DAYS).isBefore(to)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Pick at most three months of texts at a time");
		}
		LocalDate end = to;
		return cached("campaigns " + from + " " + end, SHORT, () -> {
			List<IVisionTexts.SentText> texts = new ArrayList<>();
			for (String page : call(() -> ivision.sentLog(from, end))) texts.addAll(IVisionTexts.sentTexts(page, end, today));
			// The kiosk from the first day through the last window, or today.
			LocalDate last = end.plusDays(IVisionTexts.REDEEMED_DAYS);
			if (last.isAfter(today)) last = today;
			List<Entry> visits = new ArrayList<>();
			List<Entry> redeemed = new ArrayList<>();
			for (LocalDate a = from; !a.isAfter(last); a = a.plusDays(DAYS_PER_CALL)) {
				LocalDate b = a.plusDays(DAYS_PER_CALL - 1L);
				if (b.isAfter(last)) b = last;
				LocalDateTime start = there(a.atStartOfDay());
				LocalDateTime stop = there(b.atTime(LocalTime.MAX).withNano(0));
				visits.addAll(call(() -> IVisionPages.entries(ivision.kioskEntries(start, stop, false), ivisionZone, salon)));
				redeemed.addAll(call(() -> IVisionPages.entries(ivision.kioskEntries(start, stop, true), ivisionZone, salon)));
			}
			return new Campaigns(from, end, texts.size(), IVisionTexts.campaigns(texts, visits, redeemed));
		});
	}

	/** One month's change to the text list. */
	public record Month(YearMonth month, Integer added, Integer removed, Integer sent) {}

	/** The text list: the dashboard's numbers now, and the last few months. */
	public record TextList(Dashboard now, List<Month> months) {}

	public TextList textList() {
		Dashboard now = dashboard();
		YearMonth thisMonth = YearMonth.from(LocalDate.now(salon));
		List<Month> months = new ArrayList<>();
		for (int i = 0; i < MONTHS_SHOWN; i++) {
			YearMonth m = thisMonth.minusMonths(i);
			// Past months don't change; this month is refreshed more often.
			months.add(cached("month " + m, i == 0 ? SHORT : LONG, () -> {
				LocalDate end = m.equals(thisMonth) ? LocalDate.now(salon) : m.atEndOfMonth();
				ListChange c = IVisionPages.mobileSummary(call(() -> ivision.mobileSummary(m.atDay(1), end)));
				return new Month(m, c.added(), c.removed(), c.sent());
			}));
		}
		return new TextList(now, months);
	}

	private Dashboard dashboard() {
		return cached("dashboard", SHORT, () -> IVisionPages.dashboard(call(ivision::dashboard)));
	}

	// ---- helpers ----

	@SuppressWarnings("unchecked")
	private <T> T cached(String key, Duration keep, Supplier<T> load) {
		Cached c = cache.get(key);
		if (c != null && c.at().isAfter(Instant.now().minus(keep))) return (T) c.value();
		T value = load.get();
		cache.put(key, new Cached(value, Instant.now()));
		return value;
	}

	private interface Call<T> {
		T run() throws IOException, InterruptedException;
	}

	/** Salon Ultimate, with its problems as messages people can read. */
	private <T> T su(Call<T> c) {
		if (!salonUltimate.isConfigured()) {
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Salon Ultimate sign-in isn't set up on the server");
		}
		try {
			return c.run();
		} catch (SalonUltimateClient.LoginFailed e) {
			throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Salon Ultimate didn't accept the sign-in");
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Interrupted");
		} catch (IOException e) {
			log.warn("Salon Ultimate call failed", e);
			throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Couldn't reach Salon Ultimate");
		}
	}

	/** iVision, with its problems as messages people can read. */
	private <T> T call(Call<T> c) {
		if (!ivision.isConfigured()) {
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "iVision sign-in isn't set up on the server");
		}
		try {
			return c.run();
		} catch (IVisionClient.LoginFailed e) {
			throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "iVision didn't accept the sign-in");
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Interrupted");
		} catch (IOException e) {
			log.warn("iVision call failed", e);
			throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Couldn't reach iVision");
		}
	}
}
