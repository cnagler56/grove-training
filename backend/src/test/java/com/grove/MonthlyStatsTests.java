package com.grove;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;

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

import com.grove.Domain.MonthImport;
import com.grove.Domain.Role;
import com.grove.Domain.StatsImport.Status;
import com.grove.Repository.MonthImportRepository;
import com.grove.Repository.MonthlyStatRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Service.MonthlyStatsService;
import com.grove.Service.SalonUltimateClient;
import com.grove.Service.SalonUltimateReportTest;
import com.grove.Service.SessionService;

/** Monthly leaderboards: whole calendar months from Salon Ultimate. Made-up report pages only. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MonthlyStatsTests {

	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired MonthlyStatRepository stats;
	@Autowired MonthImportRepository imports;
	@Autowired MonthlyStatsService monthly;
	@MockBean SalonUltimateClient salonUltimate;
	@MockBean JavaMailSender mailSender;

	@BeforeEach
	void clean() throws Exception {
		stats.deleteAll();
		imports.deleteAll();
		sessions.deleteAll();
		users.deleteAll();
		when(salonUltimate.isConfigured()).thenReturn(true);
		when(salonUltimate.weekReport(any(), any())).thenReturn(SalonUltimateReportTest.REPORT);
		when(salonUltimate.stylistComparison(any(), any())).thenReturn(SalonUltimateReportTest.COMPARISON);
		when(salonUltimate.detailedServiceByEmployee(any(), any())).thenReturn(SalonUltimateReportTest.DETAILED_SERVICE);
	}

	@Test
	void aMonthInProgressRunsThroughYesterday() {
		YearMonth dec = YearMonth.of(2026, 12);
		assertThat(MonthlyStatsService.through(dec, LocalDate.of(2026, 12, 22))).isEqualTo(LocalDate.of(2026, 12, 21));
		assertThat(MonthlyStatsService.through(YearMonth.of(2026, 11), LocalDate.of(2026, 12, 22))).isEqualTo(LocalDate.of(2026, 11, 30));
		// On the 1st there's nothing finished yet.
		assertThat(MonthlyStatsService.through(dec, LocalDate.of(2026, 12, 1))).isBefore(dec.atDay(1));
	}

	@Test
	void pullsWhenNewDaysAreFinal() {
		YearMonth dec = YearMonth.of(2026, 12);
		LocalDateTime morning = LocalDateTime.of(2026, 12, 22, 7, 0);
		assertThat(MonthlyStatsService.due(dec, null, morning)).isTrue();
		MonthImport upToDate = new MonthImport(dec.atDay(1), Status.OK, null, 5, LocalDate.of(2026, 12, 21), morning);
		assertThat(MonthlyStatsService.due(dec, upToDate, morning.plusHours(5))).isFalse();
		// The next morning adds another day.
		assertThat(MonthlyStatsService.due(dec, upToDate, LocalDateTime.of(2026, 12, 23, 6, 30))).isTrue();
		// But not before 6am, when yesterday may still change.
		assertThat(MonthlyStatsService.due(dec, upToDate, LocalDateTime.of(2026, 12, 23, 3, 0))).isFalse();
		// A finished month pulled in full is done; a blocked one is retried after a while.
		YearMonth nov = YearMonth.of(2026, 11);
		MonthImport full = new MonthImport(nov.atDay(1), Status.OK, null, 5, LocalDate.of(2026, 11, 30), morning);
		assertThat(MonthlyStatsService.due(nov, full, morning.plusDays(3))).isFalse();
		MonthImport blocked = new MonthImport(nov.atDay(1), Status.BLOCKED, "open timecard", null, null, morning);
		assertThat(MonthlyStatsService.due(nov, blocked, morning.plusHours(1))).isFalse();
		assertThat(MonthlyStatsService.due(nov, blocked, morning.plusHours(7))).isTrue();
	}

	@Test
	void managersSeeEveryoneForAWholeMonth() throws Exception {
		Cookie owner = signUp("owner@grove.test", "Owner", "Person");
		Cookie ava = signUp("ava@grove.test", "Ava", "Stone");
		String month = YearMonth.now().minusMonths(1).toString();

		mvc.perform(post("/api/stats/import-month").param("month", month).cookie(ava)).andExpect(status().isForbidden());
		mvc.perform(post("/api/stats/import-month").param("month", month).cookie(owner))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("OK"))
			.andExpect(jsonPath("$.rowCount").value(2))
			.andExpect(jsonPath("$.through").value(YearMonth.parse(month).atEndOfMonth().toString()));
		// The whole calendar month, the 1st through the last day.
		LocalDate first = YearMonth.parse(month).atDay(1);
		verify(salonUltimate).weekReport(eq(first), eq(YearMonth.parse(month).atEndOfMonth()));

		mvc.perform(get("/api/stats/team/month").param("month", month).cookie(ava)).andExpect(status().isForbidden());
		mvc.perform(get("/api/stats/team/month").param("month", month).cookie(owner))
			.andExpect(jsonPath("$.monthStart").value(first.toString()))
			.andExpect(jsonPath("$.rows.length()").value(2))
			.andExpect(jsonPath("$.rows[0].name").value("Ava Stone"))
			.andExpect(jsonPath("$.rows[0].stats.serviceSales").value(1200.00))
			// Figured like the weekly boards: (1,150.50 + 20% of 49.50) / 30.5 hours.
			.andExpect(jsonPath("$.rows[0].stats.serviceSalesPerHour").value(38.05))
			.andExpect(jsonPath("$.rows[0].stats.services").value(44))
			.andExpect(jsonPath("$.lastImport.status").value("OK"));

		mvc.perform(get("/api/stats/team/month").param("month", "December").cookie(owner)).andExpect(status().isBadRequest());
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
