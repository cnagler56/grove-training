package com.grove.Service;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.grove.Domain.AppSetting;
import com.grove.Domain.MissedAppointment;
import com.grove.Domain.MissedAppointment.Kind;
import com.grove.Repository.AppSettingRepository;
import com.grove.Repository.MissedAppointmentRepository;

/**
 * Clients who miss appointments: no-shows (marked on Salon Ultimate's appointment book)
 * and cancellations made less than {@link #LATE_MINUTES} minutes before the appointment
 * (from the Appointment Audits report, which logs when each cancellation was made).
 *
 * Every 15 minutes the background job does one step: a refresh of the last few days
 * (at most every {@link #REFRESH_EVERY}), or else one more week back, until
 * {@link #BACKFILL_DAYS} days are covered. Read only on the Salon Ultimate side.
 */
@Service
public class MissedAppointmentService {

	private static final Logger log = LoggerFactory.getLogger(MissedAppointmentService.class);
	/** A cancellation with less notice than this counts as last minute. */
	/** Under 4 hours' notice (the owner's choice); earlier cancellations don't matter. */
	public static final int LATE_MINUTES = 4 * 60;
	/** How far back the background fill goes. */
	static final int BACKFILL_DAYS = 180;
	/** Days pulled per backfill step (one appointment book each). */
	static final int BACKFILL_STEP = 7;
	/** How often the last few days are pulled again. */
	static final Duration REFRESH_EVERY = Duration.ofHours(3);
	/** The longest gap a refresh will cover in one go. */
	private static final int MAX_REFRESH_DAYS = 31;
	/** How long today's and tomorrow's books are reused for the "booked soon" list. */
	private static final Duration UPCOMING_FRESH = Duration.ofMinutes(15);

	static final String OLDEST_KEY = "missed.oldest";
	static final String REFRESHED_ON_KEY = "missed.refreshedOn";
	static final String REFRESHED_AT_KEY = "missed.refreshedAt";
	static final String PROBLEM_KEY = "missed.problem";

