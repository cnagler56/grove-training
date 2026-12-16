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
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Signs in to iVision Mobile (the salon's texting, check-in kiosk and coupons) and reads
 * its reports the way its own pages do: plain form posts, no browser. Read only: nothing
 * here sends a text, changes a contact or touches a coupon. A fresh session per call.
 *
 * Kiosk check-ins come from iVision's JSON gateway ({@code /gateway/kiosk_data.asp}),
 * which takes the account's id and the kiosk's id; both are read once from the signed-in
 * pages and kept.
 */
@Service
public class IVisionClient {

	private static final DateTimeFormatter US = DateTimeFormatter.ofPattern("M/d/yyyy");
	private static final DateTimeFormatter US_TIME = DateTimeFormatter.ofPattern("MM/dd/yyyy HH:mm:ss");
	private static final String USER_AGENT =
		"Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Safari/537.36";

	/** Thrown when iVision rejects the username/password. */
	public static class LoginFailed extends IOException {
		LoginFailed() { super("iVision didn't accept the username and password"); }
	}

	/** The account's id and the kiosk's id, which the gateway needs. */
	record Ids(String user, String kiosk) {}

	private final String baseUrl;
	private final String username;
	private final String password;
	private final String kioskName;
	private volatile Ids ids;

	public IVisionClient(
			@Value("${app.ivision.url:https://client.ivisionmobile.com}") String baseUrl,
			@Value("${app.ivision.username:}") String username,
			@Value("${app.ivision.password:}") String password,
			@Value("${app.ivision.kiosk:FSMapleGrove}") String kioskName) {
		this.baseUrl = baseUrl.replaceAll("/+$", "");
		this.username = username;
		this.password = password;
		this.kioskName = kioskName;
	}

	public boolean isConfigured() {
		return !username.isBlank() && !password.isBlank();
	}

	/**
	 * Every kiosk entry (or coupon redemption) between two times, iVision's own clock
	 * (Pacific), as the gateway's JSON. The gateway allows at most a month per call.
	 */
	public String kioskEntries(LocalDateTime from, LocalDateTime to, boolean redemptions) throws IOException, InterruptedException {
		Ids id = ids();
		String url = baseUrl + "/gateway/kiosk_data.asp?user_guid=" + enc(id.user()) + "&kiosk_guid=" + enc(id.kiosk())
			+ "&startdate=" + enc(from.format(US_TIME)) + "&enddate=" + enc(to.format(US_TIME))
			+ "&datatype=" + (redemptions ? "redemption" : "checkin");
		// The gateway doesn't need the session cookie; the ids are the key.
		HttpResponse<String> res = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build()
			.send(get(url, 60).build(), HttpResponse.BodyHandlers.ofString());
		check(res);
		return res.body();
	}

	/** The dashboard (iVision's home page): texting, delivery and coupon numbers. */
	public String dashboard() throws IOException, InterruptedException {
		HttpClient http = signIn();
		return page(http, "/responsive/home.asp");
	}

	/** The coupon names (the Coupon Summary page) and their numbers for a date range (the JSON that page loads). */
	public record CouponPages(String names, String numbers) {}

	public CouponPages coupons(LocalDate start, LocalDate end) throws IOException, InterruptedException {
		HttpClient http = signIn();
		String names = page(http, "/responsive/reports_coupons.asp");
		Map<String, String> form = new LinkedHashMap<>();
		form.put("end_date", end.format(US));
		form.put("start_date", start.format(US));
		form.put("option_bits", "0");
		form.put("Try_Count", "0");
		HttpResponse<String> res = http.send(post("/responsive/reports_coupons_filler.asp", form, 90)
			.header("Referer", baseUrl + "/responsive/reports_coupons.asp").build(), HttpResponse.BodyHandlers.ofString());
		check(res);
		return new CouponPages(names, res.body());
	}

	/** The Mobile Summary report for a date range: contacts added and removed, texts sent. */
	public String mobileSummary(LocalDate start, LocalDate end) throws IOException, InterruptedException {
		HttpClient http = signIn();
		Map<String, String> form = new LinkedHashMap<>();
		form.put("start_date", start.format(US));
		form.put("end_date", end.format(US));
		form.put("opt_in_keyword", "all");
		form.put("daysmode", "1");
		return send(http, post("/responsive/reports_mobile_overview.asp", form, 90).build());
	}

	/** Most Sent Log pages read for one range (1,000 texts a page). */
	static final int MAX_SENT_PAGES = 40;

	/**
	 * The Sent Log for a date range, every page of it (1,000 texts a page, newest first): each
	 * text's phone number, delivery status, time and message.
	 */
	public List<String> sentLog(LocalDate start, LocalDate end) throws IOException, InterruptedException {
		HttpClient http = signIn();
		List<String> pages = new ArrayList<>();
		for (int page = 1; page <= MAX_SENT_PAGES; page++) {
			Map<String, String> form = new LinkedHashMap<>();
			form.put("mode", "1");
			form.put("columns", "-1");
			form.put("filter", "");
			form.put("mm_id", "-1");
			form.put("delivery_status_id", "-1");
			form.put("searchtype", "4");
			form.put("start_date", start.format(US));
			form.put("end_date", end.format(US));
			form.put("viewtotal", "1000");
			form.put("page", String.valueOf(page));
			form.put("sortby", "date_in");
			form.put("sortdir", "desc");
			String html = send(http, post("/responsive/mobile_campaigns_reports_sent.asp?page=" + page
				+ "&sortby=date_in&sortdir=desc&viewtotal=1000", form, 120).build());
			pages.add(html);
			int[] shown = IVisionTexts.pager(html);
			if (shown == null || shown[1] >= shown[2]) break;
		}
		return pages;
	}

	/** One phone number's kiosk totals (Kiosk Check-Ins) and every kiosk entry (Kiosk Submission Log). */
	public record ClientPages(String totals, String entries) {}

	public ClientPages client(String mobile, LocalDate today) throws IOException, InterruptedException {
		HttpClient http = signIn();
		String kiosk = ids(http).kiosk();
		Map<String, String> totals = new LinkedHashMap<>();
		totals.put("mode", "1");
		totals.put("viewtotal", "50");
		totals.put("page", "1");
		totals.put("guid", kiosk);
		totals.put("rollup", "1");
		totals.put("filter_count", "");
		totals.put("filter_count_numerator", "0");
		totals.put("filter_count_value", "");
		totals.put("filter_date", "");
		totals.put("start_date", "");
		totals.put("end_date", "");
		totals.put("mobile", mobile);
		String totalsPage = send(http, post("/responsive/mobile_campaigns_reports_checkins.asp?page=1&sortby=7&sortdir=desc&viewtotal=50",
			totals, 60).build());
		Map<String, String> log = new LinkedHashMap<>();
		log.put("guid", kiosk);
		log.put("mobile", mobile);
		log.put("start_date", "1/1/2015");
		log.put("end_date", today.format(US));
		String entries = send(http, post("/responsive/kiosk_submission_report.asp", log, 90).build());
		return new ClientPages(totalsPage, entries);
	}

	private Ids ids() throws IOException, InterruptedException {
		Ids known = ids;
		return known != null ? known : ids(signIn());
	}

	/** Read the account and kiosk ids from the signed-in pages, once. */
	private Ids ids(HttpClient http) throws IOException, InterruptedException {
		Ids known = ids;
		if (known != null) return known;
		String user = IVisionPages.userGuid(page(http, "/responsive/gateway_kiosk_data.asp"));
		String kiosk = IVisionPages.kioskGuid(page(http, "/responsive/kiosk_summary_report2.asp"), kioskName);
		if (user == null || kiosk == null) throw new IOException("Couldn't find the iVision account or kiosk");
		ids = new Ids(user, kiosk);
		return ids;
	}

	/** A fresh signed-in session. iVision shows the sign-in form again when it refuses. */
	private HttpClient signIn() throws IOException, InterruptedException {
		HttpClient http = HttpClient.newBuilder()
			.cookieHandler(new CookieManager())
			.followRedirects(HttpClient.Redirect.NORMAL)
			.connectTimeout(Duration.ofSeconds(15))
			.build();
		page(http, "/responsive/default.asp");
		Map<String, String> login = new LinkedHashMap<>();
		login.put("username", username);
		login.put("password", password);
		String landed = send(http, post("/responsive/default.asp?xt", login, 30).build());
		if (IVisionPages.isSignInPage(landed)) throw new LoginFailed();
		return http;
	}

	private String page(HttpClient http, String path) throws IOException, InterruptedException {
		return send(http, get(baseUrl + path, 60).build());
	}

	private static String send(HttpClient http, HttpRequest request) throws IOException, InterruptedException {
		HttpResponse<String> res = http.send(request, HttpResponse.BodyHandlers.ofString());
		check(res);
		return res.body();
	}

	private static void check(HttpResponse<String> res) throws IOException {
		if (res.statusCode() >= 400) throw new IOException("iVision answered " + res.statusCode());
	}

	private static HttpRequest.Builder get(String url, int timeoutSeconds) {
		return HttpRequest.newBuilder(URI.create(url))
			.timeout(Duration.ofSeconds(timeoutSeconds))
			.header("User-Agent", USER_AGENT)
			.GET();
	}

	private HttpRequest.Builder post(String path, Map<String, String> form, int timeoutSeconds) {
		String body = form.entrySet().stream()
			.map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
			.collect(Collectors.joining("&"));
		return HttpRequest.newBuilder(URI.create(baseUrl + path))
			.timeout(Duration.ofSeconds(timeoutSeconds))
			.header("Content-Type", "application/x-www-form-urlencoded")
			.header("User-Agent", USER_AGENT)
			.POST(HttpRequest.BodyPublishers.ofString(body));
	}

	private static String enc(String s) {
		return URLEncoder.encode(s, StandardCharsets.UTF_8);
	}
}
