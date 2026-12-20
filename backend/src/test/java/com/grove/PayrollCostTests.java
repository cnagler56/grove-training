package com.grove;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.grove.Domain.AppSetting;
import com.grove.Domain.SalesHistoryDay;
import com.grove.Domain.WeeklyStat;
import com.grove.Repository.AppSettingRepository;
import com.grove.Repository.PayrollCostRepository;
import com.grove.Repository.SalesHistoryRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Repository.WeeklyStatRepository;
import com.grove.Service.SalonUltimateClient;
import com.grove.Service.SessionService;

/** Payroll cost against sales. Made-up numbers only. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PayrollCostTests {

	private static final String URL = "/api/owner/payroll-costs";

	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired PayrollCostRepository costs;
	@Autowired WeeklyStatRepository stats;
	@Autowired SalesHistoryRepository history;
	@Autowired AppSettingRepository settings;
	@MockBean SalonUltimateClient salonUltimate;
	@MockBean JavaMailSender mailSender;

	private Cookie owner;
	private Cookie stylist;

	@BeforeEach
	void setUp() throws Exception {
		clear();
		sessions.deleteAll();
		users.deleteAll();
		owner = signUp("owner@grove.test");
		stylist = signUp("ava@grove.test");
		// The Nov 27, 2026 check pays Nov 7 to Nov 20.
		sale("2026-11-06", "5000");
		sale("2026-11-07", "6000");
		sale("2026-11-20", "4000");
		sale("2026-11-21", "5000");
	}

	@AfterEach
	void clear() {
		costs.deleteAll();
		stats.deleteAll();
		history.deleteAll();
		settings.deleteAll(settings.findAll().stream().filter(s -> s.getKey().startsWith("sales-history.")).toList());
	}

	private void sale(String date, String amount) {
		history.save(new SalesHistoryDay(LocalDate.parse(date), new BigDecimal(amount), BigDecimal.ZERO));
	}

	private void salesReadThrough(String oldestMonth, String refreshed) {
		settings.save(new AppSetting("sales-history.oldest-month", oldestMonth));
		settings.save(new AppSetting("sales-history.refreshed", refreshed));
	}

	private Cookie signUp(String email) throws Exception {
		return mvc.perform(post("/register").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"" + email + "\",\"password\":\"made-up-pass-1\",\"firstName\":\"Test\",\"lastName\":\"Person\",\"teamCode\":\"test-code\"}"))
			.andReturn().getResponse().getCookie(SessionService.COOKIE_NAME);
	}

	private ResultActions save(String check, String total, String tips) throws Exception {
		return mvc.perform(put(URL).cookie(owner).contentType(MediaType.APPLICATION_JSON)
			.content("{\"checkDate\":\"" + check + "\",\"total\":" + total + ",\"tips\":" + tips + "}"));
	}

	@Test
	void costLeavesOutTips() throws Exception {
		salesReadThrough("2026-10", "2026-11-21");
		save("2026-11-27", "6500", "1500").andExpect(status().isOk())
			.andExpect(jsonPath("$.rows[0].cost").value(5000.0))
			// Only the two weeks the check pays for.
			.andExpect(jsonPath("$.rows[0].sales").value(10000.0))
			.andExpect(jsonPath("$.rows[0].percent").value(50.0))
			.andExpect(jsonPath("$.averagePercent").value(50.0));
		// Saving again replaces it.
		save("2026-11-27", "5500", "1500").andExpect(jsonPath("$.rows.length()").value(1))
			.andExpect(jsonPath("$.rows[0].percent").value(40.0));
		mvc.perform(delete(URL + "/2026-11-27").cookie(owner)).andExpect(status().isOk())
			.andExpect(jsonPath("$.rows.length()").value(0));
	}

	@Test
	void waitsUntilAllTheSalesAreIn() throws Exception {
		save("2026-11-27", "6500", "1500").andExpect(jsonPath("$.rows[0].percent").isEmpty());
		salesReadThrough("2026-12", "2026-12-01");
		mvc.perform(get(URL).cookie(owner)).andExpect(jsonPath("$.rows[0].sales").isEmpty());
		salesReadThrough("2026-10", "2026-11-20");
		mvc.perform(get(URL).cookie(owner)).andExpect(jsonPath("$.rows[0].sales").isEmpty())
			.andExpect(jsonPath("$.averagePercent").isEmpty());
	}

	@Test
	void offersTheTeamsTipsOnceBothWeeksArePulled() throws Exception {
		week("2026-11-07", "Ava Stone", "100.25");
		week("2026-11-07", "Ben Reed", "50");
		mvc.perform(get(URL).cookie(owner)).andExpect(jsonPath("$.periods[?(@.checkDate=='2026-11-27')].tips").value((Object) null));
		week("2026-11-14", "Ava Stone", "200");
		mvc.perform(get(URL).cookie(owner)).andExpect(jsonPath("$.periods[?(@.checkDate=='2026-11-27')].tips").value(350.25));
	}

	private void week(String start, String name, String tips) {
		WeeklyStat s = new WeeklyStat();
		s.setWeekStart(LocalDate.parse(start));
		s.setSuName(name);
		s.setFloorHours(BigDecimal.TEN);
		s.setOffFloorHours(BigDecimal.ZERO);
		s.setTips(new BigDecimal(tips));
		s.setServiceSales(BigDecimal.ZERO);
		s.setNetServiceSales(BigDecimal.ZERO);
		s.setRetailSales(BigDecimal.ZERO);
		s.setProductPerGuest(BigDecimal.ZERO);
		stats.save(s);
	}

	@Test
	void checksWhatIsTyped() throws Exception {
		save("2026-11-26", "6500", "1500").andExpect(status().isBadRequest());
		save("2026-11-27", "1000", "1500").andExpect(status().isBadRequest());
		save("2026-11-27", "0", "0").andExpect(status().isBadRequest());
		save("2026-11-27", "6500", "null").andExpect(status().isBadRequest());
		save("2026-11-27", "6500", "-1").andExpect(status().isBadRequest());
	}

	@Test
	void onlyForOwners() throws Exception {
		mvc.perform(get(URL)).andExpect(status().isUnauthorized());
		mvc.perform(get(URL).cookie(stylist)).andExpect(status().isForbidden());
		mvc.perform(put(URL).cookie(stylist).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
	}
}