	private static final Pattern TR = Pattern.compile("<tr(?:\\s[^>]*)?>(.*?)</tr>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	private static final Pattern TD = Pattern.compile("<td(?:\\s[^>]*)?>(.*?)</td>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	private static final Pattern CLIENT = Pattern.compile("displayClient\\((\\d+)\\)");
	private static final Pattern EMPLOYEE = Pattern.compile("displayEmployee\\((\\d+)\\)");
	private static final Pattern CANCELLED = Pattern.compile(
		"Cancel+ed on (\\d{1,2}/\\d{1,2}/\\d{4}) (\\d{1,2}:\\d{2} ?[AP]M)(?: By: ([^,]*))?", Pattern.CASE_INSENSITIVE);
	private static final DateTimeFormatter US_DATE = DateTimeFormatter.ofPattern("M/d/yyyy");
	private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("h:mm a", Locale.US);

	private final MissedAppointmentRepository missed;
	private final AppSettingRepository settings;
	private final SalonUltimateClient salonUltimate;
	private final ZoneId zone;
	private final ObjectMapper json = new ObjectMapper();
	private volatile Upcoming upcomingCache;

	public MissedAppointmentService(MissedAppointmentRepository missed, AppSettingRepository settings,
			SalonUltimateClient salonUltimate, @Value("${app.time-zone:America/Chicago}") String zone) {
		this.missed = missed;
		this.settings = settings;
		this.salonUltimate = salonUltimate;
		this.zone = ZoneId.of(zone);
	}

	// ---- What the page shows ----

	public record MissedVisit(String kind, LocalDate date, LocalTime time, String stylist, String services,
		BigDecimal value, LocalDateTime cancelledAt, Integer noticeMinutes, boolean online) {}

	public record MissedClient(long clientId, String name, int noShows, int lateCancels, LocalDate lastMissed,
		List<MissedVisit> visits) {}

	public record MissedStylist(String name, int noShows, int lateCancels, BigDecimal noShowValue) {}

	/** A visit booked today or tomorrow by a client who has missed before. */
	public record BookedSoon(LocalDate date, LocalTime time, String clientName, String stylist, String services,
		int noShows, int lateCancels) {}

	public record MissedView(int days, LocalDate from, LocalDate to, boolean configured, LocalDate coveredFrom,
		LocalDateTime refreshedAt, String problem, int noShows, int lateCancels, BigDecimal noShowValue,
		List<MissedClient> clients, List<MissedStylist> stylists, List<BookedSoon> bookedSoon, String bookedSoonProblem) {}

	public MissedView view(int days) {
		if (days < 7 || days > 366) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Pick between 7 and 366 days");
		LocalDate today = LocalDate.now(zone);
		LocalDate from = today.minusDays(days - 1L);
		List<MissedAppointment> rows = missed.findByApptDateBetween(from, today).stream().filter(MissedAppointmentService::counts).toList();

		Map<Long, List<MissedAppointment>> byClient = new LinkedHashMap<>();
		for (MissedAppointment m : rows) byClient.computeIfAbsent(m.getClientId(), k -> new ArrayList<>()).add(m);
		Comparator<MissedAppointment> newestFirst = Comparator.comparing(MissedAppointment::getApptDate)
			.thenComparing(MissedAppointment::getApptTime, Comparator.nullsFirst(Comparator.naturalOrder())).reversed();
		// Whoever missed most recently comes first.
		List<List<MissedAppointment>> byNewest = new ArrayList<>();
		for (List<MissedAppointment> list : byClient.values()) {
			List<MissedAppointment> sorted = new ArrayList<>(list);
			sorted.sort(newestFirst);
			byNewest.add(sorted);
		}
		byNewest.sort(Comparator.comparing((List<MissedAppointment> l) -> l.get(0), newestFirst));
		List<MissedClient> clients = new ArrayList<>();
		for (List<MissedAppointment> list : byNewest) {
			int ns = (int) list.stream().filter(m -> m.getKind() == Kind.NO_SHOW).count();
			clients.add(new MissedClient(list.get(0).getClientId(), list.get(0).getClientName(), ns, list.size() - ns,
				list.get(0).getApptDate(), list.stream().map(MissedAppointmentService::visit).toList()));
		}

		Map<String, int[]> counts = new HashMap<>();
		Map<String, BigDecimal> lost = new HashMap<>();
		BigDecimal noShowValue = BigDecimal.ZERO;
		int noShows = 0;
		for (MissedAppointment m : rows) {
			String who = m.getStylist() == null || m.getStylist().isBlank() ? "Not named" : m.getStylist();
			int[] c = counts.computeIfAbsent(who, k -> new int[2]);
			if (m.getKind() == Kind.NO_SHOW) {
				c[0]++;
				noShows++;
				BigDecimal v = m.getValue() == null ? BigDecimal.ZERO : m.getValue();
				noShowValue = noShowValue.add(v);
				lost.merge(who, v, BigDecimal::add);
			} else {
				c[1]++;
			}
		}
		List<MissedStylist> stylists = new ArrayList<>();
		counts.forEach((name, c) -> stylists.add(new MissedStylist(name, c[0], c[1], lost.getOrDefault(name, BigDecimal.ZERO))));
		// By name, with appointments that had no stylist at the end.
		stylists.sort(Comparator.comparing((MissedStylist s) -> s.name().equals("Not named"))
			.thenComparing(MissedStylist::name, String.CASE_INSENSITIVE_ORDER));

		String oldest = setting(OLDEST_KEY);
		String refreshedAt = setting(REFRESHED_AT_KEY);
		Upcoming soon = salonUltimate.isConfigured() ? upcoming(today) : new Upcoming(List.of(), null, Instant.now());
		return new MissedView(days, from, today, salonUltimate.isConfigured(),
			oldest == null ? null : LocalDate.parse(oldest),
			refreshedAt == null ? null : LocalDateTime.parse(refreshedAt),
			setting(PROBLEM_KEY), noShows, rows.size() - noShows, noShowValue,
			clients, stylists, bookedSoon(soon.visits(), today), soon.problem());
	}

	/** Just the "booked today and tomorrow" list, for the Home page. */
	public List<BookedSoon> bookedSoon() {
		if (!salonUltimate.isConfigured()) return List.of();
		LocalDate today = LocalDate.now(zone);
		Upcoming soon = upcoming(today);
		return soon.problem() != null ? List.of() : bookedSoon(soon.visits(), today);
	}

	private static MissedVisit visit(MissedAppointment m) {
		return new MissedVisit(m.getKind().name(), m.getApptDate(), m.getApptTime(), m.getStylist(), m.getServices(),
			m.getValue(), m.getCancelledAt(), m.getNoticeMinutes(), m.isOnline());
	}

	// ---- Booked today and tomorrow ----

	/** A booked visit on the appointment book. */
	record BookedVisit(long clientId, String clientName, LocalDate date, LocalTime time, String stylist, String services,
		BigDecimal value, boolean noShow, boolean done) {}

	private record Upcoming(List<BookedVisit> visits, String problem, Instant at) {}

	private Upcoming upcoming(LocalDate today) {
		Upcoming c = upcomingCache;
		if (c != null && c.problem() == null && c.at().isAfter(Instant.now().minus(UPCOMING_FRESH))
				&& (c.visits().isEmpty() || !c.visits().get(0).date().isBefore(today))) {
			return c;
		}
		try {
			List<BookedVisit> visits = new ArrayList<>();
			for (LocalDate day : List.of(today, today.plusDays(1))) visits.addAll(bookedVisits(day, salonUltimate.appointmentBook(day)));
			c = new Upcoming(visits, null, Instant.now());
		} catch (SalonUltimateClient.LoginFailed e) {
			c = new Upcoming(List.of(), "Salon Ultimate didn't accept the sign-in.", Instant.now());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			c = new Upcoming(List.of(), "The pull was interrupted.", Instant.now());
		} catch (Exception e) {
			log.warn("Today's and tomorrow's books failed", e);
			c = new Upcoming(List.of(), "Couldn't read today's and tomorrow's appointment books.", Instant.now());
		}
		upcomingCache = c;
		return c;
	}

	private List<BookedSoon> bookedSoon(List<BookedVisit> visits, LocalDate today) {
		List<BookedVisit> open = visits.stream().filter(v -> !v.noShow() && !v.done()).toList();
		if (open.isEmpty()) return List.of();
		Set<Long> ids = new LinkedHashSet<>();
		open.forEach(v -> ids.add(v.clientId()));
		Map<Long, int[]> history = new HashMap<>();
		for (MissedAppointment m : missed.findByClientIdInAndApptDateBetween(ids, today.minusDays(BACKFILL_DAYS), today)) {
			if (!counts(m)) continue;
			history.computeIfAbsent(m.getClientId(), k -> new int[2])[m.getKind() == Kind.NO_SHOW ? 0 : 1]++;
		}
		List<BookedSoon> out = new ArrayList<>();
		for (BookedVisit v : open) {
			int[] h = history.get(v.clientId());
			if (h == null || (h[0] == 0 && h[1] < 2)) continue;   // one late cancel alone isn't a pattern
			out.add(new BookedSoon(v.date(), v.time(), v.clientName(), v.stylist(), v.services(), h[0], h[1]));
		}
		out.sort(Comparator.comparing(BookedSoon::date).thenComparing(BookedSoon::time, Comparator.nullsLast(Comparator.naturalOrder())));
		return out;
	}

	// ---- Pulling from Salon Ultimate ----

	/** One step of the background fill: a refresh when due, otherwise another week back. */
	@Scheduled(cron = "0 11/15 * * * *")
	public void fillOne() {
		if (!salonUltimate.isConfigured()) return;
		try {
			LocalDateTime now = LocalDateTime.now(zone);
			String at = setting(REFRESHED_AT_KEY);
			if (at == null || LocalDateTime.parse(at).isBefore(now.minus(REFRESH_EVERY))) {
				refresh();
				return;
			}
			String oldest = setting(OLDEST_KEY);
			if (oldest != null && LocalDate.parse(oldest).isAfter(now.toLocalDate().minusDays(BACKFILL_DAYS))) backfill();
		} catch (Exception e) {
			log.warn("Missed appointments fill failed", e);
		}
	}

	/** Pull the days since the last refresh (at least the last three) again. Returns the problem, or null. */
	/**
	 * Rows saved when the cutoff was a day still hold cancellations with more notice than
	 * {@link #LATE_MINUTES}; those are left out until the pulls replace them.
	 */
	private static boolean counts(MissedAppointment m) {
		return m.getKind() == Kind.NO_SHOW || m.getNoticeMinutes() == null || m.getNoticeMinutes() < LATE_MINUTES;
	}

	public synchronized String refresh() {
		if (!salonUltimate.isConfigured()) return "Salon Ultimate sign-in isn't set up on the server.";
		LocalDate today = LocalDate.now(zone);
		String last = setting(REFRESHED_ON_KEY);
		LocalDate from = today.minusDays(2);
		if (last != null) {
			LocalDate since = LocalDate.parse(last).minusDays(1);
			if (since.isBefore(from)) from = since.isBefore(today.minusDays(MAX_REFRESH_DAYS)) ? today.minusDays(MAX_REFRESH_DAYS) : since;
		}
		String problem = pull(from, today);
		if (problem == null) {
			save(REFRESHED_ON_KEY, today.toString());
			String oldest = setting(OLDEST_KEY);
			if (oldest == null || LocalDate.parse(oldest).isAfter(from)) save(OLDEST_KEY, from.toString());
		}
		// A failed refresh waits for the next REFRESH_EVERY too, so a bad sign-in isn't hammered.
		save(REFRESHED_AT_KEY, LocalDateTime.now(zone).withNano(0).toString());
		return problem;
	}

	private synchronized void backfill() {
		LocalDate oldest = LocalDate.parse(setting(OLDEST_KEY));
		LocalDate from = oldest.minusDays(BACKFILL_STEP);
		if (pull(from, oldest.minusDays(1)) == null) save(OLDEST_KEY, from.toString());
	}

	/**
	 * Replace what's stored for these days: no-shows on appointments in the range, and late
	 * cancellations made in the range. Returns the problem, or null when it worked.
	 */
	String pull(LocalDate from, LocalDate to) {
		List<LocalDate> days = new ArrayList<>();
		for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) days.add(d);
		try {
			SalonUltimateClient.MissedPages pages = salonUltimate.missedPages(from, to, days);
			Map<Long, String> staff = SalonClients.employees(pages.employees());
			List<MissedAppointment> lateCancels = lateCancellations(pages.cancellations(), staff);
			List<MissedAppointment> noShows = new ArrayList<>();
			for (var book : pages.books().entrySet()) {
				for (BookedVisit v : bookedVisits(book.getKey(), book.getValue())) {
					if (!v.noShow()) continue;
					noShows.add(new MissedAppointment(Kind.NO_SHOW, v.clientId(), v.clientName(), v.date(), v.time(),
						v.stylist(), v.services(), v.value(), null, null, false));
				}
			}
			missed.deleteNoShows(Kind.NO_SHOW, from, to);
			missed.deleteLateCancels(Kind.LATE_CANCEL, from.atStartOfDay(), to.plusDays(1).atStartOfDay());
			missed.saveAll(noShows);
			missed.saveAll(lateCancels);
			missed.deleteOlderThan(LocalDate.now(zone).minusDays(400));
			save(PROBLEM_KEY, null);
			return null;
		} catch (SalonUltimateClient.LoginFailed e) {
			return failed("Salon Ultimate didn't accept the sign-in.");
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return failed("The pull was interrupted.");
		} catch (Exception e) {
			log.warn("Missed appointments pull for {} to {} failed", from, to, e);
			return failed("Couldn't read the appointment audit or books from Salon Ultimate.");
		}
	}

