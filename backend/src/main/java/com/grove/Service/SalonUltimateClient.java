package com.grove.Service;

import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Signs in to Salon Ultimate and runs the "Calculate Gross Pay" report for one
 * week, the same way the payroll skill does (plain form posts, no browser).
 * A fresh session per pull, so no cookies are kept between runs.
 */
@Service
public class SalonUltimateClient {

	/** The report columns the payroll skill asks for, in the same order. */
	private static final String[] COLUMNS = {
		"floorHours", "offFloorHours", "unpaidTips", "productPerGuest",
		"retailSales", "retailCommUnpaid", "preDiscountServiceSales", "discountedServiceSales",
	};
	private static final DateTimeFormatter US = DateTimeFormatter.ofPattern("MM/dd/yyyy");
	private static final String STYLIST_COMPARISON = "Stylist Comparison - Corp.";
	/** The store-level report; the corporate one can't separate by employee. */
	private static final String DETAILED_SERVICE = "Detailed Service";
	private static final String DAILY_SALES = "Daily Sales Summary";
	private static final String SERVICE_HISTORY = "Service History By Date";
	private static final String APPOINTMENT_AUDITS = "Appointment Audits";
	private static final String SERVICE_EFFICIENCY = "Employee Service Efficiency";
	private static final String SEPARATE_BY_EMPLOYEE = "ZenithPOSBundleReportsSalesReportsReportServiceseparateByEmployee";
	private static final String USER_AGENT =
		"Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Safari/537.36";

	/** Thrown when Salon Ultimate rejects the username/password. */
	public static class LoginFailed extends IOException {
		LoginFailed() { super("Salon Ultimate didn't accept the username and password"); }
	}

	private final String baseUrl;
	private final String username;
	private final String password;
	private final String storeId;

	public SalonUltimateClient(
			@Value("${app.salon-ultimate.url:https://fsnagel.salonultimate.com}") String baseUrl,
			@Value("${app.salon-ultimate.username:}") String username,
			@Value("${app.salon-ultimate.password:}") String password,
			@Value("${app.salon-ultimate.store-id:3}") String storeId) {
		this.baseUrl = baseUrl.replaceAll("/+$", "");
		this.username = username;
		this.password = password;
		this.storeId = storeId;
	}

	public boolean isConfigured() {
		return !username.isBlank() && !password.isBlank();
	}

	/** The "Calculate Gross Pay" report's HTML for {@code start} through {@code end}. */
	public String weekReport(LocalDate start, LocalDate end) throws IOException, InterruptedException {
		HttpClient http = signIn();
		Map<String, String> report = new LinkedHashMap<>();
		report.put("payrollGroupId", "");
		report.put("reportName", "Calculate Gross Pay");
		report.put("report[isSortAscending]", "0");
		report.put("report[sortColumn]", "");
		report.put("report[employee]", "");
		report.put("report[startDate]", start.format(US));
		report.put("report[endDate]", end.format(US));
		report.put("report[startDate2]", "");
		report.put("report[endDate2]", "");
		report.put("report[payrollMode]", "1");
		report.put("report[nonPayrollEmployees]", "");
		report.put("report[separateByLocation]", "");
		report.put("report[printPayrollId]", "");
		for (int i = 0; i < 24; i++) {
			report.put("report[itemCodeCollection][" + i + "]", i < COLUMNS.length ? COLUMNS[i] : "");
		}
		HttpResponse<String> res = http.send(post("/report/displayPayroll", report, 60), HttpResponse.BodyHandlers.ofString());
		if (res.statusCode() >= 400) throw new IOException("Salon Ultimate answered " + res.statusCode());
		return res.body();
	}

