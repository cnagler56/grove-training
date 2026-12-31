package com.grove;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.test.web.servlet.ResultMatcher;

import com.grove.Domain.Role;
import com.grove.Repository.AppSettingRepository;
import com.grove.Repository.UserRepository;
import com.grove.Repository.UserSessionRepository;
import com.grove.Service.SessionService;

/** Looking up a client has its own switch, on top of the one for the Loyalty tab. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class LoyaltyAccessTests {

	@Autowired MockMvc mvc;
	@Autowired UserRepository users;
	@Autowired UserSessionRepository sessions;
	@Autowired AppSettingRepository settings;
	@MockBean JavaMailSender mailSender;

	private Cookie owner;

	@BeforeEach
	void setUp() throws Exception {
		clear();
		owner = signUp("owner", Role.OWNER);
	}

	@AfterEach
	void clear() {
		settings.findAll().stream().filter(s -> s.getKey().startsWith("permission.")).forEach(settings::delete);
		sessions.deleteAll();
		users.deleteAll();
	}

	@Test
	void managersSeeLoyaltyButCantLookUpClients() throws Exception {
		Cookie max = signUp("max", Role.MANAGER);
		mvc.perform(get("/api/me/permissions").cookie(max))
			.andExpect(jsonPath("$.viewLoyalty").value(true)).andExpect(jsonPath("$.lookUpClients").value(false));
		lookUp(max, status().isForbidden());
		// Let in, a search this short is turned down before anything is looked up.
		lookUp(owner, status().isBadRequest());
		lookUp(signUp("gia", Role.GENERAL_MANAGER), status().isBadRequest());
		for (Role role : new Role[] {Role.LEAD, Role.STYLIST, Role.RECEPTIONIST}) {
			lookUp(signUp(role.name().toLowerCase(), role), status().isForbidden());
		}
	}

	@Test
	void theOwnerCanSwitchItAndItNeedsTheLoyaltyTabToo() throws Exception {
		Cookie max = signUp("max", Role.MANAGER);
		set("\"LOOK_UP_CLIENTS\":[\"MANAGER\"]");
		lookUp(max, status().isBadRequest());
		set("\"VIEW_LOYALTY\":[]");
		lookUp(max, status().isForbidden());
		mvc.perform(get("/api/me/permissions").cookie(max)).andExpect(jsonPath("$.lookUpClients").value(false));
	}

	private void lookUp(Cookie who, ResultMatcher expected) throws Exception {
		mvc.perform(get("/api/loyalty/search").param("q", "J").cookie(who)).andExpect(expected);
		mvc.perform(get("/api/loyalty/client").param("phone", "1").cookie(who)).andExpect(expected);
	}

	private void set(String roles) throws Exception {
		mvc.perform(put("/api/owner/permissions").cookie(owner).contentType(MediaType.APPLICATION_JSON)
			.content("{\"roles\":{" + roles + "}}")).andExpect(status().isOk());
	}

	private Cookie signUp(String who, Role role) throws Exception {
		Cookie c = mvc.perform(post("/register").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + who
				+ "@grove.test\",\"password\":\"password1\",\"teamCode\":\"test-code\",\"firstName\":\"Test\",\"lastName\":\"Person\"}"))
			.andExpect(status().isCreated()).andReturn().getResponse().getCookie(SessionService.COOKIE_NAME);
		var u = users.findByEmail(who + "@grove.test").orElseThrow();
		u.setRoles(role);
		users.save(u);
		return c;
	}
}
