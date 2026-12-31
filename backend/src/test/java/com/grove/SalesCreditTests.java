package com.grove;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import jakarta.servlet.http.Cookie;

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

import com.grove.Domain.PayMatrixRow;
import com.grove.Domain.Role;
import com.grove.Domain.WeeklyStat;
import com.grove.Repository.AppSettingRepository;
import com.grove.Repository.PayCodeRepository;
import com.grove.Repository.PayMatrixRepository;
import com.grove.Repository.SalesCreditRepository;
import com.grove.Repository.StatsImportRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Repository.WeeklyStatRepository;
import com.grove.Service.SalonUltimateClient;
import com.grove.Service.SessionService;
import com.grove.Service.StatsService;
import com.grove.Service.SalonUltimateReportTest;

/** Sales credits: services the owner credits to a stylist that Salon Ultimate didn't record. Names are made up. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SalesCreditTests {

	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired WeeklyStatRepository stats;
	@Autowired StatsImportRepository imports;
	@Autowired SalesCreditRepository credits;
	@Autowired PayMatrixRepository matrix;
	@Autowired PayCodeRepository codes;
	@Autowired AppSettingRepository settings;
	@Autowired StatsService statsService;
	@MockBean SalonUltimateClient salonUltimate;
	@MockBean JavaMailSender mailSender;

	private Cookie owner;
	/** The Dec 11 check pays Nov 21 to Dec 4; week 1 starts Saturday Nov 21. */
	private final LocalDate check = LocalDate.of(2026, 12, 11);
	private final LocalDate week1 = LocalDate.of(2026, 11, 21);

	@BeforeEach
	void setUp() throws Exception {
		credits.deleteAll();
		stats.deleteAll();
		imports.deleteAll();
		matrix.deleteAll();
		codes.deleteAll();
		settings.findAll().stream().filter(s -> s.getKey().startsWith("pay.")).forEach(settings::delete);
		sessions.deleteAll();
		users.deleteAll();
		owner = signUp("owner@grove.test", "Owner", "Person");
		signUp("ava@grove.test", "Ava", "Stone");
		var u = users.findByEmail("ava@grove.test").orElseThrow();
		u.setRoles(Role.STYLIST);
		u.setSalonUltimateName("Ava Stone");
		users.save(u);
		// $16 minimum; $16.50 from 39 PPH.
		matrix.saveAll(List.of(new PayMatrixRow(new BigDecimal("39"), new BigDecimal("16.50")),
			new PayMatrixRow(new BigDecimal("45"), new BigDecimal("17.25"))));
		when(salonUltimate.isConfigured()).thenReturn(false); // no background catch-up mid-test
	}

	@Test
	void aCreditRaisesPayAndLeaderboardSalesAndSurvivesARePull() throws Exception {
		// $380 over 10 floor hours is 38 PPH: under 39, so the $16 minimum.
		stats.save(stat("Ava Stone", "10", "380"));
		mvc.perform(get("/api/payroll/report").param("checkDate", check.toString()).cookie(owner))
			.andExpect(jsonPath("$.rows[0].week1.rate").value(16.00));

		// The owner's $45 haircut on Tuesday that week: 42.5 PPH, so $16.50.
		credit("Ava Stone", "2026-11-24", "45", "Owner's haircut").andExpect(status().isCreated())
			.andExpect(jsonPath("$.weekStart").value(week1.toString()))
			.andExpect(jsonPath("$.counted").value(true));
		mvc.perform(get("/api/payroll/report").param("checkDate", check.toString()).cookie(owner))
			.andExpect(jsonPath("$.rows[0].week1.pph").value(42.5))
			.andExpect(jsonPath("$.rows[0].week1.rate").value(16.50))
			.andExpect(jsonPath("$.rows[0].week1.credit").value(45));
		// Leaderboards count it too.
		mvc.perform(get("/api/stats/team").param("week", week1.toString()).cookie(owner))
			.andExpect(jsonPath("$.rows[0].stats.serviceSales").value(425));
		mvc.perform(get("/api/payroll/credits").param("checkDate", check.toString()).cookie(owner))
			.andExpect(jsonPath("$.credits.length()").value(1))
			.andExpect(jsonPath("$.credits[0].name").value("Stone, Ava"))
			.andExpect(jsonPath("$.credits[0].note").value("Owner's haircut"))
			.andExpect(jsonPath("$.people[0]").value("Ava Stone"));

		// Pulling the week again from Salon Ultimate keeps the credit.
		when(salonUltimate.isConfigured()).thenReturn(true);
		when(salonUltimate.weekReport(any(), any())).thenReturn(SalonUltimateReportTest.REPORT);
		statsService.importWeek(week1);
		WeeklyStat repulled = stats.findByWeekStart(week1).stream().filter(s -> s.getSuName().equals("Ava Stone")).findFirst().orElseThrow();
		assertThat(repulled.getCreditedSales()).isEqualByComparingTo("45");
		when(salonUltimate.isConfigured()).thenReturn(false);

		// Removing it takes it back off.
		Long id = credits.findAll().get(0).getId();
		mvc.perform(delete("/api/payroll/credits/" + id).cookie(owner)).andExpect(status().isNoContent());
		assertThat(stats.findByWeekStart(week1).stream().filter(s -> s.getSuName().equals("Ava Stone")).findFirst().orElseThrow()
			.getCreditedSales()).isNull();
	}

	@Test
	void creditsAreChecked() throws Exception {
		stats.save(stat("Ava Stone", "10", "380"));
		credit("Ava Stone", LocalDate.now().plusDays(2).toString(), "45", null).andExpect(status().isBadRequest());
		credit("Nobody Here", "2026-11-24", "45", null).andExpect(status().isBadRequest());
		credit("Ava Stone", "2026-11-24", "0", null).andExpect(status().isBadRequest());
		credit("Ava Stone", "2026-11-24", "4.555", null).andExpect(status().isBadRequest());
		// A day in a week Salon Ultimate hasn't reported yet: saved, counts once it's pulled.
		credit("ava stone", "2026-11-30", "30", null).andExpect(status().isCreated())
			.andExpect(jsonPath("$.suName").value("Ava Stone"))
			.andExpect(jsonPath("$.counted").value(false));
	}

	@Test
	void managersAndGeneralManagersAddCreditsWithoutSeeingPay() throws Exception {
		stats.save(stat("Ava Stone", "10", "380"));
		for (Role role : List.of(Role.GENERAL_MANAGER, Role.MANAGER)) {
			Cookie who = signUpAs(role);
			mvc.perform(get("/api/me/permissions").cookie(who))
				.andExpect(jsonPath("$.salesCredits").value(true)).andExpect(jsonPath("$.viewPayroll").value(false));
			mvc.perform(get("/api/payroll/periods").cookie(who)).andExpect(status().isOk());
			mvc.perform(post("/api/payroll/credits").cookie(who).contentType(MediaType.APPLICATION_JSON).content(CREDIT))
				.andExpect(status().isCreated());
			mvc.perform(get("/api/payroll/credits").param("checkDate", check.toString()).cookie(who))
				.andExpect(jsonPath("$.credits.length()").value(1));
			mvc.perform(delete("/api/payroll/credits/" + credits.findAll().get(0).getId()).cookie(who)).andExpect(status().isNoContent());
			mvc.perform(get("/api/payroll/report").param("checkDate", check.toString()).cookie(who)).andExpect(status().isForbidden());
		}
		for (Role role : List.of(Role.LEAD, Role.STYLIST, Role.RECEPTIONIST)) {
			Cookie who = signUpAs(role);
			mvc.perform(get("/api/me/permissions").cookie(who)).andExpect(jsonPath("$.salesCredits").value(false));
			mvc.perform(get("/api/payroll/periods").cookie(who)).andExpect(status().isForbidden());
			mvc.perform(get("/api/payroll/credits").param("checkDate", check.toString()).cookie(who)).andExpect(status().isForbidden());
			mvc.perform(post("/api/payroll/credits").cookie(who).contentType(MediaType.APPLICATION_JSON).content(CREDIT))
				.andExpect(status().isForbidden());
			mvc.perform(delete("/api/payroll/credits/1").cookie(who)).andExpect(status().isForbidden());
		}
	}

	@Test
	void onlyOwnersCreditThemselves() throws Exception {
		stats.save(stat("Ava Stone", "10", "380"));
		stats.save(stat("Gia Ray", "10", "380"));
		stats.save(stat("Gee Ray", "10", "380"));
		for (Role role : List.of(Role.GENERAL_MANAGER, Role.MANAGER)) {
			Cookie who = signUpAs(role);
			// By their own name, and by the Salon Ultimate name they're linked to.
			var u = users.findByEmail(role.name().toLowerCase() + "@grove.test").orElseThrow();
			u.setSalonUltimateName("Gee Ray");
			users.save(u);
			for (String self : List.of("Gia Ray", "gee ray")) {
				mvc.perform(post("/api/payroll/credits").cookie(who).contentType(MediaType.APPLICATION_JSON)
						.content(CREDIT.replace("Ava Stone", self)))
					.andExpect(status().isForbidden());
			}
			mvc.perform(get("/api/payroll/credits").param("checkDate", check.toString()).cookie(who))
				.andExpect(jsonPath("$.people.length()").value(1)).andExpect(jsonPath("$.people[0]").value("Ava Stone"));
			u.setSalonUltimateName(null);
			users.save(u);
		}
		assertThat(credits.findAll()).isEmpty();

		var o = users.findByEmail("owner@grove.test").orElseThrow();
		o.setSalonUltimateName("Gee Ray");
		users.save(o);
		credit("Gee Ray", "2026-11-24", "45", null).andExpect(status().isCreated());
	}

	private static final String CREDIT = "{\"suName\":\"Ava Stone\",\"date\":\"2026-11-24\",\"amount\":45}";

	private Cookie signUpAs(Role role) throws Exception {
		String email = role.name().toLowerCase() + "@grove.test";
		Cookie c = signUp(email, "Gia", "Ray");
		var u = users.findByEmail(email).orElseThrow();
		u.setRoles(role);
		users.save(u);
		return c;
	}

	private ResultActions credit(String name, String date, String amount, String note) throws Exception {
		return mvc.perform(post("/api/payroll/credits").cookie(owner).contentType(MediaType.APPLICATION_JSON)
			.content("{\"suName\":\"" + name + "\",\"date\":\"" + date + "\",\"amount\":" + amount
				+ ",\"note\":" + (note == null ? "null" : "\"" + note + "\"") + "}"));
	}

	private WeeklyStat stat(String name, String hours, String sales) {
		WeeklyStat s = new WeeklyStat();
		s.setWeekStart(week1);
		s.setSuName(name);
		s.setFloorHours(new BigDecimal(hours));
		s.setOffFloorHours(BigDecimal.ZERO);
		s.setServiceSales(new BigDecimal(sales));
		s.setNetServiceSales(new BigDecimal(sales));
		s.setRetailSales(BigDecimal.ZERO);
		s.setProductPerGuest(BigDecimal.ZERO);
		s.setTips(BigDecimal.ZERO);
		return s;
	}

	private Cookie signUp(String email, String first, String last) throws Exception {
		return mvc.perform(post("/register").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"" + email + "\",\"password\":\"password1\",\"teamCode\":\"test-code\",\"firstName\":\""
					+ first + "\",\"lastName\":\"" + last + "\"}"))
			.andExpect(status().isCreated())
			.andReturn().getResponse().getCookie(SessionService.COOKIE_NAME);
	}
}
