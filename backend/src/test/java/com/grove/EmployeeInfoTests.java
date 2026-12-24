package com.grove;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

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

import com.grove.Domain.Role;
import com.grove.Repository.AppSettingRepository;
import com.grove.Repository.EmployeeIdViewRepository;
import com.grove.Repository.EmployeeInfoRepository;
import com.grove.Repository.UserNotificationRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Service.SessionService;
import com.jayway.jsonpath.JsonPath;

/** Onboarding: the private link, filling everything out, signing, who can see what, and erasing ID numbers. */
@SpringBootTest(properties = "app.employee-info-key=MDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTIzNDU2Nzg5MDE=")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EmployeeInfoTests {

	private static final String API = "/api/employee-info";
	private static final String PERSONAL = "\"firstName\":\"Robin\",\"lastName\":\"Vale\",\"phone\":\"555-555-0100\",\"birthday\":\"1999-04-02\","
		+ "\"address\":\"1 Test St\",\"county\":\"Hennepin\"";
	private static final String HIRE = "{\"employee\":{\"firstName\":\"Robin\",\"lastName\":\"Vale\",\"email\":\"robin@grove.test\","
		+ "\"hireDate\":\"2026-12-28\",\"role\":\"STYLIST\"},\"hiring\":{\"position\":\"Stylist\",\"payRate\":\"$16.5\",\"leadFrom\":\"A friend\"}}";

	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired EmployeeInfoRepository infos;
	@Autowired EmployeeIdViewRepository idViews;
	@Autowired AppSettingRepository settings;
	@Autowired UserNotificationRepository inbox;
	@Autowired com.grove.Repository.NewHireChecklistRepository checklists;
	@MockBean JavaMailSender mailSender;

	private Cookie owner;
	private Cookie gm;
	private Cookie max;
	private Cookie ava;
	private long gmId;
	private long avaId;

	@BeforeEach
	void setUp() throws Exception {
		clear();
		owner = signUp("owner@grove.test", "Owner");
		gm = signUp("gia@grove.test", "Gia");
		max = signUp("max@grove.test", "Max");
		ava = signUp("ava@grove.test", "Ava");
		gmId = setRole("gia@grove.test", Role.GENERAL_MANAGER);
		setRole("max@grove.test", Role.MANAGER);
		avaId = setRole("ava@grove.test", Role.STYLIST);
	}

	@AfterEach
	void tearDown() { clear(); }

	@Test
	void aNewHireGoesFromTheLinkToFinished() throws Exception {
		send(post(API + "/hire"), gm, HIRE).andExpect(status().isForbidden());
		// Terms need a pay rate, and nothing is half created without one.
		send(post(API + "/hire"), owner, HIRE.replace("\"payRate\":\"$16.5\",", "")).andExpect(status().isBadRequest())
			.andExpect(status().reason(containsString("Pay rate")));
		assertThat(users.findByEmail("robin@grove.test")).isEmpty();

		String token = hire();
		long id = users.findByEmail("robin@grove.test").orElseThrow().getUserId();
		assertThat(infos.findById(id).orElseThrow().getInviteHash()).isNotEqualTo(token);

		send(post(API + "/invite/check"), null, "{\"token\":\"nope\"}").andExpect(status().isNotFound());
		send(post(API + "/invite/check"), null, "{\"token\":\"" + token + "\"}").andExpect(jsonPath("$.firstName").value("Robin"));
		send(post(API + "/invite/accept"), null, "{\"token\":\"" + token + "\",\"password\":\"short\"}").andExpect(status().isBadRequest());
		Cookie robin = send(post(API + "/invite/accept"), null, "{\"token\":\"" + token + "\",\"password\":\"password1\"}")
			.andExpect(status().isOk()).andReturn().getResponse().getCookie(SessionService.COOKIE_NAME);
		assertThat(robin).isNotNull();
		// It works once.
		send(post(API + "/invite/accept"), null, "{\"token\":\"" + token + "\",\"password\":\"password2\"}").andExpect(status().isNotFound());
		send(post(API + "/people/" + id + "/invite"), owner, "{\"email\":false}").andExpect(status().isBadRequest());

		String version = JsonPath.read(send(get(API + "/me"), robin, null)
			.andExpect(header().string("Cache-Control", "no-store"))
			.andExpect(jsonPath("$.status").value("NOT_STARTED"))
			.andExpect(jsonPath("$.ssnRequired").value(true))
			.andExpect(jsonPath("$.terms.payRate").value("16.50"))
			.andExpect(content().string(not(containsString("A friend")))) // the owner's private notes
			.andReturn().getResponse().getContentAsString(), "$.termsVersion");

		// Part way is fine to save, but not to finish.
		save(robin, "PERSONAL", "\"county\":\"Hennepin\"", false).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_PROGRESS"));
		save(robin, "PERSONAL", PERSONAL, true).andExpect(status().isBadRequest()).andExpect(status().reason(containsString("Social Security")));
		save(robin, "PERSONAL", PERSONAL + ",\"ssn\":\"12345\"", true).andExpect(status().isBadRequest());
		save(robin, "PERSONAL", PERSONAL + ",\"ssn\":\"000 12 3456\"", true)
			.andExpect(jsonPath("$.idsLast4.ssn").value("3456"))
			.andExpect(content().string(not(containsString("000-12-3456"))));
		save(robin, "EMERGENCY", "\"name\":\"Pat\",\"relationship\":\"Sister\",\"phone\":\"555-555-0101\"", true).andExpect(status().isOk());
		save(robin, "FAVORITES", "\"shirtSize\":\"M\",\"coffee\":\"Yes\",\"allergies\":\"No\",\"allergyList\":\"nuts\"", true)
			.andExpect(jsonPath("$.favorites.allergyList").doesNotExist())
			.andExpect(jsonPath("$.status").value("IN_PROGRESS")); // still to sign
		save(robin, "HIRING", "\"payRate\":\"99\"", true).andExpect(status().isForbidden());

		send(post(API + "/me/sign"), robin, "{\"name\":\"Robin Vale\",\"version\":\"old\"}").andExpect(status().isConflict());
		send(post(API + "/me/sign"), robin, "{\"name\":\"Robin Vale\",\"version\":\"" + version + "\"}")
			.andExpect(jsonPath("$.status").value("COMPLETE"))
			.andExpect(jsonPath("$.signature.terms.payRate").value("16.50"));
		assertThat(inbox.findAll()).anyMatch(n -> n.getUrl().equals("/employee-info/" + id) && n.getBody().contains("Robin Vale"));

		// New terms don't touch what was signed, and can be sent again.
		send(put(API + "/people/" + id + "/HIRING"), owner, "{\"values\":{\"payRate\":\"18\"}}")
			.andExpect(jsonPath("$.termsChanged").value(true))
			.andExpect(jsonPath("$.signature.terms.payRate").value("16.50"));
		send(post(API + "/people/" + id + "/send-terms"), owner, null).andExpect(jsonPath("$.status").value("IN_PROGRESS"));
	}

	@Test
	void fullIdNumbersAreEncryptedLookedAtOnTheRecordThenErased() throws Exception {
		save(ava, "PERSONAL", PERSONAL + ",\"ssn\":\"000-12-3456\",\"passport\":\"X12345\"", false).andExpect(status().isOk());
		var row = infos.findById(avaId).orElseThrow();
		assertThat(row.getIdsEncrypted()).doesNotContain("3456");
		assertThat(row.getPersonal()).doesNotContain("3456").doesNotContain("X12345");
		assertThat(row.getIdsLast4()).contains("3456").doesNotContain("2345\"");

		String reveal = API + "/people/" + avaId + "/reveal";
		send(post(reveal), gm, "{\"field\":\"ssn\"}").andExpect(status().isForbidden());
		send(post(reveal), ava, "{\"field\":\"ssn\"}").andExpect(status().isForbidden());
		assertThat(idViews.count()).isZero();
		send(post(reveal), owner, "{\"field\":\"ssn\"}").andExpect(jsonPath("$.value").value("000-12-3456"));
		send(get(API + "/people/" + avaId), owner, null)
			.andExpect(jsonPath("$.idsStored").value(true))
			.andExpect(jsonPath("$.idViews[0].viewedBy").value("Owner Person"));

		// A later save without the number keeps it.
		save(ava, "PERSONAL", "\"county\":\"Anoka\",\"ssn\":\"\"", false).andExpect(jsonPath("$.idsLast4.ssn").value("3456"));

		send(post(API + "/people/" + avaId + "/entered-in-adp"), gm, null).andExpect(status().isForbidden());
		send(post(API + "/people/" + avaId + "/entered-in-adp"), owner, null)
			.andExpect(jsonPath("$.idsStored").value(false)).andExpect(jsonPath("$.idsLast4.ssn").value("3456"));
		assertThat(infos.findById(avaId).orElseThrow().getIdsEncrypted()).isNull();
		send(post(reveal), owner, "{\"field\":\"ssn\"}").andExpect(status().isNotFound());

		mvc.perform(delete("/api/admin/team/" + avaId).cookie(owner)).andExpect(status().isNoContent());
		assertThat(infos.count()).isZero();
		assertThat(idViews.count()).isZero();
	}

	@Test
	void theOwnersSettingsDecideWhoSeesWhat() throws Exception {
		String person = API + "/people/" + avaId;
		send(put(person + "/PERSONAL"), owner, "{\"values\":{" + PERSONAL + ",\"ssn\":\"000123456\"}}")
			.andExpect(jsonPath("$.personalDone").value(true));
		send(put(person + "/HIRING"), owner, "{\"values\":{\"payRate\":\"17\"}}").andExpect(status().isOk());

		// To start: a manager sees favorites only, a general manager adds personal information.
		send(get(person), max, null).andExpect(jsonPath("$.favorites").exists()).andExpect(jsonPath("$.personal").isEmpty())
			.andExpect(jsonPath("$.emergency").isEmpty()).andExpect(jsonPath("$.hiring").isEmpty()).andExpect(jsonPath("$.terms").isEmpty())
			.andExpect(jsonPath("$.idsLast4").isEmpty()).andExpect(jsonPath("$.idViews").isEmpty());
		send(get(person), gm, null).andExpect(jsonPath("$.personal.county").value("Hennepin"))
			.andExpect(jsonPath("$.idsLast4").isEmpty()).andExpect(jsonPath("$.hiring").isEmpty()).andExpect(jsonPath("$.canEdit").value(false));
		send(get(person), ava, null).andExpect(status().isForbidden());
		send(get(API + "/people"), ava, null).andExpect(status().isForbidden());
		// Seeing isn't changing, and nobody but an owner sees people at or above their own level.
		send(put(person + "/PERSONAL"), gm, "{\"values\":{\"county\":\"Anoka\"}}").andExpect(status().isForbidden());
		send(get(API + "/people/" + gmId), max, null).andExpect(status().isForbidden());
		send(get(API + "/people"), max, null).andExpect(jsonPath("$.people[*].userId").value(not(hasItem((int) gmId))));

		mvc.perform(put("/api/owner/permissions").cookie(owner).contentType(MediaType.APPLICATION_JSON)
			.content("{\"roles\":{\"VIEW_FAVORITES\":[],\"VIEW_PERSONAL_INFO\":[],\"VIEW_ID_NUMBERS\":[\"MANAGER\"]}}")).andExpect(status().isOk());
		send(get(person), gm, null).andExpect(status().isForbidden());
		send(get(person), max, null).andExpect(jsonPath("$.favorites").isEmpty()).andExpect(jsonPath("$.idsLast4.ssn").value("3456"));
	}

	@Test
	void existingEmployeesCanBeAsked() throws Exception {
		send(post(API + "/ask-everyone"), gm, null).andExpect(status().isForbidden());
		send(post(API + "/people/" + avaId + "/ask"), owner, null).andExpect(jsonPath("$.status").value("NOT_STARTED"));
		send(post(API + "/ask-everyone"), owner, null).andExpect(jsonPath("$.asked").value(2)); // Gia and Max; Ava already was
		assertThat(inbox.findAll()).filteredOn(n -> n.getUrl().equals("/onboarding")).hasSize(3);
		// Already on payroll: no SSN needed, and nothing to sign unless the owner sends it.
		save(ava, "PERSONAL", PERSONAL, true).andExpect(status().isOk());
		save(ava, "EMERGENCY", "\"name\":\"Pat\",\"relationship\":\"Sister\",\"phone\":\"555-555-0101\"", true);
		save(ava, "FAVORITES", "\"shirtSize\":\"M\"", true).andExpect(jsonPath("$.status").value("COMPLETE"));
		// Once finished, a needed answer can't be blanked out.
		save(ava, "PERSONAL", "\"address\":\"\"", false).andExpect(status().isBadRequest());
	}

	@Test
	void linksRunOutAndANewOneReplacesTheOld() throws Exception {
		String first = hire();
		long id = users.findByEmail("robin@grove.test").orElseThrow().getUserId();
		String second = tokenIn(send(post(API + "/people/" + id + "/invite"), owner, "{\"email\":true}")
			.andExpect(jsonPath("$.emailed").value(true)).andReturn().getResponse().getContentAsString(), "$.path");
		send(post(API + "/invite/check"), null, "{\"token\":\"" + first + "\"}").andExpect(status().isNotFound());
		send(post(API + "/invite/check"), null, "{\"token\":\"" + second + "\"}").andExpect(status().isOk());
		var info = infos.findById(id).orElseThrow();
		info.setInviteExpiresAt(LocalDateTime.now().minusDays(2));
		infos.save(info);
		send(post(API + "/invite/accept"), null, "{\"token\":\"" + second + "\",\"password\":\"password1\"}").andExpect(status().isNotFound());
	}

	private String hire() throws Exception {
		return tokenIn(send(post(API + "/hire"), owner, HIRE).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.invite.path");
	}

	private static String tokenIn(String body, String path) {
		String link = JsonPath.read(body, path);
		return link.substring(link.indexOf('#') + 1);
	}

	private ResultActions save(Cookie who, String section, String values, boolean done) throws Exception {
		return send(put(API + "/me/" + section), who, "{\"values\":{" + values + "},\"done\":" + done + "}");
	}

	private ResultActions send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req, Cookie who, String body) throws Exception {
		if (who != null) req.cookie(who);
		if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(body);
		return mvc.perform(req);
	}

	private long setRole(String email, Role role) {
		var u = users.findByEmail(email).orElseThrow();
		u.setRoles(role);
		return users.save(u).getUserId();
	}

	private void clear() {
		idViews.deleteAll();
		infos.deleteAll();
		checklists.deleteAll();
		inbox.deleteAll();
		settings.findAll().stream().filter(s -> s.getKey().startsWith("permission.")).forEach(settings::delete);
		sessions.deleteAll();
		users.deleteAll();
	}

	private Cookie signUp(String email, String first) throws Exception {
		return mvc.perform(post("/register").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"" + email + "\",\"password\":\"password1\",\"teamCode\":\"test-code\",\"firstName\":\"" + first + "\",\"lastName\":\"Person\"}"))
			.andExpect(status().isCreated()).andReturn().getResponse().getCookie(SessionService.COOKIE_NAME);
	}
}
