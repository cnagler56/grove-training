package com.grove.Service;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.grove.Domain.User;

/**
 * How long a stylist's men's and women's cuts really take, next to the time Salon Ultimate books
 * for them, so the manager can tell whether that booked time should change. The real minutes come
 * from Salon Ultimate's "Employee Service Efficiency" report, the booked minutes from the Services
 * tab of the stylist's employee record there.
 */
@Service
public class HaircutTimesService {

	private static final Logger log = LoggerFactory.getLogger(HaircutTimesService.class);

	/** {@code actual} and {@code set} are minutes, null when Salon Ultimate has none. */
	public record Cut(String label, Integer actual, Integer set) {}

	/**
	 * {@code linked}: their account is matched to a Salon Ultimate name. {@code from}..{@code to}: the days
	 * the averages cover. {@code problem}: why there's nothing to show, null when all went well.
	 * {@code setProblem}: why the set times are missing when the averages came through.
	 */
	public record HaircutTimes(boolean linked, LocalDate from, LocalDate to, String problem, List<Cut> cuts, String setProblem) {}

	/** Long enough for a stylist to have done a fair number of each cut. */
	static final int WEEKS = 12;
	/** The label shown, then the service's name in Salon Ultimate. */
	private static final String[][] CUTS = { { "Men's cut", "Men's Cut" }, { "Women's cut", "Women's Cut" } };
	/** The report covers everyone at once and takes a while, so one pull serves every review for a few hours. */
	private static final long KEEP_HOURS = 6;

