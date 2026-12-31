package com.grove;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.not;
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

import com.grove.Domain.Role;
import com.grove.Repository.AppSettingRepository;
import com.grove.Repository.ConversationRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Service.SessionService;
import com.jayway.jsonpath.JsonPath;

/** The Conversations page: who writes them, and that people only read those about someone ranked below them. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ConversationTests {

	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired ConversationRepository conversations;
	@Autowired AppSettingRepository settings;
	@MockBean JavaMailSender mailSender;

	private static final LocalDate DAY = LocalDate.of(2026, 11, 2);
	private Cookie owner;
	private Cookie gm;
	private Cookie max;
	private Cookie mia;
	private Cookie lou;
	private Cookie ava;
	private Cookie rae;
	private long ownerId;
	private long gmId;
	private long maxId;
	private long miaId;
	private long louId;
	private long avaId;

	@BeforeEach
	void setUp() throws Exception {
		clear();
		owner = signUp("owner@grove.test", "Owner", "Person");
		gm = signUp("gia@grove.test", "Gia", "Ray");
		max = signUp("max@grove.test", "Max", "Hart");
		mia = signUp("mia@grove.test", "Mia", "Lane");
		lou = signUp("lou@grove.test", "Lou", "Park");
		ava = signUp("ava@grove.test", "Ava", "Stone");
		rae = signUp("rae@grove.test", "Rae", "Cole");
		ownerId = setRole("owner@grove.test", Role.OWNER);
		gmId = setRole("gia@grove.test", Role.GENERAL_MANAGER);
		maxId = setRole("max@grove.test", Role.MANAGER);
		miaId = setRole("mia@grove.test", Role.MANAGER);
		louId = setRole("lou@grove.test", Role.LEAD);
		avaId = setRole("ava@grove.test", Role.STYLIST);
		setRole("rae@grove.test", Role.RECEPTIONIST);
	}

	@AfterEach
	void tearDown() {
		clear();
	}

	@Test
	void theyReadOnlyThoseAboutPeopleRankedBelowThem() throws Exception {
		long aboutGm = add(owner, gmId, "About Gia");
		long aboutMax = add(owner, maxId, "About Max");
		add(max, avaId, "About Ava");

		list(owner).andExpect(jsonPath("$.conversations[*].notes").value(contains("About Ava", "About Max", "About Gia")));
		// Not about someone above them or beside them.
		String seen = list(mia).andExpect(jsonPath("$.conversations[*].notes").value(contains("About Ava")))
			.andReturn().getResponse().getContentAsString();
		assertThat(seen).doesNotContain("About Max").doesNotContain("About Gia");
		String gia = list(gm).andExpect(jsonPath("$.conversations[*].notes").value(contains("About Ava", "About Max")))
			.andReturn().getResponse().getContentAsString();
		assertThat(gia).doesNotContain("About Gia");
		list(max).andExpect(jsonPath("$.conversations[*].notes").value(contains("About Ava")));

		// Asking for it directly is the same as one that was never there.
		for (long id : new long[] {aboutMax, aboutGm, 999_999}) {
			change(max, id, "Changed").andExpect(status().isNotFound()).andExpect(status().reason(containsString("isn't there anymore")));
			remove(max, id).andExpect(status().isNotFound()).andExpect(status().reason(containsString("isn't there anymore")));
		}
		remove(gm, aboutGm).andExpect(status().isNotFound());
		assertThat(conversations.count()).isEqualTo(3);

		// Promoted to manager: only a general manager and owners still read it, not even the manager who wrote it.
		setRole("ava@grove.test", Role.MANAGER);
		for (Cookie who : new Cookie[] {max, mia, ava}) list(who).andExpect(jsonPath("$.conversations.length()").value(0));
		list(gm).andExpect(jsonPath("$.conversations.length()").value(2));
		list(owner).andExpect(jsonPath("$.conversations.length()").value(3));
	}

	@Test
	void employeesNeverGetIn() throws Exception {
		long id = add(max, avaId, "About Ava");
		for (Cookie who : new Cookie[] {lou, ava, rae}) {
			list(who).andExpect(status().isForbidden());
			tryAdd(who, avaId, DAY, "Hello").andExpect(status().isForbidden());
			change(who, id, "Changed").andExpect(status().isForbidden());
			remove(who, id).andExpect(status().isForbidden());
			mvc.perform(get("/api/me/permissions").cookie(who)).andExpect(jsonPath("$.conversations").value(false));
		}
		mvc.perform(get("/api/conversations")).andExpect(status().isUnauthorized());
	}

	@Test
	void theyWriteAboutPeopleRankedBelowThem() throws Exception {
		list(max).andExpect(jsonPath("$.people[*].name").value(contains("Ava Stone", "Lou Park", "Rae Cole")));
		list(gm).andExpect(jsonPath("$.people[*].name").value(contains("Ava Stone", "Lou Park", "Max Hart", "Mia Lane", "Rae Cole")));
		for (long id : new long[] {maxId, miaId, gmId, ownerId}) tryAdd(max, id, DAY, "Hello").andExpect(status().isBadRequest());
		tryAdd(max, avaId, DAY, "   ").andExpect(status().isBadRequest());
		tryAdd(max, avaId, LocalDate.now().plusDays(2), "Hello").andExpect(status().isBadRequest());
		tryAdd(max, avaId, DAY, "  Being on time  ").andExpect(status().isCreated())
			.andExpect(jsonPath("$.employeeName").value("Ava Stone"))
			.andExpect(jsonPath("$.notes").value("Being on time"))
			.andExpect(jsonPath("$.writtenByName").value("Max Hart"))
			.andExpect(jsonPath("$.date").value(DAY.toString()));
	}

	@Test
	void theWriterChangesItAndOwnersCanDeleteIt() throws Exception {
		long id = add(max, avaId, "First");
		for (Cookie who : new Cookie[] {owner, gm, mia}) change(who, id, "Changed").andExpect(status().isForbidden());
		change(max, id, "Second").andExpect(status().isOk()).andExpect(jsonPath("$.notes").value("Second"))
			.andExpect(jsonPath("$.changedAt").value(not(empty())));
		for (Cookie who : new Cookie[] {gm, mia}) remove(who, id).andExpect(status().isForbidden());
		list(owner).andExpect(jsonPath("$.conversations[0].canChange").value(false)).andExpect(jsonPath("$.conversations[0].canDelete").value(true));
		remove(owner, id).andExpect(status().isNoContent());
		remove(max, add(max, avaId, "Third")).andExpect(status().isNoContent());
		assertThat(conversations.count()).isZero();
	}

	@Test
	void theOwnersSettingDecidesWhoCanUseIt() throws Exception {
		add(owner, louId, "About Lou");
		add(owner, avaId, "About Ava");
		mvc.perform(put("/api/owner/permissions").cookie(owner).contentType(MediaType.APPLICATION_JSON)
				.content("{\"roles\":{\"CONVERSATIONS\":[\"LEAD\"]}}")).andExpect(status().isOk());
		list(max).andExpect(status().isForbidden());
		// Still not the one about them.
		list(lou).andExpect(status().isOk()).andExpect(jsonPath("$.conversations[*].notes").value(contains("About Ava")));

		// Deleting an account takes the conversations about them.
		mvc.perform(delete("/api/admin/team/" + avaId).cookie(owner)).andExpect(status().isNoContent());
		assertThat(conversations.findAll()).allMatch(c -> c.getEmployeeId() == louId).hasSize(1);
	}

	private ResultActions list(Cookie who) throws Exception {
		return mvc.perform(get("/api/conversations").cookie(who));
	}

	private long add(Cookie who, long employeeId, String notes) throws Exception {
		return ((Number) JsonPath.read(tryAdd(who, employeeId, DAY, notes).andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
	}

	private ResultActions tryAdd(Cookie who, long employeeId, LocalDate date, String notes) throws Exception {
		return mvc.perform(post("/api/conversations").cookie(who).contentType(MediaType.APPLICATION_JSON)
			.content("{\"employeeId\":" + employeeId + ",\"date\":\"" + date + "\",\"notes\":\"" + notes + "\"}"));
	}

	private ResultActions change(Cookie who, long id, String notes) throws Exception {
		return mvc.perform(put("/api/conversations/" + id).cookie(who).contentType(MediaType.APPLICATION_JSON)
			.content("{\"date\":\"" + DAY + "\",\"notes\":\"" + notes + "\"}"));
	}

	private ResultActions remove(Cookie who, long id) throws Exception {
		return mvc.perform(delete("/api/conversations/" + id).cookie(who));
	}

	private long setRole(String email, Role role) {
		var u = users.findByEmail(email).orElseThrow();
		u.setRoles(role);
		return users.save(u).getUserId();
	}

	private void clear() {
		conversations.deleteAll();
		settings.findAll().stream().filter(s -> s.getKey().startsWith("permission.")).forEach(settings::delete);
		sessions.deleteAll();
		users.deleteAll();
	}

	private Cookie signUp(String email, String first, String last) throws Exception {
		Cookie c = mvc.perform(post("/register").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"" + email + "\",\"password\":\"password1\",\"teamCode\":\"test-code\",\"firstName\":\""
					+ first + "\",\"lastName\":\"" + last + "\"}"))
			.andExpect(status().isCreated())
			.andReturn().getResponse().getCookie(SessionService.COOKIE_NAME);
		assertThat(c).isNotNull();
		return c;
	}
}
