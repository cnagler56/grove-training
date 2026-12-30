package com.grove;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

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

import com.grove.Domain.GuessQuestion;
import com.grove.Domain.MonthImport;
import com.grove.Domain.MonthlyStat;
import com.grove.Domain.Role;
import com.grove.Domain.SalesCredit;
import com.grove.Domain.StatsImport.Status;
import com.grove.Domain.User;
import com.grove.Repository.AppSettingRepository;
import com.grove.Repository.MonthImportRepository;
import com.grove.Repository.MonthlyStatRepository;
import com.grove.Repository.SalesCreditRepository;
import com.grove.Repository.TeamGuessRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Service.SessionService;

/** The year's guesses, with made-up people and numbers. */
@SpringBootTest(properties = {"app.team-guesses.year=2025", "app.team-guesses.ask-until=2999-12-31",
	"spring.datasource.url=jdbc:h2:mem:guesses;MODE=MySQL;DB_CLOSE_DELAY=-1"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TeamGuessTests {

	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired TeamGuessRepository guesses;
	@Autowired MonthlyStatRepository stats;
	@Autowired MonthImportRepository imports;
	@Autowired SalesCreditRepository credits;
	@Autowired AppSettingRepository settings;
	@MockBean JavaMailSender mailSender;

	private Cookie owner, gm, ava, bo, rae;
	private long avaId, boId, gmId, raeId;

	@BeforeEach
	void clear() throws Exception {
		guesses.deleteAll();
		stats.deleteAll();
		imports.deleteAll();
		credits.deleteAll();
		settings.deleteAll();
		sessions.deleteAll();
		users.deleteAll();
		owner = signUp("owner", "Olive", "Owner", Role.OWNER);
		gm = signUp("gia", "Gia", "Ray", Role.GENERAL_MANAGER);
		ava = signUp("ava", "Ava", "Stone", Role.STYLIST);
		bo = signUp("bo", "Bo", "Reed", Role.STYLIST);
		rae = signUp("rae", "Rae", "Cole", Role.RECEPTIONIST);
		gmId = id("gia");
		avaId = id("ava");
		boId = id("bo");
		raeId = id("rae");
	}

	@Test
	void everyoneIsAskedOnceAndMustAnswerEverything() throws Exception {
		mvc.perform(get("/api/team-guesses")).andExpect(status().isUnauthorized());
		for (Cookie who : List.of(owner, gm, ava, rae)) {
			mvc.perform(get("/api/team-guesses").cookie(who))
				.andExpect(jsonPath("$.ask").value(true))
				.andExpect(jsonPath("$.questions", hasSize(8)))
				.andExpect(jsonPath("$.people[*].name").value(contains("Ava Stone", "Bo Reed", "Gia Ray", "Rae Cole")));
		}
		// Missing one, or picking someone who isn't an employee.
		send(ava, "{\"picks\":{\"PPG\":" + boId + "}}").andExpect(status().isBadRequest());
		guess(ava, id("owner")).andExpect(status().isBadRequest());
		assertThat(guesses.findAll()).isEmpty();

		guess(ava, boId).andExpect(status().isNoContent());
		mvc.perform(get("/api/team-guesses").cookie(ava)).andExpect(jsonPath("$.ask").value(false));
		guess(ava, avaId).andExpect(status().isConflict());
		assertThat(guesses.findAll()).hasSize(8).allMatch(g -> g.getPickedId() == boId);

		// Customers aren't asked.
		User u = users.findByEmail("bo@grove.test").orElseThrow();
		u.setRoles(Role.CUSTOMER);
		users.save(u);
		mvc.perform(get("/api/team-guesses").cookie(bo)).andExpect(jsonPath("$.ask").value(false));
		guess(bo, avaId).andExpect(status().isForbidden());
	}

	@Test
	void onlyOwnersSeeResultsOrSetAnswers() throws Exception {
		for (Cookie who : List.of(gm, ava, rae)) {
			mvc.perform(get("/api/team-guesses/results").cookie(who)).andExpect(status().isForbidden());
			answer(who, "LATE", avaId).andExpect(status().isForbidden());
		}
		mvc.perform(get("/api/team-guesses/results").cookie(owner)).andExpect(status().isOk());
	}

	@Test
	void theYearIsAddedUpAndTheClosestGuessWins() throws Exception {
		// Ava: 200 clients, $6,000 services + $400 retail. Bo: 100 clients, $4,000 + $500.
		month(1, "Ava Stone", 100, "3000", "200", 5, 9, "80");
		month(2, "Ava Stone", 100, "3000", "200", 5, 9, "80");
		month(1, "Bo Reed", 100, "4000", "500", 30, 2, "90");
		// Too few clients for an average, and receptionists don't count for treatments.
		month(1, "Rae Cole", 5, "0", "400", 99, 0, "200");
		// Another year, and someone who isn't on the team, are left out.
		stats.save(stat(LocalDate.of(2024, 12, 1), "Bo Reed", 100, "90000", "0", 0, 0, "900"));
		month(1, "Cy Park", 500, "99000", "9000", 99, 99, "999");
		imports.save(new MonthImport(LocalDate.of(2025, 1, 1), Status.OK, null, 3, LocalDate.of(2025, 1, 31), LocalDateTime.now()));

		guess(ava, avaId).andExpect(status().isNoContent());
		guess(gm, boId).andExpect(status().isNoContent());

		results().andExpect(jsonPath("$.year").value(2025))
			.andExpect(jsonPath("$.through").value("2025-01-31"))
			.andExpect(jsonPath("$.missing", hasSize(11)))
			.andExpect(jsonPath("$.answered").value(6))
			.andExpect(jsonPath("$.notAnswered").value(contains("Bo Reed", "Olive Owner", "Rae Cole")))
			// PPG: Bo 5.00, Ava 2.00.
			.andExpect(jsonPath("$.questions[0].top[*].name").value(contains("Bo Reed", "Ava Stone")))
			.andExpect(jsonPath("$.questions[0].top[0].value").value(5.0))
			// Treatments: Bo 30, Ava 10.
			.andExpect(jsonPath("$.questions[1].top[*].name").value(contains("Bo Reed", "Ava Stone")))
			// Sales: Ava 6,400, Bo 4,500, Rae 400.
			.andExpect(jsonPath("$.questions[2].top[0].value").value(6400.0))
			.andExpect(jsonPath("$.questions[2].top[*].name").value(contains("Ava Stone", "Bo Reed", "Rae Cole")))
			// Average ticket: Bo 45, Ava 32.
			.andExpect(jsonPath("$.questions[3].top[0].value").value(45.0))
			.andExpect(jsonPath("$.questions[4].top[0].name").value("Ava Stone"))
			// Hours: Rae 200, Ava 160, Bo 90.
			.andExpect(jsonPath("$.questions[5].top[*].name").value(contains("Rae Cole", "Ava Stone", "Bo Reed")))
			// Gia picked Bo: 3+3+2+3+2+1 = 14. Ava picked herself: 2+2+3+2+3+2 = 14, but fewer leaders.
			.andExpect(jsonPath("$.scores[0].name").value("Gia Ray"))
			.andExpect(jsonPath("$.scores[0].right").value(3))
			.andExpect(jsonPath("$.scores[0].points").value(14))
			.andExpect(jsonPath("$.scores[1].name").value("Ava Stone"))
			.andExpect(jsonPath("$.scores[1].right").value(2))
			.andExpect(jsonPath("$.scores[1].points").value(14));

		// A credited service counts toward sales.
		SalesCredit c = new SalesCredit();
		c.setSuName("Bo Reed");
		c.setDate(LocalDate.of(2025, 1, 10));
		c.setWeekStart(LocalDate.of(2025, 1, 4));
		c.setAmount(new BigDecimal("2000"));
		credits.save(c);
		results().andExpect(jsonPath("$.questions[2].top[0].name").value("Bo Reed"))
			.andExpect(jsonPath("$.questions[2].top[0].value").value(6500.0));
	}

	@Test
	void theOwnerPicksWhoIsLateAndEarliest() throws Exception {
		guess(ava, boId).andExpect(status().isNoContent());
		results().andExpect(jsonPath("$.answered").value(0)).andExpect(jsonPath("$.scores[0].points").value(0));
		answer(owner, "LATE", boId).andExpect(status().isOk())
			.andExpect(jsonPath("$.questions[6].answerId").value(boId))
			.andExpect(jsonPath("$.answered").value(1))
			.andExpect(jsonPath("$.scores[0].points").value(3));
		answer(owner, "EARLIEST", raeId).andExpect(jsonPath("$.questions[7].top[0].name").value("Rae Cole"))
			.andExpect(jsonPath("$.scores[0].points").value(3));
		answer(owner, "LATE", null).andExpect(jsonPath("$.questions[6].answerId").isEmpty());
		answer(owner, "SALES", boId).andExpect(status().isBadRequest());
		answer(owner, "NOPE", boId).andExpect(status().isBadRequest());
	}

	@Test
	void deletingAnAccountRemovesItsGuesses() throws Exception {
		guess(ava, boId).andExpect(status().isNoContent());
		guess(bo, gmId).andExpect(status().isNoContent());
		mvc.perform(delete("/api/admin/team/" + boId).cookie(owner)).andExpect(status().is2xxSuccessful());
		assertThat(guesses.findAll()).isEmpty();
	}

	private ResultActions results() throws Exception {
		return mvc.perform(get("/api/team-guesses/results").cookie(owner)).andExpect(status().isOk());
	}

	private ResultActions guess(Cookie who, long picked) throws Exception {
		return send(who, "{\"picks\":{" + Arrays.stream(GuessQuestion.values())
			.map(q -> "\"" + q.name() + "\":" + picked).collect(Collectors.joining(",")) + "}}");
	}

	private ResultActions send(Cookie who, String body) throws Exception {
		return mvc.perform(post("/api/team-guesses").cookie(who).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions answer(Cookie who, String question, Long userId) throws Exception {
		return mvc.perform(put("/api/team-guesses/answer").cookie(who).contentType(MediaType.APPLICATION_JSON)
			.content("{\"question\":\"" + question + "\",\"userId\":" + userId + "}"));
	}

	private void month(int month, String name, int clients, String services, String retail, int treatments, int waxes, String hours) {
		stats.save(stat(LocalDate.of(2025, month, 1), name, clients, services, retail, treatments, waxes, hours));
	}

	private static MonthlyStat stat(LocalDate month, String name, int clients, String services, String retail, int treatments,
			int waxes, String hours) {
		MonthlyStat s = new MonthlyStat();
		s.setMonthStart(month);
		s.setSuName(name);
		s.setClients(clients);
		s.setNetServiceSales(new BigDecimal(services));
		s.setRetailSales(new BigDecimal(retail));
		s.setTreatments(treatments);
		s.setWaxes(waxes);
		s.setFloorHours(new BigDecimal(hours));
		return s;
	}

	private long id(String who) {
		return users.findByEmail(who + "@grove.test").orElseThrow().getUserId();
	}

	private Cookie signUp(String who, String first, String last, Role role) throws Exception {
		Cookie c = mvc.perform(post("/register").contentType(MediaType.APPLICATION_JSON).content(
				"{\"email\":\"" + who + "@grove.test\",\"password\":\"password123\",\"firstName\":\"" + first + "\",\"lastName\":\"" + last
					+ "\",\"teamCode\":\"test-code\"}"))
			.andReturn().getResponse().getCookie(SessionService.COOKIE_NAME);
		User u = users.findByEmail(who + "@grove.test").orElseThrow();
		u.setRoles(role);
		if (role != Role.OWNER) u.setSalonUltimateName(first + " " + last);
		users.save(u);
		return c;
	}
}