	/**
	 * The "Stylist Comparison" report's HTML: each stylist's number of services
	 * ("Serv Units") and clients for {@code start} through {@code end}.
	 *
	 * It's a Central Office report: from the store view Salon Ultimate shows the plain
	 * Reports page with no table (so every count read 0). Salon Ultimate remembers the
	 * last store a user picked, and the Detailed Service and appointment book pulls pick
	 * the store, so switch to Central Office ({@code store_id=} blank) first.
	 */
	public String stylistComparison(LocalDate start, LocalDate end) throws IOException, InterruptedException {
		HttpClient http = signIn();
		HttpResponse<Void> central = http.send(
			HttpRequest.newBuilder(URI.create(baseUrl + "/report?store_id=")).timeout(Duration.ofSeconds(30))
				.header("User-Agent", USER_AGENT).GET().build(),
			HttpResponse.BodyHandlers.discarding());
		if (central.statusCode() >= 400) throw new IOException("Salon Ultimate answered " + central.statusCode());
		Map<String, String> report = new LinkedHashMap<>();
		report.put("reportName", STYLIST_COMPARISON);
		report.put("reportSelect", STYLIST_COMPARISON);
		report.put("reportTask", "Report_Emp_StyCmp");
		report.put("renderedStoreId", "");
		report.put("report[startDate]", start.format(US));
		report.put("report[endDate]", end.format(US));
		HttpResponse<String> res = http.send(post("/report", report, 90), HttpResponse.BodyHandlers.ofString());
		if (res.statusCode() >= 400) throw new IOException("Salon Ultimate answered " + res.statusCode());
		// Back to the store, so the owner's own Salon Ultimate doesn't open in Central Office.
		try {
			http.send(HttpRequest.newBuilder(URI.create(baseUrl + "/report?store_id=" + storeId)).timeout(Duration.ofSeconds(30))
				.header("User-Agent", USER_AGENT).GET().build(), HttpResponse.BodyHandlers.discarding());
		} catch (IOException e) {
			// The report is in hand; the switch back is only a courtesy.
		}
		return res.body();
	}

	/**
	 * The store-level "Detailed Service" report, separated by employee: each
	 * stylist's services by category. Reports run in the store view, which the
	 * session has to switch to first, and this one fails without a sort column.
	 */
	public String detailedServiceByEmployee(LocalDate start, LocalDate end) throws IOException, InterruptedException {
		HttpClient http = signIn();
		URI storeView = URI.create(baseUrl + "/report?store_id=" + storeId);
		HttpResponse<Void> opened = http.send(
			HttpRequest.newBuilder(storeView).timeout(Duration.ofSeconds(30)).header("User-Agent", USER_AGENT).GET().build(),
			HttpResponse.BodyHandlers.discarding());
		if (opened.statusCode() >= 400) throw new IOException("Salon Ultimate answered " + opened.statusCode());

		Map<String, String> report = new LinkedHashMap<>();
		report.put("reportName", DETAILED_SERVICE);
		report.put("reportSelect", DETAILED_SERVICE);
		report.put("reportTask", "Report_Serv_DetailedService");
		report.put("renderedStoreId", storeId);
		report.put("report[startDate]", start.format(US));
		report.put("report[endDate]", end.format(US));
		report.put("report[employee]", "");
		report.put("report[sortColumn]", "id");
		report.put("report[isSortAscending]", "1");
		report.put(SEPARATE_BY_EMPLOYEE, "1");
		HttpRequest request = HttpRequest.newBuilder(post("/report", report, 120), (name, value) -> true)
			.header("Referer", storeView.toString())
			.build();
		HttpResponse<String> res = http.send(request, HttpResponse.BodyHandlers.ofString());
		if (res.statusCode() >= 400) throw new IOException("Salon Ultimate answered " + res.statusCode());
		return res.body();
	}

