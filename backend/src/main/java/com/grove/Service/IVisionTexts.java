package com.grove.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.grove.Service.IVisionPages.Entry;

/**
 * Reads iVision's Sent Log and groups the texts into campaigns (the same message sent to
 * many people, a broadcast or an automatic text such as a birthday coupon), then follows
 * each campaign's people to the kiosk: who came back, who redeemed a coupon, who opted out.
 */
public final class IVisionTexts {

	private IVisionTexts() {}

	/** Days after a text that a kiosk check-in counts as coming back. */
	public static final int CAME_BACK_DAYS = 14;
	/** Days after a text that a kiosk coupon redemption counts. */
	public static final int REDEEMED_DAYS = 30;
	/** Days after a text that an opt-out counts against it. */
	public static final int OPTED_OUT_DAYS = 3;

	private static final Pattern PAGER = Pattern.compile("(\\d[\\d,]*)\\s*-\\s*(\\d[\\d,]*)\\s+of\\s+(\\d[\\d,]*)");
	private static final Pattern TR = Pattern.compile("<tr(\\s[^>]*)?>(.*?)</tr>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	private static final Pattern TD = Pattern.compile("<td(?:\\s[^>]*)?>(.*?)</td>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	private static final Pattern TODAY = Pattern.compile("^(today|yesterday)\\s+(\\d{1,2}):(\\d{2})\\s*([ap])", Pattern.CASE_INSENSITIVE);
	private static final Pattern LINK = Pattern.compile("(https?://\\S+|\\b[\\w-]+\\.(?:us|com|ly|me|co|net|org)/\\S*)", Pattern.CASE_INSENSITIVE);

	/** One text from the Sent Log. {@code mobile} is 10 digits; times are the salon's. */
	public record SentText(String mobile, LocalDateTime at, String status, String message) {}

	/**
	 * One campaign's results. {@code kind} is "message" or "notice" (opt-out confirmations and
	 * coupon-redeemed receipts, which aren't followed to the kiosk: their last three are null).
	 * {@code people} are different phone numbers; came back, redeemed and opted out count people.
	 */
	public record Campaign(String name, String kind, LocalDateTime firstSent, LocalDateTime lastSent, int texts, int people,
		int delivered, int notDelivered, Integer cameBack, Integer redeemed, Integer optedOut) {}

	/** A message that reached fewer people than this is a one-off, not a campaign. */
	static final int MIN_PEOPLE = 3;

	/** "1 - 1000 of 5152" as {first, last, total}, or null. */
	static int[] pager(String html) {
		Matcher m = PAGER.matcher(IVisionPages.text(html));
		if (!m.find()) return null;
		return new int[] { n(m.group(1)), n(m.group(2)), n(m.group(3)) };
	}

	private static int n(String s) {
		return Integer.parseInt(s.replace(",", ""));
	}

	/**
	 * The texts on one Sent Log page. Each text is a row of cells (code, keyword, mobile, carrier,
	 * status, reason, time) followed by a row holding the message. Times without a year are read
	 * as the latest such day on or before {@code to} ("Today" is {@code today}).
	 */
	static List<SentText> sentTexts(String html, LocalDate to, LocalDate today) {
		List<SentText> out = new ArrayList<>();
		if (html == null) return out;
		Matcher tr = TR.matcher(html);
		String[] pending = null;
		while (tr.find()) {
			String attrs = tr.group(1) == null ? "" : tr.group(1).toLowerCase(Locale.US);
			if (attrs.contains("nmsg_tr")) {
				List<String> cells = new ArrayList<>();
				Matcher td = TD.matcher(tr.group(2));
				while (td.find()) cells.add(IVisionPages.text(td.group(1)));
				pending = cells.size() >= 7 ? new String[] { cells.get(2), cells.get(4), cells.get(6) } : null;
			} else if (attrs.contains("msg_tr") && pending != null) {
				String mobile = SalonClients.tenDigits(pending[0]);
				LocalDateTime at = when(pending[2], to, today);
				if (mobile != null && at != null) {
					out.add(new SentText(mobile, at, pending[1].toUpperCase(Locale.US), IVisionPages.text(tr.group(2))));
				}
				pending = null;
			}
		}
		return out;
	}

	static LocalDateTime when(String s, LocalDate to, LocalDate today) {
		if (s == null) return null;
		Matcher m = TODAY.matcher(s.trim());
		if (m.find()) {
			LocalDate day = m.group(1).equalsIgnoreCase("today") ? today : today.minusDays(1);
			int h = Integer.parseInt(m.group(2)) % 12 + (m.group(4).equalsIgnoreCase("p") ? 12 : 0);
			return day.atTime(h, Integer.parseInt(m.group(3)));
		}
		return IVisionPages.when(s, to);
	}

	/** What a message says, without its links, dates and times, so each copy of it groups together. */
	static String key(String message) {
		String m = message.toLowerCase(Locale.US);
		if (m.startsWith("coupon redeemed")) return "notice:redeemed";
		if (m.startsWith("you are opted out") || m.contains("you have been unsubscribed")) return "notice:optout";
		return LINK.matcher(m).replaceAll(" ")
			.replaceAll("\\d{1,2}/\\d{1,2}(/\\d{2,4})?", " ")
			.replaceAll("\\d{1,2}:\\d{2}(:\\d{2})?\\s*([ap]m?)?", " ")
			.replaceAll("[^a-z0-9$%]+", " ")
			.trim();
	}

	/** The campaign's name: its message, links taken out. */
	static String label(String key, String message) {
		if (key.equals("notice:redeemed")) return "coupon redeemed receipts";
		if (key.equals("notice:optout")) return "opt-out confirmations";
		String t = LINK.matcher(message).replaceAll("").replaceAll("\\s+", " ").trim();
		return t.isEmpty() ? "(A link only)" : t;
	}

	/**
	 * The texts grouped into campaigns, most texts first. {@code visits} and {@code redemptions}
	 * are kiosk entries (salon times) through at least {@link #REDEEMED_DAYS} after the last text,
	 * or through now.
	 */
	static List<Campaign> campaigns(List<SentText> texts, List<Entry> visits, List<Entry> redemptions) {
		Map<String, List<LocalDateTime>> visitTimes = byMobile(visits);
		Map<String, List<LocalDateTime>> redeemTimes = byMobile(redemptions);
		Map<String, List<LocalDateTime>> optOuts = new HashMap<>();
		Map<String, List<SentText>> groups = new LinkedHashMap<>();
		for (SentText t : texts) {
			String k = key(t.message());
			groups.computeIfAbsent(k, x -> new ArrayList<>()).add(t);
			if (k.equals("notice:optout")) optOuts.computeIfAbsent(t.mobile(), x -> new ArrayList<>()).add(t.at());
		}
		List<Campaign> out = new ArrayList<>();
		groups.forEach((k, list) -> {
			list.sort(Comparator.comparing(SentText::at));
			SentText latest = list.get(list.size() - 1);
			// Each person's first text in the campaign is when it reached them.
			Map<String, LocalDateTime> first = new LinkedHashMap<>();
			int delivered = 0;
			for (SentText t : list) {
				first.putIfAbsent(t.mobile(), t.at());
				if (t.status().startsWith("DELIVERED")) delivered++;
			}
			Integer back = null, redeemed = null, opted = null;
			if (!k.startsWith("notice:")) {
				int b = 0, r = 0, o = 0;
				for (Map.Entry<String, LocalDateTime> p : first.entrySet()) {
					if (within(visitTimes.get(p.getKey()), p.getValue(), CAME_BACK_DAYS)) b++;
					if (within(redeemTimes.get(p.getKey()), p.getValue(), REDEEMED_DAYS)) r++;
					if (within(optOuts.get(p.getKey()), p.getValue(), OPTED_OUT_DAYS)) o++;
				}
				back = b;
				redeemed = r;
				opted = o;
			}
			out.add(new Campaign(label(k, latest.message()), k.startsWith("notice:") ? "notice" : "message",
				list.get(0).at(), latest.at(), list.size(), first.size(), delivered, list.size() - delivered, back, redeemed, opted));
		});
		// One-off texts (a reply to one client, a test) are summed into one line.
		List<Campaign> small = out.stream().filter(c -> c.kind().equals("message") && c.people() < MIN_PEOPLE).toList();
		if (!small.isEmpty()) {
			out.removeAll(small);
			out.add(new Campaign("one-off texts", "notice",
				small.stream().map(Campaign::firstSent).min(Comparator.naturalOrder()).orElse(null),
				small.stream().map(Campaign::lastSent).max(Comparator.naturalOrder()).orElse(null),
				small.stream().mapToInt(Campaign::texts).sum(), small.stream().mapToInt(Campaign::people).sum(),
				small.stream().mapToInt(Campaign::delivered).sum(), small.stream().mapToInt(Campaign::notDelivered).sum(),
				null, null, null));
		}
		out.sort(Comparator.comparing((Campaign c) -> c.kind().equals("notice"))
			.thenComparing(Comparator.comparingInt(Campaign::texts).reversed()));
		return out;
	}

	private static Map<String, List<LocalDateTime>> byMobile(List<Entry> entries) {
		Map<String, List<LocalDateTime>> out = new HashMap<>();
		for (Entry e : entries) {
			String m = SalonClients.tenDigits(e.mobile());
			if (m != null) out.computeIfAbsent(m, x -> new ArrayList<>()).add(e.at());
		}
		return out;
	}

	/** Any time after {@code sent} and no more than {@code days} days later. */
	private static boolean within(List<LocalDateTime> times, LocalDateTime sent, int days) {
		if (times == null) return false;
		LocalDateTime until = sent.plusDays(days);
		for (LocalDateTime t : times) if (t.isAfter(sent) && !t.isAfter(until)) return true;
		return false;
	}
}
