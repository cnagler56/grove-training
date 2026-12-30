package com.grove.Service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.grove.Repository.AppSettingRepository;
import com.grove.Repository.SalesHistoryRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Domain.Role;
import com.grove.Domain.User;
import jakarta.servlet.http.Cookie;

/** The ten best days. Made-up sales only. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SalesHistoryTest {

	private static final DateTimeFormatter US = DateTimeFormatter.ofPattern("MM/dd/yyyy");

	@Autowired SalesHistoryService service;
	@Autowired SalesHistoryRepository history;
	@Autowired AppSettingRepository settings;
	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@MockBean SalonUltimateClient salonUltimate;
	@MockBean JavaMailSender mailSender;

	/** The pretend salon's sales; days not here were closed. */
	private final Map<LocalDate, String[]> sales = new HashMap<>();

	@BeforeEach
	void setUp() throws Exception {
		clear();
		when(salonUltimate.dailySalesSummary(any(), any())).thenAnswer(i -> report(i.getArgument(0), i.getArgument(1)));
	}

	@AfterEach
	void clear() {
		history.deleteAll();
		settings.deleteAll(settings.findAll().stream().filter(s -> s.getKey().startsWith("sales-history.")
			|| s.getKey().equals("permission.VIEW_BEST_DAYS")).toList());
	}

	private String report(LocalDate from, LocalDate to) {
		StringBuilder b = new StringBuilder("<table><tr><td>Report period:</td><td>x</td></tr></table><table><tr><th>Date</th>"
			+ "<th>Service Sales</th><th>Retail Sales</th><th>Sales Tax</th></tr>");
		for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
			String[] s = sales.getOrDefault(d, new String[] { "0.00", "0.00" });
			b.append("<tr><td>" + d.format(US) + "</td><td>" + s[0] + "</td><td>" + s[1] + "</td><td>9.99</td></tr>");
		}
		return b + "<tr><td>Total:</td><td>9</td><td>9</td><td>9</td></tr></table><table><tr><th>Date</th><th>Cash Dep</th></tr>"
			+ "<tr><td>" + from.format(US) + "</td><td>99,999.00</td></tr></table>";
	}

	@Test
	void readsTheReport() throws Exception {
		sales.put(LocalDate.of(2026, 5, 1), new String[] { "1,234.50", "(20.00)" });
		var days = SalonUltimateReport.parseDailySales(report(LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 2)));
		assertThat(days).hasSize(2);
		assertThat(days.get(0)).isEqualTo(new SalonUltimateReport.DaySales(LocalDate.of(2026, 5, 1),
			new BigDecimal("1234.50"), new BigDecimal("-20.00")));
		assertThrows(IOException.class, () -> SalonUltimateReport.parseDailySales("<html>Reports</html>"));
	}

	@Test
	void fillsInAllMonthsAndRanksTheBestTen() throws Exception {
		LocalDateTime now = LocalDateTime.of(2026, 5, 20, 12, 0);
		// Twelve sales days, two of them in an older year beyond a five-month gap.
		sales.put(LocalDate.of(2025, 6, 10), new String[] { "9,000.00", "500.00" });
		sales.put(LocalDate.of(2025, 6, 11), new String[] { "100.00", "0.00" });
		for (int i = 1; i <= 10; i++) sales.put(LocalDate.of(2025, 12, i), new String[] { (1000 + i) + ".00", "10.00" });
		// Today isn't over, so it isn't counted.
		sales.put(now.toLocalDate(), new String[] { "99,000.00", "0.00" });

		service.pullDue(now);
		assertThat(service.bestDays().days().get(0).total()).isEqualByComparingTo("1020.00");
		service.pullDue(now);
		service.pullDue(now);

		var best = service.bestDays();
		assertThat(best.days()).hasSize(10);
		assertThat(best.days().get(0).date()).isEqualTo(LocalDate.of(2025, 6, 10));
		assertThat(best.days().get(0).total()).isEqualByComparingTo("9500.00");
		assertThat(best.days().get(1).date()).isEqualTo(LocalDate.of(2025, 12, 10));
		assertThat(best.since()).isEqualTo(LocalDate.of(2025, 6, 10));
		// Sundays get their own list: Dec 7, 2025 is the only Sunday with sales.
		assertThat(best.sundays()).hasSize(1);
		assertThat(best.sundays().get(0).date()).isEqualTo(LocalDate.of(2025, 12, 7));
		assertThat(best.sundays().get(0).total()).isEqualByComparingTo("1017.00");
		// Stops half a year before the first sale.
		assertThat(settings.findById(SalesHistoryService.OLDEST_KEY).orElseThrow().getValue())
			.isEqualTo(YearMonth.of(2024, 12).toString());
	}

	@Test
	void theNextMorningPicksUpYesterdayAndLateFixes() throws Exception {
		LocalDate day = LocalDate.of(2026, 5, 18);
		sales.put(day, new String[] { "2,000.00", "0.00" });
		service.pullDue(LocalDateTime.of(2026, 5, 20, 12, 0));
		sales.remove(day);
		sales.put(LocalDate.of(2026, 5, 20), new String[] { "3,000.00", "0.00" });
		service.pullDue(LocalDateTime.of(2026, 5, 21, 5, 0));
		assertThat(history.findById(day)).isPresent();
		service.pullDue(LocalDateTime.of(2026, 5, 21, 6, 7));
		assertThat(history.findById(day)).isEmpty();
		assertThat(history.findById(LocalDate.of(2026, 5, 20)).orElseThrow().getTotal()).isEqualByComparingTo("3000.00");
	}

	@Test
	void theOwnerDecidesWhoSeesIt() throws Exception {
		mvc.perform(get("/api/owner/best-days")).andExpect(status().isUnauthorized());
		sessions.deleteAll();
		users.deleteAll();
		Cookie owner = signUp("owner", Role.OWNER);
		Cookie gia = signUp("gia", Role.GENERAL_MANAGER);
		Cookie max = signUp("max", Role.MANAGER);
		Cookie lea = signUp("lea", Role.LEAD);
		Cookie ava = signUp("ava", Role.STYLIST);
		Cookie rae = signUp("rae", Role.RECEPTIONIST);
		Cookie cus = signUp("cus", Role.CUSTOMER);

		// Owners only, until an owner picks more roles.
		sees(owner, true);
		for (Cookie who : List.of(gia, max, lea, ava, rae, cus)) sees(who, false);

		share(gia, "\"STYLIST\"").andExpect(status().isForbidden());
		share(owner, "\"CUSTOMER\"").andExpect(status().isBadRequest());
		share(owner, "\"GENERAL_MANAGER\",\"STYLIST\"").andExpect(status().isOk());
		for (Cookie who : List.of(owner, gia, ava)) sees(who, true);
		for (Cookie who : List.of(max, lea, rae, cus)) sees(who, false);
		// The other owner sales numbers stay with owners.
		mvc.perform(get("/api/owner/daily-sales").cookie(gia)).andExpect(status().isForbidden());

		share(owner, "").andExpect(status().isOk());
		sees(gia, false);
		sees(owner, true);
	}

	private void sees(Cookie who, boolean yes) throws Exception {
		mvc.perform(get("/api/me/permissions").cookie(who)).andExpect(jsonPath("$.viewBestDays").value(yes));
		mvc.perform(get("/api/owner/best-days").cookie(who)).andExpect(yes ? status().isOk() : status().isForbidden());
	}

	private ResultActions share(Cookie who, String roles) throws Exception {
		return mvc.perform(put("/api/owner/permissions").cookie(who).contentType(MediaType.APPLICATION_JSON)
			.content("{\"roles\":{\"VIEW_BEST_DAYS\":[" + roles + "]}}"));
	}

	private Cookie signUp(String who, Role role) throws Exception {
		Cookie c = mvc.perform(post("/register").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + who
				+ "@grove.test\",\"password\":\"password123\",\"firstName\":\"" + who + "\",\"lastName\":\"Test\",\"teamCode\":\"test-code\"}"))
			.andReturn().getResponse().getCookie(SessionService.COOKIE_NAME);
		User u = users.findByEmail(who + "@grove.test").orElseThrow();
		u.setRoles(role);
		users.save(u);
		return c;
	}
}