	/**
	 * The store-level "Employee Service Efficiency" report: each stylist's average minutes per
	 * service. Like Detailed Service it runs in the store view and needs a sort column.
	 */
	public String serviceEfficiency(LocalDate start, LocalDate end) throws IOException, InterruptedException {
		HttpClient http = signIn();
		URI storeView = URI.create(baseUrl + "/report?store_id=" + storeId);
		HttpResponse<Void> opened = http.send(
			HttpRequest.newBuilder(storeView).timeout(Duration.ofSeconds(30)).header("User-Agent", USER_AGENT).GET().build(),
			HttpResponse.BodyHandlers.discarding());
		if (opened.statusCode() >= 400) throw new IOException("Salon Ultimate answered " + opened.statusCode());

		Map<String, String> report = new LinkedHashMap<>();
		report.put("reportName", SERVICE_EFFICIENCY);
		report.put("reportSelect", SERVICE_EFFICIENCY);
		report.put("reportTask", "Report_Emp_Efficiency");
		report.put("renderedStoreId", storeId);
		report.put("report[startDate]", start.format(US));
		report.put("report[endDate]", end.format(US));
		report.put("report[sortColumn]", "date");
		report.put("report[isSortAscending]", "0");
		// Every stylist over 12 weeks: give it longer than the other reports.
		HttpRequest request = HttpRequest.newBuilder(post("/report", report, 180), (name, value) -> true)
			.header("Referer", storeView.toString())
			.build();
		HttpResponse<String> res = http.send(request, HttpResponse.BodyHandlers.ofString());
		if (res.statusCode() >= 400) throw new IOException("Salon Ultimate answered " + res.statusCode());
		return res.body();
	}

	/** One employee's Services tab: every service with the salon's booked time, plus their own times where set. */
	public String employeeServices(long employeeId) throws IOException, InterruptedException {
		HttpClient http = signIn();
		openEmployees(http);
		return getJson(http, "/api/v2/Maintenance/Employees/Services?employeeId=" + employeeId, "/employee/list");
	}

	/** Every employee, past ones included, as Salon Ultimate lists them. */
	public String employeeList() throws IOException, InterruptedException {
		HttpClient http = signIn();
		openEmployees(http);
		return getJson(http, "/api/v2/Maintenance/Employees?showTerminated=true&MaxCount=2000", "/employee/list");
	}

	/** The store-level "Daily Sales Summary" report: each day's service and retail sales. */
	public String dailySalesSummary(LocalDate start, LocalDate end) throws IOException, InterruptedException {
		HttpClient http = signIn();
		URI storeView = URI.create(baseUrl + "/report?store_id=" + storeId);
		HttpResponse<Void> opened = http.send(
			HttpRequest.newBuilder(storeView).timeout(Duration.ofSeconds(30)).header("User-Agent", USER_AGENT).GET().build(),
			HttpResponse.BodyHandlers.discarding());
		if (opened.statusCode() >= 400) throw new IOException("Salon Ultimate answered " + opened.statusCode());
		Map<String, String> report = new LinkedHashMap<>();
		report.put("reportName", DAILY_SALES);
		report.put("reportSelect", DAILY_SALES);
		report.put("reportTask", "Report_Sales_DailySalesSum");
		report.put("renderedStoreId", storeId);
		report.put("report[startDate]", start.format(US));
		report.put("report[endDate]", end.format(US));
		HttpRequest request = HttpRequest.newBuilder(post("/report", report, 90), (name, value) -> true)
			.header("Referer", storeView.toString())
			.build();
		HttpResponse<String> res = http.send(request, HttpResponse.BodyHandlers.ofString());
		if (res.statusCode() >= 400) throw new IOException("Salon Ultimate answered " + res.statusCode());
		return res.body();
	}