	private String failed(String problem) {
		save(PROBLEM_KEY, problem);
		return problem;
	}

	// ---- Reading Salon Ultimate's pages ----

	/**
	 * Cancellations on the Appointment Audits report made less than {@link #LATE_MINUTES}
	 * before the appointment, one per visit (a cut and color cancelled together count once).
	 * Columns: App Date, Who Booked, Client, Appointment Time, Provider, Service, Action, ...
	 */
	static List<MissedAppointment> lateCancellations(String html, Map<Long, String> staff) {
		record Key(long client, LocalDate date, LocalDateTime cancelledAt) {}
		Map<Key, List<String[]>> visits = new LinkedHashMap<>();
		Map<Key, Object[]> first = new HashMap<>();
		Matcher tr = TR.matcher(html);
		while (tr.find()) {
			List<String> raw = new ArrayList<>();
			Matcher td = TD.matcher(tr.group(1));
			while (td.find()) raw.add(td.group(1));
			if (raw.size() < 7) continue;
			Matcher c = CANCELLED.matcher(text(raw.get(6)));
			Matcher client = CLIENT.matcher(raw.get(2));
			if (!c.find() || !client.find()) continue;
			try {
				LocalDate date = LocalDate.parse(text(raw.get(0)), US_DATE);
				LocalTime time = clock(text(raw.get(3)).split("-")[0]);
				LocalDateTime cancelledAt = LocalDateTime.of(LocalDate.parse(c.group(1), US_DATE), clock(c.group(2)));
				Matcher emp = EMPLOYEE.matcher(raw.get(4));
				String stylist = emp.find() ? staff.get(Long.parseLong(emp.group(1))) : null;
				if (stylist == null) stylist = text(raw.get(4));
				boolean online = c.group(3) != null && c.group(3).trim().equalsIgnoreCase("WEBAPPT");
				Key key = new Key(Long.parseLong(client.group(1)), date, cancelledAt);
				visits.computeIfAbsent(key, k -> new ArrayList<>())
					.add(new String[] { time == null ? "" : time.toString(), stylist, text(raw.get(5)) });
				first.putIfAbsent(key, new Object[] { MyVisitsService.cleanName(text(raw.get(2))), online });
			} catch (DateTimeParseException | NumberFormatException e) {
				// A row the report shaped differently: skip it rather than guess.
			}
		}
		List<MissedAppointment> out = new ArrayList<>();
		for (var e : visits.entrySet()) {
			Key k = e.getKey();
			List<String[]> services = e.getValue();
			services.sort(Comparator.comparing((String[] s) -> s[0]));
			LocalTime start = services.get(0)[0].isEmpty() ? null : LocalTime.parse(services.get(0)[0]);
			LocalDateTime starts = k.date().atTime(start == null ? LocalTime.MIDNIGHT : start);
			int notice = (int) Duration.between(k.cancelledAt(), starts).toMinutes();
			if (notice >= LATE_MINUTES) continue;
			Object[] f = first.get(k);
			out.add(new MissedAppointment(Kind.LATE_CANCEL, k.client(), (String) f[0], k.date(), start,
				join(services, 1), join(services, 2), null, k.cancelledAt(), notice, (Boolean) f[1]));
		}
		return out;
	}

