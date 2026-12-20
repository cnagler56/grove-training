package com.grove.Service;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the table in Salon Ultimate's "Calculate Gross Pay" report (the same
 * report the payroll skill uses). Columns after the "Method" header:
 * Floor Hours, Off Floor Hours, Unpaid Tips, PPG, Retail Sales, Retail Comm.
 * Unpaid, Pre-Discount Service Sales, Discounted Service Sales. Each employee
 * row's first cell is "{payroll id} {First} {Last...}". Tips are kept (shown only
 * to the employee themselves); retail commission isn't.
 */
public final class SalonUltimateReport {

	public record Row(
		String payrollId,
		String name,
		BigDecimal floorHours,
		BigDecimal offFloorHours,
		BigDecimal tips,
		BigDecimal productPerGuest,
		BigDecimal retailSales,
		BigDecimal serviceSales,
		BigDecimal netServiceSales) {}

	private static final Pattern TR = Pattern.compile("<tr[^>]*>(.*?)</tr>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	private static final Pattern TD = Pattern.compile("<td[^>]*>(.*?)</td>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
	private static final Pattern CELL = Pattern.compile("<t[dh][^>]*>(.*?)</t[dh]>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

	private static final DateTimeFormatter US_DATE = DateTimeFormatter.ofPattern("MM/dd/yyyy");

	private SalonUltimateReport() {}

	/**
	 * Employees who worked that week, one row each. Skips deleted employees,
	 * "_ House"-style placeholders, pay-method sub-rows ("HOURLY"), and totals.
	 */
	public static List<Row> parse(String html) {
		Map<String, Row> byName = new LinkedHashMap<>();
		boolean header = false;
		Matcher tr = TR.matcher(html);
		while (tr.find()) {
			List<String> cells = new ArrayList<>();
			Matcher td = TD.matcher(tr.group(1));
			while (td.find()) cells.add(clean(td.group(1)));
			if (cells.isEmpty()) continue;
			String first = cells.get(0);
			if (first.equals("Method")) { header = true; continue; }
			if (!header || cells.size() < 9) continue;
			if (first.startsWith("DELETED_") || first.contains(":")) continue;

			String[] parts = first.split("\\s+", 2);
			if (parts.length < 2 || !parts[1].contains(" ")) continue;
			String name = parts[1].trim();
			if (name.startsWith("_") || name.contains(" _") || name.endsWith("_")) continue;

			Row row = new Row(parts[0], name, number(cells.get(1)), number(cells.get(2)), number(cells.get(3)), number(cells.get(4)),
				number(cells.get(5)), number(cells.get(7)), number(cells.get(8)));
			boolean worked = row.floorHours().add(row.offFloorHours()).signum() > 0;
			if (worked) byName.putIfAbsent(name.toLowerCase(), row);
		}
		return List.copyOf(byName.values());
	}

	/** One stylist's service and client counts from the "Stylist Comparison" report. */
	public record Counts(int services, int clients) {}

	/**
	 * Reads the "Stylist Comparison" report: each stylist's "Serv Units" (services
	 * done) and "Tot. Cli." (clients), keyed by lowercase name ("ava stone").
	 * Columns are found by their headings. Empty when the table isn't there.
	 */
	public static Map<String, Counts> parseStylistComparison(String html) {
		Map<String, Counts> out = new LinkedHashMap<>();
		int nameCol = -1, servicesCol = -1, clientsCol = -1;
		Matcher tr = TR.matcher(html);
		while (tr.find()) {
			List<String> cells = new ArrayList<>();
			Matcher td = CELL.matcher(tr.group(1));
			while (td.find()) cells.add(clean(td.group(1)));
			if (servicesCol < 0) {
				for (int i = 0; i < cells.size(); i++) {
					String c = cells.get(i).toLowerCase().replace(" ", "");
					if (c.startsWith("stylist")) nameCol = i;
					else if (c.startsWith("servunits")) servicesCol = i;
					else if (c.startsWith("tot.cli") || c.startsWith("totalcli")) clientsCol = i;
				}
				if (nameCol < 0 || clientsCol < 0) servicesCol = -1;
				continue;
			}
			if (cells.size() <= Math.max(servicesCol, clientsCol)) continue;
			String name = cells.get(nameCol).trim();
			if (name.isEmpty() || name.contains(":") || name.startsWith("_") || name.contains(" _")) continue;
			out.putIfAbsent(name.toLowerCase(),
				new Counts(number(cells.get(servicesCol)).intValue(), number(cells.get(clientsCol)).intValue()));
		}
		return out;
	}

	/** One stylist's services by type from the "Detailed Service" report. */
	public record ServiceTypes(int colors, int treatments, int waxes) {
		static final ServiceTypes NONE = new ServiceTypes(0, 0, 0);

		ServiceTypes plus(String category, int units) {
			return switch (category.toLowerCase()) {
				case "color" -> new ServiceTypes(colors + units, treatments, waxes);
				case "treatment" -> new ServiceTypes(colors, treatments + units, waxes);
				case "waxing" -> new ServiceTypes(colors, treatments, waxes + units);
				default -> this;
			};
		}
	}

	/**
	 * Reads "Detailed Service" separated by employee, keyed by lowercase name. Each
	 * stylist starts with a "Service Provider: Name" row, then category rows
	 * ("Color") each followed by one row per service code and a subtotal with no
	 * code, which is skipped. Empty when the table isn't there.
	 */
	public static Map<String, ServiceTypes> parseDetailedService(String html) {
		Map<String, ServiceTypes> out = new LinkedHashMap<>();
		String provider = null;
		String category = null;
		int unitsCol = -1;
		Matcher tr = TR.matcher(html);
		while (tr.find()) {
			List<String> cells = new ArrayList<>();
			Matcher td = CELL.matcher(tr.group(1));
			while (td.find()) cells.add(clean(td.group(1)));
			if (cells.isEmpty()) continue;
			String first = cells.get(0);
			if (cells.size() == 1) {
				if (first.startsWith("Service Provider:")) {
					provider = first.substring("Service Provider:".length()).trim().toLowerCase();
					category = null;
					out.putIfAbsent(provider, ServiceTypes.NONE);
				} else if (provider != null && !first.isEmpty()) {
					category = first;
				}
			} else if (first.equalsIgnoreCase("Category")) {
				unitsCol = cells.indexOf("Total Units");
			} else if (provider != null && category != null && unitsCol > 1 && cells.size() > unitsCol && !cells.get(1).isEmpty()) {
				out.merge(provider, ServiceTypes.NONE.plus(category, number(cells.get(unitsCol)).intValue()),
					(a, b) -> new ServiceTypes(a.colors() + b.colors(), a.treatments() + b.treatments(), a.waxes() + b.waxes()));
			}
		}
		return out;
	}

	/** One day on the "Daily Sales Summary": services after discounts, and retail. */
	public record DaySales(LocalDate date, BigDecimal services, BigDecimal retail) {}

	/**
	 * Reads the "Daily Sales Summary" report, one row per day. Columns are found by their
	 * headings. Fails if the table isn't there, so a bad answer isn't taken for a month without sales.
	 */
	public static List<DaySales> parseDailySales(String html) throws IOException {
		List<DaySales> out = new ArrayList<>();
		int services = -1, retail = -1;
		Matcher tr = TR.matcher(html);
		while (tr.find()) {
			List<String> cells = new ArrayList<>();
			Matcher td = CELL.matcher(tr.group(1));
			while (td.find()) cells.add(clean(td.group(1)));
			if (cells.isEmpty()) continue;
			if (cells.get(0).equals("Date")) {
				// The report's second table (deposits) also starts with Date.
				if (services >= 0) break;
				services = cells.indexOf("Service Sales");
				retail = cells.indexOf("Retail Sales");
				if (retail < 0) services = -1;
				continue;
			}
			if (services < 0 || cells.size() <= Math.max(services, retail) || !cells.get(0).matches("\\d{2}/\\d{2}/\\d{4}")) continue;
			out.add(new DaySales(LocalDate.parse(cells.get(0), US_DATE), number(cells.get(services)), number(cells.get(retail))));
		}
		if (services < 0) throw new IOException("The Daily Sales Summary came back without its table");
		return out;
	}

	/**
	 * Salon Ultimate won't run the report while a timecard in the week is still
	 * open. Returns who/when it lists ("Jane Doe on 10/24/2026"), or null if not blocked.
	 */
	public static String blockedBy(String html) {
		if (!html.contains("unclosed time cards") && !html.contains("Could Not Display Report")) return null;
		int at = html.indexOf("There are unclosed time cards");
		if (at < 0) return "one or more employees have an unclosed timecard this week";
		String text = clean(html.substring(at, Math.min(html.length(), at + 800)).replaceAll("<[^>]+>", " "));
		Matcher m = Pattern.compile("for the following employees:\\s*(.*?)\\.\\s").matcher(text);
		return m.find() ? m.group(1).trim() : text.substring(0, Math.min(200, text.length()));
	}

	private static String clean(String fragment) {
		return fragment.replaceAll("<[^>]+>", "")
			.replace("&amp;", "&").replace("&nbsp;", " ").replace("&#39;", "'").replace("&#039;", "'")
			.replaceAll("\\s+", " ").trim();
	}

	/** "1,403.00", "$92.80", "(29.00)", "" become numbers (blank = 0). */
	static BigDecimal number(String cell) {
		String s = cell.replace("$", "").replace(",", "").trim();
		boolean negative = s.startsWith("(") && s.endsWith(")");
		if (negative) s = s.substring(1, s.length() - 1);
		if (s.isEmpty() || s.equals("-")) return BigDecimal.ZERO;
		try {
			BigDecimal n = new BigDecimal(s);
			return negative ? n.negate() : n;
		} catch (NumberFormatException e) {
			return BigDecimal.ZERO;
		}
	}
}
