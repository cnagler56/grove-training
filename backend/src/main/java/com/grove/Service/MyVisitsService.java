package com.grove.Service;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.grove.Domain.AppSetting;
import com.grove.Domain.User;
import com.grove.Repository.AppSettingRepository;

/**
 * An owner's own visits to the salon as a client, from her client record in Salon
 * Ultimate: every service with its date and stylist, and the stylists' formula notes
 * from that day. The client record is found by her name once and remembered.
 * Read only, and kept for a while, so opening the page doesn't pull it each time.
 */
@Service
public class MyVisitsService {

	private static final Logger log = LoggerFactory.getLogger(MyVisitsService.class);
	/** How long a pull is reused. Her history only changes when she has a visit. */
	static final Duration FRESH = Duration.ofHours(12);
	/** "Pull again" twice in a row reuses the first pull. */
	static final Duration MIN_GAP = Duration.ofMinutes(1);
	/** app_settings key + user id = "clientId|name" of the Salon Ultimate client picked for that owner. */
	static final String KEY_PREFIX = "myVisits.client.";

	public enum Status { OK, NOT_SET_UP, NOT_FOUND, CHOOSE, FAILED }

	/** A Salon Ultimate client that could be her. */
	public record Match(long clientId, String name, String email, String phone) {}

	public record ServiceLine(String service, String stylist) {}

	/** One day at the salon: what was done, by whom, and the formula notes from that day. */
	public record Visit(LocalDate date, List<ServiceLine> services, List<String> notes) {}

	/** One kind of service in the last year: when it was last done and how far apart they usually are. */
	public record ServiceSummary(String service, LocalDate lastDate, String lastStylist, int times, Integer usualDays,
		LocalDate nextAbout) {}

	/**
	 * The page. {@code status} OK: the rest is filled in. CHOOSE: {@code matches} are the
	 * clients that could be her. NOT_FOUND / NOT_SET_UP / FAILED: {@code problem} says why.
	 * {@code lastVisit} is the latest visit ever, even if it's older than a year.
	 */
	public record MyVisits(Status status, String problem, String searchedName, Long clientId, String clientName,
		List<Match> matches, LocalDate from, LocalDate to, Visit lastVisit, Integer usualDays, LocalDate nextAbout,
		List<ServiceSummary> services, List<Visit> visits, Instant pulledAt) {

		static MyVisits problem(Status status, String problem, String searchedName, List<Match> matches) {
			return new MyVisits(status, problem, searchedName, null, null, matches, null, null, null, null, null,
				List.of(), List.of(), null);
		}
	}

	private record Cached(MyVisits view, Instant at) {}

	private final SalonUltimateClient salonUltimate;
	private final AppSettingRepository settings;
	private final ObjectMapper json = new ObjectMapper();
	private final ZoneId zone;
	private final Map<Long, Cached> cache = new ConcurrentHashMap<>();

	public MyVisitsService(SalonUltimateClient salonUltimate, AppSettingRepository settings,
			@Value("${app.time-zone:America/Chicago}") String zone) {
		this.salonUltimate = salonUltimate;
		this.settings = settings;
		this.zone = ZoneId.of(zone);
	}

	/** The owner's visits. {@code refresh} pulls again even if a recent pull is kept. */
	public MyVisits mine(User owner, boolean refresh) {
		if (!salonUltimate.isConfigured()) {
			return MyVisits.problem(Status.NOT_SET_UP, "Salon Ultimate sign-in isn't set up on the server.", null, List.of());
		}
		Cached c = cache.get(owner.getUserId());
		if (c != null) {
			Duration age = Duration.between(c.at(), Instant.now());
			if (age.compareTo(refresh ? MIN_GAP : FRESH) < 0) return c.view();
		}

		Match client = savedClient(owner.getUserId());
		if (client == null) {
			String name = searchName(owner);
			if (name.isEmpty()) {
				return MyVisits.problem(Status.NOT_FOUND, "Your account has no name to look up in Salon Ultimate.", name, List.of());
			}
			List<Match> found;
			try {
				found = parseSearch(salonUltimate.clientSearch(name));
			} catch (Exception e) {
				return MyVisits.problem(Status.FAILED, failure(e, "Couldn't search Salon Ultimate's clients."), name, List.of());
			}
			client = pick(found, name, owner.getEmail());
			if (client == null) {
				List<Match> close = found.stream().filter(m -> same(m.name(), name)).toList();
				if (found.isEmpty()) {
					return MyVisits.problem(Status.NOT_FOUND, "No client in Salon Ultimate is named " + name + ".", name, List.of());
				}
				return MyVisits.problem(Status.CHOOSE, null, name, close.isEmpty() ? found : close);
			}
			save(owner.getUserId(), client);
		}

		MyVisits view;
		try {
			SalonUltimateClient.ClientHistory h = salonUltimate.clientHistory(client.clientId());
			view = build(client, h.history(), h.formulas(), LocalDate.now(zone), Instant.now());
		} catch (Exception e) {
			// Keep showing the last good pull rather than nothing.
			if (c != null) return c.view();
			return new MyVisits(Status.FAILED, failure(e, "Couldn't read your history from Salon Ultimate."), null,
				client.clientId(), client.name(), List.of(), null, null, null, null, null, List.of(), List.of(), null);
		}
		if (view.status() == Status.OK) cache.put(owner.getUserId(), new Cached(view, Instant.now()));
		else if (c != null) return c.view();
		return view;
	}