	/**
	 * The appointment book for one day as JSON: every booked service with its price and
	 * category, as the Appt. Book screen loads it. Read only. The screen opens in the
	 * store view, so the session switches there and opens the book first.
	 */
	public String appointmentBook(LocalDate date) throws IOException, InterruptedException {
		HttpClient http = signIn();
		for (String path : new String[] { "/report?store_id=" + storeId, "/appointment?date=current&callPostCookie=0&shortview=1&appType=1" }) {
			HttpResponse<Void> opened = http.send(
				HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(Duration.ofSeconds(30)).header("User-Agent", USER_AGENT).GET().build(),
				HttpResponse.BodyHandlers.discarding());
			if (opened.statusCode() >= 400) throw new IOException("Salon Ultimate answered " + opened.statusCode());
		}
		URI book = URI.create(baseUrl + "/api/v2/AppointmentBook?employeeFilters.showOffEmployees=false&date=" + date);
		HttpResponse<String> res = http.send(HttpRequest.newBuilder(book)
			.timeout(Duration.ofSeconds(60))
			.header("User-Agent", USER_AGENT)
			.header("Accept", "application/json")
			.header("Referer", baseUrl + "/appointment?date=current&callPostCookie=0&shortview=1&appType=1")
			.GET().build(), HttpResponse.BodyHandlers.ofString());
		if (res.statusCode() >= 400) throw new IOException("Salon Ultimate answered " + res.statusCode());
		return res.body();
	}

	/**
	 * What the missed-appointments list is built from, in one signed-in session. Read only.
	 * {@code cancellations}: the Appointment Audits report, cancellations only, for the days
	 * they were made. {@code books}: each day's appointment book (JSON), where no-shows are
	 * marked. {@code employees}: the staff list (JSON), to name the audit's providers.
	 */
	public record MissedPages(String cancellations, Map<LocalDate, String> books, String employees) {}

	public MissedPages missedPages(LocalDate cancelledFrom, LocalDate cancelledTo, java.util.Collection<LocalDate> bookDays)
			throws IOException, InterruptedException {
		HttpClient http = signIn();
		URI storeView = URI.create(baseUrl + "/report?store_id=" + storeId);
		HttpResponse<Void> opened = http.send(
			HttpRequest.newBuilder(storeView).timeout(Duration.ofSeconds(30)).header("User-Agent", USER_AGENT).GET().build(),
			HttpResponse.BodyHandlers.discarding());
		if (opened.statusCode() >= 400) throw new IOException("Salon Ultimate answered " + opened.statusCode());
		Map<String, String> report = new LinkedHashMap<>();
		report.put("reportName", APPOINTMENT_AUDITS);
		report.put("reportSelect", APPOINTMENT_AUDITS);
		report.put("reportTask", "Report_Apt_AppAudit");
		report.put("renderedStoreId", storeId);
		report.put("report[startDate]", cancelledFrom.format(US));
		report.put("report[endDate]", cancelledTo.format(US));
		report.put("report[employeeBookedWith]", "");
		report.put("report[employeeBookedBy]", "");
		report.put("ZenithPOSBundleReportsSalesReportsReportAppointmentAuditcancelled", "1");
		report.put("report[sortColumn]", "date");
		report.put("report[isSortAscending]", "0");
		HttpResponse<String> audit = http.send(HttpRequest.newBuilder(post("/report", report, 120), (name, value) -> true)
			.header("Referer", storeView.toString())
			.build(), HttpResponse.BodyHandlers.ofString());
		if (audit.statusCode() >= 400) throw new IOException("Salon Ultimate answered " + audit.statusCode());

		Map<LocalDate, String> books = new LinkedHashMap<>();
		if (!bookDays.isEmpty()) {
			String bookScreen = "/appointment?date=current&callPostCookie=0&shortview=1&appType=1";
			HttpResponse<Void> screen = http.send(
				HttpRequest.newBuilder(URI.create(baseUrl + bookScreen)).timeout(Duration.ofSeconds(30)).header("User-Agent", USER_AGENT).GET().build(),
				HttpResponse.BodyHandlers.discarding());
			if (screen.statusCode() >= 400) throw new IOException("Salon Ultimate answered " + screen.statusCode());
			for (LocalDate day : bookDays) {
				HttpResponse<String> res = http.send(HttpRequest.newBuilder(
						URI.create(baseUrl + "/api/v2/AppointmentBook?employeeFilters.showOffEmployees=false&date=" + day))
					.timeout(Duration.ofSeconds(60))
					.header("User-Agent", USER_AGENT)
					.header("Accept", "application/json")
					.header("Referer", baseUrl + bookScreen)
					.GET().build(), HttpResponse.BodyHandlers.ofString());
				if (res.statusCode() >= 400) throw new IOException("Salon Ultimate answered " + res.statusCode());
				books.put(day, res.body());
			}
		}

		openClients(http);
		String employees = getJson(http, "/api/v2/Maintenance/Employees?showTerminated=true&MaxCount=2000");
		return new MissedPages(audit.body(), books, employees);
	}

