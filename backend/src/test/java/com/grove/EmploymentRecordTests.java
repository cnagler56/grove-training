package com.grove;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.grove.Domain.Role;
import com.grove.Repository.AppSettingRepository;
import com.grove.Repository.DisciplineEntryRepository;
import com.grove.Repository.TerminationRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Service.SessionService;
import com.jayway.jsonpath.JsonPath;

/** Termination details when someone leaves, the discipline log, and who can open them. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EmploymentRecordTests {

	private static final String API = "/api/employment-records/";
	private static final String LEFT = "{\"date\":\"2026-12-20\",\"reason\":\" Moved away \",\"rehire\":true,\"keyReturned\":false}";
	private static final String WARNING = "{\"date\":\"2026-12-01\",\"type\":\"WRITTEN\",\"note\":\"Late three times\"}";

	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired TerminationRepository terminations;
	@Autowired DisciplineEntryRepository discipline;
	@Autowired AppSettingRepository settings;
	@MockBean JavaMailSender mailSender;

	private Cookie owner;
	private Cookie gm;
	private Cookie max;
	private Cookie ava;
	private long ownerId;
	private long gmId;
	private long maxId;
	private long avaId;

	@BeforeEach
	void setUp() throws Exception {
		clear();
		owner = signUp("owner@grove.test", "Owner");
		gm = signUp("gia@grove.test", "Gia");
		max = signUp("max@grove.test", "Max");
		ava = signUp("ava@grove.test", "Ava");
		ownerId = role("owner@grove.test", Role.OWNER);
		gmId = role("gia@grove.test", Role.GENERAL_MANAGER);
		maxId = role("max@grove.test", Role.MANAGER);
		avaId = role("ava@grove.test", Role.STYLIST);
	}

	@AfterEach
	void tearDown() { clear(); }

	@Test
	void savingTerminationDetailsDisablesTheAccount() throws Exception {
		// Something missing: nothing is saved and they can still sign in.
		send(put(API + avaId + "/termination"), owner, "{\"date\":\"2026-12-20\",\"reason\":\" \"}").andExpect(status().isBadRequest())
			.andExpect(status().reason(containsString("reason")));
		send(put(API + avaId + "/termination"), owner, "{\"reason\":\"Quit\"}").andExpect(status().isBadRequest());
		var a = users.findById(avaId).orElseThrow();
		a.setHireDate(LocalDate.of(2026, 12, 21));
		users.save(a);
		send(put(API + avaId + "/termination"), owner, LEFT).andExpect(status().isBadRequest());
		assertThat(users.findById(avaId).orElseThrow().isActive()).isTrue();
		assertThat(terminations.count()).isZero();
		a.setHireDate(LocalDate.of(2025, 1, 1));
		users.save(a);

		send(put(API + avaId + "/termination"), owner, LEFT).andExpect(status().isOk())
			.andExpect(jsonPath("$.current.date").value("2026-12-20")).andExpect(jsonPath("$.current.reason").value("Moved away"))
			.andExpect(jsonPath("$.current.rehire").value(true)).andExpect(jsonPath("$.current.keyReturned").value(false))
			.andExpect(jsonPath("$.current.byName").value("Owner Person"));
		assertThat(users.findById(avaId).orElseThrow().isActive()).isFalse();
		send(get("/api/me/permissions"), ava, null).andExpect(status().isUnauthorized());

		// The key comes back later: the same record changes.
		send(put(API + avaId + "/termination"), owner, LEFT.replace("\"keyReturned\":false", "\"keyReturned\":true"))
			.andExpect(jsonPath("$.current.keyReturned").value(true)).andExpect(jsonPath("$.earlier.length()").value(0));
		send(get(API + "former"), owner, null).andExpect(jsonPath("$[*].userId").value(contains((int) avaId)))
			.andExpect(jsonPath("$[0].termination.rehire").value(true));
	}

	@Test
	void someoneRehiredKeepsTheirEarlierDetails() throws Exception {
		send(put(API + avaId + "/termination"), owner, LEFT).andExpect(status().isOk());
		send(put("/api/admin/team/" + avaId), owner, "{\"active\":true}").andExpect(status().isOk());
		send(get(API + avaId), owner, null).andExpect(jsonPath("$.current").isEmpty())
			.andExpect(jsonPath("$.earlier[0].reason").value("Moved away"));
		// Disabled without filling it in: the old details aren't passed off as this time's.
		send(put("/api/admin/team/" + avaId), owner, "{\"active\":false}").andExpect(status().isOk());
		send(get(API + "former"), owner, null).andExpect(jsonPath("$[0].termination").isEmpty());
		send(put(API + avaId + "/termination"), owner, "{\"date\":\"2026-12-24\",\"reason\":\"Back to school\"}")
			.andExpect(jsonPath("$.current.reason").value("Back to school")).andExpect(jsonPath("$.current.rehire").isEmpty())
			.andExpect(jsonPath("$.earlier[*].reason").value(contains("Moved away")));
	}

	@Test
	void warningsAreLoggedAnyTimeAndStayAfterTheyLeave() throws Exception {
		send(post(API + avaId + "/discipline"), owner, WARNING).andExpect(status().isOk());
		send(post(API + avaId + "/discipline"), owner, WARNING.replace("WRITTEN", "FINAL").replace("2026-12-01", "2026-12-10"))
			.andExpect(jsonPath("$.discipline[*].label").value(contains("Final warning", "Written warning")));
		send(post(API + avaId + "/discipline"), owner, WARNING.replace("Late three times", "")).andExpect(status().isBadRequest());
		send(post(API + avaId + "/discipline"), owner, WARNING.replace("2026-12-01", LocalDate.now().plusDays(3).toString()))
			.andExpect(status().isBadRequest());
		send(put(API + avaId + "/termination"), owner, LEFT).andExpect(jsonPath("$.discipline.length()").value(2));

		long id = discipline.findByUserIdOrderByDateDescIdDesc(avaId).get(0).getId();
		send(delete(API + maxId + "/discipline/" + id), owner, null).andExpect(status().isNotFound());
		send(delete(API + avaId + "/discipline/" + id), owner, null).andExpect(jsonPath("$.discipline.length()").value(1));

		send(delete("/api/admin/team/" + avaId), owner, null).andExpect(status().isNoContent());
		assertThat(discipline.count()).isZero();
		assertThat(terminations.count()).isZero();
	}

	@Test
	void onlyOwnersUntilTheOwnerSaysOtherwise() throws Exception {
		send(post(API + avaId + "/discipline"), owner, WARNING).andExpect(status().isOk());
		for (Cookie c : new Cookie[] {gm, max, ava}) {
			send(get(API + avaId), c, null).andExpect(status().isForbidden());
			send(get(API + "former"), c, null).andExpect(status().isForbidden());
			send(post(API + avaId + "/discipline"), c, WARNING).andExpect(status().isForbidden());
			send(put(API + avaId + "/termination"), c, LEFT).andExpect(status().isForbidden());
		}
		send(get(API + avaId), null, null).andExpect(status().isUnauthorized());
		send(get(API + ownerId), owner, null).andExpect(status().isForbidden()); // not your own

		send(put("/api/owner/permissions"), owner, "{\"roles\":{\"EMPLOYMENT_RECORDS\":[\"MANAGER\",\"STYLIST\"]}}").andExpect(status().isOk());
		send(get("/api/me/permissions"), max, null).andExpect(jsonPath("$.employmentRecords").value(true));
		long id = ((Number) JsonPath.read(send(get(API + avaId), max, null).andExpect(jsonPath("$.discipline[0].canDelete").value(false))
			.andReturn().getResponse().getContentAsString(), "$.discipline[0].id")).longValue();
		send(delete(API + avaId + "/discipline/" + id), max, null).andExpect(status().isForbidden()); // the owner's entry
		// Never about yourself, or someone at or above your level.
		send(get(API + avaId), ava, null).andExpect(status().isForbidden());
		send(get(API + maxId), max, null).andExpect(status().isForbidden());
		send(put(API + gmId + "/termination"), max, LEFT).andExpect(status().isForbidden());
		assertThat(users.findById(gmId).orElseThrow().isActive()).isTrue();
	}

	private ResultActions send(MockHttpServletRequestBuilder req, Cookie who, String body) throws Exception {
		if (who != null) req.cookie(who);
		if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(body);
		return mvc.perform(req);
	}

	private long role(String email, Role role) {
		var u = users.findByEmail(email).orElseThrow();
		u.setRoles(role);
		return users.save(u).getUserId();
	}

	private void clear() {
		terminations.deleteAll();
		discipline.deleteAll();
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