	/** Clients in Salon Ultimate whose name starts with {@code name}, for picking a different one. */
	public List<Match> search(String name) {
		String n = name == null ? "" : name.trim();
		if (n.length() < 2) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Type at least two letters of the name");
		if (!salonUltimate.isConfigured()) {
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Salon Ultimate sign-in isn't set up on the server.");
		}
		try {
			return parseSearch(salonUltimate.clientSearch(n));
		} catch (Exception e) {
			throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, failure(e, "Couldn't search Salon Ultimate's clients."));
		}
	}

	/** Remember which Salon Ultimate client is this owner, then show that client's visits. */
	public MyVisits choose(User owner, Long clientId, String name) {
		if (clientId == null || clientId <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Pick a client");
		String clean = name == null ? "" : name.trim();
		if (clean.length() > 200) clean = clean.substring(0, 200);
		save(owner.getUserId(), new Match(clientId, clean, null, null));
		cache.remove(owner.getUserId());
		return mine(owner, false);
	}

	// ---- Finding her client record ----

	/** Her Salon Ultimate name if a manager linked one, otherwise her name on this site. */
	static String searchName(User owner) {
		String linked = owner.getSalonUltimateName();
		if (linked != null && !linked.isBlank()) return linked.trim();
		String first = owner.getFirstName() == null ? "" : owner.getFirstName().trim();
		String last = owner.getLastName() == null ? "" : owner.getLastName().trim();
		return (first + " " + last).trim();
	}

	/** The one client that's her: the only exact name match, or among several, the one with her email. */
	static Match pick(List<Match> found, String name, String email) {
		List<Match> exact = found.stream().filter(m -> same(m.name(), name)).toList();
		if (exact.size() == 1) return exact.get(0);
		if (exact.size() > 1 && email != null) {
			List<Match> byEmail = exact.stream().filter(m -> m.email() != null && m.email().equalsIgnoreCase(email.trim())).toList();
			if (byEmail.size() == 1) return byEmail.get(0);
		}
		return null;
	}

	private static boolean same(String a, String b) {
		return norm(a).equals(norm(b));
	}

	private static String norm(String s) {
		return cleanName(s).toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
	}

	/** The store's clients from a search (not deleted ones, and not other stores' copies). */
	List<Match> parseSearch(String body) throws IOException {
		JsonNode list = json.readTree(body).path("response").path("storeClients").path("response");
		if (!list.isArray()) throw new IOException("The client search came back in a shape the site doesn't know.");
		List<Match> out = new ArrayList<>();
		for (JsonNode c : list) {
			if (c.path("isDeleted").asBoolean(false) || !c.path("id").canConvertToLong()) continue;
			JsonNode phones = c.path("phoneNumbers");
			String phone = text(phones.path("cellPhone"));
			if (phone == null) phone = text(phones.path("homePhone"));
			if (phone == null) phone = text(phones.path("workPhone"));
			out.add(new Match(c.path("id").asLong(), cleanName(c.path("name").asText("")), text(c.path("email")), phone));
		}
		return out;
	}

	private Match savedClient(Long userId) {
		return settings.findById(KEY_PREFIX + userId).map(s -> {
			String[] parts = s.getValue().split("\\|", 2);
			try {
				return new Match(Long.parseLong(parts[0].trim()), parts.length > 1 ? parts[1] : "", null, null);
			} catch (NumberFormatException e) {
				return null;
			}
		}).orElse(null);
	}

	private void save(Long userId, Match client) {
		settings.save(new AppSetting(KEY_PREFIX + userId, client.clientId() + "|" + client.name()));
	}

	// ---- Reading the history ----

	/** The page from a client's History and Formulas JSON. */
	MyVisits build(Match client, String historyBody, String formulasBody, LocalDate today, Instant pulledAt) throws IOException {
		JsonNode history = json.readTree(historyBody).path("response");
		JsonNode services = history.path("services");
		if (!services.isArray()) {
			return new MyVisits(Status.FAILED, "Your history came back in a shape the site doesn't know.", null,
				client.clientId(), client.name(), List.of(), null, null, null, null, null, List.of(), List.of(), null);
		}
		Set<String> voided = new HashSet<>();
		for (JsonNode v : history.path("voided")) voided.add(v.path("txnId").asText(""));

		// Every day she came in, newest first, with what was done.
		TreeMap<LocalDate, List<ServiceLine>> days = new TreeMap<>(Comparator.reverseOrder());
		for (JsonNode s : services) {
			LocalDate date = date(s.path("date"));
			if (date == null || voided.contains(s.path("txnId").asText("-"))) continue;
			String service = text(s.path("service"));
			if (service == null) continue;
			days.computeIfAbsent(date, d -> new ArrayList<>()).add(new ServiceLine(service, cleanName(s.path("employee").asText(""))));
		}

		// Formula notes go with the visit on the same day; a note on a day with no services still shows.
		Map<LocalDate, List<String>> notes = new LinkedHashMap<>();
		Map<LocalDate, String> noteStylist = new LinkedHashMap<>();
		// The notes are extra: if they can't be read, the visits still show.
		JsonNode formulas = null;
		try {
			if (formulasBody != null) formulas = json.readTree(formulasBody).path("response");
		} catch (IOException e) {
			log.warn("My visits: formula notes couldn't be read", e);
		}
		if (formulas != null && formulas.isArray()) {
			for (JsonNode f : formulas) {
				LocalDate date = date(f.path("date"));
				String note = text(f.path("notes"));
				if (date == null || note == null || f.path("isDeleted").asBoolean(false)) continue;
				notes.computeIfAbsent(date, d -> new ArrayList<>()).add(note.replace("\r\n", "\n").replace('\r', '\n').strip());
				noteStylist.putIfAbsent(date, cleanName(f.path("stylistName").asText("")));
				days.computeIfAbsent(date, d -> new ArrayList<>());
			}
		}

		List<Visit> all = new ArrayList<>();
		for (var e : days.entrySet()) {
			List<ServiceLine> lines = e.getValue();
			// A note-only day shows who wrote it.
			if (lines.isEmpty() && !noteStylist.getOrDefault(e.getKey(), "").isEmpty()) {
				lines = List.of(new ServiceLine("Notes only", noteStylist.get(e.getKey())));
			}
			all.add(new Visit(e.getKey(), lines, notes.getOrDefault(e.getKey(), List.of())));
		}

		LocalDate from = today.minusYears(1);
		List<Visit> year = all.stream().filter(v -> !v.date().isBefore(from) && !v.date().isAfter(today)).toList();
		Visit last = all.stream().filter(v -> !v.date().isAfter(today)).findFirst().orElse(null);

		Integer usual = usualDays(year.stream().map(Visit::date).toList());
		LocalDate nextAbout = last != null && usual != null ? last.date().plusDays(usual) : null;

		return new MyVisits(Status.OK, null, null, client.clientId(), client.name(), List.of(), from, today, last, usual,
			nextAbout, summaries(year), year, pulledAt);
	}

	/** Each service done in the year, the most recently done first. */
	private static List<ServiceSummary> summaries(List<Visit> year) {
		// Visits are newest first, so the first time a service is seen is its latest.
		Map<String, List<LocalDate>> dates = new LinkedHashMap<>();
		Map<String, String> lastBy = new LinkedHashMap<>();
		Map<String, String> label = new LinkedHashMap<>();
		for (Visit v : year) {
			for (ServiceLine s : v.services()) {
				if (s.service().equals("Notes only")) continue;
				String key = s.service().toLowerCase(Locale.ROOT);
				label.putIfAbsent(key, s.service());
				lastBy.putIfAbsent(key, s.stylist());
				List<LocalDate> d = dates.computeIfAbsent(key, k -> new ArrayList<>());
				if (!d.contains(v.date())) d.add(v.date());
			}
		}
		List<ServiceSummary> out = new ArrayList<>();
		for (var e : dates.entrySet()) {
			LocalDate lastDate = e.getValue().get(0);
			Integer usual = usualDays(e.getValue());
			out.add(new ServiceSummary(label.get(e.getKey()), lastDate, lastBy.get(e.getKey()), e.getValue().size(), usual,
				usual == null ? null : lastDate.plusDays(usual)));
		}
		return out;
	}

	/** The average number of days between visits on these dates; null with fewer than two. */
	static Integer usualDays(List<LocalDate> dates) {
		List<LocalDate> sorted = new ArrayList<>(new LinkedHashSet<>(dates));
		if (sorted.size() < 2) return null;
		sorted.sort(null);
		long span = ChronoUnit.DAYS.between(sorted.get(0), sorted.get(sorted.size() - 1));
		return (int) Math.round(span / (double) (sorted.size() - 1));
	}

	/** "2026-10-15T00:00:00" -> 2026-10-15. */
	private static LocalDate date(JsonNode n) {
		String s = n.asText("");
		if (s.length() < 10) return null;
		try {
			return LocalDate.parse(s.substring(0, 10));
		} catch (RuntimeException e) {
			return null;
		}
	}

	private static String text(JsonNode n) {
		if (n == null || n.isNull() || n.isMissingNode()) return null;
		String s = n.asText("").strip();
		return s.isEmpty() ? null : s;
	}

	/** Salon Ultimate puts "_" where a last name is missing ("House _"). */
	static String cleanName(String s) {
		if (s == null) return "";
		return s.strip().replaceAll("(\\s+_+)+$", "").strip();
	}

	private static String failure(Exception e, String fallback) {
		if (e instanceof SalonUltimateClient.LoginFailed) return "Salon Ultimate didn't accept the sign-in.";
		if (e instanceof InterruptedException) {
			Thread.currentThread().interrupt();
			return "The pull was interrupted.";
		}
		log.warn("My visits: {}", fallback, e);
		return fallback;
	}
}
