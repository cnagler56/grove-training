package com.grove.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Reads Salon Ultimate's client search, employee list and "Service History By Date"
 * report, to put names to kiosk phone numbers and count check-ins by stylist.
 */
public final class SalonClients {

	private static final ObjectMapper JSON = new ObjectMapper();
	private static final Pattern TR = Pattern.compile("<tr(?:\\s[^>]*)?>(.*?)</tr>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	private static final Pattern CLIENT = Pattern.compile("displayClient\\((\\d+)\\)");
	private static final Pattern EMPLOYEE = Pattern.compile("displayEmployee\\((\\d+)\\)");

	private SalonClients() {}

	/** One of a client's phone numbers: "Cell", "Home" or "Work", and its 10 digits. */
	public record Phone(String kind, String digits) {}

	/** A client from the search. */
	public record Match(long id, String name, List<Phone> phones) {}

	/** One service on the day's Service History: who it was for, and who did it. */
	record Line(long clientId, long employeeId) {}

	/** One stylist's clients that day (or over a range), and how many of them used the kiosk. */
	public record StylistCount(String stylist, int clients, int checkedIn) {}

	/** The store's clients from a search (not deleted ones). */
	static List<Match> matches(String json) throws IOException {
		JsonNode list = JSON.readTree(json).path("response").path("storeClients").path("response");
		if (!list.isArray()) throw new IOException("The client search came back in a shape the site doesn't know.");
		List<Match> out = new ArrayList<>();
		for (JsonNode c : list) {
			if (c.path("isDeleted").asBoolean(false) || !c.path("id").canConvertToLong()) continue;
			JsonNode p = c.path("phoneNumbers");
			List<Phone> phones = new ArrayList<>();
			phone(phones, "Cell", p.path("cellPhone"));
			phone(phones, "Home", p.path("homePhone"));
			phone(phones, "Work", p.path("workPhone"));
			out.add(new Match(c.path("id").asLong(), MyVisitsService.cleanName(c.path("name").asText("")), phones));
		}
		return out;
	}

	private static void phone(List<Phone> phones, String kind, JsonNode n) {
		if (n.isMissingNode() || n.isNull()) return;
		String digits = tenDigits(n.asText(""));
		if (digits != null && phones.stream().noneMatch(p -> p.digits().equals(digits))) phones.add(new Phone(kind, digits));
	}

	/** The search's clients that have this exact number (the search matches the start of it). */
	static List<Match> withPhone(String json, String digits) throws IOException {
		return matches(json).stream().filter(m -> m.phones().stream().anyMatch(p -> p.digits().equals(digits))).toList();
	}

	/** A US number's 10 digits (a leading 1 dropped), or null. */
	static String tenDigits(String s) {
		if (s == null) return null;
		String d = s.replaceAll("\\D", "");
		if (d.length() == 11 && d.startsWith("1")) d = d.substring(1);
		return d.length() == 10 ? d : null;
	}

	/** Employee ids to names ("Ava Stone"), past employees included. */
	static Map<Long, String> employees(String json) throws IOException {
		JsonNode list = JSON.readTree(json).path("response");
		if (!list.isArray()) throw new IOException("The employee list came back in a shape the site doesn't know.");
		Map<Long, String> out = new HashMap<>();
		for (JsonNode e : list) {
			if (!e.path("id").canConvertToLong()) continue;
			String name = MyVisitsService.cleanName(e.path("fullName").asText(""));
			if (name.isEmpty()) name = MyVisitsService.cleanName(e.path("name").asText(""));
			if (!name.isEmpty()) out.put(e.path("id").asLong(), name.replaceAll("\\s+", " "));
		}
		return out;
	}

	/** Every service row on the Service History report: rows that name both a client and an employee. */
	static List<Line> serviceLines(String html) {
		List<Line> out = new ArrayList<>();
		Matcher tr = TR.matcher(html);
		while (tr.find()) {
			Matcher c = CLIENT.matcher(tr.group(1));
			Matcher e = EMPLOYEE.matcher(tr.group(1));
			if (c.find() && e.find()) out.add(new Line(Long.parseLong(c.group(1)), Long.parseLong(e.group(1))));
		}
		return out;
	}

	/**
	 * Each stylist's different clients and how many of them are in {@code checkedIn}
	 * (the clients whose phone number used the kiosk). A client two stylists worked on
	 * counts for both. Most clients first.
	 */
	static List<StylistCount> byStylist(List<Line> lines, Map<Long, String> names, Set<Long> checkedIn) {
		Map<Long, Set<Long>> clients = new LinkedHashMap<>();
		for (Line l : lines) clients.computeIfAbsent(l.employeeId(), k -> new HashSet<>()).add(l.clientId());
		List<StylistCount> out = new ArrayList<>();
		clients.forEach((employee, set) -> out.add(new StylistCount(
			names.getOrDefault(employee, "Employee " + employee), set.size(),
			(int) set.stream().filter(checkedIn::contains).count())));
		out.sort(Comparator.comparingInt(StylistCount::clients).reversed().thenComparing(StylistCount::stylist));
		return out;
	}
}
