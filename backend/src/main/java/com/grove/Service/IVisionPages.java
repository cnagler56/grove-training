package com.grove.Service;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.MonthDay;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Reads iVision Mobile's pages and JSON. Kept apart from {@link IVisionClient} so each
 * piece can be tested with made-up pages. Anything missing reads as null rather than
 * failing, so one changed number doesn't take down the rest.
 */
public final class IVisionPages {

	private IVisionPages() {}

	private static final ObjectMapper JSON = new ObjectMapper();

	// ---- signing in and ids ----

	/** iVision answers a refused sign-in with the sign-in form again. */
	static boolean isSignInPage(String html) {
		return html == null || Pattern.compile("type=[\"']?password", Pattern.CASE_INSENSITIVE).matcher(html).find();
	}

	/** The account id, from the gateway page's example address. */
	static String userGuid(String html) {
		Matcher m = Pattern.compile("kiosk_data\\.asp\\?user_guid=(\\{[0-9A-Fa-f-]{36}\\})").matcher(html == null ? "" : html);
		return m.find() ? m.group(1) : null;
	}

	/**
	 * The kiosk's id from the Kiosk Summary picker: the one named {@code name}, else the
	 * first that isn't an event kiosk.
	 */
	static String kioskGuid(String html, String name) {
		if (html == null) return null;
		Matcher select = Pattern.compile("<select[^>]*name=[\"']?kiosk[\"' ][^>]*>(.*?)</select>",
			Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(html);
		if (!select.find()) return null;
		Matcher option = Pattern.compile("<option[^>]*value=[\"']?(\\{[0-9A-Fa-f-]{36}\\})[\"']?[^>]*>([^<]*)",
			Pattern.CASE_INSENSITIVE).matcher(select.group(1));
		String fallback = null;
		while (option.find()) {
			String label = text(option.group(2));
			if (name != null && label.equalsIgnoreCase(name.trim())) return option.group(1);
			if (fallback == null && !label.toLowerCase(Locale.US).contains("event")) fallback = option.group(1);
		}
		return fallback;
	}

	// ---- kiosk entries (JSON gateway) ----

	/** One kiosk entry: who (their phone) and when, on the salon's clock. */
	public record Entry(String mobile, LocalDateTime at) {}

	private static final DateTimeFormatter GATEWAY_TIME = DateTimeFormatter.ofPattern("M/d/yyyy h:mm:ss a", Locale.US);

	/**
	 * The gateway's {@code {"checkins":[{"mobile":..., "date_in":"12/14/2026 9:51:04 AM"}]}},
	 * its times moved from iVision's clock ({@code from}) to the salon's ({@code to}).
	 */
	static List<Entry> entries(String json, ZoneId from, ZoneId to) throws IOException {
		List<Entry> out = new ArrayList<>();
		if (json == null || json.isBlank()) return out;
		String body = json.trim();
		if (!body.startsWith("{")) throw new IOException("iVision's kiosk data wasn't readable: " + abbreviate(body));
		JsonNode list = JSON.readTree(body).path("checkins");
		for (JsonNode c : list) {
			String mobile = digits(c.path("mobile").asText(""));
			String when = c.path("date_in").asText("").trim();
			if (mobile.isEmpty() || when.isEmpty()) continue;
			try {
				LocalDateTime there = LocalDateTime.parse(when.replaceAll("\\s+", " "), GATEWAY_TIME);
				out.add(new Entry(mobile, there.atZone(from).withZoneSameInstant(to).toLocalDateTime()));
			} catch (RuntimeException e) {
				// A time we can't read is left out rather than guessed.
			}
		}
		return out;
	}

	// ---- the dashboard ----

	/** One slice of a delivery or failure breakdown, e.g. "Rejected", 194. */
	public record Slice(String label, int count) {}

	public record Dashboard(Integer supportedContacts, Integer joinedLast30Days, Integer couponsIssuedLast30Days,
		Integer couponsRedeemedLast30Days, Integer sentThisMonth, Integer failedThisMonth, List<Slice> delivery,
		List<Slice> failures) {}

	static Dashboard dashboard(String html) {
		String t = text(html);
		return new Dashboard(
			number(t, "Total Supported Contacts\\s+([\\d,]+)"),
			number(t, "Joined Last 30 Days\\s+([\\d,]+)"),
			number(t, "Coupons Issued Last 30 Days\\s+([\\d,]+)"),
			number(t, "Redeemed Last 30 Days\\s+([\\d,]+)"),
			number(t, "([\\d,]+)\\s+Sent This Month"),
			number(t, "([\\d,]+)\\s+Failed Messages"),
			pie(html, 0), pie(html, 1));
	}

	/** {@code var piedata_N = [{label:"<div> 91% - Delivered (4667)</div>", ...}, ...];} */
	private static List<Slice> pie(String html, int n) {
		List<Slice> out = new ArrayList<>();
		Matcher block = Pattern.compile("piedata_" + n + "\\s*=\\s*\\[(.*?)\\];", Pattern.DOTALL).matcher(html == null ? "" : html);
		if (!block.find()) return out;
		Matcher item = Pattern.compile("label\\s*:\\s*\"(.*?)\"\\s*,").matcher(block.group(1));
		while (item.find()) {
			Matcher m = Pattern.compile("-\\s*(.+?)\\s*\\(([\\d,]+)\\)\\s*$").matcher(text(item.group(1)));
			if (m.find()) out.add(new Slice(m.group(1), Integer.parseInt(m.group(2).replace(",", ""))));
		}
		return out;
	}

	// ---- coupons ----

	public record CouponNumbers(String id, String name, int issued, int issuedViewed, int issuedRedeemed, int viewed,
		int redeemed, int expired) {}

	/** Coupon names by id, from the Coupon Summary table's rows ({@code <tr id="{id}"><td><a>name</a>}). */
	static Map<String, String> couponNames(String html) {
		Map<String, String> out = new LinkedHashMap<>();
		Matcher m = Pattern.compile("<tr[^>]*id=[\"'](\\{[0-9A-Fa-f-]{36}\\})[\"'][^>]*>\\s*<td[^>]*>\\s*<a[^>]*>(.*?)</a>",
			Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(html == null ? "" : html);
		while (m.find()) out.put(m.group(1).toUpperCase(Locale.US), text(m.group(2)));
		return out;
	}

	/**
	 * The Coupon Summary's numbers: {@code {"nums":{"{id}":{"issued":23,"issued_viewed":5,...}}}}.
	 * Issued, issued-and-viewed, issued-and-redeemed count coupons sent in the range; viewed and
	 * redeemed count views and redemptions in the range of any coupon, whenever it was sent.
	 */
	static List<CouponNumbers> couponNumbers(String json, Map<String, String> names) throws IOException {
		List<CouponNumbers> out = new ArrayList<>();
		if (json == null || !json.trim().startsWith("{")) throw new IOException("iVision's coupon numbers weren't readable");
		JsonNode nums = JSON.readTree(json.trim()).path("nums");
		var fields = nums.fields();
		while (fields.hasNext()) {
			var e = fields.next();
			String id = e.getKey().toUpperCase(Locale.US);
			JsonNode n = e.getValue();
			out.add(new CouponNumbers(id, names.getOrDefault(id, "A coupon no longer listed"),
				n.path("issued").asInt(0), n.path("issued_viewed").asInt(0), n.path("issued_redeemed").asInt(0),
				n.path("viewed").asInt(0), n.path("redeemed").asInt(0), n.path("expired").asInt(0)));
		}
		return out;
	}

	// ---- the Mobile Summary report ----

	public record ListChange(Integer added, Integer removed, Integer sent) {}

	static ListChange mobileSummary(String html) {
		String t = text(html);
		return new ListChange(number(t, "New Contacts Added:\\s*([\\d,]+)"), number(t, "Contacts Removed:\\s*([\\d,]+)"),
			number(t, "Total Messages Sent:\\s*([\\d,]+)"));
	}

	// ---- one client ----

	/** A client's kiosk totals; dates the report leaves blank are null. */
	public record ClientTotals(LocalDateTime joined, LocalDateTime lastCheckIn, Integer rewards, LocalDateTime lastReward,
		LocalDateTime lastRedemption, Integer redemptions) {}

	/** One kiosk entry for a client, newest first, in words. */
	public record ClientEntry(LocalDateTime at, String what) {}

	/** The Kiosk Check-Ins row for {@code mobile}, or null when the kiosk has never seen that number. */
	static ClientTotals clientTotals(String html, String mobile, LocalDate today) {
		List<List<String>> rows = table(html, "JOINED");
		if (rows.isEmpty()) return null;
		List<String> head = rows.get(0).stream().map(h -> h.toUpperCase(Locale.US).replaceAll("[^A-Z]", "")).toList();
		for (List<String> row : rows.subList(1, rows.size())) {
			if (row.size() < 3 || row.size() > head.size()) continue;
			// Lined up from the right: the header row can carry the pager's text in front.
			int shift = head.size() - row.size();
			Map<String, String> cell = new LinkedHashMap<>();
			for (int i = 0; i < row.size(); i++) cell.put(head.get(i + shift), row.get(i));
			if (!digits(cell.getOrDefault("MOBILE", "")).endsWith(mobile)) continue;
			return new ClientTotals(when(cell.get("DATEJOINED"), today), when(cell.get("LASTCHECKIN"), today),
				count(cell.get("TOTALREWARDS")), when(cell.get("LASTREWARD"), today), when(cell.get("LASTREDEMPTION"), today),
				count(cell.get("TOTALREDEMPTIONS")));
		}
		return null;
	}

	/**
	 * The Kiosk Submission Log: Kiosk | Option | Mobile | Actions | Data 1-3 | Date, newest first.
	 * Its dates have no year ("12/14 12:55p (CT)"), so the year steps back each time the list
	 * goes back past January.
	 */
	static List<ClientEntry> clientEntries(String html, LocalDate today) {
		List<ClientEntry> out = new ArrayList<>();
		List<List<String>> rows = table(html, "Data 1");
		int year = today.getYear();
		MonthDay last = MonthDay.from(today);
		for (List<String> row : rows.subList(Math.min(1, rows.size()), rows.size())) {
			if (row.size() < 5) continue;
			String what = describe(row.get(3));
			if (what == null) continue;
			Matcher m = Pattern.compile("(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}))?\\s+(\\d{1,2}):(\\d{2})\\s*([ap])", Pattern.CASE_INSENSITIVE)
				.matcher(row.get(row.size() - 1));
			if (!m.find()) continue;
			MonthDay md = MonthDay.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
			if (m.group(3) != null) {
				year = Integer.parseInt(m.group(3));
			} else if (md.isAfter(last)) {
				year--;
			}
			last = md;
			out.add(new ClientEntry(md.atYear(year).atTime(time(m.group(4), m.group(5), m.group(6))), what));
		}
		return out;
	}

	/** The kiosk's wording, shortened. Null for entries that aren't a visit (a Facebook like). */
	static String describe(String action) {
		String a = action.toLowerCase(Locale.US);
		if (a.contains("facebook")) return null;
		if (a.contains("exceeded")) return "Checked in again the same day (not counted)";
		if (a.contains("redeemed")) return "Redeemed a coupon";
		if (a.contains("joins")) return "Joined the loyalty program";
		if (a.contains("goal reached")) return "Checked in and earned a reward";
		if (a.contains("goal not reached") || a.contains("check in")) return "Checked in";
		String plain = action.replaceAll("^\\s*-\\s*", "").replace("Kiosk entry processed - ", "").trim();
		return plain.isEmpty() ? null : plain;
	}

	// ---- helpers ----

	/**
	 * The rows of the innermost table holding {@code header}, each as its cells' text, header row
	 * first. iVision nests its filter form in tables, so this starts at the row holding the header.
	 */
	static List<List<String>> table(String html, String header) {
		List<List<String>> rows = new ArrayList<>();
		if (html == null) return rows;
		String h = stripScripts(html);
		int at = h.toLowerCase(Locale.US).lastIndexOf(header.toLowerCase(Locale.US));
		if (at < 0) return rows;
		int start = h.toLowerCase(Locale.US).lastIndexOf("<tr", at);
		int end = h.toLowerCase(Locale.US).indexOf("</table", at);
		if (start < 0) return rows;
		String body = h.substring(start, end < 0 ? h.length() : end);
		Matcher tr = Pattern.compile("<tr(?:\\s[^>]*)?>(.*?)(?=<tr(?:\\s[^>]*)?>|$)", Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(body);
		while (tr.find()) {
			List<String> cells = new ArrayList<>();
			Matcher td = Pattern.compile("<t[dh](?:\\s[^>]*)?>(.*?)(?=<t[dh](?:\\s[^>]*)?>|</tr|$)", Pattern.CASE_INSENSITIVE | Pattern.DOTALL)
				.matcher(tr.group(1));
			while (td.find()) cells.add(text(td.group(1)));
			if (!cells.isEmpty()) rows.add(cells);
		}
		return rows;
	}

	/** "1/29/2024 5:03p (CT)" or "12/14 12:55p (CT)" (this year, or last year if that's ahead). */
	static LocalDateTime when(String s, LocalDate today) {
		if (s == null) return null;
		Matcher m = Pattern.compile("(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}))?\\s+(\\d{1,2}):(\\d{2})\\s*([ap])", Pattern.CASE_INSENSITIVE).matcher(s);
		if (!m.find()) return null;
		int month = Integer.parseInt(m.group(1));
		int day = Integer.parseInt(m.group(2));
		int year = m.group(3) != null ? Integer.parseInt(m.group(3)) : today.getYear();
		LocalDate date = LocalDate.of(year, month, day);
		if (m.group(3) == null && date.isAfter(today)) date = date.minusYears(1);
		return date.atTime(time(m.group(4), m.group(5), m.group(6)));
	}

	private static LocalTime time(String hour, String minute, String ampm) {
		int h = Integer.parseInt(hour) % 12;
		if (ampm.equalsIgnoreCase("p")) h += 12;
		return LocalTime.of(h, Integer.parseInt(minute));
	}

	private static Integer count(String s) {
		if (s == null) return null;
		String d = s.replace(",", "").trim();
		return d.matches("\\d+") ? Integer.valueOf(d) : null;
	}

	private static Integer number(String text, String regex) {
		Matcher m = Pattern.compile(regex, Pattern.CASE_INSENSITIVE).matcher(text);
		return m.find() ? Integer.valueOf(m.group(1).replace(",", "")) : null;
	}

	static String digits(String s) {
		String d = s == null ? "" : s.replaceAll("\\D", "");
		return d.length() == 11 && d.startsWith("1") ? d.substring(1) : d;
	}

	private static String stripScripts(String html) {
		return html.replaceAll("(?is)<script[^>]*>.*?</script>", " ").replaceAll("(?is)<style[^>]*>.*?</style>", " ");
	}

	/** A page's words: no scripts or tags, entities decoded, spaces collapsed. */
	static String text(String html) {
		if (html == null) return "";
		return stripScripts(html)
			.replaceAll("<[^>]+>", " ")
			.replace("&nbsp;", " ").replace("&amp;", "&").replace("&#39;", "'").replace("&quot;", "\"")
			.replace("&lt;", "<").replace("&gt;", ">").replace("&times;", " ").replace("&minus;", " ")
			.replaceAll("\\s+", " ").trim();
	}

	private static String abbreviate(String s) {
		String t = text(s);
		return t.length() > 120 ? t.substring(0, 120) + "..." : t;
	}
}
