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

import com.grove.Domain.Role;
import com.grove.Repository.AppSettingRepository;
import com.grove.Repository.CallInRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Service.SessionService;

/** The Call ins tab: logging call ins, each person's list, and who's allowed. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CallInTests {

	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired CallInRepository callIns;
	@Autowired AppSettingRepository settings;
	@MockBean JavaMailSender mailSender;

	private static final LocalDate DAY = LocalDate.of(2026, 11, 2);
	private Cookie owner;
	private Cookie gm;
	private Cookie max;
	private Cookie lou;
	private Cookie ava;
	private long ownerId;
	private long louId;
	private long avaId;

	@BeforeEach
	void setUp() throws Exception {
		clear();
		owner = signUp("owner@grove.test", "Owner", "Person");
		gm = signUp("gia@grove.test", "Gia", "Ray");
		max = signUp("max@grove.test", "Max", "Hart");
		lou = signUp("lou@grove.test", "Lou", "Park");
		ava = signUp("ava@grove.test", "Ava", "Stone");
		ownerId = users.findByEmail("owner@grove.test").orElseThrow().getUserId();
		setRole("gia@grove.test", Role.GENERAL_MANAGER);
		setRole("max@grove.test", Role.MANAGER);
		louId = setRole("lou@grove.test", Role.LEAD);
		avaId = users.findByEmail("ava@grove.test").orElseThrow().getUserId();
	}

	@AfterEach
	void tearDown() {
		clear();
	}

	@Test
	void aCallInIsLoggedListedForThePersonAndCanBeRemoved() throws Exception {
		long id = ((Number) com.jayway.jsonpath.JsonPath.read(add(gm, avaId, DAY, "  Sick  ")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.name").value("Ava Stone"))
				.andExpect(jsonPath("$.date").value(DAY.toString()))
				.andExpect(jsonPath("$.note").value("Sick"))
				.andExpect(jsonPath("$.loggedByName").value("Gia Ray"))
				.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
		add(max, louId, DAY.plusDays(3), null).andExpect(status().isCreated());

		// The tab: everyone on the schedule can be picked (not the owner), newest call in first.
		mvc.perform(get("/api/call-ins").cookie(gm))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.people[*].name").value(contains("Ava Stone", "Gia Ray", "Lou Park", "Max Hart")))
			.andExpect(jsonPath("$.callIns[*].name").value(contains("Lou Park", "Ava Stone")));
		// One person's list, for their Team profile.
		mvc.perform(get("/api/call-ins").param("userId", String.valueOf(avaId)).cookie(max))
			.andExpect(jsonPath("$.callIns.length()").value(1))
			.andExpect(jsonPath("$.callIns[0].note").value("Sick"));

		// One per person per day, nothing in the future, and only employees on the schedule.
		add(gm, avaId, DAY, "Again")
			.andExpect(status().isBadRequest())
			.andExpect(status().reason(containsString("Ava Stone already has a call in on Mon, Nov 2")));
		add(gm, avaId, LocalDate.now().plusDays(2), null)
			.andExpect(status().isBadRequest())
			.andExpect(status().reason(containsString("hasn't happened yet")));
		add(gm, ownerId, DAY, null).andExpect(status().isBadRequest());

		mvc.perform(delete("/api/call-ins/" + id).cookie(gm)).andExpect(status().isNoContent());
		mvc.perform(delete("/api/call-ins/" + id).cookie(gm)).andExpect(status().isNotFound());
		mvc.perform(get("/api/call-ins").param("userId", String.valueOf(avaId)).cookie(gm))
			.andExpect(jsonPath("$.callIns.length()").value(0));
	}

	@Test
	void theOwnersSettingDecidesWhoCanUseIt() throws Exception {
		// To start: general managers and managers (and owners), not leads or stylists.
		mvc.perform(get("/api/me/permissions").cookie(max)).andExpect(jsonPath("$.callIns").value(true));
		mvc.perform(get("/api/me/permissions").cookie(lou)).andExpect(jsonPath("$.callIns").value(false));
		mvc.perform(get("/api/call-ins").cookie(ava)).andExpect(status().isForbidden());
		add(lou, avaId, DAY, null).andExpect(status().isForbidden());
		add(owner, avaId, DAY, null).andExpect(status().isCreated());

		// The owner gives it to leads only.
		mvc.perform(put("/api/owner/permissions").cookie(owner).contentType(MediaType.APPLICATION_JSON)
				.content("{\"roles\":{\"CALL_INS\":[\"LEAD\"]}}"))
			.andExpect(status().isOk());
		mvc.perform(get("/api/call-ins").cookie(lou))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.callIns.length()").value(1));
		mvc.perform(get("/api/call-ins").cookie(max)).andExpect(status().isForbidden());

		// Deleting someone's account removes their call ins.
		mvc.perform(delete("/api/admin/team/" + avaId).cookie(owner)).andExpect(status().isNoContent());
		assertThat(callIns.count()).isZero();
	}

	private ResultActions add(Cookie who, long userId, LocalDate date, String note) throws Exception {
		return mvc.perform(post("/api/call-ins").cookie(who).contentType(MediaType.APPLICATION_JSON)
			.content("{\"userId\":" + userId + ",\"date\":\"" + date + "\",\"note\":"
				+ (note == null ? "null" : "\"" + note + "\"") + "}"));
	}

	private long setRole(String email, Role role) {
		var u = users.findByEmail(email).orElseThrow();
		u.setRoles(role);
		return users.save(u).getUserId();
	}

	private void clear() {
		callIns.deleteAll();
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
