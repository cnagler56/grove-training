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
import java.util.List;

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
import com.grove.Repository.EmployeeInfoRepository;
import com.grove.Repository.UserNotificationRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Service.SessionService;
import com.jayway.jsonpath.JsonPath;

/** Onboarding: the private link, filling everything out, signing, who can see what, and the ADP step. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EmployeeInfoTests {

	private static final String API = "/api/employee-info";
	private static final String PERSONAL = "\"firstName\":\"Robin\",\"lastName\":\"Vale\",\"phone\":\"555-555-0100\",\"birthday\":\"1999-04-02\","
		+ "\"licenseExpires\":\"2028-06-30\"";
	private static final String HIRE = "{\"employee\":{\"firstName\":\"Robin\",\"lastName\":\"Vale\",\"email\":\"robin@grove.test\","
		+ "\"hireDate\":\"2026-12-28\",\"role\":\"STYLIST\"},\"hiring\":{\"position\":\"Stylist\",\"payRate\":\"$16.5\",\"leadFrom\":\"A friend\"}}";

	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired EmployeeInfoRepository infos;
	@Autowired AppSettingRepository settings;
	@Autowired com.grove.Service.EmployeeInfoCleanup cleanup;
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
		send(post(API + "/hire"), ava, HIRE).andExpect(status().isForbidden());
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
			.andExpect(jsonPath("$.adpStep").value(true))
			.andExpect(jsonPath("$.terms.payRate").value("16.50"))
			.andExpect(content().string(not(containsString("A friend")))) // the owner's private notes
			.andReturn().getResponse().getContentAsString(), "$.termsVersion");

		// Part way is fine to save, but not to finish.
		save(robin, "PERSONAL", "\"licenseExpires\":\"2028-06-30\"", false).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_PROGRESS"));
		save(robin, "PERSONAL", PERSONAL.replace("555-555-0100", ""), true).andExpect(status().isBadRequest())
			.andExpect(status().reason(containsString("Phone")));
		save(robin, "PERSONAL", PERSONAL, true).andExpect(jsonPath("$.personalDone").value(true));
		save(robin, "EMERGENCY", "\"name\":\"Pat\",\"relationship\":\"Sister\",\"phone\":\"555-555-0101\"", true).andExpect(status().isOk());
		save(robin, "FAVORITES", "\"shirtSize\":\"M\",\"coffee\":\"Yes\",\"allergies\":\"No\",\"allergyList\":\"nuts\"", true)
			.andExpect(jsonPath("$.favorites.allergyList").doesNotExist())
			.andExpect(jsonPath("$.status").value("IN_PROGRESS")); // still to sign
		save(robin, "HIRING", "\"payRate\":\"99\"", true).andExpect(status().isForbidden());

		send(post(API + "/me/sign"), robin, "{\"name\":\"Robin Vale\",\"version\":\"old\"}").andExpect(status().isConflict());
		send(post(API + "/me/sign"), robin, "{\"name\":\"Robin Vale\",\"version\":\"" + version + "\"}")
			.andExpect(jsonPath("$.status").value("IN_PROGRESS")) // still ADP
			.andExpect(jsonPath("$.signature.terms.payRate").value("16.50"));
		send(put(API + "/me/adp"), robin, "{\"done\":true}").andExpect(jsonPath("$.status").value("COMPLETE"));
		assertThat(inbox.findAll()).anyMatch(n -> n.getUrl().equals("/employee-info/" + id) && n.getTitle().equals("Employee information finished"));

		// New terms don't touch what was signed, and can be sent again.
		send(put(API + "/people/" + id + "/HIRING"), owner, "{\"values\":{\"payRate\":\"18\"}}")
			.andExpect(jsonPath("$.termsChanged").value(true))
			.andExpect(jsonPath("$.signature.terms.payRate").value("16.50"));
		send(post(API + "/people/" + id + "/send-terms"), owner, null).andExpect(jsonPath("$.status").value("IN_PROGRESS"));
	}

	@Test
	void idNumbersAreNeverKeptEvenIfSent() throws Exception {
		save(ava, "PERSONAL", PERSONAL + ",\"ssn\":\"000-12-3456\",\"passport\":\"X12345\"", false).andExpect(status().isOk())
			.andExpect(content().string(not(containsString("3456"))));
		assertThat(infos.findById(avaId).orElseThrow().getPersonal()).doesNotContain("3456").doesNotContain("X12345");
		mvc.perform(delete("/api/admin/team/" + avaId).cookie(owner)).andExpect(status().isNoContent());
		assertThat(infos.count()).isZero();
	}

	@Test
	void theFieldsTheOwnerTookOutAreNotKeptOrShown() throws Exception {
		// Someone who answered before they were taken out.
		var old = new com.grove.Domain.EmployeeInfo(avaId);
		old.setPersonal("{\"address\":\"1 Test St\",\"cosmetologyLicense\":\"L-777\"}");
		old.setEmergency("{\"name\":\"Pat\",\"address\":\"2 Test St\"}");
		infos.save(old);
		save(ava, "PERSONAL", PERSONAL + ",\"gender\":\"New gender\",\"county\":\"New county\"", true).andExpect(status().isOk())
			.andExpect(jsonPath("$.personal.licenseExpires").value("2028-06-30"));
		for (Cookie who : List.of(ava, owner)) {
			send(get(who == ava ? API + "/me" : API + "/people/" + avaId), who, null).andExpect(jsonPath("$.emergency.name").value("Pat"))
				.andExpect(content().string(not(containsString("Test St")))).andExpect(content().string(not(containsString("L-777"))));
		}
		assertThat(infos.findById(avaId).orElseThrow().getPersonal()).doesNotContain("New gender").doesNotContain("New county")
			.contains("1 Test St");
		// The cleanup at startup erases the earlier answers and nothing else.
		var gia = new com.grove.Domain.EmployeeInfo(gmId);
		gia.setFavorites("{\"address\":\"not touched\"}");
		gia.setPersonal("not json");
		infos.save(gia);
		var before = infos.findById(avaId).orElseThrow();
		cleanup.eraseRemovedAnswers();
		cleanup.eraseRemovedAnswers();
		var after = infos.findById(avaId).orElseThrow();
		assertThat(after.getPersonal()).isEqualTo("{\"licenseExpires\":\"2028-06-30\"}");
		assertThat(after.getEmergency()).isEqualTo("{\"name\":\"Pat\"}");
		assertThat(after.getPersonalDoneAt()).isEqualTo(before.getPersonalDoneAt()).isNotNull();
		assertThat(infos.findById(gmId).orElseThrow().getFavorites()).contains("not touched");
		assertThat(infos.findById(gmId).orElseThrow().getPersonal()).isEqualTo("not json");
		save(ava, "PERSONAL", "\"licenseExpires\":\"soon\"", false).andExpect(status().isBadRequest());
	}

	@Test
	void anAdpLinkGivesTheNewHireAButton() throws Exception {
		String token = hire();
		long id = users.findByEmail("robin@grove.test").orElseThrow().getUserId();
		Cookie robin = send(post(API + "/invite/accept"), null, "{\"token\":\"" + token + "\",\"password\":\"password1\"}")
			.andReturn().getResponse().getCookie(SessionService.COOKIE_NAME);
		send(put(API + "/people/" + avaId + "/adp-link"), owner, "{\"link\":\"https://example.adp.com/a\"}").andExpect(status().isBadRequest());
		String path = API + "/people/" + id + "/adp-link";
		String good = "{\"link\":\" https://example.adp.com/start?code=abc \"}";
		send(put(path), max, good).andExpect(status().isForbidden());
		send(put(path), robin, good).andExpect(status().isForbidden());
		for (String wrong : List.of("javascript:alert(1)", "http://example.adp.com/a", "example.adp.com", "https://adp.com@evil.test/a")) {
			send(put(path), owner, "{\"link\":\"" + wrong + "\"}").andExpect(status().isBadRequest());
		}
		send(get(API + "/me"), robin, null).andExpect(jsonPath("$.adpLink").isEmpty());

		// Saving it counts as sent, and tells them once.
		send(put(path), owner, good).andExpect(jsonPath("$.adpLink").value("https://example.adp.com/start?code=abc"))
			.andExpect(jsonPath("$.adpSentAt").isNotEmpty());
		send(put(path), owner, good);
		assertThat(titles()).containsOnlyOnce("Set up your payroll with ADP").doesNotContain("Look for an email from ADP");
		send(get(API + "/me"), robin, null).andExpect(jsonPath("$.adpLink").value("https://example.adp.com/start?code=abc"));
		send(post(API + "/me/adp-got"), robin, null).andExpect(jsonPath("$.adpGotAt").isNotEmpty());
		assertThat(titles()).containsOnlyOnce("ADP link opened").doesNotContain("ADP email received");

		// A new link has to be opened again; removing it starts the step over.
		send(put(path), owner, "{\"link\":\"https://example.adp.com/new\"}").andExpect(jsonPath("$.adpGotAt").isEmpty());
		send(put(path), owner, "{\"link\":\"\"}").andExpect(jsonPath("$.adpLink").isEmpty()).andExpect(jsonPath("$.adpSentAt").isEmpty());
	}

	@Test
	void theOwnerIsToldWhenANewHireNeedsTheirAdpInvite() throws Exception {
		// People already on payroll have nothing to do there.
		save(ava, "PERSONAL", PERSONAL, true).andExpect(jsonPath("$.adpStep").value(false));
		send(put(API + "/me/adp"), ava, "{\"done\":true}").andExpect(status().isBadRequest());
		send(put(API + "/people/" + avaId + "/adp-sent"), owner, "{\"done\":true}").andExpect(status().isBadRequest());
		assertThat(titles()).doesNotContain("Send an ADP invite");

		String token = hire();
		assertThat(titles()).containsOnlyOnce("Send an ADP invite");
		long id = users.findByEmail("robin@grove.test").orElseThrow().getUserId();
		Cookie robin = send(post(API + "/invite/accept"), null, "{\"token\":\"" + token + "\",\"password\":\"password1\"}")
			.andReturn().getResponse().getCookie(SessionService.COOKIE_NAME);
		String needed = "$.people[?(@.userId==" + id + ")].adpInviteNeeded";
		save(robin, "PERSONAL", PERSONAL, true).andExpect(status().isOk());
		assertThat(titles()).containsOnlyOnce("Send an ADP invite"); // told once
		send(get(API + "/people"), owner, null).andExpect(jsonPath(needed).value(true));

		String sent = API + "/people/" + id + "/adp-sent";
		send(post(API + "/me/adp-got"), robin, null).andExpect(status().isBadRequest()); // not sent yet
		send(put(sent), gm, "{\"done\":true}").andExpect(status().isForbidden());
		send(put(sent), owner, "{\"done\":true}").andExpect(jsonPath("$.adpSentAt").isNotEmpty());
		send(put(sent), owner, "{\"done\":true}");
		assertThat(titles()).containsOnlyOnce("Look for an email from ADP");
		send(get(API + "/people"), owner, null).andExpect(jsonPath(needed).value(false));
		send(get(API + "/me"), robin, null).andExpect(jsonPath("$.adpSentAt").isNotEmpty());
		save(robin, "PERSONAL", "\"email\":\"robin2@grove.test\"", false).andExpect(status().isOk());
		assertThat(titles()).containsOnlyOnce("New email address");

		send(post(API + "/me/adp-got"), robin, null).andExpect(jsonPath("$.adpGotAt").isNotEmpty());
		send(post(API + "/me/adp-got"), robin, null);
		assertThat(titles()).containsOnlyOnce("ADP email received");
		// Sending it again starts that over.
		send(put(sent), owner, "{\"done\":false}").andExpect(jsonPath("$.adpGotAt").isEmpty());
		send(put(sent), owner, "{\"done\":true}").andExpect(jsonPath("$.adpGotAt").isEmpty());

		// Finishing checks off W4 and direct deposit, but not the I9.
		send(put(API + "/me/adp"), robin, "{\"done\":true}").andExpect(jsonPath("$.adpDoneBySelf").value(true));
		String list = "/api/admin/checklists/" + id;
		send(get(list), max, null).andExpect(jsonPath("$.marks['paper.w4'].by").value("Employee says finished in ADP"))
			.andExpect(jsonPath("$.marks['paper.directDeposit'].auto").value(true)).andExpect(jsonPath("$.marks['paper.i9']").doesNotExist());

		// The owner looked in ADP and it isn't finished.
		send(put(API + "/people/" + id + "/adp-done"), owner, "{\"done\":false}").andExpect(jsonPath("$.adpDoneAt").isEmpty());
		send(get(list), max, null).andExpect(jsonPath("$.marks['paper.w4']").doesNotExist());
		send(put(API + "/people/" + id + "/adp-done"), owner, "{\"done\":true}").andExpect(jsonPath("$.adpDoneBySelf").value(false));
		send(get(list), max, null).andExpect(jsonPath("$.marks['paper.w4'].by").value("Finished in ADP"));
	}

	@Test
	void managersAddPeopleBelowThemWithoutPay() throws Exception {
		send(post(API + "/hire"), max, HIRE.replace("STYLIST", "MANAGER")).andExpect(status().isForbidden());
		send(post(API + "/hire"), max, HIRE.replace("STYLIST", "OWNER")).andExpect(status().isForbidden());
		send(post(API + "/hire"), max, HIRE.replace("\"hireDate\":\"2026-12-28\",", "")).andExpect(status().isBadRequest());
		assertThat(users.findByEmail("robin@grove.test")).isEmpty();
		String first = tokenIn(send(post(API + "/hire"), max, HIRE).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.invite.path");
		long id = users.findByEmail("robin@grove.test").orElseThrow().getUserId();
		assertThat(infos.findById(id).orElseThrow().getHiring()).isNull(); // the pay they sent is ignored
		assertThat(inbox.findAll()).anyMatch(n -> n.getTitle().equals("Send an ADP invite") && n.getBody().startsWith("Max Person added Robin Vale"));
		send(get(API + "/people"), owner, null).andExpect(jsonPath("$.people[?(@.userId==" + id + ")].termsNeeded").value(true));

		// They can make a new link for people below them, and nobody else.
		send(post(API + "/people/" + id + "/invite"), ava, "{\"email\":false}").andExpect(status().isForbidden());
		send(post(API + "/people/" + gmId + "/invite"), max, "{\"email\":false}").andExpect(status().isForbidden());
		String second = tokenIn(send(post(API + "/people/" + id + "/invite"), max, "{\"email\":false}").andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString(), "$.path");
		assertThat(second).isNotEqualTo(first);

		// Payroll info isn't done on the checklist until an owner's terms are signed.
		var info = infos.findById(id).orElseThrow();
		info.setPersonalDoneAt(LocalDateTime.now());
		info.setEmergencyDoneAt(LocalDateTime.now());
		infos.save(info);
		send(get("/api/admin/checklists/" + id), max, null).andExpect(jsonPath("$.marks['paper.personalInfo']").doesNotExist());
		send(put(API + "/people/" + id + "/HIRING"), owner, "{\"values\":{\"position\":\"Stylist\",\"payRate\":\"17\"}}").andExpect(status().isOk());
		send(post(API + "/people/" + id + "/send-terms"), owner, null).andExpect(jsonPath("$.termsWaiting").value(true));
	}

	@Test
	void theOwnersSettingsDecideWhoSeesWhat() throws Exception {
		String person = API + "/people/" + avaId;
		send(put(person + "/PERSONAL"), owner, "{\"values\":{" + PERSONAL + "}}")
			.andExpect(jsonPath("$.personalDone").value(true));
		send(put(person + "/HIRING"), owner, "{\"values\":{\"payRate\":\"17\"}}").andExpect(status().isOk());

		// To start: a manager sees favorites only, a general manager adds personal information.
		send(get(person), max, null).andExpect(jsonPath("$.favorites").exists()).andExpect(jsonPath("$.personal").isEmpty())
			.andExpect(jsonPath("$.emergency").isEmpty()).andExpect(jsonPath("$.hiring").isEmpty()).andExpect(jsonPath("$.terms").isEmpty());
		send(get(person), gm, null).andExpect(jsonPath("$.personal.licenseExpires").value("2028-06-30"))
			.andExpect(jsonPath("$.hiring").isEmpty()).andExpect(jsonPath("$.canEdit").value(false));
		send(get(person), ava, null).andExpect(status().isForbidden());
		send(get(API + "/people"), ava, null).andExpect(status().isForbidden());
		// Seeing isn't changing, and nobody but an owner sees people at or above their own level.
		send(put(person + "/PERSONAL"), gm, "{\"values\":{\"licenseExpires\":\"2029-06-30\"}}").andExpect(status().isForbidden());
		send(get(API + "/people/" + gmId), max, null).andExpect(status().isForbidden());
		send(get(API + "/people"), max, null).andExpect(jsonPath("$.people[*].userId").value(not(hasItem((int) gmId))));

		mvc.perform(put("/api/owner/permissions").cookie(owner).contentType(MediaType.APPLICATION_JSON)
			.content("{\"roles\":{\"VIEW_FAVORITES\":[],\"VIEW_PERSONAL_INFO\":[\"MANAGER\"]}}")).andExpect(status().isOk());
		send(get(person), gm, null).andExpect(status().isForbidden());
		send(get(person), max, null).andExpect(jsonPath("$.favorites").isEmpty()).andExpect(jsonPath("$.personal.licenseExpires").value("2028-06-30"));
	}

	@Test
	void changingYourEmailChangesWhatYouSignInWith() throws Exception {
		save(ava, "PERSONAL", "\"email\":\"MAX@grove.test\"", false).andExpect(status().isConflict());
		save(ava, "PERSONAL", "\"email\":\"nope\"", false).andExpect(status().isBadRequest());
		save(ava, "PERSONAL", "\"licenseExpires\":\"2029-06-30\",\"email\":\"\"", false).andExpect(status().isBadRequest());
		assertThat(users.findById(avaId).orElseThrow().getEmail()).isEqualTo("ava@grove.test");
		save(ava, "PERSONAL", "\"email\":\" Ava.New@grove.test \"", false).andExpect(jsonPath("$.personal.email").value("ava.new@grove.test"));
		send(post("/login"), null, "{\"email\":\"ava.new@grove.test\",\"password\":\"password1\"}").andExpect(status().isOk());
	}

	@Test
	void existingEmployeesCanBeAsked() throws Exception {
		send(post(API + "/ask-everyone"), gm, null).andExpect(status().isForbidden());
		send(post(API + "/people/" + avaId + "/ask"), owner, null).andExpect(jsonPath("$.status").value("NOT_STARTED"));
		send(post(API + "/ask-everyone"), owner, null).andExpect(jsonPath("$.asked").value(2)); // Gia and Max; Ava already was
		assertThat(inbox.findAll()).filteredOn(n -> n.getUrl().equals("/onboarding")).hasSize(3);
		// Already on payroll: nothing to do in ADP, and nothing to sign unless the owner sends it.
		save(ava, "PERSONAL", PERSONAL, true).andExpect(status().isOk());
		save(ava, "EMERGENCY", "\"name\":\"Pat\",\"relationship\":\"Sister\",\"phone\":\"555-555-0101\"", true);
		save(ava, "FAVORITES", "\"shirtSize\":\"M\"", true).andExpect(jsonPath("$.status").value("COMPLETE"));
		// Once finished, a needed answer can't be blanked out.
		save(ava, "PERSONAL", "\"phone\":\"\"", false).andExpect(status().isBadRequest());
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

	private java.util.List<String> titles() {
		return inbox.findAll().stream().map(n -> n.getTitle()).toList();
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