	/** Every visit on one day's appointment book (JSON), services of one visit together. */
	List<BookedVisit> bookedVisits(LocalDate day, String body) throws IOException {
		JsonNode list = json.readTree(body).path("response").path("appointments");
		if (!list.isArray()) throw new IOException("The appointment book came back in a shape the site doesn't know.");
		Map<String, List<JsonNode>> groups = new LinkedHashMap<>();
		for (JsonNode a : list) {
			if (a.path("isDeleted").asBoolean(false)) continue;
			long client = a.path("client").path("id").asLong(0);
			if (client <= 0) continue;   // time blocks and the like
			long group = a.path("appointmentGroupId").asLong(0);
			groups.computeIfAbsent(group != 0 ? "g" + group : "a" + a.path("id").asText(), k -> new ArrayList<>()).add(a);
		}
		List<BookedVisit> out = new ArrayList<>();
		for (List<JsonNode> g : groups.values()) {
			g.sort(Comparator.comparing((JsonNode a) -> a.path("fromTime").asText("")));
			JsonNode a = g.get(0);
			JsonNode client = a.path("client");
			String name = MyVisitsService.cleanName(client.path("fullName").asText(""));
			if (name.isEmpty()) name = MyVisitsService.cleanName(client.path("name").asText(""));
			Set<String> stylists = new LinkedHashSet<>();
			Set<String> services = new LinkedHashSet<>();
			BigDecimal value = BigDecimal.ZERO;
			boolean noShow = false, done = false;
			for (JsonNode s : g) {
				String st = MyVisitsService.cleanName(s.path("employee").path("fullName").asText(""));
				if (st.isEmpty()) st = MyVisitsService.cleanName(s.path("employee").path("name").asText(""));
				if (!st.isEmpty()) stylists.add(st.replaceAll("\\s+", " "));
				String sv = s.path("service").path("description").asText("").trim();
				if (!sv.isEmpty()) services.add(sv);
				if (s.path("price").isNumber()) value = value.add(s.path("price").decimalValue());
				noShow |= s.path("badgeData").path("isNoShow").asBoolean(false);
				done |= s.path("badgeData").path("isCashedOut").asBoolean(false);
			}
			LocalTime time = null;
			try {
				String from = a.path("fromTime").asText("");
				if (!from.isEmpty()) time = LocalTime.parse(from);
			} catch (DateTimeParseException e) {
				// leave the time off
			}
			out.add(new BookedVisit(client.path("id").asLong(), name.isEmpty() ? "Client " + client.path("id").asLong() : name,
				day, time, String.join(", ", stylists), String.join(", ", services), value, noShow, done));
		}
		return out;
	}

	private static String join(List<String[]> rows, int col) {
		Set<String> parts = new LinkedHashSet<>();
		for (String[] r : rows) if (r[col] != null && !r[col].isBlank()) parts.add(r[col].trim());
		return String.join(", ", parts);
	}

	private static LocalTime clock(String s) {
		String t = s.trim().toUpperCase(Locale.ROOT).replaceAll("(\\d)([AP]M)$", "$1 $2");
		if (t.isEmpty()) return null;
		return LocalTime.parse(t.replaceFirst("^0(\\d:)", "$1"), CLOCK);
	}

	private static String text(String fragment) {
		return fragment.replaceAll("<[^>]+>", "")
			.replace("&amp;", "&").replace("&nbsp;", " ").replace("&#39;", "'").replace("&#039;", "'")
			.replaceAll("\\s+", " ").trim();
	}

	private String setting(String key) {
		return settings.findById(key).map(AppSetting::getValue).orElse(null);
	}

	private void save(String key, String value) {
		if (value == null) settings.deleteById(key);
		else settings.save(new AppSetting(key, value));
	}
}
