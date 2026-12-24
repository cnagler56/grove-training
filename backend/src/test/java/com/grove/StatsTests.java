package com.grove;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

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

import com.grove.Domain.Role;
import com.grove.Repository.PayCodeRepository;
import com.grove.Repository.PayMatrixRepository;
import com.grove.Repository.StatsImportRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Repository.WeeklyStatRepository;
import com.grove.Service.SalonUltimateClient;
import com.grove.Service.SalonUltimateReportTest;
import com.grove.Service.SessionService;
import com.grove.Service.StatsService;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class StatsTests {

	@Autowired com.grove.Repository.AppSettingRepository settings;
	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired WeeklyStatRepository stats;
	@Autowired StatsImportRepository imports;
	@Autowired StatsService statsService;
	@Autowired PayMatrixRepository payMatrix;
	@Autowired PayCodeRepository payCodes;
	@MockBean SalonUltimateClient salonUltimate;
	@MockBean JavaMailSender mailSender;

	@BeforeEach
	void clean() throws Exception {
		stats.deleteAll();
		imports.deleteAll();
		payMatrix.deleteAll();
		payCodes.deleteAll();
		// Other test classes in the same run may leave their own base rates behind.
		settings.findAll().stream().filter(s -> s.getKey().startsWith("pay.")).forEach(settings::delete);
		sessions.deleteAll();
		users.deleteAll();
		when(salonUltimate.isConfigured()).thenReturn(true);
		when(salonUltimate.weekReport(any(), any())).thenReturn(SalonUltimateReportTest.REPORT);
		when(salonUltimate.stylistComparison(any(), any())).thenReturn(SalonUltimateReportTest.COMPARISON);
		when(salonUltimate.detailedServiceByEmployee(any(), any())).thenReturn(SalonUltimateReportTest.DETAILED_SERVICE);
	}

	@Test
	void staffSeeOnlyTheirOwnWeeksAndManagersSeeEveryone() throws Exception {
		Cookie owner = signUp("owner@grove.test", "Owner", "Person");
		Cookie ava = signUp("ava@grove.test", "Ava", "Stone");
		Cookie mia = signUp("mia@grove.test", "Mia", "Cruz");
		LocalDate week = statsService.latestCompleteWeek();

		mvc.perform(post("/api/stats/import").param("week", week.toString()).cookie(ava))
			.andExpect(status().isForbidden());
		mvc.perform(post("/api/stats/import").param("week", week.toString()).cookie(owner))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("OK"))
			.andExpect(jsonPath("$.rowCount").value(2));

		// Ava's site name matches Salon Ultimate exactly, so she's linked automatically.
		mvc.perform(get("/api/stats/mine").cookie(ava))
			.andExpect(jsonPath("$.linked").value(true))
			.andExpect(jsonPath("$.weeks.length()").value(1))
			.andExpect(jsonPath("$.weeks[0].serviceSales").value(1200.00))
			// Like payroll: (1,150.50 after discounts + 20% of the 49.50 in discounts) ÷ 30.5 hours.
			.andExpect(jsonPath("$.weeks[0].serviceSalesPerHour").value(38.05))
			.andExpect(jsonPath("$.weeks[0].services").value(44))
			.andExpect(jsonPath("$.weeks[0].clients").value(31));
		// Mia's isn't ("Mia Cruz" vs "Mia De La Cruz"), so she sees nothing until a manager links her.
		mvc.perform(get("/api/stats/mine").cookie(mia))
			.andExpect(jsonPath("$.linked").value(false))
			.andExpect(jsonPath("$.weeks.length()").value(0));
		mvc.perform(get("/api/stats/team").cookie(mia)).andExpect(status().isForbidden());

		Long miaId = users.findByEmail("mia@grove.test").orElseThrow().getUserId();
		mvc.perform(put("/api/admin/team/" + miaId + "/salon-ultimate").cookie(owner)
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Ava Stone\"}"))
			.andExpect(status().isConflict());
		mvc.perform(put("/api/admin/team/" + miaId + "/salon-ultimate").cookie(owner)
				.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Mia De La Cruz\"}"))
			.andExpect(jsonPath("$.salonUltimateName").value("Mia De La Cruz"));
		mvc.perform(get("/api/stats/mine").cookie(mia))
			.andExpect(jsonPath("$.weeks[0].serviceSales").value(400.00));

		mvc.perform(get("/api/stats/team").cookie(owner))
			.andExpect(jsonPath("$.weekStart").value(week.toString()))
			.andExpect(jsonPath("$.rows.length()").value(2))
			.andExpect(jsonPath("$.rows[0].name").value("Ava Stone"))
			.andExpect(jsonPath("$.rows[0].stats.services").value(44))
			.andExpect(jsonPath("$.rows[1].stats.clients").value(9))
			.andExpect(jsonPath("$.lastImport.status").value("OK"));
	}

	@Test
	void eachStylistSeesOnlyTheirOwnPayRate() throws Exception {
		Cookie owner = signUp("owner@grove.test", "Owner", "Person");
		Cookie ava = signUp("ava@grove.test", "Ava", "Stone");
		Cookie manager = signUp("manager@grove.test", "Max", "Lee");
		Cookie desk = signUp("desk@grove.test", "Dee", "Desk");
		setRole("manager@grove.test", Role.MANAGER);
		setRole("desk@grove.test", Role.RECEPTIONIST);
		mvc.perform(post("/api/stats/import").param("week", statsService.latestCompleteWeek().toString()).cookie(owner))
			.andExpect(jsonPath("$.status").value("OK"));

		// No pay tables yet: no rate.
		mvc.perform(get("/api/stats/mine").cookie(ava)).andExpect(jsonPath("$.weeks[0].payRate").doesNotExist());

		String rules = "{\"matrix\":[{\"pph\":0,\"rate\":16},{\"pph\":38,\"rate\":17},{\"pph\":40,\"rate\":18}]}";
		mvc.perform(put("/api/owner/pay-rules").cookie(manager).contentType(MediaType.APPLICATION_JSON).content(rules))
			.andExpect(status().isForbidden());
		mvc.perform(put("/api/owner/pay-rules").cookie(owner).contentType(MediaType.APPLICATION_JSON).content(rules))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.matrix.length()").value(3))
			.andExpect(jsonPath("$.minimumRate").value(16.0));

		// (1150.50 + 49.50 × 0.2) ÷ 30.5 = 38.05 PPH → the $17 step.
		mvc.perform(get("/api/stats/mine").cookie(ava))
			.andExpect(jsonPath("$.weeks[0].pph").value(38.05))
			.andExpect(jsonPath("$.weeks[0].payRate").value(17.00))
			// $99 tips ÷ 30.5 floor hours = $3.25 an hour, on top of $17.00.
			.andExpect(jsonPath("$.weeks[0].tips").value(99.00))
			.andExpect(jsonPath("$.weeks[0].tipsPerHour").value(3.25))
			.andExpect(jsonPath("$.weeks[0].totalPerHour").value(20.25));
		// Managers see PPH on the leaderboards, never anyone's rate.
		mvc.perform(get("/api/stats/team").cookie(manager))
			.andExpect(jsonPath("$.rows[0].stats.pph").exists())
			.andExpect(jsonPath("$.rows[0].stats.payRate").doesNotExist())
			.andExpect(jsonPath("$.rows[0].stats.tips").doesNotExist());
		// Ava's Team profile shows her My week numbers: with pay for the owner (Payroll tab),
		// without it for a manager, and not at all to staff.
		Long avaId = users.findByEmail("ava@grove.test").orElseThrow().getUserId();
		mvc.perform(get("/api/admin/team/" + avaId + "/weeks").cookie(owner))
			.andExpect(jsonPath("$.linked").value(true))
			.andExpect(jsonPath("$.weeks[0].payRate").value(17.00))
			.andExpect(jsonPath("$.weeks[0].tips").value(99.00))
			.andExpect(jsonPath("$.weeks[0].totalPerHour").value(20.25));
		mvc.perform(get("/api/admin/team/" + avaId + "/weeks").cookie(manager))
			.andExpect(jsonPath("$.weeks[0].pph").value(38.05))
			.andExpect(jsonPath("$.weeks[0].services").value(44))
			.andExpect(jsonPath("$.weeks[0].payRate").doesNotExist())
			.andExpect(jsonPath("$.weeks[0].tips").doesNotExist());
		mvc.perform(get("/api/admin/team/" + avaId + "/weeks").cookie(ava)).andExpect(status().isForbidden());
		mvc.perform(get("/api/owner/pay-rules").cookie(manager)).andExpect(status().isForbidden());
		// Receptionists don't get My week.
		mvc.perform(get("/api/stats/mine").cookie(desk)).andExpect(status().isForbidden());
	}

	@Test
	void openTimecardsAreReportedInsteadOfSavingNothing() throws Exception {
		Cookie owner = signUp("owner@grove.test", "Owner", "Person");
		when(salonUltimate.weekReport(any(), any())).thenReturn(
			"Could Not Display Report. There are unclosed time cards for the following employees: Ava Stone on 10/22/2026. Close them.");
		mvc.perform(post("/api/stats/import").param("week", statsService.latestCompleteWeek().toString()).cookie(owner))
			.andExpect(jsonPath("$.status").value("BLOCKED"))
			.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Ava Stone on 10/22/2026")));
	}

	@Test
	void colorsTreatmentsAndWaxesWithTeamTotals() throws Exception {
		Cookie owner = signUp("owner@grove.test", "Owner", "Person");
		Cookie ava = signUp("ava@grove.test", "Ava", "Stone");
		LocalDate week = statsService.latestCompleteWeek();
		mvc.perform(post("/api/stats/import").param("week", week.toString()).cookie(owner))
			.andExpect(jsonPath("$.status").value("OK"));

		// Her own counts, plus the whole team's total (and nothing else about anyone else).
		mvc.perform(get("/api/stats/mine").cookie(ava))
			.andExpect(jsonPath("$.weeks[0].colors").value(5))
			.andExpect(jsonPath("$.weeks[0].treatments").value(0))
			.andExpect(jsonPath("$.weeks[0].waxes").value(4))
			.andExpect(jsonPath("$.teamWeeks[0].weekStart").value(week.toString()))
			.andExpect(jsonPath("$.teamWeeks[0].colors").value(5))
			.andExpect(jsonPath("$.teamWeeks[0].treatments").value(6))
			.andExpect(jsonPath("$.teamWeeks[0].waxes").value(4));
		mvc.perform(get("/api/stats/team").cookie(owner))
			.andExpect(jsonPath("$.teamWeeks[0].treatments").value(6))
			.andExpect(jsonPath("$.rows[1].stats.treatments").value(6));
	}

	@Test
	void receptionistsAreLeftOutOfColorsTreatmentsAndWaxes() throws Exception {
		Cookie owner = signUp("owner@grove.test", "Owner", "Person");
		signUp("ava@grove.test", "Ava", "Stone");
		mvc.perform(post("/api/stats/import").param("week", statsService.latestCompleteWeek().toString()).cookie(owner))
			.andExpect(jsonPath("$.status").value("OK"));
		setRole("ava@grove.test", Role.RECEPTIONIST);

		// Her other numbers stay; only the three counts go, from her row and the team's totals.
		mvc.perform(get("/api/stats/team").cookie(owner))
			.andExpect(jsonPath("$.rows[0].suName").value("Ava Stone"))
			.andExpect(jsonPath("$.rows[0].stats.services").value(44))
			.andExpect(jsonPath("$.rows[0].stats.colors").doesNotExist())
			.andExpect(jsonPath("$.rows[0].stats.treatments").doesNotExist())
			.andExpect(jsonPath("$.rows[0].stats.waxes").doesNotExist())
			.andExpect(jsonPath("$.rows[1].stats.treatments").value(6))
			.andExpect(jsonPath("$.teamWeeks[0].colors").value(0))
			.andExpect(jsonPath("$.teamWeeks[0].treatments").value(6))
			.andExpect(jsonPath("$.teamWeeks[0].waxes").value(0));
	}

	@Test
	void aFailedDetailedServiceStillSavesTheWeek() throws Exception {
		Cookie owner = signUp("owner@grove.test", "Owner", "Person");
		Cookie ava = signUp("ava@grove.test", "Ava", "Stone");
		when(salonUltimate.detailedServiceByEmployee(any(), any())).thenThrow(new java.io.IOException("server error"));
		mvc.perform(post("/api/stats/import").param("week", statsService.latestCompleteWeek().toString()).cookie(owner))
			.andExpect(jsonPath("$.status").value("OK"));
		mvc.perform(get("/api/stats/mine").cookie(ava))
			.andExpect(jsonPath("$.weeks[0].services").value(44))
			.andExpect(jsonPath("$.weeks[0].colors").doesNotExist());
	}

	@Test
	void aFailedStylistComparisonStillSavesTheWeek() throws Exception {
		Cookie owner = signUp("owner@grove.test", "Owner", "Person");
		Cookie ava = signUp("ava@grove.test", "Ava", "Stone");
		when(salonUltimate.stylistComparison(any(), any())).thenThrow(new java.io.IOException("timed out"));
		mvc.perform(post("/api/stats/import").param("week", statsService.latestCompleteWeek().toString()).cookie(owner))
			.andExpect(jsonPath("$.status").value("OK"));
		mvc.perform(get("/api/stats/mine").cookie(ava))
			.andExpect(jsonPath("$.weeks[0].serviceSales").value(1200.00))
			.andExpect(jsonPath("$.weeks[0].services").doesNotExist());
	}

	@Test
	void unfinishedWeeksCantBePulled() throws Exception {
		Cookie owner = signUp("owner@grove.test", "Owner", "Person");
		mvc.perform(post("/api/stats/import").param("week", statsService.latestCompleteWeek().plusWeeks(1).toString()).cookie(owner))
			.andExpect(status().isBadRequest());
	}

	private void setRole(String email, Role role) {
		var u = users.findByEmail(email).orElseThrow();
		u.setRoles(role);
		users.save(u);
	}

	private Cookie signUp(String email, String first, String last) throws Exception {
		Cookie c = mvc.perform(post("/register").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"" + email + "\",\"password\":\"password1\",\"teamCode\":\"test-code\",\"firstName\":\""
					+ first + "\",\"lastName\":\"" + last + "\"}"))
			.andExpect(status().isCreated())
			.andReturn().getResponse().getCookie(SessionService.COOKIE_NAME);
		if (email.startsWith("owner")) {
			var u = users.findByEmail(email).orElseThrow();
			u.setRoles(Role.OWNER);
			users.save(u);
		}
		return c;
	}
}