	private static final Pattern TR = Pattern.compile("<tr(?:\\s[^>]*)?>(.*?)</tr>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	private static final Pattern CELL = Pattern.compile("<t[dh][^>]*>(.*?)</t[dh]>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	private static final Pattern EMPLOYEE = Pattern.compile("displayEmployee\\((\\d+)\\)");
	private static final ObjectMapper JSON = new ObjectMapper();

	/** One stylist's column of the report: their Salon Ultimate id and average minutes by service. */
	record Column(long id, Map<String, Integer> minutes) {}

	private final SalonUltimateClient salonUltimate;
	private Map<String, Column> report;
	private LocalDate reportTo;
	private Instant reportAt;
	/** Each person's last good answer, so saving a meeting keeps what was on screen without asking Salon Ultimate again. */
	private final Map<Long, HaircutTimes> latest = new java.util.concurrent.ConcurrentHashMap<>();

	public HaircutTimesService(SalonUltimateClient salonUltimate) {
		this.salonUltimate = salonUltimate;
	}

	/** What was last shown for them, if it's from today; otherwise null. */
	HaircutTimes shownToday(User employee, LocalDate today) {
		HaircutTimes t = latest.get(employee.getUserId());
		return t != null && t.to().equals(today.minusDays(1)) ? t : null;
	}

	HaircutTimes forStylist(User employee, LocalDate today) {
		LocalDate to = today.minusDays(1);
		LocalDate from = to.minusDays(WEEKS * 7L - 1);
		String name = employee.getSalonUltimateName();
		if (name == null || name.isBlank()) return new HaircutTimes(false, from, to, null, List.of(), null);
		if (!salonUltimate.isConfigured()) return new HaircutTimes(true, from, to, "Salon Ultimate isn't connected.", List.of(), null);
		Column column;
		try {
			column = report(from, to).get(key(name));
		} catch (IOException e) {
			log.warn("Haircut times, efficiency report: {}", e.toString());
			return new HaircutTimes(true, from, to,
				"Couldn't get the Employee Service Efficiency report from Salon Ultimate (" + reason(e) + "). Try again in a few minutes.", List.of(), null);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return new HaircutTimes(true, from, to, "Couldn't get haircut times from Salon Ultimate just now.", List.of(), null);
		}
		// The averages are in hand; a failure here only leaves the set times blank.
		Map<String, Integer> set = Map.of();
		String setProblem = null;
		try {
			Long id = column != null ? Long.valueOf(column.id()) : employeeId(name);
			if (id != null) set = setMinutes(salonUltimate.employeeServices(id));
			else setProblem = "Couldn't find them in Salon Ultimate's employee list, so the set times are missing.";
		} catch (IOException e) {
			log.warn("Haircut times, employee services: {}", e.toString());
			setProblem = "Couldn't get their set times from Salon Ultimate (" + reason(e) + ").";
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			setProblem = "Couldn't get their set times from Salon Ultimate.";
		}
		List<Cut> cuts = new ArrayList<>();
		for (String[] cut : CUTS) {
			cuts.add(new Cut(cut[0], column == null ? null : column.minutes().get(key(cut[1])), set.get(key(cut[1]))));
		}
		HaircutTimes out = new HaircutTimes(true, from, to, null, cuts, setProblem);
		if (employee.getUserId() != null) latest.put(employee.getUserId(), out);
		return out;
	}

	/** A short reason to show: Salon Ultimate's answer, or what went wrong reaching it. */
	private static String reason(IOException e) {
		String m = e.getMessage();
		if (e instanceof java.net.http.HttpTimeoutException) return "it took too long to answer";
		return m == null || m.isBlank() ? e.getClass().getSimpleName() : m;
	}

	private synchronized Map<String, Column> report(LocalDate from, LocalDate to) throws IOException, InterruptedException {
		if (report == null || !to.equals(reportTo) || reportAt.isBefore(Instant.now().minus(KEEP_HOURS, ChronoUnit.HOURS))) {
			report = efficiency(salonUltimate.serviceEfficiency(from, to));
			reportTo = to;
			reportAt = Instant.now();
		}
		return report;
	}

	/** For a stylist with no services in the report: their id from Salon Ultimate's employee list. */
	private Long employeeId(String name) throws IOException, InterruptedException {
		return SalonClients.employees(salonUltimate.employeeList()).entrySet().stream()
			.filter(e -> key(e.getValue()).equals(key(name))).map(Map.Entry::getKey).findFirst().orElse(null);
	}

	/**
	 * The Employee Service Efficiency report, by stylist name: a header row of stylists (each a
	 * {@code displayEmployee(id)} link), then a row per service with each stylist's average minutes.
	 */
	static Map<String, Column> efficiency(String html) {
		Map<String, Column> out = new HashMap<>();
		List<Column> columns = new ArrayList<>();
		Matcher tr = TR.matcher(html);
		while (tr.find()) {
			List<String> cells = new ArrayList<>();
			Matcher c = CELL.matcher(tr.group(1));
			while (c.find()) cells.add(c.group(1));
			if (cells.size() < 2) continue;
			if (EMPLOYEE.matcher(tr.group(1)).find()) {
				columns.clear();
				for (String cell : cells.subList(1, cells.size())) {
					Matcher e = EMPLOYEE.matcher(cell);
					Column col = e.find() ? new Column(Long.parseLong(e.group(1)), new HashMap<>()) : null;
					columns.add(col);
					if (col != null) out.put(key(text(cell)), col);
				}
				continue;
			}
			String service = key(text(cells.get(0)));
			if (service.isEmpty()) continue;
			for (int i = 1; i < cells.size() && i - 1 < columns.size(); i++) {
				Column col = columns.get(i - 1);
				String value = text(cells.get(i));
				if (col != null && value.matches("\\d+")) col.minutes().put(service, Integer.valueOf(value));
			}
		}
		return out;
	}

	/**
	 * Booked minutes by service from a stylist's Services tab: their own time where one is set
	 * (an override), otherwise the salon's. Salon Ultimate keeps these in seconds.
	 */
	static Map<String, Integer> setMinutes(String json) throws IOException {
		JsonNode root = JSON.readTree(json).path("response");
		if (!root.path("services").isArray()) throw new IOException("The employee's services came back in a shape the site doesn't know.");
		Map<Long, Integer> own = new HashMap<>();
		for (JsonNode o : root.path("overrides")) {
			if (o.path("duration").isNumber()) own.put(o.path("serviceId").asLong(), o.path("duration").asInt());
		}
		Map<String, Integer> out = new HashMap<>();
		for (JsonNode s : root.path("services")) {
			Integer seconds = own.getOrDefault(s.path("serviceId").asLong(), s.path("duration").isNumber() ? s.path("duration").asInt() : null);
			if (seconds != null) out.putIfAbsent(key(s.path("name").asText("")), Math.round(seconds / 60f));
		}
		return out;
	}

	private static String text(String html) {
		return html.replaceAll("<[^>]*>", "").replace("&#039;", "'").replace("&#39;", "'").replace("&apos;", "'")
			.replace("&quot;", "\"").replace("&nbsp;", " ").replace("&amp;", "&").trim();
	}

	/** Names compared without case, extra spaces or curly apostrophes. */
	static String key(String s) {
		return s.replace('\u2019', '\'').trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
	}
}