	/** One client's records as Salon Ultimate's Clients screen loads them (JSON). */
	public record ClientHistory(String history, String formulas) {}

	/**
	 * Salon Ultimate's client search as JSON, the same search as the Clients screen's
	 * "Type name, phone or email" box: up to 15 clients whose name starts with
	 * {@code name}. Read only. The Clients screen opens in the store view, so the
	 * session switches there first.
	 */
	public String clientSearch(String name) throws IOException, InterruptedException {
		HttpClient http = signIn();
		openClients(http);
		// FilterRule 3 = "starts with", as the Clients screen searches. Spaces as %20, as the screen sends them.
		return getJson(http, "/api/v2/Maintenance/Clients/ForSearch?MaxCount=15&FilterRule=3&FilterValue="
			+ enc(name).replace("+", "%20"));
	}

	/**
	 * One client's history (every service bought, with its date and employee) and
	 * formula cards (the notes stylists write at a visit), as JSON. Read only.
	 */
	public ClientHistory clientHistory(long clientId) throws IOException, InterruptedException {
		HttpClient http = signIn();
		openClients(http);
		String client = "/api/v2/Maintenance/Clients/" + clientId;
		return new ClientHistory(getJson(http, client + "/History"), getJson(http, client + "/Formulas"));
	}

	/**
	 * What one day's check-ins by stylist need, read in one session: the "Service History
	 * By Date" report (every service, with its client and employee), the employee list
	 * (ids to names, past employees included), and a client search for each phone number
	 * that used the kiosk that day, keyed by the 10 digits. Read only.
	 */
	public record CheckInPages(String serviceHistory, String employees, Map<String, String> searches) {}

	public CheckInPages checkInDay(LocalDate date, java.util.Collection<String> phones) throws IOException, InterruptedException {
		HttpClient http = signIn();
		URI storeView = URI.create(baseUrl + "/report?store_id=" + storeId);
		HttpResponse<Void> opened = http.send(
			HttpRequest.newBuilder(storeView).timeout(Duration.ofSeconds(30)).header("User-Agent", USER_AGENT).GET().build(),
			HttpResponse.BodyHandlers.discarding());
		if (opened.statusCode() >= 400) throw new IOException("Salon Ultimate answered " + opened.statusCode());
		Map<String, String> report = new LinkedHashMap<>();
		report.put("reportName", SERVICE_HISTORY);
		report.put("reportSelect", SERVICE_HISTORY);
		report.put("reportTask", "Report_Sales_ServiceHistory");
		report.put("renderedStoreId", storeId);
		report.put("report[startDate]", date.format(US));
		report.put("report[endDate]", date.format(US));
		report.put("report[sortColumn]", "firstName");
		report.put("report[isSortAscending]", "1");
		HttpRequest request = HttpRequest.newBuilder(post("/report", report, 90), (name, value) -> true)
			.header("Referer", storeView.toString())
			.build();
		HttpResponse<String> res = http.send(request, HttpResponse.BodyHandlers.ofString());
		if (res.statusCode() >= 400) throw new IOException("Salon Ultimate answered " + res.statusCode());

		openClients(http);
		String employees = getJson(http, "/api/v2/Maintenance/Employees?showTerminated=true&MaxCount=2000");
		Map<String, String> searches = new LinkedHashMap<>();
		for (String phone : phones) {
			String digits = phone.replaceAll("\\D", "");
			if (digits.length() != 10) continue;
			searches.put(digits, getJson(http, "/api/v2/Maintenance/Clients/ForSearch?MaxCount=15&FilterRule=3&FilterValue="
				+ digits.substring(0, 3) + "-" + digits.substring(3, 6) + "-" + digits.substring(6)));
		}
		return new CheckInPages(res.body(), employees, searches);
	}

	/** The store view, then the Clients screen, as a person would open them. */
	/** Like the Clients screen, the employee API answers only once the store and Employee Maintenance are open. */
	private void openEmployees(HttpClient http) throws IOException, InterruptedException {
		for (String path : new String[] { "/report?store_id=" + storeId, "/employee/list" }) {
			HttpResponse<Void> opened = http.send(
				HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(Duration.ofSeconds(30)).header("User-Agent", USER_AGENT).GET().build(),
				HttpResponse.BodyHandlers.discarding());
			if (opened.statusCode() >= 400) throw new IOException("Salon Ultimate answered " + opened.statusCode());
		}
	}

	private void openClients(HttpClient http) throws IOException, InterruptedException {
		for (String path : new String[] { "/report?store_id=" + storeId, "/client" }) {
			HttpResponse<Void> opened = http.send(
				HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(Duration.ofSeconds(30)).header("User-Agent", USER_AGENT).GET().build(),
				HttpResponse.BodyHandlers.discarding());
			if (opened.statusCode() >= 400) throw new IOException("Salon Ultimate answered " + opened.statusCode());
		}
	}

	private String getJson(HttpClient http, String path) throws IOException, InterruptedException {
		return getJson(http, path, "/nwms/clients?&callPostCookie=0&shortview=1&appType=1");
	}

	private String getJson(HttpClient http, String path, String referer) throws IOException, InterruptedException {
		HttpResponse<String> res = http.send(HttpRequest.newBuilder(URI.create(baseUrl + path))
			.timeout(Duration.ofSeconds(60))
			.header("User-Agent", USER_AGENT)
			.header("Accept", "application/json")
			.header("Referer", baseUrl + referer)
			.GET().build(), HttpResponse.BodyHandlers.ofString());
		if (res.statusCode() >= 400) throw new IOException("Salon Ultimate answered " + res.statusCode());
		return res.body();
	}

	/** A fresh signed-in session. */
	private HttpClient signIn() throws IOException, InterruptedException {
		HttpClient http = HttpClient.newBuilder()
			.cookieHandler(new CookieManager())
			.followRedirects(HttpClient.Redirect.NORMAL)
			.connectTimeout(Duration.ofSeconds(15))
			.build();
		Map<String, String> login = new LinkedHashMap<>();
		login.put("_username", username);
		login.put("_password", password);
		HttpResponse<String> signedIn = http.send(post("/login_check", login, 15), HttpResponse.BodyHandlers.ofString());
		if (signedIn.uri().getPath().contains("login")) throw new LoginFailed();
		return http;
	}

	private HttpRequest post(String path, Map<String, String> form, int timeoutSeconds) {
		String body = form.entrySet().stream()
			.map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
			.collect(Collectors.joining("&"));
		return HttpRequest.newBuilder(URI.create(baseUrl + path))
			.timeout(Duration.ofSeconds(timeoutSeconds))
			.header("Content-Type", "application/x-www-form-urlencoded")
			.header("User-Agent", USER_AGENT)
			.POST(HttpRequest.BodyPublishers.ofString(body))
			.build();
	}

	private static String enc(String s) {
		return URLEncoder.encode(s, StandardCharsets.UTF_8);
	}
}
